package com.buildplan.preview.presentation

import com.buildplan.preview.render.RenderStyle
import com.buildplan.preview.render.Selection
import com.buildplan.preview.render.SurfaceAppearance
import com.buildplan.preview.scene.BundleMaterial
import com.buildplan.preview.scene.BundleStyling
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.abs

/** No finish pattern: the `technical` material exactly as before stage G. */
private val NO_PATTERN = floatArrayOf(0f, 0f, 0f, 0f)

/** v3.55.9: a drawn deck board, the width the laid boards have (TERRACE_COVER_DEFAULT, a display assumption). */
const val DECK_BOARD_M = 0.26f

/** v3.55.9: FAIRYTALE's modules are this much chunkier, and its joints this much deeper. */
const val FAIRYTALE_MODULE = 1.7f
const val FAIRYTALE_JOINT = 1.4f

/** v3.55.9: FAIRYTALE's warm rim of light and its painted mottling (see `materials/technical.mat`). */
const val FAIRYTALE_RIM = 1f
const val FAIRYTALE_MOTTLE = 0.07f

/**
 * What a look is for, which is how the Wygląd pane groups them: the house as
 * a home, a study of its mass, or a technical reading.
 */
enum class LookFamily { HOME, STUDY, TECHNICAL }

/**
 * The presentations (looks) the owner compares on one model.
 *
 * A mode is how the same uploaded building is drawn: material parameters,
 * light, post-processing, and which DERIVED overlays (feature edges, the roof
 * covering, the ground sheet) are in the Filament scene. It never changes,
 * hides or re-uploads the compiled geometry, never changes which semantic
 * objects are visible, and never touches the model or the bundle. Switching
 * it is a set of parameter writes, material bindings and entity adds/removes
 * over buffers uploaded once per model.
 *
 * - [MODEL] is the presentation BuildApp had before this stage, unchanged,
 *   with its own Style menu (Construction, Clay, Architectural).
 * - [CLAY] is the architectural study model: a light neutral backdrop, a
 *   restrained monochrome value ladder, sun shadows and ambient occlusion,
 *   structural feature edges, and the roof covering.
 * - [LINE] is the line study: near-uniform surfaces under a soft light, no
 *   shadows, and every feature edge carrying the form.
 * - [COZY] is the house as a home: warm plaster, terracotta, timber, a soft
 *   warm sun and sky fill, gentle occlusion, the roof tiles, a warm ground.
 * - [DUSK] is the same home palette at dusk: a low warm sun under a cool sky,
 *   long shadows, and glazing that gives off a warm light.
 * - [REALISTIC] is the house as it would stand built: the model's OWN finishes
 *   (the colour of each material the analysis assigned — render, dark render,
 *   timber, roof covering), given the surface response of real materials,
 *   dark mirror-like glazing, a full daylight sun with a blue sky fill and
 *   shadow on a lawn-coloured ground, and no lines. Where the model names no
 *   material, the look's own swatch stands in.
 * - [SUNLIGHT] is for a phone read in daylight on the plot: a strong value
 *   ladder, black contours on every edge, saturated glazing.
 * - [TECHNICAL] is the dark technical view: graphite ground, cool restrained
 *   values, light contours on every edge, openings that read as openings.
 * - [XRAY] is the see-through shell: every surface translucent, every edge
 *   inked, so interior walls, rooms, stairs and storeys read through it and
 *   the presentation grid under the house stays in view.
 * - [BLUEPRINT] is the drawing on the sheet: light lines on navy, surfaces
 *   nearly the colour of the paper so that only the lines carry the form.
 * - [CINEMATIC] is REALISTIC's house under a light that earns HDR: a warm
 *   lower sun with its disc, a sky computed in code as the ambient light, the
 *   reflections and the background, and a post-process volume over the view
 *   (`CinematicLook`: a filmic tone curve and grade, bloom, vignette, finer
 *   occlusion, soft shadows).
 *
 * Looks live in `HouseLooks.kt` (`HouseLooks` for light and ground,
 * `LookPalette` for the surfaces); MODEL, CLAY and LINE keep theirs here.
 */
enum class PresentationMode(val label: String, val description: String, val family: LookFamily) {
    MODEL("MODEL", "Current BuildApp presentation; the Style menu applies", LookFamily.HOME),
    CLAY("CLAY", "Clay study: neutral values, shadows, structural edges, roof tiles", LookFamily.STUDY),
    LINE("LINE", "Line study: flat surfaces, every architectural edge, no shadows", LookFamily.STUDY),
    COZY("COZY", "Home: warm plaster, terracotta and timber in a soft warm light", LookFamily.HOME),
    DUSK("DUSK", "The home palette at dusk: low warm sun, cool sky, lit windows", LookFamily.HOME),
    REALISTIC("REALISTIC", "The house as built: the model's own finishes as real materials, mirror glass, daylight and sky", LookFamily.HOME),
    /** v3.55.2 (stage G): REALISTIC with each finish drawn — boards, render grain, brick courses, deck boards, tiles. */
    DETAILED("DETAILED", "The house as built, its finishes drawn: timber boards, render, decking and roof tiles", LookFamily.HOME),
    /**
     * v3.55.9 (OWNER: "dodatkowy styl wizualny baśniowy, stylizowany"): the same house told as a storybook — its own
     * finishes repainted in rich storybook colours, a golden sun with lilac shade, a painted gradient and mottling, a
     * warm rim of light, soft outlines and chunky boards. Presentation only; the geometry is the model's.
     */
    FAIRYTALE("FAIRYTALE", "A storybook house: its own finishes in rich painted colours, golden light, lilac shade, soft outlines", LookFamily.HOME),
    /**
     * OWNER: "daj jakiś styl graficzny wykorzystujący HDR … jakiś post-process volume". REALISTIC's surfaces (the
     * model's own finishes, tiles, boards, glass) under an HDR light rig and a filmic post-process (`CinematicLook`).
     * Only light and post-processing differ from REALISTIC; the geometry and the entities are the same.
     */
    CINEMATIC("CINEMATIC", "The house as built in a cinematic HDR light: low warm sun, computed sky, filmic grade, bloom", LookFamily.HOME),
    SUNLIGHT("SUNLIGHT", "Daylight on site: strong value ladder, black contours", LookFamily.STUDY),
    TECHNICAL("TECHNICAL", "Dark technical view: cool values, light contours, legible openings", LookFamily.TECHNICAL),
    XRAY("XRAY", "See-through shell: every edge, rooms and storeys read through", LookFamily.TECHNICAL),
    BLUEPRINT("BLUEPRINT", "Blueprint: light lines on navy, surfaces nearly vanish", LookFamily.TECHNICAL),
    ;

    /** The edge tiers this mode inks. */
    val edgeTiers: Set<EdgeTier>
        get() = when (this) {
            MODEL, DUSK, REALISTIC, DETAILED, CINEMATIC -> emptySet()
            CLAY, COZY, FAIRYTALE -> setOf(EdgeTier.STRUCTURAL)
            LINE, SUNLIGHT, TECHNICAL, XRAY, BLUEPRINT -> setOf(EdgeTier.STRUCTURAL, EdgeTier.DETAIL)
        }

    /** Whether the roof covering is drawn. Only the looks with a lit, opaque roof lay tiles. */
    val showsRoofCover: Boolean get() = this == CLAY || this == COZY || this == DUSK || this == REALISTIC || this == DETAILED || this == FAIRYTALE || this == CINEMATIC

    /**
     * Whether the chimneys smoke. v3.56.0 (OWNER: "brakuje życia"): in every home look, not only the as-built ones —
     * the house is lived in however it is drawn. The studies and the technical looks stay still.
     */
    val showsSmoke: Boolean get() = family == LookFamily.HOME

    /**
     * v3.57.0: whether the scenery round the house (the base, the trees, the little people) belongs to this look: the
     * home looks, where the house is shown as a place to live. A study or a technical look shows the house alone.
     * The renderer shows it only where the look also lays a ground (MODEL, the working look, lays none).
     */
    val showsScenery: Boolean get() = family == LookFamily.HOME

    /** Whether the Style menu (MODEL's palettes) applies. */
    val usesStyle: Boolean get() = this == MODEL

    /**
     * Whether every surface is drawn on the translucent path. Only the X-ray
     * look: its opaque parts are bound to a translucent material instance
     * over the same buffers; every other look keeps the binding the part was
     * uploaded with.
     */
    val seeThrough: Boolean get() = this == XRAY

    /** The look of this mode for a given MODEL style; [effects] matters to CINEMATIC only. */
    fun look(style: RenderStyle, effects: EffectsQuality = EffectsQuality.FULL): PresentationLook = when (this) {
        MODEL -> PresentationLook.model(style)
        CLAY -> PresentationLook.CLAY
        LINE -> PresentationLook.LINE
        COZY -> HouseLooks.COZY
        DUSK -> HouseLooks.DUSK
        REALISTIC, DETAILED -> HouseLooks.REALISTIC
        FAIRYTALE -> HouseLooks.FAIRYTALE
        CINEMATIC -> CinematicLook.look(effects)
        SUNLIGHT -> HouseLooks.SUNLIGHT
        TECHNICAL -> HouseLooks.TECHNICAL
        XRAY -> HouseLooks.XRAY
        BLUEPRINT -> HouseLooks.BLUEPRINT
    }

    /**
     * The appearance of one uploaded primitive in this mode: MODEL reads the
     * style, the studies read [StudyPalette], the looks read [LookPalette].
     * The one dispatch the renderer, the evidence raster and the tests share.
     */
    fun appearanceOf(style: RenderStyle, part: ScenePart, modelMaterial: BundleMaterial?, styling: BundleStyling?): SurfaceAppearance = when (this) {
        MODEL -> style.appearanceOf(part, modelMaterial, styling)
        CLAY, LINE -> StudyPalette.appearanceOf(this, part)
        REALISTIC, DETAILED, CINEMATIC -> LookPalette.realisticOf(part.part, part.semanticGroup, modelMaterial)
        FAIRYTALE -> LookPalette.fairytaleOf(part.part, part.semanticGroup, modelMaterial)
        else -> LookPalette.appearanceOf(this, part)
    }

    /**
     * v3.55.2 (stage G): the finish pattern the opaque `technical` material draws on [part] in this mode, as
     * (kind, module m, strength, 0) — see `materials/technical.mat`. DETAILED and REALISTIC draw one, from the model's own
     * `finishClass`; every other look gets zeros (the material as it always was). The modules are the finish
     * catalogue's (`packages/model/src/modules.ts`, FINISH_CATALOG).
     */
    fun patternOf(part: ScenePart, modelMaterial: BundleMaterial?, obj: SceneObject? = null): FloatArray {
        // v3.55.3 (OWNER: the deck is a block in REALISTIC): the as-built look draws boards, decking, paving and brick
        // too; the fine render grain stays DETAILED's
        if (this != DETAILED && this != REALISTIC && this != FAIRYTALE && this != CINEMATIC) return NO_PATTERN
        val finish = modelMaterial?.finishClass ?: return NO_PATTERN
        // FAIRYTALE's render is painted by its stylize layer, not grained; CINEMATIC draws exactly REALISTIC's finishes
        if (this == FAIRYTALE && finish == "RENDER") return NO_PATTERN
        // v3.55.9: the storybook look draws every module chunkier and every joint deeper, as a model on the table
        val k = if (this == FAIRYTALE) FAIRYTALE_MODULE else 1f
        val j = if (this == FAIRYTALE) FAIRYTALE_JOINT else 1f
        val walls = part.part == GeometryPart.WALL || part.part == GeometryPart.SURFACE_REGION || part.part == GeometryPart.WALL_PANEL ||
            // 1435: a band under a flat roof and the front of a balcony lie in the wall's plane and are laid as it is; a metal edge is not
            (finish != "METAL" && finish != "STANDING_SEAM" && (part.part == GeometryPart.ROOF_TRIM || part.isFacadeBeam || part.part == GeometryPart.BALCONY && obj != null && upright(obj, part)))
        // OWNER (1434): "materiał, który naniesie także coś jak mapa normalna": whatever stands by the wall wears it too.
        val solid = part.part == GeometryPart.LINEAR_SOLID || part.part == GeometryPart.CHIMNEY || part.part == GeometryPart.PLATFORM ||
            part.part == GeometryPart.STEP_RUN || part.part == GeometryPart.BALCONY || part.part == GeometryPart.TERRACE
        val timber = finish == "TIMBER_VERTICAL" || finish == "TIMBER_HORIZONTAL"
        return when {
            // A post or a beam is one piece of wood; what is wider than a hand is clad in boards.
            part.part == GeometryPart.LINEAR_SOLID && !part.isFacadeBeam && timber && obj != null && slim(obj) -> floatArrayOf(13f, 0.1f, 0.22f * j, if (lies(obj)) 1f else 0f)
            part.part == GeometryPart.LINEAR_SOLID && timber && obj != null -> floatArrayOf(if (finish == "TIMBER_VERTICAL") 1f else 2f, 0.12f * k, 0.38f * j, 0f)
            (walls || solid) && finish == "STONE" -> floatArrayOf(11f, 0.2f * k, 0.45f * j, 0f)
            (walls || solid) && finish == "CONCRETE" -> floatArrayOf(10f, 1.05f, 0.28f * j, 0f)
            !walls && solid && finish == "BRICK" -> floatArrayOf(5f, 0.075f * k, 0.4f * j, 0f)
            // Only its relief, no grain painted on: from afar the wall is as it was.
            (walls || part.part == GeometryPart.LINEAR_SOLID || part.part == GeometryPart.CHIMNEY) && finish == "RENDER" && this != DETAILED -> floatArrayOf(12f, 0.004f, 0f, 0f)
            walls && finish == "TIMBER_VERTICAL" -> floatArrayOf(1f, 0.12f * k, 0.38f * j, 0f)
            walls && finish == "TIMBER_HORIZONTAL" -> floatArrayOf(2f, 0.14f * k, 0.38f * j, 0f)
            walls && finish == "RENDER" -> floatArrayOf(4f, 0.004f, 0f, 0f)
            walls && finish == "BRICK" -> floatArrayOf(5f, 0.075f * k, 0.4f * j, 0f)
            walls && (finish == "STANDING_SEAM" || finish == "METAL") -> floatArrayOf(7f, 0.5f, 0.25f * j, 0f)
            // v3.55.4: a covering laid as pieces — each board or slab its own tone (and a board its ribs) — and the
            // platform under it dark where it shows through the gaps, its edge a fascia
            part.part == GeometryPart.TERRACE_COVER && (finish == "DECK_BOARDS" || finish == "PAVING") ->
                TerraceCover.pitchOf(obj, part).let { pitch ->
                    // w: 2 when the pieces run along z, plus the rows' phase (v3.55.9: rows fitted to the terrace)
                    floatArrayOf(8f, pitch, if (finish == "DECK_BOARDS") 1f else 0f, (if (TerraceCover.alongZ(obj, part)) 2f else 0f) + TerraceCover.phaseOf(obj, part, pitch))
                }
            part.part == GeometryPart.TERRACE && obj?.parts?.any { it.part == GeometryPart.TERRACE_COVER } == true -> floatArrayOf(9f, 0.13f, if (finish == "DECK_BOARDS") 0.85f else 0f, 0f)
            // v3.55.9: a deck drawn (not laid) has the boards the laid deck has: 26 cm with a 2.2 cm joint
            (part.part == GeometryPart.TERRACE || part.part == GeometryPart.BALCONY) && finish == "DECK_BOARDS" -> floatArrayOf(3f, DECK_BOARD_M, 0.85f, 0f)
            // a soffit or a lining clad in timber: the boards run along it
            part.part == GeometryPart.BALCONY && (finish == "TIMBER_VERTICAL" || finish == "TIMBER_HORIZONTAL") -> floatArrayOf(3f, 0.12f * k, 0.38f * j, 0f)
            part.part == GeometryPart.TERRACE && finish == "PAVING" -> floatArrayOf(6f, 0.6f, 0.3f * j, 0f)
            else -> NO_PATTERN
        }
    }

    /** Nothing of it lies flat. */
    private fun upright(o: SceneObject, p: ScenePart): Boolean =
        p.count > 0 && (p.first / 3 until (p.first + p.count) / 3).all { abs(ModelFrame.triangleNormal(o.positions, it).y) < 0.3 }

    /** Its two smaller sides under a quarter of a metre: a post, a beam, a rail. */
    private fun slim(o: SceneObject): Boolean = o.bounds.let { listOf(it.max.x - it.min.x, it.max.y - it.min.y, it.max.z - it.min.z).sorted()[1] < 0.26 }
    private fun lies(o: SceneObject): Boolean = o.bounds.let { it.max.y - it.min.y < maxOf(it.max.x - it.min.x, it.max.z - it.min.z) }

    /**
     * v3.55.9: the storybook layer the opaque `technical` material paints over [patternOf] in this mode, as (gradient,
     * rim, mottling, height m) — see `materials/technical.mat`. FAIRYTALE only; zeros everywhere else (the material as
     * it was). [height] is the top of the model, so the painted light runs from its foot to its ridge.
     */
    fun stylizeOf(height: Float): FloatArray =
        if (this == FAIRYTALE) floatArrayOf(1f, FAIRYTALE_RIM, FAIRYTALE_MOTTLE, height.coerceAtLeast(3f)) else NO_PATTERN

    /** The roof covering's appearance in this mode (drawn only where [showsRoofCover]). */
    fun coverAppearance(roofMaterial: BundleMaterial? = null): SurfaceAppearance = when (this) {
        REALISTIC, DETAILED, CINEMATIC -> LookPalette.realisticCover(roofMaterial)
        FAIRYTALE -> LookPalette.fairytaleCover(roofMaterial)
        COZY, DUSK -> LookPalette.coverAppearance(this)
        else -> StudyPalette.coverAppearance()
    }

    /**
     * v3.58.0: the battens under the tiles, drawn with the covering and seen when the tiles lift: fresh sawn timber
     * in the home looks (repainted by the storybook in FAIRYTALE), the covering's own clay in a study look.
     */
    fun battenAppearance(): SurfaceAppearance = when (this) {
        REALISTIC, DETAILED, CINEMATIC, COZY, DUSK, FAIRYTALE -> {
            val srgb = RenderStyle.parseHexColor(BATTEN_TIMBER).let { if (this == FAIRYTALE) LookPalette.storybook(it, roofLike = false) else it }
            SurfaceAppearance(red = RenderStyle.srgbToLinear(srgb[0]), green = RenderStyle.srgbToLinear(srgb[1]), blue = RenderStyle.srgbToLinear(srgb[2]), alpha = 1f, roughness = 0.85f, metallic = 0f, reflectance = 0.3f)
        }
        else -> StudyPalette.coverAppearance()
    }

    /**
     * v3.59.0: the sheet metal that closes the covering (a verge flashing, a ridge capping): the covering's own
     * colour, a step darker and smoother — metal beside tile, one roof.
     */
    fun flashingAppearance(roofMaterial: BundleMaterial? = null): SurfaceAppearance {
        val c = coverAppearance(roofMaterial)
        return c.copy(red = c.red * FLASHING_SHADE, green = c.green * FLASHING_SHADE, blue = c.blue * FLASHING_SHADE, roughness = 0.45f, reflectance = 0.5f)
    }
}

/** v3.59.0: how much darker than the roof's own colour its sheet-metal flashings are drawn (a display assumption). */
const val FLASHING_SHADE = 0.72f

/** v3.58.0: the colour of the battens under the tiles (a display assumption: sawn softwood). */
const val BATTEN_TIMBER = "#c79a62"

/** Screen-space ambient occlusion settings; `null` on a look means off. */
data class AmbientOcclusion(val intensity: Float, val radius: Float, val power: Float)

/**
 * Everything a mode sets on the view, the lights and the overlays. Plain
 * numbers, so the choices are unit-testable and documented where they live.
 *
 * Colours marked linear are linear RGB, as Filament reads them. Every value
 * here is a PRESENTATION value, not a fact about a building.
 */
class PresentationLook(
    /** Skybox colour behind the model, linear. */
    val background: FloatArray,
    /** Sun illuminance, lux. */
    val sunLux: Float,
    /** Intensity of the spherical-harmonic ambient light. */
    val ambientIntensity: Float,
    val shadows: Boolean,
    val ambientOcclusion: AmbientOcclusion?,
    /** FXAA on top of MSAA: one-pixel lines need it; surfaces alone do not. */
    val fxaa: Boolean,
    /** The feature-edge ink, linear and PREMULTIPLIED, as transparent blending expects. */
    val edgeInk: FloatArray,
    /** The ink of the selected object's edges, linear and premultiplied. */
    val selectedEdgeInk: FloatArray,
    /**
     * The ground grid, linear RGBA as handed to the line material. MODEL keeps
     * the value the grid always had; the studies' values are premultiplied,
     * like their ink.
     */
    val grid: FloatArray,
    /**
     * How far lit surfaces are pushed behind themselves in depth so that the
     * edge drawn along them wins the depth test instead of tying with it.
     * Zero when nothing is inked.
     */
    val surfaceDepthOffset: Float,
    /** Whether glazing casts and receives shadows. MODEL keeps what it always did. */
    val glassShadows: Boolean,
    /** The sun's colour, linear RGB. Every look before the house looks keeps the viewer's original warm white. */
    val sunColor: FloatArray = SUN_COLOR,
    /** The sun's direction of travel (towards the ground), not normalised. */
    val sunDirection: FloatArray = SUN_DIRECTION,
    /**
     * A per-channel tint of the sky fill (the spherical-harmonic ambient):
     * warm for a home in the afternoon, cool for dusk. Neutral leaves the
     * harmonics exactly as the viewer always had them.
     */
    val ambientTint: FloatArray = NEUTRAL_TINT,
    /**
     * The colour of the ground sheet under the house, linear RGB, or null for
     * no sheet. The sheet is presentation, like the grid: it is derived from
     * the model's bounds, has no object id, answers no pick and catches the
     * sun's shadow so the house stands on something.
     */
    val ground: FloatArray? = null,
    /**
     * The post-process volume and the sky of a look drawn in HDR (CINEMATIC), or null: every other look, drawn
     * with the viewer's colour backdrop, harmonics, ACES (legacy) curve and no bloom or vignette, exactly as before.
     */
    val volume: PostProcessVolume? = null,
) {
    /**
     * The ambient light's nine RGB spherical-harmonic coefficients, as
     * `IndirectLight.Builder.irradiance(3, ...)` takes them: the viewer's calm
     * sky (a constant and a brighter-from-above vertical term), tinted.
     */
    fun harmonics(): FloatArray {
        val sh = FloatArray(27)
        for (c in 0 until 3) {
            sh[c] = BASE_SKY[c] * ambientTint[c]
            sh[3 + c] = BASE_SKY_FROM_ABOVE[c] * ambientTint[c]
        }
        return sh
    }

    companion object {
        /** The sun every look had before the house looks: a warm white from the front left. */
        val SUN_COLOR = floatArrayOf(1.0f, 0.96f, 0.90f)
        val SUN_DIRECTION = floatArrayOf(0.45f, -0.82f, -0.35f)
        val NEUTRAL_TINT = floatArrayOf(1f, 1f, 1f)

        /** The sky fill's constant term, slightly cool, and its vertical term: brighter from above. */
        private val BASE_SKY = floatArrayOf(0.55f, 0.58f, 0.64f)
        private val BASE_SKY_FROM_ABOVE = floatArrayOf(0.20f, 0.21f, 0.24f)

        /**
         * The ground and backdrop of MODEL: a calm mid graphite (OWNER, variant C), a step lighter than the
         * app's own ground, so the smoky glass over it reads as a material and not as a hole. This is the skybox
         * INPUT: the view's tone curve (ACES legacy, named in `FilamentModelRenderer`'s ColorGrading) draws #303740
         * as ≈ #222B36 on screen (round D, measured; the 1356 input #1E2329 rendered as #0F141A). Until APK 1355 it
         * was #12151A; only the backdrop moved — the house's light, shadows and materials are exactly as before.
         */
        val MODEL_BACKGROUND = floatArrayOf(
            RenderStyle.srgbToLinear(0x30 / 255f),
            RenderStyle.srgbToLinear(0x37 / 255f),
            RenderStyle.srgbToLinear(0x40 / 255f),
        )
        val MODEL_GRID = floatArrayOf(
            RenderStyle.srgbToLinear(0.29f),
            RenderStyle.srgbToLinear(0.33f),
            RenderStyle.srgbToLinear(0.38f),
            0.55f,
        )
        const val MODEL_SUN_LUX = 72_000f
        const val MODEL_AMBIENT = 26_000f

        /** MODEL: the pre-existing presentation, per style. Nothing inked but the selection, glass as before. */
        fun model(style: RenderStyle) = PresentationLook(
            background = MODEL_BACKGROUND,
            sunLux = MODEL_SUN_LUX,
            ambientIntensity = MODEL_AMBIENT,
            shadows = true,
            ambientOcclusion = if (style.ambientOcclusion) AmbientOcclusion(style.ambientOcclusionIntensity, 0.35f, 1.0f) else null,
            fxaa = false,
            edgeInk = floatArrayOf(0f, 0f, 0f, 0f),
            // Nothing is inked but the selection: its own edges, in the accent (round D).
            selectedEdgeInk = Selection.EDGE_INK,
            grid = MODEL_GRID,
            surfaceDepthOffset = 0f,
            glassShadows = true,
        )

        /**
         * CLAY. Backdrop, sun-to-ambient balance and occlusion radius,
         * intensity and power follow the donor viewer's clay study, which
         * was compared on a device there; occlusion stays at BuildApp's LOW
         * quality rather than the donor's HIGH, to keep the mobile cost.
         */
        val CLAY = PresentationLook(
            background = floatArrayOf(0.58f, 0.58f, 0.57f),
            sunLux = 90_000f,
            ambientIntensity = 48_000f,
            shadows = true,
            ambientOcclusion = AmbientOcclusion(intensity = 0.9f, radius = 0.45f, power = 1.2f),
            fxaa = true,
            edgeInk = premultiplied(0.05f, 0.055f, 0.06f, 0.70f),
            selectedEdgeInk = Selection.EDGE_INK,
            grid = premultiplied(0.30f, 0.30f, 0.29f, 0.35f),
            surfaceDepthOffset = 1f,
            glassShadows = false,
        )

        /**
         * LINE. A light, paper-like backdrop; a weak sun under a strong soft
         * ambient so faces read almost uniform; no shadows or occlusion; dark
         * ink on every opaque edge. The donor's line study was dark; this one
         * keeps its principle (the edges carry the form) with less contrast.
         */
        val LINE = PresentationLook(
            background = floatArrayOf(RenderStyle.srgbToLinear(0.86f), RenderStyle.srgbToLinear(0.86f), RenderStyle.srgbToLinear(0.85f)),
            sunLux = 30_000f,
            ambientIntensity = 60_000f,
            shadows = false,
            ambientOcclusion = null,
            fxaa = true,
            edgeInk = premultiplied(0.02f, 0.022f, 0.026f, 0.88f),
            selectedEdgeInk = Selection.EDGE_INK,
            grid = premultiplied(0.45f, 0.45f, 0.45f, 0.30f),
            surfaceDepthOffset = 1f,
            glassShadows = false,
        )

        fun premultiplied(r: Float, g: Float, b: Float, a: Float): FloatArray = floatArrayOf(r * a, g * a, b * a, a)
    }
}

/**
 * Surface appearances of the two study modes.
 *
 * Monochrome by intent: a value ladder over the bundle's semantic groups, so
 * main walls, roof, frames and slabs stay apart without a colour, and nothing
 * here names a building. Glazing is the one exception to opacity, and only in
 * opacity: a neutral sheet, premultiplied as Filament's transparent blending
 * expects, with no tint a source never stated.
 */
object StudyPalette {

    /** A slightly warm neutral, so the clay does not read as plastic. */
    private val WARM = floatArrayOf(1.0f, 0.985f, 0.955f)

    /** CLAY values (sRGB grey) per semantic group. */
    private val CLAY_VALUE: Map<SemanticGroup, Float> = mapOf(
        SemanticGroup.WALL_MAIN to 0.86f,
        SemanticGroup.WALL_INTERIOR to 0.84f,
        SemanticGroup.WALL_CLADDING to 0.80f,
        SemanticGroup.WALL_SECONDARY to 0.74f,
        SemanticGroup.ROOF_MAIN to 0.60f,
        SemanticGroup.FLAT_ROOF to 0.70f,
        SemanticGroup.ROOF_TRIM to 0.90f,
        SemanticGroup.WINDOW_FRAME to 0.40f,
        SemanticGroup.ROOFLIGHT to 0.40f,
        SemanticGroup.RAILING to 0.42f,
        SemanticGroup.DOOR to 0.60f,
        SemanticGroup.GARAGE_DOOR to 0.55f,
        SemanticGroup.SLAB to 0.80f,
        SemanticGroup.BALCONY_SLAB to 0.78f,
        SemanticGroup.TERRACE_SURFACE to 0.72f,
        SemanticGroup.STAIR to 0.80f,
        SemanticGroup.CHIMNEY to 0.70f,
        // v3.59.0 (OWNER, APK 1376: "ściana jest dzielona na elementy w momencie, jak jest płaska"): a facade's frame is
        // rendered as the wall it stands in the plane of — in clay the two are one surface, not two greys
        SemanticGroup.FACADE_FRAME to 0.86f,
        SemanticGroup.STRUCTURAL_MEMBER to 0.70f,
        SemanticGroup.PERGOLA_MEMBER to 0.72f,
        SemanticGroup.WINDOW_GLASS to 0.30f,
        SemanticGroup.ROOM to 0.55f,
        SemanticGroup.UNKNOWN_ASSEMBLY to 0.60f,
        SemanticGroup.OTHER to 0.80f,
    )

    /** The tiles, one step lighter than the roof plane under them. */
    const val CLAY_COVER_VALUE = 0.66f

    /** LINE keeps a whisper of the ladder, so a roof is not a wall even in a line drawing. */
    private fun lineValue(group: SemanticGroup): Float = when (group) {
        SemanticGroup.ROOF_MAIN, SemanticGroup.FLAT_ROOF -> 0.88f
        SemanticGroup.WINDOW_FRAME, SemanticGroup.ROOFLIGHT, SemanticGroup.RAILING -> 0.78f
        SemanticGroup.DOOR, SemanticGroup.GARAGE_DOOR -> 0.86f
        SemanticGroup.WINDOW_GLASS -> 0.55f
        else -> 0.95f
    }

    /** Opacity of glazing in the studies: seen at all on a light ground, and seen through. */
    const val CLAY_GLASS_ALPHA = 0.40f
    const val LINE_GLASS_ALPHA = 0.22f

    fun appearanceOf(mode: PresentationMode, part: ScenePart): SurfaceAppearance =
        appearanceOf(mode, part.part, part.semanticGroup)

    fun appearanceOf(mode: PresentationMode, part: GeometryPart, group: SemanticGroup): SurfaceAppearance {
        require(mode != PresentationMode.MODEL) { "MODEL is drawn by RenderStyle" }
        val clay = mode == PresentationMode.CLAY
        val value = if (clay) CLAY_VALUE[group] ?: 0.80f else lineValue(group)
        val translucent = part.isTranslucent
        val glass = translucent && group == SemanticGroup.WINDOW_GLASS
        val alpha = when {
            glass -> if (clay) CLAY_GLASS_ALPHA else LINE_GLASS_ALPHA
            translucent -> minOf(markerAlpha(group), if (clay) 0.5f else 0.3f)
            else -> 1f
        }
        val tint = if (translucent) floatArrayOf(1f, 1.02f, 1.06f) else WARM
        // Premultiplied for the translucent path; opaque alpha is 1, so the same arithmetic holds.
        return SurfaceAppearance(
            red = RenderStyle.srgbToLinear((value * tint[0]).coerceAtMost(1f)) * alpha,
            green = RenderStyle.srgbToLinear((value * tint[1]).coerceAtMost(1f)) * alpha,
            blue = RenderStyle.srgbToLinear((value * tint[2]).coerceAtMost(1f)) * alpha,
            alpha = alpha,
            roughness = when {
                glass -> 0.15f
                !clay -> 1.0f
                group == SemanticGroup.WINDOW_FRAME || group == SemanticGroup.RAILING || group == SemanticGroup.ROOFLIGHT -> 0.6f
                else -> 0.92f
            },
            metallic = 0f,
            reflectance = if (glass) 0.5f else if (clay) 0.3f else 0.1f,
        )
    }

    /** The covering's appearance: CLAY only. */
    fun coverAppearance(): SurfaceAppearance = SurfaceAppearance(
        red = RenderStyle.srgbToLinear(CLAY_COVER_VALUE * WARM[0]),
        green = RenderStyle.srgbToLinear(CLAY_COVER_VALUE * WARM[1]),
        blue = RenderStyle.srgbToLinear(CLAY_COVER_VALUE * WARM[2]),
        alpha = 1f,
        roughness = 0.85f,
        metallic = 0f,
        reflectance = 0.3f,
    )

    /** Diagnostic markers keep reading as markers: a floor zone faint, an unknown assembly clearer. */
    private fun markerAlpha(group: SemanticGroup): Float = when (group) {
        SemanticGroup.ROOM -> 0.18f
        SemanticGroup.UNKNOWN_ASSEMBLY -> 0.5f
        else -> 0.4f
    }
}
