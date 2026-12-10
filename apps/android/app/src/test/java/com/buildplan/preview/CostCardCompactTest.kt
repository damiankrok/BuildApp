package com.buildplan.preview

import androidx.compose.ui.graphics.Color
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.ui.CategoryIcons
import com.buildplan.preview.ui.Palette
import com.buildplan.preview.ui.PlanInk
import com.buildplan.preview.ui.SharePlace
import com.buildplan.preview.ui.planLabel
import com.buildplan.preview.ui.sharePlace
import com.buildplan.preview.ui.shareStateText
import com.buildplan.preview.ui.shortDayText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * K1.9: the compacted cost card as rules — every category has its own picture, a share's per cent is written once (on
 * the plan), the plans are drawn on the glass without paper or storey names in inks that keep their contrast over the
 * palest pane.
 */
class CostCardCompactTest {
    @Test
    fun `every catalogue category has its own picture, and the owner's own a tag`() {
        val pictures = CategoryIcons.catalogue
        assertEquals(CostCatalog.BUILT_IN.map { it.key }.toSet(), pictures.keys)
        for ((key, emoji) in pictures) {
            assertTrue("$key has a picture", emoji.isNotBlank())
            assertTrue("$key is not the custom tag", emoji != CategoryIcons.CUSTOM)
            assertTrue("$key is not the minor toggle's picture", emoji != CategoryIcons.MINOR)
        }
        assertEquals("no two categories share a picture", pictures.size, pictures.values.toSet().size)
        assertEquals(CategoryIcons.CUSTOM, CategoryIcons.of("custom-cegly"))
        assertEquals(CategoryIcons.CUSTOM, CategoryIcons.of("no_such_key"))
    }

    @Test
    fun `a share's per cent is written once - on the plan, or on the chip of a room no plan shows`() {
        assertEquals(SharePlace.PLAN_BADGE, sharePlace(onPlan = true))
        assertEquals(SharePlace.CHIP, sharePlace(onPlan = false))
        // there is no third place: the split bar never writes per cents
        assertEquals(setOf(SharePlace.PLAN_BADGE, SharePlace.CHIP), SharePlace.entries.toSet())
        // TalkBack still hears every room's share in the bar's state
        assertEquals("Salon: 45 %, 450 zł; Kuchnia: 55 %, 550 zł", shareStateText(listOf("Salon: 45 %, 450 zł", "Kuchnia: 55 %, 550 zł")))
    }

    @Test
    fun `the plan has no paper and no floor fill`() {
        val inks = PlanInk::class.java.declaredFields.map { it.name.lowercase() }
        assertFalse("paper: $inks", inks.any { it.startsWith("paper") })
        assertFalse("floor: $inks", inks.any { it.startsWith("floor") })
    }

    @Test
    fun `a half-width plan writes names only, never a bare area`() {
        assertEquals("SALON", planLabel("Salon", compact = true))
        assertEquals("POKÓJ 2", planLabel("Pokój 2", compact = true))
        assertNull(planLabel("5,8 m²", compact = true))
        assertEquals("5,8 m²", planLabel("5,8 m²", compact = false))
        assertNull(planLabel(" ", compact = false))
    }

    private fun lum(c: Color): Double {
        fun lin(v: Float) = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    @Test
    fun `the plan's inks keep their contrast over the live card tint`() {
        for (under in 0..255) {
            assertTrue("walls over $under", contrastOver(PlanInk.Exterior, Palette.GlassForm, under) >= 7.0)
            assertTrue("partitions over $under", contrastOver(PlanInk.Interior, Palette.GlassForm, under) >= 4.5)
            assertTrue("names over $under", contrastOver(PlanInk.Name, Palette.GlassForm, under) >= 4.5)
            assertTrue("doors and windows over $under", contrastOver(PlanInk.Symbol, Palette.GlassForm, under) >= 3.0)
            assertTrue("a chosen storey's walls over $under", contrastOver(PlanInk.StoreyWall, Palette.GlassForm, under) >= 3.0)
        }
        // the hierarchy: exterior walls lead, the partitions a step quieter, the symbols quieter still
        assertTrue(lum(PlanInk.Exterior) > lum(PlanInk.Interior) && lum(PlanInk.Interior) > lum(PlanInk.Symbol))
        // a chosen room's name, on the lightest of the split colours, is dark ink
        val (l1, l2) = lum(Color(0xFFF2B66D)) to lum(PlanInk.NameOnFill)
        assertTrue((l1 + 0.05) / (l2 + 0.05) >= 4.5)
        assertEquals(Palette.Ink, PlanInk.Exterior)
    }

    @Test
    fun `the date chip's short day has a year only when it is not this year's`() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals("3 gru", shortDayText(LocalDate.of(2026, 12, 3), today))
        assertEquals("3 gru 2025", shortDayText(LocalDate.of(2025, 12, 3), today))
    }
}
