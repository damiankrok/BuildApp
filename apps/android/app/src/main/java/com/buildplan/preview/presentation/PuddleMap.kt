package com.buildplan.preview.presentation

import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.ScenePart
import com.buildplan.preview.scene.SemanticGroup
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
internal class PuddleMap(scene: ModelScene, fenced: Plot, scenery: Scenery, rain: Int = 0, tone: (ScenePart) -> Float = { 0.4f }) {
    private val plot = fenced.land
    val west = (scenery.centreX - plot.west).toFloat()
    val rear = (scenery.centreZ - plot.rear).toFloat()
    val du = (1.0 / plot.width).toFloat()
    val dv = (1.0 / plot.depth).toFloat()
    /** Four bytes a texel: how deep the ground lies; then, for its likeness in the water, how high the house stands over the lawn and how light its walls and its roofs are. */
    val pixels = ByteArray(4 * SIZE * SIZE)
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
        val drive = Plot.driveway(scene, fenced)
        val half = Plot.drivewayHalf(scene)
        val stepX = plot.width / SIZE
        val stepZ = plot.depth / SIZE

        fun outside(x: Double, z: Double) = x < house.x0 || z < house.z0 || x > house.x0 + house.nx * house.step || z > house.z0 + house.nz * house.step
        /** 0 dry ground, else which kind of ground it is, with how willingly water stays there. */
        val kinds = ByteArray(SIZE * SIZE)
        val deep = FloatArray(SIZE * SIZE)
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
            // Water runs off a slope.
            val run = scenery.terrain.steep(x, z)
            deep[at] = (hollow(x, z, rain) - 14 * max(0.0, run - 0.05) - 0.55 * (1 - (edge / 0.55).coerceIn(0.0, 1.0)).pow(2)).toFloat()
        }
        var wetted = 0
        var open = 0
        for (kind in byteArrayOf(GRASS, LANE, TERRACE)) {
            val sorted = deep.filterIndexed { i, _ -> kinds[i] == kind }.toFloatArray().also { it.sort() }
            if (sorted.isEmpty()) continue
            val level = sorted[(sorted.size * (1 - if (kind == GRASS) LAWN else HARD)).toInt().coerceIn(0, sorted.lastIndex)]
            val floor = sorted.last()
            for (i in kinds.indices) if (kinds[i] == kind) {
                val d = deep[i] - level
                val v = if (d >= 0) 0.5f + 0.5f * d / max(floor - level, 1e-3f) else 0.5f + d * 0.62f
                pixels[4 * i] = (v.coerceIn(0f, 1f) * 255).roundToInt().toByte()
                if (d >= 0) wetted++
                open++
            }
        }
        for (o in scene.objects) if (o.hasGeometry) for (part in o.parts) if (!part.part.isTranslucent && part.semanticGroup != SemanticGroup.WALL_INTERIOR) raise(o.positions, part, tone(part), scenery.groundY, stepX, stepZ)
        for (face in 2..3) soften(face)
        share = if (open == 0) 0.0 else wetted.toDouble() / open
    }

    /** The house's colours run together a little: a mirror a hand's breadth fine would show every post as a flash. */
    private fun soften(face: Int) {
        val from = FloatArray(SIZE * SIZE)
        repeat(2) { pass ->
            val step = if (pass == 0) 1 else SIZE
            for (i in from.indices) from[i] = (pixels[4 * i + face].toInt() and 255).toFloat()
            for (i in from.indices) {
                if (pixels[4 * i + 1] == 0.toByte()) continue
                var sum = 0f; var n = 0
                for (d in -BLUR..BLUR) { val v = from.getOrElse(i + d * step) { 0f }; if (v > 0f) { sum += v; n++ } }
                if (n > 0) pixels[4 * i + face] = (sum / n).roundToInt().toByte()
            }
        }
    }

    /** Every triangle of [part] into the heights: its highest point over each texel it covers, and what colour it is there. */
    private fun raise(p: FloatArray, part: ScenePart, tone: Float, groundY: Double, stepX: Double, stepZ: Double) {
        val fine = min(stepX, stepZ) * 0.8
        val light = (sqrt(tone.coerceIn(0f, 1f)) * 255).roundToInt().toByte()
        for (t in part.first * 3 until (part.first + part.count - 2) * 3 step 9) {
            val ux = p[t + 3] - p[t]; val uy = p[t + 4] - p[t + 1]; val uz = p[t + 5] - p[t + 2]
            val vx = p[t + 6] - p[t]; val vy = p[t + 7] - p[t + 1]; val vz = p[t + 8] - p[t + 2]
            // Its face looks aside or up: a wall, or a roof.
            val face = if (abs(uz * vx - ux * vz) < 0.2f * hypot(uy * vz - uz * vy, ux * vy - uy * vx)) 2 else 3
            val n = ceil(max(hypot(ux, uz), max(hypot(vx, vz), hypot(ux - vx, uz - vz))) / fine).toInt().coerceIn(1, 800)
            for (a in 0..n) for (b in 0..n - a) {
                val s = a.toFloat() / n; val w = b.toFloat() / n
                val i = ((p[t] + ux * s + vx * w - west) / stepX).toInt(); val k = ((p[t + 2] + uz * s + vz * w - rear) / stepZ).toInt()
                if (i !in 0 until SIZE || k !in 0 until SIZE) continue
                val high = ((p[t + 1] + uy * s + vy * w - groundY) * (255 / TALL)).roundToInt().coerceIn(0, 255)
                val at = 4 * (k * SIZE + i)
                val was = pixels[at + 1].toInt() and 255
                if (high > was) pixels[at + 1] = high.toByte()
                // A wall under the eaves keeps its own colour below the roof's.
                if (high >= was || pixels[at + face] == 0.toByte()) pixels[at + face] = light
            }
        }
    }

    /** How deep the ground lies at ([x], [z]) of the world, 0..1. */
    fun at(x: Double, z: Double): Float {
        val i = floor((x - west) * du * SIZE).toInt()
        val k = floor((z - rear) * dv * SIZE).toInt()
        return if (i !in 0 until SIZE || k !in 0 until SIZE) 0f else (pixels[4 * (k * SIZE + i)].toInt() and 255) / 255f
    }

    companion object {
        /** How much lower the ground of a plot lies at a place than round it, about −1.3..1.3: one lie for the puddles, and for the ruts and channels that lead to them ([GroundMap]). */
        fun hollow(x: Double, z: Double) =
            PlanMask.lumps(x * 0.33 + 7, 0.5, z * 0.33 + 3) + 0.30 * PlanMask.lumps(x * 0.83 + 19, 4.5, z * 0.83 + 11) + 0.05 * PlanMask.lumps(x * 2.1 + 31, 9.5, z * 2.1 + 23)

        /**
         * The same for the puddles of the [rain]-th rain (OWNER, 1422: "aby kałuże generowały się losowo za każdym razem"): the
         * ground is trodden and washed between two rains, so its large hollows lie elsewhere each time. The first is the plain one.
         */
        fun hollow(x: Double, z: Double, rain: Int): Double {
            if (rain == 0) return hollow(x, z)
            val a = 17.3 * (rain % 97); val b = 9.1 * (rain / 97 % 97)
            return 0.30 * hollow(x, z) + PlanMask.lumps(x * 0.36 + a, 2.5 + b, z * 0.36 - a) + 0.34 * PlanMask.lumps(x * 0.9 - b, 6.5 + a, z * 0.9 + a)
        }

        const val SIZE = 256
        /** What of the lawn, and of the drive and a paved terrace, is under water when it rains long. */
        const val LAWN = 0.075
        const val HARD = 0.12
        /** The heights' whole byte, metres. */
        const val TALL = 16.0
        private const val BLUR = 5
        private const val CLEAR = 3.0
        private const val GRASS: Byte = 1
        private const val LANE: Byte = 2
        private const val TERRACE: Byte = 3
    }
}
