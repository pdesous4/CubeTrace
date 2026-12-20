package io.github.pdesous4.cubetrace.core.stats

import kotlin.math.ceil
import kotlin.math.floor

/** One bin of a time histogram: solves with a time in [fromMs, toMs). */
data class HistBin(val fromMs: Double, val toMs: Double, val count: Int)

/**
 * A histogram of solve times. [values] are counted times (see Solve.countedMs); DNFs (+Infinity)
 * are not in the bins, they are counted in [dnfs]. [meanMs] and [medianMs] are over the finite times.
 */
data class Histogram(val bins: List<HistBin>, val binWidthMs: Double, val dnfs: Int, val meanMs: Double?, val medianMs: Double?) {
    val total: Int get() = bins.sumOf { it.count }
}

/** Bin widths that read well, in ms (0.1 s up to a minute). */
private val NICE_WIDTHS = listOf(100.0, 200.0, 250.0, 500.0, 1_000.0, 2_000.0, 5_000.0, 10_000.0, 15_000.0, 30_000.0, 60_000.0)

/**
 * Bins [values] with the smallest nice width that keeps the bins within [maxBins], starting at a
 * multiple of the width. Empty bins are kept so the x axis is continuous.
 */
fun histogram(values: List<Double>, maxBins: Int = 30): Histogram {
    require(maxBins >= 1) { "maxBins must be at least 1" }
    val finite = values.filter { it.isFinite() }.sorted()
    val dnfs = values.size - finite.size
    if (finite.isEmpty()) return Histogram(emptyList(), NICE_WIDTHS.first(), dnfs, null, null)

    val lo = finite.first()
    val hi = finite.last()
    val width = NICE_WIDTHS.firstOrNull { w -> binsFor(lo, hi, w) <= maxBins } ?: NICE_WIDTHS.last()
    val start = floor(lo / width) * width
    val n = binsFor(lo, hi, width)
    val counts = IntArray(n)
    for (v in finite) counts[((v - start) / width).toInt().coerceAtMost(n - 1)]++
    val bins = List(n) { i -> HistBin(start + i * width, start + (i + 1) * width, counts[i]) }

    val mean = finite.sum() / finite.size
    val median = if (finite.size % 2 == 1) finite[finite.size / 2] else (finite[finite.size / 2 - 1] + finite[finite.size / 2]) / 2
    return Histogram(bins, width, dnfs, mean, median)
}

/** How many bins of [width] cover [lo]..[hi] from the multiple of [width] at or below [lo]. */
private fun binsFor(lo: Double, hi: Double, width: Double): Int {
    val start = floor(lo / width) * width
    return ceil((hi - start) / width).toInt().coerceAtLeast(1).let { if (hi == start + it * width) it + 1 else it }
}
