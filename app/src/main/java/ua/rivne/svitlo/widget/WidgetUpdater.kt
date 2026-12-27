package ua.rivne.svitlo.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll

enum class WidgetKind { COMPACT, WIDE }

/**
 * Єдина точка оновлення всіх екземплярів віджетів.
 */
object WidgetUpdater {

    suspend fun updateAll(context: Context) {
        val app = context.applicationContext
        try {
            CompactWidget().updateAll(app)
        } catch (_: Exception) {
        }
        try {
            WideWidget().updateAll(app)
        } catch (_: Exception) {
        }
    }

    suspend fun updateWidget(context: Context, widgetId: Int, kind: WidgetKind) {
        val app = context.applicationContext
        val glanceId = GlanceAppWidgetManager(app).getGlanceIdBy(widgetId)
        when (kind) {
            WidgetKind.COMPACT -> CompactWidget().update(app, glanceId)
            WidgetKind.WIDE -> WideWidget().update(app, glanceId)
        }
    }
}
