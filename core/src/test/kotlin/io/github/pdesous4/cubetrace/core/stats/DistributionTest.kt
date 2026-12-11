package io.github.pdesous4.cubetrace.core.stats

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DistributionTest {
    private val DNF = Double.POSITIVE_INFINITY

    @Test fun `percentiles use nearest rank`() {
        val v = (1..10).map { it * 1_000.0 }.shuffled(Random(1))
        assertEquals(listOf(1_000.0, 3_000.0, 5_000.0, 8_000.0, 9_000.0), percentiles(v))
        assertEquals(7_000.0, percentile(v, 70))
        assertEquals(1_000.0, percentile(v, 1))
        assertEquals(10_000.0, percentile(v, 99))
    }

    @Test fun `DNFs count as the slowest`() {
        val v = listOf(10_000.0, DNF, 12_000.0, 11_000.0)
        assertEquals(11_000.0, percentile(v, 50))
        assertEquals(12_000.0, percentile(v, 75))
        assertEquals(DNF, percentile(v, 90))
    }

    @Test fun `percentile is the inverse of the sub-X rate`() {
        val rnd = Random(7)
        val v = List(500) { if (rnd.nextInt(50) == 0) DNF else 8_000.0 + rnd.nextInt(10_000) }
        for (p in listOf(10, 25, 50, 70, 90)) {
            val x = percentile(v, p)
            // At least p% at or under x, and fewer than p% strictly under it.
            assertTrue(v.count { it <= x } >= p / 100.0 * v.size, "p$p")
            assertTrue(subXRate(v, x) < p / 100.0, "p$p")
        }
    }

    @Test fun `empty input gives NaN`() {
        assertTrue(percentile(emptyList(), 50).isNaN())
    }

    @Test fun `series percentiles skip windows that don't exist yet`() {
        assertEquals(listOf(12_000.0), seriesPercentiles(listOf(null, null, 12_000.0, 11_000.0, 13_000.0), listOf(50)))
    }

    @Test fun `sub-X thresholds are whole seconds inside p10 to p90`() {
        val v = (0 until 100).map { 10_000.0 + it * 50 } // 10.00 to 14.95
        assertEquals(listOf(11_000.0, 12_000.0, 13_000.0, 14_000.0), subXThresholds(v))
    }

    @Test fun `sub-X thresholds widen for slow events and handle tight sessions`() {
        val slow = (0 until 100).map { 60_000.0 + it * 1_000 } // 1:00 to 2:39
        // p10 = 1:09, p90 = 2:29: 15 s steps are the first that give 5 or fewer.
        assertEquals(listOf(75_000.0, 90_000.0, 105_000.0, 120_000.0, 135_000.0), subXThresholds(slow))
        assertEquals(listOf(13_000.0), subXThresholds(listOf(12_100.0, 12_200.0, 12_300.0)))
        assertEquals(emptyList(), subXThresholds(listOf(DNF)))
    }

    @Test fun `time patterns bucket by local hour and weekday`() {
        val zone = ZoneOffset.ofHours(-5)
        // Monday 2026-12-07, 23:30 local = Tuesday 04:30 UTC.
        val mondayNight = LocalDate.of(2026, 12, 7).atTime(23, 30).atZone(zone).toInstant().toEpochMilli()
        val solves = listOf(
            Solve(10_000, solvedAt = mondayNight),
            Solve(12_000, solvedAt = mondayNight + 60_000),
            Solve(9_000, Penalty.DNF, solvedAt = mondayNight + 120_000),
            Solve(20_000),
        )
        val p = timePatterns(solves, summarize(solves).values, zone)
        assertEquals(3, p.byHour[23].count)
        assertEquals(1, p.byHour[23].dnfs)
        assertEquals(11_000.0, p.byHour[23].mean)
        assertEquals(3, p.byWeekday[0].count) // Monday
        assertEquals(0, p.byWeekday[1].count)
        assertNull(p.byHour[4].mean)
        assertEquals(1, p.undated)
    }
}
