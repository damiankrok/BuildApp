package com.buildplan.preview

import com.buildplan.preview.ui.LensProfile
import org.junit.Assert.*
import org.junit.Test

class LensProfileTest {
    @Test fun magnificationFadesOutAndFitsInsideTheExtraDrawingSpace() {
        assertEquals(156, LensProfile.radiusDp)
        for (density in listOf(1f, 1.5f, 2.625f, 3f, 4f)) {
            val radius = LensProfile.radiusDp * density
            val gutter = LensProfile.gutterPx(radius)
            var lastSample = -1f
            var lastMagnification = Float.MAX_VALUE
            for (step in 0..1000) {
                val r = step / 1000f
                val weight = 1f - r*r
                val magnification = 1f / (1f - LensProfile.strength * weight * weight)
                val sample = r * radius / magnification
                assertTrue(sample > lastSample)
                assertTrue(magnification <= lastMagnification)
                assertTrue(r * radius - sample + 2f * density < gutter)
                lastSample = sample
                lastMagnification = magnification
            }
            assertEquals(radius, lastSample, 0.001f)
            assertEquals(1f, lastMagnification, 0f)
        }
    }
}
