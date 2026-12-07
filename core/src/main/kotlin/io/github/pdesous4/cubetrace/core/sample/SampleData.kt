package io.github.pdesous4.cubetrace.core.sample

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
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
    return Session(id = "sample", name = "Sample 3x3", event = "333", source = "Sample data", solves = solves)
}
