package io.github.pdesous4.cubetrace.desktop.data

import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.CompRoundWithSolves
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.SplitSource
import io.github.pdesous4.cubetrace.core.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlRepositoriesTest {
    private var now = 1_000L
    private val clock: Clock = { now++ }
    private val db = Databases.inMemory()
    private val io = Dispatchers.Unconfined
    private val sessions = SqlSessionRepository(db, clock, io)
    private val solves = SqlSolveRepository(db, clock, io)
    private val rounds = SqlCompRoundRepository(db, clock, io)
    private val settings = SqlSettingsRepository(db, io)

    @Test fun `sessions keep their category, which can be changed`() = runBlocking {
        val main = sessions.create("Main", "333")
        val f2l = sessions.create("F2L", "333", "f2l")
        assertEquals(listOf("f2l", Categories.FULL), sessions.observeAll().first().map { it.category })
        sessions.setCategory(f2l.id, "ZBLL")
        assertEquals("ZBLL", sessions.get(f2l.id)?.category)
        assertEquals(Categories.FULL, sessions.get(main.id)?.category)
    }

    @Test fun `a session's event can be changed`() = runBlocking {
        val s = sessions.create("OH", "333")
        sessions.setEvent(s.id, "333oh")
        assertEquals("333oh", sessions.get(s.id)?.event)
    }

    @Test fun `solves of several sessions merge by date with their splits`() = runBlocking {
        val a = sessions.create("A", "333")
        val b = sessions.create("B", "333")
        val c = sessions.create("C", "333")
        solves.add(a.id, Solve(10_000, solvedAt = 100, id = "a1"))
        solves.add(b.id, Solve(11_000, solvedAt = 50, id = "b1", splits = listOf(Split("cross", 1_000))))
        solves.add(a.id, Solve(12_000, solvedAt = 200, id = "a2"))
        solves.add(c.id, Solve(13_000, solvedAt = 150, id = "c1"))
        val merged = solves.observeSessions(listOf(a.id, b.id)).first()
        assertEquals(listOf("b1", "a1", "a2"), merged.map { it.id })
        assertEquals(listOf("cross"), merged[0].splits.map { it.phase })
    }

    @Test fun `solve counts per session skip deleted solves`() = runBlocking {
        val a = sessions.create("A", "333")
        val b = sessions.create("B", "333")
        sessions.create("Empty", "333")
        solves.add(a.id, Solve(10_000, id = "a1"))
        solves.add(a.id, Solve(11_000, id = "a2"))
        solves.add(b.id, Solve(12_000, id = "b1"))
        solves.delete("a2")
        assertEquals(mapOf(a.id to 1, b.id to 1), solves.observeCounts().first())
    }

    @Test fun `sessions are listed newest first, renamed, reordered and soft deleted`() = runBlocking {
        val a = sessions.create("Main", "333")
        val b = sessions.create("OH", "333oh")
        assertEquals(listOf("OH", "Main"), sessions.observeAll().first().map { it.name })

        sessions.rename(a.id, "3x3")
        sessions.reorder(listOf(a.id, b.id))
        assertEquals(listOf("3x3", "OH"), sessions.observeAll().first().map { it.name })

        sessions.delete(b.id)
        assertEquals(listOf("3x3"), sessions.observeAll().first().map { it.name })
        assertNull(sessions.get(b.id))
        val deleted = sessions.observeDeleted().first().single()
        assertEquals("OH", deleted.session.name)
        assertTrue(deleted.deletedAt > 0)
        sessions.restore(b.id)
        assertEquals(2, sessions.observeAll().first().size)
        assertTrue(sessions.observeDeleted().first().isEmpty())
    }

    @Test fun `a new session goes on top even after a manual reorder`() = runBlocking {
        val a = sessions.create("A", "333")
        val b = sessions.create("B", "333")
        sessions.reorder(listOf(a.id, b.id))
        sessions.create("C", "333")
        assertEquals(listOf("C", "A", "B"), sessions.observeAll().first().map { it.name })
    }

    @Test fun `deleted sessions list newest first and keep their solves`() = runBlocking {
        val a = sessions.create("A", "333")
        val b = sessions.create("B", "333")
        solves.add(b.id, Solve(10_000, solvedAt = 1))
        sessions.delete(a.id)
        sessions.delete(b.id)
        assertEquals(listOf("B", "A"), sessions.observeDeleted().first().map { it.session.name })
        assertEquals(1, solves.observeCounts().first()[b.id], "solves stay while the session is deleted")
        sessions.restore(b.id)
        assertEquals(1, solves.observeSession(b.id).first().size)
    }

    @Test fun `solves round trip with splits, in time order`() = runBlocking {
        val s = sessions.create("Main", "333")
        val later = Solve(12_340, solvedAt = 2_000, scramble = "R U", event = "333",
            splits = listOf(Split("cross", 1_500, SplitSource.MANUAL), Split("f2l", 7_000, SplitSource.AUDIO, edited = true)))
        val earlier = Solve(9_870, Penalty.PLUS2, solvedAt = 1_000, comment = "nice")
        solves.add(s.id, later)
        solves.add(s.id, earlier)

        assertEquals(listOf(earlier, later), solves.observeSession(s.id).first())
        assertEquals(later, solves.get(later.id))
    }

    @Test fun `penalty, comment, delete and undo`() = runBlocking {
        val s = sessions.create("Main", "333")
        val solve = Solve(10_000, solvedAt = 1)
        solves.add(s.id, solve)

        solves.setPenalty(solve.id, Penalty.DNF)
        solves.setComment(solve.id, "pop")
        assertEquals(solve.copy(penalty = Penalty.DNF, comment = "pop"), solves.get(solve.id))

        solves.delete(solve.id)
        assertTrue(solves.observeSession(s.id).first().isEmpty())
        solves.restore(solve.id)
        assertEquals(1, solves.observeSession(s.id).first().size)
    }

    @Test fun `comp solves can be deleted only in the current round, which reopens`() = runBlocking {
        val s = sessions.create("Main", "333")
        suspend fun compSolve(id: String): String {
            val round = rounds.openOrStart(s.id, "333")
            solves.add(s.id, Solve(10_000, mode = SolveMode.COMP, roundId = round.id, id = id))
            if (rounds.solveIds(round.id).size >= 5) rounds.complete(round.id)
            return round.id
        }
        val first = (1..5).map { compSolve("a$it") }.first()
        assertNull(rounds.openRound(s.id), "round of 5 completes")

        // The mis-start was the 5th solve: deleting it reopens the round for a redo.
        solves.delete("a5")
        assertEquals(first, rounds.openRound(s.id)?.id)
        solves.restore("a5")
        assertNull(rounds.openRound(s.id), "undo completes it again")
        solves.delete("a5")
        compSolve("redo")
        solves.restore("a5")
        assertEquals(listOf("a1", "a2", "a3", "a4", "redo"), rounds.solveIds(first), "no undo into a full round")

        // Once the next round starts, the earlier one is locked.
        compSolve("b1")
        assertFailsWith<IllegalStateException> { solves.delete("a1") }
        solves.delete("b1")
        assertEquals(5, rounds.solveIds(first).size)
        assertEquals(0, rounds.solveIds(rounds.openRound(s.id)!!.id).size)
    }

    @Test fun `comp round lifecycle`() = runBlocking {
        val s = sessions.create("Main", "333")
        val round = rounds.openOrStart(s.id, "333")
        assertEquals(round, rounds.openOrStart(s.id, "333"), "an open round is reused")

        val times = listOf(10_000L, 11_000, 9_000, 12_000, 10_500)
        times.forEachIndexed { i, t -> solves.add(s.id, Solve(t, solvedAt = 100L + i, mode = SolveMode.COMP, roundId = round.id)) }
        assertEquals(5, rounds.solveIds(round.id).size)
        rounds.complete(round.id)
        assertNull(rounds.openRound(s.id))

        val completed = rounds.observeSession(s.id).first().single()
        val withSolves = CompRoundWithSolves(completed, solves.observeSession(s.id).first())
        assertEquals(10_500.0, withSolves.result) // drop 9.00 and 12.00

        val next = rounds.openOrStart(s.id, "333")
        assertNotEquals(round.id, next.id)
        rounds.abandon(next.id)
        assertNull(rounds.openRound(s.id))
    }

    @Test fun `a full round that missed completing is completed before the next solve`() = runBlocking {
        val s = sessions.create("Main", "333")
        val round = rounds.openOrStart(s.id, "333")
        repeat(5) { solves.add(s.id, Solve(10_000, mode = SolveMode.COMP, roundId = round.id)) }
        // complete() never ran, as if saving the 5th solve failed halfway.
        val next = rounds.openOrStart(s.id, "333")
        assertNotEquals(round.id, next.id)
        val all = rounds.observeSession(s.id).first()
        assertTrue(all.first { it.id == round.id }.completedAt != null)
        assertEquals(next.id, rounds.openRound(s.id)?.id)
    }

    @Test fun `settings default, update and survive bad json`() = runBlocking {
        assertEquals(ThemeMode.SYSTEM, settings.get().theme)
        settings.update { it.copy(theme = ThemeMode.DARK, armDelayMs = 450) }
        assertEquals(ThemeMode.DARK, settings.observe().first().theme)
        assertEquals(450, settings.get().armDelayMs)

        db.settingQueries.upsert("app", "{not json")
        assertEquals(ThemeMode.SYSTEM, settings.get().theme)
    }

    @Test fun `session phases are stored, changed and cleared`() = runBlocking {
        val s = sessions.create("Main", "333", phases = listOf("Cross", "F2L", "OLL", "PLL"))
        assertEquals(listOf("Cross", "F2L", "OLL", "PLL"), sessions.get(s.id)?.phases)
        sessions.setPhases(s.id, listOf("Memo", " Execution "))
        assertEquals(listOf("Memo", "Execution"), sessions.observeAll().first().single().phases)
        sessions.setPhases(s.id, emptyList())
        assertEquals(emptyList(), sessions.get(s.id)?.phases)
        assertEquals(emptyList(), sessions.create("Plain", "333").phases)
    }

    @Test fun `replacing splits soft-deletes the old ones`() = runBlocking {
        val s = sessions.create("Main", "333")
        solves.add(s.id, Solve(10_000, id = "a", splits = listOf(Split("Cross", 2_000), Split("F2L", 7_000))))
        solves.add(s.id, Solve(11_000, id = "b"))

        solves.setSplits(mapOf("a" to listOf(Split("F2L", 6_500, edited = true), Split("Cross", 1_900, edited = true)), "b" to listOf(Split("Cross", 3_000))))
        val (a, b) = solves.observeSession(s.id).first()
        assertEquals(listOf(1_900L, 6_500L), a.splits.map { it.offsetMs })
        assertTrue(a.splits.all { it.edited })
        assertEquals(listOf("Cross"), b.splits.map { it.phase })
        assertEquals(2, db.splitQueries.selectBySolve("a").executeAsList().size, "only the 2 new rows are live")

        solves.setSplits(mapOf("a" to emptyList()))
        assertTrue(solves.get("a")!!.splits.isEmpty())
    }

    @Test fun `foreign keys are enforced`() {
        assertFailsWith<Exception> {
            runBlocking { solves.add("no-such-session", Solve(1_000)) }
        }
    }

    @Test fun `bulk insert is fast enough for big imports`() = runBlocking {
        val s = sessions.create("Import", "333")
        val start = System.nanoTime()
        solves.addAll(s.id, List(20_000) { Solve(10_000L + it, solvedAt = it.toLong()) })
        val loaded = solves.observeSession(s.id).first()
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(20_000, loaded.size)
        assertTrue(ms < 5_000, "20k insert + load took $ms ms")
    }
}
