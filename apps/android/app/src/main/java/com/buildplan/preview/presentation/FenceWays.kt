package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import java.lang.ref.WeakReference
import kotlin.math.*

/** The line of the post axes as one closed way: metres from corner 0, an angle on the oval. */
internal class FenceTrack(private val plot: Plot) {
    private val start = DoubleArray(plot.corners.size + 1).also { for (i in plot.corners.indices) it[i + 1] = it[i] + plot.length(i) }
    val period = if (plot.round) 2 * PI else start.last()
    private val rx = plot.width / 2 - FenceLine.RIM
    private val rz = plot.depth / 2 - FenceLine.RIM

    fun startOf(side: Int) = if (plot.round) 0.0 else start[side]
    fun endOf(side: Int) = if (plot.round) period else start[side + 1]
    fun side(s: Double): Int = if (plot.round) 0 else (0 until plot.corners.size).firstOrNull { s < start[it + 1] - 1e-9 } ?: plot.corners.lastIndex

    /** The nearest place on the fence. */
    fun place(p: Vec3): Double {
        if (plot.round) return atan2((p.z - plot.offsetZ) / rz, (p.x - plot.offsetX) / rx)
        var best = 0.0
        var off = Double.MAX_VALUE
        for (i in plot.corners.indices) {
            val a = plot.corner(i)
            val v = plot.along(i)
            val t = ((p - a) dot v).coerceIn(0.0, start[i + 1] - start[i])
            val d = (p - a - v * t).length
            if (d < off - 1e-9) { off = d; best = start[i] + t }
        }
        return best % period
    }

    fun at(s: Double): Vec3 {
        if (plot.round) return plot.oval(s, FenceLine.RIM)
        val w = s.mod(period)
        val i = side(w)
        return plot.corner(i) + plot.along(i) * (w - start[i])
    }

    /** Along the fence, and metres of fence to one step of the place. */
    fun along(s: Double) = if (plot.round) Vec3(-rx * sin(s), 0.0, rz * cos(s)).normalized() else plot.along(side(s.mod(period)))
    fun pace(s: Double) = if (plot.round) hypot(rx * sin(s), rz * cos(s)) else 1.0
}

/**
 * Where the fence opens and how the house is reached from there: the car gate with the drive from the garage, the
 * wicket with the path from the front door. An opening nobody has moved stands where the way straight out of the house
 * meets the fence; near a corner it steps aside as far as it needs. In metres from the centre of the model, but for
 * [drive] and [footpath], which are in the world.
 */
internal class FenceWays private constructor(private val facts: Facts, val plot: Plot) {
    val track = FenceTrack(plot)

    /**
     * One opening: from [a] back to [b] along side [side] of the fence, [middle] on the track. [before] and [after]: metres of
     * straight fence free on either side of its middle, towards [b] and towards [a].
     */
    class Way(val side: Int, val middle: Double, val half: Double, val a: Vec3, val b: Vec3, val out: Vec3, val before: Double, val after: Double, val straight: Boolean)

    val anchors by lazy { facts.anchors(plot) }
    /** Where the drive and the path begin: where the owner put them, else where the garage and the front door are. */
    val garage: Door? = facts.garage?.let { found -> plot.driveFrom?.let(facts::stand) ?: found }
    val door: Door? = facts.door?.let { found -> plot.pathFrom?.let(facts::stand) ?: found }
    val gate: Way? = garage?.let { resolve(it, plot.gate, facts.gateHalf, null, 0.65 + 0.01, false) }
    val wicket: Way? = door?.let { resolve(it, plot.wicket, FenceLine.WICKET_HALF, gate, 0.5 + 0.09, true) }

    /** The way from the garage to the gate, in the world; null where there is none. */
    val drive: PathAxis? by lazy {
        val from = garage ?: return@lazy null
        val w = gate
        if (w == null || w.straight) {
            val length = plot.reach(from.x, from.z, from.dx, from.dz, 0.32)
            if (length > 0.65) PathAxis(facts.cx + from.x, facts.cz + from.z, from.dx, from.dz, length) else null
        } else route(from, w, facts.gateHalf + 0.6, facts.gateHalf, 0.6)
    }

    /** The way from the front door to the wicket, or to the fence where there is none; in the world. */
    val footpath: PathAxis? by lazy {
        val from = door ?: return@lazy null
        val w = wicket
        if (w == null || w.straight) {
            val slant = w?.let { abs(from.dx * it.out.z - from.dz * it.out.x) / max(0.5, from.dx * it.out.x + from.dz * it.out.z) } ?: 0.0
            // The last slab ends short of a slanting fence with its corner, not with its middle.
            val length = plot.reach(from.x, from.z, from.dx, from.dz, 0.40) - slant * Scenery.PATH_WIDTH_M / 2
            if (length > 0.5) PathAxis(facts.cx + from.x, facts.cz + from.z, from.dx, from.dz, length) else null
        } else route(from, w, 1.1, Scenery.PATH_WIDTH_M / 2, 0.4, 0.09)
    }

    private fun route(from: Door, w: Way, radius: Double, half: Double, last: Double, short: Double = 0.0): PathAxis? {
        val c = Vec3(facts.cx, 0.0, facts.cz)
        val house = facts.ground
        val end = track.at(w.middle)
        val blocked = { x: Double, z: Double ->
            house.distance(x + c.x, z + c.z) < half + 0.12 ||
                (Vec3(x, 0.0, z) - end).length > half * 1.5 + 0.5 && !plot.inside(x, z, FenceLine.RIM + half + 0.1)
        }
        val b = facts.box
        val far = half + 0.6
        val round = listOf(Vec3(b.max.x + far, 0.0, b.min.z - far), Vec3(b.max.x + far, 0.0, b.max.z + far), Vec3(b.min.x - far, 0.0, b.max.z + far), Vec3(b.min.x - far, 0.0, b.min.z - far))
        // Wide bends where there is room for them, and in a tight yard as tight as the paving can go round. A way that
        // would go on and on round the house is none: the gate stands, and the owner sees that it is of no use there.
        val start = Vec3(from.x, 0.0, from.z)
        val most = (end - start).length * 2.2 + 12
        for (r in doubleArrayOf(radius * 1.8, radius, half + 0.05)) {
            val line = WayOut(round, blocked).find(start, Vec3(from.dx, 0.0, from.dz), end - w.out * short, w.out, r, last)
            if (line != null && WayOut.length(line) < most) return PathAxis.along(line.map { it + c })
        }
        return null
    }

    private fun resolve(door: Door, moved: PlotOpening?, wanted: Double, taken: Way?, least: Double, swings: Boolean): Way? {
        val out = Vec3(door.dx, 0.0, door.dz)
        val from = Vec3(door.x, 0.0, door.z)
        val far = plot.reach(door.x, door.z, door.dx, door.dz, FenceLine.RIM)
        if (moved == null && far < least) return null
        val ahead = from + out * far
        if (plot.round) {
            if (moved == null) {
                val across = Vec3(out.z, 0.0, -out.x) * wanted
                fun end(p: Vec3) = p + out * plot.reach(p.x, p.z, out.x, out.z, FenceLine.RIM)
                val a = end(from - across); val b = end(from + across)
                if ((a - from) dot out < 0.20 || (b - from) dot out < 0.20 || taken != null && near(taken, a, b, wanted)) return null
                return Way(0, track.place(ahead), wanted, a, b, out, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, true)
            }
            var s = moved.at
            taken?.let {
                val room = (it.half + wanted + BETWEEN) / track.pace(s)
                val off = atan2(sin(s - it.middle), cos(s - it.middle))
                if (abs(off) < room) s = it.middle + (if (off < 0) -room else room)
            }
            val turn = asin((wanted / track.pace(s)).coerceAtMost(0.9))
            val t = track.along(s)
            return Way(0, s, wanted, track.at(s + turn), track.at(s - turn), Vec3(t.z, 0.0, -t.x), Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, false)
        }
        val s = if (moved == null) track.place(ahead) else moved.side.mod(plot.corners.size).let { track.startOf(it) + moved.at.coerceIn(0.0, plot.length(it)) }
        val side = moved?.side?.mod(plot.corners.size) ?: track.side(s)
        fun way(side: Int, s: Double, half: Double, lo: Double, hi: Double, straight: Boolean): Way {
            val v = plot.along(side)
            val at = track.at(s).let { if (straight && moved == null) ahead else it }
            return Way(side, s, half, at + v * half, at - v * half, plot.away(side), s - lo, hi - s, straight)
        }
        if (moved == null && plot.square && (abs(out.x) < 1e-6 || abs(out.z) < 1e-6) && (taken == null || plot.gate == null)) {
            // As it always was: an opening gives way to a corner and to a wall by growing narrower.
            val v = plot.along(side)
            if (abs(v dot out) > 1e-6) return null
            var lo = track.startOf(side); var hi = track.endOf(side)
            for ((l, r) in anchors) if (abs((l - ahead) dot out) < 0.002 && abs((r - ahead) dot out) < 0.002) {
                val x = s + ((l - ahead) dot v); val y = s + ((r - ahead) dot v)
                if (max(x, y) > s) hi = min(hi, min(x, y))
                if (min(x, y) < s) lo = max(lo, max(x, y))
            }
            val half = minOf(wanted, s - lo, hi - s)
            if (half < 0.26 || far < 0.20) return null
            return way(side, s, half, lo, hi, true).takeUnless { taken != null && near(taken, it.a, it.b, half) }
        }
        val lean = out dot plot.away(side)
        val direct = moved == null || (track.at(s) - ahead).length < 0.3
        val half = if (direct && lean > STRAIGHT) wanted / lean else wanted
        // Every stretch of fence it could stand on, and of those the nearest place.
        var best: Way? = null
        var gap = Double.MAX_VALUE
        for ((k, lo, hi) in runs(taken, swings)) {
            val need = if (k == side) half else wanted
            val room = hi - lo
            if (room < 2 * need * 0.75) continue
            val at = if (room <= 2 * need) (lo + hi) / 2 else s.coerceIn(lo + need, hi - need).let { near -> if (k == side) near else if (cyclic(lo + need, s) < cyclic(hi - need, s)) lo + need else hi - need }
            val d = if (k == side) abs(at - s) else cyclic(at, s)
            if (d < gap) {
                gap = d
                best = way(k, at, min(need, room / 2), lo, hi, k == side && direct && d < 0.3 && lean > STRAIGHT)
            }
        }
        return best
    }

    private fun cyclic(a: Double, b: Double) = abs(a - b).let { min(it, track.period - it) }

    private fun near(o: Way, a: Vec3, b: Vec3, half: Double) = ((o.a + o.b - a - b) * 0.5).length < half + (o.b - o.a).length / 2 + 0.25

    /** The stretches of every side without a wall for a fence, an opening already there, or a corner too near: side, from, to. */
    private fun runs(taken: Way?, swings: Boolean): List<Triple<Int, Double, Double>> = buildList {
        for (i in plot.corners.indices) {
            var free = listOf(track.startOf(i) + margin(i, swings) to track.endOf(i) - margin(i + 1, swings))
            fun cut(lo: Double, hi: Double) { free = free.flatMap { (a, b) -> listOf(a to min(b, lo), max(a, hi) to b) }.filter { it.second - it.first > 0.3 } }
            if (taken != null && taken.side == i) cut(taken.middle - taken.half - BETWEEN, taken.middle + taken.half + BETWEEN)
            val a = plot.corner(i); val v = plot.along(i)
            for ((l, r) in anchors) if (listOf(l, r).all { p -> abs((p - a) dot plot.away(i)) < 0.02 }) {
                val x = track.startOf(i) + ((l - a) dot v); val y = track.startOf(i) + ((r - a) dot v)
                if (max(x, y) > track.startOf(i) && min(x, y) < track.endOf(i)) cut(min(x, y), max(x, y))
            }
            for ((lo, hi) in free) add(Triple(i, lo, hi))
        }
    }

    /** How near a corner an opening may come: a leaf must not slide or swing into the fence beyond it. */
    private fun margin(corner: Int, swings: Boolean): Double {
        val a = plot.angle(corner)
        if (a >= 88) return 0.12
        val t = Math.toRadians(a)
        return 0.12 + max(0.32 / tan(t), if (swings) 1.45 / sin(t) - 2 * FenceLine.WICKET_HALF else 0.0)
    }

    /** Where the way out of a door begins, in metres from the centre of the model, and which way it runs. */
    class Door(val x: Double, val z: Double, val dx: Double, val dz: Double)

    /** What of this the house alone decides. */
    class Facts(scene: ModelScene) {
        private val owner = WeakReference(scene)
        fun of(scene: ModelScene) = owner.get() === scene
        val cx = scene.site.center.x
        val cz = scene.site.center.z
        val box = scene.bounds.let { b -> com.buildplan.preview.math.Bounds(b.min - Vec3(cx, 0.0, cz), b.max - Vec3(cx, 0.0, cz)) }
        val gateHalf = Plot.drivewayHalf(scene)
        val garage: Door? = scene.objects.filter { it.hasGeometry && it.parts.any { p -> p.semanticGroup == SemanticGroup.GARAGE_DOOR } }
            .maxByOrNull { max(it.bounds.size.x, it.bounds.size.z) }?.bounds?.let { g ->
                val p = g.center
                val dx = if (g.size.z > g.size.x) (if (p.x > cx) 1.0 else -1.0) else 0.0
                val dz = if (dx == 0.0) (if (p.z > cz) 1.0 else -1.0) else 0.0
                Door(p.x - cx, p.z - cz, dx, dz)
            }
        val door: Door? = Scenery.approach(scene, 1000.0)?.let { Door(it.startX - cx, it.startZ - cz, it.dirX, it.dirZ) }
        /** What a way out must go round: everything that stands, but not the paving it may cross. */
        val ground by lazy { Footprint.of(scene, Plot.grade(scene), paving = false) }

        /** The outer walls of the ground floor as they lie in plan, turned any way. */
        val walls: List<Wall> = scene.objects.filter { o ->
            o.levelId == scene.groundLevelId && o.hasGeometry &&
                o.parts.any { it.part == GeometryPart.WALL && it.semanticGroup != SemanticGroup.WALL_INTERIOR }
        }.map { o ->
            val f = WallFrame.of(o, scene)
            if (f == null || abs(f.dirX) < 1e-3 || abs(f.dirZ) < 1e-3) o.bounds.let { b -> Wall(Vec3((b.min.x + b.max.x) / 2 - cx, 0.0, (b.min.z + b.max.z) / 2 - cz), Vec3(1.0, 0.0, 0.0), b.size.x / 2, b.size.z / 2) }
            else Wall(Vec3(f.originX + f.dirX * f.length / 2 - cx, 0.0, f.originZ + f.dirZ * f.length / 2 - cz), Vec3(f.dirX, 0.0, f.dirZ), f.length / 2, f.thickness / 2)
        }

        /** The paved terraces, as boxes in plan. */
        private val paved: List<com.buildplan.preview.math.Bounds> = scene.objects.filter { it.kind == "terrace" && it.hasGeometry && !it.bounds.isEmpty }
            .map { com.buildplan.preview.math.Bounds(it.bounds.min - Vec3(cx, 0.0, cz), it.bounds.max - Vec3(cx, 0.0, cz)) }

        /** The edges a way can begin at, each with the way it looks: the outer walls, but for what of them lies behind a terrace, and the terraces. */
        private val edges: List<Triple<Vec3, Vec3, Vec3>> by lazy {
            walls.flatMap { it.faces() } + paved.flatMap { b ->
                Wall(Vec3(b.center.x, 0.0, b.center.z), Vec3(1.0, 0.0, 0.0), b.size.x / 2, b.size.z / 2).faces()
            }
        }

        /**
         * A way that begins at [at], or right by the house where that is near it or inside; it leaves square to the
         * nearest wall. Null where nothing of the house can be left from.
         */
        fun stand(at: Vec3): Door? {
            var best: Door? = null
            var gap = Double.MAX_VALUE
            val indoors = ground.distance(at.x + cx, at.z + cz) < 0.05 || paved.any { at.x in it.min.x..it.max.x && at.z in it.min.z..it.max.z }
            for ((p, q, n) in edges) {
                val v = q - p
                val foot = p + v * (((at - p) dot v) / (v dot v).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
                val far = (at - foot).copy(y = 0.0).length
                if (far >= gap || !indoors && (at - foot) dot n < -0.02) continue
                val out = foot + n * 0.4
                // Not into the next room, nor on to a terrace that lies before the wall.
                if (ground.distance(out.x + cx, out.z + cz) < 0.25 || paved.any { out.x in it.min.x..it.max.x && out.z in it.min.z..it.max.z }) continue
                gap = far
                best = if (indoors || far < AT_WALL) Door(foot.x, foot.z, n.x, n.z) else Door(at.x, at.z, n.x, n.z)
            }
            return best
        }

        /** At no distance the wall acts as a panel. Merge neighbours but keep genuine recesses. */
        fun anchors(plot: Plot): List<Pair<Vec3, Vec3>> = buildList {
            for (i in plot.corners.indices) {
                val a = plot.corner(i); val v = plot.along(i); val out = plot.away(i); val long = plot.length(i)
                val runs = walls.flatMap { w -> w.faces() }.mapNotNull { (p, q, n) ->
                    if (n dot out < 0.9999 || abs((p - a) dot out) > 0.015) null
                    else ((p - a) dot v).let { x -> ((q - a) dot v).let { y -> max(min(x, y), 0.0) to min(max(x, y), long) } }.takeIf { it.second - it.first > 0.02 }
                }.sortedBy { it.first }
                var k = 0
                while (k < runs.size) {
                    val (from, to) = runs[k++]
                    var end = to
                    while (k < runs.size && runs[k].first <= end + 0.10) end = max(end, runs[k++].second)
                    add(a + v * from to a + v * end)
                }
            }
        }
    }

    /** A wall in plan: its middle, the way it runs, half its length and half its thickness. */
    class Wall(val middle: Vec3, val along: Vec3, val long: Double, val thick: Double) {
        private val across = Vec3(along.z, 0.0, -along.x)
        val corners = listOf(middle + along * long + across * thick, middle - along * long + across * thick, middle - along * long - across * thick, middle + along * long - across * thick)
        /** Its four sides, each with the way it looks. */
        fun faces() = listOf(Triple(corners[0], corners[1], across), Triple(corners[1], corners[2], along * -1.0), Triple(corners[2], corners[3], across * -1.0), Triple(corners[3], corners[0], along))

        /** Whether a straight fence from [a] to [b] would run through it; touching it is no harm. */
        fun cut(a: Vec3, b: Vec3): Boolean {
            val p = a - middle; val v = b - a
            var lo = 0.0; var hi = 1.0
            for ((d, half) in listOf(along to long - SKIN, across to thick - SKIN)) {
                val x = p dot d; val y = v dot d
                if (abs(y) < 1e-12) { if (abs(x) >= half) return false } else {
                    val s = (-half - x) / y; val t = (half - x) / y
                    lo = max(lo, min(s, t)); hi = min(hi, max(s, t))
                }
            }
            return lo < hi
        }
        /** The corner that lies furthest along [d]. */
        fun reach(d: Vec3) = (middle dot d) + abs(along dot d) * long + abs(across dot d) * thick
        private companion object { const val SKIN = 0.004 }
    }

    companion object {
        /** Up to about 35° a way still runs straight on to a slanting fence. */
        private const val STRAIGHT = 0.82
        private const val BETWEEN = 0.25
        /** So near the house a way begins at its wall. */
        private const val AT_WALL = 0.6
        private var known: Facts? = null
        private val kept = LinkedHashMap<Plot, FenceWays>()

        fun facts(scene: ModelScene): Facts {
            synchronized(kept) { known?.takeIf { it.of(scene) }?.let { return it } }
            val made = Facts(scene)
            return synchronized(kept) { known?.takeIf { it.of(scene) } ?: made.also { known = it; kept.clear() } }
        }

        /** The openings of [plot]: the fence, the plants, the puddles and the building site all ask for the same ones. */
        fun of(scene: ModelScene, plot: Plot): FenceWays {
            val facts = facts(scene)
            synchronized(kept) { kept[plot]?.takeIf { it.facts === facts }?.let { return it } }
            return FenceWays(facts, plot).also { made -> synchronized(kept) { kept[plot] = made; while (kept.size > 4) kept.remove(kept.keys.first()) } }
        }

        /** For the editor, on every move of the finger: nothing is kept. */
        fun draft(facts: Facts, plot: Plot) = FenceWays(facts, plot)
    }
}
