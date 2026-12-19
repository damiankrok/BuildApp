package com.buildplan.preview.costs

/** The units a recorded quantity is in: explicit, never a free string. The key is stable; the label is the UI's. */
enum class QuantityUnit(val key: String) {
    PIECE("pcs"),
    KILOGRAM("kg"),
    TONNE("t"),
    METRE("m"),
    SQUARE_METRE("m2"),
    CUBIC_METRE("m3"),
    LITRE("l"),
    PACK("pack"),
    ;

    companion object {
        fun of(key: String): QuantityUnit? = entries.firstOrNull { it.key == key }
    }
}

/**
 * How much was bought, exactly: thousandths of [unit] as a whole number (2,5 m³ is 2 500), never a Double.
 * A quantity is a fact beside the cost; it never changes the amount.
 */
data class Quantity(val thousandths: Long, val unit: QuantityUnit) {
    init {
        require(thousandths > 0) { "a quantity is positive (was $thousandths thousandths)" }
    }

    companion object {
        const val SCALE = 1_000L
        private val groupedQuantity = Regex("""[0-9]{1,3}(?: [0-9]{3})+(?:[.,][0-9]{0,3})?""")

        /** "12", "2,5", "0.125" → thousandths; null when it is not a positive number with at most three decimals. */
        fun parseThousandths(text: String): Long? {
            val spaced = text.trim().replace(' ', ' ').replace(' ', ' ')
            if (' ' in spaced && !groupedQuantity.matches(spaced)) return null
            val t = spaced.replace(" ", "").replace(',', '.')
            if (t.isEmpty()) return null
            val parts = t.split('.')
            if (parts.size > 2) return null
            val whole = parts[0]
            val fraction = parts.getOrElse(1) { "" }
            if (whole.isEmpty() && fraction.isEmpty()) return null
            if (!whole.all { it in '0'..'9' } || !fraction.all { it in '0'..'9' } || fraction.length > 3) return null
            return try {
                val value = Math.addExact(Math.multiplyExact(if (whole.isEmpty()) 0L else whole.toLong(), SCALE), fraction.padEnd(3, '0').toLong())
                value.takeIf { it > 0 }
            } catch (e: NumberFormatException) {
                null
            } catch (e: ArithmeticException) {
                null
            }
        }

        /** "2,5", "12", "0,125": Polish decimal comma, no trailing zeros. */
        fun format(thousandths: Long): String {
            val whole = thousandths / SCALE
            val fraction = (thousandths % SCALE).toString().padStart(3, '0').trimEnd('0')
            return if (fraction.isEmpty()) whole.toString() else "$whole,$fraction"
        }
    }
}
