package io.github.pdesous4.cubestats.core.parse

import io.github.pdesous4.cubestats.core.model.Categories
import io.github.pdesous4.cubestats.core.model.PLUS_TWO_MS
import io.github.pdesous4.cubestats.core.model.Penalty
import io.github.pdesous4.cubestats.core.model.Session
import io.github.pdesous4.cubestats.core.model.Solve
import io.github.pdesous4.cubestats.core.model.SolveSource

/*
 * Twisty Timer "Export (backup)" format, one solve per line:
 *   "333";"Normal";"12340";"1478453130421";"R U R' ...";"0";"comment"
 *   Puzzle;Category;Time(ms);Date(ms);Scramble;Penalty;Comment
 * Penalty: 0 = none, 1 = +2, 2 = DNF.
 * Twisty Timer stores +2 times with the 2 seconds already added, so it is subtracted.
 * (From memory of the Twisty source; verify against a real backup.)
 */

private val PUZZLE_NAMES = mapOf(
    "222" to "2x2", "333" to "3x3", "444" to "4x4", "555" to "5x5", "666" to "6x6", "777" to "7x7",
    "clock" to "Clock", "mega" to "Megaminx", "pyra" to "Pyraminx", "skewb" to "Skewb", "sq1" to "Square-1",
)

private val INT = Regex("""^\d+$""")
private fun isInt(s: String?) = s != null && INT.matches(s.trim())
private fun isDataRow(r: List<String>) = r.size >= 6 && isInt(r[2]) && isInt(r[3])

fun looksLikeTwisty(rows: List<List<String>>): Boolean {
    val data = rows.filter(::isDataRow)
    return data.isNotEmpty() && data.size >= rows.size - 1 && data[0][3].trim().toLong() > 100_000_000_000L
}

fun parseTwisty(rows: List<List<String>>): List<Session> {
    val groups = LinkedHashMap<String, Pair<Session, MutableList<Solve>>>()
    for (r in rows) {
        if (!isDataRow(r)) continue // header or junk
        val puzzle = r[0].trim()
        val category = r[1].trim().ifEmpty { "Normal" }
        val key = "$puzzle::$category"
        val (_, solves) = groups.getOrPut(key) {
            val pretty = PUZZLE_NAMES[puzzle] ?: puzzle
            Session(
                id = "twisty-$key",
                name = if (category == "Normal") pretty else "$pretty · $category",
                event = normalizeEvent(puzzle) ?: puzzle,
                source = "Twisty Timer",
                category = twistyCategory(category),
            ) to mutableListOf()
        }
        val penalty = when (r[5].trim()) {
            "2" -> Penalty.DNF
            "1" -> Penalty.PLUS2
            else -> Penalty.OK
        }
        val raw = r[2].trim().toLong()
        solves += Solve(
            timeMs = if (penalty == Penalty.PLUS2) raw - PLUS_TWO_MS else raw,
            penalty = penalty,
            solvedAt = r[3].trim().toLong(),
            scramble = r.getOrNull(4).orEmpty(),
            comment = r.getOrNull(6).orEmpty(),
            source = SolveSource.IMPORT,
        )
    }
    return groups.values.map { (session, solves) -> session.copy(solves = solves.sortedBy { it.solvedAt ?: 0 }) }
}

/**
 * Twisty Timer categories are free text. One named like a built-in training category
 * ("F2L", "PLL") becomes that category; anything else ("Normal", "OH", ...) is full solves.
 */
private fun twistyCategory(name: String): String =
    Categories.normalize(name).takeIf(Categories::isBuiltIn) ?: Categories.FULL
