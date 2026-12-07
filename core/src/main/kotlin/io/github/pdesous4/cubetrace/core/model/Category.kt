package io.github.pdesous4.cubetrace.core.model

/** A session category: what the session practises. See [Categories]. */
data class Category(val key: String, val name: String)

/**
 * Session categories. Every session has one; full solves are [FULL] and everything else is
 * training (an F2L-only session, PLL drills, ...).
 *
 * Combined stats ("All 3x3") pool sessions of the same event AND category, so training
 * times never mix into full-solve averages. Built-in categories are stored by [Category.key];
 * a custom category is stored as its name.
 */
object Categories {
    const val FULL = "full"

    /** Longest custom category name. */
    const val MAX_NAME = 40

    val BUILT_IN = listOf(
        Category(FULL, "Full solve"),
        Category("cross", "Cross"),
        Category("f2l", "F2L"),
        Category("ls", "Last slot"),
        Category("ll", "Last layer"),
        Category("oll", "OLL"),
        Category("pll", "PLL"),
        Category("bld-memo", "BLD memo"),
        Category("bld-exec", "BLD execution"),
    )

    fun name(key: String): String = BUILT_IN.firstOrNull { it.key == key }?.name ?: key

    fun isBuiltIn(key: String): Boolean = BUILT_IN.any { it.key == key }

    /**
     * The key to store for typed or imported text: a built-in's key when [input] matches its key
     * or name (ignoring case), else the trimmed text as a custom category. Blank means [FULL].
     */
    fun normalize(input: String?): String {
        val s = input?.trim()?.take(MAX_NAME).orEmpty()
        if (s.isEmpty()) return FULL
        return BUILT_IN.firstOrNull { it.key.equals(s, ignoreCase = true) || it.name.equals(s, ignoreCase = true) }?.key ?: s
    }
}
