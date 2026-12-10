package io.github.pdesous4.cubetrace.desktop

import io.github.pdesous4.cubetrace.core.repo.CompRoundRepository
import io.github.pdesous4.cubetrace.core.repo.SessionRepository
import io.github.pdesous4.cubetrace.core.repo.SettingsRepository
import io.github.pdesous4.cubetrace.core.repo.SolveRepository
import io.github.pdesous4.cubetrace.desktop.data.AppPaths
import io.github.pdesous4.cubetrace.desktop.data.Databases
import io.github.pdesous4.cubetrace.desktop.data.SqlCompRoundRepository
import io.github.pdesous4.cubetrace.desktop.data.SqlSessionRepository
import io.github.pdesous4.cubetrace.desktop.data.SqlSettingsRepository
import io.github.pdesous4.cubetrace.desktop.data.SqlSolveRepository
import io.github.pdesous4.cubetrace.desktop.data.SqlTrainerRepository
import io.github.pdesous4.cubetrace.desktop.data.SqlDetectLabelRepository
import io.github.pdesous4.cubetrace.core.repo.DetectLabelRepository
import io.github.pdesous4.cubetrace.core.repo.TrainerRepository
import io.github.pdesous4.cubetrace.desktop.db.CubeTraceDatabase
import java.nio.file.Path

/**
 * Hand-wired dependencies. Small enough that a DI framework would add more than it saves.
 * [backupDir] is null for throwaway databases (tests), so they never write backups.
 */
class AppContainer(db: CubeTraceDatabase, val backupDir: Path?) {
    /** The real app: the database and backups in the data dir. */
    constructor() : this(Databases.open(AppPaths.databaseFile), AppPaths.backupDir)

    /** A given database (tests) without backups. */
    constructor(db: CubeTraceDatabase) : this(db, null)

    val sessions: SessionRepository = SqlSessionRepository(db)
    val solves: SolveRepository = SqlSolveRepository(db)
    val rounds: CompRoundRepository = SqlCompRoundRepository(db)
    val settings: SettingsRepository = SqlSettingsRepository(db)
    val trainer: TrainerRepository = SqlTrainerRepository(db)
    val detectLabels: DetectLabelRepository = SqlDetectLabelRepository(db)
}
