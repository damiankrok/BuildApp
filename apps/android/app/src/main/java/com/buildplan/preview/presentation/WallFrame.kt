package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One wall as a bricklayer sees it: where it starts, which way it runs, how long, thick and high it is, and the
 * openings left in it. Found from the wall's own faces — the direction its largest upright faces look — so it holds for
 * a wall turned any way in the plan.
 */
internal class WallFrame(
    val id: String,
    /** The start of the wall's middle line, in plan. */
    val originX: Double, val originZ: Double,
    /** Unit direction along it. */
    val dirX: Double, val dirZ: Double,
    val length: Double, val thickness: Double, val base: Double, val top: Double,
    val exterior: Boolean,
    /** Along from/to, height from/to: at most [MAX_OPENINGS], the widest first. */
    val openings: List<Opening>,
) {
    data class Opening(val from: Double, val to: Double, val sill: Double, val head: Double)

    /** Courses of whole blocks: the usual height, stretched a little so the wall's storey is a whole number of them. */
    val courses: Int get() = max(1, (min(top - base, STOREY) / COURSE).roundToInt())
    val course: Double get() = if (top - base < COURSE * 0.6) COURSE else min(top - base, STOREY) / courses

    /** 0 or 1: which end of the bond the first course begins with, so two walls meeting at a corner interlock. */
    val parity: Int get() = if (abs(dirX) >= abs(dirZ)) 0 else 1

    fun along(x: Double, z: Double) = (x - originX) * dirX + (z - originZ) * dirZ

    companion object {
        const val MAX_OPENINGS = 6

        /** DISPLAY ASSUMPTION: hollow clay blocks 37.5 cm long laid in courses of 24.8 cm with their mortar. */
        const val BLOCK = 0.375
        const val COURSE = 0.248
        private const val STOREY = 2.8

        fun all(scene: ModelScene): Map<String, WallFrame> = scene.objects.filter { it.hasGeometry && (it.kind == "wall" || it.kind == "wallPanel") }
            .mapNotNull { of(it, scene) }.associateBy { it.id }

        /** The wall each opening is cut in: its reveals are drawn as that wall's own. */
        fun hosts(scene: ModelScene, frames: Map<String, WallFrame>): Map<String, WallFrame> {
            val byLevel = frames.values.groupBy { scene.objectById(it.id)?.levelId }
            return scene.objects.filter { it.kind == "opening" && it.hasGeometry }.mapNotNull { o ->
                val c = o.bounds.center
                byLevel[o.levelId].orEmpty().filter { f -> f.along(c.x, c.z) in -0.1..f.length + 0.1 && c.y - f.base in -0.1..f.top - f.base + 0.1 }
                    .minByOrNull { f -> abs((c.x - f.originX) * -f.dirZ + (c.z - f.originZ) * f.dirX) }?.let { o.id to it }
            }.toMap()
        }

        private val GAPS = setOf("window", "door", "opening")

        fun of(wall: SceneObject, scene: ModelScene): WallFrame? {
            // The bearing of the upright faces, weighted by their area, over half a turn in steps of one degree.
            val weight = DoubleArray(180)
            val sumX = DoubleArray(180); val sumZ = DoubleArray(180)
            val p = wall.positions
            fun walls(use: (Int) -> Unit) {
                for (part in wall.parts) if (part.part in FACES) for (v in part.first until part.first + part.count - 2 step 3) use(v * 3)
            }
            walls { i ->
                val ux = p[i + 3] - p[i]; val uy = p[i + 4] - p[i + 1]; val uz = p[i + 5] - p[i + 2]
                val wx = p[i + 6] - p[i]; val wy = p[i + 7] - p[i + 1]; val wz = p[i + 8] - p[i + 2]
                val nx = (uy * wz - uz * wy).toDouble(); val nz = (ux * wy - uy * wx).toDouble(); val ny = (uz * wx - ux * wz).toDouble()
                val level = hypot(nx, nz)
                if (level < 1e-7 || abs(ny) > level) return@walls
                val s = if (nz < -1e-6 * level || abs(nz) <= 1e-6 * level && nx < 0) -1 else 1
                val b = Math.toDegrees(kotlin.math.atan2(nz * s, nx * s)).roundToInt().mod(180)
                weight[b] += level; sumX[b] += nx * s; sumZ[b] += nz * s
            }
            val b = weight.indices.maxByOrNull { weight[it] } ?: return null
            if (weight[b] <= 0) return null
            val l = hypot(sumX[b], sumZ[b])
            val nx = sumX[b] / l; val nz = sumZ[b] / l
            // Along the wall, growing with x (or with z in a wall that runs along z).
            var dx = nz; var dz = -nx
            if (dx < -1e-6 || abs(dx) <= 1e-6 && dz < 0) { dx = -dx; dz = -dz }
            var u0 = Double.MAX_VALUE; var u1 = -u0; var v0 = u0; var v1 = -u0; var y0 = u0; var y1 = -u0
            walls { i ->
                for (q in 0..2) {
                    val x = p[i + q * 3].toDouble(); val y = p[i + q * 3 + 1].toDouble(); val z = p[i + q * 3 + 2].toDouble()
                    val u = x * dx + z * dz; val v = x * nx + z * nz
                    u0 = min(u0, u); u1 = max(u1, u); v0 = min(v0, v); v1 = max(v1, v); y0 = min(y0, y); y1 = max(y1, y)
                }
            }
            if (u1 - u0 < 0.02 || y1 - y0 < 0.02) return null
            val mid = (v0 + v1) / 2
            val gaps = ArrayList<Opening>()
            for (o in scene.objects) {
                if (o.kind !in GAPS || !o.hasGeometry || o.levelId != wall.levelId) continue
                // The box of what fills the opening, in the wall's own directions; only one that stands in this wall.
                var a0 = Double.MAX_VALUE; var a1 = -a0; var b0 = a0; var b1 = -a0
                for (c in o.bounds.corners()) {
                    val u = c.x * dx + c.z * dz; val v = c.x * nx + c.z * nz
                    a0 = min(a0, u); a1 = max(a1, u); b0 = min(b0, v); b1 = max(b1, v)
                }
                if (b0 > v1 + 0.02 || b1 < v0 - 0.02 || (b0 + b1) / 2 !in v0 - 0.15..v1 + 0.15) continue
                val from = max(a0, u0) - u0; val to = min(a1, u1) - u0
                if (to - from < 0.35 || a1 - a0 < (b1 - b0)) continue
                val gap = Opening(from, to, o.bounds.min.y - y0, o.bounds.max.y - y0)
                if (gaps.none { abs((it.from + it.to) - (from + to)) < 0.5 && it.sill < gap.head && gap.sill < it.head }) gaps += gap
            }
            return WallFrame(wall.id, u0 * dx + mid * nx, u0 * dz + mid * nz, dx, dz, u1 - u0, v1 - v0, y0, y1,
                wall.parts.none { it.semanticGroup == SemanticGroup.WALL_INTERIOR },
                gaps.sortedByDescending { it.to - it.from }.take(MAX_OPENINGS))
        }

        private val FACES = setOf(GeometryPart.WALL, GeometryPart.WALL_REVEAL, GeometryPart.WALL_PANEL)
    }
}
