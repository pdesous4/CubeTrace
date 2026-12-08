package io.github.pdesous4.cubetrace.core.model

import io.github.pdesous4.cubetrace.core.export.exportJson
import io.github.pdesous4.cubetrace.core.parse.csTimerTrainingCategory
import io.github.pdesous4.cubetrace.core.parse.importText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class CategoryTest {
    @Test fun `typed names map to built-in keys, anything else is custom`() {
        assertEquals(Categories.FULL, Categories.normalize(null))
        assertEquals(Categories.FULL, Categories.normalize("  "))
        assertEquals(Categories.FULL, Categories.normalize("Full solve"))
        assertEquals("f2l", Categories.normalize("F2L"))
        assertEquals("ll", Categories.normalize("last layer"))
        assertEquals(Categories.CROSS_F2L, Categories.normalize("Cross+F2L"))
        assertEquals(Categories.CROSS_F2L, Categories.normalize("cross + f2l"))
        assertEquals(Categories.CROSS_F2L, Categories.normalize("CF2L"))
        assertEquals("Cross+F2L", Categories.name(Categories.CROSS_F2L))
        assertEquals("ZBLL", Categories.normalize(" ZBLL "))
        assertEquals("F2L", Categories.name("f2l"))
        assertEquals("ZBLL", Categories.name("ZBLL"))
        assertFalse(Categories.isBuiltIn("ZBLL"))
        assertEquals(Categories.MAX_NAME, Categories.normalize("x".repeat(100)).length)
    }

    @Test fun `csTimer training scramble types`() {
        assertEquals("f2l", csTimerTrainingCategory("f2l"))
        assertEquals("pll", csTimerTrainingCategory("PLL"))
        assertEquals("ll", csTimerTrainingCategory("zbll"))
        assertEquals("ll", csTimerTrainingCategory("cll")) // not Clock
        assertEquals("CMLL", csTimerTrainingCategory("cmll"))
        assertNull(csTimerTrainingCategory("333"))
        assertNull(csTimerTrainingCategory("333oh"))
        assertNull(csTimerTrainingCategory(null))
    }

    @Test fun `csTimer training sessions import as 3x3 in their category`() {
        val file = """
            {
              "session1": [[[0, 12340], "R U", "", 1700000000]],
              "session2": [[[0, 4000], "R U", "", 1700000000]],
              "session3": [[[0, 2000], "R U", "", 1700000000]],
              "properties": {"sessionData": {
                "1": {"name": "Main", "opt": {}, "rank": 1},
                "2": {"name": "F2L", "opt": {"scrType": "f2l"}, "rank": 2},
                "3": {"name": "Zibs", "opt": {"scrType": "zbll"}, "rank": 3}
              }}
            }
        """.trimIndent()
        val sessions = importText(file, "cstimer.txt")
        assertEquals(listOf(null to Categories.FULL, "333" to "f2l", "333" to "ll"), sessions.map { it.event to it.category })
    }

    @Test fun `Twisty categories named like a built-in become training, others stay full`() {
        val file = """
            Puzzle,Category,Time(millis),Date(millis),Scramble,Penalty,Comment
            "333";"Normal";"12340";"1478453130421";"R U";"0";""
            "333";"F2L";"5000";"1478453130422";"R U";"0";""
            "333";"OH";"25000";"1478453130423";"R U";"0";""
        """.trimIndent()
        val byName = importText(file, "twisty.txt").associate { it.name to it.category }
        assertEquals(mapOf("3x3" to Categories.FULL, "3x3 · F2L" to "f2l", "3x3 · OH" to Categories.FULL), byName)
    }

    @Test fun `CubeTrace JSON keeps categories and treats a missing one as full`() {
        val sessions = listOf(
            Session("a", "Main", "333", solves = listOf(Solve(10_000, solvedAt = 1))),
            Session("b", "Zibs", "333", solves = listOf(Solve(3_000, solvedAt = 1)), category = "ZBLL"),
        )
        val json = exportJson(sessions, exportedAt = 0)
        assertFalse(json.contains("\"category\": \"full\""), "full is the default and isn't written")
        assertEquals(listOf(Categories.FULL, "ZBLL"), importText(json, "x.json").map { it.category })
    }
}
