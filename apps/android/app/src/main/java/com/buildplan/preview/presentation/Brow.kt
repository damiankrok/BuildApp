package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * OWNER (1417): "chciałbym, aby to było ładnie zlane, aby działka dopasowała swoją granicę do wyspy pod spodem." The
 * edge of the plot where it turns into the island: the ground runs a little past the fence, rolls over in an uneven
 * brow and hangs over the earth and the stone below. One shape for all who meet there: the lawn ([Scenery]), the bare
 * earth of a building site ([BuildSite]), the belt of earth and the rock under it ([FloatingIsland]) and the snow on it
 * ([SnowCover]). The fence keeps to the plot's own line, which lies on the level part.
 *
 * The line comes from the distance to [Plot.outline], not from its corners: cut sides, notches and ovals need no rule of
 * their own, and it never crosses itself. Metres, local to the plot (0, 0 = the middle of the house, y = 0 the grass).
 */
internal class Brow private constructor(plot: Plot) {
    /** Where the level ground ends, evenly spaced, in the turning direction of [Plot.outline]. */
    val ring: List<Vec3>
    /** Outwards at each point of [ring], level. */
    val out: List<Vec3>
    /** How far the turf leans out over [ring], and how far it hangs down. */
    val roll: DoubleArray
    val hang: DoubleArray

    init {
        val edge = plot.outline()
        val n = edge.size
        val ax = DoubleArray(n) { edge[it].x }; val az = DoubleArray(n) { edge[it].z }
        fun beyond(x: Double, z: Double): Double {
            var near = Double.MAX_VALUE; var inside = false
            for (i in 0 until n) {
                val j = if (i == n - 1) 0 else i + 1
                val ex = ax[j] - ax[i]; val ez = az[j] - az[i]; val px = x - ax[i]; val pz = z - az[i]
                val t = ((px * ex + pz * ez) / (ex * ex + ez * ez).coerceAtLeast(1e-12)).coerceIn(0.0, 1.0)
                val dx = px - ex * t; val dz = pz - ez * t
                near = min(near, dx * dx + dz * dz)
                if ((az[i] > z) != (az[j] > z) && px < pz / ez * ex) inside = !inside
            }
            return if (inside) -kotlin.math.sqrt(near) else kotlin.math.sqrt(near)
        }
        // Small plots keep a narrower one, in the measure of their rock.
        val scale = (kotlin.math.sqrt(plot.width * plot.depth) / 20).coerceIn(0.6, 1.0)
        val net = PlanMask.over(-plot.west, -plot.rear, plot.east, plot.front, MOST + 0.4, STEP)
        val field = FloatArray(net.nx * net.nz) { c ->
            val x = net.x(c % net.nx); val z = net.z(c / net.nx)
            (beyond(x, z) - width(x, z) * scale).toFloat()
        }
        // A hole is a notch the turf has grown together over: `outlines` leaves it out, and so it is ground.
        val line = net.outlines(field).maxBy { PlanMask.area(it) }
        val length = line.indices.sumOf { i -> val q = line[(i + 1) % line.size]; hypot(q.x - line[i].x, q.z - line[i].z) }
        var r = PlanMask.even(line, max(GAP, length / MOST_POINTS))
        repeat(2) { r = r.indices.map { i -> r[i] * 0.5 + (r[(i + r.size - 1) % r.size] + r[(i + 1) % r.size]) * 0.25 } }
        fun outward(ring: List<Vec3>) = ring.indices.map { i ->
            val d = ring[(i + 1) % ring.size] - ring[(i + ring.size - 1) % ring.size]
            Vec3(d.z, 0.0, -d.x).normalized()
        }
        // Evened out, a corner has come in a little: the fence must not lose its ground.
        repeat(3) {
            val o = outward(r)
            r = r.mapIndexed { i, p -> (LEAST - beyond(p.x, p.z)).let { if (it > 0) p + o[i] * (it * 1.1) else p } }
        }
        ring = r
        var o = outward(ring)
        repeat(2) { o = o.indices.map { i -> (o[i] * 2.0 + o[(i + o.size - 1) % o.size] + o[(i + 1) % o.size]).normalized() } }
        out = o
        roll = DoubleArray(ring.size) { i -> (0.18 + 0.12 * noise(ring[i], 1.1, 21)).coerceIn(0.11, 0.28) }
        hang = DoubleArray(ring.size) { i -> (HANG + 0.18 * noise(ring[i], 0.6, 22) + 0.09 * (Scenery.hash01(i * 7 + 3) - 0.5)).coerceIn(0.11, 0.52) }
    }

    val size get() = ring.size

    /** A place at station [i], [away] metres out from [ring] and [down] metres below the grass. */
    fun at(i: Int, away: Double, down: Double): Vec3 = (ring[i] + out[i] * away).let { Vec3(it.x, -down, it.z) }

    /** The ground as it rolls over the edge: rows from the level ([ring] itself) to the fringe, one point to a station. */
    val rows: List<List<Vec3>> by lazy {
        List(TURNS.size + 2) { k ->
            List(size) { i ->
                when (k) {
                    0 -> ring[i]
                    TURNS.size + 1 -> at(i, roll[i] * 0.90, hang[i] * 1.08)
                    // Trodden and washed out, not turned on a lathe.
                    else -> (TURNS[k - 1] * PI / 180).let { at(i, roll[i] * sin(it), hang[i] * (1 - cos(it)) * (1 + 0.35 * noise(ring[i], 1.9, 23 + k))) }
                }
            }
        }
    }

    /** Which way the ground looks at each point of [rows]: straight up where it is still level. */
    val facing: List<List<Vec3>> by lazy {
        rows.indices.map { k ->
            List(size) { i ->
                if (k == 0) Vec3.UP else {
                    val along = rows[k][(i + 1) % size] - rows[k][(i + size - 1) % size]
                    val down = rows[min(k + 1, rows.lastIndex)][i] - rows[k - 1][i]
                    (along cross down).normalized()
                }
            }
        }
    }

    /** The part within [ring] as a net that can be bent to the lie of the land ([Terrain]); its first points are the ring's. */
    val net: PlanNet by lazy { PlanNet(ring, max(NET, kotlin.math.sqrt(kotlin.math.abs(PlanMask.area(ring)) / MOST_NET))) }

    /** Whether the level ground reaches to a place, a whole line of places with the same [z] at once. */
    fun spans(z: Double): DoubleArray {
        val hits = ArrayList<Double>(4)
        for (i in ring.indices) {
            val a = ring[i]; val b = ring[(i + 1) % size]
            if ((a.z > z) != (b.z > z)) hits += a.x + (z - a.z) / (b.z - a.z) * (b.x - a.x)
        }
        return hits.toDoubleArray().also { it.sort() }
    }

    companion object {
        /** How far the level ground runs past the plot's line, metres. */
        const val LEAST = 0.22
        const val MOST = 0.95
        /** What the turf hangs down on average. */
        const val HANG = 0.25
        private const val STEP = 0.2
        private const val GAP = 0.36
        private const val MOST_POINTS = 260
        /** From point to point of the net, metres, and about how many there are at most. */
        private const val NET = 0.72
        private const val MOST_NET = 2700
        /** The roll in degrees from level, row by row. */
        private val TURNS = doubleArrayOf(26.0, 48.0, 68.0, 86.0)

        private fun noise(p: Vec3, often: Double, salt: Int) = WorldNoise.value((p.x * often).toFloat(), salt + 0.5f, (p.z * often).toFloat()).toDouble()

        private fun width(x: Double, z: Double): Double {
            val p = Vec3(x, 0.0, z)
            val broad = noise(p, 0.21, 11)
            return (0.50 + 0.30 * broad + 0.20 * noise(p, 0.62, 12) + 0.22 * ramp(0.25f, 0.65f, broad.toFloat())).coerceIn(LEAST + 0.04, MOST)
        }

        /** How deep the earth lies between the turf and the stone at a place, metres: nothing where the rock comes up to the grass. */
        fun earth(x: Double, z: Double): Double {
            val p = Vec3(x, 0.0, z)
            return max(0.0, 0.62 * ramp(-0.30f, 0.50f, noise(p, 0.23, 14).toFloat()) + 0.14 * noise(p, 1.05, 15) - 0.03)
        }

        private val kept = LinkedHashMap<Plot, Brow>()

        /** The brow of the land of [fenced], level ([Terrain] bends it): the lawn, the site, the rock and the snow of one plot ask for the same one, from their own threads. */
        fun of(fenced: Plot): Brow {
            val plot = fenced.land
            synchronized(kept) { kept[plot]?.let { return it } }
            val made = Brow(plot)
            synchronized(kept) {
                kept[plot] = made
                while (kept.size > 3) kept.remove(kept.keys.first())
            }
            return made
        }
    }
}
