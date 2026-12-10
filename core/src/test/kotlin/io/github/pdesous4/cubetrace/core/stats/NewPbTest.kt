package io.github.pdesous4.cubetrace.core.stats

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class NewPbTest {
    private fun pbsAfter(previous: List<Solve>, next: Solve, labels: Set<String>? = null): List<NewPb> =
        newPbs(summarize(previous), next.countedMs(), labels)

    /** The slow reference: full summaries before and after, comparing each series' newest value with the earlier best. */
    private fun oracle(previous: List<Solve>, next: Solve): List<String> {
        val before = summarize(previous)
        val after = summarize(previous + next)
        val out = mutableListOf<String>()
        val single = after.values.last()
        val bestSingle = before.best
        if (single.isFinite() && bestSingle != null && single < bestSingle - 1e-6) out += "single"
        for (row in after.averages) {
            val v = row.series.last() ?: continue
            val prior = before.average(row.label)?.best ?: continue
            if (v.isFinite() && prior.isFinite() && v < prior - 1e-6) out += row.label
        }
        return out
    }

    @Test fun `newest-window check matches a full recompute on a long varied session`() {
        // Deterministic LCG: times 10–25 s with some +2s and DNFs, improving over time.
        var seed = 42L
        fun rnd(): Double { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33) % 1_000_000) / 1_000_000.0 }
        val solves = List(600) { i ->
            val base = 25_000 - i * 16 + (rnd() * 6_000).toLong()
            val r = rnd()
            Solve(base, if (r < 0.02) Penalty.DNF else if (r < 0.05) Penalty.PLUS2 else Penalty.OK)
        }
        var pbCount = 0
        for (i in 1 until solves.size) {
            val prior = solves.subList(0, i)
            val fast = pbsAfter(prior, solves[i]).map { it.label }
            assertEquals(oracle(prior, solves[i]), fast, "solve $i")
            pbCount += fast.size
        }
        assertTrue(pbCount > 20, "the sample should set a fair number of PBs")
    }

    @Test fun `category PBs cover session PBs of the same kind and value`() {
        val session = listOf(NewPb("single", 9_000.0), NewPb("ao5", 11_000.0), NewPb("ao12", 12_000.0))
        // ao5 differs: the category window mixed in another session's solves.
        val category = listOf(NewPb("single", 9_000.0), NewPb("ao5", 11_500.0))
        assertEquals(
            listOf(
                NewPb("single", 9_000.0, PbScope.CATEGORY),
                NewPb("ao5", 11_500.0, PbScope.CATEGORY),
                NewPb("ao5", 11_000.0, PbScope.SESSION),
                NewPb("ao12", 12_000.0, PbScope.SESSION),
            ),
            combinePbs(session, category),
        )
        assertTrue(combinePbs(emptyList(), emptyList()).isEmpty())
    }

    @Test fun `round results honour the precision setting`() {
        val round = io.github.pdesous4.cubetrace.core.model.CompRound("r", "s", "333", 0, completedAt = 1)
        val five = listOf(10_009L, 10_009, 10_009, 10_009, 10_009).map { solve(it) }
        val r = io.github.pdesous4.cubetrace.core.model.CompRoundWithSolves(round, five)
        assertEquals(10_000.0, r.resultMs(2))
        assertEquals(10_009.0, r.resultMs(3))
    }

    private fun solve(ms: Long, penalty: Penalty = Penalty.OK) = Solve(ms, penalty)

    @Test fun `first solve is not a PB, there is nothing to beat`() {
        assertTrue(pbsAfter(emptyList(), solve(15_000)).isEmpty())
    }

    @Test fun `faster single is a single PB`() {
        val prior = listOf(solve(15_000), solve(14_000))
        val pbs = pbsAfter(prior, solve(13_500))
        assertEquals(listOf(NewPb("single", 13_500.0)), pbs.filter { it.label == "single" })
    }

    @Test fun `slower single is not a PB`() {
        assertTrue(pbsAfter(listOf(solve(15_000)), solve(16_000)).none { it.label == "single" })
    }

    @Test fun `a DNF never sets a PB`() {
        val prior = listOf(solve(15_000))
        assertTrue(pbsAfter(prior, solve(9_000, Penalty.DNF)).isEmpty())
    }

    @Test fun `PB uses the counted time, so +2 counts as +2`() {
        val prior = listOf(solve(15_000))
        // 13.5 s with +2 counts as 15.5 s, which is slower than 15.0 s.
        assertTrue(pbsAfter(prior, solve(13_500, Penalty.PLUS2)).none { it.label == "single" })
    }

    @Test fun `an ao5 PB is reported when the newest window beats the earlier ones`() {
        // Best ao5 so far is 15 s. The window 15,15,15,14,14 trims to 14,15,15 = 14.67 s.
        val prior = listOf(15_000L, 15_000, 15_000, 15_000, 15_000, 14_000).map { solve(it) }
        val pbs = pbsAfter(prior, solve(14_000), setOf("ao5"))
        assertEquals(listOf("ao5"), pbs.map { it.label })
        assertEquals(14_000.0 + 15_000 + 15_000, pbs.single().valueMs * 3, 0.01)
    }

    @Test fun `labels filter limits the kinds checked`() {
        val prior = listOf(solve(15_000), solve(14_000))
        val pbs = pbsAfter(prior, solve(13_000), setOf("ao5"))
        assertTrue(pbs.isEmpty())
    }

    @Test fun `round PB beats only finished earlier rounds`() {
        assertTrue(beatsRounds(12_000.0, listOf(13_000.0, 12_500.0)))
        assertFalse(beatsRounds(12_000.0, listOf(11_000.0)))
        // A DNF round never sets a PB, and no earlier finished round means nothing to beat.
        assertFalse(beatsRounds(Double.POSITIVE_INFINITY, listOf(13_000.0)))
        assertFalse(beatsRounds(12_000.0, emptyList()))
    }
}
