package com.buildplan.preview.presentation

import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A place on the map; how far apart two of them are, in kilometres. */
internal data class GeoPoint(val lat: Double, val lon: Double) {
    fun distanceTo(o: GeoPoint): Double {
        val rad = PI / 180
        val h = sin((lat - o.lat) * rad / 2).pow(2) + cos(lat * rad) * cos(o.lat * rad) * sin((lon - o.lon) * rad / 2).pow(2)
        return 12742 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** To a tenth of a degree (about 10 km): all that is ever kept of the phone's position. */
    fun rounded() = GeoPoint(Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0)
}

/** The snow lying at a weather station, in centimetres, as its observer (or its sensor) reported it. */
internal data class SnowDepth(val station: String, val cm: Float, val time: Instant)

/**
 * The snow on the ground from the synoptic reports of the Polish weather service (IMGW), group `4E'sss` of section
 * 333, measured every morning at 06 UTC. NOAA republishes them in three short bulletins that cover the whole country,
 * so nothing about the reader's place is asked. Only stations of the lowlands and the foothills are listed: the two
 * summits say nothing about anybody's garden.
 */
internal object GroundSnow {
    val bulletins = listOf("01", "20", "30").map { "https://tgftp.nws.noaa.gov/data/raw/sm/smpl$it.sowr..txt" }

    class Station(val code: String, val name: String, val lat: Double, val lon: Double) { val at = GeoPoint(lat, lon) }

    val stations = listOf(
        Station("12105", "Koszalin", 54.20, 16.16), Station("12120", "Łeba", 54.75, 17.53),
        Station("12155", "Gdańsk", 54.33, 18.93), Station("12160", "Elbląg", 54.22, 19.54),
        Station("12195", "Suwałki", 54.13, 22.95), Station("12205", "Szczecin", 53.40, 14.62),
        Station("12235", "Chojnice", 53.72, 17.53), Station("12250", "Toruń", 53.04, 18.60),
        Station("12270", "Mława", 53.10, 20.36), Station("12280", "Mikołajki", 53.79, 21.59),
        Station("12295", "Białystok", 53.11, 23.16), Station("12300", "Gorzów Wielkopolski", 52.74, 15.28),
        Station("12330", "Poznań", 52.42, 16.83), Station("12375", "Warszawa", 52.16, 20.96),
        Station("12400", "Zielona Góra", 51.93, 15.52), Station("12424", "Wrocław", 51.10, 16.90),
        Station("12435", "Kalisz", 51.78, 18.08), Station("12465", "Łódź", 51.72, 19.39),
        Station("12495", "Lublin", 51.22, 22.39), Station("12530", "Opole", 50.63, 17.97),
        Station("12566", "Kraków", 50.08, 19.80), Station("12570", "Kielce", 50.81, 20.69),
        Station("12580", "Rzeszów", 50.11, 22.04),
    )

    private const val REACH_KM = 110.0
    /** The next morning's bulletin replaces the last one; a missed one leaves the older measurement standing. */
    private val VALID: Duration = Duration.ofHours(31)

    private val header = Regex("""AAXX\s+(\d\d)(\d\d)\d""")
    private val gap = Regex("""\s+""")

    /** Every station of [text] that says how much snow it has; a station that says nothing about it is left out. */
    fun parse(text: String, now: Instant): List<SnowDepth> {
        val head = header.find(text) ?: return emptyList()
        val time = dayOf(head.groupValues[1].toInt(), head.groupValues[2].toInt(), now) ?: return emptyList()
        return text.substring(head.range.last + 1).split('=').mapNotNull { report ->
            val words = report.trim().split(gap)
            val code = words.first()
            if (code.length != 5 || code.any { !it.isDigit() } || words.size < 3) return@mapNotNull null
            depth(words)?.let { SnowDepth(code, it, time) }
        }
    }

    private fun depth(words: List<String>): Float? {
        val climate = words.indexOf("333")
        if (climate < 0) return null
        // The groups stand in the order of their first digit; behind a 5 the 4s mean radiation, not snow.
        val group = words.drop(climate + 1).takeWhile { it.length == 5 && it[0] < '5' }.firstOrNull { it[0] == '4' }
            // An observer leaves the group out when there is no snow. A machine leaves out what it cannot measure.
            ?: return if (words[1].getOrNull(1) in '1'..'3') 0f else null
        return when (val cm = group.drop(2).toIntOrNull()) {
            null, 0, 999 -> null
            998 -> PATCHES
            997 -> TRACE
            else -> cm.toFloat()
        }
    }

    /** The day the bulletin names is the latest such day of the month that is not ahead of the clock. */
    private fun dayOf(day: Int, hour: Int, now: Instant): Instant? {
        val today = now.plus(Duration.ofHours(1)).atZone(ZoneOffset.UTC)
        for (month in listOf(YearMonth.from(today), YearMonth.from(today).minusMonths(1))) {
            if (day !in 1..month.lengthOfMonth() || hour !in 0..23) continue
            val at = month.atDay(day).atTime(hour, 0).toInstant(ZoneOffset.UTC)
            if (at <= today.toInstant()) return at
        }
        return null
    }

    /** The nearest station's snow, still valid at [now]. */
    fun nearest(depths: List<SnowDepth>, place: GeoPoint, now: Instant): Pair<Station, SnowDepth>? = depths
        .filter { it.time > now.minus(VALID) }
        .mapNotNull { d -> stations.find { it.code == d.station }?.let { it to d } }
        .minByOrNull { it.first.at.distanceTo(place) }?.takeIf { it.first.at.distanceTo(place) <= REACH_KM }

    /** Less than half a centimetre, and snow lying in patches. */
    const val TRACE = 0.4f
    const val PATCHES = 0.8f
}

/** A gauge of the Polish weather service: what fell in the last ten minutes, and how warm it is there. */
internal class RainGauge(val code: String, val name: String, val at: GeoPoint) {
    companion object {
        private const val REACH_KM = 45.0

        /** One gauge a line: code, latitude, longitude, name (`assets/weather/gauges.txt`). */
        fun read(text: String): List<RainGauge> = text.lineSequence().mapNotNull { line ->
            val f = line.split('\t')
            val lat = f.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
            val lon = f.getOrNull(2)?.toDoubleOrNull() ?: return@mapNotNull null
            RainGauge(f[0], f.getOrElse(3) { f[0] }, GeoPoint(lat, lon))
        }.toList()

        /** The gauges nearest to [place], nearest first: a silent one is passed over for the next. */
        fun near(all: List<RainGauge>, place: GeoPoint, count: Int = 3): List<RainGauge> =
            all.filter { it.at.distanceTo(place) <= REACH_KM }.sortedBy { it.at.distanceTo(place) }.take(count)

        fun url(code: String) = "https://danepubliczne.imgw.pl/api/data/meteo/id/$code"
    }
}

/** [mm]: millimetres of water in ten minutes. [celsius] may be missing. */
internal data class Rainfall(val gauge: String, val mm: Float, val celsius: Float?, val time: Instant) {
    companion object {
        private val stamp = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
        private val VALID: Duration = Duration.ofMinutes(60)

        /** From the service's answer for one gauge, already taken apart by name; null when it is old or incomplete. */
        fun of(gauge: RainGauge, now: Instant, field: (String) -> String?): Rainfall? {
            fun fresh(name: String): Pair<Float, Instant>? {
                val at = runCatching { LocalDateTime.parse(field(name + "_data"), stamp).toInstant(ZoneOffset.UTC) }.getOrNull() ?: return null
                if (at < now.minus(VALID) || at > now.plusSeconds(600)) return null
                return field(name)?.toFloatOrNull()?.takeIf { it.isFinite() }?.let { it to at }
            }
            val (mm, time) = fresh("opad_10min") ?: return null
            if (mm !in 0f..60f) return null
            return Rainfall(gauge.name, mm, fresh("temperatura_powietrza")?.first?.takeIf { it in -50f..50f }, time)
        }
    }
}

/** What is outside, put together from the three sources; any of them may be missing. */
internal data class Outside(val sky: SkyCover, val falls: Falling, val fall: Float, val cover: Float, val wind: Float = HouseWeather.usualWind(sky, falls, fall)) {
    companion object {
        /** An airport this near speaks for the place about what falls; one farther off yields to a dry gauge. */
        private const val SAME_WEATHER_KM = 35.0
        /** Up to here falling water is snow, and new snow stays. */
        private const val SNOW_CELSIUS = 0.8f
        /** Freshly fallen since the morning's measurement: it lies, however little. */
        private const val FRESH_COVER = 1.5f

        fun of(report: Observation?, reportKm: Double, rain: Rainfall?, depth: SnowDepth?): Outside {
            val sky = report?.sky ?: SkyCover.OVERCAST
            var falls = report?.falls ?: Falling.NOTHING
            var fall = report?.fall ?: HouseWeather.USUAL_FALL
            val celsius = rain?.celsius ?: report?.celsius
            if (rain != null) {
                val snow = if (falls == Falling.SNOW) (celsius ?: 0f) < 3f else celsius != null && celsius <= SNOW_CELSIUS
                when {
                    // Two tenths are more than the drip of thawing snow, and nothing falls out of a clear sky unless the airport says so.
                    rain.mm >= 0.2f && sky != SkyCover.CLEAR || rain.mm > 0f && falls != Falling.NOTHING -> {
                        falls = if (snow) Falling.SNOW else Falling.RAIN
                        // Snow of 2 mm of water an hour is already heavy; so is rain of 10.
                        val hourly = rain.mm * 6
                        fall = (0.22f + hourly / (if (snow) 2.6f else 13f)).coerceIn(0.22f, 1f)
                    }
                    reportKm > SAME_WEATHER_KM -> falls = Falling.NOTHING
                }
            }
            var cover = depth?.cm ?: 0f
            if (falls == Falling.SNOW && (celsius ?: 0f) <= SNOW_CELSIUS) cover = maxOf(cover, FRESH_COVER)
            return Outside(sky, falls, fall, cover.coerceAtMost(HouseWeather.MOST_COVER), report?.wind ?: HouseWeather.usualWind(sky, falls, fall))
        }
    }
}
