package com.buildplan.preview.render

import kotlin.math.sqrt

/**
 * How many pixels the CINEMATIC look draws, as one resolution scale per axis. Its cost is per pixel, so a phone's 1440p
 * window costs almost twice a 1080p one for a picture nobody can tell apart.
 *
 * The scale is one number for the window, the same at rest and in motion (1414). 1413 let the engine lower it while the
 * camera moved: on Adreno Filament has no GPU timer to steer by, and every step reallocated each buffer of the frame and
 * showed as a change of sharpness.
 */
object RenderBudget {
    /** Just above a 1080 × 2340 window: that one is drawn at full resolution. */
    const val PIXELS = 2_600_000f

    fun scale(width: Int, height: Int): Float =
        sqrt(PIXELS / (width.coerceAtLeast(1).toFloat() * height.coerceAtLeast(1))).coerceAtMost(1f)
}
