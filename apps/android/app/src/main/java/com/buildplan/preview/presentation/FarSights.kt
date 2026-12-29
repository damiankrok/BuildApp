package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What there is to see round the owner's island besides rock and cloud (OWNER, 1433: "może wodospady też na okolicznych
 * wyspach. I zobacz na tło świata tam w oddali, może też jakieś struktury"): water falling from the rocks of [Massifs],
 * a watchtower, a pagoda, a hamlet and a castle on their tops, a rope bridge between two of them, small islands that hang
 * in the air with a cottage or a windmill on them, and balloons. In span units about the same axis as the rocks.
 *
 * Worked out at the desk and shipped with the rest of the world (`render.WorldStore`). Every measure is a DISPLAY
 * ASSUMPTION; nothing here is part of anybody's house or plot.
 */
internal object FarSights {
    /** [parts]: which triangles of [built] and which of [falls] stand on rock k (a near rock can be left out by a wide plot), what stands on the others ([REST]) and between two ([BRIDGE]). */
    class Sights(val built: WorldMesh, val starts: IntArray, val leaves: WorldMesh, val falls: List<Pair<Int, Cascades.Mesh>>, val sails: WorldMesh, val balloon: WorldMesh,
        /** Where the windmill's shaft leaves its cap (x, y, z), the way it faces (x, z), and its size. */
        val hub: FloatArray,
        /** The two near rocks the bridge joins. */
        val joined: IntArray)

    /** Of a balloon: how far from the axis, how high, where on its round it begins, its size. */
    val BALLOONS = arrayOf(floatArrayOf(4.4f, 1.30f, 0.6f, 0.14f), floatArrayOf(10.3f, 1.34f, 3.3f, 0.17f))
    /** Once round in this many of the sky's own periods. */
    const val BALLOON_ROUNDS = 11

    /** A span in metres, near enough for how water falls. */
    private const val METRES = 30f

    private val near get() = Massifs.sites.filter { it.kind == Massifs.Kind.NEAR }
    val REST get() = near.size
    val BRIDGE get() = near.size + 1

    /** The triangles of some rock, to be asked how far it reaches. */
    private class Hull(m: WorldMesh, keep: (Float, Float) -> Boolean) {
        private val t: FloatArray
        var top = -9f; private set
        init {
            val out = ArrayList<Int>()
            for (i in m.indices.indices step 3) { val v = m.indices[i] * 3; if (keep(m.positions[v], m.positions[v + 2])) out += i }
            t = FloatArray(out.size * 9)
            for ((k, i) in out.withIndex()) for (c in 0..2) for (a in 0..2) { val v = m.positions[m.indices[i + c] * 3 + a]; t[k * 9 + c * 3 + a] = v; if (a == 1) top = max(top, v) }
        }

        /** From (x, y, z) along the unit (dx, dy, dz) to the first triangle, or NaN. */
        fun hit(x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float): Float {
            var best = Float.NaN
            for (o in t.indices step 9) {
                val e1x = t[o + 3] - t[o]; val e1y = t[o + 4] - t[o + 1]; val e1z = t[o + 5] - t[o + 2]
                val e2x = t[o + 6] - t[o]; val e2y = t[o + 7] - t[o + 1]; val e2z = t[o + 8] - t[o + 2]
                val px = dy * e2z - dz * e2y; val py = dz * e2x - dx * e2z; val pz = dx * e2y - dy * e2x
                val det = e1x * px + e1y * py + e1z * pz
                if (abs(det) < 1e-12f) continue
                val sx = x - t[o]; val sy = y - t[o + 1]; val sz = z - t[o + 2]
                val u = (sx * px + sy * py + sz * pz) / det
                if (u < 0f || u > 1f) continue
                val qx = sy * e1z - sz * e1y; val qy = sz * e1x - sx * e1z; val qz = sx * e1y - sy * e1x
                val v = (dx * qx + dy * qy + dz * qz) / det
                if (v < 0f || u + v > 1f) continue
                val w = (e2x * qx + e2y * qy + e2z * qz) / det
                if (w > 0f && !(w >= best)) best = w
            }
            return best
        }
        fun height(x: Float, z: Float): Float = hit(x, 9f, z, 0f, -1f, 0f).let { if (it.isNaN()) it else 9f - it }
    }

    private const val FAR = 4f

    /** Water over the side of [hull] that faces (ox, oz), from as high as it stands sheer; null where it does not. */
    private fun fall(b: Cascades.Builder, hull: Hull, x: Float, z: Float, ox: Float, oz: Float, half: Float, bottom: Float, seed: Float, coarse: Float, cloud: Boolean): Boolean {
        fun reach(q: Float, y: Float): Float = hull.hit(x + ox * FAR - oz * q, y, z + oz * FAR + ox * q, -ox, 0f, -oz).let { if (it.isNaN()) it else FAR - it }
        val low = max(bottom, 0f)
        val tall = hull.top - low
        val profile = FloatArray(28) { reach(0f, hull.top - 0.02f - tall * 0.75f * it / 28) }
        val typical = profile.filter { !it.isNaN() }.sorted().let { if (it.size < 14) return false else it[it.size / 2] }
        val at = profile.indices.firstOrNull { i -> !profile[i].isNaN() && profile[i] > 0.72f * typical && (i + 1..min(i + 3, 27)).all { !profile[it].isNaN() } } ?: return false
        val y = hull.top - 0.02f - tall * 0.75f * at / 28
        if (y - low < 0.22f) return false
        val columns = 5; val rows = 60
        val face = FloatArray(columns * rows) { Float.NaN }; val known = BooleanArray(face.size)
        fun wall(c: Int, r: Int): Float { val i = r * columns + c; if (!known[i]) { known[i] = true; face[i] = reach((2f * c / (columns - 1) - 1f) * half, y - (y - bottom) * r / (rows - 1f)) }; return face[i].let { if (it.isNaN()) -9f else it } }
        b.pour(Cascades.Lip(x, y, z, ox, oz, half, bottom, seed, 0.03f - profile[at], profile[at] + 0.006f, METRES, coarse, cloud)) { q, h, out ->
            val u = ((q / half + 1f) * 0.5f * (columns - 1)).coerceIn(0f, columns - 1.001f); val r = ((y - h) / (y - bottom) * (rows - 1)).coerceIn(0f, rows - 1f)
            val c = u.toInt(); val row = r.toInt()
            max(out, max(wall(c, row), wall(c + 1, row)) + 0.010f * coarse.coerceAtMost(3f))
        }
        return true
    }

    /** Solid shapes standing on a place, turned about it, in units of [k]. */
    private class Site(val m: MeshBuilder, val x: Float, val y: Float, val z: Float, val turn: Float, val k: Float) {
        private val c = cos(turn); private val s = sin(turn)
        private fun put(px: Float, py: Float, pz: Float, nx: Float, ny: Float, nz: Float, rgb: Int, light: Float): Int {
            val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            return m.vertex(x + (px * c - pz * s) * k, y + py * k, z + (px * s + pz * c) * k, (nx * c - nz * s) / l, ny / l, (nx * s + nz * c) / l, linear(rgb shr 16), linear(rgb shr 8), linear(rgb), light)
        }
        private fun linear(v: Int) = ((v and 255) / 255f).let { it * it * (0.6f + 0.4f * it) } * 1.25f

        fun quad(p: FloatArray, rgb: Int, light: Float = 1f) {
            val ux = p[3] - p[0]; val uy = p[4] - p[1]; val uz = p[5] - p[2]; val vx = p[6] - p[0]; val vy = p[7] - p[1]; val vz = p[8] - p[2]
            val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
            val n = p.size / 3; val i = put(p[0], p[1], p[2], nx, ny, nz, rgb, light)
            for (j in 1 until n) put(p[j * 3], p[j * 3 + 1], p[j * 3 + 2], nx, ny, nz, rgb, light)
            for (j in 1 until n - 1) m.triangle(i, i + j, i + j + 1)
        }
        fun box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, rgb: Int, light: Float = 1f) {
            quad(floatArrayOf(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1), rgb, light); quad(floatArrayOf(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0), rgb, light)
            quad(floatArrayOf(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1), rgb, light); quad(floatArrayOf(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0), rgb, light)
            quad(floatArrayOf(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0), rgb, light)
        }
        /** A round (or [sides]-sided) wall about (px, pz), [r0] wide below and [r1] above; closed on top when it has any width there. */
        fun drum(px: Float, pz: Float, y0: Float, y1: Float, r0: Float, r1: Float, rgb: Int, sides: Int = 12, light: Float = 1f, other: Int = rgb) {
            val slope = (r0 - r1) / (y1 - y0)
            for (i in 0 until sides) {
                val a = 2 * PI.toFloat() * i / sides; val b = 2 * PI.toFloat() * (i + 1) / sides
                val ca = cos(a); val sa = sin(a); val cb = cos(b); val sb = sin(b); val col = if (i % 2 == 0) rgb else other
                val p = put(px + r0 * cb, y0, pz + r0 * sb, cb, slope, sb, col, light); val q = put(px + r0 * ca, y0, pz + r0 * sa, ca, slope, sa, col, light)
                val u = put(px + r1 * ca, y1, pz + r1 * sa, ca, slope, sa, col, light); val v = put(px + r1 * cb, y1, pz + r1 * sb, cb, slope, sb, col, light)
                m.triangle(p, q, u); m.triangle(p, u, v)
                if (r1 > 0.02f) { val e = put(px, y1, pz, 0f, 1f, 0f, col, light); val f = put(px + r1 * cb, y1, pz + r1 * sb, 0f, 1f, 0f, col, light); val g = put(px + r1 * ca, y1, pz + r1 * sa, 0f, 1f, 0f, col, light); m.triangle(e, f, g) }
            }
        }
        /** A ridged roof over a box, its eaves [over] beyond the walls. */
        fun roof(x0: Float, z0: Float, x1: Float, z1: Float, y0: Float, high: Float, over: Float, rgb: Int, wall: Int) {
            val a = x0 - over; val b = x1 + over; val c0 = z0 - over; val c1 = z1 + over; val mid = (x0 + x1) / 2; val low = y0 - over * high / ((x1 - x0) / 2)
            quad(floatArrayOf(a, low, c0, a, low, c1, mid, y0 + high, c1, mid, y0 + high, c0), rgb); quad(floatArrayOf(b, low, c1, b, low, c0, mid, y0 + high, c0, mid, y0 + high, c1), rgb)
            quad(floatArrayOf(x0, y0, z1, x1, y0, z1, mid, y0 + high, z1), wall); quad(floatArrayOf(x1, y0, z0, x0, y0, z0, mid, y0 + high, z0), wall)
            // Its own underside, seen from a camera lower than it.
            quad(floatArrayOf(a, low, c1, a, low, c0, mid, y0 + high - 0.02f, c0, mid, y0 + high - 0.02f, c1), 0x4a3a30, 0.5f); quad(floatArrayOf(b, low, c0, b, low, c1, mid, y0 + high - 0.02f, c1, mid, y0 + high - 0.02f, c0), 0x4a3a30, 0.5f)
        }
        fun at(px: Float, pz: Float) = Site(m, x + (px * c - pz * s) * k, y, z + (px * s + pz * c) * k, turn, k)
    }

    private const val STONE = 0xb9ae9a; private const val STONE_DARK = 0x857b6c; private const val PLASTER = 0xefe6d4; private const val ROOF = 0xa8442f; private const val SLATE = 0x4d5a6e
    private const val WOOD = 0x7a5536; private const val DARK = 0x2b2622; private const val GLOW = 0xf6d78c

    private fun Site.windows(px: Float, pz: Float, r: Float, y: Float, count: Int, turn0: Float = 0f) {
        for (i in 0 until count) { val a = turn0 + 2 * PI.toFloat() * i / count; drum(px + (r - 0.02f) * cos(a), pz + (r - 0.02f) * sin(a), y, y + 0.34f, 0.10f, 0.08f, if (i % 2 == 0) GLOW else DARK, 5) }
    }

    /** A tower of rough stone with a walk round its head and a steep hat: 5 units high. */
    private fun Site.tower(roof: Int = ROOF) {
        drum(0f, 0f, -0.8f, 3.1f, 0.86f, 0.66f, STONE, 14)
        drum(0f, 0f, 3.1f, 3.3f, 0.70f, 0.94f, STONE_DARK, 14); drum(0f, 0f, 3.3f, 3.62f, 0.94f, 0.94f, STONE, 14)
        for (i in 0 until 10) { val a = 2 * PI.toFloat() * i / 10; drum(0.86f * cos(a), 0.86f * sin(a), 3.6f, 3.84f, 0.11f, 0.11f, STONE, 4) }
        drum(0f, 0f, 3.6f, 4.0f, 0.56f, 0.56f, PLASTER, 12); drum(0f, 0f, 3.95f, 5.3f, 0.82f, 0f, roof, 14)
        windows(0f, 0f, 0.72f, 1.6f, 5); windows(0f, 0f, 0.80f, 0.6f, 4, 0.6f)
    }

    /** Three roofs one over the other on red posts, their eaves turned out. */
    private fun Site.pagoda() {
        drum(0f, 0f, -0.7f, 0.18f, 1.25f, 1.15f, STONE, 8)
        var y = 0.18f
        for (t in 0..2) {
            val w = 0.82f - 0.19f * t
            drum(0f, 0f, y, y + 0.72f, w * 0.74f, w * 0.74f, PLASTER, 8)
            for (i in 0 until 8) { val a = PI.toFloat() * (i + 0.5f) / 4; drum(w * cos(a), w * sin(a), y, y + 0.74f, 0.045f, 0.045f, 0xa83a2a, 4) }
            drum(0f, 0f, y + 0.70f, y + 0.80f, w * 1.62f, w * 1.28f, 0x3f6b62, 8); drum(0f, 0f, y + 0.80f, y + 1.12f, w * 1.28f, w * 0.58f, 0x4c7d72, 8)
            y += 1.02f
        }
        drum(0f, 0f, y, y + 0.7f, 0.07f, 0.0f, 0xd6b25c, 6)
    }

    private fun Site.cottage(roof: Int = ROOF) {
        box(-0.55f, -0.5f, -0.75f, 0.55f, 0.72f, 0.75f, PLASTER)
        roof(-0.55f, -0.75f, 0.55f, 0.75f, 0.72f, 0.68f, 0.16f, roof, PLASTER)
        box(0.18f, 0.8f, -0.42f, 0.36f, 1.62f, -0.24f, STONE_DARK)
        box(-0.12f, 0f, 0.74f, 0.14f, 0.46f, 0.77f, WOOD); box(-0.42f, 0.28f, 0.74f, -0.22f, 0.50f, 0.765f, GLOW); box(0.545f, 0.25f, -0.3f, 0.565f, 0.50f, -0.05f, GLOW); box(0.545f, 0.25f, 0.2f, 0.565f, 0.50f, 0.45f, GLOW)
        box(-0.565f, 0.25f, -0.2f, -0.545f, 0.5f, 0.05f, GLOW)
    }

    private fun Site.castle() {
        box(-1.5f, -0.8f, -1.1f, 1.5f, 0.95f, 1.1f, STONE)
        for (i in -4..4) { box(i * 0.33f - 0.09f, 0.95f, 0.98f, i * 0.33f + 0.09f, 1.12f, 1.1f, STONE); box(i * 0.33f - 0.09f, 0.95f, -1.1f, i * 0.33f + 0.09f, 1.12f, -0.98f, STONE) }
        for ((px, pz, h) in listOf(Triple(-1.5f, 1.1f, 2.1f), Triple(1.5f, 1.1f, 2.5f), Triple(1.5f, -1.1f, 1.9f), Triple(-1.5f, -1.1f, 2.3f))) {
            drum(px, pz, -0.9f, h, 0.44f, 0.38f, STONE, 10); drum(px, pz, h, h + 0.12f, 0.38f, 0.52f, STONE_DARK, 10); drum(px, pz, h + 0.10f, h + 1.05f, 0.54f, 0f, SLATE, 10); windows(px, pz, 0.40f, h - 0.75f, 4, 0.4f)
        }
        box(-0.55f, 0.9f, -0.6f, 0.55f, 2.6f, 0.5f, PLASTER); roof(-0.55f, -0.6f, 0.55f, 0.5f, 2.6f, 0.9f, 0.1f, SLATE, PLASTER)
        drum(0.75f, -0.3f, 0.5f, 3.7f, 0.34f, 0.28f, STONE, 10); drum(0.75f, -0.3f, 3.65f, 4.9f, 0.46f, 0f, SLATE, 10)
        for (i in 0..2) box(-0.40f + 0.32f * i, 1.6f, 0.49f, -0.24f + 0.32f * i, 2.05f, 0.52f, GLOW)
        box(-0.26f, -0.1f, 1.09f, 0.26f, 0.55f, 1.12f, DARK)
    }

    private fun Site.mill() {
        drum(0f, 0f, -0.6f, 2.0f, 0.80f, 0.52f, PLASTER, 10); drum(0f, 0f, 2.0f, 2.1f, 0.62f, 0.62f, WOOD, 10); drum(0f, 0f, 2.1f, 2.75f, 0.60f, 0f, 0x6b4630, 10)
        windows(0f, 0f, 0.64f, 1.0f, 3); box(-0.16f, 0f, 0.62f, 0.16f, 0.6f, 0.78f, WOOD)
        // The shaft; the sails turn on its end (`hub`).
        box(-0.05f, 2.12f, 0.2f, 0.05f, 2.22f, 0.78f, WOOD)
    }

    /** Four sails in the plane across +z, about their middle. */
    private fun sails(): WorldMesh {
        val m = MeshBuilder(); val s = Site(m, 0f, 0f, 0f, 0f, 1f)
        for (i in 0..3) {
            val a = PI.toFloat() * i / 2; val c = cos(a); val d = sin(a)
            fun p(u: Float, v: Float, z: Float) = floatArrayOf(u * c - v * d, u * d + v * c, z)
            fun strip(u0: Float, v0: Float, u1: Float, v1: Float, z: Float, rgb: Int) {
                s.quad(p(u0, v0, z) + p(u1, v0, z) + p(u1, v1, z) + p(u0, v1, z), rgb); s.quad(p(u1, v0, z - 0.02f) + p(u0, v0, z - 0.02f) + p(u0, v1, z - 0.02f) + p(u1, v1, z - 0.02f), rgb)
            }
            strip(0f, -0.035f, 1.75f, 0.035f, 0.04f, WOOD); strip(0.35f, 0.035f, 1.72f, 0.40f, 0.02f, 0xf1e8d6)
        }
        return m.build()
    }

    /** A balloon one unit wide in its half, its basket hanging under it; its middle at the origin. */
    private fun balloon(): WorldMesh {
        val m = MeshBuilder(); val s = Site(m, 0f, 0f, 0f, 0f, 1f)
        val line = arrayOf(-1.28f to 0.22f, -1.0f to 0.46f, -0.62f to 0.78f, -0.2f to 0.96f, 0.2f to 1.0f, 0.55f to 0.88f, 0.82f to 0.60f, 0.97f to 0.26f, 1.0f to 0.01f)
        for (i in 0 until line.size - 1) s.drum(0f, 0f, line[i].first, line[i + 1].first, line[i].second, line[i + 1].second, if (i == 3) 0xf4ead2 else 0xd8503c, 16, other = if (i == 3) 0xe9a23b else 0xf4ead2)
        s.box(-0.15f, -1.95f, -0.15f, 0.15f, -1.72f, 0.15f, 0x9a6b3c)
        for ((x, z) in listOf(-0.14f to -0.14f, 0.14f to -0.14f, 0.14f to 0.14f, -0.14f to 0.14f)) s.box(x - 0.012f, -1.74f, z - 0.012f, x + 0.012f, -1.2f, z + 0.012f, WOOD)
        return m.build()
    }

    /** Planks on ropes that sag between two places. */
    private fun bridge(m: MeshBuilder, a: FloatArray, b: FloatArray) {
        val dx = b[0] - a[0]; val dz = b[2] - a[2]; val l = hypot(dx, dz); val s = Site(m, 0f, 0f, 0f, 0f, 1f)
        val ux = dx / l; val uz = dz / l; val n = (l / 0.022f).toInt(); val sag = 0.10f * l
        fun p(t: Float, side: Float, up: Float): FloatArray = floatArrayOf(a[0] + dx * t - uz * side, a[1] + (b[1] - a[1]) * t - sag * 4 * t * (1 - t) + up, a[2] + dz * t + ux * side)
        for (i in 0 until n) {
            val t0 = (i + 0.08f) / n; val t1 = (i + 0.86f) / n; val w = 0.030f
            s.quad(p(t0, w, 0f) + p(t1, w, 0f) + p(t1, -w, 0f) + p(t0, -w, 0f), if (i % 3 == 0) 0x8a6340 else WOOD); s.quad(p(t0, -w, -0.004f) + p(t1, -w, -0.004f) + p(t1, w, -0.004f) + p(t0, w, -0.004f), DARK, 0.6f)
        }
        val rail = 24
        for (side in floatArrayOf(-0.031f, 0.031f)) for (i in 0 until rail) {
            val t0 = i / rail.toFloat(); val t1 = (i + 1f) / rail; val h = 0.036f; val r = 0.0022f
            for (f in intArrayOf(1, -1)) { s.quad(if (f > 0) p(t0, side, h) + p(t1, side, h) + p(t1, side, h + 2 * r) + p(t0, side, h + 2 * r) else p(t1, side, h) + p(t0, side, h) + p(t0, side, h + 2 * r) + p(t1, side, h + 2 * r), 0xb79a6c)
                s.quad(if (f > 0) p(t0, side, 0f) + p(t0 + 0.004f / l, side, 0f) + p(t0 + 0.004f / l, side, h) + p(t0, side, h) else p(t0 + 0.004f / l, side, 0f) + p(t0, side, 0f) + p(t0, side, h) + p(t0 + 0.004f / l, side, h), 0xb79a6c) }
        }
    }

    /** Small islands hanging in the air: bearing, distance, height of the grass, half their width, what stands on them. */
    private val ISLETS = arrayOf(floatArrayOf(0.75f, 6.4f, 1.12f, 0.46f), floatArrayOf(2.55f, 7.6f, 1.18f, 0.55f), floatArrayOf(4.15f, 5.9f, 1.04f, 0.42f), floatArrayOf(5.45f, 8.8f, 1.10f, 0.62f))

    fun build(rock: Massifs.Group): Sights {
        val parts = Array(BRIDGE + 1) { MeshBuilder() }
        val green = MeshBuilder()
        val falls = Array(REST + 1) { Cascades.Builder() }; val poured = IntArray(REST + 1)
        val tops = ArrayList<FloatArray>()

        // --- the near rocks: water down the side that looks to the house, and something on each top
        for ((k, site) in near.withIndex()) {
            val sx = site.x.toFloat(); val sz = site.z.toFloat()
            val slice = WorldMesh(rock.rock.positions, FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0), rock.rock.indices.copyOfRange(rock.rockStarts[k], rock.rockStarts[k + 1]))
            val hull = Hull(slice) { _, _ -> true }
            val home = atan2(-sz, -sx)
            val turns = floatArrayOf(0.15f, -0.35f, 0.65f, -0.85f, 1.15f, -1.35f)
            var last = 9f
            for (t in turns) {
                if (poured[k] == 2) break
                if (abs(t - last) < 0.7f) continue
                val a = home + t
                if (fall(falls[k], hull, sx, sz, cos(a), sin(a), if (poured[k] == 0) 0.050f else 0.026f, CloudSea.heightAt(sx + cos(a) * site.foot.toFloat(), sz + sin(a) * site.foot.toFloat()) - 0.05f, (k * 0.137f + 0.31f * poured[k] + 0.05f) % 1f, 1.25f, true)) { poured[k]++; last = t }
            }
            // The highest level place.
            var best = -9f; var bx = sx; var bz = sz
            for (i in 0 until 60) {
                val a = i * 2.399963f; val r = (0.55 * site.foot).toFloat() * sqrt(i / 60f)
                val x = sx + r * cos(a); val z = sz + r * sin(a); val y = hull.height(x, z)
                if (y.isNaN()) continue
                var drop = 0f
                for (q in 0..5) { val h = hull.height(x + 0.04f * cos(q * 1.0472f), z + 0.04f * sin(q * 1.0472f)); drop = max(drop, if (h.isNaN()) 0.5f else y - h) }
                val score = y - 2.2f * drop
                if (score > best) { best = score; bx = x; bz = z }
            }
            val y = hull.height(bx, bz).let { if (it.isNaN()) hull.top else it }
            tops += floatArrayOf(bx, y, bz)
            val room = (CloudSea.CAMERA_CLEARANCE.toFloat() - 0.05f - y).coerceAtLeast(0.05f)
            val face = home - PI.toFloat() / 2
            when (k) {
                0 -> Site(parts[k], bx, y, bz, face, min(0.046f, room / 5.4f)).tower()
                1 -> Site(parts[k], bx, y, bz, face, min(0.050f, room / 1.9f)).let { it.cottage(); it.at(1.9f, -0.7f).cottage(0x8a5a34) }
                2 -> Site(parts[k], bx, y, bz, face, min(0.052f, room / 4.2f)).pagoda()
                3 -> Site(parts[k], bx, y, bz, face, min(0.042f, room / 5.4f)).tower(SLATE)
                else -> Site(parts[k], bx, y, bz, face, min(0.050f, room / 1.9f)).cottage(if (k % 2 == 0) ROOF else 0x7d6a3a)
            }
        }

        // --- a rope bridge between the two near rocks that stand closest
        var pair = intArrayOf(0, 0); var gap = Float.MAX_VALUE
        for (a in near.indices) for (b in a + 1 until near.size) { val d = hypot(tops[a][0] - tops[b][0], tops[a][2] - tops[b][2]); if (d < gap) { gap = d; pair = intArrayOf(a, b) } }
        if (gap < 3.2f) {
            fun edge(from: FloatArray, to: FloatArray): FloatArray {
                val site = near[tops.indexOf(from)]; val k = near.indexOf(site)
                val hull = Hull(WorldMesh(rock.rock.positions, FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0), rock.rock.indices.copyOfRange(rock.rockStarts[k], rock.rockStarts[k + 1]))) { _, _ -> true }
                val l = hypot(to[0] - from[0], to[2] - from[2]); val ux = (to[0] - from[0]) / l; val uz = (to[2] - from[2]) / l
                var r = 0.05f; var y = from[1]
                while (r < l) { val h = hull.height(from[0] + ux * (r + 0.02f), from[2] + uz * (r + 0.02f)); if (h.isNaN() || h < from[1] - 0.10f) break; y = h; r += 0.02f }
                val p = floatArrayOf(from[0] + ux * r, y + 0.012f, from[2] + uz * r)
                val s = Site(parts[BRIDGE], p[0], p[1], p[2], 0f, 1f)
                for (e in floatArrayOf(-0.034f, 0.034f)) s.drum(-uz * e, ux * e, -0.06f, 0.075f, 0.007f, 0.006f, WOOD, 6)
                return p
            }
            bridge(parts[BRIDGE], edge(tops[pair[0]], tops[pair[1]]), edge(tops[pair[1]], tops[pair[0]]))
        }

        // --- the rocks farther out: broad falls, a castle on the best of them
        var castle = false
        for (site in Massifs.sites) if (site.kind == Massifs.Kind.MIDDLE && site.distance < 12.5) {
            val sx = site.x.toFloat(); val sz = site.z.toFloat(); val far = (site.foot * 1.35).toFloat()
            val hull = Hull(rock.rock) { x, z -> hypot(x - sx, z - sz) < far }
            val home = atan2(-sz, -sx); val coarse = (0.55 * site.distance).toFloat().coerceIn(2f, 6f)
            for (t in floatArrayOf(0.1f, -0.45f, 0.6f, -0.9f)) {
                val a = home + t
                if (fall(falls[REST], hull, sx, sz, cos(a), sin(a), (0.014 * site.distance).toFloat().coerceIn(0.06f, 0.14f), CloudSea.heightAt(sx + cos(a) * site.foot.toFloat(), sz + sin(a) * site.foot.toFloat()) - 0.06f, (site.seed * 0.217f) % 1f, coarse, true)) { poured[REST]++; break }
            }
            if (!castle && site.distance > 5.0) {
                val y = hull.height(sx, sz)
                val k = min(0.017f * site.distance.toFloat(), (CloudSea.CAMERA_CLEARANCE.toFloat() - 0.06f - y) / 5f)
                if (!y.isNaN() && k > 0.05f) { Site(parts[REST], sx, y, sz, home - PI.toFloat() / 2, k).castle(); castle = true }
            }
        }
        for (site in Massifs.sites) if (site.kind == Massifs.Kind.ISLAND) {
            val sx = site.x.toFloat(); val sz = site.z.toFloat(); val hull = Hull(rock.rock) { x, z -> hypot(x - sx, z - sz) < site.foot * 1.5 }
            val home = atan2(-sz, -sx)
            for ((i, t) in floatArrayOf(-0.4f, 0.5f).withIndex()) {
                val a = home + t
                if (fall(falls[REST], hull, sx, sz, cos(a), sin(a), if (i == 0) 0.20f else 0.11f, (site.crown * 0.12).toFloat(), 0.21f + 0.37f * i, 8f, true)) poured[REST]++
            }
        }

        // --- islets: the owner's own kind of rock, a hand wide
        val small = FloatingIsland.build(Plot(PlotShape.CUSTOM, 15.0, 13.0, 14.0, 12.0), 1e6f, 3.7f)
        val stones = ArrayList<WorldMesh>(); val plants = ArrayList<WorldMesh>()
        var hub = FloatArray(6)
        for ((i, l) in ISLETS.withIndex()) {
            val cx = l[1] * cos(l[0]); val cz = l[1] * sin(l[0]); val k = l[3] / 14f; val turn = i * 1.9f; val c = cos(turn); val s = sin(turn)
            fun place(m: WorldMesh): WorldMesh {
                val p = FloatArray(m.positions.size); val n = FloatArray(p.size)
                for (v in p.indices step 3) {
                    p[v] = cx + (m.positions[v] * c - m.positions[v + 2] * s) * k; p[v + 1] = l[2] + m.positions[v + 1] * k; p[v + 2] = cz + (m.positions[v] * s + m.positions[v + 2] * c) * k
                    n[v] = m.normals[v] * c - m.normals[v + 2] * s; n[v + 1] = m.normals[v + 1]; n[v + 2] = m.normals[v] * s + m.normals[v + 2] * c
                }
                return WorldMesh(p, n, m.colours, m.places, FloatArray(m.vertexCount) { MeshBuilder.NO_CLOUD }, m.indices)
            }
            val stone = place(small.rock); stones += stone; plants += place(small.leaves)
            val home = atan2(-cz, -cx); val face = home - PI.toFloat() / 2
            val y = l[2] - 0.45f * k
            // Trees behind, whatever stands there in front.
            val wood = MeshBuilder(); val g = Greenery(wood, 40 + i)
            for (q in 0 until 13) {
                val a = home + PI.toFloat() + (Scenery.hash01(i * 91 + q).toFloat() - 0.5f) * 3.6f; val r = l[3] * (0.35f + 0.45f * Scenery.hash01(i * 57 + q * 3).toFloat())
                val size = l[3] * (0.12f + 0.12f * Scenery.hash01(i * 33 + q * 7).toFloat())
                g.bush(cx + r * cos(a), y + size * 0.75f, cz + r * sin(a), size, size * 1.15f, 7, 0.95f, 0.2f + 0.5f * Scenery.hash01(q + i * 11).toFloat(), 1, MeshBuilder.NO_CLOUD)
            }
            plants += wood.build()
            val base = Site(parts[REST], cx, y, cz, face, 0.075f)
            when (i) {
                0 -> { base.at(-0.9f, 0f).cottage(); base.at(1.3f, 0.8f).cottage(0x8a5a34) }
                1 -> { base.mill(); val q = 0.075f; hub = floatArrayOf(cx - 0.80f * q * sin(face), y + 2.17f * q, cz + 0.80f * q * cos(face), cos(home), sin(home), q) }
                2 -> base.pagoda()
                else -> { base.tower(); base.at(2.0f, 0.4f).cottage(SLATE) }
            }
            val hull = Hull(stone) { _, _ -> true }
            for ((j, t) in floatArrayOf(-0.75f, 0.9f).withIndex()) {
                val a = home + t
                if (fall(falls[REST], hull, cx, cz, cos(a), sin(a), if (j == 0) 0.055f else 0.03f, l[2] - 0.95f, (0.13f + i * 0.21f + j * 0.4f) % 1f, 3f, false)) poured[REST]++
            }
        }

        val built = parts.map { it.build() }.toMutableList()
        for (m in stones) built[REST] = built[REST].with(m)
        val starts = IntArray(built.size + 1); for (i in built.indices) starts[i + 1] = starts[i] + built[i].indices.size
        return Sights(built.reduce { a, b -> a.with(b) }, starts, plants.reduce { a, b -> a.with(b) }, falls.withIndex().filter { poured[it.index] > 0 }.map { it.index to it.value.build() }, sails(), balloon(), hub, pair)
    }
}
