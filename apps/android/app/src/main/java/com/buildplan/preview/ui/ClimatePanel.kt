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
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.buildplan.preview.R
import com.buildplan.preview.presentation.*
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume
import kotlin.math.*
import kotlinx.coroutines.*

private fun SkyCondition.label() = when (this) {
    SkyCondition.CLEAR -> R.string.climate_clear
    SkyCondition.CLOUD -> R.string.climate_cloud
    SkyCondition.RAIN -> R.string.climate_rain
    SkyCondition.SNOW -> R.string.climate_snow
    SkyCondition.FOG -> R.string.climate_fog
}

private fun SunPhase.label() = when (this) {
    SunPhase.DAY -> R.string.climate_day
    SunPhase.DUSK -> R.string.climate_dusk
    SunPhase.NIGHT -> R.string.climate_night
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
                    .background(if (active) glassAction() else glassInk().copy(alpha = 0.09f))
                    .selectable(active, role = Role.Tab) { onChoose(item) }
                    .padding(horizontal = Space.m),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(title(item)), color = if (active) glassOnAction() else glassInk(),
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private const val APPROXIMATE = Manifest.permission.ACCESS_COARSE_LOCATION

@SuppressLint("MissingPermission") // The check is also repeated if the permission was revoked during the request.
internal suspend fun nearby(context: Context): Location? {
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

/**
 * The time of day and the weather (1414): a dial like a watch's bezel, turned round the clock, and a slider through the
 * weathers whose last stop is the weather outside. The house answers while the finger moves.
 */
@Composable
internal fun ClimatePanel(settings: ClimateSettings, onClose: () -> Unit, modifier: Modifier) {
    val title = stringResource(R.string.climate_title)
    GlassSurface(modifier.semantics { paneTitle = title }, RoundedCornerShape(28.dp),
        tint = Palette.GlassNight, depth = Depth.panel, bright = LocalSceneBright.current, reading = true) {
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxWidth().fadeContentBelowFold(scroll).verticalScroll(scroll).padding(bottom = Space.m)) {
            Row(Modifier.fillMaxWidth().padding(start = Space.l), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, color = glassInk(),
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch)) {
                    Icon(ShellIcons.close, stringResource(R.string.climate_close), tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.l), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                HourDial(settings)
                HourReadout(settings, Modifier.weight(1f))
            }
            WeatherSlider(settings, Modifier.padding(horizontal = Space.m).padding(top = Space.s))
            val motion = LocalMotionPolicy.current
            AnimatedVisibility(settings.live, enter = motion.foldEnter(), exit = motion.foldExit()) { LiveWeather(settings) }
            AnimatedVisibility(!settings.live, enter = motion.foldEnter(), exit = motion.foldExit()) {
                SnowSlider(settings, Modifier.padding(horizontal = Space.l).padding(top = Space.m))
            }
        }
    }
}

/** The minute the dial stands at: the chosen hour, or the phone's. */
private fun ClimateSettings.shownMinutes(): Int = minutes ?: run {
    val at = (if (clockTime == java.time.Instant.EPOCH) java.time.Instant.now() else clockTime).atZone(ZoneId.systemDefault())
    at.hour * 60 + at.minute
}

@Composable
private fun HourReadout(settings: ClimateSettings, modifier: Modifier) {
    val minutes = settings.shownMinutes()
    val follows = settings.minutes == null
    val phase = remember(minutes, follows, settings.station) {
        (if (follows) HouseClimate.clock(java.time.Instant.now(), settings.station) else HouseClimate.dial(minutes, settings.station)).phase
    }
    val light = if (phase == SunPhase.DUSK && minutes < 12 * 60) R.string.climate_dawn else phase.label()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text("%02d:%02d".format(java.util.Locale.ROOT, minutes / 60, minutes % 60), color = glassInk(),
            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1)
        Text(stringResource(light), color = glassMuted(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(
            Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp))
                .background(if (follows) glassAction() else glassFill())
                .selectable(follows, role = Role.Switch) { settings.turn(if (follows) minutes else null) }
                .padding(horizontal = Space.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.climate_now), color = if (follows) glassOnAction() else glassInk(),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Night, dusk and day round the ring, by the height of the sun. */
private fun hourColour(altitude: Double): Color {
    val night = Color(0xFF1B2C57)
    val dusk = Color(0xFFF0955C)
    val day = Color(0xFF7CC4F2)
    return when {
        altitude < 0 -> lerp(night, dusk, ((altitude + 9) / 9).toFloat().coerceIn(0f, 1f))
        else -> lerp(dusk, day, (altitude / 12).toFloat().coerceIn(0f, 1f))
    }
}

/** Twenty-four hours round, noon at the top. The whole face answers: the handle goes where the finger points. */
@Composable
private fun HourDial(settings: ClimateSettings) {
    val view = LocalView.current
    val station = settings.station
    val ring = remember(station) {
        // A sweep starts at three o'clock on the face, which is six in the evening here.
        List(73) { i -> hourColour(HouseClimate.dial((18 * 60 + i * 20) % ClimateSettings.DAY_MINUTES, station).sun.altitude) }
    }
    val ink = glassInk()
    val muted = glassMuted()
    val label = stringResource(R.string.climate_hour)
    val shown = settings.shownMinutes()
    val words = "%02d:%02d".format(java.util.Locale.ROOT, shown / 60, shown % 60)
    val isDay = remember(shown, station) { HouseClimate.dial(shown, station).sun.altitude > 0 }
    Canvas(
        Modifier
            .size(DIAL_SIZE)
            .semantics {
                contentDescription = label
                stateDescription = words
                progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(), 0f..1439f, 47)
                setProgress { settings.turn((it / 15f).roundToInt() * 15); true }
            }
            .pointerInput(settings) {
                fun minutesAt(p: Offset): Int {
                    val a = atan2((p.x - size.width / 2f).toDouble(), (size.height / 2f - p.y).toDouble())
                    val m = 720 + a / (2 * PI) * ClimateSettings.DAY_MINUTES
                    return Math.floorMod((m / DIAL_STEP).roundToInt() * DIAL_STEP, ClimateSettings.DAY_MINUTES)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var last = minutesAt(down.position)
                    settings.turn(last, done = false)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        val next = minutesAt(change.position)
                        if (next == last) continue
                        if (next / 60 != last / 60) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        last = next
                        settings.turn(next, done = false)
                    }
                    settings.turn(last)
                }
            },
    ) {
        val band = 15.dp.toPx()
        val radius = size.minDimension / 2f - band
        drawCircle(Brush.sweepGradient(ring, center), radius, style = Stroke(band))
        for (h in 0 until 24) {
            val a = (h - 12) / 24.0 * 2 * PI
            val out = radius - band / 2 - 4.dp.toPx()
            val long = h % 6 == 0
            val into = out - (if (long) 8.dp else 4.dp).toPx()
            fun at(r: Float) = center + Offset((sin(a) * r).toFloat(), (-cos(a) * r).toFloat())
            drawLine(if (long) ink else muted.copy(alpha = 0.55f), at(out), at(into), (if (long) 2.dp else 1.dp).toPx(), StrokeCap.Round)
        }
        val a = (shown - 720) / 1440.0 * 2 * PI
        val hand = center + Offset((sin(a) * radius).toFloat(), (-cos(a) * radius).toFloat())
        drawLine(ink.copy(alpha = 0.35f), center, hand, 2.dp.toPx(), StrokeCap.Round)
        drawCircle(ink, 3.dp.toPx(), center)
        val knob = 13.dp.toPx()
        drawCircle(Color.Black.copy(alpha = 0.18f), knob + 2.dp.toPx(), hand + Offset(0f, 1.dp.toPx()))
        drawCircle(Color.White, knob, hand)
        if (isDay) drawSkyGlyph(SkyCondition.CLEAR, hand, 17.dp.toPx(), Color(0xFFE08A1E))
        else drawMoon(hand, 15.dp.toPx(), Color(0xFF2B4380), Color.White)
    }
}

private fun DrawScope.drawMoon(at: Offset, box: Float, ink: Color, ground: Color) {
    drawCircle(ink, box * 0.42f, at)
    drawCircle(ground, box * 0.36f, at + Offset(box * 0.2f, -box * 0.12f))
}

/** Small line glyphs of the weathers; null is the weather outside. */
private fun DrawScope.drawSkyGlyph(sky: SkyCondition?, at: Offset, box: Float, ink: Color) {
    val w = box * 0.095f
    fun p(x: Float, y: Float) = at + Offset(x * box, y * box)
    fun cloud(dy: Float) {
        val path = Path().apply {
            moveTo(p(-0.27f, 0.17f + dy).x, p(0f, 0.17f + dy).y)
            arcTo(Rect(p(-0.31f, -0.02f + dy), 0.105f * box), 100f, 165f, false)
            arcTo(Rect(p(-0.02f, -0.12f + dy), 0.2f * box), 195f, 140f, false)
            arcTo(Rect(p(0.25f, 0.03f + dy), 0.14f * box), 280f, 170f, false)
            close()
        }
        drawPath(path, ink, style = Stroke(w, join = StrokeJoin.Round))
    }
    when (sky) {
        SkyCondition.CLEAR -> {
            drawCircle(ink, box * 0.19f, at, style = Stroke(w))
            for (i in 0 until 8) {
                val a = i * PI / 4
                val d = Offset(cos(a).toFloat(), sin(a).toFloat())
                drawLine(ink, at + d * (box * 0.32f), at + d * (box * 0.44f), w, StrokeCap.Round)
            }
        }
        SkyCondition.CLOUD -> cloud(0.02f)
        SkyCondition.RAIN -> {
            cloud(-0.12f)
            for (x in listOf(-0.2f, 0.02f, 0.24f)) drawLine(ink, p(x, 0.2f), p(x - 0.07f, 0.4f), w, StrokeCap.Round)
        }
        SkyCondition.SNOW -> {
            cloud(-0.12f)
            for ((x, y) in listOf(-0.2f to 0.24f, 0.02f to 0.36f, 0.24f to 0.24f)) drawCircle(ink, w * 0.75f, p(x, y))
        }
        SkyCondition.FOG -> for ((y, x) in listOf(-0.24f to 0.3f, -0.05f to 0.4f, 0.14f to 0.34f, 0.33f to 0.22f))
            drawLine(ink, p(-x, y), p(x, y), w, StrokeCap.Round)
        null -> {
            val path = Path().apply {
                moveTo(p(0f, 0.43f).x, p(0f, 0.43f).y)
                cubicTo(p(-0.12f, 0.22f).x, p(0f, 0.22f).y, p(-0.29f, 0.1f).x, p(0f, 0.1f).y, p(-0.29f, -0.12f).x, p(0f, -0.12f).y)
                arcTo(Rect(p(0f, -0.12f), 0.29f * box), 180f, 180f, false)
                cubicTo(p(0.29f, 0.1f).x, p(0f, 0.1f).y, p(0.12f, 0.22f).x, p(0f, 0.22f).y, p(0f, 0.43f).x, p(0f, 0.43f).y)
                close()
            }
            drawPath(path, ink, style = Stroke(w, join = StrokeJoin.Round))
            drawCircle(ink, box * 0.1f, p(0f, -0.12f), style = Stroke(w))
        }
    }
}

internal val skyStops: List<SkyCondition?> = SkyCondition.entries + null

/** The stop the weather slider stands at. */
internal fun ClimateSettings.stop() = if (live) skyStops.lastIndex else skyStops.indexOf(manual)

/** One line through the weathers; the last stop is the weather outside. It snaps, and says each stop under its mark. */
@Composable
private fun WeatherSlider(settings: ClimateSettings, modifier: Modifier) {
    val view = LocalView.current
    val at = settings.stop()
    val motion = LocalMotionPolicy.current
    var finger by remember { mutableStateOf<Float?>(null) }
    val knob = animateFloatAsState(finger ?: at.toFloat(), if (finger != null) snap() else motion.settle(), label = "weatherKnob")
    // Read where the slider stands when the finger asks, never from the composition the gesture began in.
    fun choose(i: Int) {
        if (i == settings.stop()) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        skyStops[i]?.let(settings::choose) ?: settings.follow()
    }
    // A lambda, not `::choose`: two references to one local function are equal whatever they captured, so the first stays for good.
    val pick by rememberUpdatedState<(Int) -> Unit> { choose(it) }
    val label = stringResource(R.string.climate_preview)
    val names = skyStops.map { stringResource(it?.label() ?: R.string.climate_live) }
    val ink = glassInk()
    val line = glassLine()
    val accent = glassAction()
    val muted = glassMuted()
    Column(
        modifier.fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = names[at]
                progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..skyStops.lastIndex.toFloat(), skyStops.size - 2)
                setProgress { pick(it.roundToInt().coerceIn(skyStops.indices)); true }
            }
            .pointerInput(Unit) {
                val step = size.width / skyStops.size.toFloat()
                fun stop(x: Float) = (x / step - 0.5f).coerceIn(0f, skyStops.lastIndex.toFloat())
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // A vertical drag still scrolls the panel; a tap or a sideways drag is the slider's.
                    var moved = false
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume(); moved = true }
                    if (!moved) {
                        if (currentEvent.changes.none { it.isConsumed }) pick(stop(down.position.x).roundToInt())
                        return@awaitEachGesture
                    }
                    finger = stop(drag?.position?.x ?: down.position.x)
                    horizontalDrag(down.id) { change ->
                        change.consume()
                        finger = stop(change.position.x)
                        pick(finger!!.roundToInt())
                    }
                    finger = null
                }
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(46.dp)) {
            val step = size.width / skyStops.size
            fun x(i: Float) = (i + 0.5f) * step
            val y = size.height / 2f
            // The line runs between the marks, never through one.
            val clear = 17.dp.toPx()
            for (i in 0 until skyStops.lastIndex) if (step > clear * 2.4f)
                drawLine(line, Offset(x(i.toFloat()) + clear, y), Offset(x(i + 1f) - clear, y), 3.dp.toPx(), StrokeCap.Round)
            val k = knob.value
            drawCircle(accent, 20.dp.toPx(), Offset(x(k), y))
            for (i in skyStops.indices) {
                val near = (1f - abs(k - i)).coerceIn(0f, 1f)
                val c = Offset(x(i.toFloat()), y)
                drawSkyGlyph(skyStops[i], c, 24.dp.toPx(), lerp(ink, Color.White, near))
            }
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            names.forEachIndexed { i, name ->
                Text(name, Modifier.weight(1f), color = if (i == at) ink else muted, textAlign = TextAlign.Center,
                    fontWeight = if (i == at) FontWeight.SemiBold else null,
                    style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Where the weather outside is taken from: the station nearest to the phone, once, or one from the list. */
@Composable
private fun LiveWeather(settings: ClimateSettings) {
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
            else -> settings.follow(station, GeoPoint(point.latitude, point.longitude))
        }
        locate = false
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(top = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Row(Modifier.weight(1f).heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(glassAction())
                .clickable(enabled = !locate, role = Role.Button) {
                    notice = 0
                    if (ContextCompat.checkSelfPermission(context, APPROXIMATE) == PackageManager.PERMISSION_GRANTED) locate = true
                    else ask.launch(APPROXIMATE)
                }.padding(horizontal = Space.m), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.climate_nearby), color = glassOnAction(), style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp))
                    .background(glassFill()).clickable(role = Role.DropdownList) { menu = true }.padding(horizontal = Space.m),
                    verticalAlignment = Alignment.CenterVertically) {
                    // The city is named only when it was picked; with the phone's own place the button on the left stands for it.
                    Text(settings.station?.name?.takeIf { settings.here == null } ?: stringResource(R.string.climate_pick), Modifier.weight(1f), color = glassInk(),
                        style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(ShellIcons.chevronDown, null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
                }
                DropdownMenu(modifier = Modifier.touchLens(), expanded = menu, onDismissRequest = { menu = false }, containerColor = glassPopup()) {
                    for (station in HouseClimate.stations) {
                        DropdownMenuItem(text = { Text(station.name, color = glassInk()) }, onClick = {
                            menu = false
                            locate = false
                            notice = 0
                            settings.follow(station, null)
                        })
                    }
                }
            }
        }
        val report = settings.report
        val rain = settings.rain
        val snow = settings.snow
        val station = settings.station
        val hour = remember { DateTimeFormatter.ofPattern("HH:mm") }
        fun at(time: java.time.Instant) = hour.format(time.atZone(ZoneId.systemDefault()))
        val any = report != null || rain != null || snow != null
        val state = when {
            locate -> R.string.climate_searching
            notice != 0 -> notice
            station == null -> R.string.climate_live_hint
            any -> 0
            settings.loading -> R.string.climate_fetch
            else -> R.string.climate_unavailable
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            if (state != 0) Text(stringResource(state), style = MaterialTheme.typography.labelLarge, color = glassInk())
            else if (station != null) {
                // Each line names its own station and hour: they are three measurements, not one.
                if (report != null) Measured(stringResource(R.string.climate_sky), stringResource(report.sky.label()), station.name, at(report.time))
                if (rain != null) Measured(stringResource(R.string.climate_rainfall),
                    stringResource(if (rain.mm > 0f) R.string.climate_rainfall_value else R.string.climate_rainfall_none, polish(rain.mm)) +
                        (rain.celsius?.let { " · " + stringResource(R.string.climate_celsius, polish(it)) } ?: ""), rain.gauge, at(rain.time))
                if (snow != null) Measured(stringResource(R.string.climate_cover), depth(snow.second.cm), snow.first.name, at(snow.second.time))
            }
        }
        Text(stringResource(R.string.climate_privacy), style = MaterialTheme.typography.bodySmall, color = glassMuted())
    }
}

private val POLISH = java.util.Locale.forLanguageTag("pl")

private fun polish(value: Float) = "%.1f".format(POLISH, value + 0f)

@Composable
private fun depth(cm: Float) = when {
    cm <= 0f -> stringResource(R.string.climate_cover_none)
    cm < 1f -> stringResource(R.string.climate_cover_trace)
    else -> stringResource(R.string.climate_cover_value, cm.roundToInt())
}

/** One measurement: what, how much, and under it who measured and when. */
@Composable
private fun Measured(what: String, value: String, where: String, time: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(what, color = glassInk(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.climate_measured, where, time), color = glassMuted(), style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(value, Modifier.padding(start = Space.s), color = glassInk(), textAlign = TextAlign.End, maxLines = 1,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold))
    }
}

/**
 * The snow on the ground by hand: a drift that grows to the right, filled as far as the finger pushed it. Fine near
 * nothing and coarse when deep, because the first centimetres are the ones that show.
 */
@Composable
private fun SnowSlider(settings: ClimateSettings, modifier: Modifier) {
    val view = LocalView.current
    val motion = LocalMotionPolicy.current
    val cm = settings.cover
    val label = stringResource(R.string.climate_cover)
    val said = depth(cm)
    var finger by remember { mutableStateOf<Float?>(null) }
    val knob = animateFloatAsState(finger ?: snowPlace(cm), if (finger != null) snap() else motion.settle(), label = "snowKnob")
    fun push(at: Float, done: Boolean) {
        val next = snowDepth(at)
        if (next != settings.cover) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        settings.lay(next, done)
    }
    val send by rememberUpdatedState<(Float, Boolean) -> Unit> { at, done -> push(at, done) }
    val accent = glassAction()
    val empty = glassFill()
    val line = glassLine()
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(said, color = if (cm > 0f) glassInk() else glassMuted(), maxLines = 1,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
        }
        Canvas(
            Modifier.fillMaxWidth().height(Sizes.touch)
                .semantics {
                    contentDescription = label
                    stateDescription = said
                    progressBarRangeInfo = ProgressBarRangeInfo(snowPlace(cm), 0f..1f)
                    setProgress { send(it.coerceIn(0f, 1f), true); true }
                }
                .pointerInput(Unit) {
                    val inset = KNOB.toPx()
                    fun place(x: Float) = ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var moved = false
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume(); moved = true }
                        if (!moved) {
                            if (currentEvent.changes.none { it.isConsumed }) send(place(down.position.x), true)
                            return@awaitEachGesture
                        }
                        var last = place(drag?.position?.x ?: down.position.x)
                        finger = last
                        horizontalDrag(down.id) { change ->
                            change.consume()
                            last = place(change.position.x)
                            finger = last
                            send(last, false)
                        }
                        send(last, true)
                        finger = null
                    }
                },
        ) {
            val inset = KNOB.toPx()
            val foot = size.height * 0.5f + 7.dp.toPx()
            val span = size.width - 2 * inset
            val k = knob.value
            // The drift's top: it rises to the right in soft, uneven swells.
            fun top(t: Float) = foot - 3.dp.toPx() - 17.dp.toPx() * t - 2.2f.dp.toPx() * sin(t * 15f + 0.6f) * (0.35f + 0.65f * t)
            fun drift(to: Float) = Path().apply {
                moveTo(inset, foot)
                val steps = 48
                for (i in 0..steps) { val t = to * i / steps; lineTo(inset + span * t, top(t)) }
                lineTo(inset + span * to, foot)
                close()
            }
            drawPath(drift(1f), empty)
            if (k > 0.004f) drawPath(drift(k), Color.White)
            drawLine(line, Offset(inset, foot), Offset(size.width - inset, foot), 2.dp.toPx(), StrokeCap.Round)
            drawCircle(accent, KNOB.toPx() * 0.78f, Offset(inset + span * k, foot))
            drawCircle(Color.White, KNOB.toPx() * 0.26f, Offset(inset + span * k, foot))
        }
    }
}

private val KNOB = 13.dp

/** Whole centimetres to 10, then by fives. */
internal fun snowDepth(at: Float): Float {
    val cm = HouseWeather.MOST_COVER * at * at
    return if (cm < 10f) cm.roundToInt().toFloat() else (cm / 5).roundToInt() * 5f
}

internal fun snowPlace(cm: Float): Float = sqrt((cm / HouseWeather.MOST_COVER).coerceIn(0f, 1f))

/** The dial's face, and its step in minutes. */
private val DIAL_SIZE = 152.dp
private const val DIAL_STEP = 5

/**
 * Rain, snow and mist in front of the house, below the controls. Only the draw pass observes the clock. No bitmap reads
 * or per-drop animations. [fall], 0..1, is how hard it falls: more drops, larger flakes.
 */
@Composable
internal fun WeatherLayer(sky: SkyCondition, fall: Float, moving: Boolean) {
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
        val strength = fall.coerceIn(0f, 1f)
        if (snow) {
            // Three depths: small and slow far away, a few large soft ones close to the eye. Each sways on its own.
            val count = (46 + 150 * strength).toInt()
            for (i in 0 until count) {
                val near = if (i % 13 == 0) 1f else if (i % 4 == 0) 0.45f else 0f
                val speed = (0.05f + 0.10f * near) * (0.8f + (i % 7) * 0.07f) * (0.75f + 0.5f * strength)
                val fy = (i * 0.414214f + t * speed) % 1f
                val sway = sin(t * (0.5f + i % 5 * 0.11f) + i * 1.7f) * (0.008f + 0.02f * near)
                val x = ((i * 0.618034f + 1f - fy * (0.06f + 0.10f * strength) + sway) % 1f) * size.width
                val r = (0.7f + i % 4 * 0.3f + 2.4f * near * (0.6f + 0.5f * strength)).dp.toPx()
                val at = Offset(x, fy * (size.height + 2 * r) - r)
                if (near == 1f) drawCircle(Color(0x33F5FBFF), r * 1.55f, at)
                drawCircle(Color(if (near == 1f) 0x7AF5FBFF else 0xB4F5FBFF), r, at)
            }
        } else {
            val count = (40 + 140 * strength).toInt()
            val long = 6.dp.toPx() + 8.dp.toPx() * strength
            for (i in 0 until count) {
                val speed = 0.75f + (i % 7) * 0.07f
                val fy = (i * 0.414214f + t * speed * (0.7f + 0.35f * strength)) % 1f
                val x = ((i * 0.618034f + 1f - fy * 0.21f) % 1f) * size.width
                val y = fy * size.height
                drawLine(Color(0x56E0F5FF), Offset(x, y), Offset(x - 2.dp.toPx(), y + long), 0.7.dp.toPx())
            }
        }
    }
}
