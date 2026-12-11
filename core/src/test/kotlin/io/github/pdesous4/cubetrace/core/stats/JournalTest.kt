package io.github.pdesous4.cubetrace.core.stats

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JournalTest {
    private val zone = ZoneOffset.UTC
    private val day = 86_400_000L
    private val d0 = LocalDate.of(2026, 10, 20)
    private val base = d0.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun at(dayOffset: Int, minute: Int) = base + dayOffset * day + minute * 60_000L

    private fun journal(solves: List<Solve>, today: LocalDate) = buildJournal(solves, summarize(solves), zone, today)

    @Test fun `solves group by local day, newest day first`() {
        val solves = listOf(
            Solve(20_000, solvedAt = at(0, 10)),
            Solve(18_000, Penalty.PLUS2, solvedAt = at(0, 11), comment = "pop"),
            Solve(15_000, solvedAt = at(1, 5)),
            Solve(25_000, Penalty.DNF, solvedAt = at(1, 6)),
            Solve(30_000), // undated, left out
        )
        val j = journal(solves, d0.plusDays(1))
        assertEquals(listOf(d0.plusDays(1), d0), j.days.map { it.date })
        val first = j.days[1]
        assertEquals(2, first.count)
        assertEquals(20_000.0, first.mean)
        assertEquals(20_000.0, first.best)
        assertEquals(40_000.0, first.totalTimeMs)
        assertEquals(listOf("pop"), first.comments)
        assertEquals(1, j.days[0].dnfs)
        assertEquals(15_000.0, j.days[0].mean)
    }

    @Test fun `an all-DNF day has no mean or best`() {
        val j = journal(listOf(Solve(10_000, Penalty.DNF, solvedAt = at(0, 1))), d0)
        assertNull(j.days[0].mean)
        assertNull(j.days[0].best)
    }

    @Test fun `PBs are marked on the day they were set, keeping the day's last one`() {
        val solves = listOf(20_000L, 19_000, 21_000, 18_000, 22_000).mapIndexed { i, t -> Solve(t, solvedAt = at(0, i)) } +
            listOf(17_000L, 16_000).mapIndexed { i, t -> Solve(t, solvedAt = at(1, i)) }
        val j = journal(solves, d0.plusDays(1))
        val today = j.days[0]
        // Singles 17 then 16: only 16 is kept. The ao5s ending on 17 (19.33) and 16 (18.67) both beat day one's 20.00.
        assertEquals(listOf("single", "ao5"), today.pbs.map { it.label })
        assertEquals(16_000.0, today.pbs[0].valueMs)
        val first = j.days[1]
        assertEquals(listOf("single", "ao5"), first.pbs.map { it.label })
        assertEquals(18_000.0, first.pbs[0].valueMs)
    }

    @Test fun `streak counts back from today, or from yesterday before today's first solve`() {
        val solves = listOf(0, 1, 2, 4, 5).map { Solve(10_000, solvedAt = at(it, 0)) }
        assertEquals(2, journal(solves, d0.plusDays(5)).streak)
        assertEquals(2, journal(solves, d0.plusDays(6)).streak)
        assertEquals(0, journal(solves, d0.plusDays(7)).streak)
        assertEquals(3, journal(solves, d0.plusDays(2)).streak)
    }

    @Test fun `longest streak is the longest run of days ever, not just the current one`() {
        val solves = listOf(0, 1, 2, 4, 5, 9).map { Solve(10_000, solvedAt = at(it, 0)) }
        val j = journal(solves, d0.plusDays(20))
        assertEquals(0, j.streak)
        assertEquals(3, j.longestStreak)
        assertEquals(0, journal(emptyList(), d0).longestStreak)
    }

    @Test fun `since keeps recent days`() {
        val solves = listOf(0, 3, 6).map { Solve(10_000, solvedAt = at(it, 0)) }
        val j = journal(solves, d0.plusDays(6))
        assertEquals(listOf(d0.plusDays(6), d0.plusDays(3)), j.since(d0.plusDays(2)).map { it.date })
        assertEquals(mapOf(d0 to 1, d0.plusDays(3) to 1, d0.plusDays(6) to 1), j.countsByDay)
    }
}
