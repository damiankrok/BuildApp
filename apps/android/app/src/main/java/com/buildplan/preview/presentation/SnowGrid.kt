package com.buildplan.preview.presentation

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What the sky sees of a set of triangles: over every point of a fine plan grid each surface that looks up, whose it
 * is and how it slopes, and the walls that rise there. Snow lies on the topmost of them and nowhere else — a floor
 * under a roof is simply not the topmost surface of its point — so nothing here knows a roof from a slab.
 *
 * Render frame, metres; plain arrays, no Android and no Filament. Made off the main thread and dropped once the snow is.
 */
internal class SnowGrid(val x0: Double, val z0: Double, val step: Double, val nx: Int, val nz: Int) {
    val size = nx * nz

    fun x(i: Int) = x0 + i * step
    fun z(k: Int) = z0 + k * step

    // Every surface over a point, newest first.
    private val head = IntArray(size) { -1 }
    private var next = IntArray(size)
    private var height = FloatArray(size)
    private var facet = IntArray(size)
    private var count = 0

    // A facet is one triangle: its slope along x and z, its owner and what it is.
    private var slopeX = FloatArray(1024); private var slopeZ = FloatArray(1024)
    private var ownerOf = IntArray(1024); private var kindOf = ByteArray(1024)
    private var facets = 0

    // The walls over a point: from which height to which.
    private val wallHead = IntArray(size) { -1 }
    private var wallNext = IntArray(1024)
    private var wallLow = FloatArray(1024); private var wallHigh = FloatArray(1024)
    private var walls = 0

    /** The highest thing over a point, whichever way it faces, and the highest that looks up. */
    val top = FloatArray(size) { NOTHING }
    private val up = IntArray(size) { -1 }

    fun facet(sx: Float, sz: Float, owner: Int, kind: Byte): Int {
        if (facets == slopeX.size) {
            slopeX = slopeX.copyOf(facets * 2); slopeZ = slopeZ.copyOf(facets * 2)
            ownerOf = ownerOf.copyOf(facets * 2); kindOf = kindOf.copyOf(facets * 2)
        }
        slopeX[facets] = sx; slopeZ[facets] = sz; ownerOf[facets] = owner; kindOf[facets] = kind
        return facets++
    }

    fun put(c: Int, y: Float, facet: Int) {
        if (count == next.size) { next = next.copyOf(count * 2); height = height.copyOf(count * 2); this.facet = this.facet.copyOf(count * 2) }
        next[count] = head[c]; height[count] = y; this.facet[count] = facet
        head[c] = count
        if (up[c] < 0 || y > height[up[c]]) up[c] = count
        if (y > top[c]) top[c] = y
        count++
    }

    /**
     * One triangle of [owner]. [lift] is laid on along the normal: the tiles standing on a roof's plane.
     * [onlyNew]: only over points where [owner] has no surface yet (the tiles that reach past the plane's edge).
     */
    fun add(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, cx: Double, cy: Double, cz: Double,
            owner: Int, kind: Byte, lift: Double = 0.0, onlyNew: Boolean = false) {
        val ux = bx - ax; val uy = by - ay; val uz = bz - az; val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        val gx = uy * vz - uz * vy; val gy = uz * vx - ux * vz; val gz = ux * vy - uy * vx
        val l = sqrt(gx * gx + gy * gy + gz * gz)
        if (l < 1e-9) return
        if (abs(gy) < STEEP * l) { if (!onlyNew) wall(ax, ay, az, bx, by, bz, cx, cy, cz); return }
        val sx = -gx / gy; val sz = -gz / gy
        // The side of a tile is no place for snow, and must not take the point from its face.
        if (onlyNew && slope(sx, sz) > STEEPEST) return
        val rise = lift * l / abs(gy)
        val looksUp = gy > 0
        var f = -1
        val s = if (looksUp) -1.0 else 1.0
        val i0 = max(0, ceil((min(ax, min(bx, cx)) - x0) / step - 1e-6).toInt()); val i1 = min(nx - 1, floor((max(ax, max(bx, cx)) - x0) / step + 1e-6).toInt())
        val k0 = max(0, ceil((min(az, min(bz, cz)) - z0) / step - 1e-6).toInt()); val k1 = min(nz - 1, floor((max(az, max(bz, cz)) - z0) / step + 1e-6).toInt())
        for (k in k0..k1) for (i in i0..i1) {
            val px = x(i); val pz = z(k)
            if (s * (ux * (pz - az) - uz * (px - ax)) < -1e-9 || s * ((cx - bx) * (pz - bz) - (cz - bz) * (px - bx)) < -1e-9 ||
                s * ((ax - cx) * (pz - cz) - (az - cz) * (px - cx)) < -1e-9) continue
            val y = (ay + sx * (px - ax) + sz * (pz - az) + rise).toFloat()
            val c = k * nx + i
            if (!looksUp) { if (y > top[c]) top[c] = y; continue }
            if (onlyNew) { if (owns(c, owner)) continue; past[c] = true }
            if (f < 0) f = facet(sx.toFloat(), sz.toFloat(), owner, if (carries(kind) && slope(sx, sz) > STEEPEST) BARE else kind)
            put(c, y, f)
        }
    }

    fun add(p: FloatArray, first: Int, count: Int, owner: Int, kind: Byte, lift: Double = 0.0, onlyNew: Boolean = false) {
        for (v in first until first + count - 2 step 3) {
            val i = v * 3
            add(p[i].toDouble(), p[i + 1].toDouble(), p[i + 2].toDouble(), p[i + 3].toDouble(), p[i + 4].toDouble(), p[i + 5].toDouble(),
                p[i + 6].toDouble(), p[i + 7].toDouble(), p[i + 8].toDouble(), owner, kind, lift, onlyNew)
        }
    }

    /** The points only the tiles reach, past the edge of their roof's plane. */
    private val past = BooleanArray(size)

    /** The tails of tiles are round; the snow lies over them in one line. Fills the notches between tails along a row or a column. */
    fun bridge() {
        val reach = (0.3 / step).toInt()
        fun line(start: Int, by: Int, n: Int) {
            var last = -1
            for (q in 0 until n) {
                val c = start + q * by
                if (!past[c]) continue
                if (last in q - reach until q - 1) {
                    val a = up[start + last * by]; val b = up[c]
                    if (ownerOf[facet[a]] == ownerOf[facet[b]] && abs(height[a] - height[b]) < STEP_UP) for (g in last + 1 until q) {
                        val y = height[a] + (height[b] - height[a]) * (g - last) / (q - last)
                        if (top[start + g * by] < y) put(start + g * by, y, facet[a])
                    }
                }
                last = q
            }
        }
        for (k in 0 until nz) line(k * nx, 1, nx)
        for (i in 0 until nx) line(i, nx, nz)
    }

    private fun carries(kind: Byte) = kind == SNOW || kind == SLAB

    private fun slope(sx: Double, sz: Double) = sqrt(sx * sx + sz * sz)

    private fun owns(c: Int, owner: Int): Boolean {
        var n = head[c]
        while (n >= 0) { if (ownerOf[facet[n]] == owner) return true; n = next[n] }
        return false
    }

    /** A steep triangle, as the heights it spans over each point its plan line passes. */
    private fun wall(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, cx: Double, cy: Double, cz: Double) {
        val px = doubleArrayOf(ax, bx, cx); val py = doubleArrayOf(ay, by, cy); val pz = doubleArrayOf(az, bz, cz)
        val wx = px.max() - px.min(); val wz = pz.max() - pz.min()
        val along = if (wx >= wz) px else pz
        val lo = along.min(); val hi = along.max()
        val n = ceil((hi - lo) / (step * 0.7)).toInt().coerceAtLeast(1)
        for (q in 0..n) {
            val t = lo + (hi - lo) * q / n
            var y0 = Double.MAX_VALUE; var y1 = -Double.MAX_VALUE; var x = 0.0; var z = 0.0; var hits = 0
            for (e in 0..2) {
                val g = (e + 1) % 3
                val a = along[e]; val b = along[g]
                if (t < min(a, b) - 1e-9 || t > max(a, b) + 1e-9) continue
                val steps = if (abs(b - a) < 1e-9) doubleArrayOf(0.0, 1.0) else doubleArrayOf((t - a) / (b - a))
                for (u in steps) {
                    val y = py[e] + (py[g] - py[e]) * u
                    y0 = min(y0, y); y1 = max(y1, y); x += px[e] + (px[g] - px[e]) * u; z += pz[e] + (pz[g] - pz[e]) * u; hits++
                }
            }
            if (hits == 0 || y1 - y0 < 0.01) continue
            val i = Math.round((x / hits - x0) / step).toInt(); val k = Math.round((z / hits - z0) / step).toInt()
            if (i !in 0 until nx || k !in 0 until nz) continue
            if (walls == wallNext.size) { wallNext = wallNext.copyOf(walls * 2); wallLow = wallLow.copyOf(walls * 2); wallHigh = wallHigh.copyOf(walls * 2) }
            val c = k * nx + i
            wallNext[walls] = wallHead[c]; wallLow[walls] = y0.toFloat(); wallHigh[walls] = y1.toFloat()
            wallHead[c] = walls++
        }
    }

    /** Whether something upright stands on a surface at [y]: snow does not drift through it. */
    fun blocked(c: Int, y: Float): Boolean {
        var n = wallHead[c]
        while (n >= 0) { if (wallLow[n] < y + 0.13f && wallHigh[n] > y + 0.07f) return true; n = wallNext[n] }
        return false
    }

    /** The surface at about height [y] over a point, whatever stands above it; −1 when there is none. */
    fun surfaceNear(c: Int, y: Float): Int {
        var n = head[c]; var best = -1; var off = STEP_UP
        while (n >= 0) {
            val d = abs(height[n] - y)
            if (d < off && carries(kindOf[facet[n]])) { off = d; best = n }
            n = next[n]
        }
        return best
    }

    /** The surface the sky sees over a point, when snow can lie on it; −1 otherwise. */
    fun open(c: Int): Int {
        val n = up[c]
        return if (n >= 0 && height[n] > top[c] - 0.02f && carries(kindOf[facet[n]])) n else -1
    }

    fun isPane(c: Int) = up[c].let { it >= 0 && height[it] > top[c] - 0.02f && kindOf[facet[it]] == PANE }

    fun y(n: Int) = height[n]
    fun slopeX(n: Int) = slopeX[facet[n]]
    fun slopeZ(n: Int) = slopeZ[facet[n]]
    fun owner(n: Int) = ownerOf[facet[n]]

    /** The number of the body of snow over each point (0: none), and how many there are. */
    val label = IntArray(size)
    var bodies = 0
        private set

    /** Points next to one another belong to one body when the surface runs on between them. */
    fun connect() {
        val stack = IntArray(size)
        for (start in 0 until size) {
            if (label[start] != 0 || open(start) < 0) continue
            val name = ++bodies
            var depth = 0
            stack[depth++] = start
            label[start] = name
            while (depth > 0) {
                val c = stack[--depth]
                val a = open(c)
                val i = c % nx; val k = c / nx
                for (way in 0..3) {
                    val di = if (way == 0) -1 else if (way == 1) 1 else 0; val dk = if (way == 2) -1 else if (way == 3) 1 else 0
                    if (i + di !in 0 until nx || k + dk !in 0 until nz) continue
                    val d = c + di + dk * nx
                    if (label[d] != 0) continue
                    val b = open(d)
                    if (b < 0 || kindOf[facet[a]] != kindOf[facet[b]]) continue
                    val expected = 0.5f * ((slopeX(a) + slopeX(b)) * di + (slopeZ(a) + slopeZ(b)) * dk) * step.toFloat()
                    if (abs(y(b) - y(a) - expected) > STEP_UP) continue
                    label[d] = name
                    stack[depth++] = d
                }
            }
        }
        join()
        part()
    }

    /** The body a point lies in besides its own: where two halves of one overlap ([part]). */
    private val also = IntArray(size)

    /** The bodies as they were before they were parted. */
    private val whole = IntArray(size)

    /** Whether another half of the body [name] goes on from there at height [y]: no edge, and no shelter either. */
    fun goesOn(c: Int, name: Int, y: Float): Boolean {
        if (label[c] == 0 || label[c] == name || abs(height[open(c)] - y) > 2 * STEP_UP) return false
        return whole[c] == (origin[name] ?: name)
    }
    private val origin = HashMap<Int, Int>()

    /** Whether the body [name] has snow over a point. */
    fun has(c: Int, name: Int) = label[c] == name || also[c] == name

    /** The bodies over a point, each once. */
    inline fun named(c: Int, f: (Int) -> Unit) { val a = label[c]; if (a != 0) f(a); second(c).let { if (it != 0 && it != a) f(it) } }
    fun second(c: Int) = also[c]

    /**
     * One body may lie on both sides of a cliff: the snow on a dormer runs on into that of the roof behind it, and before
     * its window the same snow lies a man's height lower (OWNER, 1422: "okno na jaskółce jest zaśnieżone … tylko z góry
     * pada"). A pillow over both would hang down the wall. So such a body is parted: what is nearer to the brink of a cliff
     * from what is nearer to its foot. Where the two run into each other the upper one goes on a little over the lower, so no seam is seen.
     */
    private fun part() {
        val side = ByteArray(size); var front = IntArray(1024); var many = 0
        fun push(c: Int) { if (many == front.size) front = front.copyOf(many * 2); front[many++] = c }
        label.copyInto(whole)
        fun next(c: Int, f: (Int) -> Unit) {
            val i = c % nx
            if (i > 0) f(c - 1); if (i < nx - 1) f(c + 1); if (c >= nx) f(c - nx); if (c < size - nx) f(c + nx)
        }
        /** How far [d] lies over [c] beyond what the slope of either says. */
        fun drop(c: Int, d: Int): Float {
            val a = open(c); val b = open(d)
            if (a < 0 || b < 0) return 0f
            val di = d % nx - c % nx; val dk = d / nx - c / nx
            return y(b) - y(a) - 0.5f * ((slopeX(a) + slopeX(b)) * di + (slopeZ(a) + slopeZ(b)) * dk) * step.toFloat()
        }
        // The top of a wall and the edge of a roof's trim carry nothing: the other side is looked for over them.
        val gap = max(2, ceil(0.22 / step).toInt())
        fun cliff(c: Int): Float {
            val i = c % nx; val k = c / nx
            for (way in 0..3) for (q in 1..gap) {
                val di = if (way == 0) -q else if (way == 1) q else 0; val dk = if (way == 2) -q else if (way == 3) q else 0
                if (i + di !in 0 until nx || k + dk !in 0 until nz) break
                val d = c + di + dk * nx
                if (label[d] == 0) continue
                if (label[d] == label[c]) { val by = drop(c, d); if (abs(by) > CLIFF) return by }
                break
            }
            return 0f
        }
        for (c in 0 until size) if (label[c] != 0) cliff(c).let { if (it != 0f) { side[c] = if (it < 0) BRINK else FOOT; push(c) } }
        if (many == 0) return
        val steep = BooleanArray(size).also { for (q in 0 until many) it[front[q]] = true }
        var at = 0
        while (at < many) {
            val c = front[at++]
            next(c) { d -> if (label[d] == label[c] && side[d] == 0.toByte() && abs(drop(c, d)) <= STEP_UP) { side[d] = side[c]; push(d) } }
        }
        val upper = HashMap<Int, Int>()
        for (c in 0 until size) if (side[c] == BRINK) label[c] = upper.getOrPut(whole[c]) { (++bodies).also { origin[it] = whole[c] } }
        // The upper one a little way on over the lower, never as far as another cliff.
        var rim = IntArray(size); var n = 0
        for (c in 0 until size) if (label[c] != 0) next(c) { d -> if (label[c] == whole[c] && whole[d] == whole[c] && label[d] != label[c] && also[c] == 0 && !steep[c] && abs(drop(c, d)) <= STEP_UP) { also[c] = label[d]; rim[n++] = c } }
        repeat((OVERLAP / step).toInt()) {
            val now = rim.copyOf(n); n = 0
            for (c in now) next(c) { d ->
                if (label[d] != label[c] || also[d] != 0 || abs(drop(c, d)) > STEP_UP) return@next
                if (!steep[d]) { also[d] = also[c]; rim[n++] = d }
            }
        }
    }

    /** Snow drifts in under something as narrow as a beam from both sides and meets: those two are one body. */
    private fun join() {
        val same = IntArray(bodies + 1) { it }
        fun root(a: Int): Int { var r = a; while (same[r] != r) { same[r] = same[same[r]]; r = same[r] }; return r }
        val reach = (0.6 / step).toInt()
        for (c in 0 until size) {
            if (label[c] == 0) continue
            val i = c % nx; val k = c / nx
            for (down in 0..1) {
                val room = if (down == 0) nx - 1 - i else nz - 1 - k
                val by = if (down == 0) 1 else nx
                if (room == 0 || label[c + by] == label[c]) continue
                var y = y(open(c))
                for (q in 1..min(reach, room)) {
                    val d = c + q * by
                    val n = surfaceNear(d, y)
                    if (n < 0 || blocked(d, y) || kindOf[facet[n]] != kindOf[facet[open(c)]]) break
                    y = height[n]
                    // Still under it: what the sky sees here is the thing above.
                    if (top[d] > y + 0.3f) continue
                    if (q == 1 || label[d] == 0 || abs(y(open(d)) - y) >= STEP_UP || kindOf[facet[open(d)]] != kindOf[facet[n]]) break
                    same[root(label[d])] = root(label[c])
                    break
                }
            }
        }
        for (c in 0 until size) if (label[c] != 0) label[c] = root(label[c])
    }

    companion object {
        const val NOTHING = -1e9f
        /** What a triangle is to the snow: it lies on it, slides off it, or melts on it (the glass of a roof window). */
        const val SNOW: Byte = 0
        const val BARE: Byte = 1
        const val PANE: Byte = 2
        /** Snow lies on it as a body of its own: a bare slab stays a low step in a white plot, not lost under it. */
        const val SLAB: Byte = 3
        /** Upright: below this the triangle is a wall, not a surface. */
        private const val STEEP = 0.17
        /** Rise over run past which snow does not stay (about 63°). */
        const val STEEPEST = 1.95
        /** A step the snow runs over without a break: a paving slab on the lawn, a board, a roof's edge trim. */
        const val STEP_UP = 0.09f
        /** A step the snow does not hang over: higher than a terrace, lower than any wall. */
        private const val CLIFF = 0.24f
        /** How far two halves of a parted body lie over one another, metres. */
        private const val OVERLAP = 0.6
        private const val BRINK: Byte = 1
        private const val FOOT: Byte = 2

        fun over(minX: Double, minZ: Double, maxX: Double, maxZ: Double, finest: Double, most: Int): SnowGrid {
            val w = maxX - minX; val d = maxZ - minZ
            val step = max(finest, sqrt(w * d / most))
            return SnowGrid(minX, minZ, step, ceil(w / step).toInt() + 1, ceil(d / step).toInt() + 1)
        }
    }
}
