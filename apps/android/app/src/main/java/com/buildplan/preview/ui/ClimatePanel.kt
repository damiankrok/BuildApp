package com.buildplan.preview.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.buildplan.preview.R
import com.buildplan.preview.presentation.*
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume
import kotlinx.coroutines.*

private fun SkyCondition.label() = when (this) {
    SkyCondition.CLEAR -> R.string.climate_clear
    SkyCondition.CLOUD -> R.string.climate_cloud
    SkyCondition.RAIN -> R.string.climate_rain
    SkyCondition.SNOW -> R.string.climate_snow
    SkyCondition.FOG -> R.string.climate_fog
}

private fun SunPhase?.label() = when (this) {
    SunPhase.DAY -> R.string.climate_day
    SunPhase.DUSK -> R.string.climate_dusk
    SunPhase.NIGHT -> R.string.climate_night
    null -> R.string.climate_clock
}

internal fun HouseWeather.badge() = if (sky == SkyCondition.CLEAR) phase.label() else sky.label()

@Composable
internal fun <T> GlassChoices(items: List<T>, selected: T, title: (T) -> Int, onChoose: (T) -> Unit) {
    val scroll = rememberScrollState()
    Row(
        Modifier.fillMaxWidth().selectableGroup().fadeContentPastEnd(scroll).horizontalScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        for (item in items) {
            val active = item == selected
            Box(
                Modifier.heightIn(min = Sizes.touch).widthIn(min = Sizes.touch)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (active) Palette.Accent else Palette.Ink.copy(alpha = 0.09f))
                    .selectable(active, role = Role.Tab) { onChoose(item) }
                    .padding(horizontal = Space.m),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(title(item)), color = if (active) Palette.GlassInk else Palette.Ink,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private const val APPROXIMATE = Manifest.permission.ACCESS_COARSE_LOCATION

@SuppressLint("MissingPermission") // The check is also repeated if the permission was revoked during the request.
private suspend fun nearby(context: Context): Location? {
    if (ContextCompat.checkSelfPermission(context, APPROXIMATE) != PackageManager.PERMISSION_GRANTED) return null
    val lm = context.getSystemService(LocationManager::class.java) ?: return null
    return withTimeoutOrNull(12_000) {
        suspendCancellableCoroutine { result ->
            val signal = CancellationSignal()
            result.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(lm, LocationManager.NETWORK_PROVIDER, signal,
                    ContextCompat.getMainExecutor(context)) { location ->
                    if (result.isActive) result.resume(location)
                }
            } catch (_: SecurityException) {
                result.resume(null)
            } catch (_: IllegalArgumentException) {
                result.resume(null)
            }
        }
    }
}

@Composable
private fun ClockReadout(settings: ClimateSettings) {
    val now = settings.clockTime
    if (now == java.time.Instant.EPOCH) return
    val place = settings.station
    val sky = remember(now, place) { HouseClimate.clock(now, place) }
    val city = place?.name ?: stringResource(R.string.climate_reference, HouseClimate.defaultSite.name)
    val time = now.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm"))
    val compass = stringArrayResource(R.array.climate_compass)
    @Composable fun angle(name: Int, pos: SkyPosition): String {
        if (pos.altitude <= 0.0) return stringResource(R.string.climate_below, stringResource(name))
        val sector = ((pos.azimuth + 22.5) / 45).toInt() % 8
        return stringResource(R.string.climate_above, stringResource(name), compass[sector],
            kotlin.math.round(pos.altitude).toInt())
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text("$time · $city", color = Palette.Ink, style = MaterialTheme.typography.labelLarge)
        Text(angle(R.string.climate_clear, sky.sun) + "   ·   " + angle(R.string.climate_moon, sky.moon),
            color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ClimatePanel(settings: ClimateSettings, onClose: () -> Unit, modifier: Modifier) {
    val title = stringResource(R.string.climate_title)
    var menu by remember { mutableStateOf(false) }
    var locate by remember { mutableStateOf(false) }
    var notice by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        locate = granted
        if (!granted) notice = R.string.climate_denied
    }
    LaunchedEffect(locate) {
        if (!locate) return@LaunchedEffect
        val point = nearby(context)
        val station = point?.let { HouseClimate.nearest(it.latitude, it.longitude) }
        when {
            point == null -> notice = R.string.climate_denied
            station == null -> notice = R.string.climate_far
            else -> settings.select(station)
        }
        locate = false
    }
    GlassSurface(modifier.semantics { paneTitle = title }, RoundedCornerShape(Radius.sheet),
        tint = Color(0xD0172734), depth = Depth.panel) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.l, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), color = Palette.Ink, style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onClose) {
                    Icon(ShellIcons.close, stringResource(R.string.climate_close), tint = Palette.Ink)
                }
            }
            @Composable fun label(id: Int) = Text(stringResource(id), color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.labelLarge)
            label(R.string.climate_sun)
            GlassChoices(SunPhase.entries + null, settings.light, { it.label() }, settings::light)
            if (settings.light == null) ClockReadout(settings)
            label(R.string.climate_preview)
            GlassChoices<SkyCondition?>(SkyCondition.entries, settings.manual.takeIf { settings.station == null },
                { requireNotNull(it).label() }) {
                locate = false
                notice = 0
                settings.select(null, requireNotNull(it))
            }
            label(R.string.climate_station)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Box(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).clip(RoundedCornerShape(14.dp))
                        .background(Palette.AccentWash).clickable { menu = true }.padding(horizontal = Space.m),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(settings.station?.name ?: stringResource(R.string.climate_pick),
                            Modifier.weight(1f), color = Palette.Ink, style = MaterialTheme.typography.labelLarge)
                        Icon(ShellIcons.chevronDown, null, tint = Palette.Accent)
                    }
                    DropdownMenu(modifier = Modifier.touchLens(), expanded = menu, onDismissRequest = { menu = false }, containerColor = Palette.Sheet) {
                        for (station in listOf(null) + HouseClimate.stations) {
                            DropdownMenuItem(text = {
                                Text(station?.name ?: stringResource(R.string.climate_off), color = Palette.Ink)
                            }, onClick = {
                                menu = false
                                locate = false
                                notice = 0
                                settings.select(station)
                            })
                        }
                    }
                }
                Button(onClick = {
                    notice = 0
                    if (ContextCompat.checkSelfPermission(context, APPROXIMATE) == PackageManager.PERMISSION_GRANTED) locate = true
                    else ask.launch(APPROXIMATE)
                }, enabled = !locate, colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.GlassInk)) {
                    Text(stringResource(R.string.climate_nearby))
                }
            }
            val report = settings.report
            val station = settings.station
            val status = when {
                locate -> stringResource(R.string.climate_searching)
                notice != 0 -> stringResource(notice)
                station == null -> null
                settings.loading -> stringResource(R.string.climate_fetch)
                report == null -> stringResource(R.string.climate_unavailable)
                else -> stringResource(R.string.climate_reading, station.name, stringResource(report.sky.label()),
                    DateTimeFormatter.ofPattern("HH:mm").format(report.time.atZone(ZoneId.systemDefault())))
            }
            if (status != null) Text(status, style = MaterialTheme.typography.labelLarge, color = Palette.Accent)
            Text(stringResource(R.string.climate_privacy), Modifier.padding(bottom = Space.s),
                style = MaterialTheme.typography.bodySmall, color = Palette.InkMutedOnGlass)
        }
    }
}

/** Draw below controls. Only the draw pass observes the clock. No bitmap reads or per-drop animations. */
@Composable
internal fun WeatherLayer(sky: SkyCondition, moving: Boolean) {
    if (sky == SkyCondition.FOG) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
            Color(0x446D829A), Color(0x27DDE5EE), Color(0x9CC3D5DE),
        ))))
        return
    }
    if (sky != SkyCondition.RAIN && sky != SkyCondition.SNOW) return
    val snow = sky == SkyCondition.SNOW
    val elapsed = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(moving) {
        if (moving) {
            var last = withFrameMillis { it }
            while (isActive) {
                delay(32L)
                withFrameMillis {
                    elapsed.floatValue += (it - last).coerceIn(0L, 100L) / 1000f
                    last = it
                }
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = elapsed.floatValue
        for (i in 0 until 116) {
            val speed = 0.75f + (i % 7) * 0.07f
            val fy = (i * 0.414214f + t * speed * (if (snow) 0.12f else 0.88f)) % 1f
            val x = ((i * 0.618034f + 1f - fy * 0.21f) % 1f) * size.width
            val y = fy * size.height
            if (snow) drawCircle(Color(0xA6F5FBFF), (0.6f + i % 4 * 0.35f).dp.toPx(), Offset(x, y))
            else drawLine(Color(0x56E0F5FF), Offset(x, y), Offset(x - 2.dp.toPx(), y + 9.dp.toPx()), 0.7.dp.toPx())
        }
    }
}
