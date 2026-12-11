package io.github.pdesous4.cubetrace.desktop.audio

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.pdesous4.cubetrace.core.audio.AudioSplits
import io.github.pdesous4.cubetrace.core.audio.ClickDetector
import io.github.pdesous4.cubetrace.core.audio.OnsetDetector
import io.github.pdesous4.cubetrace.core.audio.WhistleDetector
import io.github.pdesous4.cubetrace.core.model.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Audio split calibration (plan §5.9), run from Settings:
 * 1. **Turning noise:** 5 s of the user turning the cube, no claps. Sets the clap and whistle
 *    floors just above it, so turning never counts as a split.
 * 2. **Latency:** for 10 s the user presses space and claps at the same moment, about 5 times.
 *    The median gap between each press and its clap is the input latency.
 */
@Stable
class AudioCalibration(
    private val mic: SplitMic,
    private val scope: CoroutineScope,
    private val settings: () -> AppSettings,
    private val update: ((AppSettings) -> AppSettings) -> Unit,
    /** Whether the microphone should stay open afterwards (the timer is in an audio session). */
    private val keepOpen: () -> Boolean = { false },
) {
    enum class Step { IDLE, NOISE, LATENCY, TEST }

    /** Live test: the input level (0..1 on a -60..0 dBFS scale), decaying smoothly. */
    var meter by mutableFloatStateOf(0f)
        private set
    /** Live test: the loudest 5 ms block so far (RMS, 0..1), to spot a muted or very quiet input. */
    var loudest by mutableFloatStateOf(0f)
        private set
    /** Live test: claps, clicks and whistles heard (each counts as one sound, as in a solve). */
    var soundsHeard by mutableIntStateOf(0)
        private set
    /** Live test: what was heard last and when (`System.nanoTime`), for a brief highlight. */
    var lastHeard by mutableStateOf<Pair<String, Long>?>(null)
        private set
    /** Live test: seconds since it started. */
    var testSeconds by mutableIntStateOf(0)
        private set

    /** The clap floor the detector uses, on the meter's scale, for a marker. */
    val clapMark: Float get() = toMeter(settings().audio.clickLevel ?: ClickDetector.DEFAULT_MIN_LEVEL)

    /**
     * Listens until [stopTest] (or 2 minutes), showing the level and each clap or whistle as the
     * detectors confirm it, with the current calibration. Uses the streaming detectors live.
     */
    fun startTest() {
        if (step != Step.IDLE) return
        job = scope.launch {
            message = null
            meter = 0f; loudest = 0f; soundsHeard = 0; lastHeard = null; testSeconds = 0
            if (!withContext(Dispatchers.IO) { mic.open(settings().audio.device) }) {
                message = "Couldn't open the microphone. Check that one is plugged in and allowed in Windows privacy settings."
                return@launch
            }
            step = Step.TEST
            val audio = settings().audio
            val clicks = ClickDetector(MicRecorder.RATE, audio.clickLevel ?: ClickDetector.DEFAULT_MIN_LEVEL)
            val whistles = WhistleDetector(MicRecorder.RATE, audio.whistleLevel ?: WhistleDetector.DEFAULT_MIN_LEVEL)
            val started = System.nanoTime()
            var at = mic.position
            val block = MicRecorder.RATE / 200
            while (step == Step.TEST && System.nanoTime() - started < TEST_LIMIT_NANOS) {
                delay(50)
                val chunk = mic.read(at) ?: break
                at = chunk.end
                val x = chunk.samples
                var level = 0.0
                for (b in 0 until x.size / block) {
                    var s = 0.0
                    for (i in b * block until (b + 1) * block) s += x[i].toDouble() * x[i]
                    level = maxOf(level, kotlin.math.sqrt(s / block))
                }
                loudest = maxOf(loudest, level.toFloat())
                meter = maxOf(toMeter(level), meter * 0.8f)
                val now = System.nanoTime()
                if (clicks.feed(x).isNotEmpty()) { soundsHeard++; lastHeard = "Clap heard" to now }
                if (whistles.feed(x).isNotEmpty()) { soundsHeard++; lastHeard = "Whistle heard" to now }
                testSeconds = ((now - started) / 1_000_000_000L).toInt()
            }
            finish()
        }
    }

    fun stopTest() {
        if (step == Step.TEST) step = Step.IDLE // the loop sees it and finishes
    }

    private fun toMeter(rms: Double): Float =
        if (rms <= 0) 0f else ((20 * kotlin.math.log10(rms) + 60) / 60).toFloat().coerceIn(0f, 1f)

    var step by mutableStateOf(Step.IDLE)
        private set
    var secondsLeft by mutableIntStateOf(0)
        private set
    var presses by mutableIntStateOf(0)
        private set
    /** The outcome of the last run, or what went wrong. */
    var message by mutableStateOf<String?>(null)
        private set

    private val keyTimes = mutableListOf<Long>()
    private var job: Job? = null

    /** True while the latency step wants the space key. */
    val wantsKeys: Boolean get() = step == Step.LATENCY

    /** A space press during the latency step, at [nanos] (`System.nanoTime`). */
    fun keyPressed(nanos: Long) {
        if (step != Step.LATENCY) return
        keyTimes += nanos
        presses = keyTimes.size
    }

    fun measureNoise() = run(Step.NOISE, NOISE_SECONDS) { clip ->
        val levels = AudioSplits.levelsFromNoise(clip.samples, clip.sampleRate)
        update { it.copy(audio = it.audio.copy(clickLevel = levels.click, whistleLevel = levels.whistle)) }
        "Turning noise measured. Turning the cube won't count as a split."
    }

    fun measureLatency() = run(Step.LATENCY, LATENCY_SECONDS) { clip ->
        val level = settings().audio.clickLevel ?: ClickDetector.DEFAULT_MIN_LEVEL
        val onsets = OnsetDetector.detectAll(ClickDetector(clip.sampleRate, level), clip.samples).map { clip.nanosOf(it.sample) }
        val latency = AudioSplits.latencyMs(keyTimes.toList(), onsets)
        when {
            latency != null -> {
                update { it.copy(audio = it.audio.copy(latencyMs = latency)) }
                "Latency $latency ms, from ${keyTimes.size} presses and ${onsets.size} claps heard."
            }
            onsets.isEmpty() -> "No claps heard. Clap louder or closer to the microphone, or measure the turning noise again."
            else -> "Only matched a few claps to presses (${keyTimes.size} presses, ${onsets.size} claps). " +
                "Press space and clap at the same moment, at least ${AudioSplits.MIN_LATENCY_MATCHES} times."
        }
    }

    fun cancel() {
        job?.cancel()
        finish()
    }

    private fun run(which: Step, seconds: Int, analyse: (AudioClip) -> String) {
        if (step != Step.IDLE) return
        job = scope.launch {
            message = null
            keyTimes.clear(); presses = 0
            if (!withContext(Dispatchers.IO) { mic.open(settings().audio.device) }) {
                message = "Couldn't open the microphone. Check that one is plugged in and allowed in Windows privacy settings."
                return@launch
            }
            step = which
            delay(WARM_UP_MS) // the first chunks set the clock
            val from = System.nanoTime()
            for (s in seconds downTo 1) {
                secondsLeft = s
                delay(1_000)
            }
            delay(TAIL_MS) // let the last chunks arrive
            val clip = mic.clip(from, System.nanoTime() - TAIL_MS * 1_000_000L, latencyMs = 0)
            message = if (clip == null) "Nothing was recorded. Try another microphone." else withContext(Dispatchers.Default) { analyse(clip) }
            finish()
        }
    }

    private fun finish() {
        step = Step.IDLE
        secondsLeft = 0
        if (!keepOpen()) mic.close()
    }

    companion object {
        const val NOISE_SECONDS = 5
        const val LATENCY_SECONDS = 10
        private const val WARM_UP_MS = 300L
        private const val TAIL_MS = 200L
        private const val TEST_LIMIT_NANOS = 120_000_000_000L
    }
}
