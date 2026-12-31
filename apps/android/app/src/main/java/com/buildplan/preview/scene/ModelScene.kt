package com.buildplan.preview.scene

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import kotlin.math.abs

/**
 * The scene the renderer draws: one entry per SEMANTIC object.
 *
 * Grouping by `objectId` rather than by mesh is what makes selection honest. A
 * door's frame, leaf, glazing and handle are four compiled meshes but one
 * thing a person can tap, so they become one renderable with four primitives —
 * a tap anywhere on it resolves to the door. Batching further, into one
 * anonymous building mesh, would destroy exactly that.
 */
class SceneObject(
    val id: String,
    val kind: String,
    val levelId: String?,
    /** GPU positions, render frame, 3 floats per vertex. */
    val positions: FloatArray,
    /** Tangent-frame quaternions, 4 floats per vertex. */
    val tangents: FloatArray,
    val parts: List<ScenePart>,
    val bounds: Bounds,
    val triangleCount: Int,
    val metadata: BundleObject?,
    /**
     * v3.60.0: the runs of a roof module's members (`GeometryPart.isRoofModule`), in the same buffers as [parts] but
     * not among them: nothing that walks an element's surfaces — its renderables, its edges, its lift, its box —
     * meets them; the roof's covering draws them (`presentation.RoofModule`).
     */
    val moduleParts: List<ScenePart> = emptyList(),
    /** What of it stands while the roof over it is off (`presentation.AtticStory`); null: all of it, always. */
    val standing: Standing? = null,
    /** What of it stands while only the lowest storey is shown: nothing over that storey. Null: all of it. */
    val storey: Standing? = null,
    /** The height a ceiling ends it at for good, when it was made to go on over it; null: it is as tall as it was made. */
    val ends: Double? = null,
) {
    val vertexCount: Int get() = positions.size / 3

    /**
     * Whether [o] is the same surface, however the triangles of either are cut: a neighbour that has moved cuts them
     * elsewhere (`Buried`, and the corners the compiler shares). Told by the box, and by the area that looks each way and
     * where the middle of it lies.
     */
    fun sameSurface(o: SceneObject): Boolean {
        if ((bounds.min - o.bounds.min).length > 1e-3 || (bounds.max - o.bounds.max).length > 1e-3) return false
        val a = surface(bounds.min); val b = o.surface(bounds.min)
        return a.indices.all { abs(a[it] - b[it]) < if (it % 4 == 0) 1e-3 else 4e-3 }
    }

    /**
     * The part of [before], this object as it was, that lay where [part] of this one lies: a new coat orders the parts
     * anew, so their numbers say nothing. Told by the middle of the part's largest triangle.
     */
    fun partBefore(part: ScenePart, before: SceneObject): ScenePart? {
        val same = before.parts.filter { it.part == part.part }
        if (same.size < 2) return same.firstOrNull()
        val largest = (part.first / 3 until (part.first + part.count) / 3).maxByOrNull { t -> normal(t).length } ?: return null
        val face = normal(largest).normalized()
        val at = (corner(largest, 0) + corner(largest, 1) + corner(largest, 2)) * (1.0 / 3)
        return same.minByOrNull { p ->
            (p.first / 3 until (p.first + p.count) / 3).minOfOrNull { t -> before.offFrom(t, at, face) } ?: Double.MAX_VALUE
        }
    }

    private fun corner(t: Int, v: Int): Vec3 = ((t * 3 + v) * 3).let { Vec3(positions[it].toDouble(), positions[it + 1].toDouble(), positions[it + 2].toDouble()) }
    /** Twice the area long. */
    private fun normal(t: Int): Vec3 = (corner(t, 1) - corner(t, 0)) cross (corner(t, 2) - corner(t, 0))

    /** How far [p], on a surface that looks along [face], is from triangle [t]; one that looks elsewhere is no match. */
    private fun offFrom(t: Int, p: Vec3, face: Vec3): Double {
        val n = normal(t).takeIf { it.length > 1e-9 }?.normalized() ?: return Double.MAX_VALUE
        val out = (0..2).maxOf { i -> val a = corner(t, i); val b = corner(t, (i + 1) % 3); ((b - a).normalized() cross n) dot (p - a) }.coerceAtLeast(0.0)
        return abs((p - corner(t, 0)) dot n) + out + if (n dot face < 0.9) 100.0 else 0.0
    }

    /** For each of the six ways a triangle can look: the area, and the area times its distance from [from] along each axis. */
    private fun surface(from: Vec3): DoubleArray {
        val out = DoubleArray(24)
        for (t in 0 until vertexCount / 3) {
            fun at(v: Int) = Vec3(positions[(t * 3 + v) * 3].toDouble(), positions[(t * 3 + v) * 3 + 1].toDouble(), positions[(t * 3 + v) * 3 + 2].toDouble()) - from
            val p = at(0); val q = at(1); val r = at(2)
            val n = (q - p) cross (r - p)
            val (x, y, z) = Triple(abs(n.x), abs(n.y), abs(n.z))
            val way = 4 * (if (y >= x && y >= z) (if (n.y > 0) 0 else 1) else if (x >= z) (if (n.x > 0) 2 else 3) else if (n.z > 0) 4 else 5)
            val area = n.length / 2
            out[way] += area
            out[way + 1] += area * (p.x + q.x + r.x) / 3; out[way + 2] += area * (p.y + q.y + r.y) / 3; out[way + 3] += area * (p.z + q.z + r.z) / 3
        }
        return out
    }

    /**
     * Whether this object becomes a renderable on the GPU.
     *
     * An object the model names but compiles to nothing — a zone, a region
     * with no surface — is still a semantic object and still appears in the
     * inspector; it simply has no triangles to draw.
     */
    val hasGeometry: Boolean get() = vertexCount > 0
    val label: String get() = metadata?.label ?: id
    val kindLabel: String get() = metadata?.kindLabel ?: kind
}

/** Per part the run of vertices drawn without the roof [roofId] ("": without the storeys above): nothing of the object over the height [at]. */
class Standing(val roofId: String, val at: Double, val first: IntArray, val count: IntArray)

/**
 * One primitive of a semantic object: the run of vertices belonging to a
 * single geometry part, which is what carries a material.
 */
class ScenePart(
    val part: GeometryPart,
    val rawPart: String,
    val materialId: String?,
    /** First vertex index of this part within the object's buffers. */
    val first: Int,
    val count: Int,
    /**
     * The styling group of this primitive: the bundle's own `semanticGroup`
     * when it names one this build knows, else derived from the part (older
     * bundles carry no group). Used by the Architectural style only.
     */
    val semanticGroup: SemanticGroup = SemanticGroup.derive(part),
    /**
     * The group exactly as the bundle wrote it, or null for an older bundle.
     * Looked up in `styling.groups` first, so a group added to the palette
     * after this build still draws in the colour the exporter chose.
     */
    val rawSemanticGroup: String? = null,
    /** v3.55: how this part moves when its element opens, as the bundle states it; null for a part that stays. */
    val motion: BundleMotion? = null,
) {
    /** A beam finished as the wall it lies in line with (1439): lit, laid and built as the band under a flat roof was. */
    val isFacadeBeam: Boolean get() = part == GeometryPart.LINEAR_SOLID &&
        (semanticGroup == SemanticGroup.WALL_SECONDARY || semanticGroup == SemanticGroup.WALL_CLADDING || semanticGroup == SemanticGroup.WALL_MAIN)

    /** The same part over another run of vertices. */
    fun over(first: Int, count: Int) = ScenePart(part, rawPart, materialId, first, count, semanticGroup, rawSemanticGroup, motion)
}

/** The compiler's geometry-part vocabulary, with a fallback that never throws. */
enum class GeometryPart {
    WALL, WALL_REVEAL,
    WINDOW_FRAME, WINDOW_GLASS, WINDOW_MULLION,
    DOOR_FRAME, DOOR_LEAF, DOOR_GLASS, DOOR_PANEL, DOOR_HANDLE,
    /** v3.55.2: the handle on an opening window or rooflight sash. */
    WINDOW_HANDLE,
    SLAB, ROOF, ROOF_REVEAL, ROOFLIGHT_FRAME, ROOFLIGHT_GLASS,
    BALCONY, RAILING_POST, RAILING_RAIL, RAILING_INFILL,
    CHIMNEY, ROOM_FLOOR, STAIR_PLACEHOLDER, STAIR_STEP, SURFACE_REGION, LINEAR_SOLID,
    /** A terrace platform: an exterior floor at or near the ground, distinct from a slab. */
    TERRACE,
    /** v3.55.4: a terrace's covering laid as pieces — boards or slabs — on the platform. */
    TERRACE_COVER,
    /** A roof edge member compiled with its roof: a verge board or a fascia. */
    ROOF_TRIM,
    /** v3.60.0: a roof module's rafters and trimmers, its battens, its sheet metal (`Roof.assembly`, compiled). */
    ROOF_RAFTER, ROOF_BATTEN, ROOF_FLASHING,
    /** BUILDAPP-03G: one planar surface of a roof stated as a plane graph. */
    ROOF_PLANE,
    /** A vertical wall panel: a dormer cheek, a parapet run, a gable infill. */
    WALL_PANEL,
    /** A landing, a porch, a ramp, a plinth. */
    PLATFORM,
    /** An exterior step run (never an interior stair). */
    STEP_RUN,
    /** The restrained diagnostic surface of an unknown assembly: only what was observed. */
    UNKNOWN_ASSEMBLY,
    OTHER;

    /**
     * v3.60.0: a roof module's member. It is the roof's — it hides, isolates and answers with it — but it is drawn
     * with the roof's covering, not as one of the roof's own surfaces (`SceneObject.moduleParts`).
     */
    val isRoofModule: Boolean get() = this == ROOF_RAFTER || this == ROOF_BATTEN || this == ROOF_FLASHING

    /** Glazing and markers read through; they blend and never cast shadows. */
    val isTranslucent: Boolean
        get() = this == WINDOW_GLASS || this == DOOR_GLASS || this == ROOFLIGHT_GLASS ||
            this == RAILING_INFILL || this == ROOM_FLOOR || this == STAIR_PLACEHOLDER || this == UNKNOWN_ASSEMBLY

    companion object {
        private val byName = entries.associateBy { it.name }
        fun of(raw: String): GeometryPart = byName[raw] ?: OTHER
    }
}

/**
 * The styling vocabulary between a part and an object, mirroring
 * `SemanticGroup` in `packages/mobile-scene/src/semantics.ts`: coarse enough
 * that a palette can give every group a deliberately separated value, fine
 * enough that what a person tells apart on a drawing — main wall, secondary
 * wall, trim, glass, frame, roof, flat roof, terrace — stays apart on screen.
 *
 * The exporter derives each mesh's group from the model and writes it into
 * the bundle; that is the authoritative placement. `derive` is only the
 * fallback for bundles exported before groups existed, and reads what a
 * bundle always has: the part, the material's name, and the other parts of
 * the same object. It never reads a coordinate and never names a building.
 */
enum class SemanticGroup {
    WALL_MAIN,
    WALL_SECONDARY,
    WALL_INTERIOR,
    WALL_CLADDING,
    ROOF_MAIN,
    FLAT_ROOF,
    ROOF_TRIM,
    WINDOW_GLASS,
    WINDOW_FRAME,
    DOOR,
    GARAGE_DOOR,
    SLAB,
    BALCONY_SLAB,
    RAILING,
    FACADE_FRAME,
    TERRACE_SURFACE,
    CHIMNEY,
    ROOFLIGHT,
    STAIR,
    ROOM,
    /** BUILDAPP-03G: a column, a post, a beam, a lintel. */
    STRUCTURAL_MEMBER,
    /** The posts and beams of a pergola: an open frame, never a roof. */
    PERGOLA_MEMBER,
    /** The restrained diagnostic surface of an unknown assembly. */
    UNKNOWN_ASSEMBLY,
    OTHER;

    companion object {
        private val byName = entries.associateBy { it.name }
        private val INTERIOR_MATERIAL = Regex("PARTITION|INTERIOR")
        private val FLAT_MATERIAL = Regex("MEMBRANE|FLAT")
        private val GLASS_MATERIAL = Regex("GLASS|GLAZ")
        private val CLADDING_MATERIAL = Regex("TIMBER|WOOD|CLADDING|BOARD|LARCH|CEDAR")

        /** The group a bundle names, or null for none or a name this build does not know. */
        fun of(raw: String?): SemanticGroup? = raw?.let { byName[it] }

        /**
         * The group of one primitive when the bundle does not say.
         *
         * `materialText` is the material's id and name, when the model gave the
         * object a material: a "flat roof membrane" or a "partition" stated as
         * a finish is the only hint an older bundle carries. `objectParts`
         * tells a sectional door (solid panels, no leaf, no glazing) from a
         * door you walk through.
         */
        fun derive(
            part: GeometryPart,
            materialText: String = "",
            objectParts: Set<GeometryPart> = emptySet(),
        ): SemanticGroup {
            val material = materialText.uppercase()
            return when (part) {
                GeometryPart.WALL, GeometryPart.WALL_REVEAL ->
                    if (INTERIOR_MATERIAL.containsMatchIn(material)) WALL_INTERIOR else WALL_MAIN
                GeometryPart.ROOF, GeometryPart.ROOF_REVEAL ->
                    if (FLAT_MATERIAL.containsMatchIn(material)) FLAT_ROOF else ROOF_MAIN
                GeometryPart.ROOF_TRIM, GeometryPart.ROOF_FLASHING -> ROOF_TRIM
                GeometryPart.ROOF_RAFTER, GeometryPart.ROOF_BATTEN -> STRUCTURAL_MEMBER
                GeometryPart.WINDOW_GLASS, GeometryPart.DOOR_GLASS, GeometryPart.ROOFLIGHT_GLASS -> WINDOW_GLASS
                GeometryPart.WINDOW_FRAME, GeometryPart.WINDOW_MULLION, GeometryPart.WINDOW_HANDLE -> WINDOW_FRAME
                GeometryPart.DOOR_FRAME, GeometryPart.DOOR_LEAF, GeometryPart.DOOR_PANEL, GeometryPart.DOOR_HANDLE -> {
                    val sectional = GeometryPart.DOOR_PANEL in objectParts &&
                        GeometryPart.DOOR_LEAF !in objectParts &&
                        GeometryPart.DOOR_GLASS !in objectParts
                    if (sectional) GARAGE_DOOR else DOOR
                }
                GeometryPart.SLAB -> SLAB
                GeometryPart.BALCONY -> BALCONY_SLAB
                GeometryPart.TERRACE, GeometryPart.TERRACE_COVER -> TERRACE_SURFACE
                GeometryPart.RAILING_POST, GeometryPart.RAILING_RAIL -> RAILING
                GeometryPart.RAILING_INFILL -> if (GLASS_MATERIAL.containsMatchIn(material)) WINDOW_GLASS else RAILING
                GeometryPart.CHIMNEY -> CHIMNEY
                GeometryPart.ROOFLIGHT_FRAME -> ROOFLIGHT
                GeometryPart.STAIR_STEP, GeometryPart.STAIR_PLACEHOLDER -> STAIR
                GeometryPart.ROOM_FLOOR -> ROOM
                // A finish region is a secondary surface of its wall: it reads as a band; in timber, as cladding.
                GeometryPart.SURFACE_REGION -> if (CLADDING_MATERIAL.containsMatchIn(material)) WALL_CLADDING else WALL_SECONDARY
                // Free members — portal heads, boards not compiled with a roof — frame the facade.
                // (A member's role is in the bundle's own group; an older bundle has no roles.)
                GeometryPart.LINEAR_SOLID -> FACADE_FRAME
                GeometryPart.ROOF_PLANE -> if (FLAT_MATERIAL.containsMatchIn(material)) FLAT_ROOF else ROOF_MAIN
                GeometryPart.WALL_PANEL -> if (CLADDING_MATERIAL.containsMatchIn(material)) WALL_CLADDING else WALL_MAIN
                GeometryPart.PLATFORM -> TERRACE_SURFACE
                GeometryPart.STEP_RUN -> STAIR
                GeometryPart.UNKNOWN_ASSEMBLY -> UNKNOWN_ASSEMBLY
                GeometryPart.OTHER -> OTHER
            }
        }
    }
}

class ModelScene(
    val key: String,
    val title: String,
    val subtitle: String,
    val bundle: SceneBundle,
    val objects: List<SceneObject>,
    val levels: List<BundleLevel>,
    /** Whole-model bounds in the RENDER frame. */
    val bounds: Bounds,
    val materials: Map<String, BundleMaterial>,
    /**
     * The house's box as it was delivered, render frame. The plot, the garden and the island are laid out round it and
     * their measures are saved from its middle, so an edited house grows on a plot that stays where it is.
     */
    val site: Bounds = bounds,
) {
    private val index = objects.associateBy { it.id }

    /** The bundle's palette block, or null for a bundle exported before it existed. */
    val styling: BundleStyling? get() = bundle.styling

    fun objectById(id: String?): SceneObject? = if (id == null) null else index[id]

    /**
     * The objects that carry geometry, and therefore the exact set of ids the
     * renderer can have entities for.
     *
     * Object ids are only meaningful inside their own model: two buildings
     * name their walls independently, so a visible-id set computed against one
     * scene resolves to almost nothing in another. Stating the uploadable set
     * here lets the renderer — and the tests — check that what it is asked to
     * show belongs to the model it uploaded.
     */
    val renderableObjectIds: Set<String> = objects.filter { it.hasGeometry }.mapTo(LinkedHashSet()) { it.id }

    val triangleCount: Int get() = bundle.scene.stats.triangleCount
    val meshCount: Int get() = bundle.scene.stats.meshCount
    val objectCount: Int get() = objects.size

    /** The lowest storey, whatever a particular building calls it. */
    val groundLevelId: String? = levels.minByOrNull { it.index }?.id

    fun levelLabel(id: String?): String? = levels.firstOrNull { it.id == id }?.label

    /**
     * The staircase to frame for the Stairs preset: the stair object carrying
     * the most geometry, so a real flight always wins over a placeholder
     * footprint. Generic — it asks the scene, not the building.
     */
    val stairObjectId: String? = objects
        .filter { it.kind == "stair" }
        .maxByOrNull { it.triangleCount }
        ?.id

    /**
     * The entrance to frame for the Entrance preset.
     *
     * Generic rule, stated in terms of the canonical frame rather than any
     * particular house: among doors on the lowest storey that have a real
     * DOOR_LEAF — a walk-through door, so a sectional garage panel is not one —
     * take the one nearest the FRONT facade. In the model frame z grows into
     * the building, so the front facade is the largest z after conversion.
     */
    val entranceObjectId: String? = objects
        .filter { it.kind == "door" }
        .filter { o -> o.parts.any { it.part == GeometryPart.DOOR_LEAF } }
        .filter { groundLevelId == null || it.levelId == null || it.levelId == groundLevelId }
        .maxByOrNull { it.bounds.center.z }
        ?.id

    companion object {
        /**
         * Build the render-ready scene from a validated bundle.
         *
         * Every triangle passes through `ModelFrame` exactly once here. The
         * loop preserves the compiler's mesh order inside each object so that
         * a part's vertex range is stable between loads.
         */
        fun from(bundle: SceneBundle, key: String, title: String, subtitle: String, site: Bounds? = null): ModelScene {
            val meshesByObject = LinkedHashMap<String, MutableList<BundleMesh>>()
            for (mesh in bundle.scene.meshes) meshesByObject.getOrPut(mesh.objectId) { mutableListOf() }.add(mesh)

            val metadata = bundle.objects.associateBy { it.id }
            val objects = ArrayList<SceneObject>(meshesByObject.size)

            val materialsById = bundle.materials.associateBy { it.id }

            for ((objectId, meshes) in meshesByObject) {
                val objectParts = meshes.mapTo(HashSet()) { GeometryPart.of(it.part) }
                val triangles = meshes.sumOf { it.triangleCount }
                val vertices = triangles * 3
                val positions = FloatArray(vertices * 3)
                val tangents = FloatArray(vertices * 4)
                val parts = ArrayList<ScenePart>(meshes.size)
                val moduleParts = ArrayList<ScenePart>()

                var vertexCursor = 0
                var objectBounds = Bounds.EMPTY

                for (mesh in meshes) {
                    val converted = ModelFrame.renderPositions(mesh.positions)
                    System.arraycopy(converted, 0, positions, vertexCursor * 3, converted.size)

                    for (t in 0 until mesh.triangleCount) {
                        val n = ModelFrame.triangleNormal(converted, t)
                        val q = TangentFrames.fromNormal(n)
                        for (v in 0 until 3) {
                            val o = (vertexCursor + t * 3 + v) * 4
                            tangents[o] = q[0]; tangents[o + 1] = q[1]; tangents[o + 2] = q[2]; tangents[o + 3] = q[3]
                        }
                    }

                    val part = GeometryPart.of(mesh.part)
                    var i = 0
                    // a roof module's members do not make the roof's box (a flashing stands a centimetre proud of it)
                    while (!part.isRoofModule && i + 2 < converted.size) {
                        val p = Vec3(converted[i].toDouble(), converted[i + 1].toDouble(), converted[i + 2].toDouble())
                        objectBounds = objectBounds.union(Bounds.around(p))
                        i += 3
                    }

                    (if (part.isRoofModule) moduleParts else parts).add(
                        ScenePart(
                            part = part,
                            rawPart = mesh.part,
                            materialId = mesh.materialId,
                            first = vertexCursor,
                            count = mesh.triangleCount * 3,
                            semanticGroup = SemanticGroup.of(mesh.semanticGroup) ?: SemanticGroup.derive(
                                part,
                                mesh.materialId?.let { id -> "$id ${materialsById[id]?.name ?: ""}" } ?: "",
                                objectParts,
                            ),
                            rawSemanticGroup = mesh.semanticGroup,
                            motion = mesh.motion,
                        ),
                    )
                    vertexCursor += mesh.triangleCount * 3
                }

                val first = meshes.first()
                objects.add(
                    SceneObject(
                        id = objectId,
                        kind = first.objectKind,
                        levelId = meshes.firstNotNullOfOrNull { it.levelId } ?: metadata[objectId]?.levelId,
                        positions = positions,
                        tangents = tangents,
                        parts = parts,
                        bounds = objectBounds,
                        triangleCount = triangles,
                        metadata = metadata[objectId],
                        moduleParts = moduleParts,
                    ),
                )
            }

            val bounds = ModelFrame.bounds(bundle.scene.bounds)
            return ModelScene(
                key = key,
                title = title,
                subtitle = subtitle,
                bundle = bundle,
                objects = Coat.settle(Buried.settle(objects)),
                levels = bundle.levels.sortedBy { it.index },
                bounds = bounds,
                materials = bundle.materials.associateBy { it.id },
                site = site ?: bounds,
            )
        }
    }
}
