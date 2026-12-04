package io.github.pdesous4.cubestats.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.KeyEvent
import io.github.pdesous4.cubestats.core.model.AppSettings
import io.github.pdesous4.cubestats.core.scramble.TNoodleScrambler
import io.github.pdesous4.cubestats.desktop.timer.ScrambleQueue
import io.github.pdesous4.cubestats.desktop.timer.TimerController
import io.github.pdesous4.cubestats.core.model.SolveMode
import io.github.pdesous4.cubestats.core.model.CompRound
import io.github.pdesous4.cubestats.core.model.ModeRules
import io.github.pdesous4.cubestats.core.model.Penalty
import io.github.pdesous4.cubestats.core.model.Solve
import io.github.pdesous4.cubestats.core.model.newId
import io.github.pdesous4.cubestats.core.repo.SessionInfo
import io.github.pdesous4.cubestats.core.sample.sampleSession
import io.github.pdesous4.cubestats.core.stats.SolveFilter
import io.github.pdesous4.cubestats.core.stats.SolveRow
import io.github.pdesous4.cubestats.core.stats.Summary
import io.github.pdesous4.cubestats.core.stats.solveRows
import io.github.pdesous4.cubestats.core.stats.summarize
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

enum class Screen(val label: String, val glyph: String) {
    TIMER("Timer", "◷"),
    SOLVES("Solves", "≡"),
    STATS("Stats", "Σ"),
    CHARTS("Charts", "∿"),
    SETTINGS("Settings", "⚙"),
}

/** WCA event codes offered when creating a session. */
val EVENTS = listOf(
    "333" to "3x3", "222" to "2x2", "444" to "4x4", "555" to "5x5", "666" to "6x6", "777" to "7x7",
    "333oh" to "3x3 One-Handed", "333bf" to "3x3 Blindfolded", "pyram" to "Pyraminx",
    "skewb" to "Skewb", "minx" to "Megaminx", "sq1" to "Square-1", "clock" to "Clock",
)

fun eventName(code: String): String = EVENTS.firstOrNull { it.first == code }?.second ?: code

/** "OH practice · 3x3 One-Handed", or just "3x3" when the name is the event name. */
fun sessionLabel(s: io.github.pdesous4.cubestats.core.repo.SessionInfo): String =
    if (s.name == eventName(s.event)) s.name else "${s.name} · ${eventName(s.event)}"

/** Stats for the current session and mode, computed off the UI thread. */
data class SessionStats(
    /** Solves that count in stats (current mode, retries per the setting), oldest first. */
    val solves: List<Solve>,
    val summary: Summary,
    /** Every solve of the current mode for the solves table, retries included. */
    val rows: List<SolveRow>,
)

/** App-wide UI state: settings, sessions, the current session and mode, and the timer. */
class AppState(val container: AppContainer, private val scope: CoroutineScope) {
    var screen by mutableStateOf(Screen.TIMER)

    val timer = TimerController(container, ScrambleQueue(TNoodleScrambler(), scope), scope)

    /** Window-level key handler: timer keys work only on the timer screen. */
    fun onKey(event: KeyEvent): Boolean = screen == Screen.TIMER && timer.onKey(event)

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

    val stats: StateFlow<SessionStats?> =
        combine(allSolves, statsFilter) { all, filter ->
            val solves = filter.apply(all)
            SessionStats(solves, summarize(solves), solveRows(all, filter))
        }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        // The timer follows the current session, mode and settings on every screen.
        scope.launch {
            combine(currentSession, settings) { s, st -> s to st }.collect { (s, st) -> timer.bind(s, st.currentMode, st) }
        }
        // First launch: start with a 3x3 session.
        scope.launch {
            if (container.sessions.observeAll().first().isEmpty()) {
                val s = container.sessions.create("3x3", "333")
                container.settings.update { it.copy(currentSessionId = s.id) }
            }
        }
    }

    fun selectSession(id: String) = updateSettings { it.copy(currentSessionId = id) }

    fun setMode(mode: SolveMode) = updateSettings { it.copy(currentMode = mode) }

    fun createSession(name: String, event: String) {
        scope.launch {
            val s = container.sessions.create(name.trim().ifEmpty { eventName(event) }, event)
            container.settings.update { it.copy(currentSessionId = s.id) }
        }
    }

    fun renameSession(id: String, name: String) {
        if (name.isBlank()) return
        scope.launch { container.sessions.rename(id, name.trim()) }
    }

    /** Moves a session up (-1) or down (+1) in the list. */
    fun moveSession(id: String, delta: Int) {
        val ids = sessions.value.map { it.id }.toMutableList()
        val from = ids.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in ids.indices) return
        ids.add(to, ids.removeAt(from))
        scope.launch { container.sessions.reorder(ids) }
    }

    /** Soft-deletes a session (its solves stay in the database). The last session can't be deleted. */
    fun deleteSession(id: String) {
        if (sessions.value.size <= 1) return
        scope.launch { container.sessions.delete(id) }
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

    /** Soft-deletes a practice solve. Returns false for comp solves, which can't be deleted. */
    fun deleteSolve(solve: Solve): Boolean {
        if (!ModeRules.canDelete(solve)) return false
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
            val s = container.sessions.create(sample.name, "333")
            container.solves.addAll(s.id, sample.solves.map { it.copy(id = newId()) })
            container.settings.update { it.copy(currentSessionId = s.id, currentMode = SolveMode.PRACTICE) }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        scope.launch { container.settings.update(transform) }
    }
}
