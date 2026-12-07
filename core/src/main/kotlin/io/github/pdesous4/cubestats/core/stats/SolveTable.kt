package io.github.pdesous4.cubestats.core.stats

import io.github.pdesous4.cubestats.core.model.Solve

/**
 * One row of the solves table.
 *
 * [number] counts only solves that are in the stats (1-based), so it matches the averages;
 * it is null for solves left out (retries when "include retries" is off).
 * [ao5]/[ao12] are the rolling averages ending at this solve.
 */
data class SolveRow(
    val solve: Solve,
    val number: Int?,
    val ao5: Double?,
    val ao12: Double?,
)

enum class SolveSort { NEWEST, OLDEST, FASTEST, SLOWEST }

enum class PenaltyFilter { ALL, OK, PLUS2, DNF }

/**
 * Builds table rows for [solves] (one mode, chronological). Solves that [filter] rejects
 * (other modes) are dropped; solves it rejects only because they are retries are kept but unnumbered.
 */
fun solveRows(solves: List<Solve>, filter: SolveFilter, decimals: Int = 2): List<SolveRow> {
    val shown = solves.filter { filter.copy(includeRetries = true).matches(it) }
    val counted = shown.filter(filter::matches)
    val values = counted.map { it.countedMs(decimals) }
    val ao5 = rollingAverage(values, 5)
    val ao12 = rollingAverage(values, 12)
    val indexById = HashMap<String, Int>(counted.size * 2)
    counted.forEachIndexed { i, s -> indexById[s.id] = i }
    return shown.map { s ->
        val i = indexById[s.id]
        if (i == null) SolveRow(s, null, null, null) else SolveRow(s, i + 1, ao5[i], ao12[i])
    }
}

/** Search (comment or scramble text, case-insensitive), penalty filter and sort over [rows]. */
fun queryRows(
    rows: List<SolveRow>,
    sort: SolveSort = SolveSort.NEWEST,
    penalty: PenaltyFilter = PenaltyFilter.ALL,
    search: String = "",
    commentedOnly: Boolean = false,
): List<SolveRow> {
    val q = search.trim()
    val kept = rows.filter { r ->
        val s = r.solve
        (penalty == PenaltyFilter.ALL || s.penalty.name == penalty.name) &&
            (!commentedOnly || s.comment.isNotBlank()) &&
            (q.isEmpty() || s.comment.contains(q, ignoreCase = true) || s.scramble.contains(q, ignoreCase = true))
    }
    // Ties (and solves without a date) keep their chronological order.
    return when (sort) {
        SolveSort.OLDEST -> kept
        SolveSort.NEWEST -> kept.asReversed()
        SolveSort.FASTEST -> kept.sortedBy { it.solve.effectiveMs }
        SolveSort.SLOWEST -> kept.sortedByDescending { it.solve.effectiveMs } // DNFs first
    }
}
