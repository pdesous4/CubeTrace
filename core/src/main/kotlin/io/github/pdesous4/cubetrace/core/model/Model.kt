package io.github.pdesous4.cubetrace.core.model

import java.util.UUID

/** Penalty attached to a solve. The stored time never includes it. */
enum class Penalty { OK, PLUS2, DNF }

/** Where a solve came from. */
enum class SolveSource { TIMER, IMPORT, SMART_CUBE }

/** Practice allows retries and deleting; comp follows WCA-style rules. See [ModeRules]. */
enum class SolveMode { PRACTICE, COMP }

/** How a split was captured. */
enum class SplitSource { MANUAL, AUDIO, SMART_CUBE }

/**
 * What marks the end of each phase in a session with phases: the stop key, or a sound picked up by
 * the microphone (plan §5.9). Audio splits are found in the solve's recording after the stop.
 */
enum class SplitInput(val label: String) {
    KEY("Stop key"),
    /** A clap, click or whistle: any of them marks a phase end. */
    SOUND("Clap, click or whistle");

    val isAudio: Boolean get() = this != KEY

    companion object {
        /** Reads a stored value. CLICK and WHISTLE (separate options for a while) are now [SOUND]. */
        fun parse(name: String): SplitInput = when (name) {
            "CLICK", "WHISTLE" -> SOUND
            else -> entries.firstOrNull { it.name == name } ?: KEY
        }
    }
}

/** A phase boundary inside a solve, e.g. "cross" ended at [offsetMs] after the start. */
data class Split(
    val phase: String,
    val offsetMs: Long,
    val source: SplitSource = SplitSource.MANUAL,
    val edited: Boolean = false,
)

/**
 * One solve.
 *
 * [timeMs] is the raw time WITHOUT any penalty. Use [countedMs] for the
 * time that counts in stats ([effectiveMs] is the exact value). [solvedAt] is UTC epoch milliseconds, or null when an
 * imported file has no date.
 */
data class Solve(
    val timeMs: Long,
    val penalty: Penalty = Penalty.OK,
    val solvedAt: Long? = null,
    val scramble: String = "",
    val comment: String = "",
    val id: String = newId(),
    val event: String? = null,
    val cubeId: String? = null,
    /** Id of the solve whose scramble this one retried. Null for a normal solve. */
    val retryOf: String? = null,
    val splits: List<Split> = emptyList(),
    val source: SolveSource = SolveSource.TIMER,
    val mode: SolveMode = SolveMode.PRACTICE,
    /** The comp round this solve belongs to. Only set in comp mode. */
    val roundId: String? = null,
    /** The trainer case this solve practised, e.g. "oll:27", "pll:Ua", "cross:6" (plan §5.15). */
    val trainingCase: String? = null,
) {
    init {
        require(mode == SolveMode.COMP || roundId == null) { "Only comp solves belong to a round" }
        require(mode == SolveMode.PRACTICE || retryOf == null) { "Comp solves can't be retries" }
    }

    val isDnf: Boolean get() = penalty == Penalty.DNF
    val isRetry: Boolean get() = retryOf != null

    /** Counting time in ms: +2 applied, DNF = +Infinity. */
    val effectiveMs: Double
        get() = when (penalty) {
            Penalty.OK -> timeMs.toDouble()
            Penalty.PLUS2 -> (timeMs + PLUS_TWO_MS).toDouble()
            Penalty.DNF -> Double.POSITIVE_INFINITY
        }

    /**
     * The time that counts in stats: the single truncated to [decimals] places first
     * (WCA 9f1, as csTimer does: 12.349 counts as 12.34), then +2 applied; DNF = +Infinity.
     */
    fun countedMs(decimals: Int = 2): Double = when (penalty) {
        Penalty.OK -> truncateMs(timeMs, decimals).toDouble()
        Penalty.PLUS2 -> (truncateMs(timeMs, decimals) + PLUS_TWO_MS).toDouble()
        Penalty.DNF -> Double.POSITIVE_INFINITY
    }
}

/** A named group of solves for one event, e.g. "3x3 main". */
data class Session(
    val id: String,
    val name: String,
    /** WCA-style event or puzzle code when known, e.g. "333", "333oh", "2x2". */
    val event: String? = null,
    /** Which importer or feature produced it, e.g. "csTimer". */
    val source: String = "CubeTrace",
    val solves: List<Solve> = emptyList(),
    /** Full solves or a kind of training. See [Categories]. */
    val category: String = Categories.FULL,
    /** Comp rounds of [solves]. Only CubeTrace exports have them; other timers' files have no comp solves. */
    val rounds: List<CompRound> = emptyList(),
    /** Phases the solves are split into; empty = no splits. See [Phases]. */
    val phases: List<String> = emptyList(),
)

const val PLUS_TWO_MS = 2000L

/** [ms] truncated to [decimals] places (2 = hundredths, 3 = unchanged), as WCA records singles. */
fun truncateMs(ms: Long, decimals: Int = 2): Long = if (decimals >= 3) ms else ms / 10 * 10

fun newId(): String = UUID.randomUUID().toString()
