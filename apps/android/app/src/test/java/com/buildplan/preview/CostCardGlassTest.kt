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

    private fun fold(r: Int, g: Int, b: Int) = Frost.fold(r.toFloat(), g.toFloat(), b.toFloat())

    @Test
    fun `a uniform picture stays uniform, its colour lifted and its glare folded under the cap`() {
        val w = 20
        val h = 12
        val colour = (0xFF shl 24) or (200 shl 16) or (100 shl 8) or 50
        val out = Frost.frost(IntArray(w * h) { colour }, w, h, radius = 3, ground = ground)
        val expected = fold(200, 100, 50)
        for (p in out) {
            assertEquals(0xFF, (p ushr 24) and 0xFF)
            for (shift in intArrayOf(16, 8, 0)) assertEquals(channel(expected, shift).toDouble(), channel(p, shift).toDouble(), 1.0)
        }
        // its hue is kept: red stays the brightest, blue the darkest, and nothing passes the cap
        assertTrue(channel(expected, 16) > channel(expected, 8) && channel(expected, 8) > channel(expected, 0))
        assertTrue(channel(expected, 16) <= Frost.CAP)
    }

    @Test
    fun `the darks are left as they are, the glare folds softly, white stays white`() {
        // a dark grey under the knee is untouched (no flat cut that greys the whole house)
        val dark = fold(40, 40, 40)
        assertEquals(40, channel(dark, 16))
        // brighter keeps reading brighter, up to the cap
        val mid = channel(fold(120, 120, 120), 16)
        val bright = channel(fold(200, 200, 200), 16)
        val white = fold(255, 255, 255)
        assertTrue("$mid < $bright <= ${Frost.CAP}", mid < bright && bright <= Frost.CAP)
        assertTrue(channel(white, 16) in (Frost.CAP - 3)..Frost.CAP)
        assertEquals(channel(white, 16), channel(white, 0))
    }

    @Test
    fun `colour is lifted, not greyed`() {
        // a muted green lawn comes out further from its own grey than it went in
        val p = fold(60, 90, 50)
        val spreadIn = 90 - 50
        val spreadOut = channel(p, 8) - channel(p, 0)
        assertTrue("$spreadOut > $spreadIn", spreadOut > spreadIn)
    }

    @Test
    fun `a transparent copy becomes the ground, never a hole in the card`() {
        val out = Frost.frost(IntArray(16) { 0 }, 4, 4, radius = 1, ground = ground)
        val expected = fold(0x10, 0x14, 0x19)
        for (p in out) {
            assertEquals(0xFF, (p ushr 24) and 0xFF)
            assertEquals(channel(expected, 16).toDouble(), channel(p, 16).toDouble(), 1.0)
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
        assertTrue("the patch is softened: $centre at its centre", centre in 1..Frost.CAP)
        assertTrue("its light falls off: $centre > $edge > $outside > 0", centre > edge && edge > outside && outside > 0)
        assertEquals(0, far)
    }

    /** What the glass shows over a frosted pixel of grey [under]: the milk, then the tint, as the glass draws them. */
    private fun glassOver(under: Int): Double {
        val milked = under / 255.0 + Palette.GlassMilk.alpha * (1 - under / 255.0)
        val t = Palette.GlassFrost
        val a = t.alpha.toDouble()
        return luminance(t.red * a + milked * (1 - a), t.green * a + milked * (1 - a), t.blue * a + milked * (1 - a))
    }

    @Test
    fun `the card's words read over the palest and the darkest frosted house`() {
        val ink = lum(Palette.Ink)
        val muted = lum(Palette.InkMutedOnGlass)
        // The palest the frosted copy can be: pure white folded to its cap; the darkest: black.
        val palest = channel(Frost.frost(IntArray(9) { -1 }, 3, 3, radius = 1, ground = ground)[4], 16)
        for (under in listOf(palest, Frost.CAP, 0)) {
            val bg = glassOver(under)
            assertTrue("ink over $under: ${contrast(ink, bg)}", contrast(ink, bg) >= 7.0)
            assertTrue("muted ink over $under: ${contrast(muted, bg)}", contrast(muted, bg) >= 4.5)
        }
        // Without a copy the card is the opaque glass.
        val opaque = lum(Palette.GlassOpaque.copy(alpha = 1f))
        assertTrue(contrast(lum(Palette.InkMuted), opaque) >= 4.5)
    }

    @Test
    fun `the house is more than half of what the glass shows`() {
        // K1.6 let a quarter of the house through a 72 % tint and it read as a grey slab (OWNER, K1.7).
        assertTrue(Palette.GlassFrost.alpha <= 0.5f)
        assertTrue(Palette.GlassFrost.alpha < Palette.GlassDense.alpha)
        // and the milk is a veil, not a fog
        assertTrue(Palette.GlassMilk.alpha <= 0.08f)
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
