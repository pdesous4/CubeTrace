package io.github.pdesous4.cubestats.core.parse

/** WCA event codes CubeStats uses for sessions and scrambles. */
val WCA_EVENT_CODES = setOf("333", "222", "444", "555", "666", "777", "333oh", "333bf", "pyram", "skewb", "minx", "sq1", "clock")

private val REPEATED_DIGIT = Regex("""^([2-7])\1\1""")
private val NXN = Regex("""^([2-7])x\1\b""")

/*
 * csTimer's 3x3 training scramble types and the category each one practises. Written from
 * memory of csTimer's scramble list, so unknown types fall through to normalizeEvent.
 * Categories without a built-in (CMLL, LSE, ...) become custom categories.
 */
private val CSTIMER_TRAINING = mapOf(
    "easyc" to "cross", "easyxc" to "cross",
    "f2l" to "f2l",
    "zbls" to "ls", "eols" to "ls", "wvls" to "ls", "vls" to "ls", "tsle" to "ls", "lsll" to "ls", "lsll2" to "ls",
    "ll" to "ll", "zbll" to "ll", "zzll" to "ll", "coll" to "ll", "cll" to "ll", "ell" to "ll", "2gll" to "ll", "ttll" to "ll",
    "oll" to "oll",
    "pll" to "pll",
    "cmll" to "CMLL",
    "lse" to "LSE", "lsemu" to "LSE",
    "sbrx" to "Roux second block",
    "eoline" to "EOLine",
)

/** The category of a csTimer 3x3 training scramble type ("f2l", "zbll", ...), or null for a normal event. */
fun csTimerTrainingCategory(scrType: String?): String? = CSTIMER_TRAINING[scrType?.trim()?.lowercase()]

/**
 * Maps the puzzle names other timers use to a WCA event code, or null if unknown.
 * Handles csTimer scramble types ("222so", "444wca", "pyrso", "skbso", "mgmp", "sqrs", "clkwca", "333ni"),
 * Twisty Timer puzzles ("mega", "pyra") and plain names ("3x3", "Megaminx", "Square-1").
 */
fun normalizeEvent(raw: String?): String? {
    val s = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    if (s in WCA_EVENT_CODES) return s
    return when {
        s.startsWith("333ni") || s.startsWith("333bf") || s.contains("blind") -> "333bf"
        s.startsWith("333oh") || s == "oh" || s.contains("one-handed") || s.contains("one handed") -> "333oh"
        s.startsWith("pyr") -> "pyram"
        s.startsWith("skb") || s.startsWith("skewb") -> "skewb"
        s.startsWith("mg") || s.startsWith("mega") || s.startsWith("minx") -> "minx"
        s.startsWith("sq") || s.startsWith("square") -> "sq1"
        s.startsWith("cl") -> "clock"
        // "444wca", "555bld" is a different event, so only plain cube variants.
        REPEATED_DIGIT.containsMatchIn(s) && !s.contains("bld") && !s.contains("ni") -> REPEATED_DIGIT.find(s)!!.value
        NXN.containsMatchIn(s) -> NXN.find(s)!!.groupValues[1].repeat(3)
        else -> null
    }
}
