package io.github.pdesous4.cubetrace.core.cube

/**
 * A 3x3 as 54 stickers. Each sticker has a position and an outward normal on a grid where
 * x points to R, y to U and z to F (coordinates -1, 0 or 1), and the colour of the face it
 * belongs to when solved. Face turns rotate the stickers of one layer; centres never move,
 * so a sticker is in place when its colour is the face its normal points to.
 *
 * Immutable: [apply] returns a new cube.
 */
class Cube3 private constructor(private val stickers: List<Sticker>) {

    private data class Vec(val x: Int, val y: Int, val z: Int) {
        operator fun times(o: Vec) = x * o.x + y * o.y + z * o.z
        fun cross(o: Vec) = Vec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
        operator fun plus(o: Vec) = Vec(x + o.x, y + o.y, z + o.z)
        operator fun times(k: Int) = Vec(x * k, y * k, z * k)
        val nonZero get() = listOf(x, y, z).count { it != 0 }
    }

    private data class Sticker(val pos: Vec, val normal: Vec, val color: Face)

    private val byPlace: Map<Pair<Vec, Vec>, Face> by lazy { stickers.associate { (it.pos to it.normal) to it.color } }

    fun apply(move: Move): Cube3 {
        val a = AXIS.getValue(move.face)
        // A clockwise quarter turn (looking at the face) is -90° about the outward axis:
        // v' = a(a·v) - a×v. Half turns apply it twice, counter-clockwise three times.
        val times = when (move.quarterTurns) { 1 -> 1; 2 -> 2; else -> 3 }
        fun rot(v: Vec): Vec { var r = v; repeat(times) { r = a * (a * r) + a.cross(r) * -1 }; return r }
        return Cube3(stickers.map { if (it.pos * a == 1) Sticker(rot(it.pos), rot(it.normal), it.color) else it })
    }

    fun apply(moves: List<Move>): Cube3 = moves.fold(this) { c, m -> c.apply(m) }

    val isSolved: Boolean get() = stickers.all(::inPlace)

    /** The four edges around [face] are solved: the cross built on that face. */
    fun crossSolved(face: Face): Boolean = piecesSolved(face) { p, d -> d == 1 && p.nonZero == 2 }

    /** The first two layers are solved, counted from [face] (the cross face). */
    fun f2lSolved(face: Face): Boolean = piecesSolved(face) { _, d -> d >= 0 }

    /** Every sticker on [face] shows that face's colour (e.g. the last layer is oriented). */
    fun faceOriented(face: Face): Boolean {
        val n = AXIS.getValue(face)
        return stickers.filter { it.normal == n }.all { it.color == face }
    }

    /** Stickers of the pieces whose position p has depth d = p·(towards [face]) matching [select]. */
    private fun piecesSolved(face: Face, select: (Vec, Int) -> Boolean): Boolean {
        val a = AXIS.getValue(face)
        return stickers.filter { select(it.pos, it.pos * a) }.all(::inPlace)
    }

    private fun inPlace(s: Sticker) = s.color == FACE_OF.getValue(s.normal)

    override fun equals(other: Any?) = other is Cube3 && byPlace == other.byPlace
    override fun hashCode() = byPlace.hashCode()

    companion object {
        private val AXIS = mapOf(
            Face.R to Vec(1, 0, 0), Face.L to Vec(-1, 0, 0),
            Face.U to Vec(0, 1, 0), Face.D to Vec(0, -1, 0),
            Face.F to Vec(0, 0, 1), Face.B to Vec(0, 0, -1),
        )
        private val FACE_OF = AXIS.entries.associate { (f, v) -> v to f }

        val SOLVED: Cube3 = run {
            val range = -1..1
            val stickers = buildList {
                for (x in range) for (y in range) for (z in range) {
                    val p = Vec(x, y, z)
                    for ((face, n) in AXIS) if (p * n == 1) add(Sticker(p, n, face))
                }
            }
            check(stickers.size == 54)
            Cube3(stickers)
        }

        /** The opposite face: the last layer when [face] holds the cross. */
        fun opposite(face: Face): Face = when (face) {
            Face.U -> Face.D; Face.D -> Face.U
            Face.L -> Face.R; Face.R -> Face.L
            Face.F -> Face.B; Face.B -> Face.F
        }
    }
}

/** What a scramble leaves solved, i.e. what kind of practice it sets up. */
enum class ScrambleKind {
    /** Nothing solved: a regular scramble. */
    REGULAR,
    /** A cross solved, F2L not: F2L (pairs) practice. */
    F2L,
    /** F2L solved, last layer not oriented: OLL or full last layer practice. */
    LAST_LAYER,
    /** F2L solved and the last layer oriented: PLL practice. */
    PLL,
}

/**
 * Classifies a 3x3 scramble by applying it to a solved cube. Checks every face, since some
 * generators build the cross on a face other than D. Returns null for text that isn't a
 * sequence of outer face turns (rotations, wide moves, other puzzles) or leaves the cube solved.
 */
fun classifyScramble(scramble: String): ScrambleKind? {
    if (scramble.isBlank()) return null
    val moves = runCatching { parseAlg(scramble) }.getOrNull() ?: return null
    val cube = Cube3.SOLVED.apply(moves)
    if (cube.isSolved) return null
    for (face in Face.entries) {
        if (cube.f2lSolved(face)) {
            return if (cube.faceOriented(Cube3.opposite(face))) ScrambleKind.PLL else ScrambleKind.LAST_LAYER
        }
    }
    return if (Face.entries.any(cube::crossSolved)) ScrambleKind.F2L else ScrambleKind.REGULAR
}
