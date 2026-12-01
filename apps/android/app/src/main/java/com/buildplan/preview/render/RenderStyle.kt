package com.buildplan.preview.render

import com.buildplan.preview.scene.BundleGroupAppearance
import com.buildplan.preview.scene.BundleMaterial
import com.buildplan.preview.scene.BundleStyling
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ScenePart
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.pow

/**
 * How a surface looks. Pure data and arithmetic — no Filament — so the
 * palettes and the sRGB conversion are unit-testable.
 */
data class SurfaceAppearance(
    /** Linear RGB, ready for a Filament material parameter. */
    val red: Float,
    val green: Float,
    val blue: Float,
    val alpha: Float,
    val roughness: Float,
    val metallic: Float,
    val reflectance: Float = 0.35f,
    /**
     * Light the surface gives off itself, linear RGB, added after lighting
     * (Filament scales it by the surface's alpha). Zero for every surface
     * except a look's lit glazing; the selection highlight is written over
     * it and gives it back on deselection.
     */
    val emissiveRed: Float = 0f,
    val emissiveGreen: Float = 0f,
    val emissiveBlue: Float = 0f,
) {
    val isTranslucent: Boolean get() = alpha < 0.999f

    val isEmissive: Boolean get() = emissiveRed > 0f || emissiveGreen > 0f || emissiveBlue > 0f
}

/**
 * The three styles. Construction and Clay are diagnostic; Architectural is the
 * one the owner reviews. None of them changes geometry: a style only sets
 * material parameters on primitives that were uploaded once.
 *
 * CONSTRUCTION keeps the distinctions the model actually makes — wall, finish
 * region, roof, trim, glazing, frame, slab, terrace, stair, railing, chimney,
 * balcony — and prefers a model material's own colour where the model states
 * one. CLAY flattens every opaque surface to one neutral so the massing and
 * the openings read without colour noise; glazing stays readable because a
 * house with invisible windows is not a study of its mass.
 *
 * ARCHITECTURAL colours each primitive by its SEMANTIC GROUP (main wall,
 * secondary wall, roof, flat roof, trim, glass, frame, slab, terrace, ...)
 * from the architectural palette: the bundle's own `styling.groups` when the
 * bundle carries them, else `ArchitecturalPalette.BUILT_IN`, a copy of the
 * same palette. The palette is a luminance ladder, so adjacent groups never
 * blend; edges read through that value contrast and the groups' roughness,
 * helped by a SUBTLE contact darkening (`ambientOcclusionIntensity`, half of
 * the diagnostic styles'), never by an outline. It assigns no per-object
 * colour. The joints it darkens are the ones the geometry closure audit has
 * already held clean (BUILDAPP-03Y): the occlusion reads corners, it does not
 * paint over a crack.
 *
 * The palette's `edge = "SOFT"` asks the web viewer for a thin feature-edge
 * line on structural groups. The styles draw no line; the CLAY and LINE
 * presentation modes read the field to choose their STRUCTURAL edge tier
 * (`presentation/FeatureEdges.kt`).
 */
enum class RenderStyle(val label: String, val description: String) {
    CONSTRUCTION("Construction", "Model materials and part colours"),
    CLAY("Clay", "Uniform neutral surfaces, glazing still readable"),
    ARCHITECTURAL("Architectural", "Semantic groups, minimal palette"),
    ;

    /**
     * How strongly the view runs Filament's screen-space ambient occlusion in
     * this style. Construction and Clay keep the contact darkening they have
     * always had; Architectural keeps a subtle one — enough to read a corner
     * and a reveal, not enough to read as a shadow.
     */
    val ambientOcclusionIntensity: Float get() = if (this == ARCHITECTURAL) 0.35f else 0.7f

    /** Whether the style runs ambient occlusion at all. */
    val ambientOcclusion: Boolean get() = ambientOcclusionIntensity > 0f

    /**
     * The appearance of one uploaded primitive: its part, its semantic group
     * and the bundle's palette, for every style.
     */
    fun appearanceOf(part: ScenePart, modelMaterial: BundleMaterial?, styling: BundleStyling?): SurfaceAppearance =
        appearanceOf(part.part, modelMaterial, part.semanticGroup, part.rawSemanticGroup, styling)

    /**
     * The appearance of one primitive.
     *
     * `modelMaterial` is the material the model assigned to the object, when
     * it assigned one; the palette decides whether that colour is used, so a
     * window's glazing never gets painted with its wall's brick.
     *
     * `group`, `rawGroup` and `styling` matter to ARCHITECTURAL only. Without
     * them the group is derived from the part and the built-in palette is used.
     */
    fun appearanceOf(
        part: GeometryPart,
        modelMaterial: BundleMaterial?,
        group: SemanticGroup = SemanticGroup.derive(part),
        rawGroup: String? = null,
        styling: BundleStyling? = null,
    ): SurfaceAppearance {
        if (this == ARCHITECTURAL) return glazed(part, architectural(part, ArchitecturalPalette.appearanceOf(group, rawGroup, styling)))
        val palette = PALETTE[part] ?: DEFAULT_ENTRY
        val useModelColour = this == CONSTRUCTION && palette.acceptsModelMaterial && modelMaterial != null
        val rgb = if (useModelColour) parseHexColor(modelMaterial.color) else if (this == CLAY && !part.isTranslucent) CLAY_RGB else palette.rgb
        val alpha = modelMaterial?.opacity?.toFloat().takeIf { useModelColour && it != null } ?: palette.alpha
        val roughness = if (this == CLAY && !part.isTranslucent) 0.95f else palette.roughness
        val metallic = if (this == CLAY && !part.isTranslucent) 0f else palette.metallic
        return glazed(
            part,
            SurfaceAppearance(
                red = srgbToLinear(rgb[0]),
                green = srgbToLinear(rgb[1]),
                blue = srgbToLinear(rgb[2]),
                alpha = alpha,
                roughness = roughness,
                metallic = metallic,
            ),
        )
    }

    /**
     * A pane of a window, a door or a rooflight reads as glass seen from outside in daylight: dark, mirror-like
     * and mostly opaque, so the partitions, stairs and frames behind it do not show through as lines (OWNER,
     * 2026-12-01: "widać jak ramy w nich idą"). Its hue is the palette's, darkened; a railing's glass infill keeps
     * the palette's transparency (a balustrade is seen through). Not in the clay study, which is monochrome.
     */
    private fun glazed(part: GeometryPart, a: SurfaceAppearance): SurfaceAppearance {
        if (this == CLAY) return a
        if (part != GeometryPart.WINDOW_GLASS && part != GeometryPart.DOOR_GLASS && part != GeometryPart.ROOFLIGHT_GLASS) return a
        return a.copy(
            red = a.red * GLASS_DARKEN,
            green = a.green * GLASS_DARKEN,
            blue = a.blue * GLASS_DARKEN,
            alpha = maxOf(a.alpha, GLASS_ALPHA),
            roughness = minOf(a.roughness, 0.06f),
            reflectance = maxOf(a.reflectance, 0.85f),
        )
    }

    /**
     * A group's appearance, on the material path its part was uploaded with.
     *
     * Opaque or translucent is decided per PART when the model is uploaded —
     * the same translucent path glazing has always used, so switching style
     * never re-uploads anything. A translucent part takes its group's opacity
     * (glass stays at the palette's 0.35); a translucent marker whose group is
     * opaque — a stair placeholder, a bars infill, which read as markers — keeps
     * the marker opacity it has in Construction. An opaque part is opaque. No
     * alpha drops below `MIN_ALPHA`, so no bundle value can make a surface
     * vanish.
     */
    private fun architectural(part: GeometryPart, group: BundleGroupAppearance): SurfaceAppearance {
        val rgb = parseHexColor(group.color)
        val alpha = if (part.isTranslucent) {
            (group.opacity?.toFloat() ?: PALETTE[part]?.alpha ?: 1f).coerceIn(MIN_ALPHA, 1f)
        } else {
            1f
        }
        return SurfaceAppearance(
            red = srgbToLinear(rgb[0]),
            green = srgbToLinear(rgb[1]),
            blue = srgbToLinear(rgb[2]),
            alpha = alpha,
            roughness = group.roughness.toFloat().coerceIn(0f, 1f),
            metallic = group.metalness.toFloat().coerceIn(0f, 1f),
        )
    }

    private data class Entry(
        val rgb: FloatArray,
        val alpha: Float = 1f,
        val roughness: Float = 0.9f,
        val metallic: Float = 0f,
        val acceptsModelMaterial: Boolean = false,
    )

    companion object {
        /** Neutral clay, warm enough not to read as plastic. */
        private val CLAY_RGB = floatArrayOf(0.835f, 0.812f, 0.776f)

        /** The floor under any translucent alpha: styling may soften a surface, never erase it. */
        const val MIN_ALPHA = 0.15f

        private val DEFAULT_ENTRY = Entry(floatArrayOf(0.70f, 0.70f, 0.70f))

        /** Glazing's opacity in the model's own looks: enough that what is behind a pane does not read as lines. */
        const val GLASS_ALPHA = 0.72f

        /** Glazing's colour, in linear light, against the palette's: a pane in daylight is darker than its tint. */
        const val GLASS_DARKEN = 0.32f

        /** Whether a primitive of [part] may take its object's model material colour (a wall yes; a pane or a frame never). */
        fun acceptsModelMaterial(part: GeometryPart): Boolean = PALETTE[part]?.acceptsModelMaterial ?: false

        /**
         * The construction palette, kept in step with the web viewer's
         * `scene-adapter.ts` so that the same building reads the same way on a
         * phone and on a desktop.
         */
        private val PALETTE: Map<GeometryPart, Entry> = mapOf(
            GeometryPart.WALL to Entry(hex(0xcfc8bb), roughness = 0.95f, acceptsModelMaterial = true),
            GeometryPart.WALL_REVEAL to Entry(hex(0xbdb6a9), roughness = 0.95f, acceptsModelMaterial = true),
            GeometryPart.WINDOW_FRAME to Entry(hex(0x2c3036), roughness = 0.6f),
            GeometryPart.WINDOW_GLASS to Entry(hex(0x9ec7e6), alpha = 0.35f, roughness = 0.1f, metallic = 0.1f),
            GeometryPart.WINDOW_MULLION to Entry(hex(0x2c3036), roughness = 0.6f),
            GeometryPart.DOOR_FRAME to Entry(hex(0x2c3036), roughness = 0.6f),
            GeometryPart.DOOR_LEAF to Entry(hex(0x8a6a3d), roughness = 0.7f, acceptsModelMaterial = true),
            GeometryPart.DOOR_GLASS to Entry(hex(0x9ec7e6), alpha = 0.35f, roughness = 0.1f, metallic = 0.1f),
            GeometryPart.DOOR_PANEL to Entry(hex(0x3a3d42), roughness = 0.7f, acceptsModelMaterial = true),
            GeometryPart.DOOR_HANDLE to Entry(hex(0xb8b8b8), roughness = 0.3f, metallic = 0.8f),
            GeometryPart.WINDOW_HANDLE to Entry(hex(0xb8b8b8), roughness = 0.3f, metallic = 0.8f),
            GeometryPart.SLAB to Entry(hex(0x9b9b98), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.ROOF to Entry(hex(0x6f4a3d), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.ROOF_REVEAL to Entry(hex(0x5e3f34), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.ROOFLIGHT_FRAME to Entry(hex(0x2c3036), roughness = 0.6f),
            GeometryPart.ROOFLIGHT_GLASS to Entry(hex(0x9ec7e6), alpha = 0.35f, roughness = 0.1f, metallic = 0.1f),
            GeometryPart.BALCONY to Entry(hex(0xa5a29b), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.RAILING_POST to Entry(hex(0x3a3d42), roughness = 0.5f, metallic = 0.6f),
            GeometryPart.RAILING_RAIL to Entry(hex(0x3a3d42), roughness = 0.5f, metallic = 0.6f),
            GeometryPart.RAILING_INFILL to Entry(hex(0x9ec7e6), alpha = 0.45f, roughness = 0.2f),
            GeometryPart.CHIMNEY to Entry(hex(0x9c5f4a), roughness = 0.9f, acceptsModelMaterial = true),
            // A neutral warm grey (round D): teal read as the mint that marks a chosen element.
            GeometryPart.ROOM_FLOOR to Entry(hex(0xa7a196), alpha = 0.22f, roughness = 1f),
            GeometryPart.STAIR_PLACEHOLDER to Entry(hex(0xe0a24d), alpha = 0.5f, roughness = 1f),
            GeometryPart.STAIR_STEP to Entry(hex(0xb9b3a8), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.SURFACE_REGION to Entry(hex(0x9a7a4a), roughness = 0.85f, acceptsModelMaterial = true),
            GeometryPart.LINEAR_SOLID to Entry(hex(0xb0aaa0), roughness = 0.8f, acceptsModelMaterial = true),
            GeometryPart.TERRACE to Entry(hex(0x9d9488), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.TERRACE_COVER to Entry(hex(0x9d9488), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.ROOF_TRIM to Entry(hex(0xe9e4da), roughness = 0.85f, acceptsModelMaterial = true),
            GeometryPart.ROOF_PLANE to Entry(hex(0x6f4a3d), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.WALL_PANEL to Entry(hex(0xcfc8bb), roughness = 0.95f, acceptsModelMaterial = true),
            GeometryPart.PLATFORM to Entry(hex(0x9d9488), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.STEP_RUN to Entry(hex(0xb9b3a8), roughness = 0.9f, acceptsModelMaterial = true),
            GeometryPart.UNKNOWN_ASSEMBLY to Entry(hex(0x7888a0), alpha = 0.6f, roughness = 0.9f),
            GeometryPart.OTHER to DEFAULT_ENTRY,
        )

        private fun hex(rgb: Int): FloatArray = floatArrayOf(
            ((rgb shr 16) and 0xff) / 255f,
            ((rgb shr 8) and 0xff) / 255f,
            (rgb and 0xff) / 255f,
        )

        /** `#rrggbb` from a model material; unreadable text falls back to grey. */
        fun parseHexColor(text: String): FloatArray {
            val hex = text.removePrefix("#")
            if (hex.length != 6) return DEFAULT_ENTRY.rgb
            return try {
                hex(hex.toInt(16))
            } catch (e: NumberFormatException) {
                DEFAULT_ENTRY.rgb
            }
        }

        /**
         * sRGB to linear. Filament shades in linear space, so handing it an
         * sRGB value directly would wash every surface out.
         */
        fun srgbToLinear(c: Float): Float =
            if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }
}

/**
 * The architectural palette, `architectural-v1`.
 *
 * The bundle carries this palette in its `styling` block, and a bundle's own
 * value always wins: the phone draws what the exporter wrote. `BUILT_IN` is
 * the fallback for bundles exported before the block existed, and is a copy
 * of `ARCHITECTURAL_PALETTE` in `packages/mobile-scene/src/semantics.ts`,
 * value for value. Two tests hold the copy: `semantics.test.ts` on the
 * TypeScript side reads the lines below, and `ArchitecturalStyleTest` on this
 * side compares them with the shipped bundles and with that source file.
 *
 * The values are a ladder: a warm off-white main wall, a mid-grey secondary
 * body, a deep warm-grey roof, a lighter flat roof, trims one step lighter
 * than the walls, near-black frames, cool translucent glass, warm timber
 * doors, light concrete slabs, a darker stone terrace. Every pair of groups
 * that commonly meet differs in luminance, so adjacent elements never merge.
 */
object ArchitecturalPalette {
    const val ID = "architectural-v1"

    val BUILT_IN: Map<SemanticGroup, BundleGroupAppearance> = mapOf(
        SemanticGroup.WALL_MAIN to BundleGroupAppearance(color = "#e3ddd3", opacity = null, roughness = 0.95, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.WALL_SECONDARY to BundleGroupAppearance(color = "#8f8b85", opacity = null, roughness = 0.95, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.WALL_INTERIOR to BundleGroupAppearance(color = "#d3cec3", opacity = null, roughness = 0.95, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.WALL_CLADDING to BundleGroupAppearance(color = "#e2c7a2", opacity = null, roughness = 0.8, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.ROOF_MAIN to BundleGroupAppearance(color = "#423e3b", opacity = null, roughness = 0.85, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.FLAT_ROOF to BundleGroupAppearance(color = "#69645f", opacity = null, roughness = 0.85, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.ROOF_TRIM to BundleGroupAppearance(color = "#f3eee6", opacity = null, roughness = 0.85, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.WINDOW_GLASS to BundleGroupAppearance(color = "#9ec0d6", opacity = 0.35, roughness = 0.12, metalness = 0.1, edge = "NONE"),
        SemanticGroup.WINDOW_FRAME to BundleGroupAppearance(color = "#272626", opacity = null, roughness = 0.55, metalness = 0.05, edge = "NONE"),
        SemanticGroup.DOOR to BundleGroupAppearance(color = "#8d6c46", opacity = null, roughness = 0.7, metalness = 0.0, edge = "NONE"),
        SemanticGroup.GARAGE_DOOR to BundleGroupAppearance(color = "#58595c", opacity = null, roughness = 0.6, metalness = 0.1, edge = "NONE"),
        SemanticGroup.SLAB to BundleGroupAppearance(color = "#c1beba", opacity = null, roughness = 0.9, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.BALCONY_SLAB to BundleGroupAppearance(color = "#b5b0aa", opacity = null, roughness = 0.9, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.RAILING to BundleGroupAppearance(color = "#3a3c3f", opacity = null, roughness = 0.5, metalness = 0.5, edge = "NONE"),
        SemanticGroup.FACADE_FRAME to BundleGroupAppearance(color = "#a7a197", opacity = null, roughness = 0.8, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.TERRACE_SURFACE to BundleGroupAppearance(color = "#a49c92", opacity = null, roughness = 0.9, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.CHIMNEY to BundleGroupAppearance(color = "#7c7874", opacity = null, roughness = 0.9, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.ROOFLIGHT to BundleGroupAppearance(color = "#5e6166", opacity = null, roughness = 0.5, metalness = 0.2, edge = "NONE"),
        SemanticGroup.STAIR to BundleGroupAppearance(color = "#b2aca4", opacity = null, roughness = 0.9, metalness = 0.0, edge = "NONE"),
        SemanticGroup.ROOM to BundleGroupAppearance(color = "#8db1a8", opacity = 0.25, roughness = 1.0, metalness = 0.0, edge = "NONE"),
        SemanticGroup.STRUCTURAL_MEMBER to BundleGroupAppearance(color = "#7f7a73", opacity = null, roughness = 0.8, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.PERGOLA_MEMBER to BundleGroupAppearance(color = "#caa77a", opacity = null, roughness = 0.8, metalness = 0.0, edge = "SOFT"),
        SemanticGroup.UNKNOWN_ASSEMBLY to BundleGroupAppearance(color = "#7888a0", opacity = 0.6, roughness = 0.9, metalness = 0.0, edge = "NONE"),
        SemanticGroup.OTHER to BundleGroupAppearance(color = "#b6b2ad", opacity = null, roughness = 0.9, metalness = 0.0, edge = "NONE"),
    )

    /**
     * The appearance of a group: the bundle's entry for the group exactly as
     * the bundle named it, then for the group this build resolved, then the
     * built-in copy.
     */
    fun appearanceOf(group: SemanticGroup, rawGroup: String? = null, styling: BundleStyling? = null): BundleGroupAppearance {
        val fromBundle = styling?.groups?.let { groups -> rawGroup?.let { groups[it] } ?: groups[group.name] }
        return fromBundle ?: BUILT_IN[group] ?: BUILT_IN.getValue(SemanticGroup.OTHER)
    }
}

/**
 * The highlight of the selected object (round D): the chrome's one accent, mint #7FE3C4, so the 3D and the
 * chrome speak one language. A low glow tints the element and keeps its light and shade (until APK 1356 an
 * emissive blue of 0.95 flattened a selected roof into one pale shape); its own feature edges, inked mint,
 * draw the outline.
 */
object Selection {
    /**
     * v3.55.2 (OWNER, 2026-12-01: "niepotrzebnie okna i drzwi się podświetlają i ściany jak je dotykam"): a tap
     * selects (the sheet names the element) but lights nothing up — no tint, no mint edges, no box.
     */
    const val LIGHTS_UP = false

    /** Mint in linear light at about a sixth of its strength: a tint over the element's own light and shade. */
    val EMISSIVE = floatArrayOf(0.035f, 0.13f, 0.095f)

    /** Mint in linear light, premultiplied, opaque: the selected element's own edges in MODEL. */
    val EDGE_INK = floatArrayOf(0.212f, 0.768f, 0.552f, 1.0f)

    /** The box drawn instead, only around an element with no edges of its own (a pane): mint, premultiplied. */
    val OUTLINE = floatArrayOf(0.212f * 0.7f, 0.768f * 0.7f, 0.552f * 0.7f, 0.7f)

    /** How far back the selected element's faces are pushed in depth so its own edges draw over them. */
    const val DEPTH_OFFSET = 1f
}
