package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.ui.HouseLoaderMotion.Point
import kotlinx.coroutines.delay
import kotlin.math.min

/**
 * The house loading mark over the workspace: shown while a model loads, and kept a moment after it is ready so the
 * ring can stop at the top and fold back into the roof ([HouseLoaderMotion]); then it fades and the model is there.
 * While the model still loads it is see-through and lets the menu button under it work; once the model is ready
 * underneath it is opaque and takes the touches for the second it lasts. With animations off it is the still logo.
 */
@Composable
fun HouseLoaderHost(loading: Boolean, failed: Boolean) {
    val reduced = LocalMotionPolicy.current.reduced
    var visible by remember { mutableStateOf(false) }
    var startNanos by remember { mutableLongStateOf(0L) }
    var nowNanos by remember { mutableLongStateOf(0L) }
    var finishAt by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(loading) {
        if (loading) {
            // A model that is back within a blink never shows the mark at all.
            if (!visible) delay(SHOW_DELAY_MS)
            startNanos = withFrameNanos { it }
            nowNanos = startNanos
            finishAt = null
            visible = true
        } else if (visible) {
            if (failed || reduced) visible = false else finishAt = (nowNanos - startNanos) / 1e6f
        }
    }
    if (!visible) return
    LaunchedEffect(startNanos) {
        while (true) withFrameNanos { nowNanos = it }
    }
    val t = (nowNanos - startNanos) / 1e6f
    val finish = finishAt
    val fade = if (finish == null) 0f else ((t - HouseLoaderMotion.settledAtMs(finish)) / FADE_MS).coerceIn(0f, 1f)
    LaunchedEffect(fade >= 1f) { if (fade >= 1f) visible = false }

    val pose = if (reduced) HouseLoaderMotion.Pose(HouseLoaderMotion.Phase.SETTLED, 0f, -140f, -40f, 0f) else HouseLoaderMotion.pose(t, finish)
    val covering = !loading
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - fade }
            .then(
                if (covering) {
                    Modifier.background(Palette.Ground).pointerInput(Unit) {
                        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.l)) {
            val house = ImageBitmap.imageResource(R.drawable.loader_house)
            val roofArt = ImageBitmap.imageResource(R.drawable.loader_roof)
            Canvas(Modifier.size(MARK_SIZE)) { drawHouseMark(pose, house, roofArt) }
            Text(
                stringResource(R.string.house_loading),
                style = MaterialTheme.typography.titleMedium,
                color = Palette.Ink,
                modifier = Modifier.graphicsLayer { alpha = 1f - pose.settle },
            )
        }
    }
}

/**
 * The OWNER's logo itself: the house without its roof (the bitmap cut from the logo, roof band removed and the gable
 * rim kept), the roof band as its own bitmap at rest, and between them the roof as a line that becomes the ring.
 * The line is white with the logo's warm light around it; the roof bitmap and the line cross-fade at the start
 * and the end, so the first and last frames are the logo pixel for pixel.
 */
private fun DrawScope.drawHouseMark(pose: HouseLoaderMotion.Pose, house: ImageBitmap, roofArt: ImageBitmap) {
    val unit = min(size.width, size.height) / 100f
    val ox = (size.width - 100f * unit) / 2f
    val oy = (size.height - 100f * unit) / 2f
    fun p(pt: Point) = Offset(ox + pt.x * unit, oy + pt.y * unit)
    val side = IntSize((100f * unit).roundToInt(), (100f * unit).roundToInt())
    val origin = IntOffset(ox.roundToInt(), oy.roundToInt())

    drawImage(house, dstOffset = origin, dstSize = side, filterQuality = FilterQuality.High)

    val pts = HouseLoaderMotion.stroke(pose)
    val lifted = pts[HouseLoaderMotion.SAMPLES / 2]
    val artAlpha = 1f - smooth(0.0f, 0.35f, pose.blend)
    val lineAlpha = smooth(0.08f, 0.4f, pose.blend)
    if (artAlpha > 0f) {
        val shift = IntOffset(((lifted.x - HouseLoaderMotion.RIDGE.x) * unit).roundToInt(), ((lifted.y - HouseLoaderMotion.RIDGE.y) * unit).roundToInt())
        drawImage(roofArt, dstOffset = origin + shift, dstSize = side, alpha = artAlpha, filterQuality = FilterQuality.High)
    }
    if (lineAlpha > 0f) {
        val roof = Path().apply {
            moveTo(p(pts[0]).x, p(pts[0]).y)
            for (i in 1 until pts.size) lineTo(p(pts[i]).x, p(pts[i]).y)
        }
        val w = HouseLoaderMotion.ROOF_WIDTH * unit
        for ((scale, a) in GLOW) drawPath(roof, Warm.copy(alpha = a * lineAlpha), style = Stroke(width = w * scale, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(roof, RoofWhite.copy(alpha = lineAlpha), style = Stroke(width = w * 0.78f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun smooth(from: Float, to: Float, x: Float): Float = HouseLoaderMotion.easeInOut((x - from) / (to - from))

/** The warm light around the moving roof: wider and fainter outwards. */
private val GLOW = listOf(3.2f to 0.07f, 2.3f to 0.14f, 1.55f to 0.32f)

private val MARK_SIZE = 200.dp
private const val SHOW_DELAY_MS = 150L
private const val FADE_MS = 220f

private val Warm = Color(0xFFFFB02E)
private val RoofWhite = Color(0xFFF4F5F8)
