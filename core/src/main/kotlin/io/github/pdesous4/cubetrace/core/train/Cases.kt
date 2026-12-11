package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Move
import io.github.pdesous4.cubetrace.core.cube.inverseTurns
import io.github.pdesous4.cubetrace.core.cube.parseTurns

/** A set of algorithm cases the trainer drills. [key] prefixes case tags ("oll:27"). */
enum class CaseSet(val key: String, val label: String, val category: String) {
    OLL("oll", "OLL", "oll"),
    PLL("pll", "PLL", "pll"),
    /** Single F2L pairs, in any of the four slots ([F2lSlot]). Timed into Last slot, not F2L (plan §5.15). */
    F2L("f2l", "F2L pairs", "ls"),
}

/** How far the user is with a case. */
enum class CaseStatus(val label: String) { NOT_LEARNED("Not learned"), LEARNING("In progress"), LEARNED("Learned") }

/**
 * One case: [algs] solve it from the solve grip (cross on D, last layer on U, F2L pairs in
 * the front-right slot); the first is the default. The case itself is defined by its
 * algorithm: [state] is a solved cube with the inverse applied.
 */
data class AlgCase(
    val set: CaseSet,
    val id: String,
    val group: String,
    val algs: List<String>,
    val nickname: String? = null,
) {
    /** Stored on solves and trainer rows, e.g. "oll:27", "pll:Ua", "f2l:12". */
    val key: String get() = "${set.key}:$id"

    /** "OLL 27", "Ua perm", "F2L 12". */
    val name: String get() = when (set) {
        CaseSet.OLL -> "OLL $id"
        CaseSet.PLL -> "$id perm"
        CaseSet.F2L -> "F2L $id"
    }

    val alg: String get() = algs.first()

    /**
     * [alg] as this case shows it: for OLL and PLL a leading y turn is dropped, since the case is
     * then shown from the angle the rest of the alg starts at ([state] of the result). F2L keeps
     * it, as there it moves the pair to another slot.
     */
    fun shown(alg: String): String = if (set == CaseSet.F2L) alg.trim() else withoutLeadingY(alg)

    /**
     * The algs for [slot] (F2L only; every other set and FR use [algs]), in [AlgStyle.ORDER]: each
     * FR alg after the y turn that brings [slot] to the front (merged with any y the alg starts
     * with), and the slot's algs without a rotation ([F2L_PLAIN_ALGS]).
     */
    fun algs(slot: F2lSlot): List<String> = if (slot == F2lSlot.FR || set != CaseSet.F2L) algs else slotAlgs.getValue(slot)

    private val slotAlgs: Map<F2lSlot, List<String>> by lazy {
        F2lSlot.entries.associateWith { slot ->
            (algs.map { withLeadingY(it, slot.toFront) } + F2L_PLAIN_ALGS[CaseTag.slotKey(key, slot)].orEmpty()).distinct().sortedWith(AlgStyle.ORDER)
        }
    }

    /** The case with its pair in [slot]: the FR state seen after the slot's view rotation. */
    fun state(slot: F2lSlot): Cube3 = if (slot == F2lSlot.FR) state() else state().reoriented(slot.viewTurns)

    /**
     * The case in the solve grip, made by undoing [alg] (or [using]) from solved. An alg with
     * rotations, slices or wide turns ends with the solved cube held differently, so the undo
     * starts from a solved cube in that grip. A PLL alg may leave a final AUF; the case is then
     * the one with the fewest pieces out of place (the alg ends with that AUF to do), so a
     * diagram shows its clean form whichever alg comes first.
     */
    fun state(using: String = alg): Cube3 {
        val turns = parseTurns(using)
        // Centres move the same way whatever the stickers are: find the grip the alg ends in.
        val end = Cube3.SOLVED.applyTurns(turns)
        val back = Cube3.ROTATIONS.first { end.applyTurns(it).centresHome }
        fun undoneFrom(solved: Cube3) = solved.applyTurns(back.inverseTurns()).applyTurns(turns.inverseTurns()).normalized()
        if (set != CaseSet.PLL) return undoneFrom(Cube3.SOLVED)
        val u = Move(Face.U, 1)
        return generateSequence(Cube3.SOLVED) { it.apply(u) }.take(4).map(::undoneFrom).minBy { CaseShape.pllArrows(it).size }
    }
}

/**
 * The 57 OLL, 21 PLL and 41 F2L cases, all with the standard numbering and names (F2L as on the
 * speedsolving wiki; groups are CubeTrace's, by where the pair's pieces are). The algs are
 * CubeTrace's own, found by [AlgSearch] (`CaseAlgs.kt`), in [AlgStyle.ORDER]; `CasesTest` checks every
 * one (it keeps the right pieces solved, all cases are distinct and the sets complete).
 */
object Cases {
    private fun oll(id: Int, group: String, nickname: String? = null) =
        AlgCase(CaseSet.OLL, id.toString(), group, algsFor("oll:$id"), nickname)

    private fun pll(id: String, group: String) = AlgCase(CaseSet.PLL, id, group, algsFor("pll:$id"))

    // F2L: the generated algs plus those without a rotation.
    private fun f2l(id: Int, group: String) = AlgCase(
        CaseSet.F2L, id.toString(), group,
        (algsFor("f2l:$id") + F2L_PLAIN_ALGS[CaseTag.slotKey("f2l:$id", F2lSlot.FR)].orEmpty()).distinct().sortedWith(AlgStyle.ORDER),
    )

    private fun algsFor(key: String): List<String> = CASE_ALGS[key]?.sortedWith(AlgStyle.ORDER) ?: error("No algs for $key: regenerate CaseAlgs.kt")

    val OLL: List<AlgCase> = listOf(
        oll(1, "Dot"),
        oll(2, "Dot"),
        oll(3, "Dot"),
        oll(4, "Dot"),
        oll(5, "Square"),
        oll(6, "Square"),
        oll(7, "Lightning"),
        oll(8, "Lightning"),
        oll(9, "Fish"),
        oll(10, "Fish"),
        oll(11, "Lightning"),
        oll(12, "Lightning"),
        oll(13, "Knight move"),
        oll(14, "Knight move"),
        oll(15, "Knight move"),
        oll(16, "Knight move"),
        oll(17, "Dot"),
        oll(18, "Dot"),
        oll(19, "Dot"),
        oll(20, "Dot"),
        oll(21, "Cross (OCLL)", nickname = "H"),
        oll(22, "Cross (OCLL)", nickname = "Pi"),
        oll(23, "Cross (OCLL)", nickname = "Headlights"),
        oll(24, "Cross (OCLL)", nickname = "Chameleon"),
        oll(25, "Cross (OCLL)", nickname = "Bowtie"),
        oll(26, "Cross (OCLL)", nickname = "Antisune"),
        oll(27, "Cross (OCLL)", nickname = "Sune"),
        oll(28, "Corners oriented"),
        oll(29, "Awkward"),
        oll(30, "Awkward"),
        oll(31, "P"),
        oll(32, "P"),
        oll(33, "T"),
        oll(34, "C"),
        oll(35, "Fish"),
        oll(36, "W"),
        oll(37, "Fish"),
        oll(38, "W"),
        oll(39, "Lightning"),
        oll(40, "Lightning"),
        oll(41, "Awkward"),
        oll(42, "Awkward"),
        oll(43, "P"),
        oll(44, "P"),
        oll(45, "T"),
        oll(46, "C"),
        oll(47, "L"),
        oll(48, "L"),
        oll(49, "L"),
        oll(50, "L"),
        oll(51, "Line"),
        oll(52, "Line"),
        oll(53, "L"),
        oll(54, "L"),
        oll(55, "Line"),
        oll(56, "Line"),
        oll(57, "Corners oriented"),
    )

    val PLL: List<AlgCase> = listOf(
        pll("Aa", "Corners only"),
        pll("Ab", "Corners only"),
        pll("E", "Corners only"),
        pll("F", "Adjacent swap"),
        pll("Ga", "Adjacent swap"),
        pll("Gb", "Adjacent swap"),
        pll("Gc", "Adjacent swap"),
        pll("Gd", "Adjacent swap"),
        pll("H", "Edges only"),
        pll("Ja", "Adjacent swap"),
        pll("Jb", "Adjacent swap"),
        pll("Na", "Diagonal swap"),
        pll("Nb", "Diagonal swap"),
        pll("Ra", "Adjacent swap"),
        pll("Rb", "Adjacent swap"),
        pll("T", "Adjacent swap"),
        pll("Ua", "Edges only"),
        pll("Ub", "Edges only"),
        pll("V", "Diagonal swap"),
        pll("Y", "Diagonal swap"),
        pll("Z", "Edges only"),
    )

    val F2L: List<AlgCase> = listOf(
        f2l(1, "Basic inserts"),
        f2l(2, "Basic inserts"),
        f2l(3, "Basic inserts"),
        f2l(4, "Basic inserts"),
        f2l(5, "Corner on top, facing side"),
        f2l(6, "Corner on top, facing side"),
        f2l(7, "Corner on top, facing side"),
        f2l(8, "Corner on top, facing side"),
        f2l(9, "Corner on top, facing side"),
        f2l(10, "Corner on top, facing side"),
        f2l(11, "Corner on top, facing side"),
        f2l(12, "Corner on top, facing side"),
        f2l(13, "Corner on top, facing side"),
        f2l(14, "Corner on top, facing side"),
        f2l(15, "Corner on top, facing side"),
        f2l(16, "Corner on top, facing side"),
        f2l(17, "Corner on top, facing up"),
        f2l(18, "Corner on top, facing up"),
        f2l(19, "Corner on top, facing up"),
        f2l(20, "Corner on top, facing up"),
        f2l(21, "Corner on top, facing up"),
        f2l(22, "Corner on top, facing up"),
        f2l(23, "Corner on top, facing up"),
        f2l(24, "Corner on top, facing up"),
        f2l(25, "Corner in slot"),
        f2l(26, "Corner in slot"),
        f2l(27, "Corner in slot"),
        f2l(28, "Corner in slot"),
        f2l(29, "Corner in slot"),
        f2l(30, "Corner in slot"),
        f2l(31, "Edge in slot"),
        f2l(32, "Edge in slot"),
        f2l(33, "Edge in slot"),
        f2l(34, "Edge in slot"),
        f2l(35, "Edge in slot"),
        f2l(36, "Edge in slot"),
        f2l(37, "Both in slot"),
        f2l(38, "Both in slot"),
        f2l(39, "Both in slot"),
        f2l(40, "Both in slot"),
        f2l(41, "Both in slot"),
    )

    fun of(set: CaseSet): List<AlgCase> = when (set) {
        CaseSet.OLL -> OLL
        CaseSet.PLL -> PLL
        CaseSet.F2L -> F2L
    }

    private val BY_KEY: Map<String, AlgCase> by lazy { (OLL + PLL + F2L).associateBy { it.key } }

    fun byKey(key: String): AlgCase? = BY_KEY[key]

    /** Groups of [set] in display order, each with its cases. */
    fun groups(set: CaseSet): List<Pair<String, List<AlgCase>>> = of(set).groupBy { it.group }.toList()
}

/** [alg] without the y, y' or y2 turns it starts with: "y' R U R'" is "R U R'" seen from another side. */
fun withoutLeadingY(alg: String): String =
    alg.trim().split(Regex("\\s+")).dropWhile { Regex("y2?'?").matches(it) }.joinToString(" ")

/** Quarter turns (clockwise) of each y turn. */
private val Y_QUARTERS = mapOf("y" to 1, "y2" to 2, "y2'" to 2, "y'" to 3)

/** [alg] with [quarters] clockwise y turns added before it, merged with the y turns it starts with. */
internal fun withLeadingY(alg: String, quarters: Int): String {
    val moves = alg.trim().split(Regex("\\s+"))
    val ys = moves.takeWhile { it in Y_QUARTERS }
    val total = (quarters + ys.sumOf { Y_QUARTERS.getValue(it) }).mod(4)
    val y = listOf("", "y", "y2", "y'")[total]
    return (listOf(y).filter { it.isNotEmpty() } + moves.drop(ys.size)).joinToString(" ")
}
