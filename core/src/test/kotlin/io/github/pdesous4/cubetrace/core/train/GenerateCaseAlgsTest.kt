package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.inverseTurns
import io.github.pdesous4.cubetrace.core.cube.parseTurns
import io.github.pdesous4.cubetrace.core.cube.toNotation
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Writes `CaseAlgs.kt`: algs for every case, found by [AlgSearch]. Only runs when asked:
 * `./gradlew :core:test --tests "*GenerateCaseAlgsTest" "-PcaseAlgs=core/src/main/kotlin/io/github/pdesous4/cubetrace/core/train/CaseAlgs.kt"`
 *
 * Each case is searched with several move sets (fewer kinds of turns make algs easier to learn
 * and the search faster); every result is checked on a real cube, the nicest written forms are
 * kept, in [AlgStyle.ORDER] (easiest first, then fewest gens).
 */
class GenerateCaseAlgsTest {
    private val moveSets = mapOf(
        CaseSet.F2L to listOf("R U", "R U F", "R U L", "R U F L", "R U D"),
        CaseSet.OLL to listOf("R U F", "R U F r", "R U F f", "R U r", "R U F L"),
        CaseSet.PLL to listOf("R U", "R U F", "R U D", "R U L", "R F B"),
    )

    /** Rotations an alg may start with: x turns for the last layer, y turns for F2L. */
    private fun rotations(set: CaseSet) = parseTurns(if (set == CaseSet.F2L) "y y' y2" else "x x' x2")

    private val algsPerCase = 4

    private companion object {
        const val SETUPS_PER_CASE = 12
        const val PLAIN_PER_SLOT = 3
    }

    /** How much longer than the shortest an alg may be: F2L cases can be 3 turns, with no other short way. */
    private fun extra(set: CaseSet) = if (set == CaseSet.F2L) 5 else 1

    @Test fun `generate case algs`() {
        val out = System.getProperty("cubetrace.caseAlgs") ?: return
        val picked = LinkedHashMap<String, List<String>>()
        for (set in listOf(CaseSet.OLL, CaseSet.PLL, CaseSet.F2L)) {
            val cases = Cases.of(set)
            val pool = cases.associate { it.key to HashSet<String>() }
            for (moveSet in moveSets.getValue(set)) {
                val t0 = System.nanoTime()
                val search = AlgSearch(set, moveSet)
                val built = (System.nanoTime() - t0) / 1_000_000
                for (case in cases) {
                    val start = case.state()
                    for (turns in search.solve(start, extra = extra(set))) {
                        val nicest = AlgStyle.nicest(turns, rotations(set))
                        val alg = closed(set, nicest)
                        if (CaseShape.solves(set, start, alg)) pool.getValue(case.key) += alg
                    }
                }
                println("${set.key} [$moveSet] table depth ${search.tableDepth} (${built} ms), done in ${(System.nanoTime() - t0) / 1_000_000} ms")
            }
            for (case in cases) {
                val best = pool.getValue(case.key)
                    .sortedWith(AlgStyle.ORDER)
                    .distinctBy(::withoutAuf)
                    .take(algsPerCase)
                assertTrue(best.size >= 2, "${case.name}: only ${best.size} algs")
                picked[case.key] = best
                println("${case.key.padEnd(8)} ${parseTurns(best[0]).size.toString().padStart(2)}  ${best[0]}")
            }
        }
        File(out).writeText(render(picked))
    }

    /** Move sets for rotation-free F2L algs in each slot: the slot's own faces, then the other side's. */
    private val slotMoveSets = mapOf(
        F2lSlot.FR to listOf("R U", "R U F", "R U L", "R U F L"),
        F2lSlot.FL to listOf("L U", "L U F", "R U L", "R U F L"),
        F2lSlot.BR to listOf("R U", "R U B", "R U L", "R U B L"),
        F2lSlot.BL to listOf("L U", "L U B", "R U L", "R U B L"),
    )

    /**
     * Move sets without F or B turns. R, L, U and D never flip an edge against F/B, so a case whose
     * edge is flipped that way needs a wide turn (r, l) or a d turn (the cube ends turned by y).
     */
    private val noFbMoveSets = mapOf(
        F2lSlot.FR to listOf("R U L", "R U D", "R U r", "R U d"),
        F2lSlot.FL to listOf("R U L", "L U D", "L U l", "L U d"),
        F2lSlot.BR to listOf("R U L", "R U D", "R U r", "R U d"),
        F2lSlot.BL to listOf("R U L", "L U D", "L U l", "L U d"),
    )

    private val fb = setOf("F", "B", "f", "b", "S")

    private fun noFb(alg: String) = parseTurns(alg).none { it.isRotation || it.name in fb }

    /**
     * Writes `F2lPlainAlgs.kt`: F2L algs with no cube rotation, for every case in every slot (the
     * other algs of a slot are FR algs after a y turn), at least two of them with no F or B turn. Only runs when asked:
     * `./gradlew :core:test --tests "*GenerateCaseAlgsTest" "-Pf2lPlain=core/src/main/kotlin/io/github/pdesous4/cubetrace/core/train/F2lPlainAlgs.kt"`
     */
    @Test fun `generate F2L algs without rotations`() {
        val out = System.getProperty("cubetrace.f2lPlain") ?: return
        val pools = HashMap<String, HashSet<String>>()
        val setsFor = F2lSlot.entries.associateWith { slotMoveSets.getValue(it) + noFbMoveSets.getValue(it) }
        for (moveSet in setsFor.values.flatten().distinct()) {
            val t0 = System.nanoTime()
            val search = AlgSearch(CaseSet.F2L, moveSet)
            for ((slot, sets) in setsFor) {
                if (moveSet !in sets) continue
                for (case in Cases.F2L) {
                    val start = case.state(slot)
                    val pool = pools.getOrPut(CaseTag.slotKey(case.key, slot)) { HashSet() }
                    for (turns in search.solve(start, extra = 3)) {
                        val alg = turns.toNotation()
                        if (CaseShape.solves(CaseSet.F2L, start, alg)) pool += alg
                    }
                }
            }
            println("f2l [$moveSet] done in ${(System.nanoTime() - t0) / 1_000_000} ms")
        }
        val picked = LinkedHashMap<String, List<String>>()
        for (case in Cases.F2L) for (slot in F2lSlot.entries) {
            val key = CaseTag.slotKey(case.key, slot)
            val all = pools[key].orEmpty().sortedWith(AlgStyle.ORDER).distinctBy(::withoutAuf)
            // The easiest few, plus the easiest two with no F or B turn if those aren't among them.
            val best = (all.take(PLAIN_PER_SLOT) + all.filter(::noFb).take(2)).distinct().sortedWith(AlgStyle.ORDER)
            assertTrue(best.size >= 2, "${case.name} ${slot.name}: only ${best.size} algs without a rotation")
            assertTrue(best.count(::noFb) >= 2, "${case.name} ${slot.name}: ${best.count(::noFb)} algs without F, B or a rotation")
            picked[key] = best
            println("${key.padEnd(10)} ${best.joinToString("  |  ")}")
        }
        File(out).writeText(buildString {
            appendLine("package io.github.pdesous4.cubetrace.core.train")
            appendLine()
            appendLine("// Generated by GenerateCaseAlgsTest with AlgSearch: don't edit by hand. To regenerate:")
            appendLine("// ./gradlew :core:test --tests \"*GenerateCaseAlgsTest\" \"-Pf2lPlain=core/src/main/kotlin/io/github/pdesous4/cubetrace/core/train/F2lPlainAlgs.kt\"")
            appendLine()
            appendLine("/** F2L algs with no cube rotation, by case and slot (\"f2l:12@BL\", [CaseTag.slotKey]), easiest first. */")
            appendLine("internal val F2L_PLAIN_ALGS: Map<String, List<String>> = mapOf(")
            for ((key, list) in picked) appendLine("    \"$key\" to listOf(${list.joinToString { "\"$it\"" }}),")
            appendLine(")")
        })
    }

    /**
     * Writes `F2lSetups.kt`: short setups for every F2L case (front-right slot, solve grip), so
     * case scrambles take a few turns rather than a 20-turn random state. Only runs when asked:
     * `./gradlew :core:test --tests "*GenerateCaseAlgsTest" "-Pf2lSetups=core/src/main/kotlin/io/github/pdesous4/cubetrace/core/train/F2lSetups.kt"`
     *
     * A setup is a solution found by [AlgSearch], undone: outer turns only, any face but D (so
     * it reads like a scramble and keeps the cross face still). AUFs at either end are dropped,
     * as the scrambler adds random ones. Each is checked: the case's alg solves it and only the
     * front-right pair is out. The kept setups are spread over those at most 3 turns longer than the shortest, so they
     * don't all start the same way.
     */
    @Test fun `generate F2L setups`() {
        val out = System.getProperty("cubetrace.f2lSetups") ?: return
        val search = AlgSearch(CaseSet.F2L, "R U F L B")
        val picked = LinkedHashMap<String, List<String>>()
        for (case in Cases.F2L) {
            val setups = search.solve(case.state(), extra = 4, limit = 600)
                .map { sol -> sol.inverseTurns().dropWhile { it.name == "U" }.dropLastWhile { it.name == "U" } }
                .filter { it.isNotEmpty() }
                .map { it.toNotation() }
                .distinct()
                .filter { setup ->
                    val state = Cube3.SOLVED.applyTurns(parseTurns(setup))
                    CaseShape.otherSlotsSolved(state) && CaseShape.solves(CaseSet.F2L, state, case.alg)
                }
                .sortedBy { parseTurns(it).size }
            val shortest = parseTurns(setups.first()).size
            val near = setups.filter { parseTurns(it).size <= shortest + 3 }.ifEmpty { setups }
            val chosen = if (near.size <= SETUPS_PER_CASE) near
                else List(SETUPS_PER_CASE) { i -> near[i * near.size / SETUPS_PER_CASE] }
            assertTrue(chosen.size >= 2, "${case.name}: only ${chosen.size} setups")
            picked[case.key] = chosen
            println("${case.key.padEnd(7)} ${chosen.size} setups, ${chosen.minOf { parseTurns(it).size }}-${chosen.maxOf { parseTurns(it).size }} turns: ${chosen.first()}")
        }
        File(out).writeText(buildString {
            appendLine("package io.github.pdesous4.cubetrace.core.train")
            appendLine()
            appendLine("// Generated by GenerateCaseAlgsTest with AlgSearch: don't edit by hand. To regenerate:")
            appendLine("// ./gradlew :core:test --tests \"*GenerateCaseAlgsTest\" \"-Pf2lSetups=core/src/main/kotlin/io/github/pdesous4/cubetrace/core/train/F2lSetups.kt\"")
            appendLine()
            appendLine("/** Short setups for every F2L case by case key (\"f2l:12\"): outer turns from solved, front-right slot, solve grip. */")
            appendLine("internal val F2L_SETUPS: Map<String, List<String>> = mapOf(")
            for ((key, list) in picked) appendLine("    \"$key\" to listOf(${list.joinToString { "\"$it\"" }}),")
            appendLine(")")
        })
    }

    /**
     * A last layer alg that starts with an x rotation ends by undoing it ("x R' U R' D2 R U' R' D2 R2 x'"),
     * so the cube ends in the grip it started in, as the case states assume.
     */
    private fun closed(set: CaseSet, alg: String): String {
        val first = parseTurns(alg).first()
        return if (set != CaseSet.F2L && first.isRotation) "$alg ${first.inverse()}" else alg
    }

    private fun withoutAuf(alg: String): String = parseTurns(alg).dropWhile { it.name == "U" }.joinToString(" ")

    private fun render(algs: Map<String, List<String>>): String = buildString {
        appendLine("package io.github.pdesous4.cubetrace.core.train")
        appendLine()
        appendLine("// Generated by GenerateCaseAlgsTest with AlgSearch: don't edit by hand. To regenerate:")
        appendLine("// ./gradlew :core:test --tests \"*GenerateCaseAlgsTest\" \"-PcaseAlgs=core/src/main/kotlin/io/github/pdesous4/cubetrace/core/train/CaseAlgs.kt\"")
        appendLine()
        appendLine("/** Algs for every case by case key (\"oll:27\"), easiest first, found by [AlgSearch]. */")
        appendLine("internal val CASE_ALGS: Map<String, List<String>> = mapOf(")
        for ((key, list) in algs) appendLine("    \"$key\" to listOf(${list.joinToString { "\"$it\"" }}),")
        appendLine(")")
    }
}
