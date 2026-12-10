package io.github.pdesous4.cubetrace.core.parse

import io.github.pdesous4.cubetrace.core.export.exportJson
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.phaseDurations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SplitImportTest {
    // Multi-phase entries as a real csTimer export stores them: splits newest first, from the start.
    private val multiPhase = """
        {
          "session1": [
            [[0, 21014, 20600, 16913, 2577], "R U", "", 1700000000],
            [[2000, 23225, 17989, 12939, 2799], "F2 B2", "", 1700000060],
            [[-1, 29899, 23452, 19207, 3615], "L D", "", 1700000120],
            [[0, 15000], "U2", "no splits", 1700000180]
          ],
          "session2": [[[0, 8000, 5000], "R", "", 1700000000]],
          "properties": {"sessionData": "{\"1\":{\"name\":\"CFOP splits\"},\"2\":{\"name\":\"Two phase\"}}"}
        }
    """.trimIndent()

    @Test fun `csTimer multi-phase splits import in order and name a four-phase session CFOP`() {
        val (cfop, two) = importText(multiPhase, "cstimer.txt")
        assertEquals(Phases.CFOP, cfop.phases)
        val first = cfop.solves[0]
        assertEquals(listOf(Split("Cross", 2_577), Split("F2L", 16_913), Split("OLL", 20_600)), first.splits)
        assertEquals(listOf(2_577L, 14_336L, 3_687L, 414L), first.phaseDurations(4))
        assertEquals(Penalty.PLUS2, cfop.solves[1].penalty)
        assertEquals(3, cfop.solves[1].splits.size, "a +2 keeps its splits")
        assertEquals(3, cfop.solves[2].splits.size, "so does a DNF")
        assertTrue(cfop.solves[3].splits.isEmpty())

        assertEquals(listOf("Phase 1", "Phase 2"), two.phases)
        assertEquals(listOf(Split("Phase 1", 5_000)), two.solves.single().splits)
    }

    @Test fun `sessions without splits get no phases`() {
        val plain = """{"session1": [[[0, 12340], "R", "", 1700000000]], "properties": {}}"""
        assertEquals(emptyList(), importText(plain, "cstimer.txt").single().phases)
    }

    @Test fun `re-importing adds splits to solves the session has without them`() {
        val withSplits = importText(multiPhase, "cstimer.txt").first().solves
        val existing = withSplits.map { it.copy(splits = emptyList(), id = "old-${it.scramble}") }
        val plan = planImport(withSplits, existing)
        assertTrue(plan.toAdd.isEmpty())
        assertEquals(4, plan.duplicates)
        assertEquals(setOf("old-R U", "old-F2 B2", "old-L D"), plan.addSplits.keys)
        assertEquals(withSplits[0].splits, plan.addSplits.getValue("old-R U"))

        // Splits already there (maybe edited) are never overwritten.
        val again = planImport(withSplits, existing.mapIndexed { i, s -> s.copy(splits = withSplits[i].splits) })
        assertTrue(again.isEmpty)
    }

    @Test fun `session phases round-trip through the JSON export`() {
        val session = Session("s1", "Roux", "333", solves = listOf(Solve(10_000, splits = listOf(Split("First block", 3_000)))), phases = listOf("First block", "Rest"))
        val back = importText(exportJson(listOf(session), exportedAt = 1), "backup.json").single()
        assertEquals(listOf("First block", "Rest"), back.phases)
        assertEquals(session.solves.single().splits, back.solves.single().splits)
    }
}
