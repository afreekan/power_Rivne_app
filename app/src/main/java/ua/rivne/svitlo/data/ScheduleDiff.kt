package ua.rivne.svitlo.data

/**
 * Різниця графіка для однієї черги: які інтервали додано/прибрано на сьогодні та завтра.
 */
data class QueueScheduleDiff(
    val queue: String,
    val todayAdded: List<TimeInterval> = emptyList(),
    val todayRemoved: List<TimeInterval> = emptyList(),
    val tomorrowAdded: List<TimeInterval> = emptyList(),
    val tomorrowRemoved: List<TimeInterval> = emptyList(),
    val tomorrowNewlyPublished: Boolean = false
) {
    val hasChanges: Boolean
        get() = todayAdded.isNotEmpty() || todayRemoved.isNotEmpty() ||
            tomorrowAdded.isNotEmpty() || tomorrowRemoved.isNotEmpty() ||
            tomorrowNewlyPublished

    fun describeTodayUa(): String = describeChanges(todayAdded, todayRemoved)

    fun describeTomorrowUa(): String = describeChanges(tomorrowAdded, tomorrowRemoved)
}

data class ScheduleDiff(
    val firstLoad: Boolean = false,
    val todayDateChanged: Boolean = false,
    val tomorrowNewlyPublished: Boolean = false,
    val queueDiffs: List<QueueScheduleDiff> = emptyList()
) {
    val hasChanges: Boolean
        get() = !firstLoad && (todayDateChanged || tomorrowNewlyPublished || queueDiffs.any { it.hasChanges })

    val changedQueues: List<String>
        get() = queueDiffs.filter { it.hasChanges }.map { it.queue }
}

data class ScheduleDiffMessage(
    val title: String,
    val text: String
)

private fun describeChanges(added: List<TimeInterval>, removed: List<TimeInterval>): String {
    val parts = buildList {
        added.forEach { add("+${formatDiffRange(it)}") }
        removed.forEach { add("-${formatDiffRange(it)}") }
    }
    return parts.joinToString(", ")
}

private fun formatDiffRange(interval: TimeInterval): String =
    "${TimeInterval.formatMinute(interval.startMinute)}–${TimeInterval.formatMinute(interval.endMinute)}"

private fun formatIntervalsList(intervals: List<TimeInterval>): String =
    intervals.joinToString(", ") { formatDiffRange(it) }

/**
 * Порівнює новий графік із попереднім збереженим станом.
 * [watchedQueues] — черги, зміни яких цікавлять користувача (обрана + улюблені).
 */
fun diffSchedulePayloads(
    previous: SchedulePayload?,
    current: SchedulePayload,
    watchedQueues: List<String> = ALL_QUEUES
): ScheduleDiff {
    if (previous == null) {
        return ScheduleDiff(firstLoad = true)
    }

    val queues = watchedQueues.filter { it in ALL_QUEUES }.distinct().ifEmpty { listOf(current.today.queues.keys.firstOrNull() ?: "1.1") }
    val todayDateChanged = previous.today.date != current.today.date
    val tomorrowNewlyPublished = current.tomorrow != null &&
        (previous.tomorrow == null || previous.tomorrow.date != current.tomorrow.date)

    val diffs = queues.map { queue ->
        val prevToday = if (todayDateChanged) emptyList() else mergeIntervals(previous.today.forQueue(queue))
        val currToday = mergeIntervals(current.today.forQueue(queue))
        val todayAdded = if (todayDateChanged) emptyList() else currToday.filter { it !in prevToday }
        val todayRemoved = if (todayDateChanged) emptyList() else prevToday.filter { it !in currToday }

        val currTomorrow = current.tomorrow?.let { mergeIntervals(it.forQueue(queue)) }.orEmpty()
        val prevTomorrow = if (tomorrowNewlyPublished) emptyList()
        else previous.tomorrow?.let { mergeIntervals(it.forQueue(queue)) }.orEmpty()
        val tomorrowAdded = currTomorrow.filter { it !in prevTomorrow }
        val tomorrowRemoved = prevTomorrow.filter { it !in currTomorrow }

        QueueScheduleDiff(
            queue = queue,
            todayAdded = todayAdded,
            todayRemoved = todayRemoved,
            tomorrowAdded = tomorrowAdded,
            tomorrowRemoved = tomorrowRemoved,
            tomorrowNewlyPublished = tomorrowNewlyPublished && currTomorrow.isNotEmpty()
        )
    }

    return ScheduleDiff(
        firstLoad = false,
        todayDateChanged = todayDateChanged,
        tomorrowNewlyPublished = tomorrowNewlyPublished,
        queueDiffs = diffs
    )
}

/**
 * Формує коротке українське повідомлення про зміни графіка для сповіщення.
 * Повертає null, якщо змін немає або це перше завантаження.
 */
fun formatScheduleDiffUa(diff: ScheduleDiff, primaryQueue: String? = null): ScheduleDiffMessage? {
    if (!diff.hasChanges) return null

    val ordered = diff.queueDiffs
        .filter { it.hasChanges }
        .sortedBy { if (it.queue == primaryQueue) 0 else 1 }

    val lines = mutableListOf<String>()
    var hasTodayOrTomorrowIntervalChanges = false

    if (diff.todayDateChanged) {
        lines.add("Опубліковано графік на новий день")
    }

    for (q in ordered) {
        val todayText = q.describeTodayUa()
        if (todayText.isNotEmpty()) {
            hasTodayOrTomorrowIntervalChanges = true
            lines.add("Графік для ${q.queue} змінився: $todayText")
        }
        val tomorrowText = q.describeTomorrowUa()
        if (tomorrowText.isNotEmpty() && !q.tomorrowNewlyPublished) {
            hasTodayOrTomorrowIntervalChanges = true
            lines.add("Графік на завтра для ${q.queue} змінився: $tomorrowText")
        }
    }

    if (diff.tomorrowNewlyPublished) {
        val withTomorrow = ordered.filter { it.tomorrowNewlyPublished }
        if (withTomorrow.isNotEmpty()) {
            hasTodayOrTomorrowIntervalChanges = true
            withTomorrow.take(3).forEach { q ->
                val intervals = q.tomorrowAdded.ifEmpty { q.tomorrowRemoved }
                if (intervals.isNotEmpty()) {
                    lines.add("Завтра, черга ${q.queue}: ${formatIntervalsList(intervals)}")
                }
            }
        }
    }

    val onlyTomorrowPublished = diff.tomorrowNewlyPublished &&
        ordered.none { it.describeTodayUa().isNotEmpty() || (!it.tomorrowNewlyPublished && it.describeTomorrowUa().isNotEmpty()) }

    val title = if (onlyTomorrowPublished) {
        "Опубліковано графік на завтра"
    } else {
        "Світло Рівне: графік змінився"
    }

    if (lines.isEmpty()) {
        lines.add(
            if (diff.tomorrowNewlyPublished) "Графік на завтра вже доступний у застосунку."
            else "Графік оновлено на офіційному сайті."
        )
    }

    val maxLines = 5
    val visible = if (lines.size > maxLines) {
        lines.take(maxLines - 1) + "…та ще ${lines.size - (maxLines - 1)} змін."
    } else {
        lines
    }

    // Якщо є лише повідомлення про публікацію завтра без інтервалів — не дублюємо заголовок.
    val finalText = if (!hasTodayOrTomorrowIntervalChanges && diff.tomorrowNewlyPublished) {
        "Графік на завтра вже доступний у застосунку."
    } else {
        visible.joinToString("\n")
    }

    return ScheduleDiffMessage(title = title, text = finalText)
}
