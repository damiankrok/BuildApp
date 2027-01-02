package com.buildplan.ios
import com.buildplan.preview.Words
internal fun word(id: Int, args: Array<out Any>): String = Words.string[id].let { if (args.isEmpty()) it else java.lang.formatted(java.util.Locale.getDefault(), it, args) }
/** Polish has three forms for a whole number: one, a few (2–4, but not 12–14), many. */
internal fun plural(id: Int, n: Int, args: Array<out Any>): String {
    val kind = when { n == 1 -> "one"; n % 10 in 2..4 && n % 100 !in 12..14 -> "few"; else -> "many" }
    val t = Words.plurals[id].let { it[kind] ?: it["other"] ?: it.values.first() }
    return if (args.isEmpty()) t else java.lang.formatted(java.util.Locale.getDefault(), t, args)
}
