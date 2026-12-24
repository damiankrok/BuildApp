package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import kotlin.math.sin

/** A travelling, curved crest. Unlike assembly, the roof and every tile remain visible throughout. */
internal object RoofRipple {
    const val FIRST_MS = 5_500L
    const val PERIOD_MS = 15_000L
    const val DURATION_MS = 3_150L
    const val HEIGHT = 0.285f
    const val REST = -1f
    /** How much farther than the roof is long a front runs, metres. */
    const val RUN_OVER = 9.1

    fun progress(clock: Long): Float {
        if (clock < FIRST_MS) return REST
        return manual((clock - FIRST_MS) % PERIOD_MS)
    }

    fun manual(elapsed: Long): Float {
        if (elapsed !in 0 until DURATION_MS) return REST
        return elapsed.toFloat() / DURATION_MS
    }

    /** Begin and finish one full band clear of the outermost tiles. */
    fun front(bounds: Bounds, progress: Float): Float {
        val x = bounds.size.x > bounds.size.z
        val near = if (x) bounds.min.x else bounds.min.z
        val far = if (x) bounds.max.x else bounds.max.z
        return (far + RUN_OVER / 2 - (far - near + RUN_OVER) * progress).toFloat()
    }

    /** How far ([x], [z]) lies behind the winding crest at [front], metres: `crestDistance` in `technical.mat`. */
    fun crest(bounds: Bounds, x: Double, z: Double, front: Double): Double = crest(bounds.size.x > bounds.size.z, x, z, front)

    /** [along]: the crest runs along x. */
    fun crest(along: Boolean, x: Double, z: Double, front: Double): Double {
        val across = if (along) z else x
        return (if (along) x else z) - front + 1.36 * sin(1.08 * across + 0.19 * front) + 0.53 * sin(2.31 * across - 0.28 * front) + 0.24 * sin(3.75 * across + 0.16 * front)
    }
}

/** One shared GPU draw, up to five independent crests. Rapid taps wait their
 * turn instead of rewinding an existing crest or creating more draw calls. */
internal class RoofWaves {
    private val starts = ArrayDeque<Long>()
    fun clear() = starts.clear()
    fun tap(now: Long) {
        advance(now)
        val spaced = starts.lastOrNull()?.plus(300L) ?: now
        val free = if (starts.size < 5) now else starts[starts.size-5] + RoofRipple.DURATION_MS
        starts.addLast(maxOf(now, spaced, free))
    }
    fun advance(now: Long): Float {
        while (starts.isNotEmpty() && now - starts.first() >= RoofRipple.DURATION_MS) starts.removeFirst()
        return progress(0, now)
    }
    /** When crest [i] sets off, on the frame clock; null when there is none. */
    fun start(i: Int): Long? = starts.getOrNull(i)
    /** How long ago each wave now on the roof began, milliseconds. */
    fun elapsed(now: Long): FloatArray = starts.filter { now - it in 0 until RoofRipple.DURATION_MS }.map { (now - it).toFloat() }.toFloatArray()
    private fun progress(i: Int, now: Long) = starts.getOrNull(i)?.let { RoofRipple.manual(now - it) } ?: RoofRipple.REST
    fun front(bounds: Bounds, i: Int, now: Long): Float {
        val p = progress(i, now)
        return if (p == RoofRipple.REST) 10000f else RoofRipple.front(bounds, p)
    }
}
