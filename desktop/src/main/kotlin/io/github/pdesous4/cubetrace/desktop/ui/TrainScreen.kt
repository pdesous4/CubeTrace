package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import java.awt.Desktop
import java.net.URI
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.pdesous4.cubetrace.core.cube.CrossSolver
import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.parseAlg
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.TrainerKind
import io.github.pdesous4.cubetrace.core.model.TrainerSettings
import io.github.pdesous4.cubetrace.core.time.formatTime
import io.github.pdesous4.cubetrace.core.timer.TimerState
import io.github.pdesous4.cubetrace.core.train.AlgCase
import io.github.pdesous4.cubetrace.core.train.CaseSet
import io.github.pdesous4.cubetrace.core.train.CaseShape
import io.github.pdesous4.cubetrace.core.train.CaseStats
import io.github.pdesous4.cubetrace.core.train.CaseStatus
import io.github.pdesous4.cubetrace.core.train.CaseTag
import io.github.pdesous4.cubetrace.core.train.Cases
import io.github.pdesous4.cubetrace.core.train.F2lSlot
import io.github.pdesous4.cubetrace.core.train.PracticeKeys
import io.github.pdesous4.cubetrace.desktop.AppState
import io.github.pdesous4.cubetrace.desktop.timer.TimerController
import io.github.pdesous4.cubetrace.desktop.trainer.TrainerState
import io.github.pdesous4.cubetrace.desktop.trainer.caseSet
import io.github.pdesous4.cubetrace.desktop.trainer.chosenAlg
import io.github.pdesous4.cubetrace.desktop.trainer.stateKey
import io.github.pdesous4.cubetrace.desktop.trainer.statusIn

private val LearningColor = Color(0xFFEDA100)
private val LearnedColor = Color(0xFF30A46C)

@Composable
private fun statusColor(status: CaseStatus): Color = when (status) {
    CaseStatus.NOT_LEARNED -> MaterialTheme.colorScheme.outline
    CaseStatus.LEARNING -> LearningColor
    CaseStatus.LEARNED -> LearnedColor
}

/** The Train screen (plan §5.15): cross, F2L, OLL and PLL trainers. */
@Composable
fun TrainScreen(state: AppState) {
    val trainer = state.trainer
    val settings by state.settings.collectAsState()
    val t = settings.trainer
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SingleChoiceSegmentedButtonRow {
                val kinds = listOf(TrainerKind.CROSS to "Cross", TrainerKind.F2L to "F2L", TrainerKind.OLL to "OLL", TrainerKind.PLL to "PLL")
                kinds.forEachIndexed { i, (kind, label) ->
                    SegmentedButton(
                        selected = t.kind == kind,
                        onClick = { trainer.stop(); trainer.updateTrainer { it.copy(kind = kind) } },
                        shape = SegmentedButtonDefaults.itemShape(i, kinds.size),
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.weight(1f))
            if (trainer.practising != null) {
                OutlinedButton(onClick = trainer::stop) { Text(if (t.caseSet() != null) "Back to cases" else "Change options") }
            }
        }
        if (trainer.practising == t.kind) {
            Practice(state, t)
        } else {
            when (t.kind) {
                TrainerKind.CROSS -> CrossSetup(trainer, t)
                TrainerKind.F2L -> {
                    F2lModeRow(trainer, t)
                    if (t.f2lCases) CaseBrowser(trainer, CaseSet.F2L, t) else F2lRandomSetup(trainer, t)
                }
                TrainerKind.OLL -> CaseBrowser(trainer, CaseSet.OLL, t)
                TrainerKind.PLL -> CaseBrowser(trainer, CaseSet.PLL, t)
            }
        }
        if (t.kind != TrainerKind.CROSS) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Algorithms from", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { runCatching { Desktop.getDesktop().browse(URI("https://speedcube.quest/")) } }) {
                    Text("speedcube.quest", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

// ---- case browser -------------------------------------------------------------------------

@Composable
private fun CaseBrowser(trainer: TrainerState, set: CaseSet, t: TrainerSettings) {
    val states by trainer.caseStates.collectAsState()
    val stats by trainer.caseStats.collectAsState()
    var filter by remember(set) { mutableStateOf<CaseStatus?>(null) }
    var editing by remember { mutableStateOf<AlgCase?>(null) }
    // F2L: the slot the cards show (diagram, algs, stats, status); status and alg are per slot.
    var slot by remember(set) { mutableStateOf(F2lSlot.entries.firstOrNull { it in t.f2lSlots } ?: F2lSlot.FR) }
    val f2l = set == CaseSet.F2L
    val all = Cases.of(set)
    fun statusOf(c: AlgCase, s: F2lSlot = slot) = statusIn(states, c, s)
    val shown = all.filter { filter == null || statusOf(it) == filter }
    val selected = all.filter { it.key in t.selected }
    // The slots practice uses; "Train in progress" counts and drills each case in each of them.
    val practiceSlots = if (f2l) F2lSlot.entries.filter { it in t.f2lSlots }.ifEmpty { listOf(F2lSlot.FR) } else listOf(F2lSlot.FR)
    fun withStatus(statuses: Set<CaseStatus>) = all.filter { c -> practiceSlots.any { statusOf(c, it) in statuses } }
    fun countWith(statuses: Set<CaseStatus>) = all.sumOf { c -> practiceSlots.count { statusOf(c, it) in statuses } }

    // Header: progress, filters, selection and the train buttons.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (f2l) "${set.label} · ${slot.label}" else set.label, style = MaterialTheme.typography.titleLarge)
            val counts = CaseStatus.entries.associateWith { s -> all.count { statusOf(it) == s } }
            CaseStatus.entries.reversed().forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor(s)))
                    Text("${counts[s]} ${s.label.lowercase()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.weight(1f))
            CrossColorPicker(t.crossColor) { c -> trainer.updateTrainer { it.copy(crossColor = c) } }
        }
        if (set == CaseSet.F2L) SlotRow(trainer, t, slot) { slot = it }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == null, { filter = null }, label = { Text("All ${all.size}") })
            CaseStatus.entries.forEach { s -> FilterChip(filter == s, { filter = if (filter == s) null else s }, label = { Text(s.label) }) }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { trainer.select(shown.map { it.key }, true) }) { Text("Select shown") }
            TextButton(onClick = { trainer.select(all.map { it.key }, false) }, enabled = selected.isNotEmpty()) { Text("Clear") }
            if (selected.isNotEmpty()) {
                BulkStatusButton(selected.size, if (f2l) slot else null) { s, allSlots ->
                    val slots = if (allSlots) F2lSlot.entries else listOf(slot)
                    trainer.setStatuses(selected.flatMap { c -> slots.map { stateKey(c, it) } }, s)
                }
            }
        }
        // Practice: how cases are picked, and the train buttons.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Switch(t.weighted, { on -> trainer.updateTrainer { it.copy(weighted = on) } })
                Text("Weak cases more often")
            }
            Spacer(Modifier.weight(1f))
            // For F2L these count each case once per practice slot, and skip the slots where it has another status.
            val inProgress = setOf(CaseStatus.LEARNING)
            val known = setOf(CaseStatus.LEARNING, CaseStatus.LEARNED)
            val nProgress = countWith(inProgress)
            OutlinedButton(
                onClick = { trainer.train(set, withStatus(inProgress).map { it.key }, inProgress) },
                enabled = nProgress > 0,
            ) { Text("Train in progress ($nProgress)") }
            val nKnown = countWith(known)
            OutlinedButton(
                onClick = { trainer.train(set, withStatus(known).map { it.key }, known) },
                enabled = nKnown > 0,
            ) { Text("Train in progress + learned ($nKnown)") }
            // Cases (F2L: in each practice slot) with no solves yet; hidden once every one has some.
            fun practiceKey(c: AlgCase, s: F2lSlot) = if (f2l) CaseTag.slotKey(c.key, s) else c.key
            fun untrainedIn(c: AlgCase) = practiceSlots.count { PracticeKeys.isUntrained(practiceKey(c, it), stats) }
            val nUntrained = all.sumOf(::untrainedIn)
            if (nUntrained > 0) {
                OutlinedButton(onClick = { trainer.train(set, all.filter { untrainedIn(it) > 0 }.map { it.key }, untrained = true) }) {
                    Text("Train untrained ($nUntrained)")
                }
            }
            Button(onClick = { trainer.train(set, selected.map { it.key }) }) {
                Text(if (selected.isEmpty()) "Train all ${all.size}" else "Train ${selected.size} selected")
            }
        }
    }

    LazyVerticalGrid(
        GridCells.Adaptive(184.dp),
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for ((group, cases) in Cases.groups(set)) {
            val visible = cases.filter { it in shown }
            if (visible.isEmpty()) continue
            item(span = { GridItemSpan(maxLineSpan) }, key = "group:$group") {
                val allOn = visible.all { it.key in t.selected }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Checkbox(allOn, { on -> trainer.select(visible.map { it.key }, on) })
                    Text(group, style = MaterialTheme.typography.titleMedium)
                    Text("  ${visible.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(visible, key = { it.key }) { case ->
                CaseCard(
                    case = case,
                    slot = slot,
                    status = statusOf(case),
                    slotStatuses = if (f2l) F2lSlot.entries.associateWith { statusOf(case, it) } else null,
                    alg = chosenAlg(states, case, slot),
                    selected = case.key in t.selected,
                    stats = stats[if (f2l) CaseTag.slotKey(case.key, slot) else case.key],
                    crossColor = t.crossColor,
                    onToggle = { trainer.select(listOf(case.key), case.key !in t.selected) },
                    onStatus = { trainer.setStatus(stateKey(case, slot), it) },
                    onEditAlg = { editing = case },
                )
            }
        }
    }

    editing?.let { case ->
        AlgDialog(case, slot, chosenAlg(states, case, slot), onSave = { trainer.setAlg(case, it, slot) }, onDismiss = { editing = null })
    }
}

/** F2L: the slot the cards show, and the slots practice puts the pair in. */
@Composable
private fun SlotRow(trainer: TrainerState, t: TrainerSettings, shown: F2lSlot, onShow: (F2lSlot) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Show slot", color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow {
            F2lSlot.entries.forEachIndexed { i, s ->
                SegmentedButton(
                    selected = shown == s,
                    onClick = { onShow(s) },
                    shape = SegmentedButtonDefaults.itemShape(i, F2lSlot.entries.size),
                ) { Text(s.name) }
            }
        }
        Text(shown.label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(88.dp))
        Spacer(Modifier.width(16.dp))
        Text("Train in", color = MaterialTheme.colorScheme.onSurfaceVariant)
        F2lSlot.entries.forEach { s ->
            val on = s in t.f2lSlots
            FilterChip(
                on,
                // At least one slot stays on.
                { trainer.updateTrainer { it.copy(f2lSlots = if (on && it.f2lSlots.size > 1) it.f2lSlots - s else it.f2lSlots + s) } },
                label = { Text(s.name) },
            )
        }
        TextButton(onClick = { trainer.updateTrainer { it.copy(f2lSlots = F2lSlot.entries.toSet()) } }) { Text("All four") }
    }
}

@Composable
private fun CaseCard(
    case: AlgCase,
    slot: F2lSlot,
    status: CaseStatus,
    /** F2L: the status in every slot, shown as a row of dots; null otherwise. */
    slotStatuses: Map<F2lSlot, CaseStatus>?,
    alg: String,
    selected: Boolean,
    stats: CaseStats?,
    crossColor: Face,
    onToggle: () -> Unit,
    onStatus: (CaseStatus) -> Unit,
    onEditAlg: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant),
        tonalElevation = if (selected) 2.dp else 0.dp,
        modifier = Modifier.clickable(onClick = onToggle),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(case.name, fontWeight = FontWeight.Medium)
                case.nickname?.let { Text("  $it", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                if (case.set == CaseSet.F2L) Text("  ${slot.name}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Checkbox(selected, { onToggle() }, Modifier.size(20.dp))
            }
            if (slotStatuses != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    slotStatuses.forEach { (s, st) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor(st)))
                            Text(
                                " ${s.name}", style = MaterialTheme.typography.labelSmall,
                                color = if (s == slot) colors.onSurface else colors.onSurfaceVariant,
                                fontWeight = if (s == slot) FontWeight.Bold else null,
                            )
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CaseDiagram(case, crossColor, 108.dp, slot = slot, alg = alg) }
            Text(
                if (alg.isEmpty()) "No site alg for this slot. Tap to add your own." else alg,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (alg.isEmpty()) colors.onSurfaceVariant else colors.onSurface,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onEditAlg).height(42.dp),
            )
            val algs = case.algs(slot)
            val others = algs.size - (if (alg in algs) 1 else 0)
            if (others > 0) {
                Text(
                    "$others other alg${if (others == 1) "" else "s"} ›", style = MaterialTheme.typography.labelSmall,
                    color = colors.primary, modifier = Modifier.clickable(onClick = onEditAlg),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPicker(status, onStatus)
                Spacer(Modifier.weight(1f))
                if (stats != null && stats.recentMeanMs != null) {
                    Text(formatTime(stats.recentMeanMs, 2), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** Sets the status of every ticked case at once; for F2L in the shown [slot] or in all four (the second flag). */
@Composable
private fun BulkStatusButton(count: Int, slot: F2lSlot?, onPick: (CaseStatus, Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("Set $count selected to  ▾") }
        DropdownMenu(open, { open = false }) {
            for (allSlots in if (slot == null) listOf(false) else listOf(false, true)) {
                if (slot != null) {
                    Text(
                        if (allSlots) "In all four slots" else "In the ${slot.label.lowercase()} slot",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                CaseStatus.entries.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(s.label) },
                        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor(s))) },
                        onClick = { onPick(s, allSlots); open = false },
                    )
                }
            }
        }
    }
}

/** A coloured pill with the status; click to pick another. */
@Composable
private fun StatusPicker(status: CaseStatus, onPick: (CaseStatus) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = CircleShape,
            border = BorderStroke(1.dp, statusColor(status)),
            color = if (status == CaseStatus.NOT_LEARNED) Color.Transparent else statusColor(status).copy(alpha = 0.18f),
            modifier = Modifier.clickable { open = true },
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor(status)))
                Text("  ${status.label}  ▾", style = MaterialTheme.typography.labelMedium)
            }
        }
        DropdownMenu(open, { open = false }) {
            CaseStatus.entries.forEach { s ->
                DropdownMenuItem(
                    text = { Text(s.label) },
                    leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor(s))) },
                    onClick = { onPick(s); open = false },
                )
            }
        }
    }
}

/**
 * Pick one of the case's algs or type your own; your own is checked against the case. F2L cases
 * do this per [slot]. With [startCustom] the dialog opens on "Your own" with that text: the
 * current alg to edit it, or empty to add one.
 */
@Composable
private fun AlgDialog(
    case: AlgCase, slot: F2lSlot, current: String, onSave: (String) -> Unit, onDismiss: () -> Unit,
    startCustom: String? = null,
) {
    val algs = case.algs(slot)
    val f2l = case.set == CaseSet.F2L
    val own = startCustom != null || current !in algs
    var choice by remember { mutableStateOf(if (own) null else current) }
    var custom by remember { mutableStateOf(startCustom ?: if (current !in algs) current else "") }
    val customOk = custom.isNotBlank() && remember(custom) { CaseShape.solves(case, custom, slot) }
    val what = if (f2l) "${case.name} in the ${slot.label.lowercase()} slot" else case.name
    val heading = when (startCustom) { null -> "alg"; "" -> "· add your alg"; else -> "· edit your alg" }
    // Editing or adding: the text box takes the keys straight away.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (startCustom != null) focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (f2l) "${case.name} $heading · ${slot.label}" else "${case.name} $heading") },
        text = {
            Column(Modifier.widthIn(min = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                algs.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { choice = a }) {
                        RadioButton(choice == a, { choice = a })
                        Text(a, fontFamily = FontFamily.Monospace)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(choice == null, { choice = null })
                    OutlinedTextField(
                        custom, { custom = it; choice = null },
                        label = { Text("Your own") }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                    )
                }
                if (choice == null && custom.isNotBlank() && !customOk) {
                    Text("That doesn't solve $what (from any U turn).", color = MaterialTheme.colorScheme.error)
                }
                Text(
                    "Wide moves (r, Rw), slices (M, E, S) and rotations (x, y, z) are fine.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(choice ?: custom.trim()); onDismiss() },
                enabled = choice != null || customOk,
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---- cross and F2L options ------------------------------------------------------------------

@Composable
private fun CrossColorPicker(color: Face, onPick: (Face) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            ColorDot(color)
            Text("  ${COLOR_NAMES.getValue(color)} cross on the bottom ▾")
        }
        DropdownMenu(open, { open = false }) {
            COLOR_NAMES.forEach { (face, name) ->
                DropdownMenuItem(text = { Text(name) }, leadingIcon = { ColorDot(face) }, onClick = { onPick(face); open = false })
            }
        }
    }
}

@Composable
private fun F2lModeRow(trainer: TrainerState, t: TrainerSettings) {
    SingleChoiceSegmentedButtonRow(Modifier.width(420.dp)) {
        listOf(false to "Random state", true to "Single pairs").forEachIndexed { i, (cases, label) ->
            SegmentedButton(
                selected = t.f2lCases == cases,
                onClick = { trainer.updateTrainer { it.copy(f2lCases = cases) } },
                shape = SegmentedButtonDefaults.itemShape(i, 2),
            ) { Text(label) }
        }
    }
}

@Composable
private fun F2lRandomSetup(trainer: TrainerState, t: TrainerSettings) {
    Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Scrambles leave only the cross solved; the four pairs and the last layer are random, as in a real solve. " +
                "Times go into your F2L sessions (pairs only, the cross isn't timed).",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CrossColorPicker(t.crossColor) { c -> trainer.updateTrainer { it.copy(crossColor = c) } }
        Button(onClick = trainer::start) { Text("Start practice") }
    }
}

private enum class LengthMode(val label: String) { RANDOM("Random"), EXACTLY("Exactly"), RANGE("Range") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CrossSetup(trainer: TrainerState, t: TrainerSettings) {
    val mode = when {
        t.crossMin == 1 && t.crossMax == CrossSolver.MAX_LENGTH -> LengthMode.RANDOM
        t.crossMin == t.crossMax -> LengthMode.EXACTLY
        else -> LengthMode.RANGE
    }
    Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Scrambles are random-state, filtered by how many moves the best cross takes. After each solve you see an optimal cross to compare with yours.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Cross colour", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            COLOR_NAMES.forEach { (face, name) ->
                val on = face in t.crossColors
                FilterChip(
                    on,
                    { trainer.updateTrainer { s -> s.copy(crossColors = if (on && s.crossColors.size > 1) s.crossColors - face else s.crossColors + face) } },
                    label = { Text(name) },
                    leadingIcon = { ColorDot(face) },
                )
            }
            TextButton(onClick = { trainer.updateTrainer { it.copy(crossColors = Face.entries.toSet()) } }) { Text("Colour neutral (all)") }
        }
        if (t.crossColors.size > 1) {
            Text(
                "Colour neutral: the length counts the best of the chosen colours, so long crosses get rare (8 moves on every colour almost never happens).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text("Moves", style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow {
            LengthMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = {
                        trainer.updateTrainer {
                            when (m) {
                                LengthMode.RANDOM -> it.copy(crossMin = 1, crossMax = CrossSolver.MAX_LENGTH)
                                LengthMode.EXACTLY -> { val n = if (mode == LengthMode.RANDOM) 6 else it.crossMin; it.copy(crossMin = n, crossMax = n) }
                                LengthMode.RANGE -> if (mode == LengthMode.RANGE) it else it.copy(crossMin = 4, crossMax = 6)
                            }
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, LengthMode.entries.size),
                ) { Text(m.label) }
            }
        }
        when (mode) {
            LengthMode.RANDOM -> Text("Any cross, as random scrambles give them (mostly 5–7 moves).", color = MaterialTheme.colorScheme.onSurfaceVariant)
            LengthMode.EXACTLY -> LengthChips("Exactly", t.crossMin) { n -> trainer.updateTrainer { it.copy(crossMin = n, crossMax = n) } }
            LengthMode.RANGE -> {
                LengthChips("From", t.crossMin) { n -> trainer.updateTrainer { it.copy(crossMin = n, crossMax = maxOf(n, it.crossMax)) } }
                LengthChips("To", t.crossMax) { n -> trainer.updateTrainer { it.copy(crossMax = n, crossMin = minOf(n, it.crossMin)) } }
                Text("Each length in the range comes up equally often.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Button(onClick = trainer::start) { Text("Start practice") }
    }
}

@Composable
private fun LengthChips(label: String, value: Int, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.width(64.dp))
        for (n in 1..CrossSolver.MAX_LENGTH) FilterChip(value == n, { onPick(n) }, label = { Text("$n") })
    }
}

// ---- practice --------------------------------------------------------------------------------

@Composable
private fun Practice(state: AppState, t: TrainerSettings) {
    val timer = state.timer
    val trainer = state.trainer
    val settings by state.settings.collectAsState()
    val rounds by state.rounds.collectAsState()
    LaunchedEffect(Unit) { while (true) withFrameNanos { timer.onFrame(System.nanoTime()) } }
    val active = timer.state.let { it !is TimerState.Idle && it !is TimerState.Stopped }
    val set = t.caseSet()

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!active) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(practiceLabel(trainer, t), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = trainer::newScramble) { Text("New scramble") }
                }
                ScrambleBar(timer)
                Text(
                    "Scramble with ${COLOR_NAMES.getValue(Face.U).lowercase()} on top and ${COLOR_NAMES.getValue(Face.F).lowercase()} in front, " +
                        "then hold it ${holdHint(t)}.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TimeDisplay(timer, settings.decimals, settings.hideTime(SolveMode.PRACTICE))
                    if (!active) {
                        SolveActions(timer, SolveMode.PRACTICE, rounds, settings.decimals)
                        val last = timer.lastSolve
                        if (last == null) {
                            Text("Hold space until the time turns green, then release to start", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Recap(trainer, timer, last.trainingCase, last.scramble, t, settings.decimals)
                        }
                        if (t.kind == TrainerKind.CROSS) CrossPeek(timer.scramble?.text, t)
                    }
                }
            }
        }
        if (!active) {
            Surface(Modifier.width(300.dp).fillMaxHeight(), tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (set != null) CaseTable(trainer, set, t, settings.decimals) else KindStats(trainer, t, settings.decimals)
                }
            }
        }
    }
}

private fun practiceLabel(trainer: TrainerState, t: TrainerSettings): String {
    val set = t.caseSet()
    return when {
        set != null -> {
            val n = trainer.pool(set, t).size
            val slots = if (set == CaseSet.F2L) " · " + F2lSlot.entries.filter { it in t.f2lSlots }.joinToString(", ") { it.name } else ""
            val only = if (t.statuses.isEmpty()) "" else " · " + CaseStatus.entries.filter { it in t.statuses }.joinToString(" + ") { it.label.lowercase() } + " only"
            val untrained = if (t.untrained) " · untrained first" else ""
            "${set.label} · $n case${if (n == 1) "" else "s"}$slots$only$untrained" + if (t.weighted && n > 1) " · weak cases more often" else ""
        }
        t.kind == TrainerKind.CROSS -> {
            val len = when {
                t.crossMin == 1 && t.crossMax == CrossSolver.MAX_LENGTH -> "any length"
                t.crossMin == t.crossMax -> "${t.crossMin} moves"
                else -> "${t.crossMin}–${t.crossMax} moves"
            }
            val colors = if (t.crossColors.size == 6) "colour neutral" else t.crossColors.joinToString("/") { COLOR_NAMES.getValue(it).lowercase() }
            "Cross · $len · $colors"
        }
        else -> "F2L · random state"
    }
}

private fun holdHint(t: TrainerSettings): String =
    if (t.kind == TrainerKind.CROSS) "however you like to solve the cross"
    else "with the ${COLOR_NAMES.getValue(t.crossColor).lowercase()} cross on the bottom"

/** Which alg dialog the recap has open. */
private enum class RecapDialog { PICK, EDIT, ADD }

/**
 * After a solve: the case with its diagram, your alg (edit it, add your own, or use another one
 * in its place), your status and stats for the case; or the optimal cross.
 */
@Composable
private fun Recap(trainer: TrainerState, timer: TimerController, caseKey: String?, scramble: String, t: TrainerSettings, decimals: Int) {
    if (caseKey == null) return
    if (caseKey.startsWith("cross:")) {
        CrossSolutions(scramble, t.crossColors, "Optimal cross")
        return
    }
    val (key, tagSlot) = CaseTag.parse(caseKey)
    val case = Cases.byKey(key) ?: return
    val slot = tagSlot ?: F2lSlot.FR
    val states by trainer.caseStates.collectAsState()
    val allStats by trainer.caseStats.collectAsState()
    val stats = allStats[if (case.set == CaseSet.F2L) CaseTag.slotKey(case.key, slot) else case.key]
    val status = statusIn(states, case, slot)
    val colors = MaterialTheme.colorScheme
    var dialog by remember(caseKey) { mutableStateOf<RecapDialog?>(null) }
    val mine = chosenAlg(states, case, slot)
    val algs = case.algs(slot)
    val others = algs.filter { it != mine }
    val small = PaddingValues(horizontal = 8.dp, vertical = 0.dp)

    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CaseDiagram(case, t.crossColor, 88.dp, slot = slot, alg = mine)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("That was ${case.name}", fontWeight = FontWeight.Medium)
                    case.nickname?.let { Text("  $it", color = colors.onSurfaceVariant) }
                    if (tagSlot != null) Text("  ${slot.label} slot", color = colors.onSurfaceVariant)
                }
                Text(if (mine in algs) "Your alg" else "Your alg (your own)", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text(mine, fontFamily = FontFamily.Monospace)
                others.take(3).forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("or  $a", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        TextButton(onClick = { trainer.setAlg(case, a, slot) }, contentPadding = small, modifier = Modifier.height(28.dp)) { Text("Use") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { dialog = RecapDialog.EDIT }, contentPadding = small) { Text("Edit alg") }
                    TextButton(onClick = { dialog = RecapDialog.ADD }, contentPadding = small) { Text("Add alg") }
                    if (others.size > 3) TextButton(onClick = { dialog = RecapDialog.PICK }, contentPadding = small) { Text("All ${algs.size} algs…") }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatusPicker(status) { trainer.setStatus(stateKey(case, slot), it) }
                    Text(progressText(stats, decimals), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }

    dialog?.let { d ->
        // The dialog shares the window's key handler, so typing a space must not start the timer.
        DisposableEffect(Unit) {
            timer.keysEnabled = false
            onDispose { timer.keysEnabled = true }
        }
        AlgDialog(
            case, slot, mine,
            onSave = { trainer.setAlg(case, it, slot) },
            onDismiss = { dialog = null },
            startCustom = when (d) { RecapDialog.PICK -> null; RecapDialog.EDIT -> mine; RecapDialog.ADD -> "" },
        )
    }
}

/** "12 solves · recent 1.84 (0.12 faster) · best 1.10" for a case's stats. */
private fun progressText(stats: CaseStats?, decimals: Int): String {
    if (stats == null || stats.count == 0) return "First solve of this case"
    val parts = mutableListOf("${stats.count} solve${if (stats.count == 1) "" else "s"}")
    stats.recentMeanMs?.let { mean ->
        val trend = stats.trendMs?.let { d -> " (${formatTime(kotlin.math.abs(d), decimals)} ${if (d < 0) "faster" else "slower"})" }.orEmpty()
        parts += "recent ${formatTime(mean, decimals)}$trend"
    }
    stats.bestMs?.let { parts += "best ${formatTime(it, decimals)}" }
    return parts.joinToString(" · ")
}

/** One colour's cross solutions, shortest first, as text with the grip rotation in front. */
private data class ColorSolutions(val color: Face, val optimal: Int, val solutions: List<String>)

/**
 * Crosses of [scramble]: an optimal one for the best of [colors], and on request every chosen
 * colour's alternatives up to two moves longer, grouped by length.
 */
@Composable
private fun CrossSolutions(scramble: String, colors: Set<Face>, title: String) {
    val byColor = remember(scramble, colors) {
        runCatching {
            val cube = Cube3.SOLVED.apply(parseAlg(scramble))
            COLOR_NAMES.keys.filter { it in colors }.map { c ->
                val grip = CrossSolver.gripFor(c).joinToString(" ")
                val list = CrossSolver.solutions(cube, c, extraMoves = 2, perLength = 4)
                    .map { moves -> listOf(grip, moves.joinToString(" ")).filter { it.isNotEmpty() }.joinToString(" ") }
                ColorSolutions(c, CrossSolver.length(cube, c), list)
            }.sortedBy { it.optimal }
        }.getOrNull()
    } ?: return
    var more by remember(scramble) { mutableStateOf(false) }
    val best = byColor.first().optimal
    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp) {
        Column(Modifier.padding(12.dp).widthIn(min = 320.dp, max = 860.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$title: $best move${if (best == 1) "" else "s"}", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                TextButton(onClick = { more = !more }) { Text(if (more) "Fewer" else "More solutions") }
            }
            if (!more) {
                byColor.filter { it.optimal == best }.forEach { cs ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(cs.color)
                        Text("  ${cs.solutions.first()}", fontFamily = FontFamily.Monospace)
                    }
                }
            } else {
                // One column per colour, side by side; each scrolls on its own.
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    byColor.forEach { cs ->
                        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                ColorDot(cs.color)
                                Text("  ${COLOR_NAMES.getValue(cs.color)} · best ${cs.optimal}", fontWeight = FontWeight.Medium)
                            }
                            cs.solutions.groupBy { it.split(" ").count { t -> t.first() !in "xyz" } }.forEach { (n, list) ->
                                Row(Modifier.padding(top = 2.dp)) {
                                    Text("$n", Modifier.width(22.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
                                    Column { list.forEach { Text(it, fontFamily = FontFamily.Monospace) } }
                                }
                            }
                        }
                    }
                }
                Text(
                    "Up to two moves longer than optimal, easiest first (fewer B and D turns).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Before solving: the optimal cross for the scramble on screen, hidden until asked for. */
@Composable
private fun CrossPeek(scramble: String?, t: TrainerSettings) {
    if (scramble == null) return
    var shown by remember(scramble) { mutableStateOf(false) }
    if (shown) CrossSolutions(scramble, t.crossColors, "This scramble")
    else TextButton(onClick = { shown = true }) { Text("Show this scramble's optimal cross") }
}

/** One row of the case table: a case, and for F2L the slot. [key] is the stats key. */
private data class CaseRow(val key: String, val case: AlgCase, val slot: F2lSlot?)

/**
 * Per-case results of the practice pool, weakest (slowest recent mean) first; unseen cases last.
 * F2L has a row per case and practised slot.
 */
@Composable
private fun CaseTable(trainer: TrainerState, set: CaseSet, t: TrainerSettings, decimals: Int) {
    val stats by trainer.caseStats.collectAsState()
    val states by trainer.caseStates.collectAsState()
    val pool = remember(t.selected, t.f2lSlots, t.statuses, states, set) {
        trainer.practiceKeys(set, t, states).mapNotNull { k -> CaseTag.parse(k).let { (key, slot) -> Cases.byKey(key)?.let { CaseRow(k, it, slot) } } }
    }
    val rows = remember(pool, stats) {
        pool.sortedWith(compareBy<CaseRow> { stats[it.key]?.recentMeanMs == null }.thenByDescending { stats[it.key]?.recentMeanMs ?: 0.0 })
    }
    Text("Cases, weakest first", style = MaterialTheme.typography.titleMedium)
    Row {
        Text("Case", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
        Text("n", Modifier.width(32.dp), style = MaterialTheme.typography.labelMedium)
        Text("Last 12", Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium)
        Text("Best", Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium)
    }
    HorizontalDivider()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(rows, key = { it.key }) { row ->
            val s = stats[row.key]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor(statusIn(states, row.case, row.slot ?: F2lSlot.FR))))
                Text("  ${row.case.name}" + (row.slot?.let { " · ${it.name}" } ?: ""), Modifier.weight(1f), maxLines = 1)
                Text("${s?.count ?: 0}", Modifier.width(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatTime(s?.recentMeanMs, decimals), Modifier.width(64.dp), fontFamily = FontFamily.Monospace)
                Text(formatTime(s?.bestMs, decimals), Modifier.width(56.dp), fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Cross: results per optimal length. Random-state F2L: count, recent mean and best. */
@Composable
private fun KindStats(trainer: TrainerState, t: TrainerSettings, decimals: Int) {
    val solves by trainer.solves.collectAsState()
    val stats by trainer.caseStats.collectAsState()
    if (t.kind == TrainerKind.CROSS) {
        Text("By cross length", style = MaterialTheme.typography.titleMedium)
        Row {
            Text("Moves", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            Text("n", Modifier.width(40.dp), style = MaterialTheme.typography.labelMedium)
            Text("Last 12", Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium)
            Text("Best", Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium)
        }
        HorizontalDivider()
        for (n in 1..CrossSolver.MAX_LENGTH) {
            val s = stats["cross:$n"] ?: continue
            Row {
                Text("$n", Modifier.weight(1f))
                Text("${s.count}", Modifier.width(40.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatTime(s.recentMeanMs, decimals), Modifier.width(64.dp), fontFamily = FontFamily.Monospace)
                Text(formatTime(s.bestMs, decimals), Modifier.width(56.dp), fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (stats.keys.none { it.startsWith("cross:") }) Text("No cross solves yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        val timed = solves.filter { !it.isDnf }.map { it.countedMs(decimals) }
        Text("F2L", style = MaterialTheme.typography.titleMedium)
        StatRow("Solves", "${solves.size}")
        StatRow("Mean of last 12", formatTime(timed.takeLast(12).takeIf { it.isNotEmpty() }?.average(), decimals))
        StatRow("Best", formatTime(timed.minOrNull(), decimals))
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = FontFamily.Monospace)
    }
}
