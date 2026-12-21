package com.buildplan.preview.render

import kotlin.math.sqrt

/**
 * How many pixels the CINEMATIC look draws, as Filament's resolution scale per axis. Its cost is per pixel (four
 * samples, occlusion, bloom, soft shadows), so a phone's 1440p window costs almost twice a 1080p one for a picture
 * nobody can tell apart. At rest the scale is fixed, so a still frame is always equally sharp; while the camera
 * travels, the GPU's own timing may lower it down to [min] to hold the display's rate.
 */
data class RenderBudget(val min: Float, val max: Float) {
    companion object {
        /** Just above a 1080 × 2340 window: that one rests at full resolution. */
        const val REST_PIXELS = 2_600_000f
        const val MOVING_PIXELS = 2_000_000f
        const val MOVING_FLOOR = 0.6f

        fun of(width: Int, height: Int, moving: Boolean): RenderBudget {
            val pixels = width.coerceAtLeast(1).toFloat() * height.coerceAtLeast(1)
            fun cap(budget: Float) = sqrt(budget / pixels).coerceAtMost(1f)
            if (!moving) return cap(REST_PIXELS).let { RenderBudget(it, it) }
            val max = cap(MOVING_PIXELS)
            return RenderBudget(minOf(max, MOVING_FLOOR), max)
        }
    }
}
