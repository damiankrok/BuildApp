package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The sea of cloud under the island, as real geometry fixed in the world: no card, no camera-facing quad, no picture
 * in the sky box. In units of `IslandSky.span` round the island's axis with the mean cloud top at y = 0, placed by one
 * transform ([anchor]); a plot change moves and scales it, it never rebuilds it.
 *
 * OWNER (1414): the first modelled deck (1412) read as smooth dough and ended at a visible edge. Now the cloud is a
 * solid of heaped spheres ([Volume]), so heads bulge over their own feet and valleys are deep; its grid is a polar one
 * whose steps grow with distance, so the same count of triangles reaches [RADIUS] spans, where the haze has long taken
 * it: there is no edge to see. The puffs smaller than a triangle are drawn by the material from one baked picture
 * ([WorldTextures.billows]), in world space, so they too keep their size and place.
 *
 * The camera stays [CAMERA_CLEARANCE] spans above the deck's mean top ([minimumPitch]); everything within its reach
 * stays below that, so no orbit ever ends inside a cloud or a rock.
 *
 * Presentation only. Deterministic: the same bytes on every run, no clock, no random source.
 */
internal object CloudSea {
    /** How far the deck reaches, span units. */
    const val RADIUS = 120.0
    const val SECTORS = 210
    /** How many draws the full turn is cut into, for the camera to cull. */
    const val SLICES = 14
    private const val NEAR = 1.2
    private const val STEP = 0.0312
    private const val FIRST = 0.01
    private const val LEVELS = 30
    /** Height of a cell by its depth. */
    private const val LIFT = 0.76

    /** The rock's lowest tip dips into the deck: its mean top lies this fraction of the rock's depth below the lip. */
    const val IMMERSION = 0.93

    /** The lowest the camera's eye goes, spans above the deck's mean top, while the deck is shown. */
    const val CAMERA_CLEARANCE = 1.55

    /** Beyond this many spans from the axis the camera never comes (its farthest orbit is 14 house radii, at most
     * about 11 spans): only there may a rock stand taller than the camera's lowest eye. */
    const val CAMERA_REACH = 12.5

    /**
     * The lowest pitch (degrees) at which an eye [eyeDistance] from a target at height [targetY] stays [CAMERA_CLEARANCE]
     * spans above a deck whose mean top is at [deckY] for an island of [span]; null when no pitch can go below it.
     */
    fun minimumPitch(targetY: Double, eyeDistance: Double, deckY: Double, span: Double): Double? {
        val sine = (deckY + CAMERA_CLEARANCE * span - targetY) / eyeDistance.coerceAtLeast(1e-6)
        if (sine <= -1.0) return null
        return Math.toDegrees(asin(sine.coerceAtMost(1.0)))
    }

    /** Height of the deck's mean top below the lawn, metres (negative): at the rock's very tip. */
    fun level(plot: Plot): Double = -Scenery.BASE_THICK_M - IMMERSION * FloatingIsland.depth(plot)

    /** The column-major transform from span units to the world: scaled by [span], standing at ([x], [y], [z]), the axis at the deck's mean top. */
    fun anchor(x: Double, y: Double, z: Double, span: Double): FloatArray {
        val s = span.toFloat()
        return floatArrayOf(s, 0f, 0f, 0f, 0f, s, 0f, 0f, 0f, 0f, s, 0f, x.toFloat(), y.toFloat(), z.toFloat(), 1f)
    }

    /** Size of a cloud's head at [rho] spans from the axis: farther fields are of larger heads. */
    fun cell(rho: Double) = 0.19 + 0.105 * rho

    private fun h(i: Int) = Scenery.hash01(i)

    val rings = (ln((RADIUS + NEAR) / (FIRST + NEAR)) / STEP).toInt() + 2
    fun ringRadius(k: Int) = (FIRST + NEAR) * exp(k * STEP) - NEAR
    private fun ringAt(rho: Double) = ln((max(rho, 0.0) + NEAR) / (FIRST + NEAR)) / STEP
    private fun rise(k: Int) = STEP * (ringRadius(k) + NEAR) * LIFT
    private fun foot(k: Int) = -0.85 * cell(ringRadius(k))

    private class Lobes {
        var x = FloatArray(4096); var y = FloatArray(4096); var z = FloatArray(4096); var r = FloatArray(4096); var n = 0
        fun add(px: Double, py: Double, pz: Double, pr: Double) {
            if (n == x.size) { x = x.copyOf(n * 2); y = y.copyOf(n * 2); z = z.copyOf(n * 2); r = r.copyOf(n * 2) }
            x[n] = px.toFloat(); y[n] = py.toFloat(); z[n] = pz.toFloat(); r[n] = pr.toFloat(); n++
        }
    }

    private fun lobes(): Lobes {
        val out = Lobes()
        var seed = 0
        // A head: a dome that stands well clear of its floor, heaped with lobes a third to a half its size.
        fun head(cx: Double, cz: Double, size: Double, y: Double, tall: Double = 1.0) {
            seed++
            val s = seed * 97
            out.add(cx, y, cz, size)
            val lobes = 8 + (h(s + 1) * 5).toInt()
            for (j in 0 until lobes) {
                val up = 0.05 + 0.9 * (j + h(s + 8 + j)) / lobes
                val a = j * 2.399963 + 6.28 * h(s)
                val out1 = sqrt(1 - up * up) * size * 0.86
                val r = size * (0.26 + 0.30 * h(s + 30 + j)) * (1.0 - 0.45 * up)
                out.add(cx + out1 * cos(a), y + up * size * 0.86 * tall, cz + out1 * sin(a), r)
            }
        }
        var rho = 0.32
        var row = 0
        while (rho < RADIUS * 0.985) {
            val size = cell(rho)
            val count = max(5, (2 * PI * rho / (0.98 * size)).toInt())
            for (j in 0 until count) {
                val id = row * 409 + j
                val a = 2 * PI * (j + 0.8 * h(id)) / count + row * 0.37
                val d = rho + (h(id + 1) - 0.5) * 0.6 * size
                val x = d * cos(a); val z = d * sin(a)
                // Whole districts of towering heads, others low, with open valleys between.
                val crowd = WorldNoise.value((ln(d + 1.0) * 3.1).toFloat(), 3f, (a * 1.6).toFloat() + 9f) * 0.6 + WorldNoise.value((x / (size * 5)).toFloat(), 1f, (z / (size * 5)).toFloat()) * 0.6
                if (h(id + 5) < (0.12 - 0.35 * min(0.0, crowd)) * (if (d > CAMERA_REACH) 0.35 else 1.0)) continue
                val sz = size * (0.55 + 0.42 * h(id + 2) + 0.25 * max(0.0, crowd))
                // Where the camera may come no heap reaches its lowest eye.
                val roof = if (d < CAMERA_REACH + 3) CAMERA_CLEARANCE - 0.95 else Double.MAX_VALUE
                head(x, z, sz, min(-0.42 * size + 0.42 * size * crowd, roof - 1.3 * sz))
                // One in seven is a heap: head on head, the tall cumulus the picture is built round.
                if (h(id + 3) < 0.15 && crowd > -0.2) {
                    val tall = min(if (d < CAMERA_REACH) 1.0 else 2.0, 0.55 + 1.3 * h(id + 6))
                    head(x + 0.25 * sz, z - 0.2 * sz, sz * 0.82, min(-0.2 * size + 0.45 * tall * size, roof - 1.07 * sz))
                    if (d > CAMERA_REACH && tall > 1.0) {
                        head(x - 0.55 * sz, z + 0.3 * sz, sz * 0.66, -0.2 * size + 0.35 * tall * size)
                        head(x, z + 0.2 * sz, sz * 0.62, -0.2 * size + 0.85 * tall * size)
                    }
                }
            }
            rho += 0.80 * size
            row++
        }
        // Each rock stands in a bank of its own.
        for (m in Massifs.sites) {
            val foot = m.foot
            val size = cell(hypot(m.x, m.z)) * 0.75 + 0.25 * foot
            val n = 5 + (foot / size).toInt() * 3
            for (j in 0 until n) {
                val a = 2 * PI * (j + 0.6 * h(j * 7 + m.seed)) / n
                head(m.x + foot * cos(a), m.z + foot * sin(a), size * (0.55 + 0.3 * h(j + m.seed)), min(-0.25 * size, if (m.distance < CAMERA_REACH + 3) CAMERA_CLEARANCE - 0.85 - 1.1 * size else 0.0))
            }
        }
        return out
    }

    /** The cloud's own top, sector by ring, flattened towards the horizon with the deck. */
    private class Deck(val mesh: WorldMesh, val starts: IntArray, val tops: FloatArray)

    @Volatile private var made: Deck? = null
    @Volatile private var tops: FloatArray? = null
    private fun deck(): Deck = synchronized(this) { made ?: heap().also { made = it; tops = it.tops } }

    val clouds: WorldMesh get() = deck().mesh
    /** Where each of the [SLICES] of the turn begins in the indices. */
    val slices: IntArray get() = deck().starts
    /** The cloud's top by ring and sector: all the rocks need of the deck once it is packed. */
    var heights: FloatArray
        get() = tops ?: deck().tops
        set(value) { tops = value }
    /** Let the arrays go once they are packed; the heights stay for the rocks of the next plot. */
    fun release() { made = null }

    /** Height of the cloud beside a rock at (x, z) from the axis, span units. */
    fun heightAt(x: Float, z: Float): Float {
        val r = ringAt(hypot(x, z).toDouble()).toFloat().coerceIn(0f, rings - 1.001f)
        val a = ((atan2(z, x) / (2 * PI).toFloat() + 1f) % 1f) * SECTORS
        val k = r.toInt(); val i = a.toInt() % SECTORS; val i1 = (i + 1) % SECTORS
        val u = a - a.toInt(); val t = r - k
        val m = heights
        return mix(mix(m[k * SECTORS + i], m[k * SECTORS + i1], u), mix(m[(k + 1) * SECTORS + i], m[(k + 1) * SECTORS + i1], u), t)
    }

    private fun heap(): Deck {
        val lobes = lobes()
        val solid = Volume(SECTORS + 2, LEVELS, rings)
        val cs = FloatArray(SECTORS + 2) { cos(2 * PI * it / SECTORS).toFloat() }
        val sn = FloatArray(SECTORS + 2) { sin(2 * PI * it / SECTORS).toFloat() }
        val radius = FloatArray(rings) { ringRadius(it).toFloat() }
        val low = FloatArray(rings) { foot(it).toFloat() }
        val up = FloatArray(rings) { rise(it).toFloat() }
        // Each slice of rings gathers the lobes that touch it, in their order.
        val touching = Array(rings) { ArrayList<Int>() }
        for (l in 0 until lobes.n) {
            val d = hypot(lobes.x[l], lobes.z[l]); val m = lobes.r[l] * 1.35f
            val a = ringAt((d - m).toDouble()).toInt().coerceIn(0, rings - 1); val b = (ringAt((d + m).toDouble()).toInt() + 1).coerceIn(0, rings - 1)
            for (k in a..b) touching[k].add(l)
        }
        WorldNoise.parallel(rings) { k ->
            val f = solid.f
            val base = k * LEVELS * (SECTORS + 2)
            val rho = radius[k]
            val size = cell(rho.toDouble()).toFloat()
            // Out where the valleys are seen from the side their floor lies higher, so none of them is a lake of haze.
            val floor = -(0.40f - 0.20f * ramp(9f, 18f, rho)) * size
            for (j in 0 until LEVELS) for (i in 0..SECTORS + 1) f[base + j * (SECTORS + 2) + i] = low[k] + j * up[k] - floor
            val blend = 0.13f * size
            for (l in touching[k]) {
                val lx = lobes.x[l]; val ly = lobes.y[l]; val lz = lobes.z[l]; val lr = lobes.r[l]
                val m = lr * 1.35f
                val d = hypot(lx, lz)
                val wide = if (rho * 2 < m || d < m) PI else 2 * asin(min(1.0, m / (2.0 * sqrt(d * rho))))
                val mid = atan2(lz, lx) * SECTORS / (2 * PI)
                val n = min((wide * SECTORS / (2 * PI)).toInt() + 1, SECTORS / 2)
                val j0 = ((ly - m - low[k]) / up[k]).toInt().coerceIn(0, LEVELS - 1); val j1 = ((ly + m - low[k]) / up[k]).toInt().plus(1).coerceIn(0, LEVELS - 1)
                val from = Math.floor(mid).toInt() - n + 1
                for (q in from until min(from + 2 * n + 1, from + SECTORS)) {
                    val i = Math.floorMod(q, SECTORS)
                    val dx = rho * cs[i] - lx; val dz = rho * sn[i] - lz
                    val flat = dx * dx + dz * dz
                    if (flat > m * m) continue
                    for (j in j0..j1) {
                        val dy = low[k] + j * up[k] - ly
                        val v = sqrt(flat + dy * dy) - lr
                        val o = base + j * (SECTORS + 2) + i
                        if (v < f[o] + blend) f[o] = blendMin(f[o], v, blend)
                    }
                }
            }
            for (j in 0 until LEVELS) { val o = base + j * (SECTORS + 2); f[o + SECTORS] = f[o]; f[o + SECTORS + 1] = f[o + 1] }
        }
        // Puffs on the lobes, as small as the grid still draws.
        val cells = Array(rings) { FloatArray(4) }
        solid.refine(Float.MAX_VALUE) { i, j, k, v ->
            val size = cell(radius[k].toDouble()).toFloat()
            if (v > 0.3f * size || v < -0.3f * size) v else {
                val s = 1.7f / size
                val q = i % SECTORS
                WorldNoise.cells(radius[k] * cs[q] * s, (low[k] + j * up[k]) * s, radius[k] * sn[q] * s, cells[k])
                v - 0.15f * size * (0.75f - cells[k][0])
            }
        }
        val net = solid.surface(wrap = true)
        // Bearing, height and distance make a left-handed set of axes: turn each triangle over.
        for (t in net.indices.indices step 3) { val v = net.indices[t + 1]; net.indices[t + 1] = net.indices[t + 2]; net.indices[t + 2] = v }
        val count = net.points.size / 3
        val pos = FloatArray(count * 3)
        val tops = FloatArray(rings * SECTORS) { -9f }
        for (v in 0 until count) {
            val a = net.points[v * 3] * 2 * PI / SECTORS
            val k = net.points[v * 3 + 2]
            val rho = (FIRST + NEAR) * exp(k * STEP) - NEAR
            val y = -0.85 * cell(rho) + net.points[v * 3 + 1] * STEP * (rho + NEAR) * LIFT
            pos[v * 3] = (rho * cos(a)).toFloat(); pos[v * 3 + 1] = y.toFloat(); pos[v * 3 + 2] = (rho * sin(a)).toFloat()
            val o = min(rings - 1, (k + 0.5f).toInt()) * SECTORS + (net.points[v * 3] + 0.5f).toInt() % SECTORS
            if (y > tops[o]) tops[o] = y.toFloat()
        }
        for (k in 0 until rings) for (i in 0 until SECTORS) if (tops[k * SECTORS + i] < -8f) tops[k * SECTORS + i] = if (k > 0) tops[(k - 1) * SECTORS + i].coerceAtLeast(-0.4f * cell(radius[k].toDouble()).toFloat()) else -0.1f
        // The mean top is y = 0 at every distance: each ring's own average, smoothed over its neighbours, is taken out.
        val ringMean = DoubleArray(rings) { k -> (0 until SECTORS).sumOf { tops[k * SECTORS + it].toDouble() } / SECTORS }
        val mean = DoubleArray(rings) { k -> (-6..6).sumOf { ringMean[(k + it).coerceIn(0, rings - 1)] } / 13 }
        fun level(y: Float, k: Float): Float {
            val a = k.toInt().coerceIn(0, rings - 2)
            val rho = (FIRST + NEAR) * exp(k * STEP) - NEAR
            val v = ((y - (mean[a] + (mean[a + 1] - mean[a]) * (k - a).coerceIn(0f, 1f))) / (1.0 + rho / 80.0)).toFloat()
            // Where the camera may come the heaps are lower, and the very highest stop under its lowest eye.
            val low = v * (1f - 0.26f * ramp(5f, 11f, rho.toFloat()) * ramp(19f, 13.5f, rho.toFloat()))
            // Beyond the camera's reach the limit rises with distance: one that ended at a circle cut the heaps there like a wall.
            val limit = 1.12f + 0.55f * max(0f, (rho - CAMERA_REACH - 1).toFloat())
            return if (low < limit) low else limit + 0.1f * (1f - exp(-(low - limit) / 0.1f))
        }
        soften(pos, net.indices)
        for (v in 0 until count) pos[v * 3 + 1] = level(pos[v * 3 + 1], net.points[v * 3 + 2])
        for (k in 0 until rings) for (i in 0 until SECTORS) tops[k * SECTORS + i] = level(tops[k * SECTORS + i], k.toFloat())
        val nor = WorldMesh.smoothNormals(pos, net.indices)
        val col = FloatArray(count * 4)
        for (v in 0 until count) {
            val gx = net.points[v * 3]; val gy = net.points[v * 3 + 1]; val gz = net.points[v * 3 + 2]
            val rho = (FIRST + NEAR) * exp(gz * STEP) - NEAR
            val size = cell(rho).toFloat()
            val grid = (STEP * (rho + NEAR)).toFloat()
            // Open sky along the normal at two distances, and height in the heap: valleys lie in blue shade.
            val ang = 2 * PI * gx / SECTORS
            val ax = (-nor[v * 3] * sin(ang) + nor[v * 3 + 2] * cos(ang)).toFloat(); val az = (nor[v * 3] * cos(ang) + nor[v * 3 + 2] * sin(ang)).toFloat(); val ay = nor[v * 3 + 1]
            var open = 1f
            for ((d, w) in SHADE) {
                val g = d * size / grid
                val s = solid.sample((gx + ax * g + SECTORS) % SECTORS, gy + ay * g, gz + az * g)
                open -= w * (1f - s / (d * size)).coerceIn(0f, 1.2f)
            }
            val lift = ramp(-0.42f, 0.32f, pos[v * 3 + 1] / size * (1f + rho.toFloat() / 80f))
            col[v * 4] = lift; col[v * 4 + 1] = open.coerceIn(0f, 1f); col[v * 4 + 2] = 0f; col[v * 4 + 3] = (0.3f + 0.7f * lift) * (0.35f + 0.65f * open.coerceIn(0f, 1f))
        }
        fun slice(x: Float, y: Float, z: Float) = (((atan2(z, x) / (2 * PI) + 1.0) % 1.0) * SLICES).toInt()
        val (mesh, starts) = WorldMesh(pos, nor, col, FloatArray(count * 2), FloatArray(count) { MeshBuilder.NO_CLOUD }, net.indices).ordered(SLICES, ::slice)
        return Deck(mesh, starts, tops)
    }

    /** Far off a head is a few cells wide, and its corners show against the sky: there every point gives way towards its neighbours. */
    private fun soften(p: FloatArray, idx: IntArray) {
        val n = p.size / 3
        val keep = FloatArray(n) { ramp(10f, 26f, hypot(p[it * 3], p[it * 3 + 2])) }
        repeat(3) {
            val sum = FloatArray(p.size); val count = IntArray(n)
            fun add(a: Int, b: Int) { for (c in 0..2) sum[a * 3 + c] += p[b * 3 + c]; count[a]++ }
            for (t in idx.indices step 3) { val a = idx[t]; val b = idx[t + 1]; val c = idx[t + 2]; add(a, b); add(b, c); add(c, a) }
            for (v in 0 until n) if (count[v] > 0 && keep[v] > 0f) for (c in 0..2) p[v * 3 + c] = mix(p[v * 3 + c], sum[v * 3 + c] / count[v], 0.62f * keep[v])
        }
    }

    private val SHADE = arrayOf(0.35f to 0.42f, 0.95f to 0.40f)
}
