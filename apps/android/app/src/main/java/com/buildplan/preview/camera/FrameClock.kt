package com.buildplan.preview.camera

/** Convert vsync timestamps to millisecond steps without losing the sub-millisecond part every frame. */
internal class FrameClock {
    private var previousMs = Long.MIN_VALUE

    fun step(frameNanos: Long): Long {
        val nowMs = frameNanos / 1_000_000L
        val lastMs = previousMs
        if (lastMs != Long.MIN_VALUE && nowMs <= lastMs) return 0L
        previousMs = nowMs
        return if (lastMs == Long.MIN_VALUE) 0L else nowMs - lastMs
    }

    fun reset() { previousMs = Long.MIN_VALUE }
}
