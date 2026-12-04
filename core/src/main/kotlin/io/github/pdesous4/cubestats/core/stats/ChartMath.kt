package io.github.pdesous4.cubestats.core.stats

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** Value at quantile [q] (0..1) of sorted finite [sorted], linear interpolation. NaN when empty. */
fun quantile(sorted: List<Double>, q: Double): Double {
    if (sorted.isEmpty()) return Double.NaN
    val pos = q.coerceIn(0.0, 1.0) * (sorted.size - 1)
    val lo = floor(pos).toInt()
    val hi = ceil(pos).toInt()
    return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo)
}

/**
 * Top of a chart's y-axis that keeps outliers from flattening everything: Q3 + 3·IQR,
 * but never above the largest finite value. DNFs (+Infinity) are ignored. Null when there are no finite values.
 */
fun outlierCeiling(values: List<Double>): Double? {
    val sorted = values.filter { it.isFinite() }.sorted()
    if (sorted.isEmpty()) return null
    val q1 = quantile(sorted, 0.25)
    val q3 = quantile(sorted, 0.75)
    return minOf(sorted.last(), q3 + 3 * (q3 - q1))
}

/** Evenly spaced axis ticks. */
data class Ticks(val min: Double, val max: Double, val step: Double) {
    val values: List<Double>
        get() {
            val n = ((max - min) / step).toInt()
            return List(n + 1) { min + it * step }
        }
}

/**
 * "Nice" ticks (steps of 1, 2, 2.5 or 5 × 10^k) covering [lo]..[hi] with about [target] intervals.
 * The returned range is widened outward to whole steps.
 */
fun niceTicks(lo: Double, hi: Double, target: Int = 5): Ticks {
    require(lo.isFinite() && hi.isFinite()) { "range must be finite" }
    val a = minOf(lo, hi)
    var b = max(lo, hi)
    if (b - a < 1e-9) b = a + 1.0
    val raw = (b - a) / target.coerceAtLeast(1)
    val mag = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= raw }
    return Ticks(floor(a / step + 1e-9) * step, ceil(b / step - 1e-9) * step, step)
}
