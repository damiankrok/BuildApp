package com.buildplan.preview.ui.edit

import com.buildplan.preview.camera.TapRay
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The flat side of a thing that is under the finger (1441): read off the very surface that is drawn, and read anew after
 * every change, so a side that has only just come to be can be taken like any other.
 */
internal class FlatFace(
    /** The thing in hand it is a side of. */
    val of: String,
    /** Where on it the finger is. */
    val point: Vec3,
    /** Out of the thing. */
    val normal: Vec3,
    /** What it is made of: triangles of the drawn surface, or one outline the engine gave. */
    val pieces: List<List<Vec3>>,
    /** Its edge, two points a line. */
    val border: List<Vec3>,
    /** The surface winds the other way round than its outside. */
    private val turned: Boolean = false,
) {
    /** The same side on the thing as it is drawn now, [gone] from where it was; null when there is none like it. */
    fun again(o: SceneObject, gone: Vec3 = Vec3.ZERO): FlatFace? {
        val from = point + gone
        val t = Triangles(o)
        var best = -1
        var least = FAR
        for (i in 0 until t.count) {
            val n = t.normal(i, turned) ?: continue
            if ((n dot normal) < ALIKE) continue
            val d = (t.nearest(i, from) - from).let { it.length + 2 * abs(it dot normal) }
            if (d < least) { least = d; best = i }
        }
        return if (best < 0) null else t.grown(of, best, t.nearest(best, from), turned)
    }

    companion object {
        /** The side of [o] the ray meets, as a side of [of]; null beside it, and for a chip too small to mean. */
        fun under(of: String, o: SceneObject, ray: TapRay.Ray): FlatFace? {
            val at = TapRay.hit(o, ray)?.let { ray.origin + ray.direction * it } ?: return null
            val t = Triangles(o)
            val i = (0 until t.count).filter { t.normal(it, false) != null }.minByOrNull { k -> (t.nearest(k, at) - at).length + if (abs(t.normal(k, false)!! dot ray.direction) < 1e-3) 1.0 else 0.0 } ?: return null
            return t.grown(of, i, at, turned = (t.normal(i, false)!! dot ray.direction) > 0)
        }

        /** The side the engine tells by its outline, for a thing the scene draws in many: a whole side of the house. */
        fun told(of: String, loops: List<List<Vec3>>, o: SceneObject, ray: TapRay.Ray): FlatFace? {
            val own = under(of, o, ray) ?: return null
            return own.within(loops)
        }

        private const val FAR = 4.0
        private const val ALIKE = 0.96
    }

    /** As far as those of [loops] go that lie in its plane; itself when none does. */
    fun within(loops: List<List<Vec3>>): FlatFace {
        val mine = loops.filter { l -> l.size > 2 && l.all { abs((it - point) dot normal) < 0.03 } }
        if (mine.isEmpty()) return this
        return FlatFace(of, point, normal, mine, mine.flatMap { l -> l.indices.flatMap { listOf(l[it], l[(it + 1) % l.size]) } }, turned)
    }
}

/** The triangles of a drawn thing, for the time of one question. */
private class Triangles(o: SceneObject) {
    private val p = o.positions
    val count = o.vertexCount / 3

    private fun v(i: Int, k: Int): Vec3 = (i * 9 + k * 3).let { Vec3(p[it].toDouble(), p[it + 1].toDouble(), p[it + 2].toDouble()) }
    private fun corners(i: Int) = listOf(v(i, 0), v(i, 1), v(i, 2))

    fun normal(i: Int, turned: Boolean): Vec3? {
        val n = (v(i, 1) - v(i, 0)) cross (v(i, 2) - v(i, 0))
        val l = n.length
        return if (l < 1e-9) null else n * ((if (turned) -1 else 1) / l)
    }

    fun nearest(i: Int, q: Vec3): Vec3 {
        val (a, b, c) = corners(i)
        val n = normal(i, false) ?: return a
        val on = q - n * ((q - a) dot n)
        if (inside(on, a, b, c, n)) return on
        return listOf(a to b, b to c, c to a).map { (s, t) -> onLine(q, s, t) }.minBy { (it - q).length }
    }

    private fun inside(q: Vec3, a: Vec3, b: Vec3, c: Vec3, n: Vec3, slack: Double = 0.0): Boolean =
        (((b - a) cross (q - a)) dot n) >= -slack && (((c - b) cross (q - b)) dot n) >= -slack && (((a - c) cross (q - c)) dot n) >= -slack

    private fun onLine(q: Vec3, a: Vec3, b: Vec3): Vec3 {
        val w = b - a
        val l = w dot w
        return if (l < 1e-12) a else a + w * (((q - a) dot w) / l).coerceIn(0.0, 1.0)
    }

    /** Everything that lies in the plane of triangle [first] and holds together with it. */
    fun grown(of: String, first: Int, at: Vec3, turned: Boolean): FlatFace? {
        val n = normal(first, turned) ?: return null
        val from = v(first, 0)
        val flat = (0 until count).filter { i -> normal(i, turned)?.let { (it dot n) > 0.9995 } == true && (0..2).all { abs((v(i, it) - from) dot n) < PLANE } }.map { corners(it) }
        if (flat.size > MOST) return null
        val boxes = flat.map { t -> Box(t) }
        val start = (0 until count).let { flat.indexOfFirst { t -> t == corners(first) } }
        if (start < 0) return null
        val mine = BooleanArray(flat.size).also { it[start] = true }
        val next = ArrayDeque(listOf(start))
        while (next.isNotEmpty()) {
            val i = next.removeFirst()
            for (j in flat.indices) if (!mine[j] && boxes[i].meets(boxes[j]) && touch(flat[i], flat[j])) { mine[j] = true; next += j }
        }
        val pieces = flat.filterIndexed { i, _ -> mine[i] }
        if (pieces.sumOf { (a, b, c) -> ((b - a) cross (c - a)).length / 2 } < LEAST_M2) return null
        return FlatFace(of, at, n, pieces, border(pieces, n), turned)
    }

    private class Box(t: List<Vec3>) {
        val x0 = t.minOf { it.x } - NEAR; val x1 = t.maxOf { it.x } + NEAR
        val y0 = t.minOf { it.y } - NEAR; val y1 = t.maxOf { it.y } + NEAR
        val z0 = t.minOf { it.z } - NEAR; val z1 = t.maxOf { it.z } + NEAR
        fun meets(o: Box) = x0 <= o.x1 && o.x0 <= x1 && y0 <= o.y1 && o.y0 <= y1 && z0 <= o.z1 && o.z0 <= z1
    }

    /** Along more than a point: two that only meet in a corner are two sides. */
    private fun touch(a: List<Vec3>, b: List<Vec3>): Boolean {
        for (i in 0..2) for (j in 0..2) {
            val (s, t) = a[i] to a[(i + 1) % 3]
            val (u, w) = b[j] to b[(j + 1) % 3]
            val l = (t - s).length
            if (l < 1e-6) continue
            val d = (t - s) * (1 / l)
            val x = (u - s) dot d
            val y = (w - s) dot d
            if ((u - s - d * x).length > NEAR || (w - s - d * y).length > NEAR) continue
            if (min(l, max(x, y)) - max(0.0, min(x, y)) > NEAR) return true
        }
        return false
    }

    /** The lines that have the side on one hand only. */
    private fun border(pieces: List<List<Vec3>>, n: Vec3): List<Vec3> {
        val out = ArrayList<Vec3>()
        val points = pieces.flatten().distinctBy { Triple((it.x * 500).toInt(), (it.y * 500).toInt(), (it.z * 500).toInt()) }
        for ((k, t) in pieces.withIndex()) for (i in 0..2) {
            val a = t[i]
            val b = t[(i + 1) % 3]
            val l = (b - a).length
            if (l < 1e-4) continue
            val d = (b - a) * (1 / l)
            // Cut where another piece has a corner on it: from there on it may be inside.
            val cuts = (listOf(0.0, l) + points.mapNotNull { q -> ((q - a) dot d).takeIf { s -> s > 1e-3 && s < l - 1e-3 && (q - a - d * s).length < NEAR } }).sorted()
            val out1 = (d cross n).let { o -> if ((o dot (t[(i + 2) % 3] - a)) > 0) o * -1.0 else o }
            for ((s, e) in cuts.zipWithNext()) {
                if (e - s < 1e-3) continue
                val beyond = a + d * ((s + e) / 2) + out1 * (NEAR * 1.5)
                if (pieces.withIndex().none { (j, p) -> j != k && covers(p, beyond, n) }) { out += a + d * s; out += a + d * e }
            }
        }
        return out
    }

    private fun covers(t: List<Vec3>, q: Vec3, n: Vec3): Boolean {
        val (a, b, c) = t
        return if ((((b - a) cross (c - a)) dot n) > 0) inside(q, a, b, c, n, 1e-9) else inside(q, a, c, b, n, 1e-9)
    }

    private companion object {
        const val PLANE = 0.003
        const val NEAR = 0.003
        const val LEAST_M2 = 0.01
        /** Boards and tiles one by one are no side to take. */
        const val MOST = 1500
    }
}

/** The engine's own lines in the picture's frame. */
internal fun pictured(loops: List<List<com.buildplan.preview.scene.BundleVec3>>): List<List<Vec3>> = loops.map { it.map(ModelFrame::point) }
