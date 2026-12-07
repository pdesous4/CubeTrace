package io.github.pdesous4.cubetrace.core.cube

/** An outer face of a 3x3. Smart cubes report turns of these six faces only. */
enum class Face { U, D, L, R, F, B }

/**
 * One face turn in WCA notation.
 *
 * [quarterTurns] is 1 (clockwise), 2 (half turn) or -1 (counter-clockwise),
 * looking at the face.
 */
data class Move(val face: Face, val quarterTurns: Int) {
    init {
        require(quarterTurns == 1 || quarterTurns == 2 || quarterTurns == -1) {
            "quarterTurns must be 1, 2 or -1, was $quarterTurns"
        }
    }

    fun inverse(): Move = if (quarterTurns == 2) this else Move(face, -quarterTurns)

    override fun toString(): String = face.name + when (quarterTurns) {
        1 -> ""
        2 -> "2"
        else -> "'"
    }

    companion object {
        /** Parses one move such as `R`, `U'`, `F2` or `F2'`. */
        fun parse(token: String): Move {
            val face = token.firstOrNull()?.let { c -> Face.entries.firstOrNull { it.name[0] == c } }
                ?: throw IllegalArgumentException("Unknown move: '$token'")
            val turns = when (token.substring(1)) {
                "" -> 1
                "'" -> -1
                "2", "2'" -> 2
                else -> throw IllegalArgumentException("Unknown move: '$token'")
            }
            return Move(face, turns)
        }
    }
}

/** Parses a space-separated sequence of outer face turns, e.g. a 3x3 scramble. */
fun parseAlg(alg: String): List<Move> =
    alg.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map(Move::parse)

fun List<Move>.toAlgString(): String = joinToString(" ")

/** Inverse of a move sequence: reversed, each move inverted. */
fun List<Move>.inverse(): List<Move> = asReversed().map { it.inverse() }
