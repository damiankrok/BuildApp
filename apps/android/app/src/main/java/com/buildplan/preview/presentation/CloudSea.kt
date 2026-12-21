package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Indexed triangles with shared vertices: positions and unit normals (xyz), linear albedo and ambient occlusion
 * (rgba), counter-clockwise from outside. Pure arrays, so the generator is a unit test and the renderer only uploads.
 */
internal class SeaMesh(val positions: FloatArray, val normals: FloatArray, val colours: FloatArray, val indices: IntArray) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
}

/** The rock spires, nearest first: spire k is triangles [starts] k until k + 1 of [mesh] (in index units). */
internal class Spires(val mesh: SeaMesh, val distances: DoubleArray, val starts: IntArray) {
    /** Index offset that skips every spire whose foot lies within [clear] (span units) of the island's axis. */
    fun firstOutside(clear: Double): Int = starts[distances.indexOfFirst { it > clear }.takeIf { it >= 0 } ?: distances.size]
}

/**
 * OWNER (1412): "pod wyspą powinny być modelowane chmury, nie prześwitujące, i może mgła ponad nimi". The sea of
 * cumulus under the island and the rock spires standing out of it, as real geometry fixed in the world: no card, no
 * camera-facing quad, no picture in the sky box. Everything is generated once, in units of `IslandSky.span` round the
 * island's axis with the mean cloud top at y = 0, and placed by one transform ([anchor]); a plot change moves and
 * scales it, it never rebuilds it.
 *
 * The cloud deck is a height field over a polar grid, dense under the island and stretched to the horizon, so a
 * cell covers about the same part of the screen near and far. Its surface is the upper envelope of many spheres:
 * a dome per cumulus head, lobes on its shoulders and small florets on top (the cauliflower read of the reference),
 * blended by a smooth maximum so heads meet in rounded creases, with the normal of the drawn surface and an
 * occlusion term baked per vertex for the crevices. Height fog (renderer) lies on top of it and takes it into the
 * horizon.
 *
 * The camera stays [CAMERA_CLEARANCE] spans above the deck's mean top ([minimumPitch]); everything within its reach
 * stays below that, so no orbit ever ends inside a cloud or a spire.
 *
 * Presentation only. Deterministic: the same bytes on every run, no clock, no random source.
 */
internal object CloudSea {
    /** How far the deck reaches, span units. The renderer's far plane is at least 28 spans beyond the house. */
    const val RADIUS = 25.0
    const val SECTORS = 288
    const val RINGS = 136
    private const val INNER = 0.2

    /** The rock's lowest fifth dips into the deck: its mean top lies this fraction of the rock's depth below the lip. */
    const val IMMERSION = 0.84

    /** The lowest the camera's eye goes, spans above the deck's mean top, while the deck is shown. */
    const val CAMERA_CLEARANCE = 1.55

    /** Beyond this many spans from the axis the camera never comes (its farthest orbit is 14 house radii, at most
     * about 11 spans): only there may a spire stand taller than the camera's lowest eye. */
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

    /** Cumulus head size at [rho] spans from the axis: about the same angle on screen near and far. */
    fun cell(rho: Double) = 0.16 + 0.11 * rho

    /** Albedo of a lit cloud top and of the rock and leaves of the spires, linear. */
    private val VAPOUR = floatArrayOf(0.93f, 0.94f, 0.97f)
    private val SHADE = floatArrayOf(0.5f, 0.6f, 0.82f)
    private val ROCKS = arrayOf(floatArrayOf(0.34f, 0.31f, 0.27f), floatArrayOf(0.22f, 0.21f, 0.2f), floatArrayOf(0.43f, 0.41f, 0.37f))
    private val MOSS = floatArrayOf(0.085f, 0.15f, 0.045f)
    private val LEAVES = arrayOf(floatArrayOf(0.045f, 0.15f, 0.03f), floatArrayOf(0.1f, 0.24f, 0.045f), floatArrayOf(0.065f, 0.19f, 0.06f))

    private fun h(i: Int) = Scenery.hash01(i)

    /** Cumulus are taller than wide: the heads are drawn this much higher than their spheres. */
    private const val RELIEF = 1.35

    /** How far a spire's wooded crown rises above its rock, in foot radii, at most. */
    private const val CROWN_TREES = 1.0

    // ------------------------------------------------------------------ the deck

    /** The spheres whose upper envelope is the deck, binned on a square grid for the height queries. */
    private class Field(val x: DoubleArray, val y: DoubleArray, val z: DoubleArray, val r: DoubleArray) {
        val cellSize = 0.5
        val half = RADIUS + 4.0
        val side = (2 * half / cellSize).toInt() + 1
        val bins: Array<IntArray> = run {
            val lists = Array(side * side) { ArrayList<Int>(0) }
            for (i in x.indices) {
                val x0 = bin(x[i] - r[i]); val x1 = bin(x[i] + r[i])
                val z0 = bin(z[i] - r[i]); val z1 = bin(z[i] + r[i])
                for (bz in z0..z1) for (bx in x0..x1) lists[bz * side + bx].add(i)
            }
            Array(lists.size) { lists[it].toIntArray() }
        }

        fun bin(v: Double) = ((v + half) / cellSize).toInt().coerceIn(0, side - 1)

        /**
         * Height of the envelope at (px, pz) over [floor]: a smooth maximum of the lobes, so two heads meet in a
         * rounded crease rather than a sharp seam, and every head rises out of the floor in a fillet. [k] is the
         * blend width (span units).
         */
        fun height(px: Double, pz: Double, floor: Double, k: Double): Double {
            // Only the two highest surfaces blend: many overlapping lobes must not swell the deck.
            var best = floor
            var second = floor - k
            for (i in bins[bin(pz) * side + bin(px)]) {
                val dx = px - x[i]
                val dz = pz - z[i]
                val q = r[i] * r[i] - dx * dx - dz * dz
                if (q <= 0) continue
                val top = y[i] + sqrt(q)
                if (top > best) { second = best; best = top } else if (top > second) second = top
            }
            val gap = k - (best - second)
            return best + if (gap > 0) gap * gap / (4 * k) else 0.0
        }
    }

    /** Where the spires stand: (x, z, crown height, foot radius), span units, nearest first. */
    val spireSites: List<DoubleArray> by lazy {
        val sites = ArrayList<DoubleArray>()
        // Five close to the island, a middle ring and a far skyline; golden-angle bearings with jitter.
        val bands = listOf(Triple(5, 1.8..4.2, 0.0), Triple(9, 4.6..11.5, 1.3), Triple(13, 13.0..22.0, 2.6))
        var k = 0
        for ((count, range, turn) in bands) {
            var placed = 0
            var tries = 0
            while (placed < count && tries < 200) {
                tries++
                k++
                val bearing = turn + k * 2.399963 + (h(k * 31 + 7) - 0.5) * 0.5
                val d = range.start + (range.endInclusive - range.start) * h(k * 17 + 3)
                val x = d * cos(bearing)
                val z = d * sin(bearing)
                val foot = (if (d < 4.5) 0.15 + 0.13 * h(k * 13) else (0.11 + 0.03 * d) * (0.75 + 0.5 * h(k * 13))).coerceAtMost(0.95)
                // Within the camera's reach the whole pillar, trees included, stays under its lowest eye.
                val crown = if (d < CAMERA_REACH) (CAMERA_CLEARANCE - 0.2 - CROWN_TREES * foot) * (0.6 + 0.4 * h(k * 19 + 1))
                else (0.5 + 0.1 * d) * (0.75 + 0.5 * h(k * 19 + 1))
                if (sites.any { hypot(it[0] - x, it[1] - z) < 1.6 * (it[3] + foot) + 0.25 }) continue
                sites += doubleArrayOf(x, z, crown, foot)
                placed++
            }
        }
        sites.sortedBy { hypot(it[0], it[1]) }
    }

    private fun lobes(): Field {
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>(); val zs = ArrayList<Double>(); val rs = ArrayList<Double>()
        fun lobe(x: Double, y: Double, z: Double, r: Double) { xs += x; ys += y; zs += z; rs += r }
        var seed = 0
        fun head(cx: Double, cz: Double, size: Double, lift: Double) {
            seed++
            val s = seed * 97
            val rho = hypot(cx, cz)
            // The dome rises out of the floor; its shoulders and crown carry lobes of a third to a half its size.
            // Far heads sit lower in their spheres, so the deck flattens towards the horizon.
            val domeY = -(0.66 + 0.2 * min(1.0, rho / 15.0)) * size + lift + 0.12 * size * (h(s) - 0.5)
            lobe(cx, domeY, cz, size)
            fun dome(x: Double, z: Double): Double {
                val q = size * size - (x - cx) * (x - cx) - (z - cz) * (z - cz)
                return if (q > 0) domeY + sqrt(q) else domeY
            }
            val shoulders = 5 + (h(s + 1) * 4).toInt()
            for (j in 0 until shoulders) {
                val a = 2 * PI * (j + 0.6 * h(s + 10 + j)) / shoulders
                val d = size * (0.38 + 0.5 * h(s + 20 + j))
                val r = size * (0.3 + 0.24 * h(s + 30 + j))
                val x = cx + d * cos(a); val z = cz + d * sin(a)
                lobe(x, dome(x, z) - r * (0.5 + 0.28 * h(s + 40 + j)), z, r)
            }
            // Florets on the crown only where the grid still draws them: at least two rings across.
            val florets = if (0.2 * size >= 2 * ringStep * rho) 2 + (h(s + 2) * 3).toInt() else 0
            for (j in 0 until florets) {
                val a = 2 * PI * h(s + 50 + j)
                val d = size * 0.42 * h(s + 60 + j)
                val r = size * (0.16 + 0.1 * h(s + 70 + j))
                val x = cx + d * cos(a); val z = cz + d * sin(a)
                lobe(x, dome(x, z) - r * 0.45, z, r)
            }
        }
        // Concentric rows of heads, each row a head's size further out; a few left out for valleys.
        var rho = 0.35
        var row = 0
        while (rho < RADIUS + 1.0) {
            val size = cell(rho)
            val n = max(5, (2 * PI * rho / (0.92 * size)).toInt())
            for (j in 0 until n) {
                val id = row * 409 + j
                if (h(id + 5) < 0.09) continue
                val a = 2 * PI * (j + 0.7 * h(id)) / n + row * 0.37
                val d = rho + (h(id + 1) - 0.5) * 0.45 * size
                // One head in eight towers over its neighbours: the congestus the reference stacks round the rock.
                val tower = h(id + 3) < 0.12
                val sz = size * (0.72 + 0.56 * h(id + 2)) * (if (tower) 1.55 else 1.0)
                // Broad swells: whole districts of towering heads and lower, flatter fields.
                val swell = 0.16 * size * (sin(0.47 * d * cos(a) + 1.3) + cos(0.39 * d * sin(a) - 0.4)) /
                    (1.0 + d / 8.0) + (if (tower) 0.22 * sz / (1.0 + d / 6.0) else 0.0)
                head(d * cos(a), d * sin(a), sz, swell)
            }
            rho += 0.8 * size
            row++
        }
        // Each spire's foot is wrapped in a taller bank, as in the reference.
        for (site in spireSites) {
            val rho2 = hypot(site[0], site[1])
            val size = cell(rho2) * 1.15 + site[3]
            for (j in 0 until 3) {
                val a = 2 * PI * (j / 3.0 + h(j + (rho2 * 100).toInt()))
                head(site[0] + 0.8 * site[3] * cos(a), site[1] + 0.8 * site[3] * sin(a), size * 0.8, 0.1 * size)
            }
        }
        return Field(xs.toDoubleArray(), ys.toDoubleArray(), zs.toDoubleArray(), rs.toDoubleArray())
    }

    /** The floor between heads: the deepest a valley goes at [rho]. */
    private fun floorAt(rho: Double) = -0.36 * cell(rho)

    /** Radius of ring [i]: geometric from [INNER] to [RADIUS]. */
    fun ringRadius(i: Int): Double = INNER * (RADIUS / INNER).pow(i.toDouble() / (RINGS - 1))

    val clouds: SeaMesh by lazy {
        val field = lobes()
        val count = RINGS * SECTORS + 1
        val pos = FloatArray(count * 3)
        val nor = FloatArray(count * 3)
        val col = FloatArray(count * 4)
        fun raw(px: Double, pz: Double): Double {
            val rho = hypot(px, pz)
            return field.height(px, pz, floorAt(rho), 0.14 * cell(rho))
        }
        // The deck's mean top is y = 0 at every distance, and its relief flattens towards the horizon: the field's
        // own average, ring by ring (smoothed over neighbouring rings), is taken out.
        val ringMean = DoubleArray(RINGS) { i ->
            val rho = ringRadius(i)
            (0 until SECTORS step 4).sumOf { j -> val a = 2 * PI * j / SECTORS; raw(rho * cos(a), rho * sin(a)) } / (SECTORS / 4)
        }
        val smooth = DoubleArray(RINGS) { i -> (-4..4).sumOf { ringMean[(i + it).coerceIn(0, RINGS - 1)] } / 9 }
        fun meanAt(rho: Double): Double {
            val t = (ln(max(rho, INNER) / INNER) / ringStep).coerceIn(0.0, RINGS - 1.0)
            val i = t.toInt().coerceAtMost(RINGS - 2)
            return smooth[i] + (smooth[i + 1] - smooth[i]) * (t - i)
        }
        fun at(px: Double, pz: Double): Double {
            val rho = hypot(px, pz)
            return (raw(px, pz) - meanAt(rho)) * RELIEF / (1.0 + rho / 18.0)
        }
        fun put(v: Int, x: Double, z: Double) {
            val rho = hypot(x, z)
            val floor = (floorAt(rho) - meanAt(rho)) * RELIEF / (1.0 + rho / 18.0)
            val size = cell(rho)
            val y = at(x, z)
            // The normal of the surface actually drawn: central differences at about half a cell of the grid.
            val e = max(0.004, 0.5 * ringStep * rho)
            val nx = (at(x - e, z) - at(x + e, z)) / (2 * e)
            val nz = (at(x, z - e) - at(x, z + e)) / (2 * e)
            val n = sqrt(nx * nx + 1.0 + nz * nz)
            // Horizon-based occlusion: how much of the deck stands above this point a little way off.
            var occluded = 0.0
            for ((ring, reach) in doubleArrayOf(0.22, 0.6).withIndex()) {
                val step = reach * size
                for (j in 0 until 6) {
                    val a = j * PI / 3 + ring * 0.5
                    val above = at(x + step * cos(a), z + step * sin(a)) - y
                    if (above > 0) occluded += min(1.0, above / step)
                }
            }
            // Valleys and the feet of heads: darker and a little bluer (their light has crossed the cloud).
            val deep = ((y - floor) * (1.0 + rho / 18.0) / (RELIEF * 0.55 * size)).coerceIn(0.0, 1.0)
            val ao = (0.45 + 0.55 * sqrt(deep)) * (1.0 - 0.6 * (occluded / 12.0))
            pos[v * 3] = x.toFloat(); pos[v * 3 + 1] = y.toFloat(); pos[v * 3 + 2] = z.toFloat()
            nor[v * 3] = (nx / n).toFloat(); nor[v * 3 + 1] = (1.0 / n).toFloat(); nor[v * 3 + 2] = (nz / n).toFloat()
            // Crevices and valleys turn blue-grey (the reference's shade), lit crowns stay white.
            val open = (ao * (0.35 + 0.65 * deep)).toFloat()
            for (c in 0..2) col[v * 4 + c] = SHADE[c] + (VAPOUR[c] - SHADE[c]) * open
            col[v * 4 + 3] = ao.toFloat()
        }
        for (i in 0 until RINGS) {
            val rho = ringRadius(i)
            // Alternate rows by half a sector: near-equilateral cells, no radial seams.
            val shift = if (i % 2 == 0) 0.0 else 0.5
            for (j in 0 until SECTORS) {
                val a = 2 * PI * (j + shift) / SECTORS
                put(i * SECTORS + j, rho * cos(a), rho * sin(a))
            }
        }
        val centre = RINGS * SECTORS
        put(centre, 0.0, 0.0)
        val idx = IntArray(((RINGS - 1) * SECTORS * 2 + SECTORS) * 3)
        var t = 0
        fun tri(a: Int, b: Int, c: Int) { idx[t++] = a; idx[t++] = b; idx[t++] = c }
        for (j in 0 until SECTORS) tri(centre, (j + 1) % SECTORS, j)
        for (i in 0 until RINGS - 1) for (j in 0 until SECTORS) {
            val k = (j + 1) % SECTORS
            val a = i * SECTORS + j; val b = i * SECTORS + k
            val c = (i + 1) * SECTORS + j; val d = (i + 1) * SECTORS + k
            if (i % 2 == 0) { tri(a, b, c); tri(b, d, c) } else { tri(a, d, c); tri(a, b, d) }
        }
        check(t == idx.size)
        SeaMesh(pos, nor, col, idx)
    }

    // ------------------------------------------------------------------ the spires

    private class Builder {
        val p = ArrayList<Float>(); val n = ArrayList<Float>(); val c = ArrayList<Float>(); val i = ArrayList<Int>()
        val vertices get() = p.size / 3

        fun vertex(x: Double, y: Double, z: Double, nx: Double, ny: Double, nz: Double, rgb: FloatArray, ao: Double): Int {
            val l = sqrt(nx * nx + ny * ny + nz * nz).let { if (it < 1e-12) 1.0 else it }
            p += x.toFloat(); p += y.toFloat(); p += z.toFloat()
            n += (nx / l).toFloat(); n += (ny / l).toFloat(); n += (nz / l).toFloat()
            c += rgb[0]; c += rgb[1]; c += rgb[2]; c += ao.toFloat()
            return vertices - 1
        }

        /** A flat-shaded triangle wound counter-clockwise from outside; [rgb] or [up] when it faces the sky. */
        fun facet(a: DoubleArray, b: DoubleArray, cc: DoubleArray, rgb: FloatArray, up: FloatArray, ao: Double) {
            val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
            val vx = cc[0] - a[0]; val vy = cc[1] - a[1]; val vz = cc[2] - a[2]
            val gx = uy * vz - uz * vy; val gy = uz * vx - ux * vz; val gz = ux * vy - uy * vx
            val l = sqrt(gx * gx + gy * gy + gz * gz)
            if (l < 1e-12) return
            val tone = if (gy / l > 0.45) up else rgb
            for (v in arrayOf(a, b, cc)) i += vertex(v[0], v[1], v[2], gx, gy, gz, tone, ao)
        }

        /** A smooth ellipsoid of leaves, darker underneath. */
        fun crown(cx: Double, cy: Double, cz: Double, r: Double, ry: Double, rgb: FloatArray) {
            val lon = 8; val lat = 5
            val first = vertices
            for (j in 0..lat) for (k in 0 until lon) {
                val phi = -PI / 2 + PI * j / lat
                val th = 2 * PI * k / lon + j * 0.4
                val ux = cos(phi) * cos(th); val uy = sin(phi); val uz = cos(phi) * sin(th)
                vertex(cx + r * ux, cy + ry * uy, cz + r * uz, ux / r, uy / ry, uz / r, rgb, 0.55 + 0.45 * (uy * 0.5 + 0.5))
            }
            for (j in 0 until lat) for (k in 0 until lon) {
                val a = first + j * lon + k; val b = first + j * lon + (k + 1) % lon
                val c2 = a + lon; val d = b + lon
                i += a; i += c2; i += b
                i += b; i += c2; i += d
            }
        }

        fun build() = SeaMesh(p.toFloatArray(), n.toFloatArray(), c.toFloatArray(), i.toIntArray())
    }

    val spires: Spires by lazy {
        val b = Builder()
        val starts = IntArray(spireSites.size + 1)
        for ((k, site) in spireSites.withIndex()) {
            starts[k] = b.i.size
            pillar(b, k, site[0], site[1], site[2], site[3])
        }
        starts[spireSites.size] = b.i.size
        Spires(b.build(), DoubleArray(spireSites.size) { hypot(spireSites[it][0], spireSites[it][1]) - spireSites[it][3] * 1.4 }, starts)
    }

    /** A stratified pillar of rock rising from below the deck to [crown], leaning a little, with a wooded top. */
    private fun pillar(b: Builder, k: Int, x: Double, z: Double, crown: Double, foot: Double) {
        val sides = 13
        val levels = 17
        val bottom = -1.15 * cell(hypot(x, z)) - 0.4
        val lean = 0.18 * (h(k * 7 + 3) - 0.5)
        val leanAt = 2 * PI * h(k * 7 + 4)
        val twist = 0.7 * (h(k * 7 + 5) - 0.5)
        val rings = Array(levels) { l ->
            val t = l / (levels - 1.0)
            val y = bottom + (crown - bottom) * t.pow(0.85)
            // Strata: every other band stands out as a ledge, the band below it is cut back.
            val band = if (l % 3 == 0) 1.0 + 0.12 * h(k * 41 + l) else 0.93 - 0.08 * h(k * 43 + l)
            val taper = (1.25 - 0.45 * t) * band
            val ox = x + lean * (y - bottom) * cos(leanAt)
            val oz = z + lean * (y - bottom) * sin(leanAt)
            Array(sides) { j ->
                val a = 2 * PI * (j + 0.35 * (h(k * 131 + j * 7 + l) - 0.5)) / sides + twist * t
                // Vertical fissures: two columns of each pillar are cut deeper the whole height.
                val fissure = if ((j + k) % 4 == 0) 0.74 else if ((j + k) % 4 == 2) 1.08 else 1.0
                val rr = foot * taper * fissure * (0.84 + 0.3 * h(k * 211 + l * 13 + j))
                doubleArrayOf(ox + rr * cos(a), y + 0.05 * foot * (h(k * 17 + l * 5 + j) - 0.5), oz + rr * sin(a))
            }
        }
        // Each stratum is smooth around and sharp at its top and bottom edges: rounded pillars with distinct ledges.
        for (l in 0 until levels - 1) {
            val rock = ROCKS[((h(k * 59 + l) * 3).toInt()).coerceAtMost(2)]
            val shade = (0.82 + 0.18 * l / (levels - 1.0)).toFloat()
            val tone = floatArrayOf(rock[0] * shade, rock[1] * shade, rock[2] * shade)
            val ao = 0.55 + 0.45 * l / (levels - 1.0)
            val lower = rings[l]; val upper = rings[l + 1]
            val faces = Array(sides) { j ->
                val n = (j + 1) % sides
                val u = DoubleArray(3) { upper[j][it] - lower[j][it] }
                val v = DoubleArray(3) { lower[n][it] - lower[j][it] }
                doubleArrayOf(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]).also { f ->
                    val len = sqrt(f[0] * f[0] + f[1] * f[1] + f[2] * f[2]).coerceAtLeast(1e-12)
                    for (c in 0..2) f[c] /= len
                }
            }
            val first = b.vertices
            for (j in 0 until sides) {
                val p = faces[(j + sides - 1) % sides]; val q = faces[j]
                val nx = p[0] + q[0]; val ny = p[1] + q[1]; val nz = p[2] + q[2]
                val up = ny / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-12)
                val colour = if (up > 0.45) MOSS else tone
                b.vertex(lower[j][0], lower[j][1], lower[j][2], nx, ny, nz, colour, ao)
                b.vertex(upper[j][0], upper[j][1], upper[j][2], nx, ny, nz, colour, ao + 0.45 / (levels - 1.0))
            }
            for (j in 0 until sides) {
                val n = (j + 1) % sides
                val a = first + 2 * j; val c = a + 1
                val bb = first + 2 * n; val d = bb + 1
                b.i += a; b.i += c; b.i += bb
                b.i += bb; b.i += c; b.i += d
            }
        }
        val top = rings.last()
        val cx = top.sumOf { it[0] } / sides
        val cz = top.sumOf { it[2] } / sides
        val peak = doubleArrayOf(cx, crown + 0.08 * foot, cz)
        for (j in 0 until sides) b.facet(top[j], peak, top[(j + 1) % sides], MOSS, MOSS, 1.0)
        // A wooded crown and a few shrubs clinging to the upper ledges.
        val reach = foot * 0.66
        val trees = 6 + (h(k * 3 + 1) * 5).toInt()
        for (t in 0 until trees) {
            val a = 2 * PI * (t + 0.5 * h(k * 23 + t)) / trees
            val d = reach * (0.2 + 0.8 * h(k * 29 + t))
            val r = foot * (0.3 + 0.24 * h(k * 37 + t))
            b.crown(cx + d * cos(a), crown + r * 0.55, cz + d * sin(a), r, r * 1.15, LEAVES[(t + k) % 3])
        }
        for (s in 0 until 5) {
            val l = levels - 2 - s * 2
            val v = rings[l][(k + s * 3) % sides]
            val r = foot * (0.16 + 0.1 * h(k * 53 + s))
            val ox = v[0] - x; val oz = v[2] - z
            val o = hypot(ox, oz).coerceAtLeast(1e-6)
            b.crown(v[0] + ox / o * r * 0.4, v[1] + r * 0.3, v[2] + oz / o * r * 0.4, r, r * 0.8, LEAVES[(s + k + 1) % 3])
        }
    }

    // ------------------------------------------------------------------ placement

    /** Height of the deck's mean top below the lawn, metres (negative): within the rock's lowest part. */
    fun level(plot: Plot): Double = -Scenery.BASE_THICK_M - IMMERSION * FloatingIsland.depth(plot)

    /**
     * The column-major transform from span units to the world: [spin] radians about the island's axis (the clouds'
     * drift; 0 for the rock), scaled by [span] and standing at ([x], [y], [z]), the axis at the deck's mean top.
     */
    fun anchor(x: Double, y: Double, z: Double, span: Double, spin: Double = 0.0): FloatArray {
        val c = cos(spin) * span
        val s = sin(spin) * span
        return floatArrayOf(
            c.toFloat(), 0f, (-s).toFloat(), 0f,
            0f, span.toFloat(), 0f, 0f,
            s.toFloat(), 0f, c.toFloat(), 0f,
            x.toFloat(), y.toFloat(), z.toFloat(), 1f,
        )
    }

    /** One slow turn of the deck about the island in [DRIFT_MS] of the house's clock, in 50 ms steps. */
    const val DRIFT_MS = 900_000L
    fun spin(clockMs: Long): Double = 2 * PI * (floor(clockMs.toDouble() / 50.0) * 50.0 % DRIFT_MS) / DRIFT_MS

    /** Natural log of the ring spacing: each ring is this much (relative) farther out than the one inside it. */
    val ringStep: Double get() = ln(RADIUS / INNER) / (RINGS - 1)
}
