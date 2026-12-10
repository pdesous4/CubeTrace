package io.github.pdesous4.cubetrace.core.timer

import io.github.pdesous4.cubetrace.core.model.Penalty

data class TimerConfig(
    /** How long the key must be held before releasing starts the timer. */
    val armDelayMs: Long = 300,
    /** WCA inspection before each solve. */
    val inspection: Boolean = false,
    /**
     * Presses within this long after a solve stops are ignored. Stops the bounce of a
     * slapped-down key (press, release, press again) from starting the next inspection or solve.
     */
    val stopLockoutMs: Long = 250,
    /** Inspection length before penalties apply. */
    val inspectionMs: Long = 15_000,
    /** Extra time after [inspectionMs] that costs +2. Past it the solve is a DNF. */
    val inspectionGraceMs: Long = 2_000,
    /** Elapsed inspection times at which a cue (beep or flash) fires. */
    val inspectionCuesMs: List<Long> = listOf(8_000, 12_000),
    /**
     * Phase splits per solve: with N phases this is N-1. While running, the first [splitCount]
     * presses record a split and the next one stops the timer. 0 = a press stops it.
     */
    val splitCount: Int = 0,
    /**
     * Presses within this long after a split are ignored, so a bouncing key can't record two
     * splits. Short, because a skipped phase (e.g. a PLL skip) is a quick double tap.
     */
    val splitLockoutMs: Long = 80,
) {
    init {
        require(armDelayMs >= 0) { "armDelayMs must be >= 0" }
        require(splitCount >= 0) { "splitCount must be >= 0" }
    }
}

/**
 * Time of a finished solve. [timeMs] excludes [penalty], like [io.github.pdesous4.cubetrace.core.model.Solve].
 * [splitsMs] are the phase splits recorded on the way, as offsets from the start, in order.
 */
data class TimerResult(val timeMs: Long, val penalty: Penalty, val splitsMs: List<Long> = emptyList())

sealed interface TimerState {
    /** Waiting. [last] is the previous result, if any, so the UI can keep showing it. */
    data class Idle(val last: TimerResult? = null) : TimerState

    /** Key down with inspection on; releasing starts inspection. */
    data class PreInspection(val last: TimerResult?) : TimerState

    /** Inspection countdown running since [startedAt]. */
    data class Inspecting(val startedAt: Long) : TimerState

    /** Key held but not long enough yet (show red). [inspectionStartedAt] is set when holding during inspection. */
    data class Holding(val pressedAt: Long, val inspectionStartedAt: Long?, val last: TimerResult?) : TimerState

    /** Held long enough; releasing starts the solve (show green). */
    data class Armed(val inspectionStartedAt: Long?) : TimerState

    /**
     * Solve running since [startedAt]. [inspectionPenalty] is decided when the solve starts.
     * [splitsMs] are the phase splits so far (ms offsets); [lastSplitAt] is when the latest was pressed.
     */
    data class Running(
        val startedAt: Long,
        val inspectionPenalty: Penalty,
        val splitsMs: List<Long> = emptyList(),
        val lastSplitAt: Long? = null,
    ) : TimerState

    /** Solve finished at [stoppedAt]; behaves like [Idle] for the next press, after the stop lockout. */
    data class Stopped(val result: TimerResult, val stoppedAt: Long) : TimerState
}

/** Things the UI should react to, returned by each input. */
sealed interface TimerEffect {
    data object InspectionStarted : TimerEffect
    /** Inspection reached [elapsedMs] (e.g. 8 s or 12 s): play a cue. */
    data class InspectionCue(val elapsedMs: Long) : TimerEffect
    data object Armed : TimerEffect
    data object Started : TimerEffect
    /** Phase [index] (0-based) ended [offsetMs] into the solve; the next phase starts. */
    data class Split(val index: Int, val offsetMs: Long) : TimerEffect
    data class Finished(val result: TimerResult) : TimerEffect
    data object Cancelled : TimerEffect
}

/**
 * Speedcubing timer logic, independent of UI and clocks.
 *
 * Every input carries the time it happened, in nanoseconds from a monotonic clock
 * (e.g. `System.nanoTime()` captured in the key handler). That keeps it precise and
 * lets tests drive it with made-up times. Call [tick] regularly (e.g. every frame)
 * so arming and inspection cues happen without waiting for the next key event.
 *
 * Flow: Idle -press-> Holding -(armDelay)-> Armed -release-> Running -press-> Stopped.
 * With inspection: Idle -press/release-> Inspecting -press-> Holding -> Armed -release-> Running.
 * With phase splits, Running takes [TimerConfig.splitCount] split presses before the stopping one.
 *
 * Inspection penalties follow WCA rules: starting after 15 s (up to 17 s) is +2,
 * after 17 s is DNF. Exactly 15.000 s is still OK.
 */
class TimerStateMachine(var config: TimerConfig = TimerConfig()) {
    var state: TimerState = TimerState.Idle()
        private set

    private val firedCues = mutableSetOf<Long>()

    /** Space (or any timer key) went down. */
    fun press(atNanos: Long): List<TimerEffect> {
        return when (val s = state) {
            is TimerState.Idle -> startHoldOrPreInspection(atNanos, s.last)
            is TimerState.Stopped -> {
                // Bounce protection: a key that re-presses right after the stop is not a new solve.
                if (atNanos - s.stoppedAt < config.stopLockoutMs * NANOS_PER_MS) emptyList()
                else startHoldOrPreInspection(atNanos, s.result)
            }
            is TimerState.Inspecting -> {
                state = TimerState.Holding(atNanos, s.startedAt, null)
                tick(atNanos)
            }
            is TimerState.Running -> {
                // Bounce protection after a split; a quick double tap for a skipped phase still counts.
                if (s.lastSplitAt != null && atNanos - s.lastSplitAt < config.splitLockoutMs * NANOS_PER_MS) {
                    return emptyList()
                }
                val elapsedMs = (atNanos - s.startedAt) / NANOS_PER_MS
                if (s.splitsMs.size < config.splitCount) {
                    state = s.copy(splitsMs = s.splitsMs + elapsedMs, lastSplitAt = atNanos)
                    return listOf(TimerEffect.Split(s.splitsMs.size, elapsedMs))
                }
                val result = TimerResult(elapsedMs, s.inspectionPenalty, s.splitsMs)
                state = TimerState.Stopped(result, atNanos)
                listOf(TimerEffect.Finished(result))
            }
            // Key repeat while already holding: ignore.
            is TimerState.PreInspection, is TimerState.Holding, is TimerState.Armed -> emptyList()
        }
    }

    /** The timer key came up. */
    fun release(atNanos: Long): List<TimerEffect> {
        val effects = tick(atNanos).toMutableList()
        when (val s = state) {
            is TimerState.PreInspection -> {
                firedCues.clear()
                state = TimerState.Inspecting(atNanos)
                effects += TimerEffect.InspectionStarted
            }
            is TimerState.Holding -> {
                // Released too early: go back to where we were.
                state = if (s.inspectionStartedAt != null) TimerState.Inspecting(s.inspectionStartedAt) else TimerState.Idle(s.last)
            }
            is TimerState.Armed -> {
                val penalty = s.inspectionStartedAt?.let { inspectionPenalty(atNanos - it) } ?: Penalty.OK
                state = TimerState.Running(atNanos, penalty)
                effects += TimerEffect.Started
            }
            // Release after stopping, or stray releases: nothing to do.
            is TimerState.Idle, is TimerState.Stopped, is TimerState.Inspecting, is TimerState.Running -> {}
        }
        return effects
    }

    /** Advance time-based transitions: arming after the hold delay, and inspection cues. */
    fun tick(atNanos: Long): List<TimerEffect> {
        val effects = mutableListOf<TimerEffect>()
        val inspectionStart = when (val s = state) {
            is TimerState.Inspecting -> s.startedAt
            is TimerState.Holding -> s.inspectionStartedAt
            is TimerState.Armed -> s.inspectionStartedAt
            else -> null
        }
        if (inspectionStart != null) {
            val elapsedMs = (atNanos - inspectionStart) / NANOS_PER_MS
            for (cue in config.inspectionCuesMs.sorted()) {
                if (elapsedMs >= cue && firedCues.add(cue)) effects += TimerEffect.InspectionCue(cue)
            }
        }
        val s = state
        if (s is TimerState.Holding && atNanos - s.pressedAt >= config.armDelayMs * NANOS_PER_MS) {
            state = TimerState.Armed(s.inspectionStartedAt)
            effects += TimerEffect.Armed
        }
        return effects
    }

    /** Abandon whatever is happening (e.g. Escape). A running solve is discarded. */
    fun cancel(): List<TimerEffect> {
        val last = when (val s = state) {
            is TimerState.Idle -> return emptyList()
            is TimerState.Stopped -> return emptyList()
            is TimerState.PreInspection -> s.last
            is TimerState.Holding -> s.last
            else -> null
        }
        state = TimerState.Idle(last)
        return listOf(TimerEffect.Cancelled)
    }

    /** Elapsed ms of the current inspection or solve, for display. Null when neither is running. */
    fun elapsedMs(atNanos: Long): Long? = when (val s = state) {
        is TimerState.Inspecting -> (atNanos - s.startedAt) / NANOS_PER_MS
        is TimerState.Holding -> s.inspectionStartedAt?.let { (atNanos - it) / NANOS_PER_MS }
        is TimerState.Armed -> s.inspectionStartedAt?.let { (atNanos - it) / NANOS_PER_MS }
        is TimerState.Running -> (atNanos - s.startedAt) / NANOS_PER_MS
        else -> null
    }

    private fun startHoldOrPreInspection(atNanos: Long, last: TimerResult?): List<TimerEffect> {
        if (config.inspection) {
            state = TimerState.PreInspection(last)
            return emptyList()
        }
        state = TimerState.Holding(atNanos, null, last)
        return tick(atNanos) // arms immediately when armDelayMs == 0
    }

    /** WCA penalty for starting the solve [inspectionNanos] after inspection began. */
    private fun inspectionPenalty(inspectionNanos: Long): Penalty {
        val limit = config.inspectionMs * NANOS_PER_MS
        return when {
            inspectionNanos <= limit -> Penalty.OK
            inspectionNanos <= limit + config.inspectionGraceMs * NANOS_PER_MS -> Penalty.PLUS2
            else -> Penalty.DNF
        }
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
    }
}
