package io.github.pdesous4.cubetrace.core.audio

import io.github.pdesous4.cubetrace.core.model.SplitInput
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OnsetsTest {
    private val rate = 16_000

    /** Turning noise: a hiss plus quiet clacks every ~120 ms, like a cube being turned. */
    private fun turning(seconds: Double, seed: Int = 1): FloatArray {
        val r = Random(seed)
        val out = FloatArray((seconds * rate).toInt()) { (r.nextDouble(-1.0, 1.0) * 0.01).toFloat() }
        var t = r.nextInt(rate / 20)
        while (t < out.size) {
            for (i in 0 until rate / 100) if (t + i < out.size) out[t + i] += (r.nextDouble(-1.0, 1.0) * 0.08 * exp(-i / 40.0)).toFloat()
            t += rate * 9 / 100 + r.nextInt(rate * 6 / 100)
        }
        return out
    }

    private fun addClap(x: FloatArray, atMs: Int, seed: Int) {
        val r = Random(seed)
        val at = atMs * rate / 1000
        for (i in 0 until rate / 25) if (at + i < x.size) x[at + i] += (r.nextDouble(-1.0, 1.0) * 0.6 * exp(-i / 120.0)).toFloat()
    }

    private fun addWhistle(x: FloatArray, atMs: Int, lengthMs: Int, hz: Double = 1500.0) {
        val at = atMs * rate / 1000
        val len = lengthMs * rate / 1000
        val fade = rate / 100
        for (i in 0 until len) {
            val env = min(1.0, min(i, len - i).toDouble() / fade)
            x[at + i] += (0.05 * env * sin(2 * PI * hz * i / rate)).toFloat()
        }
    }

    private fun ms(o: Onset) = o.sample * 1000 / rate

    @Test fun `claps are found to a few ms and cube clacks are not`() {
        val level = AudioSplits.levelsFromNoise(turning(5.0, seed = 9), rate).click
        val x = turning(3.0)
        listOf(800, 1600, 2400).forEachIndexed { i, t -> addClap(x, t, i) }
        val onsets = OnsetDetector.detectAll(ClickDetector(rate, level), x)
        assertEquals(3, onsets.size, "found $onsets")
        onsets.zip(listOf(800L, 1600L, 2400L)).forEach { (o, t) -> assertTrue(abs(ms(o) - t) <= 5, "${ms(o)} vs $t") }
        assertTrue(OnsetDetector.detectAll(ClickDetector(rate, level), turning(5.0, seed = 3)).isEmpty(), "turning alone")
    }

    @Test fun `whistles are found to about 10 ms and turning noise is not`() {
        val x = turning(3.0)
        addWhistle(x, 700, 300)
        addWhistle(x, 1900, 250, hz = 2200.0)
        val onsets = OnsetDetector.detectAll(WhistleDetector(rate), x)
        assertEquals(2, onsets.size, "found $onsets")
        onsets.zip(listOf(700L, 1900L)).forEach { (o, t) -> assertTrue(abs(ms(o) - t) <= 10, "${ms(o)} vs $t") }
        assertTrue(OnsetDetector.detectAll(WhistleDetector(rate), turning(5.0, seed = 3)).isEmpty(), "turning alone")
    }

    @Test fun `a blip shorter than a whistle is ignored`() {
        val x = turning(1.0)
        addWhistle(x, 300, 40)
        assertTrue(OnsetDetector.detectAll(WhistleDetector(rate), x).isEmpty())
    }

    @Test fun `feeding in chunks gives the same onsets as all at once`() {
        val x = turning(3.0)
        listOf(500, 1500).forEachIndexed { i, t -> addClap(x, t, i) }
        addWhistle(x, 2200, 300)
        for (make in listOf({ ClickDetector(rate, 0.1) }, { WhistleDetector(rate) })) {
            val whole = OnsetDetector.detectAll(make(), x)
            val d = make()
            val chunked = (0 until x.size step 333).flatMap { d.feed(x, it, min(x.size, it + 333)) } + d.finish()
            assertEquals(whole, chunked)
            assertTrue(whole.isNotEmpty())
        }
    }

    @Test fun `pick keeps the strongest onsets inside the guards, in time order`() {
        val onsets = listOf(
            TimedOnset(50, 99.0),    // hands leaving the timer
            TimedOnset(1200, 5.0),
            TimedOnset(1260, 9.0),   // echo of the one before: too close, the stronger wins
            TimedOnset(3000, 2.0),   // weakest, dropped
            TimedOnset(5000, 7.0),
            TimedOnset(7900, 50.0),  // the stop slam
        )
        assertEquals(listOf(1260L, 5000L), AudioSplits.pick(onsets, totalMs = 8000, count = 2))
        assertEquals(listOf(1260L, 3000L, 5000L), AudioSplits.pick(onsets, totalMs = 8000, count = 3))
        assertEquals(emptyList(), AudioSplits.pick(onsets, totalMs = 8000, count = 0))
    }

    @Test fun `one solve can mix claps and whistles`() {
        val levels = AudioSplits.levelsFromNoise(turning(5.0, seed = 9), rate)
        val x = turning(6.0)
        addClap(x, 1_500, 1)
        addWhistle(x, 3_000, 300)
        addClap(x, 4_500, 2)
        val splits = AudioSplits.find(SplitInput.SOUND, x, rate, levels.click, levels.whistle, totalMs = 6_000, count = 3) { it * 1000 / rate }
        assertEquals(3, splits.size, "$splits")
        splits.zip(listOf(1_500L, 3_000L, 4_500L)).forEach { (s, t) -> assertTrue(abs(s - t) <= 10, "$s vs $t") }
    }

    @Test fun `stored clap or whistle choices read as one sound option`() {
        assertEquals(SplitInput.SOUND, SplitInput.parse("CLICK"))
        assertEquals(SplitInput.SOUND, SplitInput.parse("WHISTLE"))
        assertEquals(SplitInput.SOUND, SplitInput.parse("SOUND"))
        assertEquals(SplitInput.KEY, SplitInput.parse("nonsense"))
    }

    @Test fun `latency is the median gap between key presses and their claps`() {
        val keys = listOf(1_000L, 2_000L, 3_000L, 4_000L, 5_000L).map { it * 1_000_000 }
        // Claps heard 40 ms late (one sloppy at 90 ms), plus a stray sound far from any key.
        val onsets = listOf(1_040L, 2_038L, 3_090L, 4_041L, 5_042L, 6_500L).map { it * 1_000_000 }
        assertEquals(41, AudioSplits.latencyMs(keys, onsets))
        assertEquals(null, AudioSplits.latencyMs(keys, listOf(1_040_000_000L, 9_000_000_000L)), "too few matches")
    }

    @Test fun `find maps samples to the solve clock`() {
        val x = turning(4.0)
        addClap(x, 1000, 1)
        addClap(x, 2500, 2)
        // The recording started 200 ms before the timer.
        val splits = AudioSplits.find(SplitInput.SOUND, x, rate, 0.1, null, totalMs = 3600, count = 3) { it * 1000 / rate - 200 }
        assertEquals(2, splits.size)
        assertTrue(abs(splits[0] - 800) <= 5 && abs(splits[1] - 2300) <= 5, "$splits")
    }
}
