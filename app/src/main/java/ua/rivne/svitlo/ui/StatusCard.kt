package ua.rivne.svitlo.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDateTime
import ua.rivne.svitlo.data.*
import ua.rivne.svitlo.ui.theme.*

@Composable
fun StatusCard(state: UiState, clock: StateFlow<LocalDateTime>) {
    val payload = state.payload
    if (payload == null) {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Завантаження графіка…",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Звертаємося до офіційного джерела Рівнеобленерго",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }

    val now = state.nowKyiv
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val queue = state.selectedQueue

    if (state.selectedTab == DayTab.TODAY) {
        val intervals = payload.today.forQueue(queue)
        when (val status = calculatePowerStatus(intervals, currentMinuteOfDay(now))) {
            is PowerStatus.PowerOff -> {
                val bg = if (dark) Color(0xFFB91C1C) else PowerOffRed
                StatusSurface(container = bg, contentColor = Color.White) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = Color.White
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Світло відсутнє",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Черга $queue • відключення ${status.currentOutage.formatRange()}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "До появи світла",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    val outageEnd = status.currentOutage.endMinute
                    if (outageEnd >= 1440) {
                        Text(
                            text = "Після 24:00",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    } else {
                        TickingText(
                            clock = clock,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        ) { current ->
                            formatCountdownUa(secondsUntilMinute(current, outageEnd))
                        }
                    }
                    if (outageEnd >= 1440) {
                        Text(
                            text = "За графіком відключення триває до кінця доби (24:00).",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            is PowerStatus.PowerOn -> {
                val next = status.nextOutage
                val bg = if (dark) Color(0xFF15803D) else PowerOnGreen
                StatusSurface(container = bg, contentColor = Color.White) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = Color.White
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Світло є",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Черга $queue • ${now.format(shortDateFmt)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (next != null) {
                        Text(
                            text = "Наступне відключення: ${next.formatRange()} (${next.formatDuration()})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                        Text(
                            text = "До відключення",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        val nextStart = next.startMinute
                        TickingText(
                            clock = clock,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        ) { current ->
                            formatCountdownUa(secondsUntilMinute(current, nextStart))
                        }
                    } else {
                        Text(
                            text = if (intervals.isEmpty()) {
                                "На сьогодні для черги $queue відключень не заплановано."
                            } else {
                                "На сьогодні відключень більше не заплановано."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    } else {
        val day = payload.tomorrow
        val dateLabel = (day?.date ?: payload.today.date.plusDays(1)).format(shortDateFmt)
        if (day == null) {
            StatusSurface(
                container = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Графік на завтра ще не опубліковано",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Завтра, $dateLabel. Оновіть графік пізніше — зазвичай він з’являється на сайті Рівнеобленерго протягом дня.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            val intervals = day.forQueue(queue)
            if (intervals.isEmpty()) {
                val bg = if (dark) Color(0xFF15803D) else PowerOnGreen
                StatusSurface(container = bg, contentColor = Color.White) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = Color.White
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Завтра світло буде весь день",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Черга $queue • завтра, $dateLabel • відключень не заплановано",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                }
            } else {
                val first = intervals.first()
                val last = intervals.last()
                val total = intervals.sumOf { it.durationMinutes }
                val container = MaterialTheme.colorScheme.primaryContainer
                val onContainer = MaterialTheme.colorScheme.onPrimaryContainer
                StatusSurface(container = container, contentColor = onContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = onContainer
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Завтра без світла",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = onContainer
                            )
                            Text(
                                text = "Черга $queue • завтра, $dateLabel • без світла ${formatMinutesUa(total)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = onContainer.copy(alpha = 0.9f)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Перше відключення: ${first.formatRange()}" +
                            if (last != first) " … до ${TimeInterval.formatMinute(last.endMinute)}" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = onContainer
                    )
                    Text(
                        text = "До початку",
                        style = MaterialTheme.typography.labelMedium,
                        color = onContainer.copy(alpha = 0.8f)
                    )
                    val firstStart = first.startMinute
                    TickingText(
                        clock = clock,
                        style = MaterialTheme.typography.headlineMedium,
                        color = onContainer,
                        fontWeight = FontWeight.Bold
                    ) { current ->
                        val nowSeconds = current.hour * 3600 + current.minute * 60 + current.second
                        formatCountdownUa((1440 * 60 - nowSeconds) + firstStart * 60)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusSurface(
    container: Color,
    contentColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = container,
        contentColor = contentColor
    ) {
        Column(modifier = Modifier.padding(18.dp), content = content)
    }
}
