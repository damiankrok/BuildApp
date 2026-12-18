package com.buildplan.preview

import com.buildplan.preview.render.SmokePlan
import org.junit.Assert.assertEquals
import org.junit.Test

/** v3.55.3: the chimney smoke's schedule — faint at the flue, rising, growing, gone at the top of its cycle. */
class SmokePlanTest {
    @Test
    fun `one continuous shader clock runs at up to 60 Hz with power saving at 20 Hz`() {
        assertEquals(0f, SmokePlan.phase(0),0f)
        assertEquals(0.9f,SmokePlan.phase((SmokePlan.CYCLE_MS * 0.9).toLong()),1e-5f)
        assertEquals(0f,SmokePlan.phase(SmokePlan.CYCLE_MS.toLong()),0f)
        for (rate in listOf(60,90,120,144)) {
            val times = (0 until rate).map { (it * 1000.0 / rate).toLong() }
            assertEquals(60,times.map { SmokePlan.tick(it,false) }.distinct().size)
            assertEquals(20,times.map { SmokePlan.tick(it,true) }.distinct().size)
        }
    }

    @Test
    fun `the showcase has a flue over each chimney`() {
        val flues = SmokePlan.fluesOf(TestScenes.scene(OpeningMotionTest.SHOWCASE))
        assertEquals(2, flues.size)
    }
}
