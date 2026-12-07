package io.github.pdesous4.cubestats.core.export

import io.github.pdesous4.cubestats.core.model.CompRound
import io.github.pdesous4.cubestats.core.model.Penalty
import io.github.pdesous4.cubestats.core.model.Session
import io.github.pdesous4.cubestats.core.model.Solve
import io.github.pdesous4.cubestats.core.model.SolveMode
import io.github.pdesous4.cubestats.core.model.Split
import io.github.pdesous4.cubestats.core.parse.importText
import io.github.pdesous4.cubestats.core.parse.normalizeEvent
import io.github.pdesous4.cubestats.core.parse.planImport
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val solves = listOf(
    Solve(timeMs = 12_345, solvedAt = 1_700_000_000_123, scramble = "R U R' U'", comment = "a; \"quoted\" comment", splits = listOf(Split("cross", 2_100))),
    Solve(timeMs = 10_000, penalty = Penalty.PLUS2, solvedAt = 1_700_000_060_000, scramble = "F2 B2"),
    Solve(timeMs = 65_432, penalty = Penalty.DNF, solvedAt = 1_700_000_120_000, scramble = "L D"),
)

class ExportTest {
    @Test fun `JSON export round-trips losslessly through the importer`() {
        val retry = Solve(timeMs = 9_000, solvedAt = 1_700_000_180_000, scramble = "L D", retryOf = solves[2].id)
        val comp = Solve(timeMs = 11_000, solvedAt = 1_700_000_240_000, mode = SolveMode.COMP, roundId = "r1")
        val session = Session(id = "s1", name = "3x3 main", event = "333", solves = solves + retry + comp)
        val round = CompRound("r1", "s1", "333", startedAt = 1_700_000_240_000, completedAt = null, abandonedAt = null)
        val text = exportJson(listOf(session), mapOf("s1" to listOf(round)), exportedAt = 1)

        val back = importText(text, "backup.json").single()
        assertEquals("3x3 main", back.name)
        assertEquals("333", back.event)
        assertEquals(session.solves, back.solves.map { it.copy(source = it.source) })
    }

    @Test fun `CSV export reads back with the same times, penalties, comments and dates`() {
        val csv = exportCsv(solves, ZoneOffset.UTC)
        val back = importText(csv, "export.csv", ZoneOffset.UTC).single().solves
        assertEquals(solves.map { it.timeMs }, back.map { it.timeMs })
        assertEquals(solves.map { it.penalty }, back.map { it.penalty })
        assertEquals(solves.map { it.comment }, back.map { it.comment })
        assertEquals(solves.map { it.scramble }, back.map { it.scramble })
        assertEquals(solves.map { it.solvedAt!! / 1000 * 1000 }, back.map { it.solvedAt }) // CSV keeps whole seconds
    }
}

class ImportPlanTest {
    @Test fun `re-importing skips solves the session already has`() {
        val first = planImport(solves, existing = emptyList())
        assertEquals(3, first.toAdd.size)
        val again = planImport(solves, existing = first.toAdd)
        assertEquals(0, again.toAdd.size)
        assertEquals(3, again.duplicates)
    }

    @Test fun `an edited penalty still counts as the same solve`() {
        val existing = planImport(solves, emptyList()).toAdd.map { it.copy(penalty = Penalty.OK) }
        assertEquals(3, planImport(solves, existing).duplicates)
    }

    @Test fun `identical undated solves in one file are all kept`() {
        val list = List(3) { Solve(timeMs = 12_340) }
        assertEquals(3, planImport(list, emptyList()).toAdd.size)
        assertEquals(1, planImport(list, listOf(Solve(timeMs = 12_340))).duplicates)
    }

    @Test fun `new ids, retry links remapped, comp becomes practice`() {
        val original = Solve(timeMs = 10_000, solvedAt = 1, scramble = "R")
        val retry = Solve(timeMs = 9_000, solvedAt = 2, scramble = "R", retryOf = original.id)
        val comp = Solve(timeMs = 8_000, solvedAt = 3, mode = SolveMode.COMP, roundId = "r")
        val plan = planImport(listOf(original, retry, comp), emptyList())
        val (o, r, c) = plan.toAdd
        assertEquals(true, o.id != original.id)
        assertEquals(o.id, r.retryOf)
        assertEquals(SolveMode.PRACTICE, c.mode)
        assertNull(c.roundId)

        // Original already present: the retry links to the existing copy.
        val linked = planImport(listOf(original, retry), listOf(original.copy(id = "kept"))).toAdd.single()
        assertEquals("kept", linked.retryOf)
        // Original missing: the link is dropped.
        assertNull(planImport(listOf(retry), emptyList()).toAdd.single().retryOf)
    }
}

class EventTest {
    @Test fun `maps other timers' puzzle names to WCA codes`() {
        val cases = mapOf(
            "333" to "333", "222so" to "222", "444wca" to "444", "777wca" to "777", "333ni" to "333bf",
            "333oh" to "333oh", "pyrso" to "pyram", "skbso" to "skewb", "mgmp" to "minx", "sqrs" to "sq1",
            "clkwca" to "clock", "mega" to "minx", "pyra" to "pyram", "3x3" to "333", "Megaminx" to "minx",
            "Square-1" to "sq1", "3x3 One-Handed" to "333oh",
        )
        for ((raw, code) in cases) assertEquals(code, normalizeEvent(raw), raw)
        assertNull(normalizeEvent("444bld"))
        assertNull(normalizeEvent("ftoso"))
        assertNull(normalizeEvent(""))
    }
}
