package ua.rivne.svitlo.data

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val shareDateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private fun compactRange(interval: TimeInterval): String =
    "${TimeInterval.formatMinute(interval.startMinute)}–${TimeInterval.formatMinute(interval.endMinute)}"

/**
 * Формує охайний текст графіка для надсилання в Telegram/Viber/сімейний чат.
 * Містить чергу, дату, перелік інтервалів, загальний час без світла та час оновлення.
 */
fun buildShareText(
    payload: SchedulePayload?,
    queue: String,
    tab: DayTab,
    favoriteLabel: String? = null,
    now: LocalDateTime = nowInKyiv()
): String {
    val safeQueue = if (queue in ALL_QUEUES) queue else "1.1"
    val header = buildString {
        append("⚡ Світло Рівне — графік відключень\n")
        append("Черга ").append(safeQueue)
        favoriteLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" (").append(it).append(")") }
    }

    if (payload == null) {
        return "$header\nГрафік ще не завантажено. Оновіть дані в застосунку «Світло Рівне»."
    }

    val day: DaySchedule? = if (tab == DayTab.TODAY) payload.today else payload.tomorrow
    val date = day?.date ?: payload.today.date.plusDays(1)
    val dayLabel = if (tab == DayTab.TODAY) "сьогодні" else "завтра"

    val lines = mutableListOf<String>()
    lines.add(header)
    lines.add("$dayLabel, ${date.format(shareDateFmt)}")

    if (day == null) {
        lines.add("Графік на завтра ще не опубліковано.")
    } else {
        val merged = mergeIntervals(day.forQueue(safeQueue))
        val total = merged.sumOf { it.durationMinutes }
        if (merged.isEmpty()) {
            lines.add("Відключень не заплановано.")
            lines.add("Разом без світла: 0 хв")
        } else {
            lines.add("Без світла:")
            merged.forEach { interval ->
                lines.add("• ${compactRange(interval)} (${interval.formatDuration()})")
            }
            lines.add("Разом без світла: ${formatMinutesUa(total)}")
        }
    }

    val source = payload.sourceLabel
        .takeIf { it.isNotBlank() && !payload.isDemo }
        ?.let { " • $it" }
        .orEmpty()
    lines.add("Оновлено: ${payload.updatedAt}$source")
    if (payload.isDemo) lines.add("(демо-дані, не є офіційним графіком)")

    return lines.joinToString("\n")
}

/**
 * Короткий текст для кнопки «Поділитися» в нагадуванні про відключення.
 */
fun buildReminderShareText(
    queue: String,
    startMinute: Int,
    endMinute: Int,
    updatedAt: String? = null
): String {
    val range = "${TimeInterval.formatMinute(startMinute)}–${TimeInterval.formatMinute(endMinute)}"
    return buildString {
        append("⚡ Світло Рівне — черга ").append(queue).append('\n')
        append("Відключення сьогодні: ").append(range)
        if (!updatedAt.isNullOrBlank()) {
            append('\n').append("Оновлено: ").append(updatedAt)
        }
    }
}
