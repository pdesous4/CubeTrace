package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.ScrambleKind
import io.github.pdesous4.cubetrace.core.cube.classifyScramble
import io.github.pdesous4.cubetrace.core.cube.parseAlg
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CalibrationTest {
    @Test fun `every last layer algorithm keeps F2L solved`() {
        for (alg in LastLayerScrambles.ALGS) {
            val cube = Cube3.SOLVED.apply(parseAlg(alg))
            assertTrue(cube.f2lSolved(Face.D), alg)
            assertTrue(!cube.isSolved, "$alg does something")
        }
    }

    @Test fun `generated scrambles are last layer scrambles the detector recognises`() {
        val random = Random(7)
        val scrambles = List(200) { LastLayerScrambles.generate(random) }
        assertTrue(scrambles.all { classifyScramble(it) == ScrambleKind.LAST_LAYER })
        assertTrue(scrambles.distinct().size > 150, "varied")
        assertTrue(scrambles.all { it.split(" ").size <= 32 }, "short enough to apply by hand")
    }

    @Test fun `simplify merges and cancels turns of the same face`() {
        fun s(alg: String) = LastLayerScrambles.simplify(parseAlg(alg)).joinToString(" ")
        assertEquals("U2 R", s("U U R"))
        assertEquals("R", s("U U' R"))
        assertEquals("U'", s("U2 U"))
        assertEquals("", s("R U U' R'"))
    }

    @Test fun `remaining solves count up to the detector's thresholds`() {
        val full = Session("a", "Main", "333", solves = List(30) { Solve(12_000) } + Solve(9_000, Penalty.DNF))
        val cross = Session("b", "Cross", "333", solves = List(40) { Solve(2_000) }, category = "cross")
        val counts = Calibration.counts(listOf(full, cross))
        assertEquals(30, counts[Categories.FULL], "DNFs don't count")
        assertEquals(20, Calibration.remaining(Categories.FULL, counts.getValue(Categories.FULL)))
        assertEquals(0, Calibration.remaining("cross", counts.getValue("cross")))
        assertEquals(25, Calibration.remaining("oll", counts.getValue("oll")))
        assertTrue(Calibration.usesLastLayerScrambles("ll"))
        assertTrue(!Calibration.usesLastLayerScrambles(Categories.CROSS_F2L))
    }
}
