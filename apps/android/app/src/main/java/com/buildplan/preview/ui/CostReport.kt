package com.buildplan.preview.ui

import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.ui.edit.Ink
import com.buildplan.preview.ui.edit.Paper
import java.io.File

/** A picture of a receipt and its size in pixels. */
internal class ReportReceipt(val file: File, val width: Int, val height: Int)

/** One bill as the report prints it. */
internal class ReportRow(val day: String, val name: String, val detail: String, val note: String?, val kind: String, val amount: Money, val receipts: List<ReportReceipt>)

internal class ReportShare(val name: String, val amount: Money)

internal class ReportWords(
    val title: String,
    val house: String,
    /** "Stan na 29 grudnia 2026". */
    val asOf: String,
    /** "23 wydatki od 3 marca 2025 do 8 grudnia 2026"; what was chosen, if not everything. */
    val scope: List<String>,
    val total: String,
    val categories: String,
    val stages: String,
    val bills: String,
    val columns: List<String>,
    /** "Wydatek nr 12". */
    val receipt: (Int) -> String,
    val foot: String,
    val page: (Int, Int) -> String,
)

/**
 * The bills on paper, for a bank or for the owner's own reckoning: the sum and what it went on, every bill by its day,
 * and behind them the receipts, each under the number of its bill. Shapes and words only, like [com.buildplan.preview.ui.edit.PlanSheets]:
 * the tests read the very sheets the PDF is drawn from.
 */
internal class CostReport(
    private val words: ReportWords, private val total: Money, private val categories: List<ReportShare>, private val stages: List<ReportShare>,
    /** The oldest first: they are numbered as the building went. */
    private val rows: List<ReportRow>,
    private val measure: (String, Float, Boolean) -> Float,
) {
    private val pages = ArrayList<ArrayList<Ink>>()
    private var y = 0f
    private val page get() = pages.last()

    fun sheets(): List<Paper> {
        pages.clear()
        turn()
        head()
        if (categories.size > 1) shares(words.categories, categories)
        if (stages.size > 1) shares(words.stages, stages)
        bills()
        receipts()
        return pages.mapIndexed { i, inks -> Paper(WIDTH, HEIGHT, inks + foot(i + 1, pages.size)) }
    }

    private fun turn() { pages += ArrayList<Ink>(); y = TOP }

    private fun say(x: Float, text: String, size: Float, bold: Boolean = false, ink: Int = Ink.BLACK, align: Ink.Align = Ink.Align.LEFT, at: Float = y) { page += Ink.Words(x, at, text, size, bold, ink, align) }

    private fun rule(at: Float, ink: Int = PALE) { page += Ink.Shape(floatArrayOf(EDGE, at, WIDTH - EDGE, at), false, null, ink) }

    private fun foot(n: Int, of: Int): List<Ink> = listOf(
        Ink.Shape(floatArrayOf(EDGE, HEIGHT - 38, WIDTH - EDGE, HEIGHT - 38), false, null, PALE),
        Ink.Words(EDGE, HEIGHT - 26, words.foot, 7f, ink = GREY), Ink.Words(WIDTH - EDGE, HEIGHT - 26, words.page(n, of), 7f, ink = GREY, align = Ink.Align.RIGHT))

    private fun head() {
        y += 14; say(EDGE, words.title, 18f, bold = true)
        say(WIDTH - EDGE, words.asOf, 9f, ink = GREY, align = Ink.Align.RIGHT)
        y += 16
        for (l in lines(words.house, 11f, true, WIDTH - 2 * EDGE, 2)) { say(EDGE, l, 11f, bold = true); y += 14 }
        for (s in words.scope) for (l in lines(s, 9f, false, WIDTH - 2 * EDGE, 3)) { say(EDGE, l, 9f, ink = GREY); y += 12 }
        y += 6
        page += Ink.Shape(floatArrayOf(EDGE, y, WIDTH - EDGE, y, WIDTH - EDGE, y + 40, EDGE, y + 40), true, WASH, null)
        say(EDGE + 12, words.total, 11f, at = y + 24)
        say(WIDTH - EDGE - 12, MoneyText.format(total, alwaysMinor = true), 17f, bold = true, align = Ink.Align.RIGHT, at = y + 26)
        y += 62
    }

    private fun shares(title: String, list: List<ReportShare>) {
        if (y + 40 > BOTTOM) turn()
        say(EDGE, title, 11f, bold = true); y += 8
        rule(y); y += 13
        for (s in list) {
            if (y > BOTTOM) { turn(); y += 10 }
            say(EDGE, lines(s.name, 9f, false, 205f, 1).first(), 9f)
            val part = if (total.minorUnits > 0) (s.amount.minorUnits.toDouble() / total.minorUnits).toFloat().coerceIn(0f, 1f) else 0f
            page += Ink.Shape(floatArrayOf(BAR, y - 7, BAR + BAR_LONG, y - 7, BAR + BAR_LONG, y, BAR, y), true, WASH, null)
            if (part > 0) page += Ink.Shape(floatArrayOf(BAR, y - 7, BAR + BAR_LONG * part, y - 7, BAR + BAR_LONG * part, y, BAR, y), true, MARK, null)
            say(BAR + BAR_LONG + 34, "${percentOf(s.amount, total)} %", 8f, ink = GREY, align = Ink.Align.RIGHT)
            say(WIDTH - EDGE, MoneyText.format(s.amount, alwaysMinor = true), 9f, align = Ink.Align.RIGHT)
            y += 14
        }
        y += 14
    }

    private fun columns() {
        val c = words.columns
        say(EDGE, c[0], 7.5f, ink = GREY); say(DAY, c[1], 7.5f, ink = GREY); say(NAME, c[2], 7.5f, ink = GREY); say(KIND, c[3], 7.5f, ink = GREY)
        say(WIDTH - EDGE, c[4], 7.5f, ink = GREY, align = Ink.Align.RIGHT)
        y += 5; rule(y, GREY); y += 13
    }

    private fun bills() {
        if (y + 60 > BOTTOM) turn()
        say(EDGE, words.bills, 11f, bold = true); y += 16
        columns()
        for ((i, r) in rows.withIndex()) {
            val name = lines(r.name, 9f, true, KIND - NAME - 8, 2)
            val more = lines(r.detail, 7.5f, false, KIND - NAME - 8, 2) + (r.note?.let { lines(it, 7.5f, false, KIND - NAME - 8, 3) } ?: emptyList())
            val tall = name.size * 11f + more.size * 9.5f + 6
            // The sum never stands alone on a page: the last bill goes over with it.
            if (y + tall - 11 + (if (i == rows.lastIndex) 26 else 0) > BOTTOM) { turn(); y += 8; columns() }
            say(EDGE, "${i + 1}", 8f, ink = GREY); say(DAY, r.day, 8f); say(KIND, lines(r.kind, 8f, false, 72f, 1).first(), 8f)
            say(WIDTH - EDGE, MoneyText.format(r.amount, alwaysMinor = true), 9f, bold = true, align = Ink.Align.RIGHT)
            for (l in name) { say(NAME, l, 9f, bold = true); y += 11 }
            y -= 1
            for (l in more) { say(NAME, l, 7.5f, ink = GREY); y += 9.5f }
            rule(y - 3); y += 10
        }
        y += 4
        say(NAME, words.total, 10f, bold = true); say(WIDTH - EDGE, MoneyText.format(total, alwaysMinor = true), 10f, bold = true, align = Ink.Align.RIGHT)
        y += 20
    }

    /** Two side by side on a page, as large as they go: what is small on a receipt must still be read. */
    private fun receipts() {
        val all = rows.flatMapIndexed { i, r -> r.receipts.map { (i + 1) to it } }
        for (pair in all.chunked(2)) {
            turn()
            for ((side, one) in pair.withIndex()) {
                val (number, r) = one
                val x = EDGE + side * (HALF + GAP)
                val row = rows[number - 1]
                say(x, words.receipt(number), 9f, bold = true, at = TOP + 8)
                say(x, lines("${row.name} · ${MoneyText.format(row.amount, alwaysMinor = true)}", 8f, false, HALF, 1).first(), 8f, ink = GREY, at = TOP + 20)
                val high = BOTTOM - TOP - 30
                val by = minOf(HALF / r.width, high / r.height)
                page += Ink.Picture(x, TOP + 30, r.width * by, r.height * by, r.file)
            }
        }
    }

    /** [text] in at most [most] lines of [wide]; what does not fit ends in "…". */
    private fun lines(text: String, size: Float, bold: Boolean, wide: Float, most: Int): List<String> {
        val out = ArrayList<String>()
        var line = ""
        fun fits(s: String) = measure(s, size, bold) <= wide
        val left = ArrayDeque(text.replace('\n', ' ').split(' ').filter { it.isNotEmpty() })
        while (left.isNotEmpty()) {
            val word = left.first()
            val next = if (line.isEmpty()) word else "$line $word"
            when {
                fits(next) -> { line = next; left.removeFirst() }
                // One word longer than the column is cut where the column ends.
                line.isEmpty() -> { val n = (word.length downTo 1).first { it == 1 || fits(word.take(it)) }; line = word.take(n); left[0] = word.drop(n); if (left[0].isEmpty()) left.removeFirst(); if (left.isNotEmpty()) { out += line; line = "" } }
                else -> { out += line; line = "" }
            }
            if (out.size == most) {
                var last = out.last()
                while (last.isNotEmpty() && !fits("$last…")) last = last.dropLast(1)
                out[most - 1] = "${last.trimEnd()}…"
                return out
            }
        }
        if (line.isNotEmpty()) out += line
        return out.ifEmpty { listOf("") }
    }

    companion object {
        /** A4, standing. */
        const val WIDTH = 595f
        const val HEIGHT = 842f
        private const val EDGE = 40f
        private const val TOP = 40f
        private const val BOTTOM = HEIGHT - 56
        private const val DAY = 62f
        private const val NAME = 122f
        private const val KIND = 400f
        private const val BAR = 255f
        private const val BAR_LONG = 170f
        private const val GAP = 15f
        private const val HALF = (WIDTH - 2 * EDGE - GAP) / 2
        private const val GREY = 0xFF5A636B.toInt()
        private const val PALE = 0xFFD5DADF.toInt()
        private const val WASH = 0xFFEFF3F5.toInt()
        private const val MARK = 0xFF2F9E82.toInt()
    }
}

/**
 * A photographed receipt made to look scanned: the paper white wherever the light fell, the print dark. The paper's
 * own brightness is read block by block and divided out. It is easier to read, and a white page packs to almost nothing.
 */
internal object ReceiptScan {
    /** [grey]: one brightness 0..255 for a pixel, row by row. */
    fun clean(grey: IntArray, width: Int, height: Int): IntArray {
        val cols = (width + BLOCK - 1) / BLOCK; val rows = (height + BLOCK - 1) / BLOCK
        val paper = FloatArray(cols * rows)
        val seen = IntArray(256)
        for (r in 0 until rows) for (c in 0 until cols) {
            seen.fill(0)
            var n = 0
            for (py in r * BLOCK until minOf(height, (r + 1) * BLOCK)) for (px in c * BLOCK until minOf(width, (c + 1) * BLOCK)) { seen[grey[py * width + px].coerceIn(0, 255)]++; n++ }
            // The light end of the block: the paper between the letters.
            var over = n / 10; var v = 255
            while (v > 0) { over -= seen[v]; if (over < 0) break; v-- }
            paper[r * cols + c] = v.toFloat()
        }
        // A block that is all print takes the paper of those around it.
        val wide = FloatArray(paper.size) { i ->
            val r = i / cols; val c = i % cols
            var top = 0f; var sum = 0f; var n = 0
            for (dr in -1..1) for (dc in -1..1) { val a = r + dr; val b = c + dc; if (a in 0 until rows && b in 0 until cols) { val p = paper[a * cols + b]; top = maxOf(top, p); sum += p; n++ } }
            (top + sum / n) / 2
        }
        return IntArray(grey.size) { i ->
            val fx = ((i % width) / BLOCK.toFloat() - 0.5f).coerceIn(0f, cols - 1f); val fy = ((i / width) / BLOCK.toFloat() - 0.5f).coerceIn(0f, rows - 1f)
            val c = fx.toInt(); val r = fy.toInt(); val tx = fx - c; val ty = fy - r
            val c1 = minOf(c + 1, cols - 1); val r1 = minOf(r + 1, rows - 1)
            val p = (wide[r * cols + c] * (1 - tx) + wide[r * cols + c1] * tx) * (1 - ty) + (wide[r1 * cols + c] * (1 - tx) + wide[r1 * cols + c1] * tx) * ty
            val v = grey[i] / maxOf(p, 24f)
            // Nearly paper is paper; the rest in sixteen steps.
            if (v >= WHITE) 255 else ((v / WHITE).coerceAtLeast(0f) * 15).toInt() * 17
        }
    }

    private const val BLOCK = 24
    private const val WHITE = 0.8f
}
