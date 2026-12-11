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

    fun project(point: Vec3): Pixel? {
        val relative = point - eye
        val depth = relative dot axes.forward
        if (depth < near || height <= 0 || width <= 0) return null
        val pixels = if (perspective) scale / depth else scale
        val x = centerX + (relative dot axes.right) * pixels
        val y = centerY - (relative dot axes.up) * pixels
        return if (x.isFinite() && y.isFinite()) Pixel(x.toFloat(), y.toFloat()) else null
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
