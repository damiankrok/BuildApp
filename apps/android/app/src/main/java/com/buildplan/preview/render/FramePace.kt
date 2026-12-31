package com.buildplan.preview.render

/** Which vsyncs of a fast panel are let go by, so that the frames drawn come evenly and no oftener than about sixty a second. */
internal object FramePace {
    /** Less than this since the last frame is a vsync of a 120 Hz panel or faster; a 90 Hz panel's 11.1 ms are all drawn. */
    private const val LEAST_NANOS = 10_500_000L

    fun skips(sinceLastNanos: Long): Boolean = sinceLastNanos in 1 until LEAST_NANOS
}
