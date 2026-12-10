package io.github.pdesous4.cubetrace.core.timer

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.timer.TimerEffect.Armed
import io.github.pdesous4.cubetrace.core.timer.TimerEffect.Finished
import io.github.pdesous4.cubetrace.core.timer.TimerEffect.InspectionCue
import io.github.pdesous4.cubetrace.core.timer.TimerEffect.InspectionStarted
import io.github.pdesous4.cubetrace.core.timer.TimerEffect.Started
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Milliseconds → nanoseconds, so tests read in ms. */
private val Int.ms: Long get() = this * 1_000_000L

class TimerStateMachineTest {
    @Test fun `hold, arm, release, stop`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 300))
        t.press(0)
        assertIs<TimerState.Holding>(t.state)
        assertEquals(emptyList(), t.tick(299.ms))
        assertEquals(listOf<TimerEffect>(Armed), t.tick(300.ms))
        assertEquals(listOf<TimerEffect>(Started), t.release(500.ms))
        assertEquals(1_000L, t.elapsedMs(1_500.ms))
        assertEquals(listOf<TimerEffect>(Finished(TimerResult(12_345, Penalty.OK))), t.press(12_845.ms))
        // Releasing the key that stopped the timer must not start anything.
        assertEquals(emptyList(), t.release(12_900.ms))
        assertIs<TimerState.Stopped>(t.state)
    }

    @Test fun `releasing before the arm delay goes back to idle`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 300))
        t.press(0)
        assertEquals(emptyList(), t.release(200.ms))
        assertIs<TimerState.Idle>(t.state)
    }

    @Test fun `release arms even without a tick in between`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 300))
        t.press(0)
        assertEquals(listOf(Armed, Started), t.release(400.ms))
        assertIs<TimerState.Running>(t.state)
    }

    @Test fun `zero arm delay arms on press`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 0))
        assertEquals(listOf<TimerEffect>(Armed), t.press(0))
    }

    @Test fun `key repeat while holding is ignored`() {
        val t = TimerStateMachine()
        t.press(0)
        assertEquals(emptyList(), t.press(50.ms))
        t.tick(300.ms)
        assertEquals(emptyList(), t.press(350.ms))
        assertIs<TimerState.Armed>(t.state)
    }

    @Test fun `next solve can start from stopped and keeps the last result while holding`() {
        val t = TimerStateMachine()
        t.press(0); t.release(400.ms); t.press(10_400.ms); t.release(10_450.ms)
        t.press(20_000.ms)
        val holding = assertIs<TimerState.Holding>(t.state)
        assertEquals(TimerResult(10_000, Penalty.OK), holding.last)
        t.release(20_100.ms)
        assertEquals(TimerState.Idle(TimerResult(10_000, Penalty.OK)), t.state)
    }

    @Test fun `cancel discards a running solve`() {
        val t = TimerStateMachine()
        t.press(0); t.release(400.ms)
        assertEquals(listOf<TimerEffect>(TimerEffect.Cancelled), t.cancel())
        assertEquals(TimerState.Idle(), t.state)
    }

    private fun inspectThenStartAt(startMs: Int): TimerResult {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 300, inspection = true))
        t.press(0)
        assertEquals(listOf<TimerEffect>(InspectionStarted), t.release(0))
        t.press((startMs - 500).ms)
        assertTrue(Started in t.release(startMs.ms))
        val finished = t.press((startMs + 10_000).ms).single()
        return assertIs<Finished>(finished).result
    }

    @Test fun `inspection penalties at the WCA boundaries`() {
        assertEquals(TimerResult(10_000, Penalty.OK), inspectThenStartAt(15_000))
        assertEquals(TimerResult(10_000, Penalty.PLUS2), inspectThenStartAt(15_001))
        assertEquals(TimerResult(10_000, Penalty.PLUS2), inspectThenStartAt(17_000))
        assertEquals(TimerResult(10_000, Penalty.DNF), inspectThenStartAt(17_001))
    }

    @Test fun `inspection cues fire once each, also while holding`() {
        val t = TimerStateMachine(TimerConfig(inspection = true))
        t.press(0); t.release(0)
        assertEquals(emptyList(), t.tick(7_999.ms))
        assertEquals(listOf<TimerEffect>(InspectionCue(8_000)), t.tick(8_000.ms))
        assertEquals(emptyList(), t.tick(9_000.ms))
        t.press(11_900.ms)
        assertEquals(listOf<TimerEffect>(InspectionCue(12_000)), t.tick(12_000.ms))
        assertEquals(listOf<TimerEffect>(Armed), t.tick(12_200.ms))
    }

    @Test fun `a bounce right after stopping does not start inspection`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 0, inspection = true, stopLockoutMs = 250))
        t.press(0); t.release(0) // inspection starts at 0
        t.press(500.ms); t.release(500.ms) // starts the solve at 500 ms
        assertIs<TimerState.Running>(t.state)
        t.press(10_000.ms) // stops it
        assertIs<TimerState.Stopped>(t.state)
        // Bounce: release, then press again within the lockout. Nothing starts.
        assertEquals(emptyList(), t.release(10_030.ms))
        assertEquals(emptyList(), t.press(10_060.ms))
        assertIs<TimerState.Stopped>(t.state)
        // After the lockout, a deliberate press starts the next inspection.
        t.release(10_200.ms)
        assertEquals(emptyList(), t.press(10_400.ms))
        assertEquals(listOf<TimerEffect>(InspectionStarted), t.release(10_450.ms))
    }

    @Test fun `releasing too early during inspection keeps inspecting`() {
        val t = TimerStateMachine(TimerConfig(inspection = true))
        t.press(0); t.release(0)
        t.press(5_000.ms); t.release(5_100.ms)
        assertEquals(TimerState.Inspecting(0), t.state)
    }

    @Test fun `with phases, presses record splits until the last one stops the timer`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 0, splitCount = 3))
        t.press(0); t.release(0)
        assertEquals(listOf<TimerEffect>(TimerEffect.Split(0, 2_000)), t.press(2_000.ms))
        t.release(2_050.ms)
        assertEquals(listOf<TimerEffect>(TimerEffect.Split(1, 9_000)), t.press(9_000.ms))
        assertEquals(listOf<TimerEffect>(TimerEffect.Split(2, 12_000)), t.press(12_000.ms))
        assertIs<TimerState.Running>(t.state)
        assertEquals(12_500L, t.elapsedMs(12_500.ms), "the clock keeps running through splits")
        assertEquals(
            listOf<TimerEffect>(Finished(TimerResult(13_000, Penalty.OK, listOf(2_000, 9_000, 12_000)))),
            t.press(13_000.ms),
        )
    }

    @Test fun `a bouncing key can't record two splits, but a quick double tap for a skipped phase can`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 0, splitCount = 2))
        t.press(0); t.release(0)
        t.press(3_000.ms)
        assertEquals(emptyList(), t.press(3_020.ms), "bounce 20 ms later")
        assertEquals(listOf<TimerEffect>(TimerEffect.Split(1, 3_150)), t.press(3_150.ms), "a deliberate second tap")
        assertEquals(emptyList(), t.press(3_200.ms), "bounce after the second split too")
        val done = t.press(5_000.ms).single()
        assertEquals(listOf(3_000L, 3_150L), (done as Finished).result.splitsMs)
    }

    @Test fun `the stop press needs no lockout without phases`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 0))
        t.press(0); t.release(0)
        assertEquals(listOf<TimerEffect>(Finished(TimerResult(30, Penalty.OK))), t.press(30.ms))
    }

    @Test fun `splits keep the inspection penalty`() {
        val t = TimerStateMachine(TimerConfig(armDelayMs = 0, inspection = true, splitCount = 1))
        t.press(0); t.release(0) // inspection starts
        t.press(16_000.ms); t.release(16_000.ms) // starts the solve after 16 s: +2
        t.press(20_000.ms)
        val done = t.press(25_000.ms).single() as Finished
        assertEquals(TimerResult(9_000, Penalty.PLUS2, listOf(4_000)), done.result)
    }
}
