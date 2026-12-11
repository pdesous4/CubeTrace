package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.SplitSource
import io.github.pdesous4.cubetrace.core.model.phaseDurations
import io.github.pdesous4.cubetrace.core.model.splitOffsetsError
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.core.time.parseClock
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * The phase names for [solve]'s splits: the session's [sessionPhases] when they fit (or the solve
 * has no splits yet), else the solve's own split names plus a last phase. Null when there's
 * nothing to show or edit: no phases and no splits.
 */
fun phaseNamesFor(solve: Solve, sessionPhases: List<String>): List<String>? = when {
    solve.splits.isEmpty() -> sessionPhases.takeIf { it.size >= Phases.MIN }
    sessionPhases.size == solve.splits.size + 1 -> sessionPhases
    else -> solve.splits.sortedBy { it.offsetMs }.map { it.phase.ifBlank { "Phase" } } + "Last phase"
}

/** "Cross 2.58 · F2L 14.33 · ..." chips under a solve, each with its phase color. Nothing without fitting splits. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhaseBreakdown(solve: Solve, names: List<String>, decimals: Int) {
    val durations = solve.phaseDurations(names.size) ?: return
    val colors = LocalChartColors.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        durations.forEachIndexed { i, d ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(8.dp)) { drawCircle(colors.phase(i)) }
                Text(names[i], color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatTime(d, decimals), fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/**
 * The correction editor (plan §5.9): a timeline of the solve with one draggable marker per phase
 * boundary, and a field per split for typing the time. Click a marker and use ←/→ to nudge it
 * (10 ms, Shift for 100 ms). A solve without splits starts with evenly spaced markers.
 */
@Composable
fun SplitEditorDialog(
    solve: Solve,
    names: List<String>,
    decimals: Int,
    onSave: (List<Split>) -> Unit,
    onDismiss: () -> Unit,
    /** The photo at a moment of the solve (ms after the start), when it was recorded with "Verify splits". */
    photoAt: ((Long) -> ByteArray?)? = null,
) {
    /** The marker last clicked or dragged: its photo is shown, following the drag. */
    var focused by remember(solve.id) { mutableIntStateOf(0) }
    val original = solve.splits.sortedBy { it.offsetMs }.takeIf { it.size == names.size - 1 }
    val offsets = remember(solve.id) {
        mutableStateListOf<Long>().apply {
            addAll(original?.map { it.offsetMs } ?: (1 until names.size).map { solve.timeMs * it / names.size / 10 * 10 })
        }
    }
    val texts = remember(solve.id) { mutableStateListOf<String>().apply { addAll(offsets.map { formatTime(it, 3) }) } }
    val error = splitOffsetsError(offsets, solve.timeMs) ?: texts.indices.firstNotNullOfOrNull { i ->
        if (parseClock(texts[i]) == null) "“${texts[i]}” isn't a time." else null
    }

    fun move(i: Int, ms: Long) {
        val lo = if (i == 0) 10L else offsets[i - 1] + 10
        val hi = if (i == offsets.lastIndex) solve.timeMs - 10 else offsets[i + 1] - 10
        if (lo > hi) return
        offsets[i] = ms.coerceIn(lo, hi)
        texts[i] = formatTime(offsets[i], 3)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Splits · ${formatTime(solve.timeMs, decimals)}") },
        text = {
            Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (original == null) {
                    Text(
                        if (solve.splits.isEmpty()) "This solve has no splits. Drag the markers or type when each phase ended, then save."
                        else "This solve's splits don't fit the session's phases. Set them again here.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SplitTimeline(solve.timeMs, offsets, names, decimals, onMove = ::move, onFocus = { focused = it })
                Text(
                    "Drag a marker, or click one and use ←/→ (Shift for bigger steps)." +
                        if (photoAt != null) " The photo shows the cube at the selected marker." else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (photoAt != null && focused in offsets.indices) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Photo(photoAt(offsets[focused]), 240.dp)
                        Text("End of ${names[focused]} at ${formatTime(offsets[focused], decimals)}", fontFamily = FontFamily.Monospace)
                    }
                }
                offsets.indices.forEach { i ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${names[i]} ends at", Modifier.width(170.dp))
                        OutlinedTextField(
                            texts[i],
                            { v ->
                                texts[i] = v
                                parseClock(v)?.let { offsets[i] = it }
                            },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.width(140.dp),
                        )
                        val prev = if (i == 0) 0L else offsets[i - 1]
                        Text(
                            "${names[i]} took ${formatTime((offsets[i] - prev).coerceAtLeast(0), decimals)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "${names.last()} took ${formatTime((solve.timeMs - (offsets.lastOrNull() ?: 0)).coerceAtLeast(0), decimals)}, to the end of the solve.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    onSave(offsets.mapIndexed { i, o ->
                        val before = original?.getOrNull(i)
                        Split(
                            phase = names[i], offsetMs = o,
                            source = before?.source ?: SplitSource.MANUAL,
                            edited = before == null || before.edited || before.offsetMs != o,
                        )
                    })
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (solve.splits.isNotEmpty()) TextButton(onClick = { onSave(emptyList()); onDismiss() }) { Text("Remove splits") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** The solve as a bar of phase segments with draggable boundary markers. */
@Composable
private fun SplitTimeline(
    timeMs: Long, offsets: List<Long>, names: List<String>, decimals: Int, onMove: (Int, Long) -> Unit,
    onFocus: (Int) -> Unit = {},
) {
    val colors = LocalChartColors.current
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    var selected by remember { mutableIntStateOf(-1) }
    var dragging by remember { mutableStateOf(-1) }
    val focus = remember { FocusRequester() }
    val pad = 12.dp

    Canvas(
        Modifier.fillMaxWidth().height(86.dp)
            .semantics { contentDescription = "Split timeline" }
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || selected !in offsets.indices) return@onKeyEvent false
                val step = if (e.isShiftPressed) 100L else 10L
                when (e.key) {
                    Key.DirectionLeft -> onMove(selected, offsets[selected] - step)
                    Key.DirectionRight -> onMove(selected, offsets[selected] + step)
                    else -> return@onKeyEvent false
                }
                true
            }
            .pointerInput(timeMs, offsets.size) {
                fun xOf(ms: Long) = pad.toPx() + ms.toFloat() / timeMs * (size.width - 2 * pad.toPx())
                fun msOf(x: Float) = ((x - pad.toPx()) / (size.width - 2 * pad.toPx()) * timeMs / 10).roundToLong() * 10
                fun nearest(x: Float) = offsets.indices.minByOrNull { abs(xOf(offsets[it]) - x) }
                    ?.takeIf { abs(xOf(offsets[it]) - x) < 16.dp.toPx() } ?: -1
                detectDragGestures(
                    onDragStart = { p -> dragging = nearest(p.x); if (dragging >= 0) { selected = dragging; onFocus(dragging); focus.requestFocus() } },
                    onDragEnd = { dragging = -1 },
                    onDragCancel = { dragging = -1 },
                ) { change, _ -> if (dragging >= 0) { change.consume(); onMove(dragging, msOf(change.position.x)) } }
            }
            .pointerInput(timeMs, offsets.size) {
                fun xOf(ms: Long) = pad.toPx() + ms.toFloat() / timeMs * (size.width - 2 * pad.toPx())
                detectTapGestures { p ->
                    selected = offsets.indices.minByOrNull { abs(xOf(offsets[it]) - p.x) }
                        ?.takeIf { abs(xOf(offsets[it]) - p.x) < 16.dp.toPx() } ?: -1
                    if (selected >= 0) onFocus(selected)
                    focus.requestFocus()
                }
            },
    ) {
        val left = pad.toPx()
        val right = size.width - pad.toPx()
        val barTop = 26.dp.toPx()
        val barH = 22.dp.toPx()
        fun xOf(ms: Long) = left + ms.toFloat() / timeMs * (right - left)
        val bounds = listOf(0L) + offsets + timeMs
        val gap = 2.dp.toPx()
        val labelStyle = TextStyle(color = scheme.onSurface, fontSize = 12.sp)
        for (i in 0 until bounds.size - 1) {
            val x0 = xOf(bounds[i]) + if (i > 0) gap / 2 else 0f
            val x1 = xOf(bounds[i + 1]) - if (i < bounds.size - 2) gap / 2 else 0f
            if (x1 <= x0) continue
            drawRoundRect(colors.phase(i), Offset(x0, barTop), Size(x1 - x0, barH), CornerRadius(4.dp.toPx()))
            // Direct labels above each segment when they fit (text in text colors, not the phase color).
            val label = measurer.measure(names[i], labelStyle)
            if (label.size.width < x1 - x0) drawText(label, topLeft = Offset((x0 + x1) / 2 - label.size.width / 2, barTop - label.size.height - 4.dp.toPx()))
        }
        offsets.forEachIndexed { i, o ->
            val x = xOf(o)
            val active = i == selected || i == dragging
            drawLine(scheme.background, Offset(x, barTop - 4.dp.toPx()), Offset(x, barTop + barH + 4.dp.toPx()), 6.dp.toPx())
            drawLine(if (active) scheme.primary else scheme.onSurface, Offset(x, barTop - 4.dp.toPx()), Offset(x, barTop + barH + 4.dp.toPx()), 2.dp.toPx())
            drawCircle(if (active) scheme.primary else scheme.onSurface, radius = (if (active) 6 else 5).dp.toPx(), center = Offset(x, barTop + barH + 8.dp.toPx()))
            if (active) {
                val t = measurer.measure(formatTime(o, decimals), TextStyle(color = scheme.onSurfaceVariant, fontSize = 12.sp, fontFamily = FontFamily.Monospace))
                drawText(t, topLeft = Offset((x - t.size.width / 2).coerceIn(0f, size.width - t.size.width), barTop + barH + 14.dp.toPx()))
            }
        }
    }
}
