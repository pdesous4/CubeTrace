package io.github.pdesous4.cubetrace.desktop.audio

import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.TargetDataLine

/** Recorded audio, mono -1..1 floats; [firstSampleNanos] is when samples[0] was heard, on `System.nanoTime`. */
class AudioClip(val samples: FloatArray, val sampleRate: Int, val firstSampleNanos: Long) {
    fun nanosOf(index: Long): Long = firstSampleNanos + index * 1_000_000_000L / sampleRate
}

/** The microphone as the timer sees it (plan §5.9). A fake stands in for it in tests. */
interface SplitMic {
    val isOpen: Boolean

    /** Opens [device] (null = the system default), reopening if another one is open. False when it can't. */
    fun open(device: String?): Boolean

    /** What was heard between two `System.nanoTime` instants, with [latencyMs] of input delay taken off. Null if nothing. */
    fun clip(fromNanos: Long, toNanos: Long, latencyMs: Int): AudioClip?

    fun close()

    /** Samples recorded so far since opening: where a live reader starts. */
    val position: Long get() = 0

    /** For live use: the samples from absolute index [from] up to now (older ones may have left the buffer). */
    fun read(from: Long): MicChunk? = null
}

/** Live samples: [samples] are absolute indexes [start] until [end]. */
class MicChunk(val samples: FloatArray, val start: Long, val end: Long)

/**
 * Captures the microphone at 16 kHz mono into a ring of the last [bufferSeconds] on a background
 * thread. Devices that refuse 16 kHz are opened at 48 kHz and averaged down by 3.
 *
 * **Clock:** each chunk read is stamped with `System.nanoTime` on return. A chunk can only return
 * after its last sample was captured, so `stamp − samples/rate` is an upper bound on when sample 0
 * was heard; the smallest of these over the last 10 s (the chunk the OS delivered fastest) is the
 * estimate. The device's own input delay on top is the calibrated latency.
 */
class MicRecorder(private val bufferSeconds: Int = 300) : SplitMic {
    val sampleRate = RATE
    private val lock = Any()
    private val ring = FloatArray(RATE * bufferSeconds)
    private var total = 0L
    private val stamps = ArrayDeque<Pair<Long, Long>>() // (stamp, estimate of sample 0's nanoTime)
    private var line: TargetDataLine? = null
    private var thread: Thread? = null
    private var device: String? = null
    @Volatile private var running = false

    override val isOpen: Boolean get() = line != null

    override fun open(device: String?): Boolean {
        if (line != null && device == this.device) return true
        close()
        val (l, decimate) = openLine(device) ?: return false
        this.device = device
        line = l
        synchronized(lock) { total = 0; stamps.clear() }
        running = true
        thread = Thread({ readLoop(l, decimate) }, "cubetrace-mic").apply { isDaemon = true; start() }
        return true
    }

    override fun close() {
        running = false
        line?.let { l ->
            try { l.stop(); l.close() } catch (_: Exception) {}
        }
        line = null
        thread = null
    }

    override fun clip(fromNanos: Long, toNanos: Long, latencyMs: Int): AudioClip? = synchronized(lock) {
        val zero = stamps.minOfOrNull { it.second } ?: return null
        val heardZero = zero - latencyMs * 1_000_000L
        fun index(nanos: Long) = Math.floorDiv((nanos - heardZero) * RATE, 1_000_000_000L)
        val from = maxOf(index(fromNanos), total - ring.size, 0L)
        val to = minOf(index(toNanos), total)
        if (to <= from) return null
        val out = FloatArray((to - from).toInt()) { ring[((from + it) % ring.size).toInt()] }
        AudioClip(out, RATE, heardZero + from * 1_000_000_000L / RATE)
    }

    override val position: Long get() = synchronized(lock) { total }

    override fun read(from: Long): MicChunk? = synchronized(lock) {
        if (line == null) return null
        val start = maxOf(from, total - ring.size, 0L)
        MicChunk(FloatArray((total - start).toInt()) { ring[((start + it) % ring.size).toInt()] }, start, total)
    }

    private fun readLoop(l: TargetDataLine, decimate: Int) {
        val frames = RATE / 50 * decimate // 20 ms
        val bytes = ByteArray(frames * 2)
        var acc = 0f
        var accN = 0
        val chunk = FloatArray(frames)
        while (running) {
            val n = l.read(bytes, 0, bytes.size)
            val stamp = System.nanoTime()
            if (n <= 0) continue
            var m = 0
            for (i in 0 until n / 2) {
                val s = ((bytes[2 * i + 1].toInt() shl 8) or (bytes[2 * i].toInt() and 0xff)).toShort() / 32768f
                acc += s; accN++
                if (accN == decimate) { chunk[m++] = acc / decimate; acc = 0f; accN = 0 }
            }
            synchronized(lock) {
                for (i in 0 until m) ring[((total + i) % ring.size).toInt()] = chunk[i]
                total += m
                stamps.addLast(stamp to stamp - total * 1_000_000_000L / RATE)
                while (stamps.size > 1 && stamp - stamps.first().first > 10_000_000_000L) stamps.removeFirst()
            }
        }
    }

    companion object {
        const val RATE = 16_000

        private fun format(rate: Int) = AudioFormat(rate.toFloat(), 16, 1, true, false)

        /** Input devices that can record mono 16-bit audio, by name. */
        fun devices(): List<String> = AudioSystem.getMixerInfo().filter { info ->
            runCatching {
                val mixer = AudioSystem.getMixer(info)
                listOf(RATE, RATE * 3).any { mixer.isLineSupported(DataLine.Info(TargetDataLine::class.java, format(it))) }
            }.getOrDefault(false)
        }.map { it.name }.distinct()

        /** The line and its decimation factor (1 at 16 kHz, 3 at 48 kHz). */
        private fun openLine(device: String?): Pair<TargetDataLine, Int>? {
            for ((rate, decimate) in listOf(RATE to 1, RATE * 3 to 3)) {
                val fmt = format(rate)
                val info = DataLine.Info(TargetDataLine::class.java, fmt)
                try {
                    val mixerInfo = device?.let { name -> AudioSystem.getMixerInfo().firstOrNull { it.name == name } }
                    val l = (if (mixerInfo != null) AudioSystem.getMixer(mixerInfo).getLine(info) else AudioSystem.getLine(info)) as TargetDataLine
                    l.open(fmt, rate / 25 * 2) // ~40 ms buffer keeps delivery prompt
                    l.start()
                    return l to decimate
                } catch (_: LineUnavailableException) {
                } catch (_: IllegalArgumentException) {
                } catch (_: SecurityException) {
                }
            }
            return null
        }
    }
}
