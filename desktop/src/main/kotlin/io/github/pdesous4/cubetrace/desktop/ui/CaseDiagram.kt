package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.cube.CrossSolver
import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.inverseTurns
import io.github.pdesous4.cubetrace.core.train.AlgCase
import io.github.pdesous4.cubetrace.core.train.CaseSet
import io.github.pdesous4.cubetrace.core.train.CaseShape
import io.github.pdesous4.cubetrace.core.train.F2lSlot
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Sticker colours by WCA home face (standard colour scheme). */
private val STICKER = mapOf(
    Face.U to Color(0xFFFFFFFF), // white
    Face.D to Color(0xFFFFD500), // yellow
    Face.F to Color(0xFF009E60), // green
    Face.B to Color(0xFF0051BA), // blue
    Face.R to Color(0xFFC41E3A), // red
    Face.L to Color(0xFFFF5800), // orange
)

/** Colour names by WCA home face, for the cross colour pickers. */
val COLOR_NAMES = linkedMapOf(
    Face.U to "White", Face.D to "Yellow", Face.F to "Green", Face.B to "Blue", Face.R to "Red", Face.L to "Orange",
)

fun stickerColor(wcaFace: Face): Color = STICKER.getValue(wcaFace)

/** Real colour of each solve-grip face for a [crossColor] cross on the bottom. */
private fun paletteFor(crossColor: Face): Map<Face, Color> =
    Face.entries.associateWith { STICKER.getValue(CrossSolver.faceColor(it, crossColor)) }

/**
 * A case as the solver sees it, cross colour on the bottom: OLL from the top (last layer colour
 * only), PLL from the top with arrows, F2L pairs in a 3D view of the target slot's corner: U, F
 * and R for the FR slot, and for another [slot] the same view from that corner (U, B and L for
 * BL), so its two side faces show their real colours. OLL and PLL are shown from the angle [alg]
 * (the user's) starts at, so it needs no y turn in front.
 */
@Composable
fun CaseDiagram(case: AlgCase, crossColor: Face, size: Dp, modifier: Modifier = Modifier, slot: F2lSlot = F2lSlot.FR, alg: String? = null) {
    val cube = remember(case.key, alg) {
        alg?.takeIf { case.set != CaseSet.F2L }?.let { runCatching { case.state(case.shown(it)) }.getOrNull() } ?: case.state()
    }
    val palette = remember(crossColor) { paletteFor(crossColor) }
    val dark = MaterialTheme.colorScheme.background.luminanceLow()
    val gray = if (dark) Color(0xFF4A4A4A) else Color(0xFFC4C4C4)
    val outline = if (dark) Color(0xFF0E0E0E) else Color(0xFF2B2B2B)
    val arrow = Color(0xFF141414) // drawn over stickers (mostly yellow), so always dark
    when (case.set) {
        CaseSet.OLL -> {
            Canvas(modifier.size(size)) { drawLastLayer(cube, palette, gray, outline, orientationOnly = true) }
        }
        CaseSet.PLL -> {
            val arrows = remember(case.key) { CaseShape.pllArrows(cube) }
            Canvas(modifier.size(size)) {
                drawLastLayer(cube, palette, gray, outline, orientationOnly = false)
                drawArrows(arrows, arrow)
            }
        }
        CaseSet.F2L -> {
            // The slot's case turned so the slot is at front right, colours unchanged: the FR
            // case's shape with the colours seen from that corner.
            val view = remember(case.key, slot) { case.state(slot).applyTurns(slot.viewTurns.inverseTurns()) }
            val pair = remember(case.key, slot) { CaseShape.pairStickers(view, slot) }
            Canvas(modifier.size(size)) { drawPair(view, pair, palette, gray, outline) }
        }
    }
}

private fun Color.luminanceLow(): Boolean = (0.299 * red + 0.587 * green + 0.114 * blue) < 0.5

// ---- last layer (top view) ------------------------------------------------------------------

/** Layout: the 3x3 U face in the middle, a thin strip of side stickers around it. */
private class TopLayout(size: Float) {
    val cell = size / 4.02f
    val gap = cell * 0.08f
    val strip = cell * 0.35f
    val origin = strip + gap

    fun cellX(col: Int) = origin + col * (cell + gap)
    fun cellY(row: Int) = origin + row * (cell + gap)
    val far = origin + 3 * cell + 3 * gap

    fun centre(index: Int) = Offset(cellX(index % 3) + cell / 2, cellY(index / 3) + cell / 2)
}

private fun DrawScope.drawLastLayer(cube: Cube3, palette: Map<Face, Color>, gray: Color, outline: Color, orientationOnly: Boolean) {
    val l = TopLayout(size.minDimension)
    val r = CornerRadius(l.cell * 0.14f)
    fun color(face: Face, index: Int): Color {
        val c = cube.sticker(face, index)
        return if (orientationOnly && c != Face.U) gray else palette.getValue(c)
    }
    fun sticker(x: Float, y: Float, w: Float, h: Float, fill: Color) {
        drawRoundRect(fill, Offset(x, y), Size(w, h), r)
        drawRoundRect(outline, Offset(x, y), Size(w, h), r, style = Stroke(l.cell * 0.05f))
    }
    for (i in 0 until 9) sticker(l.cellX(i % 3), l.cellY(i / 3), l.cell, l.cell, color(Face.U, i))
    for (col in 0 until 3) {
        // B is read from behind, so its left is our right; F reads left to right.
        sticker(l.cellX(col), 0f, l.cell, l.strip, color(Face.B, 2 - col))
        sticker(l.cellX(col), l.far, l.cell, l.strip, color(Face.F, col))
    }
    for (row in 0 until 3) {
        // L's left is the back; R's left is the front.
        sticker(0f, l.cellY(row), l.strip, l.cell, color(Face.L, row))
        sticker(l.far, l.cellY(row), l.strip, l.cell, color(Face.R, 2 - row))
    }
}

/** PLL arrows between U-face stickers; a two-way swap is one line with two heads. */
private fun DrawScope.drawArrows(arrows: List<Pair<Int, Int>>, color: Color) {
    val l = TopLayout(size.minDimension)
    val width = l.cell * 0.13f
    val drawn = mutableSetOf<Pair<Int, Int>>()
    for ((from, to) in arrows) {
        if ((to to from) in drawn) continue
        drawn += from to to
        val twoWay = (to to from) in arrows
        var a = l.centre(from)
        var b = l.centre(to)
        val len = hypot(b.x - a.x, b.y - a.y)
        val ux = (b.x - a.x) / len
        val uy = (b.y - a.y) / len
        val trim = l.cell * 0.22f
        a = Offset(a.x + ux * trim, a.y + uy * trim)
        b = Offset(b.x - ux * trim, b.y - uy * trim)
        drawLine(color, a, b, width, StrokeCap.Round)
        head(b, ux, uy, l.cell * 0.36f, color)
        if (twoWay) head(a, -ux, -uy, l.cell * 0.36f, color)
    }
}

private fun DrawScope.head(tip: Offset, ux: Float, uy: Float, size: Float, color: Color) {
    val angle = atan2(uy, ux)
    val spread = 0.45f
    val p = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(tip.x - size * cos(angle - spread), tip.y - size * sin(angle - spread))
        lineTo(tip.x - size * cos(angle + spread), tip.y - size * sin(angle + spread))
        close()
    }
    drawPath(p, color)
}

// ---- F2L pair (3D view of U, F and R) -------------------------------------------------------

private val COS30 = sqrt(3f) / 2f

private fun DrawScope.drawPair(cube: Cube3, pair: Set<Pair<Face, Int>>, palette: Map<Face, Color>, gray: Color, outline: Color) {
    // Cube coordinates -1.5..1.5; x to R (right-down), z to F (left-down), y up.
    val k = size.minDimension / 6.3f
    val cx = size.width / 2
    val cy = size.height / 2
    fun p(x: Float, y: Float, z: Float) = Offset(cx + (x - z) * COS30 * k, cy + ((x + z) * 0.5f - y) * k)
    // The FR slot: stickers there that aren't the pair are last layer pieces, so they're gray.
    val slot = setOf(Face.F to 5, Face.F to 8, Face.R to 3, Face.R to 6)
    fun fill(face: Face, index: Int, topLayer: Boolean): Color {
        val here = face to index
        if (here in pair) return palette.getValue(cube.sticker(face, index))
        if (topLayer || here in slot) return gray
        return palette.getValue(cube.sticker(face, index))
    }
    fun quad(a: Offset, b: Offset, c: Offset, d: Offset, color: Color) {
        val path = Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close() }
        drawPath(path, color)
        drawPath(path, outline, style = Stroke(k * 0.06f, join = StrokeJoin.Round))
    }
    val h = 0.5f
    for (sx in -1..1) for (sz in -1..1) { // U face
        val x = sx.toFloat(); val z = sz.toFloat()
        quad(p(x - h, 1.5f, z - h), p(x + h, 1.5f, z - h), p(x + h, 1.5f, z + h), p(x - h, 1.5f, z + h), fill(Face.U, (sz + 1) * 3 + (sx + 1), true))
    }
    for (sx in -1..1) for (sy in -1..1) { // F face
        val x = sx.toFloat(); val y = sy.toFloat()
        quad(p(x - h, y + h, 1.5f), p(x + h, y + h, 1.5f), p(x + h, y - h, 1.5f), p(x - h, y - h, 1.5f), fill(Face.F, (1 - sy) * 3 + (sx + 1), sy == 1))
    }
    for (sz in -1..1) for (sy in -1..1) { // R face
        val z = sz.toFloat(); val y = sy.toFloat()
        quad(p(1.5f, y + h, z + h), p(1.5f, y + h, z - h), p(1.5f, y - h, z - h), p(1.5f, y - h, z + h), fill(Face.R, (1 - sy) * 3 + (1 - sz), sy == 1))
    }
}

/** A small round swatch of a WCA colour, for colour pickers. */
@Composable
fun ColorDot(wcaFace: Face, size: Dp = 14.dp) {
    val ring = MaterialTheme.colorScheme.outline
    Canvas(Modifier.size(size)) {
        drawCircle(STICKER.getValue(wcaFace))
        drawCircle(ring, style = Stroke(1.dp.toPx()))
    }
}
