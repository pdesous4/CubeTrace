package io.github.pdesous4.cubetrace.core.audio

import io.github.pdesous4.cubetrace.core.model.SplitInput
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/** A detected sound at absolute sample index [sample]; [strength] is how many times louder than its detector's floor, to rank onsets when there are too many. */
data class Onset(val sample: Long, val strength: Double)

/**
 * Finds the start of a sound (a clap/click or a whistle) in mono audio, -1..1 floats (plan §5.9).
 *
 * Streaming, so the same detector serves post-solve analysis (feed the whole recording, then
 * [finish]) and live use later (feed chunks as they arrive). Sample indexes count from the first
 * sample ever fed. Onsets come out in time order, a little after they happen (a few tens of ms of
 * look-ahead).
 */
interface OnsetDetector {
    val sampleRate: Int

    /** Feeds the next samples; returns the onsets confirmed by them. */
    fun feed(samples: FloatArray, from: Int = 0, to: Int = samples.size): List<Onset>

    /** End of input: returns any onset still waiting for look-ahead. */
    fun finish(): List<Onset>

    companion object {
        /** The detector for [input]: clicks and whistles together for [SplitInput.SOUND], null for the stop key. Null levels = defaults. */
        fun of(input: SplitInput, sampleRate: Int, clickLevel: Double? = null, whistleLevel: Double? = null): OnsetDetector? = when (input) {
            SplitInput.KEY -> null
            SplitInput.SOUND -> SoundDetector(
                ClickDetector(sampleRate, clickLevel ?: ClickDetector.DEFAULT_MIN_LEVEL),
                WhistleDetector(sampleRate, whistleLevel ?: WhistleDetector.DEFAULT_MIN_LEVEL),
            )
        }

        fun detectAll(detector: OnsetDetector, samples: FloatArray): List<Onset> = detector.feed(samples) + detector.finish()
    }
}

/** The last [capacity] samples, addressed by absolute index. */
internal class SampleRing(capacity: Int) {
    private val buf = FloatArray(capacity)
    var total = 0L
        private set
    val oldest: Long get() = maxOf(0L, total - buf.size)

    fun add(x: Float) {
        buf[(total % buf.size).toInt()] = x
        total++
    }

    operator fun get(i: Long): Float {
        require(i in oldest until total) { "sample $i is out of the window" }
        return buf[(i % buf.size).toInt()]
    }
}

/**
 * Claps, finger snaps and tongue clicks: a sharp jump in loudness. Loudness is the RMS of 5 ms
 * blocks; an onset is a block at least [minLevel] loud and [RATIO] times the background (median of
 * the previous 200 ms), at least [REFRACTORY_MS] after the last onset. Cube turning makes transients
 * too, but much quieter ones: calibration raises [minLevel] above the user's turning noise. The
 * onset is then placed at the sample where the waveform first reaches 30% of the burst's peak.
 */
class ClickDetector(override val sampleRate: Int = 16_000, val minLevel: Double = DEFAULT_MIN_LEVEL) : OnsetDetector {
    private val block = sampleRate / 200
    private val ring = SampleRing(sampleRate)
    private val history = ArrayDeque<Double>() // RMS of the previous background blocks
    private var sum = 0.0
    private var inBlock = 0
    private var blockIndex = 0L
    private var lastOnsetBlock = Long.MIN_VALUE / 2
    /** A candidate waiting for look-ahead: its block, the background then, and the peak RMS so far. */
    private var pending: Triple<Long, Double, Double>? = null
    private var pendingLeft = 0

    override fun feed(samples: FloatArray, from: Int, to: Int): List<Onset> {
        val out = mutableListOf<Onset>()
        for (i in from until to) {
            val x = samples[i]
            ring.add(x)
            sum += x.toDouble() * x
            if (++inBlock == block) {
                endBlock(sqrt(sum / block))?.let(out::add)
                sum = 0.0; inBlock = 0
            }
        }
        return out
    }

    override fun finish(): List<Onset> = listOfNotNull(pending?.let { resolve(it) }).also { pending = null }

    private fun endBlock(rms: Double): Onset? {
        val b = blockIndex++
        var result: Onset? = null
        val p = pending
        if (p != null) {
            pending = p.copy(third = maxOf(p.third, rms))
            if (--pendingLeft == 0) {
                result = resolve(pending!!)
                pending = null
            }
        } else {
            val bg = median(history)
            if (rms >= minLevel && rms >= RATIO * maxOf(bg, BG_FLOOR) && b - lastOnsetBlock >= REFRACTORY_MS / 5) {
                pending = Triple(b, bg, rms)
                pendingLeft = LOOKAHEAD_BLOCKS
                lastOnsetBlock = b
            }
        }
        // The burst itself stays out of the background.
        if (pending == null && b - lastOnsetBlock > LOOKAHEAD_BLOCKS) {
            history.addLast(rms)
            if (history.size > BACKGROUND_BLOCKS) history.removeFirst()
        }
        return result
    }

    private fun resolve(p: Triple<Long, Double, Double>): Onset {
        val (b, _, peakRms) = p
        val start = maxOf(ring.oldest, (b - 1) * block)
        val end = minOf(ring.total, (b + 1 + LOOKAHEAD_BLOCKS) * block)
        var peak = 0f
        for (i in start until end) peak = maxOf(peak, abs(ring[i]))
        var at = b * block
        for (i in start until end) if (abs(ring[i]) >= 0.3f * peak) { at = i; break }
        return Onset(at, peakRms / maxOf(minLevel, BG_FLOOR))
    }

    companion object {
        /** Default loudness floor (RMS of a 5 ms block) before calibration. */
        const val DEFAULT_MIN_LEVEL = 0.05
        const val RATIO = 6.0
        const val REFRACTORY_MS = 250
        private const val BACKGROUND_BLOCKS = 40
        private const val LOOKAHEAD_BLOCKS = 4
        private const val BG_FLOOR = 1e-3
    }
}

/**
 * Whistles: a steady tone between 500 and 4000 Hz. Each 32 ms frame (10 ms hop) is tonal when the
 * strongest peak holds [TONALITY] of the band's energy, which turning noise and clacks (broadband)
 * never do. A whistle is [MIN_FRAMES] tonal frames in a row at about the same pitch. Its onset is
 * then found to ~4 ms by measuring the tone's level in short blocks (Goertzel) around the first
 * tonal frame and taking the first block at half the whistle's level.
 */
class WhistleDetector(override val sampleRate: Int = 16_000, val minLevel: Double = DEFAULT_MIN_LEVEL) : OnsetDetector {
    private val n = Integer.highestOneBit(sampleRate / 31).coerceAtLeast(256) // 512 at 16 kHz
    private val hop = sampleRate / 100
    private val fft = Fft(n)
    private val window = hann(n)
    private val re = DoubleArray(n)
    private val im = DoubleArray(n)
    private val lo = (500L * n / sampleRate).toInt() + 1
    private val hi = (4000L * n / sampleRate).toInt()
    private val ring = SampleRing(sampleRate)
    private var frame = 0L

    private var runStart = -1L
    private var runFrames = 0
    private var gap = 0
    private var lastBin = 0
    private var levelSum = 0.0
    private var emitted = false

    override fun feed(samples: FloatArray, from: Int, to: Int): List<Onset> {
        val out = mutableListOf<Onset>()
        for (i in from until to) {
            ring.add(samples[i])
            while (ring.total >= frame * hop + n) {
                analyse(frame)?.let(out::add)
                frame++
            }
        }
        return out
    }

    override fun finish(): List<Onset> = emptyList()

    private fun analyse(f: Long): Onset? {
        val start = f * hop
        for (i in 0 until n) {
            re[i] = ring[start + i] * window[i]
            im[i] = 0.0
        }
        fft.transform(re, im)
        var band = 0.0
        var peakBin = lo
        var peakMag = -1.0
        for (k in lo..hi) {
            val e = re[k] * re[k] + im[k] * im[k]
            band += e
            if (e > peakMag) { peakMag = e; peakBin = k }
        }
        var peakE = 0.0
        for (k in maxOf(lo, peakBin - 2)..minOf(hi, peakBin + 2)) peakE += re[k] * re[k] + im[k] * im[k]
        // A sine of amplitude A puts about 3·n²·A²/32 into its main lobe under a Hann window.
        val level = sqrt(peakE * 32 / 3) / n
        val tonal = band > 0 && peakE / band >= TONALITY && level >= minLevel &&
            (runStart < 0 || abs(peakBin - lastBin) <= MAX_PITCH_STEP)

        if (tonal) {
            if (runStart < 0) { runStart = f; runFrames = 0; levelSum = 0.0; emitted = false }
            runFrames++
            gap = 0
            lastBin = peakBin
            levelSum += level
            if (!emitted && runFrames >= MIN_FRAMES) {
                emitted = true
                return Onset(refine(runStart, peakBin.toDouble() * sampleRate / n, f), levelSum / runFrames / maxOf(minLevel, 1e-4))
            }
        } else if (runStart >= 0 && ++gap > MAX_GAP) {
            runStart = -1
        }
        return null
    }

    /** The first ~4 ms block around [first] where the tone at [freq] reaches half its level in the run. */
    private fun refine(first: Long, freq: Double, current: Long): Long {
        val b = sampleRate / 250
        val from = maxOf(ring.oldest, first * hop - n / 2)
        val to = minOf(ring.total, current * hop + n)
        val amps = mutableListOf<Pair<Long, Double>>()
        var s = from
        while (s + b <= to) {
            amps += s to goertzel(s, b, freq)
            s += b
        }
        val steady = amps.filter { it.first >= first * hop + n }.map { it.second }.ifEmpty { amps.map { it.second } }
        val ref = steady.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] }
        return amps.firstOrNull { it.second >= 0.5 * ref }?.first ?: (first * hop + n / 2)
    }

    private fun goertzel(start: Long, len: Int, freq: Double): Double {
        val coeff = 2 * cos(2 * PI * freq / sampleRate)
        var s1 = 0.0
        var s2 = 0.0
        for (i in 0 until len) {
            val s0 = ring[start + i] + coeff * s1 - s2
            s2 = s1; s1 = s0
        }
        val power = s1 * s1 + s2 * s2 - coeff * s1 * s2
        return 2 * sqrt(maxOf(power, 0.0)) / len
    }

    companion object {
        /** Default tone amplitude floor before calibration. */
        const val DEFAULT_MIN_LEVEL = 0.01
        const val TONALITY = 0.6
        const val MIN_FRAMES = 7
        private const val MAX_GAP = 2
        private const val MAX_PITCH_STEP = 4
    }
}

private fun median(values: Collection<Double>): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sorted()
    return sorted[sorted.size / 2]
}

/**
 * Claps, clicks and whistles together ([SplitInput.SOUND]): both detectors hear the same audio and
 * their onsets are merged in time order. Strengths share a scale (times above each floor), so the
 * strongest sounds win when there are more than phases. A sound both detectors catch counts once
 * (see [AudioSplits.MIN_GAP_MS]).
 */
class SoundDetector(val clicks: ClickDetector, val whistles: WhistleDetector) : OnsetDetector {
    init {
        require(clicks.sampleRate == whistles.sampleRate) { "detectors must share a sample rate" }
    }

    override val sampleRate: Int get() = clicks.sampleRate

    override fun feed(samples: FloatArray, from: Int, to: Int): List<Onset> =
        (clicks.feed(samples, from, to) + whistles.feed(samples, from, to)).sortedBy { it.sample }

    override fun finish(): List<Onset> = (clicks.finish() + whistles.finish()).sortedBy { it.sample }
}
