package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.cube.ScrambleKind
import io.github.pdesous4.cubetrace.core.cube.classifyScramble
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.time.formatTime
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A category and how likely it is, given the session's scrambles, times and name. */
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

    /** Two categories fit about equally (e.g. OLL vs LL without practice data); the user picks. */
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
 * Guesses an imported 3x3 session's category (plan §5.14).
 *
 * **Scrambles first.** Practising F2L pairs or the last layer means training scrambles: nobody
 * solves up to that step untimed and then starts the timer. Each scramble is applied to a
 * virtual cube ([classifyScramble]); when most of them leave the cross solved it is F2L, F2L
 * solved is PLL (last layer oriented) or OLL/LL (told apart by times when there is practice
 * data for them).
 *
 * **Then times**, for regular scrambles or none: full, cross or cross+F2L. [references] are
 * the user's own sessions of the same event. Each of the three gets an expected median:
 * - a category with enough practice solves: its median, scaled by how the user's full-solve
 *   median changed between the practice and the imported solves;
 * - otherwise cross and cross+F2L use fixed ratios of the full-solve median;
 * - full: the full-solve median from solves near the imported session's dates.
 * The session's median is compared with each in log space (a Gaussian per category), a name
 * like "Cross+F2L" raises that category's prior, and the result is a category, a tie between
 * two, or Unsure. It never guesses below the thresholds.
 */
class CategoryDetector(references: List<Session>) {

    private val full: List<Point> = references.filter { it.category == Categories.FULL }.flatMap { points(it.solves) }
    private val practice: Map<String, List<Point>> = references
        .filter { it.category in DETECTABLE && it.category != Categories.FULL }
        .groupBy({ it.category }, { points(it.solves) })
        .mapValues { (_, lists) -> lists.flatten() }
        .filterValues { it.size >= MIN_TRAINING_SOLVES }

    private val hasFull = full.size >= MIN_FULL_SOLVES

    /**
     * True when there is enough reference data to judge sessions by their times. Sessions with
     * training scrambles are detected without it.
     */
    val canDetectByTimes: Boolean get() = hasFull || TIME_CATEGORIES.any { it in practice }

    fun detect(session: Session): Detection {
        val pts = points(session.solves)
        if (pts.size < MIN_SESSION_SOLVES) {
            return Detection.Unsure("Only ${pts.size} timed solves; auto-detect needs at least $MIN_SESSION_SOLVES.")
        }
        val vote = scrambleVote(session.solves)
        if (vote == null) return byTimes(pts, session.name) // no (readable) scrambles
        val of = "${vote.count} of ${vote.parsed} scrambles"
        return when (vote.kind) {
            ScrambleKind.PLL -> certain("pll", vote, "$of leave F2L solved and the last layer oriented: PLL practice.")
            ScrambleKind.F2L -> certain("f2l", vote, "$of leave the cross solved: F2L practice.")
            ScrambleKind.LAST_LAYER -> lastLayer(pts, session.name, "$of leave F2L solved")
            ScrambleKind.REGULAR -> byTimes(pts, session.name)
            null -> Detection.Unsure("The scrambles are a mix of regular and training scrambles.")
        }
    }

    private fun certain(category: String, vote: Vote, reason: String) =
        Detection.Detected(category, vote.share, reason, listOf(Candidate(category, 1.0)))

    /** F2L-solved scrambles: OLL or full LL. Only practice data can tell them apart. */
    private fun lastLayer(pts: List<Point>, name: String, scrambles: String): Detection {
        val tie = Detection.Tie(
            "ll", "oll",
            "$scrambles: last layer practice. Without OLL or LL practice data, times can't tell OLL from a full LL.",
            listOf(Candidate("ll", 0.5), Candidate("oll", 0.5)),
        )
        val d = score(pts, name, LL_CATEGORIES)
        if (d is Detection.Detected) return d.copy(reason = "$scrambles; ${d.reason.replaceFirstChar(Char::lowercase)}")
        // Times can't decide; a name like "OLL drills" can.
        val named = nameHints(name).intersect(LL_CATEGORIES.toSet()).singleOrNull() ?: return tie
        val p = NAME_HINT_WEIGHT / (NAME_HINT_WEIGHT + 1)
        val other = LL_CATEGORIES.first { it != named }
        return Detection.Detected(
            named, p,
            "$scrambles: last layer practice; the name says ${Categories.name(named)}.",
            listOf(Candidate(named, p), Candidate(other, 1 - p)),
        )
    }

    private fun byTimes(pts: List<Point>, name: String): Detection =
        score(pts, name, TIME_CATEGORIES) ?: Detection.Unsure(
            "Not enough of your own data yet: needs $MIN_FULL_SOLVES full solves or " +
                "$MIN_TRAINING_SOLVES solves of cross or cross+F2L. Calibration can collect them.",
        )

    /** Scores [pts] against the expected medians of [categories]; null when none has a reference. */
    private fun score(pts: List<Point>, name: String, categories: List<String>): Detection? {
        val median = median(pts.map { it.ms })
        val logMedian = ln(median)
        // Standard error of a median ≈ 1.2533·σ/√n, here in log space.
        val sampling = 1.5708 * sq(logSpread(pts)) / pts.size
        val fullNow = fullMedianNear(midDate(pts))
        val expectations = categories.mapNotNull { expectation(it, fullNow) }
        if (expectations.isEmpty()) return null
        val hints = nameHints(name)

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

    private fun expectation(c: String, fullNow: Double?): Expectation? {
        val ref = practice[c]
        return when {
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

    /** The kind most scrambles share ([kind] null = a mix), out of [parsed] readable ones. */
    private data class Vote(val kind: ScrambleKind?, val count: Int, val parsed: Int) {
        val share: Double get() = count.toDouble() / parsed
    }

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
        /** Bumped whenever the rules or thresholds change, so stored [DetectLabel]s say which detector made them. */
        const val VERSION = 1

        /** The categories auto-detect can suggest. Last slot, BLD and custom ones are never guessed. */
        val DETECTABLE = listOf(Categories.FULL, "cross", Categories.CROSS_F2L, "f2l", "ll", "oll", "pll")

        /** Told apart by times on regular scrambles. */
        val TIME_CATEGORIES = listOf(Categories.FULL, "cross", Categories.CROSS_F2L)

        /** Told apart by times on F2L-solved scrambles. */
        val LL_CATEGORIES = listOf("oll", "ll")

        const val MIN_SESSION_SOLVES = 25
        const val MIN_FULL_SOLVES = 50
        const val MIN_TRAINING_SOLVES = 25

        /** Readable scrambles needed before they decide anything; fewer means times only. */
        const val MIN_SCRAMBLES = 10
        /** Share of readable scrambles that must agree on a kind; below it the session is a mix. */
        const val SCRAMBLE_MAJORITY = 0.8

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

        /**
         * The scramble kind at least [SCRAMBLE_MAJORITY] of the readable scrambles share, or a
         * Vote with a null kind for a mix. PLL scrambles also count as last layer, so an OLL
         * session with the odd already-oriented case is still last layer. Null when fewer than
         * [MIN_SCRAMBLES] are readable.
         */
        private fun scrambleVote(solves: List<Solve>): Vote? {
            val kinds = solves.mapNotNull { classifyScramble(it.scramble) }
            if (kinds.size < MIN_SCRAMBLES) return null
            val count = kinds.groupingBy { it }.eachCount()
            fun n(k: ScrambleKind) = count[k] ?: 0
            val pll = n(ScrambleKind.PLL)
            val ll = n(ScrambleKind.LAST_LAYER) + pll
            val need = SCRAMBLE_MAJORITY * kinds.size
            return when {
                pll >= need -> Vote(ScrambleKind.PLL, pll, kinds.size)
                ll >= need -> Vote(ScrambleKind.LAST_LAYER, ll, kinds.size)
                n(ScrambleKind.F2L) >= need -> Vote(ScrambleKind.F2L, n(ScrambleKind.F2L), kinds.size)
                n(ScrambleKind.REGULAR) >= need -> Vote(ScrambleKind.REGULAR, n(ScrambleKind.REGULAR), kinds.size)
                else -> Vote(null, 0, kinds.size)
            }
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
