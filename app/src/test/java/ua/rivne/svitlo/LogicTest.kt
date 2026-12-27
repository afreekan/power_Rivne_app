package ua.rivne.svitlo

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.rivne.svitlo.data.AddressDirectoryParser
import ua.rivne.svitlo.data.AddressEntry
import ua.rivne.svitlo.data.PowerStatus
import ua.rivne.svitlo.data.ScheduleRepository
import ua.rivne.svitlo.data.TimeInterval
import ua.rivne.svitlo.data.calculatePowerStatus
import ua.rivne.svitlo.data.formatCountdownUa
import ua.rivne.svitlo.data.mergeIntervals
import java.time.LocalDate
import java.time.LocalDateTime

class LogicTest {

    @Test
    fun mergeIntervals_mergesTouchingAndOverlapping() {
        val merged = mergeIntervals(
            listOf(
                TimeInterval(120, 180),
                TimeInterval(60, 120),
                TimeInterval(200, 260),
                TimeInterval(240, 300),
                TimeInterval(10, 5) // некоректний інтервал ігнорується
            )
        )
        assertEquals(listOf(TimeInterval(60, 180), TimeInterval(200, 300)), merged)
    }

    @Test
    fun powerStatus_offAndOn() {
        val intervals = listOf(TimeInterval(18 * 60, 20 * 60))

        val off = calculatePowerStatus(intervals, 19 * 60) as PowerStatus.PowerOff
        assertEquals(60, off.minutesUntilRestore)
        assertEquals(TimeInterval(18 * 60, 20 * 60), off.currentOutage)

        val onBefore = calculatePowerStatus(intervals, 12 * 60) as PowerStatus.PowerOn
        assertEquals(TimeInterval(18 * 60, 20 * 60), onBefore.nextOutage)
        assertEquals(360, onBefore.minutesUntilOutage)

        // 20:00 — відключення вже завершилось (інтервал [start, end)).
        val onAfter = calculatePowerStatus(intervals, 20 * 60) as PowerStatus.PowerOn
        assertNull(onAfter.nextOutage)

        // Опівночі наступного дня.
        val nextDay = calculatePowerStatus(intervals, 0) as PowerStatus.PowerOn
        assertEquals(TimeInterval(18 * 60, 20 * 60), nextDay.nextOutage)
    }

    @Test
    fun countdownFormat_ukrainian() {
        assertEquals("2 год 15 хв 08 с", formatCountdownUa(2 * 3600 + 15 * 60 + 8))
        assertEquals("45 хв 00 с", formatCountdownUa(45 * 60))
        assertEquals("00 с", formatCountdownUa(-5))
    }

    @Test
    fun officialPage_parsesTableTomorrowAndLinks() {
        val html = javaClass.classLoader!!
            .getResourceAsStream("roe_page_2026-12-21.html")!!
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val doc = Jsoup.parse(html, ScheduleRepository.OFFICIAL_URL)
        val payload = ScheduleRepository.parseOfficialPage(doc, LocalDateTime.of(2026, 12, 21, 12, 0))

        assertEquals(LocalDate.of(2026, 12, 21), payload.today.date)
        assertEquals(listOf(TimeInterval(18 * 60, 20 * 60)), payload.today.forQueue("1.1"))
        assertEquals(listOf(TimeInterval(14 * 60, 16 * 60)), payload.today.forQueue("5.2"))
        assertEquals(listOf(TimeInterval(16 * 60, 18 * 60)), payload.today.forQueue("6.1"))
        // 22.12.2026 на сторінці позначено як «Очікується» — графік на завтра ще не опубліковано.
        assertNull(payload.tomorrow)
        assertEquals("21.12.2026 11:30", payload.updatedAt)
        assertFalse(payload.isDemo)
        assertEquals("roe.vsei.ua", payload.sourceLabel)
        assertEquals(2, payload.extraInfo.addressDirectoryLinks.size)
        assertTrue(payload.extraInfo.addressDirectoryLinks.all { it.url.endsWith(".pdf") })
        assertTrue(payload.extraInfo.plannedWorksLinks.any { it.url.contains("planovi-vidklyuchennya") })
        assertTrue(payload.fingerprint.isNotEmpty())
    }

    @Test
    fun addressParser_parsesRivneAndOblastText() {
        val rivneText = """
            №
            п/п
            Назви вулиць та номери будинків в м.Рівне підчерга
            1
            вул. Соборна, 348, Біла (промзона), ТОВ "Високовольтний Союз-
            РЗВА", Калнишевського
            1,1
            2
            вул.Кулика і Гудачека 44, 46, 52, вул.Млинівська 30, 34
            5,1
            3 вул. Старицького,1-49 1,1
        """.trimIndent()
        val rivne = AddressDirectoryParser.parseText(rivneText, "Рівне")
        assertEquals(3, rivne.size)
        assertEquals("1.1", rivne[0].queue)
        assertTrue(rivne[0].address.contains("Соборна, 348"))
        assertEquals("5.1", rivne[1].queue)
        assertEquals("1.1", rivne[2].queue)

        val oblastText = """
            ст.1 з 45
            Графік погодинного відключення електроенергії для споживачів в громадах області за номерами черг
            Березнівська
            м.Березне (частково), с.Балашівка (частково)
            м.Березне (вул.15 Лютого, Зірненська)
            1.2
            Дубенська
            м.Дубно
            вул. Шевченка 1-10
            6,2
        """.trimIndent()
        val oblast = AddressDirectoryParser.parseText(oblastText, "Рівненська область")
        assertEquals(2, oblast.size)
        assertEquals("1.2", oblast[0].queue)
        assertEquals("Березнівська", oblast[0].community)
        assertEquals("Дубенська", oblast[1].community)
        assertEquals("6.2", oblast[1].queue)
    }

    @Test
    fun addressSearch_matchesStreetAndHouse() {
        val entries = listOf(
            AddressEntry("Рівне", "м. Рівне", "м. Рівне", "вул. Соборна, 348, Біла (промзона)", "1.1"),
            AddressEntry("Рівне", "м. Рівне", "м. Рівне", "вул. Соборна, 277, 279", "2.2"),
            AddressEntry("Рівне", "м. Рівне", "м. Рівне", "вул. Кулика і Гудачека 44, 46, 52", "5.1"),
            AddressEntry("Рівненська область", "Березнівська", "м.Березне", "вул. 15 Лютого, Зірненська", "1.2")
        )

        val byHouse = AddressDirectoryParser.search(entries, "Соборна 348")
        assertTrue(byHouse.houseMatched)
        assertEquals(1, byHouse.totalMatches)
        assertEquals("1.1", byHouse.results.single().entry.queue)

        val streetOnly = AddressDirectoryParser.search(entries, "Соборна")
        assertFalse(streetOnly.houseMatched)
        assertEquals(2, streetOnly.totalMatches)
        assertTrue(streetOnly.results.any { it.entry.queue == "2.2" })

        // Номер будинку не знайдено — показуємо варіанти вулиці.
        val fallbackStreet = AddressDirectoryParser.search(entries, "Соборна 999")
        assertFalse(fallbackStreet.houseMatched)
        assertEquals(2, fallbackStreet.totalMatches)
        assertEquals("999", fallbackStreet.parsedHouse)

        val withStopWords = AddressDirectoryParser.search(entries, "вул. Кулика і Гудачека, 44")
        assertTrue(withStopWords.houseMatched)
        assertEquals("5.1", withStopWords.results.single().entry.queue)

        val village = AddressDirectoryParser.search(entries, "Березне")
        assertEquals("1.2", village.results.single().entry.queue)

        assertTrue(AddressDirectoryParser.search(entries, "   ").results.isEmpty())
        assertTrue(AddressDirectoryParser.search(entries, "Неіснуюча 1").results.isEmpty())
    }
}
