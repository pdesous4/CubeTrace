package io.github.pdesous4.cubetrace.core.parse

import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.newId

/**
 * A key per solve that stays the same across exports and re-imports: date, raw time and scramble.
 * The penalty isn't part of it, so a solve whose penalty was edited still matches.
 * Identical solves in one list (e.g. an undated plain list with two 12.34s) get "#2", "#3", ...
 */
fun importKeys(solves: List<Solve>): List<String> {
    val seen = HashMap<String, Int>()
    return solves.map { s ->
        val base = "${s.solvedAt ?: "-"}|${s.timeMs}|${s.scramble.trim()}"
        val n = seen.merge(base, 1, Int::plus)!!
        if (n == 1) base else "$base#$n"
    }
}

/** What an import into one session would do. */
data class ImportPlan(
    /** Solves to insert, with fresh ids, ready to store. */
    val toAdd: List<Solve>,
    /** Incoming solves skipped because the session already has them. */
    val duplicates: Int,
)

/**
 * Plans importing [incoming] into a session that already holds [existing].
 *
 * - Solves the session already has (same [importKeys]) are skipped.
 * - Each new solve gets a fresh id; retry links are remapped to the new ids, or to the
 *   existing copy when the original was a duplicate, and dropped if the original is missing.
 * - Imported solves are practice solves (comp rounds aren't imported).
 */
fun planImport(incoming: List<Solve>, existing: List<Solve>): ImportPlan {
    val existingByKey = HashMap<String, String>()
    importKeys(existing).forEachIndexed { i, k -> existingByKey[k] = existing[i].id }

    val newIds = HashMap<String, String>()
    val keep = ArrayList<Solve>()
    var duplicates = 0
    importKeys(incoming).forEachIndexed { i, key ->
        val s = incoming[i]
        val match = existingByKey[key]
        if (match != null) {
            newIds[s.id] = match
            duplicates++
        } else {
            newIds[s.id] = newId()
            keep += s
        }
    }
    val toAdd = keep.map { s ->
        s.copy(
            id = newIds.getValue(s.id),
            mode = SolveMode.PRACTICE,
            roundId = null,
            retryOf = s.retryOf?.let(newIds::get),
        )
    }
    return ImportPlan(toAdd, duplicates)
}
