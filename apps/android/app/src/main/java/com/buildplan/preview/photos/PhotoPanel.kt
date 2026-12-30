package com.buildplan.preview.photos

import com.buildplan.preview.math.Vec3
import kotlin.math.max
import kotlin.math.min

/**
 * The piece of a wall a photo covers, as a mesh: the rectangle its marks were set to, without the windows and doors in
 * it. OWNER, 1434: "miałem nadzieję, że się pojawi obrazek tak, jak rogi ustawiłem na ścianie, zamiast znacznika".
 */
class PhotoPanel(
    /** In the photo's own metres on the wall, what [Rectify] is asked for. */
    val left: Double, val right: Double, val bottom: Double, val top: Double,
    /** x, y, z, u, v a vertex; v grows downwards, as the picture's rows do. */
    val vertices: FloatArray,
    val indices: ShortArray,
    val normal: Vec3,
    val middle: Vec3,
) {
    /** Whether [other] lies on the same face with its middle behind this one. */
    fun covers(other: PhotoPanel): Boolean {
        if ((normal dot other.normal) < 0.99 || kotlin.math.abs((other.middle - middle) dot normal) > 0.1) return false
        val along = Vec3(normal.z, 0.0, 0.0 - normal.x)
        val d = other.middle - middle
        return kotlin.math.abs(d dot along) < (right - left) / 2 && kotlin.math.abs(d.y) < (top - bottom) / 2
    }

    override fun equals(other: Any?) = other is PhotoPanel && left == other.left && right == other.right && bottom == other.bottom && top == other.top &&
        vertices.contentEquals(other.vertices) && indices.contentEquals(other.indices)
    override fun hashCode() = vertices.contentHashCode()

    companion object {
        /** Before the wall, metres: past the plaster's grain and a board's edge, near enough to lie on it. */
        const val LIFT = 0.02
        private const val LEAST = 0.05

        /** Null where the marks have no place on the wall, or none that is still there. */
        fun of(frame: PhotoFrame, face: WallFace): PhotoPanel? {
            if (!frame.placed) return null
            val scale = frame.toModel
            val rise = frame.floorRiseM
            val wall = max(face.height ?: 0.0, min(face.reach, (frame.bottom!! - rise + frame.heightM)))
            // Marked by a window the photo is of the wall round it; marked by its own corners it is what lies between them.
            val whole = frame.source == FrameSource.OPENING
            val x0 = (if (whole) 0.0 else frame.left!! * scale).coerceIn(0.0, face.width)
            val x1 = (if (whole) face.width else (frame.left!! + frame.widthM) * scale).coerceIn(0.0, face.width)
            val y0 = (if (whole) 0.0 else frame.bottom - rise).coerceIn(0.0, wall)
            val y1 = (if (whole) wall else frame.bottom - rise + frame.heightM).coerceIn(0.0, wall)
            if (x1 - x0 < LEAST || y1 - y0 < LEAST) return null
            val holes = face.openings.filter { it.right > x0 && it.left < x1 && it.top > y0 && it.bottom < y1 }
            fun cuts(a: Double, b: Double, at: List<Double>) = (listOf(a, b) + at.filter { it > a + 1e-4 && it < b - 1e-4 }).sorted().distinct()
            val xs = cuts(x0, x1, holes.flatMap { listOf(it.left, it.right) })
            val ys = cuts(y0, y1, holes.flatMap { listOf(it.bottom, it.top) })
            val vertices = ArrayList<Float>()
            val indices = ArrayList<Short>()
            for (i in 1 until xs.size) for (k in 1 until ys.size) {
                val cx = (xs[i - 1] + xs[i]) / 2; val cy = (ys[k - 1] + ys[k]) / 2
                if (holes.any { cx > it.left && cx < it.right && cy > it.bottom && cy < it.top }) continue
                val first = vertices.size / 5
                for ((x, y) in listOf(xs[i - 1] to ys[k - 1], xs[i] to ys[k - 1], xs[i] to ys[k], xs[i - 1] to ys[k])) {
                    val p = face.point(Spot(x, y), LIFT)
                    vertices += listOf(p.x.toFloat(), p.y.toFloat(), p.z.toFloat(), ((x - x0) / (x1 - x0)).toFloat(), ((y1 - y) / (y1 - y0)).toFloat())
                }
                for (n in intArrayOf(0, 1, 2, 0, 2, 3)) indices += (first + n).toShort()
            }
            if (indices.isEmpty()) return null
            return PhotoPanel(x0 / scale, x1 / scale, y0 + rise, y1 + rise, vertices.toFloatArray(), indices.toShortArray(), face.normal, face.point(Spot((x0 + x1) / 2, (y0 + y1) / 2), LIFT))
        }
    }
}
