package com.buildplan.preview

import com.buildplan.preview.render.SmokePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.55.3: the chimney smoke's schedule — faint at the flue, rising, growing, gone at the top of its cycle. */
class SmokePlanTest {
    @Test
    fun `puffs rise, grow and fade, and the cycle repeats`() {
        val early = SmokePlan.puffAt(0L, 0)
        val late = SmokePlan.puffAt((SmokePlan.CYCLE_MS * 0.9).toLong(), 0)
        assertTrue(late[0] > early[0])
        assertTrue(late[2] > early[2])
        assertTrue(late[3] < SmokePlan.MAX_ALPHA)
        assertEquals(early[0], SmokePlan.puffAt(SmokePlan.CYCLE_MS.toLong(), 0)[0], 1e-4f)
        for (i in 0 until SmokePlan.PUFFS) assertTrue(SmokePlan.puffAt(1234L, i)[3] <= SmokePlan.MAX_ALPHA)
    }

    @Test
    fun `the showcase has a flue over each chimney`() {
        val flues = SmokePlan.fluesOf(TestScenes.scene(OpeningMotionTest.SHOWCASE))
        assertEquals(2, flues.size)
    }
}
