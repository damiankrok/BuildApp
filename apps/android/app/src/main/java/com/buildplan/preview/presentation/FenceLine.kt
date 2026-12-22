package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/**
 * Editable setbacks start on the masonry, independent of overhangs, terrace and landscaping.
 *
 * This is the only builder of plots with cuts, and every one it returns is [valid]: each piece keeps the same minimum
 * from the walls as a whole side does (so no riser can reach the house either), no piece is shorter than [PIECE], a
 * riser is flush or at least [STEP] high, unrelated parts of the edge stay [PIECE] apart, and no cut falls into the
 * car gate or the wicket. A change which would break one of these stops at the last plot that does not.
 */
internal class FenceLine(scene: ModelScene) {
    private val bounds = scene.bounds
    private val site = scene.site
    private val c = site.center
    val walls = scene.objects.filter { o ->
        o.levelId == scene.groundLevelId && o.hasGeometry &&
            o.parts.any { it.part == GeometryPart.WALL && it.semanticGroup != SemanticGroup.WALL_INTERIOR }
    }.map { it.bounds }
    val outline = walls.fold(Bounds.EMPTY, Bounds::union).takeUnless { it.isEmpty } ?: bounds
    // Coordinates in Plot include the small grass rim outside the post axes.
    private val zero = doubleArrayOf(c.x-outline.min.x,outline.max.x-c.x,c.z-outline.min.z,outline.max.z-c.z)
    private val furthest = ceil(Plot.preset(site, PlotShape.ROUND).east)
    private fun minSize(edge: Int) = max(0.10, zero[edge]) + RIM
    private fun maxSize(edge: Int) = max(minSize(edge)+30.0, furthest)

    /** Stretches of a side which belong to an opening. The way out does not depend on how far the plot reaches. */
    private class Lane(val edge: Int, val lo: Double, val hi: Double)
    private val lanes: List<Lane> = listOfNotNull(
        Plot.driveway(scene, Plot(PlotShape.CUSTOM, FAR, FAR, FAR, FAR))?.let { it to Plot.drivewayHalf(scene) },
        Scenery.approach(scene, FAR)?.let { it to WICKET_HALF },
    ).map { (axis, half) ->
        val edge = if (axis.dirX != 0.0) (if (axis.dirX > 0) 1 else 0) else if (axis.dirZ > 0) 3 else 2
        val at = if (edge < 2) axis.startZ - c.z else axis.startX - c.x
        Lane(edge, at - half - RIM - 0.10, at + half + RIM + 0.10)
    }

    fun clearance(p: Plot, edge: Int, piece: Int = 0) = max(0.0,p.edge(edge).distances[piece] - minSize(edge))

    fun set(p: Plot, edge: Int, metres: Double, piece: Int = 0): Plot {
        if (p.irregular) {
            val from = clearance(p, edge, piece)
            return approach(p, from, metres) { place(p, edge, piece, it) }
        }
        val v = doubleArrayOf(p.west,p.east,p.rear,p.front)
        v[edge] = distance(edge, metres)
        fun result() = Plot(if (p.round) PlotShape.ROUND else PlotShape.CUSTOM, v[0],v[1],v[2],v[3])
        if (p.round && !fits(result())) {
            // Moving one ellipse tangent inwards can cut the corners of the house.
            var bad = v[edge]
            var good = p.side(edge)
            repeat(14) {
                v[edge] = (good + bad)/2
                if (fits(result())) good = v[edge] else bad = v[edge]
            }
            v[edge] = good
        }
        return result()
    }

    private fun distance(edge: Int, metres: Double) =
        (minSize(edge) + round(metres*10.0)/10.0).coerceIn(minSize(edge),maxSize(edge))

    private fun fits(p: Plot): Boolean {
        val x = max(abs(outline.min.x-c.x-p.offsetX), abs(outline.max.x-c.x-p.offsetX))
        val z = max(abs(outline.min.z-c.z-p.offsetZ), abs(outline.max.z-c.z-p.offsetZ))
        return hypot(x/(p.width/2-RIM), z/(p.depth/2-RIM)) <= 1.0
    }

    /** A ready-made plot for the house as it was delivered; where the house has grown past it, the fence gives way. */
    fun preset(shape: PlotShape = PlotShape.RECTANGLE): Plot {
        val p = Plot.preset(site, shape)
        if (List(4) { p.side(it) >= minSize(it) }.all { it } && (!p.round || fits(p))) return p
        if (!p.round) return Plot(PlotShape.CUSTOM, max(p.west, minSize(0)), max(p.east, minSize(1)), max(p.rear, minSize(2)), max(p.front, minSize(3)))
        return generateSequence(p) { Plot(PlotShape.ROUND, it.west + 0.5, it.east + 0.5, it.rear + 0.5, it.front + 0.5) }
            .first { q -> fits(q) && List(4) { q.side(it) >= minSize(it) }.all { it } }
    }

    fun move(p: Plot, edge: Int, delta: Double, piece: Int = 0) = set(p,edge,clearance(p,edge,piece)+delta,piece)

    /** The piece at a setback, drawn to its neighbours: nearly level with one of them means level. */
    private fun place(p: Plot, edge: Int, piece: Int, metres: Double): Plot {
        val e = p.edge(edge)
        var d = distance(edge, metres)
        for (near in listOfNotNull(e.distances.getOrNull(piece-1), e.distances.getOrNull(piece+1))) {
            val step = d - near
            if (abs(step) < STEP / 2) { d = near; break }
            if (abs(step) < STEP) { d = near + sign(step) * STEP; break }
        }
        return with(p, edge, e.copy(distances = e.distances.toMutableList().also { it[piece] = d }))
    }

    private fun with(p: Plot, edge: Int, e: PlotEdge) = Plot.of(List(4) { if (it == edge) e else p.edge(it) })

    /** [make] at the wanted value, or at the last tenth of a metre on the way there which is still a valid plot. */
    private fun approach(p: Plot, from: Double, to: Double, make: (Double) -> Plot): Plot {
        make(to).let { if (valid(it)) return it }
        var good = 0
        var bad = ceil(abs(to - from) * 10).coerceIn(1.0, 2000.0).toInt()
        val steps = bad
        var best = p
        while (bad - good > 1) {
            val k = (good + bad) / 2
            val at = make(from + (to - from) * k / steps)
            if (valid(at)) { good = k; best = at } else bad = k
        }
        return best
    }

    /**
     * Side [edge] cut at the coordinate nearest [at] that allows it, no more than [within] metres away; null when
     * there is none. Both new pieces stay where the side was. An oval first becomes the rectangle round it.
     */
    fun cut(p: Plot, edge: Int, at: Double, within: Double = 1.0): Plot? {
        val base = if (p.round) Plot(PlotShape.CUSTOM, p.west, p.east, p.rear, p.front) else p
        val e = base.edge(edge)
        if (e.cuts.size >= MAX_CUTS || !at.isFinite()) return null
        val middle = (at * 10).roundToInt()
        for (k in 0..(within * 10).toInt()) for (s in if (k == 0) listOf(0) else listOf(-k, k)) {
            val x = (middle + s) / 10.0
            val i = e.cuts.count { it < x }
            val result = with(base, edge, PlotEdge(
                e.distances.toMutableList().also { it.add(i, e.distances[i]) }, e.cuts.toMutableList().also { it.add(i, x) }))
            if (valid(result)) return result
        }
        return null
    }

    fun moveCut(p: Plot, edge: Int, cut: Int, to: Double): Plot {
        val e = p.edge(edge)
        val from = e.cuts[cut]
        val lo = e.cuts.getOrNull(cut-1) ?: Double.NEGATIVE_INFINITY
        val hi = e.cuts.getOrNull(cut+1) ?: Double.POSITIVE_INFINITY
        // A cut never jumps over its neighbour.
        val goal = if (to <= lo) lo + PIECE else if (to >= hi) hi - PIECE else to
        return approach(p, from, goal) { x ->
            with(p, edge, e.copy(cuts = e.cuts.toMutableList().also { it[cut] = (x * 10).roundToInt() / 10.0 }))
        }
    }

    /** The two pieces become one again, at the place of the longer one when the rest of the edge allows it. */
    fun removeCut(p: Plot, edge: Int, cut: Int): Plot {
        val e = p.edge(edge)
        fun length(k: Int) = p.span(edge, k).run { endInclusive - start }
        val long = if (length(cut) >= length(cut+1)) cut else cut+1
        val cuts = e.cuts.toMutableList().also { it.removeAt(cut) }
        fun merged(d: Double) = with(p, edge, PlotEdge(
            e.distances.toMutableList().also { it.removeAt(cut+1); it[cut] = d }, cuts))
        val near = listOfNotNull(e.distances[long], e.distances[2*cut+1-long], e.distances.getOrNull(cut-1), e.distances.getOrNull(cut+2))
        return near.map(::merged).firstOrNull(::valid) ?: with(p, edge, PlotEdge(listOf(e.far)))
    }

    /** Every rule a plot with cuts keeps, see the class. Plots without cuts were always bounded by [set] alone. */
    fun valid(p: Plot): Boolean {
        if (!p.irregular) return true
        for (i in 0..3) {
            val e = p.edge(i)
            if (e.cuts.size > MAX_CUTS || !e.cuts.all { it.isFinite() }) return false
            if (e.distances.any { it < minSize(i) - EPS || it > maxSize(i) + EPS }) return false
            if (e.cuts.isEmpty()) continue
            for (k in e.distances.indices) if (p.span(i, k).run { endInclusive - start } < PIECE - EPS) return false
            for ((a, b) in e.distances.zipWithNext()) if (abs(a-b) > EPS && abs(a-b) < STEP - EPS) return false
            if (lanes.any { l -> l.edge == i && e.cuts.any { it > l.lo && it < l.hi } }) return false
        }
        // Two sides can only meet in the corner they share: a riser of one must not run into a piece of the other.
        val ring = p.outline()
        for (i in ring.indices) for (j in i+3 until ring.size) {
            if (i + ring.size - j < 3) continue
            val a = ring[i]; val b = ring[i+1]
            val q = ring[j]; val r = ring[(j+1) % ring.size]
            val dx = max(max(min(q.x,r.x) - max(a.x,b.x), min(a.x,b.x) - max(q.x,r.x)), 0.0)
            val dz = max(max(min(q.z,r.z) - max(a.z,b.z), min(a.z,b.z) - max(q.z,r.z)), 0.0)
            if (hypot(dx, dz) < PIECE - EPS) return false
        }
        return true
    }

    /** Every form ever saved. Anything else, and a shape this house does not allow, is the default rectangle. */
    fun decode(value: String?): Plot {
        val fallback = preset()
        val fields = value?.split('|') ?: return fallback
        if (fields.first() == Plot.CUT_FORM) return decodeCuts(fields.drop(1)) ?: fallback
        val shape = PlotShape.entries.firstOrNull { it.name == fields.first() } ?: return fallback
        if ((shape != PlotShape.CUSTOM && shape != PlotShape.ROUND) || fields.size != 5) return preset(shape)
        val v = DoubleArray(4)
        for (i in v.indices) {
            val n = fields[i + 1].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return fallback
            v[i] = n.coerceIn(minSize(i), maxSize(i))
        }
        return Plot(shape,v[0],v[1],v[2],v[3]).takeIf { !it.round || fits(it) } ?: fallback
    }

    private fun decodeCuts(sides: List<String>): Plot? {
        if (sides.size != 4) return null
        val edges = sides.mapIndexed { i, text ->
            val pieces = text.split(',')
            if (pieces.size > MAX_CUTS + 1) return null
            val distances = ArrayList<Double>()
            val cuts = ArrayList<Double>()
            for ((k, piece) in pieces.withIndex()) {
                val n = piece.split(':').map { it.toDoubleOrNull()?.takeIf(Double::isFinite) ?: return null }
                if (n.size != if (k == 0) 1 else 2) return null
                if (k > 0) cuts += n[0]
                distances += n.last().coerceIn(minSize(i), maxSize(i))
            }
            PlotEdge(distances, cuts)
        }
        return Plot.of(edges).takeIf(::valid)
    }

    /** At zero the wall acts as a panel. Merge neighbours but keep genuine recesses. */
    fun anchors(p: Plot, y: Double): List<Pair<Vec3,Vec3>> = buildList {
        if (p.round) return@buildList
        val ring = p.outline(RIM)
        for (i in ring.indices) {
            val from = ring[i]
            val to = ring[(i+1) % ring.size]
            // The way round tells the side: down the right, back along the front, up the left, out along the rear.
            val edge = if (abs(from.x-to.x) < EPS) (if (to.z > from.z) 1 else 0) else if (to.x < from.x) 3 else 2
            val side = (if (edge < 2) from.x else from.z)
            if (abs(side) - (minSize(edge) - RIM) > 0.001) continue
            val lo = if (edge < 2) c.z + min(from.z,to.z) else c.x + min(from.x,to.x)
            val hi = if (edge < 2) c.z + max(from.z,to.z) else c.x + max(from.x,to.x)
            val at = side + if (edge < 2) c.x else c.z
            val runs = walls.mapNotNull { wall ->
                val plane = when (edge) {
                    0 -> wall.min.x
                    1 -> wall.max.x
                    2 -> wall.min.z
                    else -> wall.max.z
                }
                if (abs(plane-at)>0.015) null
                else (if (edge < 2) wall.min.z to wall.max.z else wall.min.x to wall.max.x)
                    .let { (a, b) -> max(a, lo) to min(b, hi) }.takeIf { it.second - it.first > 0.02 }
            }.sortedBy { it.first }
            fun point(t: Double) = if (edge<2) Vec3(at,y,t) else Vec3(t,y,at)
            var k=0
            while (k<runs.size) {
                val (a,b) = runs[k++]
                var end = b
                while (k<runs.size && runs[k].first <= end+0.10) end = max(end,runs[k++].second)
                add(point(a) to point(end))
            }
        }
    }

    companion object {
        const val RIM = 0.31
        /** The shortest piece of a side and the narrowest passage, metres. */
        const val PIECE = 1.5
        /** The smallest step between two pieces, metres. */
        const val STEP = 0.5
        const val MAX_CUTS = 4
        const val WICKET_HALF = 0.71
        private const val FAR = 1000.0
        private const val EPS = 1e-6
    }
}
