package io.github.pdesous4.cubetrace.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import io.github.pdesous4.cubetrace.core.timer.TimerState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.SplitInput
import io.github.pdesous4.cubetrace.core.model.sessionGroupKey
import io.github.pdesous4.cubetrace.core.repo.SessionInfo
import io.github.pdesous4.cubetrace.desktop.AppState
import io.github.pdesous4.cubetrace.desktop.EVENTS
import io.github.pdesous4.cubetrace.desktop.Screen
import io.github.pdesous4.cubetrace.desktop.allLabel
import io.github.pdesous4.cubetrace.desktop.eventName

@Composable
fun AppShell(state: AppState) {
    val settings by state.settings.collectAsState()
    val screen = state.screen

    CubeTraceTheme(settings.theme) {
        Surface(Modifier.fillMaxSize().stopTimerOnClick(state), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                TopBar(state)
                HorizontalDivider()
                Row(Modifier.fillMaxSize()) {
                    if (screen != Screen.SETTINGS && screen != Screen.TRAIN) {
                        SessionSidebar(state)
                        VerticalDivider()
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().padding(24.dp)) {
                        when (screen) {
                            Screen.TIMER -> TimerScreen(state)
                            Screen.TRAIN -> TrainScreen(state)
                            Screen.SOLVES -> SolvesScreen(state)
                            Screen.STATS -> StatsScreen(state)
                            Screen.CHARTS -> ChartsScreen(state)
                            Screen.JOURNAL -> JournalScreen(state)
                            Screen.DATA -> DataScreen(state)
                            Screen.SETTINGS -> SettingsScreen(
                                settings, state::updateSettings, onAddSample = { state.addSampleSession(); state.screen = Screen.STATS },
                                calibration = state.audioCalibration,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * While a solve is running, a click anywhere stops it (like any key) and is swallowed, so it
 * can't also switch tabs, sessions or modes, which would throw the running solve away.
 */
private fun Modifier.stopTimerOnClick(state: AppState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            // Initial pass: this sees the press before the buttons underneath do.
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press && state.timer.state is TimerState.Running) {
                state.timer.stopRunning(System.nanoTime())
                event.changes.forEach { it.consume() }
            }
        }
    }
}

private fun AppState.go(to: Screen) {
    timer.cancel()
    if (to != Screen.TRAIN) trainer.stop() // practice records into a training session; leaving ends it
    screen = to
}

@Composable
private fun TopBar(state: AppState) {
    val settings by state.settings.collectAsState()
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("CubeTrace", fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 20.dp))
        Screen.entries.filter { it != Screen.SETTINGS }.forEach { s -> Tab(s.label, state.screen == s) { state.go(s) } }
        Spacer(Modifier.weight(1f))
        // Training is always practice, so the mode toggle would only mislead there.
        if (state.screen != Screen.TRAIN) SingleChoiceSegmentedButtonRow(Modifier.height(36.dp)) {
            SolveMode.entries.forEachIndexed { i, mode ->
                SegmentedButton(
                    selected = settings.currentMode == mode,
                    onClick = { state.setMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, SolveMode.entries.size),
                ) { Text(if (mode == SolveMode.PRACTICE) "Practice" else "Comp") }
            }
        }
        IconButton(
            onClick = { state.go(if (state.screen == Screen.SETTINGS) Screen.TIMER else Screen.SETTINGS) },
            modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = "Settings" },
        ) {
            Text(
                "⚙",
                style = MaterialTheme.typography.titleLarge,
                color = if (state.screen == Screen.SETTINGS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A top-bar tab: label with an underline when selected. */
@Composable
private fun Tab(label: String, selected: Boolean, onClick: () -> Unit) {
    val underline = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxHeight()
            .drawBehind {
                if (selected) drawRect(underline, topLeft = Offset(0f, size.height - 2.dp.toPx()), size = Size(size.width, 2.dp.toPx()))
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The splits picker's "Custom…" choice. */
private const val CUSTOM = "Custom"

/** Sessions with the same event and category, in display order. */
private data class SessionGroup(val label: String, val sessions: List<SessionInfo>)

private fun groupSessions(sessions: List<SessionInfo>): List<SessionGroup> =
    sessions.groupBy { it.event to it.category }.values.map { list ->
        val first = list.first()
        val label = if (first.category == Categories.FULL) eventName(first.event)
        else "${eventName(first.event)} · ${Categories.name(first.category)}"
        SessionGroup(label, list)
    }

/**
 * Always-visible session list, grouped by event and category. Clicking a session selects it for
 * the timer and the stats; on the stats screens an "All ..." row combines a group of 2 or more.
 */
@Composable
private fun SessionSidebar(state: AppState) {
    val sessions by state.sessions.collectAsState()
    val current by state.currentSession.collectAsState()
    val counts by state.sessionCounts.collectAsState()
    val view by state.statsView.collectAsState()
    val settings by state.settings.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SessionInfo?>(null) }
    var deleting by remember { mutableStateOf<SessionInfo?>(null) }

    val combined = state.screen.showsStatsScope && view?.combined == true

    Column(Modifier.width(240.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("SESSIONS", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { state.timer.cancel(); creating = true }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("+ New") }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
            groupSessions(sessions).forEach { group ->
                val first = group.sessions.first()
                val groupKey = sessionGroupKey(first.event, first.category)
                val collapsed = groupKey in settings.collapsedGroups
                item(key = "header-$groupKey") {
                    GroupHeader(
                        label = group.label,
                        collapsed = collapsed,
                        hasCurrent = group.sessions.any { it.id == current?.id },
                        count = group.sessions.sumOf { counts[it.id] ?: 0 },
                        onToggle = { state.toggleGroup(groupKey) },
                    )
                }
                if (collapsed) return@forEach
                if (state.screen.showsStatsScope && group.sessions.size > 1) {
                    item(key = "all-${first.event}-${first.category}") {
                        val inGroup = current?.let { it.event == first.event && it.category == first.category } == true
                        SidebarRow(
                            label = allLabel(first),
                            count = group.sessions.sumOf { counts[it.id] ?: 0 },
                            selected = combined && inGroup,
                            italic = true,
                            onClick = { state.selectGroup(first) },
                        )
                    }
                }
                items(group.sessions, key = { it.id }) { s ->
                    val index = group.sessions.indexOf(s)
                    SidebarRow(
                        label = s.name,
                        count = counts[s.id] ?: 0,
                        selected = s.id == current?.id && !combined,
                        onClick = { state.selectSession(s.id) },
                    ) { close ->
                        DropdownMenuItem(text = { Text("Edit…") }, onClick = { close(); state.timer.cancel(); editing = s })
                        DropdownMenuItem(text = { Text("Move up") }, enabled = index > 0, onClick = { close(); state.moveSessionInGroup(s.id, -1) })
                        DropdownMenuItem(text = { Text("Move down") }, enabled = index < group.sessions.lastIndex, onClick = { close(); state.moveSessionInGroup(s.id, 1) })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Delete…") }, enabled = sessions.size > 1, onClick = { close(); deleting = s })
                    }
                }
            }
        }
        state.recentlyDeleted?.let { d ->
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Deleted “${d.name}”", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { state.restoreSession(d.id, select = true) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Undo") }
                TextButton(
                    onClick = { state.recentlyDeleted = null },
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.semantics { contentDescription = "Dismiss" },
                ) { Text("✕") }
            }
        }
    }

    if (creating) SessionDialog(state, "New session", "Create", null, onDismiss = { creating = false }) { name, event, category, phases, input ->
        state.createSession(name, event, category, phases, input)
        creating = false
    }
    editing?.let { s ->
        SessionDialog(state, "Edit session", "Save", s, onDismiss = { editing = null }) { name, event, category, phases, input ->
            state.editSession(s.id, name, event, category, phases, input)
            editing = null
        }
    }
    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${s.name}”?") },
            text = { Text("The session and its solves will be hidden. You can restore it later from Import / export → Deleted sessions.") },
            confirmButton = { TextButton(onClick = { state.deleteSession(s.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

/**
 * A sidebar group's header: click to collapse or expand it. Collapsed, it shows the group's solve
 * count, and its label is highlighted when the current session is hidden inside.
 */
@Composable
private fun GroupHeader(label: String, collapsed: Boolean, hasCurrent: Boolean, count: Int, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(6.dp))
            .clickable(onClickLabel = if (collapsed) "Expand group" else "Collapse group", onClick = onToggle)
            .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (collapsed) "▸" else "▾", Modifier.width(16.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Text(
            label,
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            color = if (collapsed && hasCurrent) colors.primary else colors.onSurfaceVariant,
            fontWeight = if (collapsed && hasCurrent) FontWeight.SemiBold else null,
        )
        if (collapsed) Text("$count", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = colors.onSurfaceVariant)
    }
}

/** One sidebar entry. With [menu], a "⋯" button shows on hover or selection and opens it. */
@Composable
private fun SidebarRow(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    italic: Boolean = false,
    menu: (@Composable (close: () -> Unit) -> Unit)? = null,
) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.18f) else colors.surface.copy(alpha = 0f))
            .hoverable(hover)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else null,
        )
        Text("$count", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = colors.onSurfaceVariant)
        if (menu != null) {
            Box {
                val visible = hovered || selected || menuOpen
                Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = visible) { menuOpen = true }
                        .semantics { contentDescription = "Session options" },
                    contentAlignment = Alignment.Center,
                ) {
                    if (visible) Text("⋯", color = colors.onSurfaceVariant)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) { menu { menuOpen = false } }
            }
        } else {
            Spacer(Modifier.width(28.dp))
        }
    }
}

/** Creates a session, or edits [initial] when given. [onDone] receives the name, event, category and phases. */
@Composable
private fun SessionDialog(
    state: AppState, title: String, confirmLabel: String, initial: SessionInfo?,
    onDismiss: () -> Unit, onDone: (String, String, String, List<String>, SplitInput) -> Unit,
) {
    val sessions by state.sessions.collectAsState()
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var event by remember { mutableStateOf(initial?.event ?: "333") }
    var category by remember { mutableStateOf(initial?.category ?: Categories.FULL) }
    var eventsOpen by remember { mutableStateOf(false) }
    val initialPhases = initial?.phases.orEmpty()
    // Splits: off, a preset, or custom names typed as one comma-separated line.
    var preset by remember { mutableStateOf(if (initialPhases.isEmpty()) null else Phases.preset(initialPhases)?.name ?: CUSTOM) }
    var customText by remember { mutableStateOf(initialPhases.takeIf { Phases.preset(it) == null }.orEmpty().joinToString(", ")) }
    var splitsOpen by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf(initial?.splitInput ?: SplitInput.KEY) }
    var inputOpen by remember { mutableStateOf(false) }
    val phases = when (preset) {
        null -> emptyList()
        CUSTOM -> Phases.parse(customText)
        else -> Phases.PRESETS.first { it.name == preset }.phases
    }
    // The dialog shares the window's key handler, so typing a space must not start the timer.
    DisposableEffect(Unit) {
        state.timer.keysEnabled = false
        onDispose { state.timer.keysEnabled = true }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.width(380.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, placeholder = { Text(eventName(event)) }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Event", Modifier.width(80.dp))
                    Box {
                        TextButton(onClick = { eventsOpen = true }) { Text("${eventName(event)}  ▾") }
                        DropdownMenu(expanded = eventsOpen, onDismissRequest = { eventsOpen = false }) {
                            EVENTS.forEach { (code, label) ->
                                DropdownMenuItem(text = { Text(label) }, onClick = { event = code; eventsOpen = false })
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Category", Modifier.width(80.dp))
                    CategoryPicker(category, sessions, { category = it })
                }
                Text(CATEGORY_HINT, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Splits", Modifier.width(80.dp))
                    Box {
                        TextButton(onClick = { splitsOpen = true }) { Text("${preset ?: "Off"}  ▾") }
                        DropdownMenu(expanded = splitsOpen, onDismissRequest = { splitsOpen = false }) {
                            DropdownMenuItem(text = { Text("Off") }, onClick = { preset = null; splitsOpen = false })
                            Phases.PRESETS.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text("${p.name}  (${p.phases.joinToString(", ")})") },
                                    onClick = { preset = p.name; splitsOpen = false },
                                )
                            }
                            DropdownMenuItem(text = { Text("Custom…") }, onClick = { preset = CUSTOM; splitsOpen = false })
                        }
                    }
                }
                if (preset == CUSTOM) {
                    OutlinedTextField(
                        customText, { customText = it },
                        label = { Text("Phase names, separated by commas") },
                        placeholder = { Text("e.g. Cross, F2L, LL") },
                        singleLine = true,
                        isError = customText.isNotBlank() && phases.isEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (preset != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Mark with", Modifier.width(80.dp))
                        Box {
                            TextButton(onClick = { inputOpen = true }) { Text("${input.label}  ▾") }
                            DropdownMenu(expanded = inputOpen, onDismissRequest = { inputOpen = false }) {
                                SplitInput.entries.forEach { i ->
                                    DropdownMenuItem(text = { Text(i.label) }, onClick = { input = i; inputOpen = false })
                                }
                            }
                        }
                    }
                }
                Text(
                    when {
                        preset == null -> "With splits, the stop key marks the end of each phase and the last press stops the timer."
                        phases.isEmpty() -> "Enter ${Phases.MIN} to ${Phases.MAX} phase names."
                        input.isAudio -> "Clap, click or whistle at the end of " +
                            "${phases.dropLast(1).joinToString(", ")}; the stop key only stops. The microphone listens while the timer runs " +
                            "and the splits are found right after the stop (calibrate in Settings). Fix any in the split editor."
                        else -> "Press the stop key ${phases.size} times: at the end of ${phases.dropLast(1).joinToString(", ")}, then to stop. " +
                            "Changing the phases later keeps recorded splits; per-phase stats use solves whose split count fits."
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = preset != CUSTOM || phases.isNotEmpty(),
                onClick = { onDone(name, event, category, phases, if (phases.isEmpty()) SplitInput.KEY else input) },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
