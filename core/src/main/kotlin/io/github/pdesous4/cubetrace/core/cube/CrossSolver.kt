package io.github.pdesous4.cubetrace.core.cube

import kotlin.random.Random

/**
 * Optimal cross solutions for any cross colour.
 *
 * Only the four cross edges matter. Each is tracked by where its cross-colour sticker is:
 * one of the 24 edge sticker places, which gives its slot and flip at once. A state is the
 * four places packed in base 24; a breadth-first search from the solved cross fills a
 * distance table over all 190,080 reachable states once (a few milliseconds). From any
 * state, a move that lowers the distance by one is always on an optimal path, so following
 * the table down gives an optimal solution.
 *
 * Colours other than D are handled by [Cube3.reoriented]: the cube is turned so the cross
 * colour is on D, and the solution is given for that grip, after the rotation from [gripFor].
 */
object CrossSolver {
    /** Longest optimal cross: every cross can be solved in 8 moves or fewer. */
    const val MAX_LENGTH = 8

    /** The 18 outer face turns, in the order of the move tables. */
    val MOVES: List<Move> = Face.entries.flatMap { f -> listOf(1, 2, -1).map { Move(f, it) } }

    /** The 24 edge sticker places as (position, normal). */
    private val PLACES: List<Pair<Vec3, Vec3>> = buildList {
        for (x in -1..1) for (y in -1..1) for (z in -1..1) {
            val p = Vec3(x, y, z)
            if (p.nonZero != 2) continue
            for (n in Vec3.AXIS.values) if (p * n == 1) add(p to n)
        }
    }.also { check(it.size == 24) }
    private val PLACE_INDEX = PLACES.withIndex().associate { (i, p) -> p to i }

    /** MOVE_TABLE[m][place] = where a sticker at place goes under MOVES[m]. */
    private val MOVE_TABLE: Array<IntArray> = Array(MOVES.size) { m ->
        val move = MOVES[m]
        val a = Vec3.AXIS.getValue(move.face)
        IntArray(24) { i ->
            val (pos, normal) = PLACES[i]
            if (pos * a == 1) PLACE_INDEX.getValue(pos.turned(a, move.quarterTurns) to normal.turned(a, move.quarterTurns)) else i
        }
    }

    /** The D sticker of the DF, DR, DB and DL edges, in that order. */
    private val SIDES = listOf(Face.F, Face.R, Face.B, Face.L)
    private val D = Vec3.AXIS.getValue(Face.D)
    private val SOLVED_STATE = pack(SIDES.map { PLACE_INDEX.getValue(D + Vec3.AXIS.getValue(it) to D) })

    private const val SIZE = 24 * 24 * 24 * 24

    /** Optimal number of moves to solve the D cross from each state; -1 = unreachable. */
    private val DISTANCE: ByteArray by lazy {
        val dist = ByteArray(SIZE) { -1 }
        dist[SOLVED_STATE] = 0
        var frontier = intArrayOf(SOLVED_STATE)
        var depth = 0
        while (frontier.isNotEmpty()) {
            val next = ArrayList<Int>()
            for (s in frontier) for (m in MOVES.indices) {
                val t = move(s, m)
                if (dist[t] < 0) { dist[t] = (depth + 1).toByte(); next += t }
            }
            frontier = next.toIntArray()
            depth++
        }
        dist
    }

    /** States by optimal length (index 0..8), for drawing a cross of a given length uniformly. */
    private val BY_LENGTH: List<IntArray> by lazy {
        val lists = List(MAX_LENGTH + 1) { ArrayList<Int>() }
        for (s in 0 until SIZE) { val d = DISTANCE[s]; if (d >= 0) lists[d.toInt()] += s }
        lists.map { it.toIntArray() }
    }

    /** How many cross states there are of each optimal length 0..8 (sums to 190,080). */
    val lengthCounts: List<Int> get() = BY_LENGTH.map { it.size }

    private fun pack(places: List<Int>) = ((places[0] * 24 + places[1]) * 24 + places[2]) * 24 + places[3]

    private fun move(state: Int, m: Int): Int {
        val t = MOVE_TABLE[m]
        val p3 = state % 24; val p2 = state / 24 % 24; val p1 = state / 576 % 24; val p0 = state / 13824
        return ((t[p0] * 24 + t[p1]) * 24 + t[p2]) * 24 + t[p3]
    }

    /** The D-cross state of [cube], which must have its centres home. */
    private fun stateOf(cube: Cube3): Int {
        val places = SIDES.map { side ->
            PLACES.indices.first { i ->
                val (pos, normal) = PLACES[i]
                if (cube.colorAt(pos, normal) != Face.D) return@first false
                val other = Vec3.AXIS.values.first { it != normal && pos * it == 1 }
                cube.colorAt(pos, other) == side
            }
        }
        return pack(places)
    }

    /**
     * The rotation that puts [color] (named by its home face: U white, D yellow, F green, B blue,
     * R red, L orange) on D, keeping as much of the grip as possible: none for D, z2 for U,
     * x' for F, x for B, z for R, z' for L.
     */
    fun gripFor(color: Face): List<Turn> = parseTurns(
        when (color) {
            Face.D -> ""
            Face.U -> "z2"
            Face.F -> "x'"
            Face.B -> "x"
            Face.R -> "z"
            Face.L -> "z'"
        },
    )

    /**
     * The colour (by WCA home face) on [face] when the cube is held for a [crossColor] cross,
     * e.g. U is yellow (D) and R is orange (L) for a white cross held with green in front.
     */
    fun faceColor(face: Face, crossColor: Face): Face = Cube3.SOLVED.applyTurns(gripFor(crossColor)).sticker(face, 4)

    /** An optimal [color] cross solution as text with its grip rotation first, e.g. "z2 R U' F2 D". */
    fun solutionText(cube: Cube3, color: Face): String =
        (gripFor(color).map { it.toString() } + solve(cube, color).map { it.toString() }).joinToString(" ")

    /** Optimal number of moves to solve the [color] cross of [cube]. */
    fun length(cube: Cube3, color: Face = Face.D): Int = DISTANCE[stateOf(cube.normalized().reoriented(gripFor(color)))].toInt()

    /**
     * One optimal cross solution for [color], in the grip after [gripFor]: the moves only, the
     * rotation is not included.
     */
    fun solve(cube: Cube3, color: Face = Face.D): List<Move> {
        var s = stateOf(cube.normalized().reoriented(gripFor(color)))
        val out = ArrayList<Move>()
        while (DISTANCE[s] > 0) {
            val d = DISTANCE[s]
            val m = MOVES.indices.first { DISTANCE[move(s, it)] == (d - 1).toByte() }
            out += MOVES[m]
            s = move(s, m)
        }
        return out
    }

    /**
     * Cross solutions for [color] up to [extraMoves] longer than optimal, best first: shorter
     * ones first, then the easier to execute (fewer B turns, then fewer D turns). Like [solve],
     * the moves are for the grip after [gripFor].
     *
     * Every solution is free of waste: no two turns of the same face in a row, opposite faces
     * in one fixed order (so "U D" and "D U" aren't both listed), every turn changes the cross,
     * and the cross is solved only by the last turn. At most [perLength] solutions are kept per
     * length, so long lists stay quick.
     */
    fun solutions(cube: Cube3, color: Face = Face.D, extraMoves: Int = 2, perLength: Int = 8): List<List<Move>> {
        val start = stateOf(cube.normalized().reoriented(gripFor(color)))
        val optimal = DISTANCE[start].toInt()
        val result = ArrayList<List<Move>>()
        val path = ArrayList<Move>()
        for (length in optimal..optimal + extraMoves) {
            val found = ArrayList<List<Move>>()
            fun search(s: Int, last: Face?) {
                val depth = path.size
                if (depth == length) {
                    if (DISTANCE[s].toInt() == 0) found += path.toList()
                    return
                }
                val d = DISTANCE[s].toInt()
                if (d == 0 || depth + d > length) return
                for (m in MOVES.indices) {
                    val face = MOVES[m].face
                    if (face == last) continue
                    if (last != null && face == Cube3.opposite(last) && face.ordinal < last.ordinal) continue
                    val next = move(s, m)
                    if (next == s) continue
                    path += MOVES[m]
                    search(next, face)
                    path.removeAt(path.lastIndex)
                    if (found.size >= SEARCH_CAP) return
                }
            }
            search(start, null)
            result += found.sortedWith(compareBy({ it.count { m -> m.face == Face.B } }, { it.count { m -> m.face == Face.D } }, { it.toAlgString() }))
                .take(if (length == optimal) maxOf(perLength, 1) else perLength)
        }
        return result
    }

    /** How many solutions of one length the search collects before ranking. */
    private const val SEARCH_CAP = 400

    /**
     * Moves that take the solved D cross to a uniformly random cross state of optimal
     * [length]: the inverse of that state's optimal solution.
     */
    internal fun randomCrossSetup(length: Int, random: Random): List<Move> {
        require(length in 0..MAX_LENGTH) { "Cross length must be 0..$MAX_LENGTH, was $length" }
        val states = BY_LENGTH[length]
        var s = states[random.nextInt(states.size)]
        val solution = ArrayList<Move>()
        while (DISTANCE[s] > 0) {
            val d = DISTANCE[s]
            val m = MOVES.indices.first { DISTANCE[move(s, it)] == (d - 1).toByte() }
            solution += MOVES[m]
            s = move(s, m)
        }
        return solution.inverse()
    }
}
