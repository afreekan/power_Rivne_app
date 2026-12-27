package ua.rivne.svitlo.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.rivne.svitlo.data.ScheduleRepository
import ua.rivne.svitlo.data.WidgetPrefs
import ua.rivne.svitlo.data.WidgetSnapshot
import ua.rivne.svitlo.data.buildWidgetSnapshot
import ua.rivne.svitlo.data.nowInKyiv

/**
 * Компактний віджет (2×1 / 2×2): черга, кольоровий статус, час наступної зміни та короткий відлік.
 */
class CompactWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext
        val widgetId = GlanceAppWidgetManager(app).getAppWidgetId(id)
        val config = WidgetPrefs.getConfig(app, widgetId)
        val payload = withContext(Dispatchers.IO) { ScheduleRepository(app).loadCached() }
        val snapshot = buildWidgetSnapshot(payload, config.queue, nowInKyiv(), config.label)
        provideContent {
            GlanceTheme(colors = WidgetColorProviders) {
                CompactWidgetContent(snapshot = snapshot, context = app)
            }
        }
    }

    override suspend fun onDelete(context: Context, glanceId: GlanceId) {
        try {
            val id = GlanceAppWidgetManager(context.applicationContext).getAppWidgetId(glanceId)
            WidgetPrefs.removeConfig(context, id)
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun CompactWidgetContent(snapshot: WidgetSnapshot, context: Context) {
    val compact = LocalSize.current.height < 64.dp
    val statusColor: ColorProvider = when {
        !snapshot.hasSchedule -> WidgetNoDataColor
        snapshot.isPowerOn -> WidgetPowerOnColor
        else -> WidgetPowerOffColor
    }
    val baseModifier = GlanceModifier
        .fillMaxSize()
        .background(GlanceTheme.colors.surface)
        .appWidgetBackground()
        .cornerRadius(20.dp)
        .padding(horizontal = 12.dp, vertical = 8.dp)
        .clickable(actionStartActivity(widgetOpenIntent(context, snapshot.queue)))

    if (compact) {
        Row(
            modifier = baseModifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .size(10.dp)
                    .cornerRadius(5.dp)
                    .background(statusColor)
            ) {}
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = snapshot.titleText,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = snapshot.statusText,
                    style = TextStyle(
                        color = statusColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
            if (snapshot.nextChangeTime != "—") {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = snapshot.nextChangeTime,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    if (snapshot.hasCountdown) {
                        Text(
                            text = snapshot.countdownText,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 10.sp
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    } else {
        Column(
            modifier = baseModifier
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(12.dp)
                        .cornerRadius(6.dp)
                        .background(statusColor)
                ) {}
                Spacer(GlanceModifier.width(8.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = snapshot.titleText,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = snapshot.statusText,
                        style = TextStyle(
                            color = statusColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            Column {
                Text(
                    text = snapshot.nextChangeLabel,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 12.sp
                    ),
                    maxLines = 2
                )
                if (snapshot.hasCountdown) {
                    Text(
                        text = "Залишилось: ${snapshot.countdownText}",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
