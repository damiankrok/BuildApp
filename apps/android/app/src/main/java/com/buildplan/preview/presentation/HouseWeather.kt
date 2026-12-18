package com.buildplan.preview.presentation

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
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
) {
    val lit get() = phase != SunPhase.DAY
}

internal data class WeatherStation(val code: String, val name: String, val lat: Double, val lon: Double)
internal data class Observation(val time: Instant, val sky: SkyCondition) {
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
        val rad = PI / 180
        fun distance(s: WeatherStation): Double {
            val h = sin((lat - s.lat) * rad / 2).pow(2) +
                cos(lat * rad) * cos(s.lat * rad) * sin((lon - s.lon) * rad / 2).pow(2)
            return 12742 * asin(sqrt(h.coerceIn(0.0, 1.0)))
        }
        return stations.minByOrNull(::distance)?.takeIf { distance(it) <= 100 }
    }

    /** With a station use the approximate solar height (NOAA fractional-year equations). */
    fun phase(now: Instant, station: WeatherStation?, zone: ZoneId = ZoneId.systemDefault()): SunPhase {
        if (station == null) return when (now.atZone(zone).hour) {
            in 7..17 -> SunPhase.DAY
            in 5..6, in 18..19 -> SunPhase.DUSK
            else -> SunPhase.NIGHT
        }
        val utc = now.atZone(ZoneOffset.UTC)
        val minutes = utc.hour * 60 + utc.minute
        val g = 2 * PI / utc.toLocalDate().lengthOfYear() * (utc.dayOfYear - 1.5 + minutes / 1440.0)
        val dec = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2*g) +
            0.000907 * sin(2*g) - 0.002697 * cos(3*g) + 0.00148 * sin(3*g)
        val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) -
            0.014615 * cos(2*g) - 0.040849 * sin(2*g))
        val angle = Math.toRadians((minutes + eq) / 4 + station.lon - 180)
        val lat = Math.toRadians(station.lat)
        val height = Math.toDegrees(asin(sin(lat)*sin(dec) + cos(lat)*cos(dec)*cos(angle)))
        return when {
            height > 6 -> SunPhase.DAY
            height < -6 -> SunPhase.NIGHT
            else -> SunPhase.DUSK
        }
    }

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
        return Observation(date.toInstant(ZoneOffset.UTC), condition).takeIf { it.currentAt(now) }
    }
}
