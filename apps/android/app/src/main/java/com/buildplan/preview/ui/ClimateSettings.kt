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

/** Only explicit choices survive a restart. No device position, report or location permission is needed to start. */
internal class ClimateSettings(private val prefs: SharedPreferences) {
    var station by mutableStateOf(HouseClimate.stations.find { it.code == prefs.getString("weather.station", null) })
        private set
    var manual by mutableStateOf(SkyCondition.entries.find { it.name == prefs.getString("weather.sky", null) } ?: SkyCondition.CLEAR)
        private set
    var light by mutableStateOf(SunPhase.entries.find { it.name == prefs.getString("weather.sun", "DUSK") })
        private set
    var report by mutableStateOf<Observation?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    private var attemptedAt = Instant.EPOCH

    fun light(next: SunPhase?) {
        light = next
        prefs.edit().putString("weather.sun", next?.name ?: "AUTO").apply()
    }

    fun select(next: WeatherStation?, sky: SkyCondition = manual) {
        if (next != station) {
            attemptedAt = Instant.EPOCH
            report = null
        }
        station = next
        manual = sky
        if (next != null) light(null)
        prefs.edit().putString("weather.station", next?.code).putString("weather.sky", sky.name).apply()
    }

    var clockTime by mutableStateOf(Instant.EPOCH)
        private set

    fun resolved(now: Instant): HouseWeather {
        val sky = if (station == null) manual else report?.takeIf { it.currentAt(now) }?.sky ?: SkyCondition.CLOUD
        light?.let { return HouseWeather(it, sky) }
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
}

@Composable
internal fun ClimateEffect(model: PreviewViewModel) {
    val settings = model.climate
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, settings.station, settings.light, settings.manual) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val now = Instant.now()
                model.applyWeather(settings.resolved(now))
                if (settings.station != null) {
                    settings.refresh(now)
                    model.applyWeather(settings.resolved(Instant.now()))
                } else if (settings.light != null) break
                delay(60_000L - Math.floorMod(System.currentTimeMillis(), 60_000L))
            }
        }
    }
}
