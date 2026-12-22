package com.buildplan.preview.presentation

import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import kotlin.math.*

/**
 * OWNER (1416): "na ziemi powinny pojawić się kałuże". Where water stands on one plot, seen from above: a byte a texel,
 * how deep the ground lies there. Half is the water's edge at its fullest; `puddle.glsl` lifts the level from the
 * deepest places up to that, so puddles grow out of their middles and dry back into them.
 *
 * The hollows are smooth noise in the plan. How high the water may rise is not guessed but found: each kind of ground is
 * measured, and the level is set so that [LAWN], [HARD] of it lies under water, whatever the plot's size or shape —
 * never the whole of it. No water by the walls, along the fence, on boards, or across the edge of a paved place.
 */
internal class PuddleMap(scene: ModelScene, plot: Plot, scenery: Scenery) {
    val west = (scenery.centreX - plot.west).toFloat()
    val rear = (scenery.centreZ - plot.rear).toFloat()
    val du = (1.0 / plot.width).toFloat()
    val dv = (1.0 / plot.depth).toFloat()
    val pixels = ByteArray(SIZE * SIZE)
    /** What of the open ground is under water at its fullest, 0..1. */
    val share: Double

    init {
        val b = scene.bounds
        val ground = scene.objects.filter { it.hasGeometry && it.levelId == scene.groundLevelId }
        val house = PlanMask.over(b.min.x, b.min.z, b.max.x, b.max.z, CLEAR + 1.0, 0.16)
        for (o in ground) if (o.kind == "wall" || o.kind == "room" || o.kind == "slab") house.add(o)
        house.close(0.3)
        val paved = PlanMask(house.x0, house.z0, house.step, house.nx, house.nz)
        val boards = PlanMask(house.x0, house.z0, house.step, house.nx, house.nz)
        for (o in scene.objects) if (o.hasGeometry && o.bounds.max.y < scenery.groundY + 0.6 && (o.kind == "terrace" || o.kind == "platform")) {
            val laid = o.parts.firstNotNullOfOrNull { p -> p.takeIf { it.part == GeometryPart.TERRACE_COVER }?.materialId } ?: o.parts.firstNotNullOfOrNull { it.materialId }
            (if (scene.materials[laid]?.finishClass == "PAVING") paved else boards).add(o)
        }
        val walls = house.signed()
        val slabs = if (paved.inside.any { it }) paved.signed() else null
        val decks = if (boards.inside.any { it }) boards.signed() else null
        val drive = Plot.driveway(scene, plot)
        val half = Plot.drivewayHalf(scene)
        val stepX = plot.width / SIZE
        val stepZ = plot.depth / SIZE

        fun outside(x: Double, z: Double) = x < house.x0 || z < house.z0 || x > house.x0 + house.nx * house.step || z > house.z0 + house.nz * house.step
        /** 0 dry ground, else which kind of ground it is, with how willingly water stays there. */
        val kinds = ByteArray(pixels.size)
        val deep = FloatArray(pixels.size)
        for (k in 0 until SIZE) for (i in 0 until SIZE) {
            val x = west + (i + 0.5) * stepX
            val z = rear + (k + 0.5) * stepZ
            if (!plot.inside(x - scenery.centreX, z - scenery.centreZ, FenceLine.RIM + 0.3)) continue
            val far = outside(x, z)
            val wall = if (far) CLEAR else house.at(walls, x, z)
            if (wall < 0.45 || !far && decks != null && house.at(decks, x, z) < 0.12) continue
            val slab = if (far || slabs == null) CLEAR else house.at(slabs, x, z)
            val lane = drive?.let { it.distanceTo(x, z) - half } ?: CLEAR
            // The edge of a paved place stands proud of the lawn: water lies on one side of it or the other.
            val edge = min(min(abs(slab), abs(lane)), wall - 0.45)
            val at = k * SIZE + i
            kinds[at] = if (slab < 0) TERRACE else if (lane < 0) LANE else GRASS
            val large = PlanMask.lumps(x * 0.33 + 7, 0.5, z * 0.33 + 3)
            val middle = PlanMask.lumps(x * 0.83 + 19, 4.5, z * 0.83 + 11)
            val small = PlanMask.lumps(x * 2.1 + 31, 9.5, z * 2.1 + 23)
            deep[at] = (large + 0.46 * middle + 0.13 * small - 0.55 * (1 - (edge / 0.55).coerceIn(0.0, 1.0)).pow(2)).toFloat()
        }
        var wetted = 0
        var open = 0
        for (kind in byteArrayOf(GRASS, LANE, TERRACE)) {
            val sorted = deep.filterIndexed { i, _ -> kinds[i] == kind }.toFloatArray().also { it.sort() }
            if (sorted.isEmpty()) continue
            val level = sorted[(sorted.size * (1 - if (kind == GRASS) LAWN else HARD)).toInt().coerceIn(0, sorted.lastIndex)]
            val floor = sorted.last()
            for (i in pixels.indices) if (kinds[i] == kind) {
                val d = deep[i] - level
                val v = if (d >= 0) 0.5f + 0.5f * d / max(floor - level, 1e-3f) else 0.5f + d * 0.62f
                pixels[i] = (v.coerceIn(0f, 1f) * 255).roundToInt().toByte()
                if (d >= 0) wetted++
                open++
            }
        }
        share = if (open == 0) 0.0 else wetted.toDouble() / open
    }

    /** How deep the ground lies at ([x], [z]) of the world, 0..1. */
    fun at(x: Double, z: Double): Float {
        val i = floor((x - west) * du * SIZE).toInt()
        val k = floor((z - rear) * dv * SIZE).toInt()
        return if (i !in 0 until SIZE || k !in 0 until SIZE) 0f else (pixels[k * SIZE + i].toInt() and 255) / 255f
    }

    companion object {
        const val SIZE = 256
        /** What of the lawn, and of the drive and a paved terrace, is under water when it rains long. */
        const val LAWN = 0.075
        const val HARD = 0.12
        private const val CLEAR = 3.0
        private const val GRASS: Byte = 1
        private const val LANE: Byte = 2
        private const val TERRACE: Byte = 3
    }
}
