package ua.rivne.svitlo.widget

import android.content.Context
import android.content.Intent
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProviders
import androidx.glance.material3.ColorProviders as Material3ColorProviders
import androidx.glance.unit.ColorProvider
import ua.rivne.svitlo.MainActivity
import ua.rivne.svitlo.notifications.OutageReminderScheduler

private val WidgetLightScheme = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    surface = Color.White,
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE5E7EB),
    onSurfaceVariant = Color(0xFF4B5563),
    background = Color(0xFFF3F4F6),
    onBackground = Color(0xFF111827),
    outline = Color(0xFF9CA3AF)
)

private val WidgetDarkScheme = darkColorScheme(
    primary = Color(0xFFFACC15),
    onPrimary = Color(0xFF111827),
    primaryContainer = Color(0xFF3F3200),
    onPrimaryContainer = Color(0xFFFDE68A),
    surface = Color(0xFF0B0F14),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF161B22),
    onSurfaceVariant = Color(0xFFA7B0BD),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF3F4F6),
    outline = Color(0xFF3A4350)
)

/**
 * Кольори віджетів у стилі застосунку з автоматичним перемиканням світлої/темної теми
 * за системною темою пристрою.
 */
val WidgetColorProviders: ColorProviders =
    Material3ColorProviders(light = WidgetLightScheme, dark = WidgetDarkScheme)

val WidgetPowerOnColor: ColorProvider = ColorProvider(Color(0xFF16A34A))
val WidgetPowerOffColor: ColorProvider = ColorProvider(Color(0xFFDC2626))
val WidgetNoDataColor: ColorProvider = ColorProvider(Color(0xFF6B7280))
val WidgetMarkerColor: ColorProvider = ColorProvider(Color(0xFFFACC15))
val WidgetTransparent: ColorProvider = ColorProvider(Color.Transparent)

internal fun widgetOpenIntent(context: Context, queue: String): Intent =
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(OutageReminderScheduler.EXTRA_QUEUE, queue)
    }
