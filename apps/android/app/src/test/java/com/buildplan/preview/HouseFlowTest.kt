package com.buildplan.preview

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.HouseFlow
import com.buildplan.preview.presentation.LiveHouse
import com.buildplan.preview.presentation.ObjectLift
import com.buildplan.preview.presentation.Stretch
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneBundle
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** OWNER (1437): the edited house goes softly from one shape to the next, and nothing of it ever jumps. */
class HouseFlowTest {
    private fun box(x0: Double, x1: Double, y1: Double = 3.0, y0: Double = 0.0) = Bounds(Vec3(x0, y0, 0.0), Vec3(x1, y1, 0.4))
    private fun thing(id: String, b: Bounds, part: GeometryPart = GeometryPart.WALL) =
        SceneObject(id, "wall", null, FloatArray(9), FloatArray(12), listOf(ScenePart(part, part.name, null, 0, 3)), b, 1, null)
    private val bundle: SceneBundle = com.buildplan.preview.scene.SceneRepository(com.buildplan.preview.scene.BundledScenes(TestScenes::text)).let { r ->
        (r.load(r.entries().first { it.key in TestScenes.houses }) as com.buildplan.preview.scene.SceneLoadResult.Ok).scene.bundle
    }
    private fun house(vararg o: SceneObject) = ModelScene("h", "", "", bundle, o.toList(), emptyList(), o.map { it.bounds }.reduce(Bounds::union), emptyMap())
    private fun HouseFlow.see(h: ModelScene, live: LiveHouse? = null, gone: Vec3 = Vec3.ZERO, parting: Set<String> = emptySet(), flat: Boolean = false) = aim(h, live, gone, parting, flat)
    private fun HouseFlow.at(h: ModelScene, id: String): Bounds = h.objectById(id)!!.bounds.let { b -> stretch(id, b)?.let { Bounds(it.of(b.min), it.of(b.max)) } ?: b }

    private val short = house(thing("a", box(0.0, 4.0)), thing("b", box(4.0, 6.0)))
    private val long = house(thing("a", box(0.0, 5.0)), thing("b", box(5.0, 6.0)))

    @Test fun `a house at rest has nothing on its way`() {
        val flow = HouseFlow()
        flow.see(short); flow.step(16.0, held = false); flow.see(short)
        assertFalse(flow.running)
        assertTrue(flow.astray().isEmpty())
    }

    @Test fun `a new house sets out from the old one, and its walls keep meeting`() {
        val flow = HouseFlow()
        flow.see(short)
        flow.see(long)
        assertEquals("it does not jump in the first frame", 4.0, flow.at(long, "a").max.x, 1e-3)
        var most = 0.0
        var last = 4.0
        var frames = 0
        while (flow.running) {
            flow.step(8.3, held = false); flow.see(long)
            val a = flow.at(long, "a").max.x
            assertEquals("a gap opened between the walls", a, flow.at(long, "b").min.x, 2e-3)
            assertTrue("a jump of ${a - last}", kotlin.math.abs(a - last) < 0.09)
            last = a; most = maxOf(most, a)
            assertTrue("it never comes to rest", ++frames < 180)
        }
        assertTrue("it swings a little past its place: $most", most in 5.01..5.09)
        assertTrue(flow.astray().isEmpty())
    }

    @Test fun `what follows the finger does not swing past it`() {
        val flow = HouseFlow()
        flow.see(short)
        val live = LiveHouse(short, listOf(thing("a", box(0.0, 5.0))), emptyMap(), setOf("a"), null, Vec3.ZERO)
        var most = 0.0
        for (i in 0 until 60) {
            flow.see(short, live); flow.step(8.3, held = true)
            most = maxOf(most, flow.at(short, "a").max.x)
            if (i == 24) assertTrue("it is too slow for a finger: $most", most > 4.95)
        }
        assertTrue("$most", most <= 5.001)
        // Refused: the wall itself goes back from where the finger had it.
        flow.see(short, null)
        assertEquals(5.0, flow.at(short, "a").max.x, 0.01)
        repeat(120) { flow.step(8.3, held = false); flow.see(short) }
        assertEquals(4.0, flow.at(short, "a").max.x, 1e-3)
    }

    @Test fun `the answer to the finger and the house after it are one movement`() {
        val flow = HouseFlow()
        flow.see(short)
        val live = LiveHouse(short, listOf(thing("a", box(0.0, 5.0)), thing("b", box(5.0, 6.0))), emptyMap(), setOf("a", "b"), null, Vec3.ZERO)
        repeat(6) { flow.see(short, live); flow.step(8.3, held = true) }
        val before = flow.at(short, "a").max.x
        flow.see(long)
        assertEquals(before, flow.at(long, "a").max.x, 1e-3)
    }

    @Test fun `a thing carried goes with the finger`() {
        val flow = HouseFlow()
        flow.see(short)
        val live = LiveHouse.begun(short, "b", emptyList())
        repeat(40) { flow.see(short, live, Vec3(0.5, 0.0, 0.0)); flow.step(8.3, held = true) }
        assertEquals(4.5, flow.at(short, "b").min.x, 5e-3)
        assertEquals(6.5, flow.at(short, "b").max.x, 5e-3)
    }

    @Test fun `what is new springs up and what is taken away sinks`() {
        val flow = HouseFlow()
        val more = house(thing("a", box(0.0, 4.0)), thing("b", box(4.0, 6.0)), thing("w", box(1.0, 2.0, 2.0, 1.0), GeometryPart.WINDOW_FRAME), thing("c", box(8.0, 9.0)))
        flow.see(short); flow.see(more)
        assertTrue(flow.at(more, "w").let { it.max.x - it.min.x } < 0.2)
        assertTrue("a wall grows from its foot", flow.at(more, "c").max.y < 0.2)
        assertNull("what stood stands", flow.stretch("a", box(0.0, 4.0)))
        repeat(160) { flow.step(8.3, held = false); flow.see(more) }
        assertTrue(flow.astray().isEmpty())
        val takes = HouseFlow.leavers(more, short)
        assertEquals(setOf("w", "c"), takes)
        assertFalse(flow.gone(takes))
        var ms = 0.0
        while (!flow.gone(takes)) { flow.see(more, parting = takes); flow.step(8.3, held = false); ms += 8.3; assertTrue("slow: $ms", ms < 200) }
        // The engine would not have it so: it comes back.
        repeat(160) { flow.see(more); flow.step(8.3, held = false) }
        flow.see(more)
        assertTrue(flow.astray().isEmpty())
    }

    @Test fun `a wall cut in two or joined again is the same wall`() {
        val cut = house(thing("a", box(0.0, 2.0)), thing("a2", box(2.0, 4.0)), thing("b", box(4.0, 6.0)))
        val flow = HouseFlow()
        flow.see(short); flow.see(cut)
        assertTrue(flow.astray().isEmpty())
        flow.see(short)
        assertTrue(flow.astray().isEmpty())
        assertTrue(HouseFlow.leavers(cut, short).isEmpty())
    }

    @Test fun `seen from above a cut wall does not change its height`() {
        val flow = HouseFlow()
        flow.see(short, flat = true)
        val live = LiveHouse(short, listOf(thing("a", box(0.0, 5.0, y1 = 1.2))), emptyMap(), setOf("a"), null, Vec3.ZERO)
        flow.see(short, live, flat = true); flow.step(8.3, held = true); flow.see(short, live, flat = true)
        assertEquals(1.2, flow.seen("a")!!.max.y, 1e-9)
        flow.see(short, null, flat = true)
        assertEquals(3.0, flow.at(short, "a").max.y, 1e-6)
    }

    @Test fun `a thing set down gives a little and stands`() {
        val flow = HouseFlow()
        flow.see(short); flow.land("a")
        var low = 3.0
        repeat(160) { flow.step(8.3, held = false); flow.see(short); low = minOf(low, flow.at(short, "a").max.y) }
        assertTrue("$low", low in 2.94..2.985)
        assertTrue(flow.astray().isEmpty())
    }

    @Test fun `a stretch comes after the lift it is joined with`() {
        val s = Stretch.between(box(0.0, 4.0), box(1.0, 3.0))!!
        val m = ObjectLift.matrix(com.buildplan.preview.presentation.Lift(dy = 1f, stretch = s), box(0.0, 4.0))
        assertEquals(1f, m[0] * 0f + m[12], 1e-6f)
        assertEquals(3f, m[0] * 4f + m[12], 1e-6f)
        assertEquals(1f, m[13], 1e-6f)
    }
}
