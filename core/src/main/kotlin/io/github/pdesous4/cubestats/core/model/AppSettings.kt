package io.github.pdesous4.cubestats.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** What the stats screens cover: the current session, or every session with its event and category. */
enum class StatsScope { SESSION, ALL }

/**
 * User settings. Stored as one JSON value, so adding a field with a default
 * needs no migration, and unknown fields from newer versions are ignored.
 */
@Serializable
data class AppSettings(
    /** How long the key must be held before the timer arms (0.30–0.55 s). */
    val armDelayMs: Long = 300,
    /** Inspection in practice mode. Comp mode always uses it. */
    val practiceInspection: Boolean = false,
    /** Beep and flash at 8 s and 12 s of inspection. */
    val inspectionCues: Boolean = true,
    /** Decimal places shown: 2 (0.01 s) or 3 (0.001 s). */
    val decimals: Int = 2,
    /** Hide the running time (distraction-free), per mode. */
    val hideTimePractice: Boolean = false,
    val hideTimeComp: Boolean = false,
    /** Count retried solves in practice stats. */
    val includeRetries: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Last-used session and mode, restored on start. */
    val currentSessionId: String? = null,
    val currentMode: SolveMode = SolveMode.PRACTICE,
    /** Stats, charts and the solves table show the current session or all sessions like it. */
    val statsScope: StatsScope = StatsScope.SESSION,
    /** Write a JSON backup on launch if the last one is over a day old. */
    val autoBackup: Boolean = true,
) {
    init {
        require(armDelayMs in 300..550) { "armDelayMs must be 300..550" }
        require(decimals == 2 || decimals == 3) { "decimals must be 2 or 3" }
    }

    fun hideTime(mode: SolveMode): Boolean = if (mode == SolveMode.COMP) hideTimeComp else hideTimePractice

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /** Parses stored settings, falling back to defaults if the value is missing or invalid. */
        fun fromJson(text: String?): AppSettings =
            text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() } ?: AppSettings()
    }
}
