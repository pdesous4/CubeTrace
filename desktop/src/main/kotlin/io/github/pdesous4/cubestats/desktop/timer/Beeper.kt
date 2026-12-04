package io.github.pdesous4.cubestats.desktop.timer

import java.util.concurrent.Executors
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Short sine-wave beeps for inspection cues. Plays off the UI thread; failures are ignored (no audio device). */
object Beeper {
    private const val RATE = 44_100f
    private val player = Executors.newSingleThreadExecutor { r -> Thread(r, "beeper").apply { isDaemon = true } }

    fun beep(frequencyHz: Double = 880.0, durationMs: Int = 120) {
        player.execute {
            runCatching {
                val samples = (RATE * durationMs / 1000).toInt()
                val fade = (RATE * 0.005).toInt() // 5 ms fade in/out avoids clicks
                val data = ByteArray(samples * 2)
                for (i in 0 until samples) {
                    val envelope = min(1.0, min(i, samples - 1 - i).toDouble() / fade)
                    val v = (sin(2 * PI * frequencyHz * i / RATE) * envelope * 0.4 * Short.MAX_VALUE).toInt()
                    data[2 * i] = v.toByte()
                    data[2 * i + 1] = (v shr 8).toByte()
                }
                val format = AudioFormat(RATE, 16, 1, true, false)
                AudioSystem.getSourceDataLine(format).use { line ->
                    line.open(format)
                    line.start()
                    line.write(data, 0, data.size)
                    line.drain()
                }
            }
        }
    }
}
