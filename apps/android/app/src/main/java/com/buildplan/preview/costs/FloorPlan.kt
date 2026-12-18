package com.buildplan.preview.costs

import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * K1.5: the storeys of the open house seen from above, for picking what a cost is for — drawn from the same scene the
 * 3D view draws, so the plan and the model never disagree and every house the app opens has one (shipped, downloaded
 * or analysed on the phone).
 *
 * Nothing is built here: the plan only looks at triangles the compiler already made. A room is the top face of its
 * `ROOM_FLOOR`; a wall is its triangles cut by a level plane a little above its storey's floor ([CUT_ABOVE_FLOOR]), so
 * a door through it shows as the gap it is and a window over a parapet keeps the wall whole. Coordinates are the
 * render frame's metres: x to the right of the front facade, z towards the viewer (the front facade has the largest
 * z), which drawn with z downwards is the house seen from above, not mirrored.
 */

/** A point of the plan, in metres. */
data class PlanPoint(val x: Double, val z: Double)

data class PlanSegment(val a: PlanPoint, val b: PlanPoint) {
    val length: Double get() = hypot(b.x - a.x, b.z - a.z)

    fun distanceTo(p: PlanPoint): Double {
        val dx = b.x - a.x
        val dz = b.z - a.z
        val len2 = dx * dx + dz * dz
        val t = if (len2 <= 0.0) 0.0 else (((p.x - a.x) * dx + (p.z - a.z) * dz) / len2).coerceIn(0.0, 1.0)
        return hypot(p.x - (a.x + t * dx), p.z - (a.z + t * dz))
    }
}

data class PlanBounds(val minX: Double, val minZ: Double, val maxX: Double, val maxZ: Double) {
    val width: Double get() = maxX - minX
    val depth: Double get() = maxZ - minZ
    val isEmpty: Boolean get() = maxX < minX || maxZ < minZ

    fun union(o: PlanBounds): PlanBounds = when {
        isEmpty -> o
        o.isEmpty -> this
        else -> PlanBounds(min(minX, o.minX), min(minZ, o.minZ), max(maxX, o.maxX), max(maxZ, o.maxZ))
    }

    fun include(p: PlanPoint): PlanBounds =
        if (isEmpty) PlanBounds(p.x, p.z, p.x, p.z) else PlanBounds(min(minX, p.x), min(minZ, p.z), max(maxX, p.x), max(maxZ, p.z))

    companion object {
        val EMPTY = PlanBounds(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY)
    }
}

/**
 * One floor region of the model: a room object's floor seen from above. [id] is the scene's room object id — the
 * selection unit, never a triangle index. [triangles] is 6 numbers (x, z of three corners) per triangle, each wound
 * the same way; [edges] is its outline (the floor edges no other floor triangle shares).
 */
class PlanRegion(
    val id: String,
    val levelId: String,
    val triangles: DoubleArray,
    val edges: List<PlanSegment>,
    val areaM2: Double,
    /** The model's own word for the room (its usage), when it has one. */
    val usage: String?,
    /** Where its name is written: inside the region. */
    val labelAt: PlanPoint,
    val bounds: PlanBounds,
) {
    val triangleCount: Int get() = triangles.size / 6

    /** The outline's length, metres. */
    val perimeterM: Double get() = edges.sumOf { it.length }

    fun contains(p: PlanPoint): Boolean {
        if (p.x < bounds.minX - EPS || p.x > bounds.maxX + EPS || p.z < bounds.minZ - EPS || p.z > bounds.maxZ + EPS) return false
        for (t in 0 until triangleCount) if (inTriangle(triangles, t * 6, p)) return true
        return false
    }

    /** 0 inside; otherwise how far the point is from the region's outline. */
    fun distanceTo(p: PlanPoint): Double = if (contains(p)) 0.0 else edges.minOfOrNull { it.distanceTo(p) } ?: Double.POSITIVE_INFINITY
}

/** A wall cut at the plan's height: the closed outlines of its section (a door through it leaves a gap between two). */
class PlanWall(val objectId: String, val exterior: Boolean, val loops: List<List<PlanPoint>>) {
    val segments: List<PlanSegment> by lazy {
        loops.flatMap { loop -> loop.indices.map { i -> PlanSegment(loop[i], loop[(i + 1) % loop.size]) } }
    }

    fun contains(p: PlanPoint): Boolean {
        var inside = false
        for (loop in loops) if (inRing(loop, p)) inside = !inside
        return inside
    }
}

/** A window of the storey, as the line its glazing makes seen from above. */
class PlanWindow(val objectId: String, val line: PlanSegment)

/** One storey's plan. [levelIndex] and [levelLabel] are the scene level's. */
class StoreyPlan(
    val levelId: String,
    val levelIndex: Int,
    val levelLabel: String,
    val regions: List<PlanRegion>,
    val walls: List<PlanWall>,
    val windows: List<PlanWindow>,
    val bounds: PlanBounds,
    /** K1.8: the storey's doors seen from above — where their gaps are; how they swing is the drawing's ([PlanSymbols]). */
    val doorways: List<PlanDoorway> = emptyList(),
) {
    val exteriorWalls: List<PlanWall> get() = walls.filter { it.exterior }

    fun region(id: String): PlanRegion? = regions.firstOrNull { it.id == id }

    /**
     * What a touch at [p] means, with [slopM] metres of reach for a finger: on (or just outside) an exterior wall it
     * is the storey; in a room it is that room; on an interior wall the nearest room within reach.
     */
    fun hit(p: PlanPoint, slopM: Double): PlanHit? {
        val exterior = exteriorWalls
        if (exterior.any { it.contains(p) }) return PlanHit.Storey
        regions.firstOrNull { it.contains(p) }?.let { return PlanHit.Region(it.id) }
        val wallDistance = exterior.minOfOrNull { w -> w.segments.minOfOrNull { it.distanceTo(p) } ?: Double.POSITIVE_INFINITY } ?: Double.POSITIVE_INFINITY
        val nearest = regions.map { it to it.distanceTo(p) }.minByOrNull { it.second }
        return when {
            nearest != null && nearest.second <= slopM && nearest.second < wallDistance -> PlanHit.Region(nearest.first.id)
            wallDistance <= slopM -> PlanHit.Storey
            else -> null
        }
    }
}

sealed interface PlanHit {
    data object Storey : PlanHit

    data class Region(val id: String) : PlanHit
}

object FloorPlans {
    /**
     * The section's height above a storey's floor: above a door's threshold, below a window's parapet, so doors read
     * as gaps and windows do not cut the wall.
     */
    const val CUT_ABOVE_FLOOR = 0.3

    /** The farthest two open ends of a wall's section are joined: thicker than any wall, narrower than any door. */
    const val JAMB_REACH_M = 0.7

    private val EXTERIOR = setOf(SemanticGroup.WALL_MAIN, SemanticGroup.WALL_SECONDARY, SemanticGroup.WALL_CLADDING)

    /** Every storey that has a floor region or a wall, from the ground up. */
    fun of(scene: ModelScene): List<StoreyPlan> = scene.levels.sortedBy { it.index }.mapNotNull { level ->
        val onLevel = scene.objects.filter { it.levelId == level.id }
        val regions = onLevel.filter { it.kind == "room" }.mapNotNull { regionOf(it, level.id) }.sortedBy { it.id }
        val cut = level.elevation + CUT_ABOVE_FLOOR
        val walls = onLevel.filter { it.kind == "wall" }.mapNotNull { wallOf(it, cut) }
        val windows = onLevel.filter { it.kind == "window" }.mapNotNull { windowOf(it) }
        val doorways = onLevel.filter { it.kind == "door" }.mapNotNull { doorwayOf(it) }
        if (regions.isEmpty() && walls.isEmpty()) return@mapNotNull null
        var bounds = PlanBounds.EMPTY
        for (r in regions) bounds = bounds.union(r.bounds)
        for (w in walls) for (loop in w.loops) for (p in loop) bounds = bounds.include(p)
        StoreyPlan(level.id, level.index, level.label, regions, walls, windows, bounds, doorways)
    }

    /** All storeys drawn in one frame, so turning from one storey to the next keeps the house where it was. */
    fun frame(plans: List<StoreyPlan>): PlanBounds = plans.fold(PlanBounds.EMPTY) { acc, p -> acc.union(p.bounds) }

    internal fun regionOf(o: SceneObject, levelId: String): PlanRegion? {
        val up = ArrayList<Double>()
        val down = ArrayList<Double>()
        for (part in o.parts) {
            if (part.part != GeometryPart.ROOM_FLOOR) continue
            var v = part.first
            while (v + 2 < part.first + part.count) {
                val i = v * 3
                val ax = o.positions[i].toDouble(); val ay = o.positions[i + 1].toDouble(); val az = o.positions[i + 2].toDouble()
                val bx = o.positions[i + 3].toDouble(); val by = o.positions[i + 4].toDouble(); val bz = o.positions[i + 5].toDouble()
                val cx = o.positions[i + 6].toDouble(); val cy = o.positions[i + 7].toDouble(); val cz = o.positions[i + 8].toDouble()
                v += 3
                // the y component of (b - a) x (c - a), against the triangle's size: a horizontal face only
                val ny = (bz - az) * (cx - ax) - (bx - ax) * (cz - az)
                val ux = bx - ax; val uy = by - ay; val uz = bz - az
                val wx = cx - ax; val wy = cy - ay; val wz = cz - az
                val nx = uy * wz - uz * wy
                val nz = ux * wy - uy * wx
                val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
                if (len < 1e-12 || abs(ny) < 0.5 * len) continue
                val target = if (ny > 0) up else down
                // each triangle wound counter-clockwise in (x, z), so a path of them fills without gaps
                if (cross2(ax, az, bx, bz, cx, cz) >= 0) target.addAll(listOf(ax, az, bx, bz, cx, cz)) else target.addAll(listOf(ax, az, cx, cz, bx, bz))
            }
        }
        // the floor's top face (a bundle wound the other way still has its footprint, once)
        val tris = (if (up.isNotEmpty()) up else down).toDoubleArray()
        if (tris.isEmpty()) return null
        var area = 0.0
        var bounds = PlanBounds.EMPTY
        var bestArea = -1.0
        var best = PlanPoint(0.0, 0.0)
        var cx = 0.0
        var cz = 0.0
        val count = tris.size / 6
        val edgeUse = LinkedHashMap<Pair<Long, Long>, Pair<PlanSegment, Int>>()
        for (t in 0 until count) {
            val o6 = t * 6
            val a = abs(cross2(tris[o6], tris[o6 + 1], tris[o6 + 2], tris[o6 + 3], tris[o6 + 4], tris[o6 + 5])) / 2
            area += a
            val mx = (tris[o6] + tris[o6 + 2] + tris[o6 + 4]) / 3
            val mz = (tris[o6 + 1] + tris[o6 + 3] + tris[o6 + 5]) / 3
            cx += mx * a
            cz += mz * a
            if (a > bestArea) {
                bestArea = a
                best = PlanPoint(mx, mz)
            }
            for (k in 0 until 3) {
                val p = PlanPoint(tris[o6 + k * 2], tris[o6 + k * 2 + 1])
                val q = PlanPoint(tris[o6 + ((k + 1) % 3) * 2], tris[o6 + ((k + 1) % 3) * 2 + 1])
                bounds = bounds.include(p)
                val kp = key(p)
                val kq = key(q)
                val edgeKey = if (kp <= kq) kp to kq else kq to kp
                val seen = edgeUse[edgeKey]
                edgeUse[edgeKey] = if (seen == null) PlanSegment(p, q) to 1 else seen.first to seen.second + 1
            }
        }
        if (area <= 0.0) return null
        val centroid = PlanPoint(cx / area, cz / area)
        val edges = edgeUse.values.filter { it.second == 1 }.map { it.first }
        val probe = PlanRegion(o.id, levelId, tris, edges, area, null, best, bounds)
        // the area-weighted centre when it lies on the floor (it may not, in an L); otherwise the largest triangle's
        val labelAt = if (probe.contains(centroid)) centroid else best
        val usage = o.metadata?.facts?.firstOrNull { it.label == "Usage" }?.value?.trim()?.takeIf { it.isNotEmpty() }
        return PlanRegion(o.id, levelId, tris, edges, area, usage, labelAt, bounds)
    }

    private fun wallOf(o: SceneObject, cutY: Double): PlanWall? {
        val segments = ArrayList<PlanSegment>()
        var exterior = false
        var interior = false
        for (part in o.parts) {
            if (part.part != GeometryPart.WALL) continue
            when {
                part.semanticGroup == SemanticGroup.WALL_INTERIOR -> interior = true
                part.semanticGroup in EXTERIOR -> exterior = true
                else -> continue
            }
            var v = part.first
            while (v + 2 < part.first + part.count) {
                sectionOf(o.positions, v * 3, cutY)?.let { segments.add(it) }
                v += 3
            }
        }
        if (segments.isEmpty() || (!exterior && !interior)) return null
        val loops = closeOpenEnds(chain(segments)).filter { it.size >= 3 }
        return if (loops.isEmpty()) null else PlanWall(o.id, exterior, loops)
    }

    private fun windowOf(o: SceneObject): PlanWindow? {
        val glass = o.parts.filter { it.part == GeometryPart.WINDOW_GLASS }.ifEmpty { o.parts.filter { it.part == GeometryPart.WINDOW_FRAME } }
        val points = ArrayList<PlanPoint>()
        for (part in glass) {
            for (v in part.first until part.first + part.count) points.add(PlanPoint(o.positions[v * 3].toDouble(), o.positions[v * 3 + 2].toDouble()))
        }
        if (points.size < 2) return null
        // the glazing's two farthest corners seen from above: the line it makes in the wall
        val distinct = points.distinctBy { key(it) }
        var best: PlanSegment? = null
        for (i in distinct.indices) for (j in i + 1 until distinct.size) {
            val s = PlanSegment(distinct[i], distinct[j])
            if (best == null || s.length > best.length) best = s
        }
        return best?.takeIf { it.length > 0.05 }?.let { PlanWindow(o.id, it) }
    }

    private val DOOR_PARTS = setOf(GeometryPart.DOOR_FRAME, GeometryPart.DOOR_LEAF, GeometryPart.DOOR_PANEL, GeometryPart.DOOR_GLASS)

    /**
     * K1.8: a door's gap seen from above — its frame and leaf (or panels), their points' long axis: the jambs are the
     * two ends of their extent along it, on the line through their middle. Hinged when it has a leaf.
     */
    private fun doorwayOf(o: SceneObject): PlanDoorway? {
        val parts = o.parts.filter { it.part in DOOR_PARTS }
        var n = 0
        var sx = 0.0
        var sz = 0.0
        for (part in parts) for (v in part.first until part.first + part.count) {
            sx += o.positions[v * 3]
            sz += o.positions[v * 3 + 2]
            n++
        }
        if (n < 3) return null
        val cx = sx / n
        val cz = sz / n
        var xx = 0.0
        var xz = 0.0
        var zz = 0.0
        for (part in parts) for (v in part.first until part.first + part.count) {
            val dx = o.positions[v * 3] - cx
            val dz = o.positions[v * 3 + 2] - cz
            xx += dx * dx
            xz += dx * dz
            zz += dz * dz
        }
        // the principal axis of the points' spread (the gap's direction)
        val angle = 0.5 * kotlin.math.atan2(2 * xz, xx - zz)
        val ux = kotlin.math.cos(angle)
        val uz = kotlin.math.sin(angle)
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (part in parts) for (v in part.first until part.first + part.count) {
            val t = (o.positions[v * 3] - cx) * ux + (o.positions[v * 3 + 2] - cz) * uz
            lo = min(lo, t)
            hi = max(hi, t)
        }
        if (hi - lo < 0.2) return null
        val hinged = o.parts.any { it.part == GeometryPart.DOOR_LEAF }
        return PlanDoorway(o.id, PlanPoint(cx + ux * lo, cz + uz * lo), PlanPoint(cx + ux * hi, cz + uz * hi), hinged)
    }

    /**
     * The segment where one triangle crosses the plane y = [cutY], or null. Each crossing is computed from the edge's
     * two corners in one fixed order, so the triangle on the other side of that edge yields the identical point and
     * the segments join exactly.
     */
    private fun sectionOf(p: FloatArray, i: Int, cutY: Double): PlanSegment? {
        val d = DoubleArray(3) { k -> (p[i + k * 3 + 1] - cutY).let { if (abs(it) < 1e-9) 1e-9 else it } }
        val hits = ArrayList<PlanPoint>(2)
        for (k in 0 until 3) {
            val m = (k + 1) % 3
            if ((d[k] > 0) == (d[m] > 0)) continue
            val first = if (less(p, i + k * 3, i + m * 3)) k else m
            val second = if (first == k) m else k
            val f = i + first * 3
            val s = i + second * 3
            val t = d[first] / (d[first] - d[second])
            hits.add(PlanPoint(p[f] + t * (p[s] - p[f]), p[f + 2] + t * (p[s + 2] - p[f + 2])))
        }
        return if (hits.size == 2 && key(hits[0]) != key(hits[1])) PlanSegment(hits[0], hits[1]) else null
    }

    private fun less(p: FloatArray, a: Int, b: Int): Boolean = when {
        p[a] != p[b] -> p[a] < p[b]
        p[a + 1] != p[b + 1] -> p[a + 1] < p[b + 1]
        else -> p[a + 2] < p[b + 2]
    }

    private class Chain(val points: MutableList<PlanPoint>, var closed: Boolean)

    /**
     * A wall's own triangles stop at an opening (its jambs belong to the opening), so its section there is two open
     * lines — the wall's two faces. Each open end is joined to the nearest other open end within [JAMB_REACH_M],
     * nearest pairs first: across the wall's thickness, never across a door (wider than any wall is thick). What
     * still does not close is dropped rather than drawn as a wedge.
     */
    private fun closeOpenEnds(chains: List<Chain>): List<List<PlanPoint>> {
        val open = chains.filter { !it.closed && it.points.size >= 2 }.toMutableList()
        while (true) {
            var best: Triple<Int, Int, Double>? = null // (end a, end b, distance); end = chain index * 2 + (0 start, 1 end)
            for (i in open.indices) for (j in i until open.size) for (ea in 0..1) for (eb in 0..1) {
                if (i == j && ea >= eb) continue
                val a = if (ea == 0) open[i].points.first() else open[i].points.last()
                val b = if (eb == 0) open[j].points.first() else open[j].points.last()
                val d = hypot(a.x - b.x, a.z - b.z)
                if (d <= JAMB_REACH_M && (best == null || d < best.third)) best = Triple(i * 2 + ea, j * 2 + eb, d)
            }
            val (ea, eb, _) = best ?: break
            val ci = ea / 2
            val cj = eb / 2
            if (ci == cj) {
                open[ci].closed = true
                open.removeAt(ci)
                continue
            }
            // make chain i end at its joined end and chain j start at its joined end, then append j to i
            val a = open[ci]
            val b = open[cj]
            if (ea % 2 == 0) a.points.reverse()
            if (eb % 2 == 1) b.points.reverse()
            a.points.addAll(b.points)
            open.removeAt(cj)
        }
        return chains.filter { it.closed }.map { it.points }
    }

    /** Join section segments end to end into outlines, each marked closed or not. */
    private fun chain(segments: List<PlanSegment>): List<Chain> {
        val at = HashMap<Long, MutableList<Int>>()
        for ((i, s) in segments.withIndex()) {
            at.getOrPut(key(s.a)) { mutableListOf() }.add(i)
            at.getOrPut(key(s.b)) { mutableListOf() }.add(i)
        }
        val used = BooleanArray(segments.size)
        val loops = ArrayList<Chain>()
        for (start in segments.indices) {
            if (used[start]) continue
            used[start] = true
            val loop = mutableListOf(segments[start].a, segments[start].b)
            var closed = false
            val first = key(segments[start].a)
            while (true) {
                val end = key(loop.last())
                if (end == first) {
                    loop.removeAt(loop.size - 1)
                    closed = true
                    break
                }
                val next = at[end]?.firstOrNull { !used[it] } ?: break
                used[next] = true
                val s = segments[next]
                loop.add(if (key(s.a) == end) s.b else s.a)
            }
            loops.add(Chain(loop, closed))
        }
        return loops
    }

    /** A point's identity to a tenth of a millimetre. */
    private fun key(p: PlanPoint): Long = (p.x * 1e4).roundToLong() * 2_000_003L + (p.z * 1e4).roundToLong()
}

private const val EPS = 1e-6

private fun cross2(ax: Double, az: Double, bx: Double, bz: Double, cx: Double, cz: Double): Double = (bx - ax) * (cz - az) - (bz - az) * (cx - ax)

private fun inTriangle(t: DoubleArray, o: Int, p: PlanPoint): Boolean {
    val d1 = cross2(t[o], t[o + 1], t[o + 2], t[o + 3], p.x, p.z)
    val d2 = cross2(t[o + 2], t[o + 3], t[o + 4], t[o + 5], p.x, p.z)
    val d3 = cross2(t[o + 4], t[o + 5], t[o], t[o + 1], p.x, p.z)
    val neg = d1 < -EPS || d2 < -EPS || d3 < -EPS
    val pos = d1 > EPS || d2 > EPS || d3 > EPS
    return !(neg && pos)
}

private fun inRing(ring: List<PlanPoint>, p: PlanPoint): Boolean {
    var inside = false
    var j = ring.size - 1
    for (i in ring.indices) {
        val a = ring[i]
        val b = ring[j]
        if ((a.z > p.z) != (b.z > p.z) && p.x < (b.x - a.x) * (p.z - a.z) / (b.z - a.z) + a.x) inside = !inside
        j = i
    }
    return inside
}
