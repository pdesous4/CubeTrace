package io.github.pdesous4.cubetrace.desktop.audio

import io.github.pdesous4.cubetrace.core.audio.ClickDetector
import io.github.pdesous4.cubetrace.core.audio.OnsetDetector
import io.github.pdesous4.cubetrace.core.audio.WhistleDetector
import kotlin.math.sqrt
import kotlin.test.Test

/**
 * A manual microphone check, skipped unless run with -Pmic (or -Pmic="<device name>"):
 *   ./gradlew :desktop:test --tests "*MicCheckTest" -Pmic
 * Records 5 s, then prints the devices, the level every 250 ms, and the claps and whistles heard,
 * into build/test-results (system-out) and the console.
 */
class MicCheckTest {
    @Test fun `record from the microphone and report`() {
        val prop = System.getProperty("cubetrace.mic") ?: return
        val device = prop.takeIf { it.isNotBlank() && it != "true" }
        println("Input devices: ${MicRecorder.devices()}")
        val mic = MicRecorder(bufferSeconds = 30)
        if (!mic.open(device)) {
            println("FAILED to open the microphone (${device ?: "system default"}).")
            return
        }
        println("Opened ${device ?: "system default"}. Recording 5 s: clap a few times, then whistle once.")
        Thread.sleep(300)
        val from = System.nanoTime()
        Thread.sleep(5_000)
        val clip = mic.clip(from, System.nanoTime() - 100_000_000L, 0)
        mic.close()
        if (clip == null) {
            println("FAILED: nothing was recorded (no audio arrived from the device).")
            return
        }
        val x = clip.samples
        println("Recorded ${x.size} samples (${x.size * 1000L / clip.sampleRate} ms).")
        val step = clip.sampleRate / 4
        val levels = (0 until x.size / step).map { b ->
            var s = 0.0
            var peak = 0f
            for (i in b * step until (b + 1) * step) { s += x[i].toDouble() * x[i]; peak = maxOf(peak, kotlin.math.abs(x[i])) }
            "%.4f/%.3f".format(sqrt(s / step), peak)
        }
        println("RMS/peak every 250 ms: $levels")
        val clicks = OnsetDetector.detectAll(ClickDetector(clip.sampleRate), x)
        println("Claps heard at default level ${ClickDetector.DEFAULT_MIN_LEVEL}: ${clicks.map { "%d ms (x%.0f)".format(it.sample * 1000 / clip.sampleRate, it.strength) }}")
        val loose = OnsetDetector.detectAll(ClickDetector(clip.sampleRate, 0.005), x)
        println("Claps heard at a very low level 0.005: ${loose.map { "${it.sample * 1000 / clip.sampleRate} ms" }}")
        val whistles = OnsetDetector.detectAll(WhistleDetector(clip.sampleRate), x)
        println("Whistles heard: ${whistles.map { "%d ms (level %.3f)".format(it.sample * 1000 / clip.sampleRate, it.strength) }}")
    }
}
