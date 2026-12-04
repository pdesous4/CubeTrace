package io.github.pdesous4.cubestats.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.loadSvgPainter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pdesous4.cubestats.core.model.COMP_ROUND_SIZE
import io.github.pdesous4.cubestats.core.model.CompRoundWithSolves
import io.github.pdesous4.cubestats.core.model.ModeRules
import io.github.pdesous4.cubestats.core.model.Penalty
import io.github.pdesous4.cubestats.core.model.Solve
import io.github.pdesous4.cubestats.core.model.SolveMode
import io.github.pdesous4.cubestats.core.stats.SolveFilter
import io.github.pdesous4.cubestats.core.stats.Summary
import io.github.pdesous4.cubestats.core.stats.summarize
import io.github.pdesous4.cubestats.core.time.formatSolve
import io.github.pdesous4.cubestats.core.time.formatTime
import io.github.pdesous4.cubestats.core.timer.TimerState
import io.github.pdesous4.cubestats.desktop.AppState
import io.github.pdesous4.cubestats.desktop.timer.TimerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import kotlin.math.ceil

private val HoldColor = Color(0xFFE5484D)
private val ArmedColor = Color(0xFF30A46C)

@Composable
fun TimerScreen(state: AppState) {
    val timer = state.timer
    val settings by state.settings.collectAsState()
    val session by state.currentSession.collectAsState()
    val mode = settings.currentMode

    LaunchedEffect(session, mode, settings) { timer.bind(session, mode, settings) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { timer.onFrame(System.nanoTime()) }
    }

    val sessionId = session?.id
    val allSolves by remember(sessionId) { sessionId?.let(state.container.solves::observeSession) ?: emptyFlow() }
        .collectAsState(emptyList())
    val rounds by remember(sessionId) { sessionId?.let(state.container.rounds::observeSession) ?: emptyFlow() }
        .collectAsState(emptyList())
    val solves = remember(allSolves, mode, settings.includeRetries) {
        SolveFilter(mode = mode, includeRetries = settings.includeRetries).apply(allSolves)
    }
    val summary by produceState<Summary?>(null, solves) { value = withContext(Dispatchers.Default) { summarize(solves) } }

    // While timing, show only the time.
    val active = timer.state.let { it !is TimerState.Idle && it !is TimerState.Stopped }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!active) ScrambleBar(timer)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TimeDisplay(timer, settings.decimals, settings.hideTime(mode))
                    if (!active) {
                        SolveActions(timer, mode)
                        if (timer.lastSolve == null && timer.deleted == null) {
                            Text(
                                if (ModeRules.inspectionEnabled(mode, settings.practiceInspection))
                                    "Press space to start inspection, then hold space and release to start"
                                else "Hold space until the time turns green, then release to start",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (!active) timer.scramble?.svg?.let { ScrambleImage(it) }
        }
        if (!active) {
            Surface(Modifier.width(280.dp).fillMaxHeight(), tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (mode == SolveMode.COMP) {
                        CompPanel(state, rounds.map { r -> CompRoundWithSolves(r, allSolves.filter { it.roundId == r.id }) }, settings.decimals)
                    } else {
                        PracticePanel(summary, solves, settings.decimals)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrambleBar(timer: TimerController) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val retrying = timer.retrying
        if (retrying != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("↻ Retrying the scramble of a ${formatSolve(retrying.timeMs, retrying.penalty)} solve", color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = timer::cancelRetry) { Text("New scramble") }
            }
        }
        Text(
            timer.scramble?.text ?: if (timer.session != null) "Generating scramble…" else "",
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace),
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 900.dp),
        )
    }
}

@Composable
private fun TimeDisplay(timer: TimerController, decimals: Int, hideRunning: Boolean) {
    val s = timer.state
    val flashing = timer.cueFlashUntil > System.nanoTime()
    val inspectionMs = when (s) {
        is TimerState.Inspecting -> timer.elapsedMs
        is TimerState.Holding -> if (s.inspectionStartedAt != null) timer.elapsedMs else null
        is TimerState.Armed -> if (s.inspectionStartedAt != null) timer.elapsedMs else null
        else -> null
    }
    val text = when {
        s is TimerState.PreInspection -> "15"
        inspectionMs != null -> when {
            inspectionMs >= 17_000 -> "DNF"
            inspectionMs >= 15_000 -> "+2"
            else -> ceil((15_000 - inspectionMs) / 1000.0).toInt().toString()
        }
        s is TimerState.Running -> if (hideRunning) "solving" else formatTime(timer.elapsedMs, decimals).dropLast(decimals - 1)
        s is TimerState.Stopped -> timer.lastSolve?.takeIf { it.timeMs == s.result.timeMs }
            ?.let { formatSolve(it.timeMs, it.penalty, decimals) } ?: formatSolve(s.result.timeMs, s.result.penalty, decimals)
        else -> timer.lastSolve?.let { formatSolve(it.timeMs, it.penalty, decimals) } ?: formatTime(0L, decimals)
    }
    val color = when {
        s is TimerState.Armed -> ArmedColor
        s is TimerState.Holding -> HoldColor
        flashing -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onBackground
    }
    Text(text, color = color, fontSize = 112.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)
}

@Composable
private fun SolveActions(timer: TimerController, mode: SolveMode) {
    var commenting by remember { mutableStateOf(false) }
    val last = timer.lastSolve
    val deleted = timer.deleted
    if (deleted != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Solve deleted", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = timer::undoDelete) { Text("Undo (Ctrl+Z)") }
        }
        return
    }
    if (last == null) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleChoiceSegmentedButtonRow {
            listOf(Penalty.OK to "OK", Penalty.PLUS2 to "+2", Penalty.DNF to "DNF").forEachIndexed { i, (p, label) ->
                SegmentedButton(
                    selected = last.penalty == p,
                    onClick = { timer.setPenalty(p) },
                    shape = SegmentedButtonDefaults.itemShape(i, 3),
                ) { Text("$label  ^${i + 1}") }
            }
        }
        OutlinedButton(onClick = { commenting = true }) { Text(if (last.comment.isBlank()) "Comment" else "Edit comment") }
        if (ModeRules.canDelete(last)) OutlinedButton(onClick = timer::deleteLast) { Text("Delete  ^Del") }
        if (ModeRules.canRetry(mode)) OutlinedButton(onClick = timer::retryLast) { Text("Retry  ^R") }
    }
    if (last.comment.isNotBlank()) Text("“${last.comment}”", color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (commenting) {
        var text by remember { mutableStateOf(last.comment) }
        LaunchedEffect(Unit) { timer.keysEnabled = false }
        val close = { commenting = false; timer.keysEnabled = true }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("Comment") },
            text = { OutlinedTextField(text, { text = it }, singleLine = false, modifier = Modifier.width(360.dp)) },
            confirmButton = { TextButton(onClick = { timer.setComment(text.trim()); close() }) { Text("Save") } },
            dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ScrambleImage(svg: String) {
    val density = LocalDensity.current
    val painter = remember(svg, density) { runCatching { loadSvgPainter(svg.byteInputStream(), density) }.getOrNull() }
    if (painter != null) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.BottomStart) {
            Image(painter, contentDescription = "Scramble preview", modifier = Modifier.height(140.dp).width(190.dp))
        }
    }
}

@Composable
private fun PracticePanel(summary: Summary?, solves: List<Solve>, decimals: Int) {
    Text("Practice", style = MaterialTheme.typography.titleMedium)
    if (summary == null || summary.count == 0) {
        Text("No solves yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    StatLine("Solves", "${summary.count}" + if (summary.dnfs > 0) "  (${summary.dnfs} DNF)" else "")
    StatLine("Best", formatTime(summary.best, decimals))
    StatLine("Mean", formatTime(summary.mean, decimals))
    HorizontalDivider()
    Row { Text("", Modifier.weight(1f)); Header("current"); Header("best") }
    for (label in listOf("mo3", "ao5", "ao12", "ao50", "ao100")) {
        val row = summary.average(label) ?: continue
        if (row.size > summary.count) continue
        Row {
            Text(label, Modifier.weight(1f))
            Value(formatTime(row.current, decimals))
            Value(formatTime(row.best, decimals))
        }
    }
    HorizontalDivider()
    Text("Recent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    solves.takeLast(8).asReversed().forEachIndexed { i, s ->
        Row {
            Text("${solves.size - i}.", Modifier.width(48.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatSolve(s.timeMs, s.penalty, decimals) + if (s.isRetry) "  ↻" else "", fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun CompPanel(state: AppState, rounds: List<CompRoundWithSolves>, decimals: Int) {
    Text("Comp", style = MaterialTheme.typography.titleMedium)
    val open = rounds.lastOrNull { it.round.isOpen }
    val finished = rounds.filter { it.result != null }
    val roundNumber = rounds.count { it.round.abandonedAt == null && !it.round.isOpen } + 1
    Text("Round $roundNumber · solve ${(open?.solves?.size ?: 0) + 1}/$COMP_ROUND_SIZE", style = MaterialTheme.typography.titleSmall)
    open?.solves?.forEachIndexed { i, s ->
        Row {
            Text("${i + 1}.", Modifier.width(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatSolve(s.timeMs, s.penalty, decimals), fontFamily = FontFamily.Monospace)
        }
    }
    if (open != null && open.solves.isNotEmpty()) {
        TextButton(onClick = { state.abandonRound(open.round.id) }) { Text("Abandon round") }
    }
    HorizontalDivider()
    if (finished.isEmpty()) {
        Text("No finished rounds yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    StatLine("Rounds", "${finished.size}")
    StatLine("Best ao5", formatTime(finished.minOf { it.result!! }, decimals))
    Text("Recent rounds", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    finished.takeLast(6).asReversed().forEach { r ->
        val sorted = r.solves.sortedBy { it.effectiveMs }
        val best = sorted.first()
        val worst = sorted.last()
        Column {
            Text(formatTime(r.result, decimals), fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
            Text(
                r.solves.joinToString("  ") { s ->
                    val t = formatSolve(s.timeMs, s.penalty, decimals)
                    if (s === best || s === worst) "($t)" else t
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row { Text(label, Modifier.weight(1f)); Text(value, fontFamily = FontFamily.Monospace) }
}

@Composable
private fun Header(text: String) {
    Text(text, Modifier.width(72.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
}

@Composable
private fun Value(text: String) {
    Text(text, Modifier.width(72.dp), fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
}
