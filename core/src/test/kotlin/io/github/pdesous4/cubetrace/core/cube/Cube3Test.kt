package io.github.pdesous4.cubetrace.core.cube

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Cube3Test {
    private fun cube(alg: String) = Cube3.SOLVED.apply(parseAlg(alg))
    private fun repeat(alg: String, n: Int) = List(n) { alg }.joinToString(" ")

    private val tPerm = "R U R' U' R' F R2 U' R' U' R U R' F'"
    private val sune = "R U R' U R U2 R'"

    @Test fun `move orders match a real cube`() {
        assertTrue(cube(repeat("R", 4)).isSolved)
        assertFalse(cube("R").isSolved)
        assertTrue(cube(repeat("R U R' U'", 6)).isSolved) // sexy move has order 6
        assertTrue(cube(repeat(sune, 6)).isSolved) // Sune has order 6
        assertFalse(cube(repeat(sune, 3)).isSolved)
        assertTrue(cube(repeat(tPerm, 2)).isSolved) // T perm swaps two pairs: order 2
        assertTrue(cube(repeat("R U", 105)).isSolved) // (R U) has order 105
        assertFalse(cube(repeat("R U", 35)).isSolved)
    }

    @Test fun `a scramble followed by its inverse is solved`() {
        val rnd = Random(7)
        repeat(20) {
            val moves = List(25) { Move(Face.entries.random(rnd), listOf(1, 2, -1).random(rnd)) }
            assertTrue(Cube3.SOLVED.apply(moves).apply(moves.inverse()).isSolved)
        }
    }

    @Test fun `opposite turns commute`() {
        assertEquals(cube("R L' U2 D"), cube("L' R D U2"))
    }

    @Test fun `solved parts`() {
        val r = cube("R")
        assertFalse(r.crossSolved(Face.D))
        assertTrue(r.crossSolved(Face.L))

        val pair = cube("R U R'") // breaks a pair, keeps the D cross
        assertTrue(pair.crossSolved(Face.D))
        assertFalse(pair.f2lSolved(Face.D))

        val t = cube(tPerm)
        assertTrue(t.f2lSolved(Face.D))
        assertTrue(t.faceOriented(Face.U))
        assertFalse(t.isSolved)

        val s = cube(sune)
        assertTrue(s.f2lSolved(Face.D))
        assertFalse(s.faceOriented(Face.U))
    }

    @Test fun `classify scrambles`() {
        assertEquals(ScrambleKind.REGULAR, classifyScramble("D2 F2 U' L2 B2 R2 U F2 D2 R' F' U2 B L' D' F2 R' B' U2"))
        assertEquals(ScrambleKind.F2L, classifyScramble("R U R' U2 F' U' F"))
        assertEquals(ScrambleKind.F2L, classifyScramble("R D R'")) // cross on U
        assertEquals(ScrambleKind.LAST_LAYER, classifyScramble("U $sune U2"))
        assertEquals(ScrambleKind.PLL, classifyScramble("U' $tPerm U"))
        assertEquals(ScrambleKind.PLL, classifyScramble("U")) // a PLL skip with AUF
    }

    @Test fun `unreadable or solved scrambles are null`() {
        assertNull(classifyScramble(""))
        assertNull(classifyScramble("x y R U")) // rotations
        assertNull(classifyScramble("Rw U")) // wide moves
        assertNull(classifyScramble("R R'"))
    }
}
