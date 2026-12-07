package io.github.pdesous4.cubestats.desktop.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.pdesous4.cubestats.core.model.Categories
import io.github.pdesous4.cubestats.desktop.db.CubeStatsDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class MigrationTest {
    @Test fun `a v1 database gets session categories, existing sessions as full solves`() = runBlocking {
        val file = Files.createTempDirectory("cubestats-migration").resolve("cubestats.db")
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
        assertEquals(CubeStatsDatabase.Schema.version, 2L)
    }
}
