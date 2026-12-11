package io.github.pdesous4.cubetrace.desktop.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.desktop.db.CubeTraceDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.github.pdesous4.cubetrace.core.parse.importText

class MigrationTest {
    @Test fun `a v1 database gets session categories, existing sessions as full solves`() = runBlocking {
        val file = Files.createTempDirectory("cubetrace-migration").resolve("cubetrace.db")
        // The v1 session table as it shipped, with one row, at user_version 1.
        JdbcSqliteDriver("jdbc:sqlite:$file").use { v1 ->
            v1.execute(null, """
                CREATE TABLE session (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, event TEXT NOT NULL, sort_order INTEGER NOT NULL,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER
                )
            """.trimIndent(), 0)
            v1.execute(null, "INSERT INTO session VALUES ('s1', 'Main', '333', 0, 1, 1, NULL)", 0)
            v1.execute(null, SOLVE_V1, 0)
            v1.execute(null, "PRAGMA user_version = 1", 0)
        }

        val sessions = SqlSessionRepository(Databases.open(file), io = Dispatchers.Unconfined)
        assertEquals(listOf("Main" to Categories.FULL), sessions.observeAll().first().map { it.name to it.category })
        sessions.create("F2L", "333", "f2l")
        assertEquals(9L, CubeTraceDatabase.Schema.version)
    }

    @Test fun `a v3 database gets session phases, existing sessions without splits`() = runBlocking {
        val file = Files.createTempDirectory("cubetrace-migration-v3").resolve("cubetrace.db")
        JdbcSqliteDriver("jdbc:sqlite:$file").use { v3 ->
            v3.execute(null, """
                CREATE TABLE session (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, event TEXT NOT NULL, sort_order INTEGER NOT NULL,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER,
                    category TEXT NOT NULL DEFAULT 'full'
                )
            """.trimIndent(), 0)
            v3.execute(null, "INSERT INTO session (id, name, event, sort_order, created_at, updated_at) VALUES ('s1', 'Main', '333', 0, 1, 1)", 0)
            v3.execute(null, SOLVE_V1, 0)
            v3.execute(null, "PRAGMA user_version = 3", 0)
        }

        val sessions = SqlSessionRepository(Databases.open(file), io = Dispatchers.Unconfined)
        assertEquals(listOf("Main" to emptyList<String>()), sessions.observeAll().first().map { it.name to it.phases })
        sessions.setPhases("s1", listOf("Cross", "F2L", "OLL", "PLL"))
        assertEquals(4, sessions.get("s1")?.phases?.size)
    }

    @Test fun `a v2 database lists sessions newest first`() = runBlocking {
        val file = Files.createTempDirectory("cubetrace-migration-v2").resolve("cubetrace.db")
        JdbcSqliteDriver("jdbc:sqlite:$file").use { v2 ->
            v2.execute(null, """
                CREATE TABLE session (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, event TEXT NOT NULL, sort_order INTEGER NOT NULL,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER,
                    category TEXT NOT NULL DEFAULT 'full'
                )
            """.trimIndent(), 0)
            // Old order is oldest first. "Imp A" and "Imp B" came from one import in the same millisecond.
            v2.execute(null, """
                INSERT INTO session (id, name, event, sort_order, created_at, updated_at) VALUES
                ('s1', 'Oldest', '333', 0, 100, 100),
                ('s2', 'Imp A', '333', 1, 200, 200),
                ('s3', 'Imp B', '333', 2, 200, 200),
                ('s4', 'Newest', '222', 3, 300, 300)
            """.trimIndent(), 0)
            v2.execute(null, SOLVE_V1, 0)
            v2.execute(null, "PRAGMA user_version = 2", 0)
        }

        val sessions = SqlSessionRepository(Databases.open(file), io = Dispatchers.Unconfined)
        assertEquals(listOf("Newest", "Imp B", "Imp A", "Oldest"), sessions.observeAll().first().map { it.name })
        sessions.create("Fresh", "333")
        assertEquals("Fresh", sessions.observeAll().first().first().name)
    }

    @Test fun `data from before the rename moves to the new folder and file names`() {
        val root = Files.createTempDirectory("cubetrace-rename")
        val legacy = root.resolve("CubeStats").also { Files.createDirectories(it.resolve("backups")) }
        Files.writeString(legacy.resolve("cubestats.db"), "db")
        Files.writeString(legacy.resolve("backups/cubestats-20261201-090000.json"), "{}")
        val dir = root.resolve("CubeTrace")

        migrateLegacyData(legacy, dir)

        assertFalse(Files.exists(legacy))
        assertEquals("db", Files.readString(dir.resolve("cubetrace.db")))
        assertTrue(Files.exists(dir.resolve("backups/cubetrace-20261201-090000.json")))
        migrateLegacyData(legacy, dir) // running again is harmless
        assertEquals("db", Files.readString(dir.resolve("cubetrace.db")))
    }

    @Test fun `a v4 database gets training cases and trainer state, existing solves untagged`() = runBlocking {
        val file = Files.createTempDirectory("cubetrace-migration-v4").resolve("cubetrace.db")
        JdbcSqliteDriver("jdbc:sqlite:$file").use { v4 ->
            v4.execute(null, """
                CREATE TABLE session (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, event TEXT NOT NULL, sort_order INTEGER NOT NULL,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER,
                    category TEXT NOT NULL DEFAULT 'full', phases TEXT NOT NULL DEFAULT ''
                )
            """.trimIndent(), 0)
            v4.execute(null, SOLVE_V1, 0)
            v4.execute(null, """
                CREATE TABLE split (
                    id TEXT NOT NULL PRIMARY KEY, solve_id TEXT NOT NULL, phase TEXT NOT NULL, offset_ms INTEGER NOT NULL,
                    source TEXT NOT NULL, edited INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER
                )
            """.trimIndent(), 0)
            v4.execute(null, "INSERT INTO session (id, name, event, sort_order, created_at, updated_at, category) VALUES ('s1', 'OLL', '333', 0, 1, 1, 'oll')", 0)
            v4.execute(null, "INSERT INTO solve (id, session_id, time_ms, penalty, mode, source, created_at, updated_at) VALUES ('a', 's1', 2500, 'OK', 'PRACTICE', 'TIMER', 1, 1)", 0)
            v4.execute(null, "PRAGMA user_version = 4", 0)
        }

        val db = Databases.open(file)
        val solves = SqlSolveRepository(db, io = Dispatchers.Unconfined)
        assertEquals(listOf<String?>(null), solves.observeSession("s1").first().map { it.trainingCase })
        solves.add("s1", io.github.pdesous4.cubetrace.core.model.Solve(timeMs = 2100, solvedAt = 5, trainingCase = "oll:27"))
        assertEquals(listOf(null, "oll:27"), solves.observeSession("s1").first().map { it.trainingCase })

        val trainer = SqlTrainerRepository(db, io = Dispatchers.Unconfined)
        trainer.setStatus("oll:27", io.github.pdesous4.cubetrace.core.train.CaseStatus.LEARNING)
        trainer.setAlg("oll:27", "R U R' U R U2 R'")
        assertEquals(
            io.github.pdesous4.cubetrace.core.train.TrainerCaseState("oll:27", io.github.pdesous4.cubetrace.core.train.CaseStatus.LEARNING, "R U R' U R U2 R'"),
            trainer.observeAll().first()["oll:27"],
        )

        // Several at once: statuses change, chosen algs stay.
        trainer.setStatuses(listOf("oll:27", "oll:21", "pll:Ua"), io.github.pdesous4.cubetrace.core.train.CaseStatus.LEARNED)
        val after = trainer.observeAll().first()
        assertEquals(setOf("oll:27", "oll:21", "pll:Ua"), after.filterValues { it.status.name == "LEARNED" }.keys)
        assertEquals("R U R' U R U2 R'", after["oll:27"]?.alg)
    }

    @Test fun `a v5 database moves F2L case tags to the standard numbering`() = runBlocking {
        val file = Files.createTempDirectory("cubetrace-migration-v5").resolve("cubetrace.db")
        JdbcSqliteDriver("jdbc:sqlite:$file").use { v5 ->
            v5.execute(null, """
                CREATE TABLE session (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, event TEXT NOT NULL, sort_order INTEGER NOT NULL,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER,
                    category TEXT NOT NULL DEFAULT 'full', phases TEXT NOT NULL DEFAULT ''
                )
            """.trimIndent(), 0)
            v5.execute(null, SOLVE_V1, 0)
            v5.execute(null, "ALTER TABLE solve ADD COLUMN training_case TEXT", 0)
            v5.execute(null, """
                CREATE TABLE split (
                    id TEXT NOT NULL PRIMARY KEY, solve_id TEXT NOT NULL, phase TEXT NOT NULL, offset_ms INTEGER NOT NULL,
                    source TEXT NOT NULL, edited INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER
                )
            """.trimIndent(), 0)
            v5.execute(null, """
                CREATE TABLE trainer_case (
                    case_key TEXT NOT NULL PRIMARY KEY, status TEXT NOT NULL, alg TEXT,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER
                )
            """.trimIndent(), 0)
            v5.execute(null, "INSERT INTO session (id, name, event, sort_order, created_at, updated_at, category) VALUES ('s1', 'Last slot', '333', 0, 1, 1, 'ls')", 0)
            for ((id, tag) in listOf("a" to "f2l:15", "b" to "f2l:16", "c" to "f2l:30", "d" to "f2l:4", "e" to "oll:27")) {
                v5.execute(null, "INSERT INTO solve (id, session_id, time_ms, penalty, mode, source, created_at, updated_at, solved_at, training_case) VALUES ('$id', 's1', 1000, 'OK', 'PRACTICE', 'TIMER', 1, 1, ${id[0].code}, '$tag')", 0)
            }
            v5.execute(null, "INSERT INTO trainer_case VALUES ('f2l:15', 'LEARNED', NULL, 1, 1, NULL), ('f2l:16', 'LEARNING', 'U R U R''', 1, 1, NULL)", 0)
            v5.execute(null, "PRAGMA user_version = 5", 0)
        }

        val db = Databases.open(file)
        val tags = SqlSolveRepository(db, io = Dispatchers.Unconfined).observeSession("s1").first().map { it.trainingCase }
        assertEquals(listOf("f2l:16", "f2l:15", "f2l:31", "f2l:4", "oll:27"), tags)
        val trainer = SqlTrainerRepository(db, io = Dispatchers.Unconfined).observeAll().first()
        assertEquals("LEARNED", trainer["f2l:16"]?.status?.name)
        assertEquals("U R U R'", trainer["f2l:15"]?.alg)
        // 8.sqm: per-case statuses cover every slot; algs stay on the FR key.
        for (slot in listOf("FL", "BR", "BL")) {
            assertEquals("LEARNED", trainer["f2l:16@$slot"]?.status?.name)
            assertEquals("LEARNING", trainer["f2l:15@$slot"]?.status?.name)
            assertEquals(null, trainer["f2l:15@$slot"]?.alg)
        }
    }

    @Test fun `a v6 database gets auto-detect labels`() = runBlocking {
        val file = Files.createTempDirectory("cubetrace-migration-v6").resolve("cubetrace.db")
        // 6.sqm just adds a table; later migrations only need the session and trainer_case tables.
        JdbcSqliteDriver("jdbc:sqlite:$file").use { v6 ->
            v6.execute(null, """
                CREATE TABLE session (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, event TEXT NOT NULL, sort_order INTEGER NOT NULL,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER,
                    category TEXT NOT NULL DEFAULT 'full', phases TEXT NOT NULL DEFAULT ''
                )
            """.trimIndent(), 0)
            v6.execute(null, TRAINER_CASE_V4, 0)
            v6.execute(null, "PRAGMA user_version = 6", 0)
        }

        val labels = SqlDetectLabelRepository(Databases.open(file), io = Dispatchers.Unconfined)
        assertEquals(emptyList(), labels.all())
        val tie = io.github.pdesous4.cubetrace.core.detect.Detection.Tie(
            "oll", "ll", "OLL or LL.",
            listOf(io.github.pdesous4.cubetrace.core.detect.Candidate("oll", 0.5), io.github.pdesous4.cubetrace.core.detect.Candidate("ll", 0.4)),
        )
        val label = io.github.pdesous4.cubetrace.core.detect.DetectLabel.of("s1", tie, "ll", now = 42)
        labels.add(label)
        assertEquals(listOf(label), labels.all())
    }

    @Test fun `a v7 database gets split inputs, existing sessions on the stop key`() = runBlocking {
        val file = Files.createTempDirectory("cubetrace-migration-v7").resolve("cubetrace.db")
        JdbcSqliteDriver("jdbc:sqlite:$file").use { v7 ->
            v7.execute(null, """
                CREATE TABLE session (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, event TEXT NOT NULL, sort_order INTEGER NOT NULL,
                    created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER,
                    category TEXT NOT NULL DEFAULT 'full', phases TEXT NOT NULL DEFAULT ''
                )
            """.trimIndent(), 0)
            v7.execute(null, """INSERT INTO session (id, name, event, sort_order, created_at, updated_at, phases) VALUES ('s1', 'CFOP', '333', 0, 1, 1, '["Cross","F2L","OLL","PLL"]')""", 0)
            v7.execute(null, TRAINER_CASE_V4, 0)
            v7.execute(null, "PRAGMA user_version = 7", 0)
        }

        val sessions = SqlSessionRepository(Databases.open(file), io = Dispatchers.Unconfined)
        assertEquals(io.github.pdesous4.cubetrace.core.model.SplitInput.KEY, sessions.get("s1")?.splitInput)
        sessions.setSplitInput("s1", io.github.pdesous4.cubetrace.core.model.SplitInput.SOUND)
        assertEquals(io.github.pdesous4.cubetrace.core.model.SplitInput.SOUND, sessions.observeAll().first().single().splitInput)
    }

    @Test fun `exports tagged with the old name still import`() {
        val old = """{"format": "cubestats", "version": 1, "exportedAt": 0, "sessions": [{"id": "s", "name": "Main", "event": "333", "solves": [{"id": "a", "timeMs": 9000}]}]}"""
        assertEquals(listOf("Main"), importText(old, "old.json").map { it.name })
    }

    private companion object {
        /** The trainer_case table as 4.sqm made it. */
        val TRAINER_CASE_V4 = """
            CREATE TABLE trainer_case (
                case_key TEXT NOT NULL PRIMARY KEY, status TEXT NOT NULL, alg TEXT,
                created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER
            )
        """.trimIndent()

        /** The solve table as it shipped before trainers (no training_case). */
        val SOLVE_V1 = """
            CREATE TABLE solve (
                id TEXT NOT NULL PRIMARY KEY, session_id TEXT NOT NULL, time_ms INTEGER NOT NULL, penalty TEXT NOT NULL,
                scramble TEXT NOT NULL DEFAULT '', event TEXT, mode TEXT NOT NULL, round_id TEXT, cube_id TEXT,
                comment TEXT NOT NULL DEFAULT '', solved_at INTEGER, retry_of TEXT, source TEXT NOT NULL, import_key TEXT,
                created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted_at INTEGER
            )
        """.trimIndent()
    }
}
