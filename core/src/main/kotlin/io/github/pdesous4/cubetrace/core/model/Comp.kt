package io.github.pdesous4.cubetrace.core.model

import io.github.pdesous4.cubetrace.core.stats.averageOf

/** Solves per comp round (WCA ao5). */
const val COMP_ROUND_SIZE = 5

/** What each mode allows. The UI hides what's not allowed and repositories refuse it. */
object ModeRules {
    fun canRetry(mode: SolveMode): Boolean = mode == SolveMode.PRACTICE

    /**
     * Practice solves can always be deleted. A comp solve only while its round is
     * the current one: the session's newest round, open or just finished, and not
     * abandoned (e.g. to drop a mis-start). Once the next round starts, earlier
     * rounds are locked. [rounds] are the solve's session rounds, oldest first;
     * rounds of other sessions are ignored.
     */
    fun canDelete(solve: Solve, rounds: List<CompRound>): Boolean {
        if (solve.mode == SolveMode.PRACTICE) return true
        val round = rounds.firstOrNull { it.id == solve.roundId } ?: return false
        val newest = rounds.lastOrNull { it.sessionId == round.sessionId }
        return newest?.id == round.id && round.abandonedAt == null
    }

    /** Comp always uses inspection; practice follows the user's setting. */
    fun inspectionEnabled(mode: SolveMode, practiceInspection: Boolean): Boolean =
        mode == SolveMode.COMP || practiceInspection
}

/**
 * A WCA-style round of [COMP_ROUND_SIZE] comp solves.
 *
 * A round is open until its last solve lands ([completedAt]) or the user
 * gives up on it ([abandonedAt]). An abandoned round keeps its solves but has
 * no result.
 */
data class CompRound(
    val id: String,
    val sessionId: String,
    val event: String?,
    val startedAt: Long,
    val completedAt: Long? = null,
    val abandonedAt: Long? = null,
) {
    val isOpen: Boolean get() = completedAt == null && abandonedAt == null
}

/** A round with its solves, oldest first. */
data class CompRoundWithSolves(val round: CompRound, val solves: List<Solve>) {
    /** The round's ao5 in ms at the default 0.01 s precision. See [resultMs]. */
    val result: Double? get() = resultMs(2)

    /**
     * The round's ao5 in ms (+Infinity for DNF), with singles counted at [decimals] places
     * (see [Solve.countedMs]), or null if unfinished or abandoned.
     */
    fun resultMs(decimals: Int): Double? =
        if (round.completedAt != null && solves.size == COMP_ROUND_SIZE) averageOf(solves.map { it.countedMs(decimals) }) else null
}
