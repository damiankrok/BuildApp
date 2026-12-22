package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.ui.brand.BrandMarkPose
import com.buildplan.preview.ui.brand.drawBrandMark
import kotlinx.coroutines.flow.first
import kotlin.math.hypot
import kotlin.math.min

/**
 * The loading mark: the OWNER's logo drawn from its vector layers on the app's ground — no tile, no picture of a
 * logo laid over the screen. Its roof lifts off and becomes the ring that turns while the model loads
 * ([HouseLoaderMotion]); when the model is ready the roof comes home, the logo rests a moment, and the model is
 * revealed through a circle opening from the house. Nothing is cross-faded over the model: the ground is opaque
 * until the circle opens, and the circle's edge is the only boundary.
 *
 * [onCovering] says whether the mark still hides the model; the workspace holds the house's entrance (the
 * fly-in and the build) until it does not, so the house is built before the owner's eyes, not behind the mark.
 * With animations off: the still logo while loading, gone the moment the model is ready.
 */
@Composable
fun HouseLoaderHost(loading: Boolean, percent: Int, failed: Boolean, onCovering: (Boolean) -> Unit) {
    val reduced = LocalMotionPolicy.current.reduced
    val fill = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(percent, reduced, failed) {
        if (failed) return@LaunchedEffect
        val target = percent.coerceIn(0,100) / 100f
        if (reduced) fill.snapTo(target)
        else fill.animateTo(target, androidx.compose.animation.core.tween(185))
    }
    var visible by remember { mutableStateOf(loading) }
    var startNanos by remember { mutableLongStateOf(0L) }
    var nowNanos by remember { mutableLongStateOf(0L) }
    var finishAt by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(loading, reduced, failed) {
        if (loading) {
            startNanos = withFrameNanos { it }
            nowNanos = startNanos
            finishAt = null
            visible = true
        } else if (visible) {
            if (failed || reduced) visible = false else {
                androidx.compose.runtime.snapshotFlow { fill.value }.first { it >= 1f }
                finishAt = (nowNanos - startNanos) / 1e6f
            }
        }
    }
    // The clock is read where the mark is drawn. Composition hears only of the phases' ends: while the model is parsed
    // and uploaded, nothing may ask the main thread to compose the mark again at every vsync (1414).
    val poseNow = { if (reduced) HouseLoaderMotion.REST else HouseLoaderMotion.pose((nowNanos - startNanos) / 1e6f, finishAt) }
    val covering by remember(reduced) {
        derivedStateOf { visible && poseNow().phase.let { it != HouseLoaderMotion.Phase.EXIT && it != HouseLoaderMotion.Phase.DONE } }
    }
    val done by remember(reduced) { derivedStateOf { poseNow().phase == HouseLoaderMotion.Phase.DONE } }
    LaunchedEffect(covering) { onCovering(covering) }
    if (!visible) return
    LaunchedEffect(startNanos, reduced) {
        if (reduced || startNanos == 0L) return@LaunchedEffect
        while (true) withFrameNanos { nowNanos = it }
    }
    LaunchedEffect(done) { if (done) visible = false }

    val label = stringResource(R.string.house_loading)
    val percentShown by remember { derivedStateOf { (fill.value * 100).toInt() } }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .semantics { contentDescription = label },
    ) {
        val markSize = min(maxWidth.value, maxHeight.value * 0.62f).coerceAtMost(MARK_MAX.value).dp
        val centre = Offset(constraints.maxWidth / 2f, constraints.maxHeight * MARK_CENTRE_Y)
        // The ground, with a deep blue light behind the house (the logo's own night), cut by the reveal circle.
        Box(
            Modifier.fillMaxSize().drawBehind {
                val opening = HouseLoaderMotion.revealOpening(poseNow().exit)
                val far = hypot(size.width, size.height)
                val hole = opening * far
                val ground = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    if (hole > 0.5f) addOval(Rect(centre, hole))
                }
                drawPath(ground, Palette.Ground)
                drawPath(ground, Brush.radialGradient(listOf(NightGlow, Color.Transparent), center = centre, radius = size.minDimension * 0.75f))
            },
        )
        Canvas(
            Modifier
                .size(markSize)
                .offset(x = (maxWidth - markSize) / 2, y = maxHeight * MARK_CENTRE_Y - markSize / 2)
                .graphicsLayer {
                    val exit = poseNow().exit
                    alpha = HouseLoaderMotion.markAlpha(exit)
                    val s = HouseLoaderMotion.markScale(exit)
                    scaleX = s
                    scaleY = s
                },
        ) {
            val pose = poseNow()
            val roof = if (pose.blend == 0f) null else HouseLoaderMotion.stroke(pose).map { Offset(it.x, it.y) }
            drawBrandMark(
                BrandMarkPose(
                    loadFraction = fill.value,
                    houseScale = pose.houseScale,
                    roofLine = roof,
                    roofGlow = pose.blend.coerceIn(0f, 1f),
                    roofRestDetail = (1f - pose.blend * 2.5f).coerceIn(0f, 1f),
                ),
                HouseLoaderMotion.BOX,
                Offset(HouseLoaderMotion.RING_CENTRE.x, HouseLoaderMotion.RING_CENTRE.y),
            )
        }
        Text(
            "$label  $percentShown%",
            style = MaterialTheme.typography.bodyLarge,
            color = Palette.InkMuted,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = maxHeight * MARK_CENTRE_Y + markSize / 2 + Space.l)
                .graphicsLayer { poseNow().let { alpha = (1f - it.settle) * HouseLoaderMotion.markAlpha(it.exit) } },
        )
    }
}

/** The mark's widest, and where its centre stands on the screen (a little above the middle, optically centred). */
private val MARK_MAX = 300.dp
private const val MARK_CENTRE_Y = 0.44f


/** The logo's night blue, as a soft light on the ground behind the house. */
private val NightGlow = Color(0x8C0E2A4C)
