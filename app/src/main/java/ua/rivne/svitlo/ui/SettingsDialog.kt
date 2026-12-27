package ua.rivne.svitlo.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ua.rivne.svitlo.data.DataSourceType
import ua.rivne.svitlo.data.MonitorInterval
import ua.rivne.svitlo.data.SmoothnessMode
import ua.rivne.svitlo.data.ThemeMode
import ua.rivne.svitlo.notifications.OutageReminderScheduler
import ua.rivne.svitlo.widget.CompactWidgetReceiver
import ua.rivne.svitlo.widget.WideWidgetReceiver

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    state: UiState,
    notificationsGranted: Boolean,
    onRequestPermission: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onSmoothnessChange: (SmoothnessMode) -> Unit,
    onMonitorIntervalChange: (MonitorInterval) -> Unit,
    onApplySource: (DataSourceType, String) -> Unit,
    onReminderEnabled: (Boolean) -> Unit,
    onReminderLead: (Int) -> Unit,
    onNotifyChanges: (Boolean) -> Unit,
    onRescheduleReminders: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedSource by remember { mutableStateOf(state.sourceType) }
    var urlText by remember { mutableStateOf(state.customJsonUrl) }
    val context = LocalContext.current
    var exactAlarmsAllowed by remember {
        mutableStateOf(OutageReminderScheduler.canScheduleExactAlarms(context))
    }
    val exactAlarmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        exactAlarmsAllowed = OutageReminderScheduler.canScheduleExactAlarms(context)
        if (exactAlarmsAllowed) onRescheduleReminders()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Налаштування",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Закрити")
                    }
                }
                Spacer(Modifier.height(8.dp))

                Text(
                    text = "Тема оформлення",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.themeMode == mode,
                            onClick = { onThemeChange(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Плавність і частота оновлення екрану",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SmoothnessMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.smoothnessMode == mode,
                            onClick = { onSmoothnessChange(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.smoothnessMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val displaySummary = remember { RefreshRateController.displaySummary(context) }
                if (displaySummary.isNotEmpty()) {
                    Text(
                        text = displaySummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Джерело даних",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                DataSourceType.entries.forEach { type ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedSource = type }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(
                            selected = selectedSource == type,
                            onClick = { selectedSource = type }
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 10.dp)
                        ) {
                            Text(
                                text = type.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = sourceHint(type),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (selectedSource == DataSourceType.CUSTOM_JSON) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("URL JSON-джерела") },
                        placeholder = { Text("https://example.com/schedule.json") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Підтримуються формат OE_OUTAGE_DATA та простий JSON: {\"today\": {\"1.1\": [\"08:00\", \"12:00\"]}, \"tomorrow\": {...}}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        onApplySource(selectedSource, urlText)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Зберегти джерело й оновити")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Якщо джерело недоступне, застосунок автоматично використає збережений графік (кеш) або демо-дані. Кеш при помилці не перезаписується.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(Modifier.height(16.dp))

                Text(
                    text = "Сповіщення",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Нагадування про відключення",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Попередження перед початком відключення обраної черги",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.reminderEnabled,
                        onCheckedChange = { enabled ->
                            onReminderEnabled(enabled)
                            if (enabled) onRequestPermission()
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Нагадати за:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(15, 30, 60).forEach { minutes ->
                        FilterChip(
                            selected = state.reminderLeadMinutes == minutes,
                            onClick = { onReminderLead(minutes) },
                            enabled = state.reminderEnabled,
                            label = { Text("$minutes хв") }
                        )
                    }
                }
                if (state.reminderEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !exactAlarmsAllowed) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = "Щоб нагадування надходили вчасно, дозвольте застосунку «Будильники та нагадування» в системних налаштуваннях.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(
                                onClick = {
                                    try {
                                        exactAlarmLauncher.launch(
                                            Intent(
                                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                        )
                                    } catch (_: Exception) {
                                        // На деяких пристроях цей екран недоступний.
                                    }
                                }
                            ) {
                                Text("Дозволити точні нагадування")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Зміни графіка",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Сповіщати, коли на офіційному сайті з’являється новий або змінений графік",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.notifyScheduleChanges,
                        onCheckedChange = { enabled ->
                            onNotifyChanges(enabled)
                            if (enabled) onRequestPermission()
                        }
                    )
                }
                if (!notificationsGranted) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    "Для сповіщень потрібен дозвіл системи (Android 13+)."
                                } else {
                                    "Сповіщення вимкнено в системних налаштуваннях застосунку."
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                TextButton(onClick = onRequestPermission) {
                                    Text("Дозволити сповіщення")
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Якщо точні нагадування не дозволено, система може затримати сповіщення в режимі енергозбереження. Демо-режим не створює нагадувань.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(Modifier.height(16.dp))

                Text(
                    text = "Фонова перевірка графіка",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Періодична перевірка офіційного сайту через WorkManager лише за наявності мережі. Про нові зміни графіка надходить сповіщення, а віджети й нагадування оновлюються автоматично.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MonitorInterval.entries.forEach { interval ->
                        FilterChip(
                            selected = state.monitorInterval == interval,
                            onClick = { onMonitorIntervalChange(interval) },
                            label = { Text(interval.label) }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (state.monitorInterval.isEnabled) {
                        "Перевірка кожні ${state.monitorInterval.minutes} хв. Система може трохи зсувати час запуску для економії батареї."
                    } else {
                        "Фонову перевірку вимкнено — графік оновлюється вручну або при відкритті застосунку."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(Modifier.height(16.dp))

                Text(
                    text = "Віджети на головному екрані",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Компактний (2×1 / 2×2) зі статусом і відліком та широкий (4×2) зі шкалою 24 години. Можна додати кілька віджетів для різних черг або улюблених адрес.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                val appWidgetManager = remember { AppWidgetManager.getInstance(context) }
                val canPinWidgets = remember { appWidgetManager.isRequestPinAppWidgetSupported }
                if (canPinWidgets) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                requestPinWidget(context, appWidgetManager, CompactWidgetReceiver::class.java)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Компактний")
                        }
                        OutlinedButton(
                            onClick = {
                                requestPinWidget(context, appWidgetManager, WideWidgetReceiver::class.java)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Широкий 4×2")
                        }
                    }
                } else {
                    Text(
                        text = "Додайте віджет через меню робочого столу: «Віджети» → «Світло Рівне».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(12.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Готово")
                }
            }
        }
    }
}

private fun requestPinWidget(
    context: Context,
    manager: AppWidgetManager,
    receiver: Class<*>
) {
    try {
        val provider = ComponentName(context, receiver)
        manager.requestPinAppWidget(provider, null, null)
    } catch (_: Exception) {
        // Пристрій або лаунчер може не підтримувати закріплення віджетів.
    }
}

private fun sourceHint(type: DataSourceType): String = when (type) {
    DataSourceType.OFFICIAL_SITE ->
        "Офіційна таблиця ГПВ на roe.vsei.ua. Якщо сайт недоступний — автоматично використовується дзеркало OE_OUTAGE_DATA, потім кеш."

    DataSourceType.OE_MIRROR ->
        "Відкрите дзеркало OE_OUTAGE_DATA (GitHub) із погодинними статусами для Рівненської області."

    DataSourceType.CUSTOM_JSON ->
        "Власний URL JSON у форматі OE_OUTAGE_DATA або у простому форматі today/tomorrow."

    DataSourceType.DEMO ->
        "Тестові дані для ознайомлення. Не відображають реальний графік відключень."
}