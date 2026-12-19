package com.buildplan.preview.costs

/**
 * Currencies an amount can be in. PLN is the one the product records today; EUR exists so the rule that arithmetic
 * never mixes currencies is real and testable (ported from the BuildPlan prototype's domain).
 *
 * @property minorUnitDigits decimal digits of the minor unit (2 for PLN: 1 zł = 100 groszy).
 */
enum class CurrencyCode(val minorUnitDigits: Int) {
    PLN(minorUnitDigits = 2),
    EUR(minorUnitDigits = 2),
}

/**
 * An exact amount of money: an integer count of the currency's smallest unit (100 zł is 10 000 groszy). Never a
 * Float or a Double. Arithmetic across currencies is refused, and overflow throws instead of wrapping into a wrong
 * amount. Formatting is not here ([MoneyText]).
 */
data class Money(val minorUnits: Long, val currency: CurrencyCode) {
    val isZero: Boolean get() = minorUnits == 0L
    val isPositive: Boolean get() = minorUnits > 0L
    val isNegative: Boolean get() = minorUnits < 0L

    operator fun plus(other: Money): Money {
        requireSameCurrency(other, "add")
        return Money(Math.addExact(minorUnits, other.minorUnits), currency)
    }

    operator fun minus(other: Money): Money {
        requireSameCurrency(other, "subtract")
        return Money(Math.subtractExact(minorUnits, other.minorUnits), currency)
    }

    operator fun times(factor: Long): Money = Money(Math.multiplyExact(minorUnits, factor), currency)

    operator fun unaryMinus(): Money = Money(Math.negateExact(minorUnits), currency)

    private fun requireSameCurrency(other: Money, operation: String) {
        require(currency == other.currency) { "cannot $operation amounts in different currencies: $currency and ${other.currency}" }
    }

    companion object {
        private val plnSuffixes = listOf("zł", "zl", "PLN")
        private val eurSuffixes = listOf("€", "EUR")
        private val groupedAmount = Regex("""[0-9]{1,3}(?: [0-9]{3})+(?:[.,][0-9]{0,2})?""")

        fun zero(currency: CurrencyCode): Money = Money(0L, currency)

        fun pln(minorUnits: Long): Money = Money(minorUnits, CurrencyCode.PLN)

        fun ofMajorUnits(majorUnits: Long, currency: CurrencyCode): Money {
            var factor = 1L
            repeat(currency.minorUnitDigits) { factor = Math.multiplyExact(factor, 10L) }
            return Money(Math.multiplyExact(majorUnits, factor), currency)
        }

        /** The sum in [currency]; an empty list is that currency's zero. A different currency inside throws. */
        fun sum(amounts: Iterable<Money>, currency: CurrencyCode): Money = amounts.fold(zero(currency)) { acc, m -> acc + m }

        internal fun withoutCurrencyLabel(text: String, currency: CurrencyCode): String {
            val trimmed = text.trim()
            // Strip at most one matching currency label. Never silently reinterpret PLN as EUR.
            val suffix = when (currency) {
                CurrencyCode.PLN -> plnSuffixes
                CurrencyCode.EUR -> eurSuffixes
            }.firstOrNull { trimmed.endsWith(it, ignoreCase = true) }
            return if (suffix == null) trimmed else trimmed.dropLast(suffix.length).trimEnd()
        }

        /**
         * What the owner typed as an amount ("128 450", "1 234,56", "12.5"), exactly, or null when it is not one.
         * Spaces (also non-breaking) group thousands; a comma or a dot is the decimal mark; at most the currency's
         * minor digits after it. No sign: a recorded cost is money paid. Overflow is not an amount either.
         */
        fun parse(text: String, currency: CurrencyCode = CurrencyCode.PLN): Money? {
            val raw = withoutCurrencyLabel(text,currency)
            val spaced = raw.replace(' ', ' ').replace(' ', ' ')
            if (' ' in spaced && !groupedAmount.matches(spaced)) return null
            val t = spaced.replace(" ", "")
            if (t.isEmpty()) return null
            val parts = t.replace(',', '.').split('.')
            if (parts.size > 2) return null
            val whole = parts[0]
            val fraction = parts.getOrElse(1) { "" }
            if (whole.isEmpty() && fraction.isEmpty()) return null
            if (!whole.all { it in '0'..'9' } || !fraction.all { it in '0'..'9' }) return null
            if (fraction.length > currency.minorUnitDigits) return null
            return try {
                val major = if (whole.isEmpty()) 0L else whole.toLong()
                val minor = fraction.padEnd(currency.minorUnitDigits, '0').ifEmpty { "0" }.toLong()
                ofMajorUnits(major, currency) + Money(minor, currency)
            } catch (e: NumberFormatException) {
                null
            } catch (e: ArithmeticException) {
                null
            }
        }
    }
}

/**
 * Polish money words: "128 450 zł", "1 234,56 zł" — a non-breaking space between thousands and before the symbol,
 * a comma before groszy, groszy shown only when there are any. The same text on every phone, whatever its locale.
 */
object MoneyText {
    private const val NBSP = ' '

    fun format(money: Money, alwaysMinor: Boolean = false): String = number(money, alwaysMinor) + NBSP + symbol(money.currency)

    /** The figure alone ("1 234,56"), for a field. */
    fun number(money: Money, alwaysMinor: Boolean = false): String {
        val digits = money.currency.minorUnitDigits
        var factor = 1L
        repeat(digits) { factor *= 10L }
        val negative = money.minorUnits < 0
        // Long.MIN_VALUE has no positive counterpart: work on the unsigned magnitude.
        val magnitude = if (negative) (-(money.minorUnits + 1)).toULong() + 1u else money.minorUnits.toULong()
        val major = magnitude / factor.toULong()
        val minor = magnitude % factor.toULong()
        val grouped = major.toString().reversed().chunked(3).joinToString(NBSP.toString()).reversed()
        val sign = if (negative) "−" else ""
        return if (digits > 0 && (minor != 0uL || alwaysMinor)) "$sign$grouped,${minor.toString().padStart(digits, '0')}" else "$sign$grouped"
    }

    /** What a field holds for an amount being edited: no grouping, a comma, groszy only when there are any. */
    fun editable(money: Money): String = number(money).replace(NBSP.toString(), "")

    fun symbol(currency: CurrencyCode): String = when (currency) {
        CurrencyCode.PLN -> "zł"
        CurrencyCode.EUR -> "€"
    }
}
