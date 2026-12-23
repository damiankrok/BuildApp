package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

internal enum class PlotShape { ROUND, SQUARE, RECTANGLE, CUSTOM }

/**
 * One side of a rectangular plot, cut into pieces. [distances] holds each piece's distance from the centre of the
 * model, in the order of the growing coordinate along the side (x for the rear and the front, z for the left and the
 * right); [cuts] holds the coordinates where one piece ends and the next begins. One piece and no cut is a plain side.
 */
internal data class PlotEdge(val distances: List<Double>, val cuts: List<Double> = emptyList()) {
    init { require(distances.size == cuts.size + 1) }
    val far get() = distances.max()
}

/**
 * The plot in metres from the centre of the model as it was delivered ([ModelScene.site]), axis aligned. Sides are numbered 0 west, 1 east, 2 rear, 3 front.
 *
 * [west], [east], [rear] and [front] are the EXTENTS: the furthest piece of each side. So [width], [depth], [offsetX]
 * and [offsetZ] always describe the box round the whole plot, whatever its shape. [edges] is empty for the oval and
 * for a plain rectangle; with cuts it holds four [PlotEdge], and neighbouring pieces are joined by a perpendicular
 * riser at the cut. The corner of two sides is where their end pieces meet.
 *
 * CONTRACT for whatever follows the edge (the lawn, the fence, the island's rock):
 *  - A plot with cuts is a simple polygon, but it need NOT be star shaped: a piece pushed out beside the house hides
 *    a pocket of lawn from the centre, and the middle of the box ([offsetX], [offsetZ]) may even lie outside it. The
 *    centre of the model (0, 0) is always inside, with the whole house. [FenceLine] is what builds valid plots.
 *  - [outline] is the edge itself, with every corner. [rim] is the same edge as a chosen number of points in the
 *    same turning direction; use it, not polar sampling, for a ring which must meet the lawn.
 *  - [reach] is the distance to the FIRST crossing. From (0, 0) it describes the star shaped part the centre can see,
 *    which lies inside the plot; every copy of it scaled down about (0, 0) stays under the lawn. [under] moves a rim
 *    point to that core as a row narrows, so rock hung from [rim] never sticks out through a notch for long.
 */
internal data class Plot(
    val shape: PlotShape, val west: Double, val east: Double, val rear: Double, val front: Double,
    val edges: List<PlotEdge> = emptyList(),
) {
    init {
        require(edges.isEmpty() || !round && edges.size == 4 && edges.withIndex().all { (i, e) -> e.far == side(i) })
    }
    val width get() = west + east
    val depth get() = rear + front
    val round get() = shape == PlotShape.ROUND
    /** At least one side is cut. */
    val irregular get() = edges.isNotEmpty()

    /** Square metres inside the edge. */
    val area get() = if (round) PI/4 * width * depth else outline().let { o ->
        o.indices.sumOf { i -> val q = o[(i+1) % o.size]; o[i].x*q.z - q.x*o[i].z } / 2
    }

    val offsetX get() = (east - west) / 2
    val offsetZ get() = (front - rear) / 2

    fun oval(t: Double, inset: Double = 0.0, y: Double = 0.0) =
        Vec3(offsetX + (width/2-inset)*cos(t), y, offsetZ + (depth/2-inset)*sin(t))

    fun insideOval(x: Double, z: Double, inset: Double) =
        hypot((x-offsetX)/(width/2-inset), (z-offsetZ)/(depth/2-inset)) <= 1.0

    /** Old forms are written exactly as before, so an older app still reads them. Cuts need the second version. */
    fun encode() = if (!irregular) listOf(shape.name, west, east, rear, front).joinToString("|")
        else (listOf(CUT_FORM) + edges.map { e ->
            e.distances.withIndex().joinToString(",") { (i, d) -> if (i == 0) "$d" else "${e.cuts[i-1]}:$d" }
        }).joinToString("|")

    fun side(edge: Int) = when (edge) {
        0 -> west
        1 -> east
        2 -> rear
        else -> front
    }

    fun edge(i: Int) = edges.getOrNull(i) ?: PlotEdge(listOf(side(i)))

    /** Where a piece of side [i] begins and ends along that side, corners included. */
    fun span(i: Int, piece: Int): ClosedFloatingPointRange<Double> {
        val e = edge(i)
        val upright = i < 2
        val first = e.cuts.getOrNull(piece - 1) ?: -edge(if (upright) 2 else 0).run { if (i % 2 == 0) distances.first() else distances.last() }
        val last = e.cuts.getOrNull(piece) ?: edge(if (upright) 3 else 1).run { if (i % 2 == 0) distances.first() else distances.last() }
        return first..last
    }

    /** The nearest piece of side [i] anywhere between two coordinates along it. */
    fun sideWithin(i: Int, lo: Double, hi: Double): Double {
        if (!irregular) return side(i)
        val e = edge(i)
        return e.distances.indices.filter { k ->
            (k == 0 || e.cuts[k-1] < hi) && (k == e.cuts.size || e.cuts[k] > lo)
        }.minOf { e.distances[it] }
    }

    /**
     * The corners of the plot [inset] metres inside its edge, at y = 0: from the rear right corner along the right
     * side to the front and round by the left (the growing angle from x to z). Neighbouring pieces at the same
     * distance are one straight run. The oval gives [OVAL_SIDES] points.
     */
    fun outline(inset: Double = 0.0): List<Vec3> = if (inset == 0.0) boundary else ring(inset)

    private val boundary by lazy { ring(0.0) }

    private fun ring(inset: Double): List<Vec3> {
        if (round) return List(OVAL_SIDES) { oval(it * 2 * PI / OVAL_SIDES, inset) }
        val raw = ArrayList<Vec3>()
        fun add(x: Double, z: Double) { raw += Vec3(x, 0.0, z) }
        val (w, e, r, f) = List(4, ::edge)
        fun rise(k: Int, a: Double, b: Double, edge: PlotEdge, point: (Double, Double) -> Unit) {
            if (abs(a - b) > 1e-6) { point(edge.cuts[k], a); point(edge.cuts[k], b) }
        }
        add(e.distances.first(), -r.distances.last())
        for (k in e.cuts.indices) rise(k, e.distances[k], e.distances[k+1], e) { at, d -> add(d, at) }
        add(e.distances.last(), f.distances.last())
        for (k in f.cuts.indices.reversed()) rise(k, f.distances[k+1], f.distances[k], f) { at, d -> add(at, d) }
        add(-w.distances.last(), f.distances.first())
        for (k in w.cuts.indices.reversed()) rise(k, w.distances[k+1], w.distances[k], w) { at, d -> add(-d, at) }
        add(-w.distances.first(), -r.distances.first())
        for (k in r.cuts.indices) rise(k, r.distances[k], r.distances[k+1], r) { at, d -> add(at, -d) }
        if (inset == 0.0) return raw
        // Both edges at a corner move inwards by the same amount, at outer and inner corners alike.
        val normal = List(raw.size) { i ->
            val d = (raw[(i+1) % raw.size] - raw[i]).normalized()
            Vec3(-d.z, 0.0, d.x)
        }
        return raw.mapIndexed { i, p -> p + (normal[(i + raw.size - 1) % raw.size] + normal[i]) * inset }
    }

    /**
     * [count] points round the edge, every corner among them, in the order of [outline] and at height [y]. The oval
     * and the plain rectangle keep the even sampling the island has always used.
     */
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

    /** Rim point [p] in a row [w] times as wide as the edge: scaled about (0, 0), and out of any pocket by w = 0.88. */
    fun under(p: Vec3, w: Double): Vec3 {
        val r = hypot(p.x, p.z).coerceAtLeast(1e-9)
        val seen = if (irregular) min(r, reach(0.0, 0.0, p.x/r, p.z/r)) else r
        val t = ((1 - w) / 0.12).coerceIn(0.0, 1.0)
        val k = (r + (seen - r) * t) / r * w
        return Vec3(p.x * k, p.y, p.z * k)
    }

    /** At least [inset] metres inside the edge. */
    fun inside(x: Double, z: Double, inset: Double = 0.0): Boolean {
        if (round) return insideOval(x, z, inset)
        if (!irregular) return x in -west+inset..east-inset && z in -rear+inset..front-inset
        val ring = outline()
        var odd = false
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i+1) % ring.size]
            if ((a.z > z) != (b.z > z) && x < a.x) odd = !odd
            val dx = max(max(min(a.x,b.x) - x, x - max(a.x,b.x)), 0.0)
            val dz = max(max(min(a.z,b.z) - z, z - max(a.z,b.z)), 0.0)
            if (inset > 0 && hypot(dx, dz) < inset) return false
        }
        return odd
    }

    /** Intersection from a point inside the plot, in unit direction dx, dz: the first one, 0 from outside an irregular plot. */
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

    /** The LAST intersection: past the notches, to the far edge of a pocket. For a convex plot the same as [reach]. */
    fun farReach(x: Double, z: Double, dx: Double, dz: Double) =
        if (irregular) crossings(x, z, dx, dz, 0.0).maxOrNull() ?: 0.0 else reach(x, z, dx, dz)

    private fun crossings(x: Double, z: Double, dx: Double, dz: Double, inset: Double): List<Double> {
        val ring = outline(inset)
        return ring.indices.mapNotNull { i ->
            val a = ring[i]
            val b = ring[(i+1) % ring.size]
            val upright = abs(a.x - b.x) < abs(a.z - b.z)
            val d = if (upright) dx else dz
            if (abs(d) < 1e-9) return@mapNotNull null
            val t = (if (upright) a.x - x else a.z - z) / d
            val at = if (upright) z + t*dz else x + t*dx
            val lo = if (upright) min(a.z, b.z) else min(a.x, b.x)
            val hi = if (upright) max(a.z, b.z) else max(a.x, b.x)
            t.takeIf { it > -1e-9 && at > lo - 1e-9 && at < hi + 1e-9 }?.coerceAtLeast(0.0)
        }
    }

    companion object {
        const val OVAL_SIDES = 64
        /** First field of a saved plot with cuts: four sides, each "distance,cut:distance,…". */
        const val CUT_FORM = "CUT2"

        /** Four sides, west, east, rear and front. Without a cut left this is a plain rectangle. */
        fun of(edges: List<PlotEdge>) = Plot(PlotShape.CUSTOM, edges[0].far, edges[1].far, edges[2].far, edges[3].far,
            if (edges.all { it.cuts.isEmpty() }) emptyList() else edges)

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

        fun driveway(scene: ModelScene, plot: Plot): PathAxis? {
            val garage = scene.objects.filter { it.hasGeometry && it.parts.any { p -> p.semanticGroup == SemanticGroup.GARAGE_DOOR } }
                .maxByOrNull { max(it.bounds.size.x, it.bounds.size.z) }?.bounds ?: return null
            val c = scene.site.center
            val p = garage.center
            val dx = if (garage.size.z > garage.size.x) (if (p.x > c.x) 1.0 else -1.0) else 0.0
            val dz = if (dx == 0.0) (if (p.z > c.z) 1.0 else -1.0) else 0.0
            val length = plot.reach(p.x - c.x, p.z - c.z, dx, dz, 0.32)
            return if (length > 0.65) PathAxis(p.x, p.z, dx, dz, length) else null
        }
    }
}

internal enum class LampTint(val red: Float, val green: Float, val blue: Float) {
    AMBER(1f, 0.48f, 0.17f), WARM(1f, 0.72f, 0.43f), NEUTRAL(1f, 0.91f, 0.76f),
    COOL(0.63f, 0.79f, 1f), LILAC(0.88f, 0.49f, 1f)
}
