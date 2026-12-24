package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3

/**
 * A closed line in plan filled with nearly even triangles ([points], [faces]), so that what is level can be bent
 * (1423: the ground of a plot). The first points are the line's own, in its order; none is added on it, so whatever
 * joins the line meets the net corner to corner. Faces turn as [SceneryShapes.triangles] turns them. A Delaunay net,
 * grown point by point; the same for the same line.
 */
internal class PlanNet(ring: List<Vec3>, step: Double) {
    val points: List<Vec3>
    val faces: List<IntArray>

    private val px: DoubleArray
    private val pz: DoubleArray
    private var corner = IntArray(0)
    /** The triangle across from each corner, −1 for none. */
    private var across = IntArray(0)
    private var count = 0

    init {
        val x0 = ring.minOf { it.x }; val x1 = ring.maxOf { it.x }; val z0 = ring.minOf { it.z }; val z1 = ring.maxOf { it.z }
        val all = ArrayList(ring)
        // Clear of the line by more than half its own gaps: every piece of it is then a side of a triangle.
        val gap = ring.indices.maxOf { i -> (ring[(i + 1) % ring.size] - ring[i]).length } * 0.62
        val rows = ((z1 - z0) / (step * 0.866)).toInt() + 1
        for (k in 0..rows) {
            val z = z0 + k * step * 0.866
            val row = ArrayList<Vec3>()
            for (i in 0..((x1 - x0) / step).toInt() + 1) {
                val s = k * 811 + i
                val x = x0 + (i + (k % 2) * 0.5 + 0.16 * (Scenery.hash01(s) - 0.5)) * step; val w = z + 0.16 * (Scenery.hash01(s + 77_001) - 0.5) * step
                if (inside(ring, x, w, gap)) row += Vec3(x, 0.0, w)
            }
            // To and fro, so that each point is near the last.
            all += if (k % 2 == 0) row else row.reversed()
        }
        points = all
        val n = all.size
        // Three points of a straight side must not lie on one line while the net is grown.
        px = DoubleArray(n + 3) { i -> if (i < n) all[i].x + 2e-4 * (Scenery.hash01(i * 3 + 1) - 0.5) else 0.0 }
        pz = DoubleArray(n + 3) { i -> if (i < n) all[i].z + 2e-4 * (Scenery.hash01(i * 3 + 2) - 0.5) else 0.0 }
        val wide = 40 * maxOf(x1 - x0, z1 - z0, 1.0); val mx = (x0 + x1) / 2; val mz = (z0 + z1) / 2
        px[n] = mx - wide; pz[n] = mz - wide; px[n + 1] = mx + wide; pz[n + 1] = mz - wide; px[n + 2] = mx; pz[n + 2] = mz + wide
        corner = IntArray(3 * (2 * n + 8)); across = IntArray(corner.size)
        corner[0] = n; corner[1] = n + 1; corner[2] = n + 2
        for (e in 0..2) across[e] = -1
        count = 1
        var last = 0
        for (p in 0 until n) last = insert(p, last)
        faces = (0 until count).mapNotNull { t ->
            val a = corner[3 * t]; val b = corner[3 * t + 1]; val c = corner[3 * t + 2]
            if (a >= n || b >= n || c >= n || !within(ring, (px[a] + px[b] + px[c]) / 3, (pz[a] + pz[b] + pz[c]) / 3)) null else intArrayOf(a, b, c)
        }
        corner = IntArray(0); across = IntArray(0)
    }

    private fun turn(a: Int, b: Int, c: Int) = (px[b] - px[a]) * (pz[c] - pz[a]) - (pz[b] - pz[a]) * (px[c] - px[a])

    /** Point [p] into the triangle it is in, found by walking from [from]; the sides round it are then put right. */
    private fun insert(p: Int, from: Int): Int {
        var t = from
        var steps = 0
        walk@ while (steps++ < 4 * count + 10) {
            for (e in 0..2) if (turn(corner[3 * t + (e + 1) % 3], corner[3 * t + (e + 2) % 3], p) < 0) { t = across[3 * t + e]; continue@walk }
            break
        }
        val a = corner[3 * t]; val b = corner[3 * t + 1]; val c = corner[3 * t + 2]
        val ta = across[3 * t]; val tb = across[3 * t + 1]; val tc = across[3 * t + 2]
        val u = count++; val v = count++
        put(t, a, b, p, u, v, tc); put(u, b, c, p, v, t, ta); put(v, c, a, p, t, u, tb)
        meet(ta, t, u); meet(tb, t, v)
        right(t); right(u); right(v)
        return t
    }

    private fun put(t: Int, a: Int, b: Int, c: Int, na: Int, nb: Int, nc: Int) {
        corner[3 * t] = a; corner[3 * t + 1] = b; corner[3 * t + 2] = c
        across[3 * t] = na; across[3 * t + 1] = nb; across[3 * t + 2] = nc
    }

    private fun meet(t: Int, old: Int, new: Int) { if (t >= 0) for (e in 0..2) if (across[3 * t + e] == old) { across[3 * t + e] = new; return } }

    /** The new point is corner 2 of [t]: the side across from it is turned over while the point beyond lies in the round. */
    private fun right(t: Int) {
        val o = across[3 * t + 2]
        if (o < 0) return
        val e = (0..2).first { across[3 * o + it] == t }
        val a = corner[3 * t]; val b = corner[3 * t + 1]; val p = corner[3 * t + 2]; val d = corner[3 * o + e]
        if (!round(a, b, p, d)) return
        // o runs d, b, a: the side a–b becomes d–p.
        val ob = across[3 * o + (e + 1) % 3]; val oa = across[3 * o + (e + 2) % 3]
        val tb = across[3 * t]; val ta = across[3 * t + 1]
        put(t, a, d, p, o, ta, ob); put(o, d, b, p, tb, t, oa)
        meet(ob, o, t); meet(tb, t, o)
        right(t); right(o)
    }

    private fun round(a: Int, b: Int, c: Int, d: Int): Boolean {
        val ax = px[a] - px[d]; val az = pz[a] - pz[d]; val bx = px[b] - px[d]; val bz = pz[b] - pz[d]; val cx = px[c] - px[d]; val cz = pz[c] - pz[d]
        return (ax * ax + az * az) * (bx * cz - cx * bz) - (bx * bx + bz * bz) * (ax * cz - cx * az) + (cx * cx + cz * cz) * (ax * bz - bx * az) > 1e-12
    }

    private fun within(ring: List<Vec3>, x: Double, z: Double): Boolean {
        var odd = false
        for (i in ring.indices) {
            val a = ring[i]; val b = ring[if (i == ring.lastIndex) 0 else i + 1]
            if ((a.z > z) != (b.z > z) && x < a.x + (z - a.z) / (b.z - a.z) * (b.x - a.x)) odd = !odd
        }
        return odd
    }

    private fun inside(ring: List<Vec3>, x: Double, z: Double, gap: Double): Boolean {
        for (i in ring.indices) {
            val a = ring[i]; val b = ring[if (i == ring.lastIndex) 0 else i + 1]
            val ex = b.x - a.x; val ez = b.z - a.z
            val t = (((x - a.x) * ex + (z - a.z) * ez) / (ex * ex + ez * ez).coerceAtLeast(1e-12)).coerceIn(0.0, 1.0)
            val dx = x - a.x - ex * t; val dz = z - a.z - ez * t
            if (dx * dx + dz * dz < gap * gap) return false
        }
        return within(ring, x, z)
    }
}
