package com.buildplan.preview.presentation

/**
 * How much of the CINEMATIC look's post-processing a phone pays for. FULL is tuned for a mid-range phone; LIGHT
 * is the fallback the owner can choose (and a low-RAM phone starts with): half-resolution bloom, cheaper occlusion,
 * hard-edged shadow filtering, no contact cone tracing. Only CINEMATIC reads it — every other look is the same in both.
 */
enum class EffectsQuality { FULL, LIGHT }

/** The tone curve a volume draws with. Every look before CINEMATIC draws with ACES (legacy), named in the renderer. */
enum class FilmCurve { ACES_LEGACY, FILMIC, AGX, AGX_PUNCHY }

/** How the sun's shadow is filtered: Filament's `View.ShadowType` without Filament (PCF is every older look's). */
enum class ShadowFilter { PCF, DPCF, PCSS }

/** Filament's `View.QualityLevel`, without Filament. */
enum class EffectLevel { LOW, MEDIUM, HIGH }

/**
 * The colour grade, applied in the tone mapper's LUT (so per pixel it costs one lookup whatever is set here). The
 * fields are Filament's `ColorGrading.Builder` parameters, in its units.
 */
data class ColorGrade(
    /** Exposure compensation, EV, on top of the camera's. */
    val exposureEv: Float,
    /** 1 = none, in [0, 2]. */
    val contrast: Float,
    /** 1 = none: saturation that spares colours already saturated. */
    val vibrance: Float,
    /** 1 = none. */
    val saturation: Float,
    /** White balance in [−1, 1]: temperature (positive warms the picture — measured off-device, see the ADR) and tint. */
    val temperature: Float,
    val tint: Float,
    /** Shadows / midtones / highlights: rgb multipliers and a weight each, and the tonal ranges (shadow start/end, highlight start/end). */
    val shadows: FloatArray,
    val midtones: FloatArray,
    val highlights: FloatArray,
    val tonalRanges: FloatArray,
    /** Gamut mapping in the LUT: saturated light kept in gamut by hue rather than clipped. */
    val gamutMapping: Boolean,
)

/** Bloom: only light above diffuse white (a pre-exposed value over 1 when [threshold]) spreads. */
data class BloomSettings(
    val strength: Float,
    /** The bloom chain's base height in pixels (Filament's `resolution`); half of it is half the cost. */
    val resolution: Int,
    val levels: Int,
    val threshold: Boolean,
    /** The cap on a highlight's contribution, so one sun-lit pane cannot flood the frame. */
    val highlight: Float,
    val quality: EffectLevel,
    val lensFlare: Boolean,
)

/** The vignette, Filament's `VignetteOptions`: [midPoint] high keeps it in the corners. */
data class VignetteSettings(val midPoint: Float, val roundness: Float, val feather: Float, val color: FloatArray)

/**
 * Ambient occlusion with its cost knobs. (Screen-space cone tracing of the sun was tried and left out: at a phone's
 * sample count it mottles the tiles' relief — see the ADR.)
 */
data class OcclusionSettings(
    val intensity: Float,
    val radius: Float,
    val power: Float,
    val quality: EffectLevel,
    val upsampling: EffectLevel,
    /** Of the view's resolution: 0.5 is Filament's default and every older look's. */
    val resolution: Float,
)

/**
 * A post-process "volume" over the whole view, in plain numbers: the tone curve and grade, bloom, vignette,
 * occlusion, the sun's shadow filtering, the sun's halo in the sky and the sky itself. A [PresentationLook] without
 * one (every look before CINEMATIC) is drawn exactly as before; with one, the renderer swaps in this volume's
 * environment and post-processing and gives the old ones back when the look changes.
 */
data class PostProcessVolume(
    val curve: FilmCurve,
    /** The camera, as a photographer sets it: f-stop, shutter seconds, ISO (EV100 = log2(N²/t) − log2(S/100)). */
    val aperture: Float,
    val shutterSeconds: Float,
    val iso: Float,
    val grade: ColorGrade,
    val bloom: BloomSettings,
    val vignette: VignetteSettings,
    val occlusion: OcclusionSettings,
    val shadowFilter: ShadowFilter,
    /** For DPCF / PCSS: how wide the penumbra is against the sun's angular size (1 = Filament's default). */
    val penumbraScale: Float,
    /** The sun's halo drawn in the skybox round its disc (Filament's sun halo size and falloff). */
    val sunHaloSize: Float,
    val sunHaloFalloff: Float,
    val sky: ProceduralSky,
    /** The sky drawn behind the house: [sky] with a paler, slower ground haze (only the skybox's texture). */
    val backdrop: ProceduralSky,
    /** How much brighter the backdrop is drawn than the light the sky gives (the skybox has a texture of its own). */
    val skyDisplayGain: Float,
    /** The reflection cubemap's face, texels, and its mip levels (the last is 8 × 8). */
    val reflectionSize: Int,
    val reflectionLevels: Int,
    /** The skybox's face, texels (one level: the sky is smooth and the disc is drawn by the engine). */
    val skyboxSize: Int,
    val showSun: Boolean = true,
) {
    /** EV100 of the camera. */
    val ev100: Double get() = kotlin.math.log2(aperture.toDouble() * aperture / shutterSeconds) - kotlin.math.log2(iso / 100.0)
}

/**
 * CINEMATIC (OWNER: "styl graficzny wykorzystujący HDR … jakiś post-process volume"): the house as built — the
 * model's own finishes, the REALISTIC surfaces, tiles, glass and boards unchanged — under a light that earns a
 * high dynamic range: a warm, lower sun from the same quarter as REALISTIC's, a procedurally computed clear sky as
 * the ambient light, the reflections and the background, and a film-like post-process over the whole view.
 * Presentation values only; none of them is a fact about a building.
 */
object CinematicLook {

    /** The sun: from REALISTIC's quarter, about 31° up (longer, warmer shadows), a warm 5000 K-ish white. */
    val SUN_DIRECTION = floatArrayOf(0.58f, -0.52f, -0.62f)
    val SUN_COLOR = floatArrayOf(1.0f, 0.89f, 0.74f)
    const val SUN_LUX = 110_000f
    private val DUSK_SUN = floatArrayOf(1f, 0.55f, 0.30f)

    /**
     * The sky (relative linear radiance; [IBL_INTENSITY] makes it light): a clear blue zenith, a pale haze at the
     * horizon, a warm neutral plot below it, a warm glow round the sun. Linear values, chosen so the fill is cool
     * (blue over red about 1.6 from above) without turning the model's own greys and darks blue.
     */
    val SKY = ProceduralSky(
        sunDirection = SUN_DIRECTION,
        zenith = floatArrayOf(0.34f, 0.44f, 0.62f),
        horizon = floatArrayOf(0.82f, 0.88f, 0.95f),
        // Below: the sunlit cloud sea, a cool bounce rather than the brown of a field (1412).
        ground = floatArrayOf(0.28f, 0.3f, 0.34f),
        glow = floatArrayOf(1.0f, 0.80f, 0.56f),
        halo = floatArrayOf(3.0f, 2.5f, 1.8f),
    )

    /**
     * The backdrop (seen, never lit by): a deeper, clearer blue overhead than the light's, so the sky reads blue
     * through the film curve's shoulder. Below the horizon lies the far cloud sea seen through air (1412): a pale,
     * luminous blue a little below the horizon's, never grey. The island's height fog takes its colour from here, so
     * the modelled deck runs into it without a seam.
     */
    val BACKDROP = ProceduralSky(
        sunDirection = SUN_DIRECTION,
        zenith = floatArrayOf(0.025f, 0.15f, 0.62f),
        horizon = floatArrayOf(0.32f, 0.6f, 1.08f),
        ground = floatArrayOf(0.34f, 0.54f, 0.95f),
        glow = SKY.glow,
        halo = SKY.halo,
        groundFalloff = 2.0f,
    )

    /** What one unit of the sky's radiance is in the scene's light (Filament's IBL intensity). */
    const val IBL_INTENSITY = 18_000f

    /** The sky behind the house, brighter than the light it gives (the skybox has a texture of its own). */
    const val SKY_DISPLAY_GAIN = 1.9f

    /** The volume at a quality. */
    fun volume(quality: EffectsQuality): PostProcessVolume = if (quality == EffectsQuality.FULL) FULL else LIGHT

    /**
     * 1412 (OWNER: daytime colour like the blue reference): a clear, saturated day. Barely any warm white balance, so
     * the sky stays blue rather than greyed towards the sun; more vibrance for the sky and the leaves; cool blue-grey
     * shade and only a breath of warmth in the highlights, so the cloud tops read white.
     */
    val GRADE = ColorGrade(
        exposureEv = 1.0f,
        contrast = 1.1f,
        vibrance = 1.2f,
        saturation = 1.06f,
        temperature = 0.01f,
        tint = 0f,
        // cool shade, warm light: the painter's split, gently
        shadows = floatArrayOf(0.95f, 1.0f, 1.07f, 0f),
        midtones = floatArrayOf(1f, 1f, 1f, 0f),
        highlights = floatArrayOf(1.025f, 1.0f, 0.975f, 0f),
        tonalRanges = floatArrayOf(0.0f, 0.333f, 0.55f, 1.0f),
        gamutMapping = true,
    )

    val FULL = PostProcessVolume(
        curve = FilmCurve.AGX_PUNCHY,
        // "sunny 16": f/16, 1/125 s, ISO 100 — the camera every look already has (EV100 ≈ 15)
        aperture = 16f,
        shutterSeconds = 1f / 125f,
        iso = 100f,
        grade = GRADE,
        bloom = BloomSettings(strength = 0.14f, resolution = 360, levels = 6, threshold = true, highlight = 60f, quality = EffectLevel.MEDIUM, lensFlare = false),
        vignette = VignetteSettings(midPoint = 0.75f, roundness = 0.55f, feather = 0.65f, color = floatArrayOf(0.02f, 0.016f, 0.012f, 1f)),
        occlusion = OcclusionSettings(intensity = 0.85f, radius = 0.55f, power = 1.1f, quality = EffectLevel.LOW, upsampling = EffectLevel.HIGH, resolution = 0.5f),
        // Filament 1.75 quietly runs PCSS for DPCF: a 2048² half-float moment map with a chain of blurs, more texels than
        // the screen itself, every frame. PCF is one depth-only pass, and its few centimetres are nearer the real sun (1414).
        shadowFilter = ShadowFilter.PCF,
        // the engine's sun is 1.2° in radius, about four times the real one: a quarter keeps a pergola's slats in its shadow
        penumbraScale = 0.25f,
        sunHaloSize = 7f,
        sunHaloFalloff = 60f,
        sky = SKY,
        backdrop = BACKDROP,
        skyDisplayGain = SKY_DISPLAY_GAIN,
        reflectionSize = 128,
        reflectionLevels = 5,
        skyboxSize = 256,
    )

    /** The fallback: half the bloom's resolution, a level less, LOW occlusion, plain PCF shadows, half-size sky textures. */
    val LIGHT = FULL.copy(
        bloom = FULL.bloom.copy(resolution = 180, levels = 5, quality = EffectLevel.LOW),
        occlusion = FULL.occlusion.copy(quality = EffectLevel.LOW, upsampling = EffectLevel.MEDIUM),
        shadowFilter = ShadowFilter.PCF,
        reflectionSize = 64,
        reflectionLevels = 4,
        skyboxSize = 128,
    )

    /**
     * The look's light and ground. The ambient light is the sky's own (its harmonics and reflections), so
     * [PresentationLook.ambientTint] is unused here; [PresentationLook.background] is the horizon's haze — what a
     * pane's glancing sheen shows (`translucent.mat`) — and the occlusion fields mirror FULL's for the code that
     * reads a look without its volume.
     */
    // A stable sky identity matters: Filament compares volumes when deciding whether
    // to upload a new cubemap. Opening a menu or changing selection must not rebuild it.
    private val twilight = ProceduralSky(
        SUN_DIRECTION, floatArrayOf(0.10f, 0.18f, 0.36f), floatArrayOf(1.0f, 0.58f, 0.36f),
        floatArrayOf(0.12f, 0.20f, 0.32f), SKY.glow, SKY.halo, groundFalloff = 3.2f,
    )
    private val moon = ProceduralSky(
        SUN_DIRECTION, floatArrayOf(0.04f, 0.09f, 0.22f), floatArrayOf(0.23f, 0.38f, 0.62f),
        floatArrayOf(0.05f, 0.10f, 0.18f), FloatArray(3), FloatArray(3),
    )
    private val overcast = ProceduralSky(
        SUN_DIRECTION, floatArrayOf(0.25f, 0.36f, 0.47f), floatArrayOf(0.63f, 0.69f, 0.75f),
        floatArrayOf(0.22f, 0.30f, 0.38f), FloatArray(3), FloatArray(3), groundFalloff = 2.5f,
    )

    // What wet things mirror while it rains out of a covered sky and no snow lies on them: the same grey day, but with its cloud lit through and a paler band low
    // down. Only the light comes from here; the sky that is seen stays [overcast].
    private val rainy = ProceduralSky(
        SUN_DIRECTION, floatArrayOf(0.44f, 0.53f, 0.63f), floatArrayOf(1.50f, 1.58f, 1.66f),
        floatArrayOf(0.22f, 0.30f, 0.38f), floatArrayOf(1.05f, 1.08f, 1.10f), FloatArray(3), groundFalloff = 2.5f,
    )

    // In clock mode the single live directional light owns the disc and the halo.
    // A fixed bright patch baked into the cubemap would otherwise leave a second sun.
    private fun diffuse(sky: ProceduralSky) = ProceduralSky(
        SUN_DIRECTION, sky.zenith, sky.horizon, sky.ground, FloatArray(3), FloatArray(3), sky.groundFalloff,
    )
    private val dayFill = diffuse(SKY)
    private val daySky = diffuse(BACKDROP)
    private val duskSky = diffuse(twilight)

    fun look(quality: EffectsQuality, weather: HouseWeather = HouseWeather()): PresentationLook {
        val base = volume(quality)
        val night = weather.phase == SunPhase.NIGHT
        val dusk = weather.phase == SunPhase.DUSK
        val cloudy = weather.dull
        val clock = weather.clock
        val sky = when {
            night -> moon
            cloudy -> overcast
            clock != null -> if (dusk) duskSky else daySky
            dusk -> duskSky
            else -> BACKDROP
        }
        val v = if (sky === BACKDROP) base else base.copy(
            backdrop = sky,
            sky = when {
                !night && cloudy && weather.falls == Falling.RAIN && !weather.snowLies -> rainy
                night || cloudy -> sky
                clock != null || dusk -> if (dusk) duskSky else dayFill
                else -> SKY
            },
            showSun = !cloudy && !night && (clock == null || clock.sun.altitude > 0),
        )
        // How high the day's sun stands, 0 where dusk begins and 1 once the light is plain daylight: with a clock the
        // low sun is golden and its sky dimmer, so turning the hours runs into dusk instead of stepping there.
        val high = if (clock == null || dusk || night) 1f else ((clock.sun.altitude - 6) / 16).toFloat().coerceIn(0f, 1f)
        return PresentationLook(
            background = sky.horizon.copyOf(),
            sunLux = (clock?.lux() ?: if (night) 12_000f else if (dusk) 19_000f else SUN_LUX) * through(weather),
            // A white plot throws the sky back up at the walls.
            ambientIntensity = (if (night) 10_800f else if (dusk) (if (cloudy) 7_800f else 4_900f * (1f + 0.6f * (weather.rainNow + weather.snowNow))) else IBL_INTENSITY * (0.55f + 0.45f * high)) * (if (weather.snowLies) 1.07f else 1f) * (1f + 0.10f * (weather.clouds.takeIf { !cloudy } ?: 0f)),
            shadows = clock == null || clock.source != null,
            ambientOcclusion = AmbientOcclusion(v.occlusion.intensity, v.occlusion.radius, v.occlusion.power),
            fxaa = true,
            edgeInk = floatArrayOf(0f, 0f, 0f, 0f),
            selectedEdgeInk = PresentationLook.premultiplied(0.13f, 0.42f, 0.95f, 1.0f),
            grid = PresentationLook.premultiplied(0.16f, 0.20f, 0.12f, 0.16f),
            surfaceDepthOffset = 0f,
            glassShadows = false,
            sunColor = when {
                night || clock?.moonlight == true -> floatArrayOf(0.40f, 0.62f, 1f)
                cloudy -> floatArrayOf(0.78f, 0.87f, 1f)
                dusk -> DUSK_SUN
                else -> FloatArray(3) { DUSK_SUN[it] + (SUN_COLOR[it] - DUSK_SUN[it]) * high }
            },
            sunDirection = clock?.source?.rays() ?: if (night || dusk) floatArrayOf(0.52f, -0.23f, -0.82f) else SUN_DIRECTION,
            // The snow is a body of its own over it (`SnowCover`); what shows through is a winter lawn.
            ground = HouseLooks.linear(when {
                weather.snowLies -> 0x64764f
                weather.falls == Falling.RAIN -> if (cloudy) 0x476853 else 0x5a7a56
                else -> 0x6f8a5a
            }),
            volume = v,
        )
    }

    /** How much of the sun or the moon comes through: the clouds take most of it, and what falls some of the rest. */
    private fun through(w: HouseWeather): Float {
        val falling = if (w.falls == Falling.NOTHING) 0f else w.fall
        return if (w.dull) 0.34f * (if (falling > 0f) 1f - 0.3f * (falling - HouseWeather.USUAL_FALL) else 1f)
        else (1f - 0.14f * w.clouds) * (1f - 0.24f * falling)
    }
}
