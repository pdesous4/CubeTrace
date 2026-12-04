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

/** Hand-wired dependencies. Small enough that a DI framework would add more than it saves. */
class AppContainer(db: CubeStatsDatabase = Databases.open(AppPaths.databaseFile)) {
    val sessions: SessionRepository = SqlSessionRepository(db)
    val solves: SolveRepository = SqlSolveRepository(db)
    val rounds: CompRoundRepository = SqlCompRoundRepository(db)
    val settings: SettingsRepository = SqlSettingsRepository(db)
}
