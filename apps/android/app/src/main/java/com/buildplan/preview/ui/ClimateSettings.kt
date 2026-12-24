package com.buildplan.preview.ui

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.buildplan.preview.presentation.*
import java.io.IOException
import org.json.JSONArray
import org.json.JSONException
import java.net.URL
import java.time.Instant
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate

/**
 * The hour on the dial, and three things of the weather chosen apart: the sky, what falls from it and how hard, and the
 * snow on the ground. Only explicit choices survive a restart.
 * No device position, report or location permission is needed to start.
 *
 * The weather outside comes from three public services, each asked on its own and each allowed to fail: the nearest
 * airport's report (what the sky does), the nearest rain gauge (whether and how hard it falls here) and the morning
 * measurement of the snow on the ground. [gaugeList] is the text of the gauges' list, read when it is first needed.
 */
internal class ClimateSettings(private val prefs: SharedPreferences, private val gaugeList: () -> String = { "" }) {
    var station by mutableStateOf(HouseClimate.stations.find { it.code == prefs.getString("weather.station", null) })
        private set

    /** Where the phone last was, to about 10 km; null when a city was picked from the list. */
    var here by mutableStateOf(prefs.getString("weather.here", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }
        ?.takeIf { it.size == 2 }?.let { GeoPoint(it[0], it[1]) })
        private set

    /** The snow on the ground chosen by hand, in centimetres; null leaves it to what falls. */
    var ownCover by mutableStateOf(if (prefs.contains(KEY_COVER)) prefs.getFloat(KEY_COVER, 0f).coerceIn(0f, HouseWeather.MOST_COVER) else null)
        private set

    // Up to 1417 one word stood for the sky and for what fell from it (`weather.sky`).
    var sky by mutableStateOf(SkyCover.entries.find { it.name == prefs.getString(KEY_SKY, null) } ?: skyOf(prefs.getString(KEY_OLD_SKY, null)))
        private set
    var falls by mutableStateOf(Falling.entries.find { it.name == prefs.getString(KEY_FALLS, null) } ?: fallingOf(prefs.getString(KEY_OLD_SKY, null)))
        private set

    /** How hard it falls, 0..1; kept while nothing does. */
    var fall by mutableStateOf(prefs.getFloat(KEY_FALL, HouseWeather.USUAL_FALL).takeIf { it.isFinite() }?.coerceIn(LEAST_FALL, 1f) ?: HouseWeather.USUAL_FALL)
        private set

    /** The weather outside is followed: every control stands where the reports put it. */
    var live by mutableStateOf(prefs.getBoolean(KEY_LIVE, station != null))
        private set

    /** The hour chosen by hand, minutes after midnight; null follows the phone's own time. */
    var minutes by mutableStateOf(savedMinutes(prefs))
        private set
    var report by mutableStateOf<Observation?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var rain by mutableStateOf<Rainfall?>(null)
        private set
    var snow by mutableStateOf<Pair<GroundSnow.Station, SnowDepth>?>(null)
        private set
    private var attemptedAt = Instant.EPOCH
    private var snowAt = Instant.EPOCH
    private var gauges: List<RainGauge>? = null

    /** Turn the dial. [done] is false while the finger is still on it: nothing is written until it lifts. */
    fun turn(next: Int?, done: Boolean = true) {
        minutes = next?.let { Math.floorMod(it, DAY_MINUTES) }
        if (done) prefs.edit().putInt(KEY_MINUTES, minutes ?: FOLLOW_PHONE).apply()
    }

    /**
     * A clear sky with the sun at noon, nothing falling and nothing lying: how every start looks. What was chosen before,
     * the followed place too, stays written and is taken up again only by the owner's hand.
     */
    fun sunnyNoon() {
        live = false
        sky = SkyCover.CLEAR
        falls = Falling.NOTHING
        ownCover = null
        minutes = NOON
    }

    /** Another sky. What falls and what lies stay. */
    fun choose(next: SkyCover) {
        takeOver()
        sky = next
        save()
    }

    /** Let it rain or snow, or stop it. The snow that lies outlasts the fall; a cleared ground does not keep new snow away. */
    fun drop(next: Falling) {
        takeOver()
        if (next == Falling.SNOW) { if (ownCover == 0f) ownCover = null }
        else if (falls == Falling.SNOW && ownCover == null) ownCover = HouseWeather.USUAL_COVER
        falls = next
        save()
    }

    /** Push the strength of what falls. As with the dial, nothing is written until the finger lifts. */
    fun blow(strength: Float, done: Boolean = true) {
        takeOver()
        fall = strength.coerceIn(LEAST_FALL, 1f)
        if (done) save()
    }

    /** Push the snow slider. */
    fun lay(cm: Float, done: Boolean = true) {
        takeOver()
        ownCover = cm.coerceIn(0f, HouseWeather.MOST_COVER)
        if (done) save()
    }

    /** Stop following the weather outside; everything stays as it was last seen. */
    fun hold() {
        takeOver()
        save()
    }

    /** The first touch of a control while the weather outside is followed: it goes on from there, by hand. */
    private fun takeOver() {
        if (!live) return
        outside(Instant.now())?.let { seen ->
            sky = seen.sky
            falls = seen.falls
            fall = seen.fall
            ownCover = seen.cover
        }
        live = false
    }

    private fun save() {
        prefs.edit().putBoolean(KEY_LIVE, false).putString(KEY_SKY, sky.name).putString(KEY_FALLS, falls.name).putFloat(KEY_FALL, fall).apply {
            ownCover?.let { putFloat(KEY_COVER, it) } ?: remove(KEY_COVER)
        }.remove(KEY_OLD_SKY).apply()
    }

    /** Follow the weather at [next]; [from] is the phone's own place when that is how the station was found. */
    fun follow(next: WeatherStation? = station, from: GeoPoint? = if (next == station) here else null) {
        val place = from?.rounded()
        if (next != station || place != here) {
            attemptedAt = Instant.EPOCH
            if (next != station) report = null
            rain = null
            snow = null
            snowAt = Instant.EPOCH
        }
        station = next
        here = place
        live = true
        prefs.edit().putBoolean(KEY_LIVE, true).putString("weather.station", next?.code)
            .putString("weather.here", place?.let { "${it.lat},${it.lon}" }).apply()
    }

    /** What is outside now, or null while nothing is followed. */
    fun outside(now: Instant): Outside? {
        val place = station ?: return null
        if (!live) return null
        return Outside.of(report?.takeIf { it.currentAt(now) }, (here ?: place.at).distanceTo(place.at), rain, snow?.second)
    }

    /** What the controls stand at: the weather outside while it is followed, otherwise what was chosen. */
    fun shown(now: Instant): Outside = outside(now) ?: Outside(sky, falls, fall, ownCover ?: if (falls == Falling.SNOW) HouseWeather.USUAL_COVER else 0f)

    /** The phone's time the light last followed, to the minute. */
    var clockTime by mutableStateOf(Instant.EPOCH)
        private set

    fun resolved(now: Instant): HouseWeather {
        val clock = minutes?.let { HouseClimate.dial(it, station) } ?: run {
            clockTime = now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
            HouseClimate.clock(clockTime, station)
        }
        return shown(now).let { HouseWeather(clock.phase, it.sky, clock, it.falls, it.fall, it.cover, it.wind) }
    }

    suspend fun refresh(now: Instant) {
        val place = station ?: return
        val at = here ?: place.at
        if (report?.currentAt(now) == false) report = null
        if (rain?.let { it.time < now.minusSeconds(3600) } == true) rain = null
        val silent = report == null && rain == null
        if (now >= attemptedAt && now < attemptedAt.plusSeconds(if (silent) 300L else 600L)) return
        loading = true
        try {
            coroutineScope {
                val sky = async(Dispatchers.IO) { ask(metar(place))?.let { HouseClimate.parse(it, place, Instant.now()) } }
                val fallen = async(Dispatchers.IO) { rainNear(at, now) }
                // Measured once a day: asked again after three hours, or soon when it was not there.
                val due = now < snowAt || now >= snowAt.plusSeconds(if (snow == null) 1800L else 10_800L)
                val lying = if (due) async(Dispatchers.IO) { snowNear(at, now) } else null
                val r = sky.await()
                val f = fallen.await()
                val l = lying?.await()
                if (place == station && at == (here ?: place.at)) {
                    attemptedAt = now
                    if (r != null) report = r
                    if (f != null) rain = f
                    if (due) { snowAt = now; if (l != null) snow = l }
                }
            }
        } finally {
            loading = false
        }
    }

    private fun metar(place: WeatherStation): String {
        require(place in HouseClimate.stations)
        return "https://tgftp.nws.noaa.gov/data/observations/metar/stations/${place.code}.TXT"
    }

    private fun rainNear(at: GeoPoint, now: Instant): Rainfall? {
        val all = gauges ?: RainGauge.read(gaugeList()).also { gauges = it }
        return RainGauge.near(all, at).firstNotNullOfOrNull { gauge ->
            val text = ask(RainGauge.url(gauge.code)) ?: return@firstNotNullOfOrNull null
            try {
                val row = JSONArray(text).optJSONObject(0)?.takeIf { it.optString("kod_stacji") == gauge.code }
                row?.let { Rainfall.of(gauge, now) { name -> if (it.isNull(name)) null else it.optString(name) } }
            } catch (_: JSONException) {
                null // Not an answer of this service; the next gauge is asked.
            }
        }
    }

    private fun snowNear(at: GeoPoint, now: Instant): Pair<GroundSnow.Station, SnowDepth>? =
        GroundSnow.nearest(GroundSnow.bulletins.flatMap { url -> ask(url)?.let { GroundSnow.parse(it, now) }.orEmpty() }, at, now)

    /** A short public text, or null when it cannot be had now. */
    private fun ask(address: String): String? = try {
        val connection = URL(address).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 3500
            connection.readTimeout = 4000
            connection.useCaches = false
            if (connection.responseCode != 200) null else connection.inputStream.use { input ->
                val data = ByteArray(8192)
                var n = 0
                while (n < data.size) {
                    val count = input.read(data, n, data.size - n)
                    if (count < 0) break
                    n += count
                }
                if (n == data.size) null else String(data, 0, n, Charsets.UTF_8)
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        null // No network, or the service is down: the panel says there is no current measurement.
    } catch (_: SecurityException) {
        null
    }

    companion object {
        const val DAY_MINUTES = 1440
        const val NOON = 12 * 60
        private const val KEY_MINUTES = "weather.minutes"
        private const val FOLLOW_PHONE = -1
        private const val KEY_COVER = "weather.cover"
        private const val KEY_LIVE = "weather.live"
        private const val KEY_SKY = "weather.clouds"
        private const val KEY_FALLS = "weather.falls"
        private const val KEY_FALL = "weather.fall"
        private const val KEY_OLD_SKY = "weather.sky"

        /** Less than this would be nothing at all. */
        const val LEAST_FALL = 0.12f

        /** Up to 1417 there was one choice of five; rain and snow then always came out of a covered sky. */
        internal fun skyOf(saved: String?): SkyCover = when (saved) {
            "CLOUD", "RAIN", "SNOW" -> SkyCover.OVERCAST
            "FOG" -> SkyCover.FOG
            else -> SkyCover.CLEAR
        }

        internal fun fallingOf(saved: String?): Falling = when (saved) {
            "RAIN" -> Falling.RAIN
            "SNOW" -> Falling.SNOW
            else -> Falling.NOTHING
        }

        /** Up to 1413 there were four choices; each stands at the hour whose light is nearest to what it showed. */
        internal fun hourOf(saved: String?): Int? = when (saved) {
            "DAY" -> 16 * 60
            "NIGHT" -> 23 * 60 + 30
            "AUTO" -> null
            else -> 19 * 60 + 25
        }

        private fun savedMinutes(prefs: SharedPreferences): Int? =
            if (prefs.contains(KEY_MINUTES)) prefs.getInt(KEY_MINUTES, FOLLOW_PHONE).takeIf { it in 0 until DAY_MINUTES }
            else hourOf(prefs.getString("weather.sun", null))
    }
}

@Composable
internal fun ClimateEffect(model: PreviewViewModel) {
    val settings = model.climate
    val owner = LocalLifecycleOwner.current
    // A choice — also every step of a turning dial — reaches the house at once; a slow step is skipped, never queued.
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { listOf(settings.minutes, settings.sky, settings.falls, settings.fall, settings.ownCover, settings.live, settings.station, settings.here,
                settings.report, settings.rain, settings.snow) }
                .conflate().collect { model.applyWeather(settings.resolved(Instant.now())) }
        }
    }
    // With "Moja lokalizacja" the place is looked up again whenever the app comes to the front: the phone may have moved.
    val context = LocalContext.current
    if (settings.live && settings.here != null) LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val point = nearby(context) ?: return@repeatOnLifecycle
            HouseClimate.nearest(point.latitude, point.longitude)?.let { settings.follow(it, GeoPoint(point.latitude, point.longitude)) }
        }
    }
    // The minute tick runs only for the phone's own time and for a live station.
    val follows = settings.minutes == null
    val observed = settings.live && settings.station != null
    if (follows || observed) LaunchedEffect(owner, follows, settings.station, observed) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                if (observed) settings.refresh(Instant.now())
                if (follows) model.applyWeather(settings.resolved(Instant.now()))
                delay(60_000L - Math.floorMod(System.currentTimeMillis(), 60_000L))
            }
        }
    }
}
