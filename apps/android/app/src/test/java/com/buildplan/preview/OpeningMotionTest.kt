package com.buildplan.preview

import com.buildplan.preview.presentation.OpeningMotion
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.SceneObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * v3.55: doors, windows and rooflights open on a tap with the motion their bundle states (joinery modules); the app
 * infers nothing. The moving parts are the object's own, a frame never moves, and at rest (t = 0) nothing has moved.
 */
class OpeningMotionTest {
    private val scene = TestScenes.scene(SHOWCASE)
    private val motions = OpeningMotion.allOf(scene)

    private fun obj(id: String): SceneObject = scene.objects.first { it.id == id }

    private fun points(o: SceneObject, parts: IntArray): List<DoubleArray> = parts.flatMap { i ->
        val p = o.parts[i]
        (p.first until p.first + p.count).map { v -> doubleArrayOf(o.positions[v * 3].toDouble(), o.positions[v * 3 + 1].toDouble(), o.positions[v * 3 + 2].toDouble()) }
    }

    private fun centroid(points: List<DoubleArray>) = DoubleArray(3) { k -> points.sumOf { it[k] } / points.size }

    @Test
    fun `what moves is exactly what the bundle says moves`() {
        assertTrue("the showcase states motion", motions.isNotEmpty())
        for (o in scene.objects) {
            val stated = o.parts.withIndex().filter { it.value.motion != null }.map { it.index }.toSet()
            val m = motions[o.id]
            if (stated.isEmpty()) assertNull("${o.id}: no motion stated, none played", m) else assertEquals(o.id, stated, m?.movingParts)
        }
    }

    @Test
    fun `frames never move, leaves carry their handle and pane`() {
        for ((id, m) in motions) {
            val o = obj(id)
            for (i in m.movingParts) {
                val part = o.parts[i].part
                assertTrue("$id: a ${part} does not move", part != GeometryPart.DOOR_FRAME && part != GeometryPart.WINDOW_MULLION)
            }
            // a rooflight's frame in the roof stays; only its sash's ring moves
            if (o.parts.any { it.part == GeometryPart.ROOFLIGHT_FRAME }) {
                assertTrue("$id: the frame in the roof stays", o.parts.indices.any { it !in m.movingParts && o.parts[it].part == GeometryPart.ROOFLIGHT_FRAME })
            }
            if (o.parts.any { it.part == GeometryPart.DOOR_LEAF }) {
                val swing = m.groups.first { it.operation == "SWING" }
                val moved = swing.parts.map { o.parts[it].part }.toSet()
                assertTrue("$id: the leaf moves", GeometryPart.DOOR_LEAF in moved)
                if (o.parts.any { it.part == GeometryPart.DOOR_HANDLE }) assertTrue("$id: its handle goes with it", GeometryPart.DOOR_HANDLE in moved)
            }
        }
    }

    @Test
    fun `at rest nothing has moved`() {
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        for ((id, m) in motions) for (g in m.groups) assertArrayEquals(id, identity, g.transformAt(0f), 1e-5f)
    }

    @Test
    fun `a swinging leaf turns about a vertical hinge, its far edge travelling`() {
        val doors = motions.filter { (_, m) -> m.groups.any { it.operation == "SWING" } }
        assertTrue("doors swing", doors.size >= 10)
        for ((id, m) in doors) {
            val o = obj(id)
            val g = m.groups.first { it.operation == "SWING" }
            val pts = points(o, g.parts)
            val open = g.transformAt(1f)
            val travel = pts.maxOf { p -> OpeningMotion.apply(open, p[0], p[1], p[2]).let { q -> hypot(q[0] - p[0], q[2] - p[2]) } }
            assertTrue("$id: the free edge travels at least half a metre ($travel)", travel > 0.5)
            for (p in pts) assertEquals("$id: a swing keeps heights", p[1], OpeningMotion.apply(open, p[0], p[1], p[2])[1], 1e-4)
        }
    }

    @Test
    fun `the garage door sections run up their track and lie under the ceiling`() {
        val rolls = motions.filter { (_, m) -> m.groups.any { it.operation == "ROLL_UP" } }
        assertEquals(1, rolls.size)
        val (id, m) = rolls.entries.first()
        val o = obj(id)
        assertTrue("one group per section", m.groups.size >= 3)
        val all = m.groups.flatMap { g -> points(o, g.parts) }
        val top = all.maxOf { it[1] }
        for (g in m.groups) {
            val pts = points(o, g.parts)
            val open = g.transformAt(1f)
            val moved = pts.map { OpeningMotion.apply(open, it[0], it[1], it[2]) }
            // fully open, every section lies level (its height span collapses to its thickness) at the head
            assertTrue("$id: a section lies level", moved.maxOf { it[1] } - moved.minOf { it[1] } < 0.12)
            assertTrue("$id: under the head", moved.all { it[1] <= top + 0.1 && it[1] >= top - 0.3 })
        }
    }

    @Test
    fun `a lift-and-slide pane slides along its wall over its fixed neighbour`() {
        val slides = motions.filter { (_, m) -> m.groups.any { it.operation == "SLIDING" } }
        assertEquals("two lift-and-slide doors", 2, slides.size)
        for ((id, m) in slides) {
            val o = obj(id)
            val g = m.groups.first { it.operation == "SLIDING" }
            val moved = g.parts.map { o.parts[it].part }.toSet()
            assertEquals("$id: the sash, its pane and its handle", setOf(GeometryPart.WINDOW_FRAME, GeometryPart.WINDOW_GLASS, GeometryPart.WINDOW_HANDLE), moved)
            val shift = OpeningMotion.apply(g.transformAt(1f), 0.0, 0.0, 0.0)
            assertTrue("$id slides more than a metre", hypot(shift[0], shift[2]) > 1.0)
            assertEquals("$id stays level", 0.0, shift[1], 1e-6)
            // the fixed pane and the outer frame stay
            val still = o.parts.indices.filter { it !in m.movingParts }.map { o.parts[it].part }.toSet()
            assertTrue("$id: a fixed pane stays", GeometryPart.WINDOW_GLASS in still && GeometryPart.WINDOW_FRAME in still)
        }
    }

    @Test
    fun `a rooflight pivots its sash — ring, pane and handle — out of the slope`() {
        val pivots = motions.filter { (_, m) -> m.groups.any { it.operation == "CENTRE_PIVOT" } }
        assertEquals("three rooflights", 3, pivots.size)
        for ((id, m) in pivots) {
            val o = obj(id)
            val g = m.groups.first()
            assertEquals("$id: the sash moves whole", setOf(GeometryPart.ROOFLIGHT_FRAME, GeometryPart.ROOFLIGHT_GLASS, GeometryPart.WINDOW_HANDLE), g.parts.map { o.parts[it].part }.toSet())
            val pts = points(o, g.parts.filter { o.parts[it].part == GeometryPart.ROOFLIGHT_GLASS }.toIntArray())
            val c = centroid(pts)
            val open = g.transformAt(1f)
            val lowest = pts.minBy { it[1] }
            val q = OpeningMotion.apply(open, lowest[0], lowest[1], lowest[2])
            assertTrue("$id: the low edge lifts out of the roof", q[1] > lowest[1] + 0.05)
            val cq = OpeningMotion.apply(open, c[0], c[1], c[2])
            assertEquals("$id: about its middle", 0.0, hypot(hypot(cq[0] - c[0], cq[1] - c[1]), cq[2] - c[2]), 0.05)
        }
    }

    @Test
    fun `a turn-tilt sash opens both ways, a balcony door to walk through first and its tilt second`() {
        val twoWay = motions.filter { (_, m) -> m.hasAlternate }
        assertTrue("turn-tilt sashes state both ways", twoWay.isNotEmpty())
        val firsts = twoWay.values.flatMap { m -> m.groups.filter { it.alternateOperation != null }.map { it.operation to it.alternateOperation } }.toSet()
        // the showcase's turn-tilt sashes are the gables' balcony doors: they open first (a window would tilt first)
        assertTrue(firsts.toString(), ("TURN" to "TILT") in firsts && firsts.all { it == ("TURN" to "TILT") || it == ("TILT" to "TURN") })
        for ((id, m) in twoWay) for (g in m.groups.filter { it.alternateOperation != null }) {
            val o = obj(id)
            val pts = points(o, g.parts)
            fun travel(t: Float) = pts.maxOf { p -> OpeningMotion.apply(g.transformAt(t), p[0], p[1], p[2]).let { q -> hypot(hypot(q[0] - p[0], q[1] - p[1]), q[2] - p[2]) } }
            // the two ways are different motions, and a turn swings the sash further than a tilt tips it
            val first = travel(1f)
            val second = travel(-1f)
            assertTrue("$id: two different ways ($first, $second)", kotlin.math.abs(first - second) > 0.05)
            if (g.operation == "TURN") assertTrue("$id: the turn is the wide one", first > second) else assertTrue("$id: the turn is the wide one", second > first)
            assertArrayEquals(floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f), g.transformAt(-0f), 1e-5f)
        }
    }

    @Test
    fun `a window that is fixed glazing states no sash and stays`() {
        // v3.64.2: the showcase's ordinary windows now carry an assumed sash; any window still fixed must not move
        val fixed = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.WINDOW_GLASS } && o.metadata?.facts?.any { it.label == "Module" && it.value == "Window fixed" } == true }
        for (o in fixed) assertNull(o.id, motions[o.id])
        assertNotNull(motions.keys.firstOrNull())
    }

    companion object {
        const val SHOWCASE = "marcowki-c-v35501"
    }
}
