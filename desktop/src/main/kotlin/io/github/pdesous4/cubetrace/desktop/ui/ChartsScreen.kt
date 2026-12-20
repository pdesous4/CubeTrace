package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.stats.PhaseSummary
import io.github.pdesous4.cubetrace.core.stats.niceTicks
import io.github.pdesous4.cubetrace.core.stats.outlierCeiling
import io.github.pdesous4.cubetrace.core.time.formatSolve
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.desktop.AppState
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.roundToInt

private val RANGES = listOf(100 to "100", 500 to "500", 1000 to "1000", Int.MAX_VALUE to "All")

/** What the Charts screen shows. Phases only appears for sessions with split solves. */
private enum class ChartView(val label: String) { TIMES("Times"), PBS("PBs"), HISTOGRAM("Histogram"), PHASES("Phases"), PATTERNS("Patterns") }

@Composable
fun ChartsScreen(state: AppState) {
    val settings by state.settings.collectAsState()
    val stats by state.stats.collectAsState()
    val phaseStats by state.phaseStats.collectAsState()
    val journal by state.journal.collectAsState()
    val patterns by state.patterns.collectAsState()
    var range by remember { mutableStateOf(Int.MAX_VALUE) }
    var view by remember { mutableStateOf(ChartView.TIMES) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenTitle("Progress", settings.currentMode, state.statsView.collectAsState().value?.subtitle)
        val s = stats
        if (s == null || s.summary.count < 3) {
            if (s != null && s.summary.count > 0) Text("Do a few more solves to see a chart.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else EmptyState(state, settings.currentMode)
            return@Column
        }
        val phases = phaseStats?.takeIf { it.count >= 3 }
        val views = ChartView.entries.filter { it != ChartView.PHASES || phases != null }
        val shown = if (view in views) view else ChartView.TIMES
        val phasesShown = shown == ChartView.PHASES
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            SingleChoiceSegmentedButtonRow {
                views.forEachIndexed { i, v ->
                    SegmentedButton(selected = shown == v, onClick = { view = v }, shape = SegmentedButtonDefaults.itemShape(i, views.size), icon = {}) { Text(v.label) }
                }
            }
            if (shown == ChartView.PATTERNS) return@Row
            Text("Last", color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow {
                RANGES.forEachIndexed { i, (n, label) ->
                    SegmentedButton(selected = range == n, onClick = { range = n }, shape = SegmentedButtonDefaults.itemShape(i, RANGES.size), icon = {}) { Text(label) }
                }
            }
            Spacer(Modifier.weight(1f))
            if (phasesShown) PhaseLegend(phases!!.phases, phaseWindow(phases)) else if (shown == ChartView.TIMES) Legend()
        }
        if (shown == ChartView.PATTERNS) {
            val j = journal
            val p = patterns
            if (j != null && p != null) PatternsView(j, p, settings.decimals, LocalDate.now(ZoneId.systemDefault()), Modifier.weight(1f).fillMaxWidth())
            return@Column
        }
        if (shown == ChartView.PBS) {
            val start = if (range >= s.summary.count) 0 else s.summary.count - range
            PbChart(s.summary.values, start, settings.decimals, Modifier.weight(1f).fillMaxWidth())
            return@Column
        }
        if (shown == ChartView.HISTOGRAM) {
            val start = if (range >= s.summary.count) 0 else s.summary.count - range
            HistogramChart(s.summary.values.drop(start), settings.decimals, Modifier.weight(1f).fillMaxWidth())
            return@Column
        }
        if (phasesShown) {
            val p = phases!!
            PhaseChart(p, s.solves, start = if (range >= p.count) 0 else p.count - range, decimals = settings.decimals, modifier = Modifier.weight(1f).fillMaxWidth())
            Text(
                "Each line is a phase's rolling ao${phaseWindow(p)} over solves with splits (range counts those solves). Hover or use ←/→ to inspect one.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        val n = s.summary.count
        val start = if (range >= n) 0 else n - range
        ProgressChart(
            solves = s.solves,
            values = s.summary.values,
            ao12 = s.summary.average("ao12")!!.series,
            ao100 = s.summary.average("ao100")!!.series,
            start = start,
            decimals = settings.decimals,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        Text(
            "Hover or use ←/→ to inspect a solve. Very slow outliers are clipped to the top edge so they don't flatten the chart.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Legend() {
    val c = LocalChartColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LegendItem("Single") { drawCircle(c.single, radius = 4.dp.toPx(), center = center) }
        LegendItem("ao12") { drawLine(c.series1, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx(), StrokeCap.Round) }
        LegendItem("ao100") { drawLine(c.series2, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx(), StrokeCap.Round) }
    }
}

@Composable
private fun LegendItem(label: String, swatch: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(width = 18.dp, height = 10.dp), onDraw = swatch)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Singles as small gray dots with ao12 and ao100 lines, solves [start] until the end.
 * The y-axis tops out at Q3 + 3·IQR of the visible singles; slower solves sit on the top edge.
 */
@Composable
fun ProgressChart(
    solves: List<Solve>,
    values: List<Double>,
    ao12: List<Double?>,
    ao100: List<Double?>,
    start: Int,
    decimals: Int,
    modifier: Modifier = Modifier,
) {
    val colors = LocalChartColors.current
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = scheme.onSurfaceVariant, fontSize = 12.sp)
    var hover by remember { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    val end = values.size // exclusive

    // Y range from the visible data, ignoring DNFs; averages always fit.
    val yTicks = remember(values, ao12, ao100, start) {
        val visible = values.subList(start, end)
        val avgs = (ao12.subList(start, end) + ao100.subList(start, end)).filterNotNull().filter { it.isFinite() }
        val finite = visible.filter { it.isFinite() } + avgs
        val lo = finite.minOrNull() ?: 0.0
        val hi = max(outlierCeiling(visible) ?: lo, avgs.maxOrNull() ?: lo)
        niceTicks(lo, hi, 5)
    }
    val xTicks = remember(start, end) {
        niceTicks((start + 1).toDouble(), end.toDouble(), 6).let { t -> if (t.step < 1) t.copy(step = 1.0) else t }
    }

    Box(
        modifier
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = when (e.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    Key.PageUp -> -10
                    Key.PageDown -> 10
                    else -> return@onKeyEvent false
                }
                hover = ((hover ?: (end - 1)) + step).coerceIn(start, end - 1)
                true
            },
    ) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(start, end) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Exit -> hover = null
                            PointerEventType.Press -> focus.requestFocus()
                            else -> {
                                val x = event.changes.first().position.x
                                val left = 56.dp.toPx()
                                val right = size.width - 16.dp.toPx()
                                if (x < left || x > right || end - start < 1) hover = null
                                else {
                                    val f = (x - left) / (right - left)
                                    hover = (start + (f * (end - 1 - start)).roundToInt()).coerceIn(start, end - 1)
                                }
                            }
                        }
                    }
                }
            },
        ) {
            val left = 56.dp.toPx()
            val right = size.width - 16.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = size.height - 28.dp.toPx()
            val count = end - start
            fun xOf(i: Int) = if (count <= 1) (left + right) / 2 else left + (i - start).toFloat() / (count - 1) * (right - left)
            fun yOf(v: Double) = (bottom - ((v.coerceIn(yTicks.min, yTicks.max) - yTicks.min) / (yTicks.max - yTicks.min)) * (bottom - top)).toFloat()

            // Gridlines and y labels.
            for (t in yTicks.values) {
                val y = yOf(t)
                drawLine(colors.grid, Offset(left, y), Offset(right, y), 1.dp.toPx())
                val text = measurer.measure(formatAxisTime(t), labelStyle)
                drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y - text.size.height / 2))
            }
            // X labels (solve numbers).
            for (t in xTicks.values) {
                val i = t.roundToInt() - 1
                if (i < start || i >= end) continue
                val x = xOf(i)
                val text = measurer.measure(t.roundToInt().toString(), labelStyle)
                drawText(text, topLeft = Offset((x - text.size.width / 2).coerceIn(0f, size.width - text.size.width), bottom + 6.dp.toPx()))
            }

            // Singles: small dots, shrinking a little for big ranges. DNFs aren't plotted.
            val r = (if (count > 600) 1.5f else if (count > 150) 2f else 3f).dp.toPx()
            for (i in start until end) {
                val v = values[i]
                if (v.isFinite()) drawCircle(colors.single, radius = r, center = Offset(xOf(i), yOf(v)), alpha = if (v > yTicks.max) 0.5f else 0.8f)
            }

            drawSeries(ao12, start, end, colors.series1, ::xOf, ::yOf)
            drawSeries(ao100, start, end, colors.series2, ::xOf, ::yOf)

            // Crosshair and tooltip.
            val h = hover
            if (h != null && h in start until end) {
                val x = xOf(h)
                drawLine(scheme.onSurfaceVariant, Offset(x, top), Offset(x, bottom), 1.dp.toPx(), alpha = 0.6f)
                val ring = scheme.background
                fun marker(v: Double?, c: Color) {
                    if (v == null || !v.isFinite()) return
                    val p = Offset(x, yOf(v))
                    drawCircle(ring, radius = 6.dp.toPx(), center = p)
                    drawCircle(c, radius = 4.dp.toPx(), center = p)
                }
                marker(values[h], colors.single)
                marker(ao12[h], colors.series1)
                marker(ao100[h], colors.series2)

                val solve = solves[h]
                val lines = buildList {
                    add(Triple("Solve #${h + 1}", null as Color?, true))
                    add(Triple(formatDateTime(solve.solvedAt), null, false))
                    add(Triple("Single  ${formatSolve(solve.timeMs, solve.penalty, decimals)}", colors.single, false))
                    ao12[h]?.let { add(Triple("ao12  ${formatTime(it, decimals)}", colors.series1, false)) }
                    ao100[h]?.let { add(Triple("ao100  ${formatTime(it, decimals)}", colors.series2, false)) }
                }
                val texts = lines.map { (t, _, bold) ->
                    measurer.measure(t, TextStyle(color = scheme.onSurface, fontSize = 13.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, fontFamily = if (bold) FontFamily.Default else FontFamily.Monospace))
                }
                val pad = 10.dp.toPx()
                val swatch = 14.dp.toPx()
                val w = texts.maxOf { it.size.width } + pad * 2 + swatch
                val lineH = texts.maxOf { it.size.height }.toFloat()
                val boxH = lineH * texts.size + pad * 2
                val bx = if (x + 16.dp.toPx() + w < right) x + 16.dp.toPx() else x - 16.dp.toPx() - w
                val by = top + 8.dp.toPx()
                drawRoundRect(scheme.surfaceContainerHigh, Offset(bx, by), Size(w, boxH), CornerRadius(8.dp.toPx()))
                drawRoundRect(scheme.outlineVariant, Offset(bx, by), Size(w, boxH), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                texts.forEachIndexed { k, text ->
                    val ty = by + pad + k * lineH
                    lines[k].second?.let { c -> drawCircle(c, radius = 4.dp.toPx(), center = Offset(bx + pad + 4.dp.toPx(), ty + lineH / 2)) }
                    drawText(text, topLeft = Offset(bx + pad + swatch, ty))
                }
            }
        }
    }
}

/** The rolling window of the phase chart: ao12, or ao5 while there are fewer than 12 split solves. */
private fun phaseWindow(p: PhaseSummary): Int = if (p.count >= 12) 12 else 5

@Composable
private fun PhaseLegend(phases: List<String>, window: Int) {
    val c = LocalChartColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("ao$window of", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        phases.forEachIndexed { i, name ->
            LegendItem(name) { drawLine(c.phase(i), Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx(), StrokeCap.Round) }
        }
    }
}

/**
 * One line per phase: its rolling average over the split solves [start] until the end (x = split
 * solve number). One y-axis, all phases in seconds; a crosshair tooltip names each phase's value.
 */
@Composable
private fun PhaseChart(p: PhaseSummary, solves: List<Solve>, start: Int, decimals: Int, modifier: Modifier = Modifier) {
    val colors = LocalChartColors.current
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = scheme.onSurfaceVariant, fontSize = 12.sp)
    var hover by remember { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    val window = phaseWindow(p)
    val series = remember(p, window) { p.rolling(window) }
    val end = p.count

    val yTicks = remember(series, start) {
        val visible = series.flatMap { it.subList(start, end) }.filterNotNull().filter { it.isFinite() }
        niceTicks(0.0, visible.maxOrNull() ?: 1_000.0, 5)
    }
    val xTicks = remember(start, end) {
        niceTicks((start + 1).toDouble(), end.toDouble(), 6).let { t -> if (t.step < 1) t.copy(step = 1.0) else t }
    }

    Box(
        modifier.focusRequester(focus).focusable().onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            val step = when (e.key) {
                Key.DirectionLeft -> -1
                Key.DirectionRight -> 1
                Key.PageUp -> -10
                Key.PageDown -> 10
                else -> return@onKeyEvent false
            }
            hover = ((hover ?: (end - 1)) + step).coerceIn(start, end - 1)
            true
        },
    ) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(start, end) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Exit -> hover = null
                            PointerEventType.Press -> focus.requestFocus()
                            else -> {
                                val x = event.changes.first().position.x
                                val left = 56.dp.toPx()
                                val right = size.width - 16.dp.toPx()
                                hover = if (x < left || x > right || end - start < 1) null
                                else (start + ((x - left) / (right - left) * (end - 1 - start)).roundToInt()).coerceIn(start, end - 1)
                            }
                        }
                    }
                }
            },
        ) {
            val left = 56.dp.toPx()
            val right = size.width - 16.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = size.height - 28.dp.toPx()
            val count = end - start
            fun xOf(i: Int) = if (count <= 1) (left + right) / 2 else left + (i - start).toFloat() / (count - 1) * (right - left)
            fun yOf(v: Double) = (bottom - ((v.coerceIn(yTicks.min, yTicks.max) - yTicks.min) / (yTicks.max - yTicks.min)) * (bottom - top)).toFloat()

            for (t in yTicks.values) {
                val y = yOf(t)
                drawLine(colors.grid, Offset(left, y), Offset(right, y), 1.dp.toPx())
                val text = measurer.measure(formatAxisTime(t), labelStyle)
                drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y - text.size.height / 2))
            }
            for (t in xTicks.values) {
                val i = t.roundToInt() - 1
                if (i < start || i >= end) continue
                val text = measurer.measure(t.roundToInt().toString(), labelStyle)
                drawText(text, topLeft = Offset((xOf(i) - text.size.width / 2).coerceIn(0f, size.width - text.size.width), bottom + 6.dp.toPx()))
            }
            series.forEachIndexed { k, line -> drawSeries(line, start, end, colors.phase(k), ::xOf, ::yOf) }

            val h = hover
            if (h != null && h in start until end) {
                val x = xOf(h)
                drawLine(scheme.onSurfaceVariant, Offset(x, top), Offset(x, bottom), 1.dp.toPx(), alpha = 0.6f)
                series.forEachIndexed { k, line ->
                    val v = line[h] ?: return@forEachIndexed
                    val pt = Offset(x, yOf(v))
                    drawCircle(scheme.background, radius = 6.dp.toPx(), center = pt)
                    drawCircle(colors.phase(k), radius = 4.dp.toPx(), center = pt)
                }
                val solveIndex = p.solveIndices[h]
                val solve = solves.getOrNull(solveIndex)
                val lines = buildList {
                    add(Triple("Solve #${solveIndex + 1}", null as Color?, true))
                    add(Triple(formatDateTime(solve?.solvedAt), null, false))
                    p.phases.forEachIndexed { k, name ->
                        val avg = series[k][h]?.let { "ao$window ${formatTime(it, decimals)}" } ?: "ao$window —"
                        add(Triple("$name  ${formatTime(p.durations[h][k], decimals)}  ·  $avg", colors.phase(k), false))
                    }
                }
                val texts = lines.map { (t, _, bold) ->
                    measurer.measure(t, TextStyle(color = scheme.onSurface, fontSize = 13.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, fontFamily = if (bold) FontFamily.Default else FontFamily.Monospace))
                }
                val pad = 10.dp.toPx()
                val swatch = 14.dp.toPx()
                val w = texts.maxOf { it.size.width } + pad * 2 + swatch
                val lineH = texts.maxOf { it.size.height }.toFloat()
                val boxH = lineH * texts.size + pad * 2
                val bx = if (x + 16.dp.toPx() + w < right) x + 16.dp.toPx() else x - 16.dp.toPx() - w
                val by = top + 8.dp.toPx()
                drawRoundRect(scheme.surfaceContainerHigh, Offset(bx, by), Size(w, boxH), CornerRadius(8.dp.toPx()))
                drawRoundRect(scheme.outlineVariant, Offset(bx, by), Size(w, boxH), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                texts.forEachIndexed { k, text ->
                    val ty = by + pad + k * lineH
                    lines[k].second?.let { c -> drawCircle(c, radius = 4.dp.toPx(), center = Offset(bx + pad + 4.dp.toPx(), ty + lineH / 2)) }
                    drawText(text, topLeft = Offset(bx + pad + swatch, ty))
                }
            }
        }
    }
}

/** A 2px line through the non-null, finite points of [series]; gaps (and DNF averages) break the line. */
private fun DrawScope.drawSeries(
    series: List<Double?>,
    start: Int,
    end: Int,
    color: Color,
    xOf: (Int) -> Float,
    yOf: (Double) -> Float,
) {
    val path = Path()
    var drawing = false
    for (i in start until end) {
        val v = series[i]
        if (v == null || !v.isFinite()) {
            drawing = false
            continue
        }
        val x = xOf(i)
        val y = yOf(v)
        if (drawing) path.lineTo(x, y) else path.moveTo(x, y)
        drawing = true
    }
    drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
