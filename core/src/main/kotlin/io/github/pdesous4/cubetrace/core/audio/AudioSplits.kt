package io.github.pdesous4.cubetrace.core.audio

import io.github.pdesous4.cubetrace.core.model.SplitInput
import kotlin.math.sqrt

/** An onset placed on the solve's clock: [offsetMs] after the timer started. */
data class TimedOnset(val offsetMs: Long, val strength: Double)

/** Turning detected sounds into a solve's phase splits (plan §5.9). */
object AudioSplits {
    /** Sounds this soon after the start are the hands leaving the timer, not a phase end. */
    const val START_GUARD_MS = 150L
    /** Sounds this close to the stop are the cube going down and the hands hitting the timer. */
    const val STOP_GUARD_MS = 300L
    /** Two splits closer than this are one sound (an echo or a double clap). */
    const val MIN_GAP_MS = 150L

    /**
     * The [count] split offsets for a solve of [totalMs]: onsets inside the guards, the strongest
     * first when there are too many (never two within [MIN_GAP_MS]), in time order. Fewer onsets
     * than [count] give fewer splits; the correction editor can add the rest.
     */
    fun pick(onsets: List<TimedOnset>, totalMs: Long, count: Int): List<Long> {
        if (count <= 0) return emptyList()
        val chosen = mutableListOf<TimedOnset>()
        for (o in onsets.filter { it.offsetMs >= START_GUARD_MS && it.offsetMs <= totalMs - STOP_GUARD_MS }.sortedByDescending { it.strength }) {
            if (chosen.size == count) break
            if (chosen.none { kotlin.math.abs(it.offsetMs - o.offsetMs) < MIN_GAP_MS }) chosen += o
        }
        return chosen.map { it.offsetMs }.sorted()
    }

    /**
     * Splits for a recording of a solve: runs [input]'s detector over [samples] and places each onset
     * with [offsetMsOf] (sample index in [samples] → ms after the timer started).
     */
    fun find(
        input: SplitInput, samples: FloatArray, sampleRate: Int, clickLevel: Double?, whistleLevel: Double?,
        totalMs: Long, count: Int, offsetMsOf: (Long) -> Long,
    ): List<Long> {
        val detector = OnsetDetector.of(input, sampleRate, clickLevel, whistleLevel) ?: return emptyList()
        val onsets = OnsetDetector.detectAll(detector, samples).map { TimedOnset(offsetMsOf(it.sample), it.strength) }
        return pick(onsets, totalMs, count)
    }

    /** Calibrated floors from a recording of turning noise: claps/clicks and whistles. */
    data class Levels(val click: Double, val whistle: Double)

    /**
     * Calibration from a recording of the user turning the cube (no claps or whistles): for each
     * detector the lowest floor that the turning noise doesn't trip, with headroom.
     */
    fun levelsFromNoise(noise: FloatArray, sampleRate: Int): Levels {
        val block = sampleRate / 200
        val rms = (0 until noise.size / block).map { b ->
            var s = 0.0
            for (i in b * block until (b + 1) * block) s += noise[i].toDouble() * noise[i]
            sqrt(s / block)
        }.sorted()
        val loud = if (rms.isEmpty()) 0.0 else rms[(rms.size * 0.995).toInt().coerceAtMost(rms.size - 1)]
        // Tonal frames in the noise (a squeaky cube, a fan) set the whistle floor; most noise has none.
        // The probe's floor is tiny, so strength × floor is the tone's level.
        val probeFloor = 1e-4
        val falses = OnsetDetector.detectAll(WhistleDetector(sampleRate, probeFloor), noise)
        val tonal = (falses.maxOfOrNull { it.strength } ?: 0.0) * probeFloor
        return Levels(
            click = maxOf(MIN_CLICK_LEVEL, loud * 2.0),
            whistle = maxOf(WhistleDetector.DEFAULT_MIN_LEVEL / 2, tonal * 1.5),
        )
    }

    /**
     * Latency calibration: the user pressed a key and clapped at the same moment several times.
     * Each key press ([keyNanos]) is matched with the nearest onset ([onsetNanos], timestamped
     * without latency) within 250 ms; the median gap is how late the audio is stamped. Null with
     * fewer than [MIN_LATENCY_MATCHES] matches. Clamped to 0..500 ms.
     */
    fun latencyMs(keyNanos: List<Long>, onsetNanos: List<Long>): Int? {
        val gaps = keyNanos.mapNotNull { k ->
            onsetNanos.minByOrNull { kotlin.math.abs(it - k) }?.takeIf { kotlin.math.abs(it - k) <= 250_000_000L }?.let { it - k }
        }.sorted()
        if (gaps.size < MIN_LATENCY_MATCHES) return null
        return (gaps[gaps.size / 2] / 1_000_000L).toInt().coerceIn(0, 500)
    }

    const val MIN_LATENCY_MATCHES = 3

    private const val MIN_CLICK_LEVEL = 0.02
}
