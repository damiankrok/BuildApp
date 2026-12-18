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

    fun encode() = listOf(shape.name, west, east, rear, front).joinToString("|")

    fun move(edge: Int, delta: Double, bounds: Bounds): Plot {
        val min = limits(bounds)
        val v = doubleArrayOf(west, east, rear, front)
        val lower = if (edge < 2) min.west else min.rear
        v[edge] = (round((v[edge] + delta) * 2.0) / 2.0).coerceIn(lower, lower + 22.0)
        return Plot(PlotShape.CUSTOM, v[0], v[1], v[2], v[3])
    }

    /** Intersection from a point inside the plot, in unit direction dx, dz. */
    fun reach(x: Double, z: Double, dx: Double, dz: Double, inset: Double = 0.0): Double {
        if (round) {
            val dot = x * dx + z * dz
            val radius = east - inset
            return sqrt(max(0.0, dot * dot + radius * radius - x * x - z * z)) - dot
        }
        fun toSide(p: Double, d: Double, lo: Double, hi: Double) = when {
            d > 1e-8 -> (hi - inset - p) / d
            d < -1e-8 -> (-lo + inset - p) / d
            else -> Double.POSITIVE_INFINITY
        }
        return min(toSide(x, dx, west, east), toSide(z, dz, rear, front))
    }

    companion object {
        private fun limits(b: Bounds): Plot {
            // Reserve room for the dog, the gate track and a clear strip next to the fence.
            val x = ceil(b.size.x * sqrt(0.5) + 2.4)
            val z = ceil(b.size.z * sqrt(0.5) + 2.4)
            return Plot(PlotShape.CUSTOM, x, x, z, z)
        }
        fun preset(b: Bounds, shape: PlotShape = PlotShape.ROUND): Plot {
            val m = limits(b)
            val r = max(b.size.x, b.size.z) * sqrt(0.5) + Scenery.RUN_CLEAR_M + Scenery.LAWN_BEYOND_M
            return when (shape) {
                PlotShape.ROUND -> Plot(shape, r, r, r, r)
                PlotShape.SQUARE -> ceil(r).let { Plot(shape, it, it, it, it) }
                else -> Plot(shape, m.west + 3, m.east + 3, m.rear + 4, m.front + 4)
            }
        }
        fun decode(b: Bounds, value: String?): Plot {
            val fields = value?.split('|') ?: return preset(b)
            val shape = PlotShape.entries.firstOrNull { it.name == fields.first() } ?: return preset(b)
            if (shape != PlotShape.CUSTOM || fields.size != 5) return preset(b, shape)
            // Snapping is an editing gesture. A round preset can leave three untouched
            // radii that are not half-metres. Restoring them must not resize the plot.
            val min = limits(b)
            val radius = preset(b).east
            val v = DoubleArray(4)
            for (i in v.indices) {
                val n = fields[i + 1].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return preset(b)
                val lower = if (i < 2) min.west else min.rear
                v[i] = n.coerceIn(lower, max(lower + 22.0, ceil(radius)))
            }
            return Plot(shape, v[0], v[1], v[2], v[3])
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
