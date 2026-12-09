package io.github.pdesous4.cubetrace.core.parse

import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveSource
import io.github.pdesous4.cubetrace.core.time.parseTimeString
import java.time.ZoneId

/*
 * Generic table / plain list importer. Handles:
 *  - csTimer CSV export:  No.;Time;Comment;Scramble;Date;P.1
 *  - any CSV/TSV with a header containing a "time" column (+ optional date/scramble/comment/penalty)
 *  - header-less files whose first time-like column is the time (one time per line works too)
 */

private val ISO_DATE = Regex("""\d{4}-\d{2}-\d{2}""")
private val SCRAMBLE_LIKE = Regex("""\b[RUFLDB]['2]?\s+[RUFLDB]""")

private fun parsePenaltyCell(raw: String?): Penalty? = when (raw?.trim()?.uppercase().orEmpty()) {
    "" -> null
    "DNF", "2", "-1" -> Penalty.DNF
    "+2", "1", "2000" -> Penalty.PLUS2
    else -> Penalty.OK
}

fun parseCsv(rows: List<List<String>>, name: String, zone: ZoneId = ZoneId.systemDefault()): List<Session> {
    if (rows.isEmpty()) return emptyList()
    val header = rows[0].map { it.trim().lowercase() }
    fun find(re: Regex) = header.indexOfFirst { re.containsMatchIn(it) }

    // "Time", "Times", "Result", "Single", but not "Timestamp" (a date).
    var timeCol = header.indexOfFirst { Regex("^(time(?!stamp)|result|single)").containsMatchIn(it) }
    var dateCol = find(Regex("date|timestamp|when"))
    var scrambleCol = find(Regex("scramble"))
    var commentCol = find(Regex("comment|note"))
    val penaltyCol = find(Regex("penalty"))
    val hasHeader = timeCol >= 0 && parseTimeString(rows[0][timeCol]) == null

    val body: List<List<String>>
    if (hasHeader) {
        body = rows.drop(1)
    } else {
        // No header: take the first column that parses as a time, then guess the others.
        body = rows
        val first = rows[0]
        timeCol = first.indexOfFirst { parseTimeString(it) != null }
        if (timeCol < 0) throw ImportException("Could not find a column of times in this file.")
        dateCol = first.indices.firstOrNull { it != timeCol && ISO_DATE.containsMatchIn(first[it]) } ?: -1
        scrambleCol = first.indices.firstOrNull { it != timeCol && SCRAMBLE_LIKE.containsMatchIn(first[it]) } ?: -1
        commentCol = -1
    }

    val solves = body.mapNotNull { r ->
        val parsed = parseTimeString(r.getOrNull(timeCol).orEmpty()) ?: return@mapNotNull null
        val explicit = if (penaltyCol >= 0) parsePenaltyCell(r.getOrNull(penaltyCol)) else null
        // An explicit penalty column means the time column holds the raw time.
        val penalty = if (explicit != null && parsed.penalty == Penalty.OK) explicit else parsed.penalty
        Solve(
            timeMs = parsed.timeMs,
            penalty = penalty,
            solvedAt = if (dateCol >= 0) parseDateCell(r.getOrNull(dateCol), zone) else null,
            scramble = if (scrambleCol >= 0) r.getOrNull(scrambleCol).orEmpty().trim() else "",
            comment = if (commentCol >= 0) r.getOrNull(commentCol).orEmpty().trim() else "",
            source = SolveSource.IMPORT,
        )
    }
    if (solves.isEmpty()) throw ImportException("No solves found in this file.")
    return listOf(Session(id = "csv-$name", name = name, source = "CSV", solves = solves))
}
