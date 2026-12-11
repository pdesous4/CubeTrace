package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.key
import io.github.pdesous4.cubetrace.core.stats.PbScope
import io.github.pdesous4.cubetrace.desktop.timer.PbEvent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Button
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
    val roundsWithSolves = remember(rounds, allSolves, mode) {
        if (mode != SolveMode.COMP) emptyList()
        else allSolves.groupBy { it.roundId }.let { byRound -> rounds.map { r -> CompRoundWithSolves(r, byRound[r.id].orEmpty()) } }
    }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!active) CalibrationBanner(state)
            if (!active) ScrambleBar(timer)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (!active && mode == SolveMode.COMP) RoundTracker(roundsWithSolves, settings.decimals)
                    TimeDisplay(timer, settings.decimals, settings.hideTime(mode))
                    if (active) RunningPhase(timer, settings.decimals, settings.hideTime(mode))
                    if (!active) {
                        SolveActions(timer, mode, rounds, settings.decimals)
                        if (timer.lastSolve == null && timer.deleted == null) {
                            Text(
                                if (ModeRules.inspectionEnabled(mode, settings.practiceInspection))
                                    "Press space to start inspection, then hold space and release to start"
                                else "Hold space until the time turns green, then release to start",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (timer.lastSolve == null && timer.phases.size >= 2) {
                            val sound = timer.session?.splitInput?.label?.lowercase()
                            Text(
                                if (timer.audioSession) "Audio splits on: $sound at the end of ${timer.phases.dropLast(1).joinToString(", ")}; space only stops"
                                else "Splits on: press space at the end of ${timer.phases.dropLast(1).joinToString(", ")}, then once more to stop",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        timer.audioNote?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        if (timer.phases.size >= 2) VerifySplitsToggle(state)
                    }
                }
                val pb = timer.pbEvent
                if (!active && pb != null) key(pb.id) { PbBurst(pb, settings.decimals, onFinished = { timer.dismissPbEvent(pb.id) }) }
            }
            if (!active) timer.scramble?.svg?.let { ScrambleImage(it) }
        }
        if (!active) {
            Surface(Modifier.width(280.dp).fillMaxHeight(), tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (mode == SolveMode.COMP) {
                        CompPanel(state, roundsWithSolves, settings.decimals)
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
    (val category, val sessionId, val needed) = run.step
    Surface(Modifier.fillMaxWidth().padding(bottom = 12.dp), color = colors.secondaryContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                val stepOf = if (run.steps.size > 1) " · step ${run.index + 1} of ${run.steps.size}" else ""
                if (current?.id == sessionId) {
                    Text(
                        "Calibration: ${Categories.name(category)}$stepOf · ${run.progress(counts)}/$needed solves",
                        fontWeight = FontWeight.Medium,
                    )
                    Text(Calibration.instruction(category), style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Calibration paused$stepOf: this isn't the calibration session.", fontWeight = FontWeight.Medium)
                }
            }
            if (current?.id != sessionId) TextButton(onClick = state::enterCalibrationStep) { Text("Resume") }
            else TextButton(onClick = state::nextCalibrationStep) { Text(if (run.index + 1 < run.steps.size) "Skip step" else "Finish") }
            TextButton(onClick = state::stopCalibration) { Text("Stop") }
        }
    }
}

@Composable
internal fun ScrambleBar(timer: TimerController) {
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
internal fun TimeDisplay(timer: TimerController, decimals: Int, hideRunning: Boolean) {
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
            ?.let { (val timeMs, val penalty) -> formatSolve(timeMs, penalty, decimals) } ?: formatSolve(s.result.timeMs, s.result.penalty, decimals)
        else -> timer.lastSolve?.let { (val timeMs, val penalty) -> formatSolve(timeMs, penalty, decimals) } ?: formatTime(0L, decimals)
    }
    val color = when {
        s is TimerState.Armed -> ArmedColor
        s is TimerState.Holding -> HoldColor
        flashing -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onBackground
    }
    Text(text, color = color, fontSize = 112.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)
}

/**
 * While a split solve runs: the phase in progress ("F2L · 2 of 4") and the phases already done.
 * Hidden times hide the splits too.
 */
@Composable
private fun RunningPhase(timer: TimerController, decimals: Int, hideTimes: Boolean) {
    val s = timer.state as? TimerState.Running ?: return
    val phases = timer.phases
    if (phases.size < 2) return
    if (timer.audioSession) {
        // Audio splits are found after the stop; nothing to show per phase yet.
        Text("Listening: ${timer.session?.splitInput?.label?.lowercase()} at each phase end", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val index = s.splitsMs.size.coerceAtMost(phases.lastIndex)
    val colors = LocalChartColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.size(10.dp)) { drawCircle(colors.phase(index)) }
        Text("${phases[index]} · ${index + 1} of ${phases.size}", style = MaterialTheme.typography.titleMedium)
    }
    if (!hideTimes && s.splitsMs.isNotEmpty()) {
        Text(
            s.splitsMs.mapIndexed { i, o -> "${phases[i]} ${formatTime(o - (s.splitsMs.getOrNull(i - 1) ?: 0L), decimals)}" }.joinToString("  ·  "),
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
internal fun SolveActions(timer: TimerController, mode: SolveMode, rounds: List<CompRound>, decimals: Int) {
    var commenting by remember { mutableStateOf(false) }
    var editingSplits by remember { mutableStateOf(false) }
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
    val phaseNames = phaseNamesFor(last, timer.phases)
    // The last solve's photos ("Verify splits"), checked with the Check splits button.
    val photos = timer.photos?.takeIf { it.solveId == last.id }
    var checkingSplits by remember(last.id) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleChoiceSegmentedButtonRow {
            listOf(Penalty.OK to "OK", Penalty.PLUS2 to "+2", Penalty.DNF to "DNF").forEachIndexed { i, [p, label] ->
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
        if (phaseNames != null) OutlinedButton(onClick = { editingSplits = true }) { Text("Splits…") }
        if (photos != null && phaseNames != null) Button(onClick = { checkingSplits = true }) { Text("Check splits") }
    }
    phaseNames?.let { PhaseBreakdown(last, it, decimals) }
    timer.photoNote?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (checkingSplits && photos != null && phaseNames != null) {
        DisposableEffect(Unit) {
            timer.keysEnabled = false
            onDispose { timer.keysEnabled = true }
        }
        CheckSplitsDialog(
            last, phaseNames, photos, decimals,
            onEdit = { checkingSplits = false; editingSplits = true },
            onDismiss = { checkingSplits = false },
        )
    }
    if (last.comment.isNotBlank()) Text("“${last.comment}”", color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (editingSplits && phaseNames != null) {
        // The dialog shares the window's key handler: space must not start the timer behind it.
        DisposableEffect(Unit) {
            timer.keysEnabled = false
            onDispose { timer.keysEnabled = true }
        }
        SplitEditorDialog(
            last, phaseNames, decimals, onSave = timer::setSplits, onDismiss = { editingSplits = false },
            photoAt = photos?.let { p -> p::at },
        )
    }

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
internal fun ScrambleImage(svg: String) {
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
        (val size, val current, val best) = summary.average(label) ?: continue
        if (size > summary.count) continue
        Row {
            Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Value(formatTime(current, decimals))
            Value(formatTime(best, decimals), MaterialTheme.colorScheme.primary)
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
    val finished = rounds.filter { it.resultMs(decimals) != null }
    val roundNumber = rounds.count { it.round.abandonedAt == null && !it.round.isOpen } + 1
    Text("Round $roundNumber · solve ${(open?.solves?.size ?: 0) + 1}/$COMP_ROUND_SIZE", style = MaterialTheme.typography.titleSmall)
    open?.solves?.forEachIndexed { i, (val timeMs, val penalty) ->
        Row {
            Text("${i + 1}.", Modifier.width(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatSolve(timeMs, penalty, decimals), fontFamily = FontFamily.Monospace)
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
    StatLine("Best ao5", formatTime(finished.minOf { it.resultMs(decimals)!! }, decimals))
    Text("Recent rounds", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    finished.takeLast(6).asReversed().forEach { r ->
        val sorted = r.solves.sortedBy { it.effectiveMs }
        val best = sorted.first()
        val worst = sorted.last()
        Column {
            Text(formatTime(r.resultMs(decimals), decimals), fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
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

private val PlusTwoColor = Color(0xFFE5A00D)
private val PbGold = Color(0xFFF5B82E)
private val BurstColors = listOf(PbGold, Color(0xFFFF7A59), ArmedColor, Color(0xFF4DA3FF), Color(0xFFE15FD0))

/**
 * The comp round at a glance: one slot per solve, the next one highlighted, and a clear
 * "complete" state with the ao5 once all five are in. Shows the latest round of the session.
 */
@Composable
private fun RoundTracker(rounds: List<CompRoundWithSolves>, decimals: Int) {
    val colors = MaterialTheme.colorScheme
    val latest = rounds.lastOrNull()?.takeIf { it.round.abandonedAt == null }
    val solves = latest?.solves.orEmpty().take(COMP_ROUND_SIZE)
    // Complete only with all five solves in hand, so the ao5 always has a value.
    val result = latest?.let { CompRoundWithSolves(it.round, solves).resultMs(decimals) }
    val complete = result != null
    val completedCount = rounds.count { it.round.completedAt != null }
    val accent = if (complete) ArmedColor else colors.primary

    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val header = if (complete) "✓ Round $completedCount complete · ao5 ${formatTime(result, decimals)}"
        else "Round ${completedCount + (if (latest?.round?.completedAt != null) 0 else 1)} · ${solves.size} of $COMP_ROUND_SIZE solves"
        Text(header, fontWeight = FontWeight.SemiBold, color = if (complete) ArmedColor else colors.onSurfaceVariant)
        LinearProgressIndicator(
            progress = { solves.size / COMP_ROUND_SIZE.toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = accent,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0 until COMP_ROUND_SIZE) {
                RoundSlot(
                    number = i + 1,
                    solve = solves.getOrNull(i),
                    isNext = !complete && i == solves.size,
                    decimals = decimals,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RoundSlot(number: Int, solve: Solve?, isNext: Boolean, decimals: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val tone: Color? = when (solve?.penalty) {
        null -> null
        Penalty.OK -> ArmedColor
        Penalty.PLUS2 -> PlusTwoColor
        Penalty.DNF -> HoldColor
    }
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.height(72.dp).clip(shape)
            .background(tone?.copy(alpha = 0.12f) ?: Color.Transparent)
            .border(if (isNext) 2.dp else 1.dp, tone ?: if (isNext) colors.primary else colors.outlineVariant, shape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("$number", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        when {
            solve != null -> Text(
                formatSolve(solve.timeMs, solve.penalty, decimals),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
            )
            isNext -> Text("next", color = colors.primary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * A short celebration when a saved solve sets a PB: particles burst from the time and a badge
 * names what was beaten: category PBs (all sessions of the category) first, then session-only ones.
 * Plays once (about 2.6 s), then calls [onFinished].
 */
@Composable
private fun PbBurst(event: PbEvent, decimals: Int, onFinished: () -> Unit) {
    val id = event.id
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 3600, easing = LinearEasing))
        onFinished()
    }
    // Plays once: leaving the screen (holding space, Esc, another tab) ends it rather than replaying it later.
    DisposableEffect(Unit) { onDispose(onFinished) }
    val p = progress.value
    val badgeAlpha = if (p < 0.7f) 1f else ((1f - p) / 0.3f).coerceIn(0f, 1f)
    val pop = (p / 0.12f).coerceIn(0f, 1f)
    val scale = 0.7f + 0.3f * (1f - (1f - pop) * (1f - pop))
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            // Recreated each frame with the same seed, so the particles hold their paths across frames.
            val rnd = Random(id)
            val cx = size.width / 2f
            val cy = size.height * 0.42f
            val reach = minOf(size.width, size.height) * 0.55f
            val spread = 1f - (1f - p) * (1f - p)
            val fade = (1f - p).coerceIn(0f, 1f)
            repeat(70) {
                val angle = rnd.nextFloat() * 2f * PI.toFloat()
                val dist = reach * (0.3f + 0.7f * rnd.nextFloat()) * spread
                val drop = p * p * 160.dp.toPx() * rnd.nextFloat()
                val radius = (3f + 4f * rnd.nextFloat()).dp.toPx()
                val color = BurstColors[rnd.nextInt(BurstColors.size)]
                drawCircle(color, radius, Offset(cx + cos(angle) * dist, cy + sin(angle) * dist + drop), alpha = fade)
            }
        }
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 8.dp).graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = badgeAlpha
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("NEW PB", color = PbGold, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            for (scope in listOf(PbScope.CATEGORY, PbScope.SESSION)) {
                val items = event.pbs.filter { it.scope == scope }
                if (items.isEmpty()) continue
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (scope == PbScope.CATEGORY) "Category PB · ${event.categoryLabel}" else "Session PB",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (scope == PbScope.CATEGORY) PbGold else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        items.joinToString("  ·  ") { (val label, val valueMs) ->
                            "${pbLabel(label)} ${formatTime(
                                valueMs, decimals)}" },
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun pbLabel(label: String): String = if (label.startsWith("ao")) label else label.replaceFirstChar { it.uppercase() }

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
