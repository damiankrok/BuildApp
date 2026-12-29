package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * OWNER (1433): "może jakiś robot koszący trawę na okrągło ze stacją gdzieś, na gotowym domu".
 *
 * Where the mower of one garden is at every moment: out of its station by the house, across the lawn in straight lines
 * with a turn wherever something grows, stands or ends, back along the shortest way, a while on the charger, and again.
 * The round is worked out once, off the UI thread, from the lawn as it is drawn ([GroundMap]) and what is planted on it;
 * after that a place is a function of the house's own clock, as with everything else that walks there ([SceneryMotion]).
 */
internal class MowerRoute private constructor(private val t: FloatArray, private val x: FloatArray, private val z: FloatArray, private val yaw: FloatArray, /** The station: where its plate lies and which way it looks. */ val dock: SceneryPlacement, private val swath: Swath) {
    /** How long one round takes, milliseconds. */
    val roundMs: Long = (t.last() * 1000).toLong()

    fun at(clockMs: Long, y: Double): SceneryPlacement {
        val s = Math.floorMod(clockMs, roundMs) / 1000f
        var lo = 0; var hi = t.size - 1
        while (hi - lo > 1) { val m = (lo + hi) / 2; if (t[m] <= s) lo = m else hi = m }
        val k = if (t[hi] - t[lo] < 1e-4f) 1f else ((s - t[lo]) / (t[hi] - t[lo])).coerceIn(0f, 1f)
        return SceneryPlacement((x[lo] + (x[hi] - x[lo]) * k).toDouble(), y, (z[lo] + (z[hi] - z[lo]) * k).toDouble(), (yaw[lo] + turn(yaw[lo], yaw[hi]) * k).toDouble())
    }

    /** Whether it is on its way: not on the charger. */
    fun mows(clockMs: Long) = Math.floorMod(clockMs, roundMs) / 1000f < t.last() - CHARGE_S

    /** When each place of the lawn was mown in a round: per texel of the ground's picture, the moments in order. */
    private class Swath(val first: IntArray, val moments: FloatArray)

    /** How high the grass stands again, 0 just cut … 255 grown, over the ground's picture at [CUT] × [CUT]. */
    fun cut(clockMs: Long, into: java.nio.ByteBuffer) {
        val s = Math.floorMod(clockMs, roundMs) / 1000f; val round = t.last()
        for (c in 0 until CUT * CUT) {
            val from = swath.first[c]; val to = swath.first[c + 1]
            if (from == to) { into.put(c, -1); continue }
            var last = swath.moments[to - 1] - round
            for (i in from until to) if (swath.moments[i] <= s) last = swath.moments[i] else break
            into.put(c, (((s - last) / GROWN_S).coerceIn(0f, 1f).let { sqrt(it) } * 255f + 0.5f).toInt().toByte())
        }
    }

    companion object {
        /** DISPLAY ASSUMPTIONS: a machine 62 cm long that drives as fast as they do, seen from as far as a house is. */
        private const val SPEED = 0.55
        private const val TURN_DEG = 95.0
        private const val CLEAR = 0.44
        private const val ROUND_M = 210.0
        private const val CHARGE_S = 26f
        /** So long until grass that was cut has caught up with the rest; the picture is of this many texels a side. */
        private const val GROWN_S = 420f
        const val CUT = 128
        private const val STEP = 0.25
        private const val BLADE = 0.30
        /** Steeper than this no machine goes, metres to the metre. */
        private const val STEEP = 0.17

        private fun turn(a: Float, b: Float): Float { val d = (b - a) % 360f; return if (d > 180f) d - 360f else if (d < -180f) d + 360f else d }
        private fun h(i: Int) = Scenery.hash01(i * 7 + 19)

        /** The lawn as a machine sees it: metres from every place to the nearest thing it must not touch. */
        private class Lawn(map: GroundMap, lot: Scenery, bed: PlantBed, posts: List<com.buildplan.preview.math.Vec3>) {
            val x0 = map.west.toDouble(); val z0 = map.rear.toDouble()
            val nx = (1.0 / map.du / STEP).toInt(); val nz = (1.0 / map.dv / STEP).toInt()
            val clear = FloatArray(nx * nz)
            fun x(i: Int) = x0 + (i + 0.5) * STEP
            fun z(k: Int) = z0 + (k + 0.5) * STEP

            init {
                for (k in 0 until nz) for (i in 0 until nx) {
                    val x = x(i); val z = z(k)
                    val open = i > 0 && k > 0 && i < nx - 1 && k < nz - 1 && map.at(x, z, 2) > 0.75f && lot.terrain.steep(x, z) < STEEP
                    clear[k * nx + i] = if (open) 1e6f else 0f
                }
                for (p in bed.plants) block(lot.centreX + p.x, lot.centreZ + p.z, max(0.18, p.kind.foot * p.size))
                for (p in posts) block(p.x, p.z, 0.12)
                // Two sweeps of a chamfer: as good as the grid is.
                fun low(c: Int, d: Int, w: Float) { if (clear[d] + w < clear[c]) clear[c] = clear[d] + w }
                val a = STEP.toFloat(); val b = (STEP * 1.414).toFloat()
                for (k in 1 until nz - 1) for (i in 1 until nx - 1) { val c = k * nx + i; low(c, c - 1, a); low(c, c - nx, a); low(c, c - nx - 1, b); low(c, c - nx + 1, b) }
                for (k in nz - 2 downTo 1) for (i in nx - 2 downTo 1) { val c = k * nx + i; low(c, c + 1, a); low(c, c + nx, a); low(c, c + nx + 1, b); low(c, c + nx - 1, b) }
            }

            private fun block(x: Double, z: Double, r: Double) {
                val n = (r / STEP).toInt() + 1; val ci = ((x - x0) / STEP).toInt(); val ck = ((z - z0) / STEP).toInt()
                for (k in max(0, ck - n)..min(nz - 1, ck + n)) for (i in max(0, ci - n)..min(nx - 1, ci + n)) if (hypot(x(i) - x, z(k) - z) < r + STEP / 2) clear[k * nx + i] = 0f
            }

            fun cell(x: Double, z: Double) = ((z - z0) / STEP).toInt().coerceIn(0, nz - 1) * nx + ((x - x0) / STEP).toInt().coerceIn(0, nx - 1)
            fun at(x: Double, z: Double): Double {
                val u = ((x - x0) / STEP - 0.5).coerceIn(0.0, nx - 1.001); val w = ((z - z0) / STEP - 0.5).coerceIn(0.0, nz - 1.001)
                val i = floor(u).toInt(); val k = floor(w).toInt(); val a = u - i; val b = w - k; val c = k * nx + i
                return (clear[c] * (1 - a) + clear[c + 1] * a) * (1 - b) + (clear[c + nx] * (1 - a) + clear[c + nx + 1] * a) * b
            }
            fun open(ax: Double, az: Double, bx: Double, bz: Double, room: Double): Boolean {
                val n = (hypot(bx - ax, bz - az) / 0.12).toInt() + 1
                return (0..n).all { at(ax + (bx - ax) * it / n, az + (bz - az) * it / n) >= room }
            }

            /** The largest stretch of lawn it can drive about on without leaving it. */
            fun largest(): BooleanArray {
                val seen = IntArray(clear.size); var best = 0; var size = 0; var n = 0
                val queue = IntArray(clear.size)
                for (s in clear.indices) if (seen[s] == 0 && clear[s] >= CLEAR) {
                    n++; var head = 0; var tail = 0; queue[tail++] = s; seen[s] = n
                    while (head < tail) { val c = queue[head++]; for (d in intArrayOf(c - 1, c + 1, c - nx, c + nx)) if (d in seen.indices && seen[d] == 0 && clear[d] >= CLEAR) { seen[d] = n; queue[tail++] = d } }
                    if (tail > size) { size = tail; best = n }
                }
                return BooleanArray(seen.size) { best > 0 && seen[it] == best }
            }

            /** The shortest way over [ground] from one place to another, straightened. */
            fun way(ground: BooleanArray, ax: Double, az: Double, bx: Double, bz: Double): List<Pair<Double, Double>> {
                val from = IntArray(clear.size) { -1 }; val queue = IntArray(clear.size); var head = 0; var tail = 0
                val start = cell(bx, bz); val goal = cell(ax, az)
                queue[tail++] = start; from[start] = start
                while (head < tail && from[goal] < 0) {
                    val c = queue[head++]
                    for (d in intArrayOf(c - 1, c + 1, c - nx, c + nx, c - nx - 1, c - nx + 1, c + nx - 1, c + nx + 1)) if (d in from.indices && from[d] < 0 && ground[d]) { from[d] = c; queue[tail++] = d }
                }
                if (from[goal] < 0) return listOf(bx to bz)
                val cells = ArrayList<Pair<Double, Double>>(); var c = goal
                while (c != start) { cells += x(c % nx) to z(c / nx); c = from[c] }
                cells += bx to bz
                val out = ArrayList<Pair<Double, Double>>(); var px = ax; var pz = az; var i = 0
                while (i < cells.size) {
                    var j = cells.size - 1
                    while (j > i && !open(px, pz, cells[j].first, cells[j].second, CLEAR - 0.08)) j--
                    out += cells[j]; px = cells[j].first; pz = cells[j].second; i = j + 1
                }
                return out
            }
        }

        /** Null where there is no lawn worth a machine. */
        fun of(map: GroundMap, lot: Scenery, bed: PlantBed, posts: List<com.buildplan.preview.math.Vec3>, houseX: Double, houseZ: Double, keepOff: (Double, Double) -> Double): MowerRoute? {
            val lawn = Lawn(map, lot, bed, posts)
            val ground = lawn.largest()
            if (ground.count { it } * STEP * STEP < 25) return null
            // By the house, with its back to it, off the ways people walk and drive.
            val home = ground.indices.filter { ground[it] && lawn.clear[it] < 0.80f }.minByOrNull { c ->
                val x = lawn.x(c % lawn.nx); val z = lawn.z(c / lawn.nx)
                hypot(x - houseX, z - houseZ) + 6 * max(0.0, 2.2 - keepOff(x, z)) + 0.6 * h(c)
            } ?: return null
            val hx = lawn.x(home % lawn.nx); val hz = lawn.z(home / lawn.nx)
            val e = 0.35
            var ox = lawn.at(hx + e, hz) - lawn.at(hx - e, hz); var oz = lawn.at(hx, hz + e) - lawn.at(hx, hz - e)
            hypot(ox, oz).let { l -> if (l < 1e-3) { ox = 0.0; oz = 1.0 } else { ox /= l; oz /= l } }
            val out = Math.toDegrees(atan2(ox, oz))
            // It stands in it nose first and backs out.
            val gate = (3 downTo 1).map { 0.45 * it }.firstOrNull { lawn.open(hx, hz, hx + ox * it, hz + oz * it, CLEAR - 0.05) } ?: 0.45
            val gx = hx + ox * gate; val gz = hz + oz * gate

            val t = ArrayList<Float>(); val x = ArrayList<Float>(); val z = ArrayList<Float>(); val yaw = ArrayList<Float>()
            fun knot(at: Double, px: Double, pz: Double, deg: Double) { t += at.toFloat(); x += px.toFloat(); z += pz.toFloat(); yaw += deg.toFloat() }
            var now = 0.0; var px = hx; var pz = hz; var way = out + 180
            knot(0.0, px, pz, way)
            fun face(deg: Double) { val d = turn(way.toFloat(), deg.toFloat()).toDouble(); if (abs(d) < 1) return; now += abs(d) / TURN_DEG; way += d; knot(now, px, pz, way) }
            fun go(qx: Double, qz: Double, back: Boolean = false) {
                val l = hypot(qx - px, qz - pz); if (l < 0.02) return
                if (!back) face(Math.toDegrees(atan2(qx - px, qz - pz)))
                now += l / SPEED; px = qx; pz = qz; knot(now, px, pz, way)
            }
            go(gx, gz, back = true)
            var gone = 0.0; var n = 0; var stuck = 0
            var heading = out + 60 * (h(3) - 0.5)
            while (gone < ROUND_M && n < 400 && stuck < 40) {
                n++
                val dx = sin(heading * PI / 180); val dz = cos(heading * PI / 180)
                var l = 0.0
                while (l < 24 && lawn.at(px + dx * (l + 0.1), pz + dz * (l + 0.1)) >= CLEAR && ground[lawn.cell(px + dx * (l + 0.1), pz + dz * (l + 0.1))]) l += 0.1
                if (l > 0.35) { go(px + dx * l, pz + dz * l); gone += l; stuck = 0 } else stuck++
                // Away from what stopped it, never quite the way it came.
                heading += (if (h(n * 3) < 0.5) -1 else 1) * (105 + 80 * h(n * 3 + 1))
            }
            for ((qx, qz) in lawn.way(ground, px, pz, gx, gz)) go(qx, qz)
            go(hx, hz)
            face(out + 180)
            now += CHARGE_S; knot(now, px, pz, way)
            // The round closes on the heading it began with.
            yaw[yaw.size - 1] = yaw[yaw.size - 2]
            val back = SceneryPlacement(hx - ox * 0.12, 0.0, hz - oz * 0.12, out)
            val moments = swath(map, t, x, z)
            return MowerRoute(t.toFloatArray(), x.toFloatArray(), z.toFloatArray(), yaw.toFloatArray(), back, moments)
        }

        private fun swath(map: GroundMap, t: List<Float>, x: List<Float>, z: List<Float>): Swath {
            val passes = arrayOfNulls<ArrayList<Float>>(CUT * CUT)
            val sx = 1.0 / map.du / CUT; val sz = 1.0 / map.dv / CUT
            val ri = (BLADE / sx).toInt() + 1; val rk = (BLADE / sz).toInt() + 1
            for (i in 1 until t.size) {
                val l = hypot(x[i] - x[i - 1], z[i] - z[i - 1]); val n = (l / 0.15f).toInt()
                for (j in 0..n) {
                    val a = if (n == 0) 0f else j / n.toFloat(); val px = x[i - 1] + (x[i] - x[i - 1]) * a; val pz = z[i - 1] + (z[i] - z[i - 1]) * a
                    val s = t[i - 1] + (t[i] - t[i - 1]) * a
                    val ci = ((px - map.west) / sx).toInt(); val ck = ((pz - map.rear) / sz).toInt()
                    for (k in max(0, ck - rk)..min(CUT - 1, ck + rk)) for (c in max(0, ci - ri)..min(CUT - 1, ci + ri)) {
                        if (hypot(map.west + (c + 0.5) * sx - px, map.rear + (k + 0.5) * sz - pz) > BLADE) continue
                        val list = passes[k * CUT + c] ?: ArrayList<Float>(4).also { passes[k * CUT + c] = it }
                        // One moment to a pass: when its blades came over the place.
                        if (list.isEmpty() || s - list.last() > 1.5f) list += s
                    }
                }
            }
            val first = IntArray(CUT * CUT + 1)
            for (c in passes.indices) first[c + 1] = first[c] + (passes[c]?.size ?: 0)
            val moments = FloatArray(first.last()); var m = 0
            for (p in passes) p?.forEach { moments[m++] = it }
            return Swath(first, moments)
        }
    }
}

/** The mower of a lot, known once its lawn is: until then neither it nor its station is there. */
internal class MowerWay { @Volatile var route: MowerRoute? = null }
