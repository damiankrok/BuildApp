package com.buildplan.preview.presentation

import kotlin.math.min
import kotlin.math.sqrt

/**
 * Growing arrays of the vertices of one mesh: position, unit normal, colour (linear rgb, a = how much light reaches
 * it), place in the leaf picture, and the height of the cloud beside it (what the mist at the join is measured from).
 */
internal class MeshBuilder {
    private var p = FloatArray(3 * 1024)
    private var n = FloatArray(3 * 1024)
    private var c = FloatArray(4 * 1024)
    private var t = FloatArray(2 * 1024)
    private var d = FloatArray(1024)
    private var i = IntArray(3 * 2048)
    var vertices = 0
        private set
    private var indices = 0
    val triangles get() = indices / 3

    fun vertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, r: Float, g: Float, b: Float, a: Float, u: Float = 0f, v: Float = 0f, deck: Float = NO_CLOUD): Int {
        if (vertices == d.size) {
            val m = vertices * 2
            p = p.copyOf(m * 3); n = n.copyOf(m * 3); c = c.copyOf(m * 4); t = t.copyOf(m * 2); d = d.copyOf(m)
        }
        val k = vertices * 3
        p[k] = x; p[k + 1] = y; p[k + 2] = z
        n[k] = nx; n[k + 1] = ny; n[k + 2] = nz
        val q = vertices * 4
        c[q] = r; c[q + 1] = g; c[q + 2] = b; c[q + 3] = a
        t[vertices * 2] = u; t[vertices * 2 + 1] = v
        d[vertices] = deck
        return vertices++
    }

    fun triangle(a: Int, b: Int, e: Int) {
        if (indices + 3 > i.size) i = i.copyOf(i.size * 2)
        i[indices++] = a; i[indices++] = b; i[indices++] = e
    }

    fun build() = WorldMesh(p.copyOf(vertices * 3), n.copyOf(vertices * 3), c.copyOf(vertices * 4), t.copyOf(vertices * 2), d.copyOf(vertices), i.copyOf(indices))

    companion object { const val NO_CLOUD = -1f }
}

/** Indexed triangles with shared vertices, counter-clockwise from outside. Pure arrays; the renderer only packs and uploads them. */
internal class WorldMesh(
    val positions: FloatArray, val normals: FloatArray, val colours: FloatArray, val places: FloatArray, val decks: FloatArray, val indices: IntArray,
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    /**
     * The same triangles ordered by [part] of each one's middle, and where each part starts: one buffer, several
     * draws, so the camera culls what it does not see.
     */
    fun ordered(parts: Int, part: (Float, Float, Float) -> Int): Pair<WorldMesh, IntArray> {
        val which = IntArray(triangleCount)
        val starts = IntArray(parts + 1)
        for (t in which.indices) {
            val a = indices[t * 3] * 3; val b = indices[t * 3 + 1] * 3; val c = indices[t * 3 + 2] * 3
            val k = part((positions[a] + positions[b] + positions[c]) / 3, (positions[a + 1] + positions[b + 1] + positions[c + 1]) / 3,
                (positions[a + 2] + positions[b + 2] + positions[c + 2]) / 3).coerceIn(0, parts - 1)
            which[t] = k
            starts[k + 1] += 3
        }
        for (k in 0 until parts) starts[k + 1] += starts[k]
        val at = starts.copyOf()
        val sorted = IntArray(indices.size)
        for (t in which.indices) { val o = at[which[t]]; for (j in 0..2) sorted[o + j] = indices[t * 3 + j]; at[which[t]] = o + 3 }
        return WorldMesh(positions, normals, colours, places, decks, sorted) to starts
    }

    /** This mesh and [other] as one, this one's triangles first. */
    fun with(other: WorldMesh) = WorldMesh(positions + other.positions, normals + other.normals, colours + other.colours, places + other.places,
        decks + other.decks, indices + IntArray(other.indices.size) { other.indices[it] + vertexCount })

    companion object {
        /** Unit normals from the triangles themselves, each weighted by its area. */
        fun smoothNormals(p: FloatArray, idx: IntArray): FloatArray {
            val n = FloatArray(p.size)
            for (t in idx.indices step 3) {
                val a = idx[t] * 3; val b = idx[t + 1] * 3; val c = idx[t + 2] * 3
                val ux = p[b] - p[a]; val uy = p[b + 1] - p[a + 1]; val uz = p[b + 2] - p[a + 2]
                val vx = p[c] - p[a]; val vy = p[c + 1] - p[a + 1]; val vz = p[c + 2] - p[a + 2]
                val gx = uy * vz - uz * vy; val gy = uz * vx - ux * vz; val gz = ux * vy - uy * vx
                n[a] += gx; n[a + 1] += gy; n[a + 2] += gz
                n[b] += gx; n[b + 1] += gy; n[b + 2] += gz
                n[c] += gx; n[c + 1] += gy; n[c + 2] += gz
            }
            for (v in n.indices step 3) {
                val l = sqrt(n[v] * n[v] + n[v + 1] * n[v + 1] + n[v + 2] * n[v + 2])
                if (l > 1e-20f) { n[v] /= l; n[v + 1] /= l; n[v + 2] /= l } else { n[v] = 0f; n[v + 1] = 1f; n[v + 2] = 0f }
            }
            return n
        }
    }
}

/**
 * A solid given by a signed distance sampled on a box of nx × ny × nz points (negative inside), and its surface as
 * triangles of one even size whatever way the rock faces: overhangs, caves and loose blocks come out of the same
 * rule, and nothing is stretched down a cliff. ("Surface nets": one vertex per cell the surface crosses, a quad per
 * crossed edge.)
 */
internal class Volume(val nx: Int, val ny: Int, val nz: Int) {
    val f = FloatArray(nx * ny * nz)

    /** Fill every sample, slices in parallel. */
    fun fill(sample: (Int, Int, Int) -> Float) = WorldNoise.parallel(nz) { k ->
        var o = k * ny * nx
        for (j in 0 until ny) for (i in 0 until nx) f[o++] = sample(i, j, k)
    }

    /** Change only the samples within [band] of the surface; the rest keep their sign and need not be exact. */
    fun refine(band: Float, change: (Int, Int, Int, Float) -> Float) = WorldNoise.parallel(nz) { k ->
        var o = k * ny * nx
        for (j in 0 until ny) for (i in 0 until nx) {
            val v = f[o]
            if (v < band && v > -band) f[o] = change(i, j, k, v)
            o++
        }
    }

    /**
     * Fill pits and drop crumbs of a single sample: a sample all but one of whose six neighbours lie on the other
     * side of the surface goes over to them. Nothing that small has a form; it would only be a square hole.
     */
    fun tidy() {
        val sy = nx; val sz = nx * ny
        val turned = arrayOfNulls<IntArray>(nz)
        WorldNoise.parallel(nz - 2) { q ->
            val k = q + 1
            var list = IntArray(64); var n = 0
            for (j in 1 until ny - 1) {
                var o = k * sz + j * sy + 1
                for (i in 1 until nx - 1) {
                    val inside = f[o] < 0
                    var same = 0
                    if ((f[o - 1] < 0) == inside) same++
                    if ((f[o + 1] < 0) == inside) same++
                    if ((f[o - sy] < 0) == inside) same++
                    if ((f[o + sy] < 0) == inside) same++
                    if ((f[o - sz] < 0) == inside) same++
                    if ((f[o + sz] < 0) == inside) same++
                    if (same < 2) { if (n == list.size) list = list.copyOf(n * 2); list[n++] = o }
                    o++
                }
            }
            turned[k] = list.copyOf(n)
        }
        for (list in turned) if (list != null) for (o in list) f[o] = if (f[o] < 0) 0.05f else -0.05f
    }

    /** The distance between the samples, trilinear, at fractional indices (clamped to the box). */
    fun sample(x: Float, y: Float, z: Float): Float {
        val cx = x.coerceIn(0f, nx - 1.001f); val cy = y.coerceIn(0f, ny - 1.001f); val cz = z.coerceIn(0f, nz - 1.001f)
        val i = cx.toInt(); val j = cy.toInt(); val k = cz.toInt()
        val u = cx - i; val v = cy - j; val w = cz - k
        val o = (k * ny + j) * nx + i
        val oz = o + nx * ny
        val a = mix(mix(f[o], f[o + 1], u), mix(f[o + nx], f[o + nx + 1], u), v)
        val b = mix(mix(f[oz], f[oz + 1], u), mix(f[oz + nx], f[oz + nx + 1], u), v)
        return mix(a, b, w)
    }

    /** The surface in index coordinates. */
    class Net(val points: FloatArray, val indices: IntArray)

    /** The same; with [wrap] the last cell along x is the first one again (a full turn). */
    fun surface(wrap: Boolean = false): Net {
        val cell = IntArray(nx * ny * nz) { -1 }
        var pts = FloatArray(3 * 4096); var np = 0
        var idx = IntArray(3 * 8192); var ni = 0
        val sy = nx; val sz = nx * ny
        val corner = intArrayOf(0, 1, sy, sy + 1, sz, sz + 1, sz + sy, sz + sy + 1)
        val ea = intArrayOf(0, 2, 4, 6, 0, 1, 4, 5, 0, 1, 2, 3)
        val eb = intArrayOf(1, 3, 5, 7, 2, 3, 6, 7, 4, 5, 6, 7)
        val g = FloatArray(8)
        for (k in 0 until nz - 1) for (j in 0 until ny - 1) for (i in 0 until nx - 1) {
            val o = (k * ny + j) * nx + i
            if (wrap && i == nx - 2) { cell[o] = cell[o - i]; continue }
            var mask = 0
            for (q in 0..7) { g[q] = f[o + corner[q]]; if (g[q] < 0) mask = mask or (1 shl q) }
            if (mask == 0 || mask == 255) continue
            var x = 0f; var y = 0f; var z = 0f; var m = 0
            for (q in 0..11) {
                val a = ea[q]; val b = eb[q]
                if ((g[a] < 0) == (g[b] < 0)) continue
                val t = g[a] / (g[a] - g[b])
                x += (a and 1) + t * ((b and 1) - (a and 1))
                y += ((a shr 1) and 1) + t * (((b shr 1) and 1) - ((a shr 1) and 1))
                z += (a shr 2) + t * ((b shr 2) - (a shr 2))
                m++
            }
            if (np * 3 + 3 > pts.size) pts = pts.copyOf(pts.size * 2)
            pts[np * 3] = i + x / m; pts[np * 3 + 1] = j + y / m; pts[np * 3 + 2] = k + z / m
            cell[o] = np++
        }
        val s = IntArray(4)
        fun far(p: Int, q: Int): Float {
            val dx = pts[p * 3] - pts[q * 3]; val dy = pts[p * 3 + 1] - pts[q * 3 + 1]; val dz = pts[p * 3 + 2] - pts[q * 3 + 2]
            return dx * dx + dy * dy + dz * dz
        }
        fun quad(a: Int, b: Int, c: Int, d: Int, flip: Boolean) {
            if (a < 0 || b < 0 || c < 0 || d < 0) return
            if (ni + 6 > idx.size) idx = idx.copyOf(idx.size * 2)
            s[0] = a; s[1] = if (flip) d else b; s[2] = c; s[3] = if (flip) b else d
            // Across the shorter diagonal: rounder forms from the same count.
            val e = if (far(s[0], s[2]) <= far(s[1], s[3])) 0 else 1
            idx[ni++] = s[e]; idx[ni++] = s[e + 1]; idx[ni++] = s[e + 2]
            idx[ni++] = s[e]; idx[ni++] = s[e + 2]; idx[ni++] = s[(e + 3) and 3]
        }
        for (k in 1 until nz - 1) for (j in 1 until ny - 1) for (i in 1 until nx - 1) {
            val o = (k * ny + j) * nx + i
            val inside = f[o] < 0
            if (inside != (f[o + 1] < 0)) quad(cell[o - sy - sz], cell[o - sz], cell[o], cell[o - sy], !inside)
            if (inside != (f[o + sy] < 0)) quad(cell[o - 1 - sz], cell[o - 1], cell[o], cell[o - sz], !inside)
            if (inside != (f[o + sz] < 0)) quad(cell[o - 1 - sy], cell[o - sy], cell[o], cell[o - 1], !inside)
        }
        return Net(pts.copyOf(np * 3), idx.copyOf(ni))
    }
}
