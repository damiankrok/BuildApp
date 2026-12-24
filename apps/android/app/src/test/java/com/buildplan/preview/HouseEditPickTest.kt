package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.camera.ContentFrame
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.camera.TapRay
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.ui.edit.EditPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What one touch on the edited house may mean, on the shipped house itself. */
class HouseEditPickTest {
    private val house = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val shown = house.objects.filter { it.hasGeometry }
    private fun hostOf(o: SceneObject) = o.metadata!!.relations.first { it.role == "hosting wall" }.targetId
    /** A window that leaves some of its wall under it. */
    private val window = house.objects.first { w -> w.kind == "window" && w.bounds.min.y > house.objectById(hostOf(w))!!.bounds.min.y + 0.5 }
    private val wall = house.objectById(hostOf(window))!!

    /** From outside, straight at a point of a wall. */
    private fun ray(at: Vec3): TapRay.Ray {
        val s = wall.bounds.size
        val out = if (s.x < s.z) Vec3(if (wall.bounds.center.x > house.bounds.center.x) 1.0 else -1.0, 0.0, 0.0) else Vec3(0.0, 0.0, if (wall.bounds.center.z > house.bounds.center.z) 1.0 else -1.0)
        return TapRay.Ray(at + out * 30.0, out * -1.0)
    }
    private fun touch(at: Vec3, picked: String?, box: (SceneObject) -> Rect? = { null }) = EditPick.candidates(Offset(100f, 100f), picked, house, shown, ray(at), box, 60f)

    @Test fun aPaneIsTheWindowThenItsWallThenTheStorey() {
        val ids = touch(window.bounds.center, null)
        assertEquals(window.id, ids[0])
        assertTrue(ids.toString(), ids.indexOf(wall.id) in 1..4)
        assertEquals("the whole side of the house comes before its one wall", ids.indexOf(wall.id) - 1, ids.indexOf(EditPick.FACE + wall.id))
        assertEquals(listOf(wall.id, wall.levelId), EditPick.hosts(window.id, house))
        assertEquals(ids.distinct(), ids)
        assertTrue("an opening is never offered where a window stands in it", ids.none { house.objectById(it)?.kind == "opening" })
    }

    @Test fun theGlassWinsOverTheRoomSeenThroughIt() {
        val seen = ray(window.bounds.center)
        val behind = shown.filter { it.id != window.id && it.id != wall.id && TapRay.hit(it, seen) != null }.maxBy { TapRay.hit(it, seen)!! }
        assertTrue(TapRay.hit(behind, seen)!! > TapRay.hit(window, seen)!!)
        assertEquals(window.id, touch(window.bounds.center, behind.id)[0])
    }

    @Test fun aSmallThingIsHitBesideIt() {
        val lintel = Vec3(window.bounds.center.x, (wall.bounds.min.y + window.bounds.min.y) / 2, window.bounds.center.z)
        val seen = TapRay.hit(wall, ray(lintel)) != null
        assertTrue("the wall is under the finger there", seen)
        val bare = touch(lintel, wall.id)
        assertEquals("on the bare wall it is the whole side of the house", EditPick.FACE + wall.id, bare.first { house.objectById(it)?.kind != "surfaceRegion" })
        // The window drawn 40 pixels wide, its edge 30 pixels from the finger.
        assertEquals(window.id, touch(lintel, wall.id) { if (it === window) Rect(130f, 90f, 170f, 120f) else null }[0])
        assertEquals("a large one has to be touched itself", bare, touch(lintel, wall.id) { if (it === window) Rect(130f, 0f, 530f, 420f) else null })
    }

    @Test fun aWallBetweenItsWindowsAndUnderItsFlashingIsTheWall() {
        val lintel = Vec3(window.bounds.center.x, (wall.bounds.min.y + window.bounds.min.y) / 2, window.bounds.center.z)
        fun first(box: (SceneObject) -> Rect?) = touch(lintel, wall.id, box).first { house.objectById(it)?.kind != "surfaceRegion" }
        assertEquals("a window a finger wide takes nothing beside it", EditPick.FACE + wall.id, first { if (it === window) Rect(110f, 40f, 230f, 160f) else null })
        val edge = shown.filter { it.kind == "linearSolid" }
        assertTrue(edge.isNotEmpty())
        assertEquals("nor does the edge of a roof", EditPick.FACE + wall.id, first { if (it in edge) Rect(0f, 80f, 400f, 84f) else null })
    }

    @Test fun aWallPaintedAllOverIsTheWallAndAPatchIsThePatch() {
        val away = TapRay.Ray(Vec3(0.0, 100.0, 0.0), Vec3.UP)
        fun face(o: SceneObject) = o.bounds.size.let { maxOf(it.x * it.y, it.y * it.z, it.x * it.z) }
        val coats = house.objects.filter { it.kind == "surfaceRegion" }
        for (c in coats) {
            val on = house.objectById(c.metadata!!.relations.first { it.role == "on wall" }.targetId)!!
            val ids = EditPick.candidates(Offset.Zero, c.id, house, shown, away, { null }, 60f)
            assertEquals(c.id, if (face(c) >= face(on) / 2) listOf(on.id, c.id) else listOf(c.id, on.id), ids.filter { !it.startsWith(EditPick.FACE) }.take(2))
        }
        assertTrue(coats.size > 2)
    }

    @Test fun aPartitionBeginsAtTheWallUnderTheFingerAndNotOnTheFloorBehindIt() {
        var walls = 0
        var floors = 0
        for (w in house.objects.filter { it.kind == "wall" && it.hasGeometry && !EditPick.isOutside(it) }) {
            // Looked down on from above the storey, its roof and whatever is over it away.
            val storey = shown.filter { it.levelId == w.levelId }
            val thin = if (w.bounds.size.x < w.bounds.size.z) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 0.0, 1.0)
            for (side in listOf(1.0, -1.0)) {
                val on = w.bounds.center + thin * (side * minOf(w.bounds.size.x, w.bounds.size.z) / 2) + Vec3(0.0, w.bounds.size.y * 0.2, 0.0)
                val eye = on + thin * (side * 4.0) + Vec3(0.0, 5.0, 0.0)
                val ray = TapRay.Ray(eye, (on - eye).normalized())
                val hit = storey.filter { it.kind == "wall" }.mapNotNull { o -> TapRay.hit(o, ray)?.let { o to it } }.minByOrNull { it.second }
                if (hit?.first !== w) continue
                val spot = EditPick.footing(ray, house, storey)!!
                assertEquals(w.id, spot.host)
                assertTrue("on the wall itself, ${w.id}", spot.at.x in w.bounds.min.x..w.bounds.max.x && spot.at.z in w.bounds.min.z..w.bounds.max.z)
                assertEquals("on its storey's floor", house.levels.first { it.id == w.levelId }.elevation, spot.at.y, 1e-6)
                walls++
            }
            // The room beside it, far from any wall: the floor, though the wall is near.
            storey.filter { it.kind == "room" }.forEach { r ->
                val spot = EditPick.footing(TapRay.Ray(r.bounds.center + Vec3(0.0, 9.0, 0.0), Vec3(0.0, -1.0, 0.0)), house, storey)
                if (spot != null && house.objectById(spot.host)?.let(EditPick::isFloor) == true) floors++
            }
        }
        assertTrue("$walls walls", walls > 5)
        assertTrue("$floors floors", floors > 5)
    }

    @Test fun nothingUnderTheFingerIsNothing() {
        assertTrue(touch(house.bounds.max + Vec3(0.0, 20.0, 0.0), null).isEmpty())
    }

    /** OWNER: the roof could not be taken. A touch on its tiles meant the chimney or the window that stands under them. */
    @Test fun aTouchOnTheRoofIsTheRoof() {
        val camera = OrbitCamera(house.bounds)
        val insets = ContentInsets(top = 200, bottom = 700)
        for ((yaw, pitch) in listOf(35.0 to 30.0, 200.0 to 30.0, 100.0 to 45.0)) {
            val pose = camera.home().copy(yawDeg = yaw, pitchDeg = pitch)
            val lens = SceneProjection(camera, pose, 1080, 2340, insets)
            fun box(o: SceneObject): Rect? { val c = o.bounds.corners().mapNotNull { lens.project(it) }; return if (c.size < 8) null else Rect(c.minOf { it.x }, c.minOf { it.y }, c.maxOf { it.x }, c.maxOf { it.y }) }
            fun ray(p: Offset) = TapRay.through(camera, pose, ContentFrame.of(1080, 2340, insets), p.x.toDouble(), p.y.toDouble(), 1080, 2340)
            var roof = 0
            var all = 0
            val other = HashMap<String, Int>()
            for (x in 20 until 1080 step 40) for (y in 220 until 1640 step 40) {
                val at = Offset(x.toFloat(), y.toFloat())
                val front = shown.mapNotNull { o -> TapRay.hit(o, ray(at))?.let { o to it } }.minByOrNull { it.second }?.first ?: continue
                if (front.kind != "roof") continue
                all++
                val first = EditPick.candidates(at, front.id, house, shown, ray(at), ::box, 66f) { o -> EditPick.beside(o, at, 66f, shown, ::ray) }.first()
                if (first == front.id) roof++ else other.merge(house.objectById(first)?.kind ?: first, 1, Int::plus)
            }
            assertTrue("$yaw $pitch: $roof of $all, else $other", roof > all * 0.8)
        }
    }
}
