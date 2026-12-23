package com.buildplan.preview.presentation

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Snow on what is too narrow for a plan grid: handrails, fence rails, the caps of posts, the top slat of a gate. Each
 * narrow face that looks up is read from the triangles as a strip — its middle line and its width — and carries a loaf
 * of snow of its own, wider than the strip and rounded at both ends. A strip straight under another gets none.
 */
internal class SnowRails {
    /** A strip from a to b, [half] to each side. */
    private class Strip(val ax: Double, val ay: Double, val az: Double, val bx: Double, val by: Double, val bz: Double, val half: Double, val owner: Int) {
        val length = hypot(bx - ax, bz - az)
        val dx = (bx - ax) / length; val dz = (bz - az) / length
        fun y(s: Double) = ay + (by - ay) * s / length
        fun covers(x: Double, z: Double): Boolean {
            val s = (x - ax) * dx + (z - az) * dz
            return s > -0.01 && s < length + 0.01 && abs((x - ax) * -dz + (z - az) * dx) < half + 0.01
        }
    }

    private val strips = ArrayList<Strip>()
    val count get() = strips.size

    /** The strips among the faces of a triangle soup that look up. */
    fun find(p: FloatArray, first: Int, count: Int, owner: Int) {
        // Faces that share a corner are one face.
        val corners = HashMap<Long, Int>()
        val parent = ArrayList<Int>()
        fun root(a: Int): Int { var r = a; while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }; return r }
        fun corner(v: Int): Int {
            fun q(f: Float) = Math.round(f * 500f).toLong() and 0x1fffff
            return corners.getOrPut(q(p[v * 3]) shl 42 or (q(p[v * 3 + 1]) shl 21) or q(p[v * 3 + 2])) { parent += parent.size; parent.size - 1 }
        }
        val faces = ArrayList<IntArray>()
        for (v in first until first + count - 2 step 3) {
            val i = v * 3
            val ux = p[i + 3] - p[i]; val uy = p[i + 4] - p[i + 1]; val uz = p[i + 5] - p[i + 2]
            val vx = p[i + 6] - p[i]; val vy = p[i + 7] - p[i + 1]; val vz = p[i + 8] - p[i + 2]
            val gx = uy * vz - uz * vy; val gy = uz * vx - ux * vz; val gz = ux * vy - uy * vx
            if (gy < 0.7f * sqrt(gx * gx + gy * gy + gz * gz) || gy < 1e-7f) continue
            val a = corner(v); val b = corner(v + 1); val c = corner(v + 2)
            parent[root(a)] = root(b); parent[root(c)] = root(b)
            faces += intArrayOf(v, a)
        }
        for ((_, group) in faces.groupBy { root(it[1]) }) {
            if (strip(p, group.map { it[0] }, owner) || group.size < 3) continue
            // A rail that runs round a corner is one face but several strips: two triangles side by side each. Where its
            // ends are mitred the edge they share need not be the longest.
            val left = group.map { it[0] }.toMutableList()
            fun ends(v: Int) = setOf(corner(v), corner(v + 1), corner(v + 2))
            while (left.isNotEmpty()) {
                val a = left.removeAt(left.lastIndex)
                val own = ends(a)
                left.filter { q -> ends(q).count { it in own } == 2 }.sortedByDescending { q -> length(p, a, own.intersect(ends(q))) { corner(it) } }
                    .firstOrNull { q -> strip(p, listOf(a, q), owner) }?.let { left.remove(it) }
            }
        }
    }

    /** How long the edge is that two triangles share, by the corners it runs between. */
    private inline fun length(p: FloatArray, a: Int, shared: Set<Int>, corner: (Int) -> Int): Float {
        val (i, j) = (a..a + 2).filter { corner(it) in shared }.takeIf { it.size == 2 } ?: return 0f
        return hypot(p[i * 3] - p[j * 3], p[i * 3 + 2] - p[j * 3 + 2])
    }

    /** The triangles [group] as one straight narrow strip; false when they are none. */
    private fun strip(p: FloatArray, group: List<Int>, owner: Int): Boolean {
        val points = group.flatMap { v -> listOf(v, v + 1, v + 2) }
        var best = 0.0; var dx = 1.0; var dz = 0.0
        for (v in group) for (e in 0..2) {
            val a = (v + e) * 3; val b = (v + (e + 1) % 3) * 3
            val ex = (p[b] - p[a]).toDouble(); val ez = (p[b + 2] - p[a + 2]).toDouble()
            val l = hypot(ex, ez)
            // A little longer than the best, or the diagonal of a square would lead.
            if (l > best * 1.5 + 1e-6) { best = l; dx = ex / l; dz = ez / l }
        }
        if (best < LEAST) return false
        // The diagonal of a long strip leans by its width: straightened to the edge beside it.
        for (v in group) for (e in 0..2) {
            val a = (v + e) * 3; val b = (v + (e + 1) % 3) * 3
            val ex = (p[b] - p[a]).toDouble(); val ez = (p[b + 2] - p[a + 2]).toDouble(); val l = hypot(ex, ez)
            if (l < best * 0.6) continue
            val spread = points.maxOf { p[it * 3] * -ez / l + p[it * 3 + 2] * ex / l } - points.minOf { p[it * 3] * -ez / l + p[it * 3 + 2] * ex / l }
            val now = points.maxOf { p[it * 3] * -dz + p[it * 3 + 2] * dx } - points.minOf { p[it * 3] * -dz + p[it * 3 + 2] * dx }
            if (spread < now - 1e-6) { dx = ex / l; dz = ez / l }
        }
        fun along(v: Int) = p[v * 3] * dx + p[v * 3 + 2] * dz
        fun across(v: Int) = p[v * 3] * -dz + p[v * 3 + 2] * dx
        val s0 = points.minOf(::along); val s1 = points.maxOf(::along); val t0 = points.minOf(::across); val t1 = points.maxOf(::across)
        val wide = t1 - t0
        if (wide < NARROWEST || wide > WIDEST || s1 - s0 < LEAST || s1 - s0 < wide * 0.6) return false
        val y0 = points.filter { along(it) < s0 + 0.01 }.maxOf { p[it * 3 + 1] }.toDouble()
        val y1 = points.filter { along(it) > s1 - 0.01 }.maxOf { p[it * 3 + 1] }.toDouble()
        val m = (t0 + t1) / 2
        strips += Strip(dx * s0 - dz * m, y0, dz * s0 + dx * m, dx * s1 - dz * m, y1, dz * s1 + dx * m, wide / 2, owner)
        return true
    }

    /** Loaves on every strip the sky sees; [above]: the highest thing over a place, rails aside. */
    fun lay(out: SnowSheet, above: (Double, Double) -> Float) {
        val near = HashMap<Long, ArrayList<Strip>>()
        fun key(x: Double, z: Double) = Math.floor(x).toLong() shl 32 or (Math.floor(z).toLong() and 0xffffffffL)
        for (r in strips) {
            val n = ceil(r.length / 0.5).toInt()
            for (q in 0..n) near.getOrPut(key(r.ax + r.dx * r.length * q / n, r.az + r.dz * r.length * q / n)) { ArrayList(4) }.let { if (it.lastOrNull() !== r) it += r }
        }
        for (r in strips) {
            val n = ceil(r.length / 0.12).toInt().coerceAtLeast(1)
            fun seen(q: Int): Boolean {
                val s = r.length * (q + 0.5) / n
                val x = r.ax + r.dx * s; val z = r.az + r.dz * s; val y = r.y(s)
                return above(x, z) < y + 0.05 && near[key(x, z)].orEmpty().none { it !== r && it.covers(x, z) && it.y(((x - it.ax) * it.dx + (z - it.az) * it.dz).coerceIn(0.0, it.length)) > y + 0.012 }
            }
            var q = 0
            while (q < n) {
                if (!seen(q)) { q++; continue }
                val from = q
                while (q < n && seen(q)) q++
                loaf(out, r, r.length * from / n, r.length * q / n)
            }
        }
    }

    private fun loaf(out: SnowSheet, r: Strip, from: Double, to: Double) {
        val length = to - from
        val end = min(0.05, length * 0.28)
        val inner = max(1, ceil((length - 2 * end) / 0.31).toInt())
        val stops = ArrayList<DoubleArray>()
        stops += doubleArrayOf(from, 0.10, -0.19); stops += doubleArrayOf(from, 0.55, -0.12); stops += doubleArrayOf(from + end, 0.90, 0.0)
        for (q in 1 until inner) stops += doubleArrayOf(from + end + (length - 2 * end) * q / inner, 1.0, 0.0)
        stops += doubleArrayOf(to - end, 0.90, 0.0); stops += doubleArrayOf(to, 0.55, 0.12); stops += doubleArrayOf(to, 0.10, 0.19)
        val cap = 0.045 + 1.25 * r.half * 2
        val k = SECTION.size
        var last = -1
        for ((s, high, push) in stops) {
            val x = r.ax + r.dx * s; val z = r.az + r.dz * s; val y = r.y(s)
            val lump = 1 + 0.16 * SnowNoise.at(x / 0.42 + y, z / 0.42, 11) + 0.10 * SnowNoise.at(x / 0.15, z / 0.15 + y, 12)
            var row = -1
            for ((side, away, rise, turn, light) in SECTION) {
                val u = side * r.half; val o = away * (0.9 + 0.35 * (lump - 1))
                val ex = push / 0.19
                val v = out.vertex(x - r.dz * u, y, z + r.dx * u, -r.dz * turn + r.dx * ex * 0.9, (1 - abs(turn) * 0.62).coerceAtLeast(0.12) * (1 - abs(ex) * 0.45), r.dx * turn + r.dz * ex * 0.9,
                    -r.dz * o + r.dx * push, 0.0, r.dx * o + r.dz * push, if (rise > 0) rise * high * lump else rise, cap, light)
                if (row < 0) row = v
            }
            if (last >= 0) for (q in 0 until k - 1) {
                val a = last + q; val b = row + q
                out.triangle(a, a + 1, b + 1, r.owner); out.triangle(a, b + 1, b, r.owner)
            } else for (q in 1 until k - 1) out.triangle(row, row + q + 1, row + q, r.owner)
            last = row
        }
        for (q in 1 until k - 1) out.triangle(last, last + q, last + q + 1, r.owner)
    }

    companion object {
        private const val NARROWEST = 0.026
        const val WIDEST = 0.155
        private const val LEAST = 0.05

        /** Across a loaf, from one side under and over to the other: the place on the strip, how far it leans out and how high it stands for a metre of depth, where it looks, light. */
        private val SECTION = arrayOf(
            doubleArrayOf(-1.0, -0.03, -0.12, -1.2, 0.5), doubleArrayOf(-1.0, -0.22, 0.20, -1.45, 0.82), doubleArrayOf(-0.97, -0.19, 0.58, -1.15, 0.95), doubleArrayOf(-0.62, -0.08, 0.90, -0.55, 1.0),
            doubleArrayOf(0.0, 0.0, 1.03, 0.0, 1.0),
            doubleArrayOf(0.62, 0.08, 0.90, 0.55, 1.0), doubleArrayOf(0.97, 0.19, 0.58, 1.15, 0.95), doubleArrayOf(1.0, 0.22, 0.20, 1.45, 0.82), doubleArrayOf(1.0, 0.03, -0.12, 1.2, 0.5))
    }
}
