package io.github.pdesous4.cubetrace.core.stats

/**
 * What a PB was beaten against: the solve's own session, or every session of its category
 * (same event and category, the pool of the "All" stats). A category PB is a session PB too.
 */
enum class PbScope { SESSION, CATEGORY }

/** A personal best set by the newest solve: a single, or an average whose window ends on it. */
data class NewPb(val label: String, val valueMs: Double, val scope: PbScope = PbScope.SESSION)

/**
 * A solve's PBs for display: every category PB, plus the session PBs they don't already cover.
 * A session PB is covered when the category one has the same kind and value; it can differ when
 * the category's newest window mixes in solves from other sessions.
 */
fun combinePbs(session: List<NewPb>, category: List<NewPb>): List<NewPb> {
    val cat = category.map { it.copy(scope = PbScope.CATEGORY) }
    val own = session.map { it.copy(scope = PbScope.SESSION) }
        .filter { s -> cat.none { it.label == s.label && kotlin.math.abs(it.valueMs - s.valueMs) < PB_EPSILON_MS } }
    return cat + own
}

/**
 * Rolling sums drift by float rounding, so a fresh mean can differ from an equal earlier one
 * in the last bits. A PB must win by more than this (in ms).
 */
private const val PB_EPSILON_MS = 1e-6

/**
 * The PBs a new solve sets. [before] summarizes the earlier solves (same filter and decimals),
 * and [next] is the new solve's counted time (+Infinity for DNF). Only the newest window of each
 * average is computed, so this stays cheap on long sessions. A PB must beat an existing best,
 * so the first single or average of a kind doesn't count, and neither does a DNF.
 * [labels] limits the kinds checked (null = all).
 */
fun newPbs(before: Summary, next: Double, labels: Set<String>? = null): List<NewPb> {
    val found = mutableListOf<NewPb>()
    fun check(label: String, value: Double, priorBest: Double?) {
        if (labels != null && label !in labels) return
        if (!value.isFinite() || priorBest == null || !priorBest.isFinite()) return
        if (value < priorBest - PB_EPSILON_MS) found += NewPb(label, value)
    }
    check("single", next, before.best)
    for (row in before.averages) {
        if (labels != null && row.label !in labels) continue
        if (before.count + 1 < row.size) continue
        val window = before.values.subList(before.count - (row.size - 1), before.count) + next
        // Means (mo3) aren't trimmed; every aoN is. Matches how [summarize] builds each row.
        val value = if (row.label.startsWith("mo")) meanOf(window) else averageOf(window)
        check(row.label, value, row.best)
    }
    return found
}

/** True when a comp round's [result] (ms, +Infinity for DNF) beats every earlier finished round in [earlier]. */
fun beatsRounds(result: Double?, earlier: List<Double>): Boolean {
    if (result == null || !result.isFinite()) return false
    val best = earlier.filter { it.isFinite() }.minOrNull() ?: return false
    return result < best - PB_EPSILON_MS
}
