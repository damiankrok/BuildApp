package com.buildplan.preview.presentation

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

enum class SunPhase { DAY, DUSK, NIGHT }

/** What the sky itself does; what falls from it is another thing ([Falling]). [clouds]: how much of it is covered, 0..1. */
enum class SkyCover(val clouds: Float) { CLEAR(0f), SCATTERED(0.45f), OVERCAST(1f), FOG(1f) }

enum class Falling { NOTHING, RAIN, SNOW }

/**
 * Only resolved, low-frequency changes reach the renderer. No location or clock in ViewerState.
 *
 * The sky, what falls and what lies are three values of their own (1418): it snows out of a sunny sky, and snow lies
 * under any. Whoever only wants to know how much of each there is reads [clouds], [rainNow], [snowNow], [cover], [wind].
 */
data class HouseWeather(
    val phase: SunPhase = SunPhase.DAY,
    val sky: SkyCover = SkyCover.CLEAR,
    val clock: SkyClock? = null,
    val falls: Falling = Falling.NOTHING,
    /** How hard the rain or the snow falls, 0..1; while nothing falls it means nothing. */
    val fall: Float = USUAL_FALL,
    /** How much snow lies on the ground, in centimetres. It stays when the sky clears and may be there before it falls. */
    val cover: Float = if (falls == Falling.SNOW) USUAL_COVER else 0f,
    /** 0 still air … 1 a gale; as measured, or what such weather usually brings. */
    val wind: Float = usualWind(sky, falls, fall),
) {
    /** 0 a clear sky … 1 all of it covered. */
    val clouds: Float get() = sky.clouds
    /** How hard it rains now, 0..1; 0 when it does not. */
    val rainNow: Float get() = if (falls == Falling.RAIN) fall else 0f
    /** How hard it snows now, 0..1; 0 when it does not. */
    val snowNow: Float get() = if (falls == Falling.SNOW) fall else 0f

    /** No sun and no moon comes through. */
    val dull get() = sky == SkyCover.OVERCAST || sky == SkyCover.FOG

    /** The lamps are on: in the dusk and at night, and under a heavy sky while the sun is still low. */
    val lit get() = phase != SunPhase.DAY || clock != null && dull && clock.sun.altitude < if (falls == Falling.NOTHING) 8.0 else 11.0
    val snowLies get() = cover > 0f

    /** What has to change before the materials, the lamps or the sky's own pictures do. All else is a number a light takes. */
    internal val mood get() = listOf(phase, dull, falls == Falling.RAIN, lit, snowLies, clock == null, clock?.moonlight, clock?.source == null)

    /** What makes another picture at once, so the last one melts into it (`ui.LookFade`): [mood], clouds, and what falls. */
    internal val picture get() = listOf(mood, sky, falls)

    companion object {
        /** What "Śnieg" chosen by hand shows. */
        const val USUAL_COVER = 20f
        const val MOST_COVER = 60f
        const val USUAL_FALL = 0.55f

        fun usualWind(sky: SkyCover, falls: Falling, fall: Float): Float = when {
            falls != Falling.NOTHING -> 0.18f + 0.42f * fall
            sky == SkyCover.FOG -> 0.04f
            else -> 0.16f + 0.14f * sky.clouds
        }
    }
}

internal data class WeatherStation(val code: String, val name: String, val lat: Double, val lon: Double) {
    val at get() = GeoPoint(lat, lon)
}

/**
 * One airport's report, taken apart: the sky, what falls and how hard ([fall], from the report's own "light" and
 * "heavy"), the wind (0..1) and the temperature. The last two may be missing.
 */
internal data class Observation(
    val time: Instant, val sky: SkyCover, val falls: Falling = Falling.NOTHING, val fall: Float = HouseWeather.USUAL_FALL,
    val wind: Float? = null, val celsius: Float? = null,
) {
    fun currentAt(now: Instant) = time >= now.minusSeconds(7200) && time <= now.plusSeconds(300)
}

/** A station provides an approximate local observation. Never interpret a forecast as current weather. */
internal object HouseClimate {
    val stations = listOf(
        WeatherStation("EPBY", "Bydgoszcz", 53.10, 17.98),
        WeatherStation("EPGD", "Gdańsk", 54.38, 18.47),
        WeatherStation("EPKT", "Katowice", 50.47, 19.08),
        WeatherStation("EPKK", "Kraków", 50.08, 19.78),
        WeatherStation("EPLB", "Lublin", 51.24, 22.71),
        WeatherStation("EPLL", "Łódź", 51.72, 19.40),
        WeatherStation("EPMO", "Modlin", 52.45, 20.65),
        WeatherStation("EPSY", "Olsztyn", 53.48, 20.94),
        WeatherStation("EPPO", "Poznań", 52.42, 16.83),
        WeatherStation("EPRA", "Radom", 51.39, 21.21),
        WeatherStation("EPRZ", "Rzeszów", 50.11, 22.02),
        WeatherStation("EPSC", "Szczecin", 53.58, 14.90),
        WeatherStation("EPWA", "Warszawa", 52.17, 20.97),
        WeatherStation("EPWR", "Wrocław", 51.10, 16.89),
        WeatherStation("EPZG", "Zielona Góra", 52.14, 15.80),
    )

    fun nearest(lat: Double, lon: Double): WeatherStation? {
        val here = GeoPoint(lat, lon)
        return stations.minByOrNull { it.at.distanceTo(here) }?.takeIf { it.at.distanceTo(here) <= 100 }
    }

    /** A disclosed reference when the owner has not chosen a weather station. */
    val defaultSite = stations.single { it.code == "EPWA" }

    fun clock(now: Instant, station: WeatherStation?): SkyClock {
        val place = station ?: defaultSite
        return SkyClock.at(now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES), place.lat, place.lon)
    }

    /**
     * The sky at a time of day chosen by hand, [minutes] after midnight. It is a spring day (20 April), long enough for
     * a high sun and a real night whatever the season, and the Moon stands full opposite the Sun, so a chosen night is
     * never pitch dark. The phone's own time uses [clock] instead.
     */
    fun dial(minutes: Int, station: WeatherStation?): SkyClock {
        val place = station ?: defaultSite
        val sun = SkyClock.at(DIAL_MIDNIGHT.plusSeconds(minutes * 60L), place.lat, place.lon).sun
        return SkyClock(sun, SkyPosition(-sun.altitude, (sun.azimuth + 180.0) % 360.0), 1.0)
    }

    /** Midnight, 20 April, in Polish summer time. */
    private val DIAL_MIDNIGHT = Instant.parse("2026-04-19T22:00:00Z")

    private val stamp = DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm", Locale.ROOT)
        .withResolverStyle(java.time.format.ResolverStyle.STRICT)
    private val issue = DateTimeFormatter.ofPattern("ddHHmm'Z'", Locale.ROOT)
    private val forecast = Regex("""(?:TEMPO|BECMG|RMK|PROB\d\d|NOSIG)""")
    // Snow only blown about (DRSN, BLSN) does not fall; hail comes down with the rain of a storm.
    private val snow = Regex("""[-+]?(?:SH|TS|FZ)?(?:RA|DZ)?(?:SN|SG|PL|GS)[A-Z]*""")
    private val rain = Regex("""[-+]?(?:SH|TS|FZ)?(?:RA|DZ|GR)[A-Z]*""")
    private val fog = Regex("""(?:FZ|MI|BC|PR)?(?:BR|FG|HZ)""")
    private val thick = Regex("""(?:FZ)?FG""")
    private val breeze = Regex("""(?:\d{3}|VRB)(\d{2,3})(?:G(\d{2,3}))?(KT|MPS)""")
    private val warmth = Regex("""(M?)(\d\d)/(?:M?\d\d|//)?""")

    /** Knots that count as a gale here. */
    private const val GALE = 34f

    fun parse(text: String, station: WeatherStation, now: Instant): Observation? {
        val lines = text.trim().lines()
        val date = runCatching { LocalDateTime.parse(lines.first(), stamp) }.getOrNull() ?: return null
        val tokens = lines.getOrNull(1)?.trim()?.split(Regex("""\s+"""))
            ?.dropWhile { it == "METAR" || it == "SPECI" } ?: return null
        if (tokens.firstOrNull() != station.code || tokens.getOrNull(1) != date.format(issue)) return null
        val fields = tokens.drop(2).takeWhile { !forecast.matches(it) }
        fun any(vararg starts: String) = fields.any { f -> starts.any(f::startsWith) }
        // The report says both on their own: what covers the sky, and what comes down.
        val coming = fields.firstOrNull(snow::matches) ?: fields.firstOrNull(rain::matches)
        val falls = when { coming == null -> Falling.NOTHING; snow.matches(coming) -> Falling.SNOW; else -> Falling.RAIN }
        val sky = when {
            // Mist beside rain is the rain itself; only real fog stays fog under it.
            fields.any(if (coming == null) fog::matches else thick::matches) -> SkyCover.FOG
            any("BKN", "OVC", "VV") || "TS" in fields -> SkyCover.OVERCAST
            any("SCT") -> SkyCover.SCATTERED
            any("FEW", "CAVOK", "NSC", "SKC", "CLR", "NCD") -> SkyCover.CLEAR
            coming != null -> SkyCover.OVERCAST
            else -> return null
        }
        val fall = when (coming?.first()) { '-' -> 0.32f; '+' -> 1f; else -> HouseWeather.USUAL_FALL }
        val wind = fields.firstNotNullOfOrNull(breeze::matchEntire)?.destructured?.let { (steady, gust, unit) ->
            val knots = (steady.toFloat() + 0.5f * ((gust.toFloatOrNull() ?: steady.toFloat()) - steady.toFloat())) * if (unit == "MPS") 1.944f else 1f
            (knots / GALE).coerceIn(0f, 1f)
        }
        val celsius = fields.firstNotNullOfOrNull(warmth::matchEntire)?.destructured?.let { (below, degrees) -> if (below.isEmpty()) degrees.toFloat() else -degrees.toFloat() }
        return Observation(date.toInstant(ZoneOffset.UTC), sky, falls, fall, wind, celsius).takeIf { it.currentAt(now) }
    }
}
