package io.github.pdesous4.cubetrace.desktop.vision

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FrameLogTest {
    private fun log(vararg nanos: Long) = FrameLog(nanos.map { TimedFrame(it, byteArrayOf(it.toByte())) })

    @Test fun `nearest picks the closest frame, earlier on a tie`() {
        val l = log(100, 150, 200, 260)
        assertEquals(100L, l.nearest(0)?.nanos)
        assertEquals(150L, l.nearest(160)?.nanos)
        assertEquals(150L, l.nearest(175)?.nanos, "tie goes to the earlier frame")
        assertEquals(200L, l.nearest(229)?.nanos)
        assertEquals(260L, l.nearest(10_000)?.nanos)
        assertNull(FrameLog(emptyList()).nearest(5))
    }

    /** Offers a frame every 33 ms (a 30 fps camera) for [ms], starting at [from]. */
    private fun FrameKeeper.feed(from: Long, ms: Int) {
        var t = from
        while (t < from + ms * 1_000_000L) {
            if (wants(t)) add(t, byteArrayOf(1))
            t += 33_000_000L
        }
    }

    @Test fun `the keeper keeps frames from the first one, at most fps a second, whatever nanoTime looks like`() {
        // System.nanoTime can be any value: small, huge, or negative.
        for (origin in listOf(0L, 123_456_789_000L, Long.MAX_VALUE / 2, -9_000_000_000L, Long.MIN_VALUE / 2)) {
            val keeper = FrameKeeper(fps = 20, maxFrames = 1_000)
            keeper.feed(origin, 100) // before the solve: ignored
            keeper.begin()
            keeper.feed(origin + 200_000_000L, 1_000)
            val log = keeper.end()
            val frames = log?.frames.orEmpty()
            kotlin.test.assertTrue(frames.size in 15..20, "origin $origin kept ${frames.size}")
            kotlin.test.assertEquals(origin + 200_000_000L, frames.first().nanos, "the first frame is kept")
            kotlin.test.assertTrue(frames.zipWithNext().all { (a, b) -> b.nanos - a.nanos >= 50_000_000L })
            assertNull(keeper.end(), "nothing after the end")
        }
    }

    @Test fun `the keeper stops at its limit`() {
        val keeper = FrameKeeper(fps = 20, maxFrames = 5)
        keeper.begin()
        keeper.feed(0, 2_000)
        assertEquals(5, keeper.end()?.frames?.size)
    }
}
