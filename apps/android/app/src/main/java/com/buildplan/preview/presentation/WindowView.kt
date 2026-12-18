package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart

/** Both faces of a pane share the outward direction of its opening. Face winding alone
 * cannot tell a viewer outside a closed glass box from one looking out of the room. */
internal object WindowView {
    fun isPane(part: GeometryPart) = part == GeometryPart.WINDOW_GLASS ||
        part == GeometryPart.DOOR_GLASS || part == GeometryPart.ROOFLIGHT_GLASS

    fun outward(obj: SceneObject, part: ScenePart, centre: Vec3): Vec3 {
        val points = obj.positions
        fun point(i: Int) = Vec3(points[i * 3].toDouble(), points[i * 3 + 1].toDouble(), points[i * 3 + 2].toDouble())
        // Ignore edge faces of the glass box. A roof window's outside points towards the sky.
        var normal = Vec3(0.0, 0.0, 0.0)
        var largest = 0.0
        for (i in part.first until part.first + part.count - 2 step 3) {
            val p = point(i)
            val cross = (point(i + 1) - p) cross (point(i + 2) - p)
            val area = cross dot cross
            if (area > largest) {
                normal = cross
                largest = area
            }
        }
        if (largest < 1e-14) return Vec3.UP
        val outside = if (part.part == GeometryPart.ROOFLIGHT_GLASS) Vec3.UP else obj.bounds.center - centre
        return normal.normalized() * if ((normal dot outside) < 0.0) -1.0 else 1.0
    }
}
