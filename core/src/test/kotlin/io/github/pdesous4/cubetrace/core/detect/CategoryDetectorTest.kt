package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import kotlin.math.exp
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CategoryDetectorTest {
    private val day = 24L * 60 * 60 * 1000
    private val y2023 = 1_672_531_200_000L // 2023-01-01
    private val y2025 = 1_735_689_600_000L // 2025-01-01

    // ---- Scramble generators ----

    private fun Random.suffix() = listOf("", "'", "2").random(this)

    /** 20 random face turns, no face twice in a row. */
    private val regular: (Random) -> String = { rnd ->
        var last: Face? = null
        List(20) {
            val f = Face.entries.filter { it != last }.random(rnd).also { last = it }
            f.name + rnd.suffix()
        }.joinToString(" ")
    }

    /** Conjugates like R U2 R' only disturb F2L pairs: the D cross stays solved. */
    private val f2l: (Random) -> String = { rnd ->
        List(6) {
            val side = listOf("R", "L", "F", "B").random(rnd)
            val inv = rnd.nextBoolean()
            "$side${if (inv) "'" else ""} U${rnd.suffix()} $side${if (inv) "" else "'"}"
        }.joinToString(" ")
    }

    private val pllAlgs = listOf(
        "R U R' U' R' F R2 U' R' U' R U R' F'", // T
        "R U R' F' R U R' U' R' F R2 U' R'", // Jb
        "R U' R U R U R U' R' U' R2", // Ua
    )
    private val ollAlgs = listOf("R U R' U R U2 R'", "R U2 R' U' R U' R'") // Sune, Antisune

    private val pll: (Random) -> String = { rnd -> "U${rnd.suffix()} ${pllAlgs.random(rnd)} U${rnd.suffix()}" }
    private val lastLayer: (Random) -> String = { rnd -> "U${rnd.suffix()} ${ollAlgs.random(rnd)} ${pllAlgs.random(rnd)}" }

    /** [n] solves with log-normal times around [medianSec] (~15% spread), one a day from [start]. */
    private fun session(
        medianSec: Double,
        n: Int = 50,
        category: String = Categories.FULL,
        name: String = "Session",
        start: Long? = y2025,
        scramble: ((Random) -> String)? = null,
        seed: Int = medianSec.hashCode() + n,
    ): Session {
        val rnd = Random(seed)
        val solves = List(n) { i ->
            val gauss = (1..12).sumOf { rnd.nextDouble() } - 6.0
            Solve(
                timeMs = (medianSec * 1000 * exp(0.15 * gauss)).toLong(),
                solvedAt = start?.plus(i * day),
                scramble = scramble?.invoke(rnd).orEmpty(),
            )
        }
        return Session(id = "s$seed$category", name = name, solves = solves, category = category)
    }

    private val fullOnly = CategoryDetector(listOf(session(12.0, n = 120)))
    private val noData = CategoryDetector(emptyList())

    private fun detected(d: Detection): String = assertIs<Detection.Detected>(d, d.reason).category

    // ---- Scrambles ----

    @Test fun `training scrambles decide without any reference data`() {
        assertFalse(noData.canDetectByTimes)
        assertEquals("f2l", detected(noData.detect(session(6.0, scramble = f2l))))
        assertEquals("pll", detected(noData.detect(session(2.0, scramble = pll))))
    }

    @Test fun `scrambles beat times and names`() {
        // 12 s looks like a full solve and the name says cross, but the scrambles say PLL.
        assertEquals("pll", detected(fullOnly.detect(session(12.0, name = "cross", scramble = pll))))
    }

    @Test fun `last layer scrambles - OLL or LL needs practice data or a name`() {
        val tie = assertIs<Detection.Tie>(noData.detect(session(3.0, scramble = lastLayer)))
        assertEquals(setOf("oll", "ll"), setOf(tie.first, tie.second))
        assertEquals("oll", detected(noData.detect(session(3.0, name = "OLL algs", scramble = lastLayer))))

        val refs = CategoryDetector(
            listOf(
                session(12.0, n = 120),
                session(1.8, n = 40, category = "oll"),
                session(4.5, n = 40, category = "ll"),
            ),
        )
        assertEquals("oll", detected(refs.detect(session(1.9, scramble = lastLayer))))
        assertEquals("ll", detected(refs.detect(session(4.3, scramble = lastLayer))))
    }

    @Test fun `a mix of regular and training scrambles is unsure`() {
        var i = 0
        val mixed: (Random) -> String = { rnd -> if (i++ % 2 == 0) regular(rnd) else pll(rnd) }
        assertIs<Detection.Unsure>(fullOnly.detect(session(5.0, scramble = mixed)))
    }

    @Test fun `regular scrambles fall through to times`() {
        assertEquals(Categories.FULL, detected(fullOnly.detect(session(12.3, scramble = regular))))
        assertEquals(Categories.CROSS_F2L, detected(fullOnly.detect(session(7.9, scramble = regular))))
    }

    // ---- Times ----

    @Test fun `needs enough solves and reference data`() {
        assertIs<Detection.Unsure>(fullOnly.detect(session(12.0, n = 24)))
        val tooFew = CategoryDetector(listOf(session(12.0, n = 49)))
        assertFalse(tooFew.canDetectByTimes)
        assertIs<Detection.Unsure>(tooFew.detect(session(12.0)))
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

    @Test fun `times only never guess pairs or last layer`() {
        // 3 s for a 12 s solver: maybe a slow cross, maybe LL on regular scrambles (not done).
        val refs = CategoryDetector(listOf(session(12.0, n = 120), session(3.0, n = 40, category = "ll")))
        assertTrue(refs.detect(session(3.0)).candidates.none { it.category == "ll" })
    }

    @Test fun `times that fit nothing are unsure`() {
        assertIs<Detection.Unsure>(fullOnly.detect(session(5.0))) // 42%: between cross and cross+F2L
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
        // Cross+F2L practice at 75% of full, above the 60–70% fallback ratio.
        val refs = CategoryDetector(
            listOf(
                session(12.0, n = 120),
                session(9.0, n = 40, category = Categories.CROSS_F2L),
                session(2.6, n = 40, category = "cross"),
            ),
        )
        assertEquals(Categories.CROSS_F2L, detected(refs.detect(session(9.1))))
        assertEquals("cross", detected(refs.detect(session(2.5))))
    }

    @Test fun `practice references follow the user's improvement`() {
        // Cross+F2L practice at 15 s when full solves were 20 s; now full solves are 12 s, so expect ≈ 9 s.
        val refs = CategoryDetector(
            listOf(
                session(20.0, n = 100, start = y2023),
                session(12.0, n = 100, start = y2025),
                session(15.0, n = 40, category = Categories.CROSS_F2L, start = y2023),
            ),
        )
        assertEquals(Categories.CROSS_F2L, detected(refs.detect(session(9.0, start = y2025))))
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
        val s = noData.detect(session(2.0, scramble = pll))
        assertTrue("50 of 50 scrambles" in s.reason, s.reason)
    }
}
