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
    /** The sky box's cube; the island's height fog takes its colour from it. */
    val skyTexture: Texture,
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
        /** Compute the sky and upload it; [intensity] is the look's IBL intensity. The sky itself comes from [SkyLight], computed off this thread. */
        fun build(engine: Engine, volume: PostProcessVolume, intensity: Float): HdrEnvironment {
            val ambient = SkyLight.of(volume)
            val sh = ambient.harmonics
            val reflections = cubemap(engine, volume.reflectionSize, ambient.reflections)
            val skyTexture = cubemap(engine, volume.skyboxSize, BackdropPixels.of(volume))
            val light = IndirectLight.Builder()
                .reflections(reflections)
                .irradiance(3, sh)
                .intensity(intensity)
                .build(engine)
            val skybox = Skybox.Builder().environment(skyTexture).showSun(volume.showSun).build(engine)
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
                uploadCubemapLevel(level, side, data) { y, height, pixels ->
                    val descriptor = Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.HALF)
                    texture.setImage(engine, level, 0, y, 0, side, height, 6, descriptor)
                }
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

/**
 * Filament 1.75.1's Android nSetImage3D shifts the supplied height a second time for mip levels
 * above zero. A one-row region gives the same byte count on both sides of JNI. Pack the matching
 * row of each face together, preserving the prefiltered pixels and the cubemap face order.
 */
internal fun uploadCubemapLevel(
    level: Int, side: Int, rgba: FloatArray, upload: (Int, Int, ByteBuffer) -> Unit,
) {
    val componentsPerRow = side * 4
    require(rgba.size == 6 * side * componentsPerRow)
    val pixels = ByteBuffer.allocateDirect(rgba.size * 2).order(ByteOrder.nativeOrder())
    val halves = pixels.asShortBuffer()
    val height = if (level == 0) side else 1
    val batchSize = 6 * componentsPerRow * height * 2
    for (y in 0 until side step height) {
        for (face in 0 until 6) {
            val start = (face * side + y) * componentsPerRow
            for (i in start until start + height * componentsPerRow) halves.put(HalfFloat.of(rgba[i]))
        }
        // Each pending upload keeps its own slice of the direct buffer until the driver consumes it.
        val offset = y / height * batchSize
        pixels.limit(offset + batchSize).position(offset)
        upload(y, height, pixels.slice().order(ByteOrder.nativeOrder()))
    }
}

/** The ambient light of one sky: its harmonics and reflections, computed once and shared with the loading worker. */
internal class SkyLight private constructor(
    private val sky: com.buildplan.preview.presentation.ProceduralSky,
    private val size: Int,
    private val levels: Int,
    val harmonics: FloatArray,
    val reflections: List<FloatArray>,
) {
    companion object {
        @Volatile private var last: SkyLight? = null

        fun of(volume: PostProcessVolume): SkyLight {
            last?.let { if (it.sky === volume.sky && it.size == volume.reflectionSize && it.levels == volume.reflectionLevels) return it }
            val sh = volume.sky.harmonics()
            return SkyLight(volume.sky, volume.reflectionSize, volume.reflectionLevels, sh,
                volume.sky.cubemap(volume.reflectionSize, volume.reflectionLevels, 1f, sh)).also { last = it }
        }
    }
}

/** A single immutable panorama shared with the loading worker. A clock tick changes only light uniforms. */
internal object BackdropPixels {
    private class Entry(val key: PostProcessVolume, val pixels: List<FloatArray>)
    @Volatile private var entry: Entry? = null

    fun of(volume: PostProcessVolume): List<FloatArray> {
        entry?.let { last ->
            if (last.key.backdrop === volume.backdrop && last.key.skyboxSize == volume.skyboxSize &&
                last.key.skyDisplayGain == volume.skyDisplayGain) return last.pixels
        }
        val pixels = volume.backdrop.cubemap(volume.skyboxSize, 1, volume.skyDisplayGain)
        entry = Entry(volume, pixels)
        return pixels
    }
}
