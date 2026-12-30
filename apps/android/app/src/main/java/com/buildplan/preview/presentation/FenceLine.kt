package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/** Why the fence goes no further. */
internal enum class PlotLimit { HOUSE, TERRACE, FAR, SHORT, SHARP, NARROW, GATE, FULL, FEW, START }

/**
 * The rules of the fence round one house, and every way of changing it. The fence may stand against the masonry
 * itself, which then takes the place of its panels, but never run through it; overhangs do not count.
 *
 * What an edit returns keeps every rule of [limit]. One that would break a rule goes as far as it may and says which
 * rule stopped it. What was saved is taken as it was, however tight ([decode]).
 */
internal class FenceLine(scene: ModelScene) {
    private val bounds = scene.bounds
    private val site = scene.site
    private val c = site.center
    val facts = FenceWays.facts(scene)
    /** What of the ground stays level. */
    val bed by lazy { Terrain.bed(scene) }
    val walls = scene.objects.filter { o ->
        o.levelId == scene.groundLevelId && o.hasGeometry &&
            o.parts.any { it.part == GeometryPart.WALL && it.semanticGroup != SemanticGroup.WALL_INTERIOR }
    }.map { it.bounds }
    val outline = walls.fold(Bounds.EMPTY, Bounds::union).takeUnless { it.isEmpty } ?: bounds
    private val masonry = facts.walls.ifEmpty {
        listOf(FenceWays.Wall(Vec3(outline.center.x - c.x, 0.0, outline.center.z - c.z), Vec3(1.0, 0.0, 0.0), outline.size.x / 2, outline.size.z / 2))
    }
    /** The edge of every terrace on the ground, a hand inside it. */
    private val terraces: List<List<Vec3>> by lazy {
        scene.objects.filter { it.kind == "terrace" && it.hasGeometry && !it.bounds.isEmpty && it.bounds.min.y < Plot.grade(scene) + 0.6 }.mapNotNull { o ->
            val b = o.bounds
            val mask = PlanMask.over(b.min.x, b.min.z, b.max.x, b.max.z, 0.4, 0.1)
            mask.add(o)
            if (mask.inside.none { it }) return@mapNotNull null
            val field = mask.signed().let { d -> FloatArray(d.size) { d[it] + 0.10f } }
            mask.outlines(field).maxByOrNull { PlanMask.area(it) }?.let { PlanMask.simple(it, 0.06) }?.takeIf { it.size >= 3 }?.map { Vec3(it.x - c.x, 0.0, it.z - c.z) }
        }
    }

    // The way each side of a rectangle looks: right, front, left, rear. The small grass rim outside the post axes counts in.
    private val zero = doubleArrayOf(outline.max.x-c.x,outline.max.z-c.z,c.x-outline.min.x,c.z-outline.min.z)
    private val furthest = ceil(Plot.preset(site, PlotShape.ROUND).east)
    private fun minSize(way: Int) = max(0.10, zero[way]) + RIM
    private fun maxSize(way: Int) = max(minSize(way)+FURTHEST, furthest)
    private fun size(p: Plot, way: Int) = when (way) { 0 -> p.east; 1 -> p.front; 2 -> p.west; else -> p.rear }

    /** Metres between a side of the fence and the nearest wall; the tangent's in an oval. */
    fun clearance(p: Plot, side: Int): Double {
        if (p.round) return max(0.0, size(p, side) - minSize(side))
        val a = p.corner(side); val b = p.corner(side + 1)
        return masonry.minOf { w ->
            if (w.cut(a, b)) 0.0 else min(w.corners.minOf { apart(it, a, b) }, w.corners.indices.minOf { k -> min(apart(a, w.corners[k], w.corners[(k + 1) % 4]), apart(b, w.corners[k], w.corners[(k + 1) % 4])) })
        }
    }

    // --- the rules ---------------------------------------------------------------------------------------------------

    /** What a plot had when it was taken in hand. */
    private inner class Before(val plot: Plot) {
        /** The terraces it already runs through, an old plot drawn tight: they do not hold the owner back. */
        val crossed = terraces.indices.filterTo(HashSet()) { through(plot, terraces[it]) }
        val gate = FenceWays.draft(facts, plot).gate != null
    }
    @Volatile private var before: Before? = null
    private fun before(was: Plot) = before?.takeIf { it.plot === was } ?: Before(was).also { before = it }

    private fun through(p: Plot, ring: List<Vec3>): Boolean {
        if (p.round) return ring.any { !p.inside(it.x, it.z, RIM) }
        return !holds(p.corners, ring[0]) || p.corners.indices.any { i -> ring.indices.any { k -> meet(p.corner(i), p.corner(i + 1), ring[k], ring[(k + 1) % ring.size]) } }
    }

    /** The rule [p] breaks, or null. [was]: the plot it is made from. */
    fun limit(p: Plot, was: Plot? = null): PlotLimit? {
        for (way in 0..3) if (size(p, way) > maxSize(way) + EPS) return PlotLimit.FAR
        if (p.round) {
            if ((0..3).any { size(p, it) < minSize(it) - EPS } || !fits(p)) return PlotLimit.HOUSE
        } else {
            val o = p.corners
            val n = o.size
            if (n > max(MOST_CORNERS, was?.corners?.size ?: 0)) return PlotLimit.FULL
            for (i in 0 until n) if (p.length(i) < SHORTEST - EPS) return PlotLimit.SHORT
            for (i in 0 until n) if (p.angle(i).let { it < SHARPEST || it > 360 - SHARPEST }) return PlotLimit.SHARP
            // Inside a notch the lawn runs past the fence from both sides and takes a piece of each.
            fun taken(i: Int) = (360 - p.angle(i)).let { if (it < 180) RIM / tan(Math.toRadians(it / 2)) else 0.0 }
            for (i in 0 until n) if (p.length(i) - taken(i) - taken((i + 1) % n) < 0.1) return PlotLimit.SHORT
            for (i in 0 until n) for (j in i + 2 until n) {
                if (i == 0 && j == n - 1) continue
                // A step in the fence brings two sides near each other without a passage between them.
                val between = if (j == i + 2) i + 1 else if (i + n - j == 2) j + 1 else -1
                val step = between >= 0 && (p.angle(between) - 180) * (p.angle(between + 1) - 180) <= 0
                if (gap(o[i], o[i + 1], o[j], o[(j + 1) % n]) < (if (step) SHORTEST - 0.05 else NARROWEST) - EPS) return PlotLimit.NARROW
            }
            val lawn = p.outline()
            for (i in lawn.indices) for (j in i + 2 until lawn.size) if (!(i == 0 && j == lawn.lastIndex) && meet(lawn[i], lawn[i + 1], lawn[j], lawn[(j + 1) % lawn.size])) return PlotLimit.SHORT
            if (pastHouse(p) != null) return PlotLimit.HOUSE
        }
        if (terraces.isNotEmpty()) {
            val free = if (was == null) emptySet() else before(was).crossed
            if (terraces.indices.any { it !in free && through(p, terraces[it]) }) return PlotLimit.TERRACE
        }
        if (was != null && before(was).gate && FenceWays.draft(facts, p).gate == null) return PlotLimit.GATE
        return null
    }

    /** A wall the fence runs through or leaves outside, or null. */
    private fun pastHouse(p: Plot) = masonry.firstOrNull { w -> !holds(p.corners, w.middle) || p.corners.indices.any { w.cut(p.corner(it), p.corner(it + 1)) } }

    private fun fits(p: Plot): Boolean {
        val x = max(abs(outline.min.x-c.x-p.offsetX), abs(outline.max.x-c.x-p.offsetX))
        val z = max(abs(outline.min.z-c.z-p.offsetZ), abs(outline.max.z-c.z-p.offsetZ))
        return hypot(x/(p.width/2-RIM), z/(p.depth/2-RIM)) <= 1.0
    }

    // --- changing it -------------------------------------------------------------------------------------------------

    /** A changed plot, the side or corner that was changed as it is numbered now, and what stopped it on the way. */
    class Change(val plot: Plot, val index: Int, val limit: PlotLimit? = null)

    /** A corner on its way into a new plot, with the number the side after it had. */
    private class Knot(val at: Vec3, val side: Int)

    private fun knots(p: Plot) = p.corners.mapIndexed { i, q -> Knot(q, i) }

    /** The plot of [knots], the openings the owner has placed left where they stand; null where the line has turned inside out. */
    private fun tied(from: Plot, knots: List<Knot>): Pair<Plot, List<Knot>>? {
        val left = knots.toMutableList()
        // A side drawn in to nothing is gone, and with it the corner it began at.
        var i = 0
        while (i < left.size) if (left.size > 3 && (left[(i + 1) % left.size].at - left[i].at).length < 0.002) left.removeAt(i) else i++
        val ring = left.map { it.at }
        if (Plot.shoelace(ring) < 1.0) return null
        fun carried(o: PlotOpening?): PlotOpening? {
            if (o == null) return null
            val at = from.corner(o.side) + from.along(o.side) * o.at
            val k = left.indexOfFirst { it.side == o.side }
            // The side it stood on is gone: it goes to the nearest one.
            val on = if (k >= 0) k else left.indices.minBy { apart(at, left[it].at, left[(it + 1) % left.size].at) }
            val a = left[on].at; val v = left[(on + 1) % left.size].at - a
            return PlotOpening(on, Plot.grid(((at - a) dot v.normalized()).coerceIn(0.0, v.length)))
        }
        return Plot.of(ring, carried(from.gate), carried(from.wicket)) to left
    }

    /** Corner [i] of [from] at [to], or as near to it as the rules allow, sliding along what is in the way. [last]: where it was a moment ago. */
    fun moveCorner(from: Plot, i: Int, to: Vec3, last: Vec3 = from.corner(i)): Change {
        val all = knots(from)
        fun make(q: Vec3) = tied(from, all.toMutableList().also { it[i] = Knot(q, i) })?.first?.takeIf { it.corners.size == all.size }
        fun wrong(q: Vec3): PlotLimit? = make(q).let { if (it == null) PlotLimit.SHORT else limit(it, from) }
        val why = wrong(to) ?: return Change(make(to)!!, i)
        var at = if (wrong(last) == null) last else from.corner(i)
        repeat(3) {
            val v = to - at
            if (v.length < 0.004) return@repeat
            var best = at
            for (turn in SLIDES) {
                val cs = cos(turn); val sn = sin(turn)
                val way = Vec3(v.x * cs - v.z * sn, 0.0, v.x * sn + v.z * cs) * cs
                var good = 0.0; var bad = 1.0
                if (wrong(at + way) == null) good = 1.0
                else repeat(9) { val m = (good + bad) / 2; if (wrong(at + way * m) == null) good = m else bad = m }
                val q = at + way * good
                if ((to - q).length < (to - best).length - 0.002) best = q
            }
            at = best
        }
        // What stands in the way where it stopped, not what lies further on under the finger.
        val here = (to - at).let { v -> if (v.length < 0.05) null else wrong(at + v.normalized() * 0.05) }
        return Change(make(at) ?: from, i, here ?: why)
    }

    /** Side [side] of [from] set off by [metres], outwards where positive, its neighbours keeping their own lines; as far as the rules allow. */
    fun moveSide(from: Plot, side: Int, metres: Double): Change {
        if (from.round) return Change(stretch(from, side, clearance(from, side) + metres), side)
        fun make(m: Double) = slid(from, side, m)
        fun wrong(m: Double) = make(m).let { if (it == null) PlotLimit.SHORT else limit(it.plot, from) }
        val why = wrong(metres) ?: return make(metres)!!
        // Straight on to the wall, the usual end of a push inwards.
        val out = from.away(side)
        val wall = masonry.maxOf { it.reach(out) } - (from.corner(side) dot out)
        if (metres < wall && wall <= 0 && wrong(wall) == null) return make(wall)!!.let { Change(it.plot, it.index, why) }
        var good = 0.0; var bad = metres
        repeat(16) { val m = (good + bad) / 2; if (wrong(m) == null) good = m else bad = m }
        return (make(round(good * 100) / 100).takeIf { it != null && limit(it.plot, from) == null } ?: make(good) ?: Change(from, side)).let { Change(it.plot, it.index, why) }
    }

    /**
     * The side as a line pushed across itself. Its ends run along the lines of its neighbours; where a neighbour runs the
     * same way there is nothing to run along, and a step square to both joins them.
     */
    private fun slid(from: Plot, side: Int, metres: Double): Change? {
        val u = from.along(side); val out = from.away(side)
        val n = from.corners.size
        val before = from.along(side - 1); val after = from.along(side + 1)
        fun level(i: Int) = abs(from.along(i) cross u dot Vec3.UP) < STEP_SIN
        val stepA = level(side - 1); val stepB = level(side + 1)
        // A step less than half of the shortest is none, a little more is the shortest.
        fun step(v: Double) = if (abs(v) >= SHORTEST) v else if (abs(v) < SHORTEST / 2) 0.0 else sign(v) * SHORTEST
        var m = if (stepA || stepB) step(metres) else metres
        // A step that is there already grows, shrinks to nothing or turns the other way.
        val stairA = !stepA && level(side - 2); val stairB = !stepB && level(side + 2)
        if (stairA) (from.length(side - 1) + m / (before dot out)).let { m += (step(it) - it) * (before dot out) }
        if (stairB) (from.length(side + 1) - m / (after dot out)).let { m -= (step(it) - it) * (after dot out) }
        val a = if (stepA) from.corner(side) + out * m else from.corner(side) + before * (m / (before dot out))
        val b = if (stepB) from.corner(side + 1) + out * m else from.corner(side + 1) + after * (m / (after dot out))
        if (!stepA && !stairA && (a - from.corner(side - 1) dot before) < -EPS || !stepB && !stairB && (from.corner(side + 2) - b dot after) < -EPS) return null
        if ((b - a dot u) < EPS) return null
        val next = (side + 1) % n
        val list = ArrayList<Knot>(n + 2)
        for (i in 0 until n) when (i) {
            side -> { if (stepA && m != 0.0) list += Knot(from.corner(side), -1); list += Knot(a, side) }
            next -> { if (stepB && m != 0.0) { list += Knot(b, -1); list += Knot(from.corner(next), next) } else list += Knot(b, next) }
            else -> list += Knot(from.corner(i), i)
        }
        val (plot, kept) = tied(from, list) ?: return null
        return Change(plot, kept.indexOfFirst { it.side == side }.coerceAtLeast(0))
    }

    /** An oval's tangent at [metres] from the wall: it keeps its three others, and stops before it cuts a corner of the house. */
    private fun stretch(p: Plot, side: Int, metres: Double): Plot {
        fun at(v: Double) = Plot(PlotShape.ROUND, if (side == 2) v else p.west, if (side == 0) v else p.east, if (side == 3) v else p.rear, if (side == 1) v else p.front, gate = p.gate, wicket = p.wicket)
        val wanted = (minSize(side) + round(metres*10.0)/10.0).coerceIn(minSize(side),maxSize(side))
        if (fits(at(wanted))) return at(wanted)
        var good = size(p, side); var bad = wanted
        repeat(14) { val m = (good + bad) / 2; if (fits(at(m))) good = m else bad = m }
        return at(good)
    }

    /** Side [side] moved so that it stands [metres] from the nearest wall. */
    fun set(p: Plot, side: Int, metres: Double): Plot = setBack(p, side, metres).plot

    fun setBack(p: Plot, side: Int, metres: Double): Change {
        if (p.round) return Change(stretch(p, side, metres), side)
        var by = metres - clearance(p, side)
        var best = moveSide(p, side, by)
        // The nearest wall may be another one from there.
        repeat(5) {
            val off = metres - clearance(best.plot, best.index)
            if (abs(off) < 0.0005 || best.limit != null) return best
            by += off
            best = moveSide(p, side, by)
        }
        return best
    }

    fun move(p: Plot, side: Int, metres: Double): Plot = moveSide(p, side, metres).plot

    /** The rectangle round an oval, the shape whose corners can be moved. */
    fun cornered(p: Plot) = if (p.round) Plot(PlotShape.CUSTOM, p.west, p.east, p.rear, p.front) else p

    /**
     * A corner on side [side], [at] metres from its first corner or as near to that as the openings and the shortest side
     * allow. The fence stays where it was until the corner is moved. An oval becomes the rectangle round it first.
     */
    fun addCorner(p: Plot, side: Int, at: Double): Change {
        val base = cornered(p)
        if (base.corners.size >= MOST_CORNERS) return Change(p, side, PlotLimit.FULL)
        val long = base.length(side)
        val ways = FenceWays.draft(facts, base)
        val start = ways.track.startOf(side)
        val taken = listOfNotNull(ways.gate, ways.wicket).filter { it.side == side }.map { it.middle - start - it.half - 0.15 to it.middle - start + it.half + 0.15 }
        fun split(o: PlotOpening?, s: Double) = when {
            o == null || o.side < side -> o
            o.side > side -> PlotOpening(o.side + 1, o.at)
            else -> if (o.at > s) PlotOpening(side + 1, Plot.grid(o.at - s)) else o
        }
        fun made(s: Double) = Plot.of(base.corners.toMutableList().also { it.add(side + 1, base.corner(side) + base.along(side) * s) }, split(base.gate, s), split(base.wicket, s))
        val want = at.coerceIn(min(SHORTEST, long / 2), max(long - SHORTEST, long / 2))
        val places = (listOf(want) + taken.flatMap { listOf(it.first, it.second) } + (1..(long * 4).toInt()).map { it * 0.25 })
            .filter { s -> s >= SHORTEST - EPS && s <= long - SHORTEST + EPS && taken.none { (lo, hi) -> s > lo + EPS && s < hi - EPS } }.sortedBy { abs(it - at) }
        if (places.isEmpty()) return Change(p, side, if (long < 2 * SHORTEST) PlotLimit.SHORT else PlotLimit.GATE)
        // Beside a sharp corner there is no room for another one: a little further on there is.
        return places.firstNotNullOfOrNull { s -> made(s).takeIf { limit(it, base) == null } }?.let { Change(it, side + 1) } ?: Change(p, side, PlotLimit.NARROW)
    }

    /** Without corner [i]: its two neighbours joined straight, where the rules allow it. */
    fun removeCorner(p: Plot, i: Int): Change {
        if (p.round || p.corners.size <= 3) return Change(p, i, PlotLimit.FEW)
        val (next, _) = tied(p, knots(p).filter { it.side != i }) ?: return Change(p, i, PlotLimit.NARROW)
        limit(next, p)?.let { return Change(p, i, it) }
        return Change(next, (i - 1).mod(next.corners.size))
    }

    /** The gate or the wicket as near to [to] on the fence as it may stand; null puts it back straight ahead of its door. */
    fun moveOpening(p: Plot, car: Boolean, to: PlotOpening?): Change {
        val next = if (car) p.copy(gate = to) else p.copy(wicket = to)
        val ways = FenceWays.draft(facts, next)
        val w = (if (car) ways.gate else ways.wicket) ?: return Change(p, to?.side ?: 0, PlotLimit.GATE)
        if (to == null) return Change(next, w.side)
        val set = PlotOpening(w.side, Plot.grid(if (p.round) w.middle else w.middle - ways.track.startOf(w.side)))
        val done = if (car) next.copy(gate = set) else next.copy(wicket = set)
        // One opening pushed on to the other moves it; what stood free must not vanish.
        if (car && ways.wicket == null && FenceWays.draft(facts, p).wicket != null) return Change(p, w.side, PlotLimit.GATE)
        return Change(done, w.side)
    }

    /**
     * The drive ([car]) or the path begins at [to] from now on, near the house at the wall or the terrace nearest to it;
     * null: where it was found to begin.
     */
    fun moveStart(p: Plot, car: Boolean, to: Vec3?): Change {
        val at = to?.let { facts.stand(it) }
        if (to != null && (at == null || !p.inside(at.x, at.z, RIM + 0.5))) return Change(p, 0, PlotLimit.START)
        val set = at?.let { Vec3(Plot.grid(it.x), 0.0, Plot.grid(it.z)) }
        val next = if (car) p.copy(driveFrom = set) else p.copy(pathFrom = set)
        val ways = FenceWays.draft(facts, next); val were = FenceWays.draft(facts, p)
        if (ways.gate == null && were.gate != null || ways.wicket == null && were.wicket != null) return Change(p, 0, PlotLimit.GATE)
        return Change(next, 0)
    }

    /** [ring] moved as a whole, no further than it must be, so that the house stands in it; null where it does not fit in. */
    fun around(ring: List<Vec3>, was: Plot): List<Vec3>? {
        fun ok(by: Vec3) = Plot.shoelace(ring) > 1 && limit(Plot.of(ring.map { it + by }), was) == null
        if (ok(Vec3.ZERO)) return ring
        for (r in 1..60) {
            val n = 8 + 4 * r
            for (k in 0 until n) (2 * PI * k / n).let { Vec3(cos(it), 0.0, sin(it)) * (r * 0.25) }.let { by -> if (ok(by)) return ring.map { it + by } }
        }
        return null
    }

    // --- ready-made and saved ----------------------------------------------------------------------------------------

    /** A ready-made plot for the house as it was delivered; where the house has grown past it, the fence gives way. */
    fun preset(shape: PlotShape = PlotShape.RECTANGLE): Plot {
        val p = Plot.preset(site, shape)
        if (List(4) { size(p, it) >= minSize(it) }.all { it } && (!p.round || fits(p))) return p
        if (!p.round) return Plot(PlotShape.CUSTOM, max(p.west, minSize(2)), max(p.east, minSize(0)), max(p.rear, minSize(3)), max(p.front, minSize(1)))
        return generateSequence(p) { Plot(PlotShape.ROUND, it.west + 0.5, it.east + 0.5, it.rear + 0.5, it.front + 0.5) }
            .first { q -> fits(q) && List(4) { size(q, it) >= minSize(it) }.all { it } }
    }

    /** Every form ever saved. Anything else is the default rectangle; a house that has grown pushes its old fence out. */
    fun decode(value: String?): Plot {
        val fallback = preset()
        val fields = value?.split('|') ?: return fallback
        return when (fields.first()) {
            Plot.CUT_FORM -> cuts(fields.drop(1))?.let(::given)
            Plot.FREE_FORM -> free(fields.drop(1))
            else -> box(fields)
        } ?: fallback
    }

    private fun number(text: String) = text.toDoubleOrNull()?.takeIf { it.isFinite() && abs(it) < 1000 }

    private fun box(fields: List<String>): Plot? {
        val shape = PlotShape.entries.firstOrNull { it.name == fields.first() } ?: return null
        if ((shape != PlotShape.CUSTOM && shape != PlotShape.ROUND) || fields.size != 5) return preset(shape)
        // West, east, rear, front, as they were always written.
        val v = List(4) { i -> val way = SAVED[i]; (number(fields[i + 1]) ?: return null).let { if (it in minSize(way) - 1e-5..maxSize(way) + 1e-5) it else it.coerceIn(minSize(way), maxSize(way)) } }
        return Plot(shape,v[0],v[1],v[2],v[3]).takeIf { !it.round || fits(it) }
    }

    private fun free(fields: List<String>): Plot? {
        if (fields.size !in 3..4) return null
        val first = fields[0].split(';')
        val lie = if (fields.size == 4) Relief.decode(fields[3]) ?: return null else null
        val base = if (first[0].toDoubleOrNull() == null && ',' !in first[0]) box(first) ?: return null else {
            if (first.size !in 3..MOST_SAVED) return null
            val ring = first.map { t -> t.split(',').map { number(it) ?: return null }.let { if (it.size == 2) Vec3(it[0], 0.0, it[1]) else return null } }
            val saved = Plot.of(ring)
            // A height at a corner goes with it when the fence has to give way to a house that has grown.
            val made = given(saved) ?: return null
            lie?.let { made.copy(relief = it.follow(saved.copy(relief = it), made)) } ?: made
        }
        fun way(text: String): PlotOpening? {
            val f = text.split(':')
            val side = f[0].toIntOrNull()?.takeIf { it in 0 until if (base.round) 1 else base.corners.size } ?: return null
            return f.getOrNull(1)?.let(::number)?.let { PlotOpening(side, it) }
        }
        fun from(text: String): Vec3? = text.split(':').let { f -> if (f.size == 4) number(f[2])?.let { x -> number(f[3])?.let { z -> Vec3(x, 0.0, z) } } else null }
        return base.copy(gate = way(fields[1]), wicket = way(fields[2]), driveFrom = from(fields[1]), pathFrom = from(fields[2]), relief = if (base.relief == Relief.FLAT) lie ?: Relief.FLAT else base.relief)
    }

    /** The four sides with their cuts, as 1414 to 1417 wrote them: neighbouring pieces were joined by a square step. */
    private fun cuts(sides: List<String>): Plot? {
        if (sides.size != 4) return null
        val far = ArrayList<List<Double>>(); val at = ArrayList<List<Double>>()
        for ((i, text) in sides.withIndex()) {
            val pieces = text.split(',').mapIndexed { k, t -> t.split(':').map { number(it) ?: return null }.takeIf { it.size == if (k == 0) 1 else 2 } ?: return null }
            if (pieces.size > 5) return null
            far += pieces.map { it.last().coerceIn(minSize(SAVED[i]), maxSize(SAVED[i])) }
            at += pieces.drop(1).map { it.first() }
        }
        val (w, e, r, f) = far
        val ends = listOf(-r.first() to f.first(), -r.last() to f.last(), -w.first() to e.first(), -w.last() to e.last())
        for (i in 0..3) {
            val line = listOf(ends[i].first) + at[i] + ends[i].second
            if (far[i].size > 1 && line.zipWithNext().any { (a, b) -> b - a < 1.5 - EPS }) return null
            if (far[i].zipWithNext().any { (a, b) -> abs(a - b) > EPS && abs(a - b) < SHORTEST - EPS }) return null
        }
        val ring = ArrayList<Vec3>()
        fun steps(i: Int, back: Boolean, point: (Double, Double) -> Vec3) {
            for (k in at[i].indices.let { if (back) it.reversed() else it }) {
                val a = far[i][if (back) k + 1 else k]; val b = far[i][if (back) k else k + 1]
                if (abs(a - b) > 1e-6) { ring += point(at[i][k], a); ring += point(at[i][k], b) }
            }
        }
        ring += Vec3(e.first(), 0.0, -r.last()); steps(1, false) { t, d -> Vec3(d, 0.0, t) }
        ring += Vec3(e.last(), 0.0, f.last()); steps(3, true) { t, d -> Vec3(t, 0.0, d) }
        ring += Vec3(-w.last(), 0.0, f.first()); steps(0, true) { t, d -> Vec3(-d, 0.0, t) }
        ring += Vec3(-w.first(), 0.0, -r.first()); steps(2, false) { t, d -> Vec3(t, 0.0, -d) }
        if (ring.size == 4) return Plot(PlotShape.CUSTOM, w[0], e[0], r[0], f[0])
        // They were measured to the edge of the lawn; the fence stands a rim inside it.
        return Plot.of(Plot.offset(ring, -RIM))
    }

    /** A saved outline as it is, however tight, if it is one closed line; round a house that has grown past it, pushed out. */
    private fun given(p: Plot): Plot? {
        fun whole(q: Plot): Boolean {
            val o = q.corners
            return Plot.shoelace(o) > 4 && o.indices.all { q.length(it) > 0.1 && q.angle(it) in 5.0..355.0 } &&
                o.indices.none { i -> (i + 2 until o.size).any { j -> !(i == 0 && j == o.lastIndex) && gap(o[i], o[i + 1], o[j], o[(j + 1) % o.size]) < 0.05 } }
        }
        if (!whole(p)) return null
        if (pastHouse(p) == null) return p
        var q = p
        repeat(40) {
            val w = pastHouse(q) ?: return q.takeIf(::whole)
            val far = w.corners.filter { !holds(q.corners, it) }.ifEmpty { w.corners }
            val side = q.corners.indices.minBy { i -> far.minOf { apart(it, q.corner(i), q.corner(i + 1)) } }
            val by = far.maxOf { (it - q.corner(side)) dot q.away(side) }
            q = slid(q, side, max(by, 0.05))?.plot ?: return@repeat
        }
        val hull = hull(p.corners + masonry.flatMap { it.corners })
        return Plot.of(hull).takeIf { whole(it) && pastHouse(it) == null }
    }

    private fun hull(points: List<Vec3>): List<Vec3> {
        val sorted = points.sortedWith(compareBy({ it.x }, { it.z }))
        fun half(list: List<Vec3>) = ArrayList<Vec3>().also { h ->
            for (p in list) {
                while (h.size > 1 && (h.last() - h[h.size - 2]).let { a -> (p - h.last()).let { b -> a.x * b.z - a.z * b.x } } < 0.05) h.removeAt(h.lastIndex)
                h += p
            }
        }
        val low = half(sorted); val high = half(sorted.reversed())
        return low.dropLast(1) + high.dropLast(1)
    }

    /** The walls that stand in the line of the fence, [y] high, in the world. */
    fun anchors(p: Plot, y: Double): List<Pair<Vec3,Vec3>> = facts.anchors(p).map { (a, b) -> Vec3(a.x + c.x, y, a.z + c.z) to Vec3(b.x + c.x, y, b.z + c.z) }

    companion object {
        /** From the post axes to the edge of the lawn. */
        const val RIM = 0.31
        /** The shortest side, metres, the sharpest corner, degrees, and the narrowest passage. */
        const val SHORTEST = 0.5
        const val SHARPEST = 20.0
        const val NARROWEST = 0.85
        const val MOST_CORNERS = 24
        /** From the walls to the farthest fence, metres: a long narrow plot with the house at its front. */
        const val FURTHEST = 50.0
        /** What a plot with cuts could have at most. */
        private const val MOST_SAVED = 40
        const val WICKET_HALF = 0.71
        private const val EPS = 1e-3
        private const val STEP_SIN = 0.12
        private val SAVED = intArrayOf(2, 0, 3, 1)
        private val SLIDES = doubleArrayOf(0.0, 0.25, -0.25, 0.55, -0.55, 0.85, -0.85, 1.15, -1.15, 1.4, -1.4)

        /** Whether a closed line goes round a place. */
        internal fun holds(o: List<Vec3>, p: Vec3): Boolean {
            var odd = false
            for (i in o.indices) {
                val a = o[i]; val b = o[if (i == o.lastIndex) 0 else i + 1]
                if ((a.z > p.z) != (b.z > p.z) && p.x < a.x + (p.z - a.z) / (b.z - a.z) * (b.x - a.x)) odd = !odd
            }
            return odd
        }

        internal fun apart(p: Vec3, a: Vec3, b: Vec3): Double {
            val v = b - a
            return (p - a - v * (((p - a) dot v) / (v dot v).coerceAtLeast(1e-12)).coerceIn(0.0, 1.0)).length
        }

        internal fun meet(a: Vec3, b: Vec3, p: Vec3, q: Vec3): Boolean {
            fun turn(a: Vec3, b: Vec3, c: Vec3) = (b.x - a.x) * (c.z - a.z) - (b.z - a.z) * (c.x - a.x)
            return turn(a, b, p) * turn(a, b, q) < 0 && turn(p, q, a) * turn(p, q, b) < 0
        }

        private fun gap(a: Vec3, b: Vec3, p: Vec3, q: Vec3) = if (meet(a, b, p, q)) 0.0 else minOf(apart(a, p, q), apart(b, p, q), min(apart(p, a, b), apart(q, a, b)))
    }
}
