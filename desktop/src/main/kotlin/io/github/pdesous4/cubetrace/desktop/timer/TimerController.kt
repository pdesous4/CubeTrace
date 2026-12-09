package io.github.pdesous4.cubetrace.desktop.timer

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
import io.github.pdesous4.cubetrace.core.model.ModeRules
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.repo.SessionInfo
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
 * Connects the pure [TimerStateMachine] to keys, the clock, scrambles and storage.
 * All methods run on the UI thread; storage calls hop to IO inside the repositories.
 */
class TimerController(
    private val container: AppContainer,
    private val scrambles: ScrambleQueue,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val machine = TimerStateMachine()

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

    /**
     * Scrambles from somewhere other than TNoodle for one session id, e.g. calibration's last
     * layer scrambles. Null = TNoodle everywhere.
     */
    var customScrambles: Pair<String, () -> String>? = null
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
        val contextChanged = session?.id != this.session?.id || session?.event != this.session?.event || mode != this.mode
        this.session = session
        this.mode = mode
        this.settings = settings
        if (contextChanged) {
            cancel()
            spaceHeld = false
            lastSolve = null
            deleted = null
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
    )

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
            is TimerEffect.Started, is TimerEffect.InspectionStarted -> elapsedMs = 0
            is TimerEffect.Finished -> {
                elapsedMs = effect.result.timeMs
                save(effect.result.timeMs, effect.result.penalty)
            }
            TimerEffect.Armed, TimerEffect.Cancelled -> {}
        }
    }

    // ---- solves ----

    private fun save(timeMs: Long, penalty: Penalty) {
        val session = session ?: return
        val mode = mode
        val scrambleText = scramble?.text.orEmpty()
        val retryOf = retrying?.let { it.retryOf ?: it.id }
        retrying = null
        deleted = null
        scope.launch {
            val roundId = if (mode == SolveMode.COMP) container.rounds.openOrStart(session.id, session.event).id else null
            val solve = Solve(
                timeMs = timeMs, penalty = penalty, solvedAt = clock(), scramble = scrambleText,
                event = session.event, mode = mode, roundId = roundId, retryOf = retryOf,
            )
            container.solves.add(session.id, solve)
            if (roundId != null && container.rounds.solveIds(roundId).size >= COMP_ROUND_SIZE) {
                container.rounds.complete(roundId)
            }
            lastSolve = solve
        }
        loadNextScramble()
    }

    fun setPenalty(penalty: Penalty) {
        val solve = lastSolve ?: return
        if (!isIdle()) return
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

    /**
     * Deletes the last solve. A comp solve frees its slot in the round (the
     * repository refuses one whose round was abandoned, see ModeRules.canDelete).
     */
    fun deleteLast() {
        val solve = lastSolve ?: return
        if (!isIdle()) return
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
        scrambleJob = scope.launch { scramble = scrambles.withImage(event, solve.scramble) }
    }

    /** Gives up the retry and goes back to a fresh scramble. */
    fun cancelRetry() {
        if (retrying == null) return
        retrying = null
        loadNextScramble()
    }

    /** Keeps the last-solve display in sync with an edit made elsewhere (e.g. the solves table). */
    fun solveEdited(updated: Solve) {
        if (lastSolve?.id == updated.id) lastSolve = updated
    }

    fun solveDeleted(id: String) {
        if (lastSolve?.id == id) lastSolve = null
    }

    private fun isIdle() = state is TimerState.Idle || state is TimerState.Stopped

    private fun loadNextScramble() {
        val event = session?.event ?: return
        scrambleJob?.cancel()
        stashed?.let {
            stashed = null
            scramble = it
            return
        }
        val custom = customScrambles?.takeIf { it.first == session?.id }?.second
        if (custom != null) {
            scramble = null
            scrambleJob = scope.launch { scramble = scrambles.withImage(event, withContext(Dispatchers.Default) { custom() }) }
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
