package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.time.formatTime
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A category and how likely it is, given the session's times and name. */
data class Candidate(val category: String, val probability: Double)

/** What [CategoryDetector] thinks an imported session is. [candidates] are ranked, best first. */
sealed interface Detection {
    val reason: String
    val candidates: List<Candidate>

    data class Detected(
        val category: String,
        val confidence: Double,
        override val reason: String,
        override val candidates: List<Candidate>,
    ) : Detection

    /** Two categories fit about equally (OLL vs PLL is the usual one); the user picks. */
    data class Tie(
        val first: String,
        val second: String,
        override val reason: String,
        override val candidates: List<Candidate>,
    ) : Detection

    data class Unsure(
        override val reason: String,
        override val candidates: List<Candidate> = emptyList(),
    ) : Detection
}

/**
 * Guesses an imported session's category from its times alone (plan §5.14). Scrambles are not
 * used: people often practise cross, F2L or last layer on regular scrambles.
 *
 * [references] are the user's own sessions of the same event, with their categories. Each
 * detectable category gets an expected median time for the imported session:
 * - a training category with enough practice solves: its median, scaled by how the user's
 *   full-solve median changed between the practice and the imported solves;
 * - otherwise cross and cross+F2L fall back to fixed ratios of the full-solve median;
 * - full: the full-solve median from solves near the imported session's dates.
 *
 * The session's median is compared with each expectation in log space (a Gaussian per
 * category), a name like "PLL drills" raises that category's prior, and the result is a
 * category, a tie between two, or Unsure. It never guesses below the thresholds.
 */
class CategoryDetector(references: List<Session>) {

    private val full: List<Point> = references.filter { it.category == Categories.FULL }.flatMap { points(it.solves) }
    private val practice: Map<String, List<Point>> = references
        .filter { it.category in DETECTABLE && it.category != Categories.FULL }
        .groupBy({ it.category }, { points(it.solves) })
        .mapValues { (_, lists) -> lists.flatten() }
        .filterValues { it.size >= MIN_TRAINING_SOLVES }

    private val hasFull = full.size >= MIN_FULL_SOLVES

    /** True when there is enough reference data to detect anything. */
    val canDetect: Boolean get() = hasFull || practice.isNotEmpty()

    fun detect(session: Session): Detection {
        val pts = points(session.solves)
        if (pts.size < MIN_SESSION_SOLVES) {
            return Detection.Unsure("Only ${pts.size} timed solves; auto-detect needs at least $MIN_SESSION_SOLVES.")
        }
        if (!canDetect) {
            return Detection.Unsure(
                "Not enough of your own data yet: needs $MIN_FULL_SOLVES full solves or " +
                    "$MIN_TRAINING_SOLVES solves of a training category. Calibration can collect them.",
            )
        }

        val median = median(pts.map { it.ms })
        val logMedian = ln(median)
        // Standard error of a median ≈ 1.2533·σ/√n, here in log space.
        val sampling = 1.5708 * sq(logSpread(pts)) / pts.size
        val fullNow = fullMedianNear(midDate(pts))
        val expectations = expectations(fullNow)
        val hints = nameHints(session.name)

        val scored = expectations.map { e ->
            val sigma = sqrt(sq(e.sigma) + sampling)
            val z = (logMedian - e.logMedian) / sigma
            val prior = if (e.category in hints) NAME_HINT_WEIGHT else 1.0
            Scored(e, z, prior * exp(-z * z / 2) / sigma)
        }
        val nameNote = hints.singleOrNull()?.let { "; the name says ${Categories.name(it)}" }.orEmpty()
        val med = formatTime(median)

        if (scored.minOf { abs(it.z) } > MAX_Z) {
            return Detection.Unsure("Median $med doesn't match any of your references$nameNote.")
        }
        val total = scored.sumOf { it.weight }
        val ranked = scored.sortedByDescending { it.weight }
        val candidates = ranked.map { Candidate(it.e.category, it.weight / total) }
        val top = candidates[0]
        val second = candidates.getOrNull(1)

        return when {
            top.probability >= CONFIDENT ->
                Detection.Detected(top.category, top.probability, "Median $med ${ranked[0].e.describe(fullNow)}$nameNote.", candidates)
            second != null && top.probability + second.probability >= TIE_TOTAL ->
                Detection.Tie(
                    top.category, second.category,
                    "Median $med fits ${ranked[0].e.label()} and ${ranked[1].e.label()} about equally$nameNote.",
                    candidates,
                )
            else -> Detection.Unsure("Median $med fits several categories$nameNote.", candidates)
        }
    }

    private fun expectations(fullNow: Double?): List<Expectation> = DETECTABLE.mapNotNull { c ->
        val ref = practice[c]
        when {
            c == Categories.FULL -> fullNow?.let { Expectation(c, ln(it), BASE_SIGMA, Basis.FULL) }
            ref != null -> {
                val refMedian = median(ref.map { it.ms })
                val fullThen = fullMedianNear(midDate(ref))
                // Scale by the user's improvement between the practice and the imported solves.
                val expected = if (fullNow != null && fullThen != null) refMedian / fullThen * fullNow else refMedian
                Expectation(c, ln(expected), BASE_SIGMA, Basis.PRACTICE)
            }
            fullNow != null -> FALLBACK_RATIOS[c]?.let { (lo, hi) ->
                // The ratio range counts as ±1σ, on top of the usual session-to-session spread.
                Expectation(c, ln(fullNow) + (ln(lo) + ln(hi)) / 2, sqrt(sq(BASE_SIGMA) + sq((ln(hi) - ln(lo)) / 2)), Basis.RATIO)
            }
            else -> null
        }
    }

    /**
     * Median of the full solves around [at] (within [FULL_WINDOW_MS], else the [FULL_NEAREST]
     * nearest in time), so old imports are compared with how fast the user was back then.
     * Undated sessions and undated references use every full solve.
     */
    private fun fullMedianNear(at: Long?): Double? {
        if (!hasFull) return null
        val dated = full.filter { it.at != null }
        if (at == null || dated.size < MIN_FULL_SOLVES) return median(full.map { it.ms })
        val window = dated.filter { abs(it.at!! - at) <= FULL_WINDOW_MS }
        val near = if (window.size >= MIN_FULL_SOLVES) window else dated.sortedBy { abs(it.at!! - at) }.take(FULL_NEAREST)
        return median(near.map { it.ms })
    }

    private data class Point(val ms: Double, val at: Long?)

    private enum class Basis { FULL, PRACTICE, RATIO }

    private data class Expectation(val category: String, val logMedian: Double, val sigma: Double, val basis: Basis) {
        val ms: Double get() = exp(logMedian)

        fun label() = "${Categories.name(category)} (≈ ${formatTime(ms)})"

        fun describe(fullNow: Double?): String = when (basis) {
            Basis.FULL -> "is in line with your full solves (median ${formatTime(ms)})"
            Basis.PRACTICE -> "is close to your ${Categories.name(category)} practice (≈ ${formatTime(ms)})"
            Basis.RATIO -> {
                val pct = fullNow?.let { (ms / it * 100).roundToInt() }
                "matches ${Categories.name(category)}: ≈ $pct% of your full-solve median (${formatTime(fullNow)})"
            }
        }
    }

    private data class Scored(val e: Expectation, val z: Double, val weight: Double)

    companion object {
        /** The categories auto-detect can suggest. Last slot, BLD and custom ones are never guessed. */
        val DETECTABLE = listOf(Categories.FULL, "cross", Categories.CROSS_F2L, "f2l", "ll", "oll", "pll")

        const val MIN_SESSION_SOLVES = 25
        const val MIN_FULL_SOLVES = 50
        const val MIN_TRAINING_SOLVES = 25

        /** Probability needed to suggest one category. */
        const val CONFIDENT = 0.75
        /** Combined probability of the best two for a tie; below this it is Unsure. */
        const val TIE_TOTAL = 0.85
        /** A median more than this many σ from every expectation matches nothing. */
        const val MAX_Z = 2.5
        /** Session-to-session spread of a median in log space (≈ 12%). */
        const val BASE_SIGMA = 0.12
        /** Prior weight of a category the session name mentions. */
        const val NAME_HINT_WEIGHT = 4.0

        const val FULL_WINDOW_MS = 90L * 24 * 60 * 60 * 1000
        const val FULL_NEAREST = 100

        /** Fallback share of the full-solve median when there is no practice data for the category. */
        val FALLBACK_RATIOS = mapOf("cross" to (0.10 to 0.20), Categories.CROSS_F2L to (0.60 to 0.70))

        private val NAME_PATTERNS = listOf(
            Categories.CROSS_F2L to Regex("""cross\s*(\+|&|and)\s*f2l|\bcf2l\b|first\s+two\s+layers""", RegexOption.IGNORE_CASE),
            "f2l" to Regex("""\bf2l\b""", RegexOption.IGNORE_CASE),
            "cross" to Regex("""\bx?cross\b""", RegexOption.IGNORE_CASE),
            "oll" to Regex("""\boll\b""", RegexOption.IGNORE_CASE),
            "pll" to Regex("""\bpll\b""", RegexOption.IGNORE_CASE),
            "ll" to Regex("""\bll\b|last\s+layer""", RegexOption.IGNORE_CASE),
            Categories.FULL to Regex("""\bfull\b""", RegexOption.IGNORE_CASE),
        )

        /** Categories a session name mentions ("PLL drills" → pll). "Cross + F2L" is only cross+F2L. */
        fun nameHints(name: String): Set<String> {
            val hits = NAME_PATTERNS.filter { (_, re) -> re.containsMatchIn(name) }.map { it.first }.toMutableSet()
            if (Categories.CROSS_F2L in hits) hits -= setOf("cross", "f2l")
            return hits
        }

        private fun points(solves: List<Solve>) = solves.filter { !it.isDnf }.map { Point(it.effectiveMs, it.solvedAt) }

        private fun median(xs: List<Double>): Double {
            val s = xs.sorted()
            val m = s.size / 2
            return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
        }

        private fun midDate(pts: List<Point>): Long? =
            pts.mapNotNull { it.at }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }

        /** Robust standard deviation of log times (1.4826 · MAD). */
        private fun logSpread(pts: List<Point>): Double {
            val logs = pts.map { ln(it.ms) }
            val m = median(logs)
            return 1.4826 * median(logs.map { abs(it - m) })
        }

        private fun sq(x: Double) = x * x
    }
}
