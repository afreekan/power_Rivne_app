package ua.rivne.svitlo.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import ua.rivne.svitlo.data.ALL_QUEUES
import ua.rivne.svitlo.data.FavoriteQueue
import ua.rivne.svitlo.data.ScheduleRepository
import ua.rivne.svitlo.data.WidgetPrefs
import ua.rivne.svitlo.ui.theme.SvitloRivneTheme

/**
 * Базова активність налаштування віджета (вибір черги або улюбленої адреси).
 * Використовується як android:configure для обох віджетів.
 */
abstract class BaseWidgetConfigActivity : ComponentActivity() {
    protected abstract val widgetKind: WidgetKind

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))

        val repository = ScheduleRepository(this)
        val favorites = repository.favorites
        val initialConfig = WidgetPrefs.getConfig(this, widgetId)
        val initialQueue = initialConfig.queue.takeIf { it in ALL_QUEUES } ?: repository.selectedQueue
        val initialLabel = initialConfig.label ?: favorites.firstOrNull { it.queue == initialQueue }?.label

        setContent {
            val themeMode = remember { repository.themeMode }
            SvitloRivneTheme(themeMode = themeMode) {
                WidgetConfigScreen(
                    kind = widgetKind,
                    favorites = favorites,
                    initialQueue = initialQueue,
                    initialLabel = initialLabel,
                    onCancel = { finish() },
                    onSave = { queue, label ->
                        WidgetPrefs.setConfig(applicationContext, widgetId, queue, label)
                        lifecycleScope.launch {
                            try {
                                WidgetUpdater.updateWidget(applicationContext, widgetId, widgetKind)
                            } catch (_: Exception) {
                            }
                            setResult(
                                Activity.RESULT_OK,
                                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                            )
                            finish()
                        }
                    }
                )
            }
        }
    }
}

class CompactWidgetConfigActivity : BaseWidgetConfigActivity() {
    override val widgetKind: WidgetKind = WidgetKind.COMPACT
}

class WideWidgetConfigActivity : BaseWidgetConfigActivity() {
    override val widgetKind: WidgetKind = WidgetKind.WIDE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetConfigScreen(
    kind: WidgetKind,
    favorites: List<FavoriteQueue>,
    initialQueue: String,
    initialLabel: String?,
    onCancel: () -> Unit,
    onSave: (String, String?) -> Unit
) {
    var queue by remember { mutableStateOf(if (initialQueue in ALL_QUEUES) initialQueue else "1.1") }
    var label by remember { mutableStateOf(initialLabel.orEmpty()) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text(
                text = if (kind == WidgetKind.COMPACT) "Компактний віджет" else "Віджет «Графік»",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Оберіть чергу або улюблену адресу. Віджет читає локальний кеш графіка й працює навіть без інтернету. Можна додати кілька віджетів для різних черг.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (favorites.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Улюблені адреси",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    favorites.forEach { fav ->
                        FilterChip(
                            selected = queue == fav.queue && label.trim() == fav.label,
                            onClick = {
                                queue = fav.queue
                                label = fav.label
                            },
                            label = { Text("${fav.label} • ${fav.queue}") }
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "Черга",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ALL_QUEUES.forEach { q ->
                    FilterChip(
                        selected = queue == q,
                        onClick = {
                            queue = q
                            if (label.isNotBlank() && favorites.none { it.queue == q && it.label == label.trim() }) {
                                label = favorites.firstOrNull { it.queue == q }?.label.orEmpty()
                            }
                        },
                        label = {
                            Text(
                                text = q,
                                fontWeight = if (queue == q) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(24) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Підпис (необов'язково)") },
                placeholder = { Text("напр., Дім, Робота") },
                singleLine = true
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Буде показано: " + (label.trim().takeIf { it.isNotEmpty() }?.let { "$it • $queue" } ?: "Черга $queue"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Скасувати")
                }
                Button(
                    onClick = { onSave(queue, label.trim().takeIf { it.isNotEmpty() }) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(if (kind == WidgetKind.COMPACT) "Додати віджет" else "Додати віджет")
                }
            }
        }
    }
}
