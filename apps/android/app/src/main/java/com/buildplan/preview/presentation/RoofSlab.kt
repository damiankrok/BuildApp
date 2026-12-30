package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * OWNER (1425), with a photograph: "to mniej więcej strop lany pod dachem, zamiast samych listewek, wtedy też jest
 * miejsce na poddaszu nad piętrem".
 *
 * The concrete under a pitched roof, folded as one slab: it goes up under each slope as far as the ceiling and then lies
 * level from slope to slope, so there is a floor over the rooms and an attic over the floor. All of it is read from the
 * roof that is there — whatever its slopes, hips and dormers — cut to the walls that carry it, with a hole for every
 * roof window and every chimney. How thick it is and how high the ceiling hangs are DISPLAY ASSUMPTIONS; the ceiling
 * keeps above the head of every window in the gables, for it would otherwise cross the glass.
 */
internal class RoofSlab private constructor(private val cells: List<Cell>, val floor: Double, val ceiling: Double, private val holes: List<Rect>) {
    class Rect(val x0: Double, val x1: Double, val z0: Double, val z1: Double)
    class P(val x: Double, val z: Double)

    /** A convex piece in plan under one slope: y = a·x + b·z + c is the slope's underside, [flat] once it is over the ceiling. */
    class Cell(val ring: List<P>, val a: Double, val b: Double, val c: Double, val thick: Double, val flatTop: Boolean, val flatLow: Boolean) {
        fun slope(x: Double, z: Double) = a * x + b * z + c
        fun inside(x: Double, z: Double): Boolean {
            var side = 0.0
            for (i in ring.indices) {
                val p = ring[i]; val q = ring[(i + 1) % ring.size]
                val s = (q.x - p.x) * (z - p.z) - (q.z - p.z) * (x - p.x)
                if (abs(s) < 1e-9) continue
                if (side == 0.0) side = s else if (side * s < 0) return false
            }
            return true
        }
    }

    private fun top(c: Cell, x: Double, z: Double) = if (c.flatTop) ceiling + THICK else c.slope(x, z) + PROUD
    private fun low(c: Cell, x: Double, z: Double) = if (c.flatLow) ceiling else c.slope(x, z) + PROUD - c.thick

    private class Edge(val cell: Cell, val p: P, val q: P)

    /** The edges with no slab beyond them: the outline and the holes. */
    private val rim: List<Edge> = cells.flatMap { cell ->
        cell.ring.indices.mapNotNull { i ->
            val p = cell.ring[i]; val q = cell.ring[(i + 1) % cell.ring.size]
            val l = sqrt((q.x - p.x) * (q.x - p.x) + (q.z - p.z) * (q.z - p.z))
            if (l < 0.01) return@mapNotNull null
            val mx = (p.x + q.x) / 2; val mz = (p.z + q.z) / 2
            var nx = -(q.z - p.z) / l; var nz = (q.x - p.x) / l
            if (cell.inside(mx + nx * 0.01, mz + nz * 0.01)) { nx = -nx; nz = -nz }
            if (cells.any { it !== cell && it.inside(mx + nx * 0.01, mz + nz * 0.01) }) null else Edge(cell, p, q).let { e ->
                // Wound so that the outside is on the same hand for every edge.
                if ((q.x - p.x) * nz - (q.z - p.z) * nx > 0) e else Edge(cell, q, p)
            }
        }
    }

    /** How high the level part is above the floor it covers, and how much of the plan it takes. */
    val levelArea: Double get() = cells.filter { it.flatTop }.sumOf { area(it.ring) }
    val area: Double get() = cells.sumOf { area(it.ring) }

    /** Whether the ceiling over a point is level and whole. */
    fun level(x: Double, z: Double): Boolean = cells.any { it.flatTop && it.flatLow && it.inside(x, z) }

    /** The concrete seen from above. */
    fun upper(): BuildSite.Mesh = BuildSite.Builder().also { b -> for (c in cells) fan(b, c, up = true) { x, z -> top(c, x, z) } }.build()!!

    /** What is seen from the rooms: the underside, and the sides of the holes. */
    fun under(): BuildSite.Mesh = BuildSite.Builder().also { b ->
        for (c in cells) fan(b, c, up = false) { x, z -> low(c, x, z) }
        for (e in rim) wall(b, e, 0.0) { x, z, y -> if (y) top(e.cell, x, z) else low(e.cell, x, z) }
    }.build()!!

    fun boards(): BuildSite.Mesh = BuildSite.Builder().also { b ->
        for ((i, c) in cells.withIndex()) b.piece(SPAN * i / cells.size) { fan(b, c, up = false) { x, z -> low(c, x, z) - BOARD }; fan(b, c, up = true) { x, z -> low(c, x, z) - 0.003 } }
        // The boards on edge that hold the concrete in, a little over its top.
        for ((i, e) in rim.withIndex()) b.piece(SPAN * i / rim.size) { wall(b, e, BOARD) { x, z, y -> if (y) top(e.cell, x, z) + 0.05 else low(e.cell, x, z) - BOARD }; wall(b, Edge(e.cell, e.q, e.p), 0.0) { x, z, y -> if (y) top(e.cell, x, z) + 0.05 else low(e.cell, x, z) } }
    }.build()!!

    fun steel(): BuildSite.Mesh = BuildSite.Builder().also { b ->
        val x0 = cells.minOf { c -> c.ring.minOf { it.x } }; val x1 = cells.maxOf { c -> c.ring.maxOf { it.x } }
        val z0 = cells.minOf { c -> c.ring.minOf { it.z } }; val z1 = cells.maxOf { c -> c.ring.maxOf { it.z } }
        for (c in cells) {
            fun lay(p: P, up: Double) = Vec3(p.x, low(c, p.x, p.z) + COVER + up, p.z)
            for (i in 1..((x1 - x0) / NET).toInt()) c.across(x0 + i * NET, alongZ = true)?.let { (p, q) -> b.piece(SPAN * 0.5 * i * NET / (x1 - x0)) { bar(lay(p, 0.0), lay(q, 0.0), BAR) } }
            for (i in 1..((z1 - z0) / NET).toInt()) c.across(z0 + i * NET, alongZ = false)?.let { (p, q) -> b.piece(SPAN * (0.5 + 0.5 * i * NET / (z1 - z0))) { bar(lay(p, BAR), lay(q, BAR), BAR) } }
        }
    }.build()!!

    /** Steel props from the floor to the boards, in rows; none where the slab comes down near the floor. */
    fun props(): BuildSite.Mesh? = BuildSite.Builder().also { b ->
        val x0 = cells.minOf { c -> c.ring.minOf { it.x } }; val x1 = cells.maxOf { c -> c.ring.maxOf { it.x } }
        val z0 = cells.minOf { c -> c.ring.minOf { it.z } }; val z1 = cells.maxOf { c -> c.ring.maxOf { it.z } }
        val nx = max(1, ((x1 - x0 - 1.4) / PROP_GAP).toInt()); val nz = max(1, ((z1 - z0 - 1.4) / PROP_GAP).toInt())
        for (i in 0..nx) for (k in 0..nz) {
            val x = x0 + 0.7 + (x1 - x0 - 1.4) * i / nx; val z = z0 + 0.7 + (z1 - z0 - 1.4) * k / nz
            val head = (cells.firstOrNull { it.inside(x, z) } ?: continue).let { low(it, x, z) } - BOARD
            if (head - floor < 1.0) continue
            b.piece(SPAN * i / (nx + 1.0)) {
                bar(Vec3(x, floor, z), Vec3(x, floor + (head - floor) * 0.55, z), 0.06)
                bar(Vec3(x, floor + (head - floor) * 0.5, z), Vec3(x, head, z), 0.043)
            }
        }
    }.build()

    private fun fan(b: BuildSite.Builder, c: Cell, up: Boolean, y: (Double, Double) -> Double) {
        val p = c.ring.map { Vec3(it.x, y(it.x, it.z), it.z) }
        for (i in 1 until p.size - 1) {
            val n = (p[i] - p[0]) cross (p[i + 1] - p[0])
            if (n.length < 1e-7) continue
            val face = if ((n.y > 0) == up) n.normalized() else n.normalized() * -1.0
            val v = b.vertex(p[0], face); b.vertex(p[i], face); b.vertex(p[i + 1], face)
            if ((n.y > 0) == up) b.triangle(v, v + 1, v + 2) else b.triangle(v, v + 2, v + 1)
        }
    }

    /** An upright face on [e], [out] metres outside it. */
    private fun wall(b: BuildSite.Builder, e: Edge, out: Double, y: (Double, Double, Boolean) -> Double) {
        val dx = e.q.x - e.p.x; val dz = e.q.z - e.p.z; val l = sqrt(dx * dx + dz * dz)
        val ox = -dz / l * out; val oz = dx / l * out
        fun at(p: P, high: Boolean) = Vec3(p.x + ox, y(p.x, p.z, high), p.z + oz)
        b.quad(at(e.p, false), at(e.q, false), at(e.q, true), at(e.p, true))
    }

    companion object {
        const val THICK = 0.18
        /** How long the pieces of one kind take to be set, seconds. */
        private const val SPAN = 0.5
        /** The room under the level part, where no window asks for more. */
        const val ROOM = 2.70
        /** Its top lies this much into the roof's own underside, so the two never fight for one face. */
        private const val PROUD = 0.006
        private const val BOARD = 0.027
        /** The concrete ends this far behind the face of the wall it lies on: render covers it (1435), and the two never share a plane. */
        private const val COVERED = 0.02
        private const val COVER = 0.05
        private const val NET = 0.20
        private const val BAR = 0.018
        private const val PROP_GAP = 1.3
        /** An attic lower than this is not worth a level floor: the slab follows the slopes to the ridge. */
        private const val ATTIC = 0.6

        fun of(roof: SceneObject, scene: ModelScene, frames: Map<String, WallFrame>): RoofSlab? {
            if (roof.kind != "roof" || !roof.hasGeometry) return null
            val under = undersides(roof)
            if (under.none { (_, s) -> s.a != 0.0 || s.b != 0.0 }) return null
            val ridge = under.maxOf { (r, s) -> r.maxOf { s.at(it) } }
            // The storey whose walls carry it.
            val floor = scene.levels.map { it.elevation }.filter { it < ridge - 1.8 && it < roof.bounds.min.y }.maxOrNull() ?: return null
            val level = scene.levels.filter { abs(it.elevation - floor) < 0.01 }.map { it.id }
            val walls = scene.objects.filter { it.kind == "wall" && it.hasGeometry && it.levelId in level && it.bounds.max.y > floor + 0.9 }
            val outer = walls.filter { frames[it.id]?.exterior == true }.ifEmpty { walls }
            // The walls this roof stands over, each by its middle: an edge of the roof may end a hair inside a wall's face.
            val carrying = outer.filter { o -> under.any { (r, _) -> within(r, o.bounds.center.x, o.bounds.center.z) } }
            val faces = hull(carrying.flatMap { o -> o.bounds.let { listOf(P(it.min.x, it.min.z), P(it.max.x, it.min.z), P(it.max.x, it.max.z), P(it.min.x, it.max.z)) } }.ifEmpty { return null })
            if (faces.size < 3) return null
            val hull = within(faces, COVERED)
            // A dormer's window looks out over the slope and is none of the ceiling's business: its wall does not stand on the floor.
            val gables = carrying.filter { it.bounds.min.y < floor + 0.3 }.map { it.bounds }
            val heads = scene.objects.filter { o -> o.kind == "opening" && o.levelId in level && o.bounds.max.y > floor + ROOM - 0.05 && o.bounds.center.let { c -> gables.any { c.x in it.min.x..it.max.x && c.z in it.min.z..it.max.z } } }.map { it.bounds.max.y }.filter { it < ridge }
            val ceiling = max(floor + ROOM, (heads.maxOrNull() ?: 0.0) + 0.05)
            val level0 = if (ridge - ceiling - THICK < ATTIC) Double.POSITIVE_INFINITY else ceiling
            val holes = scene.objects.filter { it.hasGeometry && (it.kind == "roofOpening" || it.kind == "rooflight" || it.kind == "chimney" || it.kind == AtticStory.STAIR) && it.bounds.max.y > floor + 0.9 }
                .map { o -> o.bounds.let { Rect(it.min.x - 0.02, it.max.x + 0.02, it.min.z - 0.02, it.max.z + 0.02) } }
            val cells = ArrayList<Cell>()
            for ((ring, s) in under) {
                val thick = THICK * sqrt(1 + s.a * s.a + s.b * s.b)
                var parts = listOf(clip(ring, hull)).filter { it.size > 2 }
                val whole = parts.sumOf { area(it) }
                for (h in holes) parts = parts.flatMap { without(it, h) }
                // A dormer's own little roof lies over the hole it was cut for: what is left of it round the edge is no slab.
                if (parts.sumOf { area(it) } < whole / 2) continue
                // Where the top turns level and where the underside does are two lines: between them it is neither.
                val turnTop = level0 + THICK - PROUD; val turnLow = level0 + thick - PROUD
                for (p in parts) for ((from, to) in listOf(Double.NEGATIVE_INFINITY to min(turnTop, turnLow), min(turnTop, turnLow) to max(turnTop, turnLow), max(turnTop, turnLow) to Double.POSITIVE_INFINITY)) {
                    var piece = p
                    if (from.isInfinite() && from > 0) continue
                    if (!from.isInfinite()) piece = cut(piece) { s.at(it) - from }
                    if (!to.isInfinite()) piece = cut(piece) { to - s.at(it) }
                    if (piece.size < 3 || area(piece) < 1e-3) continue
                    val m = P(piece.sumOf { it.x } / piece.size, piece.sumOf { it.z } / piece.size)
                    // Two undersides over one another (a dormer over its slope): the first found carries the slab.
                    if (cells.any { it.inside(m.x, m.z) }) continue
                    val y = s.at(m)
                    cells += Cell(piece, s.a, s.b, s.c, thick, flatTop = y > turnTop, flatLow = y > turnLow)
                }
            }
            return cells.takeIf { it.isNotEmpty() }?.let { RoofSlab(it, floor, level0, holes) }?.takeIf { it.area > 4.0 }
        }

        /** Convex [r] with every side moved in by [by]. */
        private fun within(r: List<P>, by: Double): List<P> {
            val m = P(r.sumOf { it.x } / r.size, r.sumOf { it.z } / r.size)
            return r.indices.fold(r) { left, i ->
                val p = r[i]; val q = r[(i + 1) % r.size]
                val l = sqrt((q.x - p.x) * (q.x - p.x) + (q.z - p.z) * (q.z - p.z))
                val away = { v: P -> ((q.x - p.x) * (v.z - p.z) - (q.z - p.z) * (v.x - p.x)) / l }
                val side = if (away(m) > 0) 1.0 else -1.0
                cut(left) { side * away(it) - by }
            }.takeIf { it.size > 2 } ?: r
        }

        private class Slope(val a: Double, val b: Double, val c: Double) { fun at(p: P) = a * p.x + b * p.z + c }

        private fun undersides(roof: SceneObject): List<Pair<List<P>, Slope>> {
            val p = roof.positions
            return roof.parts.filter { it.part == GeometryPart.ROOF || it.part == GeometryPart.ROOF_PLANE }.flatMap { part -> (part.first until part.first + part.count - 2 step 3).mapNotNull { v ->
                val (a, b, c) = (0..2).map { Vec3(p[(v + it) * 3].toDouble(), p[(v + it) * 3 + 1].toDouble(), p[(v + it) * 3 + 2].toDouble()) }
                val n = (b - a) cross (c - a)
                if (n.length < 1e-5 || n.y / n.length > -0.2) return@mapNotNull null
                val u = n * (1 / n.length)
                listOf(P(a.x, a.z), P(b.x, b.z), P(c.x, c.z)) to Slope(-u.x / u.y, -u.z / u.y, (u dot a) / u.y).let { if (abs(it.a) + abs(it.b) < 0.02) Slope(0.0, 0.0, it.c) else it }
            } }.sortedByDescending { area(it.first) }
        }

        internal fun area(r: List<P>): Double = abs(r.indices.sumOf { i -> val a = r[i]; val b = r[(i + 1) % r.size]; a.x * b.z - b.x * a.z }) / 2

        private fun within(r: List<P>, x: Double, z: Double) = Cell(r, 0.0, 0.0, 0.0, 0.0, false, false).inside(x, z)

        /** The part of convex [r] where [keep] is not negative. */
        private fun cut(r: List<P>, keep: (P) -> Double): List<P> {
            val out = ArrayList<P>()
            for (i in r.indices) {
                val a = r[i]; val b = r[(i + 1) % r.size]; val ka = keep(a); val kb = keep(b)
                if (ka >= 0) out += a
                if (ka * kb < 0) { val t = ka / (ka - kb); out += P(a.x + (b.x - a.x) * t, a.z + (b.z - a.z) * t) }
            }
            return out
        }

        private fun clip(r: List<P>, hull: List<P>): List<P> {
            var out = r
            for (i in hull.indices) { val a = hull[i]; val b = hull[(i + 1) % hull.size]; out = cut(out) { (b.x - a.x) * (it.z - a.z) - (b.z - a.z) * (it.x - a.x) }; if (out.size < 3) return emptyList() }
            return out
        }

        private fun without(r: List<P>, h: Rect): List<List<P>> {
            if (r.maxOf { it.x } <= h.x0 || r.minOf { it.x } >= h.x1 || r.maxOf { it.z } <= h.z0 || r.minOf { it.z } >= h.z1) return listOf(r)
            val mid = cut(cut(r) { it.x - h.x0 }) { h.x1 - it.x }
            return listOf(cut(r) { h.x0 - it.x }, cut(r) { it.x - h.x1 }, cut(mid) { h.z0 - it.z }, cut(mid) { it.z - h.z1 }).filter { it.size > 2 && area(it) > 1e-4 }
        }

        /** Going round so that the inside is on the side [clip] keeps. */
        private fun hull(points: List<P>): List<P> {
            val s = points.sortedWith(compareBy({ it.x }, { it.z }))
            fun half(of: List<P>) = ArrayList<P>().also { h -> for (p in of) { while (h.size > 1 && (h[h.size - 1].x - h[h.size - 2].x) * (p.z - h[h.size - 2].z) - (h[h.size - 1].z - h[h.size - 2].z) * (p.x - h[h.size - 2].x) <= 1e-9) h.removeAt(h.size - 1); h += p } }
            return half(s).dropLast(1) + half(s.reversed()).dropLast(1)
        }

        private fun Cell.across(at: Double, alongZ: Boolean): Pair<P, P>? {
            val hit = ring.indices.mapNotNull { i ->
                val p = ring[i]; val q = ring[(i + 1) % ring.size]
                val a = if (alongZ) p.x else p.z; val b = if (alongZ) q.x else q.z
                if ((a - at) * (b - at) >= 0) null else { val t = (at - a) / (b - a); P(p.x + (q.x - p.x) * t, p.z + (q.z - p.z) * t) }
            }
            if (hit.size != 2) return null
            val (p, q) = hit
            return if (abs(p.x - q.x) + abs(p.z - q.z) < 0.08) null else p to q
        }
    }
}
