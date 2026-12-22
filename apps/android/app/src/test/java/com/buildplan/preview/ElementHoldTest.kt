package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.render.PickOutcome
import com.buildplan.preview.ui.ElementOutline
import com.buildplan.preview.ui.ElementSpot
import com.buildplan.preview.ui.HeldGround
import com.buildplan.preview.ui.HoldMeaning
import com.buildplan.preview.ui.HoldTouch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1415: what a hold on the house means, what becomes of its touch, and where the glass stands. */
class ElementHoldTest {
    @Test
    fun `a short touch taps, a held one never does`() {
        val t = HoldTouch()
        t.down()
        assertTrue(t.taps)
        t.up()
        t.down()
        t.held()
        assertFalse("even when the hold found nothing", t.taps)
        t.up()
        t.down()
        assertTrue("the next touch is a new one", t.taps)
    }

    @Test
    fun `the touch that opened the panel is spent until it lifts`() {
        val t = HoldTouch()
        t.down()
        t.take(t.held())
        assertTrue(t.taken)
        t.up()
        assertFalse(t.taken)
    }

    @Test
    fun `an answer that comes after the lift does not take the next touch`() {
        val t = HoldTouch()
        t.down()
        val late = t.held()
        t.up()
        t.take(late)
        assertFalse(t.taken)
        t.down()
        t.take(late)
        assertFalse(t.taken)
        assertTrue(t.taps)
    }

    private val fence = HeldGround.Fence(Vec3.ZERO)
    private val lawn = HeldGround.Lawn(null)
    private fun means(o: PickOutcome, g: HeldGround?, before: Boolean = false, pane: Boolean = false) = HoldMeaning.of(o, g, { _, _ -> before }, { pane })

    @Test
    fun `the nearer thing is held`() {
        val wall = PickOutcome.Hit("wall")
        assertEquals(HoldMeaning.Element("wall"), means(wall, null))
        assertEquals("a wall before the lawn", HoldMeaning.Element("wall"), means(wall, lawn))
        assertEquals("a wall before the far fence", HoldMeaning.Element("wall"), means(wall, fence, before = true))
        assertEquals("the near fence before a wall", HoldMeaning.Fence, means(wall, fence))
        assertEquals(HoldMeaning.Fence, means(PickOutcome.Empty, fence))
        assertEquals("a gate is a piece of the fence", HoldMeaning.Fence, means(PickOutcome.Gate(1), fence))
        assertEquals(HoldMeaning.Lawn(lawn), means(PickOutcome.Empty, lawn))
        assertEquals("glass with the garden behind it is the window", HoldMeaning.Element(null), means(PickOutcome.Empty, lawn, pane = true))
        assertEquals(HoldMeaning.Nothing, means(PickOutcome.Empty, null))
        assertEquals(HoldMeaning.Nothing, means(PickOutcome.Unchanged, lawn))
    }

    private val phone = Rect(30f, 250f, 1050f, 2260f)

    @Test
    fun `the glass grows from the finger to the foot of the screen and hugs its words`() {
        val spot = ElementSpot.of(phone, 900f, Offset(500f, 900f), null, wide = false, gap = 20f)
        val at = spot.panel(1200f)
        assertEquals(Rect(90f, 1060f, 990f, 2260f), at)
        assertEquals("never taller than its room", phone.top, spot.panel(9000f).top)
        assertEquals("a drop under the finger", Rect(486f, 886f, 514f, 914f), spot.glass(Offset(500f, 900f), 14f, 1200f, 0f))
        assertEquals(at, spot.glass(Offset(500f, 900f), 14f, 1200f, 1f))
        assertEquals("the foot stays when the words change", at.bottom, spot.panel(700f).bottom)
        assertEquals(2338 - 1060 + 20, spot.insets(ContentInsets(bottom = 300), 1080f, 2338f, 1200f, 20f).bottom)
    }

    @Test
    fun `in a wide window the glass stands beside the element and never leaves the window`() {
        val area = Rect(30f, 150f, 2300f, 1050f)
        val left = ElementSpot.of(area, 900f, Offset(600f, 500f), Rect(400f, 300f, 800f, 700f), wide = true, gap = 20f)
        assertEquals("right of a thing on the left", 820f, left.panel(700f).left)
        val right = ElementSpot.of(area, 900f, Offset(1800f, 500f), Rect(1500f, 300f, 2200f, 700f), wide = true, gap = 20f)
        assertEquals("left of a thing on the right", 1480f, right.panel(700f).right)
        val whole = ElementSpot.of(area, 900f, Offset(1800f, 1040f), Rect(100f, 200f, 2250f, 1000f), wide = true, gap = 20f)
        assertEquals("away from the finger on a thing that fills the picture", area.left, whole.panel(700f).left)
        for (s in listOf(left, right, whole)) for (h in listOf(200f, 700f, 5000f)) with(s.panel(h)) {
            assertTrue("$this", this.left >= area.left && this.right <= area.right && top >= area.top && bottom <= area.bottom)
        }
    }

    @Test
    fun `an outline is the element's own edges, turned to the eye, and never a texture`() {
        for (key in listOf("marcowki", "marcowki-auto-v3")) {
            val scene = TestScenes.scene(key)
            for (o in scene.objects.filter { it.hasGeometry }) {
                val line = ElementOutline.of(o)
                assertTrue("${o.id} has ${line.count} lines", line.count in 1..ElementOutline.MOST)
                assertTrue(line.lines.all { it.isFinite() })
                val eye = o.bounds.center + Vec3(30.0, 25.0, 40.0)
                val shown = (0 until line.count).count { line.faces(eye, it) }
                assertTrue("${o.id} shows nothing from outside", shown > 0)
            }
        }
        val wall = ElementOutline.of(TestScenes.marcowki.objectById("g-left")!!)
        assertTrue("a wall has a back that is not drawn", (0 until wall.count).any { !wall.faces(TestScenes.marcowki.bounds.center + Vec3(-60.0, 40.0, 60.0), it) })
    }
}
