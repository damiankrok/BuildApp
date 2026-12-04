package com.buildplan.preview.ui

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * The loading mark's motion, as pure arithmetic of time: the roof of the app's house lifts, opens into a ring
 * around the house that turns with one end running ahead of the other (the line lengthens, then the other end
 * catches up), and when the model is ready the ring slows to a stop at the top, folds in half and settles as the
 * roof again. Plain JVM, no Compose, so it is tested frame by frame.
 *
 * Coordinates are the logo tile's (0..100 across, y down); angles in degrees, −90 at the top, growing
 * clockwise. The roof stroke is [SAMPLES] points from the left eave to the right eave; every pose is a blend of
 * the roof ("V") and an arc of the ring, so the line is one continuous stroke through every phase.
 */
object HouseLoaderMotion {
    const val SAMPLES = 73

    /**
     * The roof at rest, on the centre line of the roof band of the OWNER's logo (the tile is 100 units across):
     * left eave, ridge, right eave; and the band's width.
     */
    val EAVE_LEFT = Point(15.84f, 47.46f)
    val RIDGE = Point(50.25f, 17.92f)
    val EAVE_RIGHT = Point(83.35f, 47.47f)
    const val ROOF_WIDTH = 5.7f

    /** The ring the roof becomes: around the whole house, inside the tile. */
    val RING_CENTRE = Point(50.25f, 52f)
    const val RING_RADIUS = 37f

    /** The shortest arc (what the roof opens into and folds back from) and how much longer a lap makes it. */
    const val SWEEP_MIN = 100f
    const val SWEEP_GROWTH = 170f

    /** One lengthen-shorten lap and the steady turn under it. */
    const val LAP_MS = 1_250f
    const val TURN_DEG_PER_MS = 0.24f

    const val INTRO_MS = 560f
    const val FOLD_MS = 620f

    /** The ring travels at least this far after the last lap before it stops at the top: a visible slowing, not a jerk. */
    const val STOP_MIN_DEG = 150f

    data class Point(val x: Float, val y: Float)

    enum class Phase { INTRO, SPIN, STOPPING, FOLDING, SETTLED }

    /**
     * One frame. [blend] is 0 for the roof and 1 for the arc (it may dip a little below 0 as the roof settles);
     * [tail]/[head] are the arc's ends; [settle] runs 0→1 over the fold (the roof's warm underline, the bar filling).
     */
    data class Pose(val phase: Phase, val blend: Float, val tail: Float, val head: Float, val settle: Float) {
        val sweep: Float get() = head - tail
    }

    /** The pose [tMs] after the mark appeared; [finishAtMs] is when the model became ready (null while loading). */
    fun pose(tMs: Float, finishAtMs: Float?): Pose {
        val top = -90f
        if (tMs < INTRO_MS) {
            return Pose(Phase.INTRO, easeInOut(tMs / INTRO_MS), top - SWEEP_MIN / 2, top + SWEEP_MIN / 2, 0f)
        }
        val stop = finishAtMs?.let { stopPlan(it) }
        if (stop == null || tMs < stop.startMs) return spin(tMs - INTRO_MS)
        val s = tMs - stop.startMs
        if (s < stop.durationMs) {
            val u = s / stop.durationMs
            val centre = hermite(stop.fromDeg, stop.speed * stop.durationMs, stop.toDeg, u)
            return Pose(Phase.STOPPING, 1f, centre - SWEEP_MIN / 2, centre + SWEEP_MIN / 2, 0f)
        }
        val f = s - stop.durationMs
        val centre = stop.toDeg
        if (f < FOLD_MS) {
            val u = f / FOLD_MS
            return Pose(Phase.FOLDING, 1f - easeOutBack(u), centre - SWEEP_MIN / 2, centre + SWEEP_MIN / 2, easeInOut(u))
        }
        return Pose(Phase.SETTLED, 0f, centre - SWEEP_MIN / 2, centre + SWEEP_MIN / 2, 1f)
    }

    /** When the mark is done, for a model that became ready at [finishAtMs]: the host fades it out from here. */
    fun settledAtMs(finishAtMs: Float): Float = stopPlan(finishAtMs).let { it.startMs + it.durationMs + FOLD_MS }

    /** The stroke's points for [pose], in the unit box. */
    fun stroke(pose: Pose): List<Point> = List(SAMPLES) { i ->
        val s = i / (SAMPLES - 1f)
        val roof = if (s <= 0.5f) lerp(EAVE_LEFT, RIDGE, s * 2f) else lerp(RIDGE, EAVE_RIGHT, s * 2f - 1f)
        val a = ((pose.tail + (pose.head - pose.tail) * s) * PI / 180.0)
        val arc = Point(RING_CENTRE.x + RING_RADIUS * cos(a).toFloat(), RING_CENTRE.y + RING_RADIUS * sin(a).toFloat())
        lerp(roof, arc, pose.blend)
    }

    private fun spin(tau: Float): Pose {
        val lap = tau / LAP_MS
        val k = floor(lap)
        val u = lap - k
        // The head runs ahead in the first half of a lap (the line grows), the tail catches up in the second.
        val headRun = SWEEP_GROWTH * (k + easeInOut((u * 2f).coerceAtMost(1f)))
        val tailRun = SWEEP_GROWTH * (k + easeInOut((u * 2f - 1f).coerceAtLeast(0f)))
        val base = -90f + TURN_DEG_PER_MS * tau
        return Pose(Phase.SPIN, 1f, base + tailRun - SWEEP_MIN / 2, base + headRun + SWEEP_MIN / 2, 0f)
    }

    private class StopPlan(val startMs: Float, val durationMs: Float, val fromDeg: Float, val toDeg: Float, val speed: Float)

    /** The ring stops only where a lap ends (the line is shortest there), then glides to the nearest top ahead. */
    private fun stopPlan(finishAtMs: Float): StopPlan {
        val tau = (finishAtMs.coerceAtLeast(INTRO_MS) - INTRO_MS)
        val laps = ceil(tau / LAP_MS - 1e-4f).coerceAtLeast(0f)
        val tauStop = laps * LAP_MS
        val from = -90f + TURN_DEG_PER_MS * tauStop + SWEEP_GROWTH * laps
        var to = -90f + 360f * ceil((from + 90f) / 360f)
        if (to - from < STOP_MIN_DEG) to += 360f
        val duration = 420f + (to - from) * 0.9f
        return StopPlan(INTRO_MS + tauStop, duration, from, to, TURN_DEG_PER_MS)
    }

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

    /** Arrives a touch past the roof and comes back: the roof settles, it does not stamp. */
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.2f
        val c3 = c1 + 1f
        val x = t.coerceIn(0f, 1f) - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }
}
