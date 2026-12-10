package io.github.pdesous4.cubetrace.core.sample

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.Split
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Deterministic fake 3x3 session for demos and screenshots: [count] solves improving
 * from ~30 s to ~15 s over about four months, with ~3% disasters, 1% DNF and 3% +2.
 * Uses a seeded LCG, so the same [seed] always gives the same session.
 */
fun sampleSession(count: Int = 1500, seed: Long = 42): Session {
    var state = seed and 0xFFFFFFFFL
    fun rand(): Double {
        state = (state * 1664525L + 1013904223L) and 0xFFFFFFFFL
        return state / 4294967296.0
    }
    fun gauss(): Double = sqrt(-2 * ln(rand() + 1e-12)) * cos(2 * PI * rand())

    var date = Instant.parse("2026-08-01T17:00:00Z").toEpochMilli()
    val solves = List(count) { i ->
        val progress = i.toDouble() / count
        val target = 15 + 15 * exp(-3.2 * progress)
        var t = target * (1 + 0.11 * gauss())
        if (rand() < 0.03) t *= 1.5 + rand() // the occasional disaster
        val r = rand()
        date += if (rand() < 0.04) 86_400_000L * (1 + (rand() * 2).toInt()) else (25_000 + rand() * 40_000).toLong()
        Solve(
            id = "sample-$i",
            timeMs = (max(t, 8.0) * 1000).roundToLong(),
            penalty = when {
                r < 0.01 -> Penalty.DNF
                r < 0.04 -> Penalty.PLUS2
                else -> Penalty.OK
            },
            solvedAt = date,
            event = "333",
        )
    }
    return Session(
        id = "sample", name = "Sample 3x3", event = "333", source = "Sample data",
        solves = withCfopSplits(solves, seed), phases = Phases.CFOP,
    )
}

/**
 * Adds CFOP splits to every solve: cross ~13%, F2L ~52%, OLL ~18%, PLL ~17% of the time, jittered.
 * Uses its own random stream, so the times are the same as without splits.
 */
private fun withCfopSplits(solves: List<Solve>, seed: Long): List<Solve> {
    var state = (seed + 7_919) and 0xFFFFFFFFL
    fun rand(): Double {
        state = (state * 1664525L + 1013904223L) and 0xFFFFFFFFL
        return state / 4294967296.0
    }
    val shares = listOf(0.13, 0.52, 0.18, 0.17)
    return solves.map { s ->
        val weights = shares.map { it * (0.7 + 0.6 * rand()) }
        val total = weights.sum()
        var acc = 0.0
        val offsets = weights.dropLast(1).map { w -> acc += w; (s.timeMs * acc / total).roundToLong() }
        s.copy(splits = Phases.rename(offsets.map { Split("", it) }, Phases.CFOP))
    }
}
