package com.buildplan.preview

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.buildplan.preview.ui.Palette
import com.buildplan.preview.ui.HOUSE_PEEK
import com.buildplan.preview.ui.cardContentAlpha
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun contrastOver(ink: Color, tint: Color, grey: Int): Float {
    val behind = Color(grey, grey, grey)
    val a = ink.luminance()
    val b = tint.compositeOver(behind).luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

class CostCardGlassTest {
    @Test
    fun `tinted night glass keeps secondary text and controls legible across the model`() {
        assertTrue(Palette.GlassNight.alpha < 0.8f)
        for (under in 0..255) {
            for (ink in listOf(Palette.Ink, Palette.InkMutedOnGlass, Palette.Accent)) {
                assertTrue(contrastOver(ink, Palette.GlassNight, under) >= 4.5f)
            }
        }
    }

    @Test
    fun `light chrome stays readable even over the darkest model`() {
        assertTrue(Palette.GlassLight.alpha < 0.60f)
        for (under in 0..255) {
            assertTrue(contrastOver(Palette.GlassInk, Palette.GlassLight, under) >= 4.5f)
            assertTrue(contrastOver(Palette.GlassMuted, Palette.GlassLight, under) >= 4.5f)
            assertTrue(contrastOver(Palette.GlassAccent, Palette.GlassLight, under) >= 4.5f)
        }
    }

    @Test
    fun `the form keeps contrast over the palest GPU frame`() {
        assertTrue(contrastOver(Palette.Ink, Palette.GlassForm, 255) >= 7f)
        assertTrue(contrastOver(Palette.InkMuted, Palette.GlassForm, 255) >= 4.5f)
        assertTrue(contrastOver(Palette.InkMutedOnGlass, Palette.GlassForm, 255) >= 4.5f)
    }

    @Test
    fun `the card's words arrive only once the glass is nearly the card`() {
        assertEquals(0f, cardContentAlpha(0f), 0f)
        assertEquals(0f, cardContentAlpha(0.8f), 0f)
        assertEquals(1f, cardContentAlpha(1f), 0f)
        assertTrue(cardContentAlpha(0.95f) in 0.1f..0.95f)
        // and the card leaves room above it for the house
        assertTrue(HOUSE_PEEK.value >= 48f)
    }
}
