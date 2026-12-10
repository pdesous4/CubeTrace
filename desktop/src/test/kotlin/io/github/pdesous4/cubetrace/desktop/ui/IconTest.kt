package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Renders [AppIcon] into the installer's `.ico` and a `.png`. Skipped unless asked for:
 *
 *     ./gradlew :desktop:test --tests '*IconTest' -Picons=desktop/icons
 */
class IconTest {
    private val outDir = System.getProperty("cubetrace.icons").orEmpty()

    @Test fun `the icon has transparent corners and an opaque middle`() {
        val image = render(64)
        val pixels = image.peekPixels()!!
        assertEquals(0, pixels.getColor(0, 0) ushr 24)
        assertEquals(0xFF, pixels.getColor(32, 32) ushr 24)
    }

    @Test fun `render icon files`() {
        if (outDir.isEmpty()) return
        val dir = File(outDir).apply { mkdirs() }
        File(dir, "cubetrace.png").writeBytes(png(render(512)))
        File(dir, "cubetrace.ico").writeBytes(ico(listOf(16, 20, 24, 32, 40, 48, 64, 256).map { render(it) }))
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun render(px: Int): Image {
        val scene = ImageComposeScene(px, px, Density(1f)) { Image(AppIcon, null, Modifier.fillMaxSize()) }
        return try { scene.render() } finally { scene.close() }
    }

    private fun png(image: Image) = image.encodeToData(EncodedImageFormat.PNG)!!.bytes

    /** An ICO file: 256 px as PNG, smaller sizes as 32-bit bitmaps, which every Windows tool reads. */
    private fun ico(images: List<Image>): ByteArray {
        val bodies = images.map { if (it.width >= 256) png(it) else dib(it) }
        val out = ByteBuffer.allocate(6 + 16 * images.size + bodies.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(0).putShort(1).putShort(images.size.toShort())
        var offset = 6 + 16 * images.size
        images.zip(bodies).forEach { (image, body) ->
            out.put((image.width and 0xFF).toByte()).put((image.height and 0xFF).toByte()) // 0 means 256
            out.put(0).put(0).putShort(1).putShort(32).putInt(body.size).putInt(offset)
            offset += body.size
        }
        bodies.forEach { out.put(it) }
        return out.array()
    }

    /** BITMAPINFOHEADER + bottom-up BGRA rows + an all-zero AND mask (alpha does the masking). */
    private fun dib(image: Image): ByteArray {
        val w = image.width
        val h = image.height
        val pixels = image.peekPixels()!!
        val maskRow = ((w + 31) / 32) * 4
        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(40).putInt(w).putInt(h * 2).putShort(1).putShort(32).putInt(0)
            .putInt(w * h * 4 + maskRow * h).putInt(0).putInt(0).putInt(0).putInt(0)
        out.write(header.array())
        for (y in h - 1 downTo 0) for (x in 0 until w) {
            val argb = pixels.getColor(x, y) // unpremultiplied ARGB
            out.write(argb and 0xFF); out.write((argb shr 8) and 0xFF); out.write((argb shr 16) and 0xFF); out.write(argb ushr 24)
        }
        out.write(ByteArray(maskRow * h))
        return out.toByteArray()
    }
}
