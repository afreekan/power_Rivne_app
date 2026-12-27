package ua.rivne.svitlo.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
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
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.ColorFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.rivne.svitlo.R
import ua.rivne.svitlo.data.ScheduleRepository
import ua.rivne.svitlo.data.WidgetPrefs
import ua.rivne.svitlo.data.WidgetSnapshot
import ua.rivne.svitlo.data.buildWidgetSnapshot
import ua.rivne.svitlo.data.nowInKyiv

private val WidgetPowerOnBar: ColorProvider = ColorProvider(androidx.compose.ui.graphics.Color(0xFF22C55E))
private val WidgetPowerOffBar: ColorProvider = ColorProvider(androidx.compose.ui.graphics.Color(0xFFEF4444))

/**
 * Широкий віджет (4×2): статус, компактна 24-годинна шкала з маркером поточного часу,
 * найближчі інтервали, час останнього оновлення та кнопка ручного оновлення.
 */
class WideWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext
        val widgetId = GlanceAppWidgetManager(app).getAppWidgetId(id)
        val config = WidgetPrefs.getConfig(app, widgetId)
        val payload = withContext(Dispatchers.IO) { ScheduleRepository(app).loadCached() }
        val snapshot = buildWidgetSnapshot(payload, config.queue, nowInKyiv(), config.label)
        val refreshing = WidgetPrefs.isRefreshing(app)
        provideContent {
            GlanceTheme(colors = WidgetColorProviders) {
                WideWidgetContent(snapshot = snapshot, refreshing = refreshing, context = app)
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
private fun WideWidgetContent(snapshot: WidgetSnapshot, refreshing: Boolean, context: Context) {
    val compactHeight = LocalSize.current.height < 110.dp
    val statusColor: ColorProvider = when {
        !snapshot.hasSchedule -> WidgetNoDataColor
        snapshot.isPowerOn -> WidgetPowerOnColor
        else -> WidgetPowerOffColor
    }
    val baseModifier = GlanceModifier
        .fillMaxSize()
        .background(GlanceTheme.colors.surface)
        .appWidgetBackground()
        .cornerRadius(24.dp)
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .clickable(actionStartActivity(widgetOpenIntent(context, snapshot.queue)))

    Column(modifier = baseModifier) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = snapshot.titleText,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = GlanceModifier
                            .size(9.dp)
                            .cornerRadius(5.dp)
                            .background(statusColor)
                    ) {}
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = snapshot.statusText,
                        style = TextStyle(
                            color = statusColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                    if (snapshot.hasCountdown) {
                        Spacer(GlanceModifier.width(8.dp))
                        Text(
                            text = "• до зміни ${snapshot.countdownText}",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 12.sp
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
            Box(
                modifier = GlanceModifier
                    .size(34.dp)
                    .cornerRadius(17.dp)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .clickable(actionRunCallback<WidgetRefreshAction>()),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Оновити графік",
                    modifier = GlanceModifier.size(18.dp),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant)
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        // 24-годинна шкала: 24 стовпчики, зверху жовтий маркер поточної години.
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(if (compactHeight) 18.dp else 22.dp),
            verticalAlignment = Alignment.Top
        ) {
            for (hour in 0 until 24) {
                val slotColor: ColorProvider = when {
                    !snapshot.hasSchedule -> GlanceTheme.colors.surfaceVariant
                    snapshot.timelineSlots.getOrElse(hour) { false } -> WidgetPowerOffBar
                    else -> WidgetPowerOnBar
                }
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = GlanceModifier
                            .width(3.dp)
                            .height(7.dp)
                            .background(
                                if (hour == snapshot.currentHour) WidgetMarkerColor else WidgetTransparent
                            )
                    ) {}
                    Box(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(9.dp)
                            .background(slotColor)
                    ) {}
                }
            }
        }

        Spacer(GlanceModifier.height(2.dp))

        Row(modifier = GlanceModifier.fillMaxWidth()) {
            val labels = listOf("00", "06", "12", "18", "24")
            labels.forEachIndexed { index, label ->
                Text(
                    text = label,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 9.sp,
                        textAlign = when (index) {
                            0 -> TextAlign.Start
                            labels.lastIndex -> TextAlign.End
                            else -> TextAlign.Center
                        }
                    ),
                    maxLines = 1
                )
            }
        }

        Spacer(GlanceModifier.height(4.dp))

        Text(
            text = snapshot.nearestIntervalsText,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1
        )

        Spacer(GlanceModifier.height(2.dp))

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (refreshing) "Оновлення графіка…" else "Оновлено: ${snapshot.updatedAt}",
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(
                    color = if (refreshing) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
            Text(
                text = if (snapshot.isFromCache) "з кешу" else "онлайн",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
    }
}
