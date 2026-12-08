package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import kotlin.math.exp
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CategoryDetectorTest {
    private val day = 24L * 60 * 60 * 1000
    private val y2023 = 1_672_531_200_000L // 2023-01-01
    private val y2025 = 1_735_689_600_000L // 2025-01-01

    /** [n] solves with log-normal times around [medianSec] (~15% spread), one a day from [start]. */
    private fun session(
        medianSec: Double,
        n: Int = 50,
        category: String = Categories.FULL,
        name: String = "Session",
        start: Long? = y2025,
        seed: Int = medianSec.hashCode(),
    ): Session {
        val rnd = Random(seed)
        val solves = List(n) { i ->
            val gauss = (1..12).sumOf { rnd.nextDouble() } - 6.0
            Solve(timeMs = (medianSec * 1000 * exp(0.15 * gauss)).toLong(), solvedAt = start?.plus(i * day))
        }
        return Session(id = "s$seed$n$category", name = name, solves = solves, category = category)
    }

    private val fullOnly = CategoryDetector(listOf(session(12.0, n = 120)))

    private fun detected(d: Detection): String = assertIs<Detection.Detected>(d, d.reason).category

    @Test fun `needs enough solves and reference data`() {
        assertIs<Detection.Unsure>(fullOnly.detect(session(12.0, n = 24)))
        val none = CategoryDetector(listOf(session(12.0, n = 49)))
        assertEquals(false, none.canDetect)
        assertIs<Detection.Unsure>(none.detect(session(12.0)))
    }

    @Test fun `DNFs do not count toward the minimum`() {
        val s = session(12.0, n = 30)
        val withDnfs = s.copy(solves = s.solves.mapIndexed { i, x -> if (i < 6) x.copy(penalty = Penalty.DNF) else x })
        assertIs<Detection.Unsure>(fullOnly.detect(withDnfs))
    }

    @Test fun `full solves only - ratios of the full median`() {
        assertEquals(Categories.FULL, detected(fullOnly.detect(session(12.3))))
        assertEquals(Categories.CROSS_F2L, detected(fullOnly.detect(session(7.9))))
        assertEquals("cross", detected(fullOnly.detect(session(1.8))))
    }

    @Test fun `times that fit nothing are unsure`() {
        assertIs<Detection.Unsure>(fullOnly.detect(session(5.5)))
        assertIs<Detection.Unsure>(fullOnly.detect(session(30.0)))
    }

    @Test fun `old imports compare with the full median from back then`() {
        val refs = CategoryDetector(listOf(session(20.0, n = 100, start = y2023), session(12.0, n = 100, start = y2025)))
        assertEquals(Categories.FULL, detected(refs.detect(session(20.5, start = y2023))))
        assertEquals(Categories.FULL, detected(refs.detect(session(12.2, start = y2025))))
        // 13 s was a cross+F2L time in 2023 (65% of 20 s), but a full solve in 2025.
        assertEquals(Categories.CROSS_F2L, detected(refs.detect(session(13.0, start = y2023))))
        assertEquals(Categories.FULL, detected(refs.detect(session(13.0, start = y2025))))
    }

    @Test fun `practice sessions are used over ratios`() {
        val refs = CategoryDetector(
            listOf(
                session(12.0, n = 120),
                session(6.0, n = 40, category = "f2l"),
                session(4.0, n = 40, category = "ll"),
            ),
        )
        assertEquals("f2l", detected(refs.detect(session(5.7))))
        assertEquals("ll", detected(refs.detect(session(3.9))))
        assertEquals(Categories.CROSS_F2L, detected(refs.detect(session(8.2))))
    }

    @Test fun `practice references follow the user's improvement`() {
        // PLL practice at 3 s when full solves were 20 s; now full solves are 12 s, so expect ≈ 1.8 s.
        val refs = CategoryDetector(
            listOf(
                session(20.0, n = 100, start = y2023),
                session(12.0, n = 100, start = y2025),
                session(3.0, n = 40, category = "pll", start = y2023),
            ),
        )
        assertEquals("pll", detected(refs.detect(session(1.85, start = y2025))))
    }

    @Test fun `overlapping categories are a tie, and the name breaks it`() {
        val refs = CategoryDetector(
            listOf(
                session(12.0, n = 120),
                // Without cross practice, the cross ratio (1.2–2.4 s) would fit 2.2 s too: Unsure.
                session(1.5, n = 40, category = "cross"),
                session(2.0, n = 60, category = "oll"),
                session(2.4, n = 60, category = "pll"),
            ),
        )
        val tie = assertIs<Detection.Tie>(refs.detect(session(2.2)))
        assertEquals(setOf("oll", "pll"), setOf(tie.first, tie.second))
        assertEquals("pll", detected(refs.detect(session(2.2, name = "PLL drills"))))
    }

    @Test fun `a name never overrides the times`() {
        assertEquals(Categories.FULL, detected(fullOnly.detect(session(12.1, name = "cross practice"))))
    }

    @Test fun `name hints`() {
        assertEquals(setOf(Categories.CROSS_F2L), CategoryDetector.nameHints("Cross + F2L"))
        assertEquals(setOf("f2l"), CategoryDetector.nameHints("F2L pairs"))
        assertEquals(setOf("cross"), CategoryDetector.nameHints("xcross"))
        assertEquals(setOf("ll"), CategoryDetector.nameHints("Last layer"))
        assertEquals(emptySet(), CategoryDetector.nameHints("ZBLL")) // not a guessable category
    }

    @Test fun `results explain themselves`() {
        val d = fullOnly.detect(session(7.9))
        assertTrue("% of your full-solve median" in d.reason, d.reason)
        assertEquals(1.0, d.candidates.sumOf { it.probability }, 1e-9)
    }
}
