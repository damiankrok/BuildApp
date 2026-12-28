package com.buildplan.preview.ui.edit

import com.buildplan.preview.edit.EditParam
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToLong

internal val EditParam.number: Double? get() = value?.takeIf { !it.isString }?.doubleOrNull
internal val EditParam.word: String? get() = value?.takeIf { it.isString }?.contentOrNull
internal val EditParam.on: Boolean? get() = value?.takeIf { !it.isString }?.booleanOrNull

/** How a number is said: a size in metres or centimetres as people say it, an angle, a count. */
internal enum class EditUnit(val sign: String, val perUnit: Double) {
    METRE("m", 1.0), CENTIMETRE("cm", 0.01), DEGREE("°", 1.0), PIECE("", 1.0), SQUARE("m²", 1.0);

    companion object {
        /** What a number of this [type] is said in: under a metre in centimetres. */
        fun of(type: String, value: Double?): EditUnit = when (type) {
            "ANGLE" -> DEGREE
            "COUNT" -> PIECE
            "AREA" -> SQUARE
            else -> if (value != null && abs(value) < 0.9995) CENTIMETRE else METRE
        }
    }
}

/** The house's numbers in words and back. Plain functions: no Android, no state. */
internal object EditNumbers {
    /** "3,40 m", "12 cm", "9,5 cm", "35°", "4". */
    fun say(type: String, value: Double): String = say(value, EditUnit.of(type, value))

    fun say(value: Double, unit: EditUnit): String = when (unit) {
        EditUnit.DEGREE -> digits(value, unit) + unit.sign
        EditUnit.PIECE -> digits(value, unit)
        else -> digits(value, unit) + "\u00A0" + unit.sign
    }

    /** The figures alone, in [unit]: metres to the centimetre, centimetres and degrees with a half where there is one. */
    fun digits(value: Double, unit: EditUnit): String {
        val v = value / unit.perUnit
        val text = when (unit) {
            EditUnit.METRE -> String.format(Locale.ROOT, "%.2f", v)
            EditUnit.SQUARE -> String.format(Locale.ROOT, "%.1f", v)
            EditUnit.PIECE -> v.roundToLong().toString()
            else -> tidy(v, 1)
        }
        return (if (text.trimStart('-').all { it == '0' || it == '.' }) text.trimStart('-') else text).replace('-', '\u2212').replace('.', ',')
    }

    /** As typed into the keypad's field: the figures without the empty places. */
    fun editable(value: Double, unit: EditUnit): String = tidy(value / unit.perUnit, 3).replace('.', ',')

    private fun tidy(v: Double, places: Int): String =
        String.format(Locale.ROOT, "%.${places}f", v).let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }

    /** What was typed, and in which unit it was understood. [value] is in the sheet's own units. */
    class Typed(val value: Double, val unit: EditUnit, val fits: Boolean)

    /**
     * A length typed with or without its unit. [shown] is the unit the field stands in; [pinned]: the owner chose it. When
     * the number makes no sense in it and does in the other one, it is the other one: nobody has a window of 90 m.
     * Null: nothing that is a number.
     */
    fun read(text: String, type: String, shown: EditUnit, pinned: Boolean, min: Double?, max: Double?): Typed? {
        var words = text.trim().lowercase(Locale.ROOT).replace('\u00A0', ' ').replace('\u2212', '-')
        var unit = shown
        var sure = pinned || type != "LENGTH"
        if (type == "LENGTH") {
            PEOPLE.matchEntire(words)?.let { m ->
                val (sign, metres, centimetres) = m.destructured
                val v = metres.toDouble() + centimetres.toDouble() / if (centimetres.length == 1) 10.0 else 100.0
                return typed(if (sign == "-") -v else v, EditUnit.METRE, min, max)
            }
            for ((sign, u, per) in UNITS) if (words.endsWith(sign)) {
                words = words.removeSuffix(sign).trim()
                if (per != null) return number(words)?.let { typed(it * per, u, min, max) }
                unit = u
                sure = true
                break
            }
        } else words = words.removeSuffix("°").removeSuffix("m²").removeSuffix("m2").trim()
        val n = number(words) ?: return null
        val first = typed(n * unit.perUnit, unit, min, max)
        if (sure || first.fits) return first
        val other = if (unit == EditUnit.METRE) EditUnit.CENTIMETRE else EditUnit.METRE
        return typed(n * other.perUnit, other, min, max).takeIf { it.fits } ?: first
    }

    private fun typed(v: Double, unit: EditUnit, min: Double?, max: Double?) =
        clean(v).let { Typed(it, unit, (min == null || it >= min - 1e-6) && (max == null || it <= max + 1e-6)) }

    private fun number(words: String): Double? = words.replace(',', '.').takeIf { NUMBER.matches(it) }?.toDoubleOrNull()

    /** One tap on − or +: to the next round value that way, never past a limit. */
    fun step(p: EditParam, from: Double?, up: Boolean): Double {
        val step = p.step?.takeIf { it > 0 } ?: when (p.type) { "LENGTH" -> 0.05; "AREA" -> 0.5; else -> 1.0 }
        val now = from ?: return clean((p.min ?: 0.0).let { if (up) it else p.max ?: it })
        val at = now / step
        val next = (if (up) floor(at + 1e-6) + 1 else ceil(at - 1e-6) - 1) * step
        return held(clean(next), p.min, p.max)
    }

    fun held(v: Double, min: Double?, max: Double?): Double {
        val low = if (min != null && v < min) min else v
        return if (max != null && low > max) max else low
    }

    /** No tail of a binary fraction reaches the engine: a tenth of a millimetre is enough for a house. */
    fun clean(v: Double): Double = round(v * 1e4) / 1e4

    fun json(p: EditParam, v: Double): JsonPrimitive = if (p.type == "COUNT") JsonPrimitive(v.roundToLong()) else JsonPrimitive(clean(v))

    private val NUMBER = Regex("""-?(\d+(\.\d*)?|\.\d+)""")

    /** "3 m 40", "3m 40 cm". */
    private val PEOPLE = Regex("""(-?)\s*(\d+)\s*m\s*(\d{1,2})\s*(?:cm)?""")
    private val UNITS = listOf(Triple("mm", EditUnit.CENTIMETRE, 0.001), Triple("cm", EditUnit.CENTIMETRE, null), Triple("m", EditUnit.METRE, null))
}
