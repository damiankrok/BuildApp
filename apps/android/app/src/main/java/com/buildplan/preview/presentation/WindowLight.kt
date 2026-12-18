package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One soft pool per opening, shared by both leaves of a window. Metres in scene coordinates. */
internal data class WindowLight(val owner: String, val x: Float, val y: Float, val z: Float, val area: Float) {
    companion object {
        const val LIMIT = 6

        fun source(obj: SceneObject, center: Vec3): WindowLight? {
            var left = Float.POSITIVE_INFINITY
            var low = left
            var near = left
            var right = Float.NEGATIVE_INFINITY
            var high = right
            var far = right
            for (part in obj.parts) {
                if (part.part != GeometryPart.WINDOW_GLASS && part.part != GeometryPart.DOOR_GLASS) continue
                // The part offsets refer to vertices, not coordinates.
                for (i in part.first until part.first + part.count) {
                    val x = obj.positions[3*i]
                    val y = obj.positions[3*i + 1]
                    val z = obj.positions[3*i + 2]
                    left = min(left, x); right = max(right, x)
                    low = min(low, y); high = max(high, y)
                    near = min(near, z); far = max(far, z)
                }
            }
            val width = max(right - left, far - near)
            if (width < 0.18f || high - low < 0.25f) return null
            val x = (left + right) / 2
            val z = (near + far) / 2
            // Move the emitter out of the reveal, on the likely outside of the wall.
            val alongX = right - left > far - near
            val dx = if (alongX) 0f else if (x > center.x) 0.65f else -0.65f
            val dz = if (!alongX) 0f else if (z > center.z) 0.65f else -0.65f
            return WindowLight(obj.id, x + dx, low + (high - low)*0.43f, z + dz, width*(high - low))
        }

        fun candidates(scene: ModelScene): List<WindowLight> {
            val center = scene.bounds.center
            return scene.objects.mapNotNull { source(it, center) }.sortedByDescending { it.area }
        }

        fun choose(candidates: List<WindowLight>, visible: Set<String>): List<WindowLight> {
            val result = mutableListOf<WindowLight>()
            for (lamp in candidates) {
                if (lamp.owner !in visible || result.any {
                    abs(it.y - lamp.y) < 1.8f && abs(it.x - lamp.x) < 2.3f && abs(it.z - lamp.z) < 2.3f
                }) continue
                result += lamp
                if (result.size == LIMIT) break
            }
            return result
        }
    }
}
