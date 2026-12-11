package io.github.pdesous4.cubetrace.desktop.timer

import io.github.pdesous4.cubetrace.core.train.TrainingScramble
import io.github.pdesous4.cubetrace.core.train.TrainingScrambler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import io.github.pdesous4.cubetrace.core.model.AppSettings
import io.github.pdesous4.cubetrace.core.model.COMP_ROUND_SIZE
import io.github.pdesous4.cubetrace.core.model.CompRoundWithSolves
import io.github.pdesous4.cubetrace.core.model.ModeRules
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.SplitInput
import io.github.pdesous4.cubetrace.core.model.SplitSource
import io.github.pdesous4.cubetrace.core.audio.AudioSplits
import io.github.pdesous4.cubetrace.desktop.audio.AudioClip
import io.github.pdesous4.cubetrace.desktop.audio.SplitMic
import io.github.pdesous4.cubetrace.desktop.vision.FrameLog
import io.github.pdesous4.cubetrace.desktop.vision.SplitCamera
import io.github.pdesous4.cubetrace.core.repo.SessionInfo
import io.github.pdesous4.cubetrace.core.timer.TimerResult
import io.github.pdesous4.cubetrace.core.stats.NewPb
import io.github.pdesous4.cubetrace.core.stats.SolveFilter
import io.github.pdesous4.cubetrace.core.stats.beatsRounds
import io.github.pdesous4.cubetrace.core.stats.newPbs
import io.github.pdesous4.cubetrace.core.stats.summarize
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.stats.combinePbs
import io.github.pdesous4.cubetrace.desktop.SessionStats
import io.github.pdesous4.cubetrace.desktop.eventName
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.pdesous4.cubetrace.core.timer.TimerConfig
import io.github.pdesous4.cubetrace.core.timer.TimerEffect
import io.github.pdesous4.cubetrace.core.timer.TimerState
import io.github.pdesous4.cubetrace.core.timer.TimerStateMachine
import io.github.pdesous4.cubetrace.desktop.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The PBs one saved solve set, session and category ones (see [PbScope]). [categoryLabel] names
 * the category, e.g. "3x3" or "3x3 · PLL". [id] changes per event so the celebration restarts.
 */
data class PbEvent(val id: Long, val pbs: List<NewPb>, val categoryLabel: String)

/**
 * Connects the pure [TimerStateMachine] to keys, the clock, scrambles and storage.
 * All methods run on the UI thread; storage calls hop to IO inside the repositories.
 */
class TimerController(
    private val container: AppContainer,
    private val scrambles: ScrambleQueue,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * Stats already computed by the screens (the session's, and the category's when shown), reused
     * as the "before" side of PB checks when they cover exactly the same solves.
     */
    private val cachedStats: () -> List<SessionStats> = { emptyList() },
    /** The microphone for audio splits; null = none (audio sessions then split nothing). */
    private val mic: SplitMic? = null,
    /** The camera for split photos; null = none. Opened by the UI when the user turns photos on. */
    private val camera: SplitCamera? = null,
) {
    /**
     * "Verify splits": a photo at each split and at the stop of the next solves, so the user can
     * check when each phase really ended. Never saved: off at launch and when the session changes.
     * The UI opens the camera before turning it on.
     */
    var verifySplits by mutableStateOf(false)
        private set

    fun verify(on: Boolean) {
        verifySplits = on && camera != null
        if (!verifySplits) camera?.close()
    }

    /** Photos of the last solve, if it was recorded: one per split and one at the stop. Only the last solve keeps them. */
    var photos: SolvePhotos? by mutableStateOf(null)
        private set

    /** Why the last solve has no photos although "Verify splits" was on, for the timer screen. */
    var photoNote: String? by mutableStateOf(null)
        private set
    private val machine = TimerStateMachine()

    /** When the running solve started (`System.nanoTime`), for placing audio splits. */
    private var runStartedAt: Long? = null

    /** A note about the last solve's audio splits (none found, mic unavailable), for the timer screen. */
    var audioNote: String? by mutableStateOf(null)
        private set

    /** True when the current session splits from the microphone (an audio input and at least two phases). */
    val audioSession: Boolean get() = session?.let { it.splitInput.isAudio && it.phases.size >= 2 } == true

    var state: TimerState by mutableStateOf(TimerState.Idle())
        private set

    /** Elapsed ms of the running solve or inspection, refreshed every frame. */
    var elapsedMs by mutableLongStateOf(0L)
        private set

    /** Set briefly when an inspection cue fires, for a visual flash. */
    var cueFlashUntil by mutableLongStateOf(0L)
        private set

    var scramble: ScrambleWithImage? by mutableStateOf(null)
        private set

    /** The solve being retried with the current scramble, if any. */
    var retrying: Solve? by mutableStateOf(null)
        private set

    /** The most recent solve, for the penalty/comment/delete actions. */
    var lastSolve: Solve? by mutableStateOf(null)
        private set

    /** A just-deleted solve, kept so it can be restored. */
    var deleted: Solve? by mutableStateOf(null)
        private set

    /** PBs the last saved solve set, for the celebration. Cleared when the context changes or it's dismissed. */
    var pbEvent: PbEvent? by mutableStateOf(null)
        private set
    private var pbCounter = 0L

    /**
     * Bumped whenever a PB still being computed would be stale: a new solve or inspection, a
     * session or mode change, or an edit or delete of the last solve. A result whose save saw an
     * older value is dropped.
     */
    private var pbEpoch = 0L

    private fun invalidatePb() {
        pbEpoch++
        pbEvent = null
    }

    /** Ends the celebration [id], once it has played or left the screen. A newer one is kept. */
    fun dismissPbEvent(id: Long) {
        if (pbEvent?.id == id) pbEvent = null
    }

    /** Saves run one at a time, so each reads the session with the previous save already in it. */
    private val saveLock = Mutex()

    /**
     * Scrambles from somewhere other than TNoodle for one session id, e.g. calibration's last
     * layer scrambles or the trainer's cases. Called off the UI thread. Null = the session's usual
     * scrambles (TNoodle, or training scrambles for a 3x3 training category).
     */
    var customScrambles: Pair<String, () -> TrainingScramble>? = null
        set(value) {
            if (field == value) return
            field = value
            if (isIdle()) {
                retrying = null
                stashed = null
                loadNextScramble()
            }
        }

    /** False while a dialog (e.g. comment) has the keyboard. */
    var keysEnabled: Boolean
        get() = keysEnabledState
        set(value) {
            keysEnabledState = value
            spaceHeld = false // a key-up may have gone to the dialog
        }
    private var keysEnabledState by mutableStateOf(true)

    /**
     * True from a space key-down until its key-up. Holding a key makes the OS repeat key-down
     * events; only the first one counts, so holding space after stopping can't start the next solve.
     */
    private var spaceHeld = false

    var session: SessionInfo? = null
        private set
    var mode: SolveMode = SolveMode.PRACTICE
        private set
    private var settings = AppSettings()
    /** The fresh scramble set aside while a retry uses an old one. */
    private var stashed: ScrambleWithImage? = null
    private var scrambleJob: Job? = null

    /** Called whenever the session, mode or settings change. */
    fun bind(session: SessionInfo?, mode: SolveMode, settings: AppSettings) {
        // Split photos are switched on per session: another session (or one without phases) turns them off.
        if (verifySplits && (session?.id != this.session?.id || (session?.phases?.size ?: 0) < 2)) verify(false)
        val contextChanged = session?.id != this.session?.id || session?.event != this.session?.event || mode != this.mode ||
            session?.category != this.session?.category ||
            (settings.trainer.crossColor != this.settings.trainer.crossColor && trainingCategory(session) != null)
        this.session = session
        this.mode = mode
        this.settings = settings
        // The microphone stays on only while an audio-split session is current.
        if (!audioSession) mic?.close()
        if (contextChanged) {
            audioNote = null
            photos = null
            photoNote = null
            cancel()
            spaceHeld = false
            lastSolve = null
            deleted = null
            invalidatePb()
            retrying = null
            stashed = null
            session?.let { scrambles.warmUp(it.event) }
            loadNextScramble()
        }
    }

    private fun config() = TimerConfig(
        armDelayMs = settings.armDelayMs,
        inspection = ModeRules.inspectionEnabled(mode, settings.practiceInspection),
        inspectionCuesMs = if (settings.inspectionCues) listOf(8_000, 12_000) else emptyList(),
        // Audio sessions split from the recording, so the stop key only stops.
        splitCount = if (audioSession) 0 else (phases.size - 1).coerceAtLeast(0),
    )

    /** The current session's phases: the stop key records a split at each phase change. Empty = no splits. */
    val phases: List<String> get() = session?.phases.orEmpty()

    // ---- keyboard ----

    /** Handles a key event; returns true if it was used. Times are captured here, not on the next frame. */
    fun onKey(event: KeyEvent): Boolean {
        if (!keysEnabled) return false
        val now = System.nanoTime()
        val down = event.type == KeyEventType.KeyDown
        if (event.key == Key.Spacebar) {
            if (down) spaceDown(now) else if (event.type == KeyEventType.KeyUp) spaceUp(now)
            return true
        }
        // While running, any key stops the timer.
        if (state is TimerState.Running) {
            if (down) press(now)
            return true
        }
        if (!down) return false
        if (event.key == Key.Escape) {
            cancel()
            return true
        }
        if (event.isCtrlPressed) {
            when (event.key) {
                Key.One -> setPenalty(Penalty.OK)
                Key.Two -> setPenalty(Penalty.PLUS2)
                Key.Three -> setPenalty(Penalty.DNF)
                Key.Delete, Key.Backspace -> deleteLast()
                Key.Z -> undoDelete()
                Key.R -> retryLast()
                else -> return false
            }
            return true
        }
        return false
    }

    internal fun press(now: Long) {
        if (state is TimerState.Idle || state is TimerState.Stopped) {
            // Don't start without the scramble on screen, or the solve is saved without one.
            if (waitingForScramble()) return
            machine.config = config()
            // Opened on the first hold, so it's listening by the time the solve starts.
            if (audioSession && mic != null && !mic.open(settings.audio.device)) audioNote = "Couldn't open the microphone: no audio splits."
        }
        handle(machine.press(now))
    }

    /** True while a scramble for this session is still being generated or loaded. */
    fun waitingForScramble(): Boolean {
        val s = session ?: return false
        if (scramble != null) return false
        return customScrambles?.first == s.id || scrambles.supports(s.event)
    }

    internal fun release(now: Long) = handle(machine.release(now))

    /** Stops a running solve and saves it (e.g. a mouse click). Does nothing otherwise. */
    fun stopRunning(now: Long) {
        if (state is TimerState.Running) press(now)
    }

    /** Space went down. Repeats while it's held are ignored. */
    internal fun spaceDown(now: Long) {
        if (spaceHeld) return
        spaceHeld = true
        press(now)
    }

    internal fun spaceUp(now: Long) {
        spaceHeld = false
        release(now)
    }

    fun onFrame(now: Long) {
        handle(machine.tick(now))
        elapsedMs = machine.elapsedMs(now) ?: elapsedMs
    }

    fun cancel() = handle(machine.cancel())

    private fun handle(effects: List<TimerEffect>) {
        state = machine.state
        for (effect in effects) when (effect) {
            is TimerEffect.InspectionCue -> {
                Beeper.beep(if (effect.elapsedMs >= 12_000) 1_175.0 else 880.0)
                cueFlashUntil = System.nanoTime() + 300_000_000
            }
            is TimerEffect.Started, is TimerEffect.InspectionStarted -> {
                elapsedMs = 0
                invalidatePb() // a new solve ends the celebration
                if (effect is TimerEffect.Started) {
                    runStartedAt = (machine.state as? TimerState.Running)?.startedAt
                    if (verifySplits && camera?.isOpen == true) camera.beginSolve()
                }
            }
            is TimerEffect.Finished -> {
                elapsedMs = effect.result.timeMs
                val stoppedAt = (machine.state as? TimerState.Stopped)?.stoppedAt
                val frames = if (verifySplits) camera?.endSolve() else null
                photoNote = if (verifySplits && frames == null) {
                    "No photos for this solve: the camera sent no pictures. Click the camera picture to check it."
                } else null
                save(effect.result, audioClip(runStartedAt, stoppedAt), frames?.let { log -> runStartedAt?.let { FramesOfSolve(log, it) } })
            }
            TimerEffect.Cancelled -> { camera?.endSolve() }
            TimerEffect.Armed, is TimerEffect.Split -> {}
        }
    }

    // ---- solves ----

    /** The solve's recording, taken at the stop, when this is an audio-split session. */
    private class SolveAudio(val clip: AudioClip, val startedAt: Long, val input: SplitInput, val clickLevel: Double?, val whistleLevel: Double?)

    private fun audioClip(startedAt: Long?, stoppedAt: Long?): SolveAudio? {
        if (!audioSession || startedAt == null || stoppedAt == null) return null
        val s = session ?: return null
        val clip = mic?.takeIf { it.isOpen }?.clip(startedAt, stoppedAt, settings.audio.latencyMs) ?: return null
        return SolveAudio(clip, startedAt, s.splitInput, settings.audio.clickLevel, settings.audio.whistleLevel)
    }

    /** Phase splits found in [audio]: onsets placed on the solve's clock, the best [count] kept. */
    private fun audioSplits(audio: SolveAudio, timeMs: Long, count: Int): List<Long> =
        AudioSplits.find(audio.input, audio.clip.samples, audio.clip.sampleRate, audio.clickLevel, audio.whistleLevel, timeMs, count) { i ->
            (audio.clip.nanosOf(i) - audio.startedAt) / 1_000_000L
        }

    private fun save(result: TimerResult, audio: SolveAudio? = null, frames: FramesOfSolve? = null) {
        val session = session ?: return
        val timeMs = result.timeMs
        val penalty = result.penalty
        val audioWanted = audioSession
        // Split i ends phase i. The phases were read when the solve started, so the counts match.
        val keySplits = result.splitsMs.mapIndexed { i, offset ->
            Split(session.phases.getOrElse(i) { "Phase ${i + 1}" }, offset, SplitSource.MANUAL)
        }
        val mode = mode
        val scrambleText = scramble?.text.orEmpty()
        val trainingCase = scramble?.trainingCase
        val retryOf = retrying?.let { it.retryOf ?: it.id }
        retrying = null
        deleted = null
        val filter = SolveFilter(mode = mode, includeRetries = settings.includeRetries)
        val decimals = settings.decimals
        val epoch = ++pbEpoch
        scope.launch {
            val splits = if (!audioWanted) keySplits else {
                val wanted = session.phases.size - 1
                val found = if (audio == null) emptyList() else withContext(Dispatchers.Default) { audioSplits(audio, timeMs, wanted) }
                if (audio != null || mic != null) {
                    audioNote = when {
                        audio == null && mic?.isOpen != true -> "Couldn't open the microphone: no audio splits."
                        audio == null -> "No recording for this solve: no audio splits."
                        found.size < wanted -> "Heard ${found.size} of $wanted splits. Add the rest in the split editor."
                        else -> null
                    }
                }
                found.mapIndexed { i, offset -> Split(session.phases[i], offset, SplitSource.AUDIO) }
            }
            val (history, solve, completed) = saveLock.withLock {
                val prior = container.solves.observeSession(session.id).first()
                // The category: every session with this event and category, like the "All" stats.
                val groupIds = container.sessions.observeAll().first()
                    .filter { it.event == session.event && it.category == session.category }.map { it.id }
                val history = if (groupIds.size > 1) {
                    History(prior, groupIds, container.solves.observeSessions(groupIds).first())
                } else {
                    History(prior, listOf(session.id), prior)
                }
                val roundId = if (mode == SolveMode.COMP) container.rounds.openOrStart(session.id, session.event).id else null
                val solve = Solve(
                    timeMs = timeMs, penalty = penalty, solvedAt = clock(), scramble = scrambleText,
                    event = session.event, mode = mode, roundId = roundId, retryOf = retryOf, splits = splits,
                    trainingCase = trainingCase,
                )
                container.solves.add(session.id, solve)
                var completed = false
                if (roundId != null && container.rounds.solveIds(roundId).size >= COMP_ROUND_SIZE) {
                    container.rounds.complete(roundId)
                    completed = true
                }
                Triple(history, solve, completed)
            }
            // The user may have switched session or mode meanwhile; the solve is saved but isn't theirs to edit here.
            if (this@TimerController.session?.id != session.id || this@TimerController.mode != mode) return@launch
            lastSolve = solve
            photos = frames?.let { SolvePhotos(solve.id, it) }
            // Off the UI thread like the stats, in case the before-summary has to be computed.
            val pbs = withContext(Dispatchers.Default) {
                val roundId = if (completed) solve.roundId else null
                val own = findPbs(listOf(session.id), history.session, solve, filter, decimals, roundId)
                val category = if (history.categoryIds.size > 1) {
                    findPbs(history.categoryIds, history.category, solve, filter, decimals, roundId)
                } else {
                    own // the session is the whole category
                }
                combinePbs(own, category)
            }
            if (pbs.isNotEmpty() && pbEpoch == epoch) pbEvent = PbEvent(++pbCounter, pbs, categoryLabel(session))
        }
        loadNextScramble()
    }

    /** Solves before a save: the session's, and its category's ([categoryIds], merged by date). */
    private data class History(val session: List<Solve>, val categoryIds: List<String>, val category: List<Solve>)

    private fun categoryLabel(s: SessionInfo): String =
        if (s.category == Categories.FULL) eventName(s.event) else "${eventName(s.event)} · ${Categories.name(s.category)}"

    /**
     * The PBs [solve] set against [prior], the earlier solves of [sessionIds] in date order.
     * Practice checks singles and rolling averages of the mode's stats. Comp checks singles and
     * round ao5s, since its consecutive solves span rounds and a rolling average across them
     * isn't a round result. [completedRoundId] is set when [solve] finished its round.
     */
    private suspend fun findPbs(
        sessionIds: List<String>, prior: List<Solve>, solve: Solve, filter: SolveFilter, decimals: Int, completedRoundId: String?,
    ): List<NewPb> {
        val pbs = mutableListOf<NewPb>()
        if (filter.matches(solve)) {
            val counted = filter.apply(prior)
            // Reuse a screen's summary when it covers exactly these solves; otherwise compute it.
            val before = cachedStats().firstOrNull { it.decimals == decimals && it.solves == counted }?.summary
                ?: summarize(counted, decimals)
            val labels = if (solve.mode == SolveMode.COMP) setOf("single") else null
            pbs += newPbs(before, solve.countedMs(decimals), labels)
        }
        if (completedRoundId != null) {
            val byRound = (prior + solve).groupBy { it.roundId }
            val results = container.rounds.observeSessions(sessionIds).first()
                .map { r -> r.id to CompRoundWithSolves(r, byRound[r.id].orEmpty()).resultMs(decimals) }
            val finished = results.firstOrNull { it.first == completedRoundId }?.second
            val earlier = results.filter { it.first != completedRoundId }.mapNotNull { it.second }
            if (beatsRounds(finished, earlier)) pbs += NewPb("round ao5", finished!!)
        }
        return pbs
    }

    fun setPenalty(penalty: Penalty) {
        val solve = lastSolve ?: return
        if (!isIdle()) return
        invalidatePb() // the celebrated time may no longer be a PB
        scope.launch {
            container.solves.setPenalty(solve.id, penalty)
            lastSolve = solve.copy(penalty = penalty)
        }
    }

    fun setComment(comment: String) {
        val solve = lastSolve ?: return
        scope.launch {
            container.solves.setComment(solve.id, comment)
            lastSolve = solve.copy(comment = comment)
        }
    }

    /** Replaces the last solve's splits (the correction editor). Splits don't affect PBs. */
    fun setSplits(splits: List<Split>) {
        val solve = lastSolve ?: return
        scope.launch {
            container.solves.setSplits(mapOf(solve.id to splits))
            if (lastSolve?.id == solve.id) lastSolve = lastSolve?.copy(splits = splits)
        }
    }

    /**
     * Deletes the last solve. A comp solve frees its slot in the round (the
     * repository refuses one whose round was abandoned, see ModeRules.canDelete).
     */
    fun deleteLast() {
        val solve = lastSolve ?: return
        if (!isIdle()) return
        invalidatePb()
        scope.launch {
            try {
                container.solves.delete(solve.id)
            } catch (_: IllegalStateException) {
                return@launch
            }
            deleted = solve
            lastSolve = null
        }
    }

    fun undoDelete() {
        val solve = deleted ?: return
        scope.launch {
            container.solves.restore(solve.id)
            lastSolve = solve
            deleted = null
        }
    }

    /** Next attempt uses the last solve's scramble again (practice only). */
    fun retryLast() {
        val solve = lastSolve ?: return
        retryScramble(solve)
    }

    /** Next attempt uses [solve]'s scramble (practice only), e.g. from the solves list. */
    fun retryScramble(solve: Solve) {
        val event = solve.event ?: session?.event ?: return
        if (!isIdle() || !ModeRules.canRetry(mode) || solve.mode != SolveMode.PRACTICE || solve.scramble.isBlank()) return
        if (retrying == null) stashed = scramble
        retrying = solve
        scrambleJob?.cancel()
        scramble = null // until the old scramble is loaded, so a quick start can't use the wrong one
        scrambleJob = scope.launch { scramble = scrambles.withImage(event, solve.scramble).copy(trainingCase = solve.trainingCase) }
    }

    /** Gives up the retry and goes back to a fresh scramble. */
    fun cancelRetry() {
        if (retrying == null) return
        retrying = null
        loadNextScramble()
    }

    /** Keeps the last-solve display in sync with an edit made elsewhere (e.g. the solves table). */
    fun solveEdited(updated: Solve) {
        if (lastSolve?.id != updated.id) return
        if (lastSolve?.penalty != updated.penalty) invalidatePb()
        lastSolve = updated
    }

    fun solveDeleted(id: String) {
        if (lastSolve?.id != id) return
        invalidatePb()
        lastSolve = null
    }

    private fun isIdle() = state is TimerState.Idle || state is TimerState.Stopped

    /** Throws away the scramble on screen (and any retry) for a fresh one, e.g. after trainer options change. */
    fun newScramble() {
        if (!isIdle()) return
        retrying = null
        stashed = null
        loadNextScramble()
    }

    private val trainingScrambler = TrainingScrambler()

    /** The training category whose scrambles [s] gets from the trainer, or null for TNoodle. */
    private fun trainingCategory(s: SessionInfo?): String? =
        s?.category?.takeIf { s.event == "333" && it in TRAINING_SCRAMBLES }

    private fun loadNextScramble() {
        val event = session?.event ?: return
        scrambleJob?.cancel()
        stashed?.let {
            stashed = null
            scramble = it
            return
        }
        val custom = customScrambles?.takeIf { it.first == session?.id }?.second
            ?: trainingCategory(session)?.let { category ->
                val color = settings.trainer.crossColor
                { checkNotNull(trainingScrambler.forCategory(category, color)) }
            }
        if (custom != null) {
            scramble = null
            scrambleJob = scope.launch {
                val t = withContext(Dispatchers.Default) { custom() }
                scramble = scrambles.withImage(event, t.scramble).copy(trainingCase = t.caseKey)
            }
            return
        }
        if (!scrambles.supports(event)) {
            scramble = null
            return
        }
        scramble = null
        scrambleJob = scope.launch { scramble = scrambles.next(event) }
    }
}

/** 3x3 training categories whose sessions get training scrambles instead of TNoodle's (plan §5.15). */
private val TRAINING_SCRAMBLES = setOf("f2l", "oll", "ll", "pll", "ls")

/** Camera frames kept during one solve, and when the timer started (`System.nanoTime`). */
class FramesOfSolve(val log: FrameLog, val startedAt: Long)

/** The last solve's photos (split verification): the frame at any moment of solve [solveId]. */
class SolvePhotos(val solveId: String, private val frames: FramesOfSolve) {
    /** The JPEG taken closest to [offsetMs] after the start, or null if nothing was recorded. */
    fun at(offsetMs: Long): ByteArray? = frames.log.nearest(frames.startedAt + offsetMs * 1_000_000L)?.jpeg
}
