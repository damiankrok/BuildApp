package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The lie of the land of one plot (1423): how high the ground is at every place, over the level the house stands on.
 * One picture of heights for all that stands or lies on it: the lawn and the brow, the rock under it, the fence, the
 * paving, what grows, walks and lies there. Whatever was laid out for level ground is lifted by it afterwards ([lift]).
 *
 * The house, its terraces and a strip round them are level, always. From there the ground goes in one even bank to the
 * height the owner gave the fence ([Relief]) and from the fence on to the edge of the land beyond, flat again where it
 * arrives, so that a side pulled down is a slope with a foot. Over that lies what was filled up and taken away by hand
 * ([Sculpt]) and the lie of the land itself, gentle swells of a hand or two (OWNER, 1434): no plot is a table top, unless
 * the owner wants it to be one ([Relief.uneven]). In front of a gate or the wicket the ground is level along the fence.
 *
 * Pure arithmetic, made off the UI thread; reading it allocates nothing.
 */
internal class Terrain private constructor(
    private val x0: Double, private val z0: Double, private val nx: Int, private val nz: Int, private val high: FloatArray,
    /** Nothing here is steeper than a trace. */
    val level: Boolean,
) {
    /** Metres over the level of the house at a place of the world. */
    fun at(x: Double, z: Double): Double {
        if (nx == 0) return 0.0
        val u = ((x - x0) / STEP).coerceIn(0.0, nx - 1.001); val w = ((z - z0) / STEP).coerceIn(0.0, nz - 1.001)
        val i = u.toInt(); val k = w.toInt(); val a = u - i; val b = w - k; val c = k * nx + i
        return (high[c] * (1 - a) + high[c + 1] * a) * (1 - b) + (high[c + nx] * (1 - a) + high[c + nx + 1] * a) * b
    }

    /** How the ground climbs along x and along z, metres to the metre. */
    fun slopeX(x: Double, z: Double) = if (nx == 0) 0.0 else (at(x + STEP, z) - at(x - STEP, z)) / (2 * STEP)
    fun slopeZ(x: Double, z: Double) = if (nx == 0) 0.0 else (at(x, z + STEP) - at(x, z - STEP)) / (2 * STEP)
    fun steep(x: Double, z: Double) = hypot(slopeX(x, z), slopeZ(x, z))
    fun normal(x: Double, z: Double) = Vec3(-slopeX(x, z), 1.0, -slopeZ(x, z)).normalized()

    /** [p] carried up with the ground under it, and a way that was [n] on level ground. */
    fun lift(p: Vec3) = Vec3(p.x, p.y + at(p.x, p.z), p.z)
    fun lean(n: Vec3, x: Double, z: Double) = Vec3(n.x - slopeX(x, z) * n.y, n.y, n.z - slopeZ(x, z) * n.y).normalized()

    /** The highest and lowest the ground is within [r] metres of a place. */
    fun highest(x: Double, z: Double, r: Double) = (0 until 24).maxOf { i -> val a = i * 2.399963; val d = r * kotlin.math.sqrt(i / 23.0); at(x + d * kotlin.math.cos(a), z + d * kotlin.math.sin(a)) }

    /** Heights for the card: [size] × [size] over the box from ([west], [rear]). */
    fun picture(west: Double, rear: Double, wide: Double, deep: Double, size: Int) = FloatArray(size * size) { c ->
        at(west + (c % size + 0.5) * wide / size, rear + (c / size + 0.5) * deep / size).toFloat()
    }

    companion object {
        /** Level ground everywhere. */
        val NONE = Terrain(0.0, 0.0, 0, 0, FloatArray(0), true)
        private const val STEP = 0.25
        private const val EDGE = 2.6
        /** Level round the walls (a building pit has to fit in), and round a terrace. */
        const val APRON = 1.55
        private const val TERRACE = 0.45
        /** Metres of height to a metre of ground: the middle of the bank is half as steep again. */
        const val STEEPEST = 0.62
        /** DISPLAY ASSUMPTIONS: how far the ground wanders up and down on its own, and how high a swell of the land is here and there, metres. */
        const val TRACE = 0.11
        const val SWELL = 0.28

        private fun ease(t: Double) = t.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

        /** What has to stay level on one plot, whatever the fence does. It is measured once for a house. */
        fun bed(scene: ModelScene): Bed {
            synchronized(this) { kept?.takeIf { it.owner.get() === scene }?.let { return it } }
            return Bed(scene).also { synchronized(this) { kept = it } }
        }
        private var kept: Bed? = null

        fun of(scene: ModelScene, plot: Plot): Terrain {
            val bed = bed(scene)
            val ways = FenceWays.of(scene, plot)
            val form = Form(bed, plot, ways)
            val land = plot.land
            val west = bed.cx - land.west - EDGE; val rear = bed.cz - land.rear - EDGE
            val across = ((land.width + 2 * EDGE) / STEP).toInt() + 2; val deep = ((land.depth + 2 * EDGE) / STEP).toInt() + 2
            val high = FloatArray(across * deep)
            WorldNoise.parallel(deep) { k ->
                val z = rear + k * STEP
                for (i in 0 until across) {
                    val x = west + i * STEP
                    val room = bed.clear(x, z)
                    if (room > 0) high[k * across + i] = form.at(x - bed.cx, z - bed.cz, room).toFloat()
                }
            }
            return Terrain(west, rear, across, deep, high, form.level)
        }
    }

    /** The house on its plot, as far as the ground is concerned. */
    internal class Bed(scene: ModelScene) {
        val owner = java.lang.ref.WeakReference(scene)
        val cx = scene.site.center.x
        val cz = scene.site.center.z
        val drive = Plot.drivewayHalf(scene)
        private val walls = scene.bounds.let { b -> PlanMask.over(b.min.x, b.min.z, b.max.x, b.max.z, 6.0, 0.14) }
        private val house: FloatArray
        private val low: FloatArray?

        init {
            val groundY = Plot.grade(scene)
            val decks = PlanMask(walls.x0, walls.z0, walls.step, walls.nx, walls.nz)
            for (o in scene.objects) if (o.hasGeometry && o.bounds.min.y < groundY + 0.8) {
                if (o.kind == "terrace" || o.kind == "platform" || o.levelId != scene.groundLevelId) decks.add(o) else walls.add(o)
            }
            walls.close(0.3)
            house = walls.signed()
            low = if (decks.inside.any { it }) decks.signed() else null
        }

        /** Metres from the level ground round all that is built, negative on it; past the mask it is counted from its side. */
        fun clear(px: Double, pz: Double): Double {
            val x = px.coerceIn(walls.x0 + walls.step, walls.x0 + (walls.nx - 1) * walls.step); val z = pz.coerceIn(walls.z0 + walls.step, walls.z0 + (walls.nz - 1) * walls.step)
            val near = min(walls.at(house, x, z) - APRON, if (low == null) 1e3 else walls.at(low, x, z) - TERRACE)
            return near + hypot(px - x, pz - z)
        }

        /** How far up or down the ground may go at a place of the plot before the bank would be too steep to stand. */
        fun most(at: Vec3) = min(Relief.HIGHEST, max(0.0, clear(at.x + cx, at.z + cz)) * STEEPEST)
    }

    /** What the owner's heights make of one plot, place by place: quick to make, for a finger that is still moving. */
    internal class Form(private val bed: Bed, private val plot: Plot, private val ways: FenceWays) {
        private val relief = plot.relief
        private val knots = plot.knots
        // The line of the fence as places, each with its height, and the edge of the land beyond it the same way.
        private val ax: DoubleArray; private val az: DoubleArray; private val af: DoubleArray
        private val bx: DoubleArray; private val bz: DoubleArray; private val bg: DoubleArray
        private val shaped: Boolean

        private class Hump(val x: Double, val z: Double, val r: Double, var by: Double) {
            fun at(px: Double, pz: Double): Double {
                val t = hypot(px - x, pz - z) / r
                return if (t >= 1) 0.0 else (1 - t * t).let { it * it * by }
            }
        }
        private val humps: List<Hump>
        val level: Boolean
        private val gates = listOfNotNull(ways.gate, ways.wicket).map { w -> ((w.a + w.b) * 0.5) to w.half }

        /**
         * How the land lies by itself: it wanders a little everywhere and swells here and there, level again at the
         * house, along the fence, and where the drive was paved.
         */
        private fun natural(px: Double, pz: Double, room: Double): Double {
            if (!relief.uneven) return 0.0
            val x = px + bed.cx; val z = pz + bed.cz
            val edge = min(plot.toFence(px, pz), if (relief.beyond > 0) plot.land.toFence(px, pz) else 1e3)
            val free = ease(edge / 3.0) * (ways.drive?.let { ease((it.distanceTo(x, z) - bed.drive) / 2.5) } ?: 1.0)
            if (free <= 0) return 0.0
            val broad = WorldNoise.value((x * 0.23).toFloat(), 41.5f, (z * 0.23).toFloat()); val less = WorldNoise.value((x * 0.61).toFloat(), 43.5f, (z * 0.61).toFloat())
            val swell = ease((WorldNoise.value((x * 0.155).toFloat(), 47.5f, (z * 0.155).toFloat()) - 0.08) / 0.62)
            return free * (TRACE * (0.78 * broad + 0.22 * less) * ease(room / 2.0) + SWELL * swell * ease(room / 4.0))
        }

        private fun held(at: Vec3, y: Double) = bed.most(at).let { y.coerceIn(-it, it) }

        init {
            val n = knots.size
            val near = DoubleArray(n) { i -> if (!relief.uneven) 0.0 else held(knots[i], relief.find(knots[i])?.y ?: 0.0) }
            val far = DoubleArray(n) { i -> if (relief.uneven && relief.beyond > 0) plot.outer(i).let { o -> relief.find(o)?.let { held(o, it.y) } } ?: near[i] else near[i] }
            shaped = near.any { it != 0.0 } || far.any { it != 0.0 }
            val lx = ArrayList<Double>(); val lz = ArrayList<Double>(); val lf = ArrayList<Double>(); val lg = ArrayList<Double>(); val ox = ArrayList<Double>(); val oz = ArrayList<Double>()
            if (shaped) for (i in 0 until n) {
                val j = (i + 1) % n
                val count = max(2, kotlin.math.ceil((knots[j] - knots[i]).length / 0.45).toInt())
                for (q in 0 until count) {
                    val t = q.toDouble() / count
                    val p = if (plot.round) plot.oval((i + t) * Math.PI / 4, FenceLine.RIM) else knots[i] + (knots[j] - knots[i]) * t
                    // Where the fence runs close by the house it has no room to go down.
                    val free = if (q == 0) 1.0 else ease(bed.clear(p.x + bed.cx, p.z + bed.cz) / 2.2)
                    val o = if (plot.round) plot.oval((i + t) * Math.PI / 4, FenceLine.RIM - relief.beyond) else plot.outer(i).let { it + (plot.outer(j) - it) * t }
                    ox += o.x; oz += o.z
                    lx += p.x; lz += p.z; lf += (near[i] + (near[j] - near[i]) * t) * free; lg += (far[i] + (far[j] - far[i]) * t) * free
                }
            }
            for (w in listOfNotNull(ways.gate, ways.wicket)) if (shaped) {
                val m = (w.a + w.b) * 0.5
                val mid = lx.indices.minBy { hypot(lx[it] - m.x, lz[it] - m.z) }.let { lf[it] }
                for (q in lx.indices) lf[q] += (mid - lf[q]) * (1 - ease((hypot(lx[q] - m.x, lz[q] - m.z) - w.half - 0.3) / 1.6))
            }
            ax = lx.toDoubleArray(); az = lz.toDoubleArray(); af = lf.toDoubleArray()
            bx = ox.toDoubleArray(); bz = oz.toDoubleArray(); bg = lg.toDoubleArray()

            val own = if (relief.uneven) own(plot) else emptyList()
            humps = own.map { p ->
                val room = bed.clear(p.x + bed.cx, p.z + bed.cz)
                val by = held(p, p.y) - bank(p.x, p.z, room) - natural(p.x, p.z, room)
                // As wide as it takes to be a slope, not a wall; next to the house narrower.
                Hump(p.x, p.z, max(1.2, (2.4 + 1.5 * abs(by)).coerceAtMost(max(1.2, room + 0.8))), by)
            }
            // Two that overlap share the ground between them: each place still comes out as high as it was set.
            repeat(12) { for ((i, h) in humps.withIndex()) {
                val room = bed.clear(h.x + bed.cx, h.z + bed.cz)
                val got = bank(h.x, h.z, room) + natural(h.x, h.z, room) + humps.sumOf { it.at(h.x, h.z) }
                h.by += 0.9 * (held(own[i], own[i].y) - got)
            } }
            level = !relief.uneven
        }

        private fun bank(px: Double, pz: Double, room: Double): Double {
            if (!shaped) return 0.0
            val inside = plot.inside(px, pz, FenceLine.RIM)
            if (inside && room <= 0) return 0.0
            val f = near(ax, az, af, px, pz)
            val off = plot.toFence(px, pz)
            if (inside) return f * ease(room / (room + off).coerceAtLeast(1e-6))
            if (relief.beyond <= 0) return f
            // At a corner the edge is further away than along a side: where one is between the two is what counts.
            val shore = plot.land.toFence(px, pz)
            val out = if (plot.land.inside(px, pz, FenceLine.RIM)) off / (off + shore).coerceAtLeast(1e-6) else 1.0
            return f + (near(bx, bz, bg, px, pz) - f) * ease(out)
        }

        /** What a line of places says of one beside it: the nearest say most. */
        private fun near(x: DoubleArray, z: DoubleArray, high: DoubleArray, px: Double, pz: Double): Double {
            var sum = 0.0; var h = 0.0
            for (q in x.indices) {
                val dx = px - x[q]; val dz = pz - z[q]
                val d = dx * dx + dz * dz + 0.004
                val w = 1 / (d * d)
                sum += w; h += w * high[q]
            }
            return h / sum
        }

        /** The height at a place of the plot; [room]: how far it is from the level ground round the house. */
        fun at(px: Double, pz: Double, room: Double = bed.clear(px + bed.cx, pz + bed.cz)): Double {
            if (room <= 0) return 0.0
            var h = bank(px, pz, room)
            if (humps.isNotEmpty()) { val by = ease(room / 0.8); for (q in humps) h += q.at(px, pz) * by }
            if (relief.uneven && !relief.sculpt.empty) h += relief.sculpt.at(px, pz) * open(px, pz, room)
            return (h + natural(px, pz, room)).coerceIn(-Relief.HIGHEST, Relief.HIGHEST)
        }

        /** How far the hand is free there: by the house and across an opening of the fence the ground stays as it is. */
        fun open(px: Double, pz: Double, room: Double = bed.clear(px + bed.cx, pz + bed.cz)): Double {
            var free = ease(room / 0.8)
            for ((m, half) in gates) free *= ease((hypot(px - m.x, pz - m.z) - half) / 1.4)
            return free
        }

        companion object {
            /** The heights of [plot] that belong to no corner. */
            fun own(plot: Plot) = plot.relief.points.filter { p ->
                fun same(q: Vec3) = hypot(q.x - p.x, q.z - p.z) < Relief.SAME
                plot.knots.none(::same) && plot.knots.indices.none { same(plot.outer(it)) }
            }
        }
    }
}
