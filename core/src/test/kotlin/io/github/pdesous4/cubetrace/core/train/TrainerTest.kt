package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.export.exportJson
import io.github.pdesous4.cubetrace.core.export.trainerCasesInExport
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.parse.importText
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrainerTest {
    private fun solve(case: String?, ms: Long, penalty: Penalty = Penalty.OK, at: Long = 0) =
        Solve(timeMs = ms, penalty = penalty, solvedAt = at, trainingCase = case)

    @Test fun `per-case stats`() {
        val solves = buildList {
            add(solve(null, 9000)) // untagged: ignored
            add(solve("oll:27", 1500, Penalty.DNF))
            repeat(12) { add(solve("oll:27", 3000L)) } // the older window
            repeat(12) { add(solve("oll:27", 2000L, at = it.toLong())) } // the recent window
            add(solve("pll:T", 2345, Penalty.PLUS2, at = 99))
        }
        val stats = CaseStatsCalc.of(solves)
        assertEquals(setOf("oll:27", "pll:T"), stats.keys)
        val sune = stats.getValue("oll:27")
        assertEquals(25, sune.count)
        assertEquals(1, sune.dnfs)
        assertEquals(2000.0, sune.bestMs)
        assertEquals(2000.0, sune.recentMeanMs)
        assertEquals(3000.0, sune.previousMeanMs)
        assertEquals(-1000.0, sune.trendMs)
        assertEquals(11L, sune.lastAt)
        val t = stats.getValue("pll:T")
        assertEquals(4340.0, t.bestMs) // truncated to 2.34, +2
        assertNull(t.trendMs)
    }

    @Test fun `weighted picking favours unseen and slow cases`() {
        val stats = mapOf(
            "a" to CaseStats("a", 10, 0, 1000.0, 1000.0, null, null),
            "b" to CaseStats("b", 10, 0, 2000.0, 2000.0, null, null),
        )
        val w = CasePicker.weights(listOf("a", "b", "c"), stats)
        assertEquals(CasePicker.UNSEEN_WEIGHT, w[2])
        assertTrue(w[1] > w[0])
        // b is 2000 / 1500 = 1.33x average: weight 1.78; a is 0.67x: 0.44.
        assertEquals(16.0 / 9.0, w[1], 1e-9)
        assertEquals(4.0 / 9.0, w[0], 1e-9)

        val picker = CasePicker(Random(1))
        val counts = List(3000) { picker.pick(listOf("a", "b"), stats, weighted = true) }.groupingBy { it }.eachCount()
        assertTrue(counts.getValue("b") > 3 * counts.getValue("a"), "$counts")
        // No immediate repeat when there's a choice; a single case repeats.
        repeat(20) { assertEquals("b", picker.pick(listOf("a", "b"), stats, weighted = false, previous = "a")) }
        assertEquals("a", picker.pick(listOf("a"), stats, weighted = true, previous = "a"))
    }

    @Test fun `exports keep training cases and trainer state`() {
        val session = Session("s", "OLL", "333", solves = listOf(Solve(timeMs = 2100, id = "x", trainingCase = "oll:27")), category = "oll")
        val states = listOf(TrainerCaseState("oll:27", CaseStatus.LEARNED, "R U R' U R U2 R'"), TrainerCaseState("pll:T", CaseStatus.LEARNING))
        val text = exportJson(listOf(session), exportedAt = 0, trainerCases = states)
        assertEquals("oll:27", importText(text, "x.json").single().solves.single().trainingCase)
        assertEquals(states, trainerCasesInExport(text))
        assertEquals(emptyList(), trainerCasesInExport("""{"format": "cubetrace", "version": 1, "exportedAt": 0, "sessions": []}"""))
        assertEquals(emptyList(), trainerCasesInExport("not json"))
    }
}

class CaseHelpersTest {
    @Test fun `user algs are checked against the case`() {
        val sune = Cases.byKey("oll:27")!!
        assertTrue(CaseShape.solves(sune, "R U R' U R U2 R'"))
        assertTrue(CaseShape.solves(sune, "U2 R U R' U R U2 R'")) // with an AUF
        assertTrue(CaseShape.solves(sune, "y' R U R' U R U2 R'")) // from another angle
        assertTrue(CaseShape.solves(Cases.byKey("oll:26")!!, "L' U' L U' L' U2 L")) // left Sune is the mirror: it solves Antisune
        assertTrue(!CaseShape.solves(sune, "R U2 R' U' R U' R'")) // antisune doesn't solve sune
        assertTrue(!CaseShape.solves(sune, "R Q"))
        assertTrue(!CaseShape.solves(sune, ""))
        val t = Cases.byKey("pll:T")!!
        assertTrue(CaseShape.solves(t, "R U R' U' R' F R2 U' R' U' R U R' F'"))
        assertTrue(!CaseShape.solves(t, "R U R' U'"))
        for (c in Cases.OLL + Cases.PLL + Cases.F2L) for (a in c.algs) assertTrue(CaseShape.solves(c, a), "${c.name}: $a")
    }

    @Test fun `pair stickers`() {
        // Solved: the FR corner shows on U? no: on D, F and R; the edge on F and R.
        val s = CaseShape.pairStickers(io.github.pdesous4.cubetrace.core.cube.Cube3.SOLVED)
        assertEquals(5, s.size)
        assertTrue(io.github.pdesous4.cubetrace.core.cube.Face.F to 5 in s) // FR edge on F, middle right
        assertTrue(io.github.pdesous4.cubetrace.core.cube.Face.R to 3 in s) // FR edge on R, middle left
        assertTrue(io.github.pdesous4.cubetrace.core.cube.Face.F to 8 in s) // DFR corner on F
        // After R U R' the pair is on top.
        val top = CaseShape.pairStickers(Cases.byKey("f2l:4")!!.state())
        assertTrue(top.any { it.first == io.github.pdesous4.cubetrace.core.cube.Face.U })
    }
}
