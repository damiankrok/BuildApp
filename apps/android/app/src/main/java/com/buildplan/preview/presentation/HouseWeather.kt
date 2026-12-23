package com.buildplan.preview.presentation

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

enum class SunPhase { DAY, DUSK, NIGHT }
enum class SkyCondition { CLEAR, CLOUD, RAIN, SNOW, FOG }

/** Only resolved, low-frequency changes reach the renderer. No location or clock in ViewerState. */
data class HouseWeather(
    val phase: SunPhase = SunPhase.DAY,
    val sky: SkyCondition = SkyCondition.CLEAR,
    val clock: SkyClock? = null,
    /** How much snow lies on the ground, in centimetres. It stays when the sky clears and may be there before it falls. */
    val cover: Float = if (sky == SkyCondition.SNOW) USUAL_COVER else 0f,
    /** How hard the rain or the snow falls, 0..1; without either sky it means nothing. */
    val fall: Float = USUAL_FALL,
) {
    val lit get() = phase != SunPhase.DAY
    val snowLies get() = cover > 0f

    // The seam of 1418 between the weather, the ground, the sounds and the birds, as long as one condition says it all.
    /** How much of the sky is cloud: 0 clear, 1 overcast. */
    val clouds: Float get() = if (sky == SkyCondition.CLEAR) 0f else 1f
    /** How hard it rains now, 0..1. */
    val rainNow: Float get() = if (sky == SkyCondition.RAIN) fall else 0f
    /** How hard it snows now, 0..1. */
    val snowNow: Float get() = if (sky == SkyCondition.SNOW) fall else 0f
    /** 0 a calm, 1 a gale. */
    val wind: Float get() = when (sky) { SkyCondition.CLEAR -> 0.16f; SkyCondition.FOG -> 0.04f; SkyCondition.CLOUD -> 0.3f; else -> 0.18f + 0.42f * fall }

    /** What has to change before anything but the sun's place and strength does: another sky, another set of lights. */
    internal val mood get() = listOf(phase, sky, snowLies, clock == null, clock?.moonlight, clock?.source == null)

    companion object {
        /** What "Śnieg" chosen by hand shows. */
        const val USUAL_COVER = 20f
        const val MOST_COVER = 60f
        const val USUAL_FALL = 0.55f
    }
}

internal data class WeatherStation(val code: String, val name: String, val lat: Double, val lon: Double) {
    val at get() = GeoPoint(lat, lon)
}

/** [fall]: how hard it rains or snows, 0..1, from the report's own "light" and "heavy". */
internal data class Observation(val time: Instant, val sky: SkyCondition, val fall: Float = HouseWeather.USUAL_FALL) {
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
    private val snow = Regex("""[-+]?(?:SH|TS|FZ|DR|BL)?(?:RA|DZ)?(?:SN|SG|PL|GS|GR)[A-Z]*""")
    private val rain = Regex("""[-+]?(?:SH|TS|FZ)?(?:RA|DZ)[A-Z]*""")
    private val fog = Regex("""(?:FZ|MI|BC|PR)?(?:BR|FG|HZ)""")

    fun parse(text: String, station: WeatherStation, now: Instant): Observation? {
        val lines = text.trim().lines()
        val date = runCatching { LocalDateTime.parse(lines.first(), stamp) }.getOrNull() ?: return null
        val tokens = lines.getOrNull(1)?.trim()?.split(Regex("""\s+"""))
            ?.dropWhile { it == "METAR" || it == "SPECI" } ?: return null
        if (tokens.firstOrNull() != station.code || tokens.getOrNull(1) != date.format(issue)) return null
        val fields = tokens.drop(2).takeWhile { !forecast.matches(it) }
        val condition = when {
            fields.any(snow::matches) -> SkyCondition.SNOW
            fields.any(rain::matches) -> SkyCondition.RAIN
            fields.any(fog::matches) -> SkyCondition.FOG
            fields.any { it.startsWith("BKN") || it.startsWith("OVC") || it.startsWith("VV") || it == "TS" } -> SkyCondition.CLOUD
            fields.any { it.startsWith("FEW") || it.startsWith("SCT") || it in listOf("CAVOK", "NSC", "SKC", "CLR", "NCD") } -> SkyCondition.CLEAR
            else -> return null
        }
        val falling = when (condition) {
            SkyCondition.SNOW -> fields.first(snow::matches)
            SkyCondition.RAIN -> fields.first(rain::matches)
            else -> null
        }
        val fall = when (falling?.first()) { '-' -> 0.32f; '+' -> 1f; else -> HouseWeather.USUAL_FALL }
        return Observation(date.toInstant(ZoneOffset.UTC), condition, fall).takeIf { it.currentAt(now) }
    }
}
