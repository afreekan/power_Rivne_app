package ua.rivne.svitlo.data

import java.time.DayOfWeek
import java.time.LocalDate

data class DayOutageStat(
    val date: LocalDate,
    val offMinutes: Int,
    val hasSchedule: Boolean
)

data class WeeklyOutageStats(
    val days: List<DayOutageStat>,
    val todayMinutes: Int,
    val weekMinutes: Int,
    val daysWithData: Int
) {
    val todayText: String get() = formatHoursUa(todayMinutes)
    val weekText: String get() = formatHoursUa(weekMinutes)
    val hasAnyData: Boolean get() = daysWithData > 0
}

fun dayShortLabel(date: LocalDate): String = when (date.dayOfWeek) {
    DayOfWeek.MONDAY -> "Пн"
    DayOfWeek.TUESDAY -> "Вт"
    DayOfWeek.WEDNESDAY -> "Ср"
    DayOfWeek.THURSDAY -> "Чт"
    DayOfWeek.FRIDAY -> "Пт"
    DayOfWeek.SATURDAY -> "Сб"
    DayOfWeek.SUNDAY -> "Нд"
}

fun formatHoursUa(minutes: Int): String {
    val safe = minutes.coerceAtLeast(0)
    val h = safe / 60
    val m = safe % 60
    return when {
        h > 0 && m > 0 -> "$h год $m хв"
        h > 0 -> "$h год"
        else -> "$m хв"
    }
}

/**
 * Обчислює статистику відключень для черги за останні 7 днів (включно з сьогодні).
 * [history] — мапа: дата -> (черга -> інтервали відключень за графіком).
 */
fun calculateWeeklyStats(
    history: Map<LocalDate, Map<String, List<TimeInterval>>>,
    queue: String,
    today: LocalDate
): WeeklyOutageStats {
    val days = (6 downTo 0).map { offset ->
        val date = today.minusDays(offset.toLong())
        val dayMap = history[date]
        val hasSchedule = dayMap != null && dayMap.containsKey(queue)
        val offMinutes = dayMap?.get(queue)
            ?.let { mergeIntervals(it).sumOf { interval -> interval.durationMinutes } }
            ?: 0
        DayOutageStat(date = date, offMinutes = offMinutes, hasSchedule = hasSchedule)
    }
    return WeeklyOutageStats(
        days = days,
        todayMinutes = days.last().offMinutes,
        weekMinutes = days.sumOf { it.offMinutes },
        daysWithData = days.count { it.hasSchedule }
    )
}

/**
 * Залишає в історії лише 7 днів (від today-6 до today) та завтрашній день,
 * який уже міг бути опублікований і незабаром стане «сьогодні».
 */
fun pruneHistory(
    history: Map<LocalDate, Map<String, List<TimeInterval>>>,
    today: LocalDate,
    keepDays: Int = 7
): Map<LocalDate, Map<String, List<TimeInterval>>> {
    val safeKeep = keepDays.coerceAtLeast(1)
    val from = today.minusDays((safeKeep - 1).toLong())
    val to = today.plusDays(1)
    return history.filterKeys { it in from..to }
}

/**
 * Додає графік із payload (сьогодні та завтра) до історії й повертає нову мапу.
 */
fun mergePayloadIntoHistory(
    history: Map<LocalDate, Map<String, List<TimeInterval>>>,
    payload: SchedulePayload,
    today: LocalDate
): Map<LocalDate, Map<String, List<TimeInterval>>> {
    if (payload.isDemo) return pruneHistory(history, today)
    val updated = history.toMutableMap()
    val todayQueues = payload.today.queues.mapValues { mergeIntervals(it.value) }
    updated[payload.today.date] = todayQueues
    payload.tomorrow?.let { tomorrow ->
        updated[tomorrow.date] = tomorrow.queues.mapValues { mergeIntervals(it.value) }
    }
    return pruneHistory(updated, today)
}
