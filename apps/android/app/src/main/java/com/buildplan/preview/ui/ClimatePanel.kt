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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

private fun SkyCover.label() = when (this) {
    SkyCover.CLEAR -> R.string.climate_clear
    SkyCover.SCATTERED -> R.string.climate_scattered
    SkyCover.OVERCAST -> R.string.climate_overcast
    SkyCover.FOG -> R.string.climate_fog
}

private fun Falling.label() = when (this) {
    Falling.NOTHING -> R.string.climate_dry
    Falling.RAIN -> R.string.climate_rain
    Falling.SNOW -> R.string.climate_snow
}

/** The strength of the fall in a word. */
private fun strength(fall: Float) = when {
    fall < 0.4f -> R.string.climate_light_fall
    fall < 0.75f -> R.string.climate_usual_fall
    else -> R.string.climate_heavy_fall
}

private fun SunPhase.label() = when (this) {
    SunPhase.DAY -> R.string.climate_day
    SunPhase.DUSK -> R.string.climate_dusk
    SunPhase.NIGHT -> R.string.climate_night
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
 * The time of day and the weather: a dial like a watch's bezel, turned round the clock, and beside it, each on its own
 * (1418), the sky, what falls from it and how hard, and the snow that lies. The house answers while the finger moves.
 * "Na żywo" puts all of them where the weather outside is; a touch of any takes it from there by hand.
 */
@Composable
internal fun ClimatePanel(settings: ClimateSettings, onClose: () -> Unit, modifier: Modifier) {
    val title = stringResource(R.string.climate_title)
    GlassSurface(modifier.semantics { paneTitle = title }, RoundedCornerShape(28.dp),
        tint = Palette.GlassNight, depth = Depth.panel, bright = LocalSceneBright.current, reading = true) {
        val scroll = rememberScrollState()
        val shown = settings.shown(java.time.Instant.now())
        Column(Modifier.fillMaxWidth().fadeContentBelowFold(scroll).verticalScroll(scroll).padding(bottom = Space.m)) {
            Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs, top = Space.s), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                HourDial(settings)
                HourReadout(settings, onClose, Modifier.weight(1f))
            }
            SkySlider(settings, shown.sky, Modifier.padding(horizontal = Space.m).padding(top = Space.s))
            // The two rows under it stand in the same two columns: what it is, and how much of it.
            val side = SIDE * LocalDensity.current.fontScale.coerceIn(1f, 1.25f)
            FallingRow(settings, shown, side, Modifier.padding(horizontal = Space.l).padding(top = Space.s))
            SnowRow(settings, shown.cover, side, Modifier.padding(horizontal = Space.l).padding(top = Space.xs))
            val motion = LocalMotionPolicy.current
            AnimatedVisibility(settings.live, enter = motion.foldEnter(), exit = motion.foldExit()) { LiveWeather(settings) }
        }
    }
}

/** The column on the left of the two lower rows: two touch targets and the gap between them. */
private val SIDE = 104.dp

/** The minute the dial stands at: the chosen hour, or the phone's. */
private fun ClimateSettings.shownMinutes(): Int = minutes ?: run {
    val at = (if (clockTime == java.time.Instant.EPOCH) java.time.Instant.now() else clockTime).atZone(ZoneId.systemDefault())
    at.hour * 60 + at.minute
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HourReadout(settings: ClimateSettings, onClose: () -> Unit, modifier: Modifier) {
    val minutes = settings.shownMinutes()
    val follows = settings.minutes == null
    val phase = remember(minutes, follows, settings.station) {
        (if (follows) HouseClimate.clock(java.time.Instant.now(), settings.station) else HouseClimate.dial(minutes, settings.station)).phase
    }
    val light = if (phase == SunPhase.DUSK && minutes < 12 * 60) R.string.climate_dawn else phase.label()
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("%02d:%02d".format(java.util.Locale.ROOT, minutes / 60, minutes % 60), Modifier.weight(1f), color = glassInk(),
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
            IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch)) {
                Icon(ShellIcons.close, stringResource(R.string.climate_close), tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
            }
        }
        Text(stringResource(light), color = glassMuted(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // The hour from the phone, the weather from outside: two switches, side by side where there is room.
        FlowRow(Modifier.padding(top = Space.s, end = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Follow(stringResource(R.string.climate_now), follows) { settings.turn(if (follows) minutes else null) }
            Follow(stringResource(R.string.climate_live), settings.live) { if (settings.live) settings.hold() else settings.follow() }
        }
    }
}

@Composable
private fun Follow(text: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(if (on) glassAction() else glassFill())
            .toggleable(on, role = Role.Switch) { onClick() }.padding(horizontal = Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = if (on) glassOnAction() else glassInk(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        if (isDay) drawSkyGlyph(SkyCover.CLEAR, hand, 17.dp.toPx(), Color(0xFFE08A1E))
        else drawMoon(hand, 15.dp.toPx(), Color(0xFF2B4380), Color.White)
    }
}

private fun DrawScope.drawMoon(at: Offset, box: Float, ink: Color, ground: Color) {
    drawCircle(ink, box * 0.42f, at)
    drawCircle(ground, box * 0.36f, at + Offset(box * 0.2f, -box * 0.12f))
}

/** Small line glyphs of the skies. */
private fun DrawScope.drawSkyGlyph(sky: SkyCover, at: Offset, box: Float, ink: Color) {
    val w = box * 0.095f
    fun p(x: Float, y: Float) = at + Offset(x * box, y * box)
    fun cloud(k: Float, dx: Float, dy: Float) {
        fun q(x: Float, y: Float) = p(x * k + dx, y * k + dy)
        val path = Path().apply {
            moveTo(q(-0.27f, 0.17f).x, q(0f, 0.17f).y)
            arcTo(Rect(q(-0.31f, -0.02f), 0.105f * k * box), 100f, 165f, false)
            arcTo(Rect(q(-0.02f, -0.12f), 0.2f * k * box), 195f, 140f, false)
            arcTo(Rect(q(0.25f, 0.03f), 0.14f * k * box), 280f, 170f, false)
            close()
        }
        drawPath(path, ink, style = Stroke(w, join = StrokeJoin.Round))
    }
    fun ray(o: Offset, a: Double, from: Float, to: Float) {
        val d = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(ink, o + d * (box * from), o + d * (box * to), w, StrokeCap.Round)
    }
    when (sky) {
        SkyCover.CLEAR -> {
            drawCircle(ink, box * 0.19f, at, style = Stroke(w))
            for (i in 0 until 8) ray(at, i * PI / 4, 0.32f, 0.44f)
        }
        SkyCover.SCATTERED -> {
            // The sun looks out from behind: only what the cloud leaves of it is drawn.
            val sun = p(0.15f, -0.17f)
            drawArc(ink, 186f, 218f, false, sun - Offset(box * 0.15f, box * 0.15f), Size(box * 0.3f, box * 0.3f), style = Stroke(w, cap = StrokeCap.Round))
            for (i in 0 until 5) ray(sun, (-168 + i * 48) * PI / 180, 0.25f, 0.33f)
            cloud(0.86f, -0.05f, 0.14f)
        }
        SkyCover.OVERCAST -> cloud(1.1f, 0f, 0.02f)
        SkyCover.FOG -> for ((y, x) in listOf(-0.24f to 0.3f, -0.05f to 0.4f, 0.14f to 0.34f, 0.33f to 0.22f))
            drawLine(ink, p(-x, y), p(x, y), w, StrokeCap.Round)
    }
}

/** Three drops, or a flake of six arms: what falls, without the sky it falls from. */
private fun DrawScope.drawFallGlyph(falls: Falling, at: Offset, box: Float, ink: Color) {
    val w = box * 0.095f
    fun p(x: Float, y: Float) = at + Offset(x * box, y * box)
    if (falls == Falling.RAIN) {
        for ((x, y) in listOf(-0.24f to -0.12f, 0.03f to 0.1f, 0.28f to -0.16f)) drawLine(ink, p(x + 0.045f, y - 0.15f), p(x - 0.045f, y + 0.15f), w, StrokeCap.Round)
        return
    }
    for (i in 0 until 6) {
        val a = i * PI / 3 + PI / 2
        val d = Offset(cos(a).toFloat(), sin(a).toFloat()) * box
        val side = Offset(-d.y, d.x)
        drawLine(ink, at, at + d * 0.4f, w * 0.9f, StrokeCap.Round)
        drawLine(ink, at + d * 0.24f, at + d * 0.36f + side * 0.11f, w * 0.9f, StrokeCap.Round)
        drawLine(ink, at + d * 0.24f, at + d * 0.36f - side * 0.11f, w * 0.9f, StrokeCap.Round)
    }
}

/**
 * A finger along a line, 0..1 of what lies between the [inset]s. A vertical drag still scrolls the panel; a tap or a
 * sideways drag is the line's. [finger] hears where the finger is and null once it lifts, [send] the place and whether it is the last.
 */
private fun Modifier.along(inset: Dp, finger: (Float?) -> Unit, send: (Float, Boolean) -> Unit) = pointerInput(Unit) {
    fun place(x: Float) = ((x - inset.toPx()) / (size.width - 2 * inset.toPx())).coerceIn(0f, 1f)
    awaitEachGesture {
        val down = awaitFirstDown()
        var moved = false
        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume(); moved = true }
        if (!moved) {
            if (currentEvent.changes.none { it.isConsumed }) send(place(down.position.x), true)
            return@awaitEachGesture
        }
        var last = place(drag?.position?.x ?: down.position.x)
        finger(last)
        send(last, false)
        horizontalDrag(down.id) { change ->
            change.consume()
            last = place(change.position.x)
            finger(last)
            send(last, false)
        }
        send(last, true)
        finger(null)
    }
}

/** One line through the skies, from the sun to the mist. It snaps, and says each stop under its mark. */
@Composable
private fun SkySlider(settings: ClimateSettings, sky: SkyCover, modifier: Modifier) {
    val view = LocalView.current
    val motion = LocalMotionPolicy.current
    val stops = SkyCover.entries
    val at = sky.ordinal
    var finger by remember { mutableStateOf<Float?>(null) }
    val knob = animateFloatAsState(finger ?: at.toFloat(), if (finger != null) snap() else motion.settle(), label = "skyKnob")
    fun choose(i: Int) {
        // Read where the slider stands when the finger asks, never from the composition the gesture began in.
        if (stops[i] == settings.shown(java.time.Instant.now()).sky) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        settings.choose(stops[i])
    }
    // A lambda, not `::choose`: two references to one local function are equal whatever they captured, so the first stays for good.
    val pick by rememberUpdatedState<(Int) -> Unit> { choose(it) }
    val label = stringResource(R.string.climate_sky)
    val names = stops.map { stringResource(it.label()) }
    val ink = glassInk()
    val line = glassLine()
    val accent = glassAction()
    val muted = glassMuted()
    fun stop(t: Float) = (t * stops.size - 0.5f).coerceIn(0f, stops.lastIndex.toFloat())
    Column(
        modifier.fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = names[at]
                progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..stops.lastIndex.toFloat(), stops.size - 2)
                setProgress { pick(it.roundToInt().coerceIn(stops.indices)); true }
            }
            .along(0.dp, { finger = it?.let(::stop) }) { t, _ -> pick(stop(t).roundToInt()) },
    ) {
        Canvas(Modifier.fillMaxWidth().height(46.dp)) {
            val step = size.width / stops.size
            fun x(i: Float) = (i + 0.5f) * step
            val y = size.height / 2f
            // The line runs between the marks, never through one.
            val clear = 19.dp.toPx()
            for (i in 0 until stops.lastIndex) if (step > clear * 2.4f)
                drawLine(line, Offset(x(i.toFloat()) + clear, y), Offset(x(i + 1f) - clear, y), 3.dp.toPx(), StrokeCap.Round)
            val k = knob.value
            drawCircle(accent, 20.dp.toPx(), Offset(x(k), y))
            for (i in stops.indices) {
                val near = (1f - abs(k - i)).coerceIn(0f, 1f)
                drawSkyGlyph(stops[i], Offset(x(i.toFloat()), y), 25.dp.toPx(), lerp(ink, Color.White, near))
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

/**
 * What falls: rain or snow, beside any sky, each switched off by the touch that switched it on. How hard is a row of
 * streaks or flakes that grow to the right, filled as far as the finger pushed it.
 */
@Composable
private fun FallingRow(settings: ClimateSettings, shown: Outside, side: Dp, modifier: Modifier) {
    val view = LocalView.current
    val motion = LocalMotionPolicy.current
    val falls = shown.falls
    val word = if (falls == Falling.NOTHING) stringResource(R.string.climate_dry) else stringResource(strength(shown.fall))
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(side), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            for (kind in listOf(Falling.RAIN, Falling.SNOW)) {
                val on = falls == kind
                val ink = if (on) glassOnAction() else glassInk()
                val name = stringResource(kind.label())
                Column(
                    Modifier.weight(1f).heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(if (on) glassAction() else glassFill())
                        .toggleable(on, role = Role.Switch) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            settings.drop(if (on) Falling.NOTHING else kind)
                        }.padding(vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Canvas(Modifier.size(24.dp)) { drawFallGlyph(kind, center, size.minDimension, ink) }
                    Text(name, color = ink, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        var finger by remember { mutableStateOf<Float?>(null) }
        val knob = animateFloatAsState(finger ?: fallPlace(shown.fall), if (finger != null) snap() else motion.settle(), label = "fallKnob")
        val present = animateFloatAsState(if (falls == Falling.NOTHING) 0f else 1f, motion.settle(), label = "fallShown")
        // The marks keep their kind while they fade away.
        var kind by remember { mutableStateOf(Falling.RAIN) }
        if (falls != Falling.NOTHING) SideEffect { kind = falls }
        val send by rememberUpdatedState<(Float, Boolean) -> Unit> { at, done ->
            if (settings.shown(java.time.Instant.now()).falls != Falling.NOTHING) {
                val next = fallStrength(at)
                if ((next * 10).toInt() != (settings.fall * 10).toInt()) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                settings.blow(next, done)
            }
        }
        val label = stringResource(R.string.climate_strength)
        val ink = glassInk()
        val muted = glassMuted()
        val accent = glassAction()
        val line = glassLine()
        Box(Modifier.weight(1f).padding(start = Space.m)) {
            Canvas(
                Modifier.fillMaxWidth().height(Sizes.touch)
                    .then(if (falls == Falling.NOTHING) Modifier.clearAndSetSemantics { } else Modifier.semantics {
                        contentDescription = label
                        stateDescription = word
                        progressBarRangeInfo = ProgressBarRangeInfo(fallPlace(shown.fall), 0f..1f)
                        setProgress { send(it.coerceIn(0f, 1f), true); true }
                    })
                    .along(KNOB, { finger = it.takeIf { settings.shown(java.time.Instant.now()).falls != Falling.NOTHING } }) { at, done -> send(at, done) },
            ) {
                val shows = present.value
                if (shows <= 0f) return@Canvas
                val inset = KNOB.toPx()
                val foot = size.height * 0.5f + 7.dp.toPx()
                val span = size.width - 2 * inset
                val k = knob.value
                val marks = 13
                for (i in 0 until marks) {
                    val t = i / (marks - 1f)
                    val x = inset + span * t
                    val full = ((k - t) * marks + 1f).coerceIn(0f, 1f)
                    val tint = lerp(muted.copy(alpha = 0.32f), ink, full).let { it.copy(alpha = it.alpha * shows) }
                    val high = (4 + 13 * t).dp.toPx()
                    val y = foot - 7.dp.toPx() - high / 2
                    if (kind == Falling.RAIN) drawLine(tint, Offset(x + high * 0.13f, y - high / 2), Offset(x - high * 0.13f, y + high / 2), (1.2f + 0.8f * t).dp.toPx(), StrokeCap.Round)
                    else drawCircle(tint, (1.1f + 2.3f * t).dp.toPx(), Offset(x, y + high * 0.3f * sin(i * 2.4f)))
                }
                drawLine(line.copy(alpha = line.alpha * shows), Offset(inset, foot), Offset(size.width - inset, foot), 2.dp.toPx(), StrokeCap.Round)
                drawCircle(accent.copy(alpha = shows), KNOB.toPx() * 0.78f, Offset(inset + span * k, foot))
                drawCircle(Color.White.copy(alpha = shows), KNOB.toPx() * 0.26f, Offset(inset + span * k, foot))
            }
            if (falls == Falling.NOTHING) Text(word, Modifier.align(Alignment.CenterStart).padding(start = Space.s), color = muted,
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The slider for the strength of the fall: its left end is a few drops, never none. */
internal fun fallStrength(at: Float) = ClimateSettings.LEAST_FALL + (1f - ClimateSettings.LEAST_FALL) * at.coerceIn(0f, 1f)

internal fun fallPlace(fall: Float) = ((fall - ClimateSettings.LEAST_FALL) / (1f - ClimateSettings.LEAST_FALL)).coerceIn(0f, 1f)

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
        val state = when {
            locate -> R.string.climate_searching
            notice != 0 -> notice
            station == null -> R.string.climate_live_hint
            report != null || rain != null || snow != null -> 0
            settings.loading -> R.string.climate_fetch
            else -> R.string.climate_unavailable
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            if (state != 0) Text(stringResource(state), style = MaterialTheme.typography.labelLarge, color = glassInk())
            else if (station != null) {
                // The values stand in the controls above. Here is who measured them and when: three measurements, not one.
                if (report != null) Measured(stringResource(R.string.climate_sky), listOfNotNull(report.celsius.takeIf { rain?.celsius == null }?.let { degrees(it) }), station.name, at(report.time))
                if (rain != null) Measured(stringResource(R.string.climate_rainfall),
                    listOfNotNull(stringResource(if (rain.mm > 0f) R.string.climate_rainfall_value else R.string.climate_rainfall_none, polish(rain.mm)),
                        rain.celsius?.let { degrees(it) }), rain.gauge, at(rain.time))
                if (snow != null) Measured(stringResource(R.string.climate_cover), listOf(depth(snow.second.cm)), snow.first.name, at(snow.second.time))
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

@Composable
private fun degrees(celsius: Float) = stringResource(R.string.climate_celsius, polish(celsius).replace('-', '\u2212'))

/** One measurement in one line: what, where and when, and how much. */
@Composable
private fun Measured(what: String, values: List<String>, where: String, time: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Text("$what: " + stringResource(R.string.climate_measured, where, time), Modifier.weight(1f), color = glassMuted(),
            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (values.isNotEmpty()) Text(values.joinToString(" · "), Modifier.padding(start = Space.s), color = glassInk(), textAlign = TextAlign.End, maxLines = 1,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold))
    }
}

/**
 * The snow on the ground: a drift that grows to the right, filled as far as the finger pushed it. Fine near nothing and
 * coarse when deep, because the first centimetres are the ones that show.
 */
@Composable
private fun SnowRow(settings: ClimateSettings, cm: Float, side: Dp, modifier: Modifier) {
    val view = LocalView.current
    val motion = LocalMotionPolicy.current
    val label = stringResource(R.string.climate_cover)
    val said = depth(cm)
    var finger by remember { mutableStateOf<Float?>(null) }
    val knob = animateFloatAsState(finger ?: snowPlace(cm), if (finger != null) snap() else motion.settle(), label = "snowKnob")
    val send by rememberUpdatedState<(Float, Boolean) -> Unit> { at, done ->
        val next = snowDepth(at)
        if (next != settings.shown(java.time.Instant.now()).cover) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        settings.lay(next, done)
    }
    val accent = glassAction()
    val empty = glassFill()
    val line = glassLine()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(side).clearAndSetSemantics { }) {
            Text(label, color = glassInk(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(said, color = if (cm > 0f) glassInk() else glassMuted(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
        }
        Canvas(
            Modifier.weight(1f).padding(start = Space.m).height(Sizes.touch)
                .semantics {
                    contentDescription = label
                    stateDescription = said
                    progressBarRangeInfo = ProgressBarRangeInfo(snowPlace(cm), 0f..1f)
                    setProgress { send(it.coerceIn(0f, 1f), true); true }
                }
                .along(KNOB, { finger = it }) { at, done -> send(at, done) },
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
private val DIAL_SIZE = 144.dp
private const val DIAL_STEP = 5
