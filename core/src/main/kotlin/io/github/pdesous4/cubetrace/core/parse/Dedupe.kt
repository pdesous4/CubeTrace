package io.github.pdesous4.cubetrace.core.parse

import io.github.pdesous4.cubetrace.core.model.CompRound
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveMode
import io.github.pdesous4.cubetrace.core.model.Split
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
    /** Comp rounds to create for the comp solves in [toAdd], with fresh ids. Store them before the solves. */
    val rounds: List<CompRound> = emptyList(),
    /**
     * Splits for solves the session already has without any, by existing solve id: the duplicate
     * in the file has them (e.g. a csTimer re-export after splits were turned on).
     */
    val addSplits: Map<String, List<Split>> = emptyMap(),
) {
    /** True when importing changes nothing. */
    val isEmpty: Boolean get() = toAdd.isEmpty() && addSplits.isEmpty()
}

/**
 * Plans importing [incoming] (with its comp [incomingRounds]) into a session that already holds
 * [existing] solves and [existingRounds].
 *
 * - Solves the session already has (same [importKeys]) are skipped. If the existing copy has no
 *   splits and the incoming one does, its splits are offered in [ImportPlan.addSplits].
 * - Each new solve gets a fresh id; retry links are remapped to the new ids, or to the
 *   existing copy when the original was a duplicate, and dropped if the original is missing.
 * - Comp solves stay comp when their round is in [incomingRounds] (CubeTrace backups), and the
 *   round is created with a fresh id. A round the session already has (any of its solves is a
 *   duplicate) is left as it is: its other incoming solves are skipped too, so re-importing a
 *   backup never adds a solve to a finished round. Comp solves without their round (other
 *   timers, older files) become practice solves.
 * - A session has at most one open round, and only as its newest. An imported open round that
 *   can't be that is marked abandoned at its last solve.
 */
fun planImport(
    incoming: List<Solve>,
    existing: List<Solve>,
    incomingRounds: List<CompRound> = emptyList(),
    existingRounds: List<CompRound> = emptyList(),
): ImportPlan {
    val existingByKey = HashMap<String, String>()
    importKeys(existing).forEachIndexed { i, k -> existingByKey[k] = existing[i].id }
    val matches = HashMap<String, String>() // incoming solve id -> the existing copy's id
    importKeys(incoming).forEachIndexed { i, key -> existingByKey[key]?.let { matches[incoming[i].id] = it } }

    val knownRounds = incomingRounds.associateBy { it.id }
    val roundIds = HashMap<String, String>() // incoming round id -> id of the round to create
    val roundsAlreadyThere = HashSet<String>()
    incoming.filter { it.mode == SolveMode.COMP && it.roundId in knownRounds }
        .groupBy { it.roundId!! }
        .forEach { (roundId, solves) ->
            if (solves.any { it.id in matches }) roundsAlreadyThere += roundId else roundIds[roundId] = newId()
        }

    val newIds = HashMap<String, String>()
    val keep = ArrayList<Solve>()
    var duplicates = 0
    for (s in incoming) {
        val match = matches[s.id]
        if (match != null || (s.mode == SolveMode.COMP && s.roundId in roundsAlreadyThere)) {
            if (match != null) newIds[s.id] = match
            duplicates++
        } else {
            newIds[s.id] = newId()
            keep += s
        }
    }
    val toAdd = keep.map { s ->
        val roundId = if (s.mode == SolveMode.COMP) s.roundId?.let(roundIds::get) else null
        if (roundId != null) {
            s.copy(id = newIds.getValue(s.id), roundId = roundId, retryOf = null)
        } else {
            s.copy(
                id = newIds.getValue(s.id),
                mode = SolveMode.PRACTICE,
                roundId = null,
                retryOf = s.retryOf?.let(newIds::get),
            )
        }
    }

    val created = incomingRounds.filter { it.id in roundIds }.map { it.copy(id = roundIds.getValue(it.id)) }.sortedBy { it.startedAt }
    val newestExisting = existingRounds.maxOfOrNull { it.startedAt }
    val stayOpen = created.lastOrNull()?.takeIf {
        it.isOpen && existingRounds.none(CompRound::isOpen) && (newestExisting == null || it.startedAt > newestExisting)
    }
    val rounds = created.map { r ->
        if (!r.isOpen || r === stayOpen) r
        else r.copy(abandonedAt = toAdd.filter { it.roundId == r.id }.mapNotNull { it.solvedAt }.maxOrNull() ?: r.startedAt)
    }
    val existingById = existing.associateBy { it.id }
    val addSplits = incoming.mapNotNull { s ->
        val copy = matches[s.id]?.let(existingById::get) ?: return@mapNotNull null
        if (s.splits.isEmpty() || copy.splits.isNotEmpty()) null else copy.id to s.splits
    }.toMap()
    return ImportPlan(toAdd, duplicates, rounds, addSplits)
}
