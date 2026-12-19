package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Local to the lawn. The top shares the exact lawn edges, including the 64 edges of the circular base.
 * The profile descends monotonically while the rock strata and the vertical fissures vary independently.
 * Four material batches for the entire island. No geometry changes during an orbit.
 */
internal object FloatingIsland {
    private const val SIDES = 64
    private val levels = doubleArrayOf(0.0, 0.036, 0.13, 0.30, 0.46, 0.54, 0.72, 0.84, 0.93)
    private val widths = doubleArrayOf(1.0, 0.995, 0.976, 0.958, 0.89, 0.80, 0.54, 0.38, 0.17)

    fun meshes(plot: Plot): List<SceneryMesh> {
        val cx = (plot.east - plot.west) * 0.5
        val cz = (plot.front - plot.rear) * 0.5
        val height = (sqrt(plot.width * plot.depth) * 0.61).coerceIn(5.0, 28.0)
        val lip = -Scenery.BASE_THICK_M
        val tip = Vec3(cx + plot.width * 0.08, lip - height, cz - plot.depth * 0.074)
        fun edge(i: Int): Vec3 {
            val theta = i * (2 * PI / SIDES)
            if (plot.round) return Vec3(plot.east * cos(theta), lip, plot.east * sin(theta))
            val n = SIDES / 4
            val u = (i % n).toDouble() / n
            return when (i / n) {
                0 -> Vec3(plot.east, lip, -plot.rear + plot.depth * u)
                1 -> Vec3(plot.east - plot.width * u, lip, plot.front)
                2 -> Vec3(-plot.west, lip, plot.front - plot.depth * u)
                else -> Vec3(-plot.west + plot.width * u, lip, -plot.rear)
            }
        }
        // Keep the same rock features when an edge is dragged. No seeding from dimensions or time.
        val rings = Array(levels.size) { k ->
            Array(SIDES) { i ->
                val rim = edge(i)
                if (k == 0) rim else {
                    val theta = i * 2.0 * PI / SIDES
                    val spine = 0.5 + 0.27 * sin(7 * theta + 0.6) + 0.14 * cos(13 * theta) +
                        0.09 * sin(21 * theta)
                    val fracture = Scenery.hash01(47 * i + 71)
                    val grain = Scenery.hash01(93 * k + i * 137 + 39)
                    val deep = levels[k]
                    // Long vertical fracture lines ending at different depths avoid a stack of even terraces.
                    val spur = (1.0 - fracture) * 0.62 + (1.0 - spine) * 0.38
                    val shelf = (0.50 + 0.31 * sin(theta * 4 + 0.7) + 0.19 * cos(theta * 9))
                    val t = deep + minOf(deep, 1.0 - deep) *
                        (0.49 * (shelf - 0.5) + 0.47 * (spur - 0.5) + 0.14 * (grain - 0.5))
                    val radius = widths[k] * (1.0 - minOf(deep * 5.2, 1.0) *
                        (0.19 * spine + 0.15 * fracture + 0.093 * grain + (1.0 - shelf) * deep * 0.21))
                    val drift = 1.0 - widths[k]
                    Vec3(cx + (rim.x - cx) * radius + (tip.x - cx) * drift,
                        lip - t * height, cz + (rim.z - cz) * radius + (tip.z - cz) * drift)
                }
            }
        }
        val colours = linkedMapOf<SceneryTone, SceneryShapes.Builder>()
        fun point(p: Vec3) = doubleArrayOf(p.x, p.y, p.z)
        fun face(a: Vec3, b: Vec3, c: Vec3, k: Int, i: Int) {
            val n = (b - a) cross (c - a)
            val sediment = Scenery.hash01(i * 83 + 131) * 0.72 + Scenery.hash01(k * 23 + i * 11) * 0.28
            val tone = when {
                k < 2 && sediment < (if (k == 0) 0.67 else 0.24) -> SceneryTone.MOSS
                sediment < 0.22 + 0.038 * k -> SceneryTone.SHALE
                sediment > 0.59 + k * 0.039 -> SceneryTone.GRANITE
                else -> SceneryTone.SLATE
            }
            val normal = point(n)
            colours.getOrPut(tone) { SceneryShapes.Builder(tone) }
                .tri(point(a), point(b), point(c), normal, normal, normal)
        }
        for (k in rings.indices) for (i in 0 until SIDES) {
            val j = (i + 1) % SIDES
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
        return colours.values.map { it.build() }
    }
}

/** Cloud sea in the display cubemap only. Evaluate in projected world coordinates for continuous face seams. */
internal object CloudSea {
    private fun smooth(u: Float) = u * u * (3f - 2f * u)
    private fun noise(x: Float, y: Float): Float {
        val i = kotlin.math.floor(x).toInt()
        val j = kotlin.math.floor(y).toInt()
        val u = smooth(x - i)
        val v = smooth(y - j)
        fun row(z: Int): Float {
            val seed = z * 2017 + i
            val a = Scenery.hash01(seed).toFloat()
            return a + (Scenery.hash01(seed + 1).toFloat() - a) * u
        }
        return row(j) * (1 - v) + row(j + 1) * v
    }

    fun add(x: Float, y: Float, z: Float, horizon: FloatArray, rgb: FloatArray) {
        if (y >= -0.085f) return
        val fade = smooth(((-y - 0.085f) / 0.29f).coerceIn(0f, 1f))
        val scale = 2.45f / (0.23f - y)
        val a = x * scale + 2.19f
        val b = z * scale - 0.73f
        val large = noise(a, b)
        val rolls = noise(a * 1.89f + 5.2f, b * 2.13f)
        val small = noise(a * 4.9f, b * 4.9f - 17f)
        val crest = noise(a * 9.1f, b * 9.1f + 4f)
        val density = smooth(((large * 0.44f + rolls * 0.29f + small * 0.17f + crest * 0.1f - 0.27f) * 2.24f).coerceIn(0f, 1f))
        val relief = large - noise(a + 0.21f, b - 0.13f)
        for (c in 0..2) {
            val shade = 0.38f + 0.088f * c + density * (0.72f - 0.078f * c + relief * 0.64f) + 0.042f * crest
            rgb[c] += (horizon[c] * shade - rgb[c]) * fade
        }
    }
}
