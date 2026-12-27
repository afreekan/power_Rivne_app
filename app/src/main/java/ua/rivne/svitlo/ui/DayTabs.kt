package ua.rivne.svitlo.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ua.rivne.svitlo.data.DayTab
import java.time.LocalDate

@Composable
fun DayTabs(state: UiState, onSelect: (DayTab) -> Unit) {
    val payload = state.payload
    val todayDate = payload?.today?.date ?: state.nowKyiv.toLocalDate()
    val tomorrowDate = payload?.tomorrow?.date ?: todayDate.plusDays(1)
    val selectedIndex = if (state.selectedTab == DayTab.TODAY) 0 else 1

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        TabRow(
            selectedTabIndex = selectedIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedIndex == 0,
                onClick = { onSelect(DayTab.TODAY) },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Сьогодні",
                            fontWeight = if (selectedIndex == 0) FontWeight.Bold else FontWeight.Normal
                        )
                        Text(
                            text = todayDate.format(shortDateFmt),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            )
            Tab(
                selected = selectedIndex == 1,
                onClick = { onSelect(DayTab.TOMORROW) },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Завтра",
                            fontWeight = if (selectedIndex == 1) FontWeight.Bold else FontWeight.Normal
                        )
                        Text(
                            text = if (payload?.tomorrow == null) "очікується" else tomorrowDate.format(shortDateFmt),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            )
        }
    }
}
