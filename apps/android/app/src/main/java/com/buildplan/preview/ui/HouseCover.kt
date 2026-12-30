package com.buildplan.preview.ui

import androidx.compose.ui.geometry.Offset
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import kotlin.math.roundToInt

/**
 * What of the ground the house stands in front of, for the lines drawn over the picture (OWNER's plot editor, 1434):
 * seen from above the ground, a place on it is behind a body exactly when it lies within that body's outline on screen.
 */
internal class HouseCover(scene: ModelScene) {
    /** The corners of every body that can hide the ground, each once. */
    private val bodies: List<List<Vec3>> = scene.objects
        .filter { it.hasGeometry && it.kind in KINDS && it.bounds.max.y > scene.groundOf() + 0.5 }
        .map { o -> List(o.vertexCount) { i -> Triple(cm(o.positions[3 * i]), cm(o.positions[3 * i + 1]), cm(o.positions[3 * i + 2])) }.distinct().map { (x, y, z) -> Vec3(x / 100.0, y / 100.0, z / 100.0) } }

    private fun cm(v: Float) = (v * 100).roundToInt()
    private fun ModelScene.groundOf() = objects.filter { it.kind == "wall" && it.levelId == groundLevelId }.minOfOrNull { it.bounds.min.y } ?: bounds.min.y

    /** The outlines as one camera sees them. */
    fun seen(screen: (Vec3) -> Offset?): Outlines = Outlines(bodies.mapNotNull { b ->
        RingLabels.hull(b.mapNotNull(screen)).takeIf { it.size > 2 }
    })

    class Outlines(private val hulls: List<List<Offset>>) {
        private val boxes = hulls.map { h -> floatArrayOf(h.minOf { it.x }, h.minOf { it.y }, h.maxOf { it.x }, h.maxOf { it.y }) }

        fun hides(p: Offset): Boolean = hulls.indices.any { i ->
            val b = boxes[i]
            p.x > b[0] && p.x < b[2] && p.y > b[1] && p.y < b[3] && hulls[i].let { h ->
                h.indices.all { k -> val u = h[k]; val v = h[(k + 1) % h.size]; (v.x - u.x) * (p.y - u.y) - (v.y - u.y) * (p.x - u.x) >= 0f }
            }
        }
    }

    private companion object {
        val KINDS = setOf("wall", "roof", "roofPlane", "chimney", "wallPanel", "linearSolid")
    }
}
