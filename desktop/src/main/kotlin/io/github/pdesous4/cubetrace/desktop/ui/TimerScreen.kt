package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import io.github.pdesous4.cubetrace.core.model.COMP_ROUND_SIZE
import io.github.pdesous4.cubetrace.core.model.CompRound
import io.github.pdesous4.cubetrace.core.model.CompRoundWithSolves
import io.github.pdesous4.cubetrace.core.model.ModeRules
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.truncateMs
import io.github.pdesous4.cubetrace.core.stats.Summary
import io.github.pdesous4.cubetrace.core.time.formatSolve
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.core.timer.TimerState
import io.github.pdesous4.cubetrace.core.detect.Calibration
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.desktop.AppState
import io.github.pdesous4.cubetrace.desktop.timer.TimerController
import kotlin.math.ceil

private val HoldColor = Color(0xFFE5484D)
private val ArmedColor = Color(0xFF30A46C)

@Composable
fun TimerScreen(state: AppState) {
    val timer = state.timer
    val settings by state.settings.collectAsState()
    val mode = settings.currentMode

    LaunchedEffect(Unit) {
        while (true) withFrameNanos { timer.onFrame(System.nanoTime()) }
    }

    val allSolves by state.allSolves.collectAsState()
    val rounds by state.rounds.collectAsState()
    val stats by state.sessionStats.collectAsState()
    val summary = stats?.summary
    val solves = stats?.solves.orEmpty()

    // While timing, show only the time.
    val active = timer.state.let { it !is TimerState.Idle && it !is TimerState.Stopped }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!active) CalibrationBanner(state)
            if (!active) ScrambleBar(timer)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TimeDisplay(timer, settings.decimals, settings.hideTime(mode))
                    if (!active) {
                        SolveActions(timer, mode, rounds)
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

/** The current calibration step: what to solve, progress, and skip/stop. */
@Composable
private fun CalibrationBanner(state: AppState) {
    val run = state.calibration
    val counts by state.sessionCounts.collectAsState()
    val current by state.currentSession.collectAsState()
    val colors = MaterialTheme.colorScheme
    if (run == null) {
        if (!state.calibrationFinished) return
        Surface(Modifier.fillMaxWidth().padding(bottom = 12.dp), color = colors.primaryContainer, shape = MaterialTheme.shapes.medium) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Calibration done. Auto-detect now has your own times to compare imports with.", Modifier.weight(1f))
                TextButton(onClick = { state.calibrationFinished = false }) { Text("Dismiss") }
            }
        }
        return
    }
    val step = run.step
    Surface(Modifier.fillMaxWidth().padding(bottom = 12.dp), color = colors.secondaryContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                val stepOf = if (run.steps.size > 1) " · step ${run.index + 1} of ${run.steps.size}" else ""
                if (current?.id == step.sessionId) {
                    Text(
                        "Calibration: ${Categories.name(step.category)}$stepOf · ${run.progress(counts)}/${step.needed} solves",
                        fontWeight = FontWeight.Medium,
                    )
                    Text(Calibration.instruction(step.category), style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Calibration paused$stepOf: this isn't the calibration session.", fontWeight = FontWeight.Medium)
                }
            }
            if (current?.id != step.sessionId) TextButton(onClick = state::enterCalibrationStep) { Text("Resume") }
            else TextButton(onClick = state::nextCalibrationStep) { Text(if (run.index + 1 < run.steps.size) "Skip step" else "Finish") }
            TextButton(onClick = state::stopCalibration) { Text("Stop") }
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
        s is TimerState.Running -> if (hideRunning) "solving" else formatTime(truncateMs(timer.elapsedMs, decimals), decimals).dropLast(decimals - 1)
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
private fun SolveActions(timer: TimerController, mode: SolveMode, rounds: List<CompRound>) {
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
        if (ModeRules.canDelete(last, rounds)) OutlinedButton(onClick = timer::deleteLast) { Text("Delete  ^Del") }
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
            Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Value(formatTime(row.current, decimals))
            Value(formatTime(row.best, decimals), MaterialTheme.colorScheme.primary)
        }
    }
    HorizontalDivider()
    Text("Recent", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    solves.takeLast(10).asReversed().forEachIndexed { i, s ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                .background(if (i == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text("${solves.size - i}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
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
        var confirming by remember { mutableStateOf(false) }
        TextButton(onClick = { confirming = true }) { Text("Abandon round") }
        if (confirming) {
            // The dialog shares the window's key handler: space must not start the timer behind it.
            DisposableEffect(Unit) {
                state.timer.keysEnabled = false
                onDispose { state.timer.keysEnabled = true }
            }
            val n = open.solves.size
            AlertDialog(
                onDismissRequest = { confirming = false },
                title = { Text("Abandon this round?") },
                text = {
                    Text(
                        "The round ends without a result. Its $n solve${if (n == 1) "" else "s"} stay in your comp solves, " +
                            "but it can't be continued, and this can't be undone.",
                    )
                },
                confirmButton = { TextButton(onClick = { state.abandonRound(open.round.id); confirming = false }) { Text("Abandon") } },
                dismissButton = { TextButton(onClick = { confirming = false }) { Text("Keep going") } },
            )
        }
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
private fun Value(text: String, color: Color = Color.Unspecified) {
    Text(text, Modifier.width(72.dp), fontFamily = FontFamily.Monospace, textAlign = TextAlign.End, color = color)
}
