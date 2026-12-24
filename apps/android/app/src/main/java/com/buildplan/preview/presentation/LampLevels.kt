package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.*

/** Relative to the installed fittings. Only garden lights extend their footprint. */
internal data class LampLevels(val house: Int = 100, val garden: Int = 100) {
    fun power(outside: Boolean) = (if (outside) garden else house).coerceIn(0, 200) / 100f
    fun range(outside: Boolean) = if (outside) sqrt(power(true).coerceAtLeast(0.01f)) else 1f
}

/** One byte per texel, distance from the closest cap in the horizontal plane. Baked with the garden.
 * A uniform changes the radius without rebuilding a texture or attaching a light to every fence post.
 */
internal class PostField(fenced: Plot, x: Double, z: Double, posts: List<Vec3>) {
    private val plot = fenced.land
    val west = (x - plot.west).toFloat()
    val rear = (z - plot.rear).toFloat()
    val du = (1.0 / plot.width).toFloat()
    val dv = (1.0 / plot.depth).toFloat()
    val pixels = ByteArray(SIZE * SIZE) { (-1).toByte() }
    init {
        val dx = plot.width / SIZE
        val dz = plot.depth / SIZE
        for (post in posts) {
            val a = post.x - west
            val b = post.z - rear
            val x0 = floor((a - LIMIT) / dx).toInt().coerceAtLeast(0)
            val x1 = ceil((a + LIMIT) / dx).toInt().coerceAtMost(SIZE - 1)
            val z0 = floor((b - LIMIT) / dz).toInt().coerceAtLeast(0)
            val z1 = ceil((b + LIMIT) / dz).toInt().coerceAtMost(SIZE - 1)
            for (j in z0..z1) for (i in x0..x1) {
                val u = (i + 0.5) * dx - a
                val v = (j + 0.5) * dz - b
                val distance = (sqrt(u*u + v*v) * (255.0 / LIMIT)).roundToInt()
                val index = j * SIZE + i
                if (distance < (pixels[index].toInt() and 255)) pixels[index] = distance.toByte()
            }
        }
    }

    companion object {
        const val SIZE = 256
        const val LIMIT = 2.0f
        fun radius(levels: LampLevels) = 1.24f * levels.range(true)
    }
}
