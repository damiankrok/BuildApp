package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import java.time.Instant
import kotlin.math.sqrt

/** Shared values for the island's sky: springs, drift clock, scale and the Moon. Sun and Moon directions point out of the scene. */
internal object IslandSky {
    /** The bare stone the springs may leave from: never a hanging creeper, root or moss. */
    private val STONE = setOf(SceneryTone.GRANITE, SceneryTone.SLATE, SceneryTone.SHALE)

    /** Pick a real vertex well below the soil. Prefer exposed ledges close to a
     * cleft, so the stream clears the narrower part of the rock as it drops. */
    fun spring(plot: Plot, cliff: List<SceneryMesh>, side: Int): Vec3 {
        val depth = FloatingIsland.depth(plot)
        var best = Double.NEGATIVE_INFINITY
        var source = Vec3.ZERO
        for (mesh in cliff) {
            if (mesh.tone !in STONE) continue
            val p = mesh.positions
            for (i in p.indices step 3) {
                val x = p[i] - plot.offsetX
                val y = p[i+1].toDouble()
                val z = p[i+2] - plot.offsetZ
                val drop = -(y + Scenery.BASE_THICK_M) / depth
                if (drop !in 0.21..0.48 || z*side < 0) continue
                val dx = x / plot.width - 0.12*side
                val score = side*z / plot.depth - 1.8*dx*dx -
                    0.67*kotlin.math.abs(drop - if (side > 0) 0.26 else 0.36)
                if (score > best) {
                    source = Vec3(x,y,z)
                    best = score
                }
            }
        }
        return source
    }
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
