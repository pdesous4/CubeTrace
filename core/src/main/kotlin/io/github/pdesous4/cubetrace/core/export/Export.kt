package io.github.pdesous4.cubetrace.core.export

import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.CompRound
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.SolveSource
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.SplitSource
import io.github.pdesous4.cubetrace.core.time.formatSolve
import io.github.pdesous4.cubetrace.core.train.CaseStatus
import io.github.pdesous4.cubetrace.core.train.TrainerCaseState
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * CubeTrace JSON: the lossless export, also used for automatic backups.
 * { "format": "cubetrace", "version": 1, "exportedAt": <epoch ms>, "sessions": [...] }
 * Adding optional fields is backward compatible; readers ignore unknown keys.
 * Version 2: F2L trainer statuses are per slot; a version 1 file's F2L status covers every slot.
 */

const val EXPORT_FORMAT = "cubetrace"

/** The format tag written before the app was renamed from CubeStats; still accepted on import. */
const val LEGACY_EXPORT_FORMAT = "cubestats"
const val EXPORT_VERSION = 2

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ExportFile(
    @EncodeDefault val format: String = EXPORT_FORMAT,
    @EncodeDefault val version: Int = EXPORT_VERSION,
    val exportedAt: Long,
    val sessions: List<ExportSession>,
    /** Trainer status and chosen alg per case (plan §5.15); absent in older files. */
    val trainerCases: List<ExportTrainerCase> = emptyList(),
)

@Serializable
data class ExportTrainerCase(val caseKey: String, val status: CaseStatus = CaseStatus.NOT_LEARNED, val alg: String? = null)

@Serializable
data class ExportSession(
    val id: String,
    val name: String,
    val event: String? = null,
    /** Session category; absent means full solves (also in files written before categories existed). */
    val category: String? = null,
    val rounds: List<ExportRound> = emptyList(),
    val solves: List<ExportSolve>,
    /** Phases the session's solves are split into; absent means none. */
    val phases: List<String> = emptyList(),
)

@Serializable
data class ExportRound(val id: String, val startedAt: Long, val completedAt: Long? = null, val abandonedAt: Long? = null)

@Serializable
data class ExportSolve(
    val id: String,
    val timeMs: Long,
    val penalty: Penalty = Penalty.OK,
    val solvedAt: Long? = null,
    val scramble: String = "",
    val comment: String = "",
    val event: String? = null,
    val cubeId: String? = null,
    val retryOf: String? = null,
    val mode: SolveMode = SolveMode.PRACTICE,
    val roundId: String? = null,
    val source: SolveSource = SolveSource.TIMER,
    val splits: List<ExportSplit> = emptyList(),
    val trainingCase: String? = null,
)

@Serializable
data class ExportSplit(val phase: String, val offsetMs: Long, val source: SplitSource = SplitSource.MANUAL, val edited: Boolean = false)

private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = false }

/** Writes [sessions] (with their comp [rounds] by session id) as CubeTrace JSON. */
fun exportJson(
    sessions: List<Session>,
    rounds: Map<String, List<CompRound>> = emptyMap(),
    exportedAt: Long,
    trainerCases: List<TrainerCaseState> = emptyList(),
): String {
    val file = ExportFile(
        exportedAt = exportedAt,
        trainerCases = trainerCases.map { ExportTrainerCase(it.caseKey, it.status, it.alg) },
        sessions = sessions.map { s ->
            ExportSession(
                id = s.id, name = s.name, event = s.event,
                category = s.category.takeIf { it != Categories.FULL },
                rounds = rounds[s.id].orEmpty().map { ExportRound(it.id, it.startedAt, it.completedAt, it.abandonedAt) },
                solves = s.solves.map { it.toExport() },
                phases = s.phases,
            )
        },
    )
    return json.encodeToString(ExportFile.serializer(), file)
}

fun looksLikeCubeTrace(root: JsonElement): Boolean =
    root is JsonObject && (root["format"] as? JsonPrimitive)?.content in setOf(EXPORT_FORMAT, LEGACY_EXPORT_FORMAT)

/** Reads a CubeTrace JSON export back into sessions (solves keep their ids, modes, comp rounds and retry links). */
fun parseCubeTrace(root: JsonElement): List<Session> {
    val file = json.decodeFromJsonElement(ExportFile.serializer(), root)
    return file.sessions.map { s ->
        Session(
            id = s.id, name = s.name, event = s.event, source = "CubeTrace", solves = s.solves.map { it.toSolve() },
            category = Categories.normalize(s.category),
            rounds = s.rounds.map { CompRound(it.id, s.id, s.event, it.startedAt, it.completedAt, it.abandonedAt) },
            phases = Phases.normalize(s.phases),
        )
    }
}

/** The trainer state in a CubeTrace JSON export; empty for files written before trainers. */
fun parseCubeTraceTrainerCases(root: JsonElement): List<TrainerCaseState> {
    val file = json.decodeFromJsonElement(ExportFile.serializer(), root)
    val states = file.trainerCases.map { TrainerCaseState(it.caseKey, it.status, it.alg) }
    return if (file.version < 2) TrainerCaseState.spreadF2lStatuses(states) else states
}

/** The trainer state in [text] if it is a CubeTrace JSON export, else (or if unreadable) empty. */
fun trainerCasesInExport(text: String): List<TrainerCaseState> = runCatching {
    val root = json.parseToJsonElement(text)
    if (looksLikeCubeTrace(root)) parseCubeTraceTrainerCases(root) else emptyList()
}.getOrDefault(emptyList())

private fun Solve.toExport() = ExportSolve(
    id, timeMs, penalty, solvedAt, scramble, comment, event, cubeId, retryOf, mode, roundId, source,
    splits.map { ExportSplit(it.phase, it.offsetMs, it.source, it.edited) },
    trainingCase,
)

private fun ExportSolve.toSolve() = Solve(
    timeMs = timeMs, penalty = penalty, solvedAt = solvedAt, scramble = scramble, comment = comment, id = id,
    event = event, cubeId = cubeId, retryOf = retryOf.takeIf { mode == SolveMode.PRACTICE }, mode = mode,
    roundId = roundId.takeIf { mode == SolveMode.COMP }, source = source,
    splits = splits.map { Split(it.phase, it.offsetMs, it.source, it.edited) },
    trainingCase = trainingCase,
)

// ---- CSV ----

private val CSV_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

/**
 * A spreadsheet-friendly CSV (semicolon-separated, like csTimer's):
 * `No.;Time;Comment;Scramble;Date;Penalty;Mode`. Times are written as timers show them
 * ("14.340+", "DNF(9.870)") with millisecond precision; dates are local time. CubeTrace can import it back.
 */
fun exportCsv(solves: List<Solve>, zone: ZoneId = ZoneId.systemDefault()): String = buildString {
    append("No.;Time;Comment;Scramble;Date;Penalty;Mode\r\n")
    solves.forEachIndexed { i, s ->
        val fields = listOf(
            (i + 1).toString(),
            formatSolve(s.timeMs, s.penalty, 3),
            s.comment,
            s.scramble,
            s.solvedAt?.let { CSV_DATE.format(Instant.ofEpochMilli(it).atZone(zone)) }.orEmpty(),
            when (s.penalty) { Penalty.OK -> ""; Penalty.PLUS2 -> "+2"; Penalty.DNF -> "DNF" },
            if (s.mode == SolveMode.COMP) "comp" else "practice",
        )
        append(fields.joinToString(";") { csvField(it) }).append("\r\n")
    }
}

private fun csvField(v: String): String =
    if (v.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
