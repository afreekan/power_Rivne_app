package ua.rivne.svitlo.data

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import ua.rivne.svitlo.widget.WidgetRefreshWorker
import java.util.concurrent.TimeUnit

/**
 * Планування фонових задач WorkManager:
 * - періодична перевірка змін графіка (інтервал із налаштувань, з мережевим обмеженням);
 * - періодичне оновлення віджетів із локального кешу (без мережі, кожні 30 хв);
 * - ручне оновлення віджета (одноразова задача).
 */
object WorkScheduler {
    const val WORK_WIDGET_PERIODIC = "svitlo_widget_periodic"
    const val WORK_WIDGET_MANUAL = "svitlo_widget_manual_refresh"

    fun ensureScheduled(context: Context) {
        val app = context.applicationContext
        val repository = ScheduleRepository(app)
        ScheduleMonitor.enqueue(app, repository.monitorInterval)
        enqueueWidgetPeriodic(app)
    }

    fun enqueueWidgetPeriodic(context: Context) {
        val app = context.applicationContext
        try {
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES)
                .addTag("widget_refresh")
                .build()
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                WORK_WIDGET_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } catch (_: Exception) {
        }
    }

    fun enqueueWidgetManualRefresh(context: Context) {
        val app = context.applicationContext
        try {
            val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setInputData(workDataOf(WidgetRefreshWorker.KEY_MANUAL to true))
                .addTag("widget_manual_refresh")
                .build()
            WorkManager.getInstance(app).enqueueUniqueWork(
                WORK_WIDGET_MANUAL,
                ExistingWorkPolicy.REPLACE,
                request
            )
        } catch (_: Exception) {
        }
    }
}
