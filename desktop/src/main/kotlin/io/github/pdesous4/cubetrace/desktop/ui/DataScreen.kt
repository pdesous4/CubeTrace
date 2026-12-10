package io.github.pdesous4.cubetrace.desktop.ui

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
import androidx.compose.material3.AlertDialog
import io.github.pdesous4.cubetrace.core.detect.Calibration
import io.github.pdesous4.cubetrace.core.detect.CategoryDetector
import io.github.pdesous4.cubetrace.core.detect.Detection
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.parse.ImportException
import io.github.pdesous4.cubetrace.core.repo.SessionInfo
import io.github.pdesous4.cubetrace.desktop.AppState
import io.github.pdesous4.cubetrace.desktop.EVENTS
import io.github.pdesous4.cubetrace.desktop.FoundSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import io.github.pdesous4.cubetrace.desktop.eventName
import io.github.pdesous4.cubetrace.desktop.sessionLabel
import io.github.pdesous4.cubetrace.desktop.data.ImportTarget
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

@Composable
fun DataScreen(state: AppState) {
    val settings by state.settings.collectAsState()
    val sessions by state.sessions.collectAsState()
    val current by state.currentSession.collectAsState()
    val scope = rememberCoroutineScope()
    val draft = state.importDraft
    val found = draft.found

    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf(state.data.backups()) }
    var calibrating by remember { mutableStateOf(false) }

    // The user's 3x3 sessions: auto-detect's references and calibration's counts. Loaded each
    // time the screen opens, so a finished calibration counts.
    var references by remember { mutableStateOf<List<Session>?>(null) }
    LaunchedEffect(Unit) { references = state.data.references() }
    val detector = remember(references) { references?.let(::CategoryDetector) }

    fun chooseImport() {
        val file = chooseFile("Import solves", FileDialog.LOAD, "*.txt;*.json;*.csv") ?: return
        scope.launch {
            error = null; message = null; draft.clear(); draft.fileName = file.fileName.toString()
            try {
                state.data.read(file).forEach { s -> found += FoundSession(s, defaultTarget(s, sessions)) }
                draft.trainerCases = state.data.readTrainerCases(file)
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
            error = null; message = null
            var added = 0
            var skipped = 0
            var withSplits = 0
            var done = 0
            try {
                // Each session imports in its own transaction, so a failure keeps the ones before it.
                for (f in chosen) {
                    val plan = state.data.plan(f.session, f.target)
                    val result = state.data.import(f.session, f.target)
                    // Auto-detect's suggestion and the category kept become a label for a future classifier.
                    val target = f.target
                    val detection = f.detection
                    if (draft.autoDetect && f.detectable && target is ImportTarget.New && detection != null && result.sessionId != null) {
                        state.data.recordDetection(result.sessionId, detection, target.category)
                    }
                    added += result.added
                    withSplits += result.splitsAdded
                    skipped += plan.duplicates
                    done++
                }
                state.data.restoreTrainerCases(draft.trainerCases)
                message ="Imported $added solves into $done session${if (done == 1) "" else "s"}" +
                    (if (skipped > 0) ", skipped $skipped already there" else "") +
                    (if (withSplits > 0) ", added splits to $withSplits existing solve${if (withSplits == 1) "" else "s"}." else ".")
                draft.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The draft stays open for a retry, with the sessions that made it unticked so they aren't imported twice.
                error = "Import stopped at “${chosen[done].session.name}”: ${e.message ?: e::class.simpleName}." +
                    if (done > 0) " $added solves from the $done session${if (done == 1) "" else "s"} before it were imported." else ""
                chosen.take(done).forEach { it.selected = false }
            } finally {
                busy = false
                references = state.data.references()
            }
        }
    }

    Column(Modifier.widthIn(max = 980.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        Text("Data", style = MaterialTheme.typography.headlineMedium)

        Section("Import") {
            Text(
                "csTimer (export file or CSV), Twisty Timer backups, CubeTrace exports and backups, or any CSV with a time column. " +
                    "Solves already in a session are skipped, so importing the same file twice is safe. Imported solves are practice solves, " +
                    "except comp solves and rounds from CubeTrace exports and backups, which stay comp.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = ::chooseImport, enabled = !busy) { Text("Choose file…") }
                draft.fileName?.let { Text(it, fontWeight = FontWeight.Medium) }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (found.isNotEmpty()) {
                Text("Found ${found.size} session${if (found.size == 1) "" else "s"}. Choose which to import and where:")
                if (found.any { it.detectable }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Switch(draft.autoDetect, { draft.autoDetect = it })
                        Text("Auto-detect categories of new 3x3 sessions (full solves or training)")
                    }
                    if (draft.autoDetect && detector != null && !detector.canDetectByTimes) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                "Training scrambles are recognised right away. To tell full solves from cross or cross+F2L practice by their times, auto-detect needs some of your own solves first.",
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = { calibrating = true }) { Text("Calibrate…") }
                        }
                    }
                }
                found.forEach { f -> FoundRow(f, sessions, state, detector, draft.autoDetect) }
                val total = found.filter { it.selected }.sumOf { it.plan?.toAdd?.size ?: 0 }
                val splitsOnly = found.filter { it.selected }.sumOf { it.plan?.addSplits?.size ?: 0 }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = ::runImport, enabled = !busy && (total > 0 || splitsOnly > 0)) {
                        Text(if (total == 0 && splitsOnly > 0) "Add splits to $splitsOnly solves" else "Import $total solves")
                    }
                    TextButton(onClick = { draft.clear() }) { Text("Cancel") }
                }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }

        Section("Auto-detect calibration") {
            Text(
                "Auto-detect suggests whether an imported 3x3 session is full solves or training. It compares the session's times with your own: " +
                    "calibration collects a few solves of each kind you practise, saved into training sessions so they count as practice too.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val counts = references?.let(Calibration::counts)
            if (counts != null) {
                Text(
                    Calibration.CATEGORIES.joinToString(" · ") { c -> "${Categories.name(c)} ${minOf(counts.getValue(c), Calibration.target(c))}/${Calibration.target(c)}" },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.calibrationFinished) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Calibration done.", color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = { state.calibrationFinished = false }) { Text("Dismiss") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.calibration != null) {
                    OutlinedButton(onClick = state::enterCalibrationStep) { Text("Resume calibration") }
                    TextButton(onClick = state::stopCalibration) { Text("Stop") }
                } else {
                    OutlinedButton(onClick = { calibrating = true }, enabled = counts != null) { Text("Calibrate…") }
                }
            }
        }

        Section("Export") {
            Text(
                "JSON keeps everything (sessions, comments, comp rounds, splits) and can be imported back. CSV opens in a spreadsheet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = {
                    val file = chooseFile("Export all sessions", FileDialog.SAVE, "cubetrace-export-${LocalDate.now()}.json") ?: return@OutlinedButton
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

        val deleted by state.deletedSessions.collectAsState()
        if (deleted.isNotEmpty()) {
            val counts by state.sessionCounts.collectAsState()
            Section("Deleted sessions") {
                Text(
                    "Deleted sessions keep their solves in the database. Restore one to bring it back with all its solves. " +
                        "They aren't in exports or backups while deleted.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                deleted.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(sessionLabel(d.session), fontWeight = FontWeight.Medium)
                            val n = counts[d.session.id] ?: 0
                            Text(
                                "$n solve${if (n == 1) "" else "s"} · deleted ${formatDateTime(d.deletedAt)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = { state.restoreSession(d.session.id) }) { Text("Restore") }
                    }
                }
            }
        }
    }

    val counts = references?.let(Calibration::counts)
    if (calibrating && counts != null) {
        CalibrationDialog(
            counts,
            onStart = { calibrating = false; state.startCalibration(it) },
            onDismiss = { calibrating = false },
        )
    }
}

/** Picks the categories to calibrate; each shows how many of the needed solves the user already has. */
@Composable
private fun CalibrationDialog(counts: Map<String, Int>, onStart: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    fun missing(c: String) = Calibration.remaining(c, counts.getValue(c))
    // Full is the fallback reference, so it's always included while it's short.
    var chosen by remember { mutableStateOf(setOf(Categories.FULL).filter { missing(it) > 0 }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Calibrate auto-detect") },
        text = {
            Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pick what you practise. Each step runs in the timer with the right scrambles and stops when it has enough solves.")
                Calibration.CATEGORIES.forEach { c ->
                    val left = missing(c)
                    val required = c == Categories.FULL && left > 0
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = c in chosen,
                            onCheckedChange = { on -> chosen = if (on) chosen + c else chosen - c },
                            enabled = left > 0 && !required,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(Categories.name(c) + if (required) " (required)" else "")
                            Text(
                                if (left == 0) "Enough already (${counts.getValue(c)} solves)" else "$left solves · ${Calibration.instruction(c)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    "F2L and PLL need no calibration: their training scrambles give them away.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            val solves = chosen.sumOf(::missing)
            Button(onClick = { onStart(chosen) }, enabled = solves > 0) { Text(if (solves > 0) "Start ($solves solves)" else "Start") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FoundRow(f: FoundSession, sessions: List<SessionInfo>, state: AppState, detector: CategoryDetector?, autoDetect: Boolean) {
    LaunchedEffect(f.target) { f.plan = state.data.plan(f.session, f.target) }
    val detectable = f.detectable
    LaunchedEffect(detector, detectable) {
        f.detection = if (detector != null && detectable) withContext(Dispatchers.Default) { detector.detect(f.session) } else null
    }
    // Fill the category with the suggestion (or the file's own when off), unless the user picked one.
    LaunchedEffect(f.detection, autoDetect, detectable) {
        val target = f.target as? ImportTarget.New ?: return@LaunchedEffect
        if (f.categoryPicked) return@LaunchedEffect
        val suggested = (f.detection as? Detection.Detected)?.category?.takeIf { autoDetect }
        f.target = target.copy(category = suggested ?: f.session.category)
    }
    val solves = f.session.solves
    val dates = solves.mapNotNull { it.solvedAt }
    Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
      Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Checkbox(f.selected, { f.selected = it })
            Column(Modifier.width(240.dp)) {
                Text(f.session.name, fontWeight = FontWeight.Medium)
                Text(
                    "${solves.size} solves" + (if (dates.isNotEmpty()) " · ${formatDate(dates.min())} – ${formatDate(dates.max())}" else "") +
                        (if (f.session.phases.isNotEmpty()) " · splits: ${f.session.phases.joinToString(" / ")}" else ""),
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
                } + (plan?.addSplits?.size?.takeIf { it > 0 }?.let { " · splits for $it" } ?: ""),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val detection = f.detection
        if (autoDetect && detectable && detection != null) DetectionLine(f, detection)
      }
    }
}

/** Auto-detect's suggestion for a found session: a badge, the reason, and pick buttons for a tie. */
@Composable
private fun DetectionLine(f: FoundSession, d: Detection) {
    val colors = MaterialTheme.colorScheme
    val (label, bg, fg) = when (d) {
        is Detection.Detected -> Triple(
            "Auto: ${Categories.name(d.category)} · ${(d.confidence * 100).roundToInt()}%",
            if (d.confidence >= 0.9) colors.primaryContainer else colors.secondaryContainer,
            if (d.confidence >= 0.9) colors.onPrimaryContainer else colors.onSecondaryContainer,
        )
        is Detection.Tie -> Triple("Auto: ${Categories.name(d.first)} or ${Categories.name(d.second)}?", colors.tertiaryContainer, colors.onTertiaryContainer)
        is Detection.Unsure -> Triple("Auto: unsure", colors.surfaceVariant, colors.onSurfaceVariant)
    }
    Row(Modifier.padding(start = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.small) {
            Text(label, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium)
        }
        if (d is Detection.Tie) {
            listOf(d.first, d.second).forEach { c ->
                TextButton(onClick = {
                    (f.target as? ImportTarget.New)?.let { f.target = it.copy(category = c) }
                    f.categoryPicked = true
                }) { Text(Categories.name(c)) }
            }
        }
        val picked = f.categoryPicked && (f.target as? ImportTarget.New)?.category != (d as? Detection.Detected)?.category
        Text(
            if (picked) "${d.reason} (your choice kept)" else d.reason,
            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
        )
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
            CategoryPicker(target.category, sessions, { f.target = target.copy(category = it); f.categoryPicked = true })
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
