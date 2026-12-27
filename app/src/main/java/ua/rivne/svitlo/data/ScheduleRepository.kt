package ua.rivne.svitlo.data

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.net.ssl.SSLException

class ScheduleRepository(context: Context) {

    companion object {
        const val OFFICIAL_URL = "https://www.roe.vsei.ua/disconnections"

        // Перевірене відкрите JSON-дзеркало для Рівненської області (репозиторій yaroslav2901/OE_OUTAGE_DATA, папка data/).
        const val MIRROR_URL =
            "https://raw.githubusercontent.com/yaroslav2901/OE_OUTAGE_DATA/main/data/Rivneoblenergo.json"

        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36"
        private const val JSON_USER_AGENT = "SvitloRivneAndroid/1.0"

        private const val PREFS_NAME = "svitlo_rivne_prefs"
        private const val KEY_QUEUE = "selected_queue"
        private const val KEY_FAVORITES = "favorite_queues"
        private const val KEY_SOURCE = "source_type"
        private const val KEY_JSON_URL = "custom_json_url"
        private const val KEY_REMINDER_ENABLED = "reminder_enabled"
        private const val KEY_REMINDER_MINUTES = "reminder_minutes"
        private const val KEY_NOTIFY_CHANGES = "notify_schedule_changes"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_CACHE = "cached_schedule_json"
        private const val KEY_EXTRA_INFO = "last_extra_info"
        private const val KEY_LAST_FINGERPRINT = "last_known_fingerprint"
        private const val KEY_SMOOTHNESS = "smoothness_mode"
        private const val KEY_MONITOR_INTERVAL = "monitor_interval_minutes"
        private const val KEY_HISTORY = "outage_history"

        private const val DIRECTORY_FILE_NAME = "address_directory.json"
        private const val DIRECTORY_TTL_MS = 7L * 24 * 60 * 60 * 1000

        private val updatedFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
        private val updatedRegex =
            Regex("""Оновлено:\s*(\d{1,2}\.\d{1,2}\.\d{4}\s+\d{1,2}:\d{2})""")
        private val rangeRegex =
            Regex("""(\d{1,2})[:.](\d{2})\s*[–—-]\s*(\d{1,2})[:.](\d{2})""")
        private val queueHeaderRegex =
            Regex("""^(?:підчерга\s*)?([1-6])[.,]([12])$""", RegexOption.IGNORE_CASE)
        private val expectedMarkers = listOf("очікується", "немає даних", "не опубліковано", "очікує")

        internal fun describeError(error: Throwable): String = when (error) {
            is UnknownHostException -> "немає доступу до мережі"
            is SocketTimeoutException -> "перевищено час очікування"
            is ConnectException -> "не вдалося підключитися до джерела"
            is SSLException -> "помилка захищеного з’єднання"
            else -> (error.message ?: error.javaClass.simpleName)
                .lineSequence().firstOrNull()?.trim().orEmpty().take(160)
                .ifBlank { "невідома помилка" }
        }

        private fun normalizeQueues(map: Map<String, List<TimeInterval>>): Map<String, List<TimeInterval>> =
            ALL_QUEUES.associateWith { mergeIntervals(map[it].orEmpty()) }

        internal fun parseRanges(text: String): List<TimeInterval> {
            val intervals = mutableListOf<TimeInterval>()
            for (match in rangeRegex.findAll(text)) {
                val sh = match.groupValues[1].toIntOrNull() ?: continue
                val sm = match.groupValues[2].toIntOrNull() ?: continue
                val eh = match.groupValues[3].toIntOrNull() ?: continue
                val em = match.groupValues[4].toIntOrNull() ?: continue
                if (sh !in 0..24 || sm !in 0..59 || eh !in 0..24 || em !in 0..59) continue
                if (sh == 24 && sm != 0) continue
                val start = sh * 60 + sm
                val end = when {
                    eh == 24 && em == 0 -> 1440
                    eh == 0 && em == 0 && start > 0 -> 1440
                    eh == 23 && em == 59 -> 1440
                    else -> eh * 60 + em
                }
                if (start in 0 until 1440 && end > start) {
                    intervals.add(TimeInterval(start, end.coerceAtMost(1440)))
                }
            }
            return mergeIntervals(intervals)
        }

        private data class TableSchedule(
            val today: Map<String, List<TimeInterval>>?,
            val tomorrow: Map<String, List<TimeInterval>>?,
            val tomorrowPublished: Boolean
        )

        private fun parseHtmlTable(
            doc: Document,
            todayDate: LocalDate,
            tomorrowDate: LocalDate
        ): TableSchedule? {
            var todayMap: Map<String, List<TimeInterval>>? = null
            var tomorrowMap: Map<String, List<TimeInterval>>? = null
            var tomorrowPublished = false
            var foundTable = false

            for (table in doc.select("table")) {
                val rows = table.select("tr")
                if (rows.isEmpty()) continue
                var queueColumns: Map<String, Int>? = null

                for (row in rows) {
                    val cells = row.select("th, td")
                    if (cells.isEmpty()) continue

                    val header = mutableMapOf<String, Int>()
                    cells.forEachIndexed { index, cell ->
                        val headerMatch = queueHeaderRegex.matchEntire(
                            cell.text().trim().replace(',', '.')
                        )
                        if (headerMatch != null) {
                            header["${headerMatch.groupValues[1]}.${headerMatch.groupValues[2]}"] = index
                        }
                    }
                    if (header.size >= ALL_QUEUES.size) {
                        queueColumns = header
                        foundTable = true
                        continue
                    }

                    val columns = queueColumns ?: continue
                    val firstText = cells.firstOrNull()?.text()?.trim().orEmpty()
                    val dateMatch = Regex("""(\d{1,2})\.(\d{1,2})\.(\d{4})""").find(firstText) ?: continue
                    val date = try {
                        LocalDate.of(
                            dateMatch.groupValues[3].toInt(),
                            dateMatch.groupValues[2].toInt(),
                            dateMatch.groupValues[1].toInt()
                        )
                    } catch (_: Exception) {
                        continue
                    }
                    if (date != todayDate && date != tomorrowDate) continue

                    val parsed = mutableMapOf<String, List<TimeInterval>>()
                    var published = false
                    for (queue in ALL_QUEUES) {
                        val columnIndex = columns[queue] ?: continue
                        val cellText = cells.getOrNull(columnIndex)?.text()?.trim().orEmpty()
                        val intervals = parseRanges(cellText)
                        parsed[queue] = intervals
                        if (intervals.isNotEmpty()) {
                            published = true
                        } else {
                            val lower = cellText.lowercase()
                            val isEmptyMarker = lower.isBlank() || expectedMarkers.any { lower.contains(it) } ||
                                lower == "—" || lower == "-"
                            // "Без відключень" або інший змістовний текст означає, що графік опубліковано.
                            if (!isEmptyMarker) published = true
                        }
                    }
                    if (!published) continue

                    val normalized = normalizeQueues(parsed)
                    if (date == todayDate) {
                        todayMap = normalized
                    } else {
                        tomorrowMap = normalized
                        tomorrowPublished = true
                    }
                }
            }

            if (!foundTable) return null
            return TableSchedule(todayMap, tomorrowMap, tomorrowPublished)
        }

        internal fun parseOfficialPage(doc: Document, now: LocalDateTime): SchedulePayload {
            val todayDate = now.toLocalDate()
            val tomorrowDate = todayDate.plusDays(1)
            val table = parseHtmlTable(doc, todayDate, tomorrowDate)

            var todayMap = table?.today
            var tomorrowMap = table?.tomorrow
            val tomorrowPublished = table?.tomorrowPublished == true
            var usedTextFallback = false

            if (todayMap == null) {
                val text = doc.body()?.text().orEmpty()
                val parsed = parseFreeTextSchedules(text)
                if (parsed.values.any { it.isNotEmpty() }) {
                    todayMap = normalizeQueues(parsed)
                    usedTextFallback = true
                }
            }

            val resolvedTodayMap = todayMap
                ?: error("На сторінці не знайдено таблиці ГПВ (можливо, опубліковано у PDF/XLSX)")

            val today = DaySchedule(todayDate, normalizeQueues(resolvedTodayMap))
            val tomorrow = if (tomorrowPublished && tomorrowMap != null) {
                DaySchedule(tomorrowDate, normalizeQueues(tomorrowMap))
            } else {
                null
            }

            val bodyText = doc.body()?.text().orEmpty()
            val updatedAt = updatedRegex.find(bodyText)?.groupValues?.get(1)?.trim()
                ?: now.format(updatedFmt)
            val extraInfo = extractExtraInfo(doc)
            val notice = if (usedTextFallback) {
                "Дані розпізнано з тексту сторінки. У разі змін перевіряйте офіційне джерело."
            } else {
                "Дані розпізнано напряму з сайту. У разі змін перевіряйте офіційне джерело."
            }

            return SchedulePayload(
                today = today,
                tomorrow = tomorrow,
                updatedAt = updatedAt,
                sourceLabel = "roe.vsei.ua",
                isDemo = false,
                notice = notice,
                extraInfo = extraInfo,
                fingerprint = scheduleFingerprint(today, tomorrow)
            )
        }

        private fun extractExtraInfo(doc: Document): ExtraInfo {
            val addressLinks = mutableListOf<InfoLink>()
            val gavLinks = mutableListOf<InfoLink>()
            val plannedLinks = mutableListOf<InfoLink>()

            for (anchor in doc.select("a[href]")) {
                val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }.trim()
                if (!href.startsWith("https://") && !href.startsWith("http://")) continue
                val text = anchor.text().trim().ifBlank { anchor.attr("title").trim() }
                val lowerText = text.lowercase()
                val lowerHref = href.lowercase()
                val link = InfoLink(text.ifBlank { href }, href)

                when {
                    lowerHref.contains("gpv_cherga") || lowerText.contains("дізнатися чергу") ->
                        addressLinks.add(link)

                    lowerText.contains("аварійн") &&
                        (lowerHref.contains(".pdf") || lowerText.contains("гав")) ->
                        gavLinks.add(link)

                    lowerHref.contains("planovi-vidklyuchennya") ||
                        lowerText.contains("планові ремонтні роботи") ->
                        plannedLinks.add(link)
                }
            }

            return ExtraInfo(
                addressDirectoryLinks = addressLinks.distinctBy { it.url },
                gavLinks = gavLinks.distinctBy { it.url },
                plannedWorksLinks = plannedLinks.distinctBy { it.url }
            )
        }

        private fun parseFreeTextSchedules(text: String): Map<String, List<TimeInterval>> {
            val result = ALL_QUEUES.associateWith { mutableListOf<TimeInterval>() }.toMutableMap()
            val queueRegex = Regex("""(?:підчерга|черга)?\s*([1-6]\.[12])\b""", RegexOption.IGNORE_CASE)

            val matches = queueRegex.findAll(text).toList()
            for (i in matches.indices) {
                val queue = matches[i].groupValues[1]
                val startIdx = matches[i].range.last + 1
                val endIdx = if (i + 1 < matches.size) matches[i + 1].range.first else text.length
                val chunk = text.substring(startIdx, minOf(endIdx, startIdx + 220))

                for (interval in parseRanges(chunk)) {
                    result[queue]?.add(interval)
                }
            }
            return result.mapValues { mergeIntervals(it.value) }
        }

        internal fun parseTimeToMinutes(value: String, isEnd: Boolean = false): Int? {
            val parts = value.trim().replace('.', ':').split(":")
            if (parts.size != 2) return null
            val h = parts[0].trim().toIntOrNull() ?: return null
            val m = parts[1].trim().toIntOrNull() ?: return null
            if (m !in 0..59) return null
            if (h == 24 && m == 0) return 1440
            if (h !in 0..23) return null
            if (isEnd && h == 23 && m == 59) return 1440
            return h * 60 + m
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var memoryDirectory: DirectoryCache? = null
    private val directoryMutex = Mutex()

    var selectedQueue: String
        get() = prefs.getString(KEY_QUEUE, "1.1")?.takeIf { it in ALL_QUEUES } ?: "1.1"
        set(value) {
            if (value in ALL_QUEUES) prefs.edit().putString(KEY_QUEUE, value).apply()
        }

    var favorites: List<FavoriteQueue>
        get() {
            val raw = prefs.getString(KEY_FAVORITES, null) ?: return emptyList()
            return try {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val queue = item.optString("queue")
                        val label = item.optString("label").trim().take(24)
                        if (queue in ALL_QUEUES && label.isNotEmpty()) {
                            add(FavoriteQueue(label, queue))
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
        set(value) {
            val array = JSONArray()
            value.take(12).forEach { favorite ->
                array.put(
                    JSONObject()
                        .put("label", favorite.label.trim().take(24))
                        .put("queue", favorite.queue)
                )
            }
            prefs.edit().putString(KEY_FAVORITES, array.toString()).apply()
        }

    var sourceType: DataSourceType
        get() = DataSourceType.fromId(prefs.getString(KEY_SOURCE, DataSourceType.OFFICIAL_SITE.id))
        set(value) { prefs.edit().putString(KEY_SOURCE, value.id).apply() }

    var customJsonUrl: String
        get() = prefs.getString(KEY_JSON_URL, "") ?: ""
        set(value) { prefs.edit().putString(KEY_JSON_URL, value.trim()).apply() }

    var reminderEnabled: Boolean
        get() = prefs.getBoolean(KEY_REMINDER_ENABLED, false)
        set(value) { prefs.edit().putBoolean(KEY_REMINDER_ENABLED, value).apply() }

    var reminderLeadMinutes: Int
        get() = prefs.getInt(KEY_REMINDER_MINUTES, 30).let { if (it in listOf(15, 30, 60)) it else 30 }
        set(value) { prefs.edit().putInt(KEY_REMINDER_MINUTES, value.coerceIn(15, 60)).apply() }

    var notifyScheduleChanges: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_CHANGES, true)
        set(value) { prefs.edit().putBoolean(KEY_NOTIFY_CHANGES, value).apply() }

    var themeMode: ThemeMode
        get() = ThemeMode.fromId(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.id))
        set(value) { prefs.edit().putString(KEY_THEME, value.id).apply() }

    var smoothnessMode: SmoothnessMode
        get() = SmoothnessMode.fromId(prefs.getString(KEY_SMOOTHNESS, SmoothnessMode.AUTO.id))
        set(value) { prefs.edit().putString(KEY_SMOOTHNESS, value.id).apply() }

    var monitorInterval: MonitorInterval
        get() = MonitorInterval.fromMinutes(prefs.getInt(KEY_MONITOR_INTERVAL, MonitorInterval.MIN60.minutes))
        set(value) { prefs.edit().putInt(KEY_MONITOR_INTERVAL, value.minutes).apply() }

    var lastKnownFingerprint: String
        get() = prefs.getString(KEY_LAST_FINGERPRINT, "") ?: ""
        set(value) { prefs.edit().putString(KEY_LAST_FINGERPRINT, value).apply() }

    // ---------------------------------------------------------------------
    // Історія відключень за 7 днів (локальний кеш у SharedPreferences)
    // ---------------------------------------------------------------------

    fun loadHistory(): Map<LocalDate, Map<String, List<TimeInterval>>> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyMap()
        return try {
            val root = JSONObject(raw)
            val result = mutableMapOf<LocalDate, Map<String, List<TimeInterval>>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val dateKey = keys.next()
                val date = try {
                    LocalDate.parse(dateKey)
                } catch (_: Exception) {
                    continue
                }
                val dayObj = root.optJSONObject(dateKey) ?: continue
                val queues = mutableMapOf<String, List<TimeInterval>>()
                val qKeys = dayObj.keys()
                while (qKeys.hasNext()) {
                    val queue = qKeys.next()
                    if (queue !in ALL_QUEUES) continue
                    val arr = dayObj.optJSONArray(queue) ?: continue
                    val intervals = mutableListOf<TimeInterval>()
                    for (i in 0 until arr.length()) {
                        val pair = arr.optJSONArray(i) ?: continue
                        val start = pair.optInt(0, -1)
                        val end = pair.optInt(1, -1)
                        if (start in 0 until 1440 && end > start) {
                            intervals.add(TimeInterval(start, end.coerceAtMost(1440)))
                        }
                    }
                    queues[queue] = mergeIntervals(intervals)
                }
                result[date] = queues
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Запам'ятовує графік на сьогодні та завтра в локальній історії (7 днів + завтра).
     * Демо-дані не зберігаються, щоб не спотворювати статистику.
     */
    fun recordHistory(payload: SchedulePayload) {
        if (payload.isDemo) return
        try {
            val today = nowInKyiv().toLocalDate()
            val updated = mergePayloadIntoHistory(loadHistory(), payload, today)
            val root = JSONObject()
            updated.toSortedMap().forEach { (date, queues) ->
                val dayObj = JSONObject()
                queues.forEach { (queue, intervals) ->
                    val arr = JSONArray()
                    intervals.forEach { arr.put(JSONArray().put(it.startMinute).put(it.endMinute)) }
                    dayObj.put(queue, arr)
                }
                root.put(date.toString(), dayObj)
            }
            prefs.edit().putString(KEY_HISTORY, root.toString()).apply()
        } catch (_: Exception) {
            // Історія не критична для роботи застосунку.
        }
    }

    fun loadCached(): SchedulePayload? {
        val raw = prefs.getString(KEY_CACHE, null) ?: return null
        return try {
            var payload = deserialize(JSONObject(raw)).copy(isFromCache = true)
            if (payload.extraInfo.isEmpty) {
                val savedExtra = loadSavedExtraInfo()
                if (!savedExtra.isEmpty) payload = payload.copy(extraInfo = savedExtra)
            }
            val todayDate = nowInKyiv().toLocalDate()
            val cachedTomorrow = payload.tomorrow
            if (payload.today.date != todayDate && cachedTomorrow?.date == todayDate) {
                payload = payload.copy(
                    today = cachedTomorrow,
                    tomorrow = null,
                    fingerprint = scheduleFingerprint(cachedTomorrow, null)
                )
            }
            payload
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchSchedule(): SchedulePayload = withContext(Dispatchers.IO) {
        when (sourceType) {
            DataSourceType.DEMO -> DemoData.build()
            DataSourceType.OFFICIAL_SITE -> fetchWithFallback(
                listOf(
                    FetchAttempt("офіційний сайт") { fetchFromOfficialSite() },
                    FetchAttempt("дзеркало OE_OUTAGE_DATA") { fetchFromMirror() }
                )
            )
            DataSourceType.OE_MIRROR -> fetchWithFallback(
                listOf(FetchAttempt("дзеркало OE_OUTAGE_DATA") { fetchFromMirror() })
            )
            DataSourceType.CUSTOM_JSON -> fetchWithFallback(
                listOf(FetchAttempt("власний JSON") { fetchFromJson(customJsonUrl) })
            )
        }
    }

    private data class FetchAttempt(
        val label: String,
        val block: () -> SchedulePayload
    )

    private fun fetchWithFallback(attempts: List<FetchAttempt>): SchedulePayload {
        val errors = mutableListOf<String>()
        for (attempt in attempts) {
            try {
                val fresh = attempt.block()
                val merged = if (errors.isNotEmpty()) {
                    val prefix = "Основне джерело недоступне (${errors.first()}). Дані отримано з: ${attempt.label}."
                    fresh.copy(notice = listOfNotNull(prefix, fresh.notice).joinToString(" "))
                } else {
                    fresh
                }
                saveCache(merged)
                if (!merged.extraInfo.isEmpty) rememberExtraInfo(merged.extraInfo)
                return merged
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors += "${attempt.label}: ${describeError(e)}"
            }
        }

        val cached = loadCached()
        val reason = errors.joinToString("; ").take(320)
        return if (cached != null) {
            cached.copy(
                isFromCache = true,
                notice = "Не вдалося оновити графік ($reason). Показано збережений графік від ${cached.updatedAt}."
            )
        } else {
            DemoData.build().copy(
                notice = "Не вдалося завантажити актуальні дані ($reason). Показано демо-графік."
            )
        }
    }

    private fun fetchFromOfficialSite(): SchedulePayload {
        val doc = Jsoup.connect(OFFICIAL_URL)
            .userAgent(USER_AGENT)
            .timeout(15_000)
            .maxBodySize(2_000_000)
            .followRedirects(true)
            .get()
        return parseOfficialPage(doc, nowInKyiv())
    }

    private fun fetchFromMirror(): SchedulePayload {
        val body = httpGetText(
            urlString = MIRROR_URL,
            accept = "application/json",
            userAgent = JSON_USER_AGENT,
            connectTimeoutMs = 12_000,
            readTimeoutMs = 15_000,
            maxChars = 3_000_000
        )
        val root = JSONObject(body)
        return parseOeOutageDataFormat(
            root = root,
            sourceLabel = "OE_OUTAGE_DATA (GitHub)",
            notice = "Дані отримано з відкритого дзеркала OE_OUTAGE_DATA (GitHub).",
            extraInfo = loadSavedExtraInfo()
        )
    }

    private fun fetchFromJson(urlString: String): SchedulePayload {
        val trimmed = urlString.trim()
        require(trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            "Вкажіть коректний URL JSON у налаштуваннях"
        }

        val body = httpGetText(
            urlString = trimmed,
            accept = "application/json",
            userAgent = JSON_USER_AGENT,
            connectTimeoutMs = 10_000,
            readTimeoutMs = 12_000,
            maxChars = 2_000_000
        )
        val root = JSONObject(body)

        return if (root.has("fact")) {
            parseOeOutageDataFormat(
                root = root,
                sourceLabel = "JSON (OE_OUTAGE_DATA)",
                notice = "Дані отримано з власного JSON-джерела (формат OE_OUTAGE_DATA).",
                extraInfo = loadSavedExtraInfo()
            )
        } else {
            parseSimpleJsonFormat(root)
        }
    }

    private fun parseOeOutageDataFormat(
        root: JSONObject,
        sourceLabel: String,
        notice: String?,
        extraInfo: ExtraInfo
    ): SchedulePayload {
        val fact = root.optJSONObject("fact") ?: error("У JSON немає блоку fact")
        val data = fact.optJSONObject("data") ?: error("У JSON немає блоку fact.data")
        val updateFact = fact.optString("update").ifBlank { fact.optString("updateFact") }.ifBlank {
            val iso = root.optString("lastUpdated")
            if (iso.isNotBlank()) {
                try {
                    Instant.parse(iso).atZone(kyivZone()).format(updatedFmt)
                } catch (_: Exception) {
                    ""
                }
            } else {
                ""
            }
        }.ifBlank { nowInKyiv().format(updatedFmt) }

        val zone = kyivZone()
        val todayDate = nowInKyiv().toLocalDate()
        val tomorrowDate = todayDate.plusDays(1)

        var todaySchedule: DaySchedule? = null
        var tomorrowSchedule: DaySchedule? = null

        val keys = data.keys()
        while (keys.hasNext()) {
            val tsKey = keys.next()
            val epoch = tsKey.toLongOrNull() ?: continue
            val dayDate = Instant.ofEpochSecond(epoch).atZone(zone).toLocalDate()
            if (dayDate != todayDate && dayDate != tomorrowDate) continue
            val queuesObj = data.optJSONObject(tsKey) ?: continue
            val parsed = parseOeQueuesObject(queuesObj)

            when (dayDate) {
                todayDate -> todaySchedule = DaySchedule(dayDate, parsed)
                tomorrowDate -> tomorrowSchedule = DaySchedule(dayDate, parsed)
            }
        }

        val today = todaySchedule ?: error("У JSON немає даних на сьогодні")

        return SchedulePayload(
            today = today,
            tomorrow = tomorrowSchedule,
            updatedAt = updateFact,
            sourceLabel = sourceLabel,
            isDemo = false,
            notice = notice,
            extraInfo = extraInfo,
            fingerprint = scheduleFingerprint(today, tomorrowSchedule)
        )
    }

    private fun parseOeQueuesObject(obj: JSONObject): Map<String, List<TimeInterval>> {
        val result = mutableMapOf<String, List<TimeInterval>>()
        for (queue in ALL_QUEUES) {
            val hoursObj = findQueueObject(obj, queue)
            if (hoursObj == null) {
                result[queue] = emptyList()
                continue
            }
            val offHalfHours = BooleanArray(48)
            for (hour in 1..24) {
                val state = hoursObj.optString(hour.toString(), "yes").trim().lowercase()
                val idx = (hour - 1) * 2
                when (state) {
                    "no", "maybe", "mno" -> {
                        offHalfHours[idx] = true
                        offHalfHours[idx + 1] = true
                    }
                    "first", "mfirst" -> offHalfHours[idx] = true
                    "second", "msecond" -> offHalfHours[idx + 1] = true
                }
            }
            result[queue] = halfHoursToIntervals(offHalfHours)
        }
        return result
    }

    private fun findQueueObject(obj: JSONObject, queue: String): JSONObject? {
        obj.optJSONObject("GPV$queue")?.let { return it }
        obj.optJSONObject(queue)?.let { return it }
        val expected = "GPV$queue".uppercase()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key.replace(" ", "").uppercase() == expected) {
                return obj.optJSONObject(key)
            }
        }
        return null
    }

    private fun halfHoursToIntervals(flags: BooleanArray): List<TimeInterval> {
        val intervals = mutableListOf<TimeInterval>()
        var start = -1
        for (i in flags.indices) {
            if (flags[i] && start == -1) start = i * 30
            if (!flags[i] && start != -1) {
                intervals.add(TimeInterval(start, i * 30))
                start = -1
            }
        }
        if (start != -1) {
            intervals.add(TimeInterval(start, 1440))
        }
        return mergeIntervals(intervals)
    }

    private fun parseSimpleJsonFormat(root: JSONObject): SchedulePayload {
        val now = nowInKyiv()
        val todayObj = root.optJSONObject("today") ?: root.optJSONObject("schedules")
            ?: error("Невідомий формат JSON")
        val tomorrowObj = root.optJSONObject("tomorrow")
        val updated = root.optString("updatedAt").ifBlank { root.optString("update") }
            .ifBlank { now.format(updatedFmt) }

        val today = DaySchedule(now.toLocalDate(), parseSimpleQueues(todayObj))
        val tomorrow = tomorrowObj?.let {
            DaySchedule(now.toLocalDate().plusDays(1), parseSimpleQueues(it))
        }

        return SchedulePayload(
            today = today,
            tomorrow = tomorrow,
            updatedAt = updated,
            sourceLabel = "Власний JSON",
            isDemo = false,
            notice = "Дані отримано з власного JSON-джерела.",
            extraInfo = loadSavedExtraInfo(),
            fingerprint = scheduleFingerprint(today, tomorrow)
        )
    }

    private fun parseSimpleQueues(obj: JSONObject): Map<String, List<TimeInterval>> {
        val result = mutableMapOf<String, List<TimeInterval>>()
        for (queue in ALL_QUEUES) {
            val arr = obj.optJSONArray(queue) ?: continue
            val list = mutableListOf<TimeInterval>()
            for (i in 0 until arr.length()) {
                val start: Int?
                var end: Int?
                when (val item = arr.opt(i)) {
                    is JSONArray -> {
                        start = parseTimeToMinutes(item.optString(0))
                        end = parseTimeToMinutes(item.optString(1), isEnd = true)
                    }
                    is JSONObject -> {
                        start = parseTimeToMinutes(item.optString("start"))
                        end = parseTimeToMinutes(item.optString("end"), isEnd = true)
                    }
                    is String -> {
                        val range = parseRanges(item).firstOrNull()
                        start = range?.startMinute
                        end = range?.endMinute
                    }
                    else -> {
                        start = null
                        end = null
                    }
                }
                if (start != null && end != null) {
                    if (end == 0 && start > 0) end = 1440
                    if (end > start) list.add(TimeInterval(start, end.coerceAtMost(1440)))
                }
            }
            result[queue] = mergeIntervals(list)
        }
        return result
    }

    private fun saveCache(payload: SchedulePayload) {
        val root = JSONObject().apply {
            put("updatedAt", payload.updatedAt)
            put("sourceLabel", payload.sourceLabel)
            put("isDemo", payload.isDemo)
            put("today", serializeDay(payload.today))
            payload.tomorrow?.let { put("tomorrow", serializeDay(it)) }
            put("extraInfo", serializeExtraInfo(payload.extraInfo))
            put("fingerprint", payload.fingerprint.ifBlank {
                scheduleFingerprint(payload.today, payload.tomorrow)
            })
        }
        prefs.edit().putString(KEY_CACHE, root.toString()).apply()
    }

    private fun serializeDay(day: DaySchedule): JSONObject {
        val queuesJson = JSONObject()
        day.queues.forEach { (queue, intervals) ->
            val arr = JSONArray()
            intervals.forEach {
                arr.put(JSONArray().put(it.startMinute).put(it.endMinute))
            }
            queuesJson.put(queue, arr)
        }
        return JSONObject().apply {
            put("date", day.date.toString())
            put("queues", queuesJson)
        }
    }

    private fun deserialize(root: JSONObject): SchedulePayload {
        val today = deserializeDay(root.getJSONObject("today"))
        val tomorrow = root.optJSONObject("tomorrow")?.let { deserializeDay(it) }
        val fingerprint = root.optString("fingerprint").ifBlank {
            scheduleFingerprint(today, tomorrow)
        }
        return SchedulePayload(
            today = today,
            tomorrow = tomorrow,
            updatedAt = root.optString("updatedAt", "—"),
            sourceLabel = root.optString("sourceLabel", "Кеш"),
            isDemo = root.optBoolean("isDemo", false),
            extraInfo = deserializeExtraInfo(root.optJSONObject("extraInfo")),
            fingerprint = fingerprint
        )
    }

    private fun deserializeDay(obj: JSONObject): DaySchedule {
        val date = LocalDate.parse(obj.getString("date"))
        val queuesObj = obj.getJSONObject("queues")
        val map = mutableMapOf<String, List<TimeInterval>>()
        val keys = queuesObj.keys()
        while (keys.hasNext()) {
            val queue = keys.next()
            val arr = queuesObj.getJSONArray(queue)
            val list = mutableListOf<TimeInterval>()
            for (i in 0 until arr.length()) {
                val pair = arr.getJSONArray(i)
                list.add(TimeInterval(pair.getInt(0), pair.getInt(1)))
            }
            map[queue] = mergeIntervals(list)
        }
        return DaySchedule(date, normalizeQueues(map))
    }

    private fun serializeExtraInfo(info: ExtraInfo): JSONObject = JSONObject().apply {
        put("address", serializeLinks(info.addressDirectoryLinks))
        put("gav", serializeLinks(info.gavLinks))
        put("planned", serializeLinks(info.plannedWorksLinks))
    }

    private fun serializeLinks(links: List<InfoLink>): JSONArray {
        val array = JSONArray()
        links.forEach { link ->
            array.put(JSONObject().put("title", link.title).put("url", link.url))
        }
        return array
    }

    private fun deserializeExtraInfo(obj: JSONObject?): ExtraInfo {
        if (obj == null) return ExtraInfo()
        fun parseLinks(name: String): List<InfoLink> {
            val array = obj.optJSONArray(name) ?: return emptyList()
            return buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val url = item.optString("url")
                    if (url.startsWith("https://") || url.startsWith("http://")) {
                        add(InfoLink(item.optString("title", url), url))
                    }
                }
            }
        }
        return ExtraInfo(
            addressDirectoryLinks = parseLinks("address"),
            gavLinks = parseLinks("gav"),
            plannedWorksLinks = parseLinks("planned")
        )
    }

    private fun rememberExtraInfo(info: ExtraInfo) {
        if (info.isEmpty) return
        prefs.edit().putString(KEY_EXTRA_INFO, serializeExtraInfo(info).toString()).apply()
    }

    fun loadSavedExtraInfo(): ExtraInfo {
        val raw = prefs.getString(KEY_EXTRA_INFO, null) ?: return ExtraInfo()
        return try {
            deserializeExtraInfo(JSONObject(raw))
        } catch (_: Exception) {
            ExtraInfo()
        }
    }

    private fun httpCacheDir(): File = File(appContext.filesDir, "http_cache").apply {
        if (!exists()) mkdirs()
    }

    private fun httpCacheKey(url: String): String =
        Integer.toHexString(url.hashCode()) + "_" + url.length

    /**
     * GET-запит тексту з підтримкою умовних запитів (ETag / Last-Modified → HTTP 304).
     * Якщо сервер відповідає 304 Not Modified, повертається збережене тіло без повторного завантаження.
     */
    private fun httpGetText(
        urlString: String,
        accept: String,
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxChars: Int
    ): String {
        val dir = httpCacheDir()
        val key = httpCacheKey(urlString)
        val bodyFile = File(dir, "$key.body")
        val metaFile = File(dir, "$key.meta")
        var cachedEtag: String? = null
        var cachedLastModified: String? = null
        if (bodyFile.exists() && metaFile.exists()) {
            try {
                val meta = JSONObject(metaFile.readText(Charsets.UTF_8))
                cachedEtag = meta.optString("etag").takeIf { it.isNotBlank() }
                cachedLastModified = meta.optString("lastModified").takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                // Пошкоджені метадані кешу ігноруємо.
            }
        }

        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", userAgent)
            cachedEtag?.let { setRequestProperty("If-None-Match", it) }
            cachedLastModified?.let { setRequestProperty("If-Modified-Since", it) }
        }
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && bodyFile.exists()) {
                val cached = bodyFile.readText(Charsets.UTF_8)
                if (cached.length <= maxChars) return cached
            }
            if (code !in 200..299) error("HTTP $code від джерела даних")
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val builder = StringBuilder()
                val buffer = CharArray(8192)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    builder.append(buffer, 0, count)
                    if (builder.length > maxChars) error("Відповідь джерела завелика")
                }
                builder.toString()
            }
            try {
                val etag = connection.getHeaderField("ETag")?.takeIf { it.isNotBlank() }
                val lastModified = connection.getHeaderField("Last-Modified")?.takeIf { it.isNotBlank() }
                if (etag != null || lastModified != null) {
                    bodyFile.writeText(text, Charsets.UTF_8)
                    metaFile.writeText(
                        JSONObject().apply {
                            etag?.let { put("etag", it) }
                            lastModified?.let { put("lastModified", it) }
                        }.toString(),
                        Charsets.UTF_8
                    )
                } else {
                    bodyFile.delete()
                    metaFile.delete()
                }
            } catch (_: Exception) {
                // Помилка запису кешу не повинна ламати завантаження.
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun httpGetBytes(
        urlString: String,
        accept: String,
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxBytes: Int
    ): ByteArray {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", userAgent)
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code")
            return connection.inputStream.use { input: InputStream ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) error("PDF-файл завеликий")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }

    // ---------------------------------------------------------------------
    // Довідник адрес за офіційними PDF (місто Рівне та Рівненська область)
    // ---------------------------------------------------------------------

    private data class DirectoryCache(
        val savedAt: Long,
        val linksKey: String,
        val entries: List<AddressEntry>
    )

    private fun directoryFile(): File = File(appContext.filesDir, DIRECTORY_FILE_NAME)

    private fun readDirectoryCache(): DirectoryCache? {
        memoryDirectory?.let { return it }
        return try {
            val file = directoryFile()
            if (!file.exists()) return null
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val entriesArray = root.optJSONArray("entries") ?: return null
            val entries = buildList {
                for (i in 0 until entriesArray.length()) {
                    val item = entriesArray.optJSONObject(i) ?: continue
                    AddressEntry.fromJson(item)?.let { add(it) }
                }
            }
            if (entries.isEmpty()) return null
            DirectoryCache(
                savedAt = root.optLong("savedAt", 0L),
                linksKey = root.optString("linksKey", ""),
                entries = entries
            ).also { memoryDirectory = it }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDirectoryCache(cache: DirectoryCache) {
        memoryDirectory = cache
        val root = JSONObject().apply {
            put("savedAt", cache.savedAt)
            put("linksKey", cache.linksKey)
            put("entries", JSONArray().apply {
                cache.entries.forEach { put(it.toJson()) }
            })
        }
        // Атомарний запис: спочатку в тимчасовий файл, потім перейменування.
        val file = directoryFile()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(root.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(root.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun formatDirectoryTime(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis).atZone(kyivZone()).format(updatedFmt)

    /**
     * Повторно завантажує лише блок додаткової інформації (посилання на PDF-довідники, ГАВ, планові роботи)
     * з офіційної сторінки. Використовується, коли графік отримано з дзеркала/кешу, а посилань на PDF ще немає.
     */
    suspend fun refreshExtraInfoFromOfficial(): ExtraInfo = withContext(Dispatchers.IO) {
        try {
            val doc = Jsoup.connect(OFFICIAL_URL)
                .userAgent(USER_AGENT)
                .timeout(15_000)
                .maxBodySize(2_000_000)
                .followRedirects(true)
                .get()
            val info = extractExtraInfo(doc)
            if (!info.isEmpty) rememberExtraInfo(info)
            info
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ExtraInfo()
        }
    }

    suspend fun loadAddressDirectory(
        links: List<InfoLink>,
        forceRefresh: Boolean
    ): AddressDirectoryResult = withContext(Dispatchers.IO) {
        // Захист від паралельного повторного завантаження й розбору PDF.
        directoryMutex.withLock {
            val cached = readDirectoryCache()
            val linksKey = links.joinToString("|") { it.url }
            val nowMillis = System.currentTimeMillis()

            if (!forceRefresh && cached != null && cached.linksKey == linksKey &&
                nowMillis - cached.savedAt < DIRECTORY_TTL_MS
            ) {
                return@withLock AddressDirectoryResult(
                    entries = cached.entries,
                    fromCache = true,
                    updatedAt = formatDirectoryTime(cached.savedAt)
                )
            }

            if (links.isEmpty()) {
                return@withLock if (cached != null) {
                    AddressDirectoryResult(
                        entries = cached.entries,
                        fromCache = true,
                        updatedAt = formatDirectoryTime(cached.savedAt),
                        warning = "Офіційні посилання на PDF не знайдено; показано збережений довідник."
                    )
                } else {
                    error("Офіційні PDF-довідники не знайдено. Оновіть графік з офіційного сайту або відкрийте PDF вручну.")
                }
            }

            PDFBoxResourceLoader.init(appContext)

            val entries = mutableListOf<AddressEntry>()
            val failed = mutableListOf<String>()
            for (link in links) {
                try {
                    val bytes = httpGetBytes(
                        urlString = link.url,
                        accept = "application/pdf",
                        userAgent = USER_AGENT,
                        connectTimeoutMs = 15_000,
                        readTimeoutMs = 25_000,
                        maxBytes = 12 * 1024 * 1024
                    )
                    val region = if (link.title.contains("област", ignoreCase = true) ||
                        link.url.contains("oblast", ignoreCase = true)
                    ) {
                        "Рівненська область"
                    } else {
                        "Рівне"
                    }
                    val parsed = AddressDirectoryParser.parsePdf(bytes, region)
                    if (parsed.isEmpty()) {
                        failed.add(link.title)
                    } else {
                        entries.addAll(parsed)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed.add("${link.title} (${describeError(e)})")
                }
            }

            if (entries.isEmpty()) {
                if (cached != null) {
                    return@withLock AddressDirectoryResult(
                        entries = cached.entries,
                        fromCache = true,
                        updatedAt = formatDirectoryTime(cached.savedAt),
                        warning = "Не вдалося оновити довідник (${failed.joinToString("; ").take(180)}). Показано збережену версію."
                    )
                }
                error("Не вдалося завантажити PDF-довідники: ${failed.joinToString("; ").take(200)}")
            }

            val savedAt = System.currentTimeMillis()
            writeDirectoryCache(DirectoryCache(savedAt, linksKey, entries))
            AddressDirectoryResult(
                entries = entries,
                fromCache = false,
                updatedAt = formatDirectoryTime(savedAt),
                warning = if (failed.isNotEmpty()) {
                    "Частину довідників не вдалося обробити: ${failed.joinToString("; ").take(180)}"
                } else {
                    null
                }
            )
        }
    }
}
