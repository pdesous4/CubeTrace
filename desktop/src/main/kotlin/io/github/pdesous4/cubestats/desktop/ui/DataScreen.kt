package io.github.pdesous4.cubestats.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.pdesous4.cubestats.core.model.Session
import io.github.pdesous4.cubestats.core.parse.ImportException
import io.github.pdesous4.cubestats.core.parse.ImportPlan
import io.github.pdesous4.cubestats.core.repo.SessionInfo
import io.github.pdesous4.cubestats.desktop.AppState
import io.github.pdesous4.cubestats.desktop.EVENTS
import io.github.pdesous4.cubestats.desktop.eventName
import io.github.pdesous4.cubestats.desktop.sessionLabel
import io.github.pdesous4.cubestats.desktop.data.ImportTarget
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

/** One session found in an import file, with the user's choices for it. */
@Stable
private class FoundSession(val session: Session, target: ImportTarget) {
    var selected by mutableStateOf(true)
    var target by mutableStateOf(target)
    var plan by mutableStateOf<ImportPlan?>(null)
}

@Composable
fun DataScreen(state: AppState) {
    val settings by state.settings.collectAsState()
    val sessions by state.sessions.collectAsState()
    val current by state.currentSession.collectAsState()
    val scope = rememberCoroutineScope()

    var fileName by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val found = remember { mutableStateListOf<FoundSession>() }
    var backups by remember { mutableStateOf(state.data.backups()) }

    fun chooseImport() {
        val file = chooseFile("Import solves", FileDialog.LOAD, "*.txt;*.json;*.csv") ?: return
        scope.launch {
            error = null; message = null; found.clear(); fileName = file.fileName.toString()
            try {
                state.data.read(file).forEach { s -> found += FoundSession(s, defaultTarget(s, sessions)) }
            } catch (e: ImportException) {
                error = e.message
            } catch (e: IOException) {
                error = "Couldn't read the file: ${e.message}"
            }
        }
    }

    fun runImport() {
        val chosen = found.filter { it.selected }
        busy = true
        scope.launch {
            var added = 0
            var skipped = 0
            for (f in chosen) {
                skipped += f.plan?.duplicates ?: 0
                added += state.data.import(f.session, f.target)
            }
            val into = chosen.size
            message = "Imported $added solves into $into session${if (into == 1) "" else "s"}" +
                (if (skipped > 0) ", skipped $skipped already there." else ".")
            found.clear(); fileName = null; busy = false
        }
    }

    Column(Modifier.widthIn(max = 980.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        Text("Data", style = MaterialTheme.typography.headlineMedium)

        Section("Import") {
            Text(
                "csTimer (export file or CSV), Twisty Timer backups, CubeStats exports and backups, or any CSV with a time column. " +
                    "Solves already in a session are skipped, so importing the same file twice is safe. Imported solves are practice solves.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = ::chooseImport, enabled = !busy) { Text("Choose file…") }
                fileName?.let { Text(it, fontWeight = FontWeight.Medium) }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (found.isNotEmpty()) {
                Text("Found ${found.size} session${if (found.size == 1) "" else "s"}. Choose which to import and where:")
                found.forEach { f -> FoundRow(f, sessions, state) }
                val total = found.filter { it.selected }.sumOf { it.plan?.toAdd?.size ?: 0 }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = ::runImport, enabled = !busy && total > 0) { Text("Import $total solves") }
                    TextButton(onClick = { found.clear(); fileName = null }) { Text("Cancel") }
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }

        Section("Export") {
            Text(
                "JSON keeps everything (sessions, comments, comp rounds, splits) and can be imported back. CSV opens in a spreadsheet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = {
                    val file = chooseFile("Export all sessions", FileDialog.SAVE, "cubestats-export-${LocalDate.now()}.json") ?: return@OutlinedButton
                    scope.launch {
                        message = try {
                            state.data.write(file, state.data.exportAllJson()); "Saved ${file.fileName}."
                        } catch (e: IOException) { "Export failed: ${e.message}" }
                    }
                }) { Text("Export all sessions (JSON)…") }
                val session = current
                OutlinedButton(enabled = session != null, onClick = {
                    session ?: return@OutlinedButton
                    val file = chooseFile("Export session", FileDialog.SAVE, "${safeFileName(session.name)}.csv") ?: return@OutlinedButton
                    scope.launch {
                        message = try {
                            state.data.write(file, state.data.exportSessionCsv(session.id)); "Saved ${file.fileName}."
                        } catch (e: IOException) { "Export failed: ${e.message}" }
                    }
                }) { Text("Export ${session?.name ?: "session"} (CSV)…") }
            }
        }

        Section("Backups") {
            val dir = state.container.backupDir
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Back up automatically (once a day, when the app starts)", Modifier.weight(1f))
                Switch(settings.autoBackup, { v -> state.updateSettings { it.copy(autoBackup = v) } })
            }
            Text(
                backups.firstOrNull()?.let {
                    "${backups.size} backup${if (backups.size == 1) "" else "s"} kept (the newest 10). Latest: ${formatDateTime(state.data.backupTime(it))}."
                } ?: "No backups yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("To restore, import a backup file above.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(enabled = dir != null && !busy, onClick = {
                    scope.launch {
                        message = try {
                            "Backed up to ${state.data.backupNow().fileName}."
                        } catch (e: IOException) { "Backup failed: ${e.message}" }
                        backups = state.data.backups()
                    }
                }) { Text("Back up now") }
                OutlinedButton(enabled = dir != null, onClick = {
                    dir ?: return@OutlinedButton
                    runCatching { Files.createDirectories(dir); Desktop.getDesktop().open(dir.toFile()) }
                }) { Text("Open backup folder") }
            }
        }
    }
}

@Composable
private fun FoundRow(f: FoundSession, sessions: List<SessionInfo>, state: AppState) {
    LaunchedEffect(f.target) { f.plan = state.data.plan(f.session, f.target) }
    val solves = f.session.solves
    val dates = solves.mapNotNull { it.solvedAt }
    Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Checkbox(f.selected, { f.selected = it })
            Column(Modifier.width(240.dp)) {
                Text(f.session.name, fontWeight = FontWeight.Medium)
                Text(
                    "${solves.size} solves" + if (dates.isNotEmpty()) " · ${formatDate(dates.min())} – ${formatDate(dates.max())}" else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("→", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TargetPicker(f, sessions)
            Spacer(Modifier.weight(1f))
            val plan = f.plan
            Text(
                when {
                    plan == null -> "…"
                    plan.duplicates == 0 -> "${plan.toAdd.size} new"
                    else -> "${plan.toAdd.size} new · ${plan.duplicates} already there"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TargetPicker(f: FoundSession, sessions: List<SessionInfo>) {
    var open by remember { mutableStateOf(false) }
    var eventsOpen by remember { mutableStateOf(false) }
    val target = f.target
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            OutlinedButton(onClick = { open = true }) {
                Text(
                    when (target) {
                        is ImportTarget.New -> "New session"
                        is ImportTarget.Existing -> sessions.firstOrNull { it.id == target.sessionId }?.let(::sessionLabel) ?: "Session"
                    } + "  ▾",
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("New session") }, onClick = {
                    f.target = ImportTarget.New(f.session.name, defaultEvent(f.session), f.session.category); open = false
                })
                HorizontalDivider()
                sessions.forEach { s ->
                    DropdownMenuItem(text = { Text(sessionLabel(s)) }, onClick = { f.target = ImportTarget.Existing(s.id); open = false })
                }
            }
        }
        if (target is ImportTarget.New) {
            OutlinedTextField(target.name, { f.target = target.copy(name = it) }, singleLine = true, modifier = Modifier.width(180.dp))
            Box {
                TextButton(onClick = { eventsOpen = true }) { Text("${eventName(target.event)}  ▾") }
                DropdownMenu(expanded = eventsOpen, onDismissRequest = { eventsOpen = false }) {
                    EVENTS.forEach { (code, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { f.target = target.copy(event = code); eventsOpen = false })
                    }
                }
            }
            CategoryPicker(target.category, sessions, { f.target = target.copy(category = it) })
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

/** Existing session with the same name and event (re-importing the same export), else a new session. */
private fun defaultTarget(s: Session, sessions: List<SessionInfo>): ImportTarget {
    val event = defaultEvent(s)
    return sessions.firstOrNull { it.name.equals(s.name, ignoreCase = true) && it.event == event }
        ?.let { ImportTarget.Existing(it.id) }
        ?: ImportTarget.New(s.name, event, s.category)
}

private fun defaultEvent(s: Session): String = s.event ?: s.solves.firstNotNullOfOrNull { it.event } ?: "333"

private fun safeFileName(name: String) = name.replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "session" }

/**
 * Native open/save dialog. [fileOrFilter] is the suggested file name when saving, or a
 * Windows-style filter like "*.txt;*.csv" when opening. Returns null if cancelled.
 */
private fun chooseFile(title: String, mode: Int, fileOrFilter: String): Path? {
    val dialog = FileDialog(null as Frame?, title, mode)
    dialog.file = fileOrFilter
    if (mode == FileDialog.LOAD) {
        val exts = fileOrFilter.split(';').map { it.removePrefix("*").lowercase() }
        dialog.setFilenameFilter { _, name -> exts.any { name.lowercase().endsWith(it) } }
    }
    dialog.isVisible = true
    val file = dialog.file ?: return null
    return Path.of(dialog.directory, file)
}
