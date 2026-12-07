package io.github.pdesous4.cubestats.desktop.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.pdesous4.cubestats.desktop.db.CubeStatsDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Properties

/** Opens the database, creating it or running migrations as needed (tracked in PRAGMA user_version). */
object Databases {
    fun open(file: Path): CubeStatsDatabase {
        file.parent?.let(Files::createDirectories)
        return CubeStatsDatabase(JdbcSqliteDriver("jdbc:sqlite:${file.toAbsolutePath()}", properties(), CubeStatsDatabase.Schema))
    }

    /** A fresh empty database, for tests. */
    fun inMemory(): CubeStatsDatabase =
        CubeStatsDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, properties(), CubeStatsDatabase.Schema))

    // SQLite only enforces REFERENCES when this is on, per connection.
    private fun properties() = Properties().apply { put("foreign_keys", "true") }
}

/** Where the app keeps its data. Override with -Dcubestats.dataDir=... (handy in development). */
object AppPaths {
    val dataDir: Path by lazy {
        System.getProperty("cubestats.dataDir")?.let { return@lazy Paths.get(it) }
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        when {
            os.contains("win") -> Paths.get(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", "CubeStats")
            os.contains("mac") -> Paths.get(home, "Library", "Application Support", "CubeStats")
            else -> Paths.get(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", "cubestats")
        }
    }

    val databaseFile: Path get() = dataDir.resolve("cubestats.db")

    val backupDir: Path get() = dataDir.resolve("backups")
}
