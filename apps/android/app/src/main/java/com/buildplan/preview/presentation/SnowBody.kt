package com.buildplan.preview.presentation

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The vertices and triangles of the snow while they are being made. A vertex stands on the bare surface; what the snow
 * adds is `rise` metres for every metre of depth, straight up, and [out] metres sideways where a lip leans over an edge
 * — both along one number, so the shader grows and melts the whole of it from the depth alone. [cap]: how much a
 * narrow thing can carry (a rail, the top of a wall), metres.
 */
internal class SnowSheet {
    var positions = FloatArray(30_000); private set
    var normals = FloatArray(30_000); private set
    /** Per vertex: sideways x, y, z and the rise, for a metre of depth. */
    var ways = FloatArray(40_000); private set
    /** Per vertex: [cap], the light that reaches it, and how level the surface under it is (1 flat, 0.7 a slope of 45°). */
    var marks = FloatArray(30_000); private set
    var vertices = 0; private set
    var indices = IntArray(60_000); private set
    /** Per triangle: the owner. */
    var owners = IntArray(20_000); private set
    var triangles = 0; private set

    fun vertex(x: Double, y: Double, z: Double, nx: Double, ny: Double, nz: Double, ox: Double, oy: Double, oz: Double, rise: Double, cap: Double, light: Double, level: Double = 1.0): Int {
        val v = vertices++
        if (v * 3 + 3 > positions.size) {
            positions = positions.copyOf(positions.size * 2); normals = normals.copyOf(normals.size * 2)
            ways = ways.copyOf(ways.size * 2); marks = marks.copyOf(marks.size * 2)
        }
        val l = 1 / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-9)
        positions[v * 3] = x.toFloat(); positions[v * 3 + 1] = y.toFloat(); positions[v * 3 + 2] = z.toFloat()
        normals[v * 3] = (nx * l).toFloat(); normals[v * 3 + 1] = (ny * l).toFloat(); normals[v * 3 + 2] = (nz * l).toFloat()
        ways[v * 4] = ox.toFloat(); ways[v * 4 + 1] = oy.toFloat(); ways[v * 4 + 2] = oz.toFloat(); ways[v * 4 + 3] = rise.toFloat()
        marks[v * 3] = cap.toFloat(); marks[v * 3 + 1] = light.toFloat(); marks[v * 3 + 2] = level.toFloat()
        return v
    }

    fun triangle(a: Int, b: Int, c: Int, owner: Int) {
        if (a == b || b == c || a == c) return
        if (triangles * 3 + 3 > indices.size) { indices = indices.copyOf(indices.size * 2); owners = owners.copyOf(owners.size * 2) }
        indices[triangles * 3] = a; indices[triangles * 3 + 1] = b; indices[triangles * 3 + 2] = c
        owners[triangles++] = owner
    }
}

/**
 * One body of snow: the smooth pillow that lies on a connected piece of open surface ([SnowGrid.connect]).
 *
 * How thick it is comes from distances: to the nearest edge it can fall over (rounded off there, with a lip leaning out
 * past the edge), to the nearest wall (blown up against it) and into the shelter of what hangs above (thinning away).
 * Low waves and a slight unevenness are laid over that. The surface under it is evened out first, so a ridge is
 * rounded and a step in the paving is a soft swell.
 *
 * The mesh is a square net, fine along the edges and wherever the snow bends, four times coarser elsewhere, cut along
 * the body's own outline; the outline is where the smoothed distance is zero, so a straight eave stays straight.
 */
internal class SnowBody(private val grid: SnowGrid, private val label: Int, private val open: Boolean) {
    private val step = grid.step
    private var i0 = 0; private var k0 = 0; private var w = 0; private var h = 0

    private var y = FloatArray(0); private var sx = FloatArray(0); private var sz = FloatArray(0); private var owner = IntArray(0)
    /** 0 nothing, 1 under the open sky, 2 in the shelter of something above, 3 a wall the snow runs into. */
    private var state = ByteArray(0)
    private var edge = FloatArray(0); private var free = FloatArray(0); private var shelter = FloatArray(0)
    private var cap = FloatArray(0); private var rise = FloatArray(0); private var surface = FloatArray(0)

    /** False when nothing worth drawing lies there. [felt] hears how much of a metre of depth lies at each point. */
    fun lay(out: SnowSheet, box: IntArray, felt: ((Double, Double, Float) -> Unit)? = null): Boolean {
        i0 = box[0] - PAD; k0 = box[1] - PAD; w = box[2] - box[0] + 1 + 2 * PAD; h = box[3] - box[1] + 1 + 2 * PAD
        val n = w * h
        y = FloatArray(n) { Float.NaN }; sx = FloatArray(n); sz = FloatArray(n); owner = IntArray(n) { -1 }; state = ByteArray(n)
        var cells = 0
        each { c, g ->
            if (g < 0 || !grid.has(g, label)) return@each
            val s = grid.open(g)
            y[c] = grid.y(s); sx[c] = grid.slopeX(s); sz[c] = grid.slopeZ(s); owner[c] = grid.owner(s); state[c] = OPEN
            cells++
        }
        if (cells * step * step < LEAST_AREA) return false
        val falls = BooleanArray(n); val walls = BooleanArray(n); val eaves = BooleanArray(n)
        seek(falls, walls, eaves)
        spread()
        measure(falls, walls, eaves)
        if (edge.min() > -0.3 * step) return false
        if (felt != null) for (c in state.indices) if (state[c] == OPEN || state[c] == SHELTERED) felt(grid.x(c % w + i0), grid.z(c / w + k0), rise[c])
        net(out)
        return true
    }

    private inline fun each(f: (Int, Int) -> Unit) {
        for (k in 0 until h) for (i in 0 until w) {
            val gi = i + i0; val gk = k + k0
            f(k * w + i, if (gi in 0 until grid.nx && gk in 0 until grid.nz) gk * grid.nx + gi else -1)
        }
    }

    private fun gridCell(c: Int): Int {
        val gi = c % w + i0; val gk = c / w + k0
        return if (gi in 0 until grid.nx && gk in 0 until grid.nz) gk * grid.nx + gi else -1
    }

    private inline fun around(c: Int, f: (Int) -> Unit) {
        val i = c % w; val k = c / w
        if (i > 0) f(c - 1)
        if (i < w - 1) f(c + 1)
        if (k > 0) f(c - w)
        if (k < h - 1) f(c + w)
    }

    /** What the body ends at, all the way round: a drop, a wall, or the shadow of something above it. */
    private fun seek(falls: BooleanArray, walls: BooleanArray, eaves: BooleanArray) {
        var front = IntArray(1024); var size = 0
        fun push(c: Int) { if (size == front.size) front = front.copyOf(size * 2); front[size++] = c }
        for (c in state.indices) if (state[c] == OPEN) {
            var rim = false
            around(c) { if (state[it] != OPEN) rim = true }
            if (rim) push(c)
        }
        val reach = max(2, (SHELTER / step).toInt())
        for (ring in 0..reach) {
            val now = front.copyOf(size); size = 0
            for (c in now) {
                val g = gridCell(c)
                around(c) { d ->
                    if (state[d] != 0.toByte()) return@around
                    val e = gridCell(d)
                    if (e >= 0 && grid.goesOn(e, label, y[c])) { falls[d] = true; return@around }
                    val high = e >= 0 && grid.top[e] > y[c] - 0.02f && !grid.isPane(e)
                    if (high && (grid.blocked(e, y[c]) || g >= 0 && grid.blocked(g, y[c]))) { walls[d] = true; return@around }
                    val s = if (e >= 0 && high) grid.surfaceNear(e, y[c]) else -1
                    if (s >= 0) {
                        if (ring == reach) return@around
                        y[d] = grid.y(s); sx[d] = grid.slopeX(s); sz[d] = grid.slopeZ(s); owner[d] = grid.owner(s); state[d] = SHELTERED
                        push(d)
                        return@around
                    }
                    if (state[c] != OPEN) return@around
                    falls[d] = true
                    val di = d % w - c % w; val dk = d / w - c / w
                    if (sx[c] * di + sz[c] * dk < -0.3f && abs(sx[c] * dk - sz[c] * di) < 0.6f * abs(sx[c] * di + sz[c] * dk)) eaves[d] = true
                }
            }
        }
        // The snow goes a little way into the wall it leans on, so no gap is left at its foot.
        repeat(if (step > 0.08) 1 else 2) { turn ->
            for (c in state.indices) if (walls[c] && state[c] == 0.toByte()) {
                var from = -1
                around(c) { if (state[it] in OPEN..SHELTERED || turn > 0 && state[it] == WALLED) from = it }
                if (from >= 0) { carry(from, c); state[c] = LATER }
            }
            for (c in state.indices) if (state[c] == LATER) {
                state[c] = WALLED
                if (turn == 0) around(c) { d -> if (state[d] == 0.toByte() && !falls[d]) gridCell(d).let { g -> if (g >= 0 && grid.top[g] > y[c]) walls[d] = true } }
            }
        }
    }

    /** The surface of one point carried on to the next. */
    private fun carry(from: Int, to: Int) {
        y[to] = y[from] + (sx[from] * (to % w - from % w) + sz[from] * (to / w - from / w)) * step.toFloat()
        sx[to] = sx[from]; sz[to] = sz[from]; owner[to] = owner[from]
    }

    /** Past its outline the surface runs on as it was, so heights and slopes can be read right up to the edge. */
    private fun spread() {
        repeat(PAD - 1) {
            val fresh = ArrayList<Int>()
            for (c in y.indices) if (y[c].isNaN()) {
                var from = -1
                around(c) { if (!y[it].isNaN()) from = it }
                if (from >= 0) { fresh += c; fresh += from }
            }
            for (q in fresh.indices step 2) carry(fresh[q + 1], fresh[q])
        }
    }

    /** Metres from every point to the nearest marked one; far when there is none. */
    private fun distance(marked: (Int) -> Boolean): FloatArray {
        val g = FloatArray(w * h) { if (marked(it)) 0f else FAR }
        val n = max(w, h)
        val f = FloatArray(n); val d = FloatArray(n); val v = IntArray(n); val e = FloatArray(n + 1)
        for (i in 0 until w) {
            for (k in 0 until h) f[k] = g[k * w + i]
            PlanMask.line(f, d, v, e, h)
            for (k in 0 until h) g[k * w + i] = d[k]
        }
        for (k in 0 until h) {
            for (i in 0 until w) f[i] = g[k * w + i]
            PlanMask.line(f, d, v, e, w)
            for (i in 0 until w) g[k * w + i] = (sqrt(min(d[i], FAR)) * step).toFloat()
        }
        return g
    }

    private fun soften(a: FloatArray): FloatArray {
        val t = FloatArray(a.size)
        for (k in 0 until h) for (i in 0 until w) { val c = k * w + i; t[c] = (a[if (i > 0) c - 1 else c] + 2 * a[c] + a[if (i < w - 1) c + 1 else c]) * 0.25f }
        val r = FloatArray(a.size)
        for (k in 0 until h) for (i in 0 until w) { val c = k * w + i; r[c] = (t[if (k > 0) c - w else c] + 2 * t[c] + t[if (k < h - 1) c + w else c]) * 0.25f }
        return r
    }

    /** The mean of [a] over a square [r] points to every side, of the points that have a value. */
    private fun mean(a: FloatArray, r: Int): FloatArray {
        fun pass(a: FloatArray, n: Int, lines: Int, along: Int, across: Int): FloatArray {
            val out = FloatArray(a.size) { Float.NaN }
            for (q in 0 until lines) {
                var sum = 0.0; var count = 0
                for (p in 0 until n + r) {
                    if (p < n) a[q * across + p * along].let { if (!it.isNaN()) { sum += it; count++ } }
                    if (p - 2 * r - 1 >= 0) a[q * across + (p - 2 * r - 1) * along].let { if (!it.isNaN()) { sum -= it; count-- } }
                    if (p - r >= 0 && count > 0 && !a[q * across + (p - r) * along].isNaN()) out[q * across + (p - r) * along] = (sum / count).toFloat()
                }
            }
            return out
        }
        return pass(pass(a, w, h, 1, w), h, w, w, 1)
    }

    /** The largest of [a] within [r] points. */
    private fun widest(a: FloatArray, r: Int): FloatArray {
        val t = FloatArray(a.size); val out = FloatArray(a.size)
        for (k in 0 until h) for (i in 0 until w) { var m = 0f; for (q in max(0, i - r)..min(w - 1, i + r)) m = max(m, a[k * w + q]); t[k * w + i] = m }
        for (k in 0 until h) for (i in 0 until w) { var m = 0f; for (q in max(0, k - r)..min(h - 1, k + r)) m = max(m, t[q * w + i]); out[k * w + i] = m }
        return out
    }

    private fun measure(falls: BooleanArray, walls: BooleanArray, eaves: BooleanArray) {
        val half = (step / 2).toFloat()
        val inward = distance { state[it] == 0.toByte() }; val outward = distance { state[it] != 0.toByte() }
        edge = soften(FloatArray(w * h) { if (state[it] != 0.toByte()) half - inward[it] else outward[it] - half })
        free = distance { falls[it] }
        for (c in free.indices) free[c] = max(0f, free[c] - half)
        val wall = distance { walls[it] }
        val eave = if (eaves.any { it }) distance { eaves[it] } else null
        val sky = distance { state[it] == OPEN }
        shelter = FloatArray(w * h) { c ->
            if (state[c] == SHELTERED) {
                val g = gridCell(c)
                val above = if (g >= 0) grid.top[g] - y[c] else 0f
                val drift = 1 + 0.30f * SnowNoise.at(grid.x(c % w + i0) / 0.7, grid.z(c / w + k0) / 0.7, 6).toFloat()
                val x = (sky[c] / (0.40f * above * drift).coerceIn(0.14f, SHELTER.toFloat())).coerceIn(0f, 1f)
                1 - x * x * (3 - 2 * x)
            } else 1f
        }
        // A wall that stands in the shelter has the thinned snow at its foot, not the full one.
        repeat(4) {
            for (c in state.indices) if (state[c] != OPEN && state[c] != SHELTERED) around(c) { if (state[it] != OPEN) shelter[c] = min(shelter[c], shelter[it] + 0.02f) }
        }
        shelter = soften(shelter)
        val wide = widest(FloatArray(w * h) { if (state[it] != 0.toByte()) min(free[it], 1f) else 0f }, (0.3 / step).toInt().coerceAtLeast(1))
        cap = FloatArray(w * h) { c -> wide[c].toDouble().let { if (it > 0.35) WIDE else 0.07 + 1.5 * it + 160 * max(0.0, it - 0.2).let { q -> q * q } }.toFloat() }
        // The top of a thin wall is two or three points wide: evened out it would be lost.
        for (c in edge.indices) if (state[c] == OPEN && wide[c] < 1.7f * step) edge[c] = min(edge[c], (-0.4 * step).toFloat())
        // A ridge is worn down and a valley filled, the more the deeper the snow.
        val reach = if (step > 0.08) 2 else (0.13 / step).toInt().coerceAtLeast(1)
        val even = mean(mean(y, reach), reach)
        // Rounded, or a small square cap would show the lines where its four edges are equally near.
        val broad = mean(free, (0.13 / step).toInt().coerceAtLeast(1))
        rise = FloatArray(w * h); surface = FloatArray(w * h) { Float.NaN }
        for (c in y.indices) {
            if (y[c].isNaN()) continue
            val px = grid.x(c % w + i0); val pz = grid.z(c / w + k0)
            val d = free[c].toDouble()
            val s = sqrt((sx[c] * sx[c] + sz[c] * sz[c]).toDouble())
            val round = 1 - (d / ROUND).coerceIn(0.0, 1.0)
            var b = LIP + (1 - LIP) * (1 - round * round * sqrt(sqrt(round)))
            b *= 0.90 + 0.10 * (broad[c] / 0.7).coerceAtMost(1.0)
            b *= 1 + 0.12 * SnowNoise.at(px / 2.3, pz / 2.3, 1) + 0.085 * SnowNoise.at(px / 0.85, pz / 0.85, 2) + 0.03 * SnowNoise.at(px / 0.33, pz / 0.33, 3)
            if (open) b *= 1 + 0.17 * SnowNoise.at(px / 5.7, pz / 5.7, 4)
            b *= if (s < 1.2) 1.04 - 0.24 * s else 0.752 - 0.6 * (s - 1.2)
            if (eave != null) b *= 1 + 0.17 * exp(-eave[c] / 0.45)
            val x = wall[c].toDouble()
            if (x < 1.5) b += (if (open) 0.42 * exp(-x / 0.34) else 0.22 * exp(-x / 0.2)) * (0.75 + 0.5 * SnowNoise.at(px / 0.9, pz / 0.9, 5)) * shelter[c]
            b *= shelter[c]
            val bent = ((even[c] - y[c]) / USUAL).coerceIn(-0.55, 0.7)
            rise[c] = max(b * 0.3, b + bent * b.coerceAtMost(1.0)).toFloat()
            surface[c] = y[c] + (rise[c] * capped(cap[c].toDouble(), USUAL)).toFloat()
        }
    }

    // ---------------------------------------------------------------- the net

    private fun net(out: SnowSheet) {
        val known = IntArray(w * h) { -1 }
        val rim = HashSet<Long>()
        val crossings = HashMap<Long, Int>()
        val onEdge = HashSet<Int>()
        val home = HashMap<Int, Int>()
        val near = (step * 0.28).toFloat()

        fun level(c: Int) = edge[c].let { if (abs(it) < near) 0f else it }

        /** The body at a place between the points: [edgeline]: on the outline itself. */
        fun make(px: Double, pz: Double, c: Int, edgeline: Boolean): Int {
            val gx = (at(edge, px + 1, pz) - at(edge, px - 1, pz)); val gz = (at(edge, px, pz + 1) - at(edge, px, pz - 1))
            val g = sqrt(gx * gx + gz * gz).coerceAtLeast(1e-6)
            val ux = -(at(surface, px + 1, pz) - at(surface, px - 1, pz)) / (2 * step); val uz = -(at(surface, px, pz + 1) - at(surface, px, pz - 1)) / (2 * step)
            val wx = grid.x0 + (px + i0) * step; val wz = grid.z0 + (pz + k0) * step
            val s = at(shelter, px, pz)
            val base = at(y, px, pz) - 0.035 * (1 - s) * (1 - s)
            val r = at(rise, px, pz)
            val dark = 1 - 0.3 * (1 - s) - if (edgeline) 0.04 else 0.0
            val level = 1 / sqrt(1 + at(sx, px, pz).let { it * it } + at(sz, px, pz).let { it * it })
            val loose = if (edgeline) 1 - ((at(free, px, pz) - 0.02) / 0.10).coerceIn(0.0, 1.0) else 0.0
            if (loose <= 0) return out.vertex(wx, base, wz, ux, 1.0, uz, 0.0, 0.0, 0.0, r, at(cap, px, pz), dark, level).also { if (edgeline) lips[it] = doubleArrayOf(gx / g, gz / g, 0.0, r, base, s) }
            val n = 1 / sqrt(ux * ux + uz * uz + 1)
            val lean = 0.72 * loose
            return out.vertex(wx, base, wz, ux * n + gx / g * lean, n, uz * n + gz / g * lean, 0.0, 0.0, 0.0, r, at(cap, px, pz), dark, level)
                .also { lips[it] = doubleArrayOf(gx / g, gz / g, loose, r, base, s) }
        }

        fun node(c: Int): Int {
            if (known[c] >= 0) return known[c]
            var px = (c % w).toDouble(); var pz = (c / w).toDouble()
            val zero = level(c) == 0f
            if (zero) {
                // Moved onto the outline, so no sliver of a triangle is left beside it.
                val gx = (at(edge, px + 1, pz) - at(edge, px - 1, pz)) / (2 * step); val gz = (at(edge, px, pz + 1) - at(edge, px, pz - 1)) / (2 * step)
                val q = edge[c] / (gx * gx + gz * gz).coerceAtLeast(0.25) / step
                px = (px - gx * q).coerceIn(0.0, w - 1.001); pz = (pz - gz * q).coerceIn(0.0, h - 1.001)
            }
            val v = make(px, pz, c, zero)
            if (zero) onEdge += v
            home[v] = c
            known[c] = v
            return v
        }

        fun cross(a: Int, b: Int): Int = crossings.getOrPut(min(a, b).toLong() shl 32 or max(a, b).toLong()) {
            val t = (edge[a] / (edge[a] - edge[b])).toDouble().coerceIn(0.0, 1.0)
            val v = make(a % w + (b % w - a % w) * t, a / w + (b / w - a / w) * t, if (edge[a] < 0) a else b, true)
            onEdge += v
            home[v] = if (edge[a] < 0) a else b
            v
        }

        val poly = IntArray(8)
        fun emit(size: Int, own: Int) {
            for (q in 1 until size - 1) out.triangle(poly[0], poly[q], poly[q + 1], own)
            for (q in 0 until size) { val a = poly[q]; val b = poly[(q + 1) % size]; if (a in onEdge && b in onEdge) rim += a.toLong() shl 32 or b.toLong() }
        }

        val corner = IntArray(3)
        fun cut(a: Int, b: Int, c: Int) {
            corner[0] = a; corner[1] = b; corner[2] = c
            var size = 0; var inside = 0
            for (q in 0..2) if (level(corner[q]) < 0) inside++
            if (inside == 0) return
            var own = -1
            for (q in 0..2) {
                val p = corner[q]; val r = corner[(q + 1) % 3]
                val lp = level(p); val lr = level(r)
                if (lp <= 0) poly[size++] = node(p)
                if (lp < 0) own = owner[p]
                if (lp < 0 && lr > 0 || lp > 0 && lr < 0) poly[size++] = cross(p, r)
            }
            emit(size, own)
        }

        // Blocks of the net that can be drawn whole: well inside, and even.
        val bw = (w - 1) / BLOCK; val bh = (h - 1) / BLOCK
        val whole = BooleanArray(bw * bh)
        val bend = if (open) 0.03f else 0.017f
        for (bk in 0 until bh) for (bi in 0 until bw) {
            val o = bk * BLOCK * w + bi * BLOCK
            val a = surface[o]; val b = surface[o + BLOCK]; val c = surface[o + BLOCK * w]; val d = surface[o + BLOCK * w + BLOCK]
            var fits = true
            for (k in 0..BLOCK) for (i in 0..BLOCK) {
                val q = o + k * w + i
                if (edge[q] > -0.05f || free[q] < ROUND * 1.15 || state[q] == WALLED || surface[q].isNaN()) { fits = false; break }
                val u = i.toFloat() / BLOCK; val v = k.toFloat() / BLOCK
                if (abs((a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v - surface[q]) > (if (free[q] > 0.4f) 0.032f else if (free[q] > 0.25f) bend * 1.4f else bend)) { fits = false; break }
            }
            whole[bk * bw + bi] = fits
        }
        fun isWhole(bi: Int, bk: Int) = bi in 0 until bw && bk in 0 until bh && whole[bk * bw + bi]

        for (k in 0 until h - 1) for (i in 0 until w - 1) {
            val c = k * w + i
            if (isWhole(i / BLOCK, k / BLOCK) && i / BLOCK < bw && k / BLOCK < bh) {
                if (i % BLOCK == 0 && k % BLOCK == 0) block(c, i / BLOCK, k / BLOCK, ::isWhole, ::node, out)
                continue
            }
            if (edge[c] > step && edge[c + 1] > step && edge[c + w] > step && edge[c + w + 1] > step) continue
            // The shorter bend of the two ways to halve a square.
            if (abs(surface[c] - surface[c + w + 1]) < abs(surface[c + 1] - surface[c + w])) { cut(c, c + w, c + w + 1); cut(c, c + w + 1, c + 1) }
            else { cut(c, c + w, c + 1); cut(c + 1, c + w, c + w + 1) }
        }
        hem(out, rim, home)
        lips.clear()
    }

    private val lips = HashMap<Int, DoubleArray>()

    /** A block drawn whole, with the points its finer neighbours have on their side of the seam. */
    private fun block(c: Int, bi: Int, bk: Int, isWhole: (Int, Int) -> Boolean, node: (Int) -> Int, out: SnowSheet) {
        val ring = IntArray(4 * BLOCK); var n = 0
        fun side(from: Int, by: Int, fine: Boolean) { ring[n++] = from; if (fine) for (q in 1 until BLOCK) ring[n++] = from + by * q }
        side(c, w, !isWhole(bi - 1, bk))
        side(c + BLOCK * w, 1, !isWhole(bi, bk + 1))
        side(c + BLOCK * w + BLOCK, -w, !isWhole(bi + 1, bk))
        side(c + BLOCK, -1, !isWhole(bi, bk - 1))
        val middle = c + BLOCK / 2 * (w + 1)
        val own = owner[middle]
        if (n == 4) {
            out.triangle(node(ring[0]), node(ring[1]), node(ring[2]), own); out.triangle(node(ring[0]), node(ring[2]), node(ring[3]), own)
        } else for (q in 0 until n) out.triangle(node(middle), node(ring[q]), node(ring[(q + 1) % n]), own)
    }

    /** The rounded lip: from the outline out past the edge, down, and back under against what the snow lies on. */
    private fun hem(out: SnowSheet, rim: HashSet<Long>, home: HashMap<Int, Int>) {
        val rows = HashMap<Int, IntArray>()
        fun row(v: Int): IntArray = rows.getOrPut(v) {
            val lip = lips.getValue(v)
            val (gx, gz, loose, r, base) = lip
            val s = lip[5]
            val c = home.getValue(v)
            val px = out.positions[v * 3].toDouble(); val pz = out.positions[v * 3 + 2].toDouble()
            // Downhill the snow has slid: a deeper, more uneven rim than along a verge.
            val fall = -(sx[c] * gx + sz[c] * gz)
            val down = (fall / 0.5).coerceIn(0.0, 1.0)
            val uneven = SnowNoise.at(px / 0.95, pz / 0.95, 7) * (0.28 + 0.26 * down) + SnowNoise.at(px / 0.41, pz / 0.41, 8) * (0.12 + 0.08 * down)
            val reach = (0.27 + 0.11 * down) * (1 + uneven) * loose * s
            val slope = sx[c] * gx + sz[c] * gz
            val top = max(0.05, r)
            IntArray(LIPS.size) { q ->
                val (far, high, turn, light) = LIPS[q]
                val o = reach * far
                val b = if (high >= 0) top * high * loose + top * (1 - loose) * (1 - (q + 1.0) / LIPS.size) else high * (0.4 + 0.6 * loose) * (1 + 0.8 * uneven * down) * s - 0.04 * (1 - loose)
                val lean = turn * loose
                val up = 1 - turn * turn * 0.5 - if (q >= 3) 0.9 else 0.0
                out.vertex(px - gx * (if (q == LIPS.lastIndex) 0.012 * loose else 0.0), base, pz - gz * (if (q == LIPS.lastIndex) 0.012 * loose else 0.0),
                    gx * lean - sx[c] * 0.4, up, gz * lean - sz[c] * 0.4, gx * o, slope * o * 0.8, gz * o, b, cap[c].toDouble(), 1 - (1 - light) * loose,
                    1 / sqrt(1.0 + sx[c] * sx[c] + sz[c] * sz[c]))
            }
        }
        val next = HashMap<Int, ArrayList<Int>>()
        for (e in rim) {
            val a = (e shr 32).toInt(); val b = e.toInt()
            if ((b.toLong() shl 32 or a.toLong()) !in rim) next.getOrPut(a) { ArrayList(1) } += b
        }
        // Along a straight edge the outline has far more points than a lip needs: it takes a longer step there, and a
        // fan joins the two.
        val longest = if (open) 0.32 else 0.17
        val run = IntArray(MOST_IN_STEP + 1)
        while (true) {
            val start = next.entries.firstOrNull() ?: break
            var at = start.key
            while (true) {
                var n = 0; var length = 0.0
                run[0] = at
                val (gx, gz) = lips.getValue(at)
                while (n < MOST_IN_STEP) {
                    val v = run[n]
                    val list = next[v] ?: break
                    val to = list.last()
                    val l = hypot(out.positions[to * 3] - out.positions[v * 3], out.positions[to * 3 + 2] - out.positions[v * 3 + 2])
                    val (hx, hz) = lips.getValue(to)
                    if (n > 0 && (length + l > longest || gx * hx + gz * hz < 0.965)) break
                    list.removeAt(list.lastIndex)
                    if (list.isEmpty()) next.remove(v)
                    length += l
                    run[++n] = to
                }
                if (n == 0) break
                // Inside a wall, or gone thin in a shelter: nobody sees the end of it.
                if ((0..n).all { lips.getValue(run[it])[2] == 0.0 }) { at = run[n]; continue }
                val a = row(run[0]); val b = row(run[n]); val own = owner[home.getValue(run[0])]
                val half = (n + 1) / 2
                for (q in 0 until half) out.triangle(run[q], a[0], run[q + 1], own)
                out.triangle(run[half], a[0], b[0], own)
                for (q in half until n) out.triangle(run[q], b[0], run[q + 1], own)
                for (q in 1 until a.size) { out.triangle(a[q - 1], a[q], b[q], own); out.triangle(a[q - 1], b[q], b[q - 1], own) }
                at = run[n]
            }
        }
    }

    /** [a] between the points, at a place counted in points; its own point where a neighbour has no value. */
    private fun at(a: FloatArray, px: Double, pz: Double): Double {
        val x = px.coerceIn(0.0, w - 1.001); val z = pz.coerceIn(0.0, h - 1.001)
        val i = floor(x).toInt(); val k = floor(z).toInt(); val u = x - i; val v = z - k
        val c = k * w + i
        val r = (a[c] * (1 - u) + a[c + 1] * u) * (1 - v) + (a[c + w] * (1 - u) + a[c + w + 1] * u) * v
        if (!r.isNaN()) return r
        var sum = 0.0; var n = 0
        for (q in intArrayOf(c, c + 1, c + w, c + w + 1)) if (!a[q].isNaN()) { sum += a[q]; n++ }
        return if (n > 0) sum / n else 0.0
    }

    companion object {
        private const val OPEN: Byte = 1
        private const val SHELTERED: Byte = 2
        private const val WALLED: Byte = 3
        private const val LATER: Byte = 4
        private const val PAD = 8
        private const val BLOCK = 4
        private const val FAR = 1e12f
        private const val MOST_IN_STEP = 5
        private const val LEAST_AREA = 0.035
        /** How far snow drifts in under what hangs above it, metres at most. */
        private const val SHELTER = 1.4
        /** The snow is rounded off over this much before an edge, and this much of it is left at the very edge. */
        private const val ROUND = 0.135
        private const val LIP = 0.70
        /** Wide enough to carry any depth. */
        const val WIDE = 8.0
        /** The depth the shape is made for, metres: what the normals are true at. */
        const val USUAL = 0.2

        /** The lip, row by row: how far out, how high (below 0: under the surface it lies on), where it looks, light. The last reaches
         * down past the thickness of a roof's tiles: seen from the side their ends are open, and the sky must not show there. */
        private val LIPS = arrayOf(
            doubleArrayOf(0.60, 0.84, 1.1, 1.0), doubleArrayOf(0.94, 0.50, 1.35, 0.95), doubleArrayOf(1.0, 0.16, 1.45, 0.82),
            doubleArrayOf(0.78, -0.20, 1.0, 0.60), doubleArrayOf(0.0, -0.36, 0.5, 0.42))

        /** The depth a place shows when [depth] lies on the open ground: a narrow one sheds the rest. */
        fun capped(cap: Double, depth: Double) = cap * (1 - exp(-depth / cap))
    }
}

/** Smooth lumps in −1..1 over a plan, the same everywhere the point is the same; [salt] tells the layers apart. */
internal object SnowNoise {
    fun at(x: Double, z: Double, salt: Int): Double {
        val ix = floor(x).toInt(); val iz = floor(z).toInt()
        val u = (x - ix).let { it * it * (3 - 2 * it) }; val v = (z - iz).let { it * it * (3 - 2 * it) }
        fun h(a: Int, b: Int): Double {
            var n = (ix + a) * 374761393 + (iz + b) * 668265263 + salt * 1274126177
            n = (n xor (n ushr 13)) * 1103515245
            n = n xor (n ushr 16)
            return (n and 0xffffff) / 8388607.5 - 1
        }
        return (h(0, 0) * (1 - u) + h(1, 0) * u) * (1 - v) + (h(0, 1) * (1 - u) + h(1, 1) * u) * v
    }
}
