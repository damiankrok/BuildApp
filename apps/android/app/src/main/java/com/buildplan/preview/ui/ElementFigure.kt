package com.buildplan.preview.ui

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * One element drawn flat, the way a draughtsman would: a wall from the front with its openings, a roof or a room from
 * above. Read off the element's own triangles along ITS OWN axes, so a wall at an angle has its true length and a
 * rooflight its true height up the slope — the world's box has neither.
 *
 * Metres, u to the right and v up the paper, the lower left corner at zero.
 */
internal class ElementFigure(
    /** Seen from above; otherwise from the front. */
    val plan: Boolean,
    val width: Double,
    val height: Double,
    /** Filled: 6 numbers a triangle. */
    val solid: FloatArray,
    val glass: FloatArray,
    /** Lines, 4 numbers each: the edge of the element, and what divides it (a ridge, a mullion, a tread). */
    val outline: FloatArray,
    val detail: FloatArray,
) {
    /** The drawing's paper: which way is right, which is up, and which way it is looked at from. */
    private class Paper(val u: Vec3, val v: Vec3, val n: Vec3)

    companion object {
        private val JOINERY = setOf("window", "door", "rooflight")
        private val FROM_ABOVE = setOf("room", "slab", "roof", "roofPlane", "terrace", "balcony", "platform", "stair", "roofOpening")
        private val HANDLES = setOf(GeometryPart.DOOR_HANDLE, GeometryPart.WINDOW_HANDLE, GeometryPart.ROOF_TRIM)

        /** Lines nearer than this are one line, metres. */
        private const val WELD = 0.002

        /** Faces farther apart than this along the look are two, metres. */
        private const val STEP = 0.004

        /** What the element's own triangles say, before the source's figures are weighed against them. */
        class Reading(
            val figure: ElementFigure,
            /** How far the element runs away from the viewer: a wall's thickness, a slab's. */
            val depth: Double,
            /** The faces drawn, each at its true size on its own plane. */
            val area: Double,
            /** Under the element's top line, its openings counted in. */
            val filled: Double,
            /** The faces' lean from level, degrees; the largest share of them. */
            val pitch: Double,
        )

        /** An empty opening of a known size. */
        fun hole(w: Double, h: Double): ElementFigure {
            val x = w.toFloat(); val y = h.toFloat()
            return ElementFigure(false, w, h, FloatArray(0), FloatArray(0), floatArrayOf(0f, 0f, x, 0f, x, 0f, x, y, x, y, 0f, y, 0f, y, 0f, 0f), FloatArray(0))
        }

        fun read(o: SceneObject, scene: ModelScene): Reading? {
            val parts = o.parts.filter { it.count >= 3 && it.part !in HANDLES }.ifEmpty { o.parts }
            if (parts.isEmpty() || !o.hasGeometry) return null
            val plan = o.kind in FROM_ABOVE
            val axes = (if (plan) above(o, parts) else front(o, parts, scene)) ?: return null

            // The box of everything the element is, in the paper's directions.
            val lo = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE)
            val hi = doubleArrayOf(-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
            val p = o.positions
            for (part in parts) for (i in part.first until part.first + part.count) {
                val q = Vec3(p[i * 3].toDouble(), p[i * 3 + 1].toDouble(), p[i * 3 + 2].toDouble())
                for ((k, a) in listOf(axes.u, axes.v, axes.n).withIndex()) { val d = q dot a; lo[k] = min(lo[k], d); hi[k] = max(hi[k], d) }
            }
            val w = hi[0] - lo[0]; val h = hi[1] - lo[1]
            if (!(w.isFinite() && h.isFinite()) || w < 0.005 || h < 0.005) return null

            // Only what faces the viewer. A joinery piece is flat enough to take all of it; a wall its own face alone.
            val turned = if (plan || o.kind in JOINERY) 0.05 else 0.7
            val solid = ArrayList<Float>(); val glass = ArrayList<Float>()
            val lines = LineWork()
            var area = 0.0
            val leans = DoubleArray(91)
            for (part in parts) {
                val pane = part.part.isTranslucent && part.part != GeometryPart.ROOM_FLOOR && part.part != GeometryPart.STAIR_PLACEHOLDER
                for (t in part.first until part.first + part.count - 2 step 3) {
                    fun at(i: Int) = Vec3(p[i * 3].toDouble(), p[i * 3 + 1].toDouble(), p[i * 3 + 2].toDouble())
                    val a = at(t); val b = at(t + 1); val c = at(t + 2)
                    val cross = (b - a) cross (c - a)
                    val size = cross.length
                    if (size < 1e-9) continue
                    val m = cross * (1 / size)
                    if ((m dot axes.n) < turned) continue
                    area += size / 2
                    leans[Math.toDegrees(kotlin.math.acos(m.y.coerceIn(-1.0, 1.0))).roundToInt().coerceIn(0, 90)] += size / 2
                    val flat = DoubleArray(6)
                    for ((k, q) in listOf(a, b, c).withIndex()) { flat[k * 2] = (q dot axes.u) - lo[0]; flat[k * 2 + 1] = (q dot axes.v) - lo[1] }
                    (if (pane) glass else solid).let { for (x in flat) it += x.toFloat() }
                    lines.add(flat, m, a dot m)
                }
            }
            if (solid.isEmpty() && glass.isEmpty()) return null
            // The windows standing in a wall show as glass in its openings.
            if (o.kind == "wall") for (window in scene.objects) {
                if (window.kind != "window" || window.metadata?.relations.orEmpty().none { it.role == HOST && it.targetId == o.id }) continue
                val us = window.bounds.corners().map { (it dot axes.u) - lo[0] }
                val vs = window.bounds.corners().map { (it dot axes.v) - lo[1] }
                val u0 = us.min().coerceIn(0.0, w).toFloat(); val u1 = us.max().coerceIn(0.0, w).toFloat()
                val v0 = vs.min().coerceIn(0.0, h).toFloat(); val v1 = vs.max().coerceIn(0.0, h).toFloat()
                for (x in floatArrayOf(u0, v0, u1, v0, u1, v1, u0, v0, u1, v1, u0, v1)) glass += x
            }
            val (outline, detail) = lines.drawn()
            val figure = ElementFigure(plan, w, h, solid.toFloatArray(), glass.toFloatArray(), outline, detail)
            return Reading(figure, hi[2] - lo[2], area, underTop(solid, w), leans.indices.maxBy { leans[it] }.toDouble())
        }

        /** The exporter's word for the wall an opening is cut in. */
        const val HOST = "hosting wall"

        /** From the front: looked at along the element's largest faces, from outside the house. */
        private fun front(o: SceneObject, parts: List<ScenePart>, scene: ModelScene): Paper? {
            var n = facing(o, parts) ?: return null
            // A beam is looked at from the side, whichever of its faces is the largest.
            if (abs(n.y) > 0.9) n = Vec3(1.0, 0.0, 0.0).let { x -> if (run(o, parts, n)?.let { abs(it dot x) > 0.7 } == true) Vec3(0.0, 0.0, 1.0) else x }
            val out = o.bounds.center - scene.bounds.center
            if (out.x * n.x + out.z * n.z < 0) n = n * -1.0
            val level = hypot(n.x, n.z)
            if (level < 1e-6) return null
            // Right hand of someone who looks at it: the paper is never the mirror of the house.
            var u = Vec3(n.z / level, 0.0, -n.x / level)
            var v = n cross u
            // A sloping board is drawn along itself.
            if (o.kind == "linearSolid") run(o, parts, n)?.let { d ->
                val along = (d - n * (d dot n)).normalized()
                if (abs(along.y) in 0.05..0.75) { u = if ((along dot u) < 0) along * -1.0 else along; v = n cross u }
            }
            return Paper(u, v, n)
        }

        /** From above: turned square to the element's own longest sides, by no more than an eighth of a turn. */
        private fun above(o: SceneObject, parts: List<ScenePart>): Paper {
            val weight = DoubleArray(90); val sum = DoubleArray(90)
            sides(o, parts) { d, l ->
                val run = hypot(d.x, d.z)
                if (run > 0.05 && abs(d.y) < 0.02 * l) {
                    val a = Math.toDegrees(atan2(d.z, d.x)).mod(90.0)
                    val k = a.roundToInt() % 90
                    // Diagonals of a triangulation are never the longest run of one direction; squared, they lose for sure.
                    weight[k] += run * run; sum[k] += run * run * (if (a > 89.5) a - 90 else a)
                }
            }
            val k = weight.indices.maxBy { weight[it] }
            var deg = if (weight[k] > 0) sum[k] / weight[k] else 0.0
            if (deg > 45) deg -= 90
            val r = Math.toRadians(deg)
            return Paper(Vec3(cos(r), 0.0, sin(r)), Vec3(sin(r), 0.0, -cos(r)), Vec3.UP)
        }

        /** The direction the element's largest faces look, either way along it. */
        private fun facing(o: SceneObject, parts: List<ScenePart>): Vec3? {
            val found = ArrayList<Pair<Vec3, DoubleArray>>()
            val p = o.positions
            for (part in parts) for (t in part.first until part.first + part.count - 2 step 3) {
                val a = Vec3(p[t * 3].toDouble(), p[t * 3 + 1].toDouble(), p[t * 3 + 2].toDouble())
                val b = Vec3(p[t * 3 + 3].toDouble(), p[t * 3 + 4].toDouble(), p[t * 3 + 5].toDouble())
                val c = Vec3(p[t * 3 + 6].toDouble(), p[t * 3 + 7].toDouble(), p[t * 3 + 8].toDouble())
                val cross = (b - a) cross (c - a)
                val size = cross.length
                if (size < 1e-9) continue
                val m = cross * (1 / size)
                val same = found.firstOrNull { abs(it.first dot m) > 0.999 }
                if (same != null) same.second[0] += size else found += m to doubleArrayOf(size)
            }
            return found.maxByOrNull { it.second[0] }?.first
        }

        /** The longest straight side lying in the plane of [n]. */
        private fun run(o: SceneObject, parts: List<ScenePart>, n: Vec3): Vec3? {
            var best: Vec3? = null
            var length = 0.0
            sides(o, parts) { d, l -> if (l > length && abs(d dot n) < 0.05 * l) { length = l; best = d * (1 / l) } }
            return best
        }

        /** Every side of every triangle but its longest, which may be a diagonal. */
        private inline fun sides(o: SceneObject, parts: List<ScenePart>, use: (Vec3, Double) -> Unit) {
            val p = o.positions
            for (part in parts) for (t in part.first until part.first + part.count - 2 step 3) {
                val q = Array(3) { Vec3(p[(t + it) * 3].toDouble(), p[(t + it) * 3 + 1].toDouble(), p[(t + it) * 3 + 2].toDouble()) }
                val d = Array(3) { q[(it + 1) % 3] - q[it] }
                val l = DoubleArray(3) { d[it].length }
                val skip = l.indices.maxBy { l[it] }
                for (k in 0..2) if (k != skip && l[k] > 1e-6) use(d[k], l[k])
            }
        }

        /** The area under the top line of the drawn triangles, down to the foot: a wall with its openings filled in. */
        private fun underTop(tris: List<Float>, width: Double): Double {
            val stops = (tris.filterIndexed { i, _ -> i % 2 == 0 }.map { it.toDouble() } + listOf(0.0, width)).distinctBy { (it / WELD).roundToInt() }.sorted()
            fun top(u: Double): Double {
                var best = 0.0
                for (t in 0 until tris.size / 6) for (k in 0..2) {
                    val x0 = tris[t * 6 + k * 2].toDouble(); val y0 = tris[t * 6 + k * 2 + 1].toDouble()
                    val x1 = tris[t * 6 + (k + 1) % 3 * 2].toDouble(); val y1 = tris[t * 6 + (k + 1) % 3 * 2 + 1].toDouble()
                    if (u < min(x0, x1) || u > max(x0, x1) || abs(x1 - x0) < 1e-9) continue
                    best = max(best, y0 + (y1 - y0) * (u - x0) / (x1 - x0))
                }
                return best
            }
            var sum = 0.0
            for (i in 0 until stops.size - 1) {
                val a = stops[i]; val b = stops[i + 1]
                val e = (b - a) * 1e-3
                sum += (b - a) * (top(a + e) + top(b - e)) / 2
            }
            return sum
        }
    }

    /** The sides of the drawn triangles, sorted into the element's edge, its folds, and the seams nobody should see. */
    private class LineWork {
        private class Face(val n: Vec3, val at: Double)
        private class Side(val a: Int, val b: Int, val face: Face)
        private val ids = HashMap<Long, Int>()
        private val xs = ArrayList<Double>(); private val ys = ArrayList<Double>()
        private val sides = ArrayList<Side>()

        private fun id(x: Double, y: Double): Int {
            val i = (x / WELD).roundToInt(); val j = (y / WELD).roundToInt()
            return ids.getOrPut((i.toLong() shl 32) or (j.toLong() and 0xffffffffL)) { xs += x; ys += y; xs.size - 1 }
        }

        fun add(t: DoubleArray, n: Vec3, at: Double) {
            val a = id(t[0], t[1]); val b = id(t[2], t[3]); val c = id(t[4], t[5])
            if (a == b || b == c || a == c) return
            val f = Face(n, at)
            sides += Side(a, b, f); sides += Side(b, c, f); sides += Side(c, a, f)
        }

        fun drawn(): Pair<FloatArray, FloatArray> {
            class Tally { var net = 0; val faces = ArrayList<Face>(2) }
            val pieces = LinkedHashMap<Long, Tally>()
            val order = xs.indices.sortedBy { xs[it] }
            val sortedX = DoubleArray(order.size) { xs[order[it]] }
            for (s in sides) {
                // A long side against two short ones is still one seam: cut it wherever another corner stands on it.
                val dx = xs[s.b] - xs[s.a]; val dy = ys[s.b] - ys[s.a]
                val dd = dx * dx + dy * dy
                val on = ArrayList<Pair<Double, Int>>()
                var i = sortedX.binarySearch(min(xs[s.a], xs[s.b]) - WELD).let { if (it < 0) -it - 1 else it }
                val end = max(xs[s.a], xs[s.b]) + WELD
                while (i < sortedX.size && sortedX[i] <= end) {
                    val q = order[i++]
                    if (q == s.a || q == s.b) continue
                    val t = ((xs[q] - xs[s.a]) * dx + (ys[q] - ys[s.a]) * dy) / dd
                    if (t <= 0 || t >= 1) continue
                    if (hypot(xs[s.a] + dx * t - xs[q], ys[s.a] + dy * t - ys[q]) < WELD) on += t to q
                }
                on.sortBy { it.first }
                var from = s.a
                for (to in on.map { it.second } + s.b) {
                    if (to != from) {
                        val tally = pieces.getOrPut((min(from, to).toLong() shl 32) or max(from, to).toLong()) { Tally() }
                        tally.net += if (from < to) 1 else -1
                        tally.faces += s.face
                    }
                    from = to
                }
            }
            val outline = ArrayList<Float>(); val detail = ArrayList<Float>()
            for ((key, tally) in pieces) {
                // A fold, or a step from one tread down to the next; two halves of one flat face are neither.
                val first = tally.faces[0]
                val into = if (tally.net != 0) outline else if (tally.faces.any { (it.n dot first.n) < 0.9995 || abs(it.at - first.at) > STEP }) detail else continue
                val a = (key ushr 32).toInt(); val b = key.toInt()
                into += xs[a].toFloat(); into += ys[a].toFloat(); into += xs[b].toFloat(); into += ys[b].toFloat()
            }
            return outline.toFloatArray() to detail.toFloatArray()
        }
    }
}
