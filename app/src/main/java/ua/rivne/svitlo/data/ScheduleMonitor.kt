package ua.rivne.svitlo.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.rivne.svitlo.notifications.OutageNotifications
import ua.rivne.svitlo.notifications.OutageReminderScheduler
import ua.rivne.svitlo.widget.WidgetUpdater
import java.util.concurrent.TimeUnit

/**
 * Періодична фонова перевірка змін графіка через WorkManager.
 * Працює лише за наявності мережі; інтервал (30/60/120 хв) або вимкнення — у налаштуваннях.
 */
object ScheduleMonitor {
    const val WORK_NAME = "svitlo_schedule_monitor"

    fun enqueue(context: Context, interval: MonitorInterval) {
        val app = context.applicationContext
        try {
            val workManager = WorkManager.getInstance(app)
            if (!interval.isEnabled) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<ScheduleMonitorWorker>(
                interval.minutes.toLong(),
                TimeUnit.MINUTES
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .addTag("schedule_monitor")
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        } catch (_: Exception) {
            // WorkManager недоступний (наприклад, обмеження середовища) — застосунок працює й без нього.
        }
    }
}

class ScheduleMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext
        val repository = ScheduleRepository(app)

        if (repository.sourceType == DataSourceType.DEMO || !repository.monitorInterval.isEnabled) {
            try {
                WidgetUpdater.updateAll(app)
            } catch (_: Exception) {
            }
            return Result.success()
        }

        val previous = withContext(Dispatchers.IO) { repository.loadCached() }
        val payload = try {
            repository.fetchSchedule()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.retry()
        }

        val fresh = !payload.isDemo && !payload.isFromCache
        if (!payload.isDemo) repository.recordHistory(payload)

        if (fresh) {
            val newFingerprint = payload.fingerprint.ifBlank {
                scheduleFingerprint(payload.today, payload.tomorrow)
            }
            val previousFingerprint = repository.lastKnownFingerprint
            if (previous != null && previousFingerprint.isNotEmpty() && previousFingerprint != newFingerprint) {
                val watched = buildList {
                    add(repository.selectedQueue)
                    repository.favorites.forEach { add(it.queue) }
                }.distinct()
                val diff = diffSchedulePayloads(previous, payload, watched)
                if (repository.notifyScheduleChanges) {
                    val message = formatScheduleDiffUa(diff, repository.selectedQueue)
                    if (message != null) {
                        val label = repository.favorites
                            .firstOrNull { it.queue == repository.selectedQueue }
                            ?.label
                        OutageNotifications.notifyScheduleDiff(
                            context = app,
                            message = message,
                            shareText = buildShareText(
                                payload = payload,
                                queue = repository.selectedQueue,
                                tab = DayTab.TODAY,
                                favoriteLabel = label
                            )
                        )
                    }
                }
            }
            repository.lastKnownFingerprint = newFingerprint

            if (repository.reminderEnabled) {
                OutageReminderScheduler.schedule(
                    context = app,
                    queue = repository.selectedQueue,
                    today = payload.today,
                    tomorrow = payload.tomorrow,
                    leadMinutes = repository.reminderLeadMinutes
                )
            }
        }

        try {
            WidgetUpdater.updateAll(app)
        } catch (_: Exception) {
        }

        if (payload.isDemo && payload.notice?.contains("Не вдалося завантажити") == true) {
            return Result.retry()
        }
        return Result.success()
    }
}
