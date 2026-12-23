package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.*

/**
 * A measure the owner has typed from a survey map: the way between two corners, a side or a diagonal, or the angle at
 * one. It holds until something else is done to the fence that breaks it.
 */
internal sealed interface PlotMeasure {
    data class Span(val a: Int, val b: Int, val metres: Double) : PlotMeasure
    data class Angle(val at: Int, val degrees: Double) : PlotMeasure
}

/**
 * Typed measures. One by one, in any order, they lead to the shape on the map: each new one is met without breaking the
 * ones before it. While nothing stands against it, a side's far corner moves along the side and an angle turns the side
 * that follows; when other measures hold these, the corners still free give way.
 */
internal object PlotMeasures {
    /** The corners of [p] with [new] met and all of [old] kept, or null where they cannot all be true. The plot may have moved as a whole. */
    fun meet(p: Plot, old: List<PlotMeasure>, new: PlotMeasure): List<Vec3>? {
        val kept = old.filterNot { same(it, new) }
        val c = p.corners
        val simple = when (new) {
            is PlotMeasure.Span -> {
                val (a, b) = new.a to new.b
                if ((a + 1) % c.size == b) c.toMutableList().also { it[b] = c[a] + (c[b] - c[a]).normalized() * new.metres } else null
            }
            is PlotMeasure.Angle -> {
                val i = new.at; val j = (i + 1) % c.size
                val before = (p.corner(i - 1) - c[i]).normalized()
                // The angle inside the plot opens from the following side to the one before.
                val t = -Math.toRadians(new.degrees)
                val way = Vec3(before.x * cos(t) - before.z * sin(t), 0.0, before.x * sin(t) + before.z * cos(t))
                c.toMutableList().also { it[j] = c[i] + way * (c[j] - c[i]).length }
            }
        }
        if (simple != null && kept.all { abs(off(simple, it)) < 0.002 }) return simple
        // By small steps from where it is, so that no corner jumps to the wrong side of its neighbours.
        val from = when (new) { is PlotMeasure.Span -> (c[new.a] - c[new.b]).length; is PlotMeasure.Angle -> p.angle(new.at) }
        var x = c
        for (k in 1..STEPS) {
            val f = k.toDouble() / STEPS
            val now = when (new) {
                is PlotMeasure.Span -> new.copy(metres = from + (new.metres - from) * f)
                is PlotMeasure.Angle -> new.copy(degrees = from + (new.degrees - from) * f)
            }
            x = settle(x, kept + now) ?: return null
        }
        return x.takeIf { r -> (kept + new).all { abs(off(r, it)) < SLACK } }
    }

    /** The measures of [all] still true of [p], a centimetre's rounding allowed. */
    fun holding(p: Plot, all: List<PlotMeasure>) = if (p.round) emptyList() else all.filter { m ->
        when (m) { is PlotMeasure.Span -> max(m.a, m.b) < p.corners.size; is PlotMeasure.Angle -> m.at < p.corners.size } && abs(off(p.corners, m)) < SLACK
    }

    /** What is left of them when corner [i] is put in ([by] = 1) or taken out (−1). */
    fun renumber(all: List<PlotMeasure>, i: Int, by: Int): List<PlotMeasure> {
        fun to(k: Int) = if (by > 0) (if (k >= i) k + 1 else k) else if (k == i) -1 else if (k > i) k - 1 else k
        return all.mapNotNull { m -> when (m) {
            is PlotMeasure.Span -> PlotMeasure.Span(to(m.a), to(m.b), m.metres).takeIf { it.a >= 0 && it.b >= 0 }
            is PlotMeasure.Angle -> PlotMeasure.Angle(to(m.at), m.degrees).takeIf { it.at >= 0 }
        } }
    }

    fun same(a: PlotMeasure, b: PlotMeasure) = when (a) {
        is PlotMeasure.Span -> b is PlotMeasure.Span && (a.a == b.a && a.b == b.b || a.a == b.b && a.b == b.a)
        is PlotMeasure.Angle -> b is PlotMeasure.Angle && a.at == b.at
    }

    fun encode(all: List<PlotMeasure>) = all.joinToString(";") { m -> when (m) {
        is PlotMeasure.Span -> "D,${m.a},${m.b},${m.metres}"
        is PlotMeasure.Angle -> "K,${m.at},${m.degrees}"
    } }

    /** The saved measures that are still true of [p]. */
    fun decode(text: String?, p: Plot): List<PlotMeasure> = holding(p, text.orEmpty().split(';').mapNotNull { t ->
        val f = t.split(',')
        val at = f.drop(1).dropLast(1).map { it.toIntOrNull()?.takeIf { k -> k >= 0 } ?: return@mapNotNull null }
        val v = f.last().toDoubleOrNull()?.takeIf(Double::isFinite) ?: return@mapNotNull null
        if (f[0] == "D" && at.size == 2 && at[0] != at[1]) PlotMeasure.Span(at[0], at[1], v) else if (f[0] == "K" && at.size == 1) PlotMeasure.Angle(at[0], v) else null
    })

    /** How far a measure is from the truth: metres, an angle as the metres it is off at ten metres' distance. */
    private fun off(c: List<Vec3>, m: PlotMeasure): Double = when (m) {
        is PlotMeasure.Span -> (c[m.a] - c[m.b]).length - m.metres
        is PlotMeasure.Angle -> {
            val a = c[(m.at - 1).mod(c.size)] - c[m.at]; val b = c[(m.at + 1) % c.size] - c[m.at]
            val t = atan2(b.x * a.z - b.z * a.x, a dot b) - Math.toRadians(m.degrees)
            atan2(sin(t), cos(t)) * 10
        }
    }

    /** Gauss and Newton: the smallest movement of the corners that makes every measure true. */
    private fun settle(start: List<Vec3>, all: List<PlotMeasure>): List<Vec3>? {
        val n = start.size * 2; val m = all.size
        // Corners held by few measures give way before those held by many.
        val ease = DoubleArray(start.size) { i -> 1.0 / (1 + all.count { it is PlotMeasure.Span && (it.a == i || it.b == i) || it is PlotMeasure.Angle && it.at == i }).let { it * it } }
        var x = start
        repeat(30) {
            val r = DoubleArray(m) { off(x, all[it]) }
            if (r.all { abs(it) < 1e-7 }) return x
            val j = Array(m) { DoubleArray(n) }
            for (q in 0 until m) for (i in touched(all[q], start.size)) for (axis in 0..1) {
                val d = if (axis == 0) Vec3(1e-6, 0.0, 0.0) else Vec3(0.0, 0.0, 1e-6)
                j[q][i * 2 + axis] = (off(x.toMutableList().also { it[i] = it[i] + d }, all[q]) - r[q]) / 1e-6
            }
            val g = Array(m) { a -> DoubleArray(m + 1) { b -> if (b == m) r[a] else (0 until n).sumOf { j[a][it] * j[b][it] * ease[it / 2] } + if (a == b) 1e-7 else 0.0 } }
            for (a in 0 until m) {
                val best = (a until m).maxBy { abs(g[it][a]) }
                val t = g[a]; g[a] = g[best]; g[best] = t
                if (abs(g[a][a]) < 1e-12) return null
                for (b in a + 1 until m) { val f = g[b][a] / g[a][a]; if (f != 0.0) for (k in a..m) g[b][k] -= f * g[a][k] }
            }
            val y = DoubleArray(m)
            for (a in m - 1 downTo 0) y[a] = (g[a][m] - (a + 1 until m).sumOf { g[a][it] * y[it] }) / g[a][a]
            val step = DoubleArray(n) { k -> -ease[k / 2] * (0 until m).sumOf { j[it][k] * y[it] } }
            val long = step.maxOf { abs(it) }
            if (!long.isFinite()) return null
            val s = min(1.0, 2.0 / max(long, 1e-9))
            x = x.mapIndexed { i, p -> Vec3(p.x + step[i * 2] * s, 0.0, p.z + step[i * 2 + 1] * s) }
        }
        return x
    }

    private fun touched(m: PlotMeasure, n: Int) = when (m) {
        is PlotMeasure.Span -> listOf(m.a, m.b)
        is PlotMeasure.Angle -> listOf((m.at - 1).mod(n), m.at, (m.at + 1) % n)
    }

    private const val STEPS = 12
    /** Lengths on a map are rounded to centimetres, and five of them never close exactly. */
    private const val SLACK = 0.021
}
