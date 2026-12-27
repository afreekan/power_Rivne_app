package ua.rivne.svitlo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.rivne.svitlo.data.ALL_QUEUES
import ua.rivne.svitlo.data.WorkScheduler
import ua.rivne.svitlo.notifications.OutageReminderScheduler
import ua.rivne.svitlo.ui.MainScreen
import ua.rivne.svitlo.ui.RefreshRateController
import ua.rivne.svitlo.ui.ScheduleViewModel
import ua.rivne.svitlo.ui.theme.SvitloRivneTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ScheduleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WorkScheduler.ensureScheduled(applicationContext)
        handleQueueIntent(intent)

        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> applySmoothness()
                Lifecycle.Event.ON_STOP -> RefreshRateController.release(window)
                else -> Unit
            }
        })

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            SvitloRivneTheme(themeMode = state.themeMode) {
                // Застосовує вибраний режим частоти оновлення екрана (авто до 120 Гц / 60 Гц).
                LaunchedEffect(state.smoothnessMode) {
                    RefreshRateController.apply(window, state.smoothnessMode)
                }
                MainScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleQueueIntent(intent)
    }

    private fun applySmoothness() {
        RefreshRateController.apply(window, viewModel.uiState.value.smoothnessMode)
    }

    private fun handleQueueIntent(intent: Intent?) {
        val queue = intent?.getStringExtra(OutageReminderScheduler.EXTRA_QUEUE) ?: return
        if (queue in ALL_QUEUES) {
            viewModel.selectQueue(queue)
        }
        intent.removeExtra(OutageReminderScheduler.EXTRA_QUEUE)
    }
}
