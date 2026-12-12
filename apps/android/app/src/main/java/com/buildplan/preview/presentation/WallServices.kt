package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.min

/** A service stub protruding above a wall cap in the statistics cutaway, in render metres. */
internal data class WallRun(val start: Vec3, val end: Vec3, val radius: Double, val pipe: Boolean)

/** Follow a single solid cap triangle. An opening, a sloping reveal or a missing wall is never bridged. */
internal object WallServices {
    fun of(scene: ModelScene): Map<String, List<WallRun>> {
        val levels = mutableMapOf<String, MutableList<WallRun>>()
        for (wall in scene.objects) {
            val level = wall.levelId ?: continue
            if (wall.kind != "wall" || wall.bounds.size.y < 0.6) continue
            val run = capRun(wall) ?: continue
            levels.getOrPut(level) { mutableListOf() }.add(run)
        }
        return levels
    }

    private fun capRun(wall: SceneObject): WallRun? {
        var best: WallRun? = null
        var bestLength = 0.0
        val p = wall.positions
        fun point(i: Int) = Vec3(p[i].toDouble(), p[i + 1].toDouble(), p[i + 2].toDouble())
        for (part in wall.parts) {
            if (part.part != GeometryPart.WALL && part.part != GeometryPart.WALL_REVEAL) continue
            val end = 3 * (part.first + part.count)
            for (i in 3 * part.first until end - 8 step 9) {
                val peak = maxOf(p[i + 1], p[i + 4], p[i + 7])
                if (peak < wall.bounds.max.y - 0.035) continue
                val vertices = arrayOf(point(i), point(i + 3), point(i + 6))
                val cross = (vertices[1] - vertices[0]) cross (vertices[2] - vertices[0])
                val normal = cross.normalized()
                // Knee walls often end against a pitched roof. Follow the actual upper face in 3D.
                if (normal.y < 0.45) continue
                for (j in vertices.indices) {
                    val a = vertices[j]
                    val b = vertices[(j + 1) % 3]
                    val c = vertices[(j + 2) % 3]
                    val length = (b - a).length
                    if (length < 1.0 || length <= bestLength) continue
                    val width = cross.length / length
                    if (width < 0.075) continue
                    val anchor = a * 0.39 + b * 0.32 + c * 0.29
                    val variant = Math.floorMod(wall.id.hashCode(), 12)
                    val pipe = variant % 3 == 0
                    val radius = min(if (pipe) 0.026 else 0.009, width * normal.y * 0.12)
                    val sideways = if (pipe) Vec3.ZERO else Vec3(b.x - a.x, 0.0, b.z - a.z).normalized() * 0.035
                    val base = anchor - Vec3(0.0, 0.055, 0.0)
                    val tip = anchor + Vec3(0.0, 0.14 + variant * 0.014, 0.0) + sideways
                    best = WallRun(base, tip, radius, pipe)
                    bestLength = length
                }
            }
        }
        return best
    }
}
