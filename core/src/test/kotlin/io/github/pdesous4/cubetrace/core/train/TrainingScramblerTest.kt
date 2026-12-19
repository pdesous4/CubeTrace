package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.CrossSolver
import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Move
import io.github.pdesous4.cubetrace.core.cube.parseAlg
import io.github.pdesous4.cubetrace.core.cube.parseTurns
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrainingScramblerTest {
    private val scrambler = TrainingScrambler(Random(42))
    private fun u(k: Int) = List(k) { Move(Face.U, 1) }

    /** Some AUF, then [alg], leaves the state with [done] true. */
    private fun algWorks(state: Cube3, alg: String, done: (Cube3) -> Boolean) =
        (0 until 4).any { a -> done(state.apply(u(a)).applyTurns(parseTurns(alg)).normalized()) }

    private fun checkScramble(s: TrainingScramble) {
        val moves = parseAlg(s.scramble) // plain outer turns only
        assertTrue(moves.size in 1..21, "length ${moves.size}: ${s.scramble}")
    }

    @Test fun `case scrambles set up the case, for any cross colour`() {
        for (color in listOf(Face.U, Face.F)) {
            for (case in Cases.PLL + Cases.OLL.filterIndexed { i, _ -> i % 3 == 0 } + Cases.F2L.filterIndexed { i, _ -> i % 3 == 0 }) {
                val s = scrambler.forCase(case, color)
                checkScramble(s)
                assertEquals(case.key, s.caseKey)
                val state = TrainingScrambler.solveGripState(s.scramble, color)
                val ok = when (case.set) {
                    CaseSet.PLL -> algWorks(state, case.alg) { c -> (0 until 4).any { c.apply(u(it)).isSolved } }
                    CaseSet.OLL -> state.f2lSolved(Face.D) && algWorks(state, case.alg) { it.f2lSolved(Face.D) && it.faceOriented(Face.U) }
                    CaseSet.F2L -> CaseShape.otherSlotsSolved(state) && algWorks(state, case.alg) { it.f2lSolved(Face.D) }
                }
                assertTrue(ok, "${case.name} (cross $color): ${s.scramble}")
            }
        }
    }

    @Test fun `F2L scrambles put the pair in the chosen slot and tag it`() {
        for (slot in F2lSlot.entries) for (case in Cases.F2L.filterIndexed { i, _ -> i % 8 == 0 }) {
            if (case.algs(slot).isEmpty()) continue
            val s = scrambler.forCase(case, Face.U, slot = slot)
            checkScramble(s)
            assertEquals(CaseTag.of(case.key, slot), s.caseKey)
            val state = TrainingScrambler.solveGripState(s.scramble)
            assertTrue(CaseShape.otherSlotsSolved(state, slot), "${case.name} ${slot.name}: ${s.scramble}")
            assertTrue(algWorks(state, case.algs(slot).first()) { it.f2lSolved(Face.D) }, "${case.name} ${slot.name}: ${s.scramble}")
        }
        // F2L scrambles are short: a setup of at most 12 turns plus two AUFs.
        for (case in Cases.F2L) assertTrue(parseAlg(scrambler.forCase(case, Face.F).scramble).size <= 14, case.name)
        // OLL and PLL have no slots.
        assertEquals("oll:1", scrambler.forCase(Cases.OLL.first(), slot = F2lSlot.BL).caseKey)
    }

    @Test fun `random-state F2L keeps only the cross`() {
        repeat(10) {
            val s = scrambler.f2lRandomState(Face.U)
            checkScramble(s)
            assertEquals(null, s.caseKey)
            val state = TrainingScrambler.solveGripState(s.scramble, Face.U)
            assertTrue(state.crossSolved(Face.D))
            assertFalse(state.f2lSolved(Face.D))
        }
    }

    @Test fun `cross scrambles have the asked length`() {
        for (n in 1..CrossSolver.MAX_LENGTH) {
            val s = scrambler.cross(CrossOptions.exactly(n, setOf(Face.U)))
            checkScramble(s)
            assertEquals(n, CrossSolver.length(Cube3.SOLVED.apply(parseAlg(s.scramble)), Face.U), s.scramble)
            assertEquals(n, s.crossLength)
            assertEquals("cross:$n", s.caseKey)
        }
        repeat(10) {
            val s = scrambler.cross(CrossOptions(setOf(Face.D), 4, 6))
            assertTrue(CrossSolver.length(Cube3.SOLVED.apply(parseAlg(s.scramble)), Face.D) in 4..6)
        }
    }

    @Test fun `category scrambles for regular training sessions`() {
        val ll = TrainingScrambler.solveGripState(scrambler.forCategory("oll")!!.scramble)
        assertTrue(ll.f2lSolved(Face.D))
        val pll = TrainingScrambler.solveGripState(scrambler.forCategory("pll")!!.scramble)
        assertTrue(pll.f2lSolved(Face.D) && pll.faceOriented(Face.U))
        assertTrue(CaseShape.otherSlotsSolved(TrainingScrambler.solveGripState(scrambler.forCategory("ls")!!.scramble)))
        assertTrue(TrainingScrambler.solveGripState(scrambler.forCategory("f2l")!!.scramble).crossSolved(Face.D))
        assertEquals(null, scrambler.forCategory("full"))
        assertEquals(null, scrambler.forCategory("cross"))
    }

    @Test fun `grip colours and cross solution text`() {
        // White cross on the bottom, green in front: yellow on top, orange on the right.
        assertEquals(Face.D, CrossSolver.faceColor(Face.U, Face.U))
        assertEquals(Face.F, CrossSolver.faceColor(Face.F, Face.U))
        assertEquals(Face.L, CrossSolver.faceColor(Face.R, Face.U))
        assertEquals(Face.U, CrossSolver.faceColor(Face.D, Face.U))
        assertEquals(Face.D, CrossSolver.faceColor(Face.D, Face.D))
        val scramble = "R U F' L2 D B"
        val text = CrossSolver.solutionText(Cube3.SOLVED.apply(parseAlg(scramble)), Face.U)
        assertTrue(text.startsWith("z2 "))
        assertTrue(Cube3.SOLVED.apply(parseAlg(scramble)).applyTurns(parseTurns(text)).normalized().crossSolved(Face.U), text)
    }

    @Test fun `PLL arrows`() {
        fun arrows(id: String) = CaseShape.pllArrows(Cases.byKey("pll:$id")!!.state())
        assertEquals(4, arrows("T").size) // two corners and two edges swap
        assertEquals(3, arrows("Ua").size)
        assertEquals(4, arrows("H").size)
        assertEquals(3, arrows("Aa").size)
        assertEquals(emptyList(), CaseShape.pllArrows(Cube3.SOLVED))
        // Each arrow's target is another arrow's start: they form cycles.
        for (c in Cases.PLL) {
            val a = CaseShape.pllArrows(c.state())
            assertEquals(a.map { it.first }.toSet(), a.map { it.second }.toSet(), c.name)
        }
    }

    @Test fun `colour neutral cross lengths count the best colour`() {
        val all = Face.entries.toSet()
        for (n in 2..5) {
            val s = scrambler.cross(CrossOptions.exactly(n, all))
            val cube = Cube3.SOLVED.apply(parseAlg(s.scramble))
            val lengths = all.associateWith { CrossSolver.length(cube, it) }
            assertEquals(n, lengths.values.min(), s.scramble)
            assertEquals(lengths.filterValues { it == n }.keys, s.bestCrossColors)
        }
    }
}
