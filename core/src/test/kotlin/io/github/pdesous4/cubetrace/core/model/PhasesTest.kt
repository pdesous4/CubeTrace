package io.github.pdesous4.cubetrace.core.model

import io.github.pdesous4.cubetrace.core.stats.phaseSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private fun cfop(timeMs: Long, vararg offsets: Long, penalty: Penalty = Penalty.OK) =
    Solve(timeMs = timeMs, penalty = penalty, splits = Phases.rename(offsets.map { Split("", it) }, Phases.CFOP))

class PhasesTest {
    @Test fun `typed names are cleaned, and fewer than two means no phases`() {
        assertEquals(listOf("Cross", "F2L", "LL"), Phases.parse(" Cross, F2L ,, LL "))
        assertEquals(listOf("A", "b"), Phases.parse("A, b, a, B"), "duplicates ignore case")
        assertEquals(emptyList(), Phases.parse("Just one"))
        assertEquals(Phases.MAX, Phases.parse((1..20).joinToString(",") { "P$it" }).size)
        assertEquals(Phases.MAX_NAME, Phases.parse("x".repeat(50) + ", y").first().length)
    }

    @Test fun `imports guess CFOP for four phases, numbered names otherwise`() {
        assertEquals(Phases.CFOP, Phases.guess(4))
        assertEquals(listOf("Phase 1", "Phase 2"), Phases.guess(2))
        assertEquals("CFOP", Phases.preset(listOf("Cross", "F2L", "OLL", "PLL"))?.name)
        assertNull(Phases.preset(listOf("Cross", "Rest")))
    }

    @Test fun `phase durations come from the raw time and need one split per boundary`() {
        val s = cfop(21_014, 2_577, 16_913, 20_600)
        assertEquals(listOf("Cross", "F2L", "OLL"), s.splits.map { it.phase })
        assertEquals(listOf(2_577L, 14_336L, 3_687L, 414L), s.phaseDurations(4))
        assertEquals(listOf(2_577L, 14_336L, 3_687L, 414L), s.copy(penalty = Penalty.PLUS2).phaseDurations(4), "+2 is in no phase")
        assertNull(s.phaseDurations(3), "wrong number of splits")
        assertNull(Solve(10_000).phaseDurations(4), "no splits")
        assertNull(Solve(10_000, splits = listOf(Split("a", 4_000), Split("b", 4_000), Split("c", 9_000))).phaseDurations(4), "a zero-length phase")
        assertNull(Solve(10_000, splits = listOf(Split("a", 4_000), Split("b", 10_000), Split("c", 11_000))).phaseDurations(4), "past the end")
    }

    @Test fun `edited offsets must increase and stay inside the solve`() {
        assertNull(splitOffsetsError(listOf(1_000, 5_000, 9_000), 10_000))
        assertNotNull(splitOffsetsError(listOf(0, 5_000), 10_000))
        assertNotNull(splitOffsetsError(listOf(5_000, 5_000), 10_000))
        assertNotNull(splitOffsetsError(listOf(5_000, 10_000), 10_000))
    }

    @Test fun `phase stats skip DNFs and solves whose splits don't fit`() {
        val solves = listOf(
            cfop(10_000, 1_000, 6_000, 8_000),
            cfop(12_000, 2_000, 8_000, 10_000),
            cfop(9_000, 1_000, 5_000, 7_000, penalty = Penalty.DNF),
            Solve(11_000),
            Solve(11_000, splits = listOf(Split("Cross", 2_000))),
        )
        val summary = assertNotNull(phaseSummary(solves, Phases.CFOP))
        assertEquals(listOf(0, 1), summary.solveIndices)
        assertEquals(Triple(1, 1, 1), Triple(summary.skippedDnf, summary.skippedNoSplits, summary.skippedMismatch))
        assertEquals(listOf(1_500.0, 5_500.0, 2_000.0, 2_000.0), summary.rows.map { it.mean })
        assertEquals(listOf(1_000.0, 5_000.0, 2_000.0, 2_000.0), summary.rows.map { it.best })
        assertEquals(1.0, summary.rows.sumOf { it.share }, 1e-9)
        assertEquals(5_500.0 / 11_000, summary.rows[1].share, 1e-9)
        assertNull(summary.rows[0].currentAo12, "needs 12 split solves")
        assertNull(phaseSummary(solves, emptyList()))
    }

    @Test fun `phase ao12 trims like any average`() {
        // Cross times 1..12 s plus a 30 s disaster: the ao12 of the last 12 drops the best and worst.
        val crosses = (1..12).map { it * 1_000L } + 30_000L
        val solves = crosses.map { c -> cfop(c + 9_000, c, c + 6_000, c + 8_000) }
        val row = phaseSummary(solves, Phases.CFOP)!!.rows[0]
        assertEquals((3..12).sumOf { it * 1_000.0 } / 10, row.currentAo12)
        assertEquals((2..11).sumOf { it * 1_000.0 } / 10, row.bestAo12)
        assertEquals(13, phaseSummary(solves, Phases.CFOP)!!.rolling().first().size)
    }
}
