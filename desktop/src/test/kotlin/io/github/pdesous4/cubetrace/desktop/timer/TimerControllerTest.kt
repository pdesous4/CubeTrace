package io.github.pdesous4.cubetrace.desktop.timer

import io.github.pdesous4.cubetrace.core.model.AppSettings
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.repo.SessionInfo
import io.github.pdesous4.cubetrace.core.scramble.Scrambler
import io.github.pdesous4.cubetrace.core.stats.NewPb
import io.github.pdesous4.cubetrace.core.stats.PbScope
import io.github.pdesous4.cubetrace.core.timer.TimerState
import io.github.pdesous4.cubetrace.core.train.TrainingScramble
import io.github.pdesous4.cubetrace.desktop.AppContainer
import io.github.pdesous4.cubetrace.desktop.data.Databases
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val Int.ms: Long get() = this * 1_000_000L

/** Numbered scrambles so tests can tell them apart. */
private class FakeScrambler : Scrambler {
    var count = 0
    override fun supports(event: String) = true
    override fun generate(event: String) = "R U F${++count}"
    override fun drawSvg(event: String, scramble: String): String? = null
}

class TimerControllerTest {
    private val container = AppContainer(Databases.inMemory())
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Unconfined)
    private val timer = TimerController(container, ScrambleQueue(FakeScrambler(), scope), scope, clock = { 1_000 })
    private var t = 0L

    /** Waits until every launched save/scramble job has finished. */
    private suspend fun settle() = withTimeout(5_000) {
        while (job.children.any { it.isActive }) yield()
    }

    private suspend fun setUp(mode: SolveMode, settings: AppSettings = AppSettings()): SessionInfo {
        val session = container.sessions.create("3x3", "333")
        timer.bind(session, mode, settings)
        settle()
        return session
    }

    /** Hold space past the arm delay, release, solve for [solveMs], press to stop, release. */
    private suspend fun solve(solveMs: Int) {
        timer.press(t); t += 400.ms
        timer.onFrame(t)
        timer.release(t); t += solveMs.ms
        timer.press(t); t += 50.ms
        timer.release(t); t += 1_000.ms
        settle()
    }

    private suspend fun saved(session: SessionInfo) = container.solves.observeSession(session.id).first()

    @Test fun `PBs are told apart as session only or for the whole category`() = runBlocking {
        val old = container.sessions.create("Old", "333")
        timer.bind(old, SolveMode.PRACTICE, AppSettings())
        settle()
        solve(10_000)
        solve(10_500)

        val session = container.sessions.create("New", "333")
        timer.bind(session, SolveMode.PRACTICE, AppSettings())
        settle()
        fun singles() = timer.pbEvent?.pbs.orEmpty().filter { it.label == "single" }

        solve(13_000)
        assertTrue(singles().isEmpty(), "nothing to beat in the session yet, and slower than the category")
        solve(12_000)
        assertEquals(listOf(NewPb("single", 12_000.0, PbScope.SESSION)), singles(), "beats the session, not the category")
        solve(9_000)
        assertEquals(listOf(NewPb("single", 9_000.0, PbScope.CATEGORY)), singles(), "beats every 3x3 session")
        assertEquals("3x3", timer.pbEvent?.categoryLabel)

        // Another category doesn't count: a 3x3 F2L session's PB is only measured against F2L.
        val f2l = container.sessions.create("F2L", "333", "f2l")
        timer.bind(f2l, SolveMode.PRACTICE, AppSettings())
        settle()
        solve(5_000)
        solve(4_000)
        assertEquals(listOf(NewPb("single", 4_000.0, PbScope.CATEGORY)), singles())
        assertEquals("3x3 · F2L", timer.pbEvent?.categoryLabel)
    }

    @Test fun `a practice solve is saved with its scramble`() = runBlocking {
        val session = setUp(SolveMode.PRACTICE)
        val scramble = timer.scramble?.text
        assertNotNull(scramble)
        solve(12_340)

        val s = saved(session).single()
        assertEquals(12_340, s.timeMs)
        assertEquals(scramble, s.scramble)
        assertEquals(SolveMode.PRACTICE, s.mode)
        assertEquals("333", s.event)
        assertTrue(timer.scramble?.text != scramble, "a new scramble is shown after the solve")
    }

    @Test fun `custom scrambles apply only to their session`() = runBlocking {
        val session = setUp(SolveMode.PRACTICE)
        var n = 0
        timer.customScrambles = session.id to { TrainingScramble("U R${++n}", caseKey = "oll:$n") }
        settle()
        assertEquals("U R1", timer.scramble?.text)
        solve(3_000)
        assertEquals("U R1", saved(session).single().scramble)
        assertEquals("oll:1", saved(session).single().trainingCase, "the case is saved with the solve")
        assertEquals("U R2", timer.scramble?.text, "the next one is custom too")

        val other = container.sessions.create("Other", "333")
        timer.bind(other, SolveMode.PRACTICE, AppSettings()); settle()
        assertTrue(timer.scramble!!.text.startsWith("R U F"), "other sessions keep TNoodle")

        timer.bind(session, SolveMode.PRACTICE, AppSettings()); settle()
        timer.customScrambles = null; settle()
        assertTrue(timer.scramble!!.text.startsWith("R U F"), "back to TNoodle when cleared")
    }

    @Test fun `3x3 training sessions get training scrambles`() = runBlocking {
        val pll = container.sessions.create("PLL", "333", "pll")
        timer.bind(pll, SolveMode.PRACTICE, AppSettings()); settle()
        val text = assertNotNull(timer.scramble?.text)
        assertEquals(io.github.pdesous4.cubetrace.core.cube.ScrambleKind.PLL, io.github.pdesous4.cubetrace.core.cube.classifyScramble(text), text)
        assertTrue(timer.scramble?.trainingCase?.startsWith("pll:") == true, "PLL scrambles are one case, so per-case stats count them")

        val oh = container.sessions.create("OH PLL", "333oh", "pll")
        timer.bind(oh, SolveMode.PRACTICE, AppSettings()); settle()
        assertTrue(timer.scramble!!.text.startsWith("R U F"), "only 3x3 sessions; others keep TNoodle")
    }

    @Test fun `penalty, delete and undo on the last solve`() = runBlocking {
        val session = setUp(SolveMode.PRACTICE)
        solve(10_000)
        timer.setPenalty(Penalty.PLUS2); settle()
        assertEquals(Penalty.PLUS2, saved(session).single().penalty)

        timer.deleteLast(); settle()
        assertTrue(saved(session).isEmpty())
        timer.undoDelete(); settle()
        assertEquals(1, saved(session).size)
    }

    @Test fun `retry reuses the scramble and links the original, then the fresh scramble comes back`() = runBlocking {
        val session = setUp(SolveMode.PRACTICE)
        val first = timer.scramble!!.text
        solve(10_000)
        val fresh = timer.scramble!!.text

        timer.retryLast(); settle()
        assertEquals(first, timer.scramble!!.text)
        solve(9_000)

        val (original, retry) = saved(session)
        assertEquals(original.id, retry.retryOf)
        assertEquals(first, retry.scramble)
        assertEquals(fresh, timer.scramble!!.text)
    }

    @Test fun `comp mode forces inspection, groups rounds of 5 and blocks retry`() = runBlocking {
        val session = setUp(SolveMode.COMP, AppSettings(practiceInspection = false))

        // Inspection is on even though the practice setting is off: press/release starts it.
        timer.press(t); t += 50.ms
        timer.release(t); t += 16_000.ms // 16 s of inspection -> +2
        solve(10_000)
        assertEquals(Penalty.PLUS2, saved(session).single().penalty)

        timer.retryLast(); settle()
        assertNull(timer.retrying, "no retries in comp")

        repeat(4) {
            timer.press(t); t += 50.ms
            timer.release(t); t += 5_000.ms
            solve(11_000)
        }
        val solves = saved(session)
        assertEquals(5, solves.size)
        assertEquals(1, solves.map { it.roundId }.distinct().size)
        assertNull(container.rounds.openRound(session.id), "round completes after 5 solves")
        assertEquals(1, container.rounds.observeSession(session.id).first().size)

        // A mis-start on the last solve: deleting it reopens the round, and the redo finishes it.
        timer.deleteLast(); settle()
        assertEquals(4, saved(session).size)
        assertEquals(solves[0].roundId, container.rounds.openRound(session.id)?.id)
        timer.press(t); t += 50.ms
        timer.release(t); t += 5_000.ms
        solve(12_000)
        assertEquals(5, saved(session).size)
        assertEquals(1, saved(session).map { it.roundId }.distinct().size)
        assertNull(container.rounds.openRound(session.id))
    }

    /** Start a solve with space, then stop it with space and keep holding while the OS repeats key-downs. */
    private suspend fun stopAndKeepHolding(solveMs: Int) {
        timer.spaceDown(t); t += 400.ms
        timer.onFrame(t)
        timer.spaceUp(t); t += solveMs.ms
        timer.spaceDown(t) // stops the solve
        repeat(30) { t += 33.ms; timer.spaceDown(t); timer.onFrame(t) } // key repeat, ~1 s
        timer.spaceUp(t)
        settle()
    }

    @Test fun `holding space after stopping doesn't start the next solve`() = runBlocking {
        val session = setUp(SolveMode.PRACTICE)
        stopAndKeepHolding(10_000)
        assertTrue(timer.state is TimerState.Stopped, "still stopped, was ${timer.state}")
        assertEquals(1, saved(session).size)

        // A fresh press after letting go works as usual.
        timer.spaceDown(t); t += 400.ms
        timer.onFrame(t)
        timer.spaceUp(t)
        assertTrue(timer.state is TimerState.Running)
    }

    @Test fun `holding space after stopping doesn't start inspection`() = runBlocking {
        setUp(SolveMode.PRACTICE, AppSettings(practiceInspection = true))
        timer.spaceDown(t); t += 50.ms
        timer.spaceUp(t); t += 3_000.ms // inspection
        stopAndKeepHolding(10_000)
        assertTrue(timer.state is TimerState.Stopped, "still stopped, was ${timer.state}")
    }

    @Test fun `a dialog taking the keyboard clears a held space`() = runBlocking {
        setUp(SolveMode.PRACTICE)
        timer.spaceDown(t) // key-up goes to the dialog instead
        timer.cancel()
        timer.keysEnabled = false
        timer.keysEnabled = true
        t += 100.ms
        timer.spaceDown(t); t += 400.ms
        timer.onFrame(t)
        assertTrue(timer.state is TimerState.Armed, "the next press isn't swallowed, was ${timer.state}")
    }

    @Test fun `the timer doesn't start until the scramble is shown`() = runBlocking {
        val gate = java.util.concurrent.CountDownLatch(1)
        val slow = object : Scrambler {
            override fun supports(event: String) = event == "333"
            override fun generate(event: String): String { gate.await(); return "R U R'" }
            override fun drawSvg(event: String, scramble: String): String? = null
        }
        val slowTimer = TimerController(container, ScrambleQueue(slow, scope), scope, clock = { 1_000 })
        slowTimer.bind(container.sessions.create("3x3", "333"), SolveMode.PRACTICE, AppSettings())
        assertTrue(slowTimer.waitingForScramble())
        slowTimer.spaceDown(t); t += 400.ms
        slowTimer.onFrame(t)
        assertTrue(slowTimer.state is TimerState.Idle, "ignored while generating, was ${slowTimer.state}")
        slowTimer.spaceUp(t)

        gate.countDown(); settle()
        assertEquals("R U R'", slowTimer.scramble?.text)
        slowTimer.spaceDown(t); t += 400.ms
        slowTimer.onFrame(t)
        assertTrue(slowTimer.state is TimerState.Armed)

        // Events without a scrambler start right away.
        slowTimer.cancel()
        slowTimer.bind(container.sessions.create("Other", "fto"), SolveMode.PRACTICE, AppSettings())
        assertTrue(!slowTimer.waitingForScramble())
    }

    @Test fun `with phases, the stop key records named splits and the last press saves the solve`() = runBlocking {
        val session = container.sessions.create("CFOP", "333", phases = listOf("Cross", "F2L", "OLL", "PLL"))
        timer.bind(session, SolveMode.PRACTICE, AppSettings()); settle()
        timer.spaceDown(t); t += 400.ms
        timer.onFrame(t)
        timer.spaceUp(t)
        for (phaseMs in listOf(2_000, 7_000, 3_000)) {
            t += phaseMs.ms
            timer.spaceDown(t); timer.spaceUp(t + 30.ms)
            assertTrue(timer.state is TimerState.Running, "a split, not a stop")
        }
        t += 1_500.ms
        timer.spaceDown(t); timer.spaceUp(t)
        settle()

        val s = saved(session).single()
        assertEquals(13_500, s.timeMs)
        assertEquals(listOf("Cross" to 2_000L, "F2L" to 9_000L, "OLL" to 12_000L), s.splits.map { it.phase to it.offsetMs })
        assertEquals(s.splits, timer.lastSolve?.splits)

        // The correction editor's save replaces them.
        timer.setSplits(listOf(io.github.pdesous4.cubetrace.core.model.Split("Cross", 2_100, edited = true))); settle()
        assertEquals(listOf(2_100L), saved(session).single().splits.map { it.offsetMs })
    }

    @Test fun `escape-style cancel discards a running solve`() = runBlocking {
        val session = setUp(SolveMode.PRACTICE)
        timer.press(t); t += 400.ms
        timer.onFrame(t)
        timer.release(t); t += 3_000.ms
        timer.cancel(); settle()
        assertTrue(saved(session).isEmpty())
    }

    /** A microphone that "hears" claps [clapsAfterMs] after the start of whatever it is asked for. */
    private class FakeMic(private val clapsAfterMs: List<Int>) : io.github.pdesous4.cubetrace.desktop.audio.SplitMic {
        override var isOpen = false
        var opened = 0
        override fun open(device: String?): Boolean { isOpen = true; opened++; return true }
        override fun close() { isOpen = false }
        override fun clip(fromNanos: Long, toNanos: Long, latencyMs: Int): io.github.pdesous4.cubetrace.desktop.audio.AudioClip {
            val rate = 16_000
            val r = kotlin.random.Random(4)
            val x = FloatArray(((toNanos - fromNanos) / 1_000_000L * rate / 1000).toInt()) { (r.nextDouble(-1.0, 1.0) * 0.005).toFloat() }
            for (ms in clapsAfterMs) {
                val at = ms * rate / 1000
                for (i in 0 until 600) if (at + i < x.size) x[at + i] += (r.nextDouble(-1.0, 1.0) * 0.6 * kotlin.math.exp(-i / 120.0)).toFloat()
            }
            return io.github.pdesous4.cubetrace.desktop.audio.AudioClip(x, rate, fromNanos)
        }
    }

    @Test fun `in a clap session the stop key only stops and the splits come from the recording`() = runBlocking {
        val mic = FakeMic(clapsAfterMs = listOf(2_000, 4_500, 6_000))
        val audioTimer = TimerController(container, ScrambleQueue(FakeScrambler(), scope), scope, clock = { 1_000 }, mic = mic)
        val created = container.sessions.create("Claps", "333", phases = listOf("Cross", "F2L", "OLL", "PLL"))
        container.sessions.setSplitInput(created.id, io.github.pdesous4.cubetrace.core.model.SplitInput.SOUND)
        val session = container.sessions.get(created.id)!!
        audioTimer.bind(session, SolveMode.PRACTICE, AppSettings())
        settle()

        audioTimer.press(t); t += 400.ms
        audioTimer.onFrame(t)
        audioTimer.release(t); t += 8_000.ms
        audioTimer.press(t); t += 50.ms // one press stops: no key splits
        audioTimer.release(t)
        settle()

        val s = saved(session).single()
        assertEquals(8_000L, s.timeMs)
        assertEquals(listOf("Cross", "F2L", "OLL"), s.splits.map { it.phase })
        assertTrue(s.splits.zip(listOf(2_000L, 4_500L, 6_000L)).all { (sp, want) -> kotlin.math.abs(sp.offsetMs - want) <= 5 }, "${s.splits}")
        assertTrue(s.splits.all { it.source == io.github.pdesous4.cubetrace.core.model.SplitSource.AUDIO })
        assertNull(audioTimer.audioNote)
        assertEquals(1, mic.opened)

        // Switching to a session without audio splits turns the microphone off.
        audioTimer.bind(container.sessions.create("Plain", "333"), SolveMode.PRACTICE, AppSettings())
        assertTrue(!mic.isOpen)
    }

    @Test fun `missing claps leave fewer splits and a note`() = runBlocking {
        val mic = FakeMic(clapsAfterMs = listOf(3_000))
        val audioTimer = TimerController(container, ScrambleQueue(FakeScrambler(), scope), scope, clock = { 1_000 }, mic = mic)
        val created = container.sessions.create("Claps", "333", phases = listOf("Cross", "F2L", "OLL", "PLL"))
        container.sessions.setSplitInput(created.id, io.github.pdesous4.cubetrace.core.model.SplitInput.SOUND)
        audioTimer.bind(container.sessions.get(created.id)!!, SolveMode.PRACTICE, AppSettings())
        settle()
        audioTimer.press(t); t += 400.ms
        audioTimer.onFrame(t)
        audioTimer.release(t); t += 7_000.ms
        audioTimer.press(t); audioTimer.release(t + 50.ms)
        settle()
        assertEquals(listOf("Cross"), saved(created).single().splits.map { it.phase })
        assertEquals("Heard 1 of 3 splits. Add the rest in the split editor.", audioTimer.audioNote)
    }

    /** A camera whose "frames" the test adds by hand, with the test clock's times. */
    private class FakeCamera : io.github.pdesous4.cubetrace.desktop.vision.SplitCamera {
        override var isOpen = true
        private var keeping = false
        private val frames = mutableListOf<io.github.pdesous4.cubetrace.desktop.vision.TimedFrame>()
        fun frame(nanos: Long, id: Int) { if (keeping) frames += io.github.pdesous4.cubetrace.desktop.vision.TimedFrame(nanos, byteArrayOf(id.toByte())) }
        override fun beginSolve() { keeping = true; frames.clear() }
        override fun endSolve() = io.github.pdesous4.cubetrace.desktop.vision.FrameLog(frames.toList()).also { keeping = false; frames.clear() }
        override fun close() { isOpen = false }
    }

    @Test fun `with verify on, the last solve has a photo at each split and at the stop`() = runBlocking {
        val camera = FakeCamera()
        val photoTimer = TimerController(container, ScrambleQueue(FakeScrambler(), scope), scope, clock = { 1_000 }, camera = camera)
        val session = container.sessions.create("CFOP", "333", phases = listOf("Cross", "F2L", "OLL", "PLL"))
        photoTimer.bind(session, SolveMode.PRACTICE, AppSettings())
        settle()
        photoTimer.verify(true)
        assertTrue(photoTimer.verifySplits)

        photoTimer.press(t); t += 400.ms
        photoTimer.onFrame(t)
        photoTimer.release(t)
        val start = t
        // A frame every 100 ms; frame id = tenths of a second into the solve.
        for (i in 0..60) camera.frame(start + (i * 100).ms, i)
        t += 2_000.ms; photoTimer.press(t); t += 50.ms; photoTimer.release(t)   // Cross at 2.0
        t += 2_040.ms; photoTimer.press(t); t += 50.ms; photoTimer.release(t)   // F2L at ~4.09
        t += 960.ms; photoTimer.press(t); t += 50.ms; photoTimer.release(t)     // OLL at ~5.1
        t += 900.ms; photoTimer.press(t); t += 50.ms; photoTimer.release(t)     // stop at ~6.05
        settle()

        val solve = saved(session).single()
        val photos = assertNotNull(photoTimer.photos)
        assertEquals(solve.id, photos.solveId)
        val ids = solve.splits.map { photos.at(it.offsetMs)!!.single().toInt() } + photos.at(solve.timeMs)!!.single().toInt()
        assertEquals(listOf(20, 41, 51, 60), ids)

        // Another session turns it off and closes the camera; the photos go with the old context.
        photoTimer.bind(container.sessions.create("Other", "333", phases = listOf("A", "B")), SolveMode.PRACTICE, AppSettings())
        assertTrue(!photoTimer.verifySplits && !camera.isOpen)
        assertNull(photoTimer.photos)
    }

    @Test fun `with verify off, nothing is recorded`() = runBlocking {
        val camera = FakeCamera()
        val photoTimer = TimerController(container, ScrambleQueue(FakeScrambler(), scope), scope, clock = { 1_000 }, camera = camera)
        val session = container.sessions.create("CFOP", "333", phases = listOf("Cross", "F2L"))
        photoTimer.bind(session, SolveMode.PRACTICE, AppSettings())
        settle()
        photoTimer.press(t); t += 400.ms
        photoTimer.onFrame(t)
        photoTimer.release(t)
        camera.frame(t, 1)
        t += 1_000.ms; photoTimer.press(t); t += 50.ms; photoTimer.release(t)
        t += 1_000.ms; photoTimer.press(t); t += 50.ms; photoTimer.release(t)
        settle()
        assertEquals(1, saved(session).size)
        assertNull(photoTimer.photos)
    }
}
