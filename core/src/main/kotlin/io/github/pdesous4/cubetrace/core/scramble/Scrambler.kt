package io.github.pdesous4.cubetrace.core.scramble

import org.worldcubeassociation.tnoodle.scrambles.Puzzle
import org.worldcubeassociation.tnoodle.scrambles.PuzzleRegistry
import java.util.concurrent.ConcurrentHashMap

/** Generates scrambles for WCA event codes ("333", "222", "pyram", ...). */
interface Scrambler {
    fun supports(event: String): Boolean

    /** A new scramble. May be slow (seconds) the first time an event is used while tables are built. */
    fun generate(event: String): String

    /** An SVG picture of the puzzle after [scramble], or null if it can't be drawn. */
    fun drawSvg(event: String, scramble: String): String?
}

/**
 * Official WCA scrambles from TNoodle (GPL-3.0): random-state where the WCA
 * uses it (2x2, 3x3, 4x4, Pyraminx, Skewb, Square-1, Clock), random moves for
 * 5x5–7x7 and Megaminx.
 *
 * Generation is synchronized per puzzle, so it is safe to call from any thread.
 */
class TNoodleScrambler : Scrambler {
    private val puzzles = ConcurrentHashMap<PuzzleRegistry, Puzzle>()

    override fun supports(event: String): Boolean = event in EVENT_PUZZLES

    override fun generate(event: String): String {
        val puzzle = puzzleFor(event)
        return synchronized(puzzle) { puzzle.generateScramble() }
    }

    override fun drawSvg(event: String, scramble: String): String? = runCatching {
        val puzzle = puzzleFor(event)
        synchronized(puzzle) { puzzle.drawScramble(scramble, null).toString() }
    }.getOrNull()

    private fun puzzleFor(event: String): Puzzle {
        val key = EVENT_PUZZLES[event] ?: throw IllegalArgumentException("No scrambler for event '$event'")
        return puzzles.getOrPut(key) { key.scrambler }
    }

    private companion object {
        val EVENT_PUZZLES = mapOf(
            "222" to PuzzleRegistry.TWO,
            "333" to PuzzleRegistry.THREE,
            "333oh" to PuzzleRegistry.THREE,
            "333bf" to PuzzleRegistry.THREE_NI,
            "444" to PuzzleRegistry.FOUR,
            "555" to PuzzleRegistry.FIVE,
            "666" to PuzzleRegistry.SIX,
            "777" to PuzzleRegistry.SEVEN,
            "pyram" to PuzzleRegistry.PYRA,
            "skewb" to PuzzleRegistry.SKEWB,
            "minx" to PuzzleRegistry.MEGA,
            "sq1" to PuzzleRegistry.SQ1,
            "clock" to PuzzleRegistry.CLOCK,
        )
    }
}
