package java.math

enum class RoundingMode { HALF_UP }

/** Decimal digits and a scale: enough to round a printed number as the JVM does, half away from zero. */
class BigDecimal private constructor(private val negative: Boolean, private val digits: String, private val scale: Int) {
    constructor(text: String) : this(text.trim().startsWith("-"), digitsOf(text), scaleOf(text))
    constructor(v: Double) : this(v.toString())
    fun setScale(to: Int, how: RoundingMode): BigDecimal {
        if (to >= scale) return BigDecimal(negative, digits + "0".repeat(to - scale), to)
        val cut = scale - to; val p = digits.padStart(cut + 1, '0')
        val keep = p.dropLast(cut); val up = p[p.length - cut] >= '5'
        return BigDecimal(negative, if (up) increment(keep) else keep, to)
    }
    fun stripTrailingZeros(): BigDecimal { var d = digits; var s = scale; while (s > 0 && d.endsWith("0")) { d = d.dropLast(1); s -= 1 }; return BigDecimal(negative, d, s) }
    fun toPlainString(): String {
        val p = digits.padStart(scale + 1, '0')
        val whole = p.dropLast(scale).trimStart('0').ifEmpty { "0" }; val part = p.takeLast(scale)
        val zero = digits.all { it == '0' }
        return (if (negative && !zero) "-" else "") + whole + if (scale > 0) ".$part" else ""
    }
    fun toDouble() = toPlainString().toDouble()
    override fun toString() = toPlainString()
    private companion object {
        fun increment(d: String): String { val c = d.toCharArray(); var i = c.size - 1; while (i >= 0) { if (c[i] == '9') { c[i] = '0'; i -= 1 } else { c[i] = c[i] + 1; return c.concatToString() } }; return "1" + c.concatToString() }
        fun parts(t: String): Triple<String, String, Int> { val u = t.trim().trimStart('-', '+').lowercase(); val m = u.substringBefore('e'); return Triple(m.substringBefore('.'), m.substringAfter('.', ""), u.substringAfter('e', "0").toInt()) }
        fun digitsOf(t: String): String { val (w, f, e) = parts(t); return w + f + "0".repeat(maxOf(0, e - f.length)) }
        fun scaleOf(t: String): Int { val (_, f, e) = parts(t); return maxOf(0, f.length - e) }
    }
}
