package java.time.format

import java.time.Fields
import java.util.Locale

class DateTimeParseException(message: String) : RuntimeException(message)

/** The letters the app's own patterns use: y M L d E H m s S and quoted words, in Polish and in English. */
/** Only the day is read two ways: a day the month does not have is refused when strict, else it is the month's last. */
enum class ResolverStyle { STRICT, SMART, LENIENT }
class DateTimeFormatter private constructor(private val parts: List<Pair<Char, String>>, private val locale: Locale, private val zone: java.time.ZoneId? = null, private val strict: Boolean = false) {
    fun withResolverStyle(s: ResolverStyle) = DateTimeFormatter(parts, locale, zone, s == ResolverStyle.STRICT)
    fun withZone(z: java.time.ZoneId) = DateTimeFormatter(parts, locale, z, strict)
    fun withLocale(l: Locale) = DateTimeFormatter(parts, l, zone, strict)
    fun format(i: java.time.Instant): String = format(i.atZone(zone ?: java.time.ZoneOffset.UTC))
    fun format(v: Fields): String = parts.joinToString("") { (c, t) ->
        val n = t.length; val pl = locale.language == "pl"
        when (c) {
            '\'' -> t
            'y', 'u' -> if (n == 2) (v.y % 100).toString().padStart(2, '0') else v.y.toString().padStart(n, '0')
            'M' -> when { n <= 2 -> num(v.mo, n); n == 3 -> (if (pl) PL_SHORT else EN.map { it.take(3) })[v.mo - 1]; else -> (if (pl) PL_OF else EN)[v.mo - 1] }
            'L' -> when { n <= 2 -> num(v.mo, n); n == 3 -> (if (pl) PL_SHORT else EN.map { it.take(3) })[v.mo - 1]; else -> (if (pl) PL_ALONE else EN)[v.mo - 1] }
            'd' -> num(v.d, n)
            'E' -> (if (pl) (if (n > 3) PL_DAYS else PL_DAYS_SHORT) else if (n > 3) EN_DAYS else EN_DAYS.map { it.take(3) })[v.weekday - 1]
            'H' -> num(v.h, n); 'm' -> num(v.mi, n); 's' -> num(v.s, n)
            'S' -> v.ms.toString().padStart(3, '0').take(n)
            else -> error("date pattern: $t")
        }
    }
    private fun num(v: Int, n: Int) = v.toString().padStart(n, '0')

    /** Reads numbers only, which is all the app ever reads by a pattern. */
    fun read(text: CharSequence): Map<Char, Int> {
        val out = HashMap<Char, Int>(); var at = 0
        fun bad(): Nothing = throw DateTimeParseException("$text")
        parts.forEachIndexed { i, (c, t) ->
            if (c == '\'') { if (!text.startsWith(t, at)) bad(); at += t.length; return@forEachIndexed }
            if (c == 'M' && t.length > 2) bad()
            val open = t.length == 1 || (c == 'y' && parts.getOrNull(i + 1)?.first == '\'')
            val end = if (open) { var e = at; while (e < text.length && text[e].isDigit()) e += 1; e } else at + t.length
            if (end > text.length || end == at) bad()
            out[if (c == 'u') 'y' else c] = text.substring(at, end).toIntOrNull() ?: bad(); at = end
        }
        if (at != text.length) bad()
        val y = out['y']; val m = out['M']; val d = out['d']
        if (!strict && y != null && m != null && d != null && m in 1..12 && d in 29..31) out['d'] = minOf(d, java.time.LocalDate.of(y, m, 1).lengthOfMonth())
        return out
    }

    companion object {
        fun ofPattern(pattern: String, locale: Locale = Locale.getDefault()): DateTimeFormatter {
            val parts = ArrayList<Pair<Char, String>>(); var i = 0
            fun word(t: String) { val l = parts.lastOrNull(); if (l != null && l.first == '\'') parts[parts.size - 1] = '\'' to l.second + t else parts.add('\'' to t) }
            while (i < pattern.length) {
                val c = pattern[i]
                when {
                    c == '\'' -> { val e = pattern.indexOf('\'', i + 1); word(if (e == i + 1) "'" else pattern.substring(i + 1, e)); i = e + 1 }
                    c in 'a'..'z' || c in 'A'..'Z' -> { var e = i; while (e < pattern.length && pattern[e] == c) e += 1; parts.add(c to pattern.substring(i, e)); i = e }
                    else -> { word(c.toString()); i += 1 }
                }
            }
            return DateTimeFormatter(parts, locale)
        }
        val ISO_LOCAL_DATE = ofPattern("yyyy-MM-dd", Locale.ROOT)
        private val PL_OF = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia")
        private val PL_ALONE = listOf("styczeń", "luty", "marzec", "kwiecień", "maj", "czerwiec", "lipiec", "sierpień", "wrzesień", "październik", "listopad", "grudzień")
        private val PL_SHORT = listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru")
        private val PL_DAYS = listOf("poniedziałek", "wtorek", "środa", "czwartek", "piątek", "sobota", "niedziela")
        private val PL_DAYS_SHORT = listOf("pon.", "wt.", "śr.", "czw.", "pt.", "sob.", "niedz.")
        private val EN = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        private val EN_DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    }
}
