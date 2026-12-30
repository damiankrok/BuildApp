package com.buildplan.preview

import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.ui.HouseCover
import com.buildplan.preview.ui.screen
import org.junit.Assert.*
import org.junit.Test

/** The net over the ground, while it is shaped, does not run over the house (OWNER, 1434). */
class HouseCoverTest {
    @Test fun theGroundBehindTheHouseIsHiddenAndTheGroundBeforeItIsNot() {
        val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
        val camera = OrbitCamera(scene.bounds)
        val cover = HouseCover(scene)
        val b = scene.bounds
        for (turn in listOf(0.0, 90.0, 200.0)) {
            val pose = camera.home().let { it.copy(yawDeg = turn, pitchDeg = 25.0) }
            val proj = SceneProjection(camera, pose, 720, 1560, ContentInsets(top = 0, right = 0, bottom = 0))
            val house = cover.seen { proj.screen(it) }
            val eye = camera.eye(pose)
            val out = Vec3(eye.x - b.center.x, 0.0, eye.z - b.center.z).normalized()
            val reach = (b.max - b.min).copy(y = 0.0).length / 2
            fun hidden(d: Double) = house.hides(requireNotNull(proj.screen(Vec3(b.center.x, b.min.y, b.center.z) + out * d)))
            assertTrue("$turn under the house", hidden(0.0))
            assertTrue("$turn just behind it", hidden(-reach * 0.6))
            assertFalse("$turn before it", hidden(reach + 1.0))
            assertFalse("$turn far behind it", hidden(-reach * 6))
        }
    }
}
