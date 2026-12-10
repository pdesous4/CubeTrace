package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Move
import io.github.pdesous4.cubetrace.core.cube.Vec3
import io.github.pdesous4.cubetrace.core.cube.parseTurns

/**
 * Structural facts about training cases, in the solve grip (cross on D, last layer on U,
 * F2L pair in the front-right slot). Used to check the case data and to group cases.
 */
object CaseShape {
    private val U = listOf(Move(Face.U, 1))

    /** The four U-layer edge positions and the four U-layer corner positions. */
    private val LL_EDGES = listOf(Vec3(0, 1, 1), Vec3(1, 1, 0), Vec3(0, 1, -1), Vec3(-1, 1, 0))
    private val LL_CORNERS = listOf(Vec3(1, 1, 1), Vec3(1, 1, -1), Vec3(-1, 1, -1), Vec3(-1, 1, 1))
    private val UP = Vec3.AXIS.getValue(Face.U)

    /** Which of the 21 last layer stickers (9 on U, 12 around it) show the U colour. */
    fun orientationPattern(cube: Cube3): String = buildString {
        for (i in 0 until 9) append(if (cube.sticker(Face.U, i) == Face.U) 'X' else '.')
        for (side in listOf(Face.F, Face.R, Face.B, Face.L)) for (i in 0 until 3) append(if (cube.sticker(side, i) == Face.U) 'X' else '.')
    }

    /** [orientationPattern] up to AUF: the same for every U turn of the cube. */
    fun ollKey(cube: Cube3): String = (0 until 4).minOf { k -> orientationPattern(cube.aufed(k)) }

    /** Last layer edges whose U-colour sticker faces up. */
    fun orientedEdges(cube: Cube3): Int = LL_EDGES.count { cube.colorAt(it, UP) == Face.U }

    /** Last layer corners whose U-colour sticker faces up. */
    fun orientedCorners(cube: Cube3): Int = LL_CORNERS.count { cube.colorAt(it, UP) == Face.U }

    /**
     * PLL arrows for a diagram: each last layer piece out of place, from where it is to where it
     * belongs, as U-face sticker indices (0–8, reading order with B at the top).
     */
    fun pllArrows(cube: Cube3): List<Pair<Int, Int>> {
        fun index(p: Vec3) = (p.z + 1) * 3 + (p.x + 1)
        return (LL_EDGES + LL_CORNERS).mapNotNull { home ->
            val colors = Vec3.AXIS.entries.filter { home * it.value == 1 }.map { it.key }.toSet()
            val (now, _) = cube.locate(colors, Face.U)
            if (now == home) null else index(now) to index(home)
        }
    }

    /** Where the FR pair is (corner by its D sticker, edge by its F sticker), up to AUF. */
    fun f2lKey(cube: Cube3): String = (0 until 4).minOf { k ->
        val c = cube.aufed(k)
        val (cp, cn) = c.locate(setOf(Face.D, Face.F, Face.R), Face.D)
        val (ep, en) = c.locate(setOf(Face.F, Face.R), Face.F)
        "$cp$cn|$ep$en"
    }

    /** The stickers (face, facelet index) of the FR pair's corner and edge, wherever they are. */
    fun pairStickers(cube: Cube3): Set<Pair<Face, Int>> =
        listOf(setOf(Face.D, Face.F, Face.R), setOf(Face.F, Face.R)).flatMap { colors ->
            val (pos, _) = cube.locate(colors, Face.F)
            Vec3.AXIS.values.filter { pos * it == 1 }.map { Cube3.faceletIndex(pos, it) }
        }.toSet()

    /**
     * True if [alg] solves [case]: with some AUF before it, it leaves the case's goal done
     * (OLL: last layer oriented; PLL: solved up to a final AUF; F2L: the pair solved) and keeps
     * the rest of F2L. False for text that doesn't parse.
     */
    fun solves(case: AlgCase, alg: String): Boolean = solves(case.set, case.state(), alg)

    /** [solves] for a case given as a cube state (solve grip) of [set]. */
    fun solves(set: CaseSet, start: Cube3, alg: String): Boolean {
        val turns = runCatching { parseTurns(alg) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return false
        val case = object { val set = set }
        return (0 until 4).any { a ->
            val end = start.aufed(a).applyTurns(turns).normalized()
            when (case.set) {
                CaseSet.OLL -> end.f2lSolved(Face.D) && end.faceOriented(Face.U)
                CaseSet.PLL -> (0 until 4).any { end.aufed(it).isSolved }
                CaseSet.F2L -> end.f2lSolved(Face.D)
            }
        }
    }

    /** Where the two pieces of the FR pair are. */
    enum class PairSpot { BOTH_TOP, CORNER_TOP_EDGE_SLOT, CORNER_SLOT_EDGE_TOP, BOTH_SLOT }

    fun pairSpot(cube: Cube3): PairSpot {
        val cornerTop = cube.locate(setOf(Face.D, Face.F, Face.R), Face.D).first.y == 1
        val edgeTop = cube.locate(setOf(Face.F, Face.R), Face.F).first.y == 1
        return when {
            cornerTop && edgeTop -> PairSpot.BOTH_TOP
            cornerTop -> PairSpot.CORNER_TOP_EDGE_SLOT
            edgeTop -> PairSpot.CORNER_SLOT_EDGE_TOP
            else -> PairSpot.BOTH_SLOT
        }
    }

    /** The corner's cross-colour sticker faces up (only meaningful with the corner on top). */
    fun cornerFacesUp(cube: Cube3): Boolean = cube.locate(setOf(Face.D, Face.F, Face.R), Face.D).second == UP

    /** The cross and the FL, BL and BR slots are solved: only the FR pair is out. */
    fun otherSlotsSolved(cube: Cube3): Boolean {
        val keep = listOf(
            setOf(Face.D, Face.F), setOf(Face.D, Face.R), setOf(Face.D, Face.B), setOf(Face.D, Face.L),
            setOf(Face.F, Face.L), setOf(Face.B, Face.L), setOf(Face.B, Face.R),
            setOf(Face.D, Face.F, Face.L), setOf(Face.D, Face.B, Face.L), setOf(Face.D, Face.B, Face.R),
        )
        return keep.all { colors ->
            val ref = colors.first()
            val (pos, normal) = cube.locate(colors, ref)
            val home = colors.map(Vec3.AXIS::getValue).reduce(Vec3::plus)
            pos == home && normal == Vec3.AXIS.getValue(ref)
        }
    }

    private fun Cube3.aufed(k: Int): Cube3 { var c = this; repeat(k) { c = c.apply(U) }; return c }
}
