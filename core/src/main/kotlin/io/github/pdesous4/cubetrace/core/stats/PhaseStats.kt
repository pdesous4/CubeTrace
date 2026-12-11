package io.github.pdesous4.cubetrace.core.stats

import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.phaseDurations

/** One phase's numbers over the split solves. Times are ms. */
data class PhaseRow(
    val name: String,
    val mean: Double,
    val best: Double,
    /** Trimmed average of the latest 12 split solves; null with fewer. */
    val currentAo12: Double?,
    /** Best trimmed average of 12 consecutive split solves; null with fewer. */
    val bestAo12: Double?,
    /** This phase's share of the summed phase means, 0..1. */
    val share: Double,
)

/**
 * Per-phase stats for the solves whose splits fit the phases (plan §5.6/§5.9).
 *
 * DNFs are left out, like the overall mean. Phase times come from the raw time, so a +2
 * doesn't land in any phase. Solves without splits, or with a different number of them
 * (recorded before the phases changed), are skipped.
 */
data class PhaseSummary(
    val phases: List<String>,
    val rows: List<PhaseRow>,
    /** Indices into the input solves of the split solves, in order. */
    val solveIndices: List<Int>,
    /** Phase durations (ms) of each split solve, parallel to [solveIndices]. */
    val durations: List<List<Long>>,
    /** Solves left out as DNFs (checked first, so a DNF with splits counts here). */
    val skippedDnf: Int = 0,
    /** Solves left out because they have no splits. */
    val skippedNoSplits: Int = 0,
    /** Solves left out because their splits don't fit the phases (another phase count, or bad offsets). */
    val skippedMismatch: Int = 0,
) {
    val count: Int get() = solveIndices.size

    /** Rolling trimmed average of [n] split solves for each phase, parallel to [solveIndices]. */
    fun rolling(n: Int = 12): List<List<Double?>> =
        phases.indices.map { p -> rollingAverage(durations.map { it[p].toDouble() }, n) }
}

/** Per-phase stats of [solves] (oldest first) split into [phases]; null when there are no phases. */
fun phaseSummary(solves: List<Solve>, phases: List<String>): PhaseSummary? {
    if (phases.size < Phases.MIN) return null
    val indices = ArrayList<Int>()
    val durations = ArrayList<List<Long>>()
    var dnf = 0
    var noSplits = 0
    var mismatch = 0
    solves.forEachIndexed { i, s ->
        when {
            s.isDnf -> { dnf++; return@forEachIndexed }
            s.splits.isEmpty() -> { noSplits++; return@forEachIndexed }
        }
        val d = s.phaseDurations(phases.size) ?: run { mismatch++; return@forEachIndexed }
        indices += i
        durations += d
    }
    val means = phases.indices.map { p -> if (durations.isEmpty()) Double.NaN else durations.sumOf { it[p] }.toDouble() / durations.size }
    val total = means.sum()
    val rows = phases.mapIndexed { p, name ->
        val values = durations.map { it[p].toDouble() }
        val rolling = rollingAverage(values, 12)
        PhaseRow(
            name = name,
            mean = means[p],
            best = values.minOrNull() ?: Double.NaN,
            currentAo12 = rolling.lastOrNull(),
            bestAo12 = bestOf(rolling)?.value,
            share = if (total > 0) means[p] / total else Double.NaN,
        )
    }
    return PhaseSummary(phases, rows, indices, durations, dnf, noSplits, mismatch)
}
