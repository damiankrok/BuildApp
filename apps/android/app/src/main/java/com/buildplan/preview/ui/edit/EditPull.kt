package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import com.buildplan.preview.edit.EditAxis
import com.buildplan.preview.edit.EditGuide
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sign

/** Where a point of the house is on the screen, for a camera that stands still. Null: behind the eye. */
internal fun interface Sight { fun at(p: Vec3): Offset? }

/** One direction a handle goes in, as it lies on the screen. [gain]: pixels a metre at the handle itself. */
internal class AxisSight(val gain: Double, val way: Offset, private val shrink: Double, val straight: Boolean) {
    /** Metres for [px] pixels along [way]. Perspective: metres farther away are shorter, exactly as they are drawn. */
    fun metres(px: Double): Double {
        val open = gain - px * shrink
        return px / if (gain > 0) max(open, gain * 0.2) else 1.0
    }

    companion object {
        private const val H = 0.25

        /** An axis seen shorter than this, within some fifteen degrees of the eye's own way, is no way to follow. */
        private const val LEAST_SHARE = 0.25

        /** Pixels a metre across the view at [at]. */
        fun scale(sight: Sight, at: Vec3): Double {
            val o = sight.at(at) ?: return 1.0
            fun long(v: Vec3) = sight.at(at + v * 0.1)?.let { apart(it, o) / 0.1 } ?: 0.0
            val x = long(Vec3(1.0, 0.0, 0.0)); val y = long(Vec3.UP); val z = long(Vec3(0.0, 0.0, 1.0))
            // The three axes' shadows on the screen: together they are twice the square of an unshortened metre.
            return kotlin.math.sqrt((x * x + y * y + z * z) / 2).coerceAtLeast(1e-3)
        }

        /**
         * [axis] at [at], where a metre across the view is [scale] pixels. An axis that all but points at the eye has no
         * way on the screen: then down the screen is towards the owner, at the pace of a metre across, so a wall seen face on can
         * still be pulled out.
         */
        fun of(sight: Sight, at: Vec3, axis: Vec3, eye: Vec3, scale: Double): AxisSight? {
            val o = sight.at(at) ?: return null
            val a = sight.at(at + axis * H) ?: return null
            val b = sight.at(at - axis * H) ?: return null
            val v = a - b
            val gain = v.getDistance() / (2 * H)
            if (gain < scale * LEAST_SHARE) return AxisSight(scale, Offset(0f, if ((axis dot (eye - at)) >= 0) 1f else -1f), 0.0, straight = false)
            val way = v / v.getDistance()
            // Along the line s(t) = g·t / (1 + m·t); two samples give both.
            val u = along(a - o, way)
            val w = along(b - o, way)
            if (u <= 1e-3 || w >= -1e-3) return AxisSight(gain, way, 0.0, straight = true)
            val g = 2 / (H * (1 / u - 1 / w))
            val m = g * (1 / u + 1 / w) / 2
            return AxisSight(g, way, m, straight = true)
        }

        fun along(v: Offset, way: Offset): Double = (v.x * way.x + v.y * way.y).toDouble()
    }
}

/** What the finger's way means along the axes of one handle, for the camera of the moment it was taken hold of. */
internal class HandlePull(private val sight: Sight, eye: Vec3, val at: Vec3, val axes: List<Vec3>) {
    private val scale = AxisSight.scale(sight, at)
    val sights: List<AxisSight?> = axes.map { AxisSight.of(sight, at, it, eye, scale) }
    private val origin: Offset? = sight.at(at)

    /** The two axes that lie best across each other on the screen, or the one that goes farthest. */
    private val pair: Pair<Int, Int>? = run {
        var best: Pair<Int, Int>? = null
        var score = LEAST_ANGLE
        for (i in axes.indices) for (j in i + 1 until axes.size) {
            val a = sights[i]?.takeIf { it.straight } ?: continue
            val b = sights[j]?.takeIf { it.straight } ?: continue
            val sine = abs(a.way.x * b.way.y - a.way.y * b.way.x)
            if (sine > score) { best = i to j; score = sine }
        }
        best
    }
    private val lone: Int = axes.indices.maxByOrNull { i -> sights[i]?.let { if (it.straight) it.gain else 0.0 } ?: -1.0 } ?: 0

    /** Pixels a metre along axis [i]. */
    fun gain(i: Int): Double = sights[i]?.gain ?: 1.0

    /** Metres along every axis for a finger that went by [way] pixels. */
    fun metres(way: Offset): DoubleArray {
        val out = DoubleArray(axes.size)
        if (axes.isEmpty()) return out
        val two = pair
        val from = origin
        if (two == null || from == null) {
            val s = sights[lone] ?: return out
            out[lone] = s.metres(AxisSight.along(way, s.way))
            return out
        }
        val (i, j) = two
        val to = from + way
        var a = 0.0
        var b = 0.0
        // The plane of the two axes as the lens bends it: a few steps are exact to a hair.
        repeat(5) {
            val p = at + axes[i] * a + axes[j] * b
            val o = sight.at(p) ?: return@repeat
            val u = sight.at(p + axes[i] * D) ?: return@repeat
            val v = sight.at(p + axes[j] * D) ?: return@repeat
            val ux = (u.x - o.x) / D; val uy = (u.y - o.y) / D
            val vx = (v.x - o.x) / D; val vy = (v.y - o.y) / D
            val det = ux * vy - uy * vx
            if (abs(det) < 1e-3) return@repeat
            val rx = to.x - o.x; val ry = to.y - o.y
            a += ((rx * vy - ry * vx) / det).coerceIn(-LEAP, LEAP)
            b += ((ry * ux - rx * uy) / det).coerceIn(-LEAP, LEAP)
        }
        out[i] = a
        out[j] = b
        return out
    }

    private companion object {
        const val D = 0.05
        const val LEAP = 60.0

        /** Two axes closer than about ten degrees on the screen are one: the finger could not tell them apart. */
        const val LEAST_ANGLE = 0.17f
    }
}

/** Where a pull along one axis has come to. */
internal class AxisPlace(
    val value: Double,
    /** How far the handle is drawn along the axis from where it stood, metres: past a limit it gives a little. */
    val drawn: Double,
    /** −1 at the least, 1 at the most, when the finger wants more. */
    val limit: Int,
    /** The alignment it holds on to, an index of the axis's snaps; −1: none. */
    val snap: Int,
)

/** The value a handle's axis takes: limits that give before they hold, alignments that catch, round figures between. */
internal object AxisRule {
    /**
     * @param base the value when the handle was taken
     * @param metres the finger's way along the axis
     * @param gain pixels a metre
     * @param dp pixels a dp
     * @param held the snap it held on to a moment ago
     * @param magnet whether alignments catch at all
     * @param fine the finger goes slowly by an alignment: the figures go as fine as it does
     * @param reads what is added to the value to give the figure the owner reads; that figure is the round one
     */
    fun place(axis: EditAxis, base: Double, metres: Double, gain: Double, dp: Float, held: Int, reads: Double = 0.0, magnet: Boolean = true, fine: Boolean = false): AxisPlace {
        val per = axis.perMetre
        val raw = base + metres * per
        val low = minOf(axis.min, axis.max)
        val high = maxOf(axis.min, axis.max)
        val inside = raw.coerceIn(low, high)
        val over = (raw - inside) / per
        val pxPerValue = gain / abs(per)
        var snap = -1
        var near = Double.MAX_VALUE
        if (magnet) for ((i, s) in axis.snaps.withIndex()) {
            if (s < low - 1e-6 || s > high + 1e-6) continue
            val away = abs(raw - s) * pxPerValue / dp
            // Once caught it lets go a little later, so it never flutters at the edge.
            // The place it stood at lets go at once, or no pull would begin where a wall is in line already.
            // Seen from far away eight dp are a third of a metre: there an alignment holds no more than its own few centimetres.
            val most = (if (i == held) LEAVE_M else CATCH_M) * gain / dp
            val reach = if (abs(s - base) < 1e-4) HOME_DP else minOf(most, if (i == held) LEAVE_DP else CATCH_DP)
            if (away <= reach && away < near) { snap = i; near = away }
        }
        val value = when {
            snap >= 0 -> axis.snaps[snap]
            over != 0.0 -> inside
            else -> {
                val step = roundStep(axis.step, pxPerValue / dp / if (fine) PullPace.SLOW else 1f)
                (if (step > 0) round((inside + reads) / step) * step - reads else inside).coerceIn(low, high)
            }
        }
        val stretch = if (over == 0.0) 0.0 else give(over * gain / dp) * dp / gain
        return AxisPlace(EditNumbers.clean(value), (value - base) / per + stretch, if (over == 0.0) 0 else if (raw > inside) 1 else -1, snap)
    }

    /** Far away a pixel is centimetres: the figures go in rounder steps, never finer than the finger can place. */
    fun roundStep(step: Double, dpPerValue: Double): Double {
        if (step <= 0) return 0.0
        for (k in ROUND) if (step * k * dpPerValue >= LEAST_STEP_DP) return step * k
        return step * ROUND.last()
    }

    /** A pull of [dp] past the limit: less and less, never more than [GIVE_DP]. */
    fun give(dp: Double): Double = sign(dp) * GIVE_DP * (1 - 1 / (abs(dp) * 0.5 / GIVE_DP + 1))

    const val CATCH_DP = 8.0
    const val LEAVE_DP = 13.0
    const val HOME_DP = 3.0
    const val CATCH_M = 0.15
    const val LEAVE_M = 0.24

    /** From here an alignment is near: a slow finger goes by it in small steps. */
    const val NEAR_DP = 28.0
    const val GIVE_DP = 22.0
    private const val LEAST_STEP_DP = 0.8
    private val ROUND = intArrayOf(1, 2, 5, 10, 20, 50, 100)
}

internal val EditHandle.point: Vec3 get() = ModelFrame.point(at)
internal val EditAxis.way: Vec3 get() = ModelFrame.point(axis).normalized()

/** The handles of a sheet as they are taken: those of one gizmo, and an arrow for each way of what is carried whole. */
internal object Gizmo {
    /** Whether the thing has a slope of its own to be moved by. */
    fun sloped(sheet: EditSheet?): Boolean = sheet?.handles.orEmpty().any { it.frame == LOCAL }

    fun of(sheet: EditSheet, local: Boolean): List<EditHandle> {
        val all = if (sloped(sheet)) sheet.handles.filter { it.frame == null || it.frame == if (local) LOCAL else WORLD } else sheet.handles
        return all.flatMap { h -> listOf(h) + arrows(h) }
    }

    fun handle(sheet: EditSheet, key: String): EditHandle? = sheet.handles.firstOrNull { it.key == key } ?: sheet.handles.flatMap(::arrows).firstOrNull { it.key == key }

    /** Along one way only, however the finger wanders. */
    private fun arrows(h: EditHandle): List<EditHandle> {
        if (h.shape != "MOVE") return emptyList()
        val ways = ArrayList<EditAxis>()
        for (a in h.axes) if (a.perMetre != 0.0 && ways.none { abs(it.way dot a.way) > 0.999 }) ways += a
        return if (ways.size < 2) emptyList() else ways.map { a -> EditHandle("${h.key}:${a.param}", ARROW, h.at, h.axes.filter { it.perMetre == 0.0 || abs(it.way dot a.way) > 0.999 }, h.frame) }
    }

    const val ARROW = "AXIS"
    private const val LOCAL = "LOCAL"
    private const val WORLD = "WORLD"
}

/** A value worth stopping at along a way, and what it lines up with, when the engine says. */
internal class Magnet(val value: Double, val guide: EditGuide?)

/**
 * One way a handle goes. Several of the engine's axes may lie along it — the left side of a window is both where the
 * window begins and how wide it is — and then they go together: [lead] is the one the owner reads, and its limits and
 * alignments, in [axis], are those of all of them.
 */
internal class HandleWay(val lead: EditAxis, private val base: Double, private val all: List<Pair<EditAxis, Double>>) {
    val way: Vec3 = lead.way
    val param: String get() = lead.param
    private val per = lead.perMetre
    val magnets: List<Magnet>

    /** The lead's own axis, held to what every number that goes with it allows. */
    val axis: EditAxis

    init {
        var low = Double.NEGATIVE_INFINITY
        var high = Double.POSITIVE_INFINITY
        val found = ArrayList<Magnet>()
        for ((a, from) in all) {
            val r = a.perMetre * along(a)
            val x = (a.min - from) / r
            val y = (a.max - from) / r
            low = maxOf(low, minOf(x, y))
            high = minOf(high, maxOf(x, y))
            fun lead(v: Double) = base + (v - from) / r * per
            a.guides.mapTo(found) { Magnet(lead(it.value), it) }
            // The engine names an alignment twice, plainly and with what it is: the one that says what it is stays.
            for (s in a.snaps) lead(s).let { v -> if (found.none { abs(it.value - v) < 1e-6 }) found += Magnet(v, null) }
        }
        // Where it stands now is always allowed, whatever the last tenth of a millimetre says.
        val a = base + minOf(low, 0.0) * per
        val b = base + maxOf(high, 0.0) * per
        magnets = found
        axis = lead.copy(min = minOf(a, b), max = maxOf(a, b), snaps = found.map { it.value }, guides = emptyList())
    }

    /** +1 or −1: the engine may name the same line by either end. */
    private fun along(a: EditAxis): Double = if ((a.way dot way) < 0) -1.0 else 1.0

    /** What every number along the way becomes when the lead becomes [value]. */
    fun values(value: Double, into: MutableMap<String, Double>) {
        val t = (value - base) / per
        for ((a, from) in all) into[a.param] = EditNumbers.clean(if (a === lead) value else from + t * a.perMetre * along(a))
    }
}

/** What a handle can do: its ways, and the numbers it only keeps where they are ([EditAxis.perMetre] zero). */
internal class HandleWays(val handle: EditHandle, base: (String) -> Double?, sized: (String) -> Boolean) {
    private val kept: Map<String, Double> = handle.axes.filter { it.perMetre == 0.0 }.associate { it.param to (base(it.param) ?: it.min) }
    val ways: List<HandleWay> = run {
        val groups = ArrayList<MutableList<EditAxis>>()
        for (a in handle.axes) if (a.perMetre != 0.0) (groups.firstOrNull { abs(it[0].way dot a.way) > 0.999 } ?: ArrayList<EditAxis>().also { groups += it }) += a
        groups.map { g ->
            // A size says more than a place: "1,80 m" wide, not so far from the corner.
            val lead = g.firstOrNull { sized(it.param) } ?: g[0]
            HandleWay(lead, base(lead.param) ?: 0.0, g.map { it to (base(it.param) ?: 0.0) })
        }
    }

    fun values(moved: List<Pair<HandleWay, Double>>): Map<String, Double> = if (moved.isEmpty()) emptyMap() else HashMap(kept).also { for ((w, v) in moved) w.values(v, it) }
}

/** One pull of a handle from the touch to the lift. */
internal class HandleHold(
    val handle: EditHandle,
    private val base: (String) -> Double?,
    private val sized: (String) -> Boolean,
    /** What the owner reads for a number that is only a difference: how long the wall comes out, not by how much. */
    private val reads: (String) -> Double,
    private val sight: Sight,
    private val eye: Vec3,
    /** How far aside of its place the handle stood when it was taken: it keeps that, and never jumps. */
    val stand: Offset,
    private val dp: Float,
) {
    private val can = HandleWays(handle, base, sized)
    val ways: List<HandleWay> get() = can.ways
    private val pull = HandlePull(sight, eye, handle.point, ways.map { it.way })
    var way = Offset.Zero
        private set

    /** Where each of [ways] has come to. */
    var places: List<AxisPlace> = ways.map { AxisPlace(base(it.param) ?: 0.0, 0.0, 0, -1) }
        private set

    /** What the owner reads of each way now; told by whoever knows the sheet. */
    var read: List<Reading> = emptyList()

    /** The alignments it stands in now. */
    val caught: List<EditGuide> get() = ways.indices.mapNotNull { i -> places[i].snap.takeIf { it >= 0 }?.let { ways[i].magnets[it].guide } }

    /** The nearest alignment ahead or just passed, dp on the screen; none within reach, or one that holds already: far. */
    var near = Double.MAX_VALUE
        private set

    /** The finger has gone by [way] since it touched. True when a value, a limit or an alignment has changed. */
    fun move(way: Offset, magnet: Boolean = true, fine: Boolean = false): Boolean {
        this.way = way
        val metres = pull.metres(way)
        val before = places
        places = ways.mapIndexed { i, w -> AxisRule.place(w.axis, base(w.param) ?: 0.0, metres[i], pull.gain(i), dp, before[i].snap, reads(w.param), magnet, fine) }
        near = if (!magnet || ways.isEmpty() || places.any { it.snap >= 0 }) Double.MAX_VALUE else ways.indices.minOf { i ->
            val raw = (base(ways[i].param) ?: 0.0) + metres[i] * ways[i].axis.perMetre
            ways[i].magnets.minOfOrNull { abs(it.value - raw) * pull.gain(i) / abs(ways[i].axis.perMetre) / dp } ?: Double.MAX_VALUE
        }
        return places.indices.any { places[it].value != before[it].value || places[it].limit != before[it].limit || places[it].snap != before[it].snap }
    }

    /** Where the handle is drawn now. */
    val point: Vec3 get() {
        var p = handle.point
        for (i in places.indices) p += ways[i].way * places[i].drawn
        return p
    }

    /** What it would set: the ways it has gone, with every number that goes along. */
    fun values(): Map<String, Double> = can.values(ways.zip(places) { w, p -> w to p.value }.filter { (w, v) -> abs(v - (base(w.param) ?: 0.0)) > 5e-5 })

    /** The same pull on the handle as the engine describes it now: the house changed while the finger was on its way. */
    fun onto(next: EditHandle, base: (String) -> Double?, reads: (String) -> Double = this.reads): HandleHold =
        HandleHold(next, base, sized, reads, sight, eye, stand, dp).also { it.move(way) }
}

/**
 * The finger's way as the handle takes it. By an alignment a slow finger moves the handle at a fraction of its pace, so
 * the place just beside it can be hit too; as soon as the finger goes on, the handle catches up with it.
 */
internal class PullPace(private val dp: Float) {
    private var last = Offset.Zero
    private var lastMs = 0L
    private var speed = 0f
    var way = Offset.Zero
        private set
    var slow = false
        private set

    /** [raw]: the finger's own way since it took the handle. [near]: dp to the nearest alignment. */
    fun step(raw: Offset, ms: Long, near: Double): Offset {
        val d = raw - last
        val dt = (ms - lastMs).coerceIn(1L, 64L)
        if (lastMs == 0L) speed = FAST_DP else speed += (d.getDistance() / dp / dt * 1000f - speed) * 0.35f
        last = raw
        lastMs = ms
        slow = near < AxisRule.NEAR_DP && speed < SLOW_DP
        if (slow) way += d * SLOW
        else {
            way += d
            way += (raw - way) * (d.getDistance() / (CATCH_UP_DP * dp)).coerceAtMost(1f)
        }
        return way
    }

    companion object {
        /** The share of the finger's pace a handle keeps when it goes slowly. */
        const val SLOW = 0.35f
        /** Slower than this, dp a second, the finger is placing, not carrying. */
        const val SLOW_DP = 55f
        private const val FAST_DP = 400f
        private const val CATCH_UP_DP = 90f
    }
}

/** How far two points of the screen are apart. */
internal fun apart(a: Offset, b: Offset): Float = hypot(a.x - b.x, a.y - b.y)
