package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.cube.ScrambleKind
import io.github.pdesous4.cubetrace.core.cube.classifyScramble
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.train.TrainingScrambler
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CalibrationTest {
    @Test fun `OLL and LL calibration scrambles are last layer scrambles the detector recognises`() {
        // Calibration records OLL/LL into 3x3 sessions of that category, which get these scrambles.
        val scrambler = TrainingScrambler(Random(7))
        val scrambles = List(40) { scrambler.forCategory("ll")!!.scramble }
        // A random last layer is occasionally already oriented (an OLL skip): PLL practice.
        val kinds = scrambles.map { classifyScramble(it) }
        assertTrue(kinds.all { it == ScrambleKind.LAST_LAYER || it == ScrambleKind.PLL }, "$kinds")
        assertTrue(kinds.count { it == ScrambleKind.LAST_LAYER } >= 35)
        assertTrue(scrambles.distinct().size == scrambles.size, "varied")
    }

    @Test fun `remaining solves count up to the detector's thresholds`() {
        val full = Session("a", "Main", "333", solves = List(30) { Solve(12_000) } + Solve(9_000, Penalty.DNF))
        val cross = Session("b", "Cross", "333", solves = List(40) { Solve(2_000) }, category = "cross")
        val counts = Calibration.counts(listOf(full, cross))
        assertEquals(30, counts[Categories.FULL], "DNFs don't count")
        assertEquals(20, Calibration.remaining(Categories.FULL, counts.getValue(Categories.FULL)))
        assertEquals(0, Calibration.remaining("cross", counts.getValue("cross")))
        assertEquals(25, Calibration.remaining("oll", counts.getValue("oll")))
    }
}
