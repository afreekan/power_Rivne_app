package ua.rivne.svitlo.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ua.rivne.svitlo.data.ScheduleRepository
import ua.rivne.svitlo.data.WorkScheduler
import ua.rivne.svitlo.widget.WidgetUpdater

/**
 * Після перезавантаження пристрою або оновлення застосунку відновлює періодичні задачі
 * WorkManager та одразу оновлює віджети з локального кешу.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                WorkScheduler.ensureScheduled(app)
                val repository = ScheduleRepository(app)
                val cached = repository.loadCached()
                if (repository.reminderEnabled && cached != null && !cached.isDemo) {
                    OutageReminderScheduler.schedule(
                        context = app,
                        queue = repository.selectedQueue,
                        today = cached.today,
                        tomorrow = cached.tomorrow,
                        leadMinutes = repository.reminderLeadMinutes
                    )
                }
                WidgetUpdater.updateAll(app)
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
