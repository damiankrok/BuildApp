package com.buildplan.preview

import com.buildplan.preview.ui.BrightnessGrid
import com.buildplan.preview.ui.Frost
import com.buildplan.preview.ui.GlassRecipe
import com.buildplan.preview.ui.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * K1.8: the liquid glass's adaptive tint keeps every pane's words readable over whatever lies under it — ink 7:1,
 * muted ink 4.5:1 — and is clearer where the house under the pane is darker.
 */
class GlassRecipeTest {
    @Test
    fun `over every frosted brightness the words keep their contrast, with the tint as stored`() {
        for (under in 0..255) {
            val tint = GlassRecipe.tint(under)
            assertTrue("ink over $under", GlassRecipe.contrast(Palette.Ink, under, tint.alpha) >= 7.0)
            assertTrue("muted over $under", GlassRecipe.contrast(Palette.InkMutedOnGlass, under, tint.alpha) >= 4.5)
            assertTrue("the panels' muted over $under", GlassRecipe.contrast(Palette.InkMuted, under, tint.alpha) >= 4.5)
        }
    }

    @Test
    fun `over the palest frosted pixel the tint stays under its ceiling, far clearer than the matte glass`() {
        val palest = Frost.fold(255f, 255f, 255f) and 0xFF
        for (u in listOf(palest, Frost.CAP)) assertTrue(GlassRecipe.tintAlpha(u) <= GlassRecipe.CEILING_ALPHA)
        assertTrue(GlassRecipe.CEILING_ALPHA < Palette.Glass.alpha)
    }

    @Test
    fun `a darker house under the pane gives clearer glass, never clearer than the floor`() {
        var last = 0f
        for (under in 0..255) {
            val a = GlassRecipe.tintAlpha(under)
            assertTrue("$under: $a ≥ $last", a >= last - 1e-6f)
            assertTrue(a >= GlassRecipe.FLOOR_ALPHA)
            last = a
        }
        assertEquals(GlassRecipe.FLOOR_ALPHA, GlassRecipe.tintAlpha(30), 0f)
        assertTrue(GlassRecipe.tintAlpha(30) < GlassRecipe.tintAlpha(Frost.CAP))
    }

    @Test
    fun `the brightness grid answers the brightest channel under a rectangle`() {
        val w = 16
        val h = 8
        val px = IntArray(w * h) { 0xFF101010.toInt() }
        px[3 * w + 13] = 0xFF205A30.toInt() // one brighter pixel, green 0x5A
        val grid = BrightnessGrid.of(px, w, h)
        assertEquals(0x5A, grid.brightest(12f, 0f, 16f, 8f))
        assertEquals(0x10, grid.brightest(0f, 0f, 8f, 8f))
        // a rectangle reaching past the copy is clamped, not refused
        assertEquals(0x5A, grid.brightest(-10f, -10f, 100f, 100f))
    }
}
