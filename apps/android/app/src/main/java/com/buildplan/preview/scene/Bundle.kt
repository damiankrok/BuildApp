package com.buildplan.preview.scene

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `buildapp.mobile-scene-bundle@1.0.0` as the app reads it.
 *
 * These classes mirror the asset the TypeScript exporter writes; they are a
 * transport format, not a model. Nothing here interprets building semantics —
 * the inspector rows arrive already formatted as `label: value`, precisely so
 * that this app never has to learn the CanonicalBuildingModel schema.
 */
@Serializable
class SceneBundle(
    val schema: String = "",
    val schemaVersion: String = "",
    val generatedFrom: BundleOrigin = BundleOrigin(),
    val scene: BundleScene = BundleScene(),
    val levels: List<BundleLevel> = emptyList(),
    val objects: List<BundleObject> = emptyList(),
    val materials: List<BundleMaterial> = emptyList(),
    /**
     * The architectural palette the exporter wrote, one appearance per
     * semantic group. Absent from bundles exported before the palette
     * existed; the Architectural style then falls back to its built-in copy.
     */
    val styling: BundleStyling? = null,
    val contentHash: String = "",
)

@Serializable
data class BundleOrigin(
    val modelId: String = "",
    val modelName: String = "",
    val modelSchema: String = "",
    val modelSchemaVersion: String = "",
    val modelContentHash: String = "",
)

@Serializable
class BundleScene(
    val modelId: String = "",
    val meshes: List<BundleMesh> = emptyList(),
    val diagnostics: List<BundleDiagnostic> = emptyList(),
    val bounds: BundleBounds? = null,
    val stats: BundleStats = BundleStats(),
)

/**
 * One compiled mesh.
 *
 * `positions` is 9 doubles per triangle — ax, ay, az, bx, by, bz, cx, cy, cz —
 * in the COMPILER's world frame (x right, y up, z into the building) with the
 * compiler's winding. It is not converted here: `ModelFrame` is the one place
 * that changes a coordinate.
 */
@Serializable
class BundleMesh(
    val objectId: String = "",
    val objectKind: String = "",
    val part: String = "",
    val levelId: String? = null,
    val solidId: String = "",
    val hostWallId: String? = null,
    val hostRoofId: String? = null,
    val openingId: String? = null,
    val structural: Boolean = false,
    val materialId: String? = null,
    /**
     * The styling group the exporter derived for this mesh (`WALL_MAIN`,
     * `WINDOW_GLASS`, `TERRACE_SURFACE`, ...). Kept as the raw string: a group
     * this build does not know still finds its appearance in `styling.groups`.
     * Absent from older bundles, in which case `SemanticGroup.derive` places
     * the mesh from its part.
     */
    val semanticGroup: String? = null,
    val triangleCount: Int = 0,
    val positions: DoubleArray = DoubleArray(0),
    /**
     * v3.55: how this mesh moves when its element is opened, stated by the compiler for the moving pieces of a joinery
     * module (a sash, a leaf with its pane and handle, a sectional door's sections), in the bundle's world frame like
     * [positions]. Absent: the mesh does not move. The app plays it and infers nothing.
     */
    val motion: BundleMotion? = null,
)

/** One of [rotate], [translate], [fold]; every mesh of one [group] of an object moves together. */
@Serializable
class BundleMotion(
    val group: Int = 0,
    val operation: String = "",
    val rotate: BundleRotate? = null,
    val translate: BundleTranslate? = null,
    val fold: BundleFold? = null,
    /** v3.55.3: a sectional door's section on its track (up the opening, on under the ceiling). */
    val track: BundleTrack? = null,
    /** v3.55.4: a turn-tilt sash's second way of opening, played instead of [rotate] when the owner opens it the other way. */
    val alternate: BundleAlternate? = null,
    /** v3.58.0: this piece is a handle's lever, turned about its own line before its group opens. */
    val lever: BundleLever? = null,
    /** A linkage this app builds itself (`presentation.AtticStair`), render frame; no bundle states one. */
    @kotlinx.serialization.Transient val chain: List<ChainLink>? = null,
)

/** One hinge of a linkage: [degrees] about [axis] through [at], turned while the opening goes from [from] to [to]; each hinge rides the ones before it. */
class ChainLink(val at: com.buildplan.preview.math.Vec3, val axis: com.buildplan.preview.math.Vec3, val degrees: Double, val from: Float, val to: Float)

/** A handle's lever: about the line through [origin] along [axis] by [degrees]; [returns]: sprung, let go once the leaf is on its way. */
@Serializable
class BundleLever(val origin: BundleVec3 = BundleVec3(), val axis: BundleVec3 = BundleVec3(), val degrees: Double = 0.0, val returns: Boolean = false)

/** A second rotation of the same pieces, named by [operation] (TURN or TILT). */
@Serializable
class BundleAlternate(val operation: String = "", val rotate: BundleRotate = BundleRotate())

/** The track a section runs on: from [origin] up [height] metres along [up], then along [inward]; the section's bottom starts [start] up it and is [size] tall. */
@Serializable
class BundleTrack(
    val origin: BundleVec3 = BundleVec3(),
    val up: BundleVec3 = BundleVec3(),
    val inward: BundleVec3 = BundleVec3(),
    val height: Double = 0.0,
    val start: Double = 0.0,
    val size: Double = 0.0,
)

/** About the line through [origin] along unit [axis], by [degrees] (right-hand rule) when fully open. */
@Serializable
class BundleRotate(val origin: BundleVec3 = BundleVec3(), val axis: BundleVec3 = BundleVec3(), val degrees: Double = 0.0)

/** First [step] out of the pane's plane, then [travel] along it. */
@Serializable
class BundleTranslate(val step: BundleVec3 = BundleVec3(), val travel: BundleVec3 = BundleVec3())

/** Shrinks towards world y = [top] to [keep] of its height. */
@Serializable
class BundleFold(val top: Double = 0.0, val keep: Double = 0.0)

@Serializable
data class BundleDiagnostic(
    val code: String = "",
    val severity: String = "",
    val message: String = "",
    val objectId: String? = null,
)

@Serializable
data class BundleVec3(val x: Double = 0.0, val y: Double = 0.0, val z: Double = 0.0)

@Serializable
data class BundleBounds(val min: BundleVec3 = BundleVec3(), val max: BundleVec3 = BundleVec3())

@Serializable
data class BundleStats(val triangleCount: Int = 0, val meshCount: Int = 0, val objectCount: Int = 0)

@Serializable
data class BundleLevel(
    val id: String = "",
    val label: String = "",
    val index: Int = 0,
    val elevation: Double = 0.0,
    val height: Double = 0.0,
)

@Serializable
data class BundleRelation(val role: String = "", val targetId: String = "", val targetLabel: String = "")

@Serializable
data class BundleFact(val label: String = "", val value: String = "")

@Serializable
data class BundleEvidence(
    val status: String = "",
    val source: String? = null,
    val locator: String? = null,
    val interpretation: String? = null,
    val confidence: Double? = null,
    val note: String? = null,
)

@Serializable
data class BundleObject(
    val id: String = "",
    val kind: String = "",
    val label: String = "",
    val kindLabel: String = "",
    val name: String? = null,
    val levelId: String? = null,
    val levelLabel: String? = null,
    val materialId: String? = null,
    val materialLabel: String? = null,
    val relations: List<BundleRelation> = emptyList(),
    val facts: List<BundleFact> = emptyList(),
    val evidence: BundleEvidence? = null,
    val parts: List<String> = emptyList(),
    val triangleCount: Int = 0,
    val bounds: BundleBounds? = null,
)

@Serializable
data class BundleMaterial(
    val id: String = "",
    val name: String = "",
    val color: String = "#cccccc",
    val opacity: Double? = null,
    val note: String? = null,
    /** v3.55.2: what the surface is clad in (the model's finish catalogue); the DETAILED look draws it. */
    val finishClass: String? = null,
)

/**
 * The bundle's `styling` block: `{ palette, groups, toneHints? }`.
 *
 * `groups` is keyed by semantic-group name. It is derived data, written by the
 * exporter from the one shared palette in `packages/mobile-scene`; the app
 * reads it and never edits it.
 */
@Serializable
data class BundleStyling(
    val palette: String = "",
    val groups: Map<String, BundleGroupAppearance> = emptyMap(),
    val toneHints: Map<String, String> = emptyMap(),
)

/**
 * How one semantic group looks: `#rrggbb` sRGB, an opacity only for
 * translucent groups, PBR roughness and metalness, and the edge treatment the
 * palette asks for (`SOFT` or `NONE`).
 */
@Serializable
data class BundleGroupAppearance(
    val color: String = "#b6b2ad",
    val opacity: Double? = null,
    val roughness: Double = 0.9,
    val metalness: Double = 0.0,
    val edge: String = "NONE",
)

/** One entry of `scenes/index.json`: what the app offers on the start screen. */
@Serializable
data class SceneIndexEntry(
    val key: String = "",
    val title: String = "",
    val subtitle: String = "",
    val asset: String = "",
    val modelId: String = "",
    @SerialName("modelSchemaVersion") val modelSchemaVersion: String = "",
    val contentHash: String = "",
    val meshCount: Int = 0,
    val triangleCount: Int = 0,
    val objectCount: Int = 0,
    /** MARCOWKI-UI: present on the one scene a clean start opens, with the owner's name for it; absent everywhere else. */
    val showcase: SceneShowcase? = null,
    /** K1: the project page's room table, on a shipped house that has one; absent everywhere else. */
    val roomTable: SceneRoomTableDto? = null,
)

/** K1: `buildapp.published-room-table@1` as the exporter writes it into an index entry (transport, not a model). */
@Serializable
data class SceneRoomTableDto(
    val schema: String = "",
    val schemaVersion: Int = 0,
    val source: String = "",
    val rooms: List<SceneRoomTableRowDto> = emptyList(),
)

@Serializable
data class SceneRoomTableRowDto(
    val key: String = "",
    val storey: String = "",
    val index: Int = 0,
    val label: String = "",
    val areaM2: Double = 0.0,
)

/**
 * How the showcase scene is called on the phone, honestly a demonstration model.
 * The index entry's own title and subtitle stay the scene's technical record, shown in the developer gallery.
 */
@Serializable
data class SceneShowcase(
    val title: String = "",
    val subtitle: String = "",
    /** Variant C: the short name for the small house pill over the 3D; blank falls back to [title]. */
    val short: String = "",
    /** What the same house was kept under before it was renamed; absent when it never was. */
    val formerly: SceneFormerly? = null,
)

/** The SHA-256 of the scene key and of the house id a shipped house had before. */
@Serializable
data class SceneFormerly(val key: String = "", val house: String = "")
