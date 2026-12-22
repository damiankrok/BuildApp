package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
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
 * round base of lawn like a model's on a table, a path of stepping slabs to the entrance, trees and bushes that sway,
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
enum class SceneryTone { GRASS, SOIL, MOSS, GRANITE, SLATE, SHALE, PATH, TRUNK, LEAF, LEAF_LIGHT, SKIN, HAIR, SHIRT, TROUSERS, DOG, CAT, DARK }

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

enum class SceneryKind { BASE, CLIFF, PATH, TREE, BUSH, RESIDENT, DOG, CAT }

/** How an item stands or moves; every motion is a function of the house's own clock. */
sealed interface SceneryMotion {
    /** Standing at ([x], [y], [z]), facing [yawDeg] (0 faces +z). */
    data class Still(val x: Double, val y: Double, val z: Double, val yawDeg: Double = 0.0) : SceneryMotion

    /** Rooted at ([x], [y], [z]) and leaning in the wind: up to [amountDeg], one sway in [periodMs], from [phase]. */
    data class Sway(val x: Double, val y: Double, val z: Double, val amountDeg: Double, val periodMs: Long, val phase: Double) : SceneryMotion

    /** Walking to and fro between two points at [speed] m/s, pausing [pauseMs] at each end to turn round. */
    data class Walk(val ax: Double, val az: Double, val bx: Double, val bz: Double, val y: Double, val speed: Double, val pauseMs: Long) : SceneryMotion

    /** Running round an ellipse about ([cx], [cz]) at about [speed] m/s. */
    data class Loop(val cx: Double, val cz: Double, val rx: Double, val rz: Double, val y: Double, val speed: Double) : SceneryMotion

    /** Sitting at a place, breathing: a slow rise and fall of a few per cent. */
    data class Sit(val x: Double, val y: Double, val z: Double, val yawDeg: Double) : SceneryMotion
}

class SceneryItem(val kind: SceneryKind, val meshes: List<SceneryMesh>, val motion: SceneryMotion) {
    val moves: Boolean get() = motion !is SceneryMotion.Still
}

/** Where an item is at a moment: its place, its facing, its lean and its lift off the ground, and a breath. */
data class SceneryPlacement(val x: Double, val y: Double, val z: Double, val yawDeg: Double, val leanDeg: Double = 0.0, val breathe: Double = 1.0)

class Scenery(
    val items: List<SceneryItem>,
    /** The base: its centre and radius in plan, and the height of the lawn. */
    val centreX: Double,
    val centreZ: Double,
    val radius: Double,
    val groundY: Double,
    val path: PathAxis? = null,
) {
    /** The plot all this stands on, or null for a scenery put together by hand. */
    internal var plot: Plot? = null
        private set

    companion object {
        /** How far beyond the house's corners the dog's run lies, and how much lawn lies beyond that. */
        const val RUN_CLEAR_M = 1.2
        const val LAWN_BEYOND_M = 4.2

        /** The base's thickness: what the model stands on, seen from the side. */
        const val BASE_THICK_M = 0.55

        const val PATH_WIDTH_M = 1.1
        const val TREES = 7
        const val BUSHES = 5

        /**
         * The scenery of [scene], or null for a scene with nothing standing. Everything is placed from the scene's
         * own facts: the house's box, its terraces (where the resident walks: the largest laid with boards, else the
         * largest), and the door with a leaf that stands at a paved terrace (where the path arrives and the cat sits).
         */
        fun of(scene: ModelScene): Scenery? = of(scene, Plot.preset(scene.bounds))

        internal fun of(scene: ModelScene, plot: Plot): Scenery? {
            val b = scene.bounds
            if (b.isEmpty || scene.objects.none { it.hasGeometry }) return null
            val groundY = Plot.grade(scene)
            val cx = (b.min.x + b.max.x) / 2.0
            val cz = (b.min.z + b.max.z) / 2.0
            // the dog's run: the ellipse through the corners of the house's box (√2 times its half-sizes), and clear of it
            val runX = (b.max.x - b.min.x) / 2.0 * sqrt(2.0) + RUN_CLEAR_M
            val runZ = (b.max.z - b.min.z) / 2.0 * sqrt(2.0) + RUN_CLEAR_M
            val radius = max(max(plot.west, plot.east), max(plot.rear, plot.front))
            val driveway = Plot.driveway(scene, plot)
            // To the far edge of an irregular plot, so a pocket the house hides gets its trees too.
            fun edge(theta: Double) = plot.farReach(0.0, 0.0, cos(theta), sin(theta))
            val items = ArrayList<SceneryItem>()
            val base = if (plot.round) SceneryShapes.base(radius, plot = plot) else if (plot.irregular) SceneryShapes.lawn(plot) else listOf(
                SceneryShapes.Builder(SceneryTone.GRASS).box(-plot.west, -0.07, -plot.rear, plot.east, 0.0, plot.front).build(),
                SceneryShapes.Builder(SceneryTone.SOIL).box(-plot.west, -BASE_THICK_M, -plot.rear, plot.east, -0.07, plot.front).build(),
            )
            items.add(SceneryItem(SceneryKind.BASE, base, SceneryMotion.Still(cx, groundY, cz)))
            // The rock is a mesh of its own, made off this thread and drawn by `render.IslandRock`; the item says where it stands.
            items.add(SceneryItem(SceneryKind.CLIFF, emptyList(), SceneryMotion.Still(cx, groundY, cz)))

            val terraces = scene.objects.filter { it.kind == "terrace" && it.hasGeometry && !it.bounds.isEmpty }
            fun area(o: SceneObject) = (o.bounds.max.x - o.bounds.min.x) * (o.bounds.max.z - o.bounds.min.z)

            // the path: from the door that stands at a paved terrace, straight out to the rim
            val entrance = entrance(scene)
            var pathAxis: PathAxis? = null
            if (entrance != null) {
                val (terrace, door) = entrance
                val axis = PathAxis.from(b, terrace.bounds, door.bounds, cx, cz, radius)?.let {
                    val len = plot.reach(it.startX - cx, it.startZ - cz, it.dirX, it.dirZ, 0.40)
                    if (len > 0.5) PathAxis(it.startX, it.startZ, it.dirX, it.dirZ, len) else null
                }
                if (axis != null) {
                    pathAxis = axis
                    items.add(SceneryItem(SceneryKind.PATH, SceneryShapes.path(axis.length), SceneryMotion.Still(axis.startX, groundY, axis.startZ, axis.yawDeg)))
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
                    plot.inside(runX*cos(t), runZ*sin(t), if (plot.round) 0.65 else 0.80)
                } else min(plot.west,plot.east) >= runX+0.80 &&
                min(plot.rear,plot.front) >= runZ+0.80) {
                SceneryMotion.Loop(cx, cz, runX, runZ, groundY, speed = 1.7)
            } else {
                // Pick the widest remaining strip of lawn. Never walk through a fence or a wall.
                fun span(i: Int) = min(3.0,if (i<2) b.size.z*0.35 else b.size.x*0.35)
                // Between two cuts the strip is as wide as its nearest piece.
                val fence = List(4) { plot.sideWithin(it, -span(it)-0.8, span(it)+0.8) }
                val room = fence.mapIndexed { i, d -> d - (if (i<2) b.size.x else b.size.z)/2 }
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
            fun runRadius(theta: Double): Double = 1.0 / sqrt((cos(theta) / runX).let { it * it } + (sin(theta) / runZ).let { it * it })
            fun free(x: Double, z: Double, clear: Double): Boolean =
                plot.inside(x-cx, z-cz, clear*0.5) &&
                (driveway?.distanceTo(x, z) ?: 99.0) > 3.4 && placed.none { hypot(it.first - x, it.second - z) < clear } && (pathAxis?.distanceTo(x, z) ?: Double.MAX_VALUE) > PATH_WIDTH_M / 2.0 + 1.3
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
                val size = 0.75 + 0.4 * hash01(k * 7 + 2)
                val conifer = hash01(k * 11 + 5) < 0.3
                items.add(
                    SceneryItem(
                        SceneryKind.TREE,
                        if (conifer) SceneryShapes.conifer(size) else SceneryShapes.tree(size),
                        SceneryMotion.Sway(x, groundY, z, amountDeg = if (conifer) 1.4 else 2.2, periodMs = 3_600L + (hash01(k * 13) * 1_800).toLong(), phase = hash01(k * 17) * 2.0 * PI),
                    ),
                )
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
                items.add(SceneryItem(SceneryKind.BUSH, SceneryShapes.bush(0.8 + 0.4 * hash01(k * 19)), SceneryMotion.Sway(x, groundY, z, 1.2, 2_900L, hash01(k * 23) * 2.0 * PI)))
                bushes++
            }
            return Scenery(items, cx, cz, radius, groundY, pathAxis).also { it.plot = plot }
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
            return entrance(scene)?.let { (t, d) -> PathAxis.from(b, t.bounds, d.bounds, b.center.x, b.center.z, radius) }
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
            is SceneryMotion.Sway -> SceneryPlacement(m.x, m.y, m.z, 0.0, leanDeg = m.amountDeg * sin(2.0 * PI * clockMs / m.periodMs + m.phase))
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
            // R = Ry(yaw) · Rx(lean); columns scaled (x and z by s, y by sv)
            return floatArrayOf(
                (cy * s).toFloat(), 0f, (-sy * s).toFloat(), 0f,
                (sy * sl * sv).toFloat(), (cl * sv).toFloat(), (cy * sl * sv).toFloat(), 0f,
                (sy * cl * s).toFloat(), (-sl * s).toFloat(), (cy * cl * s).toFloat(), 0f,
                p.x.toFloat(), p.y.toFloat(), p.z.toFloat(), 1f,
            )
        }
    }
}

/** The path's line in plan: from the paving's outer edge at the door, straight out to just inside the rim. */
class PathAxis(val startX: Double, val startZ: Double, val dirX: Double, val dirZ: Double, val length: Double) {
    /** Facing along the path: the item's +z. */
    val yawDeg: Double get() = Math.toDegrees(atan2(dirX, dirZ))
    val acrossX: Double get() = dirZ
    val acrossZ: Double get() = -dirX

    /** How far ([x], [z]) is from the path's centre line (from its ends beyond them). */
    fun distanceTo(x: Double, z: Double): Double {
        val t = ((x - startX) * dirX + (z - startZ) * dirZ).coerceIn(0.0, length)
        return hypot(x - (startX + dirX * t), z - (startZ + dirZ * t))
    }

    companion object {
        /**
         * Out of the house through [door] across [terrace]: along the plan axis on which the terrace lies at the
         * house's edge ([house] is the whole scene's box) — the axis the door faces along when the terrace lies at
         * an edge on it — starting at the terrace's outer edge opposite the door's middle and ending 0.4 m inside
         * the base's rim. Null when the terrace lies at no edge or nothing is left.
         */
        fun from(house: Bounds, terrace: Bounds, door: Bounds, cx: Double, cz: Double, radius: Double): PathAxis? {
            val doorX = (door.min.x + door.max.x) / 2.0
            val doorZ = (door.min.z + door.max.z) / 2.0
            val edges = listOf(
                Triple(abs(terrace.min.z - house.min.z), 0.0 to -1.0, doorX to terrace.min.z),
                Triple(abs(terrace.max.z - house.max.z), 0.0 to 1.0, doorX to terrace.max.z),
                Triple(abs(terrace.min.x - house.min.x), -1.0 to 0.0, terrace.min.x to doorZ),
                Triple(abs(terrace.max.x - house.max.x), 1.0 to 0.0, terrace.max.x to doorZ),
            )
            // the way the door faces first: a door is thin along its own normal. A terrace that reaches two of the
            // house's edges (a corner) is left through the door, not round the side by a few millimetres' difference
            val doorFacesX = door.max.x - door.min.x < door.max.z - door.min.z
            val atEdge = edges.filter { it.first <= 0.3 }
            val (_, dir, start) = atEdge.filter { (it.second.first != 0.0) == doorFacesX }.minByOrNull { it.first }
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
    }
}

/**
 * The shapes, each in its own frame: its foot at the origin, up +y, facing +z. Low-poly and round — a toy's shapes:
 * the resident is half head, the trees are balls on sticks.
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
     * The base: a disc of lawn of [radius], its rim rounded over into a side of soil
     * [Scenery.BASE_THICK_M] deep — a model's base on a table. Its top is at the origin's height.
     */
    internal fun base(radius: Double, sides: Int = 64, plot: Plot? = null): List<SceneryMesh> {
        fun edge(t: Double, y: Double, inset: Double = 0.0) = doubleArrayOf(
            (plot?.offsetX ?: 0.0) + ((plot?.width?.times(0.5) ?: radius)-inset)*cos(t), y,
            (plot?.offsetZ ?: 0.0) + ((plot?.depth?.times(0.5) ?: radius)-inset)*sin(t))
        fun normal(t: Double): DoubleArray {
            val x = cos(t)/(plot?.width ?: 1.0)
            val z = sin(t)/(plot?.depth ?: 1.0)
            val n = hypot(x,z)
            return doubleArrayOf(x/n, 0.0, z/n)
        }
        val round = 0.18
        val thick = Scenery.BASE_THICK_M
        val up = doubleArrayOf(0.0, 1.0, 0.0)
        val grass = mesh(SceneryTone.GRASS) {
            for (i in 0 until sides) {
                val t0 = 2.0 * PI * i / sides; val t1 = 2.0 * PI * (i + 1) / sides
                val a = edge(t0, 0.0, round); val b = edge(t1, 0.0, round)
                tri(doubleArrayOf(0.0, 0.0, 0.0), a, b, up, up, up)
                // the rounded shoulder: lawn turning over the edge
                val n0 = normal(t0); val n1 = normal(t1)
                val c = edge(t1, -round); val d = edge(t0, -round)
                tri(a, b, c, up, up, n1)
                tri(a, c, d, up, n1, n0)
            }
        }
        val soil = mesh(SceneryTone.SOIL) {
            val down = doubleArrayOf(0.0, -1.0, 0.0)
            for (i in 0 until sides) {
                val t0 = 2.0 * PI * i / sides; val t1 = 2.0 * PI * (i + 1) / sides
                val n0 = normal(t0); val n1 = normal(t1)
                val a = edge(t0, -round); val b = edge(t1, -round)
                val c = edge(t1, -thick); val d = edge(t0, -thick)
                tri(a, b, c, n0, n1, n1)
                tri(a, c, d, n0, n1, n0)
                tri(doubleArrayOf(0.0, -thick, 0.0), d, c, down, down, down)
            }
        }
        return listOf(grass, soil)
    }

    /** The lawn of a plot with cuts: the same thin sod over soil as the plain rectangle, on the plot's own corners. */
    internal fun lawn(plot: Plot): List<SceneryMesh> {
        val ring = plot.outline()
        val up = doubleArrayOf(0.0, 1.0, 0.0)
        val down = doubleArrayOf(0.0, -1.0, 0.0)
        val faces = triangles(ring)
        fun at(i: Int, y: Double) = ring[i % ring.size].let { doubleArrayOf(it.x, y, it.z) }
        fun Builder.sheet(y: Double, n: DoubleArray) {
            for ((a, b, c) in faces) tri(at(a, y), at(b, y), at(c, y), n, n, n)
        }
        fun Builder.skirt(top: Double, foot: Double) {
            for (i in ring.indices) {
                val d = (ring[(i+1) % ring.size] - ring[i]).normalized()
                val n = doubleArrayOf(d.z, 0.0, -d.x)
                tri(at(i, top), at(i+1, top), at(i+1, foot), n, n, n)
                tri(at(i, top), at(i+1, foot), at(i, foot), n, n, n)
            }
        }
        return listOf(
            mesh(SceneryTone.GRASS) { sheet(0.0, up); skirt(0.0, -SOD_M) },
            mesh(SceneryTone.SOIL) { skirt(-SOD_M, -Scenery.BASE_THICK_M); sheet(-Scenery.BASE_THICK_M, down) },
        )
    }

    private const val SOD_M = 0.07

    /** A simple polygon in plan cut into triangles between its own corners, so no seam runs across the lawn. */
    internal fun triangles(ring: List<com.buildplan.preview.math.Vec3>): List<IntArray> {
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

    /** A round tree, [size] times 4.2 m tall: a trunk and three balls of leaves. */
    fun tree(size: Double): List<SceneryMesh> = listOf(
        mesh(SceneryTone.TRUNK) { post(0.0, 0.0, 0.0, 1.7 * size, 0.17 * size, 0.11 * size) },
        mesh(SceneryTone.LEAF) {
            ball(0.0, 2.7 * size, 0.0, 1.25 * size, 1.15 * size, 1.25 * size, 12, 7)
            ball(-0.75 * size, 2.2 * size, 0.35 * size, 0.8 * size, lon = 10, lat = 6)
        },
        mesh(SceneryTone.LEAF_LIGHT) { ball(0.6 * size, 3.25 * size, -0.3 * size, 0.85 * size, lon = 10, lat = 6) },
    )

    /** A conifer, [size] times 4.6 m tall: a short trunk and three cones. */
    fun conifer(size: Double): List<SceneryMesh> = listOf(
        mesh(SceneryTone.TRUNK) { post(0.0, 0.0, 0.0, 0.8 * size, 0.14 * size, 0.12 * size) },
        mesh(SceneryTone.LEAF) {
            post(0.0, 0.0, 0.6 * size, 2.4 * size, 1.15 * size, 0.0, 10)
            post(0.0, 0.0, 1.9 * size, 3.6 * size, 0.9 * size, 0.0, 10)
        },
        mesh(SceneryTone.LEAF_LIGHT) { post(0.0, 0.0, 3.1 * size, 4.6 * size, 0.6 * size, 0.0, 10) },
    )

    /** A bush: two balls of leaves on the lawn. */
    fun bush(size: Double): List<SceneryMesh> = listOf(
        mesh(SceneryTone.LEAF) { ball(0.0, 0.45 * size, 0.0, 0.7 * size, 0.55 * size, 0.7 * size) },
        mesh(SceneryTone.LEAF_LIGHT) { ball(0.45 * size, 0.6 * size, 0.2 * size, 0.45 * size) },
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
        SceneryTone.DARK to 0x2a2330,
    )

    /** [tone]'s colour in [mode], linear RGB; the lawn is [ground] (the look's ground sheet colour, linear). */
    fun colourOf(tone: SceneryTone, mode: PresentationMode, ground: FloatArray): FloatArray {
        if (tone == SceneryTone.GRASS) return ground
        val rgb = BASE.getValue(tone)
        val srgb = floatArrayOf(((rgb shr 16) and 0xff) / 255f, ((rgb shr 8) and 0xff) / 255f, (rgb and 0xff) / 255f)
        val painted = if (mode == PresentationMode.FAIRYTALE && tone != SceneryTone.DARK) LookPalette.storybook(srgb, roofLike = false) else srgb
        return FloatArray(3) { com.buildplan.preview.render.RenderStyle.srgbToLinear(painted[it]) }
    }
}
