package com.buildplan.preview

import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.ui.PanelFrame
import com.buildplan.preview.ui.SwitcherLayout
import com.buildplan.preview.ui.growOf
import com.buildplan.preview.ui.morphRect
import com.buildplan.preview.ui.panelAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * H1: the house pill grows into the glass list of houses. The rules that need no screen — where the list hangs open
 * (by arithmetic, from the pill), its hanging morph path, and that adding a house by link inline reuses the analysis
 * task's own link handling instead of a second validation.
 */
class HouseSwitcherTest {

    private val px = 1.75f // 280 dpi, the project's emulator
    private val pill = Rect(12 * px, 36 * px, 180 * px, 84 * px)

    private fun frame(
        spaceRight: Float = 399 * px,
        spaceBottom: Float = 854 * px,
        keyboardTop: Float? = null,
        pillRect: Rect = pill,
    ) = SwitcherLayout.frame(
        pill = pillRect,
        spaceRight = spaceRight,
        spaceBottom = spaceBottom,
        maxWidth = 420 * px,
        maxHeight = 640 * px,
        footClear = 64 * px,
        gap = 8 * px,
        keyboardTop = keyboardTop,
    )

    @Test
    fun `the list hangs from the pill, as wide as the space allows up to 420 dp`() {
        val f = frame()
        assertTrue(f.hangs)
        assertEquals("starts at the pill's edge", pill.left, f.x, 1e-3f)
        assertEquals("hangs from the pill's top", pill.top, f.top, 1e-3f)
        assertEquals("a phone: to the space's end", 399 * px - pill.left, f.width, 1e-3f)
        // A tablet: never wider than 420 dp.
        assertEquals(420 * px, frame(spaceRight = 1200 * px).width, 1e-3f)
        // A space narrower than the pill (split screen): never narrower than the pill it grew from.
        assertEquals(pill.width, frame(spaceRight = pill.left + 100 * px).width, 1e-3f)
    }

    @Test
    fun `the list never covers the whole screen - the dock's row stays free, and it stops above the keyboard`() {
        val f = frame(spaceBottom = 600 * px)
        assertEquals("the dock's row stays in view", 600 * px - 64 * px, f.bottom, 1e-3f)
        // On a tall window (the 914 dp emulator included) it stops at its own cap, well above the dock.
        assertEquals(640 * px, frame().maxHeight, 1e-3f)
        assertEquals(640 * px, frame(spaceBottom = 2000 * px).maxHeight, 1e-3f)
        // With the keyboard up its foot stands a gap above the keyboard.
        val typing = frame(keyboardTop = 500 * px)
        assertEquals(492 * px, typing.bottom, 1e-3f)
        assertEquals(492 * px - pill.top, typing.maxHeight, 1e-3f)
        // A window with no room left still gets the pill's own glass, never a negative one.
        val tiny = frame(spaceBottom = 100 * px, keyboardTop = 40 * px)
        assertEquals(pill.height, tiny.maxHeight, 1e-3f)
    }

    @Test
    fun `the hanging morph is the pill at rest and the list when open`() {
        val f = frame()
        assertEquals(pill, morphRect(pill, f, panelHeight = 420 * px, p = 0f))
        assertEquals(Rect(f.x, pill.top, f.x + f.width, pill.top + 420 * px), morphRect(pill, f, panelHeight = 420 * px, p = 1f))
        // A list taller than its frame is held to it.
        assertEquals(f.maxHeight, morphRect(pill, f, panelHeight = 5000 * px, p = 1f).height, 1e-3f)
    }

    @Test
    fun `the hanging glass only widens and drops - its top never leaves the pill's, no overshoot`() {
        val f = frame()
        var last = morphRect(pill, f, 420 * px, 0f)
        for (i in 1..200) {
            val p = i / 200f
            val now = morphRect(pill, f, 420 * px, p)
            assertEquals("top at $p", pill.top, now.top, 1e-3f)
            assertEquals("left at $p", pill.left, now.left, 1e-3f)
            assertTrue("bottom at $p", now.bottom >= last.bottom - 1e-3f)
            assertTrue("right at $p", now.right >= last.right - 1e-3f)
            assertTrue("never wider than the list", now.width <= f.width + 1e-3f)
            last = now
        }
    }

    @Test
    fun `the hanging glass grows from its first frame, and its words arrive only once it is nearly open`() {
        assertTrue("grows at once", growOf(0.1f, hangs = true) > 0f)
        assertEquals("a dock tile still lifts", 0f, growOf(0.1f, hangs = false), 1e-6f)
        assertEquals(0f, panelAlpha(0.5f, hangs = true), 1e-6f)
        assertEquals(1f, panelAlpha(1f, hangs = true), 1e-6f)
        // The dock's path is unchanged by the new one.
        val dock = PanelFrame(x = 16f, bottom = 1390f, width = 688f, maxHeight = 900f)
        assertFalse(dock.hangs)
        assertEquals(Rect(16f, 850f, 704f, 1390f), morphRect(Rect(16f, 1404f, 286f, 1500f), dock, 540f, 1f))
    }

    @Test
    fun `adding a house inline reuses the analysis task's link handling, with no second validation`() {
        val source = listOf("src/main/java/com/buildplan/preview/ui/HouseSwitcher.kt", "app/src/main/java/com/buildplan/preview/ui/HouseSwitcher.kt")
            .map(::File).first { it.exists() }.readText()
        val entry = source.substringAfter("private fun LinkEntry(")
        assertTrue(entry.contains("analyzer::onLinkChange"))
        assertTrue(entry.contains("analyzer.pasteLink("))
        assertTrue(entry.contains("analyzer.analyze()"))
        assertFalse("no forked link check", entry.contains("ProjectLinks"))
        assertFalse("no forked link check", entry.contains("Regex"))
    }
}
