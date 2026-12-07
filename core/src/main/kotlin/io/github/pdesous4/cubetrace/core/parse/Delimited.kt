package io.github.pdesous4.cubetrace.core.parse

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Minimal RFC 4180-style parser: quoted fields, escaped quotes, any single-char delimiter. Blank rows are dropped. */
fun parseDelimited(text: String, delimiter: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var inQuotes = false

    fun endRow() {
        row.add(field.toString())
        field.clear()
        if (row.any { it.isNotBlank() }) rows.add(row)
        row = mutableListOf()
    }

    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (inQuotes) {
            if (c == '"') {
                if (i + 1 < text.length && text[i + 1] == '"') {
                    field.append('"')
                    i++
                } else {
                    inQuotes = false
                }
            } else {
                field.append(c)
            }
        } else when (c) {
            '"' -> inQuotes = true
            delimiter -> {
                row.add(field.toString())
                field.clear()
            }
            '\n', '\r' -> {
                if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                endRow()
            }
            else -> field.append(c)
        }
        i++
    }
    endRow()
    return rows
}

/**
 * Pick the delimiter that splits the first few lines into the most fields (outside quotes).
 * Sampling several lines matters: Twisty Timer backups have a comma header but semicolon rows.
 */
fun detectDelimiter(text: String): Char {
    val sample = text.lineSequence().filter { it.isNotBlank() }.take(10).toList()
    var best = ','
    var bestCount = -1
    for (d in listOf(';', ',', '\t', '|')) {
        var count = 0
        for (line in sample) {
            var inQuotes = false
            for (c in line) {
                if (c == '"') inQuotes = !inQuotes else if (c == d && !inQuotes) count++
            }
        }
        if (count > bestCount) {
            best = d
            bestCount = count
        }
    }
    return best
}

private val NUMBER = Regex("""^\d+(\.\d+)?$""")
private val LOCAL_DATE_TIME_FORMATS = listOf(
    DateTimeFormatter.ISO_LOCAL_DATE_TIME,
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
    DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
)

/**
 * Parse a date cell into UTC epoch ms: epoch seconds, epoch ms, ISO instants/offsets,
 * or local date(-times) interpreted in [zone]. Returns null if nothing matches.
 */
fun parseDateCell(raw: String?, zone: ZoneId = ZoneId.systemDefault()): Long? {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return null
    if (NUMBER.matches(s)) {
        val n = s.toDouble()
        return (if (n > 1e11) n else n * 1000).toLong()
    }
    val parsers: List<(String) -> Long> = listOf<(String) -> Long>(
        { Instant.parse(it).toEpochMilli() },
        { OffsetDateTime.parse(it).toInstant().toEpochMilli() },
    ) + LOCAL_DATE_TIME_FORMATS.map { f -> { str: String -> LocalDateTime.parse(str, f).atZone(zone).toInstant().toEpochMilli() } } +
        { str: String -> LocalDate.parse(str).atStartOfDay(zone).toInstant().toEpochMilli() }
    for (parse in parsers) {
        try {
            return parse(s)
        } catch (_: DateTimeParseException) {
            // not this format; try the next one
        }
    }
    return null
}
