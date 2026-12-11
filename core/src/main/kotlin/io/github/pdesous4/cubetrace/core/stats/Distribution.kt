package io.github.pdesous4.cubetrace.core.stats

import kotlin.math.ceil
import kotlin.math.floor

/** The percentiles shown by default. */
val DEFAULT_PERCENTILES = listOf(10, 25, 50, 75, 90)

/**
 * The [p]th percentile (1..99) of [values] by nearest rank, with DNFs (+Infinity) counted as the
 * slowest. It is the smallest result that at least p% of [values] are at or under, so it is the
 * inverse of [subXRate]: "p70 is 12.40" means 70% of the solves are 12.40 or faster.
 * +Infinity when the rank lands on a DNF, NaN when [values] is empty.
 */
fun percentile(values: List<Double>, p: Int): Double = percentiles(values, listOf(p)).single()

/** [percentile] for each of [ps], sorting [values] once. */
fun percentiles(values: List<Double>, ps: List<Int> = DEFAULT_PERCENTILES): List<Double> {
    require(ps.all { it in 1..99 }) { "percentiles must be 1..99" }
    if (values.isEmpty()) return ps.map { Double.NaN }
    val sorted = values.sorted() // +Infinity sorts last
    return ps.map { p -> sorted[(ceil(p / 100.0 * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)] }
}

/** Percentiles of a rolling series such as ao5: the windows that exist (DNF averages count as slowest). */
fun seriesPercentiles(series: List<Double?>, ps: List<Int> = DEFAULT_PERCENTILES): List<Double> =
    percentiles(series.filterNotNull(), ps)

/**
 * Round sub-X targets worth showing for [values]: multiples of a step (whole seconds for most
 * times, wider for slow events) between the 10th and 90th percentile of the finite times, at most
 * [max] of them. Empty when there are no finite times.
 */
fun subXThresholds(values: List<Double>, max: Int = 5): List<Double> {
    val finite = values.filter { it.isFinite() }
    if (finite.isEmpty()) return emptyList()
    val lo = percentile(finite, 10)
    val hi = percentile(finite, 90)
    val step = listOf(1_000.0, 2_000.0, 5_000.0, 10_000.0, 15_000.0, 30_000.0, 60_000.0)
        .firstOrNull { (floor(hi / it) - floor(lo / it)) <= max } ?: 60_000.0
    val first = floor(lo / step) * step + step
    val out = generateSequence(first) { it + step }.takeWhile { it <= hi }.take(max).toList()
    // Everything within one step (a very consistent session): offer the step above the median.
    return out.ifEmpty { listOf(floor(percentile(finite, 50) / step) * step + step) }
}
