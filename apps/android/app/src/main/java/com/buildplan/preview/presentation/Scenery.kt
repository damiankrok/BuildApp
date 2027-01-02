package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * v3.57.0 (OWNER: "zrób 2" — the model on its base, with trees and little people): the scenery round the house. A
 * round base of lawn like a model's on a table, a path of stepping slabs to the entrance, the first trees and bushes,
 * a resident walking the terrace, a dog running round the house and a cat by the door — the little people in the
 * "big head, small body" manner the owner asked for.
 *
 * PRESENTATION SUPPORT, NOT MODEL. It is derived in the viewer from what the scene already states (its bounds, its
 * terraces, the door that stands at the paving), has no object id, answers no pick, is not in the bundle and says
 * nothing about the plot: there is no terrain, no boundary, no real tree. It is the same on every load (no
 * randomness) and for every house (no rule names one).
 *
 * Pure arithmetic and plain arrays, free of Android and Filament: the meshes, where each thing stands and how it
 * moves are unit tests; the renderer only uploads and places them.
 */

/** What a piece of scenery is painted as; a look gives each tone its colour ([SceneryPalette]). */
enum class SceneryTone { GRASS, SOIL, MOSS, GRANITE, SLATE, SHALE, PATH, TRUNK, LEAF, LEAF_LIGHT, SKIN, HAIR, SHIRT, TROUSERS, DOG, CAT, SHELL, DARK }

/** Triangles of one tone, in the item's own frame: 9 floats a triangle, and a unit normal per vertex. */
class SceneryMesh(val tone: SceneryTone, val positions: FloatArray, val normals: FloatArray) {
    val triangleCount: Int get() = positions.size / 9

    /** A tangent quaternion per vertex. Worked out where the mesh is first needed, which [Garden.build] does off the main thread. */
    internal val tangents: FloatArray by lazy {
        FloatArray(normals.size / 3 * 4).also { out ->
            for (v in 0 until normals.size / 3) {
                val n = com.buildplan.preview.math.Vec3(normals[v * 3].toDouble(), normals[v * 3 + 1].toDouble(), normals[v * 3 + 2].toDouble())
                com.buildplan.preview.scene.TangentFrames.fromNormal(n).copyInto(out, v * 4)
            }
        }
    }
}

/** [TREE] and [BUSH] stand for the tall and the low plants of [Scenery.planting], which `render.PlantLayer` draws; no item is one. */
enum class SceneryKind { BASE, CLIFF, PATH, TREE, BUSH, RESIDENT, DOG, CAT, MOWER, DOCK }

/** How an item stands or moves; every motion is a function of the house's own clock. */
sealed interface SceneryMotion {
    /** Standing at ([x], [y], [z]), facing [yawDeg] (0 faces +z). */
    data class Still(val x: Double, val y: Double, val z: Double, val yawDeg: Double = 0.0) : SceneryMotion

    /** Walking to and fro between two points at [speed] m/s, pausing [pauseMs] at each end to turn round. */
    data class Walk(val ax: Double, val az: Double, val bx: Double, val bz: Double, val y: Double, val speed: Double, val pauseMs: Long) : SceneryMotion

    /** Running round an ellipse about ([cx], [cz]) at about [speed] m/s. */
    data class Loop(val cx: Double, val cz: Double, val rx: Double, val rz: Double, val y: Double, val speed: Double) : SceneryMotion

    /** Sitting at a place, breathing: a slow rise and fall of a few per cent. */
    data class Sit(val x: Double, val y: Double, val z: Double, val yawDeg: Double) : SceneryMotion

    /** The mower on its round, or its [station] (1433). */
    class Mow internal constructor(internal val way: MowerWay, val y: Double, val station: Boolean) : SceneryMotion
}

class SceneryItem(val kind: SceneryKind, val meshes: List<SceneryMesh>, val motion: SceneryMotion) {
    val moves: Boolean get() = motion !is SceneryMotion.Still
}

/** Where an item is at a moment: its place, its facing, its lean and its lift off the ground, and a breath. */
data class SceneryPlacement(val x: Double, val y: Double, val z: Double, val yawDeg: Double, val leanDeg: Double = 0.0, val breathe: Double = 1.0, /** About its own way forward, its right side up. */ val rollDeg: Double = 0.0) {
    /** The same standing on [ground] as that lies: nose and side go up and down with it. */
    internal fun leaning(ground: Terrain): SceneryPlacement {
        val a = Math.toRadians(yawDeg); val sx = ground.slopeX(x, z); val sz = ground.slopeZ(x, z)
        return copy(leanDeg = -Math.toDegrees(kotlin.math.atan(sx * sin(a) + sz * cos(a))), rollDeg = Math.toDegrees(kotlin.math.atan(sx * cos(a) - sz * sin(a))))
    }
}

class Scenery(
    val items: List<SceneryItem>,
    /** The base: its centre and radius in plan, and the height of the lawn. */
    val centreX: Double,
    val centreZ: Double,
    val radius: Double,
    val groundY: Double,
    val path: PathAxis? = null,
) {
    /** How the ground lies, for everything that stands on it. */
    internal var terrain: Terrain = Terrain.NONE
        private set

    /** What mows this lawn; null for a scenery put together by hand. */
    internal val mower: MowerWay? get() = items.firstNotNullOfOrNull { (it.motion as? SceneryMotion.Mow)?.way }

    /** The plot all this stands on, or null for a scenery put together by hand. */
    internal var plot: Plot? = null
        private set

    /** What grows here until the owner plants a garden of their own. Drawn by `render.PlantLayer`, apart from the lawn. */
    internal var planting = PlantBed()
        private set

    companion object {
        /** How far beyond the house's corners the dog's run lies, and how much lawn lies beyond that. */
        const val RUN_CLEAR_M = 1.2
        const val LAWN_BEYOND_M = 4.2

        /** The base's thickness: where the island's rock counts its depth from. */
        const val BASE_THICK_M = 0.55

        const val PATH_WIDTH_M = 1.1
        const val TREES = 7
        const val BUSHES = 5

        /**
         * The scenery of [scene], or null for a scene with nothing standing. Everything is placed from the scene's
         * own facts: the house's box, its terraces (where the resident walks: the largest laid with boards, else the
         * largest), and the door with a leaf that stands at a paved terrace (where the path arrives and the cat sits).
         */
        fun of(scene: ModelScene): Scenery? = of(scene, FenceLine(scene).preset())

        internal fun of(scene: ModelScene, plot: Plot): Scenery? {
            val b = scene.bounds
            if (b.isEmpty || scene.objects.none { it.hasGeometry }) return null
            val groundY = Plot.grade(scene)
            val site = scene.site
            val cx = (site.min.x + site.max.x) / 2.0
            val cz = (site.min.z + site.max.z) / 2.0
            // An edited house may have grown to one side: how far its middle has moved on its plot.
            val offX = (b.min.x + b.max.x) / 2.0 - cx
            val offZ = (b.min.z + b.max.z) / 2.0 - cz
            // the dog's run: the ellipse through the corners of the house's box (√2 times its half-sizes), and clear of it
            val runX = (b.max.x - b.min.x) / 2.0 * sqrt(2.0) + RUN_CLEAR_M
            val runZ = (b.max.z - b.min.z) / 2.0 * sqrt(2.0) + RUN_CLEAR_M
            val radius = max(max(plot.west, plot.east), max(plot.rear, plot.front))
            val driveway = Plot.driveway(scene, plot)
            // To the far edge of an irregular plot, so a pocket the house hides gets its trees too.
            fun edge(theta: Double) = plot.farReach(0.0, 0.0, cos(theta), sin(theta))
            val items = ArrayList<SceneryItem>()
            val terrain = Terrain.of(scene, plot)
            val base = SceneryShapes.base(Brow.of(plot), terrain, cx, cz)
            items.add(SceneryItem(SceneryKind.BASE, base, SceneryMotion.Still(cx, groundY, cz)))
            // The rock is a mesh of its own, made off this thread and drawn by `render.IslandRock`; the item says where it stands.
            items.add(SceneryItem(SceneryKind.CLIFF, emptyList(), SceneryMotion.Still(cx, groundY, cz)))

            val way = MowerWay()
            items.add(SceneryItem(SceneryKind.DOCK, SceneryShapes.dock(), SceneryMotion.Mow(way, groundY, station = true)))
            items.add(SceneryItem(SceneryKind.MOWER, SceneryShapes.mower(), SceneryMotion.Mow(way, groundY, station = false)))

            val terraces = scene.objects.filter { it.kind == "terrace" && it.hasGeometry && !it.bounds.isEmpty }
            fun area(o: SceneObject) = (o.bounds.max.x - o.bounds.min.x) * (o.bounds.max.z - o.bounds.min.z)

            // the path: from the door that stands at a paved terrace, straight out to the rim
            val entrance = entrance(scene)
            var pathAxis: PathAxis? = null
            if (entrance != null) {
                val (terrace, door) = entrance
                val axis = FenceWays.of(scene, plot).footpath
                if (axis != null) {
                    pathAxis = axis
                    items.add(SceneryItem(SceneryKind.PATH, SceneryShapes.path(axis).map { SceneryShapes.bent(it, axis, terrain) }, SceneryMotion.Still(axis.startX, groundY, axis.startZ, axis.yawDeg)))
                    // the cat sits on the paving a step beside the door, looking out
                    val tb = terrace.bounds
                    val cat = Triple(
                        ((door.bounds.min.x + door.bounds.max.x) / 2.0 + axis.acrossX * 0.9).coerceIn(min(tb.min.x + 0.25, tb.max.x), max(tb.max.x - 0.25, tb.min.x)),
                        tb.max.y,
                        ((door.bounds.min.z + door.bounds.max.z) / 2.0 + axis.acrossZ * 0.9).coerceIn(min(tb.min.z + 0.25, tb.max.z), max(tb.max.z - 0.25, tb.min.z)),
                    )
                    items.add(SceneryItem(SceneryKind.CAT, SceneryShapes.cat(), SceneryMotion.Sit(cat.first, cat.second, cat.third, axis.yawDeg)))
                }
            }

            // the resident: to and fro along the middle of the terrace laid with boards (else the largest terrace)
            val walked = terraces.filter { finishOf(scene, it) == "DECK_BOARDS" }.maxByOrNull { area(it) } ?: terraces.filter { it !== entrance?.first }.maxByOrNull { area(it) }
            if (walked != null) {
                val t = walked.bounds
                val alongX = t.max.x - t.min.x >= t.max.z - t.min.z
                val inset = 0.7
                val (ax, az, bx, bz) = if (alongX) {
                    listOf(t.min.x + inset, (t.min.z + t.max.z) / 2.0, t.max.x - inset, (t.min.z + t.max.z) / 2.0)
                } else {
                    listOf((t.min.x + t.max.x) / 2.0, t.min.z + inset, (t.min.x + t.max.x) / 2.0, t.max.z - inset)
                }
                if (hypot(bx - ax, bz - az) >= 1.0) {
                    items.add(SceneryItem(SceneryKind.RESIDENT, SceneryShapes.resident(), SceneryMotion.Walk(ax, az, bx, bz, t.max.y, speed = 0.55, pauseMs = 2_200L)))
                }
            }

            // the dog: round the house on the lawn
            val dogMotion = if (if (plot.round || plot.irregular) (0..31).all {
                    val t = it * PI/16
                    plot.inside(offX + runX*cos(t), offZ + runZ*sin(t), if (plot.round) 0.65 else 0.80)
                } else min(plot.west+offX,plot.east-offX) >= runX+0.80 &&
                min(plot.rear+offZ,plot.front-offZ) >= runZ+0.80) {
                SceneryMotion.Loop(cx + offX, cz + offZ, runX, runZ, groundY, speed = 1.7)
            } else {
                // Pick the widest remaining strip of lawn. Never walk through a fence or a wall.
                fun span(i: Int) = min(3.0,if (i<2) b.size.z*0.35 else b.size.x*0.35)
                // Between two cuts the strip is as wide as its nearest piece.
                val fence = List(4) { plot.nearest(intArrayOf(2, 0, 3, 1)[it], -span(it)-0.8, span(it)+0.8) }
                val walls = listOf(cx - b.min.x, b.max.x - cx, cz - b.min.z, b.max.z - cz)
                val room = fence.mapIndexed { i, d -> d - walls[i] }
                val i = room.indices.maxBy { room[it] }
                val side = (if (i%2 == 0) -1 else 1) * (fence[i] - min(1.7, room[i]*0.55))
                val span = span(i)
                when {
                    room[i] < 1.5 || span < 0.5 -> null
                    plot.round && listOf(-span, span).any { d ->
                        if (i < 2) !plot.insideOval(side, d, 0.65) else !plot.insideOval(d, side, 0.65)
                    } -> null
                    i < 2 -> SceneryMotion.Walk(cx+side,cz-span,cx+side,cz+span,groundY,1.35,750L)
                    else -> SceneryMotion.Walk(cx-span,cz+side,cx+span,cz+side,groundY,1.35,750L)
                }
            }
            if (dogMotion != null) items.add(SceneryItem(SceneryKind.DOG,SceneryShapes.dog(),dogMotion))

            // trees and bushes: beyond the dog's run, clear of the path and of one another, by the golden angle
            val placed = ArrayList<Pair<Double, Double>>()
            // Planted round the house as it was delivered: an edit moves no tree but one in its way (`Garden.build`).
            val ringX = (site.max.x - site.min.x) / 2.0 * sqrt(2.0) + RUN_CLEAR_M
            val ringZ = (site.max.z - site.min.z) / 2.0 * sqrt(2.0) + RUN_CLEAR_M
            fun runRadius(theta: Double): Double = 1.0 / sqrt((cos(theta) / ringX).let { it * it } + (sin(theta) / ringZ).let { it * it })
            // On a slanting side the wicket swings over lawn the path does not cover, and what is far from the edge as seen
            // from the house may stand close to it.
            val slanting = !plot.round && !plot.square
            val swing = FenceWays.of(scene, plot).wicket?.takeIf { slanting }?.let { (it.a + it.b) * 0.5 }
            fun free(x: Double, z: Double, clear: Double): Boolean =
                (swing == null || hypot(swing.x + cx - x, swing.z + cz - z) > 2.6) && plot.inside(x-cx, z-cz, max(clear*0.5, if (slanting) 1.05 else 0.0)) &&
                (driveway?.distanceTo(x, z) ?: 99.0) > 3.4 && placed.none { hypot(it.first - x, it.second - z) < clear } && (pathAxis?.distanceTo(x, z) ?: Double.MAX_VALUE) > PATH_WIDTH_M / 2.0 + 1.3
            val planting = ArrayList<Plant>()
            var k = 0
            var trees = 0
            while (trees < TREES && k < 60) {
                val theta = Math.toRadians(k * 137.50776)
                val u = hash01(k * 3 + 1)
                val inner = runRadius(theta) + 1.6
                val outer = edge(theta) - 1.5
                k++
                if (outer <= inner) continue
                // towards the rim rather than the house: a tree in front of a wall hides what the model is for
                val r = inner + (outer - inner) * (0.55 + 0.45 * u)
                val x = cx + r * cos(theta)
                val z = cz + r * sin(theta)
                if (!free(x, z, 3.0)) continue
                placed.add(x to z)
                // Counted in metres from the centre, as the plants the owner puts in are.
                planting += Plant(if (hash01(k * 11 + 5) < 0.3) PlantKind.CONIFER else PlantKind.LEAFY, x - cx, z - cz,
                    0.75 + 0.4 * hash01(k * 7 + 2), (hash01(k * 29 + 7) * 360).toInt().toDouble(), k)
                trees++
            }
            var bushes = 0
            while (bushes < BUSHES && k < 140) {
                val theta = Math.toRadians(k * 137.50776 + 40.0)
                val r = edge(theta) - 0.9 - 1.2 * hash01(k * 5 + 3)
                val x = cx + r * cos(theta)
                val z = cz + r * sin(theta)
                k++
                if (r <= runRadius(theta) + 0.8 || !free(x, z, 1.6)) continue
                placed.add(x to z)
                planting += Plant(PlantKind.SHRUB, x - cx, z - cz, 0.8 + 0.4 * hash01(k * 19), (hash01(k * 31 + 7) * 360).toInt().toDouble(), k)
                bushes++
            }
            return Scenery(items, cx, cz, radius, groundY, pathAxis).also { it.plot = plot; it.terrain = terrain; it.planting = PlantBed(planting) }
        }

        /** What a terrace is laid with: its covering's finish when it has one, else its own. */
        private fun finishOf(scene: ModelScene, o: SceneObject): String? {
            fun finish(part: GeometryPart?) = o.parts.filter { part == null || it.part == part }.firstNotNullOfOrNull { p -> p.materialId?.let { scene.materials[it] }?.finishClass }
            return finish(GeometryPart.TERRACE_COVER) ?: finish(null)
        }

        /** The paved terrace with the front door, and the door. */
        private fun entrance(scene: ModelScene): Pair<SceneObject, SceneObject>? =
            scene.objects.filter { it.kind == "terrace" && it.hasGeometry && !it.bounds.isEmpty && finishOf(scene, it) == "PAVING" }
                .sortedBy { it.id }.firstNotNullOfOrNull { t -> entranceAt(scene, t)?.let { t to it } }

        /** Where the garden path leaves the house and which way, whatever the plot. */
        internal fun approach(scene: ModelScene, radius: Double): PathAxis? {
            val b = scene.bounds
            return entrance(scene)?.let { (t, d) ->
                // What stands on the ground, by its own solids: a frame round the whole front stands on its two legs alone.
                val ground by lazy(LazyThreadSafetyMode.NONE) { Footprint.of(scene, Plot.grade(scene), paving = false) }
                PathAxis.from(b, t.bounds, d.bounds, scene.site.center.x, scene.site.center.z, radius) { x, z -> ground.distance(x, z) }
            }
        }

        /** The door with a leaf and a handle standing at [terrace] (its box within 0.4 m of the terrace's in plan); the lowest id of several. */
        private fun entranceAt(scene: ModelScene, terrace: SceneObject): SceneObject? {
            val t = terrace.bounds
            return scene.objects.filter { o ->
                o.kind == "door" && o.parts.any { it.part == GeometryPart.DOOR_LEAF } && o.parts.any { it.part == GeometryPart.DOOR_HANDLE } &&
                    o.bounds.min.x <= t.max.x + 0.4 && o.bounds.max.x >= t.min.x - 0.4 && o.bounds.min.z <= t.max.z + 0.4 && o.bounds.max.z >= t.min.z - 0.4 &&
                    abs(o.bounds.min.y - t.max.y) < 0.5
            }.minByOrNull { it.id }
        }

        /** A number in [0, 1) from an index: the same on every run. */
        fun hash01(i: Int): Double {
            var h = i * 374761393 + 668265263
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return (h and 0x7fffffff) / 2147483648.0
        }

        /** Where [item] is at [clockMs] of the house's clock. */
        fun placementAt(item: SceneryItem, clockMs: Long): SceneryPlacement = when (val m = item.motion) {
            is SceneryMotion.Still -> SceneryPlacement(m.x, m.y, m.z, m.yawDeg)
            is SceneryMotion.Mow -> m.way.route.let { r ->
                // Under the lawn until the lawn is known.
                if (r == null) SceneryPlacement(0.0, m.y - 40, 0.0, 0.0) else if (m.station) r.dock.copy(y = m.y) else r.at(clockMs, m.y)
            }
            is SceneryMotion.Sit -> SceneryPlacement(m.x, m.y, m.z, m.yawDeg, breathe = 1.0 + 0.025 * sin(2.0 * PI * clockMs / 3_200.0))
            is SceneryMotion.Walk -> {
                val length = hypot(m.bx - m.ax, m.bz - m.az)
                val walkMs = (length / m.speed * 1000.0).toLong().coerceAtLeast(1L)
                val leg = walkMs + m.pauseMs
                val n = clockMs / leg
                val into = clockMs % leg
                val forward = n % 2L == 0L
                val (fx, fz, tx, tz) = if (forward) listOf(m.ax, m.az, m.bx, m.bz) else listOf(m.bx, m.bz, m.ax, m.az)
                val heading = Math.toDegrees(atan2(tx - fx, tz - fz))
                if (into < walkMs) {
                    val u = into.toDouble() / walkMs
                    // two little steps a second: the walk of a toy
                    val hop = 0.05 * abs(sin(2.0 * PI * into / 1000.0))
                    SceneryPlacement(fx + (tx - fx) * u, m.y + hop, fz + (tz - fz) * u, heading)
                } else {
                    val u = (into - walkMs).toDouble() / m.pauseMs
                    val turn = u * u * (3.0 - 2.0 * u)
                    SceneryPlacement(tx, m.y, tz, heading + 180.0 * turn)
                }
            }
            is SceneryMotion.Loop -> {
                val perimeter = 2.0 * PI * sqrt((m.rx * m.rx + m.rz * m.rz) / 2.0)
                val theta = 2.0 * PI * (clockMs / 1000.0) * m.speed / perimeter
                val dx = -m.rx * sin(theta)
                val dz = m.rz * cos(theta)
                val hop = 0.07 * abs(sin(2.0 * PI * clockMs / 380.0))
                SceneryPlacement(m.cx + m.rx * cos(theta), m.y + hop, m.cz + m.rz * sin(theta), Math.toDegrees(atan2(dx, dz)))
            }
        }

        /**
         * [p] as a column-major 4×4, grown by [appear] (0 nothing, 1 full size): turned to its facing, leant about
         * its foot, breathed, then put in its place.
         */
        fun matrix(p: SceneryPlacement, appear: Double = 1.0): FloatArray {
            val yaw = Math.toRadians(p.yawDeg)
            val lean = Math.toRadians(p.leanDeg)
            val cy = cos(yaw); val sy = sin(yaw)
            val cl = cos(lean); val sl = sin(lean)
            val s = appear
            val sv = appear * p.breathe
            val cr = cos(Math.toRadians(p.rollDeg)); val sr = sin(Math.toRadians(p.rollDeg))
            // R = Ry(yaw) · Rx(lean) · Rz(roll); columns scaled (x and z by s, y by sv)
            return floatArrayOf(
                ((cy * cr + sy * sr * sl) * s).toFloat(), (sr * cl * s).toFloat(), ((cy * sr * sl - sy * cr) * s).toFloat(), 0f,
                ((sy * cr * sl - cy * sr) * sv).toFloat(), (cr * cl * sv).toFloat(), ((sy * sr + cy * cr * sl) * sv).toFloat(), 0f,
                (sy * cl * s).toFloat(), (-sl * s).toFloat(), (cy * cl * s).toFloat(), 0f,
                p.x.toFloat(), p.y.toFloat(), p.z.toFloat(), 1f,
            )
        }
    }
}

/**
 * The line of a way in plan: straight out from the house to just inside the rim, or, where the opening it leads to lies
 * elsewhere, along [bends] (x, z after x, z in the world, from the start to the end).
 */
class PathAxis(val startX: Double, val startZ: Double, val dirX: Double, val dirZ: Double, val length: Double, private val bends: DoubleArray? = null) {
    internal val turns: DoubleArray? get() = bends
    /** Facing along the path as it begins: the item's +z. */
    val yawDeg: Double get() = Math.toDegrees(atan2(dirX, dirZ))
    val acrossX: Double get() = dirZ
    val acrossZ: Double get() = -dirX
    val bent: Boolean get() = bends != null

    /** How far ([x], [z]) is from the path's centre line (from its ends beyond them). */
    fun distanceTo(x: Double, z: Double): Double {
        val b = bends
        if (b == null) {
            val t = ((x - startX) * dirX + (z - startZ) * dirZ).coerceIn(0.0, length)
            return hypot(x - (startX + dirX * t), z - (startZ + dirZ * t))
        }
        var near = Double.MAX_VALUE
        for (i in 0 until b.size - 3 step 2) {
            val ex = b[i + 2] - b[i]; val ez = b[i + 3] - b[i + 1]; val px = x - b[i]; val pz = z - b[i + 1]
            val t = ((px * ex + pz * ez) / (ex * ex + ez * ez).coerceAtLeast(1e-12)).coerceIn(0.0, 1.0)
            val dx = px - ex * t; val dz = pz - ez * t
            near = min(near, dx * dx + dz * dz)
        }
        return sqrt(near)
    }

    /**
     * Where ([x], [z]) lies by the path: how far along it, less than nothing before its beginning and more than its [length]
     * past its end, and how far aside, as [at] counts. The way bends as the gate and the garage lie to each other: whatever
     * is laid out by it asks here and never along a straight line (OWNER, 1435).
     */
    internal inline fun <T> locate(x: Double, z: Double, found: (along: Double, aside: Double) -> T): T {
        val b = turns
        if (b == null) return found((x - startX) * dirX + (z - startZ) * dirZ, (x - startX) * acrossX + (z - startZ) * acrossZ)
        var near = Double.MAX_VALUE; var along = 0.0; var aside = 0.0; var run = 0.0
        val last = b.size - 4
        for (i in 0..last step 2) {
            val ex = b[i + 2] - b[i]; val ez = b[i + 3] - b[i + 1]; val l = hypot(ex, ez).coerceAtLeast(1e-9)
            val px = x - b[i]; val pz = z - b[i + 1]
            val u = (px * ex + pz * ez) / l; val v = (px * ez - pz * ex) / l
            val t = u.coerceIn(0.0, l); val off = hypot(u - t, v)
            if (off < near) {
                near = off
                val beyond = i == 0 && u < 0 || i == last && u > l
                along = run + if (beyond) u else t
                aside = if (beyond) v else if (v < 0) -off else off
            }
            run += l
        }
        return found(along, aside)
    }

    /** The place [along] metres down the path and [aside] metres across it, in plan. */
    internal fun at(along: Double, aside: Double = 0.0): Vec3 {
        val (x, z, dx, dz) = station(along)
        return Vec3(x + dz * aside, 0.0, z - dx * aside)
    }

    /** Which way the path runs there. */
    internal fun way(along: Double) = station(along).let { Vec3(it[2], 0.0, it[3]) }

    private fun station(along: Double): DoubleArray {
        val b = bends ?: return doubleArrayOf(startX + dirX * along, startZ + dirZ * along, dirX, dirZ)
        var left = along
        fun way(i: Int): Vec3? = if (i < 0 || i > b.size - 4) null else Vec3(b[i + 2] - b[i], 0.0, b[i + 3] - b[i + 1]).normalized()
        for (i in 0 until b.size - 3 step 2) {
            val l = hypot(b[i + 2] - b[i], b[i + 3] - b[i + 1])
            if (left > l && i != b.size - 4) { left -= l; continue }
            val v = way(i)!!
            // Turning evenly from one short straight to the next: what is laid across the way has no gaps at the bends.
            val near = min(BEND, l / 2)
            val from = way(i - 2)?.takeIf { left < near }; val to = way(i + 2)?.takeIf { left > l - near }
            val d = if (from != null) ((from + v) * 0.5).let { m -> m + (v - m) * (left.coerceAtLeast(0.0) / near) }.normalized()
                else if (to != null) ((to + v) * 0.5).let { m -> m + (v - m) * ((l - left).coerceAtLeast(0.0) / near) }.normalized() else v
            return doubleArrayOf(b[i] + v.x * left, b[i + 1] + v.z * left, d.x, d.z)
        }
        error("a path has two ends")
    }

    companion object {
        private const val BEND = 0.125

        /** Along [line], in the world. */
        internal fun along(line: List<Vec3>): PathAxis {
            val p = line.filterIndexed { i, q -> i == 0 || (q - line[i - 1]).length > 1e-6 }
            val d = (p[1] - p[0]).normalized()
            return PathAxis(p[0].x, p[0].z, d.x, d.z, WayOut.length(p), DoubleArray(p.size * 2) { if (it % 2 == 0) p[it / 2].x else p[it / 2].z })
        }

        /**
         * Out of the house through [door] across [terrace]: along the plan axis on which the terrace lies at the
         * house's edge ([house] is the whole scene's box) — the axis the door faces along when the terrace lies at
         * an edge on it — starting at the terrace's outer edge opposite the door's middle and ending 0.4 m inside
         * the base's rim. Where another part of the house reaches further out than the terrace, the way is still straight
         * ahead as long as nothing stands in it; [room]: how far the nearest thing that stands is from a place (OWNER, 1442: a
         * frame drawn out at one side sent the path round the other). Null when the terrace lies at no edge or nothing is left.
         */
        fun from(house: Bounds, terrace: Bounds, door: Bounds, cx: Double, cz: Double, radius: Double, room: ((Double, Double) -> Double)? = null): PathAxis? {
            val doorX = (door.min.x + door.max.x) / 2.0
            val doorZ = (door.min.z + door.max.z) / 2.0
            fun edges(of: Bounds) = listOf(
                Triple(abs(terrace.min.z - of.min.z), 0.0 to -1.0, doorX to terrace.min.z),
                Triple(abs(terrace.max.z - of.max.z), 0.0 to 1.0, doorX to terrace.max.z),
                Triple(abs(terrace.min.x - of.min.x), -1.0 to 0.0, terrace.min.x to doorZ),
                Triple(abs(terrace.max.x - of.max.x), 1.0 to 0.0, terrace.max.x to doorZ),
            ).filter { it.first <= 0.3 }
            // the way the door faces first: a door is thin along its own normal. A terrace that reaches two of the
            // house's edges (a corner) is left through the door, not round the side by a few millimetres' difference
            val doorFacesX = door.max.x - door.min.x < door.max.z - door.min.z
            val atEdge = edges(house)
            fun ahead(of: List<Triple<Double, Pair<Double, Double>, Pair<Double, Double>>>) = of.filter { (it.second.first != 0.0) == doorFacesX }.minByOrNull { it.first }
            val (_, dir, start) = ahead(atEdge) ?: room?.let { straight(house, terrace, door, doorFacesX, it) }
                ?: atEdge.minByOrNull { it.first } ?: return null
            // to the rim along the direction: |start + dir·t − centre| = radius − 0.4
            val ox = start.first - cx
            val oz = start.second - cz
            val reach = radius - 0.4
            val along = ox * dir.first + oz * dir.second
            val disc = along * along - (ox * ox + oz * oz - reach * reach)
            if (disc <= 0.0) return null
            val length = -along + sqrt(disc)
            return if (length < 1.0) null else PathAxis(start.first, start.second, dir.first, dir.second, length)
        }

        /** The way the door faces, over the side on which the terrace lies before it; null where something stands in the way. */
        private fun straight(house: Bounds, terrace: Bounds, door: Bounds, alongX: Boolean, room: (Double, Double) -> Double): Triple<Double, Pair<Double, Double>, Pair<Double, Double>>? {
            fun lo(b: Bounds, x: Boolean) = if (x) b.min.x else b.min.z
            fun hi(b: Bounds, x: Boolean) = if (x) b.max.x else b.max.z
            val before = hi(terrace, alongX) - hi(door, alongX)
            val behind = lo(door, alongX) - lo(terrace, alongX)
            if (max(before, behind) <= 0.0) return null
            val forward = before >= behind
            val edge = if (forward) hi(terrace, alongX) else lo(terrace, alongX)
            val middle = (lo(door, !alongX) + hi(door, !alongX)) / 2.0
            val out = if (forward) 1.0 else -1.0
            val end = if (forward) hi(house, alongX) - edge else edge - lo(house, alongX)
            // The wall the door is in is near, and not in the way.
            var gone = max(0.0, Scenery.PATH_WIDTH_M / 2.0 + 0.2 - max(before, behind))
            while (gone <= end) {
                val at = edge + out * gone
                if ((if (alongX) room(at, middle) else room(middle, at)) < Scenery.PATH_WIDTH_M / 2.0) return null
                gone += 0.1
            }
            return Triple(0.0, if (alongX) out to 0.0 else 0.0 to out, if (alongX) edge to middle else middle to edge)
        }
    }
}

/**
 * The shapes, each in its own frame: its foot at the origin, up +y, facing +z. Low-poly and round — a toy's shapes:
 * the resident is half head. The plants are in [PlantShapes].
 */
object SceneryShapes {
    /** A mesh under construction: triangles with a normal per vertex, each wound to face the way its normals point. */
    class Builder(private val tone: SceneryTone) {
        private val p = ArrayList<Float>()
        private val n = ArrayList<Float>()

        fun tri(a: DoubleArray, b: DoubleArray, c: DoubleArray, na: DoubleArray, nb: DoubleArray, nc: DoubleArray) {
            // the face looks the way its normals do: (b − a) × (c − a) · n > 0
            val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
            val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
            val gx = uy * vz - uz * vy; val gy = uz * vx - ux * vz; val gz = ux * vy - uy * vx
            if (gx * gx + gy * gy + gz * gz < 1e-16) return
            val facing = gx * (na[0] + nb[0] + nc[0]) + gy * (na[1] + nb[1] + nc[1]) + gz * (na[2] + nb[2] + nc[2])
            val order = if (facing >= 0) listOf(a to na, b to nb, c to nc) else listOf(a to na, c to nc, b to nb)
            for ((v, vn) in order) {
                p.add(v[0].toFloat()); p.add(v[1].toFloat()); p.add(v[2].toFloat())
                val l = sqrt(vn[0] * vn[0] + vn[1] * vn[1] + vn[2] * vn[2]).let { if (it < 1e-12) 1.0 else it }
                n.add((vn[0] / l).toFloat()); n.add((vn[1] / l).toFloat()); n.add((vn[2] / l).toFloat())
            }
        }

        private fun quad(a: DoubleArray, b: DoubleArray, c: DoubleArray, d: DoubleArray, na: DoubleArray, nb: DoubleArray, nc: DoubleArray, nd: DoubleArray) {
            tri(a, b, c, na, nb, nc)
            tri(a, c, d, na, nc, nd)
        }

        /** An ellipsoid about ([cx], [cy], [cz]): smooth, [lon] round and [lat] high. */
        fun ball(cx: Double, cy: Double, cz: Double, rx: Double, ry: Double = rx, rz: Double = rx, lon: Int = 10, lat: Int = 6): Builder {
            fun at(i: Int, j: Int): Pair<DoubleArray, DoubleArray> {
                val phi = -PI / 2.0 + PI * j / lat
                val th = 2.0 * PI * i / lon
                val ux = cos(phi) * cos(th); val uy = sin(phi); val uz = cos(phi) * sin(th)
                return doubleArrayOf(cx + rx * ux, cy + ry * uy, cz + rz * uz) to doubleArrayOf(ux / rx, uy / ry, uz / rz)
            }
            for (j in 0 until lat) for (i in 0 until lon) {
                val (a, na) = at(i, j); val (b, nb) = at(i + 1, j); val (c, nc) = at(i + 1, j + 1); val (d, nd) = at(i, j + 1)
                quad(a, b, c, d, na, nb, nc, nd)
            }
            return this
        }

        /** A round post from [y0] to [y1] about ([cx], [cz]), [r0] at the foot and [r1] at the top (0: a cone), capped. */
        fun post(cx: Double, cz: Double, y0: Double, y1: Double, r0: Double, r1: Double = r0, sides: Int = 8): Builder {
            val slope = (r0 - r1) / (y1 - y0)
            for (i in 0 until sides) {
                val t0 = 2.0 * PI * i / sides; val t1 = 2.0 * PI * (i + 1) / sides
                val n0 = doubleArrayOf(cos(t0), slope, sin(t0)); val n1 = doubleArrayOf(cos(t1), slope, sin(t1))
                val a = doubleArrayOf(cx + r0 * cos(t0), y0, cz + r0 * sin(t0)); val b = doubleArrayOf(cx + r0 * cos(t1), y0, cz + r0 * sin(t1))
                val c = doubleArrayOf(cx + r1 * cos(t1), y1, cz + r1 * sin(t1)); val d = doubleArrayOf(cx + r1 * cos(t0), y1, cz + r1 * sin(t0))
                quad(a, b, c, d, n0, n1, n1, n0)
                val up = doubleArrayOf(0.0, 1.0, 0.0); val down = doubleArrayOf(0.0, -1.0, 0.0)
                if (r1 > 1e-9) tri(doubleArrayOf(cx, y1, cz), d, c, up, up, up)
                tri(doubleArrayOf(cx, y0, cz), a, b, down, down, down)
            }
            return this
        }

        /**
         * A body laid through [rings] from its tail to its nose, each (z, half its width, bottom, top): round where it
         * turns from one side to the next, the more [square] the higher, closed at both ends, smooth all over.
         */
        fun hull(rings: List<DoubleArray>, square: Double, round: Int = 24): Builder {
            fun at(i: Int, k: Int): DoubleArray {
                val (z, half, low, high) = rings[i]
                val t = 2 * PI * k / round; val c = cos(t); val s = sin(t); val e = 2 / square
                return doubleArrayOf(half * kotlin.math.sign(c) * Math.pow(abs(c), e), (low + high) / 2 + (high - low) / 2 * kotlin.math.sign(s) * Math.pow(abs(s), e), z)
            }
            val n = rings.size
            fun normal(i: Int, k: Int): DoubleArray {
                val a = at(i, k + 1); val b = at(i, k - 1); val c = at(min(n - 1, i + 1), k); val d = at(max(0, i - 1), k)
                val ux = a[0] - b[0]; val uy = a[1] - b[1]; val uz = a[2] - b[2]; val vx = c[0] - d[0]; val vy = c[1] - d[1]; val vz = c[2] - d[2]
                val r = doubleArrayOf(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
                val o = at(i, k); val my = (rings[i][2] + rings[i][3]) / 2
                val out = if (r[0] * o[0] + r[1] * (o[1] - my) < 0) -1.0 else 1.0
                return doubleArrayOf(r[0] * out, r[1] * out, r[2] * out)
            }
            for (i in 0 until n - 1) for (k in 0 until round) quad(at(i, k), at(i, k + 1), at(i + 1, k + 1), at(i + 1, k), normal(i, k), normal(i, k + 1), normal(i + 1, k + 1), normal(i + 1, k))
            for ((i, way) in listOf(0 to -1.0, n - 1 to 1.0)) {
                val m = doubleArrayOf(0.0, (rings[i][2] + rings[i][3]) / 2, rings[i][0]); val f = doubleArrayOf(0.0, 0.0, way)
                for (k in 0 until round) tri(m, at(i, k), at(i, k + 1), f, f, f)
            }
            return this
        }

        /** A wheel that rolls along z, [wide] across, with [treads] bars over its tyre. */
        fun wheel(cx: Double, cy: Double, cz: Double, r: Double, wide: Double, treads: Int): Builder {
            val sides = 20; val h = wide / 2
            fun rim(t: Double, x: Double, q: Double) = doubleArrayOf(cx + x, cy + q * sin(t), cz + q * cos(t))
            for (i in 0 until sides) {
                val a = 2 * PI * i / sides; val b = 2 * PI * (i + 1) / sides
                val na = doubleArrayOf(0.0, sin(a), cos(a)); val nb = doubleArrayOf(0.0, sin(b), cos(b))
                quad(rim(a, -h, r), rim(b, -h, r), rim(b, h, r), rim(a, h, r), na, nb, nb, na)
                for (s in listOf(-1.0, 1.0)) { val side = doubleArrayOf(s, 0.0, 0.0); tri(rim(0.0, s * h, 0.0), rim(a, s * h, r), rim(b, s * h, r), side, side, side) }
            }
            for (i in 0 until treads) {
                val a = 2 * PI * i / treads; val d = PI / treads * 0.42; val up = doubleArrayOf(0.0, sin(a), cos(a)); val q = r + 0.010
                quad(rim(a - d, -h, q), rim(a + d, -h, q), rim(a + d, h, q), rim(a - d, h, q), up, up, up, up)
                for (s in listOf(-1.0, 1.0)) { val f = doubleArrayOf(0.0, s * cos(a), -s * sin(a)); quad(rim(a + s * d, -h, r * 0.98), rim(a + s * d, h, r * 0.98), rim(a + s * d, h, q), rim(a + s * d, -h, q), f, f, f, f) }
            }
            return this
        }

        /** A flat stone over four corners in plan, [high] thick, flat-faced. */
        fun slab(a: DoubleArray, b: DoubleArray, c: DoubleArray, d: DoubleArray, high: Double): Builder {
            val low = listOf(a, b, c, d); val top = low.map { doubleArrayOf(it[0], it[1] + high, it[2]) }
            val up = doubleArrayOf(0.0, 1.0, 0.0); val down = doubleArrayOf(0.0, -1.0, 0.0)
            quad(top[0], top[1], top[2], top[3], up, up, up, up)
            quad(low[0], low[1], low[2], low[3], down, down, down, down)
            val mx = low.sumOf { it[0] } / 4; val mz = low.sumOf { it[2] } / 4
            for (i in 0..3) {
                val p = low[i]; val q = low[(i + 1) % 4]
                val s = if ((q[2] - p[2]) * (p[0] - mx) - (q[0] - p[0]) * (p[2] - mz) > 0) 1.0 else -1.0
                val o = doubleArrayOf((q[2] - p[2]) * s, 0.0, -(q[0] - p[0]) * s)
                quad(p, q, top[(i + 1) % 4], top[i], o, o, o, o)
            }
            return this
        }

        /** A box, flat-faced. */
        fun box(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double): Builder {
            fun face(a: DoubleArray, b: DoubleArray, c: DoubleArray, d: DoubleArray, nx: Double, ny: Double, nz: Double) {
                val nn = doubleArrayOf(nx, ny, nz)
                quad(a, b, c, d, nn, nn, nn, nn)
            }
            fun v(x: Double, y: Double, z: Double) = doubleArrayOf(x, y, z)
            face(v(x0, y1, z0), v(x0, y1, z1), v(x1, y1, z1), v(x1, y1, z0), 0.0, 1.0, 0.0)
            face(v(x0, y0, z0), v(x1, y0, z0), v(x1, y0, z1), v(x0, y0, z1), 0.0, -1.0, 0.0)
            face(v(x0, y0, z0), v(x0, y1, z0), v(x1, y1, z0), v(x1, y0, z0), 0.0, 0.0, -1.0)
            face(v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1), v(x0, y1, z1), 0.0, 0.0, 1.0)
            face(v(x0, y0, z0), v(x0, y0, z1), v(x0, y1, z1), v(x0, y1, z0), -1.0, 0.0, 0.0)
            face(v(x1, y0, z0), v(x1, y1, z0), v(x1, y1, z1), v(x1, y0, z1), 1.0, 0.0, 0.0)
            return this
        }

        fun build(): SceneryMesh = SceneryMesh(tone, p.toFloatArray(), n.toFloatArray())
    }

    private fun mesh(tone: SceneryTone, make: Builder.() -> Unit): SceneryMesh = Builder(tone).apply(make).build()

    /**
     * The base: the lawn to its [Brow] and over it, with tufts leaning out, and under the turf enough soil to close it.
     * What is seen below the turf belongs to the island ([FloatingIsland]). Its top is at the origin's height.
     */
    internal fun base(brow: Brow, terrain: Terrain = Terrain.NONE, cx: Double = 0.0, cz: Double = 0.0): List<SceneryMesh> {
        val n = brow.size
        val net = brow.net.points.map { Vec3(it.x, terrain.at(it.x + cx, it.z + cz), it.z) }
        val lit = brow.net.points.map { terrain.normal(it.x + cx, it.z + cz) }
        fun Vec3.a(y: Double = this.y) = doubleArrayOf(x, y, z)
        val rows = brow.rows.map { row -> row.map { Vec3(it.x, it.y + terrain.at(it.x + cx, it.z + cz), it.z) } }
        val facing = brow.facing.mapIndexed { k, row -> row.mapIndexed { i, f -> brow.rows[k][i].let { terrain.lean(f, it.x + cx, it.z + cz) } } }
        val grass = mesh(SceneryTone.GRASS) {
            for ((a, b, c) in brow.net.faces) tri(net[a].a(), net[b].a(), net[c].a(), lit[a].a(), lit[b].a(), lit[c].a())
            for (k in 1 until brow.rows.size) for (i in 0 until n) {
                val j = (i + 1) % n
                val top = rows[k - 1]; val low = rows[k]; val nt = facing[k - 1]; val nl = facing[k]
                tri(top[i].a(), top[j].a(), low[i].a(), nt[i].a(), nt[j].a(), nl[i].a())
                tri(top[j].a(), low[j].a(), low[i].a(), nt[j].a(), nl[j].a(), nl[i].a())
            }
            // Tufts, seen from outside only, so close that the roll is never seen for itself (1418): on the shoulder short
            // ones that lie outwards and stand up a little, over the fringe long locks that hang, no two of a length.
            for (i in 0 until 2 * n) {
                fun h(q: Int) = Scenery.hash01(i * 97 + q)
                val at = i / 2; val o = brow.out[at]
                val side = Vec3(-o.z, 0.0, o.x)
                val next = (at + 1) % n
                // Bare here and there, thick beside it.
                val thick = 0.5 + 0.5 * PlanMask.lumps(brow.ring[at].x * 0.8, 6.5, brow.ring[at].z * 0.8)
                for (hangs in listOf(false, true)) {
                    if (h(if (hangs) 1 else 2) > 0.45 + 0.60 * thick) continue
                    val shift = (i % 2) * 0.5 + 0.5 * h(if (hangs) 3 else 4)
                    val size = (0.55 + 0.75 * thick) * (0.8 + 0.4 * h(5))
                    val blades = if (hangs) 7 else 6
                    for (q in 0 until blades) {
                        val k = q + if (hangs) 0 else 40
                        val s = (q + h(10 + k)) / blades * 2 - 1
                        val row = if (hangs) 3 + q % 2 else 1 + q % 3
                        val f = (shift + s * 0.34).coerceIn(0.0, 1.0)
                        val foot = rows[row][at] * (1 - f) + rows[row][next] * f - o * 0.012
                        val face = (facing[row][at] * (1 - f) + facing[row][next] * f).normalized()
                        // Longest in the middle of a lock.
                        val long = (if (hangs) 0.24 else 0.105) * size * (1 - 0.45 * s * s) * (0.55 + 0.9 * h(20 + k))
                        val way = if (hangs) o * (0.10 + 0.34 * h(30 + k)) - Vec3.UP else face * 0.55 + o * (0.25 + 0.4 * h(30 + k)) - Vec3.UP * (0.12 * row)
                        val across = side * (((0.0068 + 0.0050 * h(50 + k)) * if (hangs) 1.25 else 1.0) * if ((side dot (brow.ring[next] - brow.ring[at])) < 0) -1.0 else 1.0)
                        val tip = foot + (way + side * (0.75 * (h(60 + k) - 0.5))).normalized() * long
                        // Lit as the turf it grows from, a little as itself, and what hangs lower is in its shade.
                        val shade = (face + side * (0.5 * s) + if (hangs) Vec3.UP * -0.12 else Vec3.UP * 0.25).normalized()
                        tri((foot - across).a(), (foot + across).a(), tip.a(), shade.a(), shade.a(), shade.a())
                    }
                }
            }
        }
        val soil = mesh(SceneryTone.SOIL) {
            val down = doubleArrayOf(0.0, -1.0, 0.0)
            fun Vec3.under() = a(y - SOD_M)
            for ((a, b, c) in brow.net.faces) tri(net[a].under(), net[b].under(), net[c].under(), down, down, down)
            val fringe = rows.last()
            for (i in 0 until n) {
                val j = (i + 1) % n
                tri(fringe[i].a(), fringe[j].a(), net[i].under(), down, down, down)
                tri(fringe[j].a(), net[j].under(), net[i].under(), down, down, down)
            }
        }
        return listOf(grass, soil)
    }

    private const val SOD_M = 0.11

    /** A simple polygon in plan cut into triangles between its own corners, so no seam runs across the lawn. */
    internal fun triangles(ring: List<Vec3>): List<IntArray> {
        val left = ring.indices.toMutableList()
        fun turn(a: Int, b: Int, c: Int) = (ring[b].x-ring[a].x)*(ring[c].z-ring[a].z) - (ring[b].z-ring[a].z)*(ring[c].x-ring[a].x)
        val out = ArrayList<IntArray>(ring.size - 2)
        while (left.size > 3) {
            val i = left.indices.firstOrNull { k ->
                val a = left[(k + left.size - 1) % left.size]; val b = left[k]; val c = left[(k+1) % left.size]
                turn(a, b, c) > 1e-9 && left.none { p ->
                    p != a && p != b && p != c && turn(a, b, p) >= -1e-9 && turn(b, c, p) >= -1e-9 && turn(c, a, p) >= -1e-9
                }
            } ?: left.indices.firstOrNull { k ->
                // Three corners left on one line enclose nothing.
                abs(turn(left[(k + left.size - 1) % left.size], left[k], left[(k+1) % left.size])) <= 1e-9
            } ?: error("the plot's edge crosses itself")
            out += intArrayOf(left[(i + left.size - 1) % left.size], left[i], left[(i+1) % left.size])
            left.removeAt(i)
        }
        out += left.toIntArray()
        return out
    }

    /** The slabs of a way that may bend, in the frame of its start: +z is the way it begins. */
    internal fun path(axis: PathAxis): List<SceneryMesh> = if (!axis.bent) path(axis.length) else listOf(
        mesh(SceneryTone.PATH) {
            val w = Scenery.PATH_WIDTH_M / 2.0
            var s = 0.15
            while (s + 0.55 <= axis.length) {
                val c = axis.at(s + 0.275); val v = axis.way(s + 0.275)
                fun at(along: Double, aside: Double, y: Double): DoubleArray {
                    val x = c.x + v.x * along + v.z * aside - axis.startX; val z = c.z + v.z * along - v.x * aside - axis.startZ
                    return doubleArrayOf(x * axis.acrossX + z * axis.acrossZ, y, x * axis.dirX + z * axis.dirZ)
                }
                slab(at(-0.275, -w, 0.0), at(-0.275, w, 0.0), at(0.275, w, 0.0), at(0.275, -w, 0.0), 0.045)
                s += 0.75
            }
        },
    )

    /** [mesh] of a way in the frame of its start, carried up and down with the ground. */
    internal fun bent(mesh: SceneryMesh, axis: PathAxis, terrain: Terrain): SceneryMesh {
        val p = mesh.positions.copyOf(); val n = mesh.normals.copyOf()
        for (i in p.indices step 3) {
            val x = axis.startX + axis.acrossX * p[i] + axis.dirX * p[i + 2]; val z = axis.startZ + axis.acrossZ * p[i] + axis.dirZ * p[i + 2]
            p[i + 1] += terrain.at(x, z).toFloat()
            val sx = terrain.slopeX(x, z); val sz = terrain.slopeZ(x, z)
            val m = Vec3(n[i] - (sx * axis.acrossX + sz * axis.acrossZ) * n[i + 1], n[i + 1].toDouble(), n[i + 2] - (sx * axis.dirX + sz * axis.dirZ) * n[i + 1]).normalized()
            n[i] = m.x.toFloat(); n[i + 1] = m.y.toFloat(); n[i + 2] = m.z.toFloat()
        }
        return SceneryMesh(mesh.tone, p, n)
    }

    /** Stepping slabs along +z for [length] metres: one every 0.75 m, each 0.55 m long, a hand's height off the lawn. */
    fun path(length: Double): List<SceneryMesh> = listOf(
        mesh(SceneryTone.PATH) {
            val w = Scenery.PATH_WIDTH_M / 2.0
            var z = 0.15
            while (z + 0.55 <= length) {
                box(-w, 0.0, z, w, 0.045, z + 0.55)
                z += 0.75
            }
        },
    )

    /**
     * The resident, 1.4 m tall and half of it head: short legs, a small body, two mittens, a big round head under a
     * cap of hair, two large dark eyes. Facing +z.
     */
    fun resident(): List<SceneryMesh> = listOf(
        mesh(SceneryTone.TROUSERS) {
            post(-0.09, 0.0, 0.0, 0.3, 0.075)
            post(0.09, 0.0, 0.0, 0.3, 0.075)
        },
        mesh(SceneryTone.SHIRT) { post(0.0, 0.0, 0.27, 0.7, 0.21, 0.15, 10) },
        mesh(SceneryTone.SKIN) {
            ball(-0.25, 0.47, 0.02, 0.065)
            ball(0.25, 0.47, 0.02, 0.065)
            ball(0.0, 1.03, 0.0, 0.36, 0.35, 0.35, 14, 9)
        },
        mesh(SceneryTone.HAIR) { ball(0.0, 1.12, -0.05, 0.375, 0.3, 0.37, 14, 7) },
        mesh(SceneryTone.DARK) {
            ball(-0.13, 1.0, 0.325, 0.055, 0.07, 0.035, 8, 5)
            ball(0.13, 1.0, 0.325, 0.055, 0.07, 0.035, 8, 5)
        },
    )

    /** The dog: a long body on four short legs, a big head with two ears and a dark nose, a tail up. Facing +z. */
    fun dog(): List<SceneryMesh> = listOf(
        mesh(SceneryTone.DOG) {
            ball(0.0, 0.3, 0.0, 0.17, 0.16, 0.3)
            ball(0.0, 0.5, 0.33, 0.2, 0.19, 0.2, 12, 7)
            for ((x, z) in listOf(-0.1 to -0.18, 0.1 to -0.18, -0.1 to 0.18, 0.1 to 0.18)) post(x, z, 0.0, 0.2, 0.045)
            post(0.0, -0.3, 0.32, 0.56, 0.035, 0.02, 6)
        },
        mesh(SceneryTone.DARK) {
            ball(-0.15, 0.66, 0.3, 0.07, 0.1, 0.05, 8, 5)
            ball(0.15, 0.66, 0.3, 0.07, 0.1, 0.05, 8, 5)
            ball(0.0, 0.47, 0.53, 0.04)
            ball(-0.08, 0.54, 0.5, 0.03)
            ball(0.08, 0.54, 0.5, 0.03)
        },
    )

    /**
     * The robot that mows (OWNER, 1434: "popracuj nad modelem robota"): a two-part body with a seam round it, a hood that
     * falls to the nose, a dark panel with its stop button, two lamps, a bumper, big wheels with treads behind and two
     * castors in front. Facing +z, a little larger than life.
     */
    fun mower(): List<SceneryMesh> = listOf(
        mesh(SceneryTone.SHELL) {
            // The hood: from the tail up over the wheels and down to the nose.
            hull(listOf(
                doubleArrayOf(-0.335, 0.130, 0.150, 0.215), doubleArrayOf(-0.320, 0.170, 0.142, 0.262), doubleArrayOf(-0.27, 0.196, 0.138, 0.300), doubleArrayOf(-0.16, 0.206, 0.136, 0.318),
                doubleArrayOf(-0.02, 0.208, 0.136, 0.312), doubleArrayOf(0.12, 0.204, 0.138, 0.284), doubleArrayOf(0.23, 0.188, 0.142, 0.246), doubleArrayOf(0.31, 0.156, 0.148, 0.212), doubleArrayOf(0.345, 0.110, 0.156, 0.186),
            ), 3.2)
            // The guards over the wheels.
            for (s in listOf(-1.0, 1.0)) ball(s * 0.222, 0.195, -0.165, 0.052, 0.062, 0.142, 14, 8)
        },
        mesh(SceneryTone.DARK) {
            // The chassis, wider than the hood: the bumper all round it.
            hull(listOf(
                doubleArrayOf(-0.355, 0.150, 0.075, 0.128), doubleArrayOf(-0.335, 0.200, 0.066, 0.138), doubleArrayOf(-0.20, 0.224, 0.062, 0.142), doubleArrayOf(0.10, 0.224, 0.062, 0.142),
                doubleArrayOf(0.27, 0.204, 0.064, 0.140), doubleArrayOf(0.355, 0.160, 0.070, 0.136), doubleArrayOf(0.385, 0.110, 0.080, 0.126),
            ), 3.6)
            for (s in listOf(-1.0, 1.0)) {
                wheel(s * 0.268, 0.118, -0.165, 0.118, 0.062, 18)
                wheel(s * 0.135, 0.046, 0.255, 0.046, 0.034, 0)
                // Its lamps.
                ball(s * 0.085, 0.196, 0.322, 0.030, 0.012, 0.016, 10, 5)
            }
            // The panel, let into the hood, and the way its air goes out behind.
            ball(0.0, 0.3115, -0.065, 0.098, 0.014, 0.115, 18, 5)
            for (k in 0..2) box(-0.075, 0.236 - 0.026 * k, -0.338, 0.075, 0.246 - 0.026 * k, -0.316)
        },
        // The hubs, lighter than the tyres.
        mesh(SceneryTone.GRANITE) { for (s in listOf(-1.0, 1.0)) ball(s * 0.296, 0.118, -0.165, 0.012, 0.064, 0.064, 14, 6) },
        mesh(SceneryTone.SHIRT) { post(0.0, -0.105, 0.318, 0.338, 0.030, 0.027, 14) },
    )

    /** Its station: a ramp to drive onto, guide ribs, a head with the contacts under a little roof. Looks along +z, out onto the lawn. */
    fun dock(): List<SceneryMesh> = listOf(
        mesh(SceneryTone.DARK) {
            box(-0.29, 0.0, -0.36, 0.29, 0.022, 0.40)
            tri(doubleArrayOf(-0.29, 0.022, 0.40), doubleArrayOf(0.29, 0.022, 0.40), doubleArrayOf(0.25, 0.0, 0.50), UPWARD, UPWARD, UPWARD)
            tri(doubleArrayOf(-0.29, 0.022, 0.40), doubleArrayOf(0.25, 0.0, 0.50), doubleArrayOf(-0.25, 0.0, 0.50), UPWARD, UPWARD, UPWARD)
            for (s in listOf(-1.0, 1.0)) { box(s * 0.215 - 0.012, 0.022, -0.30, s * 0.215 + 0.012, 0.040, 0.34); box(s * 0.09 - 0.018, 0.15, -0.36, s * 0.09 + 0.018, 0.175, -0.29) }
            hull(listOf(doubleArrayOf(-0.50, 0.150, 0.0, 0.33), doubleArrayOf(-0.48, 0.178, 0.0, 0.36), doubleArrayOf(-0.39, 0.180, 0.0, 0.36), doubleArrayOf(-0.36, 0.166, 0.0, 0.34)), 4.5)
        },
        mesh(SceneryTone.SHELL) {
            hull(listOf(doubleArrayOf(-0.53, 0.170, 0.352, 0.392), doubleArrayOf(-0.51, 0.206, 0.346, 0.410), doubleArrayOf(-0.28, 0.206, 0.350, 0.402), doubleArrayOf(-0.19, 0.176, 0.356, 0.386)), 3.5)
        },
        mesh(SceneryTone.LEAF_LIGHT) { box(-0.045, 0.402, -0.44, 0.045, 0.410, -0.425) },
    )
    private val UPWARD = doubleArrayOf(0.0, 1.0, 0.1)

    /** The cat, sitting: a pear of a body, a round head with two pointed ears, a tail laid round, two dark eyes. Facing +z. */
    fun cat(): List<SceneryMesh> = listOf(
        mesh(SceneryTone.CAT) {
            ball(0.0, 0.18, 0.0, 0.14, 0.19, 0.16)
            ball(0.0, 0.45, 0.04, 0.15, 0.14, 0.14, 12, 7)
            post(-0.09, 0.03, 0.55, 0.68, 0.045, 0.0, 6)
            post(0.09, 0.03, 0.55, 0.68, 0.045, 0.0, 6)
            ball(0.15, 0.05, -0.05, 0.12, 0.04, 0.05)
        },
        mesh(SceneryTone.DARK) {
            ball(-0.06, 0.47, 0.17, 0.028, 0.036, 0.02, 8, 5)
            ball(0.06, 0.47, 0.17, 0.028, 0.036, 0.02, 8, 5)
        },
    )
}

/**
 * The colours of the scenery in a look: sRGB, the way a designer reads them. The lawn is the look's own ground, so
 * the base is the ground the look always laid under the house; the storybook look repaints the rest as it repaints
 * the house.
 */
object SceneryPalette {
    private val BASE = mapOf(
        SceneryTone.SOIL to 0x43382e,
        SceneryTone.MOSS to 0x52644b,
        SceneryTone.GRANITE to 0x938a76,
        SceneryTone.SLATE to 0x635f59,
        SceneryTone.SHALE to 0x41444b,
        SceneryTone.PATH to 0xcfc8ba,
        SceneryTone.TRUNK to 0x7a5536,
        SceneryTone.LEAF to 0x4c8a3b,
        SceneryTone.LEAF_LIGHT to 0x78b254,
        SceneryTone.SKIN to 0xf2c9a5,
        SceneryTone.HAIR to 0x5a3b28,
        SceneryTone.SHIRT to 0xe0584c,
        SceneryTone.TROUSERS to 0x3f5f8f,
        SceneryTone.DOG to 0xc98a45,
        SceneryTone.CAT to 0x8f8f98,
        SceneryTone.SHELL to 0xe6e3da,
        SceneryTone.DARK to 0x2a2330,
    )

    /**
     * The lawn in [mode]: its colour, linear RGB, and how much of a real lawn is drawn into it. The looks that show the
     * house as built have the green of cut grass; the others keep the ground they always had, with blades in it.
     * [phase]: the blue light of dusk and of the moon finds little in that green, and the eye used to the dark sees more.
     */
    fun lawnOf(mode: PresentationMode, ground: FloatArray, phase: SunPhase = SunPhase.DAY): FloatArray = when (mode) {
        PresentationMode.REALISTIC, PresentationMode.DETAILED -> CUT_GRASS
        PresentationMode.CINEMATIC -> when (phase) { SunPhase.DAY -> CUT_GRASS; SunPhase.DUSK -> DUSK_GRASS; SunPhase.NIGHT -> NIGHT_GRASS }
        PresentationMode.FAIRYTALE -> floatArrayOf(ground[0], ground[1], ground[2], 0.8f)
        PresentationMode.COZY, PresentationMode.DUSK -> floatArrayOf(ground[0], ground[1], ground[2], 0.6f)
        else -> floatArrayOf(ground[0], ground[1], ground[2], 0f)
    }
    private val CUT_GRASS = floatArrayOf(0.122f, 0.182f, 0.054f, 1f)
    private val DUSK_GRASS = floatArrayOf(0.180f, 0.262f, 0.100f, 1f)
    private val NIGHT_GRASS = floatArrayOf(0.215f, 0.345f, 0.185f, 1f)

    /** [tone]'s colour in [mode], linear RGB; the lawn is [ground] (the look's ground sheet colour, linear). */
    fun colourOf(tone: SceneryTone, mode: PresentationMode, ground: FloatArray): FloatArray {
        if (tone == SceneryTone.GRASS) return ground
        val rgb = BASE.getValue(tone)
        val srgb = floatArrayOf(((rgb shr 16) and 0xff) / 255f, ((rgb shr 8) and 0xff) / 255f, (rgb and 0xff) / 255f)
        val painted = if (mode == PresentationMode.FAIRYTALE && tone != SceneryTone.DARK) LookPalette.storybook(srgb, roofLike = false) else srgb
        return FloatArray(3) { com.buildplan.preview.render.RenderStyle.srgbToLinear(painted[it]) }
    }
}
