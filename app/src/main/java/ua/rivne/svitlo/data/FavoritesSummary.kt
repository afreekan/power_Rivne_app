package ua.rivne.svitlo.data

data class FavoriteStatusItem(
    val favorite: FavoriteQueue,
    val hasSchedule: Boolean,
    val isOutageNow: Boolean,
    val statusText: String,
    val detailText: String
)

/**
 * Зведення для блоку «Де зараз є світло»: поточний стан кожної улюбленої черги
 * та час до найближчого відключення/повернення світла.
 */
fun buildFavoritesSummary(
    favorites: List<FavoriteQueue>,
    payload: SchedulePayload?,
    nowMinute: Int
): List<FavoriteStatusItem> {
    return favorites.map { favorite ->
        if (payload == null) {
            return@map FavoriteStatusItem(
                favorite = favorite,
                hasSchedule = false,
                isOutageNow = false,
                statusText = "Немає даних",
                detailText = "Графік ще не завантажено"
            )
        }
        val intervals = mergeIntervals(payload.today.forQueue(favorite.queue))
        when (val status = calculatePowerStatus(intervals, nowMinute)) {
            is PowerStatus.PowerOff -> {
                val detail = if (status.currentOutage.endMinute >= 1440) {
                    "Світло орієнтовно після 24:00"
                } else {
                    "До появи світла: ${formatMinutesUa(status.minutesUntilRestore)}"
                }
                FavoriteStatusItem(
                    favorite = favorite,
                    hasSchedule = true,
                    isOutageNow = true,
                    statusText = "Світла немає",
                    detailText = detail
                )
            }

            is PowerStatus.PowerOn -> {
                val next = status.nextOutage
                val detail = when {
                    next != null && status.minutesUntilOutage != null ->
                        "До відключення: ${formatMinutesUa(status.minutesUntilOutage)} (${next.formatRange()})"

                    intervals.isEmpty() -> "Сьогодні без відключень"
                    else -> "Відключень більше не заплановано"
                }
                FavoriteStatusItem(
                    favorite = favorite,
                    hasSchedule = true,
                    isOutageNow = false,
                    statusText = "Світло є",
                    detailText = detail
                )
            }
        }
    }
}
