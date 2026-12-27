package ua.rivne.svitlo.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import ua.rivne.svitlo.data.ScheduleRepository
import ua.rivne.svitlo.data.WidgetPrefs
import ua.rivne.svitlo.data.WorkScheduler
import ua.rivne.svitlo.data.scheduleFingerprint
import ua.rivne.svitlo.notifications.OutageReminderScheduler

/**
 * Натискання кнопки оновлення на широкому віджеті: одразу показує індикатор,
 * а завантаження графіка виконує у фоні через WorkManager (без довгих операцій у BroadcastReceiver).
 */
class WidgetRefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        WidgetPrefs.setRefreshing(app, true)
        try {
            WidgetUpdater.updateAll(app)
        } catch (_: Exception) {
        }
        WorkScheduler.enqueueWidgetManualRefresh(app)
    }
}

/**
 * Оновлює віджети з локального кешу (періодично), а з позначкою manual=true —
 * додатково завантажує свіжий графік із джерела, оновлює історію та нагадування.
 */
class WidgetRefreshWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_MANUAL = "manual"
    }

    override suspend fun doWork(): Result {
        val app = applicationContext
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        try {
            if (manual) {
                val repo = ScheduleRepository(app)
                val payload = repo.fetchSchedule()
                val fresh = !payload.isDemo && !payload.isFromCache
                if (fresh) {
                    repo.lastKnownFingerprint = payload.fingerprint.ifBlank {
                        scheduleFingerprint(payload.today, payload.tomorrow)
                    }
                }
                if (!payload.isDemo) repo.recordHistory(payload)
                if (repo.reminderEnabled && !payload.isDemo) {
                    OutageReminderScheduler.schedule(
                        context = app,
                        queue = repo.selectedQueue,
                        today = payload.today,
                        tomorrow = payload.tomorrow,
                        leadMinutes = repo.reminderLeadMinutes
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Віджет усе одно оновиться з локального кешу.
        } finally {
            WidgetPrefs.setRefreshing(app, false)
            try {
                WidgetUpdater.updateAll(app)
            } catch (_: Exception) {
            }
        }
        return Result.success()
    }
}
