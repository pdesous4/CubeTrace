package io.github.pdesous4.cubestats.core.stats

import io.github.pdesous4.cubestats.core.model.Penalty
import io.github.pdesous4.cubestats.core.model.Solve
import kotlin.math.sqrt

/** Current and best value of one rolling average (e.g. ao12) plus the full series for charts. */
data class AverageRow(
    val label: String,
    val size: Int,
    val current: Double?,
    val best: Double?,
    val bestIndex: Int,
    val series: List<Double?>,
)

data class Summary(
    val count: Int,
    val dnfs: Int,
    val plus2s: Int,
    val best: Double?,
    val worst: Double?,
    /** Mean of all non-DNF solves. */
    val mean: Double?,
    /** Sample standard deviation of non-DNF solves. */
    val stdDev: Double?,
    /** Sum of all non-DNF effective times. */
    val totalTimeMs: Double,
    /** Effective time of every solve, in order. */
    val values: List<Double>,
    /** mo3 first, then ao5, ao12, ao50, ao100, ao1000. */
    val averages: List<AverageRow>,
) {
    fun average(label: String): AverageRow? = averages.firstOrNull { it.label == label }
}

val AVERAGE_SIZES = listOf(5, 12, 50, 100, 1000)

/**
 * Compute every summary stat for [solves], which must be in chronological order.
 * Singles are truncated to [decimals] places first (see [Solve.countedMs]).
 */
fun summarize(solves: List<Solve>, decimals: Int = 2): Summary {
    val values = solves.map { it.countedMs(decimals) }
    val finite = values.filter { it.isFinite() }
    val mean = if (finite.isEmpty()) null else meanOf(finite)
    val stdDev = if (finite.size > 1 && mean != null) {
        var ss = 0.0
        for (v in finite) ss += (v - mean) * (v - mean)
        sqrt(ss / (finite.size - 1))
    } else {
        null
    }

    fun row(label: String, size: Int, series: List<Double?>): AverageRow {
        val b = bestOf(series)
        return AverageRow(label, size, series.lastOrNull(), b?.value, b?.index ?: -1, series)
    }

    return Summary(
        count = values.size,
        dnfs = values.size - finite.size,
        plus2s = solves.count { it.penalty == Penalty.PLUS2 },
        best = finite.minOrNull(),
        worst = finite.maxOrNull(),
        mean = mean,
        stdDev = stdDev,
        totalTimeMs = finite.sum(),
        values = values,
        averages = listOf(row("mo3", 3, rollingMean(values, 3))) +
            AVERAGE_SIZES.map { n -> row("ao$n", n, rollingAverage(values, n)) },
    )
}

/** Share (0..1) of solves under [thresholdMs]. DNFs count as not under. NaN when empty. */
fun subXRate(values: List<Double>, thresholdMs: Double): Double =
    if (values.isEmpty()) Double.NaN else values.count { it < thresholdMs }.toDouble() / values.size
