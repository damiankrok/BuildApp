package com.buildplan.preview

import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.ui.HouseLook
import com.buildplan.preview.ui.LookPlaces
import com.buildplan.preview.ui.ShelfFootprint
import com.buildplan.preview.ui.ShelfFrame
import com.buildplan.preview.ui.ShelfMotion
import com.buildplan.preview.ui.ShelfPull
import com.buildplan.preview.ui.ShelfSpan
import com.buildplan.preview.ui.ShelfStop
import com.buildplan.preview.ui.ShelfStop.COSTS
import com.buildplan.preview.ui.ShelfStop.HANDLE
import com.buildplan.preview.ui.ShelfStop.LOOK
import com.buildplan.preview.ui.ShelfStop.STAGES
import com.buildplan.preview.ui.StartLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1417: one shelf, its rests, and what a finger, a tap and Back do to it. */
class ShelfMotionTest {
    private val all = ShelfStop.rests(true)
    private fun pulled(from: ShelfStop, to: Float, velocity: Float = 0f) = ShelfPull.of(from.extent, all).run { release(clamp(to), velocity) }

    @Test fun `a pull goes one rest up or down, and a small one goes back`() {
        assertEquals(COSTS, pulled(COSTS, 0.13f, 35f))
        assertEquals(LOOK, pulled(COSTS, 0.3f))
        assertEquals(STAGES, pulled(LOOK, 1.3f))
        assertEquals(LOOK, pulled(STAGES, 1.7f))
        assertEquals(COSTS, pulled(LOOK, 0.7f))
        assertEquals(HANDLE, pulled(COSTS, -0.3f))
        assertEquals(COSTS, pulled(HANDLE, -0.7f))
    }

    @Test fun `a fling moves one rest however strong, never past the looks`() {
        for (velocity in listOf(500f, 3_000f, 60_000f)) {
            assertEquals(LOOK, pulled(COSTS, 0.02f, velocity))
            assertEquals(LOOK, pulled(COSTS, 9f, velocity))
            assertEquals(LOOK, pulled(STAGES, 1.98f, -velocity))
            assertEquals(LOOK, pulled(STAGES, -9f, -velocity))
            assertEquals(COSTS, pulled(HANDLE, 9f, velocity))
        }
        assertEquals("nothing above the stages", STAGES, pulled(STAGES, 2f, 900f))
    }

    @Test fun `a finger that turns round half-way takes the shelf back with it`() {
        assertEquals("thrown back", COSTS, pulled(COSTS, 0.9f, -600f))
        assertEquals("carried back", COSTS, pulled(COSTS, 0.5f, -120f))
        assertEquals("all but there", LOOK, pulled(COSTS, 0.9f, -120f))
        assertEquals("down and thrown up again", LOOK, pulled(LOOK, 0.6f, 600f))
    }

    @Test fun `caught between two rests it ends at one of them`() {
        val pull = ShelfPull.of(0.6f, all)
        assertEquals(COSTS to LOOK, pull.low to pull.high)
        assertEquals(1f, pull.clamp(1.8f))
        assertEquals(LOOK, pull.release(0.6f, 0f))
        assertEquals(COSTS, pull.release(0.4f, 0f))
        assertEquals(COSTS, pull.release(0.6f, -500f))
        assertEquals(LOOK, pull.release(1f, 9_000f))
    }

    @Test fun `without costs the way begins at the bare handle`() {
        val rests = ShelfStop.rests(false)
        assertEquals(listOf(COSTS, LOOK, STAGES), rests)
        assertEquals(COSTS, ShelfPull.of(0f, rests).run { release(clamp(-5f), -900f) })
        assertEquals(LOOK, ShelfPull.of(0f, rests).run { release(clamp(5f), 900f) })
    }

    @Test fun `a tap climbs and comes home from the top, Back retraces each pull`() {
        assertEquals(listOf(COSTS, LOOK, STAGES, COSTS), ShelfStop.entries.map { it.tapped() })
        assertEquals(listOf(HANDLE, COSTS, COSTS, LOOK), ShelfStop.entries.map { it.back() })
        assertEquals(listOf(LOOK, STAGES), ShelfStop.entries.filter { it.open })
    }

    @Test fun `the glass follows the finger to the pixel wherever it grows`() {
        val span = ShelfSpan(amount = 200f, look = 300f, stages = 340f, least = 250f)
        assertEquals(0.5f, span.moved(0f, 150f), 1e-4f)
        assertEquals(-0.5f, span.moved(0f, -100f), 1e-4f)
        assertEquals("there and back is where it was", 0.35f, span.moved(span.moved(0.35f, 170f), -170f), 1e-4f)
        assertEquals("the looks turn into the stages over a given way", 1.5f, span.moved(1f, 125f), 1e-4f)
        assertEquals("over a rest", 1.4f, span.moved(0.5f, 150f + 100f), 1e-4f)
        assertEquals(0.5f, span.moved(1.4f, -250f), 1e-4f)
        assertEquals("a long list is followed too", 1.5f, span.copy(stages = 1_300f).moved(2f, -500f), 1e-4f)
        assertEquals(2f, span.moved(1.9f, 10_000f), 0f)
        assertEquals(-1f, span.moved(0f, -10_000f), 0f)
    }

    @Test fun `the drag drives the shelf and stops at the next rest`() {
        val motion = ShelfMotion(COSTS)
        motion.span = ShelfSpan(200f, 300f, 340f, 250f)
        motion.grab(all)
        assertTrue(motion.held)
        repeat(3) { motion.drag(50f) }
        assertEquals(0.5f, motion.position, 1e-4f)
        motion.drag(-75f)
        assertEquals(0.25f, motion.position, 1e-4f)
        repeat(30) { motion.drag(100f) }
        assertEquals(1f, motion.position, 0f)
        assertEquals(LOOK, motion.release(up = 30_000f, density = 3f))
        assertFalse(motion.held)
    }

    @Test fun `two rows are never read through each other, and the glass never jumps`() {
        for (direct in listOf(false, true)) {
            var last = ShelfFrame.of(-1f, direct).below(300, 340)
            for (i in 0..300) {
                val position = i / 100f - 1f
                val frame = ShelfFrame.of(position, direct)
                val stages = (frame.unfold - ShelfFrame.STAGES_FROM).coerceAtLeast(0f)
                assertTrue("at $position", frame.looks == 0f || stages == 0f)
                val height = frame.below(300, 340)
                assertTrue("at $position: $last -> $height", height - last in 0..5)
                last = height
            }
        }
        assertEquals(300, ShelfFrame.of(1f, false).below(300, 340))
        assertEquals(1f, ShelfFrame.of(1f, false).looks, 0f)
        for (rest in listOf(0f, 2f)) assertEquals("the straight way ends on the same frames",
            ShelfFrame.of(rest, false).copy(gathered = 0f), ShelfFrame.of(rest, true).copy(gathered = 0f))
    }

    @Test fun `the house gives way once for the looks and holds still for the stages`() {
        for (stateLine in listOf(false, true)) for (font in listOf(1f, 1.3f)) {
            fun of(stop: ShelfStop) = ShelfFootprint.of(stop, hasCosts = true, stateLine, font)
            assertTrue(of(HANDLE) < of(COSTS))
            assertEquals(ShelfFootprint.below(font), of(LOOK) - of(COSTS), 1e-3f)
            assertEquals(of(LOOK), of(STAGES), 0f)
        }
    }

    @Test fun `the eight looks the owner kept, in the owner's order`() {
        assertEquals(
            listOf(PresentationMode.MODEL, PresentationMode.REALISTIC, PresentationMode.CINEMATIC, PresentationMode.CLAY,
                PresentationMode.LINE, PresentationMode.TECHNICAL, PresentationMode.XRAY, PresentationMode.BLUEPRINT),
            HouseLook.entries.map { it.mode },
        )
    }

    @Test fun `every look ever saved opens in one that is still offered`() {
        for (mode in PresentationMode.entries) {
            val opened = StartLook.of(mode.name)
            assertTrue("$mode opens in $opened", HouseLook.entries.any { it.mode == opened })
            if (HouseLook.entries.any { it.mode == mode }) assertEquals("a kept look stays", mode, opened)
            assertEquals("and is stable once migrated", opened, StartLook.of(opened.name))
        }
        assertEquals(PresentationMode.REALISTIC, StartLook.of("DETAILED"))
        assertEquals(PresentationMode.LINE, StartLook.of("SUNLIGHT"))
        for (warm in listOf("COZY", "DUSK", "FAIRYTALE", "NO_SUCH_LOOK", "")) assertEquals(PresentationMode.CINEMATIC, StartLook.of(warm))
        assertEquals("a first start", PresentationMode.REALISTIC, StartLook.of(null))
    }

    @Test fun `the chosen look is brought to the middle of the row`() {
        assertEquals(0, LookPlaces.scrollTo(8f, 80f, 388f, 300))
        assertEquals(54, LookPlaces.scrollTo(208f, 80f, 388f, 300))
        assertEquals(300, LookPlaces.scrollTo(600f, 80f, 388f, 300))
        assertEquals("a row that fits does not move", 0, LookPlaces.scrollTo(300f, 80f, 900f, 0))
    }
}
