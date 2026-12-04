package io.github.pdesous4.cubestats.core.model

import io.github.pdesous4.cubestats.core.stats.averageOf

/** Solves per comp round (WCA ao5). */
const val COMP_ROUND_SIZE = 5

/** What each mode allows. The UI hides what's not allowed and repositories refuse it. */
object ModeRules {
    fun canRetry(mode: SolveMode): Boolean = mode == SolveMode.PRACTICE

    /** Comp solves can get +2/DNF but are never deleted, as in a real competition. */
    fun canDelete(solve: Solve): Boolean = solve.mode == SolveMode.PRACTICE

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
    /** The round's ao5 in ms (+Infinity for DNF), or null if unfinished or abandoned. */
    val result: Double?
        get() = if (round.completedAt != null && solves.size == COMP_ROUND_SIZE) averageOf(solves.map { it.effectiveMs }) else null
}
