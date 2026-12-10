package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.model.Solve
import kotlin.random.Random

/** The user's state for one case. A case without one is [CaseStatus.NOT_LEARNED] with the default alg. */
data class TrainerCaseState(val caseKey: String, val status: CaseStatus = CaseStatus.NOT_LEARNED, val alg: String? = null)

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

    /** Stats per case key from [solves] (oldest first); solves without a case are ignored. */
    fun of(solves: List<Solve>, decimals: Int = 2): Map<String, CaseStats> =
        solves.filter { it.trainingCase != null }.groupBy { it.trainingCase!! }.mapValues { (key, list) ->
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
