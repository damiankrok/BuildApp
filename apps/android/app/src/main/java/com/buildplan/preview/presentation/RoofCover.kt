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
    /** 1436: the shape across the slope, of the height [camber]; null: the plain barrel. */
    val profile: TileProfile? = null,
    /** Every other course is laid this share of a tile aside. */
    val bond: Double = 0.0,
    /** One piece runs from the eave to the ridge and is rolled out along the slope: a metal sheet, a felt. Also laid on what is flat. */
    val sheet: Boolean = false,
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

    /** The triangles of one whole piece. */
    val trianglesPerPiece: Int get() = ((profile?.at?.size ?: RoofCover.VERTICES_ACROSS) - 1) * 4

    companion object {
        val DEFAULT = RoofCoverSpec()

        /**
         * OWNER (1436): "dach nie zmienia materiału po wybraniu tylko kolor, a powinien zmienić materiał i animacje
         * wtedy". The covering a roof's own finish lays: [base] where the finish says nothing. Display assumptions, as
         * the module itself is: what each covering is known by from across the garden.
         */
        fun of(finish: String?, base: RoofCoverSpec = DEFAULT): RoofCoverSpec = when (finish) {
            "TILE_FLAT" -> base.copy(tailRound = 0.0, camber = 0.012, step = 0.024, profile = TileProfile.FLAT, bond = 0.5)
            "TILE_PROFILED" -> base.copy(tailRound = 0.02, camber = 0.05, step = 0.022, profile = TileProfile.WAVY)
            "STANDING_SEAM" -> sheet(base, 0.5, 0.038, TileProfile.SEAM)
            "METAL" -> sheet(base, 1.0, 0.036, TileProfile.TRAPEZE)
            "MEMBRANE" -> sheet(base, 1.0, 0.007, TileProfile.LAP)
            else -> base
        }

        private fun sheet(base: RoofCoverSpec, width: Double, height: Double, profile: TileProfile): RoofCoverSpec =
            base.copy(moduleWidth = width, moduleLength = ROLL_M + 1, exposure = ROLL_M, tailRound = 0.0, camber = height, step = 0.0, profile = profile, sheet = true, minimumPitchDeg = 0.0)

        /** Longer than any slope. */
        private const val ROLL_M = 200.0
    }
}

/**
 * The shape of a piece across its width: at [at] of it (0 to 1) it stands [height] of the camber over its foot. [crisp]: it
 * is folded there, else it bends.
 */
class TileProfile(val at: DoubleArray, val height: DoubleArray, val crisp: Boolean) {
    /** How steeply it rises at the point [i], heights a width: the mean of the two sides. */
    fun slope(i: Int): Double {
        val a = maxOf(i - 1, 0); val b = minOf(i + 1, at.size - 1)
        return (height[b] - height[a]) / (at[b] - at[a])
    }

    companion object {
        /** A slab with its edges taken off, which is the line between it and the next. */
        val FLAT = TileProfile(doubleArrayOf(0.0, 0.035, 0.965, 1.0), doubleArrayOf(0.0, 1.0, 1.0, 0.0), crisp = true)
        /** A roll and a trough. */
        val WAVY = TileProfile(doubleArrayOf(0.0, 0.1, 0.21, 0.32, 0.43, 0.56, 0.78, 1.0), doubleArrayOf(0.12, 0.62, 0.95, 0.95, 0.62, 0.14, 0.0, 0.12), crisp = false)
        val SEAM = TileProfile(doubleArrayOf(0.0, 0.012, 0.052, 0.064, 1.0), doubleArrayOf(0.0, 1.0, 1.0, 0.0, 0.0), crisp = true)
        val TRAPEZE = (0 until 4).toList().let { ribs ->
            TileProfile(
                (ribs.flatMap { r -> listOf(0.0, 0.42, 0.56, 0.84).map { (r + it) / 4 } } + 1.0).toDoubleArray(),
                (ribs.flatMap { listOf(0.0, 0.0, 1.0, 1.0) } + 0.0).toDoubleArray(), crisp = true,
            )
        }
        /** Two felts, the one a finger's breadth over the other. */
        val LAP = TileProfile(doubleArrayOf(0.0, 0.004, 0.09, 0.1, 1.0), doubleArrayOf(0.0, 1.0, 1.0, 0.0, 0.0), crisp = true)
    }
}

/** Why a tile position was left empty: nothing of the tile, or only a splinter, is left there. */
enum class TileDrop {
    /** The plane ends beside it. */
    TOO_NARROW,

    /** It lies off the roof surface: past an edge, in a valley's channel or over a hole the model cut. */
    OFF_SURFACE,

    /** A chimney or a rooflight unit takes its whole place. */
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
    /** How many of them are cut to a line — a valley, a hip, an opening, a stack. Their vertices follow the whole tiles'. */
    val cutCount: Int,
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
 * of one roof as real members — RAFTERS (and trimmers) under the roof's plane, BATTENS on it. Each member is a closed
 * solid of its own with nothing between it and the next, and says of every vertex which member it belongs to
 * ([pieceData], the layout `Pieces.STRIDE` names), so the `pieces` material can bring the members in one by one.
 *
 * v3.60.0 (OWNER: "dachy modułowe … zacznij robić"): the members are the MODEL's — the roof's module, laid by the
 * compiler (`ROOF_RAFTER`, `ROOF_BATTEN`) — and only read here ([RoofModule]); this viewer no longer lays them.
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
 * w modelu zrobiłeś kończące się dachówki bez wykończenia"): the sheet metal that closes one roof's covering — the
 * verge flashings and the ridge capping. v3.60.0: the roof module's own (`ROOF_FLASHING`), compiled with its ends
 * cut plumb; read here ([RoofModule]), drawn once the tiles lie. [pieceCount]: how many closed pieces of sheet.
 */
class RoofFlashingMesh(val positions: FloatArray, val tangents: FloatArray, val indices: IntArray, val pieceCount: Int) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
}

/**
 * v3.60.0: a roof module's members as the bundle states them (`SceneObject.moduleParts`), in the shape the renderer
 * draws: the structure with its per-member piece data, the flashing as it is. Nothing is computed about the roof
 * here — where a rafter stands, where a batten stops and how a flashing ends were decided by the compiler.
 */
object RoofModule {
    fun structureOf(obj: SceneObject): RoofStructureMesh? {
        val rafters = obj.moduleParts.filter { it.part == GeometryPart.ROOF_RAFTER && it.count >= 3 }
        val battens = obj.moduleParts.filter { it.part == GeometryPart.ROOF_BATTEN && it.count >= 3 }
        val runs = rafters + battens
        if (runs.isEmpty()) return null
        val n = runs.sumOf { it.count }
        val positions = FloatArray(n * 3)
        val tangents = FloatArray(n * 4)
        val data = FloatArray(n * Pieces.STRIDE)
        var cursor = 0
        var rafterCount = 0
        var battenCount = 0
        for (run in runs) {
            System.arraycopy(obj.positions, run.first * 3, positions, cursor * 3, run.count * 3)
            System.arraycopy(obj.tangents, run.first * 4, tangents, cursor * 4, run.count * 4)
            val (pieces, count) = Pieces.dataOf(obj, run)
            System.arraycopy(pieces, 0, data, cursor * Pieces.STRIDE, pieces.size)
            if (run.part == GeometryPart.ROOF_RAFTER) rafterCount += count else battenCount += count
            cursor += run.count
        }
        return RoofStructureMesh(positions, tangents, IntArray(n) { it }, data, rafters.sumOf { it.count }, battenCount, rafterCount)
    }

    fun flashingOf(obj: SceneObject): RoofFlashingMesh? {
        val runs = obj.moduleParts.filter { it.part == GeometryPart.ROOF_FLASHING && it.count >= 3 }
        if (runs.isEmpty()) return null
        val n = runs.sumOf { it.count }
        val positions = FloatArray(n * 3)
        val tangents = FloatArray(n * 4)
        var cursor = 0
        var pieces = 0
        for (run in runs) {
            System.arraycopy(obj.positions, run.first * 3, positions, cursor * 3, run.count * 3)
            System.arraycopy(obj.tangents, run.first * 4, tangents, cursor * 4, run.count * 4)
            pieces += Pieces.dataOf(obj, run).second
            cursor += run.count
        }
        return RoofFlashingMesh(positions, tangents, IntArray(n) { it }, pieces)
    }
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

    /** Whether (s, t) is on the surface. */
    fun isOn(s: Double, t: Double): Boolean = triangles.any { PlaneClip.contains(it, s, t) }

    /** Whether the convex [poly] lies on the surface whole. */
    fun covers(poly: DoubleArray): Boolean = PlaneClip.area(poly).let { all -> all - triangles.sumOf { tri -> if (PlaneClip.overlap(poly, tri)) PlaneClip.area(PlaneClip.intersect(poly, tri)) else 0.0 } <= all * 1e-6 + 1e-9 }

    /** The part of the convex [poly] on the surface: itself when it is whole, else its pieces, triangle by triangle. */
    fun partsOf(poly: DoubleArray): List<DoubleArray> {
        val out = triangles.mapNotNull { tri -> if (PlaneClip.overlap(poly, tri)) PlaneClip.intersect(poly, tri).takeIf { it.size >= 6 } else null }
        val all = PlaneClip.area(poly)
        return if (all - out.sumOf { PlaneClip.area(it) } <= all * 1e-6 + 1e-9) listOf(poly) else out
    }

    /**
     * v1423: the stretches of this plane's edge where it meets another of [planes] in a valley — a crease with the
     * other surface rising out of this one — as (s0, t0, s1, t1) with this surface on the left. Read off the triangles:
     * a dormer dying into a slope and two wings of a house are the same thing here.
     */
    fun valleysWith(planes: List<CoverPlane>): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        for (tri in triangles) for (e in 0 until 3) {
            val s0 = tri[e * 2]; val t0 = tri[e * 2 + 1]
            val s1 = tri[(e * 2 + 2) % 6]; val t1 = tri[(e * 2 + 3) % 6]
            val ds = s1 - s0; val dt = t1 - t0
            val l = sqrt(ds * ds + dt * dt)
            if (l < 0.02) continue
            val ms = (s0 + s1) / 2.0; val mt = (t0 + t1) / 2.0
            if (isOn(ms + dt / l * PROBE_M, mt - ds / l * PROBE_M)) continue
            val mid = at(ms, mt, 0.0)
            val along = across * (ds / l) + up * (dt / l)
            val meets = planes.any { o ->
                if (o === this || abs((mid - o.origin) dot o.normal) > 0.004) return@any false
                val into = o.normal cross along
                listOf(1.0, -1.0).any { side ->
                    val w = into * side
                    val d = mid + w * 0.02 - o.origin
                    (normal dot w) > 0.05 && o.isOn(d dot o.across, d dot o.up)
                }
            }
            if (meets) out.add(doubleArrayOf(s0, t0, s1, t1))
        }
        return out
    }

    /** The region's triangles, each counter-clockwise. */
    private val triangles: List<DoubleArray> = (0 until triangleCount).map { PlaneClip.counterClockwise(region.copyOfRange(it * 6, it * 6 + 6)) }

    private companion object {
        const val PROBE_M = 1.5e-3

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
 * ## Holes, valleys and penetrations
 *
 * v1423. A roof opening the compiler cut is a hole in the plane's triangles, whatever fills it (a rooflight, a dormer,
 * a stack), and a valley is where two slopes meet in a crease that holds water. A tile on such a line is CUT on it,
 * exactly, wherever it runs: the pieces are the tile's own facets clipped to the plane's triangles, less the valley's
 * channel, less the footprint of what stands through the roof (a chimney, grown by the flashing margin, even where the
 * compiler cut nothing) or lies in it (a rooflight unit). A dormer is no case of its own here: it is a hole, two valleys
 * and planes, so its tiles come out right wherever it is put. An opening's reveal is deliberately NOT a blocker: a
 * dormer's reveal spans the dormer, and would strip the dormer's own roof.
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

    const val VERTICES_ACROSS: Int = 5

    /** v3.58.0: the battens the tiles hang on: a batten's height off the plane and its width (display assumptions). */
    const val BATTEN_HEIGHT: Double = 0.03

    /** v3.58.0: a tile of which less than a piece this wide and long is left on the roof is not laid. */
    const val MIN_PIECE_M: Double = 0.04

    /** v3.58.0: how far a cut tile stops short of a rooflight's collar. */
    const val INSERT_CLEAR_M: Double = 0.006

    /** v1423: a unit's points deeper than this under the plane are in the roof, not on it. */
    private const val INSERT_DEPTH_M: Double = 0.01

    /** v1423: how far the tiles of either slope stop short of a valley's crease, so its sheet lies open between them (a display assumption). */
    const val VALLEY_CLEAR_M: Double = 0.06

    /** The foot of a cut edge's face over the plane: just under the sheet the covering lies on. */
    private const val CUT_FOOT_M: Double = 0.024

    /** Square metres under which a piece of a tile's facet is a rounding, not a piece. */
    private const val MIN_CUT_AREA: Double = 2e-6

    /** How far outside an edge the surface is asked for, metres: past the tolerance of two triangles' shared side. */
    private const val EDGE_PROBE_M: Double = 1.5e-3

    /** Tail and head rows of a whole tile, then the skirt's foot. */
    const val VERTICES_PER_TILE: Int = VERTICES_ACROSS * 3

    /** Eight for a whole tile, eight for its skirt. */
    const val TRIANGLES_PER_TILE: Int = (VERTICES_ACROSS - 1) * 4

    /** v3.54.14: the covering triangles a phone draws per scene at most (see [of]). */
    const val TRIANGLE_BUDGET: Int = 40_000

    /** The share of trimmed tiles the first estimate allows over the area at the module ([of] then measures what is laid). */
    private const val TRIM_ALLOWANCE: Double = 0.05

    /** A fall of less than this is none (a sine). */
    private const val FLAT_SLOPE = 0.003

    /** Plane grouping: normals within this cosine and offsets within this many metres are one plane. */
    private const val PLANE_DOT = 0.99995
    private const val PLANE_OFFSET = 0.002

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
        // the slopes a slope may meet in a valley, whichever object they belong to
        val among = scene.objects.flatMap { planesOf(it, laidOn(it, scene, spec)) }
        var laid = withinBudget(scene, spec)
        val lay = { base: RoofCoverSpec -> scene.objects.mapNotNull { obj -> val s = laidOn(obj, scene, base); val planes = planesOf(obj, s); if (planes.isEmpty()) null else cover(obj.id, planes, s, blockers, inserts, obj, among) } }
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

    /** What the roof of [obj] is covered with. */
    fun materialOf(obj: SceneObject, scene: ModelScene): com.buildplan.preview.scene.BundleMaterial? =
        obj.parts.firstOrNull { it.part in COVERED_PARTS }?.materialId?.let { scene.materials[it] }

    /** The covering of [obj], by its own finish: [base] is the tile that is laid where the model names none. */
    fun laidOn(obj: SceneObject, scene: ModelScene, base: RoofCoverSpec = RoofCoverSpec.DEFAULT): RoofCoverSpec =
        if (obj.parts.none { it.part in COVERED_PARTS }) base else RoofCoverSpec.of(materialOf(obj, scene)?.finishClass, base).let { s ->
            // where there are no battens to clear, a sheet lies on the roof itself
            if (s.sheet && obj.moduleParts.none { it.part == GeometryPart.ROOF_BATTEN }) s.copy(lift = 0.012) else s
        }

    private fun scaled(spec: RoofCoverSpec, k: Double): RoofCoverSpec =
        spec.copy(moduleWidth = spec.moduleWidth * k, moduleLength = spec.moduleLength * k, exposure = spec.exposure * k, tailRound = spec.tailRound * k)

    /** [spec], or [spec] with its module scaled so that the scene's estimated covering fits [TRIANGLE_BUDGET]. */
    fun withinBudget(scene: ModelScene, spec: RoofCoverSpec = RoofCoverSpec.DEFAULT): RoofCoverSpec {
        // the tiles of the area at the module, 5 % trimmed, each counted by its triangles; a sheet is a handful of them however large
        var weighed = 0.0
        var piece = TRIANGLES_PER_TILE
        for (o in scene.objects) {
            val s = laidOn(o, scene, spec)
            if (s.sheet) continue
            val area = planesOf(o, s).sumOf { it.area }
            if (area == 0.0) continue
            weighed += area / (s.moduleWidth * s.exposure) * (1 + TRIM_ALLOWANCE) * s.trianglesPerPiece
            piece = max(piece, s.trianglesPerPiece)
        }
        // the estimate a laid covering stays under: those and ten spare
        val estimate = weighed + 10 * piece
        if (estimate <= TRIANGLE_BUDGET) return spec
        // the ten spare tiles do not shrink with the module: the factor that makes the scaled estimate fit, not the one
        // that scales the whole estimate down (which left the spare tiles over the budget)
        val k = sqrt(weighed / piece / max(1.0, TRIANGLE_BUDGET.toDouble() / piece - 10)) * 1.0001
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
            if (part.part !in COVERED_PARTS || part.semanticGroup == SemanticGroup.FLAT_ROOF && !spec.sheet) continue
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
            if (horizontal <= FLAT_SLOPE && !spec.sheet) return@mapNotNull null
            // Steepest ascent in the plane — world up projected onto it — and the direction across it. On what lies flat a
            // sheet runs along z, as the material that rolls it out takes it.
            val up = if (horizontal > FLAT_SLOPE) (Vec3.UP - n * n.y) * (1.0 / horizontal) else Vec3(0.0, 0.0, 1.0)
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
    fun cover(objectId: String, planes: List<CoverPlane>, spec: RoofCoverSpec, blockers: List<Bounds>, inserts: List<FloatArray> = emptyList(), obj: SceneObject? = null, among: List<CoverPlane> = planes): RoofCoverBatch? {
        // a valley is left open only where the roof has sheet metal to lie in it
        val lined = obj != null && obj.moduleParts.any { it.part == GeometryPart.ROOF_FLASHING }
        val batch = Batch(spec, blockers, inserts, among, if (lined) VALLEY_CLEAR_M else 0.0)
        for (plane in planes) batch.coverPlane(plane)
        // v3.60.0: the timber and the sheet metal are the roof module's, compiled with the roof — read, not laid here
        return batch.build(objectId, planes.size, obj?.let { RoofModule.structureOf(it) }, obj?.let { RoofModule.flashingOf(it) })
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

    /** A growing piece of the batch: whole tiles go into one, cut ones into another, so a whole tile's vertices stay where [VERTICES_PER_TILE] says. */
    private class Sink {
        val positions = ArrayList<Float>()
        val tangents = ArrayList<Float>()
        val indices = ArrayList<Int>()
        val tileData = ArrayList<Float>()
        val vertexCount: Int get() = positions.size / 3
        fun at(i: Int) = Vec3(positions[i * 3].toDouble(), positions[i * 3 + 1].toDouble(), positions[i * 3 + 2].toDouble())
    }

    private class Batch(private val spec: RoofCoverSpec, private val blockers: List<Bounds>, private val inserts: List<FloatArray>, private val among: List<CoverPlane>, private val valleyClear: Double) {
        private val whole = Sink()
        private val cut = Sink()
        private var wholeTiles = 0
        private val foot = min(CUT_FOOT_M, spec.lift * 0.7)
        /** A fold may stand upright. */
        private val leastFacing = if (spec.profile == null) MIN_TOP_FACING else 0.02
        private var cutTiles = 0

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
                    val off = d dot plane.normal
                    near = min(near, abs(off))
                    // what of the unit is let into a plumb hole lies under the tiles, not in their way
                    if (off < -INSERT_DEPTH_M) continue
                    s0 = min(s0, sv); s1 = max(s1, sv); t0 = min(t0, tv); t1 = max(t1, tv)
                }
                // a unit of another plane stands far off this one
                if (near > 0.05) continue
                out.add(doubleArrayOf(s0 - INSERT_CLEAR_M, s1 + INSERT_CLEAR_M, t0 - INSERT_CLEAR_M, t1 + INSERT_CLEAR_M))
            }
            return out.filter { it[0] < plane.sMax && it[1] > plane.sMin && it[2] < plane.tMax && it[3] > plane.tMin }
        }

        private val dropped = LinkedHashMap<TileDrop, Int>().apply { TileDrop.entries.forEach { put(it, 0) } }

        private fun drop(reason: TileDrop) { dropped[reason] = dropped.getValue(reason) + 1 }

        fun coverPlane(plane: CoverPlane) {
            val tMin = plane.tMin
            val tMax = plane.tMax
            val sMin = plane.sMin
            val sMax = plane.sMax
            val slope = tMax - tMin
            val width = sMax - sMin
            if (slope <= 1e-4 || width <= 1e-4) return

            val rowCount = max(1, ceil(slope / spec.exposure - 1e-9).toInt())
            val gauge = slope / rowCount
            val columnCount = max(1, ceil(width / spec.moduleWidth - 1e-9).toInt())
            val blocked = keepOuts(plane).map { r -> doubleArrayOf(r[0], r[2], r[1], r[2], r[1], r[3], r[0], r[3]) }
            // the valley's channel stays open: the tiles of both slopes stop short of the crease and the sheet shows
            val channels = if (valleyClear <= 0.0) emptyList() else plane.valleysWith(among).map { v ->
                val c = valleyClear
                val ds = v[2] - v[0]; val dt = v[3] - v[1]
                val l = sqrt(ds * ds + dt * dt)
                val us = ds / l * c; val ut = dt / l * c
                // counter-clockwise edges have the surface on their left
                PlaneClip.counterClockwise(doubleArrayOf(v[0] - us + ut * 0.2, v[1] - ut - us * 0.2, v[2] + us + ut * 0.2, v[3] + ut - us * 0.2, v[2] + us - ut, v[3] + ut + us, v[0] - us - ut, v[1] - ut + us))
            }

            val plain = spec.profile == null
            for (row in 0 until rowCount) {
                val shift = if (row % 2 == 1) spec.bond * spec.moduleWidth else 0.0
                val tail = tMin + row * gauge
                val head = min(tail + spec.moduleLength, tMax)
                if (head - tail <= 1e-4) continue
                val round = min(spec.tailRound, (head - tail) / 2.0)
                for (column in 0 until if (shift > 0.0) columnCount + 1 else columnCount) {
                    val start = sMin + column * spec.moduleWidth - shift
                    if (start >= sMax - 1e-9) continue
                    val end = min(start + spec.moduleWidth, sMax)
                    val box = doubleArrayOf(start, tail, end, tail, end, head, start, head)
                    val hits = blocked.filter { PlaneClip.overlap(box, it) }
                    val cutters = hits + channels.filter { PlaneClip.overlap(box, it) }
                    if (cutters.isEmpty() && end - start >= (if (plain) spec.minimumWidthFraction else 1 - 1e-9) * spec.moduleWidth && plane.covers(box)) {
                        layWhole(plane, start, end, tail, head, round)
                        wholeTiles++
                    } else if (layCut(plane, start, tail, head, round, cutters)) cutTiles++
                    else drop(if (hits.isNotEmpty()) TileDrop.BLOCKED else if (cutters.isEmpty() && end - start < MIN_PIECE_M) TileDrop.TOO_NARROW else TileDrop.OFF_SURFACE)
                }
            }
        }

        /** What every vertex of one tile, whole or cut, shares: its shape over the plane and the data that moves it as one. */
        private inner class Tile(val plane: CoverPlane, start: Double, val tail: Double, val head: Double, val round: Double) {
            val w = spec.moduleWidth
            val centre = start + w / 2.0
            val tilt = -spec.step / spec.moduleLength
            val middle = plane.at(centre, (tail + head) / 2.0, 0.0)
            val number = tileNumber(middle)

            fun x(s: Double): Double = ((s - centre) * 2.0 / w).coerceIn(-1.0, 1.0)
            private val start = start
            val profile = spec.profile
            /** Where across the slope its shape is told: between two of these it is straight. */
            val stations: DoubleArray = profile?.let { p -> DoubleArray(p.at.size) { start + w * p.at[it] } } ?: DoubleArray(VERTICES_ACROSS) { start + w * it / (VERTICES_ACROSS - 1) }
            fun barrel(s: Double): Double = if (profile == null) spec.camber * (1.0 - x(s) * x(s)) else {
                val u = ((s - start) / w).coerceIn(0.0, 1.0)
                val i = profile.at.indexOfLast { it <= u }.coerceIn(0, profile.at.size - 2)
                spec.camber * (profile.height[i] + (profile.height[i + 1] - profile.height[i]) * (u - profile.at[i]) / (profile.at[i + 1] - profile.at[i]))
            }
            /** The way the facet [i] looks at [s] of it. */
            fun looks(i: Int, s: Double): Vec3 {
                if (profile == null) return normal(s)
                val rise = if (profile.crisp) (profile.height[i + 1] - profile.height[i]) / (profile.at[i + 1] - profile.at[i]) else {
                    val k = ((s - stations[i]) / (stations[i + 1] - stations[i])).coerceIn(0.0, 1.0)
                    profile.slope(i) * (1 - k) + profile.slope(i + 1) * k
                }
                return (plane.normal - plane.up * tilt - plane.across * (spec.camber * rise / w)).normalized()
            }
            /** How far along it each point is, for the material that lays it: down a tile; 2 and its half length for a sheet, which is rolled out. */
            fun along(t: Double): Float = if (spec.sheet) (2.0 + (head - tail) / 2.0).toFloat() else ((head - t) / spec.moduleLength).coerceIn(0.0, 1.0).toFloat()
            fun slab(t: Double): Double = spec.lift + spec.step * (head - t) / spec.moduleLength
            fun tailAt(s: Double): Double = tail + round * (1.0 - sqrt(max(0.0, 1.0 - x(s) * x(s))))
            // The surface's own normal, from its slope along and across the tile.
            fun normal(s: Double): Vec3 = (plane.normal - plane.up * tilt - plane.across * (-4.0 * spec.camber * x(s) / w)).normalized()

            fun emit(to: Sink, s: Double, t: Double, offset: Double, normal: Vec3) {
                val p = plane.at(s, t, offset)
                to.positions.add(p.x.toFloat()); to.positions.add(p.y.toFloat()); to.positions.add(p.z.toFloat())
                val q = TangentFrames.fromNormal(normal)
                to.tangents.add(q[0]); to.tangents.add(q[1]); to.tangents.add(q[2]); to.tangents.add(q[3])
                to.tileData.add(middle.x.toFloat()); to.tileData.add(middle.z.toFloat())
                to.tileData.add(along(t)); to.tileData.add(number)
                to.tileData.add(plane.normal.x.toFloat()); to.tileData.add(plane.normal.y.toFloat()); to.tileData.add(plane.normal.z.toFloat()); to.tileData.add(middle.y.toFloat())
            }
        }

        /** A tile that lies wholly on the surface, or is only narrower at the plane's straight side. */
        private fun layWhole(plane: CoverPlane, start: Double, end: Double, tail: Double, head: Double, round: Double) {
            val tile = Tile(plane, start, tail, head, round)
            if (tile.profile != null) return layShaped(tile)
            val n = VERTICES_ACROSS
            val first = whole.vertexCount
            val at = DoubleArray(n) { start + (end - start) * it / (n - 1) }
            for (s in at) tile.emit(whole, s, tile.tailAt(s), tile.slab(tile.tailAt(s)) + tile.barrel(s), tile.normal(s))
            for (s in at) tile.emit(whole, s, head, tile.slab(head) + tile.barrel(s), tile.normal(s))
            // The skirt's foot: under the tail, down to the course below
            // (whose surface there stands higher than lift / 2 + barrel), facing
            // down the slope.
            val skirtNormal = (plane.up * -1.0 + plane.normal * 0.25).normalized()
            for (s in at) tile.emit(whole, s, tile.tailAt(s), spec.lift * 0.5 + tile.barrel(s), skirtNormal)

            // Wound about the plane's normal: across × up = normal, so each
            // triangle faces up out of the roof and back-face culling keeps it.
            for (i in 0 until n - 1) {
                triangle(whole, first + i, first + i + 1, first + n + i + 1, plane.normal)
                triangle(whole, first + i, first + n + i + 1, first + n + i, plane.normal)
            }
            // The skirt faces down the slope: (top, foot, next foot) and
            // (top, next foot, next top) both turn about -up.
            for (i in 0 until n - 1) {
                triangle(whole, first + i, first + 2 * n + i, first + 2 * n + i + 1, null)
                triangle(whole, first + i, first + 2 * n + i + 1, first + i + 1, null)
            }
        }

        /** A whole piece of a shape of its own, facet by facet: a fold is a fold and a roll is round. */
        private fun layShaped(tile: Tile) {
            val plane = tile.plane
            val at = tile.stations
            val skirt = (plane.up * -1.0 + plane.normal * 0.25).normalized()
            for (i in 0 until at.size - 1) {
                val first = whole.vertexCount
                for (t in listOf(null, tile.head)) for (s in listOf(at[i], at[i + 1])) (t ?: tile.tailAt(s)).let { tile.emit(whole, s, it, tile.slab(it) + tile.barrel(s), tile.looks(i, s)) }
                triangle(whole, first, first + 1, first + 3, plane.normal)
                triangle(whole, first, first + 3, first + 2, plane.normal)
                for (s in listOf(at[i], at[i + 1])) tile.emit(whole, s, tile.tailAt(s), tile.slab(tile.tailAt(s)) + tile.barrel(s), skirt)
                for (s in listOf(at[i], at[i + 1])) tile.emit(whole, s, tile.tailAt(s), spec.lift * 0.5, skirt)
                triangle(whole, first + 4, first + 6, first + 7, null)
                triangle(whole, first + 4, first + 7, first + 5, null)
            }
        }

        /**
         * v1423 (OWNER: "powinny być jak prawdziwe połączenia … nieważne gdzie będzie jaskółka"): a tile that does not
         * lie whole — it meets a valley, a hip, a hole, a stack, a rooflight — is CUT there, exactly on the line, as a
         * roofer cuts it. It keeps the whole tile's shape, centre and number, so its surface runs on into what the
         * whole tile's would have been and it moves as one; every cut edge gets a face down to the sheet under it.
         * Nothing is shortened to a square end and nothing is left out while a piece of it is on the roof. False when
         * no piece is.
         */
        private fun layCut(plane: CoverPlane, start: Double, tail: Double, head: Double, round: Double, cutters: List<DoubleArray>): Boolean {
            val tile = Tile(plane, start, tail, head, round)
            val at = tile.stations
            val n = at.size
            val end = start + spec.moduleWidth
            val pieces = ArrayList<Pair<Int, DoubleArray>>()
            for (i in 0 until n - 1) {
                val strip = doubleArrayOf(at[i], tile.tailAt(at[i]), at[i + 1], tile.tailAt(at[i + 1]), at[i + 1], head, at[i], head)
                var polys = listOf(strip)
                for (c in cutters) polys = polys.flatMap { PlaneClip.subtract(it, c) }
                for (poly in polys) for (q in plane.partsOf(poly)) if (PlaneClip.area(q) > MIN_CUT_AREA) pieces.add(i to q)
            }
            if (pieces.sumOf { PlaneClip.area(it.second) } < MIN_PIECE_M * MIN_PIECE_M) return false
            for ((i, poly) in pieces) {
                val b0 = tile.barrel(at[i])
                val b1 = tile.barrel(at[i + 1])
                // on the whole tile's own facet: straight between its two columns
                fun facet(s: Double): Double = b0 + (b1 - b0) * (s - at[i]) / (at[i + 1] - at[i])
                val m = poly.size / 2
                val first = cut.vertexCount
                for (k in 0 until m) tile.emit(cut, poly[k * 2], poly[k * 2 + 1], tile.slab(poly[k * 2 + 1]) + facet(poly[k * 2]), tile.looks(i, poly[k * 2]))
                for (k in 1 until m - 1) triangle(cut, first, first + k, first + k + 1, plane.normal)
                for (k in 0 until m) {
                    val j = (k + 1) % m
                    val s0 = poly[k * 2]; val t0 = poly[k * 2 + 1]
                    val s1 = poly[j * 2]; val t1 = poly[j * 2 + 1]
                    val ds = s1 - s0; val dt = t1 - t0
                    val l = sqrt(ds * ds + dt * dt)
                    if (l < 2e-3) continue
                    val os = dt / l; val ot = -ds / l
                    val qs = (s0 + s1) / 2.0 + os * EDGE_PROBE_M; val qt = (t0 + t1) / 2.0 + ot * EDGE_PROBE_M
                    val below = qs > start && qs < end && qt < tile.tailAt(qs)
                    if (!below && plane.isOn(qs, qt) && cutters.none { PlaneClip.contains(it, qs, qt) }) continue
                    val face = (plane.across * os + plane.up * ot + plane.normal * 0.25).normalized()
                    val base = cut.vertexCount
                    tile.emit(cut, s0, t0, tile.slab(t0) + facet(s0), face)
                    tile.emit(cut, s1, t1, tile.slab(t1) + facet(s1), face)
                    tile.emit(cut, s0, t0, if (below) spec.lift * 0.5 + facet(s0) else foot, face)
                    tile.emit(cut, s1, t1, if (below) spec.lift * 0.5 + facet(s1) else foot, face)
                    triangle(cut, base, base + 2, base + 3, null)
                    triangle(cut, base, base + 3, base + 1, null)
                }
            }
            return true
        }

        /**
         * Emits a triangle unless it is degenerate. A tile-top triangle
         * ([facing] set) must also face out of the plane: a sliver standing on
         * its side is skipped rather than baked into a fin along the roof's edge.
         */
        private fun triangle(to: Sink, a: Int, b: Int, c: Int, facing: Vec3?) {
            val pa = to.at(a)
            val cross = (to.at(b) - pa) cross (to.at(c) - pa)
            val doubleArea = cross.length
            if (doubleArea <= DEGENERATE_DOUBLE_AREA) return
            if (facing != null && (cross dot facing) / doubleArea < leastFacing) return
            to.indices.add(a); to.indices.add(b); to.indices.add(c)
        }

        /** A tile's own number in [0, 1), from where its middle is: the same tile, the same number, every time. */
        private fun tileNumber(middle: Vec3): Float {
            val v = kotlin.math.sin(middle.x * 12.9898 + middle.y * 37.719 + middle.z * 78.233) * 43758.5453
            return (v - kotlin.math.floor(v)).toFloat().coerceIn(0f, 0.999f)
        }

        fun build(objectId: String, planeCount: Int, structure: RoofStructureMesh? = null, flashing: RoofFlashingMesh? = null): RoofCoverBatch? {
            if (wholeTiles + cutTiles == 0 || whole.indices.isEmpty() && cut.indices.isEmpty()) return null
            var bounds = Bounds.EMPTY
            for (sink in listOf(whole, cut)) for (v in 0 until sink.vertexCount) bounds = bounds.union(Bounds.around(sink.at(v)))
            val shift = whole.vertexCount
            return RoofCoverBatch(
                objectId = objectId,
                positions = (whole.positions + cut.positions).toFloatArray(),
                tangents = (whole.tangents + cut.tangents).toFloatArray(),
                indices = IntArray(whole.indices.size + cut.indices.size) { if (it < whole.indices.size) whole.indices[it] else cut.indices[it - whole.indices.size] + shift },
                tileCount = wholeTiles + cutTiles,
                cutCount = cutTiles,
                planeCount = planeCount,
                bounds = bounds,
                dropped = dropped.toMap(),
                tileData = (whole.tileData + cut.tileData).toFloatArray(),
                structure = structure,
                flashing = flashing,
            )
        }
    }
}
