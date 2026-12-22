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
    }

    companion object {
        /** Compute the sky and upload it; [intensity] is the look's IBL intensity. The sky itself comes from [SkyLight], computed off this thread. */
        fun build(engine: Engine, volume: PostProcessVolume, intensity: Float): HdrEnvironment {
            val ambient = SkyLight.of(volume)
            val sh = ambient.harmonics
            val reflections = cubemap(engine, volume.reflectionSize, ambient.reflections)
            val skyTexture = cubemap(engine, volume.skyboxSize, listOf(BackdropPixels.of(volume)))
            val light = IndirectLight.Builder()
                .reflections(reflections)
                .irradiance(3, sh)
                .intensity(intensity)
                .build(engine)
            val skybox = Skybox.Builder().environment(skyTexture).showSun(volume.showSun).build(engine)
            return HdrEnvironment(volume, reflections, skyTexture, skybox, light)
        }

        /** The film curve and the grade: the same for every hour and weather, so the renderer keeps one for them all. */
        fun grading(engine: Engine, volume: PostProcessVolume): ColorGrading {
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
        private fun cubemap(engine: Engine, size: Int, levels: List<ByteBuffer>): Texture {
            val texture = Texture.Builder()
                .width(size)
                .height(size)
                .levels(levels.size)
                .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
                .format(Texture.InternalFormat.RGBA16F)
                .build(engine)
            for ((level, data) in levels.withIndex()) {
                val side = size shr level
                uploadPacked(level, side, data.duplicate().order(ByteOrder.nativeOrder())) { y, height, pixels ->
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
) = uploadPacked(level, side, packCubemapLevel(level, side, rgba), upload)

/** The half floats of one level in the order they are uploaded in: about two million of them for a sky, so on a worker. */
internal fun packCubemapLevel(level: Int, side: Int, rgba: FloatArray): ByteBuffer {
    val componentsPerRow = side * 4
    require(rgba.size == 6 * side * componentsPerRow)
    val pixels = ByteBuffer.allocateDirect(rgba.size * 2).order(ByteOrder.nativeOrder())
    val halves = pixels.asShortBuffer()
    val height = if (level == 0) side else 1
    for (y in 0 until side step height) {
        for (face in 0 until 6) {
            val start = (face * side + y) * componentsPerRow
            for (i in start until start + height * componentsPerRow) halves.put(HalfFloat.of(rgba[i]))
        }
    }
    return pixels
}

private fun uploadPacked(level: Int, side: Int, pixels: ByteBuffer, upload: (Int, Int, ByteBuffer) -> Unit) {
    val height = if (level == 0) side else 1
    val batchSize = 6 * side * 4 * height * 2
    for (y in 0 until side step height) {
        // Each pending upload keeps its own slice of the direct buffer until the driver consumes it.
        val offset = y / height * batchSize
        pixels.limit(offset + batchSize).position(offset)
        upload(y, height, pixels.slice().order(ByteOrder.nativeOrder()))
    }
}

/** The last few results by key, newest last; safe for the worker that computes ahead and the UI thread that uploads. */
private class Recent<K, V>(private val size: Int) {
    private val entries = LinkedHashMap<K, V>()
    fun getOrMake(key: K, make: () -> V): V {
        synchronized(entries) { entries.remove(key)?.let { entries[key] = it; return it } }
        val made = make()
        synchronized(entries) {
            entries[key] = made
            while (entries.size > size) entries.remove(entries.keys.first())
        }
        return made
    }
}

/** The skies kept ready: a day turned round the dial passes three, and goes back through them. */
private const val SKIES_KEPT = 4

/** The ambient light of one sky: its harmonics and packed reflections, computed once and shared with the worker. */
internal class SkyLight private constructor(val harmonics: FloatArray, val reflections: List<ByteBuffer>) {
    private data class Key(val sky: com.buildplan.preview.presentation.ProceduralSky, val size: Int, val levels: Int)

    companion object {
        private val recent = Recent<Key, SkyLight>(SKIES_KEPT)

        fun of(volume: PostProcessVolume): SkyLight =
            recent.getOrMake(Key(volume.sky, volume.reflectionSize, volume.reflectionLevels)) {
                val sh = volume.sky.harmonics()
                val levels = volume.sky.cubemap(volume.reflectionSize, volume.reflectionLevels, 1f, sh)
                SkyLight(sh, levels.mapIndexed { level, data -> packCubemapLevel(level, volume.reflectionSize shr level, data) })
            }
    }
}

/** The packed panorama shared with the loading worker. A clock tick changes only light uniforms. */
internal object BackdropPixels {
    private data class Key(val sky: com.buildplan.preview.presentation.ProceduralSky, val size: Int, val gain: Float)
    private val recent = Recent<Key, ByteBuffer>(SKIES_KEPT)

    fun of(volume: PostProcessVolume): ByteBuffer =
        recent.getOrMake(Key(volume.backdrop, volume.skyboxSize, volume.skyDisplayGain)) {
            packCubemapLevel(0, volume.skyboxSize, volume.backdrop.cubemap(volume.skyboxSize, 1, volume.skyDisplayGain).single())
        }
}
