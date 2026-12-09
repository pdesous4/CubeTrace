package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.model.CompRoundWithSolves
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.stats.Summary
import io.github.pdesous4.cubetrace.core.stats.meanOf
import io.github.pdesous4.cubetrace.core.stats.pbProgression
import io.github.pdesous4.cubetrace.core.time.formatSolve
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.desktop.AppState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(state: AppState) {
    val settings by state.settings.collectAsState()
    val stats by state.stats.collectAsState()
    val allSolves by state.scopeSolves.collectAsState()
    val rounds by state.scopeRounds.collectAsState()
    val view by state.statsView.collectAsState()
    val decimals = settings.decimals
    val mode = settings.currentMode

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        ScreenTitle("Stats", mode, view?.subtitle)
        val s = stats
        if (s == null || s.summary.count == 0) {
            EmptyState(state, mode)
            return@Column
        }
        val compRounds = if (mode == SolveMode.COMP) rounds.map { r -> CompRoundWithSolves(r, allSolves.filter { it.roundId == r.id }) } else null
        Tiles(s.summary, s.solves, decimals, compRounds)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(40.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Card("Averages", 420) { AveragesTable(s.summary, s.solves, decimals) }
            Card("Single PB history", 300) { PbHistory(s.summary, s.solves, decimals) }
            if (compRounds != null) {
                Card("Comp rounds", 320) { CompRounds(compRounds, decimals) }
            }
        }
    }
}

@Composable
fun ScreenTitle(title: String, mode: SolveMode, scope: String? = null) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(
            if (mode == SolveMode.PRACTICE) "Practice solves" else "Comp solves",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        scope?.let { Text("· $it", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp)) }
    }
}

/** Shown when the session has no solves in this mode. Offers the sample session as a demo. */
@Composable
fun EmptyState(state: AppState, mode: SolveMode) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (mode == SolveMode.PRACTICE) "No practice solves in this session yet." else "No comp solves in this session yet.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = state::addSampleSession) { Text("Add a sample session (1,500 solves)") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tiles(summary: Summary, solves: List<Solve>, decimals: Int, compRounds: List<CompRoundWithSolves>?) {
    fun at(i: Int) = if (i >= 0) "solve #${i + 1} · ${formatDate(solves.getOrNull(i)?.solvedAt)}" else ""
    val bestSingle = summary.values.indices.minByOrNull { summary.values[it] }?.takeIf { summary.best != null } ?: -1
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile("Solves", "${summary.count}", "${summary.dnfs} DNF (${formatPercent(summary.dnfs, summary.count)}) · ${summary.plus2s} +2")
        Tile("Best single", formatTime(summary.best, decimals), at(bestSingle))
        if (compRounds != null) {
            // In comp, the ao5 that counts is a round's result, not any 5 solves in a row.
            val finished = compRounds.filter { it.resultMs(decimals) != null }
            val best = finished.withIndex().minByOrNull { it.value.resultMs(decimals)!! }
            Tile(
                "Best round ao5", formatTime(best?.value?.resultMs(decimals), decimals),
                best?.let { "round ${it.index + 1} of ${finished.size} · ${formatDate(it.value.round.completedAt)}" } ?: "no finished rounds",
            )
        }
        for (label in listOf("ao5", "ao12", "ao100").filter { compRounds == null || it != "ao5" }) {
            val row = summary.average(label) ?: continue
            Tile("Best $label", formatTime(row.best, decimals), if (row.best != null) at(row.bestIndex) else "needs ${row.size} solves")
        }
        Tile("Mean", formatTime(summary.mean, decimals), "σ ${formatTime(summary.stdDev, decimals)}")
        Tile("Time spent", formatDuration(summary.totalTimeMs), "${formatDate(solves.firstOrNull()?.solvedAt)} – ${formatDate(solves.lastOrNull()?.solvedAt)}")
    }
}

@Composable
private fun Tile(label: String, value: String, caption: String) {
    Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.width(168.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2)
        }
    }
}

@Composable
private fun Card(title: String, width: Int, content: @Composable () -> Unit) {
    Column(Modifier.width(width.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        HorizontalDivider()
        content()
    }
}

@Composable
private fun AveragesTable(summary: Summary, solves: List<Solve>, decimals: Int) {
    Row {
        Cell("", 64)
        HeaderCell("current", 96)
        HeaderCell("best", 96)
        HeaderCell("best at", 150)
    }
    for (row in summary.averages) {
        val enough = summary.count >= row.size
        Row {
            Cell(row.label, 64)
            ValueCell(if (enough) formatTime(row.current, decimals) else "—", 96)
            ValueCell(if (enough) formatTime(row.best, decimals) else "—", 96)
            HeaderCell(if (enough && row.bestIndex >= 0) "#${row.bestIndex + 1} · ${formatDate(solves.getOrNull(row.bestIndex)?.solvedAt)}" else "", 150)
        }
    }
}

@Composable
private fun PbHistory(summary: Summary, solves: List<Solve>, decimals: Int) {
    val pbs = pbProgression(summary.values)
    Text("${pbs.size} single PBs", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    pbs.takeLast(10).asReversed().forEach { pb ->
        Row {
            ValueCell(formatTime(pb.value, decimals), 96)
            HeaderCell("#${pb.index + 1}", 64)
            HeaderCell(formatDate(solves.getOrNull(pb.index)?.solvedAt), 110)
        }
    }
}

@Composable
private fun CompRounds(rounds: List<CompRoundWithSolves>, decimals: Int) {
    val finished = rounds.mapNotNull { r -> r.resultMs(decimals)?.let { r to it } }
    if (finished.isEmpty()) {
        Text("No finished rounds yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val results = finished.map { it.second }
    val abandoned = rounds.count { it.round.abandonedAt != null }
    Row { Cell("Rounds", 120); ValueCell("${finished.size}", 96) }
    Row { Cell("Abandoned", 120); ValueCell("$abandoned", 96) }
    Row { Cell("Best ao5", 120); ValueCell(formatTime(results.min(), decimals), 96) }
    Row { Cell("Mean of ao5s", 120); ValueCell(formatTime(meanOf(results.filter { it.isFinite() }), decimals), 96) }
    Row { Cell("Latest", 120); ValueCell(formatTime(results.last(), decimals), 96) }
    HorizontalDivider()
    finished.takeLast(5).asReversed().forEach { (r, result) ->
        Column {
            Text(formatTime(result, decimals), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
            Text(
                r.solves.joinToString("  ") { formatSolve(it.timeMs, it.penalty, decimals) },
                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Cell(text: String, width: Int) = Text(text, Modifier.width(width.dp))

@Composable
private fun HeaderCell(text: String, width: Int) = Text(
    text, Modifier.width(width.dp), textAlign = TextAlign.End,
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun ValueCell(text: String, width: Int) = Text(text, Modifier.width(width.dp), fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
