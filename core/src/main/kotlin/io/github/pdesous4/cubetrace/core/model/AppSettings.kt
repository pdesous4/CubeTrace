package io.github.pdesous4.cubetrace.core.model

import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.train.CaseStatus
import io.github.pdesous4.cubetrace.core.train.F2lSlot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Identifies a sidebar group (sessions with the same event and category), e.g. "333|f2l". */
fun sessionGroupKey(event: String, category: String): String = "$event|$category"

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
    /** The user's own sub-X target ("sub-12" = 12 000), shown on the Stats screen. Null = none. */
    val subXTargetMs: Long? = null,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Last-used session and mode, restored on start. */
    val currentSessionId: String? = null,
    val currentMode: SolveMode = SolveMode.PRACTICE,
    /** Stats, charts and the solves table show the current session or all sessions like it. */
    val statsScope: StatsScope = StatsScope.SESSION,
    /** Write a JSON backup on launch if the last one is over a day old. */
    val autoBackup: Boolean = true,
    /** Session sidebar groups the user collapsed, by [sessionGroupKey]. */
    val collapsedGroups: Set<String> = emptySet(),
    val trainer: TrainerSettings = TrainerSettings(),
    val audio: AudioSettings = AudioSettings(),
    /** The camera for split photos (0 = the first one found). Remembered; turning photos on is not. */
    val cameraIndex: Int = 0,
) {
    init {
        require(armDelayMs in 300..550) { "armDelayMs must be 300..550" }
        require(decimals == 2 || decimals == 3) { "decimals must be 2 or 3" }
    }

    fun hideTime(mode: SolveMode): Boolean = if (mode == SolveMode.COMP) hideTimeComp else hideTimePractice

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /**
         * Parses stored settings. A missing or unreadable value gives the defaults; a field with a
         * bad value (out of range, unknown option) falls back to its default alone, keeping the rest.
         */
        fun fromJson(text: String?): AppSettings {
            if (text == null) return AppSettings()
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()?.let { return it }
            val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return AppSettings()
            // Each field is tried on its own (the others default), so only the bad ones are dropped.
            val good = obj.filter { (key, value) ->
                runCatching { json.decodeFromJsonElement(serializer(), JsonObject(mapOf(key to value))) }.isSuccess
            }
            return runCatching { json.decodeFromJsonElement(serializer(), JsonObject(good)) }.getOrDefault(AppSettings())
        }
    }
}

/** Which trainer is open (plan §5.15). */
enum class TrainerKind { CROSS, F2L, OLL, PLL }

/**
 * Trainer preferences. Colours are named by their WCA home face: U white, D yellow, F green,
 * B blue, R red, L orange.
 */
@Serializable
data class TrainerSettings(
    val kind: TrainerKind = TrainerKind.OLL,
    /** The cross colour solved on the bottom in the F2L, OLL and PLL trainers. */
    val crossColor: Face = Face.U,
    /** Cross trainer: colours to pick from (more than one = colour neutral). */
    val crossColors: Set<Face> = setOf(Face.U),
    /** Cross trainer: optimal length range; 1..8 is random, min == max is exactly N. */
    val crossMin: Int = 1,
    val crossMax: Int = 8,
    /** F2L trainer: single-pair cases (true) or random-state F2L (false). */
    val f2lCases: Boolean = false,
    /** F2L trainer, single pairs: the slots the pair is put in (one at random per scramble). */
    val f2lSlots: Set<F2lSlot> = setOf(F2lSlot.FR),
    /** Cases ticked in the case browsers, by key ("oll:27"). */
    val selected: Set<String> = emptySet(),
    /** Pick slow and unseen cases more often. */
    val weighted: Boolean = true,
    /** Practise only cases (F2L: cases in a slot) with these statuses; empty = any. Set by "Train in progress". */
    val statuses: Set<CaseStatus> = emptySet(),
    /** Practise only cases (F2L: cases in a slot) with no solves yet. Set by "Train untrained". */
    val untrained: Boolean = false,
)

/**
 * Microphone splits (plan §5.9). [device] is the input's name (null = the system default).
 * [latencyMs] is how much later than the sound the audio is timestamped, measured by calibration.
 * [clickLevel] and [whistleLevel] are the detector floors from calibration (null = defaults).
 */
@Serializable
data class AudioSettings(
    val device: String? = null,
    val latencyMs: Int = 0,
    val clickLevel: Double? = null,
    val whistleLevel: Double? = null,
)
