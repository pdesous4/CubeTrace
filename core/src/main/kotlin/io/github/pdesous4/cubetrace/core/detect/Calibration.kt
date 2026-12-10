package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Session

/**
 * The calibration wizard (plan §5.14): collects enough of the user's own solves per category
 * for [CategoryDetector] to judge imported sessions by their times. F2L and PLL need none,
 * since their training scrambles give them away. OLL and LL steps record into 3x3 sessions of
 * that category, which get random last layer scrambles (TimerController, plan §5.15).
 */
object Calibration {
    /** Categories that can be calibrated, in wizard order. Full is the fallback reference and always required. */
    val CATEGORIES = listOf(Categories.FULL, "cross", Categories.CROSS_F2L, "oll", "ll")

    /** Solves (not DNF) a category needs to count as a reference. */
    fun target(category: String): Int =
        if (category == Categories.FULL) CategoryDetector.MIN_FULL_SOLVES else CategoryDetector.MIN_TRAINING_SOLVES

    /** Timed (not DNF) 3x3 solves per calibratable category in [references], the user's own sessions. */
    fun counts(references: List<Session>): Map<String, Int> =
        CATEGORIES.associateWith { c -> references.filter { it.category == c }.sumOf { s -> s.solves.count { !it.isDnf } } }

    /** Solves still missing for [category] when the user already has [have]. */
    fun remaining(category: String, have: Int): Int = (target(category) - have).coerceAtLeast(0)

    /** OLL and LL are timed on last layer scrambles; the others on regular ones. */
    fun usesLastLayerScrambles(category: String): Boolean = category == "oll" || category == "ll"

    /** What to do in each solve of a step. */
    fun instruction(category: String): String = when (category) {
        Categories.FULL -> "Solve the whole cube as usual."
        "cross" -> "Solve only the cross, then stop the timer."
        Categories.CROSS_F2L -> "Solve the cross and F2L, then stop the timer."
        "oll" -> "F2L is already solved. Do OLL only, then stop the timer."
        "ll" -> "F2L is already solved. Solve the last layer (OLL and PLL)."
        else -> ""
    }
}
