package com.buildplan.preview.presentation

import com.buildplan.preview.camera.ContentFrame
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.camera.Projection
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.tan

/**
 * v3.55.2 (OWNER: "muszę trafić palcem w ramę, bo się okno nie otworzy"): which element a tap goes through, measured
 * on the elements' own triangles. Filament's pick answers only what wrote depth, and glazing blends without writing
 * it, so a tap on a pane answered the wall behind it. A tap opens a door or a window when the ray through the finger
 * meets it (pane, sash, frame, leaf — any of its triangles) before it meets what the pick found.
 *
 * The ray is the camera's own: the same eye, axes, field of view and content frame the renderer projects with.
 */
object TapRay {
    class Ray(val origin: Vec3, val direction: Vec3)

    /** The ray through viewport pixel ([xPx], [yPx]) (top-left origin) for [pose] in a [widthPx] × [heightPx] view. */
    fun through(orbit: OrbitCamera, pose: OrbitPose, frame: ContentFrame, xPx: Double, yPx: Double, widthPx: Int, heightPx: Int): Ray {
        val w = widthPx.coerceAtLeast(1).toDouble()
        val h = heightPx.coerceAtLeast(1).toDouble()
        // Screen to the NDC the renderer drew: undo the content frame's scale and shift.
        val sx = (2.0 * xPx / w - 1.0 - frame.shiftX) / frame.scale
        val sy = (1.0 - 2.0 * yPx / h - frame.shiftY) / frame.scale
        val b = orbit.basis(pose)
        val aspect = w / h
        val eye = orbit.eye(pose)
        return if (pose.projection == Projection.ORTHOGRAPHIC) {
            val halfH = orbit.orthoHalfHeight(pose)
            Ray(eye + b.right * (sx * halfH * aspect) + b.up * (sy * halfH), b.forward)
        } else {
            val t = tan(Math.toRadians(orbit.fovDeg) / 2.0)
            Ray(eye, (b.forward + b.right * (sx * t * aspect) + b.up * (sy * t)).normalized())
        }
    }

    /** The distance along [ray] to the nearest triangle of [obj], or null when the ray misses it. */
    fun hit(obj: SceneObject, ray: Ray): Double? {
        val p = obj.positions
        var best: Double? = null
        val o = ray.origin
        val d = ray.direction
        for (t in 0 until obj.vertexCount / 3) {
            val i = t * 9
            val ax = p[i].toDouble(); val ay = p[i + 1].toDouble(); val az = p[i + 2].toDouble()
            val e1x = p[i + 3] - ax; val e1y = p[i + 4] - ay; val e1z = p[i + 5] - az
            val e2x = p[i + 6] - ax; val e2y = p[i + 7] - ay; val e2z = p[i + 8] - az
            // Möller–Trumbore
            val px = d.y * e2z - d.z * e2y; val py = d.z * e2x - d.x * e2z; val pz = d.x * e2y - d.y * e2x
            val det = e1x * px + e1y * py + e1z * pz
            if (abs(det) < 1e-12) continue
            val inv = 1.0 / det
            val tx = o.x - ax; val ty = o.y - ay; val tz = o.z - az
            val u = (tx * px + ty * py + tz * pz) * inv
            if (u < 0.0 || u > 1.0) continue
            val qx = ty * e1z - tz * e1y; val qy = tz * e1x - tx * e1z; val qz = tx * e1y - ty * e1x
            val v = (d.x * qx + d.y * qy + d.z * qz) * inv
            if (v < 0.0 || u + v > 1.0) continue
            val dist = (e2x * qx + e2y * qy + e2z * qz) * inv
            if (dist > 1e-6 && (best == null || dist < best)) best = dist
        }
        return best
    }

    /**
     * The element a tap opens: the nearest of [operable] the ray meets, provided it is no farther than what the pick
     * found ([picked], may be null for a tap beside the house). Null: the tap is the pick's.
     */
    fun opening(ray: Ray, operable: Collection<SceneObject>, picked: SceneObject?): SceneObject? {
        val near = operable.mapNotNull { o -> hit(o, ray)?.let { o to it } }.minByOrNull { it.second } ?: return null
        val wall = picked?.let { hit(it, ray) }
        // a few centimetres of slack: a pane sits inside its wall's reveal, the frame flush with the wall
        return near.first.takeIf { wall == null || near.second <= wall + 0.05 }
    }
}
