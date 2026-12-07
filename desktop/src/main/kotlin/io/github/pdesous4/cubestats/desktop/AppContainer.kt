package io.github.pdesous4.cubestats.desktop

import io.github.pdesous4.cubestats.core.repo.CompRoundRepository
import io.github.pdesous4.cubestats.core.repo.SessionRepository
import io.github.pdesous4.cubestats.core.repo.SettingsRepository
import io.github.pdesous4.cubestats.core.repo.SolveRepository
import io.github.pdesous4.cubestats.desktop.data.AppPaths
import io.github.pdesous4.cubestats.desktop.data.Databases
import io.github.pdesous4.cubestats.desktop.data.SqlCompRoundRepository
import io.github.pdesous4.cubestats.desktop.data.SqlSessionRepository
import io.github.pdesous4.cubestats.desktop.data.SqlSettingsRepository
import io.github.pdesous4.cubestats.desktop.data.SqlSolveRepository
import io.github.pdesous4.cubestats.desktop.db.CubeStatsDatabase
import java.nio.file.Path

/**
 * Hand-wired dependencies. Small enough that a DI framework would add more than it saves.
 * [backupDir] is null for throwaway databases (tests), so they never write backups.
 */
class AppContainer(db: CubeStatsDatabase, val backupDir: Path?) {
    /** The real app: the database and backups in the data dir. */
    constructor() : this(Databases.open(AppPaths.databaseFile), AppPaths.backupDir)

    /** A given database (tests) without backups. */
    constructor(db: CubeStatsDatabase) : this(db, null)

    val sessions: SessionRepository = SqlSessionRepository(db)
    val solves: SolveRepository = SqlSolveRepository(db)
    val rounds: CompRoundRepository = SqlCompRoundRepository(db)
    val settings: SettingsRepository = SqlSettingsRepository(db)
}
