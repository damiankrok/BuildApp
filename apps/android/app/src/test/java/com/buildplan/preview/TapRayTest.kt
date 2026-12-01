package com.buildplan.preview

import com.buildplan.preview.camera.ContentFrame
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.OpeningMotion
import com.buildplan.preview.presentation.TapRay
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.SceneObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** v3.55.2: a tap on a pane opens its window — the pick alone answered the wall behind the glass. */
class TapRayTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val operable = OpeningMotion.allOf(scene).keys.map { id -> scene.objects.first { it.id == id } }

    private fun glassCentre(o: SceneObject): Vec3 {
        val pts = o.parts.filter { it.part == GeometryPart.WINDOW_GLASS }.flatMap { p -> (p.first until p.first + p.count).map { v -> Vec3(o.positions[v * 3].toDouble(), o.positions[v * 3 + 1].toDouble(), o.positions[v * 3 + 2].toDouble()) } }
        return Vec3(pts.sumOf { it.x } / pts.size, pts.sumOf { it.y } / pts.size, pts.sumOf { it.z } / pts.size)
    }

    private val hs = operable.first { o -> o.metadata?.facts?.any { it.label == "Module" && it.value == "Sliding hs" } == true }

    @Test
    fun `the centre of the screen looking at a pane opens its window, whatever the pick found behind it`() {
        val c = glassCentre(hs)
        val orbit = OrbitCamera(scene.bounds)
        // a pose looking at the pane from outside: the eye on the side away from the house's centre
        val out = (c - scene.bounds.center).let { Vec3(it.x, 0.0, it.z) }.normalized()
        val yaw = Math.toDegrees(kotlin.math.atan2(out.x, out.z))
        val pose = OrbitPose(c, Vec3.ZERO, yaw, 5.0, 8.0)
        val ray = TapRay.through(orbit, pose, ContentFrame.IDENTITY, 540.0, 960.0, 1080, 1920)
        val behind = scene.objects.filter { it.kind == "wall" && it.hasGeometry }.mapNotNull { w -> TapRay.hit(w, ray)?.let { w to it } }.maxByOrNull { it.second }?.first
        assertNotNull("a wall stands behind the pane", behind)
        assertEquals(hs.id, TapRay.opening(ray, operable, behind)?.id)
        assertEquals(hs.id, TapRay.opening(ray, operable, null)?.id)
    }

    @Test
    fun `a wall nearer than the window keeps the tap`() {
        val c = glassCentre(hs)
        // from inside the house through the pane outward: the nearest wall on the way is the pick's
        val dir = (c - scene.bounds.center).let { Vec3(it.x, 0.0, it.z) }.normalized()
        val origin = c - dir * 30.0
        val ray = TapRay.Ray(origin, dir)
        val nearer = scene.objects.filter { it.kind == "wall" && it.hasGeometry }.mapNotNull { w -> TapRay.hit(w, ray)?.let { w to it } }
            .filter { it.second < (TapRay.hit(hs, ray) ?: 0.0) - 0.5 }.minByOrNull { it.second }?.first
        assertNotNull("a wall stands in front of it from this side", nearer)
        assertNull(TapRay.opening(ray, listOf(hs), nearer))
    }
}
