package io.github.pdesous4.cubestats.desktop

import io.github.pdesous4.cubestats.core.model.AppSettings
import io.github.pdesous4.cubestats.core.model.SolveMode
import io.github.pdesous4.cubestats.core.repo.SessionInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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

/** App-wide UI state: settings, sessions, and the current session and mode. */
class AppState(private val container: AppContainer, private val scope: CoroutineScope) {
    val settings: StateFlow<AppSettings> =
        container.settings.observe().stateIn(scope, SharingStarted.Eagerly, AppSettings())

    val sessions: StateFlow<List<SessionInfo>> =
        container.sessions.observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The selected session, falling back to the first one if the saved id is gone. */
    val currentSession: StateFlow<SessionInfo?> =
        combine(sessions, settings) { list, s -> list.firstOrNull { it.id == s.currentSessionId } ?: list.firstOrNull() }
            .stateIn(scope, SharingStarted.Eagerly, null)

    init {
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

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        scope.launch { container.settings.update(transform) }
    }
}
