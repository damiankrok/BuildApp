package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A plan as a fine grid of cells, each inside or outside, with the distance of every cell to the edge between the two.
 * It takes any set of triangles — turned walls, wings, a detached garage — so nothing built on it needs to know how a
 * house was drawn. Presentation only, in the render frame's metres; made once, off the UI thread.
 */
internal class PlanMask(val x0: Double, val z0: Double, val step: Double, val nx: Int, val nz: Int) {
    val inside = BooleanArray(nx * nz)

    fun x(i: Int) = x0 + (i + 0.5) * step
    fun z(k: Int) = z0 + (k + 0.5) * step
    fun column(x: Double) = floor((x - x0) / step).toInt().coerceIn(0, nx - 1)
    fun row(z: Double) = floor((z - z0) / step).toInt().coerceIn(0, nz - 1)

    /** Every cell the parts of [obj] cover seen from above. */
    fun add(obj: SceneObject, wanted: (ScenePart) -> Boolean = { true }) {
        val p = obj.positions
        for (part in obj.parts) if (wanted(part)) for (v in part.first until part.first + part.count - 2 step 3) {
            val i = v * 3
            triangle(p[i].toDouble(), p[i + 2].toDouble(), p[i + 3].toDouble(), p[i + 5].toDouble(), p[i + 6].toDouble(), p[i + 8].toDouble())
        }
    }

    /** Over every cell the highest the [wanted] parts of [obj] reach there, kept in [top] where that is higher already. */
    fun crown(obj: SceneObject, top: FloatArray, wanted: (ScenePart) -> Boolean) {
        val p = obj.positions
        for (part in obj.parts) if (wanted(part)) for (v in part.first until part.first + part.count - 2 step 3) {
            val i = v * 3
            val ax = p[i].toDouble(); val ay = p[i + 1].toDouble(); val az = p[i + 2].toDouble()
            val bx = p[i + 3] - ax; val by = p[i + 4] - ay; val bz = p[i + 5] - az
            val cx = p[i + 6] - ax; val cy = p[i + 7] - ay; val cz = p[i + 8] - az
            val area = bx * cz - bz * cx
            if (kotlin.math.abs(area) >= 1e-6) cells(ax, az, ax + bx, az + bz, ax + cx, az + cz) { c ->
                val dx = x(c % nx) - ax; val dz = z(c / nx) - az
                val y = (ay + (by * (dx * cz - dz * cx) + cy * (bx * dz - bz * dx)) / area).toFloat()
                if (y > top[c]) top[c] = y
            }
        }
    }

    private fun triangle(ax: Double, az: Double, bx: Double, bz: Double, cx: Double, cz: Double) = cells(ax, az, bx, bz, cx, cz) { inside[it] = true }

    private inline fun cells(ax: Double, az: Double, bx: Double, bz: Double, cx: Double, cz: Double, covered: (Int) -> Unit) {
        val area = (bx - ax) * (cz - az) - (bz - az) * (cx - ax)
        if (kotlin.math.abs(area) < 1e-6) return
        val s = if (area > 0) 1.0 else -1.0
        for (k in row(min(az, min(bz, cz)))..row(max(az, max(bz, cz)))) for (i in column(min(ax, min(bx, cx)))..column(max(ax, max(bx, cx)))) {
            val px = x(i); val pz = z(k)
            if (s * ((bx - ax) * (pz - az) - (bz - az) * (px - ax)) >= -1e-9 && s * ((cx - bx) * (pz - bz) - (cz - bz) * (px - bx)) >= -1e-9 &&
                s * ((ax - cx) * (pz - cz) - (az - cz) * (px - cx)) >= -1e-9) covered(k * nx + i)
        }
    }

    /** Close every gap narrower than twice [reach], then everything the outline goes round. */
    fun close(reach: Double) {
        val out = distance { !it }
        for (c in inside.indices) if (!inside[c] && out[c] < reach) inside[c] = true
        val back = distance { it }
        // `back` is how deep a cell lies within the grown shape: the same reach is taken off again.
        val grown = inside.copyOf()
        for (c in inside.indices) inside[c] = grown[c] && back[c] >= reach
        for (c in inside.indices) if (out[c] == 0f && grown[c]) inside[c] = true
        fill()
    }

    private fun fill() {
        val open = BooleanArray(inside.size)
        val stack = ArrayDeque<Int>()
        fun visit(i: Int, k: Int) {
            val c = k * nx + i
            if (i in 0 until nx && k in 0 until nz && !inside[c] && !open[c]) { open[c] = true; stack.addLast(c) }
        }
        for (i in 0 until nx) { visit(i, 0); visit(i, nz - 1) }
        for (k in 0 until nz) { visit(0, k); visit(nx - 1, k) }
        while (stack.isNotEmpty()) {
            val c = stack.removeLast()
            val i = c % nx; val k = c / nx
            visit(i - 1, k); visit(i + 1, k); visit(i, k - 1); visit(i, k + 1)
        }
        for (c in inside.indices) inside[c] = !open[c]
    }

    /** Metres to the outline: negative inside. */
    fun signed(): FloatArray {
        val out = distance { !it }
        val back = distance { it }
        val half = (step * 0.5).toFloat()
        return FloatArray(inside.size) { if (inside[it]) half - back[it] else out[it] - half }
    }

    /** For each cell for which [from] holds, metres to the nearest cell for which it does not; 0 for the others. */
    private inline fun distance(from: (Boolean) -> Boolean): FloatArray {
        val far = 1e12f
        val g = FloatArray(inside.size) { if (from(inside[it])) far else 0f }
        val n = max(nx, nz)
        val f = FloatArray(n); val d = FloatArray(n); val v = IntArray(n); val e = FloatArray(n + 1)
        for (i in 0 until nx) {
            for (k in 0 until nz) f[k] = g[k * nx + i]
            line(f, d, v, e, nz)
            for (k in 0 until nz) g[k * nx + i] = d[k]
        }
        for (k in 0 until nz) {
            for (i in 0 until nx) f[i] = g[k * nx + i]
            line(f, d, v, e, nx)
            for (i in 0 until nx) g[k * nx + i] = (sqrt(min(d[i], far)) * step).toFloat()
        }
        return g
    }

    /** [field] between the cells' middles. */
    fun at(field: FloatArray, x: Double, z: Double): Double {
        val u = ((x - x0) / step - 0.5).coerceIn(0.0, nx - 1.001)
        val w = ((z - z0) / step - 0.5).coerceIn(0.0, nz - 1.001)
        val i = u.toInt(); val k = w.toInt(); val a = u - i; val b = w - k
        val c = k * nx + i
        return (field[c] * (1 - a) + field[c + 1] * a) * (1 - b) + (field[c + nx] * (1 - a) + field[c + nx + 1] * a) * b
    }

    /**
     * The closed lines on which [field] is zero, larger outside: each outer edge once, turning from x to z like
     * `Plot.outline`. Edges round a hole are left out — a courtyard is dug with the house round it.
     */
    fun outlines(field: FloatArray): List<List<Vec3>> = rings(field).filter { area(it) > 0 }

    /** [outlines] and the edges round the holes too, which turn the other way: the inside is always on the same hand. */
    fun rings(field: FloatArray): List<List<Vec3>> {
        // Marching squares; every crossing has a number of its own, so the pieces join exactly.
        val next = HashMap<Int, Int>()
        val points = HashMap<Int, Vec3>()
        fun cross(a: Int, b: Int): Int {
            val key = min(a, b) * 2 + if (kotlin.math.abs(a - b) == 1) 0 else 1
            points.getOrPut(key) {
                val fa = field[a]; val fb = field[b]
                val t = (fa / (fa - fb)).toDouble().coerceIn(0.001, 0.999)
                Vec3(x(a % nx) + (x(b % nx) - x(a % nx)) * t, 0.0, z(a / nx) + (z(b / nx) - z(a / nx)) * t)
            }
            return key
        }
        for (k in 0 until nz - 1) for (i in 0 until nx - 1) {
            val c = k * nx + i
            // corners in the turning direction from x to z
            val q = intArrayOf(c, c + 1, c + nx + 1, c + nx)
            var code = 0
            for (n in 0..3) if (field[q[n]] < 0) code = code or (1 shl n)
            if (code == 0 || code == 15) continue
            val enter = ArrayList<Int>(2); val leave = ArrayList<Int>(2)
            for (n in 0..3) {
                val a = q[n]; val b = q[(n + 1) % 4]
                val ia = field[a] < 0; val ib = field[b] < 0
                if (ia && !ib) enter += cross(a, b) else if (!ia && ib) leave += cross(a, b)
            }
            // The inside lies on the left of a line going on from where the cell's edge leaves it.
            if (enter.size == 1) next[enter[0]] = leave[0] else {
                val middle = (field[q[0]] + field[q[1]] + field[q[2]] + field[q[3]]) < 0
                val first = field[q[0]] < 0
                // Two opposite corners inside: joined through the middle or each on its own.
                val swap = middle == first
                next[enter[0]] = if (swap) leave[0] else leave[1]
                next[enter[1]] = if (swap) leave[1] else leave[0]
            }
        }
        val rings = ArrayList<List<Vec3>>()
        while (next.isNotEmpty()) {
            val start = next.keys.first()
            val ring = ArrayList<Vec3>()
            var at = start
            while (true) {
                ring += points.getValue(at)
                at = next.remove(at) ?: break
                if (at == start) break
            }
            if (ring.size >= 8) rings += ring
        }
        // The largest ring is always an outer one.
        val largest = rings.maxByOrNull { kotlin.math.abs(area(it)) } ?: return emptyList()
        return if (area(largest) < 0) rings.map { it.reversed() } else rings
    }

    companion object {
        /** The lower envelope of parabolas (Felzenszwalb and Huttenlocher), squared cells. */
        fun line(f: FloatArray, d: FloatArray, v: IntArray, e: FloatArray, n: Int) {
            var k = 0
            v[0] = 0; e[0] = Float.NEGATIVE_INFINITY; e[1] = Float.POSITIVE_INFINITY
            for (q in 1 until n) {
                var s: Float
                while (true) {
                    val p = v[k]
                    s = ((f[q] + q.toFloat() * q) - (f[p] + p.toFloat() * p)) / (2f * (q - p))
                    if (s > e[k] || k == 0) break
                    k--
                }
                if (s <= e[k]) { v[k] = q; e[k + 1] = Float.POSITIVE_INFINITY } else {
                    k++
                    v[k] = q; e[k] = s; e[k + 1] = Float.POSITIVE_INFINITY
                }
            }
            k = 0
            for (q in 0 until n) {
                while (e[k + 1] < q) k++
                d[q] = (q - v[k]).toFloat() * (q - v[k]) + f[v[k]]
            }
        }

        /** A grid [step] fine over a box in plan with [pad] metres round it. */
        fun over(minX: Double, minZ: Double, maxX: Double, maxZ: Double, pad: Double, step: Double) =
            PlanMask(minX - pad, minZ - pad, step, ceil((maxX - minX + 2 * pad) / step).toInt() + 1, ceil((maxZ - minZ + 2 * pad) / step).toInt() + 1)

        fun area(ring: List<Vec3>) = ring.indices.sumOf { i -> val q = ring[(i + 1) % ring.size]; ring[i].x * q.z - q.x * ring[i].z } / 2

        /** The same ring as evenly spaced points about [gap] apart. */
        fun even(ring: List<Vec3>, gap: Double): List<Vec3> {
            val lengths = ring.indices.map { i -> val q = ring[(i + 1) % ring.size]; hypot(q.x - ring[i].x, q.z - ring[i].z) }
            val total = lengths.sum()
            val count = max(12, (total / gap).toInt())
            val out = ArrayList<Vec3>(count)
            var i = 0; var passed = 0.0
            for (n in 0 until count) {
                val want = total * n / count
                while (i < ring.size - 1 && passed + lengths[i] <= want) { passed += lengths[i]; i++ }
                val a = ring[i]; val b = ring[(i + 1) % ring.size]
                out += a + (b - a) * ((want - passed) / lengths[i].coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
            }
            return out
        }

        /** The ring without corners that stand less than [slack] from the line between their neighbours kept. */
        fun simple(ring: List<Vec3>, slack: Double): List<Vec3> {
            fun reduce(a: Int, b: Int, keep: BooleanArray) {
                var worst = 0.0; var at = -1
                val p = ring[a]; val q = ring[b % ring.size]
                val l = hypot(q.x - p.x, q.z - p.z).coerceAtLeast(1e-9)
                for (i in a + 1 until b) {
                    val r = ring[i]
                    val d = kotlin.math.abs((q.x - p.x) * (r.z - p.z) - (q.z - p.z) * (r.x - p.x)) / l
                    if (d > worst) { worst = d; at = i }
                }
                if (at < 0 || worst <= slack) return
                keep[at] = true
                reduce(a, at, keep); reduce(at, b, keep)
            }
            val keep = BooleanArray(ring.size)
            // two corners sure to be kept: the farthest apart from the first of them
            val a = ring.indices.minBy { ring[it].x + ring[it].z }
            val turned = ring.drop(a) + ring.take(a)
            if (turned !== ring && a != 0) return simple(turned, slack)
            val far = ring.indices.maxBy { hypot(ring[it].x - ring[0].x, ring[it].z - ring[0].z) }
            keep[0] = true; keep[far] = true
            reduce(0, far, keep); reduce(far, ring.size, keep)
            return ring.filterIndexed { i, _ -> keep[i] }
        }

        /** Smooth lumps in −1..1 over a one-metre lattice, the same everywhere the point is the same. */
        fun lumps(x: Double, y: Double, z: Double): Double {
            val ix = floor(x).toInt(); val iy = floor(y).toInt(); val iz = floor(z).toInt()
            fun ease(t: Double) = t * t * (3 - 2 * t)
            val u = ease(x - ix); val v = ease(y - iy); val w = ease(z - iz)
            fun h(a: Int, b: Int, c: Int) = Scenery.hash01((ix + a) * 73856093 xor (iy + b) * 19349663 xor (iz + c) * 83492791)
            fun m(a: Double, b: Double, t: Double) = a + (b - a) * t
            return 2 * m(m(m(h(0, 0, 0), h(1, 0, 0), u), m(h(0, 1, 0), h(1, 1, 0), u), v),
                m(m(h(0, 0, 1), h(1, 0, 1), u), m(h(0, 1, 1), h(1, 1, 1), u), v), w) - 1
        }
    }
}
