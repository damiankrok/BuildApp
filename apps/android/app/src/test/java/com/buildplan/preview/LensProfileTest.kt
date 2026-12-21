package com.buildplan.preview

import com.buildplan.preview.ui.Depth
import com.buildplan.preview.ui.LensProfile
import com.buildplan.preview.ui.ShelfReveal
import org.junit.Assert.*
import org.junit.Test

class LensProfileTest {
    private val densities = listOf(1f, 1.5f, 2.625f, 3f, 3.5f, 4f)

    @Test fun theLargestLensIsSeventyPercentOfTheOld156Dp() {
        assertEquals(156f * 0.7f, LensProfile.MAX_RADIUS_DP, 0.5f)
        // The amount panel at the foot (≈ 395 × 80 dp) and the statistics sheet reach the cap and no further.
        assertEquals(LensProfile.MAX_RADIUS_DP, LensProfile.radiusDp(395f, 80f), 1.5f)
        assertEquals(LensProfile.MAX_RADIUS_DP, LensProfile.radiusDp(390f, 620f), 0f)
        assertEquals(LensProfile.MAX_RADIUS_DP, LensProfile.radiusDp(1200f, 900f), 0f)
    }

    @Test fun aSmallControlGetsASmallLens() {
        val capsule = LensProfile.radiusDp(97f, 48f) // "Dopasuj" and ⋮
        val circle = LensProfile.radiusDp(48f, 48f)  // a round stage button
        val pill = LensProfile.radiusDp(184f, 62f)   // the house pill with the logo
        val rule = LensProfile.radiusDp(395f, 56f)   // the stages axis
        assertTrue(circle < capsule && capsule < pill && pill < rule && rule < LensProfile.MAX_RADIUS_DP)
        assertTrue(capsule < 0.45f * LensProfile.MAX_RADIUS_DP)
        assertTrue(circle <= 48f * 0.75f)
        // Never below the floor, also for a degenerate pane.
        assertEquals(LensProfile.MIN_RADIUS_DP, LensProfile.radiusDp(0f, 0f), 0f)
        assertEquals(LensProfile.MIN_RADIUS_DP, LensProfile.radiusDp(12f, 12f), 0f)
    }

    @Test fun theRadiusGrowsWithThePaneAndStopsAtTheCap() {
        var last = 0f
        for (side in 1..800) {
            val r = LensProfile.radiusDp(side.toFloat(), side * 0.4f)
            assertTrue(r >= last)
            assertTrue(r in LensProfile.MIN_RADIUS_DP..LensProfile.MAX_RADIUS_DP)
            last = r
        }
    }

    @Test fun aSmallLensMagnifiesLessAndItsRimBarelyMoves() {
        val big = LensProfile.strength(LensProfile.MAX_RADIUS_DP)
        assertEquals(LensProfile.MAX_STRENGTH, big, 0f)
        assertEquals(1.27f, LensProfile.magnification(big), 0.01f)
        val capsuleR = LensProfile.radiusDp(97f, 48f)
        val small = LensProfile.strength(capsuleR)
        assertTrue(small < big)
        assertTrue(LensProfile.magnification(small) in 1.1f..1.2f)
        // The rim of a 48 dp control moves outward under 2 dp; a full panel's under 7 dp (1411: 9.4 dp).
        assertTrue(LensProfile.peakShift(capsuleR, small) < 2f)
        assertTrue(LensProfile.peakShift(LensProfile.MAX_RADIUS_DP, big) < 7f)
    }

    @Test fun magnificationFadesOutAndTheDrawingFitsTheBuffer() {
        for (density in densities) for (paneDp in listOf(48f to 48f, 97f to 48f, 184f to 62f, 395f to 80f, 390f to 620f)) {
            val radiusDp = LensProfile.radiusDp(paneDp.first, paneDp.second)
            val strength = LensProfile.strength(radiusDp)
            val radius = radiusDp * density
            val gutter = LensProfile.gutterPx(radius, strength, density)
            var lastSample = -1f
            var lastMagnification = Float.MAX_VALUE
            for (step in 0..1000) {
                val r = step / 1000f
                val weight = 1f - r * r
                val magnification = 1f / (1f - strength * weight * weight)
                val sample = r * radius / magnification
                assertTrue(sample > lastSample)
                assertTrue(magnification <= lastMagnification)
                // What the pane draws outside its bounds, moved further out by the lens, stays in the buffer.
                val shift = r * radius - sample
                assertTrue(shift <= LensProfile.peakShift(radius, strength) + 1e-3f)
                assertTrue(shift + LensProfile.overhangDp * density + 1f < gutter)
                lastSample = sample
                lastMagnification = magnification
            }
            assertEquals(radius, lastSample, 0.001f)
            assertEquals(1f, lastMagnification, 0f)
        }
    }

    @Test fun theBufferHoldsTheDeepestGlassDepth() {
        // softDepth: rings out to the depth, dropped by 0.4 of it; the contact hairline lies 1 dp outside.
        assertTrue(LensProfile.overhangDp >= Depth.panel.value * 1.4f + 1f)
    }

    @Test fun aShelfPartIsDrawnWholeAtEveryStepOfItsSlide() {
        for (height in listOf(1, 48, 211, 280, 1240)) {
            var lastSlot = -1
            var lastAlpha = -1f
            for (step in -20..1020) {
                val portion = step / 1000f
                val frame = ShelfReveal.of(height, portion)
                // Never cut: the whole part is drawn, from the top of the room the column made for it.
                assertEquals(height, frame.drawnHeight)
                assertEquals(0, frame.drawnTop)
                assertTrue(frame.slot in 0..height)
                assertTrue(frame.slot >= lastSlot)
                assertTrue(frame.alpha in 0f..1f && frame.alpha >= lastAlpha)
                lastSlot = frame.slot
                lastAlpha = frame.alpha
            }
            assertEquals(ShelfReveal(0, 0, height, 0f), ShelfReveal.of(height, 0f))
            assertEquals(ShelfReveal(height, 0, height, 1f), ShelfReveal.of(height, 1f))
        }
    }

    @Test fun theLensBufferFollowsThePanelThroughItsSlide() {
        // The amount panel at the foot of a shelf, hiding: its slot shrinks toward the shelf's foot, the panel
        // slides down with it, and the lens buffer is laid around the drawn panel, not around the slot.
        val density = 3.5f
        val panelH = 80f * density
        val radiusDp = LensProfile.radiusDp(395f, 80f)
        val strength = LensProfile.strength(radiusDp)
        val gutter = LensProfile.gutterPx(radiusDp * density, strength, density)
        val foot = 2000f
        for (step in 0..100) {
            val frame = ShelfReveal.of(panelH.toInt(), 1f - step / 100f)
            val top = foot - frame.slot + frame.drawnTop
            val bottom = top + frame.drawnHeight
            // The panel moves exactly with its slot and keeps its height.
            assertEquals(foot - frame.slot, top, 0f)
            assertEquals(panelH.toInt().toFloat(), bottom - top, 0f)
            // Everything the glass and its lens draw lies inside the buffer around the drawn panel.
            val reach = LensProfile.overhangDp * density + LensProfile.peakShift(radiusDp * density, strength)
            assertTrue(top - gutter < top - reach && bottom + gutter > bottom + reach)
        }
    }
}
