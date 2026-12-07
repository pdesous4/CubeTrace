package io.github.pdesous4.cubetrace.core.scramble

import io.github.pdesous4.cubetrace.core.cube.parseAlg
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.time.formatSolve
import io.github.pdesous4.cubetrace.core.time.formatTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ScramblerTest {
    private val scrambler = TNoodleScrambler()

    @Test fun `3x3 scrambles are valid face turns and differ`() {
        val a = scrambler.generate("333")
        val b = scrambler.generate("333")
        assertNotEquals(a, b)
        val moves = parseAlg(a)
        assertTrue(moves.size in 15..25, "unexpected length ${moves.size}: $a")
        assertTrue(moves.zipWithNext().none { (x, y) -> x.face == y.face }, "same face twice in a row: $a")
    }

    @Test fun `quick events generate and draw`() {
        for (event in listOf("222", "333", "333oh", "pyram", "skewb", "clock")) {
            val s = scrambler.generate(event)
            assertTrue(s.isNotBlank(), event)
            val svg = scrambler.drawSvg(event, s)
            assertTrue(svg != null && svg.contains("<svg"), "no svg for $event")
        }
    }

    @Test fun `unknown events`() {
        assertFalse(scrambler.supports("magic"))
        assertFailsWith<IllegalArgumentException> { scrambler.generate("magic") }
        assertEquals(null, scrambler.drawSvg("333", "not a scramble"))
    }

    @Test fun `time formatting with 3 decimals and penalties`() {
        assertEquals("12.35", formatTime(12_345L))
        assertEquals("12.345", formatTime(12_345L, 3))
        assertEquals("1:02.005", formatTime(62_005L, 3))
        assertEquals("1:02.01", formatTime(62_005L))
        assertEquals("14.34+", formatSolve(12_340, Penalty.PLUS2))
        assertEquals("DNF(12.34)", formatSolve(12_340, Penalty.DNF))
    }
}
