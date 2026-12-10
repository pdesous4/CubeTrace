package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.inverseTurns
import io.github.pdesous4.cubetrace.core.cube.parseTurns

/** A set of algorithm cases the trainer drills. [key] prefixes case tags ("oll:27"). */
enum class CaseSet(val key: String, val label: String, val category: String) {
    OLL("oll", "OLL", "oll"),
    PLL("pll", "PLL", "pll"),
    /** Single F2L pairs (front-right slot). Timed into Last slot, not F2L (plan §5.15). */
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
     * The case in the solve grip, made by undoing [alg] (or [using]) from solved. An alg with
     * rotations, slices or wide turns ends with the solved cube held differently, so the undo
     * starts from a solved cube in that grip.
     */
    fun state(using: String = alg): Cube3 {
        val turns = parseTurns(using)
        // Centres move the same way whatever the stickers are: find the grip the alg ends in.
        val end = Cube3.SOLVED.applyTurns(turns)
        val back = Cube3.ROTATIONS.first { end.applyTurns(it).centresHome }
        return Cube3.SOLVED.applyTurns(back.inverseTurns()).applyTurns(turns.inverseTurns()).normalized()
    }
}

/**
 * The 57 OLL, 21 PLL and 41 F2L cases, all with the standard numbering and names (F2L as on the
 * speedsolving wiki; groups are CubeTrace's, by where the pair's pieces are). Every alg is checked by
 * `CasesTest` (it keeps the right pieces solved, all cases are distinct and the sets complete).
 */
object Cases {
    private fun oll(id: Int, group: String, vararg algs: String, nickname: String? = null) =
        AlgCase(CaseSet.OLL, id.toString(), group, algs.toList(), nickname)

    private fun pll(id: String, group: String, vararg algs: String) = AlgCase(CaseSet.PLL, id, group, algs.toList())

    private fun f2l(id: Int, group: String, vararg algs: String) = AlgCase(CaseSet.F2L, id.toString(), group, algs.toList())

    val OLL: List<AlgCase> = listOf(
        oll(1, "Dot", "R U2 R2 F R F' U2 R' F R F'", "R U' R2 D' r U' r' D R2 U R'", "L' U2 L2 F' L' F U2 L F' L' F", "R U2 R' R' F R F' U2 R' F R F'", "y R U' R2 D' r U' r' D R2 U R'", "f R U R' U' R f' U' r' U' R U M'"),
        oll(2, "Dot", "F R U R' U' F' f R U R' U' f'", "r U r' U2 r U2 R' U2 R U' r'", "F' L' U' L U F f' L' U' L U f", "y' R U' R2 D' r U r' D R2 U R'", "F R U R' U' S R U R' U' f'", "y r U r' U2 R U2 R' U2 r U' r'"),
        oll(3, "Dot", "f R U R' U' f' U' F R U R' U' F'", "r' R2 U R' U r U2 r' U M'", "R' F2 R2 U2 R' F R U2 R2 F2 R", "y' f R U R' U' f' U' F R U R' U' F'", "y R' F2 R2 U2 R' F R U2 R2 F2 R", "M R U R' U r U2 r' U M'"),
        oll(4, "Dot", "f R U R' U' f' U F R U R' U' F'", "M U' r U2 r' U' R U' R' M'", "f' L' U' L U f U F' L' U' L U F", "y' f R U R' U' f' U F R U R' U' F'", "y' R' F2 R2 U2 R' F' R U2 R2 F2 R", "R' F R F' U' S R' U' R U R S'", "y F U R U' R' F' U' F R U R' U' F'"),
        oll(5, "Square", "r' U2 R U R' U r", "l' U2 L U L' U l", "y2 l' U2 L U L' U l", "y2 R' F2 r U r' F R", "y2 R' F2 L F L' F R"),
        oll(6, "Square", "r U2 R' U' R U' r'", "l U2 L' U' L U' l'", "F U' R2 D R' U' R D' R2 U F'", "y2 l U2 L' U' L U' l'", "L F2 l' U' l F' L'"),
        oll(7, "Lightning", "r U R' U R U2 r'", "L' U2 L U2 L F' L' F", "S' R U R' U R U2 R' U S", "y2 f R U R' U' f' y2 F R' F' r U R U' r'"),
        oll(8, "Lightning", "l' U' L U' L' U2 l", "R U2 R' U2 R' F R F'", "y2 r' U' R U' R' U2 r", "R' F' r U' r' F2 R"),
        oll(9, "Fish", "R U R' U' R' F R2 U R' U' F'", "L' U' L U' L F' L' F L' U2 L", "F' U' F L F' L' U L F L'", "y R U R' U' R' F R R U R' U' F'", "y R U R' U' R' F R2 U R' U' F'", "R U2 R' U' S' R U' R' S", "y' L' U' L U' L F' L' F L' U2 L", "y2 F' U' F r U' r' U r U r'"),
        oll(10, "Fish", "R U R' U R' F R F' R U2 R'", "F U F' R' F R U' R' F' R", "L' U' L U L F' L2 U' L U F", "y F U F' R' F R U' R' F' R", "y2 L' U' L U L F' L2 U' L U F", "y M' R' U2 R U R' U R U M"),
        oll(11, "Lightning", "r U R' U R' F R F' R U2 r'", "M R U R' U R U2 R' U M'", "M' L U L' U L U2 L' U L' l", "r' R2 U R' U R U2 R' U M'", "y2 r U R' U R' F R F' R U2 r'", "S R U R' U R U2 R' U2 S'"),
        oll(12, "Lightning", "M' R' U' R U' R' U2 R U' R r'", "F R U R' U' F' U F R U R' U' F'", "r R2 U' R U' R' U2 R U' M", "y' M' R' U' R U' R' U2 R U' M", "y' S R' U' R U' R' U2 R U2 S'", "y M L' U' L U' L' U2 L U' M'"),
        oll(13, "Knight move", "F U R U' R2 F' R U R U' R'", "r U' r' U' r U r' F' U F", "L F' L' U' L F L' F' U F", "F U R U2 R' U' R U R' F'", "y2 f R U R2 U' R' U R U' f'"),
        oll(14, "Knight move", "R' F R U R' F' R F U' F'", "F' U' L' U L2 F L' U' L' U L", "l' U l U l' U' l F U' F'", "r U R' U' r' F R2 U R' U' F'", "S R U R' U' R' F R2 U R' U' f'"),
        oll(15, "Knight move", "r' U' r R' U' R U r' U r", "l' U' l L' U' L U l' U l", "y2 l' U' l L' U' L U l' U l", "r' U' M' U' R U r' U r", "y2 R' F' R L' U' L U R' F R"),
        oll(16, "Knight move", "r U r' R U R' U' r U' r'", "l U l' L U L' U' l U' l'", "r U M U R' U' r U' r'", "y2 R' F R U R' U' F' R U' R' U2 R", "y2 l U l' L U L' U' l U' l'"),
        oll(17, "Dot", "F R' F' R2 r' U R U' R' U' M'", "R U R' U R' F R F' U2 R' F R F'", "F' L F L2 l U' L' U L U M'", "y2 F R' F' R U S' R U' R' S", "y2 F R' F' R2 r' U R U' R' U' M'", "y' F' r U r' U' S r' F r S'"),
        oll(18, "Dot", "r U R' U R U2 r2 U' R U' R' U2 r", "l' U' L U' L' U2 l2 U L' U L U2 l'", "y R U2 R' R' F R F' U2 M' U R U' r'", "y R U2 R2 F R F' U2 M' U R U' r'", "y F S' R U' R' S R U2 R' U' F'", "R D r' U' r D' R' U' R2 F R F' R"),
        oll(19, "Dot", "r' R U R U R' U' M' R' F R F'", "M U R U R' U' M' R' F R F'", "l L' U' L' U' L U M' L F' L' F", "y S' R U R' S U' R' F R F'", "R' U2 F R U R' U' F2 U2 F R", "r' R U R U R' U' r R2 F R F'"),
        oll(20, "Dot", "r U R' U' M2 U R U' R' U' M'", "M U R U R' U' M2 U R U' r'", "l' U' L U M2 U' L' U L U M'", "M' U2 M U2 M' U M U2 M' U2 M", "S' R U R' S U' M' U R U' r'", "S R' U' R U R U R U' R' S'"),
        oll(21, "Cross (OCLL)", "R U2 R' U' R U R' U' R U' R'", "R U R' U R U' R' U R U2 R'", "R' U' R U' R' U R U' R' U2 R", "y R U2 R' U' R U R' U' R U' R'", "y F R U R' U' R U R' U' R U R' U' F'", nickname = "H"),
        oll(22, "Cross (OCLL)", "R U2 R2 U' R2 U' R2 U2 R", "R' U2 R2 U R2 U R2 U2 R'", "L' U2 L2 U L2 U L2 U2 L'", "R U2 R2' U' R2 U' R2' U' U' R", "f R U R' U' S' R U R' U' F'", "f R U R' U' f' F R U R' U' F'", nickname = "Pi"),
        oll(23, "Cross (OCLL)", "R2 D' R U2 R' D R U2 R", "R2 D R' U2 R D' R' U2 R'", "L2 D L' U2 L D' L' U2 L'", "y2 R2 D' R U2 R' D R U2 R", "R U R' U R U2 R2 U' R U' R' U2 R", "y R U R' U' R U' R' U2 R U' R' U2 R U R'", nickname = "Headlights"),
        oll(24, "Cross (OCLL)", "r U R' U' r' F R F'", "R U R D R' U' R D' R2", "l' U' L U l F' L' F", "y2 R' F' r U R U' r' F", "y R U R D R' U' R D' R2", "y' x' R U R' D R U' R' D' x", nickname = "Chameleon"),
        oll(25, "Cross (OCLL)", "F' r U R' U' r' F R", "F R U' R' U' R U2 R' U' F'", "R' F R B' R' F' R B", "F R' F' r U R U' r'", "y F' r U R' U' r' F R", "R U2 R D R' U2 R D' R2", "x R' U R D' R' U' R D x'", nickname = "Bowtie"),
        oll(26, "Cross (OCLL)", "R U2 R' U' R U' R'", "R' U' R U' R' U2 R", "L' U' L U' L' U2 L", "y R U2 R' U' R U' R'", "y2 L' U' L U' L' U2 L", "y2 L' U R U' L U R'", nickname = "Antisune"),
        oll(27, "Cross (OCLL)", "R U R' U R U2 R'", "L' U2 L U L' U L", "R' U2 R U R' U R", "L U L' U L U2 L'", "y' R' U2 R U R' U R", "y L' U2 L U L' U L", "y2 L U L' U L U2 L'", nickname = "Sune"),
        oll(28, "Corners oriented", "r U R' U' r' R U R U' R'", "M' U M U2 M' U M", "r U R' U' M U R U' R'", "F R U R' U' F' U2 F R U R' U' F'", "R' F R S R' F' R S'", "y2 M' U M U2 M' U M"),
        oll(29, "Awkward", "R U R' U' R U' R' F' U' F R U R'", "F' L F' L2 U L U L' U' L F2", "F' U' L' U2 L U L' U2 L U F", "y R U R' U' R U' R' F' U' F R U R'", "r2 D' r U r' D r2 U' r' U' r", "y S' R U R' U' R' F R F' U S", "M U R U R' U' R' F R F' M'"),
        oll(30, "Awkward", "F R' F R2 U' R' U' R U R' F2", "F U R U2 R' U' R U2 R' U' F'", "L' U' L U L' U L F U F' L' U' L", "y2 F U R U2 R' U' R U2 R' U' F'", "y' r' D' r U' r' D r2 U' r' U r U r'", "y2 F R' F R2 U' R' U' R U R' F2", "y S' R' U' R f R' U R U' F'"),
        oll(31, "P", "R' U' F U R U' R' F' R", "S' L' U' L U L F' L' f", "L' U' B U L U' L' B' L", "y S R U R' U' f' U' F", "y2 S' L' U' L U L F' L' f", "y' F R' F' R U R U R' U' R U' R'"),
        oll(32, "P", "L U F' U' L' U L F L'", "S R U R' U' R' F R f'", "R U B' U' R' U R B R'", "y2 L U F' U' L' U L F L'", "y' R' F R F' U' r U' r' U r U r'"),
        oll(33, "T", "R U R' U' R' F R F'", "F R U' R' U R U R' F'", "L' U' L U L F' L' F", "y2 L' U' L U L F' L' F", "y2 r' F' r U r U' r' F", "R U R' F' U' F R U' R'"),
        oll(34, "C", "R U R2 U' R' F R U R U' F'", "F R U R' U' R' F' r U R U' r'", "L' U' L2 U L F' L' U' L' U F", "y2 R U R2 U' R' F R U R U' F'", "y f R f' U' r' U' R U M'", "y2 R U R' U' B' R' F R F' B"),
        oll(35, "Fish", "R U2 R2 F R F' R U2 R'", "L' U2 L2 F' L' F L' U2 L", "R U2 R' R' F R F' R U2 R'", "f R U R' U' f' R U R' U R U2 R'", "R U2 R' d' R' F R U' R' F' R", "y L' U2 L2 F' L' F L' U2 L"),
        oll(36, "W", "L' U' L U' L' U L U L F' L' F", "R' U' R U' R' U R U R B' R' B", "R U R2 F' U' F U R2 U2 R'", "R' U' R U' R' U R U l U' R' U x", "y2 L' U' L U' L' U L U L F' L' F", "y R U R2 F' U' F U R2 U2 R'", "y2 R U R' F' R U R' U' R' F R U' R' F R F'", "R U R' U' F' U2 F U R U R'"),
        oll(37, "Fish", "F R' F' R U R U' R'", "F' L F L' U' L' U L", "F R U' R' U' R U R' F'", "y F' r U r' U' r' F r", "R F R2 F' R U R2 U' R2"),
        oll(38, "W", "R U R' U R U' R' U' R' F R F'", "L U L' U L U' L' U' L' B L B'", "L' U' L2 F U F' U' L2 U2 L", "y F R U' R' S U' R U R' f'", "r U R' U' r' F R U R U' R' F'", "y2 L U L' U L U' L' U' L' B L B'"),
        oll(39, "Lightning", "L F' L' U' L U F U' L'", "R U R' F' U' F U R U2 R'", "y L F' L' U' L U F U' L'", "y' f' r U r' U' r' F r S", "y' R U R' F' U' F U R U2 R'", "y' f' L F L' U' L' U L S"),
        oll(40, "Lightning", "R' F R U R' U' F' U R", "L' U' L F U F' U' L' U2 L", "y R' F R U R' U' F' U R", "y' f R' F' R U R U' R' S'", "R r D r' U r D' r' U' R'", "y' L' U' L F U F' U' L' U2 L"),
        oll(41, "Awkward", "R U R' U R U2 R' F R U R' U' F'", "L U L' U L U2 L' F' L' U' L U F", "y2 R U R' U R U2 R' F R U R' U' F'", "y2 F U R2 D R' U' R D' R2 F'", "y' S U' R' F' U' F U R S'", "M U' F' L' U' L U F M'"),
        oll(42, "Awkward", "R' U' R U' R' U2 R F R U R' U' F'", "L' U' L U' L' U2 L F' L' U' L U F", "y F S' R U R' U' F' U S", "y R' F R F' R' F R F' R U R' U' R U R'", "y R' U' F2 u' R U R' D R2 B"),
        oll(43, "P", "f' L' U' L U f", "R' U' F' U F R", "F' U' L' U L F", "y R' U' F' U F R", "y2 F' U' L' U L F", "B' U' R' U R B"),
        oll(44, "P", "f R U R' U' f'", "F U R U' R' F'", "L U F U' F' L'", "y2 F U R U' R' F'", "y R U B U' B' R'", "y' L U F U' F' L'"),
        oll(45, "T", "F R U R' U' F'", "F' L' U' L U F", "y R' F' U' F U R", "y2 f U R U' R' f'", "y2 F' L' U' L U F"),
        oll(46, "C", "R' U' R' F R F' U R", "L U L F' L' F U' L'", "R' F' U' F R U' R' U2 R", "y F R U R' U' F' U' R U R' U R U2 R'", "l' U2 L2 F' L' F U L' U l"),
        oll(47, "L", "R' U' R' F R F' R' F R F' U R", "F' L' U' L U L' U' L U F", "y' F R' F' R U2 R U' R' U R U2 R'", "y' R' F' U' F U F' U' F U R"),
        oll(48, "L", "F R U R' U' R U R' U' F'", "L U L F' L' F L F' L' F U' L'", "y2 f U R U' R' U R U' R' f'", "F l F l' U' l F l' U' F'", "R U2 R' U' R U R' U2 R' F R F'"),
        oll(49, "L", "r U' r2 U r2 U r2 U' r", "R B' R2 F R2 B R2 F' R", "l U' l2 U l2 U l2 U' l", "y2 r U' r2 U r2 U r2 U' r", "y2 R' F R' F' R2 U2 B' R B R'"),
        oll(50, "L", "r' U r2 U' r2 U' r2 U r'", "R' F R2 B' R2 F' R2 B R'", "l' U l2 U' l2 U' l2 U l'", "y2 R' F R2 B' R2 F' R2 B R'", "y' R U2 R' U' R U' R' F R U R' U' F'", "y2 l' U l2 U' l2 U' l2 U l'"),
        oll(51, "Line", "F U R U' R' U R U' R' F'", "f R U R' U' R U R' U' f'", "F' U' L' U L U' L' U L F", "y2 F U R U' R' U R U' R' F'", "y' R' U' R' F R F' R U' R' U2 R", "y r' F' U' F U F' U' F U r"),
        oll(52, "Line", "R U R' U R U' B U' B' R'", "R' F' U' F U' R U R' U R", "L' U' L U' L' U B' U B L", "y2 R' F' U' F U' R U R' U R", "R U R' U R d' R U' R' F'", "R U R' U R U' y R U' R' F'"),
        oll(53, "L", "l' U2 L U L' U' L U L' U l", "r' U' R U' R' U R U' R' U2 r", "l' U' L U' L' U L U' L' U2 l", "y r' U2 R U R' U' R U R' U r", "y2 l' U' L U' L' U L U' L' U2 l", "y' l' U2 L U L' U' L U L' U l"),
        oll(54, "L", "r U2 R' U' R U R' U' R U' r'", "r U R' U R U' R' U R U2 r'", "l U L' U L U' L' U L U2 l'", "y' r U2 R' U' R U R' U' R U' r'", "y' r U r' R U R' U' R U R' U' r U' r'", "y2 l U L' U L U' L' U L U2 l'"),
        oll(55, "Line", "R' F R U R U' R2 F' R2 U' R' U R U R'", "R U2 R2 U' R U' R' U2 F R F'", "r U2 R2 F R F' U2 r' F R F'", "y R' F U R U' R2 F' R2 U R' U' R", "y R' F R U R U' R2 F' R2 U' R' U R U R'"),
        oll(56, "Line", "r' U' r U' R' U R U' R' U R r' U r", "F R U R' U' R F' r U R' U' r'", "l U l' U L U' L' U L U' L' l U' l'", "r U r' U R U' R' U R U' R' r U' r'", "r U r' U R U' R' M' U R U2 r'"),
        oll(57, "Corners oriented", "R U R' U' M' U R U' r'", "R U R' U' r R' U R U' r'", "L' U' L U M' U' L' U l", "y R U' R' S' R U R' S", "y R U R' S' R U' R' S", "R U R' U' R' r U R U' r'"),
    )

    val PLL: List<AlgCase> = listOf(
        pll("Aa", "Corners only", "x R' U R' D2 R U' R' D2 R2 x'", "x L2 D2 L' U' L D2 L' U L' x'", "R' F R' B2 R F' R' B2 R2", "x' L' U L' D2 L U' L' D2 L2 x", "y' x L2 D2 L' U' L D2 L' U L'", "l' U R' D2 R U' R' D2 R2 x'", "y x' R2 D2 R' U' R D2 R' U R' x"),
        pll("Ab", "Corners only", "x R2 D2 R U R' D2 R U' R x'", "R2 B2 R F R' B2 R F' R", "x L U' L D2 L' U L D2 L2 x'", "y' x L U' L D2 L' U L D2 L2", "y x' R U' R D2 R' U R D2 R2 x", "R' B' R U' R D R' U R D' R2 B R"),
        pll("E", "Corners only", "x' R U' R' D R U R' D' R U R' D R U' R' D' x", "R2 U R' U' y R U R' U' R U R' U' R U R' y' R U' R2", "x' L' U L D' L' U' L D L' U' L D' L' U L D x", "y x' R U' R' D R U R' D' R U R' D R U' R' D' x", "y R' U' R' D' R U' R' D R U R' D' R U R' D R2", "R2 U F' R' U R U' R' U R U' R' U R U' F U' R2", "y x' L' U L D' L' U' L D L' U' L D' L' U L D"),
        pll("F", "Adjacent swap", "R' U' F' R U R' U' R' F R2 U' R' U' R U R' U R", "R' U R U' R2 F' U' F U R F R' F' R2", "L U F L' U' L U L F' L2 U L U L' U' L U' L'", "y R' U' F' R U R' U' R' F R2 U' R' U' R U R' U R", "y R' F R f' R' F R2 U R' U' R' F' R2 U R' S", "y R2 F R F' R' U' F' U F R2 U R' U' R"),
        pll("Ga", "Adjacent swap", "R2 U R' U R' U' R U' R2 U' D R' U R D'", "R2 u R' U R' U' R u' R2 y' R' U R", "L2 U L' U L' U' L U' L2 U' D L' U L D'", "R2 U R' U R' U' R U' R2 D U' R' U R D'", "y R U R' F' R U R' U' R' F R U' R' F R2 U' R' U' R U R' F'", "R2 u R' U R' U' R u' R2 F' U F", "L2 F2 L' U2 L' U2 L F' L' U' L U L F' L2"),
        pll("Gb", "Adjacent swap", "R' U' R U D' R2 U R' U R U' R U' R2 D", "F' U' F R2 u R' U R U' R u' R2", "L' U' L U D' L2 U L' U L U' L U' L2 D", "D R' U' R U D' R2 U R' U R U' R U' R2", "y F' U' F R2 u R' U R U' R u' R2", "R' d' F R2 u R' U R U' R u' R2"),
        pll("Gc", "Adjacent swap", "R2 U' R U' R U R' U R2 U D' R U' R' D", "R2 u' R U' R U R' u R2 y R U' R'", "L2 U' L U' L U L' U L2 U D' L U' L' D", "R2 U' R U' R U R' U R2 D' U R U' R' D", "y2 R2 F2 R U2 R U2 R' F R U R' U' R' F R2", "D R2 U' R U' R U R' U R2 D' U R U' R'", "R2 u' R U' R U R' u R2 f R' f'"),
        pll("Gd", "Adjacent swap", "R U R' U' D R2 U' R U' R' U R' U R2 D'", "R U R' y' R2 u' R U' R' U R' u R2", "L U L' U' D L2 U' L U' L' U L' U L2 D'", "D' R U R' U' D R2 U' R U' R' U R' U R2", "y R2 F' R U R U' R' F' R U2 R' U2 R' F2 R2"),
        pll("H", "Edges only", "M2 U M2 U2 M2 U M2", "M2 U' M2 U2 M2 U' M2", "R2 U2 R U2 R2 U2 R2 U2 R U2 R2", "R2 S2 R2 U' R2 S2 R2", "M2 U2 M2 U M2 U2 M2"),
        pll("Ja", "Adjacent swap", "x R2 F R F' R U2 r' U r U2 x'", "R' U L' U2 R U' R' U2 R L", "L' U' L F L' U' L U L F' L2 U L", "y R' U L' U2 R U' R' U2 R L", "y2 x R2 F R F' R U2 r' U r U2 x'", "R U' L' U R' U2 L U' L' U2 L"),
        pll("Jb", "Adjacent swap", "R U R' F' R U R' U' R' F R2 U' R'", "R U2 R' U' R U2 L' U R' U' L", "x L2 F' L' F L' U2 l U' l' U2 x'", "r' F R F' r U2 R' U R U2 R'", "L' U R U' L U2 R' U R U2 R'"),
        pll("Na", "Diagonal swap", "R U R' U R U R' F' R U R' U' R' F R2 U' R' U2 R U' R'", "L U' R U2 L' U R' L U' R U2 L' U R'", "L U' L' U L F U F' L' U' L F' L F L' U L'", "F' R U R' U' R' F R2 F U' R' U' R U F' R'", "R F U' R' U R U F' R2 F' R U R U' R' F", "r' D r U2 r' D r U2 r' D r U2 r' D r U2 r' D r"),
        pll("Nb", "Diagonal swap", "R' U R U' R' F' U' F R U R' F R' F' R U' R", "r' D' F r U' r' F' D r2 U r' U' r' F r F'", "R' U L' U2 R U' L R' U L' U2 R U' L", "R' U R U' R' F' U' F R U R' U' R U' f R f'"),
        pll("Ra", "Adjacent swap", "R U' R' U' R U R D R' U' R D' R' U2 R'", "R U R' F' R U2 R' U2 R' F R U R U2 R'", "L U2 L' U2 L F' L' U' L U L F L2", "y R U' R' U' R U R D R' U' R D' R' U2 R'", "y R U R' F' R U2 R' U2 R' F R U R U2 R'", "y R U' R' U' R U R' U R' D' R U' R' D R2 U R'"),
        pll("Rb", "Adjacent swap", "R2 F R U R U' R' F' R U2 R' U2 R", "R' U2 R U2 R' F R U R' U' R' F' R2", "L' U L U L' U' L' D' L U L' D L U2 L", "y R2 F R U R U' R' F' R U2 R' U2 R", "R' U2 R' D' R U' R' D R U R U' R' U' R", "y R' U R U R' U' R' D' R U R' D R U2 R"),
        pll("T", "Adjacent swap", "R U R' U' R' F R2 U' R' U' R U R' F'", "R U R' U' R' F R2 U' R' U F' L' U L", "L' U' L U L F' L2 U L U L' U' L F", "l b d' L' U' F U2 L' U' L' U L U' f' S M r u E U' R'", "R2 u R2 u' R2 F2 u' F2 u F2"),
        pll("Ua", "Edges only", "M2 U M U2 M' U M2", "R U' R U R U R U' R' U' R2", "R2 U' R' U' R U R U R U' R", "y2 M2 U M U2 M' U M2", "R U R' U R' U' R2 U' R' U R' U R", "y R2 U' S' U2 S U' R2", "y2 R U' R U R U R U' R' U' R2"),
        pll("Ub", "Edges only", "M2 U' M U2 M' U' M2", "R2 U R U R' U' R' U' R' U R'", "R' U R' U' R' U' R' U R U R2", "y2 M2 U' M U2 M' U' M2", "y2 R2 U R U R' U' R' U' R' U R'"),
        pll("V", "Diagonal swap", "R' U R' U' y R' F' R2 U' R' U R' F R F", "R U' R U R' D R D' R U' D R2 U R2 D' R2", "R' U R' d' R' F' R2 U' R' U R' F R F", "R' U R' U' R D' R' D R' U D' R2 U' R2 D R2", "R' U R U' R' f' U' R U2 R' U' R U' R' f R", "y R U' R U R' D R D' R U' D R2 U R2 D' R2"),
        pll("Y", "Diagonal swap", "F R U' R' U' R U R' F' R U R' U' R' F R F'", "F R' F R2 U' R' U' R U R' F' R U R' U' F'", "R2 U' R2 U' R2 U y' R U R' B2 R U' R'", "R2 U' R2 U' R2 U F U F' R2 F U' F'", "F R' F' R U R U' R2 U' R U R f' U' f"),
        pll("Z", "Edges only", "M' U M2 U M2 U M' U2 M2", "M2 U M2 U M' U2 M2 U2 M'", "R' U' R U' R U R U' R' U R U R2 U' R'", "M' U' M2 U' M2 U' M' U2 M2", "y M2 U' M2 U' M' U2 M2 U2 M'", "y M' U M2 U M2 U M' U2 M2"),
    )

    val F2L: List<AlgCase> = listOf(
        f2l(1, "Basic inserts", "U R U' R'", "R U' R'", "R U2 R'", "U R U2 R'", "U2 R U' R'", "R' F R F'", "y' r' U' R U M'", "y U F' L F L2 U L"),
        f2l(2, "Basic inserts", "U' F' U F", "U' y' R' U R", "F' U F", "y' R' U R", "F' U2 F", "F R' F' R", "y' U' R' U R", "y U' L' U L"),
        f2l(3, "Basic inserts", "F' U' F", "y' R' U' R", "U F' U' F", "U y' R' U' R", "U2 F' U' F", "y L' U' L", "S U R U' R' S'"),
        f2l(4, "Basic inserts", "R U R'", "U R U R'", "U2 R U R'", "U' R U R'", "R U' R' U' R U' R'", "y' f R f'", "y F U F'", "y2 L U L'"),
        f2l(5, "Corner on top, facing side", "U' R U R' U2 R U' R'", "R U R' U2 R U' R'", "R U R' U' R U2 R'", "U R U R' U2 R U' R'", "U R U R' U' R U2 R'", "F2 L' U' L U F2", "U' R U R' U' R U2 R'", "U' R U R' U R' F R F'"),
        f2l(6, "Corner on top, facing side", "U F' U' F U2 F' U F", "U y' R' U' R U2 R' U R", "F' U' F U F' U2 F", "y' R' U' R U R' U2 R", "F' U' F U2 F' U F", "U' r U' R' U R U r'", "y' U R' U' R U2 R' U R", "d R' U' R U2 R' U R", "y U L' U' L U2 L' U L"),
        f2l(7, "Corner on top, facing side", "U' R U2 R' U2 R U' R'", "R U2 R' U2 R U' R'", "R U2 R' U' R U2 R'", "U R U2 R' U2 R U' R'", "U R U2 R' U' R U2 R'", "U' R U2 R' U' R U2 R'", "M' U' M U2 r U' r'", "U' R U2 R' U R' F R F'"),
        f2l(8, "Corner on top, facing side", "U F' U2 F U2 F' U F", "U y' R' U2 R U2 R' U R", "F' U2 F U F' U2 F", "y' R' U2 R U R' U2 R", "F' U2 F U2 F' U F", "r' U2 R2 U R2 U r", "d R' U2 R U R' U2 R", "y' U R' U2 R U2 R' U R", "y U L' U2 L U2 L' U L"),
        f2l(9, "Corner on top, facing side", "U' R U' R' U F' U' F", "U' R U' R' U y' R' U' R", "R U R' U2 F' U' F", "R U R' U2 y' R' U' R", "R U' R' U F' U' F", "F R U R' U' F' R U' R'", "U' R U' R' d R' U' R", "d R' U' R U' R' U' R"),
        f2l(10, "Corner on top, facing side", "U' R U R' U R U R'", "R U R' U R U R'", "R U' R' U' R U R'", "F' U F U' R U R'", "F' U' F U2 R U R'", "U2 R U' R' U' R U R'", "d R' U R d' R U R'", "y' U R' U R U' f R f'"),
        f2l(11, "Corner on top, facing side", "U' R U2 R' U F' U' F", "U' R U2 R' U y' R' U' R", "R U2 R' U F' U' F", "R U2 R' U y' R' U' R", "U R U2 R' U F' U' F", "y' R U2 R2 U' R2 U' R'", "U' R U2 R' d R' U' R", "F' U L' U2 L U2 F"),
        f2l(12, "Corner on top, facing side", "F' U2 F U' R U R'", "U F' U2 F U' R U R'", "U2 F' U2 F U' R U R'", "U' F' U2 F U' R U R'", "R U' R' F' U2 F U' R U R'", "R U' R' U R U' R' U2 R U' R'", "R' U2 R2 U R2 U R", "U R U' R' U' R U R' U' R U R'"),
        f2l(13, "Corner on top, facing side", "U F' U F U' F' U' F", "U y' R' U R U' R' U' R", "F' U F U' F' U' F", "y' R' U R U' R' U' R", "U2 F' U F U' F' U' F", "y' U R' U R U' R' U' R", "M' U' R U R' U2 R U' r'", "d R' U R U' R' U' R", "R U' R' U R' F R F' R U' R'"),
        f2l(14, "Corner on top, facing side", "U' R U' R' U R U R'", "R U' R' U R U R'", "U R U' R' U R U R'", "U2 R U' R' U R U R'", "R U' R' F' U2 F U R U' R'", "R U2 R' U2 R U R' U2 R U' R'", "U' R2 D R' U R D' R2", "U2 R2 U R' U R U2 R2"),
        f2l(15, "Corner on top, facing side", "F' U F U2 R U R'", "U F' U F U2 R U R'", "U2 F' U F U2 R U R'", "U' F' U F U2 R U R'", "R U R' U2 F' U2 F R U2 R'", "M U r U' r' U' M'", "R U R' U2 R U' R' U R U' R'", "R' D' R U' R' D R U R U' R'"),
        f2l(16, "Corner on top, facing side", "R U' R' U2 F' U' F", "R U' R' U2 y' R' U' R", "U R U' R' U2 F' U' F", "U R U' R' U2 y' R' U' R", "U2 R U' R' U2 F' U' F", "U M' U R U' r' U' R U R'", "R U' R' U d R' U' R"),
        f2l(17, "Corner on top, facing up", "R U2 R' U' R U R'", "U R U2 R' U' R U R'", "U2 R U2 R' U' R U R'", "U' R U2 R' U' R U R'", "R U R' U2 F' U F R U R'", "y2 L U2 L' U' L U L'", "R U R' U' R U2 R' U2 R U R'", "y L F' L' F L' U L U' L' U L"),
        f2l(18, "Corner on top, facing up", "F' U2 F U F' U' F", "y' R' U2 R U R' U' R", "U F' U2 F U F' U' F", "U y' R' U2 R U R' U' R", "U2 F' U2 F U F' U' F", "y L' U2 L U L' U' L", "R' F R F' R U' R' U R U' R'"),
        f2l(19, "Corner on top, facing up", "U R U2 R' U R U' R'", "R U2 R' U R U' R'", "R U2 R' U2 R U2 R'", "U R U2 R' U2 R U2 R'", "U2 R U2 R' U R U' R'", "U R U2 R2 F R F'", "d f R2 f' U f R' f'", "R U' R' U R U' R' U R U R'"),
        f2l(20, "Corner on top, facing up", "U' F' U2 F U' F' U F", "U' y' R' U2 R U' R' U R", "F' U2 F U2 F' U2 F", "y' R' U2 R U2 R' U2 R", "F' U2 F U' F' U F", "y' U' R' U2 R U' R' U R", "U' R U' R2 F R F' R U' R'", "y U' L' U2 L U' L' U L"),
        f2l(21, "Corner on top, facing up", "U2 R U R' U R U' R'", "F' U' F R U R'", "R U R' U R U' R'", "R U R' U2 R U2 R'", "R U' R' U2 R U R'", "R B U2 B' R'", "y' f R' f' U2 f R f'"),
        f2l(22, "Corner on top, facing up", "U2 F' U' F U' F' U F", "U2 y' R' U' R U' R' U R", "R U R' F' U' F", "R U R' y' R' U' R", "F' U F U2 F' U' F", "r U' r' U2 r U r'", "F' L' U2 L F", "y' U2 R' U' R U' R' U R", "y U2 L' U' L U' L' U L"),
        f2l(23, "Corner on top, facing up", "R U R' U2 R U R' U' R U R'", "U2 R2 U2 R' U' R U' R2", "U R U' R' U' R U' R' U R U' R'", "R U R' F' U F R U R'", "F' U' F R U2 R' F' U' F", "R U' R2 D' R U2 R' D R"),
        f2l(24, "Corner on top, facing up", "F' U' F U2 F' U' F U F' U' F", "y' R' U' R U2 R' U' R U R' U' R", "U' F' U F U F' U F U' F' U F", "U' y' R' U R U R' U R U' R' U R", "R U R' F' U2 F R U R'", "F U R U' R' F' R U' R'", "U' R U R2 F R F' R U' R'", "U F' L' U L F R U R'"),
        f2l(25, "Corner in slot", "U' F' U F U R U' R'", "F' U F U R U' R'", "F' U F U2 R U2 R'", "F' U' F U R U R'", "F' U2 F U2 R U R'", "U' R' F R F' R U R'", "R' F' R U R U' R' F", "l' U' l U l F' l' F"),
        f2l(26, "Corner in slot", "U R U' R' U' F' U F", "U R U' R' U' y' R' U R", "R U R' U' F' U' F", "R U R' U' y' R' U' R", "R U' R' U2 F' U2 F", "U R U' R' F R' F' R", "R S' R' U R S R'", "U R U R' U' y L' U' L"),
        f2l(27, "Corner in slot", "R U' R' U R U' R'", "F' U2 F R U2 R'", "R U' R' U2 R U2 R'", "F' U' F U2 R U' R'", "F' U' F U' R U2 R'", "y' f R' f' U f R' f'", "y' f R' f' r' U' R U M'"),
        f2l(28, "Corner in slot", "F' U F U' F' U F", "y' R' U R U' R' U R", "R U2 R' F' U2 F", "R U2 R' y' R' U2 R", "R U R' U F' U2 F", "R U R' U' F R' F' R", "y L' U L U' L' U L"),
        f2l(29, "Corner in slot", "F' U' F U F' U' F", "y' R' U' R U R' U' R", "R U' R' F' U' F", "R U' R' y' R' U' R", "F' U2 F U2 F' U' F", "R' F R F' U R U' R'", "y L' U' L U L' U' L", "R' F R F' R' F R F'"),
        f2l(30, "Corner in slot", "R U R' U' R U R'", "F' U F R U R'", "R U2 R' U2 R U R'", "U F' U F R U R'", "U2 F' U F R U R'", "U' R U2 R' U2 R U R'", "U' F R' F' R2 U R'"),
        f2l(31, "Edge in slot", "R U' R' F' U2 F", "R U' R' y' R' U2 R", "R U2 R' F' U' F", "R U2 R' y' R' U' R", "F' U F R U2 R'", "U' R' F R F' R U' R'", "R U' R' U y' R' U R", "R U' R' U y L' U L"),
        f2l(32, "Edge in slot", "R U R' U' R U R' U' R U R'", "R U R' F' U F U2 R U R'", "R U R' U F' U F R U R'", "R U R' U' F' U' F R U R'", "R U' R' U F' U' F R U R'", "U R U' R' U R U' R' U R U' R'", "R2 U R2 U R2 U2 R2", "U' F R' F' R U' R U R'"),
        f2l(33, "Edge in slot", "U' R U' R' U2 R U' R'", "U' F' U' F U2 F' U' F", "U' y' R' U' R U2 R' U' R", "R U' R' U2 R U' R'", "R U' R' U' R U2 R'", "y R' D R U' R' D' R", "R U R' U' R U' R' U R U' R'", "U' R U' R' U' R U2 R'"),
        f2l(34, "Edge in slot", "U R U R' U2 R U R'", "U F' U F U2 F' U F", "U y' R' U R U2 R' U R", "R U R' U2 R U R'", "R U2 R' U R U R'", "U' R U2 R' U R U R'", "U R' D' R U' R' D R", "y U L' U L U2 L' U L"),
        f2l(35, "Edge in slot", "U2 R U' R' U' F' U' F", "U2 R U' R' U' y' R' U' R", "R U R' U F' U' F", "R U R' U y' R' U' R", "R U R' U2 F' U2 F", "U' R U R' U F' U' F", "U' R U R' d R' U' R", "U2 R U R' F R' F' R", "U' R U R' U y' R' U' R"),
        f2l(36, "Edge in slot", "U F' U' F U' R U R'", "F' U F U R U R'", "F' U' F U R U' R'", "F' U' F U2 R U2 R'", "F' U' F U' R U R'", "U2 R' F R F' U2 R U R'", "R U R' U R U R' U' F' U' F", "R2 u R U R' U' u' R' U R'"),
        f2l(37, "Both in slot", "R2 U2 F R2 F' U2 R' U R'", "R U R' U2 R U2 R' U F' U' F", "R U R' U2 R U2 R' U y' R' U' R", "R U' R' U F' U2 F U F' U2 F", "R U' R' U y' R' U2 R U R' U2 R", "R' F R F' R U' R' U R U' R' U2 R U' R'", "R U2 R' U R U2 R' U F' U' F"),
        f2l(38, "Both in slot", "R U' R' U' R U R' U2 R U' R'", "R U R' U' R U2 R' U' R U R'", "R U' R' U' R U R' U' R U2 R'", "R U2 R' U2 R U2 R' U' R U R'", "F' U F U' F' U2 F U2 F' U2 F", "R2 U2 R' U' R U' R' U2 R'"),
        f2l(39, "Both in slot", "R U' R' U R U2 R' U R U' R'", "R U R' U2 R U' R' U R U R'", "R U' R' U R U2 R' U2 R U2 R'", "R U2 R' U R U' R' U R U R'", "F' U F U F' U' F U F' U2 F", "R U2 R U R' U R U2 R2"),
        f2l(40, "Both in slot", "R U' R' U' R U' R' U F' U' F", "R U' R' U' R U' R' U y' R' U' R", "F' U F R U' R' U2 R U R'", "F' U F U2 F' U' F R U R'", "R U' R' U R U R' U2 F' U' F", "r U' r' U2 r U r' R U R'", "F' L' U2 L F R U R'", "R U' R' F R U R' U' F' R U' R'"),
        f2l(41, "Both in slot", "R U' R' F' U F U2 F' U' F", "R U' R' y' R' U R U2 R' U' R", "R U' R' U2 R U R' F' U' F", "R U' R' U2 R U R' y' R' U' R", "R U R' U' R U' R' U2 F' U' F", "R U' R' r U' r' U2 r U r'", "R U' R' F' L' U2 L F", "R U R' U' y M U' R' F R U M'", "R U R' U' R U' R' U2 y' R' U' R"),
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
