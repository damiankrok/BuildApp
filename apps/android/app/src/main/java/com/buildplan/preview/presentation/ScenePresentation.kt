package com.buildplan.preview.presentation

import com.buildplan.preview.scene.ModelScene

/**
 * Everything the study modes draw on top of one model, derived once when the
 * model is uploaded and discarded with it.
 *
 * Built from the scene and nothing else, so two loads of the same bundle give
 * the same presentation, and no presentation data ever flows back: the scene,
 * its bundle and the model it was compiled from are exactly what they were.
 * A mode switch afterwards only chooses which of these are on screen.
 */
class ScenePresentation private constructor(
    val edges: FeatureEdgeSet,
    val roofCovers: List<RoofCoverBatch>,
    val scenery: Scenery?,
    val contact: ContactShadow.Shape?,
    internal val wallServices: Map<String, List<WallRun>>,
    internal val roomLights: List<RoomLight>,
    internal val joins: RoofJunctions,
    internal val roomField: RoomIrradiance?,
    internal val garden: Garden?,
    internal val details: SeasonalDetails,
    internal val exterior: ExteriorLighting,
    internal val facadeLightmap: FacadeLightmap?,
    /** Milliseconds spent deriving the edges and the covering on this device. */
    val buildMillis: Long,
    /** What the upload has to know of every part, found here on the worker, not on the UI thread while it uploads (1414). */
    internal val motions: Map<String, OpeningMotion>,
    internal val bands: Map<String, Map<Int, String>>,
    internal val pieces: Map<String, FloatArray>,
    /** How the house looks while it is being built. */
    internal val stages: StagePlan,
    /** … and its walls as the blocks they are laid of. */
    internal val bricks: WallBricks,
    /** The floors poured over a storey. */
    internal val floors: List<FloorCast>,
) {
    val coverByObject: Map<String, RoofCoverBatch> = roofCovers.associateBy { it.objectId }

    /** What the study overlays cost, next to the model they decorate. */
    fun stats(scene: ModelScene): PresentationStats = PresentationStats(
        modelTriangles = scene.objects.sumOf { it.triangleCount },
        modelObjects = scene.objects.size,
        modelEntities = scene.objects.count { it.hasGeometry },
        splitGlazingEntities = scene.objects.count { o -> o.parts.any { it.part.isTranslucent } && o.parts.any { !it.part.isTranslucent } },
        edgeGroups = edges.groups.size,
        mergedEdgeGroups = edges.merged.size,
        edgeSegments = edges.segmentCount,
        sharedEdgeGroups = edges.groups.count { it.isShared },
        coverBatches = roofCovers.size,
        coverTiles = roofCovers.sumOf { it.tileCount },
        coverTriangles = roofCovers.sumOf { it.triangleCount },
        coverVertices = roofCovers.sumOf { it.vertexCount },
        edgeClasses = edges.counts,
        modelBufferBytes = scene.objects.sumOf { o -> o.vertexCount.toLong() * (VERTEX_BYTES + INDEX_BYTES) },
        coverBufferBytes = roofCovers.sumOf { c -> c.vertexCount.toLong() * VERTEX_BYTES + c.indices.size.toLong() * INDEX_BYTES },
        // Each segment's two ends, position and index, uploaded twice: in its class batch and in its object's group.
        edgeBufferBytes = 2L * edges.segmentCount * 2 * (POSITION_BYTES + INDEX_BYTES),
    )

    companion object {
        /** Position (3 floats) and tangent quaternion (4 floats) per vertex, as uploaded. */
        private const val VERTEX_BYTES = 28L
        private const val POSITION_BYTES = 12L
        private const val INDEX_BYTES = 4L

        fun of(scene: ModelScene, spec: RoofCoverSpec = RoofCoverSpec.DEFAULT, savedPlot: String? = null, savedPlants: String? = null, onStep: (Int) -> Unit = {}): ScenePresentation =
            kept(scene, null, spec, savedPlot, savedPlants, onStep)

        /** … with what [store] still has of the last time. */
        internal fun kept(scene: ModelScene, store: KeptHouse?, spec: RoofCoverSpec = RoofCoverSpec.DEFAULT, savedPlot: String? = null, savedPlants: String? = null, onStep: (Int) -> Unit = {}): ScenePresentation {
            val started = System.nanoTime()
            val plot = FenceLine(scene).decode(savedPlot)
            // What the last start of the app worked out of this very house on this very plot, or null.
            val kept = store?.read(scene, plot)
            // Each of these reads the scene alone, or what stands above it: side by side they take as long as the longest.
            val edging = aside { kept?.edges ?: FeatureEdges.of(scene) }
            val covering = aside { kept?.covers ?: RoofCover.of(scene, spec) }
            val staging = aside {
                val stagePlan = StagePlan(scene)
                if (kept != null) return@aside Triple(stagePlan, kept.bricks, kept.floors)
                val slabs = scene.objects.mapNotNull { o -> RoofSlab.of(o, scene, stagePlan.walls)?.let { o.id to it } }.toMap()
                Triple(stagePlan, WallBricks.of(scene, stagePlan), FloorCast.all(scene) + FloorCast.underRoofs(slabs))
            }
            val lighting = aside {
                val lamps = RoomLight.candidates(scene)
                val joins = RoofJunctions(scene)
                Triple(lamps, joins, RoomIrradiance.bake(scene, lamps, joins))
            }
            val rest = aside { Small(scene) }
            // The ground's two pictures are painted once for the whole run of the app; the first house waits for them last.
            val pictures = aside { GroundTextures.warm() }
            val scenery = Scenery.of(scene, plot)
            val garden = Garden.build(scene, plot, scenery, PlantBed.decode(savedPlants), kept)
            onStep(37)
            val exterior = garden?.exterior ?: ExteriorLighting.of(scene, scenery)
            val facade = FacadeLightmap.bake(scene, exterior)
            onStep(48)
            val covers = covering.result()
            onStep(60)
            val edges = edging.result()
            val (stages, bricks, floors) = staging.result()
            val (lamps, joins, rooms) = lighting.result()
            onStep(72)
            val small = rest.result()
            pictures.result()
            return ScenePresentation(edges, covers, scenery, small.contact, small.services, lamps, joins, rooms, garden, small.details, exterior,
                facade, (System.nanoTime() - started) / 1_000_000, small.motions, small.bands, small.pieces, stages, bricks, floors)
        }

        /**
         * [was], the presentation of [from], for the same house in other colours and finishes; null when anything of it has
         * another shape. A coat of paint moves no wall: the edges, the blocks, the light, the garden and the mower's round
         * are the ones that stand, and the owner sees the colour without waiting for them. [garden]: the one that stands
         * now, on the plot that is wanted.
         */
        internal fun repainted(was: ScenePresentation, from: ModelScene, to: ModelScene, garden: Garden?): ScenePresentation? {
            val started = System.nanoTime()
            if (from.bounds != to.bounds || from.site != to.site || from.levels != to.levels || from.styling != to.styling || from.objects.size != to.objects.size) return null
            var roofs = false
            for ((i, b) in to.objects.withIndex()) {
                val a = from.objects[i]
                if (a.id != b.id || a.kind != b.kind || a.levelId != b.levelId || a.bounds != b.bounds || a.parts.size != b.parts.size || a.standing != b.standing || a.storey != b.storey || a.ends != b.ends) return null
                if (!a.positions.contentEquals(b.positions) || !a.tangents.contentEquals(b.tangents) || !sameRuns(a.moduleParts, b.moduleParts) || !sameRuns(a.parts, b.parts)) return null
                for ((k, p) in b.parts.withIndex()) {
                    val old = from.materials[a.parts[k].materialId]?.finishClass
                    val new = to.materials[p.materialId]?.finishClass
                    if (old == new) continue
                    // The path and the beds go by what a terrace is paved with, the lamps by where there is timber.
                    if (b.kind == "terrace" || (old?.startsWith("TIMBER") == true) != (new?.startsWith("TIMBER") == true)) return null
                    if (p.part in RoofCover.COVERED_PARTS) roofs = true
                }
            }
            val joins = RoofJunctions(to)
            if (joins.aligned.keys != was.joins.aligned.keys) return null
            return ScenePresentation(was.edges, if (roofs) RoofCover.of(to, RoofCoverSpec.DEFAULT) else was.roofCovers, was.scenery, was.contact, was.wallServices, was.roomLights,
                joins, was.roomField, garden ?: was.garden, was.details, was.exterior, was.facadeLightmap, (System.nanoTime() - started) / 1_000_000, was.motions, was.bands, was.pieces,
                was.stages, was.bricks, was.floors)
        }

        private fun sameRuns(a: List<com.buildplan.preview.scene.ScenePart>, b: List<com.buildplan.preview.scene.ScenePart>): Boolean =
            a.size == b.size && a.indices.all { a[it].part == b[it].part && a[it].first == b[it].first && a[it].count == b[it].count }

        /** What takes a millisecond each. */
        private class Small(scene: ModelScene) {
            val contact = ContactShadow.of(scene)
            val services = WallServices.of(scene)
            val motions = OpeningMotion.allOf(scene)
            val bands = com.buildplan.preview.scene.FacadeBands.owners(scene)
            val pieces = scene.objects.filter { it.hasGeometry }.mapNotNull { o -> Pieces.dataOf(o)?.let { o.id to it } }.toMap()
            val details = SeasonalDetails(scene)
        }

    }
}

/** [work] beside the caller's own, on the threads such work shares. */
internal fun <T> aside(work: () -> T): java.util.concurrent.ForkJoinTask<T> = java.util.concurrent.ForkJoinPool.commonPool().submit(java.util.concurrent.Callable { work() })

/** Its own error if it failed, as if it had been done here. A task nobody has begun yet is done by whoever asks for it. */
internal fun <T> java.util.concurrent.ForkJoinTask<T>.result(): T = try {
    get()
} catch (e: java.util.concurrent.ExecutionException) {
    throw e.cause?.let { (it as? RuntimeException)?.cause ?: it } ?: e
}

/** Counts that say whether the overlays keep a phone comfortable. */
data class PresentationStats(
    val modelTriangles: Int,
    val modelObjects: Int,
    /** Renderables before this stage: one per object with geometry. */
    val modelEntities: Int,
    /** Objects with glazing AND opaque parts: their glazing now has its own renderable, so it can stop casting shadows. */
    val splitGlazingEntities: Int,
    /** Per-object line groups: uploaded, drawn only when a class is not shown whole (isolation, selection). */
    val edgeGroups: Int,
    /** Class batches: what a layer mode actually draws. */
    val mergedEdgeGroups: Int,
    val edgeSegments: Int,
    val sharedEdgeGroups: Int,
    val coverBatches: Int,
    val coverTiles: Int,
    val coverTriangles: Int,
    val coverVertices: Int,
    val edgeClasses: Map<EdgeClass, Int>,
    /** Vertex and index bytes of the model's own surfaces, as uploaded before this stage. */
    val modelBufferBytes: Long,
    /** Added by the roof covering. */
    val coverBufferBytes: Long,
    /** Added by the feature edges. */
    val edgeBufferBytes: Long,
) {
    /** Renderables uploaded with this stage: surfaces, split glazing, both kinds of edge group, cover batches. */
    val uploadedEntities: Int get() = modelEntities + splitGlazingEntities + edgeGroups + mergedEdgeGroups + coverBatches

    /** At most this many renderables are in the scene with every layer shown and nothing selected. */
    val drawnEntitiesWholeModel: Int get() = modelEntities + splitGlazingEntities + mergedEdgeGroups + coverBatches
}
