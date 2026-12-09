package com.buildplan.preview.costs

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * K1.8: the architect's symbols on the room-picking plan — a door's swing, a window's double line — computed from the
 * scene's own doors, windows and wall sections. Pure (no Android), so the rules are unit tests.
 *
 * What is the model's and what is the drawing's:
 *  - SOURCE (the scene): where each door is (its frame and leaf, seen from above: the gap's two jambs and its width),
 *    whether it has a hinged leaf (a sectional garage door has panels, no leaf), where each window's glazing is, and
 *    the walls' sections (their faces, so their thickness).
 *  - DISPLAY ASSUMPTION (this file): which way a leaf swings and on which jamb it is hinged. The scene's doors all
 *    state "Hinge side = Left, Swing = In" — one default, the same for every door — so the plan does not repeat it as
 *    if it were read from the project. Instead one deterministic rule, documented in [swingSide] and [hingeAtA],
 *    places every leaf the way a plan is usually drawn: into a room rather than into a hall or corridor, into the house
 *    rather than out of it, hinged on the jamb nearer a wall the open leaf can rest against. It is a drawing
 *    convention, never a claim about the project, and it is named so in the code and the report.
 */

/** A door's opening seen from above, as the scene states it (no swing in it). */
class PlanDoorway(
    val objectId: String,
    /** The two jambs: the gap's ends on the wall's centre line. */
    val a: PlanPoint,
    val b: PlanPoint,
    /** The door has a hinged leaf (a sectional or rolling door does not swing). */
    val hinged: Boolean,
) {
    val width: Double get() = hypot(b.x - a.x, b.z - a.z)
}

/** One leaf of a drawn door: hinged at [hinge]; its free end at [shut] closed (across the gap) and at [open] open 90°. */
class PlanLeaf(val hinge: PlanPoint, val shut: PlanPoint, val open: PlanPoint) {
    val radius: Double get() = hypot(open.x - hinge.x, open.z - hinge.z)
}

/** How a door is drawn. */
enum class DoorSymbol {
    /** One or two leaves, each a line and a quarter arc. */
    SWING,

    /** Too wide to swing (a glazed wall, a sliding or sectional door): two thin lines across the gap, no arc. */
    PLAIN,
}

class PlanDoorSymbol(
    val objectId: String,
    val symbol: DoorSymbol,
    /** The gap's ends on each face of the wall (a1/b1 on the swing side for a swinging door). */
    val a: PlanPoint,
    val b: PlanPoint,
    val faceA: PlanPoint,
    val faceB: PlanPoint,
    val leaves: List<PlanLeaf>,
)

/** A window in its wall: the glazing line from [a] to [b], the wall's faces at [inner] and [outer] metres either side. */
class PlanWindowSymbol(val objectId: String, val a: PlanPoint, val b: PlanPoint, val nx: Double, val nz: Double, val outer: Double, val inner: Double)

object PlanSymbols {
    /** A door this wide or narrower is one leaf. */
    const val SINGLE_LEAF_MAX_M = 1.25

    /** A door this wide or narrower (and wider than one leaf) is two leaves, hinged at both jambs. Wider: [DoorSymbol.PLAIN]. */
    const val DOUBLE_LEAF_MAX_M = 2.4

    /** How far past a wall's face the rule looks for the room on each side. */
    const val ROOM_PROBE_M = 0.35

    /** How far along the room side the rule looks for a wall beside a jamb. */
    const val WALL_SEARCH_M = 3.0

    /** Two jambs whose walls are this close in distance count as a tie (decided by the canonical order). */
    const val TIE_M = 0.05

    /** The farthest a wall's face is looked for from a door or window line: thicker than any wall. */
    const val FACE_SEARCH_M = 0.8

    /** How far past a door's or window's end its wall is looked for, nearest first. */
    private val JAMB_PROBES_M = doubleArrayOf(0.05, 0.12, 0.2)

    /** The model's usage words for a space one passes through. */
    private val CIRCULATION = setOf("corridor", "hall", "entry", "hallway", "lobby", "vestibule", "landing", "stair", "staircase")

    /** The same, in the room table's Polish names. */
    private val CIRCULATION_PL = listOf("hol", "korytarz", "komunikacja", "wiatrołap", "przedpokój", "przedsionek", "klatka", "sień")

    /** A region is a hall or corridor by the model's usage word or by one of its names. */
    fun isCirculation(region: PlanRegion, names: List<String> = emptyList()): Boolean {
        val words = listOfNotNull(region.usage) + names
        return words.any { n -> val l = n.trim().lowercase(); l in CIRCULATION || CIRCULATION_PL.any { l.startsWith(it) } }
    }

    /** Every door of [storey] as drawn; [circulation] says which regions are halls or corridors. */
    fun doors(storey: StoreyPlan, circulation: (PlanRegion) -> Boolean = { isCirculation(it) }): List<PlanDoorSymbol> =
        storey.doorways.mapNotNull { door(storey, it, circulation) }

    fun door(storey: StoreyPlan, d: PlanDoorway, circulation: (PlanRegion) -> Boolean = { isCirculation(it) }): PlanDoorSymbol? {
        val w = d.width
        if (w < 0.2) return null
        val ux = (d.b.x - d.a.x) / w
        val uz = (d.b.z - d.a.z) / w
        // the normal, canonical: +x-ish or, when the wall runs along x, +z
        var nx = -uz
        var nz = ux
        if (nx < -1e-9 || (abs(nx) <= 1e-9 && nz < 0)) { nx = -nx; nz = -nz }
        val (half, shift) = faces(storey, d.a, d.b, nx, nz)
        // the jambs moved onto the wall's centre line (a door frame need not stand in the wall's middle)
        val ja = PlanPoint(d.a.x + nx * shift, d.a.z + nz * shift)
        val jb = PlanPoint(d.b.x + nx * shift, d.b.z + nz * shift)
        val mid = PlanPoint((ja.x + jb.x) / 2, (ja.z + jb.z) / 2)
        val side = swingSide(storey, mid, nx, nz, half, circulation)
        val sx = nx * side
        val sz = nz * side
        val faceA = PlanPoint(ja.x + sx * half, ja.z + sz * half)
        val faceB = PlanPoint(jb.x + sx * half, jb.z + sz * half)
        val backA = PlanPoint(ja.x - sx * half, ja.z - sz * half)
        val backB = PlanPoint(jb.x - sx * half, jb.z - sz * half)
        if (!d.hinged || w > DOUBLE_LEAF_MAX_M) return PlanDoorSymbol(d.objectId, DoorSymbol.PLAIN, backA, backB, faceA, faceB, emptyList())
        val leaves = if (w <= SINGLE_LEAF_MAX_M) {
            val atA = hingeAtA(storey, faceA, faceB, sx, sz)
            listOf(if (atA) leaf(faceA, faceB, sx, sz) else leaf(faceB, faceA, sx, sz))
        } else {
            val m = PlanPoint((faceA.x + faceB.x) / 2, (faceA.z + faceB.z) / 2)
            listOf(leaf(faceA, m, sx, sz), leaf(faceB, m, sx, sz))
        }
        return PlanDoorSymbol(d.objectId, DoorSymbol.SWING, backA, backB, faceA, faceB, leaves)
    }

    private fun leaf(hinge: PlanPoint, shut: PlanPoint, sx: Double, sz: Double): PlanLeaf {
        val r = hypot(shut.x - hinge.x, shut.z - hinge.z)
        return PlanLeaf(hinge, shut, PlanPoint(hinge.x + sx * r, hinge.z + sz * r))
    }

    /**
     * DISPLAY ASSUMPTION — which side of the wall the leaf swings to (+1 along the canonical normal, −1 against it).
     * Looking [ROOM_PROBE_M] past each face of the wall:
     *  1. a room on one side only (an exterior door, or a door to a space the model has no floor for): into that room
     *     — into the house;
     *  2. a hall or corridor on one side and a room on the other: into the room, never into the passage;
     *  3. otherwise into the larger of the two rooms (more floor for the leaf);
     *  4. no room on either side, or an exact tie: along the canonical normal.
     */
    fun swingSide(storey: StoreyPlan, mid: PlanPoint, nx: Double, nz: Double, half: Double, circulation: (PlanRegion) -> Boolean): Int {
        val reach = half + ROOM_PROBE_M
        val plus = storey.regions.firstOrNull { it.contains(PlanPoint(mid.x + nx * reach, mid.z + nz * reach)) }
        val minus = storey.regions.firstOrNull { it.contains(PlanPoint(mid.x - nx * reach, mid.z - nz * reach)) }
        return when {
            plus != null && minus == null -> 1
            minus != null && plus == null -> -1
            plus == null || minus == null -> 1
            plus.id == minus.id -> 1
            circulation(plus) && !circulation(minus) -> -1
            circulation(minus) && !circulation(plus) -> 1
            minus.areaM2 > plus.areaM2 -> -1
            else -> 1
        }
    }

    /**
     * DISPLAY ASSUMPTION — the hinge jamb of a single leaf: the jamb with a wall nearer beside it on the swing side, so
     * the open leaf rests against that wall rather than standing in the room. From a point just past each jamb's face,
     * a ray runs along the wall away from the gap; the shorter run to a wall wins. A tie (within [TIE_M], or no wall
     * within [WALL_SEARCH_M] on either side) goes to jamb A, the jamb first in the canonical order.
     */
    fun hingeAtA(storey: StoreyPlan, faceA: PlanPoint, faceB: PlanPoint, sx: Double, sz: Double): Boolean {
        val len = hypot(faceB.x - faceA.x, faceB.z - faceA.z)
        if (len <= 0.0) return true
        val ux = (faceB.x - faceA.x) / len
        val uz = (faceB.z - faceA.z) / len
        val step = 0.1
        val fromA = PlanPoint(faceA.x + sx * step - ux * 0.02, faceA.z + sz * step - uz * 0.02)
        val fromB = PlanPoint(faceB.x + sx * step + ux * 0.02, faceB.z + sz * step + uz * 0.02)
        val da = rayToWall(storey, fromA, -ux, -uz, WALL_SEARCH_M) ?: Double.POSITIVE_INFINITY
        val db = rayToWall(storey, fromB, ux, uz, WALL_SEARCH_M) ?: Double.POSITIVE_INFINITY
        if (da.isInfinite() && db.isInfinite()) return true
        if (abs(da - db) <= TIE_M) return true
        return da < db
    }

    /**
     * Half the wall's thickness at a door, and how far the wall's centre line stands from the door's along the normal:
     * the wall's faces found just past each jamb. (0.1 m, 0) when no wall is found there.
     */
    private fun faces(storey: StoreyPlan, a: PlanPoint, b: PlanPoint, nx: Double, nz: Double): Pair<Double, Double> {
        val w = hypot(b.x - a.x, b.z - a.z)
        if (w <= 0.0) return 0.1 to 0.0
        val ux = (b.x - a.x) / w
        val uz = (b.z - a.z) / w
        val found = ArrayList<Pair<Double, Double>>()
        for ((p, dir) in listOf(a to -1.0, b to 1.0)) {
            // just past the end; a little further when a frame stands between the end and the wall
            val (q, wall) = JAMB_PROBES_M.asSequence()
                .map { k -> PlanPoint(p.x + ux * dir * k, p.z + uz * dir * k) }
                .mapNotNull { q -> storey.walls.firstOrNull { it.contains(q) }?.let { q to it } }
                .firstOrNull() ?: continue
            val f1 = rayToSegments(wall.segments, q, nx, nz, FACE_SEARCH_M)
            val f2 = rayToSegments(wall.segments, q, -nx, -nz, FACE_SEARCH_M)
            if (f1 != null && f2 != null) found.add((f1 + f2) / 2 to (f1 - f2) / 2)
        }
        val best = found.maxByOrNull { it.first } ?: return 0.1 to 0.0
        return best.first.coerceIn(0.03, FACE_SEARCH_M / 2) to best.second
    }

    /** Every window of [storey] with its wall's faces either side of the glazing. */
    fun windows(storey: StoreyPlan): List<PlanWindowSymbol> = storey.windows.mapNotNull { w ->
        val len = w.line.length
        if (len <= 0.05) return@mapNotNull null
        var nx = -(w.line.b.z - w.line.a.z) / len
        var nz = (w.line.b.x - w.line.a.x) / len
        if (nx < -1e-9 || (abs(nx) <= 1e-9 && nz < 0)) { nx = -nx; nz = -nz }
        val mid = PlanPoint((w.line.a.x + w.line.b.x) / 2, (w.line.a.z + w.line.b.z) / 2)
        // In its wall (a window over a parapet): the faces straight across. In a gap (glazing down to the floor): the
        // wall's faces just past its ends, as for a door.
        val wall = storey.walls.firstOrNull { it.contains(mid) }
        val outer = wall?.let { rayToSegments(it.segments, mid, nx, nz, FACE_SEARCH_M) }
        val inner = wall?.let { rayToSegments(it.segments, mid, -nx, -nz, FACE_SEARCH_M) }
        if (outer != null && inner != null) return@mapNotNull PlanWindowSymbol(w.objectId, w.line.a, w.line.b, nx, nz, outer, inner)
        val (half, shift) = faces(storey, w.line.a, w.line.b, nx, nz)
        PlanWindowSymbol(w.objectId, w.line.a, w.line.b, nx, nz, half + shift, half - shift)
    }

    private fun rayToWall(storey: StoreyPlan, from: PlanPoint, dx: Double, dz: Double, max: Double): Double? {
        var best: Double? = null
        for (wall in storey.walls) {
            if (wall.contains(from)) return 0.0
            val t = rayToSegments(wall.segments, from, dx, dz, max) ?: continue
            if (best == null || t < best) best = t
        }
        return best
    }

    /** The nearest distance along the ray (from, dir) at which it crosses one of [segments], within [max]. */
    internal fun rayToSegments(segments: List<PlanSegment>, from: PlanPoint, dx: Double, dz: Double, max: Double): Double? {
        val dl = sqrt(dx * dx + dz * dz)
        if (dl <= 0.0) return null
        val rx = dx / dl
        val rz = dz / dl
        var best: Double? = null
        for (s in segments) {
            val ex = s.b.x - s.a.x
            val ez = s.b.z - s.a.z
            val den = rx * ez - rz * ex
            if (abs(den) < 1e-12) continue
            val wx = s.a.x - from.x
            val wz = s.a.z - from.z
            val t = (wx * ez - wz * ex) / den
            val u = (wx * rz - wz * rx) / den
            if (t < 1e-9 || t > max || u < -1e-9 || u > 1 + 1e-9) continue
            if (best == null || t < best) best = t
        }
        return best
    }
}
