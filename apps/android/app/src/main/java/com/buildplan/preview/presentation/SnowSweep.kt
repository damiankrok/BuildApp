package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import java.util.Random
import kotlin.math.*

/**
 * OWNER (1422): "po stuknięciu na podjazd powinien się odśnieżyć tak, aby śnieg spadł z wyspy, tak samo z płyt chodnikowych
 * i tarasu, koło tarasu po odśnieżeniu powinna pojawić się kupka śniegu, w jaką on poleci". Which places of one plot can be
 * cleared by a touch, when the front of the clearing comes to each spot of them, and where the snow ends.
 *
 * It is one picture seen from above, four bytes a texel: when the front is there (0: never), whose place it is, and how
 * high a heap stands there afterwards. `snow.mat` reads it with one clock a place, so a clearing touches no vertex. A
 * terrace is cleared by the very wave that runs over its boards ([DeckRipple]); the path and the drive from the house on.
 * What the drive carries goes over the edge of the island.
 */
internal class SnowSweep private constructor(scene: ModelScene, garden: Garden) {
    /** One place that is cleared at once. [id]: the terrace, or [DRIVE], [PATH]. */
    inner class Region(val id: String, val number: Int, val durationMs: Long, private val order: (Double, Double) -> Double) {
        internal val mine = ArrayList<Int>()
        internal val heap = ArrayList<Int>()
        /** Where its snow goes over the rim, and which way; null for a place that leaves a heap. */
        internal var rim: Triple<Vec3, Vec3, Double>? = null
        /** Its middle. */
        val at: Vec3 by lazy { if (mine.isEmpty()) Vec3(0.0, groundY, 0.0) else Vec3(mine.sumOf(::x) / mine.size, groundY, mine.sumOf(::z) / mine.size).let(lie::lift) }
        fun at(x: Double, z: Double) = order(x, z).coerceIn(0.0, 1.0)
        /** The middle of what the front is over at [share] of its way, for the ear. */
        fun front(share: Float): Vec3? {
            var n = 0; var x = 0.0; var z = 0.0
            for (c in mine) if (abs((pixels[c * 4].toInt() and 255) / 255f - share) < 0.05f) { x += x(c); z += z(c); n++ }
            return if (n == 0) null else lie.lift(Vec3(x / n, groundY, z / n))
        }
        /** The lumps and the powder it throws; worked out off the main thread. */
        fun lumps(): List<RoofBurst> = Throwing(this).all()
    }

    val groundY = garden.scenery.groundY
    private val plot = garden.spec
    private val land = plot.land
    private val lie = garden.scenery.terrain
    val west = garden.scenery.centreX - land.west - RIM
    val rear = garden.scenery.centreZ - land.rear - RIM
    private val stepX = (land.width + 2 * RIM) / SIZE
    private val stepZ = (land.depth + 2 * RIM) / SIZE
    val du = (1 / (stepX * SIZE)).toFloat()
    val dv = (1 / (stepZ * SIZE)).toFloat()
    val pixels = ByteArray(4 * SIZE * SIZE)
    val regions: List<Region>

    private fun x(c: Int) = west + (c % SIZE + 0.5) * stepX
    private fun z(c: Int) = rear + (c / SIZE + 0.5) * stepZ
    private fun cell(x: Double, z: Double): Int {
        val i = floor((x - west) / stepX).toInt(); val k = floor((z - rear) / stepZ).toInt()
        return if (i in 0 until SIZE && k in 0 until SIZE) k * SIZE + i else -1
    }

    init {
        val found = ArrayList<Region>()
        val low = scene.objects.filter { it.hasGeometry && it.kind in PLACES && it.bounds.max.y < groundY + LOW_M }.sortedByDescending { it.bounds.size.x * it.bounds.size.z }
        val b = scene.bounds
        val house = PlanMask.over(b.min.x, b.min.z, b.max.x, b.max.z, 3.0, 0.12)
        for (o in scene.objects) if (o.hasGeometry && o.levelId == scene.groundLevelId && (o.kind == "wall" || o.kind == "room" || o.kind == "slab")) house.add(o)
        house.close(0.3)
        val walls = house.signed()
        fun wall(x: Double, z: Double) = if (x < house.x0 || z < house.z0 || x > house.x0 + house.nx * house.step || z > house.z0 + house.nz * house.step) 9.0 else house.at(walls, x, z)

        val decks = ArrayList<Pair<Region, (Double, Double) -> Double>>()
        for (o in low.take(MOST - 2)) {
            val mask = PlanMask.over(o.bounds.min.x, o.bounds.min.z, o.bounds.max.x, o.bounds.max.z, 2.0, 0.08)
            mask.add(o)
            if (mask.inside.none { it }) continue
            val edge = mask.signed()
            val wave = DeckRipple(o)
            val r = Region(o.id, found.size, wave.durationMs, wave::crossing)
            found += r
            decks += r to { x, z -> if (x < mask.x0 || z < mask.z0 || x > mask.x0 + mask.nx * mask.step || z > mask.z0 + mask.nz * mask.step) 9.0 else mask.at(edge, x, z) }
        }
        fun lane(id: String, axis: PathAxis?, half: Double, past: Double): Pair<Region, (Double, Double) -> Double>? {
            if (axis == null) return null
            val n = max(2, ceil((axis.length + past) / 0.3).toInt())
            // Beyond its end it goes straight on.
            val end = axis.at(axis.length, 0.0); val before = axis.at(max(0.0, axis.length - 0.2), 0.0)
            val ahead = Vec3(end.x - before.x, 0.0, end.z - before.z).normalized()
            val line = List(n + 1) { i -> val s = (axis.length + past) * i / n; if (s <= axis.length) axis.at(s, 0.0).let { Vec3(it.x, 0.0, it.z) } else Vec3(end.x, 0.0, end.z) + ahead * (s - axis.length) }
            fun nearest(x: Double, z: Double): Pair<Double, Double> {
                var best = Double.MAX_VALUE; var at = 0.0
                for (i in 0 until n) {
                    val e = line[i + 1] - line[i]; val px = x - line[i].x; val pz = z - line[i].z
                    val t = ((px * e.x + pz * e.z) / (e.x * e.x + e.z * e.z).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
                    val d = hypot(px - e.x * t, pz - e.z * t)
                    if (d < best) { best = d; at = (i + t) / n }
                }
                return best to at
            }
            val r = Region(id, found.size, laneMs(axis.length, past)) { x, z ->
                // Not a ruler's edge: the front bulges and frays as it goes.
                LANE_FROM + LANE_SHARE * nearest(x, z).second + 0.03 * PlanMask.lumps(x * 0.9, 2.5, z * 0.9)
            }
            if (past > 0) r.rim = Triple(line.last(), ahead, half)
            found += r
            // Past its end the snow flies, but the grass there keeps its own.
            val paved = (axis.length + 0.05) / (axis.length + past)
            return r to { x, z -> nearest(x, z).let { (d, at) -> if (past > 0 && at > paved) 9.0 else d - half } }
        }
        val path = lane(PATH, garden.scenery.path, Scenery.PATH_WIDTH_M / 2 - 0.02, past(PATH))
        val drive = lane(DRIVE, Plot.driveway(scene, plot), Plot.drivewayHalf(scene) - 0.24, past(DRIVE))
        val lanes = listOfNotNull(path, drive)
        val brow = Brow.of(plot)
        fun edge(ways: List<Pair<Region, (Double, Double) -> Double>>, x: Double, z: Double) = ways.map { (r, d) -> r to d(x, z) }.minByOrNull { it.second }

        for (k in 0 until SIZE) {
            val pz = rear + (k + 0.5) * stepZ
            val spans = brow.spans(pz - garden.scenery.centreZ)
            for (i in 0 until SIZE) {
                val px = west + (i + 0.5) * stepX
                val c = k * SIZE + i
                val deck = edge(decks, px, pz)
                val way = edge(lanes, px, pz)
                val on = if (deck != null && deck.second < 0.03) deck.first else if (way != null && way.second < 0.0) way.first else null
                if (on != null) {
                    pixels[4 * c] = (1 + on.at(px, pz) * 254).roundToInt().toByte()
                    pixels[4 * c + 1] = on.number.toByte()
                    on.mine += c
                    continue
                }
                // Heaps lie on the grass beside what was cleared, never against a wall, on the drive or over the rim.
                if (spans.count { it < px - garden.scenery.centreX } % 2 != 1 || wall(px, pz) < 0.35) continue
                if (!plot.inside(px - garden.scenery.centreX, pz - garden.scenery.centreZ, 0.25)) continue
                fun heap(r: Region, d: Double, middle: Double, half: Double, high: Double) {
                    val across = 1 - ((d - middle) / half).pow(2)
                    if (across <= 0) return
                    val lump = (0.5 + 0.85 * PlanMask.lumps(px * 0.55 + 3 * r.number, 1.5, pz * 0.55)).coerceIn(0.0, 1.0)
                    val v = high * across.pow(1.2) * (0.22 + 0.78 * lump * lump * (3 - 2 * lump)) * (0.88 + 0.24 * PlanMask.lumps(px * 2.6, 7.5, pz * 2.6))
                    val byte = (v * 255).roundToInt().coerceIn(0, 255)
                    if (byte < 6) return
                    pixels[4 * c] = (1 + min(1.0, r.at(px, pz) + 350.0 / r.durationMs) * 254).roundToInt().toByte()
                    pixels[4 * c + 1] = r.number.toByte()
                    pixels[4 * c + 2] = byte.toByte()
                    if (byte > 70) r.heap += c
                }
                val free = drive?.second?.invoke(px, pz) ?: 9.0
                if (free < 0.25) continue
                if (deck != null && deck.second < 1.5 && (way == null || way.second > 0.1)) heap(deck.first, deck.second, 0.72, 0.68, 1.0)
                else if (path != null) path.second(px, pz).let { d -> if (d < 0.75) heap(path.first, d, 0.36, 0.34, 0.45) }
            }
        }
        regions = found
    }

    /** Nothing that is cleared, and no heap, lies higher than this in the world. */
    val top: Double by lazy { groundY + LOW_M + 0.15 + (regions.flatMap { it.mine + it.heap }.maxOfOrNull { lie.at(x(it), z(it)) } ?: 0.0).coerceAtLeast(0.0) }

    /** The place whose surface ([x], [z]) is on, or null. */
    fun regionAt(x: Double, z: Double): Region? = cell(x, z).let { c -> if (c < 0 || pixels[4 * c].toInt() == 0 || pixels[4 * c + 2].toInt() != 0) null else regions[pixels[4 * c + 1].toInt()] }

    /** How much of its snow has been taken from ([x], [z]) at [clocks]: what walks there stands on what is left. */
    fun taken(x: Double, z: Double, clocks: FloatArray): Float {
        val c = cell(x, z)
        if (c < 0 || pixels[4 * c].toInt() == 0 || pixels[4 * c + 2].toInt() != 0) return 0f
        val clock = clocks[pixels[4 * c + 1].toInt()]
        return if (clock <= 0f) 0f else if (clock >= DONE) 1f - (clock - DONE) else ((clock - ((pixels[4 * c].toInt() and 255) - 1) / 254f) / 0.05f).coerceIn(0f, 1f)
    }

    /** What flies while a place is cleared: every lump knows where it lands before it leaves. */
    private inner class Throwing(private val r: Region) {
        private val dice = Random(9_157L + r.number)
        private fun even(a: Double, b: Double) = a + (b - a) * dice.nextDouble()
        private fun tailed(least: Double, most: Double, a: Double): Double = least * (1 - dice.nextDouble() * (1 - (least / most).pow(a))).pow(-1 / a)
        private val seconds = r.durationMs / 1000.0
        private val wind = r.rim?.second?.times(0.9) ?: Vec3.ZERO
        private val area = r.mine.size * stepX * stepZ

        private fun piece(p: Vec3, born: Double, v: Vec3, k: Double, lands: Double, end: Double, size: Double, n: Vec3) = floatArrayOf(
            p.x.toFloat(), p.y.toFloat(), p.z.toFloat(), born.toFloat(), v.x.toFloat(), v.y.toFloat(), v.z.toFloat(), k.toFloat(),
            lands.toFloat(), lands.toFloat(), end.toFloat(), size.toFloat(), n.x.toFloat(), n.y.toFloat(), n.z.toFloat(), dice.nextFloat())

        private fun spot() = r.mine[dice.nextInt(r.mine.size)]
        private fun place(c: Int) = Vec3(x(c) + even(-0.5, 0.5) * stepX, groundY + 0.08, z(c) + even(-0.5, 0.5) * stepZ).let(lie::lift)
        private fun leaves(c: Int) = ((pixels[4 * c].toInt() and 255) - 1) / 254.0 * seconds

        /** The throw that comes down at [to] after [t] seconds, with drag [k]: the flight of [RoofBurst] solved for its start. */
        private fun aimed(p: Vec3, to: Vec3, k: Double, t: Double): Vec3 {
            val end = wind * (k / (k + 1.5)) + Vec3(0.0, -RoofBurst.GRAVITY / k, 0.0)
            return end + (to - p - end * t) * (k / (1 - exp(-k * t)))
        }

        private fun lump(size: Double): FloatArray {
            val c = spot()
            val p = place(c)
            val born = leaves(c) + even(-0.05, 0.12)
            val k = 0.25 + 0.5 * (1 - size / LARGEST) * dice.nextDouble()
            val rim = r.rim
            if (rim != null) {
                val (end, way, half) = rim
                val side = Vec3(-way.z, 0.0, way.x)
                // Half of all goes over the rim at the last, in one fall.
                if (dice.nextInt(2) == 0) return piece(lie.lift(end) + side * even(-half, half) + Vec3.UP * (groundY + even(0.0, 0.25)) - way * even(0.0, 0.8), seconds * even(0.80, 1.06),
                    way * even(0.9, 3.2) + Vec3.UP * even(0.2, 1.9) + side * even(-0.5, 0.5), k, NEVER, even(2.6, 3.6), size, Vec3.UP)
                val t = even(0.35, 0.8)
                return piece(p, born, aimed(p, p + way * even(0.8, 2.6) + side * even(-0.3, 0.3), k, t), k, t, t, size, Vec3.UP)
            }
            val goal = if (r.heap.isEmpty()) null else List(7) { r.heap[dice.nextInt(r.heap.size)] }.minBy { h -> hypot(x(h) - p.x, z(h) - p.z) }
            val to = if (goal == null) p + Vec3(even(-1.4, 1.4), 0.0, even(-1.4, 1.4)) else place(goal) + Vec3.UP * even(0.0, 0.3)
            val t = 0.5 + 0.17 * (to - p).length + even(-0.06, 0.14)
            return piece(p, born, aimed(p, to, k, t), k, t, t, size, Vec3.UP)
        }

        fun all(): List<RoofBurst> {
            if (r.mine.isEmpty()) return emptyList()
            val lumps = List(min(420, (area * 9).roundToInt().coerceAtLeast(30))) { lump(tailed(0.05, LARGEST, 1.2)) } +
                List(min(900, (area * 20).roundToInt().coerceAtLeast(60))) { lump(tailed(0.014, 0.05, 0.9)) }
            val veils = List(min(110, (area * 2.2).roundToInt().coerceAtLeast(16))) { i ->
                val rim = r.rim
                if (rim != null && i % 3 == 0) {
                    val side = Vec3(-rim.second.z, 0.0, rim.second.x)
                    piece(lie.lift(rim.first) + side * even(-rim.third, rim.third) + Vec3.UP * (groundY + 0.1), seconds * even(0.82, 1.1), rim.second * even(1.0, 2.6) + Vec3.UP * even(-0.6, 0.8), even(0.9, 1.6), NEVER, even(2.0, 3.4), even(0.6, 1.1), Vec3(0.3, even(0.14, 0.28), 0.9))
                } else {
                    val c = spot()
                    val a = lumps[dice.nextInt(lumps.size)]
                    if (i % 3 == 1 && a[RoofBurst.END] < NEVER) {
                        // A puff where a lump comes down on the heap.
                        val t = a[RoofBurst.END].toDouble()
                        val at = RoofBurst.flight(wind, Vec3(a[0].toDouble(), a[1].toDouble(), a[2].toDouble()), Vec3(a[4].toDouble(), a[5].toDouble(), a[6].toDouble()), a[7].toDouble(), 1.0, t)
                        piece(at + Vec3.UP * 0.1, a[RoofBurst.BORN] + t, Vec3(even(-0.5, 0.5), 0.8, even(-0.5, 0.5)), 2.6, NEVER, even(1.0, 2.0), even(0.25, 0.5), Vec3(0.6, 0.06, 0.8))
                    } else piece(place(c), leaves(c), Vec3(even(-0.5, 0.5), even(0.9, 1.9), even(-0.5, 0.5)) + wind, even(1.6, 2.6), NEVER, even(1.6, 3.2), even(0.4, 0.9), Vec3(0.0, even(0.05, 0.12), 1.0))
                }
            }
            java.util.Collections.shuffle(lumps as MutableList<FloatArray>, dice)
            return listOf(RoofBurst.thrown(RoofBurst.Kind.CHUNKS, wind, lumps), RoofBurst.thrown(RoofBurst.Kind.POWDER, wind, veils))
        }
    }

    /** What has been cleared since it last snowed: one clock a place. Runs on the frame clock; at rest it hands out the same numbers. */
    class Clearing {
        private class Cleared(val startMs: Long, val durationMs: Long, val depth: Float, var fresh: Float = 0f)

        private val done = HashMap<Int, Cleared>()
        /** By place: 0 untouched, up to 1.3 the front's way, from [DONE] on cleared with so much new snow on it. */
        val clocks = FloatArray(MOST)
        val any get() = done.isNotEmpty()
        private var lastMs = 0L

        /** False when it is clear already. */
        fun start(r: Region, now: Long, depth: Float, atOnce: Boolean): Boolean {
            val was = done[r.number]
            if (was != null && was.fresh < 0.35f) return false
            done[r.number] = Cleared(if (atOnce) now - 2 * r.durationMs else now, r.durationMs, depth)
            return true
        }

        fun running(number: Int, now: Long): Float? = done[number]?.let { (now - it.startMs).toFloat() / it.durationMs }?.takeIf { it < ENDS }

        /** [falls]: how hard it snows now, 0..1. True when a number has changed. */
        fun step(now: Long, depth: Float, falls: Float): Boolean {
            val dt = (now - lastMs).coerceIn(0, 50) / 1000f
            lastMs = now
            if (depth <= 0.002f) done.clear()
            var changed = false
            val all = done.entries.iterator()
            while (all.hasNext()) {
                val c = all.next().value
                if (now - c.startMs < c.durationMs * ENDS) continue
                c.fresh = max(c.fresh + falls * dt / REFILL_S, if (depth > c.depth) (depth - c.depth) / depth else 0f)
                if (c.fresh >= 1f) all.remove()
            }
            for (i in clocks.indices) {
                val c = done[i]
                val v = if (c == null) 0f else ((now - c.startMs).toFloat() / c.durationMs).let { if (it >= ENDS) DONE + round(c.fresh * 128) / 128 else max(it, 1e-4f) }
                if (v != clocks[i]) { clocks[i] = v; changed = true }
            }
            return changed
        }

        fun clear() { done.clear(); clocks.fill(0f) }
    }

    companion object {
        const val SIZE = 288
        const val MOST = 8
        const val DRIVE = "sweep:drive"
        const val PATH = "sweep:path"
        /** From here on a clock says how much new snow lies on a cleared place. */
        const val DONE = 2f
        /** The front's clock runs a little past its end: the last heaps grow after it. */
        const val ENDS = 1.3f
        /** What a hard fall takes to snow a cleared place in again, seconds. */
        const val REFILL_S = 100f
        /** A terrace this much over the lawn at most is cleared with the ground. */
        const val LOW_M = 0.6
        /** The front leaves the house at this share of its time and takes the next for the whole of its way. */
        const val LANE_FROM = 0.04
        const val LANE_SHARE = 0.90
        fun laneMs(length: Double, past: Double) = ((length + past) / PACE_M_S * 1000 + 500).toLong()
        /** The drive's snow is carried on over the rim. */
        fun past(id: String) = if (id == DRIVE) RIM_PAST else 0.0
        private const val RIM = 1.3
        private const val RIM_PAST = 1.6
        private const val PACE_M_S = 6.5
        private const val LARGEST = 0.36
        private const val NEVER = 99.0
        private val PLACES = setOf("terrace", "platform")

        fun of(scene: ModelScene, garden: Garden): SnowSweep = SnowSweep(scene, garden)

        /** How high the tallest heap stands while [depth] metres of snow are shown. */
        fun heap(depth: Float): Float = if (depth <= 0f) 0f else (0.10f + 1.9f * depth).coerceAtMost(0.85f)
    }
}
