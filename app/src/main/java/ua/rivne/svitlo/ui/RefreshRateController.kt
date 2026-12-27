package ua.rivne.svitlo.ui

import android.content.Context
import android.view.Window
import android.view.WindowManager
import ua.rivne.svitlo.data.SmoothnessMode
import kotlin.math.abs

/**
 * Спрощена інформація про режим екрана для тестованої логіки вибору.
 */
data class DisplayModeInfo(
    val id: Int,
    val width: Int,
    val height: Int,
    val refreshRate: Float
)

/**
 * Вибирає найкращий режим екрана:
 * - AUTO: максимальна частота оновлення (90/120 Гц+), за рівної частоти — вища роздільність;
 * - BATTERY_60: режим, найближчий до 60 Гц (зазвичай саме 60 Гц).
 */
fun selectBestDisplayMode(modes: List<DisplayModeInfo>, mode: SmoothnessMode): DisplayModeInfo? {
    if (modes.isEmpty()) return null
    return when (mode) {
        SmoothnessMode.AUTO -> modes
            .filter { it.refreshRate >= 60f }
            .ifEmpty { modes }
            .maxWithOrNull(
                compareBy<DisplayModeInfo> { it.refreshRate }
                    .thenBy { it.width.toLong() * it.height.toLong() }
                    .thenBy { -it.id }
            )

        SmoothnessMode.BATTERY_60 -> {
            val exact60 = modes.filter { it.refreshRate in 55f..65f }
            val pool = exact60
                .ifEmpty { modes.filter { it.refreshRate <= 60f } }
                .ifEmpty { modes }
            pool.minWithOrNull(
                compareBy<DisplayModeInfo> { abs(it.refreshRate - 60f) }
                    .thenByDescending { it.width.toLong() * it.height.toLong() }
            )
        }
    }
}

/**
 * Керує частотою оновлення екрана для вікна застосунку.
 * Використовує стандартний WindowManager.LayoutParams.preferredDisplayModeId,
 * не змінює системні налаштування й не утримує підвищену частоту, коли застосунок згорнуто.
 */
object RefreshRateController {

    @Suppress("DEPRECATION")
    private fun modesOf(context: Context): List<DisplayModeInfo> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return emptyList()
        return try {
            wm.defaultDisplay.supportedModes.map {
                DisplayModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Suppress("DEPRECATION")
    private fun modesOf(window: Window): List<DisplayModeInfo> {
        val display = window.decorView.display
            ?: (window.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
            ?: return emptyList()
        return try {
            display.supportedModes.map {
                DisplayModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun apply(window: Window, mode: SmoothnessMode) {
        val best = selectBestDisplayMode(modesOf(window), mode) ?: return
        try {
            val attrs = window.attributes
            if (attrs.preferredDisplayModeId != best.id || attrs.preferredRefreshRate != best.refreshRate) {
                attrs.preferredDisplayModeId = best.id
                attrs.preferredRefreshRate = best.refreshRate
                window.attributes = attrs
            }
        } catch (_: Exception) {
            // Деякі виробничі прошивки можуть не підтримувати зміну режиму для вікна.
        }
    }

    /**
     * Повертає системний режим за замовчуванням (викликається, коли застосунок іде у фон).
     */
    fun release(window: Window) {
        try {
            val attrs = window.attributes
            if (attrs.preferredDisplayModeId != 0 || attrs.preferredRefreshRate != 0f) {
                attrs.preferredDisplayModeId = 0
                attrs.preferredRefreshRate = 0f
                window.attributes = attrs
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    fun displaySummary(context: Context): String {
        val modes = modesOf(context)
        if (modes.isEmpty()) return ""
        val maxRate = modes.maxOf { it.refreshRate }
        val current = try {
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.refreshRate ?: 0f
        } catch (_: Exception) {
            0f
        }
        val maxInt = maxRate.toInt()
        val curInt = current.toInt()
        return if (maxInt > 60) {
            "Екран підтримує до $maxInt Гц (зараз ~$curInt Гц)"
        } else {
            "Екран: до $maxInt Гц"
        }
    }
}
