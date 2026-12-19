package io.github.pdesous4.cubetrace.desktop.trainer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.model.AppSettings
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.StatsScope
import io.github.pdesous4.cubetrace.core.model.TrainerKind
import io.github.pdesous4.cubetrace.core.model.TrainerSettings
import io.github.pdesous4.cubetrace.core.repo.SessionInfo
import io.github.pdesous4.cubetrace.core.train.AlgCase
import io.github.pdesous4.cubetrace.core.train.CasePicker
import io.github.pdesous4.cubetrace.core.train.CaseSet
import io.github.pdesous4.cubetrace.core.train.CaseStats
import io.github.pdesous4.cubetrace.core.train.CaseStatsCalc
import io.github.pdesous4.cubetrace.core.train.CaseTag
import io.github.pdesous4.cubetrace.core.train.CaseStatus
import io.github.pdesous4.cubetrace.core.train.Cases
import io.github.pdesous4.cubetrace.core.train.CrossOptions
import io.github.pdesous4.cubetrace.core.train.F2lSlot
import io.github.pdesous4.cubetrace.core.train.PracticeKeys
import io.github.pdesous4.cubetrace.core.train.TrainerCaseState
import io.github.pdesous4.cubetrace.core.train.TrainingScramble
import io.github.pdesous4.cubetrace.core.train.TrainingScrambler
import io.github.pdesous4.cubetrace.desktop.AppContainer
import io.github.pdesous4.cubetrace.desktop.timer.TimerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The category a trainer's solves are timed into (plan §5.15). */
fun trainerCategory(kind: TrainerKind, f2lCases: Boolean): String = when (kind) {
    TrainerKind.CROSS -> "cross"
    TrainerKind.F2L -> if (f2lCases) CaseSet.F2L.category else "f2l"
    TrainerKind.OLL -> "oll"
    TrainerKind.PLL -> "pll"
}

/** Where the user's status and alg for [case] in [slot] are kept: the case key for FR, else the slot key ("f2l:12@BL"). */
fun stateKey(case: AlgCase, slot: F2lSlot = F2lSlot.FR): String = CaseTag.of(case.key, slot)

/** The user's status for [case] in [slot] (per slot for F2L) from [states]. */
fun statusIn(states: Map<String, TrainerCaseState>, case: AlgCase, slot: F2lSlot = F2lSlot.FR): CaseStatus =
    states[stateKey(case, slot)]?.status ?: CaseStatus.NOT_LEARNED

/** The user's alg for [case] in [slot] from [states], else the slot's first site alg (empty if the site has none for that slot); as the case shows it ([AlgCase.shown]). */
fun chosenAlg(states: Map<String, TrainerCaseState>, case: AlgCase, slot: F2lSlot): String =
    states[stateKey(case, slot)]?.alg?.let(case::shown) ?: case.algs(slot).firstOrNull() ?: ""

/** The case set a trainer drills, or null for cross and random-state F2L. */
fun TrainerSettings.caseSet(): CaseSet? = when (kind) {
    TrainerKind.OLL -> CaseSet.OLL
    TrainerKind.PLL -> CaseSet.PLL
    TrainerKind.F2L -> if (f2lCases) CaseSet.F2L else null
    TrainerKind.CROSS -> null
}

/**
 * The Train screen's state: per-case status and algs, per-case stats, and practice. Practice
 * records into the user's 3x3 session of the trainer's category (created if missing), with the
 * timer's scrambles coming from [TrainingScrambler]; stopping goes back to the session before.
 */
class TrainerState(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val timer: TimerController,
    private val settings: StateFlow<AppSettings>,
    private val sessions: StateFlow<List<SessionInfo>>,
    private val currentSession: StateFlow<SessionInfo?>,
) {
    private val scrambler = TrainingScrambler()
    private val picker = CasePicker()

    /** The last case handed out, so the next pick isn't the same one. Read and written off the UI thread. */
    @Volatile private var previousCase: String? = null

    /** Status and chosen alg per case key; cases without a row aren't in the map. */
    val caseStates: StateFlow<Map<String, TrainerCaseState>> =
        container.trainer.observeAll().stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** The trainer being practised, or null while browsing. */
    var practising by mutableStateOf<TrainerKind?>(null)
        private set

    /** The session to go back to when practice stops. */
    private var returnTo: String? = null

    private val category = settings.map { trainerCategory(it.trainer.kind, it.trainer.f2lCases) }.distinctUntilChanged()

    /** Practice solves of every 3x3 session in the open trainer's category, oldest first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val solves: StateFlow<List<Solve>> =
        combine(category, sessions) { c, list -> list.filter { it.event == "333" && it.category == c }.map { it.id } }
            .distinctUntilChanged()
            .flatMapLatest { ids -> if (ids.isEmpty()) flowOf(emptyList()) else container.solves.observeSessions(ids) }
            .map { list -> list.filter { it.mode == SolveMode.PRACTICE } }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Per-case stats of [solves]. */
    val caseStats: StateFlow<Map<String, CaseStats>> =
        combine(solves, settings.map { it.decimals }.distinctUntilChanged()) { list, d -> CaseStatsCalc.of(list, d) }
            .flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** The alg the user drills for [case] in [slot]: their choice, else the slot's first. */
    fun alg(case: AlgCase, slot: F2lSlot = F2lSlot.FR): String = chosenAlg(caseStates.value, case, slot)

    /** The cases practice draws from: the ticked ones of [set], or all of them when none are. */
    fun pool(set: CaseSet, trainer: TrainerSettings = settings.value.trainer): List<String> {
        val all = Cases.of(set).map { it.key }
        return all.filter { it in trainer.selected }.ifEmpty { all }
    }

    /** What practice picks from (see [PracticeKeys]): [pool], per chosen slot for F2L, filtered by the trainer's statuses (and to untrained cases). */
    fun practiceKeys(
        set: CaseSet,
        trainer: TrainerSettings = settings.value.trainer,
        states: Map<String, TrainerCaseState> = caseStates.value,
    ): List<String> = PracticeKeys.of(
        pool(set, trainer), set == CaseSet.F2L, trainer.f2lSlots, trainer.statuses, states,
        untrained = trainer.untrained, stats = caseStats.value,
    )

    /**
     * Starts practising [cases] of [set], only where their status is in [statuses] (empty = any),
     * and with [untrained] only (F2L: in the slots) where there are no solves yet.
     */
    fun train(set: CaseSet, cases: Collection<String>, statuses: Set<CaseStatus> = emptySet(), untrained: Boolean = false) {
        val all = Cases.of(set).map { it.key }.toSet()
        updateTrainer { it.copy(selected = it.selected - all + cases, statuses = statuses, untrained = untrained) }
        start()
    }

    fun setStatus(key: String, status: CaseStatus) {
        scope.launch { container.trainer.setStatus(key, status) }
    }

    fun setStatuses(keys: Collection<String>, status: CaseStatus) {
        if (keys.isEmpty()) return
        scope.launch { container.trainer.setStatuses(keys, status) }
    }

    /** Saves the user's alg for [case] in [slot]; the slot's default (or null) clears it. */
    fun setAlg(case: AlgCase, alg: String?, slot: F2lSlot = F2lSlot.FR) {
        val default = case.algs(slot).firstOrNull()
        scope.launch { container.trainer.setAlg(stateKey(case, slot), alg?.let(case::shown)?.takeIf { it != default }) }
    }

    fun updateTrainer(transform: (TrainerSettings) -> TrainerSettings) {
        scope.launch { container.settings.update { it.copy(trainer = transform(it.trainer)) } }
    }

    /** Ticks or unticks [keys] in the case browser. */
    fun select(keys: Collection<String>, on: Boolean) = updateTrainer {
        it.copy(selected = if (on) it.selected + keys else it.selected - keys.toSet())
    }

    /** Starts practising the open trainer (or restarts it after its category changed). */
    fun start() {
        scope.launch {
            val trainer = container.settings.get().trainer
            val kind = trainer.kind
            val category = trainerCategory(kind, trainer.f2lCases)
            val session = sessions.value.firstOrNull { it.event == "333" && it.category == category }
                ?: container.sessions.create(Categories.name(category), "333", category)
            if (practising == null) returnTo = currentSession.value?.id
            previousCase = null
            timer.customScrambles = session.id to { nextScramble(kind) }
            container.settings.update { it.copy(currentSessionId = session.id, currentMode = SolveMode.PRACTICE, statsScope = StatsScope.SESSION) }
            practising = kind
        }
    }

    /** Stops practising and goes back to the session the user was on. */
    fun stop() {
        if (practising == null) return
        practising = null
        timer.customScrambles = null
        val back = returnTo
        returnTo = null
        if (back != null && sessions.value.any { it.id == back }) {
            scope.launch { container.settings.update { it.copy(currentSessionId = back) } }
        }
    }

    /** A new scramble now, e.g. after the options changed. */
    fun newScramble() = timer.newScramble()

    /** The next practice scramble, with the options as they are now. Runs off the UI thread. */
    private fun nextScramble(kind: TrainerKind): TrainingScramble {
        val t = settings.value.trainer
        return when (kind) {
            TrainerKind.CROSS -> scrambler.cross(CrossOptions(t.crossColors.ifEmpty { setOf(Face.U) }, t.crossMin, t.crossMax))
            TrainerKind.F2L -> if (t.f2lCases) caseScramble(CaseSet.F2L, t) else scrambler.f2lRandomState(t.crossColor)
            TrainerKind.OLL -> caseScramble(CaseSet.OLL, t)
            TrainerKind.PLL -> caseScramble(CaseSet.PLL, t)
        }
    }

    private fun caseScramble(set: CaseSet, t: TrainerSettings): TrainingScramble {
        val key = picker.pick(practiceKeys(set, t), caseStats.value, t.weighted, previousCase)
        previousCase = key
        val (caseKey, slot) = CaseTag.parse(key)
        return scrambler.forCase(Cases.byKey(caseKey)!!, t.crossColor, slot = slot ?: F2lSlot.FR)
    }
}
