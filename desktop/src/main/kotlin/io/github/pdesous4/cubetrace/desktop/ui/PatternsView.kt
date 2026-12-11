package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pdesous4.cubetrace.core.stats.Journal
import io.github.pdesous4.cubetrace.core.stats.TimeBucket
import io.github.pdesous4.cubetrace.core.stats.TimePatterns
import io.github.pdesous4.cubetrace.core.stats.niceTicks
import io.github.pdesous4.cubetrace.core.time.formatTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.floor

/** Weeks in the year heatmap (53 covers any 365 days). */
private const val HEATMAP_WEEKS = 53

/** Hours or weekdays with fewer solves than this are faded: their mean says little. */
private const val FEW_SOLVES = 10

private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val MonthLabel = DateTimeFormatter.ofPattern("MMM")
private val DayLabel = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")

/** When you practice: streak tiles, a year of days, and mean time by hour and weekday. */
@Composable
fun PatternsView(journal: Journal, patterns: TimePatterns, decimals: Int, today: LocalDate, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        val yearAgo = today.minusDays(364)
        val lastYear = journal.since(yearAgo)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PatternTile("Current streak", days(journal.streak))
            PatternTile("Longest streak", days(journal.longestStreak))
            PatternTile("Days practiced", "${lastYear.size}", "last 365 days")
            PatternTile("Solves", "${lastYear.sumOf { it.count }}", "last 365 days")
        }
        Section("Practice calendar") { YearHeatmap(journal.countsByDay, today) }
        Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Section("Time of day", Modifier.weight(1.5f)) {
                MeanBars(patterns.byHour, label = { "%02d".format(it) }, every = 3, describe = { "%02d:00–%02d:00".format(it, (it + 1) % 24) }, decimals = decimals)
            }
            Section("Day of week", Modifier.weight(1f)) {
                MeanBars(patterns.byWeekday, label = { WEEKDAYS[it] }, every = 1, describe = { WEEKDAYS[it] }, decimals = decimals)
            }
        }
        val note = if (patterns.undated > 0) " ${patterns.undated} undated solves are left out." else ""
        Text(
            "Mean of non-DNF times in your local time zone. Faded bars have fewer than $FEW_SOLVES solves.$note",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

@Composable
private fun PatternTile(label: String, value: String, caption: String? = null) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.width(168.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
            Text(caption.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        HorizontalDivider()
        content()
    }
}

/**
 * A GitHub-style year: one column per week (Monday on top), the last column this week, shaded by
 * solves that day. Hovering a day names it below the grid.
 */
@Composable
private fun YearHeatmap(counts: Map<LocalDate, Int>, today: LocalDate) {
    val levels = calendarLevels()
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = scheme.onSurfaceVariant, fontSize = 11.sp)
    val firstMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks((HEATMAP_WEEKS - 1).toLong())
    var hover by remember { mutableStateOf<LocalDate?>(null) }
    val active = counts.count { !it.key.isBefore(firstMonday) && !it.key.isAfter(today) }

    // Layout shared by drawing and hit testing: px values from the canvas size.
    class Grid(val left: Float, val top: Float, val step: Float, val cell: Float)
    fun grid(width: Float, density: Float): Grid {
        val left = 32 * density
        val step = minOf(18 * density, (width - left) / HEATMAP_WEEKS)
        return Grid(left, 18 * density, step, step - 3 * density)
    }

    Canvas(
        Modifier.fillMaxWidth().height(160.dp)
            .semantics { contentDescription = "Practice calendar: $active days with solves in the last year" }
            .pointerInput(today) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == PointerEventType.Exit) {
                            hover = null
                            continue
                        }
                        val p = e.changes.first().position
                        val g = grid(size.width.toFloat(), density)
                        val w = floor((p.x - g.left) / g.step).toInt()
                        val d = floor((p.y - g.top) / g.step).toInt()
                        hover = if (w in 0 until HEATMAP_WEEKS && d in 0..6) firstMonday.plusDays((w * 7 + d).toLong()).takeIf { !it.isAfter(today) } else null
                    }
                }
            },
    ) {
        val g = grid(size.width, density)
        // Weekday labels on alternate rows.
        listOf(0, 2, 4).forEach { d ->
            val t = measurer.measure(WEEKDAYS[d], labelStyle)
            drawText(t, topLeft = Offset(0f, g.top + d * g.step + (g.cell - t.size.height) / 2))
        }
        var lastMonth = -1
        for (w in 0 until HEATMAP_WEEKS) {
            val monday = firstMonday.plusWeeks(w.toLong())
            // A month label over the first week that starts in it (skipped at the very left if cramped).
            if (monday.monthValue != lastMonth) {
                if (lastMonth != -1 || monday.dayOfMonth <= 7) {
                    drawText(measurer.measure(MonthLabel.format(monday), labelStyle), topLeft = Offset(g.left + w * g.step, 0f))
                }
                lastMonth = monday.monthValue
            }
            for (d in 0 until 7) {
                val date = monday.plusDays(d.toLong())
                if (date.isAfter(today)) continue
                val topLeft = Offset(g.left + w * g.step, g.top + d * g.step)
                drawRoundRect(levels[calendarLevel(counts[date] ?: 0)], topLeft, Size(g.cell, g.cell), CornerRadius(3.dp.toPx()))
                if (date == hover) {
                    drawRoundRect(scheme.onSurface, topLeft, Size(g.cell, g.cell), CornerRadius(3.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val h = hover
        Text(
            if (h != null) "${DayLabel.format(h)} · ${(counts[h] ?: 0).let { if (it == 1) "1 solve" else "$it solves" }}"
            else "$active days with solves in the last year. Hover a day for its count.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text("Less", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        levels.forEach { c -> Canvas(Modifier.size(12.dp)) { drawRoundRect(c, cornerRadius = CornerRadius(3.dp.toPx())) } }
        Text("More", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Bars of mean time per bucket from a zero baseline, with a dashed line at the overall mean.
 * Buckets with few solves are faded; hovering a bar names its mean and count below the chart.
 */
@Composable
private fun MeanBars(
    buckets: List<TimeBucket>,
    label: (Int) -> String,
    every: Int,
    describe: (Int) -> String,
    decimals: Int,
) {
    val colors = LocalChartColors.current
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = scheme.onSurfaceVariant, fontSize = 11.sp)
    var hover by remember { mutableStateOf<Int?>(null) }
    val means = buckets.mapNotNull { it.mean }
    if (means.isEmpty()) {
        Text("No dated solves yet.", color = scheme.onSurfaceVariant)
        return
    }
    val ticks = remember(buckets) { niceTicks(0.0, means.max(), 4) }
    // Overall mean weighted by each bucket's finite solves.
    val overall = remember(buckets) {
        val finite = buckets.filter { it.mean != null }
        finite.sumOf { it.mean!! * (it.count - it.dnfs) } / finite.sumOf { it.count - it.dnfs }
    }
    val leftPad = 44.dp
    val description = buckets.indices.filter { buckets[it].mean != null }
        .joinToString { "${describe(it)} ${formatTime(buckets[it].mean, decimals)}" }

    Canvas(
        Modifier.fillMaxWidth().height(200.dp)
            .semantics { contentDescription = "Mean time: $description" }
            .pointerInput(buckets.size) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == PointerEventType.Exit) {
                            hover = null
                            continue
                        }
                        val x = e.changes.first().position.x - leftPad.toPx()
                        val slot = (size.width - leftPad.toPx()) / buckets.size
                        val i = floor(x / slot).toInt()
                        hover = i.takeIf { x >= 0 && it in buckets.indices }
                    }
                }
            },
    ) {
        val left = leftPad.toPx()
        val top = 6.dp.toPx()
        val bottom = size.height - 22.dp.toPx()
        fun yOf(v: Double) = (bottom - (v - ticks.min) / (ticks.max - ticks.min) * (bottom - top)).toFloat()
        for (t in ticks.values) {
            val y = yOf(t)
            drawLine(colors.grid, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
            val text = measurer.measure(formatAxisTime(t), labelStyle)
            drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y - text.size.height / 2))
        }
        val slot = (size.width - left) / buckets.size
        val barW = minOf(24.dp.toPx(), slot - 2.dp.toPx())
        val radius = 4.dp.toPx()
        buckets.forEachIndexed { i, b ->
            val cx = left + slot * (i + 0.5f)
            if (i % every == 0) {
                val t = measurer.measure(label(i), labelStyle)
                drawText(t, topLeft = Offset(cx - t.size.width / 2, bottom + 6.dp.toPx()))
            }
            if (i == hover) drawRect(scheme.onSurface.copy(alpha = 0.06f), Offset(left + slot * i, top), Size(slot, bottom - top))
            val mean = b.mean ?: return@forEachIndexed
            val y = yOf(mean)
            val alpha = if (b.count < FEW_SOLVES) 0.35f else 1f
            // Rounded top, square bottom: a rounded rect plus a plain rect over its lower corners.
            drawRoundRect(colors.series1, Offset(cx - barW / 2, y), Size(barW, bottom - y), CornerRadius(radius), alpha = alpha)
            if (bottom - y > radius) drawRect(colors.series1, Offset(cx - barW / 2, bottom - radius), Size(barW, radius), alpha = alpha)
        }
        val my = yOf(overall)
        drawLine(
            scheme.onSurfaceVariant, Offset(left, my), Offset(size.width, my), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
        )
    }
    val h = hover
    val b = h?.let { buckets[it] }
    Text(
        if (b != null) {
            val dnf = if (b.dnfs > 0) " (${b.dnfs} DNF)" else ""
            "${describe(h)} · mean ${formatTime(b.mean, decimals)} · ${b.count} ${if (b.count == 1) "solve" else "solves"}$dnf"
        } else {
            "Dashed line: overall mean ${formatTime(overall, decimals)}. Hover a bar for its count."
        },
        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, fontFamily = if (b != null) FontFamily.Monospace else FontFamily.Default,
    )
}
