package io.github.pdesous4.cubetrace.core.train

import io.github.pdesous4.cubetrace.core.cube.Cube3
import io.github.pdesous4.cubetrace.core.cube.Face
import io.github.pdesous4.cubetrace.core.cube.Move
import io.github.pdesous4.cubetrace.core.cube.inverseTurns
import io.github.pdesous4.cubetrace.core.cube.parseTurns
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Writes the training algs from the speedcube.quest export (`docs/speedcube/speedcube_algs.json`,
 * gitignored): every OLL, PLL and F2L alg it lists, in each F2L slot. Only runs when asked:
 * `./gradlew :core:test --tests "*ImportSpeedcubeAlgsTest" "-PspeedcubeAlgs=docs/speedcube/speedcube_algs.json"`
 *
 * Each alg is checked on a real cube with [CaseShape.solves] against its case (the first alg of the
 * case defines the case, as in [AlgCase.state]). OLL and PLL algs that start with a whole-cube
 * rotation are rewritten to end with it ([rotationsLast]; each rewrite is checked on the cube), and
 * an alg that moves the centres is dropped. Anything dropped is listed. Writes `CaseAlgs.kt` (OLL,
 * PLL and F2L front-right algs) and `F2lSlotAlgs.kt` (F2L algs in the other slots, keyed by
 * [CaseTag.slotKey]).
 */
class ImportSpeedcubeAlgsTest {
    private val source = System.getProperty("cubetrace.speedcubeAlgs")
    private val f2lPath = System.getProperty("cubetrace.speedcubeF2l")
    private val dropped = mutableListOf<String>()

    /** "R3" is R' and "M3'" is M: the site writes three quarter turns that way. */
    private fun norm(alg: String): String = alg.trim().split(Regex("\\s+")).joinToString(" ") { move ->
        Regex("^([A-Za-z])3('?)$").find(move)?.let { m -> if (m.groupValues[2].isEmpty()) "${m.groupValues[1]}'" else m.groupValues[1] } ?: move
    }

    private fun algsOf(obj: JsonObject): List<String> = obj.getValue("algs").jsonArray.map {
        norm(it.jsonObject.getValue("alg").jsonPrimitive.content)
    }.filter { it.isNotEmpty() }

    // ---- whole-cube rotations -------------------------------------------------------------------

    private val faceVec = mapOf(
        'U' to listOf(0, 1, 0), 'D' to listOf(0, -1, 0), 'R' to listOf(1, 0, 0),
        'L' to listOf(-1, 0, 0), 'F' to listOf(0, 0, 1), 'B' to listOf(0, 0, -1),
    )

    /** One clockwise quarter turn of the whole cube (x as R, y as U, z as F): where a face's position goes. */
    private fun quarter(axis: Char, v: List<Int>): List<Int> {
        val (x, y, z) = v
        return when (axis) {
            'x' -> listOf(x, z, -y)
            'y' -> listOf(-z, y, x)
            else -> listOf(y, -x, z)
        }
    }

    private fun isRotation(token: String) = Regex("[xyz]2?'?").matches(token)

    /** The slices and the face each turns like; and the slice name for each face, reversed if that face is R, U or B. */
    private val sliceFace = mapOf('M' to 'L', 'E' to 'D', 'S' to 'F')
    private val sliceName = mapOf('L' to ("M" to false), 'R' to ("M" to true), 'D' to ("E" to false), 'U' to ("E" to true), 'F' to ("S" to false), 'B' to ("S" to true))

    /** Quarter turns of a rotation token: "y" 1, "y'" 3, "y2" 2. */
    private fun quarters(token: String) = when {
        token.endsWith("'") -> 3
        token.contains('2') -> 2
        else -> 1
    }

    /** For the rotations [rots] done in order: which face each face of the cube came from. */
    private fun sourceFaces(rots: List<String>): Map<Char, Char> {
        val source = HashMap<Char, Char>()
        for ((face, v) in faceVec) {
            var pos = v
            for (tok in rots) repeat(quarters(tok)) { pos = quarter(tok[0], pos) }
            source[faceVec.entries.first { it.value == pos }.key] = face
        }
        return source
    }

    /**
     * [alg] with its whole-cube rotations moved to the end and the moves after them remapped, so
     * "y R U" is "B U y": a rotation followed by moves is the same as the moves conjugated by it,
     * then the rotation. Null if the rewrite doesn't match the original on the cube (slice moves
     * may not survive it) or if it starts with a rotation still.
     */
    private fun rotationsLast(alg: String): String? {
        val tokens = alg.split(" ")
        if (tokens.none(::isRotation)) return alg
        val rots = mutableListOf<String>()
        val moves = mutableListOf<String>()
        for (tok in tokens) {
            if (isRotation(tok)) { rots += tok; continue }
            val sources = sourceFaces(rots)
            val letter = tok[0]
            if (letter in sliceFace) {
                // M turns like L, E like D, S like F: follow the face the slice now turns like.
                val (name, reversed) = sliceName.getValue(sources.getValue(sliceFace.getValue(letter)))
                val q = quarters(tok).let { if (reversed) 4 - it else it }
                moves += name + when (q) { 1 -> ""; 2 -> "2"; else -> "'" }
            } else {
                val mapped = sources.getValue(letter.uppercaseChar())
                moves += (if (letter.isLowerCase()) mapped.lowercaseChar() else mapped) + tok.drop(1)
            }
        }
        val rewritten = (moves + rots).joinToString(" ")
        val same = Cube3.SOLVED.applyTurns(parseTurns(alg)).normalized() == Cube3.SOLVED.applyTurns(parseTurns(rewritten)).normalized()
        return if (same && moves.isNotEmpty() && !isRotation(moves.first())) rewritten else null
    }

    /** True if [alg] leaves the centres where they were, up to a whole-cube rotation. */
    private fun centresKept(alg: String): Boolean {
        val turns = parseTurns(alg)
        return Cube3.ROTATIONS.any { r -> Cube3.SOLVED.applyTurns(turns + r).centresHome }
    }

    /** The distinct algs in [algs] that solve case [id] of [set] in FR; the first one defines the case. */
    private fun checked(set: CaseSet, id: String, algs: List<String>): List<String> {
        val prepared = algs.mapNotNull { alg ->
            val fixed = if (set == CaseSet.F2L) alg else rotationsLast(alg)
            if (fixed == null) dropped += "${set.key}:$id: $alg (rotation rewrite failed)"
            fixed
        }.distinct().filter { alg ->
            val ok = runCatching { parseTurns(alg).isNotEmpty() && centresKept(alg) }.getOrDefault(false)
            if (!ok) dropped += "${set.key}:$id: $alg (moves the centres)"
            ok
        }
        if (prepared.isEmpty()) return prepared
        // The case is defined by its alg that sorts first, as in Cases. A PLL alg whose own state
        // doesn't match its case (a wide move that shifts the centres) can't define it.
        val candidates = prepared.filter { set != CaseSet.PLL || samePllCase(it, it) }
        if (candidates.isEmpty()) return candidates
        val ref = candidates.sortedWith(AlgStyle.ORDER).first()
        val case = AlgCase(set, id, "", listOf(ref))
        // An alg that sorts before the reference would be the case's definition in Cases, so it must be self-consistent too.
        return prepared.filter { alg ->
            if (set == CaseSet.PLL && alg !in candidates && AlgStyle.ORDER.compare(alg, ref) < 0) {
                dropped += "${set.key}:$id: $alg (sorts first but is not in its own case)"
                return@filter false
            }
            val ok = runCatching { CaseShape.solves(case, alg) && (set != CaseSet.PLL || samePllCase(ref, alg)) && (set != CaseSet.F2L || keepsOtherPairs(alg)) }.getOrDefault(false)
            if (!ok) dropped += "${set.key}:$id: $alg (does not solve the case)"
            ok
        }
    }

    /** True if [alg] leaves the other F2L pairs solved and the front-right pair out (the check in CasesTest). */
    private fun keepsOtherPairs(alg: String): Boolean {
        val s = AlgCase(CaseSet.F2L, "x", "", listOf(alg)).state(alg)
        return CaseShape.otherSlotsSolved(s) && !s.f2lSolved(Face.D)
    }

    /** True if [alg] leaves the PLL in the same case as [first], up to a U turn before and after (the check in CasesTest). */
    private fun samePllCase(first: String, alg: String): Boolean {
        val undo = parseTurns(first).inverseTurns()
        val states = (0 until 4).flatMap { a ->
            (0 until 4).map { b -> Cube3.SOLVED.apply(List(b) { Move(Face.U, 1) }).applyTurns(undo).normalized().apply(List(a) { Move(Face.U, 1) }) }
        }.toSet()
        return AlgCase(CaseSet.PLL, "x", "", listOf(first)).state(alg) in states
    }

    @Test fun `import speedcube algs`() {
        val path = source ?: return
        val json = Json.parseToJsonElement(File(path).readText()).jsonObject
        val caseAlgs = LinkedHashMap<String, List<String>>()
        val slotAlgs = LinkedHashMap<String, List<String>>()
        val slotSetups = LinkedHashMap<String, String>()

        for (entry in json.getValue("oll").jsonArray) {
            val obj = entry.jsonObject
            val id = obj.getValue("case").jsonPrimitive.content.removePrefix("OLL ").trim()
            val algs = algsOf(obj)
            if (algs.isEmpty()) continue
            caseAlgs["oll:$id"] = checked(CaseSet.OLL, id, algs)
        }

        for (entry in json.getValue("pll").jsonArray) {
            val obj = entry.jsonObject
            val id = obj.getValue("case").jsonPrimitive.content.trim()
            val algs = algsOf(obj)
            if (algs.isEmpty()) continue
            caseAlgs["pll:$id"] = checked(CaseSet.PLL, id, algs)
        }

        importF2l(Json.parseToJsonElement(File(requireNotNull(f2lPath) { "Pass -PspeedcubeF2l=<file>" }).readText()).jsonObject, caseAlgs, slotAlgs, slotSetups)

        println("Dropped ${dropped.size} algs:")
        dropped.forEach { println("  $it") }
        for ((key, algs) in caseAlgs) assertTrue(algs.isNotEmpty(), "$key has no valid alg")

        // The test runs in the core module folder.
        val dir = File("src/main/kotlin/io/github/pdesous4/cubetrace/core/train")
        dir.resolve("CaseAlgs.kt").writeText(render("CASE_ALGS", "Algs for every OLL, PLL and F2L case by case key (\"oll:27\", \"pll:Ua\", \"f2l:12\"), from speedcube.quest.", caseAlgs))
        dir.resolve("F2lSlotAlgs.kt").writeText(render("F2L_SLOT_ALGS", "F2L algs for the FL, BR and BL slots by case and slot (\"f2l:12@BL\", [CaseTag.slotKey]), from speedcube.quest.", slotAlgs))
        dir.resolve("F2lSlotSetups.kt").writeText(buildString {
            appendLine("package io.github.pdesous4.cubetrace.core.train")
            appendLine()
            appendLine("// Generated by ImportSpeedcubeAlgsTest from speedcube.quest (credited in the README). Don't edit by hand. To regenerate:")
            appendLine("// ./gradlew :core:test --tests \"*ImportSpeedcubeAlgsTest\" \"-PspeedcubeAlgs=docs/speedcube/speedcube_algs.json\" \"-PspeedcubeF2l=docs/speedcube/speedcube_f2l_site.json\"")
            appendLine()
            appendLine("/** The setup of each F2L case in each slot (\"f2l:12@BL\"; FR too): the case as the site shows it in that slot, solve grip. */")
            appendLine("internal val F2L_SLOT_SETUPS: Map<String, String> = mapOf(")
            for ((key, setup) in slotSetups) appendLine("    \"$key\" to \"$setup\",")
            appendLine(")")
        })
        println("Wrote ${caseAlgs.size} case entries, ${slotAlgs.size} slot entries and ${slotSetups.size} setups")
    }

    /**
     * F2L from the site's own export (speedcube_f2l_site.json). In every slot the site has one tab per
     * F2L number: its label ("F2L k") says which standard case the tab shows, so the FL tab labelled k is
     * the mirror case k, and the app's slot k is that tab. Each tab has its own setup (the case in that
     * slot, solve grip) and its own algs, which must solve the setup. Only algs that don't disturb the
     * other slots are kept. Writes the setup of each slot to [slotSetups]: the case state for that slot.
     */
    private fun importF2l(site: JsonObject, caseAlgs: MutableMap<String, List<String>>, slotAlgs: MutableMap<String, List<String>>, slotSetups: MutableMap<String, String>) {
        val slotNames = listOf("FR", "FL", "BL", "BR")
        val tabs = HashMap<String, MutableMap<Int, JsonObject>>()
        for (page in site.getValue("standard").jsonArray) for (slot in slotNames) {
            val tab = page.jsonObject.getValue("slots").jsonObject.getValue(slot).jsonObject
            val label = tab.getValue("site_label").jsonPrimitive.content.removePrefix("F2L ").trim().toInt()
            tabs.getOrPut(slot) { HashMap() }[label] = tab
        }
        fun algsOf(tab: JsonObject): List<String> = (tab["algs"] as? JsonArray).orEmpty().mapNotNull { a ->
            val o = a.jsonObject
            val isolated = (o["disturbs"] as? JsonArray)?.any { it.jsonPrimitive.content.startsWith("slot-isolated") } == true
            if (!isolated) null else norm(o.getValue("alg").jsonPrimitive.content).takeIf { it.isNotEmpty() }
        }.distinct()

        for (k in 1..41) for (slot in slotNames) {
            val tab = requireNotNull(tabs[slot]?.get(k)) { "no $slot tab for F2L $k" }
            val setup = norm(tab.getValue("setup").jsonPrimitive.content)
            val start = Cube3.SOLVED.applyTurns(parseTurns(setup))
            val f2lSlot = F2lSlot.valueOf(slot)
            val ok = algsOf(tab).filter { alg ->
                val good = runCatching { parseTurns(alg).isNotEmpty() && CaseShape.solves(CaseSet.F2L, start, alg) }.getOrDefault(false)
                if (!good) dropped += "f2l:$k $slot: $alg (does not solve its setup $setup)"
                good
            }
            if (f2lSlot == F2lSlot.FR) caseAlgs["f2l:$k"] = ok
            else slotAlgs[CaseTag.slotKey("f2l:$k", f2lSlot)] = ok
            slotSetups[CaseTag.slotKey("f2l:$k", f2lSlot)] = setup
        }
    }

    private fun render(name: String, doc: String, map: Map<String, List<String>>): String = buildString {
        appendLine("package io.github.pdesous4.cubetrace.core.train")
        appendLine()
        appendLine("// Generated by ImportSpeedcubeAlgsTest from speedcube.quest's algs (credited in the README). Don't edit by hand. To regenerate:")
        appendLine("// ./gradlew :core:test --tests \"*ImportSpeedcubeAlgsTest\" \"-PspeedcubeAlgs=docs/speedcube/speedcube_algs.json\"")
        appendLine()
        appendLine("/** $doc */")
        appendLine("internal val $name: Map<String, List<String>> = mapOf(")
        for ((key, list) in map) appendLine("    \"$key\" to listOf(${list.joinToString { "\"$it\"" }}),")
        appendLine(")")
    }
}
