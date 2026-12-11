package io.github.pdesous4.cubetrace.desktop.vision

import org.bytedeco.opencv.opencv_core.Mat
import kotlin.test.Test

/**
 * A manual camera check, skipped unless run with -Pcamera:
 *   ./gradlew :desktop:test --tests "*CameraCheckTest" -Pcamera          (opens camera 1 for 3 s)
 *   ./gradlew :desktop:test --tests "*CameraCheckTest" -Pcamera=2        (camera 2)
 *   ./gradlew :desktop:test --tests "*CameraCheckTest" -Pcamera=natives  (only loads OpenCV, no camera)
 * Prints what happened to build/test-results (system-out). Nothing is saved.
 */
class CameraCheckTest {
    @Test fun `open the camera and report`() {
        val prop = System.getProperty("cubetrace.camera") ?: return
        val t0 = System.nanoTime()
        Mat().release()
        println("OpenCV natives loaded in ${(System.nanoTime() - t0) / 1_000_000} ms.")
        if (prop == "natives") return
        val index = (prop.toIntOrNull() ?: 1) - 1
        val camera = CameraRecorder()
        val t1 = System.nanoTime()
        if (!camera.open(index)) {
            println("FAILED to open camera ${index + 1}.")
            return
        }
        println("Opened camera ${index + 1} in ${(System.nanoTime() - t1) / 1_000_000} ms.")
        camera.beginSolve()
        Thread.sleep(3_000)
        val log = camera.endSolve()
        val size = camera.latest?.let { "${it.width}x${it.height}" }
        camera.close()
        val frames = log?.frames.orEmpty()
        println("Frames kept in 3 s: ${frames.size} (target ${CameraRecorder.KEEP_FPS * 3}), size $size, " +
            "JPEG ~${frames.map { it.jpeg.size }.average().toInt() / 1024} KB each.")
    }
}
