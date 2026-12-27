package ua.rivne.svitlo.data

import android.content.Context

data class WidgetConfig(
    val queue: String,
    val label: String?
)

/**
 * Зберігає прив'язку кожного екземпляра віджета до черги/улюбленої адреси.
 * Використовує ті самі SharedPreferences, що й основний застосунок.
 */
object WidgetPrefs {
    private const val PREFS_NAME = "svitlo_rivne_prefs"
    private const val KEY_QUEUE_PREFIX = "widget_queue_"
    private const val KEY_LABEL_PREFIX = "widget_label_"
    private const val KEY_REFRESHING = "widget_refreshing"
    private const val KEY_SELECTED_QUEUE = "selected_queue"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getConfig(context: Context, widgetId: Int): WidgetConfig {
        val p = prefs(context)
        val queue = p.getString(KEY_QUEUE_PREFIX + widgetId, null)?.takeIf { it in ALL_QUEUES }
            ?: p.getString(KEY_SELECTED_QUEUE, "1.1")?.takeIf { it in ALL_QUEUES }
            ?: "1.1"
        val label = p.getString(KEY_LABEL_PREFIX + widgetId, null)?.trim()?.takeIf { it.isNotEmpty() }
        return WidgetConfig(queue = queue, label = label)
    }

    fun setConfig(context: Context, widgetId: Int, queue: String, label: String?) {
        val safeQueue = if (queue in ALL_QUEUES) queue else "1.1"
        val cleanLabel = label?.trim()?.take(24)?.takeIf { it.isNotEmpty() }.orEmpty()
        prefs(context).edit()
            .putString(KEY_QUEUE_PREFIX + widgetId, safeQueue)
            .putString(KEY_LABEL_PREFIX + widgetId, cleanLabel)
            .apply()
    }

    fun removeConfig(context: Context, widgetId: Int) {
        prefs(context).edit()
            .remove(KEY_QUEUE_PREFIX + widgetId)
            .remove(KEY_LABEL_PREFIX + widgetId)
            .apply()
    }

    fun isRefreshing(context: Context): Boolean = prefs(context).getBoolean(KEY_REFRESHING, false)

    fun setRefreshing(context: Context, refreshing: Boolean) {
        prefs(context).edit().putBoolean(KEY_REFRESHING, refreshing).apply()
    }
}
