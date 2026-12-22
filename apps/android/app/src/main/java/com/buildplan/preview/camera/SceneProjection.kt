package com.buildplan.preview.camera

import com.buildplan.preview.math.Vec3
import kotlin.math.abs
import kotlin.math.tan

/** Project annotations and unproject touches with the same lens and chrome offsets as Filament. */
internal class SceneProjection(
    orbit: OrbitCamera,
    pose: OrbitPose,
    private val width: Int,
    private val height: Int,
    insets: ContentInsets,
) {
    private val axes = orbit.basis(pose)
    private val eye = orbit.eye(pose)
    private val near = orbit.clipPlanes(pose).first
    private val perspective = pose.projection == Projection.PERSPECTIVE
    private val half = if (perspective) tan(Math.toRadians(orbit.fovOf(pose)) / 2.0) else orbit.orthoHalfHeight(pose)
    private val frame = ContentFrame.of(width, height, insets)
    private val scale = height * frame.scale / (2 * half)
    private val centerX = width * (1 + frame.shiftX) / 2
    private val centerY = height * (1 - frame.shiftY) / 2

    data class Pixel(val x: Float, val y: Float)

    fun project(point: Vec3): Pixel? = project(point, { null }, ::Pixel)

    /** The drawing pass consumes the two coordinates directly, without a vector and a Pixel per vertex. */
    inline fun <T> project(point: Vec3, clipped: () -> T, pixel: (Float, Float) -> T): T =
        project(point.x, point.y, point.z, clipped, pixel)

    /** The same for a point that is only computed for this frame: no vector is made for it. */
    inline fun <T> project(px: Double, py: Double, pz: Double, clipped: () -> T, pixel: (Float, Float) -> T): T {
        val x = px - eye.x
        val y = py - eye.y
        val z = pz - eye.z
        val f = axes.forward
        val depth = x * f.x + y * f.y + z * f.z
        if (depth < near || height <= 0 || width <= 0) return clipped()
        val pixels = if (perspective) scale / depth else scale
        val r = axes.right
        val u = axes.up
        val screenX = centerX + (x * r.x + y * r.y + z * r.z) * pixels
        val screenY = centerY - (x * u.x + y * u.y + z * u.z) * pixels
        return if (screenX.isFinite() && screenY.isFinite()) pixel(screenX.toFloat(), screenY.toFloat()) else clipped()
    }

    fun onPlane(x: Float, y: Float, elevation: Double): Vec3? {
        if (scale <= 0.0) return null
        val delta = axes.right * ((x - centerX) / scale) + axes.up * ((centerY - y) / scale)
        val start = if (perspective) eye else eye + delta
        val ray = if (perspective) axes.forward + delta else axes.forward
        if (abs(ray.y) < 1e-8) return null
        val depth = (elevation - start.y) / ray.y
        return if (depth >= near) start + ray * depth else null
    }
}
