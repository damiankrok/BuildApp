package com.buildplan.preview.ui

/** What a key of the built-in keyboard does. */
internal enum class KeyRole { LETTER, SIGN, UNIT, FIGURE, SHIFT, BACKSPACE, LAYER, SPACE, ENTER, DONE }

/** One key: [text] is what it types (or its name), [weight] its width in the row, [variants] what a long press offers. */
internal class PadKey(val role: KeyRole, val text: String, val weight: Float = 1f, val variants: List<String> = emptyList())

/** A row; [inset] is the empty width at each end, in the same units (its touch goes to the row's outer keys). */
internal class PadRow(val keys: List<PadKey>, val inset: Float = 0f)

/** A whole pad: always four rows, so one pad can turn into another in place. */
internal class PadBoard(val name: String, val rows: List<PadRow>) {
    val keys: List<PadKey> = rows.flatMap { it.keys }
}

/** The built-in keyboard's pads (1415): letters, signs with units, figures. */
internal object PadBoards {
    /** The Polish letters of the "programmer's" layout: a long press on the plain one offers them. */
    val DIACRITICS: Map<Char, List<String>> = mapOf(
        'a' to listOf("ą"), 'c' to listOf("ć"), 'e' to listOf("ę"), 'l' to listOf("ł"), 'n' to listOf("ń"),
        'o' to listOf("ó"), 's' to listOf("ś"), 'z' to listOf("ż", "ź"),
    )

    private fun letters(row: String) = row.map { PadKey(KeyRole.LETTER, it.toString(), variants = DIACRITICS[it].orEmpty()) }
    private fun signs(row: String) = row.map { PadKey(KeyRole.SIGN, it.toString()) }
    private fun foot(lines: Boolean, layer: String) = PadRow(buildList {
        add(PadKey(KeyRole.LAYER, layer, 1.4f))
        add(PadKey(KeyRole.SIGN, ","))
        add(PadKey(KeyRole.SPACE, " ", if (lines) 3.4f else 4.4f))
        add(PadKey(KeyRole.SIGN, "."))
        if (lines) add(PadKey(KeyRole.ENTER, "\n"))
        add(PadKey(KeyRole.DONE, "", 2.2f))
    })

    private fun letterBoard(lines: Boolean) = PadBoard("letters", listOf(
        PadRow(letters("qwertyuiop")),
        PadRow(letters("asdfghjkl"), inset = 0.5f),
        PadRow(listOf(PadKey(KeyRole.SHIFT, "", 1.5f)) + letters("zxcvbnm") + PadKey(KeyRole.BACKSPACE, "", 1.5f)),
        foot(lines, "123"),
    ))

    private fun signBoard(lines: Boolean) = PadBoard("signs", listOf(
        PadRow(signs("1234567890")),
        PadRow(signs("-/()%+×&:\"")),
        PadRow(listOf("m²", "m³", "cm", "mm", "kg", "szt.").map { PadKey(KeyRole.UNIT, it, 8.5f / 6f) } + PadKey(KeyRole.BACKSPACE, "", 1.5f)),
        foot(lines, "ABC"),
    ))

    val LETTERS = letterBoard(lines = false)
    val LETTERS_LINES = letterBoard(lines = true)
    val SIGNS = signBoard(lines = false)
    val SIGNS_LINES = signBoard(lines = true)

    /** The amount's pad as it has been since 1412: 1-2-3 on top, the comma, zero and backspace at the foot. */
    val FIGURES = PadBoard("figures", listOf("123", "456", "789").map { row -> PadRow(row.map { PadKey(KeyRole.FIGURE, it.toString()) }) } +
        PadRow(listOf(PadKey(KeyRole.FIGURE, ","), PadKey(KeyRole.FIGURE, "0"), PadKey(KeyRole.BACKSPACE, ""))))
}

/**
 * A [board] set into [width] × [height] pixels. Each key has the rectangle that is drawn and the cell that answers the
 * finger; the cells tile the whole pad, so no point of it is dead — a touch in a gap, at an edge or in a short row's
 * empty end belongs to the nearest key.
 */
internal class PadGrid(val board: PadBoard, val width: Float, val height: Float, side: Float, foot: Float, gapX: Float, gapY: Float) {
    val count = board.keys.size
    val left = FloatArray(count)
    val top = FloatArray(count)
    val right = FloatArray(count)
    val bottom = FloatArray(count)
    /** Where each key's cell ends on the right (the last of a row: the pad's edge). */
    private val cellEnd = FloatArray(count)
    private val rowStart = IntArray(board.rows.size + 1)
    private val rowHeight = (height - foot) / board.rows.size

    init {
        var i = 0
        board.rows.forEachIndexed { r, row ->
            rowStart[r] = i
            val unit = (width - 2 * side) / (row.keys.sumOf { it.weight.toDouble() }.toFloat() + 2 * row.inset)
            var x = side + row.inset * unit
            for (key in row.keys) {
                val w = key.weight * unit
                left[i] = x + gapX / 2
                right[i] = x + w - gapX / 2
                top[i] = r * rowHeight + gapY / 2
                bottom[i] = (r + 1) * rowHeight - gapY / 2
                x += w
                cellEnd[i] = x
                i++
            }
            cellEnd[i - 1] = Float.MAX_VALUE
        }
        rowStart[board.rows.size] = i
    }

    /** The key under a point of the pad; a point past its edges goes to the nearest key. */
    fun at(x: Float, y: Float): Int {
        val r = (y / rowHeight).toInt().coerceIn(0, board.rows.size - 1)
        var i = rowStart[r]
        while (x >= cellEnd[i] && i < rowStart[r + 1] - 1) i++
        return i
    }

    fun centerX(i: Int) = (left[i] + right[i]) / 2
    fun centerY(i: Int) = (top[i] + bottom[i]) / 2
}
