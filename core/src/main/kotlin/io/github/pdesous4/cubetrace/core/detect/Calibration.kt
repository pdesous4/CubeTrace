package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Move
import io.github.pdesous4.cubetrace.core.cube.ScrambleKind
import io.github.pdesous4.cubetrace.core.cube.classifyScramble
import io.github.pdesous4.cubetrace.core.cube.inverse
import io.github.pdesous4.cubetrace.core.cube.parseAlg
import io.github.pdesous4.cubetrace.core.cube.toAlgString
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Session
import kotlin.random.Random

/**
 * The calibration wizard (plan §5.14): collects enough of the user's own solves per category
 * for [CategoryDetector] to judge imported sessions by their times. F2L and PLL need none,
 * since their training scrambles give them away.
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

/**
 * Last layer training scrambles, which TNoodle doesn't make: the inverse of two random
 * F2L-preserving algorithms with random U turns between them. Not random-state, but every
 * scramble leaves F2L solved and the last layer unoriented, which is all calibration needs.
 */
object LastLayerScrambles {
    /** Algorithms that keep F2L (cross on D) solved, outer face turns only. Checked by tests. */
    internal val ALGS = listOf(
        "R U R' U R U2 R'", // Sune
        "R U2 R' U' R U' R'", // Antisune
        "F R U R' U' F'", // OLL 45
        "R U R' U' R' F R F'", // OLL 33
        "R U2 R2 U' R2 U' R2 U2 R", // OLL 22 (Pi)
        "R U R' U R U' R' U R U2 R'", // OLL 21 (H)
        "R U R' U' R' F R2 U' R' U' R U R' F'", // T perm
        "R U R' F' R U R' U' R' F R2 U' R'", // Jb perm
        "R U' R U R U R U' R' U' R2", // Ua perm
        "F R U' R' U' R U R' F' R U R' U' R' F R F'", // Y perm
        "R U' L' U R' U' L", // Niklas
    )

    fun generate(random: Random = Random.Default): String {
        repeat(100) {
            val solution = mutableListOf<Move>()
            repeat(2) { // two keeps scrambles near 20 moves
                solution += auf(random)
                solution += parseAlg(ALGS.random(random))
            }
            solution += auf(random)
            val scramble = simplify(solution.inverse()).toAlgString()
            if (classifyScramble(scramble) == ScrambleKind.LAST_LAYER) return scramble
        }
        error("Couldn't make a last layer scramble")
    }

    private fun auf(random: Random): List<Move> = when (random.nextInt(4)) {
        0 -> emptyList()
        1 -> listOf(Move(Face.U, 1))
        2 -> listOf(Move(Face.U, 2))
        else -> listOf(Move(Face.U, -1))
    }

    /** Merges neighbouring turns of the same face (U U' cancels, U U becomes U2). */
    internal fun simplify(moves: List<Move>): List<Move> {
        val out = ArrayDeque<Move>()
        for (m in moves) {
            val last = out.lastOrNull()
            if (last == null || last.face != m.face) {
                out.addLast(m)
                continue
            }
            out.removeLast()
            when (Math.floorMod(last.quarterTurns + m.quarterTurns, 4)) {
                1 -> out.addLast(Move(m.face, 1))
                2 -> out.addLast(Move(m.face, 2))
                3 -> out.addLast(Move(m.face, -1))
            }
        }
        return out.toList()
    }
}
