package com.buildplan.preview.ui.edit

import com.buildplan.preview.edit.DrawnLevel
import com.buildplan.preview.edit.DrawnOpening
import com.buildplan.preview.edit.DrawnPlan
import com.buildplan.preview.edit.DrawnRoom
import com.buildplan.preview.scene.ModelFrame
import kotlin.math.abs
import kotlin.math.hypot

/** One thing drawn on a sheet of paper; points of 1/72 inch, from the upper left corner. */
internal sealed interface Ink {
    class Shape(val at: FloatArray, val closed: Boolean, val fill: Int?, val line: Int?, val wide: Float = 0.5f, val dashed: Boolean = false) : Ink
    /** [y]: the foot of the letters. [turn]: degrees, clockwise about the place. */
    class Words(val x: Float, val y: Float, val text: String, val size: Float, val bold: Boolean = false, val ink: Int = BLACK, val align: Align = Align.LEFT, val turn: Float = 0f) : Ink
    /** A photographed page, as if scanned. */
    class Picture(val x: Float, val y: Float, val width: Float, val height: Float, val file: java.io.File) : Ink
    enum class Align { LEFT, MIDDLE, RIGHT }
    companion object { const val BLACK = 0xFF14181C.toInt() }
}

internal class Paper(val width: Float, val height: Float, val inks: List<Ink>)

/** The words of the sheets that are not of the changes themselves. */
internal class SheetWords(
    val house: String,
    val date: String,
    /** "Skala 1:%d". */
    val scale: (Int) -> String,
    val rooms: String,
    val together: String,
    val old: String,
    val changes: String,
    val none: String,
    val checks: String,
    val foot: String,
    /** "Strona 1 z 4". */
    val page: (Int, Int) -> String,
)

/**
 * What the designer gets: each storey drawn to scale with its sizes, and the list of what was changed. Shapes only, with
 * no Android in them, so the PDF and the tests draw the very same sheets.
 */
internal class PlanSheets(
    private val plan: DrawnPlan, private val delivered: DrawnPlan?, private val rooms: Map<String, String>, private val storeys: Map<String, String>,
    private val words: SheetWords, private val sections: List<ChangeSection>, private val checks: List<String>, private val sums: List<String>,
    /** How wide a text comes out: (text, size, bold). */
    private val measure: (String, Float, Boolean) -> Float,
) {
    fun sheets(): List<Paper> {
        val drawn = plan.levels.filter { it.walls.isNotEmpty() || it.rooms.isNotEmpty() }
        val pages = drawn.map(::storey) + list()
        return pages.mapIndexed { i, inks -> Paper(WIDTH, HEIGHT, inks + foot(i + 1, pages.size)) }
    }

    private fun foot(n: Int, of: Int): List<Ink> {
        val y = HEIGHT - EDGE + 6
        return listOf(Ink.Shape(floatArrayOf(EDGE, y - 10, WIDTH - EDGE, y - 10), false, null, PALE),
            Ink.Words(EDGE, y, words.foot, 7f, ink = GREY), Ink.Words(WIDTH - EDGE, y, words.page(n, of), 7f, ink = GREY, align = Ink.Align.RIGHT))
    }

    private fun head(title: String, more: String): List<Ink> = listOf(
        Ink.Words(EDGE, EDGE + 12, title, 16f, bold = true), Ink.Words(EDGE, EDGE + 26, more, 9f, ink = GREY),
        Ink.Words(WIDTH - EDGE, EDGE + 12, words.date, 9f, ink = GREY, align = Ink.Align.RIGHT))

    // --------------------------------------------------------------------------------------------------------- a storey

    private fun storey(level: DrawnLevel): List<Ink> {
        val out = ArrayList<Ink>()
        val old = delivered?.levels?.firstOrNull { it.id == level.id }
        val marks = PlanMarks.of(level)
        val was = old?.let { PlanMarks.was(it, level) }.orEmpty()
        val xs = (marks + was).flatMap { m -> m.at.filterIndexed { i, _ -> i % 2 == 0 } }
        val ys = (marks + was).flatMap { m -> m.at.filterIndexed { i, _ -> i % 2 == 1 } }
        val x0 = xs.min(); val x1 = xs.max(); val y0 = ys.min(); val y1 = ys.max()
        val left = EDGE + 26; val top = EDGE + 58
        val wide = WIDTH - EDGE - ASIDE - left - 12; val high = HEIGHT - EDGE - 22 - top
        // The roundest scale the storey fits the sheet at.
        val scale = SCALES.firstOrNull { (x1 - x0) * PER_METRE / it <= wide && (y1 - y0) * PER_METRE / it <= high } ?: SCALES.last()
        val k = PER_METRE / scale
        val dx = left + (wide - (x1 - x0) * k) / 2 - x0 * k
        val dy = top + (high - (y1 - y0) * k) / 2 - y0 * k
        fun px(x: Double) = (x * k + dx).toFloat()
        fun py(y: Double) = (y * k + dy).toFloat()
        fun at(a: DoubleArray) = FloatArray(a.size) { if (it % 2 == 0) px(a[it]) else py(a[it]) }

        out += head("${words.house} – ${storeys[level.id] ?: level.name.orEmpty()}", words.scale(scale))
        for (m in marks) out += when (m.layer) {
            PlanLayer.WALL_OUT -> Ink.Shape(at(m.at), true, Ink.BLACK, null)
            PlanLayer.WALL_IN -> Ink.Shape(at(m.at), true, INNER, null)
            PlanLayer.HOLE -> Ink.Shape(at(m.at), true, WHITE, null)
            PlanLayer.OPENING, PlanLayer.LEAF -> Ink.Shape(at(m.at), m.closed, null, Ink.BLACK, 0.45f)
            PlanLayer.WALL_LOW, PlanLayer.CHIMNEY -> Ink.Shape(at(m.at), m.closed, null, INNER, 0.5f)
            PlanLayer.STAIR, PlanLayer.BESIDE -> Ink.Shape(at(m.at), m.closed, null, PALE, 0.4f)
            PlanLayer.WAS -> continue
        }
        for (m in was) out += Ink.Shape(at(m.at), true, null, OLD, 0.8f, dashed = true)
        for (o in level.openings) if (level.walls.firstOrNull { it.id == o.wallId }?.outside == true) size(o, ::px, ::py)?.let { out += it }
        for (r in level.rooms) out += label(r, k, px(r.at.x), py(ModelFrame.z(r.at.z)))
        level.bounds?.let { b ->
            val (l, r) = px(b.minX) to px(b.maxX)
            val (t, f) = py(ModelFrame.z(b.maxZ)) to py(ModelFrame.z(b.minZ))
            out += dimension(l, t - 26, r, t - 26, EditNumbers.say("LENGTH", b.maxX - b.minX), upright = false)
            out += dimension(l - 26, f, l - 26, t, EditNumbers.say("LENGTH", b.maxZ - b.minZ), upright = true)
        }
        aside(level, old, was.isNotEmpty(), out)
        return out
    }

    /** "120/150" at an outside window or door: how wide and how high in centimetres, and how high over the floor it begins. */
    private fun size(o: DrawnOpening, px: (Double) -> Float, py: (Double) -> Float): Ink? {
        val q = o.quads.firstOrNull()?.takeIf { it.size == 4 } ?: return null
        val a = floatArrayOf(px(q[0].x), py(ModelFrame.z(q[0].z)), px(q[1].x), py(ModelFrame.z(q[1].z)), px(q[3].x), py(ModelFrame.z(q[3].z)))
        val nx = a[0] - a[4]; val ny = a[1] - a[5]
        val n = hypot(nx, ny).takeIf { it > 1e-3f } ?: return null
        val upright = abs(a[3] - a[1]) > abs(a[2] - a[0])
        val text = "${cm(o.width)}/${cm(o.height)}" + if (o.sill > 0.15) " hp ${cm(o.sill)}" else ""
        val out = if (upright) (if (nx < 0) 4f else 9f) else (if (ny < 0) 4f else 9f)
        val x = (a[0] + a[2]) / 2 + nx / n * out
        val y = (a[1] + a[3]) / 2 + ny / n * out
        return Ink.Words(x, y, text, 5.6f, ink = GREY, align = Ink.Align.MIDDLE, turn = if (upright) -90f else 0f)
    }

    private fun label(r: DrawnRoom, k: Double, x: Float, y: Float): List<Ink> {
        val w = ((r.polygon.maxOf { it.x } - r.polygon.minOf { it.x }) * k).toFloat()
        val h = ((r.polygon.maxOf { it.z } - r.polygon.minOf { it.z }) * k).toFloat()
        val lines = ArrayList<Ink.Words>()
        fun fit(text: String, size: Float, bold: Boolean, ink: Int) {
            var s = size
            while (s > 4.6f && measure(text, s, bold) > w * 0.92f) s -= 0.4f
            if (measure(text, s, bold) <= w * 0.96f) lines += Ink.Words(x, 0f, text, s, bold, ink, Ink.Align.MIDDLE)
        }
        rooms[r.id]?.let { fit(it, 7.5f, true, Ink.BLACK) }
        fit(EditNumbers.say("AREA", r.area), 7.5f, false, Ink.BLACK)
        val a = r.polygon.maxOf { it.x } - r.polygon.minOf { it.x }
        val b = r.polygon.maxOf { it.z } - r.polygon.minOf { it.z }
        // Only a plain rectangle has one width and one depth.
        if (r.area > 0.985 * a * b) fit("${EditNumbers.digits(a, EditUnit.METRE)} × ${EditNumbers.digits(b, EditUnit.METRE)}", 6.2f, false, GREY)
        while (lines.size > 1 && lines.sumOf { it.size * 1.25 } > h) lines.removeAt(lines.size - 1)
        var at = y - (lines.sumOf { it.size * 1.25 } / 2).toFloat()
        return lines.map { l -> at += l.size * 1.25f; Ink.Words(l.x, at - l.size * 0.3f, l.text, l.size, l.bold, l.ink, l.align) }
    }

    private fun dimension(ax: Float, ay: Float, bx: Float, by: Float, said: String, upright: Boolean): List<Ink> {
        val t = 2.5f
        val mx = (ax + bx) / 2; val my = (ay + by) / 2
        return listOf(Ink.Shape(floatArrayOf(ax, ay, bx, by), false, null, GREY, 0.4f),
            Ink.Shape(floatArrayOf(ax - t, ay + t, ax + t, ay - t), false, null, Ink.BLACK, 0.8f), Ink.Shape(floatArrayOf(bx - t, by + t, bx + t, by - t), false, null, Ink.BLACK, 0.8f),
            if (upright) Ink.Words(mx - 3, my, said, 8f, align = Ink.Align.MIDDLE, turn = -90f) else Ink.Words(mx, my - 3, said, 8f, align = Ink.Align.MIDDLE))
    }

    /** The rooms of the storey as a table, and what the dashed line is. */
    private fun aside(level: DrawnLevel, old: DrawnLevel?, was: Boolean, out: MutableList<Ink>) {
        val x = WIDTH - EDGE - ASIDE + 12
        val r = WIDTH - EDGE
        var y = EDGE + 62
        if (level.rooms.isNotEmpty()) {
            out += Ink.Words(x, y, words.rooms, 9f, bold = true)
            y += 6
            val shown = level.rooms.sortedByDescending { it.area }
            for (room in shown) {
                y += 13
                val before = old?.rooms?.firstOrNull { it.id == room.id }?.area
                val now = EditNumbers.say("AREA", room.area)
                val area = if (before != null && abs(before - room.area) >= 0.05) "${EditNumbers.digits(before, EditUnit.SQUARE)} → $now" else now
                val most = r - x - measure(area, 8f, false) - 6
                out += Ink.Words(x, y, short(rooms[room.id] ?: "–", 8f, most), 8f)
                out += Ink.Words(r, y, area, 8f, align = Ink.Align.RIGHT, ink = if (area == now) Ink.BLACK else OLD)
                out += Ink.Shape(floatArrayOf(x, y + 3.5f, r, y + 3.5f), false, null, PALE, 0.3f)
            }
            y += 14
            out += Ink.Words(x, y, words.together, 8f, bold = true)
            out += Ink.Words(r, y, EditNumbers.say("AREA", level.area), 8f, bold = true, align = Ink.Align.RIGHT)
            y += 14
        }
        if (was) {
            y += 8
            out += Ink.Shape(floatArrayOf(x, y - 3, x + 22, y - 3), false, null, OLD, 0.9f, dashed = true)
            out += Ink.Words(x + 28, y, words.old, 8f, ink = GREY)
        }
    }

    // -------------------------------------------------------------------------------------------------------- the list

    private fun list(): List<List<Ink>> {
        val pages = ArrayList<MutableList<Ink>>()
        var y = 0f
        fun turn() { pages += ArrayList(head("${words.house} – ${words.changes}", sums.joinToString("  ·  "))); y = EDGE + 54 }
        fun room(need: Float) { if (y + need > HEIGHT - EDGE - 14) turn() }
        fun para(text: String, size: Float, bold: Boolean, ink: Int, x: Float) {
            for (l in wrapped(text, size, bold, WIDTH - EDGE - x)) { room(size * 1.4f); pages.last() += Ink.Words(x, y, l, size, bold, ink); y += size * 1.4f }
        }
        turn()
        if (sections.isEmpty()) para(words.none, 10f, false, Ink.BLACK, EDGE)
        if (checks.isNotEmpty()) {
            para(words.checks, 11f, true, Ink.BLACK, EDGE)
            y += 2
            for (c in checks) para("•  $c", 9.5f, false, Ink.BLACK, EDGE + 6)
            y += 10
        }
        for (s in sections) {
            room(44f)
            para(s.title, 11f, true, Ink.BLACK, EDGE)
            y += 2
            for (l in s.lines) {
                room(26f)
                para(l.title, 9.5f, false, Ink.BLACK, EDGE + 6)
                if (l.more.isNotEmpty()) para(l.more, 8.5f, false, GREY, EDGE + 6)
                y += 4
            }
            y += 8
        }
        return pages
    }

    private fun wrapped(text: String, size: Float, bold: Boolean, wide: Float): List<String> {
        val out = ArrayList<String>()
        var line = ""
        for (w in text.split(' ')) {
            val next = if (line.isEmpty()) w else "$line $w"
            if (line.isNotEmpty() && measure(next, size, bold) > wide) { out += line; line = w } else line = next
        }
        return out + line
    }

    private fun short(text: String, size: Float, wide: Float): String {
        if (measure(text, size, false) <= wide) return text
        var n = text.length
        while (n > 1 && measure(text.take(n).trimEnd() + "…", size, false) > wide) n--
        return text.take(n).trimEnd() + "…"
    }

    private fun cm(v: Double) = Math.round(v * 100).toString()

    companion object {
        const val WIDTH = 842f
        const val HEIGHT = 595f
        private const val EDGE = 34f
        private const val ASIDE = 190f
        private const val PER_METRE = 72 / 0.0254
        private val SCALES = listOf(50, 75, 100, 125, 150, 200, 250, 500)
        const val WHITE = 0xFFFFFFFF.toInt()
        private const val INNER = 0xFF555C64.toInt()
        private const val GREY = 0xFF5F6770.toInt()
        private const val PALE = 0xFFB4BAC1.toInt()
        private const val OLD = 0xFFC2570C.toInt()
    }
}
