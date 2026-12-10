package io.github.pdesous4.cubetrace.desktop.data

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.desktop.AppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val CSTIMER = """
    {
      "session1": [
        [[0, 12340], "R U R' U'", "", 1700000000],
        [[2000, 10000], "F2 B2", "nice", 1700000060],
        [[-1, 9000], "L D", "", 1700000120]
      ],
      "session2": [[[0, 4000], "R U", "", 1700000000]],
      "properties": {
        "sessionData": "{\"1\":{\"name\":\"3x3 main\",\"opt\":{},\"rank\":1},\"2\":{\"name\":\"2x2\",\"opt\":{\"scrType\":\"222so\"},\"rank\":2}}"
      }
    }
""".trimIndent()

class ImportExportTest {
    private val dir = Files.createTempDirectory("cubetrace-test")
    private val container = AppContainer(Databases.inMemory(), dir.resolve("backups"))
    private var now = 1_800_000_000_000L
    private val data = ImportExport(container, clock = { now })

    private fun file(name: String, text: String) = dir.resolve(name).also { Files.writeString(it, text) }

    @Test fun `csTimer import into new sessions, then re-import skips everything`() = runBlocking {
        val found = data.read(file("cstimer.txt", CSTIMER))
        assertEquals(listOf("3x3 main" to null, "2x2" to "222"), found.map { it.name to it.event })

        assertEquals(3, data.import(found[0], ImportTarget.New("3x3 main", "333")).added)
        val session = container.sessions.observeAll().first().single()
        val solves = container.solves.observeSession(session.id).first()
        assertEquals(listOf(Penalty.OK, Penalty.PLUS2, Penalty.DNF), solves.map { it.penalty })
        assertEquals("333", solves.first().event, "imported solves take the session's event")

        val again = data.read(file("cstimer.txt", CSTIMER))[0]
        assertEquals(3, data.plan(again, ImportTarget.Existing(session.id)).duplicates)
        assertEquals(0, data.import(again, ImportTarget.Existing(session.id)).added)
        assertEquals(3, container.solves.observeSession(session.id).first().size)
    }

    @Test fun `JSON export restores into an empty database`() = runBlocking {
        val s = container.sessions.create("Main", "333")
        container.solves.addAll(s.id, listOf(Solve(timeMs = 11_000, solvedAt = 1, comment = "hi"), Solve(timeMs = 12_000, solvedAt = 2, penalty = Penalty.DNF)))
        val round = container.rounds.openOrStart(s.id, "333")
        container.solves.add(s.id, Solve(timeMs = 13_000, solvedAt = 3, mode = SolveMode.COMP, roundId = round.id))
        val exported = file("export.json", data.exportAllJson())

        val fresh = AppContainer(Databases.inMemory())
        val restore = ImportExport(fresh)
        val found = restore.read(exported).single()
        assertEquals(3, restore.import(found, ImportTarget.New(found.name, found.event!!)).added)
        val back = fresh.solves.observeSession(fresh.sessions.observeAll().first().single().id).first()
        assertEquals(listOf(11_000L, 12_000L, 13_000L), back.map { it.timeMs })
        assertEquals("hi", back[0].comment)
        assertEquals(Penalty.DNF, back[1].penalty)
    }

    @Test fun `restoring a backup keeps comp solves and their rounds, and re-importing adds nothing`() = runBlocking {
        val s = container.sessions.create("Main", "333")
        container.solves.add(s.id, Solve(timeMs = 9_000, solvedAt = 1))
        val done = container.rounds.openOrStart(s.id, "333")
        repeat(5) { container.solves.add(s.id, Solve(timeMs = 10_000L + it, solvedAt = 10L + it, mode = SolveMode.COMP, roundId = done.id)) }
        container.rounds.complete(done.id)
        val open = container.rounds.openOrStart(s.id, "333")
        container.solves.add(s.id, Solve(timeMs = 12_000, solvedAt = 20, mode = SolveMode.COMP, roundId = open.id))
        val exported = file("backup.json", data.exportAllJson())

        val fresh = AppContainer(Databases.inMemory())
        val restore = ImportExport(fresh)
        val found = restore.read(exported).single()
        assertEquals(7, restore.import(found, ImportTarget.New(found.name, found.event!!)).added)
        val session = fresh.sessions.observeAll().first().single()
        val back = fresh.solves.observeSession(session.id).first()
        assertEquals(listOf(SolveMode.PRACTICE) + List(6) { SolveMode.COMP }, back.map { it.mode })
        val rounds = fresh.rounds.observeSession(session.id).first()
        assertEquals(2, rounds.size)
        assertEquals(5, back.count { it.roundId == rounds[0].id })
        assertEquals(container.rounds.observeSession(s.id).first()[0].completedAt, rounds[0].completedAt, "keeps its finish time")
        assertEquals(rounds[1].id, fresh.rounds.openRound(session.id)?.id, "the unfinished round can be continued")

        // Importing the same backup again changes nothing.
        val again = restore.read(exported).single()
        val plan = restore.plan(again, ImportTarget.Existing(session.id))
        assertEquals(0, plan.toAdd.size)
        assertEquals(7, plan.duplicates)
        assertEquals(0, restore.import(again, ImportTarget.Existing(session.id)).added)
        assertEquals(2, fresh.rounds.observeSession(session.id).first().size)
    }

    @Test fun `backups are written once a day and pruned to the newest few`() = runBlocking {
        assertNull(data.backupIfDue(), "nothing to back up without solves")
        val s = container.sessions.create("Main", "333")
        container.solves.add(s.id, Solve(timeMs = 10_000, solvedAt = 1))

        val first = data.backupIfDue()!!
        assertEquals(true, Files.readString(first).contains("\"format\": \"cubetrace\""))
        assertNull(data.backupIfDue(), "a recent backup exists")

        repeat(4) { now += 1_000; data.backupNow(keep = 3) }
        assertEquals(3, data.backups().size)
    }

    private val MULTI_PHASE = """
        {
          "session1": [
            [[0, 21014, 20600, 16913, 2577], "R U", "", 1700000000],
            [[0, 23225, 17989, 12939, 2799], "F2 B2", "", 1700000060]
          ],
          "properties": {"sessionData": "{\"1\":{\"name\":\"Splits\"}}"}
        }
    """.trimIndent()

    @Test fun `csTimer splits come along, a new session gets the phases and a re-import fills missing splits`() = runBlocking {
        val found = data.read(file("phases.txt", MULTI_PHASE)).single()
        assertEquals(2, data.import(found, ImportTarget.New("Splits", "333")).added)
        val session = container.sessions.observeAll().first().single()
        assertEquals(listOf("Cross", "F2L", "OLL", "PLL"), session.phases)
        assertEquals(listOf("Cross", "F2L", "OLL"), container.solves.observeSession(session.id).first()[0].splits.map { it.phase })

        // The same solves imported earlier without splits, into a session with its own phase names.
        val plain = container.sessions.create("Plain", "333", phases = listOf("C", "F", "O", "P"))
        container.solves.addAll(plain.id, found.solves.map { it.copy(id = "p-${it.scramble}", splits = emptyList()) })
        val result = data.import(found, ImportTarget.Existing(plain.id))
        assertEquals(ImportResult(added = 0, splitsAdded = 2, sessionId = plain.id), result)
        val filled = container.solves.observeSession(plain.id).first()
        assertEquals(listOf("C", "F", "O"), filled[0].splits.map { it.phase }, "renamed after the session's phases")
        assertEquals(ImportResult(0, 0), data.import(found, ImportTarget.Existing(plain.id)), "nothing left to do")
    }

    @Test fun `an existing session without phases takes the file's`() = runBlocking {
        val found = data.read(file("phases.txt", MULTI_PHASE)).single()
        val s = container.sessions.create("Main", "333")
        data.import(found, ImportTarget.Existing(s.id))
        assertEquals(listOf("Cross", "F2L", "OLL", "PLL"), container.sessions.get(s.id)?.phases)
    }

    @Test fun `throwaway containers never write backups`() = runBlocking {
        val memory = ImportExport(AppContainer(Databases.inMemory()))
        assertNull(memory.backupIfDue())
        assertEquals(emptyList(), memory.backups())
    }
}
