package ua.rivne.svitlo.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ua.rivne.svitlo.data.WeeklyOutageStats
import ua.rivne.svitlo.data.dayShortLabel
import ua.rivne.svitlo.ui.theme.PowerOffRed
import ua.rivne.svitlo.ui.theme.PowerOffRedDark
import ua.rivne.svitlo.ui.theme.PowerOnGreen
import ua.rivne.svitlo.ui.theme.PowerOnGreenDark

@Composable
fun WeeklyStatsCard(state: UiState) {
    val stats: WeeklyOutageStats = state.weeklyStats ?: return
    if (!stats.hasAnyData) return
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val offColor = if (dark) PowerOffRedDark else PowerOffRed
    val onColor = if (dark) PowerOnGreenDark else PowerOnGreen
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val maxMinutes = (stats.days.maxOfOrNull { it.offMinutes } ?: 0).coerceAtLeast(60)
    val todayDate = stats.days.lastOrNull()?.date

    SectionCard(modifier = Modifier.animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.DateRange,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Статистика відключень",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Черга ${state.selectedQueue} • останні 7 днів",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            stats.days.forEach { day ->
                val isToday = day.date == todayDate
                val barHeight = when {
                    day.offMinutes <= 0 -> 3f
                    else -> (40f * day.offMinutes / maxMinutes).coerceIn(5f, 40f)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(barHeight.dp)
                            .background(
                                color = when {
                                    !day.hasSchedule -> trackColor
                                    day.offMinutes > 0 -> offColor
                                    else -> onColor.copy(alpha = 0.55f)
                                },
                                shape = RoundedCornerShape(4.dp)
                            )
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = dayShortLabel(day.date),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.weight(1f)
            ) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        text = "Сьогодні без світла",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stats.todayText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.weight(1f)
            ) {
                Column(Modifier.padding(10.dp)) {
                    Text(
                        text = "За 7 днів",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stats.weekText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}