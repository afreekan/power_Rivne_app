package ua.rivne.svitlo.data

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.json.JSONObject
import java.util.Locale

data class AddressEntry(
    val region: String,
    val community: String,
    val locality: String,
    val address: String,
    val queue: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("region", region)
        put("community", community)
        put("locality", locality)
        put("address", address)
        put("queue", queue)
    }

    companion object {
        fun fromJson(obj: JSONObject): AddressEntry? {
            val queue = obj.optString("queue")
            if (queue !in ALL_QUEUES) return null
            return AddressEntry(
                region = obj.optString("region", "Рівне"),
                community = obj.optString("community"),
                locality = obj.optString("locality"),
                address = obj.optString("address"),
                queue = queue
            )
        }
    }
}

data class AddressSearchResult(
    val entry: AddressEntry,
    val houseMatched: Boolean
)

data class AddressSearchOutcome(
    val results: List<AddressSearchResult> = emptyList(),
    val totalMatches: Int = 0,
    val houseMatched: Boolean = false,
    val streetMatched: Boolean = false,
    val parsedStreet: String = "",
    val parsedHouse: String? = null
)

data class AddressDirectoryResult(
    val entries: List<AddressEntry>,
    val fromCache: Boolean,
    val updatedAt: String,
    val warning: String? = null
)

/**
 * Розбір офіційних PDF-довідників ПрАТ «Рівнеобленерго» (місто Рівне та Рівненська область).
 * PDF-файли містять текстові таблиці, тому використовується PDFBox-Android без OCR.
 */
object AddressDirectoryParser {
    private val trailingQueueRegex = Regex("""^(.*?)(?:^|\s)([1-6])\s*[,.]\s*([12])\s*$""")
    private val pageNumberRegex = Regex("""^ст\.\s*\d+\s*з\s*\d+$""", RegexOption.IGNORE_CASE)
    private val hromadaWithRestRegex = Regex("""^([А-ЯІЇЄҐA-Z][\p{L}'’\-]*(?:ська|цька|зька))\s+(.+)$""")
    private val pureNumberRegex = Regex("""^\d{1,4}$""")
    private val leadingNumberRegex = Regex("""^\d{1,4}\s+(?=\D)""")
    private val houseTokenRegex = Regex("""^\d{1,4}(?:[а-яіїєґa-z])?(?:[/-]\d{1,4}(?:[а-яіїєґa-z])?)?$""")

    private val noisePrefixes = listOf(
        "графік погодинного відключення",
        "назви населених пунктів",
        "назви вулиць",
        "назви територій",
        "назва територіальної",
        "які відключаються",
        "номери будинків",
        "або підприємств"
    )

    private val noiseExact = setOf(
        "№", "п/п", "підчерга", "назва", "територіальної", "громади", "черга №", "черга"
    )

    private val stopWords = setOf(
        "вул", "вулиця", "улиця", "ул", "улица", "пров", "провулок", "переулок",
        "просп", "проспект", "бульв", "бульвар", "пл", "площа", "шосе", "наб", "набережна",
        "смт", "м", "с", "село", "місто", "рівне", "рівненська", "область", "обл",
        "і", "й", "та", "по", "на", "в", "у", "з", "від", "до"
    )

    fun parsePdf(bytes: ByteArray, region: String): List<AddressEntry> {
        val document = PDDocument.load(bytes)
        val text = try {
            // Важливо: без сортування за позицією PDFBox зберігає порядок рядків таблиці.
            PDFTextStripper().getText(document)
        } finally {
            document.close()
        }
        return parseText(text, region)
    }

    fun parseText(text: String, region: String): List<AddressEntry> {
        val lines = text.lineSequence()
            .map { normalizeSpaces(it) }
            .filter { it.isNotEmpty() && !isNoise(it) }
            .toList()

        return if (region.contains("област", ignoreCase = true)) {
            parseOblast(lines, region)
        } else {
            parseRivne(lines, region)
        }
    }

    private fun parseRivne(lines: List<String>, region: String): List<AddressEntry> {
        val entries = mutableListOf<AddressEntry>()
        val buffer = mutableListOf<String>()

        for (line in lines) {
            val match = trailingQueueRegex.matchEntire(line)
            if (match != null) {
                val prefix = match.groupValues[1].trim()
                val queue = "${match.groupValues[2]}.${match.groupValues[3]}"
                if (prefix.isNotEmpty()) buffer.add(prefix)

                val parts = buffer.toMutableList()
                while (parts.isNotEmpty() && pureNumberRegex.matches(parts.first())) {
                    parts.removeAt(0)
                }
                if (parts.isNotEmpty()) {
                    parts[0] = parts[0].replace(leadingNumberRegex, "")
                }
                val address = parts.joinToString(" ").trim(' ', ',', ';')
                if (address.isNotEmpty()) {
                    entries.add(
                        AddressEntry(
                            region = region,
                            community = "м. Рівне",
                            locality = "м. Рівне",
                            address = address,
                            queue = queue
                        )
                    )
                }
                buffer.clear()
            } else {
                buffer.add(line)
            }
        }
        return entries
    }

    private fun parseOblast(lines: List<String>, region: String): List<AddressEntry> {
        val entries = mutableListOf<AddressEntry>()
        val buffer = mutableListOf<String>()

        for (line in lines) {
            val match = trailingQueueRegex.matchEntire(line)
            if (match != null) {
                val prefix = match.groupValues[1].trim()
                val queue = "${match.groupValues[2]}.${match.groupValues[3]}"
                if (prefix.isNotEmpty()) buffer.add(prefix)

                if (buffer.isNotEmpty()) {
                    val parts = buffer.toMutableList()
                    var community = parts.removeAt(0)
                    var locality = ""
                    val split = hromadaWithRestRegex.matchEntire(community)
                    if (split != null) {
                        community = split.groupValues[1]
                        locality = split.groupValues[2]
                    } else if (parts.isNotEmpty()) {
                        locality = parts.removeAt(0)
                    }
                    val address = parts.joinToString(" ").trim(' ', ',', ';').ifEmpty { "повністю" }
                    entries.add(
                        AddressEntry(
                            region = region,
                            community = community.trim(),
                            locality = locality.trim(),
                            address = address,
                            queue = queue
                        )
                    )
                }
                buffer.clear()
            } else {
                buffer.add(line)
            }
        }
        return entries
    }

    private fun normalizeSpaces(value: String): String =
        value.replace('\u00A0', ' ').replace(Regex("""\s+"""), " ").trim()

    private fun isNoise(line: String): Boolean {
        val lower = line.lowercase(Locale.forLanguageTag("uk-UA"))
        if (pageNumberRegex.matches(line)) return true
        if (lower in noiseExact) return true
        return noisePrefixes.any { lower.startsWith(it) }
    }

    fun normalizeForSearch(value: String): String {
        val lower = value.lowercase(Locale.forLanguageTag("uk-UA"))
            .replace('’', '\'')
            .replace('`', '\'')
            .replace('ʼ', '\'')
            .replace('№', ' ')
        return lower
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun search(
        entries: List<AddressEntry>,
        rawQuery: String,
        limit: Int = 40
    ): AddressSearchOutcome {
        val tokens = normalizeForSearch(rawQuery).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty() || entries.isEmpty()) return AddressSearchOutcome()

        val lastToken = tokens.last()
        val house = if (houseTokenRegex.matches(lastToken)) lastToken else null
        val rawStreetTokens = if (house != null) tokens.dropLast(1) else tokens
        val streetTokens = rawStreetTokens.filterNot { it in stopWords }
        if (streetTokens.isEmpty()) {
            return AddressSearchOutcome(parsedStreet = rawStreetTokens.joinToString(" "), parsedHouse = house)
        }

        val parsedStreet = streetTokens.joinToString(" ")
        val streetMatches = mutableListOf<AddressEntry>()
        val houseMatches = mutableListOf<AddressEntry>()
        val houseRegex = house?.let {
            Regex("""(?<![\p{L}\p{N}])${Regex.escape(it)}(?![\p{L}\p{N}])""")
        }

        for (entry in entries) {
            val haystack = normalizeForSearch(
                listOf(entry.region, entry.community, entry.locality, entry.address).joinToString(" ")
            )
            if (!streetTokens.all { haystack.contains(it) }) continue
            streetMatches.add(entry)
            if (houseRegex != null && houseRegex.containsMatchIn(haystack)) {
                houseMatches.add(entry)
            }
        }

        val useHouse = house != null && houseMatches.isNotEmpty()
        val matched = if (useHouse) houseMatches else streetMatches
        return AddressSearchOutcome(
            results = matched.take(limit).map { AddressSearchResult(it, houseMatched = useHouse) },
            totalMatches = matched.size,
            houseMatched = useHouse,
            streetMatched = streetMatches.isNotEmpty(),
            parsedStreet = parsedStreet,
            parsedHouse = house
        )
    }
}
