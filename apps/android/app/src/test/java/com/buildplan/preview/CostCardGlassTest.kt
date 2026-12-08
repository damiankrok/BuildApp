package com.buildplan.preview

import androidx.compose.ui.graphics.Color
import com.buildplan.preview.ui.CARD_MAX_SHARE
import com.buildplan.preview.ui.Frost
import com.buildplan.preview.ui.Palette
import com.buildplan.preview.ui.cardContentAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * K1.6: the cost card's frosted glass as arithmetic — the frosting is a blur that keeps a uniform picture uniform,
 * carries no transparency and no glare into the card, and the card's words stay readable over the palest house
 * the copy can hold (pure white) as well as over the darkest; the card's words never show half-grown.
 */
class CostCardGlassTest {
    private val ground = 0xFF101419.toInt()

    private fun channel(p: Int, shift: Int) = (p shr shift) and 0xFF

    private fun wcag(c: Double): Double = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun luminance(r: Double, g: Double, b: Double) = 0.2126 * wcag(r) + 0.7152 * wcag(g) + 0.0722 * wcag(b)

    private fun contrast(a: Double, b: Double) = (max(a, b) + 0.05) / (min(a, b) + 0.05)

    /** [tint] laid over an opaque grey [under] (0–255), as the card draws it. */
    private fun over(tint: Color, under: Int): DoubleArray {
        val a = tint.alpha.toDouble()
        return doubleArrayOf(
            tint.red * a + under / 255.0 * (1 - a),
            tint.green * a + under / 255.0 * (1 - a),
            tint.blue * a + under / 255.0 * (1 - a),
        )
    }

    private fun lum(c: Color) = luminance(c.red.toDouble(), c.green.toDouble(), c.blue.toDouble())

    @Test
    fun `a uniform picture stays uniform, held under the cap`() {
        val w = 20
        val h = 12
        val grey = (0xFF shl 24) or (200 shl 16) or (100 shl 8) or 50
        val out = Frost.frost(IntArray(w * h) { grey }, w, h, radius = 3, ground = ground)
        val expected = intArrayOf(200 * Frost.CAP / 255, 100 * Frost.CAP / 255, 50 * Frost.CAP / 255)
        for (p in out) {
            assertEquals(0xFF, (p ushr 24) and 0xFF)
            assertEquals(expected[0].toDouble(), channel(p, 16).toDouble(), 1.0)
            assertEquals(expected[1].toDouble(), channel(p, 8).toDouble(), 1.0)
            assertEquals(expected[2].toDouble(), channel(p, 0).toDouble(), 1.0)
        }
    }

    @Test
    fun `a transparent copy becomes the ground, never a hole in the card`() {
        val out = Frost.frost(IntArray(16) { 0 }, 4, 4, radius = 1, ground = ground)
        for (p in out) {
            assertEquals(0xFF, (p ushr 24) and 0xFF)
            assertEquals((0x10 * Frost.CAP / 255).toDouble(), channel(p, 16).toDouble(), 1.0)
        }
    }

    @Test
    fun `a bright patch spreads into a soft spot`() {
        val w = 31
        val h = 31
        val src = IntArray(w * h) { 0xFF000000.toInt() }
        for (y in 13..17) for (x in 13..17) src[y * w + x] = 0xFFFFFFFF.toInt()
        val out = Frost.frost(src, w, h, radius = 2, ground = ground)
        val centre = channel(out[15 * w + 15], 16)
        val edge = channel(out[15 * w + 19], 16)
        val outside = channel(out[15 * w + 21], 16)
        val far = channel(out[0], 16)
        assertTrue("the patch is softened: $centre at its centre", centre in 1 until Frost.CAP)
        assertTrue("its light falls off: $centre > $edge > $outside > 0", centre > edge && edge > outside && outside > 0)
        assertEquals(0, far)
    }

    @Test
    fun `the card's words read over the palest and the darkest frosted house`() {
        val ink = lum(Palette.Ink)
        val muted = lum(Palette.InkMuted)
        // The palest the frosted copy can be: pure white held at the cap; the darkest: black.
        for (under in listOf(Frost.CAP, 0)) {
            val bg = over(Palette.GlassFrost, under).let { luminance(it[0], it[1], it[2]) }
            assertTrue("ink over ${under}: ${contrast(ink, bg)}", contrast(ink, bg) >= 7.0)
            assertTrue("muted ink over ${under}: ${contrast(muted, bg)}", contrast(muted, bg) >= 4.5)
        }
        // Without a copy the card is the opaque glass.
        val opaque = lum(Palette.GlassOpaque.copy(alpha = 1f))
        assertTrue(contrast(muted, opaque) >= 4.5)
    }

    @Test
    fun `the frost is thin enough for the house to show through`() {
        // The house's own light is at least a fifth of what the card shows; the tint alone would be a wall.
        assertTrue(Palette.GlassFrost.alpha <= 0.8f)
        assertTrue(Palette.GlassFrost.alpha < Palette.GlassDense.alpha)
    }

    @Test
    fun `the card's words arrive only once the glass is nearly the card`() {
        assertEquals(0f, cardContentAlpha(0f), 0f)
        assertEquals(0f, cardContentAlpha(0.8f), 0f)
        assertEquals(1f, cardContentAlpha(1f), 0f)
        assertTrue(cardContentAlpha(0.95f) in 0.1f..0.95f)
        // and the card leaves room above it for the house
        assertTrue(CARD_MAX_SHARE in 0.7f..0.8f)
    }
}
