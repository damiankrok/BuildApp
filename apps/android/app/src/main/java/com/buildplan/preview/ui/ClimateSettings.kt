package com.buildplan.preview.ui

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.buildplan.preview.presentation.*
import java.io.IOException
import java.net.URL
import java.time.Instant
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate

/**
 * The hour on the dial and the weather on the slider. Only explicit choices survive a restart. No device position,
 * report or location permission is needed to start.
 */
internal class ClimateSettings(private val prefs: SharedPreferences) {
    var station by mutableStateOf(HouseClimate.stations.find { it.code == prefs.getString("weather.station", null) })
        private set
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
    private var attemptedAt = Instant.EPOCH

    /** Turn the dial. [done] is false while the finger is still on it: nothing is written until it lifts. */
    fun turn(next: Int?, done: Boolean = true) {
        minutes = next?.let { Math.floorMod(it, DAY_MINUTES) }
        if (done) prefs.edit().putInt(KEY_MINUTES, minutes ?: FOLLOW_PHONE).apply()
    }

    fun choose(sky: SkyCondition) {
        live = false
        manual = sky
        prefs.edit().putBoolean("weather.live", false).putString("weather.sky", sky.name).apply()
    }

    fun follow(next: WeatherStation? = station) {
        if (next != station) {
            attemptedAt = Instant.EPOCH
            report = null
        }
        station = next
        live = true
        prefs.edit().putBoolean("weather.live", true).putString("weather.station", next?.code).apply()
    }

    /** The phone's time the light last followed, to the minute. */
    var clockTime by mutableStateOf(Instant.EPOCH)
        private set

    fun resolved(now: Instant): HouseWeather {
        val sky = if (!live || station == null) manual else report?.takeIf { it.currentAt(now) }?.sky ?: SkyCondition.CLOUD
        minutes?.let { return HouseClimate.dial(it, station).let { clock -> HouseWeather(clock.phase, sky, clock) } }
        clockTime = now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
        val clock = HouseClimate.clock(clockTime, station)
        return HouseWeather(clock.phase, sky, clock)
    }

    suspend fun refresh(now: Instant) {
        val place = station ?: return
        if (report?.currentAt(now) == false) report = null
        if (now >= attemptedAt && now < attemptedAt.plusSeconds(if (report == null) 300L else 1200L)) return
        loading = true
        try {
            val result = withContext(Dispatchers.IO) {
                try { download(place) } catch (_: IOException) { null } catch (_: SecurityException) { null }
            }
            if (place == station) {
                attemptedAt = now
                if (result != null) report = result
            }
        } finally {
            loading = false
        }
    }

    private fun download(place: WeatherStation): Observation? {
        require(place in HouseClimate.stations)
        val url = URL("https://tgftp.nws.noaa.gov/data/observations/metar/stations/${place.code}.TXT")
        val connection = url.openConnection() as HttpsURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 3500
            connection.readTimeout = 4000
            connection.useCaches = false
            if (connection.responseCode != 200) return null
            val body = connection.inputStream.use { input ->
                val data = ByteArray(8192)
                var n = 0
                while (n < data.size) {
                    val count = input.read(data, n, data.size - n)
                    if (count < 0) break
                    n += count
                }
                if (n == data.size) return null
                String(data, 0, n, Charsets.US_ASCII)
            }
            HouseClimate.parse(body, place, Instant.now())
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val DAY_MINUTES = 1440
        private const val KEY_MINUTES = "weather.minutes"
        private const val FOLLOW_PHONE = -1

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
            snapshotFlow { listOf(settings.minutes, settings.manual, settings.live, settings.station, settings.report) }
                .conflate().collect { model.applyWeather(settings.resolved(Instant.now())) }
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
