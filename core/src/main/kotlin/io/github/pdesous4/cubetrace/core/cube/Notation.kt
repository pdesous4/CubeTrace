package io.github.pdesous4.cubetrace.core.cube

/**
 * One turn in full 3x3 notation, as algorithms use it: outer turns (`R`), wide turns
 * (`r` or `Rw`), slices (`M`, `E`, `S`) and whole-cube rotations (`x`, `y`, `z`).
 *
 * [name] is the base without the suffix ("R", "r", "M", "x"); wide turns are stored in
 * lower case, so `Rw` becomes `r`. [quarterTurns] is 1, 2 or -1 as in [Move].
 */
data class Turn(val name: String, val quarterTurns: Int) {
    init {
        require(name in LAYERS) { "Unknown turn: '$name'" }
        require(quarterTurns == 1 || quarterTurns == 2 || quarterTurns == -1) { "quarterTurns must be 1, 2 or -1, was $quarterTurns" }
    }

    /** The face whose clockwise direction this turn follows. */
    internal val axis: Face get() = LAYERS.getValue(name).first

    /** Layers turned, as depths along [axis]: 1 is the outer face, 0 the middle, -1 the far side. */
    internal val depths: Set<Int> get() = LAYERS.getValue(name).second

    val isRotation: Boolean get() = name in ROTATIONS

    fun inverse(): Turn = if (quarterTurns == 2) this else Turn(name, -quarterTurns)

    override fun toString(): String = name + when (quarterTurns) { 1 -> ""; 2 -> "2"; else -> "'" }

    companion object {
        private val OUTER = setOf(1)
        private val WIDE = setOf(1, 0)
        private val MIDDLE = setOf(0)
        private val ALL = setOf(1, 0, -1)

        private val LAYERS: Map<String, Pair<Face, Set<Int>>> = buildMap {
            for (f in Face.entries) {
                put(f.name, f to OUTER)
                put(f.name.lowercase(), f to WIDE)
            }
            // M follows L, E follows D and S follows F.
            put("M", Face.L to MIDDLE)
            put("E", Face.D to MIDDLE)
            put("S", Face.F to MIDDLE)
            put("x", Face.R to ALL)
            put("y", Face.U to ALL)
            put("z", Face.F to ALL)
        }
        private val ROTATIONS = setOf("x", "y", "z")

        fun of(move: Move): Turn = Turn(move.face.name, move.quarterTurns)

        /** Parses one token such as `R`, `r'`, `Rw2`, `M2'`, `y'` or `U2'`. */
        fun parse(token: String): Turn {
            val m = TOKEN.matchEntire(token) ?: throw IllegalArgumentException("Unknown turn: '$token'")
            val (base, w, suffix) = m.destructured
            val name = if (w.isNotEmpty()) base.lowercase() else base
            val turns = when (suffix) {
                "" -> 1
                "'" -> -1
                "2", "2'", "'2" -> 2
                else -> throw IllegalArgumentException("Unknown turn: '$token'")
            }
            return Turn(name, turns)
        }

        private val TOKEN = Regex("([RLUDFBrludfbMESxyz])(w?)('|2'?|'2)?")
    }
}

/**
 * Parses an algorithm in full notation. Brackets and parentheses are ignored, so
 * `(R U R' U') y' [R' F R]` works; a trailing repeat count like `(R U R' U')2` is not supported.
 */
fun parseTurns(alg: String): List<Turn> =
    alg.replace(Regex("[()\\[\\]]"), " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map(Turn::parse)

fun List<Turn>.inverseTurns(): List<Turn> = asReversed().map { it.inverse() }

fun List<Turn>.toNotation(): String = joinToString(" ")
