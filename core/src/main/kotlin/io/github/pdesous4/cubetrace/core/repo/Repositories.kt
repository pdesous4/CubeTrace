package io.github.pdesous4.cubetrace.core.repo

import io.github.pdesous4.cubetrace.core.model.AppSettings
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.CompRound
import io.github.pdesous4.cubetrace.core.detect.DetectLabel
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.SplitInput
import io.github.pdesous4.cubetrace.core.train.CaseStatus
import io.github.pdesous4.cubetrace.core.train.TrainerCaseState
import kotlinx.coroutines.flow.Flow

/*
 * Storage interfaces. The desktop app implements them with SQLDelight; a
 * future server or sync layer can implement them differently. Rules:
 * - Deletes are soft (deleted_at) so they can be undone and synced.
 * - Every write bumps updated_at.
 * - Observed lists never include deleted rows.
 */

/** A session without its solves. */
data class SessionInfo(
    val id: String,
    val name: String,
    /** WCA event code, e.g. "333". */
    val event: String,
    val sortOrder: Int,
    /** Full solves or a kind of training. See [Categories]. */
    val category: String = Categories.FULL,
    /** Phases the timer splits solves into; empty = no splits. See [io.github.pdesous4.cubetrace.core.model.Phases]. */
    val phases: List<String> = emptyList(),
    /** What marks the end of each phase: the stop key or a sound (plan §5.9). Only used with [phases]. */
    val splitInput: SplitInput = SplitInput.KEY,
)

/** A soft-deleted session that can be restored. */
data class DeletedSession(val session: SessionInfo, val deletedAt: Long)

interface SessionRepository {
    /** Sessions in display order. */
    fun observeAll(): Flow<List<SessionInfo>>

    /** Deleted sessions, most recently deleted first. */
    fun observeDeleted(): Flow<List<DeletedSession>>

    suspend fun get(id: String): SessionInfo?

    /** Adds a session at the top of the list (newest first). */
    suspend fun create(
        name: String, event: String, category: String = Categories.FULL, phases: List<String> = emptyList(),
    ): SessionInfo

    suspend fun rename(id: String, name: String)

    /** Sets the phases the timer splits solves into (empty = no splits). Recorded splits are kept. */
    suspend fun setPhases(id: String, phases: List<String>)

    suspend fun setSplitInput(id: String, input: SplitInput)

    suspend fun setCategory(id: String, category: String)

    /** Changes the WCA event code, which moves the session into that event's "All" group. */
    suspend fun setEvent(id: String, event: String)

    /** Sets the display order to the order of [ids]. */
    suspend fun reorder(ids: List<String>)

    /** Soft-deletes the session and hides its solves with it. */
    suspend fun delete(id: String)

    suspend fun restore(id: String)
}

interface SolveRepository {
    /** A session's solves with their splits, oldest first. */
    fun observeSession(sessionId: String): Flow<List<Solve>>

    /** Solves of several sessions merged, oldest first (combined stats). */
    fun observeSessions(sessionIds: List<String>): Flow<List<Solve>>

    /** Number of (not deleted) solves per session id, both modes. Sessions without solves are missing. */
    fun observeCounts(): Flow<Map<String, Int>>

    suspend fun get(id: String): Solve?

    suspend fun add(sessionId: String, solve: Solve)

    /**
     * Adds many solves in one transaction (imports), after creating the comp [rounds] they
     * belong to in the same session (their own session ids are ignored).
     */
    suspend fun addAll(sessionId: String, solves: List<Solve>, rounds: List<CompRound> = emptyList())

    suspend fun setPenalty(id: String, penalty: Penalty)

    suspend fun setComment(id: String, comment: String)

    /**
     * Replaces the splits of each solve id in [splits] (an empty list removes them), in one
     * transaction. The old split rows are soft-deleted.
     */
    suspend fun setSplits(splits: Map<String, List<Split>>)

    /**
     * Soft delete. Throws [IllegalStateException] for a comp solve outside the
     * current round (see ModeRules.canDelete). Deleting from a finished round reopens it.
     */
    suspend fun delete(id: String)

    /** Undoes [delete]. A comp solve isn't restored into a full round; a round it fills completes again. */
    suspend fun restore(id: String)
}

interface CompRoundRepository {
    /** A session's rounds, oldest first. */
    fun observeSession(sessionId: String): Flow<List<CompRound>>

    /** Rounds of several sessions, oldest first. */
    fun observeSessions(sessionIds: List<String>): Flow<List<CompRound>>

    /** The session's unfinished round, if any. There is at most one. */
    suspend fun openRound(sessionId: String): CompRound?

    /** Returns the open round, or starts one. An open round that already has all its solves is completed first. */
    suspend fun openOrStart(sessionId: String, event: String): CompRound

    /** Ids of the round's solves, oldest first. */
    suspend fun solveIds(roundId: String): List<String>

    suspend fun complete(roundId: String)

    suspend fun abandon(roundId: String)
}

interface SettingsRepository {
    fun observe(): Flow<AppSettings>

    suspend fun get(): AppSettings

    suspend fun update(transform: (AppSettings) -> AppSettings)
}

/** Auto-detect suggestions and what the user kept, as training labels (plan §5.14). */
interface DetectLabelRepository {
    suspend fun add(label: DetectLabel)

    suspend fun all(): List<DetectLabel>
}

/** Trainer state per case (plan §5.15). Cases without a row are not learned, with the default alg. */
interface TrainerRepository {
    /** Every stored case state, by case key. */
    fun observeAll(): Flow<Map<String, TrainerCaseState>>

    suspend fun all(): List<TrainerCaseState>

    suspend fun setStatus(caseKey: String, status: CaseStatus)

    /** Sets every case in [caseKeys] to [status], in one transaction. */
    suspend fun setStatuses(caseKeys: Collection<String>, status: CaseStatus)

    /** The chosen alg; null goes back to the default. */
    suspend fun setAlg(caseKey: String, alg: String?)

    /** Restores states from a backup or export, in one transaction (each replaces the stored one). */
    suspend fun putAll(states: List<TrainerCaseState>)
}
