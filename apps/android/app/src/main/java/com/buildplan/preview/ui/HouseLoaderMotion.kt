package com.buildplan.preview.ui

import com.buildplan.preview.ui.brand.BrandMarkArt
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/**
 * The loading mark's motion, as pure arithmetic of time, in the coordinates of the brand mark's art
 * ([BrandMarkArt], the OWNER's logo rebuilt as vector layers):
 *
 * 1. the roof lifts clear off the house and opens into an arc of a ring around it, while the house steps back
 *    a little so the ring never touches it;
 * 2. the line chases itself round the ring: its head runs away until it is almost a whole circle, then its tail
 *    runs after it until only a short dash is left, and again (1414, OWNER: "jeden koniec ucieka, a drugi go goni");
 * 3. when the model is ready both ends glide to the top, the line exactly as long as the roof again, fold in half and
 *    settle on the house as its roof, the house coming forward to meet it — the first and last frames are the logo itself;
 * 4. the logo steps back and the model is revealed through a circle opening from the house.
 *
 * Angles in degrees, −90 at the top, growing clockwise. The roof is [SAMPLES] points from the left eave to the
 * right eave; every pose blends the roof ("V") and an arc of the ring, so the line is one continuous stroke.
 * Where the roof becomes the ring and the ring the roof, the arc is as long as the roof ([SWEEP_ROOF]).
 */
object HouseLoaderMotion {
    const val SAMPLES = 73

    val EAVE_LEFT = Point(BrandMarkArt.EAVE_LEFT_X, BrandMarkArt.EAVE_LEFT_Y)
    val RIDGE = Point(BrandMarkArt.RIDGE_X, BrandMarkArt.RIDGE_Y)
    val EAVE_RIGHT = Point(BrandMarkArt.EAVE_RIGHT_X, BrandMarkArt.EAVE_RIGHT_Y)

    /** The ring, centred on the house; and the point the house scales about. */
    val RING_CENTRE = Point(622f, 590f)
    const val RING_RADIUS = 455f

    /** How far the house steps back while the ring turns, so the ring clears it with room to spare. */
    const val HOUSE_SCALE_SPIN = 0.82f

    /** The art box the mark is drawn in: the ring and its glow, all round. */
    val BOX = floatArrayOf(RING_CENTRE.x - 535f, RING_CENTRE.y - 535f, RING_CENTRE.x + 535f, RING_CENTRE.y + 535f)

    /** The roof's own length on the ring. */
    val SWEEP_ROOF: Float = run {
        val l = hypot(RIDGE.x - EAVE_LEFT.x, RIDGE.y - EAVE_LEFT.y) + hypot(EAVE_RIGHT.x - RIDGE.x, EAVE_RIGHT.y - RIDGE.y)
        (l / RING_RADIUS * 180.0 / PI).toFloat()
    }

    /** The chase: the dash left when the tail has caught up, and the nearly closed ring when the head has run away. */
    const val SWEEP_MIN = 26f
    const val SWEEP_MAX = 282f

    const val LAP_MS = 1_300f
    const val TURN_DEG_PER_MS = 0.14f

    const val INTRO_MS = 700f
    const val FOLD_MS = 700f

    /** The whole logo, held a moment once the roof is home. */
    const val HOLD_MS = 260f

    /** The reveal: the logo steps back and fades on the ground first, then a circle opens on the model. */
    const val EXIT_MS = 820f

    /** Each end travels at least this far before it stops at the top: a visible slowing, never a jerk. */
    const val STOP_MIN_DEG = 250f

    /** The chase gathers speed over about this long after the roof has opened into the ring. */
    const val START_MS = 160f

    data class Point(val x: Float, val y: Float)

    enum class Phase { INTRO, SPIN, STOPPING, FOLDING, HOLD, EXIT, DONE }

    /**
     * One frame. [blend] is 0 for the roof and 1 for the arc (a touch below 0 as the roof settles); [tail]/[head]
     * are the arc's ends; [houseScale] the house's scale about [RING_CENTRE]; [settle] runs 0→1 over the fold;
     * [exit] 0→1 over the reveal.
     */
    data class Pose(
        val phase: Phase,
        val blend: Float,
        val tail: Float,
        val head: Float,
        val houseScale: Float,
        val settle: Float,
        val exit: Float = 0f,
    ) {
        val sweep: Float get() = head - tail
    }

    /** The logo at rest. */
    val REST = Pose(Phase.HOLD, 0f, -90f - SWEEP_ROOF / 2, -90f + SWEEP_ROOF / 2, 1f, 1f)

    /** The pose [tMs] after the mark appeared; [finishAtMs] is when the model became ready (null while loading). */
    fun pose(tMs: Float, finishAtMs: Float?): Pose {
        val top = -90f
        if (tMs < INTRO_MS) {
            val u = tMs / INTRO_MS
            // the roof lifts first, the arc opens as it rises; the house steps back under it
            return Pose(Phase.INTRO, easeInOut(u), top - SWEEP_ROOF / 2, top + SWEEP_ROOF / 2, lerp(1f, HOUSE_SCALE_SPIN, easeInOut(u)), 0f)
        }
        val stop = finishAtMs?.let { stopPlan(it) }
        if (stop == null || tMs < stop.startMs) return spin(tMs - INTRO_MS)
        val s = tMs - stop.startMs
        if (s < stop.durationMs) {
            val u = s / stop.durationMs
            val tail = hermite(stop.from.tail, stop.tailSpeed * stop.durationMs, stop.top - SWEEP_ROOF / 2, u)
            val head = hermite(stop.from.head, stop.headSpeed * stop.durationMs, stop.top + SWEEP_ROOF / 2, u)
            return Pose(Phase.STOPPING, 1f, tail, head, HOUSE_SCALE_SPIN, 0f)
        }
        val tail = top - SWEEP_ROOF / 2
        val head = top + SWEEP_ROOF / 2
        var f = s - stop.durationMs
        if (f < FOLD_MS) {
            val u = f / FOLD_MS
            return Pose(Phase.FOLDING, 1f - easeOutBack(u), tail, head, lerp(HOUSE_SCALE_SPIN, 1f, easeInOut(u * 1.15f)), easeInOut(u))
        }
        f -= FOLD_MS
        if (f < HOLD_MS) return REST
        f -= HOLD_MS
        if (f < EXIT_MS) return REST.copy(phase = Phase.EXIT, exit = f / EXIT_MS)
        return REST.copy(phase = Phase.DONE, exit = 1f)
    }

    /** When the roof is home again, for a model that became ready at [finishAtMs]. */
    fun settledAtMs(finishAtMs: Float): Float = stopPlan(finishAtMs).let { it.startMs + it.durationMs + FOLD_MS }

    /** When the reveal begins and when the mark is gone. */
    fun exitAtMs(finishAtMs: Float): Float = settledAtMs(finishAtMs) + HOLD_MS
    fun doneAtMs(finishAtMs: Float): Float = exitAtMs(finishAtMs) + EXIT_MS

    /** The roof's centre line for [pose], in the art's coordinates. */
    fun stroke(pose: Pose): List<Point> = List(SAMPLES) { i ->
        val s = i / (SAMPLES - 1f)
        val roof = if (s <= 0.5f) lerp(EAVE_LEFT, RIDGE, s * 2f) else lerp(RIDGE, EAVE_RIGHT, s * 2f - 1f)
        val a = (pose.tail + (pose.head - pose.tail) * s) * PI / 180.0
        val arc = Point(RING_CENTRE.x + RING_RADIUS * cos(a).toFloat(), RING_CENTRE.y + RING_RADIUS * sin(a).toFloat())
        lerp(roof, arc, pose.blend)
    }

    /**
     * The reveal, 0→1 of the way to the screen's far corner. It opens only once the logo has all but gone, so the
     * logo is never seen through or over the model — no blend of the two, one hand-over.
     */
    fun revealOpening(exit: Float): Float = easeInOutCubic((exit - REVEAL_FROM) / (1f - REVEAL_FROM))
    fun markAlpha(exit: Float): Float = 1f - easeInOut(exit / MARK_OUT)
    fun markScale(exit: Float): Float = 1f - 0.1f * easeInOut(exit / MARK_OUT)

    private const val MARK_OUT = 0.26f
    private const val REVEAL_FROM = 0.2f

    /** The share of a lap at which the growing line is as long as the roof: where the chase takes over from the roof. */
    private val START_LAP: Float = run {
        var lo = 0f
        var hi = 0.5f
        repeat(24) { ((lo + hi) / 2).let { if (SWEEP_MIN + (SWEEP_MAX - SWEEP_MIN) * easeInOut(it * 2f) < SWEEP_ROOF) lo = it else hi = it } }
        lo
    }

    private fun headRun(lap: Float) = (SWEEP_MAX - SWEEP_MIN) * (floor(lap) + easeInOut(((lap - floor(lap)) * 2f).coerceAtMost(1f)))
    private fun tailRun(lap: Float) = (SWEEP_MAX - SWEEP_MIN) * (floor(lap) + easeInOut(((lap - floor(lap)) * 2f - 1f).coerceAtLeast(0f)))

    private fun spin(tau: Float): Pose {
        // From rest to full speed, so the roof does not snap into the chase.
        val run = tau - START_MS * (1f - exp(-tau / START_MS))
        val lap = START_LAP + run / LAP_MS
        val base = -90f + TURN_DEG_PER_MS * run
        val tail = base - SWEEP_ROOF / 2 + tailRun(lap)
        return Pose(Phase.SPIN, 1f, tail, base + SWEEP_ROOF / 2 + headRun(lap) - headRun(START_LAP), HOUSE_SCALE_SPIN, 0f)
    }

    private class StopPlan(val startMs: Float, val durationMs: Float, val from: Pose, val tailSpeed: Float, val headSpeed: Float, val top: Float)

    /** The ends leave the chase at once, each with the speed it has, and arrive together on the next top far enough ahead. */
    private fun stopPlan(finishAtMs: Float): StopPlan {
        val start = finishAtMs.coerceAtLeast(INTRO_MS)
        val tau = start - INTRO_MS
        val from = spin(tau)
        val next = spin(tau + 1f)
        val reach = maxOf(from.head - SWEEP_ROOF / 2, from.tail + SWEEP_ROOF / 2) + STOP_MIN_DEG
        val top = -90f + 360f * ceil((reach + 90f) / 360f)
        val duration = 420f + (top - reach + STOP_MIN_DEG) * 1.1f
        return StopPlan(start, duration, from, next.tail - from.tail, next.head - from.head, top)
    }

    private fun hypot(x: Float, y: Float) = kotlin.math.sqrt(x * x + y * y)
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun lerp(a: Point, b: Point, t: Float) = Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    /** Cubic Hermite from [p0] (leaving with [m0], already scaled by the duration) to [p1] at rest. */
    private fun hermite(p0: Float, m0: Float, p1: Float, u: Float): Float {
        val u2 = u * u
        val u3 = u2 * u
        return (2 * u3 - 3 * u2 + 1) * p0 + (u3 - 2 * u2 + u) * m0 + (-2 * u3 + 3 * u2) * p1
    }

    internal fun easeInOut(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** Slow start, brisk middle, gentle end: an opening that is seen to open. */
    private fun easeInOutCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).let { it * it * it } / 2f
    }

    /** Arrives a touch past the roof and comes back: the roof settles, it does not stamp. */
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.2f
        val c3 = c1 + 1f
        val x = t.coerceIn(0f, 1f) - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }
}
