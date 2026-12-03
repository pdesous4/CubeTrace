package io.github.pdesous4.cubestats.core.stats

import io.github.pdesous4.cubestats.core.model.Solve
import java.time.Instant
import java.time.ZoneId

/**
 * Which solves to include in stats. Null fields mean "no restriction".
 *
 * Retries are excluded by default, matching the planned "Exclude retry times
 * from stats" setting (default on, still to be confirmed).
 */
data class SolveFilter(
    /** Inclusive lower bound, UTC epoch ms. */
    val fromMs: Long? = null,
    /** Exclusive upper bound, UTC epoch ms. */
    val toMs: Long? = null,
    val includeRetries: Boolean = false,
    val event: String? = null,
    val cubeId: String? = null,
    /** Hours of the day (0..23, in [zone]) to keep, e.g. 6..11 for mornings. */
    val hours: IntRange? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    fun matches(s: Solve): Boolean {
        if (!includeRetries && s.isRetry) return false
        if (event != null && s.event != event) return false
        if (cubeId != null && s.cubeId != cubeId) return false
        if (fromMs != null || toMs != null || hours != null) {
            val at = s.solvedAt ?: return false
            if (fromMs != null && at < fromMs) return false
            if (toMs != null && at >= toMs) return false
            if (hours != null && Instant.ofEpochMilli(at).atZone(zone).hour !in hours) return false
        }
        return true
    }

    fun apply(solves: List<Solve>): List<Solve> = solves.filter(::matches)
}
