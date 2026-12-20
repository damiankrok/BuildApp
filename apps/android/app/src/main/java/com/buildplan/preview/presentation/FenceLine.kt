package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/** Editable setbacks start on the masonry, independent of overhangs, terrace and landscaping. */
internal class FenceLine(scene: ModelScene) {
    private val bounds = scene.bounds
    private val c = bounds.center
    val walls = scene.objects.filter { o ->
        o.levelId == scene.groundLevelId && o.hasGeometry &&
            o.parts.any { it.part == GeometryPart.WALL && it.semanticGroup != SemanticGroup.WALL_INTERIOR }
    }.map { it.bounds }
    val outline = walls.fold(Bounds.EMPTY, Bounds::union).takeUnless { it.isEmpty } ?: bounds
    // Coordinates in Plot include the small grass rim outside the post axes.
    private val zero = doubleArrayOf(c.x-outline.min.x,outline.max.x-c.x,c.z-outline.min.z,outline.max.z-c.z)
    private fun minSize(edge: Int) = max(0.10, zero[edge]) + RIM
    private fun maxSize(edge: Int) = max(minSize(edge)+30.0, ceil(Plot.preset(bounds).east))

    fun clearance(p: Plot, edge: Int) = max(0.0,p.side(edge) - minSize(edge))

    fun set(p: Plot, edge: Int, metres: Double): Plot {
        val v = doubleArrayOf(p.west,p.east,p.rear,p.front)
        v[edge] = (minSize(edge) + round(metres*10.0)/10.0).coerceIn(minSize(edge),maxSize(edge))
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

    private fun fits(p: Plot): Boolean {
        val x = max(abs(outline.min.x-c.x-p.offsetX), abs(outline.max.x-c.x-p.offsetX))
        val z = max(abs(outline.min.z-c.z-p.offsetZ), abs(outline.max.z-c.z-p.offsetZ))
        return hypot(x/(p.width/2-RIM), z/(p.depth/2-RIM)) <= 1.0
    }

    fun move(p: Plot, edge: Int, delta: Double) = set(p,edge,clearance(p,edge)+delta)

    fun decode(value: String?): Plot {
        val fields = value?.split('|') ?: return Plot.preset(bounds)
        val shape = PlotShape.entries.firstOrNull { it.name == fields.first() } ?: return Plot.preset(bounds)
        if ((shape != PlotShape.CUSTOM && shape != PlotShape.ROUND) || fields.size != 5) return Plot.preset(bounds, shape)
        val v = DoubleArray(4)
        for (i in v.indices) {
            val n = fields[i + 1].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return Plot.preset(bounds)
            v[i] = n.coerceIn(minSize(i), maxSize(i))
        }
        return Plot(shape,v[0],v[1],v[2],v[3]).takeIf { !it.round || fits(it) } ?: Plot.preset(bounds)
    }

    /** At zero the wall acts as a panel. Merge neighbours but keep genuine recesses. */
    fun anchors(p: Plot, y: Double): List<Pair<Vec3,Vec3>> = buildList {
        if (p.round) return@buildList
        for (edge in 0..3) {
            if (clearance(p,edge) > 0.001) continue
            val axis = if (edge < 2) c.x else c.z
            val side = axis + (if (edge%2 == 0) -1 else 1)*(p.side(edge)-RIM)
            val runs = walls.mapNotNull { wall ->
                val plane = when (edge) {
                    0 -> wall.min.x
                    1 -> wall.max.x
                    2 -> wall.min.z
                    else -> wall.max.z
                }
                if (abs(plane-side)>0.015) null
                else if (edge < 2) wall.min.z to wall.max.z else wall.min.x to wall.max.x
            }.sortedBy { it.first }
            fun point(at: Double) = if (edge<2) Vec3(side,y,at) else Vec3(at,y,side)
            var k=0
            while (k<runs.size) {
                val (a,b) = runs[k++]
                var end = b
                while (k<runs.size && runs[k].first <= end+0.10) end = max(end,runs[k++].second)
                if (end-a>0.02) add(point(a) to point(end))
            }
        }
    }

    companion object { const val RIM = 0.31 }
}
