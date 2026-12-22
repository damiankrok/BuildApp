package com.buildplan.preview

import com.buildplan.preview.presentation.CinematicLook
import com.buildplan.preview.presentation.EffectLevel
import com.buildplan.preview.presentation.EffectsQuality
import com.buildplan.preview.presentation.FilmCurve
import com.buildplan.preview.presentation.LookFamily
import com.buildplan.preview.presentation.PresentationLook
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.ProceduralSky
import com.buildplan.preview.presentation.ShadowFilter
import com.buildplan.preview.render.FilamentModelRenderer
import com.buildplan.preview.render.RenderStyle
import com.buildplan.preview.scene.ViewerState
import com.buildplan.preview.ui.StartEffects
import com.buildplan.preview.ui.StartLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The HDR look ("Kinowy"): the as-built surfaces under a post-process volume. Its surfaces are REALISTIC's to the
 * bit; its volume is a filmic curve, a modest thresholded bloom, a vignette that stays in the corners, soft shadows,
 * a computed sky; its lighter quality costs less and draws the same picture; and every other look is exactly what it
 * was — no volume, the same values whatever quality is chosen, the viewer's plain camera.
 */
class CinematicLookTest {

    private val mode = PresentationMode.CINEMATIC

    @Test
    fun `the look keeps the model's own surfaces - REALISTIC's appearance, finishes, tiles, battens and flashings`() {
        for (scene in listOf(TestScenes.scene("marcowki-c-v35501"), TestScenes.scene("bakopy-g2e-v3620"), TestScenes.demo)) {
            for (o in scene.objects) for (p in o.parts) {
                val m = p.materialId?.let { scene.materials[it] }
                for (style in RenderStyle.entries) {
                    assertEquals("${o.id} ${p.part}", PresentationMode.REALISTIC.appearanceOf(style, p, m, scene.styling), mode.appearanceOf(style, p, m, scene.styling))
                }
                assertTrue(PresentationMode.REALISTIC.patternOf(p, m, o).contentEquals(mode.patternOf(p, m, o)))
                assertTrue(mode.stylizeOf(8f).all { it == 0f })
            }
            for (o in scene.objects) {
                val m = o.parts.firstNotNullOfOrNull { p -> p.materialId?.let { scene.materials[it] } }
                assertEquals(PresentationMode.REALISTIC.coverAppearance(m), mode.coverAppearance(m))
                assertEquals(PresentationMode.REALISTIC.flashingAppearance(m), mode.flashingAppearance(m))
            }
        }
        assertEquals(PresentationMode.REALISTIC.battenAppearance(), mode.battenAppearance())
    }

    @Test
    fun `the look is a home look with the as-built overlays and no change to what is drawn`() {
        assertEquals(LookFamily.HOME, mode.family)
        assertTrue(mode.edgeTiers.isEmpty())
        assertTrue(mode.showsRoofCover)
        assertTrue(mode.showsSmoke)
        assertTrue(mode.showsScenery)
        assertFalse(mode.seeThrough)
        assertFalse(mode.usesStyle)
        for (q in EffectsQuality.entries) {
            val look = mode.look(RenderStyle.CONSTRUCTION, q)
            assertTrue("the sun casts shadows, so the wandering sun turns it", look.shadows)
            assertNotNull("a ground for the house to stand on and the scenery to replace", look.ground)
            assertNotNull(look.volume)
        }
    }

    @Test
    fun `the volume is a filmic HDR grade with a modest thresholded bloom and a corner vignette`() {
        val v = CinematicLook.FULL
        assertTrue("not the older looks' ACES (legacy)", v.curve != FilmCurve.ACES_LEGACY)
        // "sunny 16": the camera the daylight sun is exposed for
        assertEquals(15.0, v.ev100, 0.1)
        assertTrue(v.grade.exposureEv in 0f..1.5f)
        assertTrue(v.grade.contrast in 0.9f..1.2f)
        assertTrue(v.grade.vibrance in 0.9f..1.2f && v.grade.saturation in 0.9f..1.2f)
        assertTrue("white balance warmed towards the sun, gently", v.grade.temperature in 0f..0.15f)
        assertTrue("cool shadows", v.grade.shadows[2] > v.grade.shadows[0])
        assertTrue("warm highlights", v.grade.highlights[0] > v.grade.highlights[2])
        assertTrue("only light over diffuse white blooms", v.bloom.threshold)
        assertTrue(v.bloom.strength in 0.05f..0.25f)
        assertFalse(v.bloom.lensFlare)
        assertTrue("the vignette stays in the corners", v.vignette.midPoint >= 0.6f)
        assertTrue(v.vignette.color.take(3).all { it < 0.05f })
        assertEquals("Filament 1.75 runs PCSS for DPCF, over a moment map larger than the screen", ShadowFilter.PCF, v.shadowFilter)
        assertTrue(v.penumbraScale in 0.1f..1f)
        assertTrue(v.skyDisplayGain >= 1f)
        assertTrue(v.reflectionSize shr (v.reflectionLevels - 1) >= 8)
    }

    @Test
    fun `the light is a warm sun over a cool sky`() {
        val look = CinematicLook.look(EffectsQuality.FULL)
        val sun = look.sunColor
        assertTrue(sun[0] >= sun[1] && sun[1] > sun[2])
        val sh = look.volume!!.sky.harmonics()
        val up = ProceduralSky.evaluate(sh, 0f, 1f, 0f)
        assertTrue(up[2] > up[0])
        // the sky stands where the sun is: one direction for both
        val toSun = ProceduralSky.normalised(floatArrayOf(-look.sunDirection[0], -look.sunDirection[1], -look.sunDirection[2]))
        for (c in 0 until 3) assertEquals(toSun[c], look.volume!!.sky.toSun[c], 1e-6f)
        for (c in 0 until 3) assertEquals(toSun[c], look.volume!!.backdrop.toSun[c], 1e-6f)
        // the sun's height: between a long evening shadow and a flat noon
        val elevation = Math.toDegrees(kotlin.math.asin(toSun[1].toDouble()))
        assertTrue("$elevation", elevation in 20.0..45.0)
        // sun to sky: the sun clearly dominates (HDR contrast), the sky still fills the shade
        val skyLux = look.ambientIntensity * Math.PI.toFloat() * (0.2126f * up[0] + 0.7152f * up[1] + 0.0722f * up[2])
        val sunLux = look.sunLux * toSun[1]
        assertTrue("sun $sunLux, sky $skyLux", sunLux / skyLux in 1.2f..4f)
    }

    @Test
    fun `the lighter quality costs less and draws the same picture`() {
        val full = CinematicLook.FULL
        val light = CinematicLook.LIGHT
        assertEquals(full.bloom.resolution / 2, light.bloom.resolution)
        assertTrue(light.bloom.levels < full.bloom.levels)
        assertTrue(light.bloom.quality.ordinal <= EffectLevel.LOW.ordinal)
        assertTrue(light.occlusion.quality.ordinal <= full.occlusion.quality.ordinal && light.occlusion.upsampling.ordinal < full.occlusion.upsampling.ordinal)
        assertEquals(ShadowFilter.PCF, light.shadowFilter)
        assertTrue(light.reflectionSize < full.reflectionSize && light.skyboxSize < full.skyboxSize)
        // the same light, grade, sky and camera: only the cost differs
        assertEquals(full.grade, light.grade)
        assertEquals(full.curve, light.curve)
        assertTrue(full.sky === light.sky && full.backdrop === light.backdrop)
        assertEquals(full.ev100, light.ev100, 0.0)
        assertEquals(full.vignette, light.vignette)
        assertEquals(full.occlusion.intensity, light.occlusion.intensity, 0f)
        val a = CinematicLook.look(EffectsQuality.FULL)
        val b = CinematicLook.look(EffectsQuality.LIGHT)
        assertEquals(fingerprint(a, withVolume = false), fingerprint(b, withVolume = false))
    }

    @Test
    fun `every other look is what it was - no volume, the same whatever the quality, the viewer's plain camera`() {
        for (m in PresentationMode.entries - mode) for (style in RenderStyle.entries) {
            val full = m.look(style, EffectsQuality.FULL)
            assertNull("$m has no post-process volume", full.volume)
            assertEquals("$m $style", fingerprint(full), fingerprint(m.look(style, EffectsQuality.LIGHT)))
            assertEquals("$m $style", fingerprint(full), fingerprint(m.look(style)))
        }
        assertEquals(16f, FilamentModelRenderer.PLAIN_APERTURE, 0f)
        assertEquals(1f / 125f, FilamentModelRenderer.PLAIN_SHUTTER, 0f)
        assertEquals(100f, FilamentModelRenderer.PLAIN_ISO, 0f)
    }

    @Test
    fun `the effects quality is a remembered view setting`() {
        assertEquals(EffectsQuality.FULL, ViewerState().effects)
        val s = ViewerState().withPresentation(mode).select("x")
        val light = s.withEffects(EffectsQuality.LIGHT)
        assertEquals(EffectsQuality.LIGHT, light.effects)
        assertEquals(s.copy(effects = EffectsQuality.LIGHT), light)
        assertEquals(EffectsQuality.FULL, StartEffects.of(null, lowRamDevice = false))
        assertEquals(EffectsQuality.LIGHT, StartEffects.of(null, lowRamDevice = true))
        assertEquals(EffectsQuality.LIGHT, StartEffects.of("LIGHT", lowRamDevice = false))
        assertEquals("the owner's choice wins over the device's class", EffectsQuality.FULL, StartEffects.of("FULL", lowRamDevice = true))
        assertEquals(EffectsQuality.FULL, StartEffects.of("ULTRA", lowRamDevice = false))
        assertEquals(mode, StartLook.of("CINEMATIC"))
    }

    private fun fingerprint(l: PresentationLook, withVolume: Boolean = true): String = listOf(
        l.background.toList(), l.sunLux, l.ambientIntensity, l.shadows, l.ambientOcclusion, l.fxaa, l.edgeInk.toList(), l.selectedEdgeInk.toList(),
        l.grid.toList(), l.surfaceDepthOffset, l.glassShadows, l.sunColor.toList(), l.sunDirection.toList(), l.ambientTint.toList(), l.ground?.toList(),
        l.harmonics().toList(), if (withVolume) l.volume else null,
    ).toString()
}
