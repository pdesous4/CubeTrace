package io.github.pdesous4.cubestats.core.stats

import io.github.pdesous4.cubestats.core.model.Penalty
import io.github.pdesous4.cubestats.core.model.Solve
import io.github.pdesous4.cubestats.core.sample.sampleSession
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val DNF = Double.POSITIVE_INFINITY
private fun s(sec: Double, penalty: Penalty = Penalty.OK) = Solve(timeMs = (sec * 1000).toLong(), penalty = penalty)

class AveragesTest {
    @Test fun `ao5 drops best and worst`() {
        assertEquals(11.0, averageOf(listOf(10.0, 12.0, 11.0, 20.0, 9.0)), 1e-9)
    }

    @Test fun `ao5 with one DNF counts it as worst`() {
        assertEquals(11.0, averageOf(listOf(10.0, 12.0, 11.0, DNF, 9.0)), 1e-9)
    }

    @Test fun `ao5 with two DNFs is DNF`() {
        assertEquals(DNF, averageOf(listOf(10.0, DNF, 11.0, DNF, 9.0)))
    }

    @Test fun `ao12 trims one each side, ao50 trims three, ao100 trims five`() {
        assertEquals(1, trimCount(5))
        assertEquals(1, trimCount(12))
        assertEquals(3, trimCount(50))
        assertEquals(5, trimCount(100))
        assertEquals(6.5, averageOf((1..12).map { it.toDouble() }), 1e-9)
        assertEquals(25.5, averageOf((1..50).map { it.toDouble() }), 1e-9)
    }

    @Test fun `ao50 survives three DNFs but not four`() {
        val base = (1..50).map { it.toDouble() }
        assertTrue(averageOf(base.mapIndexed { i, v -> if (i < 3) DNF else v }).isFinite())
        assertEquals(DNF, averageOf(base.mapIndexed { i, v -> if (i < 4) DNF else v }))
    }

    @Test fun `mo3 with a DNF is DNF`() {
        assertEquals(DNF, meanOf(listOf(1.0, 2.0, DNF)))
    }

    @Test fun `rollingAverage matches averageOf at every index`() {
        val v = listOf(12.0, 15.0, 11.0, DNF, 13.0, 10.0, 14.0, DNF, DNF, 9.0, 12.0, 16.0, 11.0)
        val r = rollingAverage(v, 5)
        for (i in v.indices) {
            if (i < 4) assertNull(r[i]) else assertEquals(averageOf(v.subList(i - 4, i + 1)), r[i])
        }
    }

    @Test fun `rollingAverage matches averageOf on random data with duplicates and DNFs`() {
        val rnd = Random(7)
        val v = List(600) { if (rnd.nextDouble() < 0.05) DNF else rnd.nextInt(8_000, 30_000).toDouble() }
        for (n in listOf(5, 12, 50, 100)) {
            val r = rollingAverage(v, n)
            for (i in n - 1 until v.size) {
                assertEquals(averageOf(v.subList(i - n + 1, i + 1)), r[i]!!, 1e-6, "ao$n at $i")
            }
        }
    }

    @Test fun `rollingMean handles DNFs entering and leaving the window`() {
        assertEquals(
            listOf(null, null, 2.0, DNF, DNF, DNF, 5.0),
            rollingMean(listOf(1.0, 2.0, 3.0, DNF, 4.0, 5.0, 6.0), 3),
        )
    }

    @Test fun `rolling ao1000 over 50k solves is fast`() {
        val rnd = Random(1)
        val v = List(50_000) { rnd.nextInt(8_000, 30_000).toDouble() }
        rollingAverage(v.subList(0, 5_000), 1000) // warm up the JIT
        val start = System.nanoTime()
        val r = rollingAverage(v, 1000)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(averageOf(v.takeLast(1000)), r.last()!!, 1e-6)
        assertTrue(ms < 1000, "rolling ao1000 took $ms ms")
    }
}

class SummaryTest {
    @Test fun `applies +2 and counts penalties`() {
        val sum = summarize(listOf(s(10.0), s(10.0, Penalty.PLUS2), s(9.0, Penalty.DNF), s(11.0), s(13.0)))
        assertEquals(5, sum.count)
        assertEquals(1, sum.dnfs)
        assertEquals(1, sum.plus2s)
        assertEquals(10_000.0, sum.best)
        assertEquals(13_000.0, sum.worst)
        assertEquals(12_000.0, sum.average("ao5")!!.current!!, 1e-9)
    }

    @Test fun `tracks PB progression`() {
        assertEquals(
            listOf(IndexedValue(0, 5.0), IndexedValue(2, 4.0), IndexedValue(5, 3.0)),
            pbProgression(listOf(5.0, 6.0, 4.0, null, 4.0, 3.0)),
        )
    }

    @Test fun `empty session has no stats`() {
        val sum = summarize(emptyList())
        assertEquals(0, sum.count)
        assertNull(sum.best)
        assertNull(sum.mean)
        assertNull(sum.average("ao5")!!.current)
    }

    @Test fun `sub-X rate counts DNFs as not under`() {
        assertEquals(0.5, subXRate(listOf(9_000.0, 11_000.0, 9_500.0, DNF), 10_000.0))
    }

    @Test fun `sample session is deterministic and improves`() {
        val a = sampleSession()
        assertEquals(a, sampleSession())
        val ao100 = summarize(a.solves).average("ao100")!!.series
        assertTrue(ao100[150]!! > ao100.last()!! + 5_000, "should improve by over 5 s")
    }
}

class SolveFilterTest {
    private val base = 1_700_000_000_000L

    @Test fun `excludes retries by default`() {
        val solves = listOf(Solve(timeMs = 1, id = "a"), Solve(timeMs = 2, retryOf = "a"))
        assertEquals(1, SolveFilter().apply(solves).size)
        assertEquals(2, SolveFilter(includeRetries = true).apply(solves).size)
    }

    @Test fun `filters by date range, cube and event`() {
        val solves = listOf(
            Solve(timeMs = 1, solvedAt = base, cubeId = "gan", event = "333"),
            Solve(timeMs = 2, solvedAt = base + 1000, cubeId = "moyu", event = "333"),
            Solve(timeMs = 3, solvedAt = base + 2000, cubeId = "gan", event = "222"),
            Solve(timeMs = 4, solvedAt = null, cubeId = "gan", event = "333"),
        )
        assertEquals(listOf(2L), SolveFilter(fromMs = base + 1, toMs = base + 2000).apply(solves).map { it.timeMs })
        assertEquals(listOf(1L, 3L, 4L), SolveFilter(cubeId = "gan").apply(solves).map { it.timeMs })
        assertEquals(listOf(1L, 2L, 4L), SolveFilter(event = "333").apply(solves).map { it.timeMs })
    }

    @Test fun `filters by hour of day in a time zone`() {
        val zone = java.time.ZoneOffset.UTC
        val nineAm = java.time.Instant.parse("2026-01-01T09:30:00Z").toEpochMilli()
        val ninePm = java.time.Instant.parse("2026-01-01T21:30:00Z").toEpochMilli()
        val solves = listOf(Solve(timeMs = 1, solvedAt = nineAm), Solve(timeMs = 2, solvedAt = ninePm))
        assertEquals(listOf(1L), SolveFilter(hours = 6..11, zone = zone).apply(solves).map { it.timeMs })
    }
}

class WcaTruncationTest {
    private fun ms(vararg t: Long) = t.map { Solve(timeMs = it) }

    @Test fun `singles are truncated to hundredths before stats, as WCA and csTimer do`() {
        val sum = summarize(ms(4_249, 4_241, 4_235))
        assertEquals(4_236.666, sum.mean!!, 0.001) // (4240 + 4240 + 4230) / 3; raw would be 4241.67
        assertEquals(4_230.0, sum.best)
        val ao5 = summarize(ms(10_009, 11_019, 12_029, 13_039, 14_049)).average("ao5")!!.current
        assertEquals(12_020.0, ao5) // mean of 11.01, 12.02, 13.03 (raw would be 12.029)
        assertEquals(10_009.0, summarize(ms(10_009), decimals = 3).best, "0.001 s precision keeps milliseconds")
    }

    @Test fun `singles display truncated, averages rounded`() {
        assertEquals("12.34", io.github.pdesous4.cubestats.core.time.formatSolve(12_349, Penalty.OK))
        assertEquals("14.34+", io.github.pdesous4.cubestats.core.time.formatSolve(12_349, Penalty.PLUS2))
        assertEquals("12.349", io.github.pdesous4.cubestats.core.time.formatSolve(12_349, Penalty.OK, 3))
        assertEquals("12.35", io.github.pdesous4.cubestats.core.time.formatTime(12_346.7))
    }
}
