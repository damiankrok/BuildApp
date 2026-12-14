package com.buildplan.preview

import com.buildplan.preview.camera.FrameClock
import org.junit.Assert.assertEquals
import org.junit.Test

class FrameClockTest {
    @Test
    fun `a second of vsync advances the glide and scenery by a second at each refresh rate`() {
        for (hz in listOf(30, 60, 90, 120, 144)) {
            val frames = FrameClock()
            val elapsed = (0..hz).sumOf { i -> frames.step(333_333L + i * 1_000_000_000L / hz) }
            assertEquals(1000L, elapsed)
        }
    }

    @Test
    fun `stale samples and the time spent in the background are excluded`() {
        val frames = FrameClock()
        assertEquals(0L, frames.step(2_000_000))
        assertEquals(0L, frames.step(1_000_000))
        assertEquals(7L, frames.step(9_000_000))
        frames.reset()
        assertEquals(0L, frames.step(99_000_000_000))
        assertEquals(16L, frames.step(99_016_666_666))
    }
}
