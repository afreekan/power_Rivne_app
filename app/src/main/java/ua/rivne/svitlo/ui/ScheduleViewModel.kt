package ua.rivne.svitlo.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.rivne.svitlo.data.ALL_QUEUES
import ua.rivne.svitlo.data.AddressDirectoryResult
import ua.rivne.svitlo.data.DataSourceType
import ua.rivne.svitlo.data.DayTab
import ua.rivne.svitlo.data.ExtraInfo
import ua.rivne.svitlo.data.FavoriteQueue
import ua.rivne.svitlo.data.InfoLink
import ua.rivne.svitlo.data.MonitorInterval
import ua.rivne.svitlo.data.ScheduleMonitor
import ua.rivne.svitlo.data.SchedulePayload
import ua.rivne.svitlo.data.ScheduleRepository
import ua.rivne.svitlo.data.SmoothnessMode
import ua.rivne.svitlo.data.ThemeMode
import ua.rivne.svitlo.data.WeeklyOutageStats
import ua.rivne.svitlo.data.buildShareText
import ua.rivne.svitlo.data.calculateWeeklyStats
import ua.rivne.svitlo.data.diffSchedulePayloads
import ua.rivne.svitlo.data.formatScheduleDiffUa
import ua.rivne.svitlo.data.nowInKyiv
import ua.rivne.svitlo.data.scheduleFingerprint
import ua.rivne.svitlo.notifications.OutageNotifications
import ua.rivne.svitlo.notifications.OutageReminderScheduler
import java.time.LocalDate
import java.time.LocalDateTime

data class UiState(
    val selectedQueue: String = "1.1",
    val selectedTab: DayTab = DayTab.TODAY,
    val payload: SchedulePayload? = null,
    val isLoading: Boolean = false,
    val nowKyiv: LocalDateTime = nowInKyiv(),
    val sourceType: DataSourceType = DataSourceType.OFFICIAL_SITE,
    val customJsonUrl: String = "",
    val reminderEnabled: Boolean = false,
    val reminderLeadMinutes: Int = 30,
    val notifyScheduleChanges: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val smoothnessMode: SmoothnessMode = SmoothnessMode.AUTO,
    val monitorInterval: MonitorInterval = MonitorInterval.MIN60,
    val favorites: List<FavoriteQueue> = emptyList(),
    val weeklyStats: WeeklyOutageStats? = null,
    val lastRefreshError: String? = null
)

class ScheduleViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ScheduleRepository(application)

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /**
     * Окремий потік «цокання» секунд. Важкі частини екрана підписані на [uiState] (оновлюється
     * раз на хвилину), а вузькі composable-відліки — на [clock] (оновлюється щосекунди).
     * Це дозволяє не перемальовувати весь екран щосекунди і стабільно тримати 120 Гц.
     */
    private val _clock = MutableStateFlow(nowInKyiv())
    val clock: StateFlow<LocalDateTime> = _clock.asStateFlow()

    private var refreshJob: Job? = null
    private var lastAutoRefreshDate: LocalDate = nowInKyiv().toLocalDate()

    init {
        val cached = repository.loadCached()
        if (cached != null && !cached.isDemo) repository.recordHistory(cached)
        _uiState.value = UiState(
            selectedQueue = repository.selectedQueue,
            selectedTab = DayTab.TODAY,
            payload = cached,
            isLoading = true,
            nowKyiv = nowInKyiv(),
            sourceType = repository.sourceType,
            customJsonUrl = repository.customJsonUrl,
            reminderEnabled = repository.reminderEnabled,
            reminderLeadMinutes = repository.reminderLeadMinutes,
            notifyScheduleChanges = repository.notifyScheduleChanges,
            themeMode = repository.themeMode,
            smoothnessMode = repository.smoothnessMode,
            monitorInterval = repository.monitorInterval,
            favorites = repository.favorites,
            weeklyStats = computeWeeklyStats(repository.selectedQueue)
        )
        if (cached != null) {
            rescheduleReminders(cached)
        }
        refresh()
        startTicker()
    }

    private fun computeWeeklyStats(queue: String): WeeklyOutageStats? = try {
        calculateWeeklyStats(repository.loadHistory(), queue, nowInKyiv().toLocalDate())
    } catch (_: Exception) {
        null
    }

    private fun startTicker() {
        viewModelScope.launch {
            while (isActive) {
                val now = nowInKyiv()
                _clock.value = now

                val state = _uiState.value
                val prev = state.nowKyiv
                if (prev.minute != now.minute || prev.hour != now.hour || prev.toLocalDate() != now.toLocalDate()) {
                    _uiState.update { it.copy(nowKyiv = now) }
                }

                val payload = state.payload
                if (payload != null && !state.isLoading &&
                    payload.today.date != now.toLocalDate() &&
                    lastAutoRefreshDate != now.toLocalDate()
                ) {
                    lastAutoRefreshDate = now.toLocalDate()
                    refresh()
                }
                val millisIntoSecond = System.currentTimeMillis() % 1000L
                delay((1000L - millisIntoSecond).coerceIn(200L, 1000L))
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, lastRefreshError = null) }
            try {
                // Попередній збережений графік потрібен для коректного diff нового.
                val previous = withContext(Dispatchers.IO) { repository.loadCached() }
                val payload = repository.fetchSchedule()
                handleFetchedPayload(payload, previous)
                _uiState.update {
                    it.copy(
                        payload = payload,
                        isLoading = false,
                        nowKyiv = nowInKyiv(),
                        weeklyStats = computeWeeklyStats(it.selectedQueue),
                        lastRefreshError = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        lastRefreshError = ScheduleRepository.describeError(e)
                    )
                }
            }
        }
    }

    private fun watchedQueues(state: UiState): List<String> = buildList {
        add(state.selectedQueue)
        state.favorites.forEach { add(it.queue) }
    }.distinct()

    private fun handleFetchedPayload(payload: SchedulePayload, previous: SchedulePayload?) {
        if (!payload.isDemo) repository.recordHistory(payload)

        val fresh = !payload.isDemo && !payload.isFromCache
        if (fresh) {
            val newFingerprint = payload.fingerprint.ifBlank {
                scheduleFingerprint(payload.today, payload.tomorrow)
            }
            val previousFingerprint = repository.lastKnownFingerprint
            if (previous != null && previousFingerprint.isNotEmpty() && previousFingerprint != newFingerprint) {
                val state = _uiState.value
                val diff = diffSchedulePayloads(previous, payload, watchedQueues(state))
                if (state.notifyScheduleChanges) {
                    val message = formatScheduleDiffUa(diff, state.selectedQueue)
                    if (message != null) {
                        val favoriteLabel = state.favorites
                            .firstOrNull { it.queue == state.selectedQueue }
                            ?.label
                        OutageNotifications.notifyScheduleDiff(
                            context = getApplication(),
                            message = message,
                            shareText = buildShareText(
                                payload = payload,
                                queue = state.selectedQueue,
                                tab = DayTab.TODAY,
                                favoriteLabel = favoriteLabel
                            )
                        )
                    }
                }
            }
            repository.lastKnownFingerprint = newFingerprint
        }
        rescheduleReminders(payload)
    }

    private fun rescheduleReminders(payload: SchedulePayload) {
        val state = _uiState.value
        val context = getApplication<Application>()
        if (!state.reminderEnabled || payload.isDemo) {
            // У демо-режимі та після вимкнення нагадувань старі будильники треба прибрати,
            // інакше вони спрацюють за графіком, який уже не відображається.
            OutageReminderScheduler.cancel(context)
            return
        }
        OutageReminderScheduler.schedule(
            context = context,
            queue = state.selectedQueue,
            today = payload.today,
            tomorrow = payload.tomorrow,
            leadMinutes = state.reminderLeadMinutes
        )
    }

    fun rescheduleRemindersNow() {
        _uiState.value.payload?.let { rescheduleReminders(it) }
    }

    fun selectQueue(queue: String) {
        if (queue !in ALL_QUEUES) return
        if (_uiState.value.selectedQueue == queue) return
        repository.selectedQueue = queue
        _uiState.update {
            it.copy(
                selectedQueue = queue,
                weeklyStats = computeWeeklyStats(queue)
            )
        }
        _uiState.value.payload?.let { rescheduleReminders(it) }
    }

    fun selectTab(tab: DayTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun setThemeMode(mode: ThemeMode) {
        repository.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setSmoothnessMode(mode: SmoothnessMode) {
        repository.smoothnessMode = mode
        _uiState.update { it.copy(smoothnessMode = mode) }
    }

    fun setMonitorInterval(interval: MonitorInterval) {
        repository.monitorInterval = interval
        _uiState.update { it.copy(monitorInterval = interval) }
        ScheduleMonitor.enqueue(getApplication(), interval)
    }

    fun setSource(type: DataSourceType) {
        repository.sourceType = type
        _uiState.update { it.copy(sourceType = type) }
        refresh()
    }

    fun applySourceAndUrl(type: DataSourceType, url: String) {
        val cleanUrl = url.trim()
        repository.sourceType = type
        repository.customJsonUrl = cleanUrl
        _uiState.update { it.copy(sourceType = type, customJsonUrl = cleanUrl) }
        refresh()
    }

    fun applyCustomJsonUrl(url: String) {
        val cleanUrl = url.trim()
        repository.customJsonUrl = cleanUrl
        _uiState.update { it.copy(customJsonUrl = cleanUrl) }
        refresh()
    }

    fun setReminderEnabled(enabled: Boolean) {
        repository.reminderEnabled = enabled
        _uiState.update { it.copy(reminderEnabled = enabled) }
        _uiState.value.payload?.let { rescheduleReminders(it) }
    }

    fun setReminderLeadMinutes(minutes: Int) {
        val safe = if (minutes in listOf(15, 30, 60)) minutes else 30
        repository.reminderLeadMinutes = safe
        _uiState.update { it.copy(reminderLeadMinutes = safe) }
        _uiState.value.payload?.let { rescheduleReminders(it) }
    }

    fun setNotifyScheduleChanges(enabled: Boolean) {
        repository.notifyScheduleChanges = enabled
        _uiState.update { it.copy(notifyScheduleChanges = enabled) }
    }

    // ---------------------------------------------------------------------
    // Улюблені черги
    // ---------------------------------------------------------------------

    fun addFavorite(label: String, queue: String): Boolean {
        val cleanLabel = label.trim().take(24)
        if (queue !in ALL_QUEUES || cleanLabel.isEmpty()) return false
        val current = _uiState.value.favorites
        if (current.size >= 12) return false
        val updated = current + FavoriteQueue(cleanLabel, queue)
        repository.favorites = updated
        _uiState.update { it.copy(favorites = updated) }
        return true
    }

    fun removeFavorite(index: Int) {
        val current = _uiState.value.favorites
        if (index !in current.indices) return
        val updated = current.toMutableList().apply { removeAt(index) }
        repository.favorites = updated
        _uiState.update { it.copy(favorites = updated) }
    }

    fun updateFavorite(index: Int, label: String, queue: String) {
        val cleanLabel = label.trim().take(24)
        if (queue !in ALL_QUEUES || cleanLabel.isEmpty()) return
        val current = _uiState.value.favorites
        if (index !in current.indices) return
        val updated = current.toMutableList().apply { set(index, FavoriteQueue(cleanLabel, queue)) }
        repository.favorites = updated
        _uiState.update { it.copy(favorites = updated) }
    }

    // ---------------------------------------------------------------------
    // Довідник адрес (PDF)
    // ---------------------------------------------------------------------

    suspend fun loadAddressDirectory(links: List<InfoLink>, forceRefresh: Boolean): AddressDirectoryResult =
        repository.loadAddressDirectory(links, forceRefresh)

    suspend fun fetchOfficialExtraInfo(): ExtraInfo = repository.refreshExtraInfoFromOfficial()

    fun savedExtraInfo(): ExtraInfo = repository.loadSavedExtraInfo()
}
