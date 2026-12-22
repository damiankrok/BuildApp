package com.buildplan.preview

import com.buildplan.preview.photos.PhotoSide
import com.buildplan.preview.photos.Spot
import com.buildplan.preview.photos.WallFace
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A wall's faces as someone in the room, or in the garden, sees them, on every house the app ships. */
class WallFaceTest {
    private val houses: List<ModelScene> by lazy { TestScenes.index.filter { it.showcase != null }.map { TestScenes.scene(it.key) } }

    private fun walls(s: ModelScene): List<SceneObject> = s.objects.filter { it.kind == "wall" && it.hasGeometry }
    private inline fun each(use: (ModelScene, SceneObject, List<WallFace>) -> Unit) = houses.forEach { s -> walls(s).forEach { use(s, it, WallFace.of(it, s)) } }

    @Test
    fun `every wall of every shipped house has a face, square to itself and no longer than the wall with its corners`() {
        var count = 0
        each { s, w, faces ->
            assertTrue("${s.key} ${w.id}", faces.isNotEmpty() || w.bounds.size.let { maxOf(it.x, it.z) } < 0.9)
            for (f in faces) {
                count++
                assertEquals(1.0, f.along.length, 1e-6)
                assertEquals(0.0, f.along dot f.normal, 1e-9)
                assertEquals("right hand of someone who looks at it", 1.0, (f.normal cross f.along).y, 1e-9)
                val thick = 0.8
                val c = w.bounds.corners().map { it dot f.along }
                assertTrue("${s.key} ${w.id}", f.width <= c.max() - c.min() + 2 * thick)
                assertTrue(f.reach > 0.2 && (f.height ?: 0.5) <= f.reach + 0.41)
            }
        }
        assertTrue("$count", count > 200)
    }

    @Test
    fun `a point of a face lies on the wall's own surface`() {
        each { s, w, faces ->
            for (f in faces) {
                val p = f.point(Spot(f.width / 2, 0.2))
                val b = w.bounds.padded(0.1)
                assertTrue("${s.key} ${w.id} $p", p.x in b.min.x..b.max.x && p.z in b.min.z..b.max.z && p.y in b.min.y..b.max.y)
                assertTrue("before it, not inside", (f.point(Spot(0.0, 0.0), 0.5) - f.point(Spot(0.0, 0.0)) dot f.normal) > 0.49)
            }
        }
    }

    @Test
    fun `a wall between rooms is one stretch for each room, from corner to corner`() {
        var split = 0
        each { s, w, faces ->
            val rooms = faces.filter { it.side == PhotoSide.ROOM }
            assertEquals("${w.id}: one stretch a room and side", rooms.size, rooms.distinctBy { it.roomId to it.facingDeg.toInt() }.size)
            for (f in rooms) {
                val room = s.objectById(f.roomId)!!
                assertTrue("${w.id}: the face looks into its room", (room.bounds.center - f.point(Spot(f.width / 2, 0.0)) dot f.normal) > 0)
                assertTrue(f.width <= maxOf(room.bounds.size.x, room.bounds.size.z) * 1.42 + 0.1)
                assertTrue("the floor is the room's", abs(f.origin.y - room.bounds.min.y) < 0.35)
            }
            if (rooms.groupBy { it.facingDeg.toInt() }.any { it.value.size > 1 }) split++
        }
        assertTrue("$split", split >= 5)
    }

    @Test
    fun `an outer wall has a garden side, an inner one has none`() {
        for (s in houses) {
            var outer = 0
            for (w in walls(s)) {
                val type = w.metadata?.facts?.firstOrNull { it.label == "Type" }?.value
                val out = WallFace.of(w, s).count { it.side == PhotoSide.OUTSIDE }
                if (type == "Interior") assertEquals("${s.key} ${w.id}", 0, out) else outer += minOf(out, 1)
            }
            assertTrue("${s.key} $outer", outer >= 4)
        }
    }

    @Test
    fun `openings are where the model has them, mirrored from the other side`() {
        var both = 0
        each { s, w, faces ->
            for (f in faces) for (o in f.openings) {
                val size = s.objectById(o.objectId)!!
                assertTrue("${s.key} ${o.objectId} ${o.width} x ${o.height}", o.width in 0.3..8.0 && o.height in 0.3..6.0)
                assertTrue(size.kind == "window" || size.kind == "door" || size.kind == "opening")
                val middle = f.point(Spot(o.left + o.width / 2, o.bottom + o.height / 2))
                assertTrue("${s.key} ${o.objectId}", (middle - size.bounds.center).let { d -> abs(d dot f.along) < 0.3 && abs(d.y) < 0.3 })
                val other = faces.firstOrNull { it.normal dot f.normal < -0.9 && it.openings.any { b -> b.objectId == o.objectId } } ?: continue
                val b = other.openings.first { it.objectId == o.objectId }
                val there = other.point(Spot(b.left + b.width / 2, b.bottom))
                assertTrue(abs((there - f.point(Spot(o.left + o.width / 2, o.bottom))) dot f.along) < 0.02)
                both++
            }
        }
        assertTrue("$both", both > 40)
    }

    @Test
    fun `under a slope no height is claimed`() {
        var slopes = 0
        each { _, _, faces -> for (f in faces) if (f.height == null) slopes++ }
        assertTrue("$slopes", slopes > 5)
    }

    @Test
    fun `a face is found again by its room, and by its direction once the room is gone`() {
        each { _, _, faces ->
            for (f in faces) {
                assertEquals(f.roomId, WallFace.match(faces, f.side, f.roomId, f.facingDeg)?.roomId)
                assertEquals(f.origin, WallFace.match(faces, f.side, f.roomId, f.facingDeg)?.origin)
            }
            assertNull(WallFace.match(faces, null, null, null))
        }
        val s = houses.first()
        val wall = walls(s).first { w -> WallFace.of(w, s).any { it.side == PhotoSide.OUTSIDE } }
        val out = WallFace.of(wall, s).first { it.side == PhotoSide.OUTSIDE }
        assertNotNull(WallFace.match(WallFace.of(wall, s), PhotoSide.OUTSIDE, null, out.facingDeg + 10))
        assertNull(WallFace.match(listOf(out), PhotoSide.OUTSIDE, null, out.facingDeg + 180))
    }

    @Test
    fun `a roof or a floor has no wall faces`() {
        for (o in houses.first().objects.filter { it.kind == "roof" || it.kind == "slab" || it.kind == "room" }) assertTrue(WallFace.of(o, houses.first()).isEmpty())
    }
}
