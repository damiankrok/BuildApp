package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

internal enum class PlotShape { ROUND, SQUARE, RECTANGLE, CUSTOM }

/** Distances from the centre of the model to the four editable edges, in metres. */
internal data class Plot(val shape: PlotShape, val west: Double, val east: Double, val rear: Double, val front: Double) {
    val width get() = west + east
    val depth get() = rear + front
    val round get() = shape == PlotShape.ROUND

    val offsetX get() = (east - west) / 2
    val offsetZ get() = (front - rear) / 2

    fun oval(t: Double, inset: Double = 0.0, y: Double = 0.0) =
        Vec3(offsetX + (width/2-inset)*cos(t), y, offsetZ + (depth/2-inset)*sin(t))

    fun insideOval(x: Double, z: Double, inset: Double) =
        hypot((x-offsetX)/(width/2-inset), (z-offsetZ)/(depth/2-inset)) <= 1.0

    fun encode() = listOf(shape.name, west, east, rear, front).joinToString("|")

    fun side(edge: Int) = when (edge) {
        0 -> west
        1 -> east
        2 -> rear
        else -> front
    }

    /** Intersection from a point inside the plot, in unit direction dx, dz. */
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
        fun toSide(p: Double, d: Double, lo: Double, hi: Double) = when {
            d > 1e-8 -> (hi - inset - p) / d
            d < -1e-8 -> (-lo + inset - p) / d
            else -> Double.POSITIVE_INFINITY
        }
        return min(toSide(x, dx, west, east), toSide(z, dz, rear, front))
    }

    companion object {
        private fun defaultLawn(b: Bounds): Plot {
            // Reserve room for the dog, the gate track and a clear strip next to the fence.
            val x = ceil(b.size.x * sqrt(0.5) + 2.4)
            val z = ceil(b.size.z * sqrt(0.5) + 2.4)
            return Plot(PlotShape.CUSTOM, x, x, z, z)
        }
        fun preset(b: Bounds, shape: PlotShape = PlotShape.ROUND): Plot {
            val m = defaultLawn(b)
            val r = max(b.size.x, b.size.z) * sqrt(0.5) + Scenery.RUN_CLEAR_M + Scenery.LAWN_BEYOND_M
            return when (shape) {
                PlotShape.ROUND -> Plot(shape, r, r, r, r)
                PlotShape.SQUARE -> ceil(r).let { Plot(shape, it, it, it, it) }
                else -> Plot(shape, m.west + 3, m.east + 3, m.rear + 4, m.front + 4)
            }
        }
        /** Finish grade, just below the ground-level threshold. Never infer it from a basement. */
        fun grade(scene: ModelScene): Double {
            val ground = scene.objects.filter { it.hasGeometry && it.levelId == scene.groundLevelId }
            val floor = ground.filter { it.kind == "room" }.map { it.bounds.max.y }.sorted()
            val slab = ground.filter { o -> o.parts.any { it.part == GeometryPart.SLAB } }.maxByOrNull {
                it.bounds.size.x * it.bounds.size.z
            }?.bounds?.max?.y
            val y = floor.getOrNull(floor.size / 2)?.minus(0.02) ?: slab ?: return GroundFootprint.of(scene.bounds).sheetY
            return y - 0.045
        }

        fun driveway(scene: ModelScene, plot: Plot): PathAxis? {
            val garage = scene.objects.filter { it.hasGeometry && it.parts.any { p -> p.semanticGroup == SemanticGroup.GARAGE_DOOR } }
                .maxByOrNull { max(it.bounds.size.x, it.bounds.size.z) }?.bounds ?: return null
            val c = scene.bounds.center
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
