package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Move
import io.github.pdesous4.cubetrace.core.cube.Vec3
import io.github.pdesous4.cubetrace.core.cube.inverseTurns
import io.github.pdesous4.cubetrace.core.cube.parseTurns
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CasesTest {
    private fun u(k: Int) = List(k) { Move(Face.U, 1) }

    private fun allAlgs(set: CaseSet) = Cases.of(set).flatMap { c -> c.algs.map { c to it } }

    @Test fun `case counts and ids`() {
        assertEquals((1..57).map { it.toString() }, Cases.OLL.map { it.id })
        assertEquals(21, Cases.PLL.size)
        assertEquals((1..41).map { it.toString() }, Cases.F2L.map { it.id })
        assertEquals(57 + 21 + 41, (Cases.OLL + Cases.PLL + Cases.F2L).map { it.key }.toSet().size)
        assertEquals("OLL 27", Cases.byKey("oll:27")?.name)
        assertEquals("Ua perm", Cases.byKey("pll:Ua")?.name)
        assertNotNull(Cases.byKey("f2l:41"))
    }

    @Test fun `every case has several distinct algs`() {
        for (c in Cases.OLL + Cases.PLL + Cases.F2L) {
            assertTrue(c.algs.size >= 2, "${c.name} has ${c.algs.size} alg")
            assertEquals(c.algs.size, c.algs.toSet().size, "${c.name} repeats an alg")
        }
    }

    @Test fun `every F2L case has at least two algs without a rotation in every slot`() {
        for (c in Cases.F2L) for (slot in F2lSlot.entries) {
            val plain = c.algs(slot).filter { alg -> parseTurns(alg).none { it.isRotation } }
            assertTrue(plain.size >= 2, "${c.name} ${slot.name}: $plain")
            for (alg in plain) assertTrue(CaseShape.solves(c, alg, slot), "${c.name} ${slot.name}: $alg")
        }
    }

    @Test fun `every F2L case has at least two algs without a rotation or an F or B turn in every slot`() {
        val fb = setOf("F", "B", "f", "b", "S")
        for (c in Cases.F2L) for (slot in F2lSlot.entries) {
            val plain = c.algs(slot).filter { alg -> parseTurns(alg).none { it.isRotation || it.name in fb } }
            assertTrue(plain.size >= 2, "${c.name} ${slot.name}: $plain")
        }
    }

    @Test fun `algs are listed easiest first, then by fewest gens`() {
        for (c in Cases.OLL + Cases.PLL + Cases.F2L) assertEquals(c.algs.sortedWith(AlgStyle.ORDER), c.algs, c.name)
        assertEquals(2, AlgStyle.gens(parseTurns("R U R' U' R U2 R'")))
        assertEquals(3, AlgStyle.gens(parseTurns("x R' U R' D2 R U' R' D2 R2 x'"))) // rotations aren't gens
        // Easier first; at the same ease, fewer gens first.
        assertTrue(AlgStyle.ORDER.compare("R U R2", "R U F") < 0)
        assertEquals(AlgStyle.cost(parseTurns("R U R' U'")), AlgStyle.cost(parseTurns("D2 R L2")))
        assertTrue(AlgStyle.ORDER.compare("R U R' U'", "D2 R L2") < 0)
    }

    // ---- OLL -------------------------------------------------------------------------------

    @Test fun `OLL algs keep F2L and orient the last layer`() {
        for ((case, alg) in allAlgs(CaseSet.OLL)) {
            assertTrue(Cube3.SOLVED.applyAlg(alg).f2lSolved(Face.D), "${case.name}: $alg breaks F2L")
            val s = case.state(alg)
            assertTrue(s.f2lSolved(Face.D))
            assertFalse(s.faceOriented(Face.U), "${case.name}: $alg is not an OLL")
            assertEquals(CaseShape.ollKey(case.state()), CaseShape.ollKey(s), "${case.name}: $alg is a different case")
        }
    }

    @Test fun `the 57 OLL cases are distinct, so every case is there`() {
        // There are exactly 57 unsolved orientation patterns up to AUF.
        assertEquals(57, Cases.OLL.map { CaseShape.ollKey(it.state()) }.toSet().size)
    }

    @Test fun `OLL groups match the edges and corners`() {
        for (c in Cases.OLL) {
            val s = c.state()
            val edges = CaseShape.orientedEdges(s)
            val corners = CaseShape.orientedCorners(s)
            when (c.group) {
                "Dot" -> assertEquals(0, edges, c.name)
                "Cross (OCLL)" -> { assertEquals(4, edges, c.name); assertTrue(corners < 4, c.name) }
                "Corners oriented" -> { assertEquals(2, edges, c.name); assertEquals(4, corners, c.name) }
                else -> { assertEquals(2, edges, c.name); assertTrue(corners < 4, c.name) }
            }
        }
        // Line cases have the two oriented edges opposite each other.
        for (c in Cases.OLL.filter { it.group == "Line" }) {
            val p = CaseShape.orientationPattern(c.state())
            assertTrue((p[1] == 'X' && p[7] == 'X') || (p[3] == 'X' && p[5] == 'X'), c.name)
        }
        // Spot checks by pattern: Sune has one corner up and the others twisted the same way.
        assertEquals(1, CaseShape.orientedCorners(Cases.byKey("oll:27")!!.state()))
        assertEquals(0, CaseShape.orientedCorners(Cases.byKey("oll:21")!!.state()))
    }

    // ---- PLL -------------------------------------------------------------------------------

    /** Every state of [case] with a U turn before and after it. */
    private fun pllStates(case: AlgCase, alg: String = case.alg): Set<Cube3> {
        val undo = parseTurns(alg).inverseTurns()
        return (0 until 4).flatMap { a ->
            (0 until 4).map { b -> Cube3.SOLVED.apply(u(b)).applyTurns(undo).normalized().apply(u(a)) }
        }.toSet()
    }

    @Test fun `PLL algs keep F2L and orientation`() {
        for ((case, alg) in allAlgs(CaseSet.PLL)) {
            assertTrue(Cube3.SOLVED.applyAlg(alg).let { it.f2lSolved(Face.D) && it.faceOriented(Face.U) }, "${case.name}: $alg")
            val s = case.state(alg)
            assertFalse((0 until 4).any { s.apply(u(it)).isSolved }, "${case.name}: $alg does nothing")
            assertTrue(s in pllStates(case), "${case.name}: $alg is a different case")
        }
    }

    @Test fun `the 21 PLL cases are distinct`() {
        val sets = Cases.PLL.map { pllStates(it) }
        for (i in sets.indices) for (j in i + 1 until sets.size) {
            assertTrue(sets[i].intersect(sets[j]).isEmpty(), "${Cases.PLL[i].name} = ${Cases.PLL[j].name}")
        }
    }

    private val corners = listOf(Vec3(1, 1, 1), Vec3(1, 1, -1), Vec3(-1, 1, -1), Vec3(-1, 1, 1))
    private val edges = listOf(Vec3(0, 1, 1), Vec3(1, 1, 0), Vec3(0, 1, -1), Vec3(-1, 1, 0))

    private fun inPlace(c: Cube3, pos: Vec3): Boolean =
        Vec3.AXIS.entries.filter { pos * it.value == 1 }.all { (face, n) -> c.colorAt(pos, n) == face }

    /** Corners in place for the best U turn: (count, the two in place are adjacent). */
    private fun cornersInPlace(c: Cube3): List<List<Int>> =
        (0 until 4).map { k -> val s = c.apply(u(k)); corners.indices.filter { inPlace(s, corners[it]) } }

    @Test fun `PLL groups match the permutation`() {
        for (c in Cases.PLL) {
            val s = c.state()
            val aufs = (0 until 4).map { s.apply(u(it)) }
            // With one AUF, only one kind of piece is out of place.
            fun onlyOut(out: List<Vec3>, home: List<Vec3>) = aufs.any { a -> home.all { inPlace(a, it) } && !out.all { inPlace(a, it) } }
            when (c.group) {
                "Edges only" -> assertTrue(onlyOut(edges, corners), c.name)
                "Corners only" -> assertTrue(onlyOut(corners, edges), c.name)
                "Adjacent swap" -> assertTrue(cornersInPlace(s).any { it.size == 2 && (it[1] - it[0]) % 2 == 1 }, c.name)
                "Diagonal swap" -> assertTrue(cornersInPlace(s).any { it.size == 2 && (it[1] - it[0]) == 2 }, c.name)
                else -> error("Unknown group ${c.group}")
            }
        }
    }

    // ---- F2L -------------------------------------------------------------------------------

    @Test fun `F2L algs solve only the front-right pair`() {
        for ((case, alg) in allAlgs(CaseSet.F2L)) {
            val s = case.state(alg)
            assertTrue(CaseShape.otherSlotsSolved(s), "${case.name}: $alg disturbs another slot")
            assertFalse(s.f2lSolved(Face.D), "${case.name}: $alg does nothing")
            assertEquals(CaseShape.f2lKey(case.state()), CaseShape.f2lKey(s), "${case.name}: $alg is a different case")
        }
    }

    @Test fun `the 41 F2L cases are distinct and grouped by where the pieces are`() {
        assertEquals(41, Cases.F2L.map { CaseShape.f2lKey(it.state()) }.toSet().size)
        for (c in Cases.F2L) {
            val s = c.state()
            val spot = CaseShape.pairSpot(s)
            val expected = when (c.group) {
                "Basic inserts", "Corner on top, facing side" -> spot == CaseShape.PairSpot.BOTH_TOP && !CaseShape.cornerFacesUp(s)
                "Corner on top, facing up" -> spot == CaseShape.PairSpot.BOTH_TOP && CaseShape.cornerFacesUp(s)
                "Edge in slot" -> spot == CaseShape.PairSpot.CORNER_TOP_EDGE_SLOT
                "Corner in slot" -> spot == CaseShape.PairSpot.CORNER_SLOT_EDGE_TOP
                "Both in slot" -> spot == CaseShape.PairSpot.BOTH_SLOT
                else -> false
            }
            assertTrue(expected, "${c.name} is not '${c.group}' ($spot)")
        }
    }

    // ---- F2L in the other slots -------------------------------------------------------------

    @Test fun `a case in another slot has only that slot's pair out, and is the FR case seen from there`() {
        for (c in Cases.F2L) for (slot in F2lSlot.entries) {
            val s = c.state(slot)
            assertTrue(s.crossSolved(Face.D), "${c.name} ${slot.name}")
            assertTrue(CaseShape.otherSlotsSolved(s, slot), "${c.name} ${slot.name}: another slot is out")
            assertFalse(s.f2lSolved(Face.D), "${c.name} ${slot.name}")
            // Turning the cube back (and renaming the colours) gives the FR case.
            assertEquals(c.state(), s.reoriented(slot.viewTurns.inverseTurns()), "${c.name} ${slot.name}")
        }
    }

    @Test fun `every slot alg solves its case in its slot, and every case has one`() {
        for (c in Cases.F2L) {
            assertEquals(c.algs, c.algs(F2lSlot.FR))
            for (slot in F2lSlot.entries - F2lSlot.FR) {
                val algs = c.algs(slot)
                assertTrue(algs.isNotEmpty(), "${c.name} has no ${slot.name} alg")
                assertEquals(algs.size, algs.toSet().size, "${c.name} ${slot.name} repeats an alg")
                for (alg in algs) assertTrue(CaseShape.solves(c, alg, slot), "${c.name} ${slot.name}: $alg")
            }
        }
        // Spot checks: the plain inserts, rotation-free first; the FR alg after a y is still there.
        val insert = Cases.byKey("f2l:4")!!
        assertEquals("F U F'", insert.algs(F2lSlot.FL).first())
        assertEquals("L U L'", insert.algs(F2lSlot.BL).first())
        assertTrue("y' R U R'" in insert.algs(F2lSlot.FL))
        assertTrue("y2 R U R'" in insert.algs(F2lSlot.BL))
        // A y the FR alg starts with merges with the slot's: FR "y' U R' U R U' R' U' R" in BR needs no turn.
        assertTrue("y' U R' U R U' R' U' R" in Cases.byKey("f2l:13")!!.algs)
        assertTrue("U R' U R U' R' U' R" in Cases.byKey("f2l:13")!!.algs(F2lSlot.BR))
        // An FR alg doesn't solve the case in a back slot; OLL and PLL ignore slots.
        assertFalse(CaseShape.solves(Cases.byKey("f2l:4")!!, "R U R'", F2lSlot.BL))
        assertEquals(Cases.OLL.first().algs, Cases.OLL.first().algs(F2lSlot.BL))
    }

    @Test fun `turned back to the front, a slot's pair sits where the FR pair does, in that slot's colours`() {
        // What the case diagram draws for another slot.
        for (c in Cases.F2L) for (slot in F2lSlot.entries) {
            val view = c.state(slot).applyTurns(slot.viewTurns.inverseTurns())
            val pair = CaseShape.pairStickers(view, slot)
            assertEquals(CaseShape.pairStickers(c.state()), pair, "${c.name} ${slot.name}")
            assertTrue(pair.all { (face, i) -> view.sticker(face, i) in slot.cornerColors }, "${c.name} ${slot.name}")
        }
    }

    // ---- leading y turns ---------------------------------------------------------------------

    @Test fun `a leading y turn is dropped from last layer algs`() {
        assertEquals("R U R'", withoutLeadingY("y' R U R'"))
        assertEquals("R U R'", withoutLeadingY(" y2 y R U R'"))
        assertEquals("R U y R'", withoutLeadingY("R U y R'")) // only at the start
        val sune = Cases.byKey("oll:27")!!
        assertEquals("R U R' U R U2 R'", sune.shown("y R U R' U R U2 R'"))
        val f2l = Cases.byKey("f2l:1")!!
        assertEquals("y' U' R' U R", f2l.shown("y' U' R' U R")) // F2L: y picks the slot
        for (c in Cases.OLL + Cases.PLL) assertTrue(c.algs.none { it.startsWith("y") }, c.name)
    }

    @Test fun `a last layer alg solves the case it shows with no turn in front`() {
        for (c in Cases.OLL + Cases.PLL) for (a in c.algs) {
            val end = c.state(a).applyTurns(parseTurns(a)).normalized()
            val done = if (c.set == CaseSet.OLL) end.faceOriented(Face.U) else listOf("", "U", "U2", "U'").any { end.applyTurns(parseTurns(it)).isSolved }
            assertTrue(end.f2lSolved(Face.D) && done, "${c.name}: $a")
        }
    }
}
