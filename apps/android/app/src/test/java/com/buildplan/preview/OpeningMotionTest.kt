package com.buildplan.preview

import com.buildplan.preview.presentation.OpeningLayout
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
 * Doors and windows that open on a tap: the motion is read from the object's own geometry and facts, the moving
 * triangles are the object's own, and at rest (t = 0) nothing has moved.
 */
class OpeningMotionTest {
    private val scene = TestScenes.scene(SHOWCASE)
    private val inside = scene.bounds.center

    private val motions = OpeningMotion.allOf(scene)

    private fun motion(id: String): OpeningMotion? = motions[id]

    private fun verticesOf(obj: SceneObject, part: GeometryPart): List<DoubleArray> =
        obj.parts.filter { it.part == part }.flatMap { p -> (p.first until p.first + p.count).map { v -> doubleArrayOf(obj.positions[v * 3].toDouble(), obj.positions[v * 3 + 1].toDouble(), obj.positions[v * 3 + 2].toDouble()) } }

    private fun centroid(points: List<DoubleArray>) = DoubleArray(3) { k -> points.sumOf { it[k] } / points.size }

    @Test
    fun `every door with a leaf swings, the garage door rolls up, an undivided window stays`() {
        for (o in scene.objects.filter { it.kind == "door" }) {
            val m = motion(o.id)
            assertNotNull("${o.id} opens", m)
            val expected = if (o.parts.any { it.part == GeometryPart.DOOR_LEAF }) OpeningMotion.Kind.SWING else OpeningMotion.Kind.ROLL_UP
            assertEquals(o.id, expected, m!!.type)
        }
        // Only doors and windows move: read off the parts, nothing else carries a leaf, a panel or a pane.
        assertTrue(motions.keys.all { scene.objectById(it)!!.kind in setOf("door", "window") })
        // A window of one pane, with no operation named, has no sash to move.
        for (o in scene.objects.filter { it.kind == "window" && it.metadata?.facts?.none { f -> f.label == "Operation" } != false }) assertNull(o.id, motion(o.id))
    }

    @Test
    fun `at rest nothing has moved, and the whole leaf with its handle is what moves`() {
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        for (o in scene.objects.filter { it.kind == "door" }) {
            val m = motion(o.id)!!
            assertArrayEquals(o.id, identity, m.transformAt(0f), 1e-5f)
            for ((i, part) in o.parts.withIndex()) {
                if (part.part == GeometryPart.DOOR_LEAF || part.part == GeometryPart.DOOR_HANDLE || part.part == GeometryPart.DOOR_PANEL && m.type == OpeningMotion.Kind.ROLL_UP) {
                    assertEquals("${o.id} ${part.part} moves whole", part.count / 3, m.movingTriangles[i].size)
                }
                if (part.part == GeometryPart.DOOR_FRAME) assertEquals("${o.id}: the frame stays", 0, m.movingTriangles[i].size)
            }
        }
    }

    @Test
    fun `a leaf turns about the edge away from its handle, its free end to the inside`() {
        for (o in scene.objects.filter { it.kind == "door" && it.parts.any { p -> p.part == GeometryPart.DOOR_LEAF } }) {
            val m = motion(o.id)!!
            val leaf = verticesOf(o, GeometryPart.DOOR_LEAF)
            val handle = centroid(verticesOf(o, GeometryPart.DOOR_HANDLE))
            val open = m.transformAt(1f)
            // The leaf vertex nearest the handle travels far; the one farthest from it (on the hinge) barely moves.
            val near = leaf.minByOrNull { hypot(it[0] - handle[0], it[2] - handle[2]) }!!
            val far = leaf.maxByOrNull { hypot(it[0] - handle[0], it[2] - handle[2]) }!!
            val moved = { p: DoubleArray -> OpeningMotion.apply(open, p[0], p[1], p[2]).let { q -> hypot(q[0] - p[0], q[2] - p[2]) } }
            assertTrue("${o.id}: the latch side swings (${moved(near)})", moved(near) > 0.5)
            assertTrue("${o.id}: the hinge side stays (${moved(far)})", moved(far) < 0.12)
            // Heights never change in a swing.
            assertEquals(near[1], OpeningMotion.apply(open, near[0], near[1], near[2])[1], 1e-6)
            // Opened, the latch end stands off the wall on the side facing the building's centre (it swung in).
            val q = OpeningMotion.apply(open, near[0], near[1], near[2])
            val c = centroid(leaf)
            val ux = near[0] - far[0]
            val uz = near[2] - far[2]
            val len = hypot(ux, uz)
            var nx = -uz / len
            var nz = ux / len
            // Inside is the side with a room's floor (an exterior door); between two rooms, any side will do.
            val indoors = com.buildplan.preview.presentation.Indoors.of(scene)!!
            val plus = indoors.contains(c[0] + nx * 0.45, c[2] + nz * 0.45)
            val minus = indoors.contains(c[0] - nx * 0.45, c[2] - nz * 0.45)
            if (plus != minus) {
                if (minus) { nx = -nx; nz = -nz }
                assertTrue("${o.id}: swings inward", (q[0] - c[0]) * nx + (q[2] - c[2]) * nz > 0.3)
            }
        }
    }

    @Test
    fun `the entrance's sidelight stays while its leaf swings`() {
        val o = scene.objectById("opening-0-front-0-1-leaf")!!
        val m = motion(o.id)!!
        val glass = o.parts.withIndex().first { it.value.part == GeometryPart.DOOR_GLASS }
        assertEquals("a solid leaf: its sidelight's pane does not move", 0, m.movingTriangles[glass.index].size)
        val garden = scene.objectById("opening-0-rear-10-0-leaf")!!
        val gm = motion(garden.id)!!
        val pane = garden.parts.withIndex().first { it.value.part == GeometryPart.DOOR_GLASS }
        assertEquals("a glazed leaf carries its pane", pane.value.count / 3, gm.movingTriangles[pane.index].size)
    }

    @Test
    fun `a lift-and-slide door moves its sliding pane alone, along the wall, over the fixed one`() {
        for (id in listOf("opening-0-rear-2-0-unit", "opening-0-east-1-0-unit")) {
            val o = scene.objectById(id)!!
            val m = motion(id)!!
            assertEquals(OpeningMotion.Kind.SLIDE, m.type)
            val glassIndex = o.parts.indexOfFirst { it.part == GeometryPart.WINDOW_GLASS }
            val glass = o.parts[glassIndex]
            val moving = m.movingTriangles[glassIndex].size
            // one of the two panes: about half the glazing's triangles, never all of them
            assertTrue("$id: one pane of two ($moving of ${glass.count / 3})", moving in 1 until glass.count / 3)
            for ((i, part) in o.parts.withIndex()) if (part.part == GeometryPart.WINDOW_FRAME) assertEquals("$id: the frame stays", 0, m.movingTriangles[i].size)
            val open = m.transformAt(1f)
            val glassPoints = verticesOf(o, GeometryPart.WINDOW_GLASS)
            val width = glassPoints.maxOf { it[0] } - glassPoints.minOf { it[0] } + glassPoints.maxOf { it[2] } - glassPoints.minOf { it[2] }
            val shift = OpeningMotion.apply(open, 0.0, 0.0, 0.0)
            val travel = hypot(shift[0], shift[2])
            assertTrue("$id: slides most of a pane's width ($travel of $width)", travel > width * 0.4 && travel < width * 0.55)
            assertEquals("$id: no rise", 0.0, shift[1], 1e-9)
        }
        // every single-pane window keeps still
        for (o in scene.objects.filter { it.kind == "window" && it.id !in setOf("opening-0-rear-2-0-unit", "opening-0-east-1-0-unit") }) assertNull(o.id, motion(o.id))
    }

    @Test
    fun `the garage door folds up into its head and never rises through the wall`() {
        val o = scene.objectById("opening-0-front-8-0-leaf")!!
        val m = motion(o.id)!!
        val panel = verticesOf(o, GeometryPart.DOOR_PANEL)
        val top = panel.maxOf { it[1] }
        val open = m.transformAt(1f)
        for (p in panel) {
            val q = OpeningMotion.apply(open, p[0], p[1], p[2])
            assertTrue(q[1] <= top + 1e-6)
            assertTrue("rolled into the head", q[1] >= top - (top - panel.minOf { it[1] }) * OpeningMotion.ROLLED_SHARE - 1e-6)
        }
    }

    @Test
    fun `the upload order keeps each part's range and moves only the triangles that open`() {
        for (o in scene.objects.filter { it.kind == "door" }) {
            val m = motion(o.id)!!
            val layout = OpeningLayout.of(o, m)
            for ((i, part) in o.parts.withIndex()) {
                assertEquals(part.count - m.movingTriangles[i].size * 3, layout.stillCount[i])
                // the same triangles, in another order: the multiset of vertices of the part is unchanged
                val before = (part.first until part.first + part.count).map { v -> (0 until 3).map { o.positions[v * 3 + it] } }.sortedBy { it.toString() }
                val after = (part.first until part.first + part.count).map { v -> (0 until 3).map { layout.positions[v * 3 + it] } }.sortedBy { it.toString() }
                assertEquals(before, after)
            }
        }
    }

    private companion object {
        const val SHOWCASE = "marcowki-c-v35423"
    }
}
