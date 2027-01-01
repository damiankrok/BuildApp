package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * OWNER (1418): what happened to the ground of one plot, seen from above: where feet have worn the grass, where no
 * mower reaches, what is paved, and what wheels and water have pressed into the bare earth. Four bytes a texel over the
 * plot and the brow round it, read by `materials/soil.mat` for the lawn and for the building site alike:
 *
 *   r  how worn the grass is
 *   g  how close something stands that a mower cannot reach under: a wall, the fence, the edge of paving, the brow
 *   b  where grass grows at all: 0 on the house, on paving and on the slabs of the path
 *   a  the lie of the bare earth, [LEVEL] being level: ruts and the channels rain has cut below it, their shoulders above
 *
 * Everything comes from the plot's own functions and from distances, so any shape of plot has them. Nothing of it is
 * drawn by lot, and nothing is in the model. Metres in the world's own frame.
 */
internal class GroundMap(scene: ModelScene, fenced: Plot, scenery: Scenery, posts: List<Vec3> = emptyList(), swing: Vec3? = null, kept: Kept? = null) {
    /** What it comes to, without what it was made from. */
    class Kept(val pixels: ByteArray, val laneX: Float, val laneZ: Float)

    /** As wide as the land goes; the fence stands where it stands. */
    private val plot = fenced.land
    val west = (scenery.centreX - plot.west - RIM).toFloat()
    val rear = (scenery.centreZ - plot.rear - RIM).toFloat()
    val du = (1.0 / (plot.width + 2 * RIM)).toFloat()
    val dv = (1.0 / (plot.depth + 2 * RIM)).toFloat()
    val pixels: ByteArray = kept?.pixels?.also { require(it.size == 4 * SIZE * SIZE) } ?: ByteArray(4 * SIZE * SIZE)
    /** Which way the drive runs, for the pattern a tyre leaves. */
    val laneX: Float
    val laneZ: Float
    val kept get() = Kept(pixels, laneX, laneZ)

    private val stepX = (plot.width + 2 * RIM) / SIZE
    private val stepZ = (plot.depth + 2 * RIM) / SIZE

    init {
        val drive = if (kept == null) Plot.driveway(scene, fenced) else null
        laneX = kept?.laneX ?: (drive?.dirX ?: 0.0).toFloat(); laneZ = kept?.laneZ ?: (drive?.dirZ ?: 1.0).toFloat()
        if (kept == null) paint(scene, fenced, scenery, posts, swing, drive)
    }

    private fun paint(scene: ModelScene, fenced: Plot, scenery: Scenery, posts: List<Vec3>, swing: Vec3?, drive: PathAxis?) {
        val b = scene.bounds
        val house = PlanMask.over(b.min.x, b.min.z, b.max.x, b.max.z, FAR + 1.0, 0.12)
        val ground = scene.objects.filter { it.hasGeometry && it.levelId == scene.groundLevelId }
        for (o in ground) if (o.kind == "wall" || o.kind == "room" || o.kind == "slab") house.add(o)
        house.close(0.2)
        val paved = PlanMask(house.x0, house.z0, house.step, house.nx, house.nz)
        for (o in scene.objects) if (o.hasGeometry && o.bounds.max.y < scenery.groundY + 0.6 && (o.kind == "terrace" || o.kind == "platform")) paved.add(o)
        val walls = house.signed()
        val slabs = if (paved.inside.any { it }) paved.signed() else null
        val half = Plot.drivewayHalf(scene)
        val path = scenery.path
        val fence = Around(plot, fenced.outline(FenceLine.RIM))
        val brow = Around(plot, Brow.of(plot).ring)
        val dog = scenery.items.firstOrNull { it.kind == SceneryKind.DOG }?.motion as? SceneryMotion.Loop
        // Where a gate or a door lets people in, the grass goes first.
        val doors = ArrayList<Vec3>()
        path?.let { doors += Vec3(it.startX, 0.0, it.startZ); doors += it.at(it.length) }
        fun holds(x: Double, z: Double) = x > house.x0 && z > house.z0 && x < house.x0 + house.nx * house.step && z < house.z0 + house.nz * house.step
        val cx = scenery.centreX; val cz = scenery.centreZ
        val lie = scenery.terrain
        val poles = posts.groupBy { cell(it.x, it.z) }
        val streams = streams(plot, cx, cz) { x, z -> !holds(x, z) || house.at(walls, x, z) > 0.5 }

        WorldNoise.parallel(SIZE) { k ->
            val z = rear + (k + 0.5) * stepZ
            for (i in 0 until SIZE) {
                val x = west + (i + 0.5) * stepX
                val near = holds(x, z)
                val wall = if (near) house.at(walls, x, z) else FAR
                val slab = if (near && slabs != null) house.at(slabs, x, z) else FAR
                var u = 0.0; var v = FAR
                drive?.locate(x, z) { along, aside -> u = along; v = aside }
                val lane = if (drive == null) FAR else max(abs(v) - half, max(-u, u - drive.length))
                val step = path?.let { stepping(it, x, z) } ?: FAR
                val rail = abs(fence.at(x - cx, z - cz))
                // Metres of level ground left before it rolls over the brow; beyond it there is none.
                val lip = if (rail < 1.6) brow.at(x - cx, z - cz) else FAR
                // The rails stand clear of the ground, the posts do not.
                var stands = rail + 0.03
                if (rail < 1.0) for (a in -1..1) for (c in -1..1) poles[cell(x + 2 * a, z + 2 * c)]?.forEach { stands = min(stands, max(0.0, hypot(it.x - x, it.z - z) * 0.62 - 0.05)) }

                val rough = n(x * 1.9, z * 1.9, 3)
                val fine = n(x * 6.3, z * 6.3, 4)
                // ---- the grass
                val open = min(min(min(wall, slab), min(lane, step)), lip)
                val grows = (open / 0.05 + 0.5).coerceIn(0.0, 1.0)
                var worn = 0.0
                // Those who walk the slabs step beside them, most where the way is narrow; a car cuts the corner of the drive.
                if (path != null) {
                    val beside = path.distanceTo(x, z) - Scenery.PATH_WIDTH_M / 2
                    worn = max(worn, (0.50 + 0.55 * rough) * fall(beside, 0.0, 0.34))
                }
                for (d in doors) worn = max(worn, (0.85 + 0.4 * rough) * fall(hypot(x - d.x, z - d.z), 0.45, 1.35))
                if (drive != null) worn = max(worn, (0.36 + 0.6 * n(u * 0.7, v * 0.4, 5)) * fall(lane, 0.0, 0.26))
                if (slabs != null) worn = max(worn, (0.20 + 0.75 * n(x * 0.55, z * 0.55, 6)) * fall(slab, 0.0, 0.5))
                if (swing != null) worn = max(worn, 0.55 * fall(hypot(x - swing.x, z - swing.z), swing.y * 0.6, swing.y + 0.15))
                if (dog != null) {
                    val e = hypot((x - dog.cx) / dog.rx, (z - dog.cz) / dog.rz)
                    val off = abs(e - 1) * min(dog.rx, dog.rz) + 0.10 * rough
                    worn = max(worn, (0.20 + 0.28 * n(x * 0.45, z * 0.45, 7)) * fall(off, 0.02, 0.42))
                }
                // Nobody mows a bank: it stands long there, and the rain lays the earth bare in patches (1423).
                val bank = if (lie.level) 0.0 else 1 - fall(lie.steep(x, z), 0.30, 0.66)
                if (bank > 0) worn = max(worn, bank * (0.55 * ramp(0.42f, 0.85f, (n(x * 0.75, z * 0.75, 31) + 0.35 * rough).toFloat())))
                worn = (worn + 0.10 * fine * worn).coerceIn(0.0, 1.0)
                // A mower's wheel runs over the edge of paving, but not along a wall or between the rails.
                val close = max(max(exp(-max(wall, 0.0) / 0.16), exp(-stands / 0.13)), max(0.75 * exp(-max(min(slab, min(lane, step)), 0.0) / 0.07), 0.9 * fall(lip, 0.02, 0.42))).let { max(it, bank * (0.40 + 0.16 * rough)) }

                // ---- the bare earth
                var lie = 0.022 * n(x * 0.55, z * 0.55, 8) + 0.014 * rough + 0.006 * fine - 0.02 * PuddleMap.hollow(x, z).coerceIn(-1.0, 1.0)
                var ruts = 0.0
                if (drive != null && u > 0.2) {
                    // One line driven again and again, and one van that swung wide; nobody drives the same way twice.
                    for (t in 0 until 2) {
                        val off = v - (0.20 * sin(u * 0.33 + t * 2.1) + t * (0.9 * sin(u * 0.21 + 0.6) - 0.25) + 0.45 * n(u * 0.16, t * 9.0, 11))
                        ruts = deeper(ruts, rut(abs(abs(off) - GAUGE / 2), 0.62 - 0.20 * t + (0.45 + 0.3 * t) * n(u * 0.42, t * 5.0, 12), t))
                    }
                }
                // And round the house, where a digger or a barrow finds the room.
                val out = wall - 2.9 - 0.45 * n(x * 0.21, z * 0.21, 13)
                val along = ramp(-0.12f, 0.34f, n(x * 0.13, z * 0.13, 14).toFloat())
                if (near && along > 0) ruts = deeper(ruts, rut(abs(abs(out) - GAUGE / 2), (0.45 + 0.4 * n(x * 0.4, z * 0.4, 15)) * along, 4))
                lie += ruts
                lie -= 0.030 * streams[k * SIZE + i]
                // The ground is made up to the walls, and falls away over the brow.
                lie += 0.035 * fall(wall, 0.05, 0.7)

                val at = 4 * (k * SIZE + i)
                pixels[at] = byte(worn * grows)
                pixels[at + 1] = byte(close)
                pixels[at + 2] = byte(grows)
                pixels[at + 3] = byte(LEVEL + lie / RANGE)
            }
        }
    }

    /** The value of one channel at ([x], [z]) of the world, 0..1. */
    fun at(x: Double, z: Double, channel: Int): Float {
        val i = floor((x - west) * du * SIZE).toInt().coerceIn(0, SIZE - 1)
        val k = floor((z - rear) * dv * SIZE).toInt().coerceIn(0, SIZE - 1)
        return (pixels[4 * (k * SIZE + i) + channel].toInt() and 255) / 255f
    }

    /** How deep water running down to the hollows has cut the ground, 0..1 a texel: a few dozen threads that join. */
    private fun streams(plot: Plot, cx: Double, cz: Double, open: (Double, Double) -> Boolean): FloatArray {
        val out = FloatArray(SIZE * SIZE)
        val count = (plot.width * plot.depth / 11).toInt().coerceIn(12, 90)
        for (t in 0 until count) {
            var x = cx - plot.west + plot.width * ((0.31 + t * 0.7548776662) % 1.0)
            var z = cz - plot.rear + plot.depth * ((0.67 + t * 0.5698402909) % 1.0)
            var dx = 0.0; var dz = 0.0
            for (s in 0 until 46) {
                if (!plot.inside(x - cx, z - cz, 0.45) || !open(x, z)) break
                // Down the slope of the hollows, with the weight of the water behind it and a little of its own mind.
                val e = 0.12
                val gx = PuddleMap.hollow(x + e, z) - PuddleMap.hollow(x - e, z) + 0.10 * n(x * 1.4, z * 1.4, 21)
                val gz = PuddleMap.hollow(x, z + e) - PuddleMap.hollow(x, z - e) + 0.10 * n(x * 1.4, z * 1.4, 22)
                dx = 0.72 * dx + 0.28 * gx / hypot(gx, gz).coerceAtLeast(1e-6); dz = 0.72 * dz + 0.28 * gz / hypot(gx, gz).coerceAtLeast(1e-6)
                val l = hypot(dx, dz)
                // Water that turns round has arrived.
                if (s > 4 && l < 0.45) break
                x += dx / l * 0.09; z += dz / l * 0.09
                val deep = min(1.0, 0.30 + s * 0.03).toFloat(); val wide = 0.07 + 0.0016 * s
                val ci = ((x - west) / stepX).toInt(); val ck = ((z - rear) / stepZ).toInt()
                for (k in ck - 3..ck + 3) for (i in ci - 3..ci + 3) {
                    if (i !in 0 until SIZE || k !in 0 until SIZE) continue
                    val d = hypot(west + (i + 0.5) * stepX - x, rear + (k + 0.5) * stepZ - z) / wide
                    val v = deep * fall(d, 0.2, 1.6).toFloat()
                    if (v > out[k * SIZE + i]) out[k * SIZE + i] = v
                }
            }
        }
        return out
    }

    companion object {
        const val SIZE = 512
        /** How far the picture goes past the plot's own line, metres: the brow and its roll. */
        const val RIM = Brow.MOST + 0.3
        /** The byte at which the bare earth is level, and how many metres the whole byte is. */
        const val LEVEL = 0.6
        const val RANGE = 0.22
        /** Between the two wheels of one axle. */
        private const val GAUGE = 1.62
        private const val FAR = 4.0
        private const val NET = 0.2

        private fun n(x: Double, z: Double, salt: Int) = WorldNoise.value(x.toFloat(), salt * 3.7f + 0.5f, z.toFloat()).toDouble()
        private fun fall(d: Double, from: Double, to: Double) = 1.0 - ramp(from.toFloat(), to.toFloat(), d.toFloat())
        private fun byte(v: Double) = (v.coerceIn(0.0, 1.0) * 255 + 0.5).toInt().toByte()
        private fun cell(x: Double, z: Double) = Math.floorDiv(floor(x).toInt(), 2) * 4096 + Math.floorDiv(floor(z).toInt(), 2)

        /** The mark of one wheel at [d] metres from its middle: a flat trough with the earth it pushed out beside it. */
        private fun rut(d: Double, deep: Double, pass: Int): Double {
            if (deep <= 0 || d > 0.42) return 0.0
            val half = 0.115 + 0.012 * pass
            return deep.coerceAtMost(1.0) * (0.022 * fall(abs(d - half - 0.075), 0.0, 0.10) - 0.068 * fall(d, half * 0.6, half + 0.045))
        }

        /** Where two wheels went the deeper one stays; a shoulder is pressed flat again. */
        private fun deeper(a: Double, b: Double) = if (a < 0 || b < 0) min(a, b) else max(a, b)

        /** The slabs of the path as they are laid (`SceneryShapes.path`): metres to the nearest one, negative on it. */
        private fun stepping(p: PathAxis, x: Double, z: Double): Double {
            var across = 0.0; var along = 0.0
            p.locate(x, z) { on, aside -> across = abs(aside) - Scenery.PATH_WIDTH_M / 2; along = on - 0.15 }
            if (across > 1.2 || along < -1.2 || along > p.length + 1.2) return FAR
            val count = floor((p.length - 0.70 + 1e-9) / 0.75).toInt()
            val slab = floor(along / 0.75).toInt().coerceIn(0, max(0, count))
            val a = along - slab * 0.75
            val off = min(max(-a, a - 0.55), max(0.75 - a, 0.0).let { if (slab < count) it else FAR })
            return if (across > 0 && off > 0) hypot(across, off) else max(across, off)
        }

        private fun within(ring: List<Vec3>, x: Double, z: Double): Boolean {
            var odd = false
            for (i in ring.indices) {
                val a = ring[i]; val b = ring[if (i == ring.lastIndex) 0 else i + 1]
                if ((a.z > z) != (b.z > z) && x < a.x + (z - a.z) / (b.z - a.z) * (b.x - a.x)) odd = !odd
            }
            return odd
        }

        /** Metres into a ring round the plot, negative outside: measured on a coarse net and read between its knots. */
        private class Around(private val plot: Plot, ring: List<Vec3>) {
            private val nx = ((plot.width + 2 * RIM) / NET).toInt() + 3
            private val nz = ((plot.depth + 2 * RIM) / NET).toInt() + 3
            private val field = FloatArray(nx * nz)

            init {
                WorldNoise.parallel(nz) { k ->
                    val z = -plot.rear - RIM + k * NET
                    for (i in 0 until nx) {
                        val x = -plot.west - RIM + i * NET
                        field[k * nx + i] = (edge(ring, x, z) * if (within(ring, x, z)) 1 else -1).toFloat()
                    }
                }
            }

            fun at(x: Double, z: Double): Double {
                val u = ((x + plot.west + RIM) / NET).coerceIn(0.0, nx - 1.001); val w = ((z + plot.rear + RIM) / NET).coerceIn(0.0, nz - 1.001)
                val i = u.toInt(); val k = w.toInt(); val a = u - i; val b = w - k; val c = k * nx + i
                return (field[c] * (1 - a) + field[c + 1] * a) * (1 - b) + (field[c + nx] * (1 - a) + field[c + nx + 1] * a) * b
            }
        }

        /** Metres to the nearest side of [ring]. */
        private fun edge(ring: List<Vec3>, x: Double, z: Double): Double {
            var near = Double.MAX_VALUE
            for (i in ring.indices) {
                val p = ring[i]; val q = ring[if (i == ring.lastIndex) 0 else i + 1]
                val ex = q.x - p.x; val ez = q.z - p.z
                val t = (((x - p.x) * ex + (z - p.z) * ez) / (ex * ex + ez * ez).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
                val dx = x - p.x - ex * t; val dz = z - p.z - ez * t
                near = min(near, dx * dx + dz * dz)
            }
            return sqrt(near)
        }
    }
}
