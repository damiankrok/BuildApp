package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds

/** A travelling, curved crest. Unlike assembly, the roof and every tile remain visible throughout. */
internal object RoofRipple {
    const val FIRST_MS = 5_500L
    const val PERIOD_MS = 15_000L
    const val DURATION_MS = 3_150L
    const val HEIGHT = 0.285f
    const val REST = -1f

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
        return (far + 4.55 - (far - near + 9.1) * progress).toFloat()
    }
}
