package io.github.pdesous4.cubestats.core.stats

import io.github.pdesous4.cubestats.core.model.Penalty
import io.github.pdesous4.cubestats.core.model.Solve
import io.github.pdesous4.cubestats.core.model.SolveMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChartMathTest {
    @Test fun `nice ticks use round steps and cover the range`() {
        val t = niceTicks(12_340.0, 31_870.0, 5)
        assertEquals(5_000.0, t.step)
        assertEquals(10_000.0, t.min)
        assertEquals(35_000.0, t.max)
        assertEquals(listOf(10_000.0, 15_000.0, 20_000.0, 25_000.0, 30_000.0, 35_000.0), t.values)
    }

    @Test fun `nice ticks handle a flat range`() {
        val t = niceTicks(10.0, 10.0)
        assertEquals(true, t.max > t.min)
    }

    @Test fun `outlier ceiling clips a far disaster but not normal spread`() {
        val normal = List(100) { 10_000.0 + (it % 10) * 100 }
        assertEquals(10_900.0, outlierCeiling(normal))
        val ceiling = outlierCeiling(normal + 120_000.0 + Double.POSITIVE_INFINITY)!!
        assertEquals(true, ceiling < 20_000.0)
        assertNull(outlierCeiling(listOf(Double.POSITIVE_INFINITY)))
    }

    @Test fun `quantile interpolates`() {
        assertEquals(2.5, quantile(listOf(1.0, 2.0, 3.0, 4.0), 0.5))
    }
}

class SolveTableTest {
    private fun s(sec: Int, penalty: Penalty = Penalty.OK, retryOf: String? = null, comment: String = "", mode: SolveMode = SolveMode.PRACTICE) =
        Solve(timeMs = sec * 1000L, penalty = penalty, retryOf = retryOf, comment = comment, mode = mode, scramble = "R U R'")

    @Test fun `retries are shown but unnumbered and skipped by the averages`() {
        val solves = listOf(s(10), s(11), s(12), s(50, retryOf = "x"), s(13), s(14), s(15, mode = SolveMode.COMP))
        val rows = solveRows(solves, SolveFilter())
        assertEquals(6, rows.size, "comp solve dropped")
        assertEquals(listOf(1, 2, 3, null, 4, 5), rows.map { it.number })
        assertEquals(12_000.0, rows.last().ao5)
        assertNull(rows[3].ao5)

        val withRetries = solveRows(solves, SolveFilter(includeRetries = true))
        assertEquals(listOf(1, 2, 3, 4, 5, 6), withRetries.map { it.number })
    }

    @Test fun `sort, penalty filter and search`() {
        val rows = solveRows(listOf(s(12), s(9, Penalty.DNF), s(10, comment = "nice PLL skip"), s(11, Penalty.PLUS2)), SolveFilter())
        assertEquals(listOf(10_000L, 12_000L, 11_000L, 9_000L), queryRows(rows, SolveSort.FASTEST).map { it.solve.timeMs })
        assertEquals(9_000L, queryRows(rows, SolveSort.SLOWEST).first().solve.timeMs)
        assertEquals(11_000L, queryRows(rows, SolveSort.NEWEST).first().solve.timeMs)
        assertEquals(1, queryRows(rows, penalty = PenaltyFilter.PLUS2).size)
        assertEquals(1, queryRows(rows, search = "pll").size)
        assertEquals(1, queryRows(rows, commentedOnly = true).size)
        assertEquals(4, queryRows(rows, search = "r u").size, "scramble text is searched too")
    }
}
