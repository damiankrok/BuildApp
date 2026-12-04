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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.ui.HouseLoaderMotion.Point
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.min

/**
 * The house loading mark over the workspace: shown while a model loads, and kept a moment after it is ready so the
 * ring can stop at the top and fold back into the roof ([HouseLoaderMotion]); then it fades and the model is there.
 * While the model still loads it is see-through and lets the menu button under it work; once the model is ready
 * underneath it is opaque and takes the touches for the second it lasts. With animations off it is a still house.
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
            Canvas(Modifier.size(MARK_SIZE)) { drawHouseMark(pose, if (reduced) null else t) }
            Text(
                stringResource(R.string.house_loading),
                style = MaterialTheme.typography.titleMedium,
                color = Palette.Ink,
                modifier = Modifier.graphicsLayer { alpha = 1f - pose.settle },
            )
        }
    }
}

/** The app's house (the OWNER's logo, drawn): chimney, glazed and timbered gable, walls, a bar, and the moving roof. */
private fun DrawScope.drawHouseMark(pose: HouseLoaderMotion.Pose, tMs: Float?) {
    val unit = min(size.width, size.height) / BOX
    val ox = (size.width - 100f * unit) / 2f
    val oy = (size.height - BOX * unit) / 2f - BOX_TOP * unit
    fun p(x: Float, y: Float) = Offset(ox + x * unit, oy + y * unit)
    fun p(pt: Point) = p(pt.x, pt.y)
    val line = Stroke(width = 5.5f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)

    // Chimney: it stands on the right slope; the roof line crosses its foot.
    drawPath(Path().apply { moveTo(p(64f, 32f).x, p(64f, 32f).y); lineTo(p(64f, 19f).x, p(64f, 19f).y); lineTo(p(72f, 19f).x, p(72f, 19f).y); lineTo(p(72f, 36f).x, p(72f, 36f).y) }, Palette.Ink, style = Stroke(width = 4f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))

    // The gable under the roof: glass on the left, timber on the right.
    val gable = Path().apply {
        moveTo(p(22f, 51f).x, p(22f, 51f).y)
        lineTo(p(50f, 24f).x, p(50f, 24f).y)
        lineTo(p(78f, 51f).x, p(78f, 51f).y)
        lineTo(p(78f, 79f).x, p(78f, 79f).y)
        lineTo(p(22f, 79f).x, p(22f, 79f).y)
        close()
    }
    clipPath(gable) {
        drawRect(Brush.verticalGradient(listOf(GlassTop, GlassBottom), startY = p(0f, 24f).y, endY = p(0f, 79f).y), topLeft = p(22f, 22f), size = Size(37f * unit, 58f * unit))
        drawRect(Wood, topLeft = p(59f, 22f), size = Size(20f * unit, 58f * unit))
        var x = 61.5f
        while (x < 78f) {
            drawLine(WoodGrain, p(x, 22f), p(x, 80f), strokeWidth = 0.8f * unit)
            x += 3f
        }
        drawLine(Palette.Ink.copy(alpha = 0.85f), p(40f, 22f), p(40f, 80f), strokeWidth = 1.6f * unit)
        drawLine(Palette.Ink.copy(alpha = 0.85f), p(59f, 22f), p(59f, 80f), strokeWidth = 1.6f * unit)
    }
    // The warm light under the eaves belongs to the roof: there when the roof is, gone while it turns.
    val underline = (1f - pose.blend).coerceIn(0f, 1f)
    if (underline > 0f) {
        drawPath(
            Path().apply { moveTo(p(20f, 52f).x, p(20f, 52f).y); lineTo(p(50f, 23f).x, p(50f, 23f).y); lineTo(p(80f, 52f).x, p(80f, 52f).y) },
            Warm.copy(alpha = underline),
            style = Stroke(width = 2.6f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }

    // Walls.
    drawPath(
        Path().apply { moveTo(p(19f, 49f).x, p(19f, 49f).y); lineTo(p(19f, 90f).x, p(19f, 90f).y); lineTo(p(81f, 90f).x, p(81f, 90f).y); lineTo(p(81f, 49f).x, p(81f, 49f).y) },
        Palette.Ink,
        style = line,
    )

    // The bar: a soft light travelling while the model loads; it fills as the roof settles.
    val barTop = p(27f, 83f)
    val barSize = Size(46f * unit, 3.4f * unit)
    val radius = CornerRadius(barSize.height / 2f)
    drawRoundRect(BarTrack, topLeft = barTop, size = barSize, cornerRadius = radius)
    if (pose.settle > 0f) {
        drawRoundRect(Brush.horizontalGradient(listOf(Warm, WarmLight), startX = barTop.x, endX = barTop.x + barSize.width), topLeft = barTop, size = Size(barSize.width * pose.settle, barSize.height), cornerRadius = radius)
    } else if (tMs != null) {
        val travel = (tMs % BAR_TRAVEL_MS) / BAR_TRAVEL_MS
        val centre = 1f - abs(1f - 2f * travel)
        val w = barSize.width * 0.3f
        val x = barTop.x + (barSize.width - w) * HouseLoaderMotion.easeInOut(centre)
        drawRoundRect(Warm.copy(alpha = 0.85f), topLeft = Offset(x, barTop.y), size = Size(w, barSize.height), cornerRadius = radius)
    }

    // The roof, which becomes the ring and comes back.
    val pts = HouseLoaderMotion.stroke(pose)
    val roof = Path().apply {
        moveTo(p(pts[0]).x, p(pts[0]).y)
        for (i in 1 until pts.size) lineTo(p(pts[i]).x, p(pts[i]).y)
    }
    drawPath(roof, Palette.Ink, style = Stroke(width = 6.5f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** The mark's unit box: 100 wide, from y = [BOX_TOP] down [BOX] units (the ring reaches above the ridge). */
private const val BOX = 104f
private const val BOX_TOP = 6f

private val MARK_SIZE = 168.dp
private const val SHOW_DELAY_MS = 150L
private const val FADE_MS = 220f
private const val BAR_TRAVEL_MS = 1_600f

private val GlassTop = Color(0xFF3A6E9E)
private val GlassBottom = Color(0xFF0E2744)
private val Wood = Color(0xFFC07A3E)
private val WoodGrain = Color(0x55402010)
private val Warm = Color(0xFFF0A13A)
private val WarmLight = Color(0xFFFFC870)
private val BarTrack = Color(0xFF1C2A3A)
