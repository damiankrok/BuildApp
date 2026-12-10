package com.buildplan.preview

import com.buildplan.preview.ui.LENS_AGSL
import com.buildplan.preview.ui.LensMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shader's lens is clear in the middle and bends inward at the rim without folding.
 */
class LensMathTest {
    private val w = 400f
    private val h = 140f
    private val corner = 70f
    private val band = LensMath.band(w, h, corner, 40f)

    @Test
    fun `the band stays within the corner and half the short side`() {
        assertEquals(40f, band, 0f)
        assertEquals(20f, LensMath.band(400f, 40f, 20f, 40f), 0f)
        assertEquals(10f, LensMath.band(400f, 300f, 10f, 40f), 0f)
        assertEquals(0f, LensMath.band(400f, 300f, 0f, 40f), 0f)
    }

    @Test
    fun `the middle is clear, the edge looks the strength of the band inward`() {
        val out = FloatArray(2)
        LensMath.refract(w / 2, h / 2, w, h, corner, band, out)
        assertEquals(w / 2, out[0], 1e-4f)
        assertEquals(h / 2, out[1], 1e-4f)
        // a point on the top edge, mid-length: it shows the backdrop A = strength × band below it
        LensMath.refract(w / 2, 0f, w, h, corner, band, out)
        assertEquals(w / 2, out[0], 1e-3f)
        assertEquals(LensMath.STRENGTH * band, out[1], 1e-3f)
        // past the band, nothing moves
        LensMath.refract(w / 2, band + 1f, w, h, corner, band, out)
        assertEquals(band + 1f, out[1], 1e-4f)
    }

    @Test
    fun `the lens keeps order — it magnifies the rim and never folds`() {
        assertTrue(LensMath.STRENGTH < 0.5f)
        var last = LensMath.sampleDepth(0f, band)
        var x = 0.25f
        while (x <= band * 1.5f) {
            val now = LensMath.sampleDepth(x, band)
            assertTrue("$x: $now > $last", now > last)
            // magnified: the picture moves slower than the glass near the edge (slope < 1 inside the band)
            if (x < band) assertTrue(now - last < 0.25f + 1e-4f)
            last = now
            x += 0.25f
        }
    }

    @Test
    fun `the refraction looks inward along the corner's radius`() {
        val p = FloatArray(2)
        // the top-left corner's arc, at 45°: the backdrop point lies on the line to the corner's centre
        val c = corner
        val x = c - c * 0.7071f
        val y = c - c * 0.7071f
        LensMath.refract(x + 1f, y + 1f, w, h, corner, band, p)
        assertEquals(p[0] - c, p[1] - c, 1e-3f)
        assertTrue(p[0] > x + 1f)
    }

    @Test
    fun `the shader computes the same lens`() {
        // one definition: the AGSL text carries the same shift and the same chroma split
        assertTrue(LENS_AGSL.contains("shift = strength * band * k * k"))
        assertTrue(LENS_AGSL.contains("1.0 - max(depth, 0.0) / band"))
        assertTrue(LENS_AGSL.contains("(1.0 + chroma)") && LENS_AGSL.contains("(1.0 - chroma)"))
        assertTrue(LensMath.CHROMA in 0.01f..0.3f)
    }
}
