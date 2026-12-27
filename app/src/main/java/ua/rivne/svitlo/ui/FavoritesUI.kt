package ua.rivne.svitlo.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ua.rivne.svitlo.data.buildFavoritesSummary
import ua.rivne.svitlo.data.currentMinuteOfDay
import ua.rivne.svitlo.ui.theme.PowerOffRed
import ua.rivne.svitlo.ui.theme.PowerOffRedDark
import ua.rivne.svitlo.ui.theme.PowerOnGreen
import ua.rivne.svitlo.ui.theme.PowerOnGreenDark

@Composable
fun FavoritesRow(
    state: UiState,
    onSelectQueue: (String) -> Unit,
    onManage: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (state.favorites.isEmpty()) {
            AssistChip(
                onClick = onManage,
                label = { Text("Додати улюблену чергу") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize)
                    )
                }
            )
        } else {
            state.favorites.forEach { fav ->
                FilterChip(
                    selected = state.selectedQueue == fav.queue,
                    onClick = { onSelectQueue(fav.queue) },
                    label = { Text("${fav.label} • ${fav.queue}") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                        )
                    }
                )
            }
            AssistChip(
                onClick = onManage,
                label = { Text("Змінити") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize)
                    )
                }
            )
        }
    }
}

@Composable
fun FavoritesSummaryCard(
    state: UiState,
    onSelectQueue: (String) -> Unit
) {
    if (state.favorites.isEmpty()) return
    val nowMinute = currentMinuteOfDay(state.nowKyiv)
    val items = remember(state.favorites, state.payload, nowMinute) {
        buildFavoritesSummary(state.favorites, state.payload, nowMinute)
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val onColor = if (dark) PowerOnGreenDark else PowerOnGreen
    val offColor = if (dark) PowerOffRedDark else PowerOffRed
    val noDataColor = MaterialTheme.colorScheme.onSurfaceVariant

    SectionCard(modifier = Modifier.animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Де зараз є світло",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (state.payload == null) {
                        "Улюблені черги • графік ще не завантажено"
                    } else {
                        "Улюблені черги • ${state.nowKyiv.format(shortDateFmt)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        items.forEachIndexed { index, item ->
            val dotColor = when {
                !item.hasSchedule -> noDataColor
                item.isOutageNow -> offColor
                else -> onColor
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectQueue(item.favorite.queue) }
                    .padding(horizontal = 4.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(dotColor, CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${item.favorite.label} • ${item.favorite.queue}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (state.selectedQueue == item.favorite.queue) FontWeight.Bold else FontWeight.Medium
                    )
                    Text(
                        text = item.detailText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = dotColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = item.statusText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = dotColor
                    )
                }
            }
            if (index != items.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
        }
    }
}