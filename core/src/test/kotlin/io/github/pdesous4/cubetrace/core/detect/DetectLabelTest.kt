package io.github.pdesous4.cubetrace.core.detect

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DetectLabelTest {
    private val candidates = listOf(Candidate("oll", 0.52), Candidate("ll", 0.401))

    @Test fun `a kept suggestion agrees, a changed one doesn't`() {
        val d = Detection.Detected("cross", 0.9, "Median fits cross.", listOf(Candidate("cross", 0.9)))
        val kept = DetectLabel.of("s1", d, "cross", now = 7)
        assertEquals(DetectLabel.Kind.DETECTED, kept.kind)
        assertEquals("cross", kept.suggested)
        assertEquals(0.9, kept.confidence)
        assertEquals("cross=0.900", kept.candidates)
        assertEquals(CategoryDetector.VERSION, kept.detectorVersion)
        assertTrue(kept.agreed)
        assertFalse(DetectLabel.of("s1", d, "full", now = 7).agreed)
    }

    @Test fun `a tie stores both sides and either one agrees`() {
        val tie = Detection.Tie("oll", "ll", "OLL or LL.", candidates)
        val label = DetectLabel.of("s1", tie, "ll", now = 7)
        assertEquals("oll|ll", label.suggested)
        assertNull(label.confidence)
        assertEquals("oll=0.520;ll=0.401", label.candidates)
        assertTrue(label.agreed)
        assertFalse(DetectLabel.of("s1", tie, "pll", now = 7).agreed)
    }

    @Test fun `unsure has no suggestion and never agrees`() {
        val label = DetectLabel.of("s1", Detection.Unsure("Too few solves."), "full", now = 7)
        assertEquals(DetectLabel.Kind.UNSURE, label.kind)
        assertNull(label.suggested)
        assertEquals("", label.candidates)
        assertFalse(label.agreed)
    }
}
