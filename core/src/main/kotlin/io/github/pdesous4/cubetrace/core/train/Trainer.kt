package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.model.Solve
import kotlin.random.Random

/**
 * The user's state for one case. A case without one is [CaseStatus.NOT_LEARNED] with the default alg.
 * F2L cases have one per slot, keyed by [CaseTag.stateKey] ("f2l:12" for FR, "f2l:12@BL" otherwise).
 */
data class TrainerCaseState(val caseKey: String, val status: CaseStatus = CaseStatus.NOT_LEARNED, val alg: String? = null) {
    companion object {
        /**
         * Before F2L statuses were per slot, the status on a case's plain key ("f2l:12") covered every
         * slot. Copies it to the other slots' keys in [states] that don't have a status of their own.
         */
        fun spreadF2lStatuses(states: List<TrainerCaseState>): List<TrainerCaseState> {
            val byKey = LinkedHashMap<String, TrainerCaseState>()
            for (s in states) byKey[s.caseKey] = s
            for (s in states) {
                if (s.status == CaseStatus.NOT_LEARNED || '@' in s.caseKey || !s.caseKey.startsWith("${CaseSet.F2L.key}:")) continue
                for (slot in F2lSlot.entries) {
                    if (slot == F2lSlot.FR) continue
                    val key = CaseTag.slotKey(s.caseKey, slot)
                    val have = byKey[key]
                    if (have == null) byKey[key] = TrainerCaseState(key, s.status)
                    else if (have.status == CaseStatus.NOT_LEARNED) byKey[key] = have.copy(status = s.status)
                }
            }
            return byKey.values.toList()
        }
    }
}

object PracticeKeys {
    /**
     * What practice picks from: [cases], and for F2L each case in each of [slots] ("f2l:12@BL"), so
     * weighted picking finds the weak slots too. With [statuses], only the keys whose status (for F2L,
     * in that slot) is one of them. With [untrained], only the keys with no solves in [stats] (keyed
     * like the practice keys: "oll:27", "f2l:12@BL"). Each filter keeps everything when nothing
     * passes, so practice never runs dry: once every case has a solve, it goes on with all of them.
     */
    fun of(
        cases: List<String>,
        f2l: Boolean,
        slots: Set<F2lSlot> = setOf(F2lSlot.FR),
        statuses: Set<CaseStatus> = emptySet(),
        states: Map<String, TrainerCaseState> = emptyMap(),
        untrained: Boolean = false,
        stats: Map<String, CaseStats> = emptyMap(),
    ): List<String> {
        var keys = if (!f2l) cases else {
            val chosen = F2lSlot.entries.filter { it in slots }.ifEmpty { listOf(F2lSlot.FR) }
            cases.flatMap { key -> chosen.map { CaseTag.slotKey(key, it) } }
        }
        if (statuses.isNotEmpty()) {
            keys = keys.filter { (states[CaseTag.stateKey(it)]?.status ?: CaseStatus.NOT_LEARNED) in statuses }.ifEmpty { keys }
        }
        if (untrained) keys = keys.filter { isUntrained(it, stats) }.ifEmpty { keys }
        return keys
    }

    /** No solves of practice key [key] in [stats]. */
    fun isUntrained(key: String, stats: Map<String, CaseStats>): Boolean = (stats[key]?.count ?: 0) == 0
}

/** Per-case results from the solves tagged with that case. Times are counted ms (+2 applied). */
data class CaseStats(
    val caseKey: String,
    val count: Int,
    val dnfs: Int,
    val bestMs: Double?,
    /** Mean of the last [CaseStatsCalc.RECENT] timed (not DNF) attempts. */
    val recentMeanMs: Double?,
    /** Mean of the [CaseStatsCalc.RECENT] timed attempts before those, for the trend. */
    val previousMeanMs: Double?,
    val lastAt: Long?,
) {
    /** Negative = getting faster. Null until there are two windows to compare. */
    val trendMs: Double? get() = if (recentMeanMs != null && previousMeanMs != null) recentMeanMs - previousMeanMs else null
}

object CaseStatsCalc {
    const val RECENT = 12

    /**
     * Stats per case key from [solves] (oldest first); solves without a case are ignored. F2L cases
     * get one entry over all slots ("f2l:12") and one per slot they were practised in ("f2l:12@BL",
     * see [CaseTag.slotKey]).
     */
    fun of(solves: List<Solve>, decimals: Int = 2): Map<String, CaseStats> {
        val groups = LinkedHashMap<String, MutableList<Solve>>()
        for (s in solves) {
            val tag = s.trainingCase ?: continue
            val (key, slot) = CaseTag.parse(tag)
            groups.getOrPut(key) { mutableListOf() } += s
            if (slot != null) groups.getOrPut(CaseTag.slotKey(key, slot)) { mutableListOf() } += s
        }
        return groups.mapValues { (key, list) ->
            val timed = list.filter { !it.isDnf }.map { it.countedMs(decimals) }
            val recent = timed.takeLast(RECENT)
            val previous = timed.dropLast(RECENT).takeLast(RECENT)
            CaseStats(
                caseKey = key,
                count = list.size,
                dnfs = list.size - timed.size,
                bestMs = timed.minOrNull(),
                recentMeanMs = recent.takeIf { it.isNotEmpty() }?.average(),
                previousMeanMs = previous.takeIf { it.isNotEmpty() }?.average(),
                lastAt = list.mapNotNull { it.solvedAt }.maxOrNull(),
            )
        }
    }
}

/**
 * Picks the next case to drill. Plain mode is uniform. Weighted mode favours weak cases: a
 * case never timed gets [UNSEEN_WEIGHT]; otherwise the weight is (its recent mean / the mean
 * over the candidates)², clamped to [MIN_WEIGHT]..[MAX_WEIGHT], so a case 40% slower than
 * average comes up about twice as often. The previous case isn't repeated when there's a choice.
 */
class CasePicker(private val random: Random = Random.Default) {
    fun pick(candidates: List<String>, stats: Map<String, CaseStats>, weighted: Boolean, previous: String? = null): String {
        require(candidates.isNotEmpty()) { "No cases selected" }
        val pool = if (candidates.size > 1) candidates.filter { it != previous } else candidates
        if (!weighted) return pool.random(random)
        val weights = weights(pool, stats)
        var r = random.nextDouble() * weights.sum()
        for (i in pool.indices) {
            r -= weights[i]
            if (r < 0) return pool[i]
        }
        return pool.last()
    }

    companion object {
        const val UNSEEN_WEIGHT = 3.0
        const val MIN_WEIGHT = 0.25
        const val MAX_WEIGHT = 4.0

        fun weights(pool: List<String>, stats: Map<String, CaseStats>): List<Double> {
            val means = pool.map { stats[it]?.recentMeanMs }
            val known = means.filterNotNull()
            val overall = if (known.isEmpty()) null else known.average()
            return pool.mapIndexed { i, key ->
                val s = stats[key]
                val mean = means[i]
                when {
                    s == null || s.count == 0 -> UNSEEN_WEIGHT
                    mean == null || overall == null -> MAX_WEIGHT // only DNFs so far
                    else -> ((mean / overall) * (mean / overall)).coerceIn(MIN_WEIGHT, MAX_WEIGHT)
                }
            }
        }
    }
}
