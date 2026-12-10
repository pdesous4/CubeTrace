package io.github.pdesous4.cubetrace.desktop.data

import io.github.pdesous4.cubetrace.core.detect.DetectLabel
import io.github.pdesous4.cubetrace.core.detect.Detection
import io.github.pdesous4.cubetrace.core.export.exportCsv
import io.github.pdesous4.cubetrace.core.export.exportJson
import io.github.pdesous4.cubetrace.core.export.trainerCasesInExport
import io.github.pdesous4.cubetrace.core.train.TrainerCaseState
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.parse.ImportPlan
import io.github.pdesous4.cubetrace.core.parse.importText
import io.github.pdesous4.cubetrace.core.parse.planImport
import io.github.pdesous4.cubetrace.desktop.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** Where one found session goes: a new session (with a name, event and category) or an existing one. */
sealed interface ImportTarget {
    data class New(val name: String, val event: String, val category: String = Categories.FULL) : ImportTarget
    data class Existing(val sessionId: String) : ImportTarget
}

/**
 * What one import did: solves [added], and existing solves that got their missing splits ([splitsAdded]).
 * [sessionId] is the session they went into; null when there was nothing to import (no session created).
 */
data class ImportResult(val added: Int, val splitsAdded: Int, val sessionId: String? = null)

/** Reading files, importing into sessions, exporting and backups. File I/O runs on [Dispatchers.IO]. */
class ImportExport(private val container: AppContainer, private val clock: () -> Long = System::currentTimeMillis) {

    /** Parses a timer export. Throws [io.github.pdesous4.cubetrace.core.parse.ImportException] with a readable message. */
    suspend fun read(file: Path): List<Session> = withContext(Dispatchers.IO) {
        importText(Files.readString(file), file.fileName.toString())
    }

    /** Trainer case states in a CubeTrace JSON export; empty for any other file. */
    suspend fun readTrainerCases(file: Path): List<TrainerCaseState> = withContext(Dispatchers.IO) {
        runCatching { trainerCasesInExport(Files.readString(file)) }.getOrDefault(emptyList())
    }

    /** Restores [states] for cases the user has no state for yet (their own progress wins). Returns how many. */
    suspend fun restoreTrainerCases(states: List<TrainerCaseState>): Int {
        if (states.isEmpty()) return 0
        val have = container.trainer.all().map { it.caseKey }.toSet()
        val missing = states.filter { it.caseKey !in have }
        container.trainer.putAll(missing)
        return missing.size
    }

    /** The user's sessions of [event] with their solves: auto-detect's references. */
    suspend fun references(event: String = "333"): List<Session> =
        container.sessions.observeAll().first().filter { it.event == event }.map { s ->
            Session(s.id, s.name, s.event, solves = container.solves.observeSession(s.id).first(), category = s.category)
        }

    /** What importing [found] into [target] would add and skip. */
    suspend fun plan(found: Session, target: ImportTarget): ImportPlan = when (target) {
        is ImportTarget.New -> planImport(found.solves, emptyList(), found.rounds)
        is ImportTarget.Existing -> planImport(
            found.solves,
            container.solves.observeSession(target.sessionId).first(),
            found.rounds,
            container.rounds.observeSession(target.sessionId).first(),
        )
    }

    /**
     * Imports [found] into [target]: new solves, plus splits for solves the session already has
     * without them. Phases come along: a new session takes the file's, an existing session
     * without phases takes them too, and splits are renamed after an existing session's phases
     * when the counts fit.
     */
    suspend fun import(found: Session, target: ImportTarget): ImportResult {
        val plan = plan(found, target)
        if (plan.isEmpty) return ImportResult(0, 0)
        val session = when (target) {
            is ImportTarget.New -> container.sessions.create(target.name.trim().ifEmpty { found.name }, target.event, target.category, found.phases)
            is ImportTarget.Existing -> checkNotNull(container.sessions.get(target.sessionId)) { "the session is gone" }
        }
        var phases = session.phases
        if (phases.isEmpty() && found.phases.isNotEmpty()) {
            container.sessions.setPhases(session.id, found.phases)
            phases = found.phases
        }
        fun named(splits: List<Split>) = if (phases.isEmpty()) splits else Phases.rename(splits, phases)
        container.solves.addAll(
            session.id,
            plan.toAdd.map { it.copy(event = it.event ?: session.event, splits = named(it.splits)) },
            plan.rounds.map { it.copy(event = it.event ?: session.event) },
        )
        if (plan.addSplits.isNotEmpty()) container.solves.setSplits(plan.addSplits.mapValues { named(it.value) })
        return ImportResult(plan.toAdd.size, plan.addSplits.size, session.id)
    }

    /** Stores what auto-detect suggested for an imported session and the category the user kept (plan §5.14). */
    suspend fun recordDetection(sessionId: String, detection: Detection, chosen: String) {
        container.detectLabels.add(DetectLabel.of(sessionId, detection, chosen, clock()))
    }

    /** Every session with its solves and comp rounds, as CubeTrace JSON. */
    suspend fun exportAllJson(): String {
        val infos = container.sessions.observeAll().first()
        val sessions = infos.map { s ->
            Session(s.id, s.name, s.event, solves = container.solves.observeSession(s.id).first(), category = s.category, phases = s.phases)
        }
        val rounds = infos.associate { it.id to container.rounds.observeSession(it.id).first() }
        val trainerCases = container.trainer.all()
        return withContext(Dispatchers.Default) { exportJson(sessions, rounds, clock(), trainerCases) }
    }

    suspend fun exportSessionCsv(sessionId: String): String =
        exportCsv(container.solves.observeSession(sessionId).first())

    suspend fun write(file: Path, text: String) = withContext(Dispatchers.IO) {
        file.parent?.let(Files::createDirectories)
        // Write to a temp file first so a crash never leaves a half-written export.
        val tmp = Files.createTempFile(file.parent ?: Path.of("."), file.name, ".tmp")
        Files.writeString(tmp, text)
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    // ---- backups ----

    /** Backup files, newest first. */
    fun backups(dir: Path? = container.backupDir): List<Path> =
        if (dir == null || !Files.isDirectory(dir)) emptyList()
        else dir.listDirectoryEntries("cubetrace-*.json").sortedByDescending { it.name }

    /** Writes a full JSON backup and keeps the newest [keep]. Returns the file. */
    suspend fun backupNow(dir: Path = checkNotNull(container.backupDir) { "no backup folder" }, keep: Int = 10): Path {
        val stamp = BACKUP_STAMP.format(Instant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()))
        val file = dir.resolve("cubetrace-$stamp.json")
        write(file, exportAllJson())
        withContext(Dispatchers.IO) { backups(dir).drop(keep).forEach(Files::deleteIfExists) }
        return file
    }

    /** Backs up if there are solves and the newest backup is older than [maxAgeMs]. Returns the file if one was written. */
    suspend fun backupIfDue(dir: Path? = container.backupDir, maxAgeMs: Long = 24 * 3_600_000L): Path? {
        if (dir == null) return null
        val newest = withContext(Dispatchers.IO) { backups(dir).firstOrNull() }?.let(::backupTime)
        if (newest != null && clock() - newest < maxAgeMs) return null
        val hasSolves = container.sessions.observeAll().first().any { container.solves.observeSession(it.id).first().isNotEmpty() }
        return if (hasSolves) backupNow(dir) else null
    }

    /** When a backup was taken, from its file name (cubetrace-yyyyMMdd-HHmmss.json). */
    fun backupTime(file: Path): Long? = runCatching {
        LocalDateTime.parse(file.name.removePrefix("cubetrace-").removeSuffix(".json"), BACKUP_STAMP)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrNull()

    private companion object {
        val BACKUP_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}
