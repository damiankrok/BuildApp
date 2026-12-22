package com.buildplan.preview.ui

import java.text.BreakIterator

/** One edit of a text: [start]..[end] replaced by [text], the caret then at [caret]. */
internal data class TextChange(val start: Int, val end: Int, val text: String, val caret: Int = start + text.length) {
    fun on(source: CharSequence): String = source.substring(0, start) + text + source.substring(end)
}

/** Shift on the built-in keyboard: off, for the next letter, or locked. */
internal enum class Shift { OFF, ONCE, LOCK }

/**
 * What the built-in keyboard does to a text (1415), as plain functions: no Android, no state. A null result means
 * "nothing changes" — a full field, nothing before the caret.
 */
internal object KeyEditing {
    /** [typed] in place of the selection. Only what still fits in [max] goes in; a character is never cut in half. */
    fun insert(text: CharSequence, from: Int, to: Int, typed: String, max: Int): TextChange? {
        val a = minOf(from, to)
        val b = maxOf(from, to)
        val fitting = cut(typed, max - (text.length - (b - a)))
        return if (fitting.isEmpty()) null else TextChange(a, b, fitting)
    }

    /** At most [length] UTF-16 units of [text], never ending in half a surrogate pair. */
    fun cut(text: String, length: Int): String = when {
        length <= 0 -> ""
        text.length <= length -> text
        text[length - 1].isHighSurrogate() -> text.substring(0, length - 1)
        else -> text.substring(0, length)
    }

    /** Backspace: the selection, or the one whole character (an emoji, a letter with its mark) before the caret. */
    fun backspace(text: CharSequence, from: Int, to: Int): TextChange? {
        if (from != to) return TextChange(minOf(from, to), maxOf(from, to), "")
        return if (from == 0) null else TextChange(step(text, from, -1), from, "")
    }

    /** Backspace held for long: the word before the caret with the spaces after it. */
    fun deleteWord(text: CharSequence, from: Int, to: Int): TextChange? {
        if (from != to || from == 0) return backspace(text, from, to)
        var i = from
        while (i > 0 && text[i - 1].isWhitespace()) i--
        while (i > 0 && !text[i - 1].isWhitespace()) i--
        return TextChange(i, from, "")
    }

    /** The caret [steps] whole characters on (negative: back), held inside the text. */
    fun step(text: CharSequence, caret: Int, steps: Int): Int {
        if (steps == 0 || text.isEmpty()) return caret.coerceIn(0, text.length)
        val chars = BreakIterator.getCharacterInstance().apply { setText(text.toString()) }
        var at = caret.coerceIn(0, text.length)
        repeat(kotlin.math.abs(steps)) {
            val next = if (steps < 0) (if (at == 0) 0 else chars.preceding(at)) else (if (at == text.length) at else chars.following(at))
            if (next == BreakIterator.DONE) return at
            at = next
        }
        return at
    }

    /**
     * A unit from the 123 layer ("cm", "m²"): right after a figure it is set off by a space, as Polish writes it
     * ("25 cm"), and never glued to a letter.
     */
    fun unit(text: CharSequence, from: Int, to: Int, unit: String, max: Int): TextChange? {
        val before = text.getOrNull(minOf(from, to) - 1)
        val spaced = if (before != null && before.isLetterOrDigit()) " $unit" else unit
        val change = insert(text, from, to, spaced, max) ?: return null
        return change.takeIf { it.text == spaced }
    }

    /** Whether a letter typed at [caret] starts a sentence: the text's or a line's start, or after ". ", "! ", "? ". */
    fun sentenceStart(text: CharSequence, caret: Int): Boolean {
        var i = caret.coerceIn(0, text.length)
        while (i > 0 && text[i - 1] in OPENERS) i--
        val spacesFrom = i
        while (i > 0 && text[i - 1].isWhitespace() && text[i - 1] != '\n') i--
        if (i == 0 || text[i - 1] == '\n') return true
        if (i == spacesFrom || text[i - 1] !in ".!?") return false
        if (text[i - 1] != '.') return true
        var w = i - 1
        while (w > 0 && text[w - 1].isLetter()) w--
        // "100 szt. pustaków": an abbreviation's full stop ends no sentence.
        return text.subSequence(w, i - 1).toString().lowercase() !in ABBREVIATIONS
    }

    /** A tap on Shift: on and off; a second tap at once ([again]) locks it. */
    fun shiftTap(shown: Shift, again: Boolean): Shift = when {
        shown == Shift.LOCK -> Shift.OFF
        again -> Shift.LOCK
        shown == Shift.ONCE -> Shift.OFF
        else -> Shift.ONCE
    }

    /**
     * A figure or the comma in a quantity ("2,5"): one comma, no leading zeros, at most three places — what
     * [com.buildplan.preview.costs.Quantity] can hold. Null keeps the text.
     */
    fun figure(text: CharSequence, from: Int, to: Int, key: Char, max: Int): TextChange? {
        val a = minOf(from, to)
        val b = maxOf(from, to)
        val typed = if (key == ',' && a == 0) "0," else key.toString()
        val change = insert(text, a, b, typed, max)?.takeIf { it.text == typed } ?: return null
        val next = change.on(text)
        val whole = next.substringBefore(',')
        return when {
            next.count { it == ',' || it == '.' } > 1 -> null
            next.length - next.indexOfAny(charArrayOf(',', '.')).let { if (it < 0) next.length else it + 1 } > 3 -> null
            whole.filter(Char::isDigit).length > MAX_WHOLE_FIGURES -> null
            // "0" then "5" is five, not "05".
            text.toString() == "0" && key.isDigit() -> TextChange(0, 1, typed)
            else -> change
        }
    }

    /**
     * What a paste or a hardware keyboard put into a field, made to fit: of the piece just put in at
     * [from]..[to], the last [over] characters go, so the text that was there before is never lost.
     */
    fun overflow(text: CharSequence, from: Int, to: Int, over: Int): IntRange? {
        if (over <= 0) return null
        var start = (to - over).coerceAtLeast(from)
        if (start > from && text[start - 1].isHighSurrogate()) start--
        return start until to
    }

    private const val OPENERS = "\"'„”«»([{"
    private const val MAX_WHOLE_FIGURES = 12
    private val ABBREVIATIONS = setOf("szt", "ok", "np", "m", "tys", "mln", "zł", "opak", "kpl", "nr", "ul", "al", "os", "pl", "tzn", "tzw", "wg", "dł", "szer", "wys", "gr", "śr", "min", "maks", "rob", "mat", "bud", "poz", "kat", "p", "j", "r")
}
