package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.SemanticGroup
import com.buildplan.preview.scene.TangentFrames
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The module a roof covering repeats: how big a tile is, how much of it
 * shows, and how far it stands off the roof plane.
 *
 * ## Every number is a display assumption
 *
 * None of these is a fact about any building. A model states a roof's planes;
 * it does not state the gauge its tiles are laid to, and a viewer that
 * pretended to know would be inventing a construction detail. The defaults
 * are a generic interlocking-tile module, chosen for how a roof reads on a
 * phone, and apply to every pitched roof the same way.
 *
 * Metres along the roof plane; the offsets are measured along the plane's
 * normal, so a tile on a steep slope stands off it by exactly what a tile on a
 * shallow one does.
 */
data class RoofCoverSpec(
    /** Across the slope: the tile's width, and the spacing of tiles in a course. */
    val moduleWidth: Double = 0.30,
    /** Up the slope: the tile's full length, of which only [exposure] shows. */
    val moduleLength: Double = 0.42,
    /** The visible length of each course, and so the row pitch. Less than [moduleLength], or nothing laps. */
    val exposure: Double = 0.33,
    /** How far the tail's corners are drawn back to round it. Under the lap. */
    val tailRound: Double = 0.045,
    /** How high the tile's middle rises above its sides. */
    val camber: Double = 0.022,
    /**
     * How far the tile's head stands off the plane. Never zero, or it fights the plane for depth. v3.58.0: over the
     * battens the tiles hang on ([RoofCover.BATTEN_HEIGHT]).
     */
    val lift: Double = 0.034,
    /** How much higher the tail stands than the head, because it rests on the course below. */
    val step: Double = 0.02,
    /** The fraction of [moduleWidth] a trimmed tile must keep to be laid at all. */
    val minimumWidthFraction: Double = 0.25,
    /** Planes flatter than this are not tiled: a membrane roof is not a tiled roof. Degrees. */
    val minimumPitchDeg: Double = 12.0,
    /** Planes steeper than this are walls, not roofs. Degrees. */
    val maximumPitchDeg: Double = 75.0,
    /** How far a tile stops short of a chimney or a rooflight: the flashing, as a gap. */
    val blockerMargin: Double = 0.03,
) {
    init {
        for ((name, value) in listOf("moduleWidth" to moduleWidth, "moduleLength" to moduleLength, "exposure" to exposure, "lift" to lift)) {
            require(value.isFinite() && value > 1e-4) { "RoofCoverSpec $name must be a positive length in metres, was $value" }
        }
        for ((name, value) in listOf("tailRound" to tailRound, "camber" to camber, "step" to step, "blockerMargin" to blockerMargin)) {
            require(value.isFinite() && value >= 0.0) { "RoofCoverSpec $name must be a finite non-negative length, was $value" }
        }
        require(exposure < moduleLength) { "RoofCoverSpec exposure $exposure must be less than moduleLength $moduleLength, or no course laps the next" }
        require(tailRound < moduleLength - exposure + 1e-4) { "RoofCoverSpec tailRound $tailRound reaches past the lap of ${moduleLength - exposure}" }
        require(minimumWidthFraction > 0.0 && minimumWidthFraction <= 1.0) { "RoofCoverSpec minimumWidthFraction must be in (0, 1]" }
        require(minimumPitchDeg >= 0.0 && minimumPitchDeg < maximumPitchDeg && maximumPitchDeg < 90.0) { "RoofCoverSpec pitch range is invalid" }
    }

    /** The furthest any point of a tile stands off the roof plane. */
    val maximumOffset: Double get() = lift + step + camber

    companion object {
        val DEFAULT = RoofCoverSpec()
    }
}

/** Why a tile position was left empty. */
enum class TileDrop {
    /** Trimmed at the plane's edge to less than the minimum width. */
    TOO_NARROW,

    /** Part of it would lie off the roof surface: past an edge that is not straight, or over a hole the model cut. */
    OFF_SURFACE,

    /** Its plan footprint meets a chimney or a rooflight unit. */
    BLOCKED,
}

/**
 * The covering of one roof object: every tile of every coverable plane, in one
 * batch, answering with the roof's own id.
 *
 * There is no tile entity, no tile id and no tile pick. A tap on a tile is a
 * tap on the roof, and hiding the roof hides its covering through the same id
 * that hides its planes.
 */
class RoofCoverBatch(
    val objectId: String,
    /** Render-frame positions, 3 floats per vertex. */
    val positions: FloatArray,
    /** Tangent-frame quaternions, 4 floats per vertex, following each tile's curve. */
    val tangents: FloatArray,
    val indices: IntArray,
    val tileCount: Int,
    val planeCount: Int,
    val bounds: Bounds,
    val dropped: Map<TileDrop, Int>,
    /**
     * v3.58.0 (OWNER: "aby każda dachówka pojedynczo działała jako element, który się podniesie"): what makes a tile
     * one piece to the material that moves it, 8 floats per vertex — the tile's own centre in plan (render x, z), how
     * far down the tile the vertex is (0 at its head, 1 at its tail), the tile's own number in [0, 1), and the roof
     * plane's normal (x, y, z) with the height of the tile's centre (the layout `Pieces.STRIDE` names). Every vertex of a tile carries the same centre, number and normal, so
     * the tile rises, tips and lies down whole. Still no tile entity, id or pick.
     */
    val tileData: FloatArray = FloatArray(positions.size / 3 * 8),
    /** v3.58.0: the timber the tiles hang on — rafters up the slope, battens under every course — or null. */
    val structure: RoofStructureMesh? = null,
    /** v3.59.0: the sheet metal that closes the covering — along each verge, over each ridge — or null. */
    val flashing: RoofFlashingMesh? = null,
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
}

/**
 * v3.58.0 (OWNER: "pasuje, aby był drewniany strop pod dachem"), v3.59.0 (OWNER, APK 1376: "listewki dachu powinny być
 * przejrzyste pomiędzy … fizycznie model 3D prostokątów … tak że listewki przylatują jak budowanie lego"): the timber
 * of one roof's covering as real members, laid by the same course layout as its tiles — RAFTERS up the slope under
 * the roof's plane, and on them a BATTEN under the head of every course — both stopped at the openings and stacks
 * the tiles are. Each member is a box of its own with nothing between it and the next, and says of every vertex
 * which member it belongs to ([pieceData], the layout `Pieces.STRIDE` names), so the `pieces` material can bring the
 * members in one by one. Presentation like the tiles: no element, no id; the roof's id answers.
 *
 * The rafters' indices come first ([rafterIndexCount] of them), the battens' after: two draws, two moments.
 */
class RoofStructureMesh(
    val positions: FloatArray,
    val tangents: FloatArray,
    val indices: IntArray,
    val pieceData: FloatArray,
    val rafterIndexCount: Int,
    val battenCount: Int,
    val rafterCount: Int,
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
}

/**
 * v3.59.0 (OWNER, APK 1376: "z przodu i tyłu domu jest takie jakby obicie przy dachu zachodzące na elewację, bo
 * w modelu zrobiłeś kończące się dachówki bez wykończenia"): the sheet metal that closes one roof's covering — a
 * VERGE flashing along each edge of a plane that runs straight up the slope (over the tiles' ends, and down onto the
 * gable's face), and a RIDGE capping over each level top edge. Presentation like the tiles, drawn once they lie.
 */
class RoofFlashingMesh(val positions: FloatArray, val tangents: FloatArray, val indices: IntArray, val vergeCount: Int, val ridgeCount: Int) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
}

/**
 * One coverable plane of a roof: the upward faces of the roof's own compiled
 * triangles that lie in one plane, in that plane's frame.
 *
 * [across] × [up] = [normal]; `s` runs across the slope and `t` up it.
 */
class CoverPlane(
    val objectId: String,
    val origin: Vec3,
    val across: Vec3,
    val up: Vec3,
    val normal: Vec3,
    /** The plane's triangles in `(s, t)`: 6 doubles per triangle. */
    val region: DoubleArray,
    val pitchDeg: Double,
) {
    val triangleCount: Int get() = region.size / 6

    fun at(s: Double, t: Double, offset: Double): Vec3 =
        origin + across * s + up * t + normal * offset

    /** Area of the plane's surface, square metres. */
    val area: Double
        get() {
            var sum = 0.0
            for (i in 0 until triangleCount) {
                val o = i * 6
                sum += abs((region[o + 2] - region[o]) * (region[o + 5] - region[o + 1]) - (region[o + 4] - region[o]) * (region[o + 3] - region[o + 1])) / 2.0
            }
            return sum
        }

    val tMin: Double get() = (0 until triangleCount * 3).minOf { region[it * 2 + 1] }
    val tMax: Double get() = (0 until triangleCount * 3).maxOf { region[it * 2 + 1] }
    val sMin: Double get() = (0 until triangleCount * 3).minOf { region[it * 2] }
    val sMax: Double get() = (0 until triangleCount * 3).maxOf { region[it * 2] }

    /**
     * The spans of `s` the surface covers on the line at [t]: the union of
     * every triangle's crossing, merged. Exact for any outline, holes included,
     * because it is read off the triangles themselves.
     */
    fun coverage(t: Double): List<DoubleArray> {
        val spans = ArrayList<DoubleArray>()
        for (i in 0 until triangleCount) {
            val o = i * 6
            var low = Double.POSITIVE_INFINITY
            var high = Double.NEGATIVE_INFINITY
            for (e in 0 until 3) {
                val ps = region[o + e * 2]; val pt = region[o + e * 2 + 1]
                val qs = region[o + ((e + 1) % 3) * 2]; val qt = region[o + ((e + 1) % 3) * 2 + 1]
                if ((pt - t) * (qt - t) > 0.0) continue
                if (abs(qt - pt) < 1e-12) {
                    low = min(low, min(ps, qs)); high = max(high, max(ps, qs))
                } else {
                    val s = ps + (t - pt) / (qt - pt) * (qs - ps)
                    low = min(low, s); high = max(high, s)
                }
            }
            if (low <= high) spans.add(doubleArrayOf(low, high))
        }
        spans.sortBy { it[0] }
        val merged = ArrayList<DoubleArray>()
        for (span in spans) {
            val last = merged.lastOrNull()
            if (last != null && span[0] <= last[1] + MERGE_TOLERANCE) last[1] = max(last[1], span[1]) else merged.add(span.copyOf())
        }
        return merged
    }

    private companion object {
        /** Spans closer than this are one span: the shared side of two triangles. */
        const val MERGE_TOLERANCE = 1e-5
    }
}

/**
 * Lays a presentation-only tile covering over the pitched roof planes of a
 * compiled scene.
 *
 * ## Derived, and only derived
 *
 * The input is the scene's own triangles. A plane is found, not stated: the
 * upward faces of an object's ROOF or ROOF_PLANE parts, grouped by plane, with
 * a pitch between the spec's limits. Nothing here knows a gable, a ridge
 * direction, a house or a project, and nothing it produces goes back into the
 * scene: the roof's planes, its area and every quantity read off it are what
 * they were without a covering.
 *
 * ## Holes and penetrations
 *
 * A roof opening the compiler cut is a hole in the plane's triangles, so a
 * tile that would lie over it is found off the surface and trimmed to its
 * edge or dropped — the covering respects the opening because the geometry
 * does, whatever fills it (a rooflight, a dormer, a stack). A chimney or a
 * rooflight unit is also a blocker: its plan footprint, grown by the flashing
 * margin, keeps tiles off even where the compiler cut nothing (a stack
 * standing through an uncut roof). An opening's reveal is deliberately NOT a
 * blocker: a dormer's reveal spans the dormer, and would strip the dormer's
 * own roof. A tile whose trimmed outline cannot be proved to lie on the
 * surface is not laid: the covering never clips an arbitrary hole into
 * itself, it leaves a whole tile out.
 *
 * ## The tile
 *
 * Adapted from the donor viewer's curved tile: five vertices at the tail and
 * five at the head, a shallow barrel across, a rounded tail, and a tilt so the
 * tail stands on the course below — eight triangles. One adaptation: a short
 * skirt drops from the tail towards the course below (eight more triangles).
 * The donor relied on a 2048-texel shadow map and high-quality occlusion to
 * separate the courses; this viewer keeps Filament's default shadow map and
 * low-quality occlusion for the phone's sake, and the skirt makes each course
 * edge a real face the light can see. Courses are laid on a gauge that divides
 * the slope exactly; tiles in a course are aligned so the rolls run straight
 * down the slope.
 */
object RoofCover {

    /** The parts whose upward faces are roof surface. */
    val COVERED_PARTS: Set<GeometryPart> = setOf(GeometryPart.ROOF, GeometryPart.ROOF_PLANE)

    /** The parts whose footprint no tile may cross: what stands through or sits in a roof. */
    /**
     * v3.55.4: only a stack. A rooflight always stands in an opening the compiler cut, so the tiles are already trimmed
     * to its edge (and shortened along the slope); blocking its plan box as well dropped whole tiles round it, the wide
     * bare bands the OWNER saw. Its flashing collar covers the joint.
     */
    val BLOCKER_PARTS: Set<GeometryPart> = setOf(
        GeometryPart.CHIMNEY,
    )

    /** v3.55.4: a tile is shortened at an opening or a stack only while this much of its length is left. */
    const val MIN_SHORTENED_FRACTION: Double = 0.3

    /** v3.55.4: how far a shortened tile's end stays back from the place along it last proved on the surface. */
    const val SHORTEN_CLEAR_M: Double = 0.02

    const val VERTICES_ACROSS: Int = 5

    /** v3.58.0: the battens the tiles hang on: a batten's height off the plane and its width (display assumptions). */
    const val BATTEN_HEIGHT: Double = 0.03
    const val BATTEN_WIDTH: Double = 0.05

    /** v3.59.0: a rafter's section — its width, and how deep it hangs under the roof's plane (display assumptions). */
    const val RAFTER_WIDTH: Double = 0.07
    const val RAFTER_DEPTH: Double = 0.16

    /** v3.58.0: the spacing the rafters are laid at, about; fitted evenly to each plane. */
    const val RAFTER_SPACING: Double = 0.8

    /** v3.59.0: a verge flashing — how far it laps over the tiles' ends, down the gable's face, and stands off both. */
    const val VERGE_LAP_M: Double = 0.11
    const val VERGE_DROP_M: Double = 0.13
    const val VERGE_CLEAR_M: Double = 0.012

    /** v3.59.0: a ridge capping's width down each slope. */
    const val RIDGE_LAP_M: Double = 0.14

    /** v3.58.0: the least width and length of a piece of a tile cut round a rooflight or a stack. */
    const val MIN_PIECE_M: Double = 0.04

    /** v3.58.0: how far a cut tile stops short of a rooflight's collar. */
    const val INSERT_CLEAR_M: Double = 0.006

    /** Tail and head rows of the tile, then the skirt's foot. */
    const val VERTICES_PER_TILE: Int = VERTICES_ACROSS * 3

    /** Eight for the tile, eight for the skirt. */
    const val TRIANGLES_PER_TILE: Int = (VERTICES_ACROSS - 1) * 4

    /** v3.54.14: the covering triangles a phone draws per scene at most (see [of]). */
    const val TRIANGLE_BUDGET: Int = 40_000

    /** The share of trimmed tiles the first estimate allows over the area at the module ([of] then measures what is laid). */
    private const val TRIM_ALLOWANCE: Double = 0.05

    /** Plane grouping: normals within this cosine and offsets within this many metres are one plane. */
    private const val PLANE_DOT = 0.99995
    private const val PLANE_OFFSET = 0.002

    /** How far off the surface a trimmed tile may reach and still count as on it, metres. */
    private const val ON_SURFACE_TOLERANCE = 1e-4

    /** Twice the area, square metres, below which a tile triangle is not emitted: one square millimetre. */
    private const val DEGENERATE_DOUBLE_AREA = 2e-6

    /** The least a tile-top triangle may face along the plane's normal (cosine): the barrel's steepest facet is far above it. */
    private const val MIN_TOP_FACING = 0.8

    /**
     * Every roof covering in [scene], one batch per roof object that has a coverable plane.
     *
     * v3.54.14: a phone draws at most [TRIANGLE_BUDGET] covering triangles per scene. A roof whose tiles at
     * [spec]'s module would pass it (a 300 m² roof, as on a large bungalow) is laid with the module scaled up
     * uniformly — width, length, exposure and the tail's rounding by one factor — until the estimate fits; the
     * module is a display assumption, so every plane of the scene takes the same larger tile and nothing of the
     * roof changes. A roof within the budget is laid exactly at [spec].
     */
    fun of(scene: ModelScene, spec: RoofCoverSpec = RoofCoverSpec.DEFAULT): List<RoofCoverBatch> {
        val blockers = blockersOf(scene)
        val inserts = insertsOf(scene)
        var laid = withinBudget(scene, spec)
        val lay = { s: RoofCoverSpec -> scene.objects.mapNotNull { obj -> val planes = planesOf(obj, s); if (planes.isEmpty()) null else cover(obj.id, planes, s, blockers, inserts) } }
        // v3.54.21: the estimate is held against what is actually laid. A roof of many small planes trims more tiles at
        // its edges than the estimate allows for (a 38 m house of many gables came out at 40 320 triangles against the
        // 40 000 budget): the module is then scaled up once more, by the measured excess, uniformly as before
        var batches = lay(laid)
        repeat(4) {
            val triangles = batches.sumOf { it.triangleCount }
            if (triangles <= TRIANGLE_BUDGET) return batches
            laid = scaled(laid, sqrt(triangles.toDouble() / TRIANGLE_BUDGET) * 1.01)
            batches = lay(laid)
        }
        return batches
    }

    private fun scaled(spec: RoofCoverSpec, k: Double): RoofCoverSpec =
        spec.copy(moduleWidth = spec.moduleWidth * k, moduleLength = spec.moduleLength * k, exposure = spec.exposure * k, tailRound = spec.tailRound * k)

    /** [spec], or [spec] with its module scaled so that the scene's estimated covering fits [TRIANGLE_BUDGET]. */
    fun withinBudget(scene: ModelScene, spec: RoofCoverSpec = RoofCoverSpec.DEFAULT): RoofCoverSpec {
        val area = scene.objects.flatMap { planesOf(it, spec) }.sumOf { it.area }
        // the estimate a laid covering stays under: the tiles of the area at the module, 5 % trimmed, ten spare
        val estimate = (area / (spec.moduleWidth * spec.exposure) * (1 + TRIM_ALLOWANCE) + 10) * TRIANGLES_PER_TILE
        if (estimate <= TRIANGLE_BUDGET) return spec
        // the ten spare tiles do not shrink with the module: the factor that makes the scaled estimate fit, not the one
        // that scales the whole estimate down (which left the spare tiles over the budget)
        val tiles = area / (spec.moduleWidth * spec.exposure) * (1 + TRIM_ALLOWANCE)
        val room = TRIANGLE_BUDGET.toDouble() / TRIANGLES_PER_TILE - 10
        val k = sqrt(tiles / max(1.0, room)) * 1.0001
        return scaled(spec, k)
    }

    /** The coverable planes of one object, in first-triangle order. */
    fun planesOf(obj: SceneObject, spec: RoofCoverSpec = RoofCoverSpec.DEFAULT): List<CoverPlane> {
        class Cluster(val normal: Vec3, val offset: Double) {
            val triangles = ArrayList<Array<Vec3>>()
            var weighted = Vec3.ZERO
        }
        val clusters = ArrayList<Cluster>()
        for (part in obj.parts) {
            if (part.part !in COVERED_PARTS || part.semanticGroup == SemanticGroup.FLAT_ROOF) continue
            for (t in 0 until part.count / 3) {
                val base = (part.first + t * 3) * 3
                val a = vertex(obj.positions, base)
                val b = vertex(obj.positions, base + 3)
                val c = vertex(obj.positions, base + 6)
                val cross = (b - a) cross (c - a)
                val doubleArea = cross.length
                if (doubleArea <= DEGENERATE_DOUBLE_AREA) continue
                val n = cross * (1.0 / doubleArea)
                if (n.y <= 0.0) continue
                val pitch = Math.toDegrees(acos(n.y.coerceIn(-1.0, 1.0)))
                if (pitch < spec.minimumPitchDeg || pitch > spec.maximumPitchDeg) continue
                val offset = n dot a
                val cluster = clusters.firstOrNull { (it.normal dot n) > PLANE_DOT && abs(it.offset - offset) < PLANE_OFFSET }
                    ?: Cluster(n, offset).also { clusters.add(it) }
                cluster.triangles.add(arrayOf(a, b, c))
                cluster.weighted = cluster.weighted + cross
            }
        }
        return clusters.mapNotNull { cluster ->
            val n = cluster.weighted.normalized()
            val horizontal = sqrt(n.x * n.x + n.z * n.z)
            if (horizontal <= 1e-9) return@mapNotNull null
            // Steepest ascent in the plane — world up projected onto it — and the direction across it.
            val up = (Vec3.UP - n * n.y) * (1.0 / horizontal)
            val across = up cross n
            val origin = cluster.triangles.first()[0]
            val region = DoubleArray(cluster.triangles.size * 6)
            for ((i, tri) in cluster.triangles.withIndex()) {
                for (v in 0 until 3) {
                    val d = tri[v] - origin
                    region[i * 6 + v * 2] = d dot across
                    region[i * 6 + v * 2 + 1] = d dot up
                }
            }
            CoverPlane(obj.id, origin, across, up, n, region, Math.toDegrees(acos(n.y.coerceIn(-1.0, 1.0))))
        }
    }

    /** The bounds of every chimney, rooflight and roof-opening part in [scene]. */
    fun blockersOf(scene: ModelScene): List<Bounds> = scene.objects.flatMap { obj ->
        obj.parts.filter { it.part in BLOCKER_PARTS && it.count > 0 }.map { part ->
            var b = Bounds.EMPTY
            for (v in 0 until part.count) b = b.union(Bounds.around(vertex(obj.positions, (part.first + v) * 3)))
            b
        }
    }

    /** Lays the tiles of [planes] into one batch for [objectId]. */
    fun cover(objectId: String, planes: List<CoverPlane>, spec: RoofCoverSpec, blockers: List<Bounds>, inserts: List<FloatArray> = emptyList()): RoofCoverBatch? {
        val batch = Batch(spec, blockers, inserts)
        for (plane in planes) batch.coverPlane(plane)
        return batch.build(objectId, planes.size)
    }

    /**
     * v3.58.0 (OWNER: "przy oknach dachowych jest źle dachówka zrobiona, powinna ładnie dolegać do okien, nawet jak ma
     * być przycięta"): what sits IN a roof plane — each rooflight unit's fixed pieces (its frame and its flashing
     * collar), as the render-frame positions the model already draws. The tiles are cut to the rectangle they make on
     * the plane: a tile beside the unit is narrowed, one below or above it shortened, square to the unit, instead of
     * being trimmed to the opening's edge with a slanted cut.
     */
    fun insertsOf(scene: ModelScene): List<FloatArray> = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.ROOFLIGHT_FRAME } }.mapNotNull { obj ->
        val fixed = obj.parts.filter { it.motion == null && it.count > 0 && !it.part.isTranslucent }
        if (fixed.isEmpty()) null else {
            val out = ArrayList<Float>()
            for (part in fixed) for (v in 0 until part.count) for (k in 0 until 3) out.add(obj.positions[(part.first + v) * 3 + k])
            out.toFloatArray()
        }
    }

    private fun vertex(positions: FloatArray, offset: Int): Vec3 =
        Vec3(positions[offset].toDouble(), positions[offset + 1].toDouble(), positions[offset + 2].toDouble())

    private class Batch(private val spec: RoofCoverSpec, private val blockers: List<Bounds>, private val inserts: List<FloatArray> = emptyList()) {
        val positions = ArrayList<Float>()
        val tangents = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val tileData = ArrayList<Float>()
        val structure = StructureBuilder()
        val flashing = FlashingBuilder()
        var tiles = 0

        /** A piece of a tile: the stretch of `s` it keeps, and the whole tile's own head and tail (its shape is the whole tile's). */
        private class Piece(val s0: Double, val s1: Double, val head: Double, val tail: Double)

        /**
         * The rectangles of `(s, t)` on [plane] no tile may cover, as (s0, s1, t0, t1): a stack's plan box lifted
         * onto the plane (a stack stands plumb through it), and a rooflight unit's own pieces projected onto it (a
         * unit lies in it). Only what stands at this plane; grown by the gap a tile keeps to each.
         */
        private fun keepOuts(plane: CoverPlane): List<DoubleArray> {
            val out = ArrayList<DoubleArray>()
            val det = plane.across.x * plane.up.z - plane.across.z * plane.up.x
            if (abs(det) > 1e-6) for (b in blockers) {
                var s0 = Double.POSITIVE_INFINITY; var s1 = Double.NEGATIVE_INFINITY
                var t0 = Double.POSITIVE_INFINITY; var t1 = Double.NEGATIVE_INFINITY
                var y0 = Double.POSITIVE_INFINITY; var y1 = Double.NEGATIVE_INFINITY
                for (x in listOf(b.min.x, b.max.x)) for (z in listOf(b.min.z, b.max.z)) {
                    val dx = x - plane.origin.x
                    val dz = z - plane.origin.z
                    val sv = (dx * plane.up.z - dz * plane.up.x) / det
                    val tv = (plane.across.x * dz - plane.across.z * dx) / det
                    val y = plane.origin.y + plane.across.y * sv + plane.up.y * tv
                    s0 = min(s0, sv); s1 = max(s1, sv); t0 = min(t0, tv); t1 = max(t1, tv); y0 = min(y0, y); y1 = max(y1, y)
                }
                val m = spec.blockerMargin
                if (b.max.y < y0 - m || b.min.y > y1 + spec.maximumOffset + m) continue
                // a tile stands off the plane along its normal, so above a plumb stack it leans down the slope towards it
                val lean = spec.maximumOffset * kotlin.math.tan(Math.toRadians(plane.pitchDeg))
                // the margin is a distance in plan: longer measured up the slope
                val mt = m / max(0.2, kotlin.math.hypot(plane.up.x, plane.up.z))
                out.add(doubleArrayOf(s0 - m, s1 + m, t0 - mt, t1 + mt + lean))
            }
            for (points in inserts) {
                var s0 = Double.POSITIVE_INFINITY; var s1 = Double.NEGATIVE_INFINITY
                var t0 = Double.POSITIVE_INFINITY; var t1 = Double.NEGATIVE_INFINITY
                var near = Double.POSITIVE_INFINITY
                for (v in 0 until points.size / 3) {
                    val d = vertex(points, v * 3) - plane.origin
                    val sv = d dot plane.across
                    val tv = d dot plane.up
                    near = min(near, abs(d dot plane.normal))
                    s0 = min(s0, sv); s1 = max(s1, sv); t0 = min(t0, tv); t1 = max(t1, tv)
                }
                // a unit of another plane stands far off this one
                if (near > 0.05) continue
                out.add(doubleArrayOf(s0 - INSERT_CLEAR_M, s1 + INSERT_CLEAR_M, t0 - INSERT_CLEAR_M, t1 + INSERT_CLEAR_M))
            }
            return out.filter { it[0] < plane.sMax && it[1] > plane.sMin && it[2] < plane.tMax && it[3] > plane.tMin }
        }

        /** [piece] (s0, s1, t0, t1) with [rect] taken out of it: what is left below, above and beside it. */
        private fun without(piece: DoubleArray, rect: DoubleArray): List<DoubleArray> {
            if (rect[0] >= piece[1] || rect[1] <= piece[0] || rect[2] >= piece[3] || rect[3] <= piece[2]) return listOf(piece)
            val out = ArrayList<DoubleArray>(4)
            if (rect[2] > piece[2]) out.add(doubleArrayOf(piece[0], piece[1], piece[2], rect[2]))
            if (rect[3] < piece[3]) out.add(doubleArrayOf(piece[0], piece[1], rect[3], piece[3]))
            val lo = max(piece[2], rect[2])
            val hi = min(piece[3], rect[3])
            if (rect[0] > piece[0]) out.add(doubleArrayOf(piece[0], rect[0], lo, hi))
            if (rect[1] < piece[1]) out.add(doubleArrayOf(rect[1], piece[1], lo, hi))
            return out
        }
        val dropped = LinkedHashMap<TileDrop, Int>().apply { TileDrop.entries.forEach { put(it, 0) } }

        private fun drop(reason: TileDrop) { dropped[reason] = dropped.getValue(reason) + 1 }

        fun coverPlane(plane: CoverPlane) {
            val tMin = plane.tMin
            val tMax = plane.tMax
            val sMin = plane.sMin
            val sMax = plane.sMax
            val slope = tMax - tMin
            val width = sMax - sMin
            if (slope <= 1e-4 || width <= 1e-4) return
            val inset = 1e-5
            fun inside(t: Double): Double = t.coerceIn(tMin + inset, tMax - inset)
            val vertexTs = (0 until plane.triangleCount * 3).map { plane.region[it * 2 + 1] }.distinct().sorted()

            val rowCount = max(1, ceil(slope / spec.exposure - 1e-9).toInt())
            val gauge = slope / rowCount
            val columnCount = max(1, ceil(width / spec.moduleWidth - 1e-9).toInt())
            val keepOut = keepOuts(plane)
            structure.lay(plane, spec, keepOut, rowCount, gauge)
            flashing.lay(plane, spec)

            for (row in 0 until rowCount) {
                val tail = tMin + row * gauge
                val head = min(tail + spec.moduleLength, tMax)
                val length = head - tail
                if (length <= 1e-4) continue
                val round = min(spec.tailRound, length / 2.0)

                val tailCoverage = intersect(plane.coverage(inside(tail)), plane.coverage(inside(tail + round)))
                val headCoverage = plane.coverage(inside(head))
                // Every place along the row where the outline may bend, and
                // between them, so a trimmed tile is proved to lie on the
                // surface along its whole length rather than at its two ends.
                val marks = (listOf(tail, tail + round, head) + vertexTs.filter { it > tail && it < head }).distinct().sorted()
                val samples = (marks + marks.zipWithNext { a, b -> (a + b) / 2.0 }).distinct().sorted()
                val sampleCoverage = samples.map { plane.coverage(inside(it)) }

                for (column in 0 until columnCount) {
                    val start = sMin + column * spec.moduleWidth
                    val end = start + spec.moduleWidth
                    val hit = keepOut.filter { it[0] < end && it[1] > start && it[2] < head && it[3] > tail }
                    if (hit.isEmpty()) {
                        layTile(plane, start, tail, head, round, tailCoverage, headCoverage, samples, sampleCoverage)
                        continue
                    }
                    // v3.58.0: a tile that meets a rooflight or a stack is cut square to it — what is left of it below,
                    // above and beside the unit is laid, each piece keeping the whole tile's shape, centre and number
                    var pieces = listOf(doubleArrayOf(start, end, tail, head))
                    for (rect in hit) pieces = pieces.flatMap { without(it, rect) }
                    var laidAny = false
                    for (piece in pieces) {
                        if (piece[1] - piece[0] < MIN_PIECE_M || piece[3] - piece[2] < MIN_PIECE_M) continue
                        val t0 = piece[2]
                        val t1 = piece[3]
                        val r = if (t0 <= tail + 1e-9) min(round, (t1 - t0) / 2.0) else 0.0
                        val pieceTail = if (r > 0.0) intersect(plane.coverage(inside(t0)), plane.coverage(inside(t0 + r))) else plane.coverage(inside(t0))
                        val pieceMarks = (listOf(t0, t0 + r, t1) + vertexTs.filter { it > t0 && it < t1 }).distinct().sorted()
                        val pieceSamples = (pieceMarks + pieceMarks.zipWithNext { a, b -> (a + b) / 2.0 }).distinct().sorted()
                        if (tryTile(plane, start, t0, t1, r, pieceTail, plane.coverage(inside(t1)), pieceSamples, pieceSamples.map { plane.coverage(inside(it)) }, Piece(piece[0], piece[1], head, tail)) == null) laidAny = true
                    }
                    if (!laidAny) drop(TileDrop.BLOCKED)
                }
            }
        }

        /**
         * v3.55.4 (OWNER: "zbyt duże pasy przerw" round rooflights): a tile that cannot lie whole — its course runs into
         * an opening or a stack — is shortened to the last place along it that is proved on the surface and clear,
         * from its head down (the course below an opening) or from its tail up (the course above one), as long as at
         * least [MIN_SHORTENED_FRACTION] of it is left. Only when neither fits is it left out, as before.
         */
        private fun layTile(
            plane: CoverPlane,
            start: Double,
            tail: Double,
            head: Double,
            round: Double,
            tailCoverage: List<DoubleArray>,
            headCoverage: List<DoubleArray>,
            samples: List<Double>,
            sampleCoverage: List<List<DoubleArray>>,
        ) {
            val whole = tryTile(plane, start, tail, head, round, tailCoverage, headCoverage, samples, sampleCoverage) ?: return
            if (whole != TileDrop.OFF_SURFACE && whole != TileDrop.BLOCKED) return drop(whole)
            val shortest = (head - tail) * MIN_SHORTENED_FRACTION
            val inRange = samples.indices.filter { samples[it] > tail + 1e-6 && samples[it] < head - 1e-6 }
            for (k in inRange.reversed()) {
                // a step clear of the place proved on the surface, so the shortened end never sits on the cut's edge
                val h = samples[k] - SHORTEN_CLEAR_M
                if (h - tail < shortest) break
                val keep = samples.filter { it < h - 1e-9 } + h
                if (tryTile(plane, start, tail, h, min(round, (h - tail) / 2.0), tailCoverage, plane.coverage(h), keep, keep.map { plane.coverage(it) }) == null) return
            }
            for (k in inRange) {
                val t = samples[k] + SHORTEN_CLEAR_M
                if (head - t < shortest) break
                val r = min(round, (head - t) / 2.0)
                val keep = listOf(t, t + r) + samples.filter { it > t + r + 1e-9 }
                if (tryTile(plane, start, t, head, r, intersect(plane.coverage(t), plane.coverage(t + r)), headCoverage, keep, keep.map { plane.coverage(it) }) == null) return
            }
            drop(whole)
        }

        /** Lays one tile and returns null, or lays nothing and returns why. */
        private fun tryTile(
            plane: CoverPlane,
            start: Double,
            tail: Double,
            head: Double,
            round: Double,
            tailCoverage: List<DoubleArray>,
            headCoverage: List<DoubleArray>,
            samples: List<Double>,
            sampleCoverage: List<List<DoubleArray>>,
            piece: Piece? = null,
        ): TileDrop? {
            val w = spec.moduleWidth
            val end = start + w
            val centre = start + w / 2.0
            val lo = piece?.s0 ?: start
            val hi = piece?.s1 ?: end
            val tailSpan = bestSpan(tailCoverage, lo, hi) ?: return TileDrop.OFF_SURFACE
            val headSpan = bestSpan(headCoverage, lo, hi) ?: return TileDrop.OFF_SURFACE
            val n = VERTICES_ACROSS
            val tailT = DoubleArray(n)
            val tailS = DoubleArray(n)
            val headS = DoubleArray(n)
            for (i in 0 until n) {
                val nominal = lo + (hi - lo) * i / (n - 1)
                val x = ((nominal - centre) * 2.0 / w).coerceIn(-1.0, 1.0)
                tailT[i] = tail + round * (1.0 - sqrt(max(0.0, 1.0 - x * x)))
                tailS[i] = nominal.coerceIn(tailSpan[0], tailSpan[1])
                headS[i] = nominal.coerceIn(headSpan[0], headSpan[1])
            }
            val tailWidth = tailS[n - 1] - tailS[0]
            val headWidth = headS[n - 1] - headS[0]
            if ((tailWidth + headWidth) / 2.0 < (if (piece != null) MIN_PIECE_M else spec.minimumWidthFraction * w)) return TileDrop.TOO_NARROW

            for ((k, t) in samples.withIndex()) {
                val f = ((t - tail) / (head - tail)).coerceIn(0.0, 1.0)
                val left = tailS[0] + (headS[0] - tailS[0]) * f
                val right = tailS[n - 1] + (headS[n - 1] - tailS[n - 1]) * f
                val covered = sampleCoverage[k].any { it[0] - ON_SURFACE_TOLERANCE <= left && right <= it[1] + ON_SURFACE_TOLERANCE }
                if (!covered) return TileDrop.OFF_SURFACE
            }

            val first = positions.size / 3
            val tilt = -spec.step / spec.moduleLength
            // the whole tile's own head and tail: a piece keeps the shape, the centre and the number of the tile it is cut from
            val shapeHead = piece?.head ?: head
            val shapeTail = piece?.tail ?: tail
            val middle = plane.at(centre, (shapeTail + shapeHead) / 2.0, 0.0)
            val number = tileNumber(middle)
            fun emit(p: Vec3, normal: Vec3, t: Double) {
                positions.add(p.x.toFloat()); positions.add(p.y.toFloat()); positions.add(p.z.toFloat())
                val q = TangentFrames.fromNormal(normal)
                tangents.add(q[0]); tangents.add(q[1]); tangents.add(q[2]); tangents.add(q[3])
                tileData.add(middle.x.toFloat()); tileData.add(middle.z.toFloat())
                tileData.add(((shapeHead - t) / spec.moduleLength).coerceIn(0.0, 1.0).toFloat()); tileData.add(number)
                tileData.add(plane.normal.x.toFloat()); tileData.add(plane.normal.y.toFloat()); tileData.add(plane.normal.z.toFloat()); tileData.add(middle.y.toFloat())
            }
            fun barrelAt(s: Double): Pair<Double, Double> {
                val x = ((s - centre) * 2.0 / w).coerceIn(-1.0, 1.0)
                return spec.camber * (1.0 - x * x) to x
            }
            fun vertex(s: Double, t: Double) {
                val (barrel, x) = barrelAt(s)
                val offset = spec.lift + spec.step * (shapeHead - t) / spec.moduleLength + barrel
                // The surface's own normal, from its slope along and across the tile.
                val dBarrel = -4.0 * spec.camber * x / w
                emit(plane.at(s, t, offset), (plane.normal - plane.up * tilt - plane.across * dBarrel).normalized(), t)
            }
            for (i in 0 until n) vertex(tailS[i], tailT[i])
            for (i in 0 until n) vertex(headS[i], head)
            // The skirt's foot: under the tail, down to the course below
            // (whose surface there stands higher than lift / 2 + barrel), facing
            // down the slope.
            val skirtNormal = (plane.up * -1.0 + plane.normal * 0.25).normalized()
            for (i in 0 until n) {
                val (barrel, _) = barrelAt(tailS[i])
                emit(plane.at(tailS[i], tailT[i], spec.lift * 0.5 + barrel), skirtNormal, tailT[i])
            }

            // Wound about the plane's normal: across × up = normal, so each
            // triangle faces up out of the roof and back-face culling keeps it.
            for (i in 0 until n - 1) {
                val tailA = first + i
                val tailB = first + i + 1
                val headA = first + n + i
                val headB = first + n + i + 1
                triangle(tailA, tailB, headB, plane.normal)
                triangle(tailA, headB, headA, plane.normal)
            }
            // The skirt faces down the slope: (top, foot, next foot) and
            // (top, next foot, next top) both turn about -up.
            for (i in 0 until n - 1) {
                val topA = first + i
                val topB = first + i + 1
                val footA = first + 2 * n + i
                val footB = first + 2 * n + i + 1
                triangle(topA, footA, footB, null)
                triangle(topA, footB, topB, null)
            }
            tiles++
            return null
        }

        /**
         * Emits a triangle unless it is degenerate. A tile-top triangle
         * ([facing] set) must also face out of the plane: where trimming
         * clamps neighbouring vertices to the same edge, what is left between
         * them is a sliver standing on its side, and it is skipped rather
         * than baked into a fin along the roof's edge.
         */
        private fun triangle(a: Int, b: Int, c: Int, facing: Vec3?) {
            val pa = Vec3(positions[a * 3].toDouble(), positions[a * 3 + 1].toDouble(), positions[a * 3 + 2].toDouble())
            val pb = Vec3(positions[b * 3].toDouble(), positions[b * 3 + 1].toDouble(), positions[b * 3 + 2].toDouble())
            val pc = Vec3(positions[c * 3].toDouble(), positions[c * 3 + 1].toDouble(), positions[c * 3 + 2].toDouble())
            val cross = (pb - pa) cross (pc - pa)
            val doubleArea = cross.length
            if (doubleArea <= DEGENERATE_DOUBLE_AREA) return
            if (facing != null && (cross dot facing) / doubleArea < MIN_TOP_FACING) return
            indices.add(a); indices.add(b); indices.add(c)
        }

        /** A tile's own number in [0, 1), from where its middle is: the same tile, the same number, every time. */
        private fun tileNumber(middle: Vec3): Float {
            val v = kotlin.math.sin(middle.x * 12.9898 + middle.y * 37.719 + middle.z * 78.233) * 43758.5453
            return (v - kotlin.math.floor(v)).toFloat().coerceIn(0f, 0.999f)
        }

        fun build(objectId: String, planeCount: Int): RoofCoverBatch? {
            if (tiles == 0 || indices.isEmpty()) return null
            var bounds = Bounds.EMPTY
            for (v in 0 until positions.size / 3) {
                bounds = bounds.union(Bounds.around(Vec3(positions[v * 3].toDouble(), positions[v * 3 + 1].toDouble(), positions[v * 3 + 2].toDouble())))
            }
            return RoofCoverBatch(
                objectId = objectId,
                positions = positions.toFloatArray(),
                tangents = tangents.toFloatArray(),
                indices = indices.toIntArray(),
                tileCount = tiles,
                planeCount = planeCount,
                bounds = bounds,
                dropped = dropped.toMap(),
                tileData = tileData.toFloatArray(),
                structure = structure.build(),
                flashing = flashing.build(),
            )
        }
    }

    /**
     * v3.58.0 / v3.59.0: lays the timber of each plane by the plane's own course layout — rafters up the slope under
     * the plane, a batten on them under the head of every course — on the surface the tiles are proved on, stopped
     * at the same keep-outs. Every member a box of its own, with its own piece data.
     */
    private class StructureBuilder {
        private class Part {
            val positions = ArrayList<Float>()
            val tangents = ArrayList<Float>()
            val data = ArrayList<Float>()
            val indices = ArrayList<Int>()
            var count = 0
        }

        private val rafters = Part()
        private val battens = Part()

        fun lay(plane: CoverPlane, spec: RoofCoverSpec, keepOut: List<DoubleArray>, rowCount: Int, gauge: Double) {
            val tMin = plane.tMin
            val tMax = plane.tMax
            val inset = 1e-5
            fun inside(t: Double): Double = t.coerceIn(tMin + inset, tMax - inset)
            // rafters: up the slope, course by course, wherever the surface carries their whole width
            val width = plane.sMax - plane.sMin
            val lines = max(1, kotlin.math.round(width / RAFTER_SPACING).toInt())
            val pitch = width / lines
            val half = RAFTER_WIDTH / 2.0
            for (k in 0 until lines) {
                val c = plane.sMin + pitch * (k + 0.5)
                var from: Double? = null
                for (row in 0..rowCount) {
                    val t0 = tMin + row * gauge
                    val t1 = min(t0 + gauge, tMax)
                    val carried = row < rowCount && listOf(t0, (t0 + t1) / 2.0, t1).all { t -> plane.coverage(inside(t)).any { it[0] <= c - half && c + half <= it[1] } } &&
                        keepOut.none { it[0] < c + half && it[1] > c - half && it[2] < t1 && it[3] > t0 }
                    if (carried && from == null) from = t0
                    if (!carried && from != null) {
                        box(rafters, plane, c - half, c + half, max(from, tMin + 0.03), min(t0, tMax - 0.02), -RAFTER_DEPTH, 0.0)
                        from = null
                    }
                }
            }
            // battens: one under the head of every course, across the surface it lies on, short of every edge
            val laid = HashSet<Long>()
            for (row in 0 until rowCount) {
                val top = min(tMin + row * gauge + spec.moduleLength, tMax) - 0.012
                val bottom = top - BATTEN_WIDTH
                if (bottom <= tMin || !laid.add(kotlin.math.round(top * 1000).toLong())) continue
                var spans = intersect(plane.coverage(inside(bottom)), plane.coverage(inside(top))).map { doubleArrayOf(it[0] + 0.04, it[1] - 0.04) }
                // a batten stops under the tiles, a little short of where they are cut
                for (rect in keepOut) if (rect[2] < top && rect[3] > bottom) spans = spans.flatMap { sp ->
                    listOf(doubleArrayOf(sp[0], min(sp[1], rect[0] - BATTEN_WIDTH)), doubleArrayOf(max(sp[0], rect[1] + BATTEN_WIDTH), sp[1]))
                }
                for (sp in spans) {
                    if (sp[1] - sp[0] < 0.05) continue
                    box(battens, plane, sp[0], sp[1], bottom, top, 0.0, BATTEN_HEIGHT)
                }
            }
        }

        /** A box on the plane, `s0..s1` across, `t0..t1` up, `o0..o1` off it: all six faces, one piece. */
        private fun box(part: Part, plane: CoverPlane, s0: Double, s1: Double, t0: Double, t1: Double, o0: Double, o1: Double) {
            if (s1 - s0 <= 1e-4 || t1 - t0 <= 1e-4) return
            fun p(s: Double, t: Double, o: Double) = plane.at(s, t, o)
            val centre = p((s0 + s1) / 2.0, (t0 + t1) / 2.0, (o0 + o1) / 2.0)
            val number = Pieces.numberOf(centre.x, centre.y, centre.z)
            fun quad(a: Vec3, b: Vec3, c: Vec3, d: Vec3, normal: Vec3) {
                val first = part.positions.size / 3
                val q = TangentFrames.fromNormal(normal)
                for (v in listOf(a, b, c, d)) {
                    part.positions.add(v.x.toFloat()); part.positions.add(v.y.toFloat()); part.positions.add(v.z.toFloat())
                    part.tangents.add(q[0]); part.tangents.add(q[1]); part.tangents.add(q[2]); part.tangents.add(q[3])
                    part.data.add(centre.x.toFloat()); part.data.add(centre.z.toFloat()); part.data.add(0f); part.data.add(number)
                    part.data.add(plane.normal.x.toFloat()); part.data.add(plane.normal.y.toFloat()); part.data.add(plane.normal.z.toFloat()); part.data.add(centre.y.toFloat())
                }
                // wound to face along [normal]
                val facing = (((b - a) cross (c - a)) dot normal) >= 0.0
                if (facing) part.indices.addAll(listOf(first, first + 1, first + 2, first, first + 2, first + 3)) else part.indices.addAll(listOf(first, first + 2, first + 1, first, first + 3, first + 2))
            }
            quad(p(s0, t0, o1), p(s1, t0, o1), p(s1, t1, o1), p(s0, t1, o1), plane.normal)
            quad(p(s0, t0, o0), p(s1, t0, o0), p(s1, t1, o0), p(s0, t1, o0), plane.normal * -1.0)
            quad(p(s0, t0, o0), p(s1, t0, o0), p(s1, t0, o1), p(s0, t0, o1), plane.up * -1.0)
            quad(p(s0, t1, o0), p(s1, t1, o0), p(s1, t1, o1), p(s0, t1, o1), plane.up)
            quad(p(s0, t0, o0), p(s0, t1, o0), p(s0, t1, o1), p(s0, t0, o1), plane.across * -1.0)
            quad(p(s1, t0, o0), p(s1, t1, o0), p(s1, t1, o1), p(s1, t0, o1), plane.across)
            part.count++
        }

        fun build(): RoofStructureMesh? {
            if (rafters.indices.isEmpty() && battens.indices.isEmpty()) return null
            val shift = rafters.positions.size / 3
            return RoofStructureMesh(
                positions = (rafters.positions + battens.positions).toFloatArray(),
                tangents = (rafters.tangents + battens.tangents).toFloatArray(),
                indices = (rafters.indices + battens.indices.map { it + shift }).toIntArray(),
                pieceData = (rafters.data + battens.data).toFloatArray(),
                rafterIndexCount = rafters.indices.size,
                battenCount = battens.count,
                rafterCount = rafters.count,
            )
        }
    }

    /**
     * v3.59.0: lays the sheet metal that closes each plane's covering. A side of the plane that runs straight up the
     * slope at the plane's own edge is a VERGE: a flashing over the tiles' ends there and down the gable's face. A
     * level top edge is a RIDGE: a capping down the slope from it, carried on to where the two slopes' cappings meet.
     */
    private class FlashingBuilder {
        private val positions = ArrayList<Float>()
        private val tangents = ArrayList<Float>()
        private val indices = ArrayList<Int>()
        private var verges = 0
        private var ridges = 0

        fun lay(plane: CoverPlane, spec: RoofCoverSpec) {
            val tMin = plane.tMin
            val tMax = plane.tMax
            if (tMax - tMin < 0.5) return
            val over = spec.maximumOffset + 0.006
            val samples = (1..9).map { tMin + (tMax - tMin) * it / 10.0 }.map { plane.coverage(it) }
            // a verge: the surface's first (last) span begins (ends) at the plane's own side, all the way up
            if (samples.all { sp -> sp.isNotEmpty() && abs(sp.first()[0] - plane.sMin) < 0.02 }) verge(plane, plane.sMin, -1.0, over)
            if (samples.all { sp -> sp.isNotEmpty() && abs(sp.last()[1] - plane.sMax) < 0.02 }) verge(plane, plane.sMax, 1.0, over)
            // a ridge: a level top edge at least a rafter bay long
            val lean = over * kotlin.math.tan(Math.toRadians(plane.pitchDeg))
            for (sp in plane.coverage(tMax - 0.01)) {
                if (sp[1] - sp[0] < RAFTER_SPACING) continue
                quad(plane.at(sp[0], tMax - RIDGE_LAP_M, over), plane.at(sp[1], tMax - RIDGE_LAP_M, over), plane.at(sp[1], tMax + lean, over), plane.at(sp[0], tMax + lean, over), plane.normal)
                // its lower edge turned down onto the tiles
                quad(plane.at(sp[0], tMax - RIDGE_LAP_M, spec.lift), plane.at(sp[1], tMax - RIDGE_LAP_M, spec.lift), plane.at(sp[1], tMax - RIDGE_LAP_M, over), plane.at(sp[0], tMax - RIDGE_LAP_M, over), plane.up * -1.0)
                ridges++
            }
        }

        /** The flashing along the side at [s], the gable to the [out] side of it (−1 towards smaller s, +1 larger). */
        private fun verge(plane: CoverPlane, s: Double, out: Double, over: Double) {
            val t0 = plane.tMin - 0.01
            val t1 = plane.tMax
            val edge = s + out * VERGE_CLEAR_M
            val inner = s - out * VERGE_LAP_M
            // over the tiles' ends
            quad(plane.at(inner, t0, over), plane.at(edge, t0, over), plane.at(edge, t1, over), plane.at(inner, t1, over), plane.normal)
            // its inner edge turned down onto the tiles
            quad(plane.at(inner, t0, over - 0.02), plane.at(inner, t1, over - 0.02), plane.at(inner, t1, over), plane.at(inner, t0, over), plane.across * -out)
            // down the gable's face
            quad(plane.at(edge, t0, -VERGE_DROP_M), plane.at(edge, t1, -VERGE_DROP_M), plane.at(edge, t1, over), plane.at(edge, t0, over), plane.across * out)
            // closed at the eave
            quad(plane.at(inner, t0, over - 0.02), plane.at(edge, t0, over - 0.02), plane.at(edge, t0, over), plane.at(inner, t0, over), plane.up * -1.0)
            verges++
        }

        private fun quad(a: Vec3, b: Vec3, c: Vec3, d: Vec3, normal: Vec3) {
            val first = positions.size / 3
            val q = TangentFrames.fromNormal(normal)
            for (v in listOf(a, b, c, d)) {
                positions.add(v.x.toFloat()); positions.add(v.y.toFloat()); positions.add(v.z.toFloat())
                tangents.add(q[0]); tangents.add(q[1]); tangents.add(q[2]); tangents.add(q[3])
            }
            val facing = (((b - a) cross (c - a)) dot normal) >= 0.0
            if (facing) indices.addAll(listOf(first, first + 1, first + 2, first, first + 2, first + 3)) else indices.addAll(listOf(first, first + 2, first + 1, first, first + 3, first + 2))
        }

        fun build(): RoofFlashingMesh? =
            if (indices.isEmpty()) null else RoofFlashingMesh(positions.toFloatArray(), tangents.toFloatArray(), indices.toIntArray(), verges, ridges)
    }

    /** The span among [spans] that overlaps `[start, end]` most, or null when none does. */
    private fun bestSpan(spans: List<DoubleArray>, start: Double, end: Double): DoubleArray? {
        var best: DoubleArray? = null
        var bestOverlap = 0.0
        for (span in spans) {
            val overlap = min(span[1], end) - max(span[0], start)
            if (overlap > bestOverlap) {
                best = span
                bestOverlap = overlap
            }
        }
        return best
    }

    /** The common part of two span lists. */
    private fun intersect(a: List<DoubleArray>, b: List<DoubleArray>): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        for (x in a) for (y in b) {
            val low = max(x[0], y[0])
            val high = min(x[1], y[1])
            if (low <= high) out.add(doubleArrayOf(low, high))
        }
        return out.sortedBy { it[0] }
    }
}
