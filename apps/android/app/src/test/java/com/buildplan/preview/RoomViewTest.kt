package com.buildplan.preview

import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.PoseAnimation
import com.buildplan.preview.camera.Projection
import com.buildplan.preview.camera.RoomView
import com.buildplan.preview.scene.Visibility
import com.buildplan.preview.scene.VisibilityMode
import com.buildplan.preview.ui.RoomNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * v3.56.0 (OWNER: "kamera wjedzie do tego pomieszczenia"): standing inside a room, as arithmetic over the room's own
 * floor — the eye stands on the floor at a person's height, the pose puts it exactly there with a wide lens, the
 * layers above the room go, every fit puts the camera's own lens back — and the owner's names for the rooms.
 */
class RoomViewTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val camera = OrbitCamera(scene.bounds)
    private val rooms = RoomView.rooms(scene)

    @Test
    fun `every room of the showcase can be entered, lowest storey first`() {
        assertEquals(scene.objects.count { it.kind == "room" }, rooms.size)
        assertTrue(rooms.size >= 10)
        val storeys = rooms.map { r -> scene.levels.indexOfFirst { it.id == r.levelId } }
        assertEquals("lowest storey first", storeys.sorted(), storeys)
        // within a storey, the largest room first
        for ((a, b) in rooms.zipWithNext()) if (a.levelId == b.levelId) assertTrue(RoomView.floorArea(a) >= RoomView.floorArea(b))
    }

    @Test
    fun `the floor's area is the one the model states`() {
        for (room in rooms) {
            val stated = room.metadata?.facts?.firstOrNull { it.label == "Floor area" }?.value?.substringBefore(' ')?.toDoubleOrNull() ?: continue
            assertEquals(room.id, stated, RoomView.floorArea(room), 0.02)
        }
    }

    @Test
    fun `the eye stands on the room's own floor, at a person's height, clear of its sides`() {
        for (room in rooms) {
            val stand = RoomView.stand(room)
            assertNotNull(room.id, stand)
            stand!!
            assertTrue("${room.id}: the eye is on the floor", RoomView.onFloor(room, stand.eye.x, stand.eye.z))
            assertEquals(room.id, room.bounds.max.y + RoomView.EYE_HEIGHT_M, stand.eye.y, 1e-9)
            val b = room.bounds
            assertTrue("${room.id}: inside the room's box", stand.eye.x in b.min.x..b.max.x && stand.eye.z in b.min.z..b.max.z)
            assertTrue("${room.id}: it looks somewhere", abs(stand.lookAt.x - stand.eye.x) + abs(stand.lookAt.z - stand.eye.z) > 0.2)
        }
        assertFalse("a point beside the house is on no floor", RoomView.onFloor(rooms.first(), scene.bounds.max.x + 5.0, scene.bounds.max.z + 5.0))
    }

    @Test
    fun `the pose puts the eye exactly where it stands, looking across the room through a wide lens`() {
        for (room in rooms) {
            val stand = RoomView.stand(room)!!
            val pose = RoomView.pose(camera, stand, aspect = 0.46)
            val eye = camera.eye(pose)
            assertEquals(room.id, stand.eye.x, eye.x, 1e-6)
            assertEquals(room.id, stand.eye.y, eye.y, 1e-6)
            assertEquals(room.id, stand.eye.z, eye.z, 1e-6)
            assertEquals(Projection.PERSPECTIVE, pose.projection)
            assertEquals("a short arm: a turn looks around, it does not swing the eye through the walls", camera.minDistance, pose.distance, 1e-9)
            assertEquals(RoomView.LOOK_DOWN_DEG, pose.pitchDeg, 1e-6)
            // the camera looks towards what the stand looks at
            val forward = camera.basis(pose).forward
            val wantX = stand.lookAt.x - stand.eye.x
            val wantZ = stand.lookAt.z - stand.eye.z
            assertTrue("${room.id}: looks across the room", forward.x * wantX + forward.z * wantZ > 0.0)
            assertTrue(camera.fovOf(pose) > camera.fovDeg)
        }
    }

    @Test
    fun `the lens is wide across the picture whatever the screen's shape, and never stretched beyond reading`() {
        val upright = RoomView.lensFor(0.46)
        val sideways = RoomView.lensFor(2.1)
        assertTrue("a phone held upright gets a taller field", upright > sideways)
        assertEquals(RoomView.LENS_MAX_DEG, upright, 1e-9)
        assertEquals(RoomView.LENS_MIN_DEG, sideways, 1e-9)
        assertEquals(RoomView.LENS_ACROSS_DEG, RoomView.lensFor(1.0), 1e-9)
        assertEquals(RoomView.lensFor(1.0), RoomView.lensFor(Double.NaN), 0.0)
    }

    @Test
    fun `the layers above the room go, and the room and its walls stay`() {
        val ground = scene.groundLevelId
        for (room in rooms) {
            val mode = RoomView.visibilityFor(scene, room)
            assertEquals(room.id, if (room.levelId == ground) VisibilityMode.CUTAWAY else VisibilityMode.ROOF_OFF, mode)
            val shown = Visibility.visibleObjectIds(scene, mode)
            assertTrue("${room.id} is shown", room.id in shown)
            assertTrue("no roof over the eye", scene.objects.none { it.kind == "roof" && it.id in shown && it.levelId != ground })
            assertTrue("the room's storey keeps its walls", scene.objects.any { it.kind == "wall" && it.levelId == room.levelId && it.id in shown })
            if (room.levelId == ground) assertTrue("nothing of the storeys above", scene.objects.none { it.levelId != null && it.levelId != ground && it.id in shown })
        }
    }

    @Test
    fun `every fit puts the camera's own lens back, and a move widens it on the way`() {
        val inside = RoomView.pose(camera, RoomView.stand(rooms.first())!!, 0.46)
        assertTrue(inside.lensDeg > 0.0)
        val span = OrbitCamera.FitSpan.SQUARE
        assertEquals(0.0, camera.frame(inside, scene.bounds).lensDeg, 0.0)
        assertEquals(0.0, camera.frameBox(inside, scene.bounds, 30.0, 20.0, span).lensDeg, 0.0)
        assertEquals(0.0, camera.frameWhole(inside, 30.0, 20.0, span).lensDeg, 0.0)
        assertEquals(0.0, camera.home(span).lensDeg, 0.0)
        // a hand's turn inside the room keeps the lens
        assertEquals(inside.lensDeg, camera.orbit(inside, 10.0, 0.0).lensDeg, 0.0)
        val home = camera.home(span)
        val half = PoseAnimation.lerp(home, inside, 0.5)
        assertTrue("half way in, the lens is between the two", half.lensDeg > PoseAnimation.OWN_LENS_DEG && half.lensDeg < inside.lensDeg)
        assertEquals(inside, PoseAnimation.lerp(home, inside, 1.0))
        assertEquals(home, PoseAnimation.lerp(inside, home, 1.0))
        assertEquals("no lens either end: none on the way", 0.0, PoseAnimation.lerp(home, camera.orbit(home, 40.0, 0.0), 0.5).lensDeg, 0.0)
    }

    @Test
    fun `the owner's names are plain data that survives being kept`() {
        var names = emptyMap<String, String>()
        names = RoomNames.with(names, "room-b", "  Salon z kuchnią ")
        names = RoomNames.with(names, "room-a", "Garaż\tna dwa\nauta")
        assertEquals("Salon z kuchnią", names["room-b"])
        assertEquals("one line, no separators", "Garaż na dwa auta", names["room-a"])
        assertEquals(names, RoomNames.decode(RoomNames.encode(names)))
        assertEquals("a blank name takes the owner's name back", setOf("room-a"), RoomNames.with(names, "room-b", "   ").keys)
        assertEquals(RoomNames.MAX, RoomNames.clean("x".repeat(200)).length)
        assertTrue(RoomNames.decode(null).isEmpty())
        assertTrue(RoomNames.decode("no separator\n\tno id").isEmpty())
    }
}
