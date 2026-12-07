package io.github.pdesous4.cubestats.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.focus.onFocusChanged
import io.github.pdesous4.cubestats.core.repo.SessionInfo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import io.github.pdesous4.cubestats.core.model.Categories
import io.github.pdesous4.cubestats.core.model.SolveMode
import io.github.pdesous4.cubestats.core.model.StatsScope
import io.github.pdesous4.cubestats.desktop.AppState
import io.github.pdesous4.cubestats.desktop.EVENTS
import io.github.pdesous4.cubestats.desktop.Screen
import io.github.pdesous4.cubestats.desktop.eventName
import io.github.pdesous4.cubestats.desktop.sessionLabel

@Composable
fun AppShell(state: AppState) {
    val settings by state.settings.collectAsState()
    val screen = state.screen

    CubeStatsTheme(settings.theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Spacer(Modifier.padding(top = 8.dp))
                    Screen.entries.forEach { s ->
                        NavigationRailItem(
                            selected = screen == s,
                            onClick = { state.timer.cancel(); state.screen = s },
                            icon = { Text(s.glyph, style = MaterialTheme.typography.titleLarge) },
                            label = { Text(s.label) },
                        )
                    }
                }
                Column(Modifier.fillMaxSize()) {
                    TopBar(state)
                    HorizontalDivider()
                    Box(Modifier.fillMaxSize().padding(24.dp)) {
                        when (screen) {
                            Screen.TIMER -> TimerScreen(state)
                            Screen.SOLVES -> SolvesScreen(state)
                            Screen.STATS -> StatsScreen(state)
                            Screen.CHARTS -> ChartsScreen(state)
                            Screen.DATA -> DataScreen(state)
                            Screen.SETTINGS -> SettingsScreen(settings, state::updateSettings, onAddSample = { state.addSampleSession(); state.screen = Screen.STATS })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(state: AppState) {
    val settings by state.settings.collectAsState()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SessionPicker(state)
        Spacer(Modifier.weight(1f))
        // Stats screens can combine the session with others like it. The timer always records into the session.
        val view by state.statsView.collectAsState()
        val v = view
        if (v != null && v.groupSize > 1 && state.screen in setOf(Screen.SOLVES, Screen.STATS, Screen.CHARTS)) {
            SingleChoiceSegmentedButtonRow {
                SegmentedButton(
                    selected = !v.combined, onClick = { state.setStatsScope(StatsScope.SESSION) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text("Session") }
                SegmentedButton(
                    selected = v.combined, onClick = { state.setStatsScope(StatsScope.ALL) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("${v.allLabel} (${v.groupSize})") }
            }
        }
        SingleChoiceSegmentedButtonRow {
            SolveMode.entries.forEachIndexed { i, mode ->
                SegmentedButton(
                    selected = settings.currentMode == mode,
                    onClick = { state.setMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, SolveMode.entries.size),
                ) { Text(if (mode == SolveMode.PRACTICE) "Practice" else "Comp") }
            }
        }
    }
}

@Composable
private fun SessionPicker(state: AppState) {
    val sessions by state.sessions.collectAsState()
    val current by state.currentSession.collectAsState()
    var open by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { open = true }) {
            Text(current?.let(::sessionLabel) ?: "No session", style = MaterialTheme.typography.titleMedium)
            Text("  ▾")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sessions.forEach { s ->
                DropdownMenuItem(
                    text = { Text(sessionLabel(s)) },
                    onClick = { state.selectSession(s.id); open = false },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("New session…") }, onClick = { open = false; creating = true })
            DropdownMenuItem(text = { Text("Manage sessions…") }, onClick = { open = false; managing = true })
        }
    }
    if (managing) ManageSessionsDialog(state, onDismiss = { managing = false })
    if (creating) NewSessionDialog(state, onDismiss = { creating = false }) { name, event, category ->
        state.createSession(name, event, category)
        creating = false
    }
}

@Composable
private fun NewSessionDialog(state: AppState, onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    val sessions by state.sessions.collectAsState()
    var name by remember { mutableStateOf("") }
    var event by remember { mutableStateOf("333") }
    var category by remember { mutableStateOf(Categories.FULL) }
    var eventsOpen by remember { mutableStateOf(false) }
    // The dialog shares the window's key handler, so typing a space must not start the timer.
    DisposableEffect(Unit) {
        state.timer.keysEnabled = false
        onDispose { state.timer.keysEnabled = true }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New session") },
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
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name, event, category) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ManageSessionsDialog(state: AppState, onDismiss: () -> Unit) {
    val sessions by state.sessions.collectAsState()
    var confirmDelete by remember { mutableStateOf<SessionInfo?>(null) }
    LaunchedEffect(Unit) { state.timer.keysEnabled = false }
    // Edited names by session id, saved when the dialog closes or a field loses focus.
    val edits = remember { mutableStateMapOf<String, String>() }
    val saveEdits = {
        sessions.forEach { s -> edits[s.id]?.let { if (it.isNotBlank() && it != s.name) state.renameSession(s.id, it) } }
        edits.clear()
    }
    val close = { saveEdits(); state.timer.keysEnabled = true; onDismiss() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Sessions") },
        text = {
            Column(Modifier.width(620.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sessions.forEachIndexed { i, s ->
                    // Keyed by id so each row keeps its own edit text when the order changes.
                    key(s.id) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                edits[s.id] ?: s.name, { edits[s.id] = it }, singleLine = true,
                                modifier = Modifier.weight(1f).onFocusChanged { if (!it.isFocused) saveEdits() },
                                supportingText = { Text(eventName(s.event)) },
                            )
                            CategoryPicker(s.category, sessions, { state.setSessionCategory(s.id, it) }, Modifier.width(150.dp))
                            TextButton(onClick = { state.moveSession(s.id, -1) }, enabled = i > 0) { Text("↑") }
                            TextButton(onClick = { state.moveSession(s.id, 1) }, enabled = i < sessions.lastIndex) { Text("↓") }
                            TextButton(onClick = { confirmDelete = s }, enabled = sessions.size > 1) { Text("Delete") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Done") } },
    )
    confirmDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete “${s.name}”?") },
            text = { Text("The session and its solves will be hidden. They stay in the database, so this can be undone later.") },
            confirmButton = { TextButton(onClick = { state.deleteSession(s.id); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}
