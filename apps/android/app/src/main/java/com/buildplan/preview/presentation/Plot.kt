package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

internal enum class PlotShape { ROUND, SQUARE, RECTANGLE, CUSTOM }

/** An opening the owner has put in its place: its middle is [at] metres from the first corner of side [side] of [Plot.corners]; on the oval [side] is 0 and [at] an angle. */
internal data class PlotOpening(val side: Int, val at: Double)

/**
 * The plot in metres from the centre of the model as it was delivered ([ModelScene.site]).
 *
 * The boundary is the line of the fence: a simple polygon, [corners], whose sides may run at any angle, or an oval. The
 * lawn runs [FenceLine.RIM] past it: [outline] is that edge, and [west], [east], [rear] and [front] are the box round
 * it. A rectangle in line with the house is written down as those four distances alone, and an oval always is.
 *
 * Corner 0 of a plain rectangle is the rear right one; corners go along the right side to the front and round by the
 * left (the growing angle from x to z). Side i runs from corner i to the next one. The oval counts its four tangents
 * the same way: right, front, left, rear.
 *
 * CONTRACT for whatever follows the edge (the lawn, the fence, the island's rock):
 *  - It need NOT be convex or star shaped, its middle may lie outside it, and so may even (0, 0) in a house shaped
 *    like an L. Every wall of the ground floor is inside ([FenceLine] sees to that).
 *  - [outline] is the edge with every corner. [rim] is the same edge as a chosen number of points; use it, not polar
 *    sampling, for a ring which must meet the lawn. Everything else follows from the distance to the edge.
 *
 * [gate] and [wicket] are null while they stand where the way out of the house meets the fence ([FenceWays]).
 */
internal data class Plot(
    val shape: PlotShape, val west: Double, val east: Double, val rear: Double, val front: Double,
    private val fence: List<Vec3> = emptyList(), val gate: PlotOpening? = null, val wicket: PlotOpening? = null,
    /** How the ground lies, and how far it goes on past the fence. */
    val relief: Relief = Relief.FLAT,
    /** Where the owner has the drive and the path begin at the house (OWNER, 1434); null while they begin where they were found to. */
    val driveFrom: Vec3? = null, val pathFrom: Vec3? = null,
) {
    init {
        require(fence.isEmpty() || !round && fence.size >= 3)
    }
    val width get() = west + east
    val depth get() = rear + front
    val round get() = shape == PlotShape.ROUND
    /** Anything but an oval and a rectangle in line with the house. */
    val irregular get() = fence.isNotEmpty()

    /** The line of the fence, corner by corner; empty for the oval. */
    val corners: List<Vec3> by lazy {
        if (round) emptyList() else fence.ifEmpty {
            val e = grid(east - FenceLine.RIM); val w = grid(west - FenceLine.RIM); val f = grid(front - FenceLine.RIM); val r = grid(rear - FenceLine.RIM)
            listOf(Vec3(e, 0.0, -r), Vec3(e, 0.0, f), Vec3(-w, 0.0, f), Vec3(-w, 0.0, -r))
        }
    }
    val sides get() = if (round) 4 else corners.size
    fun corner(i: Int) = corners[i.mod(corners.size)]
    fun length(side: Int) = (corner(side + 1) - corner(side)).length
    /** Along side [side], and out of the plot across it. */
    fun along(side: Int) = (corner(side + 1) - corner(side)).normalized()
    fun away(side: Int) = if (round) ROUND_WAYS[side] else along(side).let { Vec3(it.z, 0.0, -it.x) }
    /** The angle inside the plot at corner [i], degrees. */
    fun angle(i: Int): Double {
        val a = corner(i - 1) - corner(i); val b = corner(i + 1) - corner(i)
        return Math.toDegrees(atan2(b.x * a.z - b.z * a.x, a.x * b.x + a.z * b.z)).mod(360.0)
    }

    /** Where the owner can say how high the ground is along the fence: its corners, or eight places round the oval. */
    val knots: List<Vec3> by lazy { if (round) List(8) { oval(it * PI / 4, FenceLine.RIM) } else corners }

    /** The place straight out from knot [i] on the edge of the land beyond the fence. */
    fun outer(i: Int): Vec3 {
        if (relief.beyond <= 0) return knots[i.mod(knots.size)]
        if (round) return oval(i * PI / 4, FenceLine.RIM - relief.beyond)
        val a = away(i - 1); val b = away(i)
        val c = (a dot b).coerceAtLeast(-0.5)
        return corner(i) + (a + b) * (relief.beyond / (1 + c))
    }

    /** The plot as wide as its land: what the lawn, the island and the snow go to. The fence, and all inside it, keeps to this one. */
    val land: Plot by lazy {
        val by = relief.beyond
        if (by <= 0) this else if (!irregular) copy(west = west + by, east = east + by, rear = rear + by, front = front + by, gate = null, wicket = null, relief = Relief.FLAT, driveFrom = null, pathFrom = null)
        else of(offset(corners, by))
    }

    /** Metres from a place to the line of the fence, whichever side it is on. */
    fun toFence(x: Double, z: Double): Double {
        val line = if (round) outline(FenceLine.RIM) else corners
        val p = Vec3(x, 0.0, z)
        return line.indices.minOf { FenceLine.apart(p, line[it], line[(it + 1) % line.size]) }
    }

    /** Square metres inside the fence. */
    val area get() = if (round) PI / 4 * (width - 2 * FenceLine.RIM) * (depth - 2 * FenceLine.RIM) else shoelace(corners)
    /** Metres of the fence, its openings included. */
    val perimeter get() = if (round) (width / 2 - FenceLine.RIM).let { a -> (depth / 2 - FenceLine.RIM).let { b ->
        val h = ((a - b) / (a + b)).pow(2)
        PI * (a + b) * (1 + 3 * h / (10 + sqrt(4 - 3 * h)))
    } } else corners.indices.sumOf(::length)
    /** Every side runs in line with the house or square to it. */
    val square get() = !round && (!irregular || corners.indices.all { i -> along(i).let { abs(it.x) < 1e-6 || abs(it.z) < 1e-6 } })

    val offsetX get() = (east - west) / 2
    val offsetZ get() = (front - rear) / 2

    fun oval(t: Double, inset: Double = 0.0, y: Double = 0.0) =
        Vec3(offsetX + (width/2-inset)*cos(t), y, offsetZ + (depth/2-inset)*sin(t))

    fun insideOval(x: Double, z: Double, inset: Double) =
        hypot((x-offsetX)/(width/2-inset), (z-offsetZ)/(depth/2-inset)) <= 1.0

    /** A plain shape is written as it always was, so an older app still reads it. Everything else is [FREE_FORM]. */
    fun encode(): String {
        if (!irregular && gate == null && wicket == null && relief == Relief.FLAT && driveFrom == null && pathFrom == null) return listOf(shape.name, west, east, rear, front).joinToString("|")
        // An app from before 1434 reads the opening and passes over where its way begins.
        fun way(o: PlotOpening?, from: Vec3?) = (if (o == null) "" else "${o.side}:${o.at}") + if (from == null) "" else (if (o == null) ":" else "") + ":${from.x}:${from.z}"
        return listOf(FREE_FORM, if (irregular) corners.joinToString(";") { "${it.x},${it.z}" } else "${shape.name};$west;$east;$rear;$front", way(gate, driveFrom), way(wicket, pathFrom)).let { if (relief == Relief.FLAT) it else it + relief.encode() }.joinToString("|")
    }

    /** How far the nearest part of the edge lies in direction [way] (as sides are numbered: right, front, left, rear) from the centre, between two coordinates across it. */
    fun nearest(way: Int, lo: Double, hi: Double): Double {
        if (!irregular) return side(way)
        val d = ROUND_WAYS[way]
        val o = outline()
        var best = Double.MAX_VALUE
        for (i in o.indices) {
            val a = o[i]; val b = o[(i + 1) % o.size]
            val u = if (d.x != 0.0) a.z else a.x; val v = if (d.x != 0.0) b.z else b.x
            if (max(u, v) <= lo || min(u, v) >= hi) continue
            for (s in listOf(lo.coerceIn(min(u, v), max(u, v)), hi.coerceIn(min(u, v), max(u, v)))) {
                val t = if (abs(v - u) < 1e-9) 0.0 else (s - u) / (v - u)
                val far = (a + (b - a) * t) dot d
                if (far > 0) best = min(best, far)
            }
        }
        return best
    }

    private fun side(way: Int) = when (way) {
        0 -> east
        1 -> front
        2 -> west
        else -> rear
    }

    /**
     * The corners of the lawn [inset] metres inside its edge, at y = 0. A corner so sharp that its point would run far
     * out past the fence is cut off square. The oval gives [OVAL_SIDES] points.
     */
    fun outline(inset: Double = 0.0): List<Vec3> = if (inset == 0.0) boundary else ring(inset)

    private val boundary by lazy { ring(0.0) }

    private fun ring(inset: Double): List<Vec3> {
        if (round) return List(OVAL_SIDES) { oval(it * 2 * PI / OVAL_SIDES, inset) }
        if (!irregular) return listOf(Vec3(east - inset, 0.0, -rear + inset), Vec3(east - inset, 0.0, front - inset),
            Vec3(-west + inset, 0.0, front - inset), Vec3(-west + inset, 0.0, -rear + inset))
        return offset(corners, FenceLine.RIM - inset)
    }

    /** [count] points round the edge, every corner among them, in the order of [outline] and at height [y]. */
    fun rim(count: Int, y: Double = 0.0): List<Vec3> {
        if (round) return List(count) { oval(it * 2 * PI / count, y = y) }
        val corners = outline()
        val n = corners.size
        require(count >= n)
        val pieces = IntArray(n) { 1 }
        if (!irregular) pieces.fill(count / 4) else {
            // The next point always goes to the edge with the longest gaps.
            val length = DoubleArray(n) { (corners[(it+1) % n] - corners[it]).length }
            repeat(count - n) {
                val k = pieces.indices.maxBy { length[it] / pieces[it] }
                pieces[k]++
            }
        }
        return buildList(count) {
            for (i in 0 until n) for (k in 0 until pieces[i]) {
                val p = corners[i] + (corners[(i+1) % n] - corners[i]) * (k.toDouble() / pieces[i])
                add(Vec3(p.x, y, p.z))
            }
        }
    }

    /** At least [inset] metres inside the edge. */
    fun inside(x: Double, z: Double, inset: Double = 0.0): Boolean {
        if (round) return insideOval(x, z, inset)
        if (!irregular) return x in -west+inset..east-inset && z in -rear+inset..front-inset
        val ring = outline()
        var odd = false
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[if (i == ring.lastIndex) 0 else i+1]
            val ex = b.x - a.x; val ez = b.z - a.z; val px = x - a.x; val pz = z - a.z
            if ((a.z > z) != (b.z > z) && px < pz / ez * ex) odd = !odd
            if (inset > 0) {
                val t = ((px*ex + pz*ez) / (ex*ex + ez*ez)).coerceIn(0.0, 1.0)
                if (hypot(px - ex*t, pz - ez*t) < inset) return false
            }
        }
        return odd
    }

    /** How far the edge is from a place in unit direction dx, dz: its first crossing, 0 from outside. */
    fun reach(x: Double, z: Double, dx: Double, dz: Double, inset: Double = 0.0): Double {
        if (round) {
            val rx = max(0.01, width/2 - inset)
            val rz = max(0.01, depth/2 - inset)
            val u = (x - offsetX)/rx
            val v = (z - offsetZ)/rz
            val a = (dx/rx)*(dx/rx) + (dz/rz)*(dz/rz)
            val dot = u*dx/rx + v*dz/rz
            return (sqrt(max(0.0, dot*dot + a*(1-u*u-v*v))) - dot) / a
        }
        if (irregular) return if (inside(x, z)) crossings(x, z, dx, dz, inset).minOrNull() ?: 0.0 else 0.0
        fun toSide(p: Double, d: Double, lo: Double, hi: Double) = when {
            d > 1e-8 -> (hi - inset - p) / d
            d < -1e-8 -> (-lo + inset - p) / d
            else -> Double.POSITIVE_INFINITY
        }
        return min(toSide(x, dx, west, east), toSide(z, dz, rear, front))
    }

    /** The LAST crossing: past the notches, to the far edge of a pocket. For a convex plot the same as [reach]. */
    fun farReach(x: Double, z: Double, dx: Double, dz: Double) =
        if (irregular) crossings(x, z, dx, dz, 0.0).maxOrNull() ?: 0.0 else reach(x, z, dx, dz)

    private fun crossings(x: Double, z: Double, dx: Double, dz: Double, inset: Double): List<Double> {
        val ring = outline(inset)
        return ring.indices.mapNotNull { i ->
            val a = ring[i]
            val b = ring[(i+1) % ring.size]
            val ex = b.x - a.x; val ez = b.z - a.z
            val det = dx*ez - dz*ex
            val long = hypot(ex, ez)
            if (abs(det) < 1e-9 * long) return@mapNotNull null
            val t = ((a.x-x)*ez - (a.z-z)*ex) / det
            val u = ((a.x-x)*dz - (a.z-z)*dx) / det
            t.takeIf { it > -1e-9 && u*long > -1e-9 && (u-1)*long < 1e-9 }?.coerceAtLeast(0.0)
        }
    }

    companion object {
        const val OVAL_SIDES = 64
        /** First field of a plot with corners of its own or with an opening that was moved, or one that is not level: "corners|gate|wicket", then its [Relief]. */
        const val FREE_FORM = "NAR3"
        /** First field of a plot saved between 1414 and 1417: four sides, each "distance,cut:distance,…". */
        const val CUT_FORM = "CUT2"

        /** The four ways out of a rectangle and an oval: right, front, left, rear. */
        private val ROUND_WAYS = listOf(Vec3(1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0), Vec3(-1.0, 0.0, 0.0), Vec3(0.0, 0.0, -1.0))

        /** A thousandth of a millimetre: far below what is seen, far above what adding and saving lose. */
        internal fun grid(v: Double) = Math.round(v * 1e6) / 1e6

        /** The plot fenced along [corners], either way round; the first corner stays the first. */
        fun of(corners: List<Vec3>, gate: PlotOpening? = null, wicket: PlotOpening? = null): Plot {
            var c = corners.map { Vec3(grid(it.x), 0.0, grid(it.z)) }
            if (shoelace(c) < 0) c = listOf(c.first()) + c.drop(1).reversed()
            val (a, b, d, e) = if (c.size == 4) c else List(4) { Vec3.ZERO }
            if (c.size == 4 && a.x > d.x && a.z < b.z && a.x == b.x && b.z == d.z && d.x == e.x && e.z == a.z)
                return Plot(PlotShape.CUSTOM, grid(FenceLine.RIM - d.x), grid(a.x + FenceLine.RIM), grid(FenceLine.RIM - a.z), grid(b.z + FenceLine.RIM), emptyList(), gate, wicket)
            val o = offset(c, FenceLine.RIM)
            return Plot(PlotShape.CUSTOM, -o.minOf { it.x }, o.maxOf { it.x }, -o.minOf { it.z }, o.maxOf { it.z }, c, gate, wicket)
        }

        internal fun shoelace(o: List<Vec3>) = o.indices.sumOf { i -> val q = o[if (i == o.lastIndex) 0 else i + 1]; o[i].x*q.z - q.x*o[i].z } / 2

        /** [ring] moved out by [by] metres on all sides, in where that is negative. */
        internal fun offset(ring: List<Vec3>, by: Double): List<Vec3> {
            if (by == 0.0) return ring
            val n = ring.size
            val ways = List(n) { i -> (ring[(i + 1) % n] - ring[i]).normalized() }
            val out = ArrayList<Vec3>(n + 2)
            for (i in 0 until n) {
                val u = ways[(i + n - 1) % n]; val v = ways[i]
                val a = Vec3(u.z, 0.0, -u.x); val b = Vec3(v.z, 0.0, -v.x)
                val c = a dot b
                if (by > 0 && c < -0.5 && u.x * v.z - u.z * v.x > 0) {
                    // Sharper than sixty degrees: cut square across, twice as far out as the sides.
                    val m = (a + b).normalized(); val across = Vec3(-m.z, 0.0, m.x)
                    val half = by * (1 - 2 * (m dot a)) / (across dot a)
                    val p = ring[i] + m * (2 * by)
                    if (abs(half) < 0.03) out += ring[i] + (a + b) * (by / (1 + c)) else { out += p + across * half; out += p - across * half }
                } else out += ring[i] + (a + b) * (by / max(1 + c, 1e-6))
            }
            return out
        }

        private fun defaultLawn(b: Bounds): Plot {
            // Reserve room for the dog, the gate track and a clear strip next to the fence.
            val x = ceil(b.size.x * sqrt(0.5) + 2.4)
            val z = ceil(b.size.z * sqrt(0.5) + 2.4)
            return Plot(PlotShape.CUSTOM, x, x, z, z)
        }
        fun preset(b: Bounds, shape: PlotShape = PlotShape.RECTANGLE): Plot {
            val m = defaultLawn(b)
            val r = max(b.size.x, b.size.z) * sqrt(0.5) + Scenery.RUN_CLEAR_M + Scenery.LAWN_BEYOND_M
            return when (shape) {
                PlotShape.ROUND -> Plot(shape, r, r, r, r)
                PlotShape.SQUARE -> ceil(r).let { Plot(shape, it, it, it, it) }
                else -> Plot(shape, m.west + 3, m.east + 3, m.rear + 4, m.front + 4)
            }
        }
        /** Finish grade, just below the ground-level threshold. Never infer it from a basement, nor from the foot of a post added since. */
        fun grade(scene: ModelScene): Double {
            val ground = scene.objects.filter { it.hasGeometry && it.levelId == scene.groundLevelId }
            val floor = ground.filter { it.kind == "room" }.map { it.bounds.max.y }.sorted()
            val slab = ground.filter { o -> o.parts.any { it.part == GeometryPart.SLAB } }.maxByOrNull {
                it.bounds.size.x * it.bounds.size.z
            }?.bounds?.max?.y
            val y = floor.getOrNull(floor.size / 2)?.minus(0.02) ?: slab ?: return GroundFootprint.of(scene.site).sheetY
            return y - 0.045
        }

        /** Half the clear width of the car gate: the garage door and a hand on each side. */
        fun drivewayHalf(scene: ModelScene): Double {
            val w = scene.objects.filter { it.parts.any { part -> part.semanticGroup == SemanticGroup.GARAGE_DOOR } }
                .maxOfOrNull { max(it.bounds.size.x, it.bounds.size.z) } ?: 3.0
            return (w / 2 + 0.22).coerceIn(1.55, 3.5)
        }

        /** The way from the garage to the gate, or null where there is none. */
        fun driveway(scene: ModelScene, plot: Plot): PathAxis? = FenceWays.of(scene, plot).drive
    }
}

internal enum class LampTint(val red: Float, val green: Float, val blue: Float) {
    AMBER(1f, 0.48f, 0.17f), WARM(1f, 0.72f, 0.43f), NEUTRAL(1f, 0.91f, 0.76f),
    COOL(0.63f, 0.79f, 1f), LILAC(0.88f, 0.49f, 1f)
}
