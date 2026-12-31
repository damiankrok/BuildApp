package com.buildplan.preview

import com.buildplan.preview.render.FramePace
import org.junit.Assert.assertEquals
import org.junit.Test

/** 1439: an edited house is drawn evenly and no oftener than about sixty times a second, whatever the panel's rate. */
class FramePaceTest {
    private fun drawnInASecond(hertz: Int): Int {
        var last = 0L
        var drawn = 0
        for (i in 1..hertz) {
            // a vsync comes a little early or late
            val now = 1_000_000_000L + i * 1_000_000_000L / hertz + if (i % 2 == 0) 300_000 else -300_000
            if (FramePace.skips(now - last)) continue
            last = now
            drawn++
        }
        return drawn
    }

    @Test fun `a fast panel is drawn at every other vsync`() = assertEquals(60, drawnInASecond(120))

    @Test fun `a slower one at every vsync`() {
        assertEquals(60, drawnInASecond(60))
        assertEquals(90, drawnInASecond(90))
    }
}
