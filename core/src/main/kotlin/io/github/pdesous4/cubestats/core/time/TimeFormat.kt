package io.github.pdesous4.cubestats.core.time

import io.github.pdesous4.cubestats.core.model.PLUS_TWO_MS
import io.github.pdesous4.cubestats.core.model.Penalty
import kotlin.math.roundToLong

/** A time string parsed into raw ms (penalty NOT included) plus the penalty. */
data class ParsedTime(val timeMs: Long, val penalty: Penalty)

private val CLOCK = Regex("""^\d+(:\d+){0,2}(\.\d+)?$""")
private val DNF = Regex("""^DNF\s*(?:\((.*)\))?$""", RegexOption.IGNORE_CASE)

/**
 * Format ms as "12.34" or "1:02.34" (rounded to hundredths).
 * +Infinity → "DNF", null/NaN → "—".
 */
fun formatTime(ms: Double?): String {
    if (ms == null || ms.isNaN()) return "—"
    if (ms == Double.POSITIVE_INFINITY) return "DNF"
    val cs = (ms / 10).roundToLong()
    val minutes = cs / 6000
    val rest = cs % 6000
    val seconds = "${rest / 100}.${(rest % 100).toString().padStart(2, '0')}"
    return if (minutes > 0) "$minutes:${seconds.padStart(5, '0')}" else seconds
}

fun formatTime(ms: Long): String = formatTime(ms.toDouble())

/** Parse "12.34", "1:02.34" or "1:00:02.5" into ms. Returns null if it isn't a clock time. */
fun parseClock(text: String): Long? {
    val s = text.trim()
    if (!CLOCK.matches(s)) return null
    val total = s.split(':').fold(0.0) { acc, part -> acc * 60 + part.toDouble() }
    return (total * 1000).roundToLong()
}

/**
 * Parse a time as timers print it: "12.34", "1:02.34", "14.34+" (+2 already
 * included, so it is subtracted), "DNF" or "DNF(12.34)".
 */
fun parseTimeString(raw: String): ParsedTime? {
    var s = raw.trim()
    if (s.isEmpty()) return null
    DNF.matchEntire(s)?.let { m ->
        val inner = m.groupValues[1]
        return ParsedTime(if (inner.isEmpty()) 0 else parseClock(inner) ?: 0, Penalty.DNF)
    }
    var penalty = Penalty.OK
    if (s.endsWith('+')) {
        penalty = Penalty.PLUS2
        s = s.dropLast(1)
    }
    val ms = parseClock(s) ?: return null
    return ParsedTime(if (penalty == Penalty.PLUS2) ms - PLUS_TWO_MS else ms, penalty)
}
