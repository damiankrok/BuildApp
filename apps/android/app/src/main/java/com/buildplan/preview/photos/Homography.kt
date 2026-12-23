package com.buildplan.preview.photos

import kotlin.math.abs
import kotlin.math.hypot

/** A point on a flat thing: a photo (fractions of its width and height) or a wall (metres, right and up). */
data class Spot(val x: Double, val y: Double) {
    val isFinite: Boolean get() = x.isFinite() && y.isFinite()
}

/** Nine numbers that take one flat picture onto another, straight lines staying straight. Row by row. */
class Homography(private val m: DoubleArray) {
    init { require(m.size == 9) }

    /** Null on the far side of the horizon: there the photo shows nothing of this wall. */
    fun map(p: Spot): Spot? {
        val w = m[6] * p.x + m[7] * p.y + m[8]
        if (w <= HORIZON) return null
        return Spot((m[0] * p.x + m[1] * p.y + m[2]) / w, (m[3] * p.x + m[4] * p.y + m[5]) / w).takeIf { it.isFinite }
    }

    fun inverse(): Homography? {
        val a = m[4] * m[8] - m[5] * m[7]
        val b = m[5] * m[6] - m[3] * m[8]
        val c = m[3] * m[7] - m[4] * m[6]
        val det = m[0] * a + m[1] * b + m[2] * c
        if (abs(det) < 1e-14) return null
        val inv = doubleArrayOf(
            a, m[2] * m[7] - m[1] * m[8], m[1] * m[5] - m[2] * m[4],
            b, m[0] * m[8] - m[2] * m[6], m[2] * m[3] - m[0] * m[5],
            c, m[1] * m[6] - m[0] * m[7], m[0] * m[4] - m[1] * m[3],
        )
        for (i in inv.indices) inv[i] /= det
        return Homography(inv)
    }

    fun values(): DoubleArray = m.copyOf()

    companion object {
        private const val HORIZON = 1e-7

        /** The one that takes the four points of [from] to the four of [to], in order; null when they do not fix one. */
        fun of(from: List<Spot>, to: List<Spot>): Homography? {
            if (from.size != 4 || to.size != 4 || (from + to).any { !it.isFinite }) return null
            val a = Array(8) { DoubleArray(9) }
            for (i in 0..3) {
                val (x, y) = from[i]
                val (u, v) = to[i]
                a[i * 2] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                a[i * 2 + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
            }
            val h = solve(a) ?: return null
            var m = DoubleArray(9) { if (it < 8) h[it] else 1.0 }
            // The four points themselves lie before the horizon, so the weight is positive there.
            val w = m[6] * from[0].x + m[7] * from[0].y + m[8]
            if (w < 0) m = DoubleArray(9) { -m[it] }
            if (from.any { m[6] * it.x + m[7] * it.y + m[8] <= HORIZON }) return null
            return Homography(m)
        }

        /** Gauss with the largest pivot; the last column is the right side. */
        private fun solve(a: Array<DoubleArray>): DoubleArray? {
            val n = a.size
            for (c in 0 until n) {
                val best = (c until n).maxBy { abs(a[it][c]) }
                if (abs(a[best][c]) < 1e-12) return null
                val t = a[c]; a[c] = a[best]; a[best] = t
                for (r in 0 until n) if (r != c) {
                    val k = a[r][c] / a[c][c]
                    if (k != 0.0) for (i in c..n) a[r][i] -= k * a[c][i]
                }
            }
            return DoubleArray(n) { a[it][n] / a[it][it] }.takeIf { x -> x.all { it.isFinite() } }
        }
    }
}

/** Why four marks cannot be measured with, said to the owner in plain words. */
enum class MarkProblem { CROSSED, TOO_SMALL, IN_LINE, OUTSIDE }

object Marks {
    /** Left top, right top, right bottom, left bottom. */
    const val COUNT = 4

    /** A side shorter than this share of the photo's long side cannot be aimed at. */
    private const val MIN_SIDE = 0.04
    private const val MIN_AREA = 0.006

    /** How bent every corner has to be: the sine of its angle. */
    private const val MIN_BEND = 0.10

    /** Marks may stand a little off the photo: a corner just outside the frame can still be guessed from its edges. */
    const val MARGIN = 0.25

    /** [aspect]: the photo's width over its height. */
    fun problem(corners: List<Spot>, aspect: Double): MarkProblem? {
        if (corners.size != COUNT || corners.any { !it.isFinite }) return MarkProblem.OUTSIDE
        if (corners.any { it.x < -MARGIN || it.y < -MARGIN || it.x > 1 + MARGIN || it.y > 1 + MARGIN }) return MarkProblem.OUTSIDE
        val p = corners.map { square(it, aspect) }
        val sides = List(COUNT) { i -> val a = p[i]; val b = p[(i + 1) % COUNT]; hypot(b.x - a.x, b.y - a.y) }
        val turns = List(COUNT) { i -> turn(p[(i + 3) % COUNT], p[i], p[(i + 1) % COUNT]) }
        val area = abs(List(COUNT) { i -> val a = p[i]; val b = p[(i + 1) % COUNT]; a.x * b.y - b.x * a.y }.sum()) / 2
        if (sides.any { it < MIN_SIDE }) return MarkProblem.TOO_SMALL
        // Down the photo is positive, so the marks in their order turn right at every corner.
        val bent = turns.mapIndexed { i, t -> t / (sides[(i + 3) % COUNT] * sides[i]) }
        if (bent.any { it <= -MIN_BEND } && bent.any { it >= MIN_BEND } || bent.all { it < 0 }) return MarkProblem.CROSSED
        if (bent.any { it < MIN_BEND }) return MarkProblem.IN_LINE
        if (area < MIN_AREA) return MarkProblem.TOO_SMALL
        return null
    }

    /** Fractions of a photo as if a unit were the same length both ways, its long side one. */
    fun square(p: Spot, aspect: Double): Spot = if (aspect >= 1) Spot(p.x, p.y / aspect) else Spot(p.x * aspect, p.y)

    private fun turn(a: Spot, b: Spot, c: Spot): Double = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)

    /** Where the marks stand before anyone has touched them. */
    val START: List<Spot> = listOf(Spot(0.12, 0.16), Spot(0.88, 0.16), Spot(0.88, 0.84), Spot(0.12, 0.84))

    fun clamp(p: Spot): Spot = Spot(p.x.coerceIn(-MARGIN / 2, 1 + MARGIN / 2), p.y.coerceIn(-MARGIN / 2, 1 + MARGIN / 2))
}
