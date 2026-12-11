package io.github.pdesous4.cubetrace.core.stats

import io.github.pdesous4.cubetrace.core.model.Solve
import java.time.Instant
import java.time.ZoneId

/** Solves that fall in one hour of the day or one day of the week. */
data class TimeBucket(
    val count: Int,
    val dnfs: Int,
    /** Mean of the non-DNF times, null when there are none. */
    val mean: Double?,
)

/** When the solves happen, in the local time zone. */
data class TimePatterns(
    /** 24 buckets, hour 0 (midnight to 1 am) first. */
    val byHour: List<TimeBucket>,
    /** 7 buckets, Monday first. */
    val byWeekday: List<TimeBucket>,
    /** Solves without a date, left out of both. */
    val undated: Int,
)

/**
 * Groups [solves] by local hour and weekday in [zone]. [values] are their counted times in the
 * same order (DNF = +Infinity), e.g. [Summary.values].
 */
fun timePatterns(solves: List<Solve>, values: List<Double>, zone: ZoneId): TimePatterns {
    require(solves.size == values.size) { "values must match solves" }
    val hours = List(24) { mutableListOf<Double>() }
    val days = List(7) { mutableListOf<Double>() }
    var undated = 0
    solves.forEachIndexed { i, s ->
        val at = s.solvedAt
        if (at == null) {
            undated++
            return@forEachIndexed
        }
        val t = Instant.ofEpochMilli(at).atZone(zone)
        hours[t.hour] += values[i]
        days[t.dayOfWeek.value - 1] += values[i]
    }
    fun bucket(list: List<Double>): TimeBucket {
        val finite = list.filter { it.isFinite() }
        return TimeBucket(list.size, list.size - finite.size, if (finite.isEmpty()) null else meanOf(finite))
    }
    return TimePatterns(hours.map(::bucket), days.map(::bucket), undated)
}
