package ua.rivne.svitlo.data

import java.time.format.DateTimeFormatter

object DemoData {
    private fun interval(startHour: Int, startMin: Int, endHour: Int, endMin: Int) =
        TimeInterval(startHour * 60 + startMin, endHour * 60 + endMin)

    fun build(): SchedulePayload {
        val now = nowInKyiv()
        val today = now.toLocalDate()
        val tomorrow = today.plusDays(1)
        val timeText = now.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

        val todayMap = mapOf(
            "1.1" to listOf(interval(0, 0, 4, 0), interval(12, 0, 16, 0)),
            "1.2" to listOf(interval(0, 0, 4, 0), interval(12, 0, 16, 0)),
            "2.1" to listOf(interval(4, 0, 8, 0), interval(16, 0, 20, 0)),
            "2.2" to listOf(interval(4, 0, 8, 0), interval(16, 0, 20, 0)),
            "3.1" to listOf(interval(8, 0, 12, 0), interval(20, 0, 24, 0)),
            "3.2" to listOf(interval(8, 0, 12, 0), interval(20, 0, 24, 0)),
            "4.1" to listOf(interval(2, 0, 6, 0), interval(14, 0, 18, 0)),
            "4.2" to listOf(interval(2, 0, 6, 0), interval(14, 0, 18, 0)),
            "5.1" to listOf(interval(6, 0, 10, 0), interval(18, 0, 22, 0)),
            "5.2" to listOf(interval(6, 0, 10, 0), interval(18, 0, 22, 0)),
            "6.1" to listOf(interval(10, 0, 14, 0), interval(22, 0, 24, 0)),
            "6.2" to listOf(interval(10, 0, 14, 0), interval(22, 0, 24, 0))
        )

        val tomorrowMap = mapOf(
            "1.1" to listOf(interval(4, 0, 8, 0), interval(16, 0, 20, 0)),
            "1.2" to listOf(interval(4, 0, 8, 0), interval(16, 0, 20, 0)),
            "2.1" to listOf(interval(8, 0, 12, 0), interval(20, 0, 24, 0)),
            "2.2" to listOf(interval(8, 0, 12, 0), interval(20, 0, 24, 0)),
            "3.1" to listOf(interval(0, 0, 4, 0), interval(12, 0, 16, 0)),
            "3.2" to listOf(interval(0, 0, 4, 0), interval(12, 0, 16, 0)),
            "4.1" to listOf(interval(6, 0, 10, 0), interval(18, 0, 22, 0)),
            "4.2" to listOf(interval(6, 0, 10, 0), interval(18, 0, 22, 0)),
            "5.1" to listOf(interval(10, 0, 14, 0)),
            "5.2" to listOf(interval(10, 0, 14, 0)),
            "6.1" to listOf(interval(2, 0, 6, 0), interval(14, 0, 18, 0)),
            "6.2" to listOf(interval(2, 0, 6, 0), interval(14, 0, 18, 0))
        )

        val todaySchedule = DaySchedule(today, todayMap)
        val tomorrowSchedule = DaySchedule(tomorrow, tomorrowMap)

        return SchedulePayload(
            today = todaySchedule,
            tomorrow = tomorrowSchedule,
            updatedAt = timeText,
            sourceLabel = "Демо-дані",
            isDemo = true,
            notice = "Показано демонстраційний графік. Перевірте актуальні години на roe.vsei.ua або підключіть JSON у налаштуваннях.",
            fingerprint = scheduleFingerprint(todaySchedule, tomorrowSchedule)
        )
    }
}
