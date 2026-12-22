package com.buildplan.preview

import com.buildplan.preview.scene.BundleFact
import com.buildplan.preview.scene.BundleMesh
import com.buildplan.preview.scene.BundleObject
import com.buildplan.preview.scene.BundleRelation
import com.buildplan.preview.scene.BundleScene
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneBundle
import com.buildplan.preview.ui.ElementMeasures
import com.buildplan.preview.ui.ElementSize
import com.buildplan.preview.ui.MeasureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 1415: the numbers in the element panel — each along the element's own axis, each said once. */
class ElementMeasuresTest {
    private fun measures(scene: ModelScene, id: String) = ElementMeasures.of(checkNotNull(scene.objectById(id)) { id }, scene)
    private fun ElementMeasures.beside(kind: MeasureKind) = beside.firstOrNull { it.kind == kind }

    @Test
    fun `a wall of the known house has its length, height, thickness and its area with and without openings`() {
        val m = measures(TestScenes.marcowki, "g-left")
        assertEquals("12,6 m", m.across?.text)
        assertEquals(MeasureKind.LENGTH, m.across?.kind)
        assertEquals("3,06 m", m.up?.text)
        assertEquals("0,45 m", m.beside(MeasureKind.THICKNESS)?.text)
        assertEquals("the area is the product of the two numbers beside it", 12.6 * 3.06, m.beside(MeasureKind.AREA)!!.value, 1e-9)
        // 1,4 × 1,4 and 0,9 × 2,3
        assertEquals(12.6 * 3.06 - 1.4 * 1.4 - 0.9 * 2.3, m.beside(MeasureKind.NET_AREA)!!.value, 1e-9)
        val figure = checkNotNull(m.figure)
        assertFalse(figure.plan)
        assertEquals("both windows show as glass", 4, figure.glass.size / 6)
    }

    @Test
    fun `a window, a door, a room, a slab and the roof of the known house`() {
        val s = TestScenes.marcowki
        val window = measures(s, "og-west-kitchen-window-glazing")
        assertEquals("1,4 m" to "1,4 m", window.across?.text to window.up?.text)
        assertEquals("0,9 m", window.beside(MeasureKind.SILL)?.text)
        val door = measures(s, "og-east-garage-door-leaf")
        assertEquals("0,93 m" to "2,1 m", door.across?.text to door.up?.text)
        val room = measures(s, "g-garage")
        assertEquals("3,7 m" to "6,6 m", room.across?.text to room.up?.text)
        assertEquals("the source's own area keeps its hundredths", "24,42 m²", room.beside(MeasureKind.AREA)?.text)
        assertTrue(room.figure!!.plan)
        assertEquals("130,67 m²", measures(s, "slab-ground").beside(MeasureKind.AREA)?.text)
        val roof = measures(s, "roof-main")
        assertEquals("7,9 m" to "14,6 m", roof.across?.text to roof.up?.text)
        assertEquals("40°", roof.beside(MeasureKind.PITCH)?.text)
        // both planes, up the slope, less five openings
        val whole = 7.9 * 14.6 / cos(Math.toRadians(40.0))
        assertTrue("${roof.beside(MeasureKind.ROOF_AREA)}", roof.beside(MeasureKind.ROOF_AREA)!!.value in whole * 0.95..whole)
        assertTrue("the ridge is drawn", roof.figure!!.detail.isNotEmpty())
    }

    @Test
    fun `a rooflight is measured up its slope, not by its shadow on the ground`() {
        val m = measures(TestScenes.marcowki, "rl-lazienka-w-unit")
        assertEquals("0,78 m", m.across?.text)
        assertEquals(0.904 / cos(Math.toRadians(40.0)), m.up!!.value, 0.01)
    }

    @Test
    fun `a touch on the reveal of an opening means the window in it`() {
        val s = TestScenes.marcowki
        assertEquals("og-west-kitchen-window-glazing", ElementMeasures.subject(s.objectById("og-west-kitchen-window")!!, s).id)
        assertEquals("chimney-salon", ElementMeasures.subject(s.objectById("pen-salon")!!, s).id)
        assertEquals("g-left", ElementMeasures.subject(s.objectById("g-left")!!, s).id)
    }

    /** A box [l] long, [h] high and [t] thick, turned by [deg] in the plan, as the exporter writes meshes. */
    private fun turned(deg: Double, l: Double, h: Double, t: Double, facts: List<BundleFact>, kind: String = "wall", part: String = "WALL", lift: (Double) -> Double = { h }): ModelScene {
        val a = Math.toRadians(deg)
        fun at(u: Double, y: Double, v: Double) = doubleArrayOf(3 + u * cos(a) - v * sin(a), y, 5 + u * sin(a) + v * cos(a))
        val c = { i: Int -> val u = if (i and 1 == 0) 0.0 else l; at(u, if (i and 2 == 0) 0.0 else lift(u), if (i and 4 == 0) 0.0 else t) }
        val faces = listOf(intArrayOf(0, 2, 3, 1), intArrayOf(4, 5, 7, 6), intArrayOf(0, 4, 6, 2), intArrayOf(1, 3, 7, 5), intArrayOf(2, 6, 7, 3), intArrayOf(0, 1, 5, 4))
        // both windings, so the test does not depend on which one the exporter calls outside
        val tris = faces.flatMap { (p, q, r, s) -> listOf(intArrayOf(p, q, r), intArrayOf(p, r, s), intArrayOf(p, r, q), intArrayOf(p, s, r)) }
        val positions = tris.flatMap { f -> f.flatMap { c(it).toList() } }.toDoubleArray()
        return ModelScene.from(SceneBundle(
            scene = BundleScene(meshes = listOf(BundleMesh(objectId = "e", objectKind = kind, part = part, triangleCount = tris.size, positions = positions))),
            objects = listOf(BundleObject(id = "e", kind = kind, facts = facts)),
        ), "t", "t", "")
    }

    @Test
    fun `a wall at any angle has its own length, not that of the world's box`() {
        for (deg in listOf(0.0, 17.0, 30.0, 45.0, 90.0, 133.0, 271.5)) {
            val m = measures(turned(deg, 6.0, 2.7, 0.3, emptyList()), "e")
            assertEquals("$deg", 6.0, m.across!!.value, 0.005)
            assertEquals("$deg", 2.7, m.up!!.value, 0.005)
            assertEquals("$deg", 0.3, m.beside(MeasureKind.THICKNESS)!!.value, 0.005)
            assertFalse(m.across!!.source)
        }
    }

    @Test
    fun `a room at an angle is measured along its own sides`() {
        for (deg in listOf(0.0, 20.0, 44.0, 45.0, 60.0, 89.8)) {
            val m = measures(turned(deg, 5.0, 0.02, 3.0, emptyList(), "room", "ROOM_FLOOR"), "e")
            assertEquals("$deg", setOf(5.0, 3.0), setOf(m.across!!.value, m.up!!.value).map { Math.round(it * 100) / 100.0 }.toSet())
            assertEquals(MeasureKind.LENGTH, listOf(m.across!!, m.up!!).maxBy { it.value }.kind)
        }
    }

    @Test
    fun `a wall cut by the roof says the height it has, not its storey's`() {
        val facts = listOf(BundleFact("Length", "6 m"), BundleFact("Height", "5 m"), BundleFact("Thickness", "0.3 m"))
        val m = measures(turned(30.0, 6.0, 3.0, 0.3, facts) { u -> 1.0 + u / 3 }, "e")
        assertEquals("6 m", m.across?.text)
        assertTrue(m.across!!.source)
        assertEquals("the storey's five metres are nowhere", "3 m", m.up?.text)
        assertFalse(m.up!!.source)
        assertEquals("a slanting wall is no rectangle", 12.0, m.beside(MeasureKind.AREA)!!.value, 0.05)
    }

    @Test
    fun `an area is left out when the wall and its openings do not add up`() {
        val s = turned(0.0, 6.0, 3.0, 0.3, emptyList())
        val hole = BundleObject(id = "h", kind = "opening", facts = listOf(BundleFact("Width", "2 m"), BundleFact("Height", "2 m")), relations = listOf(BundleRelation("hosting wall", "e")))
        val withHole = ModelScene.from(SceneBundle(scene = BundleScene(meshes = s.bundle.scene.meshes + BundleMesh(objectId = "h", objectKind = "opening", triangleCount = 0)),
            objects = s.bundle.objects + hole), "t", "t", "")
        val m = measures(withHole, "e")
        // the wall's face is whole: that opening is not cut in it
        assertNull(m.beside(MeasureKind.NET_AREA))
        assertNull(m.beside(MeasureKind.AREA))
        assertNotNull(m.beside(MeasureKind.THICKNESS))
    }

    @Test
    fun `every element of every shipped house has finite sizes that agree with its drawing`() {
        var figures = 0
        var all = 0
        for (entry in TestScenes.index) {
            val scene = TestScenes.scene(entry.key)
            for (o in scene.objects.filter { it.hasGeometry }) {
                val m = ElementMeasures.of(o, scene)
                val name = "${entry.key}/${o.id} (${o.kind})"
                all++
                for (size in listOfNotNull(m.across, m.up) + m.beside) {
                    assertTrue("$name $size", size.value.isFinite() && size.value > 0)
                    assertFalse("$name ${size.text}", size.text.contains('.') || size.text.contains("NaN"))
                }
                assertEquals("$name says a quantity twice", m.beside.size, m.beside.map { it.kind }.distinct().size)
                val gross = m.beside(MeasureKind.AREA)
                m.beside(MeasureKind.NET_AREA)?.let { assertTrue(name, gross != null && it.value < gross.value) }
                val f = m.figure ?: continue
                if (o.kind != "opening") figures++
                for (list in listOf(f.solid, f.glass, f.outline, f.detail)) for (i in list.indices) {
                    assertTrue("$name leaves its paper", list[i].isFinite() && list[i] > -0.01 && list[i] < (if (i % 2 == 0) f.width else f.height) + 0.01)
                }
                assertTrue("$name has no edge", f.outline.isNotEmpty())
                val slack = if (o.kind == "wall" || o.kind == "wallPanel") 2 * (m.beside(MeasureKind.THICKNESS)?.value ?: 0.6) + 0.08 else maxOf(0.07, f.width * 0.021, f.height * 0.021)
                m.across?.let { assertEquals("$name across", f.width, it.value, slack) }
                m.up?.let { assertEquals("$name up", f.height, it.value, maxOf(0.07, f.height * 0.021)) }
                if (o.kind == "roof" || o.kind == "roofPlane") m.beside(MeasureKind.ROOF_AREA)?.let {
                    assertTrue("$name $it is less than its own shadow", it.value > 0.5 * abs(m.across!!.value * m.up!!.value) / 2)
                }
            }
        }
        assertTrue("$figures of $all drawn", figures > all * 0.7)
        println("ELEMENTS drawn $figures of $all")
    }

    @Test
    fun `numbers are Polish and no more exact than they are known`() {
        assertEquals("7,9 m", ElementSize(MeasureKind.LENGTH, 7.9, true).text)
        assertEquals("0,47 m", ElementSize(MeasureKind.THICKNESS, 0.468, true).text)
        assertEquals("24,2 m²", ElementSize(MeasureKind.AREA, 24.174, false).text)
        assertEquals("25,2°", ElementSize(MeasureKind.PITCH, 25.2, true).text)
        assertEquals("17", ElementSize(MeasureKind.RISERS, 17.0, true).text)
    }

    @Test
    fun `the largest element of the shipped houses is read in a blink`() {
        val scene = TestScenes.marcowki
        val big = scene.objects.maxBy { it.triangleCount }
        repeat(20) { ElementMeasures.of(big, scene) }
        val from = System.nanoTime()
        repeat(10) { ElementMeasures.of(big, scene) }
        val ms = (System.nanoTime() - from) / 1e7
        println("ELEMENT ${big.id} ${big.triangleCount} triangles $ms ms")
        assertTrue("$ms ms", ms < 60)
    }
}
