package io.github.pdesous4.cubetrace.desktop.vision

import org.bytedeco.opencv.global.opencv_videoio.CAP_DSHOW
import org.bytedeco.opencv.global.opencv_videoio.CAP_PROP_FPS
import org.bytedeco.opencv.global.opencv_videoio.CAP_PROP_FRAME_HEIGHT
import org.bytedeco.opencv.global.opencv_videoio.CAP_PROP_FRAME_WIDTH
import org.bytedeco.opencv.opencv_core.Mat
import org.bytedeco.opencv.opencv_videoio.VideoCapture
import java.awt.image.BufferedImage
import java.awt.image.DataBufferByte
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** One recorded camera frame: when it was taken (`System.nanoTime`) and the JPEG. */
class TimedFrame(val nanos: Long, val jpeg: ByteArray)

/** The frames kept during one solve, in time order. */
class FrameLog(val frames: List<TimedFrame>) {
    /** The frame taken closest to [nanos], or null if there are none. */
    fun nearest(nanos: Long): TimedFrame? {
        if (frames.isEmpty()) return null
        var lo = 0
        var hi = frames.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (frames[mid].nanos < nanos) lo = mid + 1 else hi = mid
        }
        val after = frames[lo]
        val before = frames.getOrNull(lo - 1) ?: return after
        return if (nanos - before.nanos <= after.nanos - nanos) before else after
    }
}

/** The camera as the timer sees it (split photos). A fake stands in for it in tests. */
interface SplitCamera {
    val isOpen: Boolean

    /** Starts keeping frames: the timer started. */
    fun beginSolve()

    /** Stops keeping frames and hands over the ones kept since [beginSolve] (null if none). */
    fun endSolve(): FrameLog?

    fun close()
}

/**
 * A webcam through OpenCV (the JavaCV project's bindings), read on a background thread. [latest]
 * is the newest frame for the live preview. During a solve, frames are kept as JPEGs at up to
 * [KEEP_FPS], for at most [MAX_SOLVE_SECONDS], so a frame can be picked at any split afterwards.
 */
class CameraRecorder : SplitCamera {
    @Volatile var latest: BufferedImage? = null
        private set
    /** Which camera is open (0 = the first), or -1. */
    @Volatile var index: Int = -1
        private set

    private var capture: VideoCapture? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    private val keeper = FrameKeeper(KEEP_FPS, KEEP_FPS * MAX_SOLVE_SECONDS)

    override val isOpen: Boolean get() = capture != null

    /** Opens camera [index] (blocking, can take a second or two). False if there's no such camera. */
    fun open(index: Int): Boolean {
        if (capture != null && this.index == index) return true
        close()
        val cap = VideoCapture(index, CAP_DSHOW)
        if (!cap.isOpened) {
            cap.release()
            return false
        }
        cap.set(CAP_PROP_FRAME_WIDTH, 640.0)
        cap.set(CAP_PROP_FRAME_HEIGHT, 480.0)
        cap.set(CAP_PROP_FPS, 30.0)
        capture = cap
        this.index = index
        running = true
        thread = Thread({ readLoop(cap) }, "cubetrace-camera").apply { isDaemon = true; start() }
        return true
    }

    override fun close() {
        running = false
        thread?.join(1_000)
        thread = null
        capture?.release()
        capture = null
        index = -1
        latest = null
        keeper.end()
    }

    override fun beginSolve() = keeper.begin()

    override fun endSolve(): FrameLog? = keeper.end()

    private fun readLoop(cap: VideoCapture) {
        val mat = Mat()
        while (running) {
            if (!cap.read(mat) || mat.empty()) {
                Thread.sleep(10)
                continue
            }
            val stamp = System.nanoTime()
            val image = toImage(mat) ?: continue
            latest = image
            // Encoded outside the lock; only frames the keeper wants are encoded at all.
            if (keeper.wants(stamp)) keeper.add(stamp, jpeg(image))
        }
        mat.release()
    }

    companion object {
        const val KEEP_FPS = 20
        const val MAX_SOLVE_SECONDS = 180

        /** A BGR frame as an image (other layouts are skipped). */
        private fun toImage(mat: Mat): BufferedImage? {
            if (mat.channels() != 3 || mat.depth() != 0) return null
            val w = mat.cols()
            val h = mat.rows()
            val image = BufferedImage(w, h, BufferedImage.TYPE_3BYTE_BGR)
            val dst = (image.raster.dataBuffer as DataBufferByte).data
            val src = if (mat.isContinuous) mat else mat.clone()
            src.data().get(dst, 0, dst.size)
            if (src !== mat) src.release()
            return image
        }

        fun jpeg(image: BufferedImage): ByteArray = ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
    }
}

/**
 * Which camera frames a solve keeps: between [begin] and [end], at most [fps] a second and
 * [maxFrames] in all. Thread-safe (the camera thread offers frames, the timer begins and ends).
 * Times are `System.nanoTime` values, which can be any Long, so only differences are compared.
 */
class FrameKeeper(private val fps: Int, private val maxFrames: Int) {
    private var keeping = false
    private var kept = ArrayList<TimedFrame>()
    /** When the last frame was kept; null before the first one of a solve. */
    private var lastKept: Long? = null

    @Synchronized fun begin() {
        keeping = true
        kept = ArrayList()
        lastKept = null
    }

    /** Stops keeping and hands over the frames, or null when none were kept. */
    @Synchronized fun end(): FrameLog? {
        keeping = false
        val frames = kept
        kept = ArrayList()
        return frames.takeIf { it.isNotEmpty() }?.let(::FrameLog)
    }

    /** Whether a frame taken at [stamp] would be kept (so the caller only encodes those). */
    @Synchronized fun wants(stamp: Long): Boolean {
        if (!keeping || kept.size >= maxFrames) return false
        val last = lastKept ?: return true
        return stamp - last >= 1_000_000_000L / fps
    }

    @Synchronized fun add(stamp: Long, jpeg: ByteArray) {
        if (!wants(stamp)) return
        kept += TimedFrame(stamp, jpeg)
        lastKept = stamp
    }
}
