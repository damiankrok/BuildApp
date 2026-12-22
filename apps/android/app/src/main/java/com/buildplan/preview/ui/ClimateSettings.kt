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
 * The hour on the dial, the weather on the slider and the snow on the ground. Only explicit choices survive a restart.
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

    /** The snow on the ground chosen by hand, in centimetres; null leaves it to the weather chosen by hand. */
    var ownCover by mutableStateOf(if (prefs.contains(KEY_COVER)) prefs.getFloat(KEY_COVER, 0f).coerceIn(0f, HouseWeather.MOST_COVER) else null)
        private set

    /** What the slider for the snow shows. */
    val cover: Float get() = ownCover ?: if (manual == SkyCondition.SNOW) HouseWeather.USUAL_COVER else 0f
    var manual by mutableStateOf(SkyCondition.entries.find { it.name == prefs.getString("weather.sky", null) } ?: SkyCondition.CLEAR)
        private set

    /** The slider's last stop: the weather observed at [station]. */
    var live by mutableStateOf(prefs.getBoolean("weather.live", station != null))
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

    fun choose(sky: SkyCondition) {
        live = false
        manual = sky
        // Snow brings its own cover, unless a depth was set by hand; a cleared one does not keep the next snow away.
        if (sky == SkyCondition.SNOW && ownCover == 0f) ownCover = null
        prefs.edit().putBoolean("weather.live", false).putString("weather.sky", sky.name).apply { saveCover(this) }.apply()
    }

    /** Push the snow slider. As with the dial, nothing is written until the finger lifts. */
    fun lay(cm: Float, done: Boolean = true) {
        ownCover = cm.coerceIn(0f, HouseWeather.MOST_COVER)
        if (done) prefs.edit().apply { saveCover(this) }.apply()
    }

    private fun saveCover(to: SharedPreferences.Editor) {
        ownCover?.let { to.putFloat(KEY_COVER, it) } ?: to.remove(KEY_COVER)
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
        prefs.edit().putBoolean("weather.live", true).putString("weather.station", next?.code)
            .putString("weather.here", place?.let { "${it.lat},${it.lon}" }).apply()
    }

    /** What is outside now, or null while nothing is followed. */
    fun outside(now: Instant): Outside? {
        val place = station ?: return null
        if (!live) return null
        return Outside.of(report?.takeIf { it.currentAt(now) }, (here ?: place.at).distanceTo(place.at), rain, snow?.second)
    }

    /** The phone's time the light last followed, to the minute. */
    var clockTime by mutableStateOf(Instant.EPOCH)
        private set

    fun resolved(now: Instant): HouseWeather {
        val seen = outside(now)
        val sky = seen?.sky ?: manual
        val lies = seen?.cover ?: cover
        val fall = seen?.fall ?: HouseWeather.USUAL_FALL
        minutes?.let { return HouseClimate.dial(it, station).let { clock -> HouseWeather(clock.phase, sky, clock, lies, fall) } }
        clockTime = now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
        val clock = HouseClimate.clock(clockTime, station)
        return HouseWeather(clock.phase, sky, clock, lies, fall)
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
        private const val KEY_MINUTES = "weather.minutes"
        private const val FOLLOW_PHONE = -1
        private const val KEY_COVER = "weather.cover"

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
            snapshotFlow { listOf(settings.minutes, settings.manual, settings.ownCover, settings.live, settings.station, settings.here, settings.report,
                settings.rain, settings.snow) }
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
