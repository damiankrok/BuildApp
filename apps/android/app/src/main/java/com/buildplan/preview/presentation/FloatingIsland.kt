package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The rock under the lawn, local to the lawn like every scenery item. The top shares the lawn's exact 64 edges;
 * below the lip the rock has twice as many columns.
 *
 * OWNER (1412): the underside "za mało szczegółowy", against a reference of a floating island with layered cliffs.
 * The body is an inverted, off-centre cone built of strata: four cliff bands, each ending in a shelf that juts out
 * (its top catches moss, seen from above) over a cut-back overhang (dark, seen from below), then a taper into a
 * pointed keel with hanging fingers. Vertical fissures and buttresses run down each band independently, the strata
 * tilt a little, and the outline rounds off with depth whatever the lawn's shape. Moss and creepers hang from the
 * rim and from the shelves, and roots from the first overhang: separate closed strands in the leaf and trunk tones.
 *
 * Deterministic: the features belong to the column, not to the plot's size, so an edge drag keeps the same rock.
 * No geometry changes during an orbit; the renderer draws it as a few tone batches.
 */
internal object FloatingIsland {
    private const val SIDES = 64
    private const val AROUND = 128

    /** Depth fraction and width fraction of each row below the rim; the keel's point is [KEEL] deep. */
    private val T = doubleArrayOf(0.0, 0.02, 0.06, 0.12, 0.16, 0.165, 0.18, 0.24, 0.3, 0.305, 0.32, 0.4, 0.47, 0.475, 0.49, 0.58, 0.68, 0.78, 0.87, 0.94)
    private val W = doubleArrayOf(1.0, 0.985, 0.97, 0.93, 0.9, 0.925, 0.83, 0.79, 0.74, 0.76, 0.66, 0.6, 0.53, 0.55, 0.46, 0.39, 0.3, 0.21, 0.12, 0.055)
    /** Rows that are the outer edge of a shelf (pushed out), and the band each row belongs to. */
    private val SHELF = setOf(5, 9, 13)
    private val BAND = intArrayOf(0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 4, 4, 4, 4)
    /** Rows cut back under a shelf: a column without its shelf keeps less of the step, a buttress running on. */
    private val UNDER = setOf(6, 10, 14)
    private const val KEEL = 1.04

    /** The rock's depth below the lip, metres: the same rule as before the strata, so the springs and deck agree. */
    fun depth(plot: Plot) = (sqrt(plot.width * plot.depth) * 1.16).coerceIn(9.0, 42.0)

    fun meshes(plot: Plot): List<SceneryMesh> {
        val cx = (plot.east - plot.west) * 0.5
        val cz = (plot.front - plot.rear) * 0.5
        val height = depth(plot)
        val lip = -Scenery.BASE_THICK_M
        val tip = Vec3(cx + plot.width * 0.08, lip - KEEL * height, cz - plot.depth * 0.074)
        fun rim(i: Int, sides: Int): Vec3 {
            val theta = i * (2 * PI / sides)
            if (plot.round) return plot.oval(theta, y = lip)
            val n = sides / 4
            val u = (i % n).toDouble() / n
            return when (i / n) {
                0 -> Vec3(plot.east, lip, -plot.rear + plot.depth * u)
                1 -> Vec3(plot.east - plot.width * u, lip, plot.front)
                2 -> Vec3(-plot.west, lip, plot.front - plot.depth * u)
                else -> Vec3(-plot.west + plot.width * u, lip, -plot.rear)
            }
        }
        val h = Scenery::hash01
        // Strata dip towards one bearing, a little, so no shelf is a perfect contour line.
        val dip = 0.022
        val dipAt = 2.2
        val rings = Array(T.size) { k ->
            val sides = if (k == 0) SIDES else AROUND
            Array(sides) { i ->
                val top = rim(i, sides)
                if (k == 0) return@Array top
                val theta = i * 2.0 * PI / sides
                val band = BAND[k]
                // The outline rounds off with depth: from the lawn's own edge towards its inscribed oval.
                val bearing = atan2(top.z - cz, top.x - cx)
                val oval = Vec3(cx + plot.width / 2 * cos(bearing), lip, cz + plot.depth / 2 * sin(bearing))
                val round = (T[k] / 0.55).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
                val edge = top + (oval - top) * (if (plot.round) 0.0 else round * 0.65)
                // Buttresses and fissures: smooth swells per band plus narrow cuts that run the band's full height.
                val swell = 0.045 * sin((3 + band) * theta + 1.7 * band) + 0.03 * sin((9 + 2 * band) * theta + band) +
                    0.018 * cos(17 * theta + 0.6 * band)
                val cut = if (h(i * 7 + band * 131 + 11) < 0.13) 0.86 + 0.06 * h(i + band * 17) else 1.0
                val jitter = 0.022 * (h(k * 389 + i * 53 + 5) - 0.5)
                // A shelf juts only where its column has one; elsewhere the band runs straight into the overhang.
                val shelf = when (k) {
                    in SHELF -> if (h(i / 3 * 3 + k * 71) < 0.45) -0.026 else 0.014 * h(i + k)
                    in UNDER -> if (h(i / 5 * 7 + k * 13) < 0.3) 0.05 else 0.0
                    else -> 0.0
                }
                var w = (W[k] + shelf) * (1.0 + swell * (0.4 + T[k])) * cut + jitter
                // Hanging fingers below the last band: some columns reach much deeper than their neighbours.
                var t = T[k] + dip * cos(theta - dipAt) * min(1.0, T[k] / 0.15) * (1.0 - T[k])
                if (T[k] > 0.55) {
                    val finger = max(0.0, cos(3 * theta + 0.8)).pow(6) + 0.7 * max(0.0, cos(7 * theta + 2.1)).pow(10)
                    t = 0.55 + (t - 0.55) * (1.0 + 0.3 * finger)
                    w *= 1.0 - 0.3 * finger * (T[k] - 0.55)
                }
                // Just inside the lawn's edge, whatever the swell: the drift towards the keel must not cross it.
                w = w.coerceIn(0.02, 0.985)
                val drift = (1.0 - W[k]).coerceIn(0.0, 1.0)
                Vec3(cx + (edge.x - cx) * w + (tip.x - cx) * drift, lip - t * height, cz + (edge.z - cz) * w + (tip.z - cz) * drift)
            }
        }
        val colours = linkedMapOf<SceneryTone, SceneryShapes.Builder>()
        fun point(p: Vec3) = doubleArrayOf(p.x, p.y, p.z)
        fun face(a: Vec3, b: Vec3, c: Vec3, k: Int, i: Int) {
            val n = (b - a) cross (c - a)
            val up = n.y / max(1e-12, n.length)
            val band = BAND[k]
            val streak = h(i * 83 + band * 29 + 131)
            val tone = when {
                k < 2 -> if (streak < 0.85) SceneryTone.MOSS else SceneryTone.SOIL
                up > 0.42 -> SceneryTone.MOSS
                up < -0.55 -> SceneryTone.SHALE
                // Alternating light and dark strata, broken by vertical streaks of the neighbouring stone.
                streak < 0.22 -> if (band % 2 == 0) SceneryTone.SLATE else SceneryTone.GRANITE
                band % 2 == 0 -> SceneryTone.GRANITE
                band == 3 -> SceneryTone.SHALE
                else -> SceneryTone.SLATE
            }
            val normal = point(n)
            colours.getOrPut(tone) { SceneryShapes.Builder(tone) }.tri(point(a), point(b), point(c), normal, normal, normal)
        }
        // The rim's 64 edges meet the first row's 128 columns: three triangles per lawn edge.
        for (i in 0 until SIDES) {
            val a = rings[0][i]; val b = rings[0][(i + 1) % SIDES]
            val c = rings[1][2 * i]; val m = rings[1][2 * i + 1]; val d = rings[1][(2 * i + 2) % AROUND]
            face(a, b, m, 0, 2 * i)
            face(a, m, c, 0, 2 * i)
            face(b, d, m, 0, 2 * i + 1)
        }
        for (k in 1 until rings.size) for (i in 0 until AROUND) {
            val j = (i + 1) % AROUND
            val a = rings[k][i]
            val b = rings[k][j]
            if (k == rings.lastIndex) {
                face(a, b, tip, k, i)
            } else {
                val c = rings[k + 1][i]
                val d = rings[k + 1][j]
                if ((i + k) % 2 == 0) {
                    face(a, b, c, k, i)
                    face(b, d, c, k, i)
                } else {
                    face(a, b, d, k, i)
                    face(a, d, c, k, i)
                }
            }
        }
        hanging(rings, cx, cz, height, colours)
        return colours.values.map { it.build() }
    }

    /**
     * Creepers from the rim and the shelves, roots from the first overhang: closed, tapering three-sided strands
     * hanging straight down, a hand's width in front of the face below them, swaying nowhere (the rock is still).
     */
    private fun hanging(rings: Array<Array<Vec3>>, cx: Double, cz: Double, height: Double, out: MutableMap<SceneryTone, SceneryShapes.Builder>) {
        val h = Scenery::hash01
        fun strand(tone: SceneryTone, top: Vec3, along: Vec3, width: Double, length: Double, thick: Double, seed: Int) {
            val b = out.getOrPut(tone) { SceneryShapes.Builder(tone) }
            val inward = Vec3(cx - top.x, 0.0, cz - top.z).let { it * (1.0 / max(1e-9, hypot(it.x, it.z))) }
            val segments = 3
            val ring = Array(segments + 1) { s ->
                val u = s.toDouble() / segments
                val half = width * 0.5 * (1.0 - 0.72 * u)
                // A slight kink per segment: the strand is not a ruler.
                val sway = along * (0.12 * width * (h(seed * 5 + s) - 0.5))
                val c = top + Vec3(0.0, -length * u, 0.0) + sway
                arrayOf(c - along * half, c + along * half, c + inward * (thick * (1.0 - 0.6 * u)))
            }
            fun p(v: Vec3) = doubleArrayOf(v.x, v.y, v.z)
            fun tri(a: Vec3, bb: Vec3, c: Vec3) {
                val n = p((bb - a) cross (c - a))
                b.tri(p(a), p(bb), p(c), n, n, n)
            }
            for (s in 0 until segments) for (e in 0 until 3) {
                val f = (e + 1) % 3
                val a = ring[s][e]; val bb = ring[s][f]; val c = ring[s + 1][e]; val d = ring[s + 1][f]
                tri(a, bb, c)
                tri(bb, d, c)
            }
            tri(ring[0][0], ring[0][2], ring[0][1])
            tri(ring[segments][0], ring[segments][1], ring[segments][2])
        }
        fun along(row: Array<Vec3>, i: Int): Vec3 {
            val d = row[(i + 1) % row.size] - row[(i - 1 + row.size) % row.size]
            val l = max(1e-9, hypot(d.x, d.z))
            return Vec3(d.x / l, 0.0, d.z / l)
        }
        fun inset(p: Vec3, metres: Double): Vec3 {
            val d = Vec3(cx - p.x, 0.0, cz - p.z)
            val l = max(1e-9, hypot(d.x, d.z))
            return Vec3(p.x + d.x / l * metres, p.y - 0.02, p.z + d.z / l * metres)
        }
        val scale = (height / 40.0).coerceIn(0.35, 1.0)
        // From the lawn's edge: on every third column and a few more, never at a plot corner.
        val rim = rings[1]
        for (i in 0 until AROUND) {
            if (i % 3 != 0 && h(i * 19 + 2) > 0.25) continue
            val u = (i % (AROUND / 4)).toDouble() / (AROUND / 4)
            if (abs(u - 0.0) < 0.05 || abs(u - 1.0) < 0.05) continue
            val width = (0.32 + 0.45 * h(i * 7 + 1)) * scale
            val top = inset(rings[0][(i / 2) % SIDES] + (rings[0][((i + 1) / 2) % SIDES] - rings[0][(i / 2) % SIDES]) * 0.5, 0.18 + width * 0.5)
            val tone = if (h(i * 13 + 3) < 0.7) SceneryTone.LEAF else SceneryTone.MOSS
            strand(tone, top, along(rim, i), width, (0.04 + 0.13 * h(i * 11 + 4)) * height, 0.1 * scale, i)
        }
        // From the shelves, longer: the band below is cut back, so these hang free.
        for (k in SHELF) {
            val row = rings[k]
            for (i in 0 until AROUND) {
                if (h(i * 23 + k * 7) > 0.3) continue
                val width = (0.28 + 0.4 * h(i * 5 + k)) * scale
                val top = inset(row[i], width * 0.5 + 0.08)
                strand(if (h(i + k * 3) < 0.6) SceneryTone.LEAF else SceneryTone.MOSS, top, along(row, i), width,
                    (0.05 + 0.12 * h(i * 3 + k * 5)) * height, 0.09 * scale, i * 31 + k)
            }
        }
        // Roots from the first overhang's underside.
        val under = rings[6]
        for (i in 0 until AROUND step 2) {
            if (h(i * 41 + 9) > 0.35) continue
            val top = inset(under[i], 0.3)
            strand(SceneryTone.TRUNK, top, along(under, i), 0.14 * scale, (0.025 + 0.05 * h(i * 3 + 1)) * height, 0.07 * scale, i * 7 + 3)
        }
    }
}
