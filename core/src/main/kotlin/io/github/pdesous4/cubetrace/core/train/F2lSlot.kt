package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Turn
import io.github.pdesous4.cubetrace.core.cube.parseTurns
import kotlinx.serialization.Serializable

/**
 * The four F2L slots, in the solve grip (cross on D). An F2L case in another slot is the FR case
 * seen after [view]: the same pieces in the same places relative to that slot.
 */
@Serializable
enum class F2lSlot(val label: String, val view: String, sideA: Face, sideB: Face) {
    FR("Front right", "", Face.F, Face.R),
    FL("Front left", "y", Face.F, Face.L),
    BR("Back right", "y'", Face.B, Face.R),
    BL("Back left", "y2", Face.B, Face.L);

    /** The colours of the slot's corner (cross colour first) and edge, in the solve grip. */
    val cornerColors: Set<Face> = setOf(Face.D, sideA, sideB)
    val edgeColors: Set<Face> = setOf(sideA, sideB)

    /** The rotation that turns the FR case into this slot's case, as turns. */
    val viewTurns: List<Turn> get() = parseTurns(view)

    /** Clockwise quarter y turns that bring this slot to the front right: the inverse of [view]. */
    val toFront: Int get() = when (this) { FR -> 0; FL -> 3; BR -> 1; BL -> 2 }
}

/**
 * Case tags stored on solves ([io.github.pdesous4.cubetrace.core.model.Solve.trainingCase]). F2L
 * cases in a slot other than FR get the slot after an `@` ("f2l:12@BL"); FR keeps the plain key,
 * as before slots existed. Stats keys for one slot always name it ("f2l:12@FR").
 */
object CaseTag {
    /** The tag stored on a solve of [caseKey] in [slot]. */
    fun of(caseKey: String, slot: F2lSlot = F2lSlot.FR): String = if (slot == F2lSlot.FR) caseKey else slotKey(caseKey, slot)

    /** The key for one slot of a case, always with the slot: per-slot stats, picks and algs. */
    fun slotKey(caseKey: String, slot: F2lSlot): String = "$caseKey@${slot.name}"

    /**
     * The trainer-state key (status and chosen alg) of a tag or slot key: the tag ("f2l:12" for FR,
     * "f2l:12@BL" otherwise), so "f2l:12@FR" becomes "f2l:12". Non-F2L keys are unchanged.
     */
    fun stateKey(tag: String): String {
        val (key, slot) = parse(tag)
        return if (slot == null) key else of(key, slot)
    }

    /** The case key and slot of a tag; the slot is null for anything that isn't an F2L case. */
    fun parse(tag: String): Pair<String, F2lSlot?> {
        val at = tag.indexOf('@')
        val key = if (at < 0) tag else tag.substring(0, at)
        if (!key.startsWith("${CaseSet.F2L.key}:")) return key to null
        val slot = if (at < 0) F2lSlot.FR else F2lSlot.entries.firstOrNull { it.name == tag.substring(at + 1) }
        return key to (slot ?: F2lSlot.FR)
    }
}
