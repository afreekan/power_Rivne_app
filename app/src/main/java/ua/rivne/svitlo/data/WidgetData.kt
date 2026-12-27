package ua.rivne.svitlo.data

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val widgetDateFmt = DateTimeFormatter.ofPattern("dd.MM")

/**
 * Готовий знімок даних для домашнього віджета (компактного або широкого).
 * Обчислюється з локального кешу графіка, тому працює офлайн.
 */
data class WidgetSnapshot(
    val queue: String,
    val favoriteLabel: String?,
    val hasSchedule: Boolean,
    val isPowerOn: Boolean,
    val statusText: String,
    val nextChangeLabel: String,
    val nextChangeTime: String,
    val countdownText: String,
    val intervals: List<TimeInterval>,
    val timelineSlots: List<Boolean>,
    val currentHour: Int,
    val currentMinute: Int,
    val nearestIntervalsText: String,
    val updatedAt: String,
    val sourceLabel: String,
    val isFromCache: Boolean,
    val isDemo: Boolean
) {
    /** Наприклад: "Дім • 1.1" або "Черга 1.1". */
    val titleText: String
        get() = favoriteLabel?.takeIf { it.isNotBlank() }?.let { "$it • $queue" } ?: "Черга $queue"

    val hasCountdown: Boolean
        get() = countdownText.isNotBlank() && countdownText != "—"
}

private fun widgetRange(interval: TimeInterval): String =
    "${TimeInterval.formatMinute(interval.startMinute)}–${TimeInterval.formatMinute(interval.endMinute)}"

/**
 * 24 погодинні слоти (00:00–01:00 … 23:00–24:00): true — у цю годину є відключення.
 */
fun widgetTimelineSlots(intervals: List<TimeInterval>): List<Boolean> {
    val merged = mergeIntervals(intervals)
    return (0 until 24).map { hour ->
        val hourStart = hour * 60
        val hourEnd = hourStart + 60
        merged.any { it.startMinute < hourEnd && it.endMinute > hourStart }
    }
}

private fun emptySnapshot(
    queue: String,
    label: String?,
    now: LocalDateTime,
    statusText: String,
    nextChangeLabel: String,
    updatedAt: String,
    sourceLabel: String,
    isFromCache: Boolean,
    isDemo: Boolean
) = WidgetSnapshot(
    queue = queue,
    favoriteLabel = label,
    hasSchedule = false,
    isPowerOn = false,
    statusText = statusText,
    nextChangeLabel = nextChangeLabel,
    nextChangeTime = "—",
    countdownText = "—",
    intervals = emptyList(),
    timelineSlots = List(24) { false },
    currentHour = now.hour,
    currentMinute = currentMinuteOfDay(now),
    nearestIntervalsText = "Немає даних про графік",
    updatedAt = updatedAt,
    sourceLabel = sourceLabel,
    isFromCache = isFromCache,
    isDemo = isDemo
)

/**
 * Будує знімок для віджета обраної черги.
 */
fun buildWidgetSnapshot(
    payload: SchedulePayload?,
    queue: String,
    now: LocalDateTime,
    favoriteLabel: String? = null
): WidgetSnapshot {
    val safeQueue = if (queue in ALL_QUEUES) queue else "1.1"
    val cleanLabel = favoriteLabel?.trim()?.takeIf { it.isNotEmpty() }
    val nowMinute = currentMinuteOfDay(now)

    if (payload == null) {
        return emptySnapshot(
            queue = safeQueue,
            label = cleanLabel,
            now = now,
            statusText = "Немає даних",
            nextChangeLabel = "Графік ще не завантажено",
            updatedAt = "—",
            sourceLabel = "",
            isFromCache = false,
            isDemo = false
        )
    }

    if (payload.today.date != now.toLocalDate()) {
        return emptySnapshot(
            queue = safeQueue,
            label = cleanLabel,
            now = now,
            statusText = "Немає даних",
            nextChangeLabel = "Графік за ${payload.today.date.format(widgetDateFmt)} застарів — оновіть",
            updatedAt = payload.updatedAt,
            sourceLabel = payload.sourceLabel,
            isFromCache = payload.isFromCache,
            isDemo = payload.isDemo
        )
    }

    val intervals = mergeIntervals(payload.today.forQueue(safeQueue))
    val status = calculatePowerStatus(intervals, nowMinute)
    val slots = widgetTimelineSlots(intervals)
    val upcoming = intervals.filter { it.endMinute > nowMinute }.take(3)
    val nearestText = when {
        intervals.isEmpty() -> "Сьогодні без відключень"
        upcoming.isEmpty() -> "Відключень більше не заплановано"
        else -> "Найближчі: " + upcoming.joinToString(", ") { widgetRange(it) }
    }

    val statusText: String
    val isPowerOn: Boolean
    val nextChangeLabel: String
    val nextChangeTime: String
    val countdownText: String

    when (status) {
        is PowerStatus.PowerOff -> {
            statusText = "Світла немає"
            isPowerOn = false
            val end = status.currentOutage.endMinute
            nextChangeLabel = if (end >= 1440) {
                "Світло орієнтовно після 24:00"
            } else {
                "Світло орієнтовно о ${TimeInterval.formatMinute(end)}"
            }
            nextChangeTime = if (end >= 1440) "24:00" else TimeInterval.formatMinute(end)
            countdownText = formatCountdownMinutesUa(secondsUntilMinute(now, end.coerceAtMost(1440)))
        }

        is PowerStatus.PowerOn -> {
            statusText = "Світло є"
            isPowerOn = true
            val next = status.nextOutage
            if (next != null) {
                nextChangeLabel = "Відключення ${widgetRange(next)}"
                nextChangeTime = TimeInterval.formatMinute(next.startMinute)
                countdownText = formatCountdownMinutesUa(secondsUntilMinute(now, next.startMinute))
            } else {
                nextChangeLabel = if (intervals.isEmpty()) {
                    "Сьогодні без відключень"
                } else {
                    "Відключень більше не буде"
                }
                nextChangeTime = "—"
                countdownText = "—"
            }
        }
    }

    return WidgetSnapshot(
        queue = safeQueue,
        favoriteLabel = cleanLabel,
        hasSchedule = true,
        isPowerOn = isPowerOn,
        statusText = statusText,
        nextChangeLabel = nextChangeLabel,
        nextChangeTime = nextChangeTime,
        countdownText = countdownText,
        intervals = intervals,
        timelineSlots = slots,
        currentHour = now.hour,
        currentMinute = nowMinute,
        nearestIntervalsText = nearestText,
        updatedAt = payload.updatedAt,
        sourceLabel = payload.sourceLabel,
        isFromCache = payload.isFromCache,
        isDemo = payload.isDemo
    )
}
