package ua.rivne.svitlo.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ua.rivne.svitlo.data.ALL_QUEUES
import ua.rivne.svitlo.data.AddressDirectoryParser
import ua.rivne.svitlo.data.AddressEntry
import ua.rivne.svitlo.data.AddressSearchResult
import ua.rivne.svitlo.data.DataSourceType
import ua.rivne.svitlo.data.DaySchedule
import ua.rivne.svitlo.data.DayTab
import ua.rivne.svitlo.data.ExtraInfo
import ua.rivne.svitlo.data.InfoLink
import ua.rivne.svitlo.data.MonitorInterval
import ua.rivne.svitlo.data.PowerStatus
import ua.rivne.svitlo.data.SchedulePayload
import ua.rivne.svitlo.data.ScheduleRepository
import ua.rivne.svitlo.data.SmoothnessMode
import ua.rivne.svitlo.data.ThemeMode
import ua.rivne.svitlo.data.TimeInterval
import ua.rivne.svitlo.data.WeeklyOutageStats
import ua.rivne.svitlo.data.buildFavoritesSummary
import ua.rivne.svitlo.data.buildShareText
import ua.rivne.svitlo.data.calculatePowerStatus
import ua.rivne.svitlo.data.currentMinuteOfDay
import ua.rivne.svitlo.data.formatCountdownUa
import ua.rivne.svitlo.data.formatMinutesUa
import ua.rivne.svitlo.data.mergeIntervals
import ua.rivne.svitlo.data.secondsUntilMinute
import ua.rivne.svitlo.notifications.OutageReminderScheduler
import ua.rivne.svitlo.ui.theme.NowMarkerYellow
import ua.rivne.svitlo.ui.theme.PowerOffRed
import ua.rivne.svitlo.ui.theme.PowerOffRedDark
import ua.rivne.svitlo.ui.theme.PowerOnGreen
import ua.rivne.svitlo.ui.theme.PowerOnGreenDark
import ua.rivne.svitlo.widget.CompactWidgetReceiver
import ua.rivne.svitlo.widget.WideWidgetReceiver
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val PLANNED_WORKS_URL = "https://www.roe.vsei.ua/planovi-vidklyuchennya"

private val clockFmt = DateTimeFormatter.ofPattern("HH:mm:ss")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: ScheduleViewModel) {
    val state by viewModel.uiState.collectAsState()
    val clock = viewModel.clock
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    var showSettings by remember { mutableStateOf(false) }
    var showFavorites by remember { mutableStateOf(false) }
    var showAddressSearch by remember { mutableStateOf(false) }
    var notificationsGranted by remember { mutableStateOf(hasNotificationPermission(context)) }

    var permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
    }

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!hasNotificationPermission(context)) {
                try {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } catch (_: Exception) {
                    notificationsGranted = hasNotificationPermission(context)
                }
            } else {
                notificationsGranted = true
            }
        } else {
            notificationsGranted = hasNotificationPermission(context)
        }
    }

    LaunchedEffect(showSettings) {
        if (showSettings) {
            notificationsGranted = hasNotificationPermission(context)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Світло Рівне",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        // Вузький composable: оновлюється щосекунди, не перемальовуючі рішту екрана.
                        TopBarClock(clock = clock, queue = state.selectedQueue)
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refresh() }, enabled = !state.isLoading) {
                        if (state.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Оновити графік")
                        }
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Налаштування")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "disclaimer") { DisclaimerCard() }
            item(key = "status") {
                // Плавна зміна картки статусу при перемиканні дня/черги та оновленні графіка.
                val statusKey = listOf(
                    state.selectedTab,
                    state.selectedQueue,
                    state.payload == null,
                    state.payload?.updatedAt,
                    state.payload?.isFromCache,
                    state.payload?.isDemo
                )
                AnimatedSwap(key = statusKey) {
                    StatusCard(state = state, clock = clock)
                }
            }
            item(key = "tabs") { DayTabs(state = state, onSelect = viewModel::selectTab) }
            item(key = "favorites_row") {
                FavoritesRow(
                    state = state,
                    onSelectQueue = viewModel::selectQueue,
                    onManage = { showFavorites = true }
                )
            }
            item(key = "favorites_summary") {
                FavoritesSummaryCard(state = state, onSelectQueue = viewModel::selectQueue)
            }
            item(key = "queue_selector") {
                QueueSelectorCard(
                    state = state,
                    onSelectQueue = viewModel::selectQueue,
                    onManageFavorites = { showFavorites = true }
                )
            }
            item(key = "intervals") {
                AnimatedSwap(key = listOf(state.selectedTab, state.selectedQueue, state.payload?.updatedAt)) {
                    IntervalsCard(state = state)
                }
            }
            item(key = "timeline") {
                AnimatedSwap(key = listOf(state.selectedTab, state.selectedQueue)) {
                    TimelineCard(state = state, clock = clock)
                }
            }
            item(key = "weekly_stats") {
                WeeklyStatsCard(state = state)
            }
            item(key = "source_info") {
                SourceInfoCard(
                    state = state,
                    onRefresh = { viewModel.refresh() },
                    onOpenSettings = { showSettings = true }
                )
            }
            item(key = "additional_info") {
                AdditionalInfoCard(
                    state = state,
                    onSearchAddress = { showAddressSearch = true },
                    onOpenUrl = { url -> openUrlSafely(uriHandler, url) }
                )
            }
            item(key = "phones") {
                PhonesCard(
                    onCall = { dial -> openUrlSafely(uriHandler, "tel:$dial") }
                )
            }
            item(key = "footer") { FooterNote() }
        }
    }

    if (showSettings) {
        SettingsDialog(
            state = state,
            notificationsGranted = notificationsGranted,
            onRequestPermission = requestNotificationPermission,
            onThemeChange = viewModel::setThemeMode,
            onSmoothnessChange = viewModel::setSmoothnessMode,
            onMonitorIntervalChange = { interval ->
                viewModel.setMonitorInterval(interval)
                if (interval.isEnabled && state.notifyScheduleChanges) requestNotificationPermission()
            },
            onApplySource = { type, url -> viewModel.applySourceAndUrl(type, url) },
            onReminderEnabled = viewModel::setReminderEnabled,
            onReminderLead = viewModel::setReminderLeadMinutes,
            onNotifyChanges = viewModel::setNotifyScheduleChanges,
            onRescheduleReminders = viewModel::rescheduleRemindersNow,
            onDismiss = { showSettings = false }
        )
    }

    if (showFavorites) {
        FavoritesDialog(
            state = state,
            onAdd = { label, queue -> viewModel.addFavorite(label, queue) },
            onRemove = viewModel::removeFavorite,
            onSelectQueue = viewModel::selectQueue,
            onDismiss = { showFavorites = false }
        )
    }

    if (showAddressSearch) {
        val initialLinks = remember(state.payload?.extraInfo?.addressDirectoryLinks) {
            state.payload?.extraInfo?.addressDirectoryLinks.orEmpty()
                .ifEmpty { viewModel.savedExtraInfo().addressDirectoryLinks }
        }
        AddressSearchDialog(
            viewModel = viewModel,
            initialLinks = initialLinks,
            onDismiss = { showAddressSearch = false },
            onSelectQueue = viewModel::selectQueue,
            onOpenUrl = { url -> openUrlSafely(uriHandler, url) }
        )
    }
}

private fun openUrlSafely(uriHandler: androidx.compose.ui.platform.UriHandler, url: String) {
    try {
        uriHandler.openUri(url)
    } catch (_: Exception) {
        // На пристрої може не бути застосунку для обробки посилання/набору номера.
    }
}

private fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false
    }
    return NotificationManagerCompat.from(context).areNotificationsEnabled()
}