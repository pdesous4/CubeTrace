package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.stats.Journal
import io.github.pdesous4.cubetrace.core.stats.PracticeDay
import io.github.pdesous4.cubetrace.core.stats.meanOf
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.desktop.AppState
import io.github.pdesous4.cubetrace.desktop.sessionLabel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

private val DayTitle = DateTimeFormatter.ofPattern("EEE, MMM d")
private val DayTitleYear = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")

/** Weeks shown in the streak calendar. */
private const val CALENDAR_WEEKS = 12

/** Practice history by day, with a streak calendar and this week's totals. Follows the sidebar's scope. */
@Composable
fun JournalScreen(state: AppState) {
    val journal by state.journal.collectAsState()
    val view by state.statsView.collectAsState()
    val settings by state.settings.collectAsState()
    val decimals = settings.decimals
    val today = LocalDate.now(ZoneId.systemDefault())

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Journal", style = MaterialTheme.typography.headlineSmall)
                val scope = view?.subtitle ?: view?.current?.let(::sessionLabel).orEmpty()
                val mode = if (settings.currentMode == SolveMode.COMP) "comp solves" else "practice solves"
                Text("$scope · $mode, by day", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
            }
            val days = journal?.days.orEmpty()
            if (days.isEmpty()) {
                Text("No dated solves yet. Days you practice show up here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(days, key = { it.date.toEpochDay() }) { day -> DayCard(day, today, decimals) }
                }
            }
        }
        journal?.let { j ->
            Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                StreakCard(j, today)
                WeekCard(j, today, decimals)
            }
        }
    }
}

private fun dayTitle(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today · ${DayTitle.format(date)}"
    today.minusDays(1) -> "Yesterday · ${DayTitle.format(date)}"
    else -> if (date.year == today.year) DayTitle.format(date) else DayTitleYear.format(date)
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun DayCard(day: PracticeDay, today: LocalDate, decimals: Int) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(dayTitle(day.date, today), style = MaterialTheme.typography.titleMedium)
            val dnf = if (day.dnfs > 0) " · ${day.dnfs} DNF" else ""
            Text(
                "${day.count} ${if (day.count == 1) "solve" else "solves"}$dnf · ${formatDuration(day.totalTimeMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            day.pbs.forEach { PbChip("PB ${it.label} ${formatTime(it.valueMs, decimals)}") }
            Spacer(Modifier.weight(1f))
            Stat("mean", formatTime(day.mean, decimals))
            Stat("best", formatTime(day.best, decimals))
        }
        SolveBars(day)
        day.comments.take(2).forEach {
            Text("“$it”", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (day.comments.size > 2) {
            Text("+${day.comments.size - 2} more comments", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PbChip(text: String) {
    val c = LocalChartColors.current.series2
    Text(
        text,
        Modifier.border(1.dp, c, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun Stat(label: String, value: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
    }
}

/**
 * One bar per solve, in order. Taller is slower; bars under the day's mean are in the series
 * color and the rest gray. DNFs are full-height gray bars. Outliers are clipped at twice the mean.
 */
@Composable
private fun SolveBars(day: PracticeDay) {
    val colors = LocalChartColors.current
    val mean = day.mean ?: return
    val top = minOf(day.values.filter { it.isFinite() }.maxOrNull() ?: mean, mean * 2)
    // Bars start a bit under the day's best so the differences between solves show.
    val floor = (day.best ?: mean) * 0.8
    Canvas(
        Modifier.fillMaxWidth().height(44.dp)
            .semantics { contentDescription = "${day.count} solves of ${day.date}, slower solves taller" },
    ) {
        val n = day.values.size
        val slot = minOf(size.width / n, 14.dp.toPx())
        val gap = if (slot >= 6f) 2f else 0f
        day.values.forEachIndexed { i, v ->
            val fraction = if (v.isFinite()) ((v - floor) / (top - floor).coerceAtLeast(1.0)).coerceIn(0.12, 1.0) else 1.0
            val h = (size.height * fraction).toFloat()
            drawRoundRect(
                color = if (v.isFinite() && v < mean) colors.series1 else colors.single,
                topLeft = Offset(i * slot, size.height - h),
                size = Size((slot - gap).coerceAtLeast(1f), h),
                cornerRadius = CornerRadius(if (slot >= 6f) 2f else 0f),
            )
        }
    }
}

/** Calendar cell colors, empty first: a sequential blue scale. Pairs with [calendarLevel]. */
@Composable
internal fun calendarLevels(): List<androidx.compose.ui.graphics.Color> {
    val c = LocalChartColors.current.series1
    return listOf(MaterialTheme.colorScheme.surfaceVariant, c.copy(alpha = 0.35f), c.copy(alpha = 0.55f), c.copy(alpha = 0.78f), c)
}

/** Index into [calendarLevels] for a day with [count] solves. */
internal fun calendarLevel(count: Int) = when {
    count == 0 -> 0
    count < 10 -> 1
    count < 30 -> 2
    count < 60 -> 3
    else -> 4
}

@Composable
private fun StreakCard(journal: Journal, today: LocalDate) {
    val levels = calendarLevels()
    Card {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Streak", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${journal.streak}", style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace)
            Text(if (journal.streak == 1) " day" else " days", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
        }
        Text(
            "Longest: ${journal.longestStreak} ${if (journal.longestStreak == 1) "day" else "days"}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Columns are weeks (Monday first), the last column is this week.
        val firstMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks((CALENDAR_WEEKS - 1).toLong())
        val active = journal.countsByDay.count { !it.key.isBefore(firstMonday) }
        Canvas(
            Modifier.fillMaxWidth().height(((7 * 20) - 4).dp)
                .semantics { contentDescription = "Practice calendar: $active days with solves in the last $CALENDAR_WEEKS weeks" },
        ) {
            val cell = 16.dp.toPx()
            val step = 20.dp.toPx()
            for (w in 0 until CALENDAR_WEEKS) for (d in 0 until 7) {
                val date = firstMonday.plusDays((w * 7 + d).toLong())
                if (date.isAfter(today)) continue
                drawRoundRect(
                    color = levels[calendarLevel(journal.countsByDay[date] ?: 0)],
                    topLeft = Offset(w * step, d * step),
                    size = Size(cell, cell),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Less", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            levels.forEach { c -> Canvas(Modifier.size(12.dp)) { drawRoundRect(c, cornerRadius = CornerRadius(3.dp.toPx())) } }
            Text("More", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WeekCard(journal: Journal, today: LocalDate, decimals: Int) {
    val week = journal.since(today.minusDays(6))
    val finite = week.flatMap { d -> d.values.filter { it.isFinite() } }
    Card {
        Text("Last 7 days", style = MaterialTheme.typography.titleMedium)
        WeekLine("Days practiced", "${week.size}")
        WeekLine("Solves", "${week.sumOf { it.count }}")
        WeekLine("Mean", formatTime(if (finite.isEmpty()) null else meanOf(finite), decimals))
        WeekLine("Time solving", formatDuration(week.sumOf { it.totalTimeMs }))
        WeekLine("New PBs", "${week.sumOf { it.pbs.size }}")
    }
}

@Composable
private fun WeekLine(label: String, value: String) {
    Row {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = FontFamily.Monospace)
    }
}

