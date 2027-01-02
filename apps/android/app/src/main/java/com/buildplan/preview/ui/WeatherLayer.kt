package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.buildplan.preview.presentation.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Mist between the eye and the house; the far of it is the renderer's own (`presentation.AirVeil`). */
@Composable
internal fun MistLayer(phase: SunPhase) {
    val dark = phase == SunPhase.NIGHT
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        if (dark) listOf(Color(0x2E53647C), Color(0x1A8391A6), Color(0x4A7688A0))
        else listOf(Color(0x446D829A), Color(0x27DDE5EE), Color(0x9CC3D5DE)),
    )))
}

/**
 * Rain and snow in front of the house, below the controls (`presentation.FallingSky`). Only the draw pass observes the
 * clock. No bitmap reads or per-drop animations. What is drawn falls: drops standing in the air are a picture laid over
 * the house, not rain (OWNER, 1443). [calm]: fewer pictures a second, never none.
 */
@Composable
internal fun FallingLayer(falls: Falling, weather: HouseWeather, calm: Boolean) {
    if (falls == Falling.NOTHING) return
    val elapsed = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(calm) {
        var last = withFrameMillis { it }
        while (isActive) {
            delay(if (calm) GardenClock.CALM_FRAME_MS else GardenClock.FRAME_MS)
            withFrameMillis {
                elapsed.floatValue += (it - last).coerceIn(0L, 100L) / 1000f
                last = it
            }
        }
    }
    val speck = remember { FallingSky.Speck() }
    val sunlit = FallingSky.sunlit(weather)
    val slant = FallingSky.slant(falls, weather.wind)
    val dark = if (weather.phase == SunPhase.NIGHT) 1f else if (weather.phase == SunPhase.DUSK) 0.4f else 0f
    Canvas(Modifier.fillMaxSize()) {
        val t = elapsed.floatValue
        for (i in 0 until FallingSky.count(falls, weather.fall)) {
            FallingSky.at(i, t, falls, weather.fall, slant, sunlit, speck)
            if (falls == Falling.SNOW) drawFlake(speck, sunlit, dark) else drawDrop(speck, slant, sunlit, dark)
        }
    }
}

private val FLAKE = Color(0xFFF5FBFF)
private val FLAKE_SUN = Color(0xFFFFFCF4)
private val FLAKE_NIGHT = Color(0xFFB9CBE6)
private val FLAKE_SHADE = Color(0xFF58779C)

private fun DrawScope.drawFlake(s: FallingSky.Speck, sunlit: Float, dark: Float) {
    val r = s.size.dp.toPx()
    val at = Offset(s.x * size.width, s.y * (size.height + 2 * r) - r)
    val soft = s.near == 1f
    // The side turned from the light: against a bright sky this is what is seen of a flake.
    drawCircle(FLAKE_SHADE.copy(alpha = (0.20f + 0.16f * sunlit) * (1f - dark) * (if (soft) 0.7f else 1f)), r * 1.12f, at + Offset(0.22f * r, 0.34f * r))
    val body = lerp(lerp(FLAKE, FLAKE_SUN, sunlit), FLAKE_NIGHT, dark)
    if (soft) drawCircle(body.copy(alpha = 0.20f), r * 1.55f, at)
    drawCircle(body.copy(alpha = (if (soft) 0.48f else 0.70f) + 0.24f * sunlit), r, at)
    if (s.flash > 0f) {
        val ray = r * (1.4f + 1.1f * s.flash)
        val bright = Color.White.copy(alpha = 0.9f * s.flash)
        drawCircle(bright, r * 1.1f, at)
        drawLine(bright, at - Offset(ray, 0f), at + Offset(ray, 0f), 0.5.dp.toPx(), StrokeCap.Round)
        drawLine(bright, at - Offset(0f, ray), at + Offset(0f, ray), 0.5.dp.toPx(), StrokeCap.Round)
    }
}

private val DROP = Color(0xFFE0F5FF)
private val DROP_SUN = Color(0xFFFFF3D6)
private val DROP_SHADE = Color(0xFF496885)

private fun DrawScope.drawDrop(s: FallingSky.Speck, slant: Float, sunlit: Float, dark: Float) {
    val at = Offset(s.x * size.width, s.y * size.height)
    val long = s.streak.dp.toPx()
    val end = at + Offset(-long * slant * size.width / size.height, long)
    val w = 2 * s.size.dp.toPx()
    val aside = Offset(0.8f * w, 0f)
    drawLine(DROP_SHADE.copy(alpha = (0.13f + 0.10f * sunlit) * (1f - dark)), at + aside, end + aside, w)
    drawLine(lerp(DROP, DROP_SUN, sunlit).copy(alpha = (0.34f + 0.26f * sunlit) * (1f - 0.35f * dark)), at, end, w)
    if (s.flash > 0f) drawLine(Color.White.copy(alpha = 0.95f * s.flash), at + (end - at) * 0.55f, end, 2.2f * w, StrokeCap.Round)
}
