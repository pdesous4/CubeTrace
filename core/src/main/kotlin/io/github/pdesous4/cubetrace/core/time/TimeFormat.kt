package io.github.pdesous4.cubetrace.core.time

import io.github.pdesous4.cubetrace.core.model.PLUS_TWO_MS
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.truncateMs
import kotlin.math.roundToLong

/** A time string parsed into raw ms (penalty NOT included) plus the penalty. */
data class ParsedTime(val timeMs: Long, val penalty: Penalty)

private val CLOCK = Regex("""^\d+(:\d+){0,2}(\.\d+)?$""")
private val DNF = Regex("""^DNF\s*(?:\((.*)\))?$""", RegexOption.IGNORE_CASE)

/**
 * Format ms as "12.34" or "1:02.34", rounded (as WCA does for averages) to [decimals] places (2 or 3).
 * +Infinity → "DNF", null/NaN → "—".
 */
fun formatTime(ms: Double?, decimals: Int = 2): String {
    require(decimals == 2 || decimals == 3) { "decimals must be 2 or 3" }
    if (ms == null || ms.isNaN()) return "—"
    if (ms == Double.POSITIVE_INFINITY) return "DNF"
    val unitsPerSecond = if (decimals == 2) 100 else 1000
    val units = (ms * unitsPerSecond / 1000).roundToLong()
    val minutes = units / (60L * unitsPerSecond)
    val rest = units % (60L * unitsPerSecond)
    val seconds = "${rest / unitsPerSecond}.${(rest % unitsPerSecond).toString().padStart(decimals, '0')}"
    return if (minutes > 0) "$minutes:${seconds.padStart(decimals + 3, '0')}" else seconds
}

fun formatTime(ms: Long, decimals: Int = 2): String = formatTime(ms.toDouble(), decimals)

/**
 * A single as timers show it: "12.34", "14.34+" (+2 included) or "DNF(12.34)".
 * Singles are truncated, not rounded (WCA 9f1): 12.349 shows as 12.34.
 */
fun formatSolve(timeMs: Long, penalty: Penalty, decimals: Int = 2): String {
    val t = truncateMs(timeMs, decimals)
    return when (penalty) {
        Penalty.OK -> formatTime(t, decimals)
        Penalty.PLUS2 -> formatTime(t + PLUS_TWO_MS, decimals) + "+"
        Penalty.DNF -> "DNF(${formatTime(t, decimals)})"
    }
}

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
    // "+2" times include the 2 s, so one under 2 s can't be real.
    if (penalty == Penalty.PLUS2 && ms < PLUS_TWO_MS) return null
    return ParsedTime(if (penalty == Penalty.PLUS2) ms - PLUS_TWO_MS else ms, penalty)
}
