package com.buildplan.preview.presentation

import java.time.Instant
import kotlin.math.*

/** Geometric altitude, and bearing clockwise from north. No terrain, refraction or building obstruction. */
data class SkyPosition(val altitude: Double, val azimuth: Double) {
    /** Filament wants ray travel. ModelFrame puts the south facade at +Z, the east garage at +X. */
    fun rays(): FloatArray {
        val h = Math.toRadians(altitude)
        val a = Math.toRadians(azimuth)
        return floatArrayOf((-cos(h) * sin(a)).toFloat(), -sin(h).toFloat(), (cos(h) * cos(a)).toFloat())
    }
}

data class SkyClock(val sun: SkyPosition, val moon: SkyPosition, val illuminated: Double) {
    val phase get() = when {
        sun.altitude > 6 -> SunPhase.DAY
        sun.altitude < -6 -> SunPhase.NIGHT
        else -> SunPhase.DUSK
    }

    // One directional light. No light from below the horizon, even around new moon.
    val source get() = when {
        sun.altitude > 0 -> sun
        moon.altitude > 0 && illuminated > 0.015 -> moon
        else -> null
    }

    val moonlight get() = source === moon

    /** Artistic exposure for a miniature, including the loss of light close to the horizon. */
    fun lux(): Float = when {
        source == null -> 0f
        moonlight -> (9_000 * illuminated.pow(1.6) * (moon.altitude / 12).coerceIn(0.0, 1.0)).toFloat()
        else -> CinematicLook.SUN_LUX * (1 - exp(-sun.altitude / 14)).toFloat()
    }

    companion object {
        private fun sinDeg(x: Double) = sin(Math.toRadians(x % 360))
        private fun cosDeg(x: Double) = cos(Math.toRadians(x % 360))

        /** Low-order ecliptic series (Meeus, chapters 25 and 47). UTC instant includes the calendar date.
         * Local sidereal time uses east-positive longitude. Spherical Earth for lunar parallax.
         * Intended for placing lights, not for astronomical observations. */
        fun at(now: Instant, latitude: Double, longitude: Double): SkyClock {
            val d = now.epochSecond / 86400.0 - 10957.5 // days since J2000 noon
            val obliquity = 23.43929 - 0.000000356 * d
            val sidereal = 280.46061837 + 360.98564736629 * d + longitude
            val sinLat = sinDeg(latitude)
            val cosLat = cosDeg(latitude)
            fun position(lon: Double, lat: Double, parallax: Double = 0.0): SkyPosition {
                val x = cosDeg(lon) * cosDeg(lat)
                val y = sinDeg(lon) * cosDeg(lat)
                val z = sinDeg(lat)
                val equatorialY = y * cosDeg(obliquity) - z * sinDeg(obliquity)
                val polar = y * sinDeg(obliquity) + z * cosDeg(obliquity)
                val equator = x * cosDeg(sidereal) + equatorialY * sinDeg(sidereal)
                val east = equatorialY * cosDeg(sidereal) - x * sinDeg(sidereal)
                val north = polar * cosLat - equator * sinLat
                val up = polar * sinLat + equator * cosLat - parallax
                return SkyPosition(Math.toDegrees(atan2(up, hypot(north, east))),
                    (Math.toDegrees(atan2(east, north)) + 360.0) % 360.0)
            }
            val solarAnomaly = 357.5291 + 0.98560028 * d
            val solarLon = 280.46646 + 0.98564736 * d + 1.9146 * sinDeg(solarAnomaly) +
                0.0200 * sinDeg(2 * solarAnomaly)
            val m = 134.963396 + 13.06499295 * d
            val elong = 297.850192 + 12.19074912 * d
            val f = 93.272095 + 13.22935024 * d
            val lunarLon = 218.316448 + 13.17639648 * d + 6.289 * sinDeg(m) +
                1.274 * sinDeg(2 * elong - m) + 0.658 * sinDeg(2 * elong) + 0.214 * sinDeg(2 * m) -
                0.186 * sinDeg(solarAnomaly) - 0.114 * sinDeg(2 * f) + 0.059 * sinDeg(2 * elong - 2 * m) +
                0.057 * sinDeg(2 * elong - m - solarAnomaly) + 0.053 * sinDeg(2 * elong + m)
            val lunarLat = 5.128 * sinDeg(f) + 0.280 * sinDeg(m + f) + 0.277 * sinDeg(m - f) +
                0.173 * sinDeg(2 * elong - f) + 0.055 * sinDeg(2 * elong - m + f) +
                0.046 * sinDeg(2 * elong - m - f) + 0.033 * sinDeg(2 * elong + f)
            val distanceKm = 385001 - 20905 * cosDeg(m) - 3699 * cosDeg(2 * elong - m) - 2956 * cosDeg(2 * elong)
            return SkyClock(position(solarLon, 0.0), position(lunarLon, lunarLat, 6371 / distanceKm),
                (1.0 - cosDeg(lunarLon - solarLon) * cosDeg(lunarLat)) / 2.0)
        }
    }
}
