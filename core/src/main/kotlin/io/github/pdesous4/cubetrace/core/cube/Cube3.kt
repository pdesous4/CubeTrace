package io.github.pdesous4.cubetrace.core.cube

/**
 * A 3x3 as 54 stickers. Each sticker has a position and an outward normal on a grid where
 * x points to R, y to U and z to F (coordinates -1, 0 or 1), and the colour of the face it
 * belongs to when solved (WCA orientation: U white, F green, so colours are named by face).
 *
 * Outer face turns never move centres, so a sticker is in place when its colour is the face
 * its normal points to. Slices and rotations ([apply] with a [Turn]) do move centres; call
 * [normalized] before asking whether anything is solved.
 *
 * Immutable: every operation returns a new cube.
 */
class Cube3 private constructor(private val stickers: List<Sticker>) {

    private data class Sticker(val pos: Vec3, val normal: Vec3, val color: Face)

    private val byPlace: Map<Pair<Vec3, Vec3>, Face> by lazy { stickers.associate { (it.pos to it.normal) to it.color } }

    fun apply(move: Move): Cube3 = turn(move.face, setOf(1), move.quarterTurns)

    fun apply(moves: List<Move>): Cube3 = moves.fold(this) { c, m -> c.apply(m) }

    fun apply(turn: Turn): Cube3 = turn(turn.axis, turn.depths, turn.quarterTurns)

    fun applyTurns(turns: List<Turn>): Cube3 = turns.fold(this) { c, t -> c.apply(t) }

    /** Applies an algorithm in full notation (wide turns, slices, rotations), then [normalized]. */
    fun applyAlg(alg: String): Cube3 = applyTurns(parseTurns(alg)).normalized()

    private fun turn(face: Face, depths: Set<Int>, quarterTurns: Int): Cube3 {
        val a = Vec3.AXIS.getValue(face)
        return Cube3(stickers.map { if (it.pos * a in depths) Sticker(it.pos.turned(a, quarterTurns), it.normal.turned(a, quarterTurns), it.color) else it })
    }

    /** Centres are where they belong (U centre on top, F centre in front, ...). */
    val centresHome: Boolean get() = stickers.filter { it.pos.nonZero == 1 }.all(::inPlace)

    /**
     * The same physical cube held in the standard orientation: rotated (x/y/z) so that every
     * centre is home. Needed after slices or rotations, before checking what is solved.
     */
    fun normalized(): Cube3 {
        if (centresHome) return this
        return ROTATIONS.asSequence().map(::applyTurns).first { it.centresHome }
    }

    val isSolved: Boolean get() = stickers.all(::inPlace)

    /** The four edges around [face] are solved: the cross built on that face. */
    fun crossSolved(face: Face): Boolean = piecesSolved(face) { p, d -> d == 1 && p.nonZero == 2 }

    /** The first two layers are solved, counted from [face] (the cross face). */
    fun f2lSolved(face: Face): Boolean = piecesSolved(face) { _, d -> d >= 0 }

    /** Every sticker on [face] shows that face's colour (e.g. the last layer is oriented). */
    fun faceOriented(face: Face): Boolean {
        val n = Vec3.AXIS.getValue(face)
        return stickers.filter { it.normal == n }.all { it.color == face }
    }

    /** Stickers of the pieces whose position p has depth d = p·(towards [face]) matching [select]. */
    private fun piecesSolved(face: Face, select: (Vec3, Int) -> Boolean): Boolean {
        val a = Vec3.AXIS.getValue(face)
        return stickers.filter { select(it.pos, it.pos * a) }.all(::inPlace)
    }

    private fun inPlace(s: Sticker) = s.color == Vec3.FACE_OF.getValue(s.normal)

    /** The colour at a sticker place. */
    internal fun colorAt(pos: Vec3, normal: Vec3): Face = byPlace.getValue(pos to normal)

    /**
     * Where the piece with exactly the colours [colors] is: its position and the normal of its
     * [ref] sticker (which gives its orientation). The cube must have its centres home.
     */
    internal fun locate(colors: Set<Face>, ref: Face): Pair<Vec3, Vec3> {
        val n = colors.size
        for (s in stickers) {
            if (s.color != ref || s.pos.nonZero != n) continue
            val here = Vec3.AXIS.values.filter { s.pos * it == 1 }.map { colorAt(s.pos, it) }.toSet()
            if (here == colors) return s.pos to s.normal
        }
        throw IllegalArgumentException("No piece $colors")
    }

    /** The colour of sticker [index] (0–8, reading order) on [face], in the [toFacelets] layout. */
    fun sticker(face: Face, index: Int): Face {
        val (pos, normal) = faceletPlace(face, index)
        return colorAt(pos, normal)
    }

    /**
     * The 54-character facelet string used by Kociemba solvers (min2phase): faces in the order
     * U R F D L B, each read row by row as seen from outside (U with B at the top, D with F at
     * the top, side faces with U at the top).
     */
    fun toFacelets(): String = buildString(54) {
        for (face in FACELET_ORDER) for (i in 0 until 9) append(sticker(face, i).name)
    }

    /**
     * The cube after the whole-cube [rotation], with colours renamed so the centres are home
     * again. The result is the same state seen from the new grip: if [rotation] brings the
     * white face to D, a white cross shows up as a D cross. [reoriented] with the inverse
     * rotation undoes it.
     */
    fun reoriented(rotation: List<Turn>): Cube3 {
        require(rotation.all { it.isRotation }) { "Only x, y and z rotations: $rotation" }
        val turned = applyTurns(rotation)
        val rename = Face.entries.associate { f -> turned.colorAt(Vec3.AXIS.getValue(f), Vec3.AXIS.getValue(f)) to f }
        return Cube3(turned.stickers.map { it.copy(color = rename.getValue(it.color)) })
    }

    override fun equals(other: Any?) = other is Cube3 && byPlace == other.byPlace
    override fun hashCode() = byPlace.hashCode()
    override fun toString() = toFacelets()

    companion object {
        val SOLVED: Cube3 = run {
            val range = -1..1
            val stickers = buildList {
                for (x in range) for (y in range) for (z in range) {
                    val p = Vec3(x, y, z)
                    for ((face, n) in Vec3.AXIS) if (p * n == 1) add(Sticker(p, n, face))
                }
            }
            check(stickers.size == 54)
            Cube3(stickers)
        }

        /** Faces in facelet-string order. */
        val FACELET_ORDER = listOf(Face.U, Face.R, Face.F, Face.D, Face.L, Face.B)

        /** Reads a [toFacelets] string (letters U R F D L B). Doesn't check the cube is solvable. */
        fun fromFacelets(facelets: String): Cube3 {
            require(facelets.length == 54) { "Need 54 facelets, got ${facelets.length}" }
            val stickers = FACELET_ORDER.flatMapIndexed { fi, face ->
                (0 until 9).map { i ->
                    val (pos, normal) = faceletPlace(face, i)
                    val c = facelets[fi * 9 + i]
                    Sticker(pos, normal, Face.entries.firstOrNull { it.name[0] == c } ?: throw IllegalArgumentException("Bad facelet '$c'"))
                }
            }
            return Cube3(stickers)
        }

        /** The facelet index (0–8) on the face [normal] points to, of the sticker at [pos]. */
        internal fun faceletIndex(pos: Vec3, normal: Vec3): Pair<Face, Int> {
            val face = Vec3.FACE_OF.getValue(normal)
            return face to (0 until 9).first { faceletPlace(face, it).first == pos }
        }

        /** Position and normal of sticker [index] on [face] in the facelet layout. */
        private fun faceletPlace(face: Face, index: Int): Pair<Vec3, Vec3> {
            val row = index / 3
            val col = index % 3
            val pos = when (face) {
                Face.U -> Vec3(col - 1, 1, row - 1)
                Face.R -> Vec3(1, 1 - row, 1 - col)
                Face.F -> Vec3(col - 1, 1 - row, 1)
                Face.D -> Vec3(col - 1, -1, 1 - row)
                Face.L -> Vec3(-1, 1 - row, col - 1)
                Face.B -> Vec3(1 - col, 1 - row, -1)
            }
            return pos to Vec3.AXIS.getValue(face)
        }

        /** The 24 whole-cube orientations as rotation sequences, identity first. */
        val ROTATIONS: List<List<Turn>> = run {
            val tops = listOf("", "x", "x2", "x'", "z", "z'")
            val turns = listOf("", "y", "y2", "y'")
            tops.flatMap { t -> turns.map { y -> parseTurns("$t $y") } }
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
