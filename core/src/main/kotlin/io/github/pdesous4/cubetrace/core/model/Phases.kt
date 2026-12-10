package io.github.pdesous4.cubetrace.core.model

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** A named list of solve phases, e.g. CFOP = Cross, F2L, OLL, PLL. */
data class PhasePreset(val name: String, val phases: List<String>)

/**
 * The phases a session's solves are split into (plan §5.9). A session with phases records a
 * split at each phase change: with N phases the timer takes N-1 split presses, then the Nth
 * press stops it. No phases (an empty list) means plain single-press timing.
 *
 * Splits are stored as [Split] rows, one per phase boundary: split i is the end of phase i,
 * named after it, at its offset from the start. The last phase ends when the solve does, so
 * it has no row. Per-phase stats match splits to phases by position, so renaming a phase
 * later keeps old solves in its stats.
 */
object Phases {
    const val MIN = 2
    const val MAX = 8
    const val MAX_NAME = 20

    val PRESETS = listOf(
        PhasePreset("CFOP", listOf("Cross", "F2L", "OLL", "PLL")),
        PhasePreset("Roux", listOf("First block", "Second block", "CMLL", "LSE")),
        PhasePreset("ZZ", listOf("EOLine", "F2L", "LL")),
        PhasePreset("BLD", listOf("Memo", "Execution")),
    )

    val CFOP: List<String> get() = PRESETS.first().phases

    /** The preset with exactly these phases, if any. */
    fun preset(phases: List<String>): PhasePreset? = PRESETS.firstOrNull { it.phases == phases }

    /** "Phase 1", "Phase 2", ... for [n] phases whose names are unknown. */
    fun numbered(n: Int): List<String> = (1..n).map { "Phase $it" }

    /**
     * Cleans typed phase names: trimmed, blanks dropped, cut to [MAX_NAME], duplicates removed,
     * at most [MAX]. Fewer than [MIN] left means no phases (an empty list).
     */
    fun normalize(names: List<String>): List<String> {
        val clean = names.map { it.trim().take(MAX_NAME) }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.take(MAX)
        return if (clean.size < MIN) emptyList() else clean
    }

    /** Phase names typed as one comma-separated line. */
    fun parse(text: String): List<String> = normalize(text.split(','))

    /** Phase names for a list of [n] phases recorded elsewhere (an import): CFOP for 4, else numbered. */
    fun guess(n: Int): List<String> = if (n == CFOP.size) CFOP else numbered(n)

    /** Phases as stored: a JSON array of names, or "" for none. */
    fun toJson(phases: List<String>): String =
        if (phases.isEmpty()) "" else Json.encodeToString(ListSerializer(String.serializer()), phases)

    /** Reads [toJson]'s text; anything unreadable means no phases. */
    fun fromJson(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return runCatching { normalize(Json.decodeFromString(ListSerializer(String.serializer()), text)) }.getOrDefault(emptyList())
    }

    /** [splits] renamed after [phases] by position, when the counts fit (one split per boundary). */
    fun rename(splits: List<Split>, phases: List<String>): List<Split> =
        if (splits.size != phases.size - 1) splits
        else splits.sortedBy { it.offsetMs }.mapIndexed { i, s -> s.copy(phase = phases[i]) }
}

/**
 * How long each phase of [this] solve took, from its raw time (penalties aren't part of any
 * phase), or null when its splits don't fit [phaseCount] phases. Splits must be strictly
 * increasing and inside the solve.
 */
fun Solve.phaseDurations(phaseCount: Int): List<Long>? {
    if (phaseCount < Phases.MIN || splits.size != phaseCount - 1) return null
    val offsets = splits.map { it.offsetMs }.sorted()
    var prev = 0L
    val out = ArrayList<Long>(phaseCount)
    for (o in offsets) {
        if (o <= prev || o >= timeMs) return null
        out += o - prev
        prev = o
    }
    out += timeMs - prev
    return out
}

/**
 * Checks edited split [offsets] (one per phase boundary, in order) for a solve of [timeMs]:
 * each must be after the previous one and before the end. Returns an error message, or null when fine.
 */
fun splitOffsetsError(offsets: List<Long>, timeMs: Long): String? {
    var prev = 0L
    offsets.forEachIndexed { i, o ->
        if (o <= prev) return if (i == 0) "Each split must be after the start." else "Each split must come after the one before it."
        if (o >= timeMs) return "Each split must be before the end of the solve."
        prev = o
    }
    return null
}
