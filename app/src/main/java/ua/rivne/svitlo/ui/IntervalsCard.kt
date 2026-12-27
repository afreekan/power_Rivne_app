package ua.rivne.svitlo.ui

import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ua.rivne.svitlo.data.DaySchedule
import ua.rivne.svitlo.data.DayTab
import ua.rivne.svitlo.data.TimeInterval
import ua.rivne.svitlo.data.buildShareText
import ua.rivne.svitlo.data.currentMinuteOfDay
import ua.rivne.svitlo.data.formatMinutesUa
import ua.rivne.svitlo.data.mergeIntervals
import ua.rivne.svitlo.ui.theme.PowerOffRed
import ua.rivne.svitlo.ui.theme.PowerOffRedDark
import ua.rivne.svitlo.ui.theme.PowerOnGreen
import ua.rivne.svitlo.ui.theme.PowerOnGreenDark

@Composable
fun IntervalsCard(state: UiState) {
    val payload = state.payload ?: return
    val tab = state.selectedTab
    val queue = state.selectedQueue
    val day: DaySchedule? = if (tab == DayTab.TODAY) payload.today else payload.tomorrow
    val merged = mergeIntervals(day?.forQueue(queue).orEmpty())
    val total = merged.sumOf { it.durationMinutes }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val offColor = if (dark) PowerOffRedDark else PowerOffRed
    val nowMinute = currentMinuteOfDay(state.nowKyiv)
    val context = LocalContext.current
    val favoriteLabel = state.favorites.firstOrNull { it.queue == queue }?.label

    SectionCard(modifier = Modifier.animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Графік черги $queue",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${tab.title} • ${payload.today.date.format(shortDateFmt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (merged.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        text = "Без світла: ${formatMinutesUa(total)}",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        when {
            day == null -> {
                Text(
                    text = "Графік на завтра ще не опубліковано.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Щойно Рівнеобленерго опублікує дані на наступну добу, вони з’являться тут після оновлення.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            merged.isEmpty() -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = if (dark) PowerOnGreenDark else PowerOnGreen
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (tab == DayTab.TODAY) {
                            "На сьогодні відключень не заплановано"
                        } else {
                            "На завтра відключень не заплановано"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            else -> {
                merged.forEachIndexed { index, interval ->
                    val statusText: String
                    val statusColor: Color
                    if (tab == DayTab.TODAY) {
                        when {
                            interval.contains(nowMinute) -> {
                                statusText = "Зараз триває"
                                statusColor = offColor
                            }

                            interval.endMinute <= nowMinute -> {
                                statusText = "Минуло"
                                statusColor = MaterialTheme.colorScheme.onSurfaceVariant
                            }

                            else -> {
                                statusText = "Заплановано"
                                statusColor = MaterialTheme.colorScheme.primary
                            }
                        }
                    } else {
                        statusText = "Заплановано"
                        statusColor = MaterialTheme.colorScheme.primary
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = statusColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = statusText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = interval.formatRange(),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Тривалість: ${interval.formatDuration()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = statusColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = statusText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor
                            )
                        }
                    }
                    if (index != merged.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                TextButton(
                    onClick = {
                        val shareText = buildShareText(
                            payload = payload,
                            queue = queue,
                            tab = tab,
                            favoriteLabel = favoriteLabel
                        )
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Світло Рівне — графік відключень")
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        val chooser = Intent.createChooser(send, "Поділитися графіком")
                        try {
                            context.startActivity(chooser)
                        } catch (_: Exception) {
                            // На пристрої може не бути застосунків для надсилання тексту.
                        }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Поділитися")
                }
            }
        }
    }
}