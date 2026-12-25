package com.buildplan.preview.presentation

import kotlin.math.max
import kotlin.math.min

/**
 * v1423: exact cutting of convex polygons in a plane, for the roof covering. A polygon is its corners, `x0, y0, x1, y1 …`,
 * counter-clockwise.
 */
internal object PlaneClip {

    fun area(p: DoubleArray): Double {
        var sum = 0.0
        val n = p.size / 2
        for (i in 0 until n) { val j = (i + 1) % n; sum += p[i * 2] * p[j * 2 + 1] - p[j * 2] * p[i * 2 + 1] }
        return sum / 2.0
    }

    fun counterClockwise(p: DoubleArray): DoubleArray {
        if (area(p) >= 0.0) return p
        val n = p.size / 2
        return DoubleArray(p.size) { p[(n - 1 - it / 2) * 2 + it % 2] }
    }

    /** Whether the boxes of [a] and [b] overlap: the cheap question before [intersect]. */
    fun overlap(a: DoubleArray, b: DoubleArray): Boolean {
        for (axis in 0..1) {
            var a0 = Double.POSITIVE_INFINITY; var a1 = Double.NEGATIVE_INFINITY
            for (i in axis until a.size step 2) { a0 = min(a0, a[i]); a1 = max(a1, a[i]) }
            var b0 = Double.POSITIVE_INFINITY; var b1 = Double.NEGATIVE_INFINITY
            for (i in axis until b.size step 2) { b0 = min(b0, b[i]); b1 = max(b1, b[i]) }
            if (a1 <= b0 + 1e-9 || b1 <= a0 + 1e-9) return false
        }
        return true
    }

    /** On or inside [p], within a micrometre. */
    fun contains(p: DoubleArray, x: Double, y: Double): Boolean {
        val n = p.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            val ex = p[j * 2] - p[i * 2]; val ey = p[j * 2 + 1] - p[i * 2 + 1]
            if (ex * (y - p[i * 2 + 1]) - ey * (x - p[i * 2]) < -1e-6 * (kotlin.math.abs(ex) + kotlin.math.abs(ey))) return false
        }
        return true
    }

    /** The part of [p] left of the line from (ax, ay) to (bx, by), or right of it. */
    private fun half(p: DoubleArray, ax: Double, ay: Double, bx: Double, by: Double, left: Boolean): DoubleArray {
        val n = p.size / 2
        val l = kotlin.math.hypot(bx - ax, by - ay)
        if (l < 1e-12) return p
        val k = (if (left) 1.0 else -1.0) / l
        fun side(i: Int) = ((bx - ax) * (p[i * 2 + 1] - ay) - (by - ay) * (p[i * 2] - ax)) * k
        val out = ArrayList<Double>(p.size + 4)
        for (i in 0 until n) {
            val j = (i + 1) % n
            val a = side(i); val b = side(j)
            if (a >= -EPS) { out.add(p[i * 2]); out.add(p[i * 2 + 1]) }
            if (a > EPS && b < -EPS || a < -EPS && b > EPS) {
                val f = a / (a - b)
                out.add(p[i * 2] + (p[j * 2] - p[i * 2]) * f); out.add(p[i * 2 + 1] + (p[j * 2 + 1] - p[i * 2 + 1]) * f)
            }
        }
        return if (out.size < 6) NONE else out.toDoubleArray()
    }

    /** What [p] and the convex [q] share; empty when nothing. */
    fun intersect(p: DoubleArray, q: DoubleArray): DoubleArray {
        var r = p
        val n = q.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            r = half(r, q[i * 2], q[i * 2 + 1], q[j * 2], q[j * 2 + 1], true)
            if (r.isEmpty()) return r
        }
        return r
    }

    /** [p] without the convex [q], as convex pieces; [p] itself when they share nothing. */
    fun subtract(p: DoubleArray, q: DoubleArray): List<DoubleArray> {
        if (!overlap(p, q) || area(intersect(p, q)) <= 1e-9) return listOf(p)
        val out = ArrayList<DoubleArray>()
        var rest = p
        val n = q.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            val outside = half(rest, q[i * 2], q[i * 2 + 1], q[j * 2], q[j * 2 + 1], false)
            if (outside.isNotEmpty() && area(outside) > 1e-9) out.add(outside)
            rest = half(rest, q[i * 2], q[i * 2 + 1], q[j * 2], q[j * 2 + 1], true)
            if (rest.isEmpty()) break
        }
        return out
    }

    private const val EPS = 1e-9
    private val NONE = DoubleArray(0)
}
