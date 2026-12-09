package io.github.pdesous4.cubetrace.core.parse

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.time.ParsedTime
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.core.time.parseTimeString
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TimeStringTest {
    @Test fun `parses and formats`() {
        assertEquals(ParsedTime(12_340, Penalty.OK), parseTimeString("12.34"))
        assertEquals(ParsedTime(62_500, Penalty.OK), parseTimeString("1:02.50"))
        assertEquals(ParsedTime(12_340, Penalty.PLUS2), parseTimeString("14.34+"))
        assertEquals(ParsedTime(9_870, Penalty.DNF), parseTimeString("DNF(9.87)"))
        assertEquals(ParsedTime(0, Penalty.DNF), parseTimeString("DNF"))
        assertNull(parseTimeString("banana"))
        assertEquals("1:02.50", formatTime(62_500))
        assertEquals("10.00", formatTime(9_999))
        assertEquals("DNF", formatTime(Double.POSITIVE_INFINITY))
        assertEquals("—", formatTime(null))
    }
}

class CsTimerJsonTest {
    private val file = """
        {
          "session1": [
            [[0, 12340], "R U R' U'", "", 1700000000],
            [[2000, 10000], "F2 B2", "nice", 1700000060],
            [[-1, 9000], "L D", "", 1700000120]
          ],
          "session2": [],
          "session3": [[[0, 45000], "", "", 1700000000]],
          "properties": {
            "sessionData": "{\"1\":{\"name\":\"3x3 main\",\"opt\":{},\"rank\":2},\"3\":{\"name\":\"OH\",\"opt\":{\"scrType\":\"333oh\"},\"rank\":1}}"
          }
        }
    """.trimIndent()

    @Test fun `reads sessions, names, order, penalties`() {
        val sessions = importText(file, "cstimer.txt")
        assertEquals(listOf("OH", "3x3 main"), sessions.map { it.name })
        val main = sessions[1]
        assertEquals(3, main.solves.size)
        with(main.solves[1]) {
            assertEquals(10_000, timeMs)
            assertEquals(Penalty.PLUS2, penalty)
            assertEquals("nice", comment)
            assertEquals(1_700_000_060_000, solvedAt)
        }
        assertEquals(Penalty.DNF, main.solves[2].penalty)
        assertEquals("333oh", sessions[0].event)
    }

    @Test fun `session values stored as JSON strings and stacked +2s`() {
        val text = """{"session1": "[[[4000, 10000], \"R\", \"\", 1700000000]]", "properties": {}}"""
        val solve = importText(text).single().solves.single()
        assertEquals(Penalty.PLUS2, solve.penalty)
        assertEquals(12_000, solve.timeMs) // second +2 stays in the raw time
        assertEquals(14_000.0, solve.effectiveMs)
    }

    @Test fun `unknown JSON is rejected`() {
        assertFailsWith<ImportException> { importText("""{"foo": 1}""") }
        assertFailsWith<ImportException> { importText("{not json") }
    }
}

class TwistyTest {
    private val file = listOf(
        "Puzzle,Category,Time(millis),Date(millis),Scramble,Penalty,Comment",
        "\"333\";\"Normal\";\"12340\";\"1478453130421\";\"R U\";\"0\";\"\"",
        "\"333\";\"Normal\";\"14000\";\"1478453190421\";\"F D\";\"1\";\"\"",
        "\"222\";\"Normal\";\"5000\";\"1478453100000\";\"R U\";\"2\";\"oops\"",
    ).joinToString("\n")

    @Test fun `groups by puzzle and removes the stored +2`() {
        val sessions = importText(file, "backup.txt")
        assertEquals(listOf("2x2", "3x3"), sessions.map { it.name }.sorted())
        val three = sessions.first { it.name == "3x3" }
        assertEquals(12_000, three.solves[1].timeMs)
        assertEquals(Penalty.PLUS2, three.solves[1].penalty)
        assertEquals(Penalty.DNF, sessions.first { it.name == "2x2" }.solves[0].penalty)
    }

    @Test fun `delimiter detection samples several lines`() {
        assertEquals(';', detectDelimiter(file))
    }
}

class CsvTest {
    @Test fun `reads csTimer CSV export`() {
        val file = "No.;Time;Comment;Scramble;Date;P.1\n" +
            "1;12.34;;R U;2023-11-14 22:13:20;12.34\n" +
            "2;DNF(10.00);;F D;2023-11-14 22:14:20;10.00\n" +
            "3;14.00+;;L B;2023-11-14 22:15:20;12.00"
        val session = importText(file, "cstimer.csv", ZoneOffset.UTC).single()
        assertEquals(
            listOf(12_340L to Penalty.OK, 10_000L to Penalty.DNF, 12_000L to Penalty.PLUS2),
            session.solves.map { it.timeMs to it.penalty },
        )
        assertEquals("R U", session.solves[0].scramble)
        assertEquals(java.time.Instant.parse("2023-11-14T22:13:20Z").toEpochMilli(), session.solves[0].solvedAt)
        assertEquals("cstimer", session.name)
    }

    @Test fun `reads a plain list of times`() {
        val session = importText("12.34\n13.01\n1:05.00\n", "times.txt").single()
        assertEquals(listOf(12_340L, 13_010L, 65_000L), session.solves.map { it.timeMs })
    }

    @Test fun `reads a header CSV with a penalty column`() {
        val session = importText("time,penalty,date\n10.5,+2,2024-01-01\n11,DNF,2024-01-02\n9.9,,2024-01-03", "x.csv").single()
        assertEquals(listOf(Penalty.PLUS2, Penalty.DNF, Penalty.OK), session.solves.map { it.penalty })
        assertNotNull(session.solves[0].solvedAt)
    }

    @Test fun `a timestamp column isn't mistaken for the time column`() {
        val session = importText("Timestamp;Time;Scramble\n1700000000;12.34;R U\n1700000100;13.50;F R\n", "x.csv").single()
        assertEquals(listOf(12_340L, 13_500L), session.solves.map { it.timeMs })
        assertEquals(listOf(1_700_000_000_000L, 1_700_000_100_000L), session.solves.map { it.solvedAt })
    }

    @Test fun `a +2 time under 2 seconds is rejected rather than going negative`() {
        assertNull(io.github.pdesous4.cubetrace.core.time.parseTimeString("1.50+"))
        assertEquals(0L, io.github.pdesous4.cubetrace.core.time.parseTimeString("2.00+")?.timeMs)
    }

    @Test fun `rejects garbage`() {
        assertFailsWith<ImportException> { importText("hello world\nfoo bar", "x.txt") }
        assertFailsWith<ImportException> { importText("   ", "x.txt") }
    }

    @Test fun `parses date cells`() {
        assertEquals(1_700_000_000_000, parseDateCell("1700000000"))
        assertEquals(1_700_000_000_000, parseDateCell("1700000000000"))
        assertEquals(1_700_000_000_000, parseDateCell("2023-11-14T22:13:20Z"))
        assertNull(parseDateCell("yesterday"))
    }
}
