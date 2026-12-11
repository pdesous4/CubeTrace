package io.github.pdesous4.cubetrace.desktop.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import io.github.pdesous4.cubetrace.core.model.AppSettings
import io.github.pdesous4.cubetrace.core.model.COMP_ROUND_SIZE
import io.github.pdesous4.cubetrace.core.model.CompRound
import io.github.pdesous4.cubetrace.core.model.ModeRules
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.SolveSource
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.SplitInput
import io.github.pdesous4.cubetrace.core.model.SplitSource
import io.github.pdesous4.cubetrace.core.model.newId
import io.github.pdesous4.cubetrace.core.detect.DetectLabel
import io.github.pdesous4.cubetrace.core.repo.CompRoundRepository
import io.github.pdesous4.cubetrace.core.repo.DetectLabelRepository
import io.github.pdesous4.cubetrace.core.repo.DeletedSession
import io.github.pdesous4.cubetrace.core.repo.SessionInfo
import io.github.pdesous4.cubetrace.core.repo.SessionRepository
import io.github.pdesous4.cubetrace.core.repo.SettingsRepository
import io.github.pdesous4.cubetrace.core.repo.SolveRepository
import io.github.pdesous4.cubetrace.core.repo.TrainerRepository
import io.github.pdesous4.cubetrace.core.train.CaseStatus
import io.github.pdesous4.cubetrace.core.train.TrainerCaseState
import io.github.pdesous4.cubetrace.desktop.db.Comp_round
import io.github.pdesous4.cubetrace.desktop.db.CubeTraceDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import io.github.pdesous4.cubetrace.desktop.db.Solve as SolveRow
import io.github.pdesous4.cubetrace.desktop.db.Split as SplitRow

/** Wall clock in UTC epoch ms; injectable for tests. */
typealias Clock = () -> Long

class SqlSessionRepository(
    private val db: CubeTraceDatabase,
    private val clock: Clock = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SessionRepository {
    private val q = db.sessionQueries

    override fun observeAll(): Flow<List<SessionInfo>> =
        q.selectAll(::sessionInfo)
            .asFlow().mapToList(io)

    override fun observeDeleted(): Flow<List<DeletedSession>> =
        q.selectDeleted { id, name, event, sortOrder, category, phases, splitInput, deletedAt ->
            DeletedSession(sessionInfo(id, name, event, sortOrder, category, phases, splitInput), deletedAt ?: 0)
        }.asFlow().mapToList(io)

    override suspend fun get(id: String): SessionInfo? = withContext(io) {
        q.selectById(id, ::sessionInfo).executeAsOneOrNull()
    }

    override suspend fun create(name: String, event: String, category: String, phases: List<String>): SessionInfo = withContext(io) {
        db.transactionWithResult {
            val order = q.topSortOrder().executeAsOne()
            val clean = Phases.normalize(phases)
            val session = SessionInfo(newId(), name, event, order.toInt(), category, clean)
            q.insert(session.id, name, event, category, Phases.toJson(clean), order, clock())
            session
        }
    }

    override suspend fun rename(id: String, name: String) = io.exec { q.rename(name, clock(), id) }

    override suspend fun setPhases(id: String, phases: List<String>) =
        io.exec { q.setPhases(Phases.toJson(Phases.normalize(phases)), clock(), id) }

    override suspend fun setSplitInput(id: String, input: SplitInput) = io.exec { q.setSplitInput(input.name, clock(), id) }

    override suspend fun setCategory(id: String, category: String) = io.exec { q.setCategory(category, clock(), id) }

    override suspend fun setEvent(id: String, event: String) = io.exec { q.setEvent(event, clock(), id) }

    override suspend fun reorder(ids: List<String>) = withContext(io) {
        val now = clock()
        db.transaction { ids.forEachIndexed { i, id -> q.setSortOrder(i.toLong(), now, id) } }
    }

    override suspend fun delete(id: String) = io.exec { q.softDelete(clock(), id) }

    override suspend fun restore(id: String) = io.exec { q.restore(clock(), id) }
}

class SqlSolveRepository(
    private val db: CubeTraceDatabase,
    private val clock: Clock = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SolveRepository {
    private val solves = db.solveQueries
    private val splits = db.splitQueries

    override fun observeSession(sessionId: String): Flow<List<Solve>> =
        combine(
            solves.selectBySession(sessionId).asFlow().mapToList(io),
            splits.selectBySession(sessionId).asFlow().mapToList(io),
        ) { rows, splitRows ->
            val bySolve = splitRows.groupBy({ it.solve_id }, { it.toModel() })
            rows.map { it.toModel(bySolve[it.id].orEmpty()) }
        }

    override fun observeSessions(sessionIds: List<String>): Flow<List<Solve>> =
        combine(
            solves.selectBySessions(sessionIds).asFlow().mapToList(io),
            splits.selectBySessions(sessionIds).asFlow().mapToList(io),
        ) { rows, splitRows ->
            val bySolve = splitRows.groupBy({ it.solve_id }, { it.toModel() })
            rows.map { it.toModel(bySolve[it.id].orEmpty()) }
        }

    override fun observeCounts(): Flow<Map<String, Int>> =
        solves.countBySession { sessionId, n -> sessionId to n.toInt() }.asFlow().mapToList(io).map { it.toMap() }

    override suspend fun get(id: String): Solve? = withContext(io) {
        solves.selectById(id).executeAsOneOrNull()?.let { row ->
            row.toModel(splits.selectBySolve(id).executeAsList().map { it.toModel() })
        }
    }

    override suspend fun add(sessionId: String, solve: Solve) = withContext(io) {
        db.transaction { insert(sessionId, solve, clock()) }
    }

    override suspend fun addAll(sessionId: String, solves: List<Solve>, rounds: List<CompRound>) = withContext(io) {
        val now = clock()
        db.transaction {
            // Rounds first: solves reference them.
            for (r in rounds) {
                db.compRoundQueries.insertImported(r.id, sessionId, r.event, r.startedAt, r.completedAt, r.abandonedAt, now)
            }
            solves.forEach { insert(sessionId, it, now) }
        }
    }

    private fun insert(sessionId: String, s: Solve, now: Long) {
        solves.insert(
            id = s.id, sessionId = sessionId, timeMs = s.timeMs, penalty = s.penalty.name,
            scramble = s.scramble, event = s.event, mode = s.mode.name, roundId = s.roundId,
            cubeId = s.cubeId, comment = s.comment, solvedAt = s.solvedAt, retryOf = s.retryOf,
            source = s.source.name, importKey = null, trainingCase = s.trainingCase, now = now,
        )
        for (split in s.splits) {
            splits.insert(newId(), s.id, split.phase, split.offsetMs, split.source.name, if (split.edited) 1 else 0, now)
        }
    }

    override suspend fun setPenalty(id: String, penalty: Penalty) = io.exec { solves.setPenalty(penalty.name, clock(), id) }

    override suspend fun setComment(id: String, comment: String) = io.exec { solves.setComment(comment, clock(), id) }

    override suspend fun setSplits(splits: Map<String, List<Split>>) = withContext(io) {
        val now = clock()
        db.transaction {
            for ((solveId, list) in splits) {
                this@SqlSolveRepository.splits.softDeleteBySolve(now, solveId)
                for (split in list.sortedBy { it.offsetMs }) {
                    this@SqlSolveRepository.splits.insert(newId(), solveId, split.phase, split.offsetMs, split.source.name, if (split.edited) 1 else 0, now)
                }
            }
        }
    }

    override suspend fun delete(id: String) = withContext(io) {
        db.transaction {
            val row = solves.selectById(id).executeAsOneOrNull() ?: return@transaction
            val roundId = row.round_id
            val rounds = if (roundId == null) emptyList() else
                db.compRoundQueries.selectBySession(row.session_id).executeAsList().map { it.toModel() }
            check(ModeRules.canDelete(row.toModel(emptyList()), rounds)) { "Only comp solves of the current round can be deleted" }
            val now = clock()
            solves.softDelete(now, id)
            // The next comp solve fills the gap.
            if (roundId != null) db.compRoundQueries.reopen(now, roundId)
        }
    }

    override suspend fun restore(id: String) = withContext(io) {
        db.transaction {
            val row = solves.selectAnyById(id).executeAsOneOrNull() ?: return@transaction
            val roundId = row.round_id
            fun roundSize() = roundId?.let { solves.selectIdsByRound(it).executeAsList().size } ?: 0
            if (roundSize() >= COMP_ROUND_SIZE) return@transaction // the gap was already filled
            val now = clock()
            solves.restore(now, id)
            if (roundId != null && roundSize() >= COMP_ROUND_SIZE) {
                val round = db.compRoundQueries.selectById(roundId).executeAsOneOrNull()
                if (round != null && round.abandoned_at == null) db.compRoundQueries.complete(now, roundId)
            }
        }
    }
}

class SqlCompRoundRepository(
    private val db: CubeTraceDatabase,
    private val clock: Clock = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : CompRoundRepository {
    private val q = db.compRoundQueries

    override fun observeSession(sessionId: String): Flow<List<CompRound>> =
        q.selectBySession(sessionId).asFlow().mapToList(io).map { rows -> rows.map { it.toModel() } }

    override fun observeSessions(sessionIds: List<String>): Flow<List<CompRound>> =
        q.selectBySessions(sessionIds).asFlow().mapToList(io).map { rows -> rows.map { it.toModel() } }

    override suspend fun openRound(sessionId: String): CompRound? = withContext(io) {
        q.selectOpen(sessionId).executeAsOneOrNull()?.toModel()
    }

    override suspend fun openOrStart(sessionId: String, event: String): CompRound = withContext(io) {
        db.transactionWithResult {
            // Safety net: a round that already has its 5 solves but missed completing is
            // completed now, so a 6th solve starts the next round instead of joining it.
            val open = q.selectOpen(sessionId).executeAsOneOrNull()
            val full = open != null && db.solveQueries.selectIdsByRound(open.id).executeAsList().size >= COMP_ROUND_SIZE
            if (full) q.complete(clock(), open!!.id)
            open?.takeUnless { full }?.toModel() ?: run {
                val id = newId()
                q.insert(id, sessionId, event, clock())
                q.selectBySession(sessionId).executeAsList().first { it.id == id }.toModel()
            }
        }
    }

    override suspend fun solveIds(roundId: String): List<String> = withContext(io) {
        db.solveQueries.selectIdsByRound(roundId).executeAsList()
    }

    override suspend fun complete(roundId: String) = io.exec { q.complete(clock(), roundId) }

    override suspend fun abandon(roundId: String) = io.exec { q.abandon(clock(), roundId) }
}

class SqlSettingsRepository(
    private val db: CubeTraceDatabase,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SettingsRepository {
    private val q = db.settingQueries
    private val writeLock = Mutex()

    override fun observe(): Flow<AppSettings> =
        q.selectValue(KEY).asFlow().map { withContext(io) { AppSettings.fromJson(it.executeAsOneOrNull()) } }
            .distinctUntilChanged()

    override suspend fun get(): AppSettings = withContext(io) { AppSettings.fromJson(q.selectValue(KEY).executeAsOneOrNull()) }

    override suspend fun update(transform: (AppSettings) -> AppSettings) = writeLock.withLock {
        val next = transform(get())
        io.exec { q.upsert(KEY, next.toJson()) }
    }

    private companion object {
        const val KEY = "app"
    }
}

private fun SolveRow.toModel(splits: List<Split>) = Solve(
    timeMs = time_ms,
    penalty = Penalty.valueOf(penalty),
    solvedAt = solved_at,
    scramble = scramble,
    comment = comment,
    id = id,
    event = event,
    cubeId = cube_id,
    retryOf = retry_of,
    splits = splits,
    source = SolveSource.valueOf(source),
    mode = SolveMode.valueOf(mode),
    roundId = round_id,
    trainingCase = training_case,
)

private fun sessionInfo(id: String, name: String, event: String, sortOrder: Long, category: String, phases: String, splitInput: String) =
    SessionInfo(
        id, name, event, sortOrder.toInt(), category, Phases.fromJson(phases),
        SplitInput.parse(splitInput),
    )

private fun SplitRow.toModel() = Split(phase, offset_ms, SplitSource.valueOf(source), edited != 0L)

private fun Comp_round.toModel() = CompRound(id, session_id, event, started_at, completed_at, abandoned_at)

/** Runs a write on [this] dispatcher and discards SQLDelight's row count. */
private suspend inline fun CoroutineDispatcher.exec(crossinline block: () -> Any?) {
    withContext(this) { block() }
}

class SqlTrainerRepository(
    private val db: CubeTraceDatabase,
    private val clock: Clock = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : TrainerRepository {
    private val q = db.trainerCaseQueries

    override fun observeAll(): Flow<Map<String, TrainerCaseState>> =
        q.selectAll(::trainerState).asFlow().mapToList(io).map { list -> list.associateBy { it.caseKey } }

    override suspend fun all(): List<TrainerCaseState> = withContext(io) { q.selectAll(::trainerState).executeAsList() }

    override suspend fun setStatus(caseKey: String, status: CaseStatus) = io.exec { q.upsertStatus(caseKey, status.name, clock()) }

    override suspend fun setStatuses(caseKeys: Collection<String>, status: CaseStatus) = withContext(io) {
        val now = clock()
        db.transaction { for (key in caseKeys) q.upsertStatus(key, status.name, now) }
    }

    override suspend fun setAlg(caseKey: String, alg: String?) = io.exec { q.upsertAlg(caseKey, alg?.trim()?.ifEmpty { null }, clock()) }

    override suspend fun putAll(states: List<TrainerCaseState>) = withContext(io) {
        val now = clock()
        db.transaction {
            for (s in states) {
                q.upsertStatus(s.caseKey, s.status.name, now)
                q.upsertAlg(s.caseKey, s.alg, now)
            }
        }
    }
}

private fun trainerState(caseKey: String, status: String, alg: String?) =
    TrainerCaseState(caseKey, runCatching { CaseStatus.valueOf(status) }.getOrDefault(CaseStatus.NOT_LEARNED), alg)

class SqlDetectLabelRepository(
    private val db: CubeTraceDatabase,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : DetectLabelRepository {
    private val q = db.detectLabelQueries

    override suspend fun add(label: DetectLabel) = io.exec {
        with(label) {
            q.insert(id, sessionId, kind.name, suggested, confidence, candidates, reason, chosen, detectorVersion.toLong(), createdAt, createdAt)
        }
    }

    override suspend fun all(): List<DetectLabel> = withContext(io) {
        q.selectAll { id, sessionId, kind, suggested, confidence, candidates, reason, chosen, version, createdAt ->
            DetectLabel(
                id, sessionId, runCatching { DetectLabel.Kind.valueOf(kind) }.getOrDefault(DetectLabel.Kind.UNSURE),
                suggested, confidence, candidates, reason, chosen, version.toInt(), createdAt,
            )
        }.executeAsList()
    }
}
