package io.github.pdesous4.cubetrace.core.parse

import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.PLUS_TWO_MS
import io.github.pdesous4.cubetrace.core.model.Penalty
import io.github.pdesous4.cubetrace.core.model.Phases
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.model.Solve
import io.github.pdesous4.cubetrace.core.model.SolveSource
import io.github.pdesous4.cubetrace.core.model.Split
import io.github.pdesous4.cubetrace.core.model.SplitSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/*
 * csTimer "Export to file" format (JSON):
 * {
 *   "session1": [ [[penalty, timeMs, ...splits newest first], scramble, comment, unixSeconds], ... ],
 *   "session2": ...,
 *   "properties": { "sessionData": "{\"1\":{\"name\":\"3x3\",\"opt\":{\"scrType\":\"333\"},\"rank\":1}}", ... }
 * }
 * penalty: 0 = OK, -1 = DNF, 2000 = +2 (multiples of 2000 for stacked penalties).
 * Session values and sessionData may themselves be JSON strings.
 */

private val SESSION_KEY = Regex("""^session(\d+)$""")

fun looksLikeCsTimer(root: JsonElement): Boolean =
    root is JsonObject && root.keys.any { SESSION_KEY.matches(it) }

fun parseCsTimer(root: JsonObject): List<Session> {
    val props = root["properties"].unwrapJsonString() as? JsonObject
    val meta = props?.get("sessionData").unwrapJsonString() as? JsonObject

    data class Ranked(val rank: Int, val session: Session)

    val sessions = mutableListOf<Ranked>()
    for ((key, value) in root) {
        val num = SESSION_KEY.matchEntire(key)?.groupValues?.get(1) ?: continue
        val entries = value.unwrapJsonString() as? JsonArray ?: continue

        val parsed = entries.mapNotNull(::parseEntry)
        if (parsed.isEmpty()) continue
        // Multi-phase sessions: name the splits after phases guessed from the usual split count.
        val splitCount = parsed.filter { it.splits.isNotEmpty() }.groupingBy { it.splits.size }.eachCount()
            .maxByOrNull { it.value }?.key
        val phases = splitCount?.let { Phases.guess(it + 1) }.orEmpty()
        val solves = parsed.map { s ->
            if (s.splits.isEmpty()) s
            else s.copy(splits = Phases.rename(s.splits, if (s.splits.size == splitCount) phases else Phases.numbered(s.splits.size + 1)))
        }

        val info = meta?.get(num).unwrapJsonString() as? JsonObject
        val name = (info?.get("name") as? JsonPrimitive)?.contentOrNull ?: "Session $num"
        val scrType = ((info?.get("opt") as? JsonObject)?.get("scrType") as? JsonPrimitive)?.contentOrNull
        val rank = (info?.get("rank") as? JsonPrimitive)?.intOrNull ?: num.toInt()
        // Training scrambles ("f2l", "pll", ...) are 3x3 sessions in a training category.
        val training = csTimerTrainingCategory(scrType)
        sessions += Ranked(
            rank,
            Session(
                id = "cstimer-$num", name = name,
                event = if (training != null) "333" else normalizeEvent(scrType) ?: scrType,
                source = "csTimer", solves = solves,
                category = training?.let(Categories::normalize) ?: Categories.FULL,
                phases = phases,
            ),
        )
    }
    return sessions.sortedBy { it.rank }.map { it.session }
}

private fun parseEntry(entry: JsonElement): Solve? {
    val arr = entry as? JsonArray ?: return null
    val result = arr.getOrNull(0) as? JsonArray ?: return null
    val pen = (result.getOrNull(0) as? JsonPrimitive)?.longOrNull ?: 0
    val ms = (result.getOrNull(1) as? JsonPrimitive)?.longOrNull ?: return null

    var penalty = Penalty.OK
    var time = ms
    if (pen == -1L) {
        penalty = Penalty.DNF
    } else if (pen > 0) {
        penalty = Penalty.PLUS2
        time = ms + pen - PLUS_TWO_MS // stacked penalties: keep the extra beyond one +2 in the raw time
    }
    val seconds = (arr.getOrNull(3) as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    // Multi-phase splits follow the time, newest first: [pen, total, end of phase N-1, ..., end of phase 1],
    // each measured from the start. Read order-agnostically, keeping those inside the solve.
    val splits = (2 until result.size)
        .mapNotNull { (result[it] as? JsonPrimitive)?.longOrNull }
        .filter { it in 1 until ms }
        .distinct().sorted()
        .map { Split(phase = "", offsetMs = it, source = SplitSource.MANUAL) }
    return Solve(
        timeMs = time,
        penalty = penalty,
        scramble = (arr.getOrNull(1) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(),
        comment = (arr.getOrNull(2) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(),
        solvedAt = seconds?.let { (it * 1000).toLong() },
        source = SolveSource.IMPORT,
        splits = splits,
    )
}

/** csTimer sometimes stores nested JSON as a string. Parse it if so; otherwise return the element. */
private fun JsonElement?.unwrapJsonString(): JsonElement? {
    if (this is JsonPrimitive && isString) {
        return runCatching { Json.parseToJsonElement(content) }.getOrNull()
    }
    return this
}
