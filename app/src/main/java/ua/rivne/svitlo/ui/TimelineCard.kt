package ua.rivne.svitlo.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.StateFlow
import ua.rivne.svitlo.data.DaySchedule
import ua.rivne.svitlo.data.DayTab
import ua.rivne.svitlo.data.TimeInterval
import ua.rivne.svitlo.data.formatMinutesUa
import ua.rivne.svitlo.data.mergeIntervals
import ua.rivne.svitlo.ui.theme.NowMarkerYellow
import ua.rivne.svitlo.ui.theme.PowerOffRed
import ua.rivne.svitlo.ui.theme.PowerOffRedDark
import java.time.LocalDateTime

@Composable
fun TimelineCard(state: UiState, clock: StateFlow<LocalDateTime>) {
    val payload = state.payload ?: return
    val tab = state.selectedTab
    val queue = state.selectedQueue
    val day: DaySchedule? = if (tab == DayTab.TODAY) payload.today else payload.tomorrow
    val merged = mergeIntervals(day?.forQueue(queue).orEmpty())
    val total = merged.sumOf { it.durationMinutes }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val offColor = if (dark) PowerOffRedDark else PowerOffRed
    val onColor = if (dark) Color(0xFF166534) else Color(0xFF86EFAC)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    SectionCard(modifier = Modifier.animateContentSize()) {
        Text(
            text = "Доба за годинниками",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Черга $queue • ${tab.title.lowercase()} • 24 години",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        TimelineBar(
            clock = clock,
            tab = tab,
            dayAvailable = day != null,
            merged = merged,
            offColor = offColor,
            onColor = onColor,
            trackColor = trackColor
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00", "03", "06", "09", "12", "15", "18", "21", "24").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LegendDot(offColor, "без світла")
            LegendDot(onColor, "є світло")
            if (tab == DayTab.TODAY) LegendDot(NowMarkerYellow, "зараз")
        }
        Spacer(Modifier.height(10.dp))
        if (day == null) {
            Text(
                text = "Графік на завтра ще не опубліковано.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                text = "Разом без світла: ${formatMinutesUa(total)} • зі світлом: ${formatMinutesUa((1440 - total).coerceAtLeast(0))}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, RoundedCornerShape(3.dp))
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TimelineBar(
    clock: StateFlow<LocalDateTime>,
    tab: DayTab,
    dayAvailable: Boolean,
    merged: List<TimeInterval>,
    offColor: Color,
    onColor: Color,
    trackColor: Color
) {
    val now by clock.collectAsState()
    val nowMinuteFloat = now.hour * 60f + now.minute + now.second / 60f
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
    ) {
        val w = size.width
        val h = size.height
        val radius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
        val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, radius)) }
        clipPath(clip) {
            if (!dayAvailable) {
                drawRect(color = trackColor, topLeft = Offset.Zero, size = Size(w, h))
            } else {
                drawRect(color = onColor, topLeft = Offset.Zero, size = Size(w, h))
                merged.forEach { interval ->
                    val left = w * interval.startMinute / 1440f
                    val right = w * interval.endMinute / 1440f
                    drawRect(
                        color = offColor,
                        topLeft = Offset(left, 0f),
                        size = Size((right - left).coerceAtLeast(0f), h)
                    )
                }
            }
        }
        if (tab == DayTab.TODAY) {
            val x = w * (nowMinuteFloat / 1440f).coerceIn(0f, 1f)
            drawLine(
                color = NowMarkerYellow,
                start = Offset(x, -3.dp.toPx()),
                end = Offset(x, h + 3.dp.toPx()),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}