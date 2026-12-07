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
            v1.execute(null, "PRAGMA user_version = 1", 0)
        }

        val sessions = SqlSessionRepository(Databases.open(file), io = Dispatchers.Unconfined)
        assertEquals(listOf("Main" to Categories.FULL), sessions.observeAll().first().map { it.name to it.category })
        sessions.create("F2L", "333", "f2l")
        assertEquals(CubeTraceDatabase.Schema.version, 2L)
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

    @Test fun `exports tagged with the old name still import`() {
        val old = """{"format": "cubestats", "version": 1, "exportedAt": 0, "sessions": [{"id": "s", "name": "Main", "event": "333", "solves": [{"id": "a", "timeMs": 9000}]}]}"""
        assertEquals(listOf("Main"), importText(old, "old.json").map { it.name })
    }
}
