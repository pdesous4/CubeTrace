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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubestats.core.model.COMP_ROUND_SIZE
import io.github.pdesous4.cubestats.core.model.SolveMode
import io.github.pdesous4.cubestats.desktop.AppState
import io.github.pdesous4.cubestats.desktop.EVENTS
import io.github.pdesous4.cubestats.desktop.Screen
import io.github.pdesous4.cubestats.desktop.eventName

@Composable
fun AppShell(state: AppState) {
    val settings by state.settings.collectAsState()
    var screen by rememberSaveable { mutableStateOf(Screen.TIMER) }

    CubeStatsTheme(settings.theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Spacer(Modifier.padding(top = 8.dp))
                    Screen.entries.forEach { s ->
                        NavigationRailItem(
                            selected = screen == s,
                            onClick = { screen = s },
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
                            Screen.TIMER -> Placeholder(
                                "Timer",
                                if (settings.currentMode == SolveMode.COMP)
                                    "Comp mode: inspection on, rounds of $COMP_ROUND_SIZE, no retries or deleting."
                                else "Practice mode.",
                            )
                            Screen.SOLVES -> Placeholder("Solves", "Solves table (Phase 3).")
                            Screen.STATS -> Placeholder("Stats", "Stats tiles and averages (Phase 3).")
                            Screen.CHARTS -> Placeholder("Charts", "Progress chart (Phase 3).")
                            Screen.SETTINGS -> SettingsScreen(settings, state::updateSettings)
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

    Box {
        TextButton(onClick = { open = true }) {
            Text(current?.let { "${it.name} · ${eventName(it.event)}" } ?: "No session", style = MaterialTheme.typography.titleMedium)
            Text("  ▾")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sessions.forEach { s ->
                DropdownMenuItem(
                    text = { Text("${s.name} · ${eventName(s.event)}") },
                    onClick = { state.selectSession(s.id); open = false },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("New session…") }, onClick = { open = false; creating = true })
        }
    }
    if (creating) NewSessionDialog(onDismiss = { creating = false }) { name, event ->
        state.createSession(name, event)
        creating = false
    }
}

@Composable
private fun NewSessionDialog(onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var event by remember { mutableStateOf("333") }
    var eventsOpen by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New session") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, placeholder = { Text(eventName(event)) }, singleLine = true)
                Box {
                    TextButton(onClick = { eventsOpen = true }) { Text("Event: ${eventName(event)}  ▾") }
                    DropdownMenu(expanded = eventsOpen, onDismissRequest = { eventsOpen = false }) {
                        EVENTS.forEach { (code, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { event = code; eventsOpen = false })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name, event) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Placeholder(title: String, body: String) {
    Column(Modifier.width(480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
