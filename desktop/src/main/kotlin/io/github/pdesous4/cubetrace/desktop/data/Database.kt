package io.github.pdesous4.cubetrace.desktop.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.pdesous4.cubetrace.desktop.db.CubeTraceDatabase
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Properties
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** Opens the database, creating it or running migrations as needed (tracked in PRAGMA user_version). */
object Databases {
    fun open(file: Path): CubeTraceDatabase {
        file.parent?.let(Files::createDirectories)
        return CubeTraceDatabase(JdbcSqliteDriver("jdbc:sqlite:${file.toAbsolutePath()}", properties(), CubeTraceDatabase.Schema))
    }

    /** A fresh empty database, for tests. */
    fun inMemory(): CubeTraceDatabase =
        CubeTraceDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, properties(), CubeTraceDatabase.Schema))

    // SQLite only enforces REFERENCES when this is on, per connection.
    private fun properties() = Properties().apply { put("foreign_keys", "true") }
}

/** Where the app keeps its data. Override with -Dcubetrace.dataDir=... (handy in development). */
object AppPaths {
    val dataDir: Path by lazy {
        System.getProperty("cubetrace.dataDir")?.let { return@lazy Paths.get(it).also(::migrateLegacyFiles) }
        val dir = platformDir("CubeTrace")
        val legacy = platformDir("CubeStats")
        try {
            migrateLegacyData(legacy, dir)
            dir
        } catch (e: IOException) {
            // E.g. the old folder is locked. Keep using it rather than starting with no data.
            System.err.println("Couldn't move $legacy to $dir: ${e.message}")
            if (Files.isDirectory(legacy) && !Files.exists(dir)) legacy else dir
        }
    }

    val databaseFile: Path get() = dataDir.resolve(DB_FILE)

    val backupDir: Path get() = dataDir.resolve("backups")

    /** The per-user data folder for [name] ("CubeTrace" on Windows and macOS, "cubetrace" on Linux). */
    private fun platformDir(name: String): Path {
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        return when {
            os.contains("win") -> Paths.get(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", name)
            os.contains("mac") -> Paths.get(home, "Library", "Application Support", name)
            else -> Paths.get(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", name.lowercase())
        }
    }
}

private const val DB_FILE = "cubetrace.db"

/**
 * One-time upgrade of data written before the app was renamed from CubeStats (December 2026):
 * moves [legacyDir] to [dir] if [dir] doesn't exist yet, then renames the files inside.
 */
internal fun migrateLegacyData(legacyDir: Path, dir: Path) {
    if (Files.isDirectory(legacyDir) && !Files.exists(dir)) {
        dir.parent?.let(Files::createDirectories)
        Files.move(legacyDir, dir)
    }
    migrateLegacyFiles(dir)
}

/** Renames cubestats.db (and its SQLite side files) and cubestats-*.json backups in [dir]. */
internal fun migrateLegacyFiles(dir: Path) {
    if (!Files.isDirectory(dir)) return
    if (!Files.exists(dir.resolve(DB_FILE))) {
        for (suffix in listOf("", "-wal", "-shm", "-journal")) {
            val old = dir.resolve("cubestats.db$suffix")
            if (Files.exists(old)) Files.move(old, dir.resolve("$DB_FILE$suffix"))
        }
    }
    val backups = dir.resolve("backups")
    if (Files.isDirectory(backups)) {
        backups.listDirectoryEntries("cubestats-*.json").forEach { f ->
            val target = backups.resolve("cubetrace-" + f.name.removePrefix("cubestats-"))
            if (!Files.exists(target)) Files.move(f, target)
        }
    }
}
