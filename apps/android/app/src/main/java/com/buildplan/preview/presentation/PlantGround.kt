package com.buildplan.preview.presentation

import com.buildplan.preview.scene.ModelScene
import kotlin.math.*

/**
 * Where something can stand on one plot: inside the fence, clear of everything the house puts on the ground, of the
 * drive, the footpath and its lamps, and of the wicket's swing. All in metres from the centre of the model.
 */
internal class PlantGround(scene: ModelScene, lot: Garden) {
    val plot = lot.spec
    val groundY = lot.scenery.groundY
    /** How the ground lies: whatever is under a finger is on it. */
    val terrain = lot.scenery.terrain
    val scenery = lot.scenery
    val centreX = lot.scenery.centreX
    val centreZ = lot.scenery.centreZ
    private val house = Footprint.of(scene, groundY)
    private val drive = Plot.driveway(scene, plot)
    private val driveHalf = Plot.drivewayHalf(scene)
    private val path = lot.scenery.path
    private val lamps = lot.exterior.garden.filter { it.kind == FixtureKind.BOLLARD }.map { it.mount }
    private val swing = lot.swing

    /** Bare lawn with [clear] metres to spare on every side. */
    fun open(x: Double, z: Double, clear: Double, walls: Double = clear): Boolean {
        // On either side of the fence, clear of its posts, as far as the land goes.
        if (!plot.inside(x, z, FenceLine.RIM + 0.07 + clear) && (plot.relief.beyond <= 0 || !plot.land.inside(x, z, FenceLine.RIM + 0.07 + clear) || plot.inside(x, z) || plot.toFence(x, z) < 0.07 + clear)) return false
        val wx = centreX + x
        val wz = centreZ + z
        if (house.distance(wx, wz) < walls) return false
        if (drive != null && drive.distanceTo(wx, wz) < driveHalf + clear) return false
        if (path != null && path.distanceTo(wx, wz) < Scenery.PATH_WIDTH_M / 2 + clear) return false
        if (swing != null && hypot(swing.x - wx, swing.z - wz) < swing.y + clear) return false
        return lamps.none { hypot(it.x - wx, it.z - wz) < 0.14 + clear }
    }

    /** A tree keeps half its crown off the walls, so it never grows into the house. */
    private fun fits(p: Plant): Boolean {
        val foot = p.kind.foot * p.size
        return p.everyFoot { x, z -> open(x, z, foot, if (p.kind.tree) p.spread * 0.75 else foot + 0.06) }
    }

    /** Crowns may meet, two plants may not grow from one spot. */
    private fun apart(p: Plant, o: Plant, room: Double) =
        o.seed == p.seed || hypot(p.x - o.x, p.z - o.z) >= max(0.6 * (p.kind.foot * p.size + o.kind.foot * o.size), room * (p.spread + o.spread))

    /** [room] asks for more: 1 keeps the crowns from touching. */
    fun allows(p: Plant, others: List<Plant> = emptyList(), room: Double = 0.0) = others.all { apart(p, it, room) } && fits(p)

    /** [p] at the allowed place nearest to where it is, itself when that is allowed; null when the plot has none left. */
    fun nearest(p: Plant, others: List<Plant> = emptyList(), room: Double = 0.0): Plant? {
        if (allows(p, others, room)) return p
        val far = hypot(plot.land.width, plot.land.depth) + hypot(p.x - plot.offsetX, p.z - plot.offsetZ)
        if (!far.isFinite()) return null
        var r = 0.0
        while (r < far) {
            r += if (r < 6) 0.12 else 0.3
            val n = ceil(2 * PI * r / 0.35).toInt().coerceIn(8, 160)
            for (i in 0 until n) {
                val a = 2 * PI * i / n
                val at = p.copy(x = p.x + r * cos(a), z = p.z + r * sin(a)).snapped()
                if (allows(at, others, room)) return at
            }
        }
        return null
    }

    /** The whole garden on this plot. What stands where it may is untouched, the rest steps aside, each to its nearest place. */
    fun settle(bed: PlantBed): PlantBed {
        val kept = bed.plants.filterTo(ArrayList()) { fits(it) }
        if (kept.size == bed.plants.size) return bed
        val moved = HashMap<Int, Plant>()
        for (p in bed.plants) if (p !in kept) nearest(p, kept)?.let { kept += it; moved[p.seed] = it }
        val standing = kept.mapTo(HashSet()) { it.seed }
        return PlantBed(bed.plants.mapNotNull { p -> moved[p.seed] ?: p.takeIf { it.seed in standing } })
    }
}

/**
 * What the house covers from the lawn up to a man's height, walls, terraces and steps alike, as a map of distances.
 * Taken from the triangles, so a courtyard is lawn even when one slab object reaches round it. Without [paving], what one
 * may drive or walk over is left out.
 */
internal class Footprint private constructor(scene: ModelScene, groundY: Double, paving: Boolean) {
    private val owner = java.lang.ref.WeakReference(scene)
    private val x0 = scene.bounds.min.x - MARGIN
    private val z0 = scene.bounds.min.z - MARGIN
    private val nx = (ceil((scene.bounds.size.x + 2 * MARGIN) / CELL).toInt() + 1).coerceIn(2, 1200)
    private val nz = (ceil((scene.bounds.size.z + 2 * MARGIN) / CELL).toInt() + 1).coerceIn(2, 1200)
    private val gap = FloatArray(nx * nz)

    init {
        val taken = BooleanArray(nx * nz)
        fun mark(x: Double, z: Double) {
            val i = ((x - x0) / CELL).roundToInt()
            val k = ((z - z0) / CELL).roundToInt()
            if (i in 0 until nx && k in 0 until nz) taken[k * nx + i] = true
        }
        for (o in scene.objects) {
            if (!paving && o.kind == "terrace" && o.bounds.max.y < groundY + 0.35 && o.parts.any { p -> p.materialId?.let { scene.materials[it] }?.finishClass == "PAVING" }) continue
            if (!o.hasGeometry || o.bounds.min.y > groundY + TALL || o.bounds.max.y < groundY + LOW) continue
            val p = o.positions
            for (t in 0 until p.size / 9 * 9 step 9) {
                val lo = min(p[t + 1], min(p[t + 4], p[t + 7]))
                val hi = max(p[t + 1], max(p[t + 4], p[t + 7]))
                if (lo > groundY + TALL || hi < groundY + LOW) continue
                val ax = p[t].toDouble(); val az = p[t + 2].toDouble()
                val ux = p[t + 3] - ax; val uz = p[t + 5] - az
                val vx = p[t + 6] - ax; val vz = p[t + 8] - az
                // Even steps along both sides of the triangle, half a cell apart, cover it and its edges.
                val n = ceil(max(hypot(ux, uz), max(hypot(vx, vz), hypot(ux - vx, uz - vz))) / (CELL * 0.5)).toInt().coerceIn(1, 2400)
                for (i in 0..n) for (k in 0..n - i) mark(ax + (ux * i + vx * k) / n, az + (uz * i + vz * k) / n)
            }
        }
        closeRooms(taken)
        distances(taken)
    }

    /** What cannot be reached from outside is indoors, floor or no floor. */
    private fun closeRooms(taken: BooleanArray) {
        val outside = BooleanArray(taken.size)
        val queue = IntArray(taken.size)
        var head = 0
        var tail = 0
        fun visit(i: Int, k: Int) {
            val at = k * nx + i
            if (i in 0 until nx && k in 0 until nz && !outside[at] && !taken[at]) { outside[at] = true; queue[tail++] = at }
        }
        visit(0, 0)
        while (head < tail) {
            val at = queue[head++]
            val i = at % nx
            val k = at / nx
            visit(i - 1, k); visit(i + 1, k); visit(i, k - 1); visit(i, k + 1)
        }
        for (i in taken.indices) taken[i] = !outside[i]
    }

    /** The exact distance to the nearest taken cell: rows first, then the lower envelope of parabolas down each column. */
    private fun distances(taken: BooleanArray) {
        val far = (nx + nz).toFloat()
        for (k in 0 until nz) {
            var d = far
            for (i in 0 until nx) { d = if (taken[k * nx + i]) 0f else d + 1; gap[k * nx + i] = min(d, far) }
            d = far
            for (i in nx - 1 downTo 0) { d = if (taken[k * nx + i]) 0f else d + 1; gap[k * nx + i] = min(d, gap[k * nx + i]) }
        }
        val f = DoubleArray(nz)
        val v = IntArray(nz)
        val z = DoubleArray(nz + 1)
        for (i in 0 until nx) {
            for (k in 0 until nz) f[k] = gap[k * nx + i].toDouble().pow(2)
            var n = 0
            v[0] = 0; z[0] = Double.NEGATIVE_INFINITY; z[1] = Double.POSITIVE_INFINITY
            for (q in 1 until nz) {
                var s: Double
                while (true) {
                    val r = v[n]
                    s = (f[q] + q * q - f[r] - r * r) / (2.0 * (q - r))
                    if (s > z[n]) break
                    n--
                }
                n++
                v[n] = q; z[n] = s; z[n + 1] = Double.POSITIVE_INFINITY
            }
            n = 0
            for (q in 0 until nz) {
                while (z[n + 1] < q) n++
                gap[q * nx + i] = (sqrt((q - v[n]).toDouble().pow(2) + f[v[n]]) * CELL).toFloat()
            }
        }
    }

    fun distance(x: Double, z: Double): Double {
        val i = ((x - x0) / CELL).roundToInt()
        val k = ((z - z0) / CELL).roundToInt()
        return if (i in 0 until nx && k in 0 until nz) gap[k * nx + i].toDouble() else MARGIN
    }

    companion object {
        private const val CELL = 0.12
        private const val MARGIN = 3.0
        private const val LOW = 0.03
        private const val TALL = 1.9
        private val last = arrayOfNulls<Footprint>(2)

        /** The house does not change while its plot is being reshaped: one map serves every draft. */
        fun of(scene: ModelScene, groundY: Double, paving: Boolean = true): Footprint {
            val k = if (paving) 0 else 1
            synchronized(last) { last[k]?.takeIf { it.owner.get() === scene }?.let { return it } }
            return Footprint(scene, groundY, paving).also { synchronized(last) { last[k] = it } }
        }
    }
}
