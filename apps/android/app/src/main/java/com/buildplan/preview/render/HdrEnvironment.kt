package com.buildplan.preview.render

import com.buildplan.preview.presentation.EffectLevel
import com.buildplan.preview.presentation.FilmCurve
import com.buildplan.preview.presentation.HalfFloat
import com.buildplan.preview.presentation.PostProcessVolume
import com.buildplan.preview.presentation.ShadowFilter
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The Filament side of a post-process volume (`presentation.PostProcessVolume`): the sky's reflection cubemap and
 * skybox (float16 textures computed from `ProceduralSky`, no image file), the indirect light made of the sky's
 * harmonics and reflections, the skybox with the sun's disc, and the volume's colour grading.
 *
 * Built the first time a look with a volume is shown — never for a session that does not use one — and kept by
 * the one renderer that owns the engine until it is destroyed with it (or replaced, when the owner changes the
 * effects' quality). Every older look keeps the renderer's own skybox, harmonics and grading untouched.
 */
class HdrEnvironment private constructor(
    val volume: PostProcessVolume,
    private val reflections: Texture,
    private val skyTexture: Texture,
    val skybox: Skybox,
    val indirectLight: IndirectLight,
    val colorGrading: ColorGrading,
) {
    /** The view's options for this volume (all plain Filament option objects, set on look change). */
    fun bloomOptions(): View.BloomOptions = View.BloomOptions().apply {
        val b = volume.bloom
        enabled = true
        strength = b.strength
        resolution = b.resolution
        levels = b.levels
        threshold = b.threshold
        highlight = b.highlight
        quality = b.quality.filament()
        lensFlare = b.lensFlare
        blendMode = View.BloomOptions.BlendMode.ADD
    }

    fun vignetteOptions(): View.VignetteOptions = View.VignetteOptions().apply {
        val v = volume.vignette
        enabled = true
        midPoint = v.midPoint
        roundness = v.roundness
        feather = v.feather
        color = v.color.copyOf()
    }

    fun occlusionOptions(): View.AmbientOcclusionOptions = View.AmbientOcclusionOptions().apply {
        val o = volume.occlusion
        enabled = true
        intensity = o.intensity
        radius = o.radius
        power = o.power
        resolution = o.resolution
        quality = o.quality.filament()
        upsampling = o.upsampling.filament()
    }

    fun shadowType(): View.ShadowType = when (volume.shadowFilter) {
        ShadowFilter.PCF -> View.ShadowType.PCF
        ShadowFilter.DPCF -> View.ShadowType.DPCF
        ShadowFilter.PCSS -> View.ShadowType.PCSS
    }

    fun softShadowOptions(): View.SoftShadowOptions = View.SoftShadowOptions().apply { penumbraScale = volume.penumbraScale }

    fun destroy(engine: Engine) {
        engine.destroySkybox(skybox)
        engine.destroyIndirectLight(indirectLight)
        engine.destroyTexture(reflections)
        engine.destroyTexture(skyTexture)
        engine.destroyColorGrading(colorGrading)
    }

    companion object {
        /** Compute the sky and upload it; [intensity] is the look's IBL intensity. A few tens of milliseconds, once. */
        fun build(engine: Engine, volume: PostProcessVolume, intensity: Float): HdrEnvironment {
            val sky = volume.sky
            val sh = sky.harmonics()
            val reflections = cubemap(engine, volume.reflectionSize, sky.cubemap(volume.reflectionSize, volume.reflectionLevels, 1f, sh))
            val skyTexture = cubemap(engine, volume.skyboxSize, volume.backdrop.cubemap(volume.skyboxSize, 1, volume.skyDisplayGain))
            val light = IndirectLight.Builder()
                .reflections(reflections)
                .irradiance(3, sh)
                .intensity(intensity)
                .build(engine)
            val skybox = Skybox.Builder().environment(skyTexture).showSun(true).build(engine)
            return HdrEnvironment(volume, reflections, skyTexture, skybox, light, grading(engine, volume))
        }

        private fun grading(engine: Engine, volume: PostProcessVolume): ColorGrading {
            val g = volume.grade
            val curve = when (volume.curve) {
                FilmCurve.ACES_LEGACY -> ToneMapper.ACESLegacy()
                FilmCurve.FILMIC -> ToneMapper.Filmic()
                FilmCurve.AGX -> ToneMapper.Agx()
                FilmCurve.AGX_PUNCHY -> ToneMapper.Agx(ToneMapper.Agx.AgxLook.PUNCHY)
            }
            return ColorGrading.Builder()
                .quality(ColorGrading.QualityLevel.MEDIUM)
                .toneMapper(curve)
                .exposure(g.exposureEv)
                .contrast(g.contrast)
                .vibrance(g.vibrance)
                .saturation(g.saturation)
                .whiteBalance(g.temperature, g.tint)
                .shadowsMidtonesHighlights(g.shadows, g.midtones, g.highlights, g.tonalRanges)
                .gamutMapping(g.gamutMapping)
                .build(engine)
        }

        /** A float16 RGBA cubemap from `ProceduralSky.cubemap` levels (faces +x … −z, rows top first, as cmgen writes them). */
        private fun cubemap(engine: Engine, size: Int, levels: List<FloatArray>): Texture {
            val texture = Texture.Builder()
                .width(size)
                .height(size)
                .levels(levels.size)
                .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
                .format(Texture.InternalFormat.RGBA16F)
                .build(engine)
            for ((level, data) in levels.withIndex()) {
                val side = size shr level
                val buffer = ByteBuffer.allocateDirect(data.size * 2).order(ByteOrder.nativeOrder())
                val shorts = buffer.asShortBuffer()
                for (v in data) shorts.put(HalfFloat.of(v))
                buffer.rewind()
                val descriptor = Texture.PixelBufferDescriptor(buffer, Texture.Format.RGBA, Texture.Type.HALF)
                // a cubemap's faces are its depth: z offset 0, six faces
                texture.setImage(engine, level, 0, 0, 0, side, side, 6, descriptor)
            }
            return texture
        }

        private fun EffectLevel.filament(): View.QualityLevel = when (this) {
            EffectLevel.LOW -> View.QualityLevel.LOW
            EffectLevel.MEDIUM -> View.QualityLevel.MEDIUM
            EffectLevel.HIGH -> View.QualityLevel.HIGH
        }
    }
}
