package io.github.pdesous4.cubetrace.core.train

import cs.min2phase.Search
import cs.min2phase.Tools
import io.github.pdesous4.cubetrace.core.cube.CrossSolver
import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Move
import io.github.pdesous4.cubetrace.core.cube.Turn
import io.github.pdesous4.cubetrace.core.cube.inverseTurns
import io.github.pdesous4.cubetrace.core.cube.parseAlg
import io.github.pdesous4.cubetrace.core.cube.parseTurns
import io.github.pdesous4.cubetrace.core.cube.toNotation
import kotlin.random.Random
import kotlin.random.asJavaRandom

/** What the cross trainer asks for: optimal cross length in [minLength]..[maxLength], on one of [colors]. */
data class CrossOptions(val colors: Set<Face>, val minLength: Int = 1, val maxLength: Int = CrossSolver.MAX_LENGTH) {
    init {
        require(colors.isNotEmpty()) { "Pick at least one cross colour" }
        require(minLength in 1..maxLength && maxLength <= CrossSolver.MAX_LENGTH) { "Bad cross length range $minLength..$maxLength" }
    }

    val colorNeutral: Boolean get() = colors.size > 1

    companion object {
        /** Exactly [n] moves. */
        fun exactly(n: Int, colors: Set<Face>) = CrossOptions(colors, n, n)
    }
}

/** A training scramble and what it sets up. */
data class TrainingScramble(
    /** WCA notation, applied in WCA orientation (white top, green front). */
    val scramble: String,
    /** The case tag stored on the solve ("oll:27", "cross:6"), or null for random-state F2L. */
    val caseKey: String?,
    /** For cross scrambles: the optimal length on the best of the chosen colours, and those colours. */
    val crossLength: Int? = null,
    val bestCrossColors: Set<Face> = emptySet(),
)

/**
 * Training scrambles (plan §5.15). Most are random state: the target state is built in the
 * solve grip (cross colour on D) on [Cube3], turned to WCA orientation, and solved by min2phase;
 * the scramble is that solution inverted, so it looks like any other ~20-move scramble and never
 * gives the case away. F2L cases get short scrambles instead (3 to 12 turns), since a 20-move
 * scramble takes longer than the case.
 *
 * Colours are named by their WCA home face: U white, D yellow, F green, B blue, R red, L orange.
 * The default cross colour is white ([Face.U]), solved on the bottom.
 *
 * Thread-safe (min2phase search is synchronized). The first scramble builds min2phase's
 * tables, which takes a moment; do it off the UI thread.
 */
class TrainingScrambler(private val random: Random = Random.Default) {
    private val search = Search()
    private val javaRandom = random.asJavaRandom()

    /**
     * One of [case]'s states with random AUFs (and random permutation for OLL), with an F2L pair
     * in [slot]. The solve is tagged with the case and slot ([CaseTag]). OLL and PLL get a
     * random-state scramble; F2L gets a short one ([f2lCase]).
     */
    fun forCase(case: AlgCase, crossColor: Face = Face.U, alg: String = case.alg, slot: F2lSlot = F2lSlot.FR): TrainingScramble {
        if (case.set == CaseSet.F2L) return f2lCase(case, crossColor, slot)
        val s = F2lSlot.FR
        val turns = parseTurns(alg)
        // As in AlgCase.state: undo the alg from the grip it ends in, since it may rotate the cube.
        val end = Cube3.SOLVED.applyTurns(turns)
        val undo = Cube3.ROTATIONS.first { end.applyTurns(it).centresHome }.inverseTurns() + turns.inverseTurns()
        val start = when (case.set) {
            CaseSet.PLL -> Cube3.SOLVED.apply(auf())
            CaseSet.OLL -> randomPermutedLastLayer()
            CaseSet.F2L -> randomLastLayer()
        }
        val state = start.applyTurns(undo).normalized().apply(auf()).reoriented(s.viewTurns)
        return TrainingScramble(scrambleFor(state, crossColor), CaseTag.of(case.key, s))
    }

    /**
     * A short scramble for an F2L case: one of its setups ([F2L_SETUPS], 3 to 12 turns) between
     * random AUFs, which also vary the last layer. A setup is written for the front-right slot in
     * the solve grip, so its turns are renamed for [slot] (the case seen after the slot's view
     * turn) and then for WCA orientation (the grip for [crossColor], undone).
     */
    private fun f2lCase(case: AlgCase, crossColor: Face, slot: F2lSlot): TrainingScramble {
        // A site setup already puts the pair in its slot; a short front-right setup is turned there.
        val siteSetup = if (slot == F2lSlot.FR) null else F2L_SLOT_SETUPS[CaseTag.slotKey(case.key, slot)]
        val setup = parseTurns(siteSetup ?: F2L_SETUPS.getValue(case.key).random(random))
        val solveGrip = auf().map(Turn::of) + setup + auf().map(Turn::of)
        val view = if (siteSetup != null) emptyList() else slot.viewTurns
        val wca = (view + CrossSolver.gripFor(crossColor).inverseTurns()).fold(solveGrip) { turns, rotation ->
            AlgStyle.rotated(turns, rotation).drop(1)
        }
        return TrainingScramble(wca.toNotation(), CaseTag.of(case.key, slot))
    }

    /** F2L solved, the last layer random (OLL and PLL practice, or whole last layer). */
    fun lastLayer(crossColor: Face = Face.U): TrainingScramble = TrainingScramble(scrambleFor(randomLastLayer(), crossColor), caseKey = null)

    /**
     * A scramble that matches a training [category] of a regular 3x3 session, or null when
     * regular scrambles fit (full solves, cross, cross+F2L, custom). OLL and LL get a random last
     * layer, PLL a random PLL case, Last slot a random F2L pair case, F2L random-state F2L.
     */
    fun forCategory(category: String, crossColor: Face = Face.U): TrainingScramble? = when (category) {
        "f2l" -> f2lRandomState(crossColor)
        "oll", "ll" -> lastLayer(crossColor)
        "pll" -> forCase(Cases.PLL.random(random), crossColor)
        "ls" -> forCase(Cases.F2L.random(random), crossColor)
        else -> null
    }

    /** Cross solved on [crossColor], everything else random: practise F2L (all four pairs). */
    fun f2lRandomState(crossColor: Face = Face.U): TrainingScramble =
        TrainingScramble(scrambleFor(crossSolved(randomCube()), crossColor), caseKey = null)

    /** A full random-state scramble: the cross is a uniformly random state of the chosen length. */
    fun cross(options: CrossOptions): TrainingScramble {
        var best: Pair<Cube3, Int>? = null
        repeat(MAX_CROSS_TRIES) {
            val n = random.nextInt(options.minLength, options.maxLength + 1)
            val color = options.colors.random(random)
            // Solve the cross of a random cube, then set up a random cross of length n. The rest
            // of the cube stays uniformly random (each step is a fixed bijection of the cosets).
            val solveGrip = crossSolved(randomCube()).apply(CrossSolver.randomCrossSetup(n, random))
            val wca = toWcaGrip(solveGrip, color)
            val shortest = options.colors.minOf { CrossSolver.length(wca, it) }
            if (shortest in options.minLength..options.maxLength) return crossResult(wca, options)
            // Colour neutral: another colour is shorter. Keep the closest try in case none fits.
            if (best == null || shortest > best!!.second) best = wca to shortest
        }
        return crossResult(best!!.first, options)
    }

    private fun crossResult(wca: Cube3, options: CrossOptions): TrainingScramble {
        val lengths = options.colors.associateWith { CrossSolver.length(wca, it) }
        val shortest = lengths.values.min()
        return TrainingScramble(
            scramble = solveToScramble(wca),
            caseKey = "cross:$shortest",
            crossLength = shortest,
            bestCrossColors = lengths.filterValues { it == shortest }.keys,
        )
    }

    private fun randomCube(): Cube3 = Cube3.fromFacelets(Tools.randomCube(javaRandom))

    private fun crossSolved(cube: Cube3): Cube3 = cube.apply(CrossSolver.solve(cube, Face.D))

    /** F2L solved, the last layer in a random state (random PLL and OLL with random AUFs). */
    private fun randomLastLayer(): Cube3 {
        val oll = Cases.OLL.random(random)
        val skip = random.nextInt(58) == 0 // about how often OLL skips
        val c = randomPermutedLastLayer()
        return if (skip) c else c.applyTurns(parseTurns(oll.alg).inverseTurns()).normalized().apply(auf())
    }

    /** F2L solved, last layer oriented and randomly permuted. */
    private fun randomPermutedLastLayer(): Cube3 {
        val skip = random.nextInt(72) == 0 // about how often PLL skips
        var c = Cube3.SOLVED.apply(auf())
        if (!skip) c = c.applyTurns(parseTurns(Cases.PLL.random(random).alg).inverseTurns()).normalized()
        return c.apply(auf())
    }

    private fun auf(): List<Move> = when (random.nextInt(4)) {
        0 -> emptyList()
        1 -> listOf(Move(Face.U, 1))
        2 -> listOf(Move(Face.U, 2))
        else -> listOf(Move(Face.U, -1))
    }

    /** [solveGrip] has the cross colour on D; the scramble is for WCA orientation. */
    private fun scrambleFor(solveGrip: Cube3, crossColor: Face): String = solveToScramble(toWcaGrip(solveGrip, crossColor))

    private fun toWcaGrip(solveGrip: Cube3, crossColor: Face): Cube3 = solveGrip.reoriented(CrossSolver.gripFor(crossColor).inverseTurns())

    private fun solveToScramble(wca: Cube3): String {
        val result = search.solution(wca.toFacelets(), 21, 100_000_000L, 0L, Search.INVERSE_SOLUTION).trim()
        check(!result.startsWith("Error")) { "min2phase: $result for ${wca.toFacelets()}" }
        return result.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }

    companion object {
        private const val MAX_CROSS_TRIES = 2000

        /** The state a scramble leaves, seen in the solve grip for [crossColor] (for checks and diagrams). */
        fun solveGripState(scramble: String, crossColor: Face = Face.U): Cube3 =
            Cube3.SOLVED.apply(parseAlg(scramble)).reoriented(CrossSolver.gripFor(crossColor))
    }
}
