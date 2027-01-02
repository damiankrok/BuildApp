package com.buildplan.preview

import com.buildplan.preview.presentation.GardenClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** OWNER (1443): the rain hung on the glass and the dog stood still: what only saves power slows the garden, it never stops it. */
class GardenClockTest {
    private fun GardenClock.run(frames: Int, frameMs: Long, calm: Boolean): Int {
        var pictures = 0
        repeat(frames) { val before = shownMs; step(frameMs, true, calm); assertTrue(shownMs >= before); if (shownMs != before) pictures++ }
        return pictures
    }

    @Test
    fun `calm, the garden keeps its speed and asks for half the pictures`() {
        val usual = GardenClock(); val calm = GardenClock()
        val many = usual.run(1_250, 8L, calm = false); val few = calm.run(1_250, 8L, calm = true)
        assertTrue("as far as ever: ${calm.shownMs}", usual.shownMs in 9_950..10_000 && calm.shownMs in 9_900..10_000)
        assertTrue("$many", many in 280..313)
        assertTrue("$few", few in 140..167)
    }

    @Test
    fun `it goes on from where it was and never back when it is calmed or stopped`() {
        val c = GardenClock()
        c.run(10, 16L, calm = false); val at = c.shownMs
        c.step(16L, lives = false, calm = false); assertEquals(at, c.shownMs)
        c.run(40, 16L, calm = true); assertTrue(c.shownMs > at)
        c.step(5_000L, lives = true, calm = false); assertTrue("a late frame is a pause", c.shownMs <= 50 * 16L + GardenClock.LONGEST_MS)
    }

    @Test
    fun `only the owner, the system and a hot phone stop it`() {
        assertTrue(GardenClock.lives(on = true, reducedMotion = false, overheated = false))
        assertFalse(GardenClock.lives(on = false, reducedMotion = false, overheated = false))
        assertFalse(GardenClock.lives(on = true, reducedMotion = true, overheated = false))
        assertFalse(GardenClock.lives(on = true, reducedMotion = false, overheated = true))
    }

    /** Wiring: a hold that saves power is not in the way of the clock again. */
    @Test
    fun `the view model gives the garden its own clock`() {
        val model = java.io.File("src/main/java/com/buildplan/preview/ui/PreviewViewModel.kt").readText()
        val step = model.substringAfter("fun gardenStep(").substringBefore("\n")
        for (hold in listOf("aliveHeld", "powerSave", "thermalHold", "turntablePaused", "menuOpen")) assertFalse(hold, hold in step)
        assertTrue("gardenClock.shownMs" in model.substringAfter("fun sceneryClockMs()").substringBefore("\n"))
    }
}
