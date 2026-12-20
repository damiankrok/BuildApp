package com.buildplan.preview.presentation

import java.time.Instant
import kotlin.math.sqrt

/** Slow-changing values for a single transparent batch. Sun and Moon directions point out of the scene. */
internal object IslandSky {
    const val PEAKS = 13
    const val CLOUDS = 21
    const val PERIOD = 96_000L
    fun wind(clockMs: Long) = (clockMs % PERIOD / 50L * 50L).toFloat() / PERIOD

    fun span(plot: Plot, radius: Double) =
        (0.94 * sqrt(plot.width * plot.depth)).coerceAtMost(1.76 * radius.coerceAtLeast(0.5)).toFloat()

    /** The aerial volume fades in only when the camera backs away from the house. */
    fun panorama(distance: Double, radius: Double): Float {
        val t = ((distance / radius.coerceAtLeast(0.5) - 2.45) / 3.65).coerceIn(0.0,1.0)
        return (t*t*(3-2*t)).toFloat()
    }

    class Disc(val centre: FloatArray, val light: FloatArray, val brightness: Float, val phase: Float)

    fun moon(weather: HouseWeather, now: Instant): Disc? {
        if (weather.sky != SkyCondition.CLEAR) return null
        // Manual night has a fixed lighting rig. Keep its bearing, but show today's phase.
        if (weather.clock == null && weather.phase != SunPhase.NIGHT) return null
        val sky = weather.clock ?: HouseClimate.clock(now, null)
        val position = if (weather.clock != null) sky.moon else SkyPosition(13.33, 212.38)
        if (position.altitude <= 0.0 || sky.illuminated <= 0.015) return null
        val strength = when (weather.phase) {
            SunPhase.NIGHT -> 1f
            SunPhase.DUSK -> 0.82f
            SunPhase.DAY -> 0.35f
        } * ((position.altitude - 1.0) / 6.0).coerceIn(0.0, 1.0).toFloat()
        fun outward(at: SkyPosition) = at.rays().also { a -> for (i in a.indices) a[i] = -a[i] }
        return Disc(outward(position), outward(sky.sun), strength, (2 * sky.illuminated - 1).toFloat())
    }
}
