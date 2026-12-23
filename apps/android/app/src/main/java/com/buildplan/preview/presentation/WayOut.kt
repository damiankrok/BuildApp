package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.*

/**
 * A way from the house to an opening of the fence that is not straight ahead: out along one heading, in along another,
 * joined by arcs no tighter than a car (or a paved path) can follow. The shortest one that keeps clear of everything
 * [blocked] is taken; where the house is in between, it goes round the corners of [box]. In plan, y = 0.
 */
internal class WayOut(private val box: List<Vec3>, private val blocked: (Double, Double) -> Boolean) {
    /** The line of the way, a point every [STEP] metres on its arcs and only the ends of its straights; null where there is none. */
    fun find(from: Vec3, heading: Vec3, to: Vec3, facing: Vec3, radius: Double, last: Double): List<Vec3>? {
        val end = to - facing * last
        val h = atan2(heading.z, heading.x); val g = atan2(facing.z, facing.x)
        val found = ArrayList<Pair<Double, () -> List<Vec3>>>()
        for (lead in 0..LEADS) {
            val start = from + heading * (lead * 0.5)
            for (word in WORDS) join(start, h, end, g, radius, word)?.let { (long, make) -> found += (long + lead * 0.5) to { listOf(from) + make() + to } }
        }
        found.sortBy { it.first }
        val straight = from + heading * 0.6
        for ((_, make) in found) make().takeIf { clear(it, straight, heading) }?.let { return it }
        // Round the house: past one corner after another, the shorter way first.
        val rounds = ArrayList<List<Vec3>>()
        for (turn in intArrayOf(1, -1)) for (first in box.indices) for (many in 1..box.size) {
            var at = from; var way = h
            val line = arrayListOf(from)
            var whole = true
            fun go(p: Vec3, w: Double): Boolean {
                val leg = (0..LEADS).asSequence().flatMap { lead -> WORDS.asSequence().mapNotNull { word ->
                    if (at !== from && lead > 0) null
                    else join(at + Vec3(cos(way), 0.0, sin(way)) * (lead * 0.5), way, p, w, radius, word)?.let { (long, make) -> long + lead * 0.5 to make }
                } }.sortedBy { it.first }.take(12).map { it.second() }.firstOrNull { clear(listOf(at) + it, straight, heading) } ?: return false
                line += leg; at = p; way = w
                return true
            }
            for (k in 0 until many) {
                val i = (first + k * turn).mod(box.size)
                val c = box[i]
                val along = (box[(i + turn).mod(box.size)] - box[(i - turn).mod(box.size)])
                if (!go(c, atan2(along.z, along.x))) { whole = false; break }
            }
            if (whole && go(end, g)) rounds += line + to
        }
        return rounds.minByOrNull(::length)
    }

    /** Nothing in the way, from where the straight run out of the house is over. */
    private fun clear(line: List<Vec3>, start: Vec3, heading: Vec3): Boolean {
        for (i in 1 until line.size) {
            val a = line[i - 1]; val v = line[i] - a
            val n = ceil(v.length / STEP).toInt().coerceAtLeast(1)
            for (k in 1..n) {
                val p = a + v * (k.toDouble() / n)
                val ahead = (p - start) dot heading
                val aside = abs((p - start).x * heading.z - (p - start).z * heading.x)
                // The first straight metres belong to the door they lead out of.
                if ((ahead > OWN || aside > 0.05) && blocked(p.x, p.z)) return false
            }
        }
        return true
    }

    /** Arc, straight, arc: +1 turns from x to z. Its length and its line. */
    private fun join(a: Vec3, h: Double, b: Vec3, g: Double, r: Double, word: IntArray): Pair<Double, () -> List<Vec3>>? {
        val (s, t) = word
        fun middle(p: Vec3, w: Double, turn: Int) = Vec3(p.x - turn * r * sin(w), 0.0, p.z + turn * r * cos(w))
        val m = middle(a, h, s); val n = middle(b, g, t)
        val dx = n.x - m.x; val dz = n.z - m.z
        val d = hypot(dx, dz)
        val bearing = atan2(dz, dx)
        // The heading of the straight between the two circles.
        val way = if (s == t) (if (d < 1e-6) h else bearing) else {
            if (d < 2 * r) return null
            bearing + s * asin(2 * r / d)
        }
        val run = if (s == t) d else sqrt(d * d - 4 * r * r)
        val first = (s * (way - h)).mod(2 * PI).let { if (it > 2 * PI - 1e-6) 0.0 else it }
        val second = (t * (g - way)).mod(2 * PI).let { if (it > 2 * PI - 1e-6) 0.0 else it }
        // Nobody drives a loop to leave the house.
        if (first > PI * 1.05 || second > PI * 1.05) return null
        return (first + second) * r + run to {
            buildList {
                fun arc(c: Vec3, from: Double, turn: Int, sweep: Double) {
                    val k = ceil(sweep * r / STEP).toInt()
                    for (i in 0..k) (from + turn * sweep * (if (k == 0) 0.0 else i.toDouble() / k)).let { w -> add(Vec3(c.x + turn * r * sin(w), 0.0, c.z - turn * r * cos(w))) }
                }
                arc(m, h, s, first)
                arc(n, way, t, second)
            }
        }
    }

    companion object {
        const val STEP = 0.25
        private const val LEADS = 20
        /** How far out of its door a way may run along the walls beside it. */
        private const val OWN = 9.0
        private val WORDS = listOf(intArrayOf(1, 1), intArrayOf(-1, -1), intArrayOf(1, -1), intArrayOf(-1, 1))
        fun length(line: List<Vec3>) = (1 until line.size).sumOf { (line[it] - line[it - 1]).length }
    }
}
