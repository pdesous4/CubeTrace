package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The app icon, drawn in code so the window icon and the installer's `.ico` (rendered by `IconTest`)
 * come from one source: a matte white/orange/green 3x3 cube with a green and an orange swoosh
 * orbiting it, inside a rounded square with a rainbow border.
 *
 * Everything is laid out on a 400 x 400 grid (the rounded square) and scaled to the icon size.
 * Below 32 px the stickers would blur, so each face is drawn as one solid color.
 */
object AppIcon : Painter() {
    private val inside = Color(0xFF050505)
    private val white = Color(0xFFF5F6F8)
    private val orange = Color(0xFFFF7A0F)
    private val green = Color(0xFF17B04E)
    private val backSwoosh = listOf(Color(0xFF075A26), Color(0xFF3FE07A)) // round the left and back
    private val sideSwoosh = listOf(Color(0xFFFF6A00), Color(0xFFFFC21A)) // round the right side

    // Border colors clockwise from 3 o'clock: blue top-left, yellow top-right, red bottom-right, green bottom-left.
    private val border = arrayOf(
        0.0f to Color(0xFFFF8A00), 0.125f to Color(0xFFE8322A), 0.25f to Color(0xFFFFB300), 0.375f to Color(0xFF22B24C),
        0.5f to Color(0xFF15A3B8), 0.625f to Color(0xFF1C6DE8), 0.75f to Color(0xFF3B9BEA), 0.875f to Color(0xFFFFC21A),
        1.0f to Color(0xFFFF8A00),
    )

    private const val GRID = 400f
    private const val BORDER = 14f

    override val intrinsicSize = Size(256f, 256f)

    override fun DrawScope.onDraw() {
        val px = size.minDimension
        val small = px < 32f
        // Keep the border's outer half inside the canvas.
        val k = px / (GRID + BORDER)
        scale(k, k, pivot = Offset.Zero) {
            translate(BORDER / 2, BORDER / 2) { drawIcon(small) }
        }
    }

    private fun DrawScope.drawIcon(small: Boolean) {
        val radius = CornerRadius(72f)
        drawRoundRect(inside, Offset.Zero, Size(GRID, GRID), radius)
        drawRoundRect(
            Brush.sweepGradient(*border, center = Offset(GRID / 2, GRID / 2)), Offset.Zero, Size(GRID, GRID), radius,
            style = Stroke(if (small) BORDER * 1.6f else BORDER),
        )
        // The orbit the two swooshes follow, around the cube.
        val c = Offset(200f, 200f)
        val rx = 175f; val ry = 92f; val tilt = -22f; val thick = 30f
        val sideFrom = 306f; val sideTo = 432f
        swoosh(c, rx, ry, tilt, 104f, 248f, thick, backSwoosh)
        swoosh(c, rx, ry, tilt, sideFrom, sideTo, thick * 0.9f, sideSwoosh)
        cube(Offset(206f, 182f), 112f, small)
        // The lower part of the side swoosh passes in front of the cube.
        swoosh(c, rx, ry, tilt, sideFrom, sideTo, thick * 0.9f, sideSwoosh, from = (360f - sideFrom) / (sideTo - sideFrom))
    }

    /** The cube seen slightly turned (the left face wider than the right); [f] is its front top corner, [s] its edge. */
    private fun DrawScope.cube(f: Offset, s: Float, small: Boolean) {
        val a = Offset(-0.91f, -0.40f) * s // front corner to the left corner, along the top
        val b = Offset(0.78f, -0.53f) * s  // front corner to the right corner, along the top
        val h = Offset(0f, 0.97f) * s      // straight down
        drawPath(polygon(listOf(f + a, f + a + b, f + b, f + b + h, f + h, f + a + h)), Color.Black)
        // Top, left and right faces; the sides are darkened a little for depth.
        face(f, a, b, white, s, small)
        face(f + a, -a, h, lerp(orange, Color.Black, 0.06f), s, small)
        face(f, b, h, lerp(green, Color.Black, 0.18f), s, small)
    }

    private fun DrawScope.face(o: Offset, u: Offset, v: Offset, color: Color, s: Float, solid: Boolean) {
        if (solid) {
            drawPath(quad(o, u, v, 0.04f, 0.96f, 0.04f, 0.96f), color)
            return
        }
        val gap = 0.05f
        for (j in 0 until 3) for (i in 0 until 3) {
            val q = quad(o, u, v, i / 3f + gap, (i + 1) / 3f - gap, j / 3f + gap, (j + 1) / 3f - gap)
            drawPath(q, color)
            drawPath(q, color, style = Stroke(width = s * 0.035f, join = StrokeJoin.Round)) // rounds the corners
        }
    }

    /**
     * Part [from]..1 of a crescent running from [a0] to [a1] degrees round a tilted ellipse (0 = right,
     * 90 = down): pointed at both ends, fullest a little past the middle, shaded from the first color to the last.
     */
    private fun DrawScope.swoosh(
        c: Offset, rx: Float, ry: Float, tilt: Float, a0: Float, a1: Float, thick: Float, colors: List<Color>, from: Float = 0f,
    ) {
        fun bulge(t: Float) = sin(PI.toFloat() * t) * (0.65f + 0.35f * t)
        fun pt(t: Float, k: Float) = ellipse(c, rx + k, ry + k, tilt, a0 + (a1 - a0) * t)
        val ts = (0..90).map { from + (1f - from) * it / 90f }
        val outline = ts.map { pt(it, thick / 2 * bulge(it)) } + ts.reversed().map { pt(it, -thick / 2 * bulge(it)) }
        drawPath(polygon(outline), Brush.linearGradient(colors, pt(0f, 0f), pt(1f, 0f)))
    }

    private fun ellipse(c: Offset, rx: Float, ry: Float, tilt: Float, deg: Float): Offset {
        val a = deg * PI.toFloat() / 180; val t = tilt * PI.toFloat() / 180
        val x = rx * cos(a); val y = ry * sin(a)
        return Offset(c.x + x * cos(t) - y * sin(t), c.y + x * sin(t) + y * cos(t))
    }

    private fun quad(o: Offset, u: Offset, v: Offset, u0: Float, u1: Float, v0: Float, v1: Float) =
        polygon(listOf(o + u * u0 + v * v0, o + u * u1 + v * v0, o + u * u1 + v * v1, o + u * u0 + v * v1))

    private fun polygon(points: List<Offset>) = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (p in points.drop(1)) lineTo(p.x, p.y)
        close()
    }
}
