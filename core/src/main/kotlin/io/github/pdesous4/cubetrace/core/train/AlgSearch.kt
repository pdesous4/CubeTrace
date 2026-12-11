package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Turn
import io.github.pdesous4.cubetrace.core.cube.Vec3
import io.github.pdesous4.cubetrace.core.cube.parseTurns
import io.github.pdesous4.cubetrace.core.cube.toNotation

/**
 * Finds algorithms for OLL, PLL and F2L cases by search, so CubeTrace's case algs are its own
 * (`GenerateCaseAlgsTest` runs it over every case and writes `CaseAlgs.kt`).
 *
 * The cube is its 54 sticker places, each holding a label, and every turn is a permutation of
 * the places. Labels come from the [goal]: pieces the goal doesn't care about share labels, so
 * every goal state looks the same. OLL: last layer stickers only say whether they are the U
 * colour. F2L: last layer stickers are all blank. PLL: full colours, and solved after any AUF
 * counts.
 *
 * The search meets in the middle. A breadth-first table holds every labelled state within
 * [tableDepth] turns of the goal (as 128-bit hashes, so a collision can only produce a wrong
 * candidate, and the caller checks every candidate on a real [Cube3]). A depth-first search
 * from the case then only has to reach the table, which halves the depth it has to go.
 *
 * Turns come from [moveSet], face names separated by spaces ("R U F", wide turns as "r"); each
 * gives its quarter, half and inverse turn. Turns on one axis commute, so in a row they must
 * follow the order of [moveSet]: every sequence is searched once, and none repeats a layer.
 */
class AlgSearch(val goal: CaseSet, val moveSet: String, maxTable: Int = 3_000_000) {

    private class Step(val turn: Turn, val perm: IntArray, val axis: Int, val order: Int)

    private val steps: List<Step> = moveSet.trim().split(Regex("\\s+")).flatMapIndexed { order, name ->
        listOf(1, 2, -1).map { q ->
            val turn = Turn(name, q)
            require(!turn.isRotation) { "No rotations in a move set: $name" }
            val axis = when (turn.axis) { Face.R, Face.L -> 0; Face.U, Face.D -> 1; Face.F, Face.B -> 2 }
            Step(turn, permutation(turn), axis, order)
        }
    }

    private fun canFollow(prev: Step?, next: Step) = prev == null || prev.axis != next.axis || prev.order < next.order

    /**
     * Labels of the goal states. PLL: solved after each AUF. F2L: solved, or solved but held after
     * a y turn, as an alg with a d turn leaves it ("d R' U' R").
     */
    private val goals: List<ByteArray> = run {
        val solved = labels(Cube3.SOLVED)
        val turn = when (goal) { CaseSet.PLL -> Turn("U", 1); CaseSet.F2L -> Turn("y", 1); CaseSet.OLL -> null }
        if (turn == null) listOf(solved) else generateSequence(solved) { apply(it, permutation(turn)) }.take(4).toList()
    }

    private val table = HashTable(Integer.highestOneBit(maxTable * 2 - 1) * 2)

    /** Every state within this many turns of the goal is in the table, at its exact distance. */
    val tableDepth: Int

    init {
        var frontier = States()
        for (g in goals) if (table.put(hash1(g), hash2(g), 0)) frontier.add(g)
        var depth = 0
        var growth = steps.size.toDouble()
        val buf = ByteArray(STICKERS)
        while (frontier.size > 0) {
            if (table.size + frontier.size * growth * 1.2 > maxTable) break
            val next = States()
            for (i in 0 until frontier.size) {
                val s = frontier[i]
                for (step in steps) {
                    applyInto(s, step.perm, buf)
                    if (table.put(hash1(buf), hash2(buf), depth + 1)) next.add(buf)
                }
            }
            growth = next.size.toDouble() / frontier.size
            frontier = next
            depth++
        }
        tableDepth = depth
    }

    /**
     * Turn sequences that take [start] (solve grip, centres home) to the goal: the shortest ones,
     * and those up to [extra] turns longer, up to [maxLength] turns. At most [limit] are
     * returned; a sequence may begin with a U turn (the AUF before the alg). Empty if there are
     * none within [maxLength] or the search would take more than [nodeBudget] steps.
     */
    fun solve(start: Cube3, extra: Int = 1, maxLength: Int = 18, limit: Int = 300, nodeBudget: Long = 60_000_000): List<List<Turn>> {
        val s0 = labels(start)
        val found = LinkedHashSet<List<Turn>>()
        var shortest = -1
        var nodes = 0L
        var budgetHit = false
        // The tails only follow the table down, so they are shortest paths: a solution is found
        // where it splits into any prefix plus a shortest tail. Longer solutions need a longer
        // prefix than the table depth asks for, so try prefixes up to that much longer.
        fun search(length: Int, depth: Int) {
            val want = length - depth
            val stack = Array(depth + 1) { ByteArray(STICKERS) }
            s0.copyInto(stack[0])
            val path = arrayOfNulls<Step>(depth)
            fun dfs(d: Int, prev: Step?) {
                if (found.size >= limit || budgetHit) return
                if (++nodes > nodeBudget) { budgetHit = true; return }
                val s = stack[d]
                if (d == depth) {
                    if (table.get(hash1(s), hash2(s)) != want) return
                    val prefix = path.map { it!! }
                    tails(s, want, prev) { tail ->
                        if (found.size < limit) found += (prefix + tail).map { it.turn }
                        found.size < limit
                    }
                    return
                }
                for (step in steps) {
                    if (!canFollow(prev, step)) continue
                    applyInto(s, step.perm, stack[d + 1])
                    path[d] = step
                    dfs(d + 1, step)
                }
            }
            dfs(0, null)
        }
        for (length in 0..maxLength) {
            if (shortest >= 0 && length > shortest + extra) break
            val base = maxOf(0, length - tableDepth)
            val longer = if (base == 0 && shortest >= 0) length - shortest else 0
            val before = found.size
            for (depth in base..base + longer) search(length, depth)
            if (found.size > before && shortest < 0) shortest = length
            if (budgetHit || found.size >= limit) break
        }
        return found.toList()
    }

    /** Calls [emit] with turn sequences of [t] steps down the table from [s] to a goal, while it returns true. */
    private fun tails(s: ByteArray, t: Int, prev: Step?, emit: (List<Step>) -> Boolean) {
        val path = ArrayList<Step>()
        var go = true
        fun walk(state: ByteArray, left: Int, last: Step?) {
            if (!go) return
            if (left == 0) {
                if (goals.any { it.contentEquals(state) }) go = emit(path.toList())
                return
            }
            val next = ByteArray(STICKERS)
            for (step in steps) {
                if (!go) return
                if (!canFollow(last, step)) continue
                applyInto(state, step.perm, next)
                if (table.get(hash1(next), hash2(next)) != left - 1) continue
                path += step
                walk(next.copyOf(), left - 1, step)
                path.removeAt(path.lastIndex)
            }
        }
        walk(s, t, prev)
    }

    /** The labels of [cube]'s stickers for [goal] (see the class comment). */
    private fun labels(cube: Cube3): ByteArray = ByteArray(STICKERS) { i ->
        val p = POS[i]
        val color = cube.colorAt(p, NORMAL[i])
        val lastLayerPiece = p.nonZero >= 2 && Vec3.AXIS.values.filter { p * it == 1 }.any { cube.colorAt(p, it) == Face.U }
        when {
            goal == CaseSet.PLL || !lastLayerPiece -> color.ordinal
            goal == CaseSet.OLL && color == Face.U -> color.ordinal
            else -> BLANK
        }.toByte()
    }

    /** Open addressing over 128-bit keys, with the distance as the value. */
    private class HashTable(capacity: Int) {
        private val mask = capacity - 1
        private val k1 = LongArray(capacity)
        private val k2 = LongArray(capacity)
        private val value = ByteArray(capacity) { -1 }
        var size = 0
            private set

        /** Stores [v] if the key is new; returns whether it was. */
        fun put(a: Long, b: Long, v: Int): Boolean {
            var i = slot(a, b)
            while (value[i] >= 0) {
                if (k1[i] == a && k2[i] == b) return false
                i = (i + 1) and mask
            }
            check(size < mask) { "Table full" }
            k1[i] = a; k2[i] = b; value[i] = v.toByte(); size++
            return true
        }

        /** The stored value, or -1. */
        fun get(a: Long, b: Long): Int {
            var i = slot(a, b)
            while (value[i] >= 0) {
                if (k1[i] == a && k2[i] == b) return value[i].toInt()
                i = (i + 1) and mask
            }
            return -1
        }

        private fun slot(a: Long, b: Long) = ((a xor (b ushr 17)).toInt() xor (a ushr 32).toInt()) and mask
    }

    /** A growable list of states, stored back to back in chunks. */
    private class States {
        private val chunks = ArrayList<ByteArray>()
        var size = 0
            private set

        fun add(s: ByteArray) {
            val at = size % PER_CHUNK
            if (at == 0) chunks += ByteArray(PER_CHUNK * STICKERS)
            s.copyInto(chunks.last(), at * STICKERS)
            size++
        }

        operator fun get(i: Int): ByteArray {
            val c = chunks[i / PER_CHUNK]
            val from = (i % PER_CHUNK) * STICKERS
            return c.copyOfRange(from, from + STICKERS)
        }

        private companion object { const val PER_CHUNK = 1 shl 14 }
    }

    companion object {
        private const val STICKERS = 54
        private const val BLANK = 6

        /** Position and normal of each sticker place, in [Cube3.toFacelets] order. */
        private val PLACES: List<Pair<Vec3, Vec3>> = buildList {
            for (x in -1..1) for (y in -1..1) for (z in -1..1) {
                val p = Vec3(x, y, z)
                for (n in Vec3.AXIS.values) if (p * n == 1) add(p to n)
            }
        }.sortedBy { (p, n) ->
            val (face, i) = Cube3.faceletIndex(p, n)
            Cube3.FACELET_ORDER.indexOf(face) * 9 + i
        }
        private val POS: List<Vec3> = PLACES.map { it.first }
        private val NORMAL: List<Vec3> = PLACES.map { it.second }
        private val INDEX: Map<Pair<Vec3, Vec3>, Int> = PLACES.withIndex().associate { (i, p) -> p to i }

        /** perm[i] = the place the sticker at place i moves to under [turn]. */
        private fun permutation(turn: Turn): IntArray {
            val a = Vec3.AXIS.getValue(turn.axis)
            return IntArray(STICKERS) { i ->
                val p = POS[i]
                if (p * a in turn.depths) INDEX.getValue(p.turned(a, turn.quarterTurns) to NORMAL[i].turned(a, turn.quarterTurns)) else i
            }
        }

        private fun apply(s: ByteArray, perm: IntArray) = ByteArray(STICKERS).also { applyInto(s, perm, it) }

        private fun applyInto(s: ByteArray, perm: IntArray, out: ByteArray) {
            for (i in 0 until STICKERS) out[perm[i]] = s[i]
        }

        private fun hash1(s: ByteArray): Long {
            var h = -0x340d631b7bdddcdbL // FNV-1a
            for (b in s) h = (h xor b.toLong()) * 0x100000001b3L
            return h
        }

        private fun hash2(s: ByteArray): Long {
            var h = 0x2545F4914F6CDD1DL
            for (b in s) {
                h = (h + b + 1) * -0x40a7b892e31b1a47L // splitmix-style
                h = h xor (h ushr 29)
            }
            return h
        }
    }
}

/**
 * How easy an alg is to perform, and its nicest written form. Lower [cost] is better: R and U
 * turns are cheapest, then wide r, F, D and L, then the rest; a rotation costs like two turns
 * (except one that only puts the cube back at the end), and an AUF before the alg almost nothing.
 */
object AlgStyle {
    private val WEIGHT = mapOf(
        "R" to 1.0, "U" to 1.0, "r" to 1.25, "F" to 1.4, "D" to 1.5, "L" to 1.5,
        "f" to 1.6, "d" to 1.6, "l" to 1.7, "u" to 1.7, "B" to 2.5, "b" to 2.8,
    )

    fun cost(turns: List<Turn>): Double = turns.withIndex().sumOf { (i, t) ->
        when {
            t.isRotation && i == turns.lastIndex -> 0.0 // only puts the cube back in its grip
            t.isRotation -> 2.0 // a regrip mid-alg is slow
            i == 0 && t.name == "U" -> 0.3
            else -> WEIGHT[t.name] ?: 2.0
        }
    }

    /**
     * [turns] (outer and wide turns only) written after [rotation]: every turn renamed to the face
     * its layer is on once the cube is rotated, so the alg does the same thing.
     */
    fun rotated(turns: List<Turn>, rotation: Turn): List<Turn> {
        require(rotation.isRotation)
        val axis = Vec3.AXIS.getValue(rotation.axis)
        return listOf(rotation) + turns.map { t ->
            val face = Face.valueOf(t.name.uppercase())
            val to = Vec3.FACE_OF.getValue(Vec3.AXIS.getValue(face).turned(axis, rotation.quarterTurns))
            Turn(if (t.name[0].isLowerCase()) to.name.lowercase() else to.name, t.quarterTurns)
        }
    }

    /** How many different layers [turns] turns, rotations aside: an R and U alg is "2-gen". */
    fun gens(turns: List<Turn>): Int = turns.filterNot { it.isRotation }.map { it.name }.distinct().size

    /** The order a case lists its algs in: easiest first ([cost]), then fewest [gens]. */
    val ORDER: Comparator<String> = compareBy<String>({ cost(parseTurns(it)) }, { gens(parseTurns(it)) }, { it })

    /** The cheapest way to write [turns]: as is, or after one of [rotations]. */
    fun nicest(turns: List<Turn>, rotations: List<Turn>): String =
        (listOf(turns) + rotations.map { rotated(turns, it) }).minWith(compareBy({ cost(it) }, { it.toNotation() })).toNotation()
}
