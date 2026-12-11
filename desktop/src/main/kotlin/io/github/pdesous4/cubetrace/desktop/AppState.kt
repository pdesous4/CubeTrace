package io.github.pdesous4.cubetrace.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import io.github.pdesous4.cubetrace.core.model.AppSettings
import io.github.pdesous4.cubetrace.core.detect.Calibration

import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.SplitInput
import io.github.pdesous4.cubetrace.desktop.audio.MicRecorder
import io.github.pdesous4.cubetrace.desktop.vision.CameraRecorder
import io.github.pdesous4.cubetrace.desktop.audio.AudioCalibration
import io.github.pdesous4.cubetrace.core.model.StatsScope
import io.github.pdesous4.cubetrace.core.scramble.TNoodleScrambler
import io.github.pdesous4.cubetrace.desktop.data.ImportExport
import io.github.pdesous4.cubetrace.desktop.timer.ScrambleQueue
import io.github.pdesous4.cubetrace.desktop.timer.TimerController
import io.github.pdesous4.cubetrace.desktop.trainer.TrainerState
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.CompRound
import io.github.pdesous4.cubetrace.core.model.ModeRules
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.newId
import io.github.pdesous4.cubetrace.core.stats.PhaseSummary
import io.github.pdesous4.cubetrace.core.stats.phaseSummary
import io.github.pdesous4.cubetrace.core.model.sessionGroupKey
import io.github.pdesous4.cubetrace.core.repo.DeletedSession
import io.github.pdesous4.cubetrace.core.repo.SessionInfo
import io.github.pdesous4.cubetrace.core.sample.sampleSession
import io.github.pdesous4.cubetrace.core.stats.Journal
import io.github.pdesous4.cubetrace.core.stats.SolveFilter
import io.github.pdesous4.cubetrace.core.stats.buildJournal
import io.github.pdesous4.cubetrace.core.stats.TimePatterns
import io.github.pdesous4.cubetrace.core.stats.timePatterns
import java.time.LocalDate
import java.time.ZoneId
import io.github.pdesous4.cubetrace.core.stats.SolveRow
import io.github.pdesous4.cubetrace.core.stats.Summary
import io.github.pdesous4.cubetrace.core.stats.solveRows
import io.github.pdesous4.cubetrace.core.stats.summarize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One calibration step: [needed] more solves of [category], recorded into [sessionId]. */
data class CalibrationStep(val category: String, val sessionId: String, val needed: Int, val startCount: Int)

/** A calibration in progress (plan §5.14): its steps and the current one. */
data class CalibrationRun(val steps: List<CalibrationStep>, val index: Int = 0) {
    val step: CalibrationStep get() = steps[index]

    /** Solves done in the current step, from the per-session solve counts. */
    fun progress(counts: Map<String, Int>): Int = ((counts[step.sessionId] ?: 0) - step.startCount).coerceAtLeast(0)
}

/** Top-level screens. Every one but [SETTINGS] is a tab in the top bar; settings open from the gear. */
enum class Screen(val label: String) {
    TIMER("Timer"),
    TRAIN("Train"),
    SOLVES("Solves"),
    STATS("Stats"),
    CHARTS("Charts"),
    JOURNAL("Journal"),
    DATA("Import / export"),
    SETTINGS("Settings");

    /** Screens that show the stats scope: the selected session, or its "All" group. */
    val showsStatsScope: Boolean get() = this in setOf(SOLVES, STATS, CHARTS, JOURNAL)
}

/** WCA event codes offered when creating a session. */
val EVENTS = listOf(
    "333" to "3x3", "222" to "2x2", "444" to "4x4", "555" to "5x5", "666" to "6x6", "777" to "7x7",
    "333oh" to "3x3 One-Handed", "333bf" to "3x3 Blindfolded", "pyram" to "Pyraminx",
    "skewb" to "Skewb", "minx" to "Megaminx", "sq1" to "Square-1", "clock" to "Clock",
)

fun eventName(code: String): String = EVENTS.firstOrNull { it.first == code }?.second ?: code

/**
 * "OH practice · 3x3 One-Handed", or just "3x3" when the name is the event name.
 * Training sessions add their category unless the name already says it: "Drills · 3x3 · PLL".
 */
fun sessionLabel(s: SessionInfo): String {
    val parts = mutableListOf(s.name)
    if (s.name != eventName(s.event)) parts += eventName(s.event)
    val category = Categories.name(s.category)
    if (s.category != Categories.FULL && !s.name.contains(category, ignoreCase = true)) parts += category
    return parts.joinToString(" · ")
}

/** Sessions pooled with [s] in combined stats: the same event and category. */
fun sessionGroup(s: SessionInfo, all: List<SessionInfo>): List<SessionInfo> =
    all.filter { it.event == s.event && it.category == s.category }

/** "All 3x3" for full solves, "All F2L · 3x3" for a training category. */
fun allLabel(s: SessionInfo): String =
    if (s.category == Categories.FULL) "All ${eventName(s.event)}" else "All ${Categories.name(s.category)} · ${eventName(s.event)}"

/** What the stats screens cover. */
data class StatsView(
    val current: SessionInfo,
    /** The current session alone, or its whole group when [combined]. */
    val sessions: List<SessionInfo>,
    val combined: Boolean,
    /** Sessions in the current session's group; the "All" option only appears when there are 2 or more. */
    val groupSize: Int,
) {
    val allLabel: String get() = allLabel(current)

    /** Shown under screen titles, e.g. "All 3x3 · 4 sessions". Null for a single session. */
    val subtitle: String? get() = if (combined) "$allLabel · ${sessions.size} sessions" else null
}

/** Stats for the current session and mode, computed off the UI thread. */
data class SessionStats(
    /** Solves that count in stats (current mode, retries per the setting), oldest first. */
    val solves: List<Solve>,
    val summary: Summary,
    /** Every solve of the current mode for the solves table, retries included. */
    val rows: List<SolveRow>,
    /** The precision [summary] was computed at. */
    val decimals: Int,
)

/** App-wide UI state: settings, sessions, the current session and mode, and the timer. */
class AppState(val container: AppContainer, private val scope: CoroutineScope) {
    var screen by mutableStateOf(Screen.TIMER)

    /** The microphone, shared by audio splits and their calibration. Opened only when used. */
    val mic = MicRecorder()

    /** The camera for split photos. Opened only while "Verify splits" is on. */
    val camera = CameraRecorder()

    // The stats flows are declared below; the lambda only reads them after construction.
    val timer = TimerController(
        container, ScrambleQueue(TNoodleScrambler(), scope), scope,
        cachedStats = { listOfNotNull(sessionStats.value, stats.value) },
        mic = mic,
        camera = camera,
    )

    /** Import, export and backups. */
    val data = ImportExport(container)

    /** The import preview, kept while the user leaves the Data screen (e.g. to calibrate). */
    val importDraft = ImportDraft()

    /** The auto-detect calibration in progress, if any. */
    var calibration by mutableStateOf<CalibrationRun?>(null)
        private set

    /** Set when a calibration finishes, until the user dismisses the note. */
    var calibrationFinished by mutableStateOf(false)

    /** Window-level key handler: timer keys work on the timer screen, and on the Train screen while practising. */
    fun onKey(event: KeyEvent): Boolean {
        // The audio latency test takes space presses (key repeats while held don't count).
        if (audioCalibration.wantsKeys && event.key == Key.Spacebar) {
            if (event.type == KeyEventType.KeyDown && !calibrationSpaceHeld) audioCalibration.keyPressed(System.nanoTime())
            calibrationSpaceHeld = event.type == KeyEventType.KeyDown
            return true
        }
        return (screen == Screen.TIMER || (screen == Screen.TRAIN && trainer.practising != null)) && timer.onKey(event)
    }

    private var calibrationSpaceHeld = false

    /** Audio split calibration (Settings). Declared lazily: it reads [settings], set up further down. */
    val audioCalibration: AudioCalibration by lazy { AudioCalibration(mic, scope, { settings.value }, ::updateSettings) }

    fun abandonRound(roundId: String) {
        scope.launch { container.rounds.abandon(roundId) }
    }

    val settings: StateFlow<AppSettings> =
        container.settings.observe().stateIn(scope, SharingStarted.Eagerly, AppSettings())

    val sessions: StateFlow<List<SessionInfo>> =
        container.sessions.observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The selected session, falling back to the first one if the saved id is gone. */
    val currentSession: StateFlow<SessionInfo?> =
        combine(sessions, settings) { list, s -> list.firstOrNull { it.id == s.currentSessionId } ?: list.firstOrNull() }
            .stateIn(scope, SharingStarted.Eagerly, null)

    private val sessionId: Flow<String?> = currentSession.map { it?.id }.distinctUntilChanged()

    /** All solves of the current session (both modes), oldest first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val allSolves: StateFlow<List<Solve>> =
        sessionId.flatMapLatest { id -> id?.let(container.solves::observeSession) ?: flowOf(emptyList()) }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val rounds: StateFlow<List<CompRound>> =
        sessionId.flatMapLatest { id -> id?.let(container.rounds::observeSession) ?: flowOf(emptyList()) }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val statsFilter: StateFlow<SolveFilter> =
        settings.map { SolveFilter(mode = it.currentMode, includeRetries = it.includeRetries) }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, SolveFilter())

    private fun statsOf(solves: Flow<List<Solve>>): Flow<SessionStats> =
        combine(solves, statsFilter, settings.map { it.decimals }.distinctUntilChanged()) { all, filter, decimals ->
            val counted = filter.apply(all)
            SessionStats(counted, summarize(counted, decimals), solveRows(all, filter, decimals), decimals)
        }.flowOn(Dispatchers.Default)

    /** Stats of the current session alone. The timer always shows these. */
    val sessionStats: StateFlow<SessionStats?> = statsOf(allSolves).stateIn(scope, SharingStarted.Eagerly, null)

    /** The current session, or (in the "All" scope) every session with its event and category. */
    val statsView: StateFlow<StatsView?> =
        combine(currentSession, sessions, settings.map { it.statsScope }.distinctUntilChanged()) { current, list, scopeSetting ->
            current ?: return@combine null
            val group = sessionGroup(current, list)
            val combined = scopeSetting == StatsScope.ALL && group.size > 1
            StatsView(current, if (combined) group else listOf(current), combined, group.size)
        }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Session ids when combining, else null (the current session's flows are reused). */
    private val combinedIds: Flow<List<String>?> =
        statsView.map { v -> v?.takeIf { it.combined }?.sessions?.map { it.id } }.distinctUntilChanged()

    /** Solves (both modes) the stats screens cover, oldest first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val scopeSolves: StateFlow<List<Solve>> =
        combinedIds.flatMapLatest { ids -> ids?.let(container.solves::observeSessions) ?: allSolves }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val scopeRounds: StateFlow<List<CompRound>> =
        combinedIds.flatMapLatest { ids -> ids?.let(container.rounds::observeSessions) ?: rounds }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Stats for the Stats, Charts and Solves screens: the current session or the combined group. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val stats: StateFlow<SessionStats?> =
        combinedIds.map { it != null }.distinctUntilChanged()
            .flatMapLatest { combined -> if (combined) statsOf(scopeSolves) else sessionStats }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * Per-phase stats of the stats scope, split into the current session's phases (in the "All"
     * scope, sessions with other phase counts drop out). Null when the session has no phases.
     */
    val phaseStats: StateFlow<PhaseSummary?> =
        combine(stats, currentSession.map { it?.phases.orEmpty() }.distinctUntilChanged()) { st, phases ->
            st?.let { phaseSummary(it.solves, phases) }
        }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    /** Solve count per session id, for the session sidebar. */
    val sessionCounts: StateFlow<Map<String, Int>> =
        container.solves.observeCounts().stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** The stats scope's solves grouped by day, for the Journal screen. */
    val journal: StateFlow<Journal?> =
        stats.map { st ->
            st ?: return@map null
            val zone = ZoneId.systemDefault()
            buildJournal(st.solves, st.summary, zone, LocalDate.now(zone))
        }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    /** The stats scope's solves by hour of day and weekday, for the Patterns charts. */
    val patterns: StateFlow<TimePatterns?> =
        stats.map { st -> st?.let { timePatterns(it.solves, it.summary.values, ZoneId.systemDefault()) } }
            .flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    /** The Train screen: case status, per-case stats and practice (plan §5.15). */
    val trainer = TrainerState(container, scope, timer, settings, sessions, currentSession)

    init {
        // The timer follows the current session, mode and settings on every screen.
        scope.launch {
            combine(currentSession, settings) { s, st -> s to st }.collect { (s, st) -> timer.bind(s, st.currentMode, st) }
        }
        // Calibration moves on once a step has its solves.
        scope.launch {
            sessionCounts.collect { counts ->
                val run = calibration ?: return@collect
                if (run.progress(counts) < run.step.needed) return@collect
                // DNFs don't count toward the target: ask for one more solve per DNF.
                val have = Calibration.counts(data.references())[run.step.category] ?: 0
                val short = Calibration.remaining(run.step.category, have)
                if (calibration !== run) return@collect // changed meanwhile
                if (short > 0) {
                    val steps = run.steps.toMutableList().also { it[run.index] = run.step.copy(needed = run.step.needed + short) }
                    calibration = run.copy(steps = steps)
                } else {
                    nextCalibrationStep()
                }
            }
        }
        // First launch: start with a 3x3 session.
        scope.launch {
            if (container.sessions.observeAll().first().isEmpty()) {
                val s = container.sessions.create("3x3", "333")
                container.settings.update { it.copy(currentSessionId = s.id) }
            }
        }
        // Daily safety net: a JSON backup on launch if the last one is over a day old.
        scope.launch {
            if (container.settings.get().autoBackup) {
                try {
                    data.backupIfDue()
                } catch (e: java.io.IOException) {
                    System.err.println("Automatic backup failed: ${e.message}")
                }
            }
        }
    }

    // ---- auto-detect calibration ----

    /**
     * Starts calibrating [categories]: each one still short of solves becomes a step, recorded
     * into the user's 3x3 session of that category (created if missing), in practice mode.
     */
    fun startCalibration(categories: Collection<String>) {
        scope.launch {
            val have = Calibration.counts(data.references())
            val counts = container.solves.observeCounts().first()
            val all = container.sessions.observeAll().first()
            val current = currentSession.value
            val steps = Calibration.CATEGORIES.filter { it in categories }.mapNotNull { c ->
                val needed = Calibration.remaining(c, have[c] ?: 0)
                if (needed == 0) return@mapNotNull null
                val session = current?.takeIf { it.event == "333" && it.category == c }
                    ?: all.firstOrNull { it.event == "333" && it.category == c }
                    ?: container.sessions.create(if (c == Categories.FULL) "3x3" else Categories.name(c), "333", c)
                CalibrationStep(c, session.id, needed, counts[session.id] ?: 0)
            }
            if (steps.isEmpty()) return@launch
            calibrationFinished = false
            calibration = CalibrationRun(steps)
            enterCalibrationStep()
        }
    }

    /** Goes back to the current step's session (after switching away). */
    fun enterCalibrationStep() {
        val step = calibration?.step ?: return
        // OLL and LL sessions get last layer scrambles on their own (TimerController).
        timer.customScrambles = null
        updateSettings { it.copy(currentSessionId = step.sessionId, statsScope = StatsScope.SESSION, currentMode = SolveMode.PRACTICE) }
        screen = Screen.TIMER
    }

    fun nextCalibrationStep() {
        val run = calibration ?: return
        if (run.index + 1 < run.steps.size) {
            calibration = run.copy(index = run.index + 1)
            enterCalibrationStep()
        } else {
            endCalibration(finished = true)
        }
    }

    fun stopCalibration() = endCalibration(finished = false)

    private fun endCalibration(finished: Boolean) {
        calibration = null
        timer.customScrambles = null
        calibrationFinished = finished
        // Back to the import that asked for it, so its suggestions refresh.
        if (finished && importDraft.isOpen) screen = Screen.DATA
    }

    /** Selects one session: the timer records into it and the stats screens show it alone. */
    fun selectSession(id: String) = updateSettings { it.copy(currentSessionId = id, statsScope = StatsScope.SESSION) }

    /**
     * Shows the whole group of [s] (same event and category) on the stats screens. The timer keeps
     * recording into the current session when it's in the group, else into [s].
     */
    fun selectGroup(s: SessionInfo) {
        val current = currentSession.value
        val keep = current != null && current.event == s.event && current.category == s.category
        updateSettings { it.copy(currentSessionId = if (keep) current.id else s.id, statsScope = StatsScope.ALL) }
    }

    fun setMode(mode: SolveMode) = updateSettings { it.copy(currentMode = mode) }

    fun setStatsScope(value: StatsScope) = updateSettings { it.copy(statsScope = value) }

    fun createSession(
        name: String, event: String, category: String = Categories.FULL, phases: List<String> = emptyList(),
        splitInput: SplitInput = SplitInput.KEY,
    ) {
        scope.launch {
            val s = container.sessions.create(name.trim().ifEmpty { eventName(event) }, event, Categories.normalize(category), phases)
            if (splitInput != SplitInput.KEY) container.sessions.setSplitInput(s.id, splitInput)
            // Open its group in the sidebar, so the new session isn't hidden in a collapsed one.
            val key = sessionGroupKey(s.event, s.category)
            container.settings.update { it.copy(currentSessionId = s.id, collapsedGroups = it.collapsedGroups - key) }
        }
    }

    /** Collapses or expands a sidebar group (sessions with the same event and category). */
    fun toggleGroup(key: String) = updateSettings {
        it.copy(collapsedGroups = if (key in it.collapsedGroups) it.collapsedGroups - key else it.collapsedGroups + key)
    }

    fun renameSession(id: String, name: String) {
        if (name.isBlank()) return
        scope.launch { container.sessions.rename(id, name.trim()) }
    }

    fun setSessionCategory(id: String, category: String) {
        scope.launch { container.sessions.setCategory(id, Categories.normalize(category)) }
    }

    /** Saves the edit-session dialog, writing only the fields that changed. */
    fun editSession(id: String, name: String, event: String, category: String, phases: List<String>, splitInput: SplitInput) {
        val s = sessions.value.firstOrNull { it.id == id } ?: return
        val cat = Categories.normalize(category)
        val ph = Phases.normalize(phases)
        scope.launch {
            if (name.isNotBlank() && name.trim() != s.name) container.sessions.rename(id, name.trim())
            if (event != s.event) container.sessions.setEvent(id, event)
            if (cat != s.category) container.sessions.setCategory(id, cat)
            if (ph != s.phases) container.sessions.setPhases(id, ph)
            if (splitInput != s.splitInput) container.sessions.setSplitInput(id, splitInput)
        }
    }

    /**
     * Moves a session up (-1) or down (+1) among the sessions of its group (same event and category),
     * by swapping it with that neighbour. Sessions of other groups keep their places.
     */
    fun moveSessionInGroup(id: String, delta: Int) {
        val list = sessions.value
        val s = list.firstOrNull { it.id == id } ?: return
        val group = sessionGroup(s, list)
        val neighbour = group.getOrNull(group.indexOf(s) + delta) ?: return
        val ids = list.map { it.id }.toMutableList()
        val a = ids.indexOf(id)
        val b = ids.indexOf(neighbour.id)
        ids[a] = neighbour.id
        ids[b] = id
        scope.launch { container.sessions.reorder(ids) }
    }

    /** Deleted sessions, most recently deleted first, for restoring. */
    val deletedSessions: StateFlow<List<DeletedSession>> =
        container.sessions.observeDeleted().stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The session just deleted from the sidebar, offered for undo until dismissed or another delete. */
    var recentlyDeleted by mutableStateOf<SessionInfo?>(null)

    /** Soft-deletes a session (its solves stay in the database). The last session can't be deleted. */
    fun deleteSession(id: String) {
        val s = sessions.value.firstOrNull { it.id == id } ?: return
        if (sessions.value.size <= 1) return
        recentlyDeleted = s
        scope.launch { container.sessions.delete(id) }
    }

    /** Brings back a deleted session with its solves. [select] makes it the current session. */
    fun restoreSession(id: String, select: Boolean = false) {
        if (recentlyDeleted?.id == id) recentlyDeleted = null
        scope.launch {
            container.sessions.restore(id)
            if (select) container.settings.update { it.copy(currentSessionId = id, statsScope = StatsScope.SESSION) }
        }
    }

    // ---- editing solves from the solves table ----

    fun setPenalty(solve: Solve, penalty: Penalty) {
        timer.solveEdited(solve.copy(penalty = penalty))
        scope.launch { container.solves.setPenalty(solve.id, penalty) }
    }

    fun setComment(solve: Solve, comment: String) {
        timer.solveEdited(solve.copy(comment = comment))
        scope.launch { container.solves.setComment(solve.id, comment) }
    }

    /** Replaces a solve's splits (the correction editor); an empty list removes them. */
    fun setSplits(solve: Solve, splits: List<Split>) {
        timer.solveEdited(solve.copy(splits = splits))
        scope.launch { container.solves.setSplits(mapOf(solve.id to splits)) }
    }

    /** Soft-deletes a solve. Returns false for comp solves outside the current round (see [ModeRules.canDelete]). */
    fun deleteSolve(solve: Solve): Boolean {
        if (!ModeRules.canDelete(solve, scopeRounds.value)) return false
        timer.solveDeleted(solve.id)
        scope.launch { container.solves.delete(solve.id) }
        return true
    }

    fun restoreSolve(solve: Solve) {
        scope.launch { container.solves.restore(solve.id) }
    }

    /** Goes to the timer with [solve]'s scramble loaded for a retry (practice only). */
    fun retryScramble(solve: Solve) {
        screen = Screen.TIMER
        timer.retryScramble(solve)
    }

    /** Adds a deterministic 1,500-solve "Sample 3x3" session for trying out the stats, and selects it. */
    fun addSampleSession() {
        scope.launch {
            val sample = sampleSession()
            val s = container.sessions.create(sample.name, "333", phases = sample.phases)
            container.solves.addAll(s.id, sample.solves.map { it.copy(id = newId()) })
            container.settings.update { it.copy(currentSessionId = s.id, currentMode = SolveMode.PRACTICE) }
        }
    }

    /** True while the camera is being opened for "Verify splits". */
    var cameraOpening by mutableStateOf(false)
        private set

    /** Why the camera couldn't be opened, until the next try. */
    var cameraError by mutableStateOf<String?>(null)
        private set

    /** True while the align dialog is showing (it opens whenever photos are turned on). */
    var aligningCamera by mutableStateOf(false)

    /**
     * Turns "Verify splits" on: opens camera [index] (the saved one by default) off the UI thread,
     * then shows the align dialog. Off closes the camera.
     */
    fun setVerifySplits(on: Boolean, index: Int = settings.value.cameraIndex) {
        if (!on) {
            timer.verify(false)
            aligningCamera = false
            return
        }
        cameraOpening = true
        cameraError = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) { camera.open(index) }
            cameraOpening = false
            if (ok) {
                if (index != settings.value.cameraIndex) updateSettings { it.copy(cameraIndex = index) }
                timer.verify(true)
                aligningCamera = true
            } else {
                cameraError = "Couldn't open camera ${index + 1}. Check that it's plugged in, not used by another app, and allowed in " +
                    "Windows (Settings → Privacy & security → Camera → Let desktop apps access your camera)."
                if (timer.verifySplits) timer.verify(false)
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        scope.launch { container.settings.update(transform) }
    }
}
