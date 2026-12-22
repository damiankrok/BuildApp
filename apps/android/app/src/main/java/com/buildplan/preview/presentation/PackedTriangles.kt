package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.TangentFrames
import kotlin.math.max
import kotlin.math.min

/** Flat triangles as the GPU wants them. Plain arrays, so a large batch can be packed off the main thread. */
internal class PackedTriangles(points: List<Vec3>, val placement: FloatArray? = null) {
    val count = points.size
    val positions = FloatArray(count * 3)
    val tangents = FloatArray(count * 4)
    val bounds: Bounds
    init {
        val lo = DoubleArray(3) { Double.POSITIVE_INFINITY }
        val hi = DoubleArray(3) { Double.NEGATIVE_INFINITY }
        for (i in points.indices step 3) {
            val q = TangentFrames.fromNormal(((points[i + 1] - points[i]) cross (points[i + 2] - points[i])).normalized())
            for (j in i until i + 3) {
                val p = points[j]
                positions[j * 3] = p.x.toFloat()
                positions[j * 3 + 1] = p.y.toFloat()
                positions[j * 3 + 2] = p.z.toFloat()
                q.copyInto(tangents, j * 4)
                lo[0] = min(lo[0], p.x); lo[1] = min(lo[1], p.y); lo[2] = min(lo[2], p.z)
                hi[0] = max(hi[0], p.x); hi[1] = max(hi[1], p.y); hi[2] = max(hi[2], p.z)
            }
        }
        bounds = Bounds(Vec3(lo[0], lo[1], lo[2]), Vec3(hi[0], hi[1], hi[2]))
    }
}
