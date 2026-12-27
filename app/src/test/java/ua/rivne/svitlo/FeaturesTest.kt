package ua.rivne.svitlo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.rivne.svitlo.data.DaySchedule
import ua.rivne.svitlo.data.DayTab
import ua.rivne.svitlo.data.FavoriteQueue
import ua.rivne.svitlo.data.MonitorInterval
import ua.rivne.svitlo.data.SchedulePayload
import ua.rivne.svitlo.data.SmoothnessMode
import ua.rivne.svitlo.data.TimeInterval
import ua.rivne.svitlo.data.buildFavoritesSummary
import ua.rivne.svitlo.data.buildShareText
import ua.rivne.svitlo.data.buildWidgetSnapshot
import ua.rivne.svitlo.data.calculateWeeklyStats
import ua.rivne.svitlo.data.diffSchedulePayloads
import ua.rivne.svitlo.data.formatCountdownMinutesUa
import ua.rivne.svitlo.data.formatHoursUa
import ua.rivne.svitlo.data.formatScheduleDiffUa
import ua.rivne.svitlo.data.mergePayloadIntoHistory
import ua.rivne.svitlo.data.pruneHistory
import ua.rivne.svitlo.data.widgetTimelineSlots
import ua.rivne.svitlo.notifications.OutageNotifications
import ua.rivne.svitlo.ui.DisplayModeInfo
import ua.rivne.svitlo.ui.selectBestDisplayMode
import java.time.LocalDate
import java.time.LocalDateTime

class FeaturesTest {

    private val day1 = LocalDate.of(2026, 12, 21)
    private val day2 = LocalDate.of(2026, 12, 22)

    private fun payload(
        todayQueues: Map<String, List<TimeInterval>> = mapOf("1.1" to listOf(TimeInterval(18 * 60, 20 * 60))),
        tomorrowQueues: Map<String, List<TimeInterval>>? = null,
        todayDate: LocalDate = day1,
        updatedAt: String = "21.12.2026 11:30",
        isDemo: Boolean = false,
        isFromCache: Boolean = false
    ): SchedulePayload = SchedulePayload(
        today = DaySchedule(todayDate, todayQueues),
        tomorrow = tomorrowQueues?.let { DaySchedule(todayDate.plusDays(1), it) },
        updatedAt = updatedAt,
        sourceLabel = "roe.vsei.ua",
        isDemo = isDemo,
        isFromCache = isFromCache
    )

    // ---------------------------------------------------------------------
    // 1. Різниця графіків (diff)
    // ---------------------------------------------------------------------

    @Test
    fun diff_firstLoad_hasNoChanges() {
        val current = payload()
        val diff = diffSchedulePayloads(null, current, listOf("1.1"))
        assertTrue(diff.firstLoad)
        assertFalse(diff.hasChanges)
        assertNull(formatScheduleDiffUa(diff, "1.1"))
    }

    @Test
    fun diff_addedInterval_formatsUkrainianMessage() {
        val previous = payload(todayQueues = mapOf("1.1" to emptyList()))
        val current = payload(todayQueues = mapOf("1.1" to listOf(TimeInterval(18 * 60, 20 * 60))))
        val diff = diffSchedulePayloads(previous, current, listOf("1.1"))
        assertTrue(diff.hasChanges)
        assertEquals(listOf("1.1"), diff.changedQueues)
        val message = formatScheduleDiffUa(diff, "1.1")
        assertNotNull(message)
        assertEquals("Світло Рівне: графік змінився", message!!.title)
        assertEquals("Графік для 1.1 змінився: +18:00–20:00", message.text)
    }

    @Test
    fun diff_removedAndAddedIntervals() {
        val previous = payload(todayQueues = mapOf("1.1" to listOf(TimeInterval(10 * 60, 12 * 60), TimeInterval(16 * 60, 18 * 60))))
        val current = payload(todayQueues = mapOf("1.1" to listOf(TimeInterval(16 * 60, 18 * 60), TimeInterval(20 * 60, 22 * 60))))
        val diff = diffSchedulePayloads(previous, current, listOf("1.1"))
        val message = formatScheduleDiffUa(diff, "1.1")!!
        assertTrue(message.text.contains("+20:00–22:00"))
        assertTrue(message.text.contains("-10:00–12:00"))
    }

    @Test
    fun diff_unchanged_returnsNullMessage() {
        val previous = payload()
        val current = payload()
        val diff = diffSchedulePayloads(previous, current, listOf("1.1"))
        assertFalse(diff.hasChanges)
        assertNull(formatScheduleDiffUa(diff, "1.1"))
    }

    @Test
    fun diff_watchedQueues_onlyReportedQueues() {
        val previous = payload(todayQueues = mapOf("1.1" to emptyList(), "2.1" to emptyList()))
        val current = payload(
            todayQueues = mapOf(
                "1.1" to emptyList(),
                "2.1" to listOf(TimeInterval(8 * 60, 9 * 60))
            )
        )
        // Черга 2.1 не в списку спостережуваних — змін немає.
        assertFalse(diffSchedulePayloads(previous, current, listOf("1.1")).hasChanges)
        // Черга 2.1 спостерігається — зміна є.
        val watched = diffSchedulePayloads(previous, current, listOf("1.1", "2.1"))
        assertEquals(listOf("2.1"), watched.changedQueues)
    }

    @Test
    fun diff_tomorrowNewlyPublished() {
        val previous = payload(tomorrowQueues = null)
        val current = payload(tomorrowQueues = mapOf("1.1" to listOf(TimeInterval(14 * 60, 16 * 60))))
        val diff = diffSchedulePayloads(previous, current, listOf("1.1"))
        assertTrue(diff.hasChanges)
        assertTrue(diff.tomorrowNewlyPublished)
        val message = formatScheduleDiffUa(diff, "1.1")!!
        assertEquals("Опубліковано графік на завтра", message.title)
        assertTrue(message.text.contains("Завтра, черга 1.1: 14:00–16:00"))
    }

    @Test
    fun diff_tomorrowNewlyPublished_emptyTomorrowNoChange() {
        val previous = payload(tomorrowQueues = null)
        val current = payload(tomorrowQueues = mapOf("1.1" to emptyList()))
        val diff = diffSchedulePayloads(previous, current, listOf("1.1"))
        // Порожній графік на завтра не вважаємо інтервальною зміною для черги.
        assertFalse(diff.queueDiffs.any { it.hasChanges })
        val message = formatScheduleDiffUa(diff, "1.1")
        assertNotNull(message)
        assertEquals("Опубліковано графік на завтра", message!!.title)
        assertEquals("Графік на завтра вже доступний у застосунку.", message.text)
    }

    // ---------------------------------------------------------------------
    // 2. Текст для «Поділитися»
    // ---------------------------------------------------------------------

    @Test
    fun shareText_containsQueueDateIntervalsTotalAndUpdatedAt() {
        val data = payload(
            todayQueues = mapOf("1.1" to listOf(TimeInterval(18 * 60, 20 * 60), TimeInterval(8 * 60, 9 * 60 + 30))),
            updatedAt = "21.12.2026 11:30"
        )
        val text = buildShareText(data, "1.1", DayTab.TODAY, "Дім", LocalDateTime.of(2026, 12, 21, 12, 0))
        assertTrue(text.contains("Черга 1.1 (Дім)"))
        assertTrue(text.contains("сьогодні, 21.12.2026"))
        assertTrue(text.contains("• 08:00–09:30 (1 год 30 хв)"))
        assertTrue(text.contains("• 18:00–20:00 (2 год)"))
        assertTrue(text.contains("Разом без світла: 3 год 30 хв"))
        assertTrue(text.contains("Оновлено: 21.12.2026 11:30"))
    }

    @Test
    fun shareText_tomorrowNotPublished() {
        val data = payload(tomorrowQueues = null)
        val text = buildShareText(data, "2.1", DayTab.TOMORROW, null, LocalDateTime.of(2026, 12, 21, 12, 0))
        assertTrue(text.contains("Черга 2.1"))
        assertFalse(text.contains("(Дім)"))
        assertTrue(text.contains("завтра, 22.12.2026"))
        assertTrue(text.contains("Графік на завтра ще не опубліковано."))
    }

    @Test
    fun shareText_noIntervalsAndNullPayload() {
        val noOutage = payload(todayQueues = mapOf("1.1" to emptyList()))
        val text = buildShareText(noOutage, "1.1", DayTab.TODAY, null, LocalDateTime.of(2026, 12, 21, 12, 0))
        assertTrue(text.contains("Відключень не заплановано."))
        assertTrue(text.contains("Разом без світла: 0 хв"))

        val nullText = buildShareText(null, "1.1", DayTab.TODAY, null, LocalDateTime.of(2026, 12, 21, 12, 0))
        assertTrue(nullText.contains("Графік ще не завантажено"))
    }

    @Test
    fun reminderTip_mentionsPhoneAndPowerBank() {
        assertTrue(OutageNotifications.REMINDER_TIP.contains("заряд телефону"))
        assertTrue(OutageNotifications.REMINDER_TIP.contains("павербанка"))
    }

    // ---------------------------------------------------------------------
    // 3. Тижнева статистика
    // ---------------------------------------------------------------------

    @Test
    fun weeklyStats_countsMergedIntervalsAndDays() {
        val history = mapOf(
            day1.minusDays(2) to mapOf("1.1" to listOf(TimeInterval(10 * 60, 12 * 60))),
            day1.minusDays(1) to mapOf("1.1" to listOf(TimeInterval(8 * 60, 9 * 60), TimeInterval(8 * 60 + 30, 10 * 60))),
            day1 to mapOf("1.1" to listOf(TimeInterval(18 * 60, 20 * 60))),
            // Старіший за 7 днів запис не враховується.
            day1.minusDays(8) to mapOf("1.1" to listOf(TimeInterval(0, 600)))
        )
        val stats = calculateWeeklyStats(history, "1.1", day1)
        assertEquals(7, stats.days.size)
        assertEquals(day1, stats.days.last().date)
        assertEquals(120, stats.todayMinutes)
        assertEquals(120 + 120 + 120, stats.weekMinutes)
        assertEquals(3, stats.daysWithData)
        assertTrue(stats.hasAnyData)
        assertEquals("2 год", stats.todayText)
        assertEquals("6 год", stats.weekText)
    }

    @Test
    fun weeklyStats_emptyHistory() {
        val stats = calculateWeeklyStats(emptyMap(), "1.1", day1)
        assertEquals(0, stats.weekMinutes)
        assertEquals(0, stats.daysWithData)
        assertFalse(stats.hasAnyData)
        assertEquals("0 хв", stats.todayText)
    }

    @Test
    fun history_mergeAndPrune() {
        val oldDate = day1.minusDays(10)
        val initial = mapOf(oldDate to mapOf("1.1" to listOf(TimeInterval(60, 120))))
        val data = payload(
            todayQueues = mapOf("1.1" to listOf(TimeInterval(18 * 60, 20 * 60))),
            tomorrowQueues = mapOf("1.1" to listOf(TimeInterval(14 * 60, 16 * 60)))
        )
        val merged = mergePayloadIntoHistory(initial, data, day1)
        assertFalse(merged.containsKey(oldDate))
        assertEquals(2, merged.size)
        assertEquals(listOf(TimeInterval(18 * 60, 20 * 60)), merged[day1]?.get("1.1"))
        assertEquals(listOf(TimeInterval(14 * 60, 16 * 60)), merged[day2]?.get("1.1"))

        // Демо-дані не записуються.
        val demo = payload(isDemo = true)
        val afterDemo = mergePayloadIntoHistory(merged, demo, day1)
        assertEquals(merged, afterDemo)

        // prune залишає 7 днів + завтра.
        val pruned = pruneHistory(merged, day1)
        assertTrue(pruned.containsKey(day1))
        assertTrue(pruned.containsKey(day2))
        assertFalse(pruned.containsKey(day1.minusDays(7)))
    }

    @Test
    fun formatHoursUa_variants() {
        assertEquals("0 хв", formatHoursUa(0))
        assertEquals("45 хв", formatHoursUa(45))
        assertEquals("2 год", formatHoursUa(120))
        assertEquals("2 год 15 хв", formatHoursUa(135))
    }

    // ---------------------------------------------------------------------
    // 4. Дані для віджетів
    // ---------------------------------------------------------------------

    @Test
    fun widget_powerOnBeforeOutage() {
        val data = payload(todayQueues = mapOf("1.1" to listOf(TimeInterval(18 * 60, 20 * 60))))
        val snapshot = buildWidgetSnapshot(data, "1.1", LocalDateTime.of(2026, 12, 21, 15, 30), "Дім")
        assertTrue(snapshot.hasSchedule)
        assertTrue(snapshot.isPowerOn)
        assertEquals("Світло є", snapshot.statusText)
        assertEquals("Дім • 1.1", snapshot.titleText)
        assertEquals("18:00", snapshot.nextChangeTime)
        assertEquals("Відключення 18:00–20:00", snapshot.nextChangeLabel)
        // 15:30 → 18:00 = 2 год 30 хв
        assertEquals("2 год 30 хв", snapshot.countdownText)
        assertEquals("Найближчі: 18:00–20:00", snapshot.nearestIntervalsText)
        assertTrue(snapshot.timelineSlots[18])
        assertTrue(snapshot.timelineSlots[19])
        assertFalse(snapshot.timelineSlots[17])
        assertFalse(snapshot.timelineSlots[20])
        assertEquals(15, snapshot.currentHour)
        assertEquals(24, snapshot.timelineSlots.size)
    }

    @Test
    fun widget_powerOffDuringOutage() {
        val data = payload(todayQueues = mapOf("1.1" to listOf(TimeInterval(18 * 60, 20 * 60))))
        val snapshot = buildWidgetSnapshot(data, "1.1", LocalDateTime.of(2026, 12, 21, 19, 10))
        assertTrue(snapshot.hasSchedule)
        assertFalse(snapshot.isPowerOn)
        assertEquals("Світла немає", snapshot.statusText)
        assertEquals("Черга 1.1", snapshot.titleText)
        assertEquals("20:00", snapshot.nextChangeTime)
        assertEquals("Світло орієнтовно о 20:00", snapshot.nextChangeLabel)
        // 19:10 → 20:00 = 50 хв
        assertEquals("50 хв", snapshot.countdownText)
        assertEquals("Найближчі: 18:00–20:00", snapshot.nearestIntervalsText)
    }

    @Test
    fun widget_noOutagesToday() {
        val data = payload(todayQueues = mapOf("1.1" to emptyList()))
        val snapshot = buildWidgetSnapshot(data, "1.1", LocalDateTime.of(2026, 12, 21, 12, 0))
        assertTrue(snapshot.isPowerOn)
        assertEquals("Сьогодні без відключень", snapshot.nextChangeLabel)
        assertEquals("—", snapshot.nextChangeTime)
        assertFalse(snapshot.hasCountdown)
        assertEquals("Сьогодні без відключень", snapshot.nearestIntervalsText)
        assertTrue(snapshot.timelineSlots.none { it })
    }

    @Test
    fun widget_nullStaleAndInvalidQueue() {
        val nullSnapshot = buildWidgetSnapshot(null, "1.1", LocalDateTime.of(2026, 12, 21, 12, 0))
        assertFalse(nullSnapshot.hasSchedule)
        assertEquals("Немає даних", nullSnapshot.statusText)
        assertEquals("—", nullSnapshot.countdownText)

        // Графік за 20.12, а «сьогодні» вже 21.12 — застарілий кеш.
        val stale = payload(todayDate = day1.minusDays(1))
        val staleSnapshot = buildWidgetSnapshot(stale, "1.1", LocalDateTime.of(2026, 12, 21, 12, 0))
        assertFalse(staleSnapshot.hasSchedule)
        assertTrue(staleSnapshot.nextChangeLabel.contains("застарів"))

        // Некоректна черга → безпечно повертаємось до 1.1.
        val invalid = buildWidgetSnapshot(payload(), "9.9", LocalDateTime.of(2026, 12, 21, 12, 0))
        assertEquals("1.1", invalid.queue)
        assertTrue(invalid.hasSchedule)
    }

    @Test
    fun widget_timelineSlots_coversPartialHours() {
        val slots = widgetTimelineSlots(
            listOf(TimeInterval(8 * 60 + 30, 10 * 60 + 15), TimeInterval(23 * 60, 24 * 60))
        )
        assertEquals(24, slots.size)
        assertTrue(slots[8])
        assertTrue(slots[9])
        assertTrue(slots[10])
        assertFalse(slots[7])
        assertFalse(slots[11])
        assertTrue(slots[23])
    }

    @Test
    fun countdownMinutes_roundsUp() {
        assertEquals("0 хв", formatCountdownMinutesUa(0))
        assertEquals("1 хв", formatCountdownMinutesUa(1))
        assertEquals("1 хв", formatCountdownMinutesUa(60))
        assertEquals("2 хв", formatCountdownMinutesUa(61))
        assertEquals("2 год 15 хв", formatCountdownMinutesUa(2 * 3600 + 15 * 60))
    }

    // ---------------------------------------------------------------------
    // 5. Зведення улюблених черг «Де зараз є світло»
    // ---------------------------------------------------------------------

    @Test
    fun favoritesSummary_showsOnOffAndNoData() {
        val favorites = listOf(
            FavoriteQueue("Дім", "1.1"),
            FavoriteQueue("Робота", "2.1"),
            FavoriteQueue("Дача", "3.1")
        )
        val data = payload(
            todayQueues = mapOf(
                "1.1" to listOf(TimeInterval(18 * 60, 20 * 60)),
                "2.1" to listOf(TimeInterval(8 * 60, 10 * 60)),
                "3.1" to emptyList()
            )
        )
        // 09:00: 1.1 — світло є (до відключення 9 год), 2.1 — світла немає (до 10:00 = 1 год), 3.1 — світло є весь день.
        val items = buildFavoritesSummary(favorites, data, 9 * 60)
        assertEquals(3, items.size)

        assertFalse(items[0].isOutageNow)
        assertEquals("Світло є", items[0].statusText)
        assertTrue(items[0].detailText.contains("До відключення: 9 год (18:00 – 20:00)"))

        assertTrue(items[1].isOutageNow)
        assertEquals("Світла немає", items[1].statusText)
        assertEquals("До появи світла: 1 год", items[1].detailText)

        assertFalse(items[2].isOutageNow)
        assertEquals("Світло є", items[2].statusText)
        assertEquals("Сьогодні без відключень", items[2].detailText)
    }

    @Test
    fun favoritesSummary_noPayload() {
        val items = buildFavoritesSummary(listOf(FavoriteQueue("Дім", "1.1")), null, 600)
        assertEquals(1, items.size)
        assertFalse(items[0].hasSchedule)
        assertEquals("Немає даних", items[0].statusText)
    }

    // ---------------------------------------------------------------------
    // 6. Вибір режиму частоти оновлення екрана
    // ---------------------------------------------------------------------

    private val displayModes = listOf(
        DisplayModeInfo(id = 1, width = 1080, height = 2400, refreshRate = 60f),
        DisplayModeInfo(id = 2, width = 1080, height = 2400, refreshRate = 90f),
        DisplayModeInfo(id = 3, width = 1080, height = 2400, refreshRate = 120f),
        DisplayModeInfo(id = 4, width = 720, height = 1600, refreshRate = 120f)
    )

    @Test
    fun displayMode_autoPicksHighestRefreshAndResolution() {
        val best = selectBestDisplayMode(displayModes, SmoothnessMode.AUTO)
        assertEquals(3, best?.id)
        assertEquals(120f, best?.refreshRate)
    }

    @Test
    fun displayMode_batteryPicks60() {
        val best = selectBestDisplayMode(displayModes, SmoothnessMode.BATTERY_60)
        assertEquals(1, best?.id)
        assertEquals(60f, best?.refreshRate)
    }

    @Test
    fun displayMode_edgeCases() {
        assertNull(selectBestDisplayMode(emptyList(), SmoothnessMode.AUTO))
        // Лише 120 Гц — у режимі економії все одно повертаємо наявний режим.
        val only120 = listOf(DisplayModeInfo(7, 1080, 2400, 120f))
        assertEquals(7, selectBestDisplayMode(only120, SmoothnessMode.BATTERY_60)?.id)
        // Лише 30 Гц — AUTO не має порожнього результату.
        val only30 = listOf(DisplayModeInfo(9, 1080, 2400, 30f))
        assertEquals(9, selectBestDisplayMode(only30, SmoothnessMode.AUTO)?.id)
        // 90 Гц без 60 Гц — економія обирає найближчий до 60.
        val ninety = listOf(DisplayModeInfo(10, 1080, 2400, 90f), DisplayModeInfo(11, 1080, 2400, 120f))
        assertEquals(10, selectBestDisplayMode(ninety, SmoothnessMode.BATTERY_60)?.id)
    }

    // ---------------------------------------------------------------------
    // 7. Налаштування: парсинг значень
    // ---------------------------------------------------------------------

    @Test
    fun settingsValues_parseSafely() {
        assertEquals(SmoothnessMode.AUTO, SmoothnessMode.fromId(null))
        assertEquals(SmoothnessMode.AUTO, SmoothnessMode.fromId("unknown"))
        assertEquals(SmoothnessMode.BATTERY_60, SmoothnessMode.fromId("battery60"))

        assertEquals(MonitorInterval.MIN60, MonitorInterval.fromMinutes(-1))
        assertEquals(MonitorInterval.OFF, MonitorInterval.fromMinutes(0))
        assertEquals(MonitorInterval.MIN30, MonitorInterval.fromMinutes(30))
        assertEquals(MonitorInterval.MIN120, MonitorInterval.fromMinutes(120))
        assertFalse(MonitorInterval.OFF.isEnabled)
        assertTrue(MonitorInterval.MIN30.isEnabled)
    }
}
