package com.musacmyk.ambilin.standar

/** Tiny semantic-version helper: "v1.2.3", "1.2", and the old "build-7" (= 1.0.7) are all understood. */
object Semver {
    fun parse(text: String?): List<Int>? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        Regex("^build-(\\d+)$", RegexOption.IGNORE_CASE).find(t)?.let { return listOf(1, 0, it.groupValues[1].toInt()) }
        val core = t.removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        val parts = core.split('.').map { it.toIntOrNull() ?: return null }
        if (parts.isEmpty() || parts.size > 4) return null
        return (parts + List(3 - parts.size.coerceAtMost(3)) { 0 })
    }

    /** < 0 when a is older than b, 0 when equal, > 0 when newer. Unparseable versions count as equal. */
    fun compare(a: String?, b: String?): Int {
        val x = parse(a) ?: return 0
        val y = parse(b) ?: return 0
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    fun display(text: String?): String = parse(text)?.joinToString(".") ?: text.orEmpty()
}
