package io.github.pdesous4.cubetrace.core.cube

import cs.min2phase.Tools
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotationAndCrossTest {
    private fun alg(text: String) = Cube3.SOLVED.applyAlg(text)
    private fun randomMoves(rnd: Random, n: Int = 25) = List(n) { Move(Face.entries.random(rnd), listOf(1, 2, -1).random(rnd)) }

    @Test fun `parses full notation`() {
        assertEquals(listOf(Turn("r", 1), Turn("r", -1), Turn("M", 2), Turn("y", -1), Turn("U", 2), Turn("R", 2)), parseTurns("(r Rw') [M2'] y' U2 R'2"))
        assertFailsWith<IllegalArgumentException> { parseTurns("R Q") }
        assertEquals("r' M2 y", parseTurns("Rw' M2' y").toNotation())
    }

    @Test fun `wide turns, slices and rotations match their outer-turn equivalents`() {
        // r = R M' and x = R M' L', so r = L x; M = R L' x', E = U D' y', S = F' B z.
        assertEquals(alg("L x"), alg("r"))
        assertEquals(alg("R L' x'"), alg("M"))
        assertEquals(alg("U D' y'"), alg("E"))
        assertEquals(alg("F' B z"), alg("S"))
        assertTrue(alg("x y z z' y' x'").isSolved)
        assertEquals(alg("F"), alg("y' R y")) // y' brings F to R
        assertEquals(alg("B"), alg("y R y'"))
        // H perm: not solved once, solved twice.
        assertFalse(alg("M2 U M2 U2 M2 U M2").isSolved)
        assertTrue(alg("M2 U M2 U2 M2 U M2 M2 U M2 U2 M2 U M2").isSolved)
    }

    @Test fun `normalized keeps the physical state`() {
        val rnd = Random(3)
        repeat(10) {
            val moves = randomMoves(rnd)
            val rot = Cube3.ROTATIONS.random(rnd)
            assertEquals(Cube3.SOLVED.apply(moves), Cube3.SOLVED.apply(moves).applyTurns(rot).normalized())
        }
    }

    @Test fun `facelets match min2phase`() {
        val rnd = Random(5)
        repeat(20) {
            val moves = randomMoves(rnd)
            val cube = Cube3.SOLVED.apply(moves)
            assertEquals(Tools.fromScramble(moves.toAlgString()), cube.toFacelets())
            assertEquals(cube, Cube3.fromFacelets(cube.toFacelets()))
        }
        assertEquals("UUUUUUUUURRRRRRRRRFFFFFFFFFDDDDDDDDDLLLLLLLLLBBBBBBBBB", Cube3.SOLVED.toFacelets())
    }

    @Test fun `reoriented round trips and moves the cross`() {
        val rnd = Random(11)
        val cube = Cube3.SOLVED.apply(randomMoves(rnd))
        for (c in Face.entries) {
            val grip = CrossSolver.gripFor(c)
            assertEquals(cube, cube.reoriented(grip).reoriented(grip.inverseTurns()))
        }
        // "R" breaks the D, U, F and B crosses but not the L one; with L on D the cross is solved.
        val r = Cube3.SOLVED.apply(parseAlg("R"))
        assertTrue(r.reoriented(CrossSolver.gripFor(Face.L)).crossSolved(Face.D))
        assertFalse(r.reoriented(CrossSolver.gripFor(Face.R)).crossSolved(Face.D))
    }

    @Test fun `optimal cross length distribution`() {
        assertEquals(listOf(1, 15, 158, 1394, 9809, 46381, 97254, 34966, 102), CrossSolver.lengthCounts)
    }

    @Test fun `cross solutions are optimal and solve the cross`() {
        val rnd = Random(1)
        repeat(30) {
            val cube = Cube3.SOLVED.apply(randomMoves(rnd))
            for (c in Face.entries) {
                val n = CrossSolver.length(cube, c)
                val sol = CrossSolver.solve(cube, c)
                assertEquals(n, sol.size)
                assertTrue(n in 0..CrossSolver.MAX_LENGTH)
                assertTrue(cube.reoriented(CrossSolver.gripFor(c)).apply(sol).crossSolved(Face.D), "colour $c")
            }
        }
        assertEquals(1, CrossSolver.length(Cube3.SOLVED.apply(parseAlg("F")), Face.D))
        assertEquals(0, CrossSolver.length(Cube3.SOLVED.apply(parseAlg("F")), Face.B))
        assertEquals(2, CrossSolver.length(Cube3.SOLVED.apply(parseAlg("F R")), Face.D))
    }

    @Test fun `alternative cross solutions`() {
        val rnd = Random(9)
        repeat(15) {
            val cube = Cube3.SOLVED.apply(randomMoves(rnd))
            for (c in listOf(Face.D, Face.U)) {
                val optimal = CrossSolver.length(cube, c)
                val all = CrossSolver.solutions(cube, c)
                assertTrue(all.isNotEmpty())
                assertEquals(optimal, all.first().size, "best first")
                assertEquals(all.size, all.toSet().size, "no repeats")
                assertEquals(all.map { it.size }, all.map { it.size }.sorted(), "shortest first")
                for (s in all) {
                    assertTrue(s.size in optimal..optimal + 2)
                    val grip = cube.reoriented(CrossSolver.gripFor(c))
                    assertTrue(grip.apply(s).crossSolved(Face.D), "$s solves the cross")
                    // Not solved before the last turn, and no same-face turns in a row.
                    assertFalse((1 until s.size).any { grip.apply(s.take(it)).crossSolved(Face.D) }, "$s wastes turns")
                    assertFalse(s.zipWithNext().any { (a, b) -> a.face == b.face })
                }
            }
        }
        // One move off: F' is the only 1-move solution; longer ones exist too.
        val f = CrossSolver.solutions(Cube3.SOLVED.apply(parseAlg("F")), Face.D)
        assertEquals(listOf(Move(Face.F, -1)), f.first())
        assertEquals(1, f.count { it.size == 1 })
        assertTrue(f.any { it.size == 3 })
    }

    @Test fun `random cross setups have the asked length`() {
        val rnd = Random(2)
        for (n in 0..CrossSolver.MAX_LENGTH) repeat(5) {
            val setup = CrossSolver.randomCrossSetup(n, rnd)
            assertEquals(n, CrossSolver.length(Cube3.SOLVED.apply(setup)))
        }
    }
}
