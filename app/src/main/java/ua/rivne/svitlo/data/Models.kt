package ua.rivne.svitlo.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

val ALL_QUEUES = listOf(
    "1.1", "1.2",
    "2.1", "2.2",
    "3.1", "3.2",
    "4.1", "4.2",
    "5.1", "5.2",
    "6.1", "6.2"
)

fun kyivZone(): ZoneId = try {
    ZoneId.of("Europe/Kyiv")
} catch (_: Exception) {
    ZoneId.of("Europe/Kiev")
}

fun nowInKyiv(): LocalDateTime = LocalDateTime.now(kyivZone())

enum class DayTab(val title: String) {
    TODAY("Сьогодні"),
    TOMORROW("Завтра")
}

enum class DataSourceType(val id: String, val label: String) {
    OFFICIAL_SITE("official", "Офіційний сайт Рівнеобленерго"),
    OE_MIRROR("mirror", "Дзеркало OE_OUTAGE_DATA (GitHub)"),
    CUSTOM_JSON("json", "Власний JSON / OE_OUTAGE_DATA"),
    DEMO("demo", "Демо-режим (тестові дані)");

    companion object {
        fun fromId(id: String?): DataSourceType =
            entries.firstOrNull { it.id == id } ?: OFFICIAL_SITE
    }
}

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "Системна"),
    LIGHT("light", "Світла"),
    DARK("dark", "Темна");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class SmoothnessMode(val id: String, val label: String, val description: String) {
    AUTO(
        "auto",
        "Авто (до 120 Гц)",
        "Максимальна частота оновлення екрана (90/120 Гц), поки застосунок відкритий. Після згортання система повертає звичайний режим."
    ),
    BATTERY_60(
        "battery60",
        "Економія батареї (60 Гц)",
        "Обмежити частоту оновлення екрана до 60 Гц, щоб заощадити заряд під час відключень."
    );

    companion object {
        fun fromId(id: String?): SmoothnessMode =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class MonitorInterval(val minutes: Int, val label: String) {
    OFF(0, "Вимкнено"),
    MIN30(30, "Кожні 30 хв"),
    MIN60(60, "Щогодини"),
    MIN120(120, "Кожні 2 години");

    val isEnabled: Boolean get() = minutes > 0

    companion object {
        fun fromMinutes(value: Int): MonitorInterval =
            entries.firstOrNull { it.minutes == value } ?: MIN60
    }
}

data class FavoriteQueue(
    val label: String,
    val queue: String
)

data class InfoLink(
    val title: String,
    val url: String
)

data class ExtraInfo(
    val addressDirectoryLinks: List<InfoLink> = emptyList(),
    val gavLinks: List<InfoLink> = emptyList(),
    val plannedWorksLinks: List<InfoLink> = emptyList()
) {
    val isEmpty: Boolean
        get() = addressDirectoryLinks.isEmpty() && gavLinks.isEmpty() && plannedWorksLinks.isEmpty()
}

data class TimeInterval(
    val startMinute: Int, // 0..1440
    val endMinute: Int    // 0..1440
) {
    val durationMinutes: Int get() = (endMinute - startMinute).coerceAtLeast(0)

    fun contains(minute: Int): Boolean = minute in startMinute until endMinute

    fun formatRange(): String = "${formatMinute(startMinute)} – ${formatMinute(endMinute)}"

    fun formatDuration(): String = formatMinutesUa(durationMinutes)

    companion object {
        fun formatMinute(totalMinutes: Int): String {
            val clamped = totalMinutes.coerceIn(0, 1440)
            val h = clamped / 60
            val m = clamped % 60
            return "%02d:%02d".format(h, m)
        }
    }
}

fun formatMinutesUa(totalMinutes: Int): String {
    val safe = totalMinutes.coerceAtLeast(0)
    val h = safe / 60
    val m = safe % 60
    return when {
        h > 0 && m > 0 -> "$h год $m хв"
        h > 0 -> "$h год"
        else -> "$m хв"
    }
}

/**
 * Форматує зворотний відлік у секундах українською: "2 год 15 хв 08 с".
 */
fun formatCountdownUa(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return buildString {
        if (h > 0) append(h).append(" год ")
        if (h > 0 || m > 0) append(m).append(" хв ")
        append("%02d с".format(Locale.US, s))
    }.trim()
}

/**
 * Короткий відлік у хвилинах (округлення вгору) для віджетів: "2 год 15 хв".
 */
fun formatCountdownMinutesUa(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    if (safe == 0) return "0 хв"
    return formatMinutesUa((safe + 59) / 60)
}

fun mergeIntervals(intervals: List<TimeInterval>): List<TimeInterval> {
    val valid = intervals
        .filter { it.endMinute > it.startMinute }
        .map { TimeInterval(it.startMinute.coerceIn(0, 1440), it.endMinute.coerceIn(0, 1440)) }
        .sortedBy { it.startMinute }

    if (valid.isEmpty()) return emptyList()
    val result = mutableListOf(valid.first())
    for (i in 1 until valid.size) {
        val current = valid[i]
        val last = result.last()
        if (current.startMinute <= last.endMinute) {
            result[result.lastIndex] = TimeInterval(last.startMinute, maxOf(last.endMinute, current.endMinute))
        } else {
            result.add(current)
        }
    }
    return result
}

data class DaySchedule(
    val date: LocalDate,
    val queues: Map<String, List<TimeInterval>>
) {
    fun forQueue(queue: String): List<TimeInterval> = queues[queue].orEmpty()
}

data class SchedulePayload(
    val today: DaySchedule,
    val tomorrow: DaySchedule?,
    val updatedAt: String,
    val sourceLabel: String,
    val isDemo: Boolean = false,
    val isFromCache: Boolean = false,
    val notice: String? = null,
    val extraInfo: ExtraInfo = ExtraInfo(),
    val fingerprint: String = ""
)

sealed interface PowerStatus {
    data class PowerOn(
        val nextOutage: TimeInterval?,
        val minutesUntilOutage: Int?
    ) : PowerStatus

    data class PowerOff(
        val currentOutage: TimeInterval,
        val minutesUntilRestore: Int
    ) : PowerStatus
}

fun calculatePowerStatus(intervals: List<TimeInterval>, nowMinute: Int): PowerStatus {
    val sorted = mergeIntervals(intervals)
    val current = sorted.firstOrNull { it.contains(nowMinute) }
    if (current != null) {
        return PowerStatus.PowerOff(
            currentOutage = current,
            minutesUntilRestore = (current.endMinute - nowMinute).coerceAtLeast(1)
        )
    }
    val next = sorted.firstOrNull { it.startMinute > nowMinute }
    return PowerStatus.PowerOn(
        nextOutage = next,
        minutesUntilOutage = next?.let { (it.startMinute - nowMinute).coerceAtLeast(1) }
    )
}

fun currentMinuteOfDay(now: LocalDateTime): Int = now.hour * 60 + now.minute

/**
 * Скільки секунд залишилося до вказаної хвилини доби (0..1440).
 */
fun secondsUntilMinute(now: LocalDateTime, targetMinute: Int): Int {
    val targetSeconds = targetMinute.coerceIn(0, 1440) * 60
    val nowSeconds = now.hour * 3600 + now.minute * 60 + now.second
    return (targetSeconds - nowSeconds).coerceAtLeast(0)
}

/**
 * Стабільний відбиток графіка для виявлення змін/публікації нового розкладу.
 */
fun scheduleFingerprint(today: DaySchedule, tomorrow: DaySchedule?): String = buildString {
    append("T:").append(today.date).append(';')
    for (queue in ALL_QUEUES) {
        append(queue).append('=')
        today.forQueue(queue).forEach { append(it.startMinute).append('-').append(it.endMinute).append(',') }
        append(';')
    }
    append("|N:")
    if (tomorrow == null) {
        append("none")
    } else {
        append(tomorrow.date).append(';')
        for (queue in ALL_QUEUES) {
            append(queue).append('=')
            tomorrow.forQueue(queue).forEach { append(it.startMinute).append('-').append(it.endMinute).append(',') }
            append(';')
        }
    }
}
