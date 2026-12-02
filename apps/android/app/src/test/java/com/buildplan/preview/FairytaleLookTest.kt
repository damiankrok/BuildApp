package com.buildplan.preview

import com.buildplan.preview.presentation.EdgeTier
import com.buildplan.preview.presentation.FAIRYTALE_MODULE
import com.buildplan.preview.presentation.LookFamily
import com.buildplan.preview.presentation.LookPalette
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.render.GlassOrder
import com.buildplan.preview.render.RenderStyle
import com.buildplan.preview.scene.BundleMaterial
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.SemanticGroup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cbrt

/**
 * v3.55.9 (OWNER: "dodatkowy styl wizualny baśniowy, stylizowany"): the storybook look as arithmetic — the house's own
 * finishes repainted (no black, no paper white, two dark finishes apart), its place among the home looks, its soft
 * outline, its chunkier modules, a painted layer only it draws — and the glass order that stopped the flicker.
 */
class FairytaleLookTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    private fun lightness(srgb: FloatArray): Double {
        val lin = srgb.map { RenderStyle.srgbToLinear(it).toDouble() }
        val y = 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]
        return if (y > 0.008856) 116.0 * cbrt(y) - 16.0 else 903.3 * y
    }

    private fun srgb(hex: String) = RenderStyle.parseHexColor(hex)

    @Test
    fun `the storybook look is a home look with a soft outline and roof tiles`() {
        val mode = PresentationMode.FAIRYTALE
        assertEquals(LookFamily.HOME, mode.family)
        assertEquals(setOf(EdgeTier.STRUCTURAL), mode.edgeTiers)
        assertTrue(mode.showsRoofCover)
        assertFalse(mode.seeThrough)
        assertFalse(mode.usesStyle)
        val look = mode.look(RenderStyle.CONSTRUCTION)
        assertTrue("a golden sun: red over green over blue", look.sunColor[0] > look.sunColor[1] && look.sunColor[1] > look.sunColor[2])
        assertTrue("a lilac shade: the sky fill is bluer than it is red", look.ambientTint[2] > look.ambientTint[0])
        assertTrue("the outline is soft", look.edgeInk[3] in 0.3f..0.7f)
    }

    @Test
    fun `the house's own finishes are repainted, never black or paper white`() {
        for (hex in listOf("#000000", "#ffffff", "#535556", "#e8e4dc", "#9a6a43", "#3b3e42", "#b45a3c")) for (roof in listOf(false, true)) {
            val c = LookPalette.storybook(srgb(hex), roof)
            assertTrue("$hex: no black", c.max() >= 0.26f - 1e-4f)
            assertTrue("$hex: no paper white", c.max() <= 0.96f + 1e-4f)
        }
        val white = LookPalette.storybook(srgb("#e8e4dc"), false)
        assertTrue("white plaster becomes a warm cream", white[0] > white[2])
        val darkFacade = LookPalette.storybook(srgb("#535556"), false)
        val darkRoof = LookPalette.storybook(srgb("#535556"), true)
        assertTrue("the graphite facade a plum-indigo", darkFacade[2] > darkFacade[1] && darkFacade[0] > darkFacade[1])
        assertTrue("the anthracite roof a slate blue", darkRoof[2] > darkRoof[0])
        assertTrue("two dark finishes that met as two greys read apart", abs(darkFacade[0] - darkRoof[0]) > 0.04f)
        assertTrue("the dark facade stays the dark facade", lightness(white) - lightness(darkFacade) >= 30.0)
        val timber = LookPalette.storybook(srgb("#9a6a43"), false)
        assertTrue("timber stays a warm timber", timber[0] > timber[1] && timber[1] > timber[2])
    }

    @Test
    fun `the look is deterministic and only the glazing glows`() {
        for (o in scene.objects) for (p in o.parts) {
            val material = p.materialId?.let { scene.materials[it] }
            val a = PresentationMode.FAIRYTALE.appearanceOf(RenderStyle.CONSTRUCTION, p, material, scene.styling)
            val b = PresentationMode.FAIRYTALE.appearanceOf(RenderStyle.ARCHITECTURAL, p, material, null)
            assertEquals("${o.id} ${p.part}", a, b)
            assertEquals("${o.id} ${p.part}", p.part.isTranslucent, a.isTranslucent)
            if (a.isEmissive) assertTrue("${o.id} ${p.part} glows but is not glazing", LookPalette.isGlazing(p.part))
        }
        for (group in SemanticGroup.entries) assertTrue("$group", LookPalette.tableOf(PresentationMode.FAIRYTALE).containsKey(group))
    }

    @Test
    fun `chunkier boards and a painted layer only the storybook look draws`() {
        val timber = BundleMaterial(id = "t", name = "Timber", color = "#9a6a43", finishClass = "TIMBER_VERTICAL")
        val region = scene.objects.flatMap { it.parts }.first { it.part == GeometryPart.SURFACE_REGION }
        val real = PresentationMode.REALISTIC.patternOf(region, timber)
        val tale = PresentationMode.FAIRYTALE.patternOf(region, timber)
        assertEquals(1f, tale[0])
        assertEquals(real[1] * FAIRYTALE_MODULE, tale[1], 1e-6f)
        assertTrue("deeper joints", tale[2] > real[2])
        val render = BundleMaterial(id = "r", name = "Render", color = "#e8e4dc", finishClass = "RENDER")
        assertEquals("no render grain: the painted layer is the render's texture", 0f, PresentationMode.FAIRYTALE.patternOf(region, render)[0])
        val layer = PresentationMode.FAIRYTALE.stylizeOf(7.95f)
        assertTrue(layer[0] > 0f && layer[1] > 0f && layer[2] > 0f)
        assertEquals(7.95f, layer[3], 1e-6f)
        for (mode in PresentationMode.entries - PresentationMode.FAIRYTALE) assertArrayEquals("$mode", floatArrayOf(0f, 0f, 0f, 0f), mode.stylizeOf(7.95f), 0f)
    }

    @Test
    fun `a railing's glass is drawn after every pane, panes where they were`() {
        assertTrue(GlassOrder.priorityOf(listOf(GeometryPart.RAILING_INFILL)) > GlassOrder.priorityOf(listOf(GeometryPart.WINDOW_GLASS)))
        assertEquals(GlassOrder.DEFAULT, GlassOrder.priorityOf(listOf(GeometryPart.WINDOW_GLASS, GeometryPart.DOOR_GLASS)))
        assertEquals("a marker is drawn before every pane (v3.57.1)", GlassOrder.MARKER, GlassOrder.priorityOf(listOf(GeometryPart.ROOM_FLOOR)))
        // before the ink and the grid, which stay on top (6, 7), and within Filament's 0..7
        assertTrue(GlassOrder.RAILING in 5..5)
        // the showcase's railings carry their glass in a renderable of their own parts
        val railings = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.RAILING_INFILL } }
        assertTrue(railings.isNotEmpty())
        for (o in railings) assertEquals(o.id, GlassOrder.RAILING, GlassOrder.priorityOf(o.parts.filter { it.part.isTranslucent }.map { it.part }))
    }
}
