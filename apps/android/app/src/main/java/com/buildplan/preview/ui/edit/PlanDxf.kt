package com.buildplan.preview.ui.edit

import com.buildplan.preview.edit.DrawnLevel
import com.buildplan.preview.edit.DrawnPlan
import java.util.Locale

/**
 * The plans as a drawing file for the designer's own program: DXF of the kind every one of them opens (R12), one unit a
 * metre, the storeys beside each other, each kind of thing on its layer.
 */
internal object PlanDxf {
    fun of(plan: DrawnPlan, delivered: DrawnPlan?, rooms: Map<String, String>, storeys: Map<String, String>, note: String): String {
        val b = StringBuilder()
        fun put(code: Int, value: Any) { b.append(code).append('\n').append(if (value is Double) String.format(Locale.ROOT, "%.4f", value) else value).append('\n') }
        put(0, "SECTION"); put(2, "HEADER"); put(9, "\$ACADVER"); put(1, "AC1009"); put(0, "ENDSEC")
        put(0, "SECTION"); put(2, "TABLES")
        put(0, "TABLE"); put(2, "LTYPE"); put(70, 2)
        put(0, "LTYPE"); put(2, "CONTINUOUS"); put(70, 0); put(3, "Solid"); put(72, 65); put(73, 0); put(40, 0.0)
        put(0, "LTYPE"); put(2, "DASHED"); put(70, 0); put(3, "- - -"); put(72, 65); put(73, 2); put(40, 0.3); put(49, 0.2); put(49, -0.1)
        put(0, "ENDTAB")
        put(0, "TABLE"); put(2, "LAYER"); put(70, Layer.entries.size)
        for (l in Layer.entries) { put(0, "LAYER"); put(2, l.name); put(70, 0); put(62, l.colour); put(6, if (l == Layer.BYLO) "DASHED" else "CONTINUOUS") }
        put(0, "ENDTAB"); put(0, "ENDSEC")
        put(0, "SECTION"); put(2, "ENTITIES")

        fun shape(layer: Layer, at: DoubleArray, closed: Boolean, dx: Double) {
            put(0, "POLYLINE"); put(8, layer.name); put(66, 1); put(10, 0.0); put(20, 0.0); put(30, 0.0); put(70, if (closed) 1 else 0)
            for (i in 0 until at.size / 2) { put(0, "VERTEX"); put(8, layer.name); put(10, at[2 * i] + dx); put(20, -at[2 * i + 1]); put(30, 0.0) }
            put(0, "SEQEND"); put(8, layer.name)
        }
        fun text(layer: Layer, x: Double, y: Double, high: Double, words: String, middle: Boolean) {
            put(0, "TEXT"); put(8, layer.name); put(10, x); put(20, y); put(30, 0.0); put(40, high); put(1, plain(words))
            if (middle) { put(72, 1); put(11, x); put(21, y); put(31, 0.0) }
        }
        var dx = 0.0
        for (level in plan.levels.filter { it.walls.isNotEmpty() || it.rooms.isNotEmpty() }) {
            val all = PlanMarks.of(level)
            val xs = all.flatMap { m -> m.at.filterIndexed { i, _ -> i % 2 == 0 } }
            val top = all.maxOf { m -> m.at.filterIndexed { i, _ -> i % 2 == 1 }.maxOf { -it } }
            dx -= xs.min()
            for (m in all) when (m.layer) {
                PlanLayer.WALL_OUT, PlanLayer.WALL_IN -> for (p in pieces(level, m)) shape(if (m.layer == PlanLayer.WALL_OUT) Layer.SCIANY_ZEWNETRZNE else Layer.SCIANY_WEWNETRZNE, p, true, dx)
                PlanLayer.WALL_LOW -> shape(Layer.SCIANY_NISKIE, m.at, true, dx)
                PlanLayer.OPENING, PlanLayer.LEAF -> shape(if (level.openings.firstOrNull { it.id == m.id }?.kind?.contains("WINDOW") == true) Layer.OKNA else Layer.DRZWI, m.at, m.closed, dx)
                PlanLayer.CHIMNEY -> shape(Layer.KOMINY, m.at, m.closed, dx)
                PlanLayer.STAIR -> shape(Layer.SCHODY, m.at, m.closed, dx)
                PlanLayer.BESIDE -> shape(Layer.TARASY, m.at, m.closed, dx)
                PlanLayer.HOLE, PlanLayer.WAS -> Unit
            }
            delivered?.levels?.firstOrNull { it.id == level.id }?.let { old -> for (m in PlanMarks.was(old, level)) shape(Layer.BYLO, m.at, true, dx) }
            for (r in level.rooms) {
                shape(Layer.POMIESZCZENIA, PlanMarks.flat(r.polygon), true, dx)
                for (h in r.holes) shape(Layer.POMIESZCZENIA, PlanMarks.flat(h), true, dx)
                rooms[r.id]?.let { text(Layer.OPISY, r.at.x + dx, r.at.z + 0.06, 0.18, it, true) }
                text(Layer.OPISY, r.at.x + dx, r.at.z - 0.2, 0.18, EditNumbers.say("AREA", r.area), true)
            }
            text(Layer.OPISY, xs.min() + dx, top + 0.9, 0.35, storeys[level.id] ?: level.name.orEmpty(), false)
            if (dx == -xs.min()) text(Layer.OPISY, xs.min() + dx, top + 1.6, 0.2, note, false)
            dx += xs.max() + BETWEEN_M
        }
        put(0, "ENDSEC"); put(0, "EOF")
        return b.toString()
    }

    /** The wall without its windows and doors: what stands between one and the next, as a draughtsman draws it. */
    private fun pieces(level: DrawnLevel, wall: PlanMark): List<DoubleArray> {
        val holes = level.openings.flatMap { it.quads }.filter { q -> q.size == 4 && FlatPick.inside(com.buildplan.preview.edit.DrawnPoint(q.sumOf { it.x } / 4, q.sumOf { it.z } / 4), level.walls.first { it.id == wall.id }.polygon) }.map(PlanMarks::flat)
        if (holes.isEmpty()) return listOf(wall.at)
        val h = holes[0]
        val long = Math.hypot(h[2] - h[0], h[3] - h[1])
        if (long < 1e-6) return listOf(wall.at)
        val ux = (h[2] - h[0]) / long; val uy = (h[3] - h[1]) / long
        fun along(x: Double, y: Double) = x * ux + y * uy
        val gaps = holes.map { q -> listOf(along(q[0], q[1]), along(q[2], q[3])).sorted() }.sortedBy { it[0] }
        val cuts = listOf(Double.NEGATIVE_INFINITY) + gaps.flatten() + Double.POSITIVE_INFINITY
        return (cuts.indices step 2).mapNotNull { i ->
            val (from, to) = cuts[i] to cuts[i + 1]
            if (to - from < 1e-6) null else cut(cut(wall.at, { x, y -> along(x, y) - from }), { x, y -> to - along(x, y) }).takeIf { it.size >= 6 }
        }
    }

    /** The part of a shape on the good side of a line. */
    private fun cut(p: DoubleArray, side: (Double, Double) -> Double): DoubleArray {
        val out = ArrayList<Double>()
        val n = p.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            val a = side(p[2 * i], p[2 * i + 1]); val b = side(p[2 * j], p[2 * j + 1])
            if (a >= 0) { out += p[2 * i]; out += p[2 * i + 1] }
            if (a.isFinite() && b.isFinite() && (a > 0 && b < 0 || a < 0 && b > 0)) { val t = a / (a - b); out += p[2 * i] + (p[2 * j] - p[2 * i]) * t; out += p[2 * i + 1] + (p[2 * j + 1] - p[2 * i + 1]) * t }
        }
        return out.toDoubleArray()
    }

    /** The old file knows no Polish letters: they go by their numbers, which today's programs read. */
    private fun plain(s: String): String = buildString { for (c in s) if (c.code in 32..126) append(c) else if (c == '\u00A0') append(' ') else append("\\U+").append(String.format(Locale.ROOT, "%04X", c.code)) }

    private enum class Layer(val colour: Int) { SCIANY_ZEWNETRZNE(7), SCIANY_WEWNETRZNE(8), SCIANY_NISKIE(9), OKNA(5), DRZWI(3), SCHODY(4), KOMINY(6), TARASY(9), POMIESZCZENIA(252), OPISY(7), BYLO(30) }

    private const val BETWEEN_M = 5.0
}
