package com.buildplan.preview.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.buildplan.preview.progress.ConstructionStageProgress
import com.buildplan.preview.progress.StageStatus
import kotlin.math.roundToInt

/**
 * The folding rule: the build's stages as the hinged segments of a
 * carpenter's rule, unfolded as far as the build has got.
 *
 * The rule always reads the owner's ACTUAL progress: a stage done is a solid
 * yellow segment, the stage in progress is outlined in yellow and filled as
 * far as its completion, a stage not started is a grey outline. The segment's
 * state is also its shape (filled, part-filled, empty), and every state is
 * spoken, so nothing is told by colour alone. After the last segment stands
 * the design itself, a small house: the finished project.
 *
 * Two marks stand above it. The solid tag is NOW — where the build is. The
 * hollow tag with a thin line through the rule is the PREVIEW cursor — what
 * the 3D is showing, when that is not now. The same yellow, never the same
 * shape: a look back can never be mistaken for the state of the build.
 *
 * Interactive, a touch anywhere on it moves the cursor to the nearest stop and
 * a drag scrubs stop by stop, with a tick of haptics per stop; it never
 * changes the saved progress. TalkBack reads it as an adjustable control
 * (swipe up and down), with "previous", "next" and "back to now" as actions.
 * Static, it is the same drawing on Dom and Etapy.
 *
 * Stops are the [stages] in order, then the finished design (index
 * `stages.size`).
 */
@Composable
fun FoldingRule(
    stages: List<ConstructionStageProgress>,
    /** The stop of the stage in progress, or of the last stage done; null while progress is unset. */
    nowStop: Int?,
    /** The stop the 3D previews; null while it shows now. */
    previewStop: Int?,
    modifier: Modifier = Modifier,
    height: Dp = RuleDefaults.Height,
    /** Null for a static rule. */
    onScrub: ((stop: Int) -> Unit)? = null,
    onReturnToNow: (() -> Unit)? = null,
    returnToNowLabel: String = "",
    /** Spoken name of the control, and of the stop under the cursor. */
    description: String = "",
    stateText: String = "",
    stopName: (Int) -> String = { "" },
    /** In the viewport the rail unfolds from the stages button. Other screens keep the numbered rule. */
    unfold: (() -> Float)? = null,
    origin: Float = 0.5f,
    playback: Boolean = false,
) {
    val stopCount = stages.size + 1
    val haptics = LocalHapticFeedback.current
    val motion = LocalMotionPolicy.current
    val floating = unfold != null
    var finger by remember(stopCount) { mutableFloatStateOf(-1f) }
    val scrub by rememberUpdatedState(onScrub)
    val here = previewStop ?: nowStop ?: if (floating) stages.size else 0
    val previewTarget = here.toFloat()
    // A drag follows the finger in draw. When released, snap to its nearest stop immediately.
    val cursorAt = if (floating && !playback) null else
        animateFloatAsState(previewTarget, motion.settle(), label = "ruleCursor")

    val interaction = if (onScrub == null) {
        Modifier
    } else {
        Modifier
            // A drag along the axis at the screen's edge is the axis's, not the system's Back (round D).
            .systemGestureExclusion()
            .pointerInput(stopCount, floating) {
                awaitEachGesture {
                    // A touch something above already took (a panel not yet live) is not a scrub (round D).
                    val down = awaitFirstDown()
                    down.consume()
                    fun point(x: Float): Int {
                        if (!floating) return stopAt(x, size.width.toFloat(), stopCount, density)
                        finger = railStop(x, size.width.toFloat(), stopCount, density)
                        return finger.roundToInt()
                    }
                    try {
                        var last = point(down.position.x)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scrub?.invoke(last)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed || change.isConsumed) break
                            change.consume()
                            val at = point(change.position.x)
                            if (at != last) {
                                last = at
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scrub?.invoke(at)
                            }
                        }
                    } finally {
                        finger = -1f
                    }
                }
            }
            .semantics {
                contentDescription = description
                stateDescription = stateText
                progressBarRangeInfo = ProgressBarRangeInfo(previewTarget, 0f..(stopCount - 1).toFloat(), steps = (stopCount - 2).coerceAtLeast(0))
                setProgress { value ->
                    scrub?.invoke(value.roundToInt().coerceIn(0, stopCount - 1))
                    true
                }
                customActions = buildList {
                    if (here > 0) add(CustomAccessibilityAction(stopName(here - 1)) { scrub?.invoke(here - 1); true })
                    if (here < stopCount - 1) add(CustomAccessibilityAction(stopName(here + 1)) { scrub?.invoke(here + 1); true })
                    onReturnToNow?.let { back -> add(CustomAccessibilityAction(returnToNowLabel) { back(); true }) }
                }
            }
    }

    if (unfold != null) {
        Canvas(modifier.fillMaxWidth().height(56.dp).touchLens().then(interaction)) {
            val held = finger >= 0f
            drawStageRail(stopCount, nowStop, if (held) finger else cursorAt?.value ?: previewTarget, held, origin, unfold())
        }
        return
    }
    val measurer = rememberTextMeasurer()
    // Tall enough for the numerals at the owner's font scale: a fixed height dropped them.
    val density = LocalDensity.current
    val numeralHeight = remember(measurer, density) { with(density) { measurer.measure("15", Measure.numeral).size.height.toDp() } }
    val ruleHeight = maxOf(height, NUMERAL_TOP + numeralHeight + 2.dp)
    Box(modifier.fillMaxWidth().height(ruleHeight).then(interaction)) {
        Canvas(Modifier.fillMaxWidth().height(ruleHeight)) {
            drawRule(stages, nowStop, previewStop?.let { cursorAt?.value }, measurer)
        }
    }
}

/** Where the numerals start under the segments: tag 7 + gap 5 + segment 10 + tick gap 3 + tick 5. */
private val NUMERAL_TOP = 30.dp

object RuleDefaults {
    /** The whole control: the tags above, the segments, the numerals below; the touch band is all of it. */
    val Height = 52.dp
    val StaticHeight = 40.dp
}

/** The stop nearest a point along the rule, in the same geometry the drawing uses. */
internal fun stopAt(x: Float, width: Float, stopCount: Int, density: Float): Int {
    val g = RuleGeometry(width, stopCount, density)
    var best = 0
    var bestDistance = Float.MAX_VALUE
    for (i in 0 until stopCount) {
        val d = kotlin.math.abs(g.center(i) - x)
        if (d < bestDistance) {
            best = i
            bestDistance = d
        }
    }
    return best
}

/** Where each stop sits, in pixels. The last stop is the design's end cap. */
internal class RuleGeometry(width: Float, private val stopCount: Int, density: Float) {
    val gap = 2f * density
    val cap = 22f * density
    private val segments = stopCount - 1
    val segment = ((width - cap - gap * segments) / segments).coerceAtLeast(1f)

    fun left(i: Int): Float = i * (segment + gap)
    fun center(i: Int): Float = if (i < segments) left(i) + segment / 2 else left(segments) + cap / 2
    val capLeft: Float get() = left(segments)
}

private fun DrawScope.drawRule(
    stages: List<ConstructionStageProgress>,
    nowStop: Int?,
    cursor: Float?,
    measurer: TextMeasurer,
) {
    val stopCount = stages.size + 1
    val g = RuleGeometry(size.width, stopCount, density)
    val d = density
    val tagH = 7f * d
    val top = tagH + 5f * d
    val barH = 10f * d
    val corner = CornerRadius(1.5f * d)
    val stroke = Stroke(width = 1.2f * d)

    // Segments.
    for ((i, stage) in stages.withIndex()) {
        val x = g.left(i)
        val rectSize = Size(g.segment, barH)
        when (stage.status) {
            StageStatus.DONE -> drawRoundRect(Palette.Rule, Offset(x, top), rectSize, corner)
            StageStatus.IN_PROGRESS -> {
                val filled = (g.segment * stage.completion.toFloat()).coerceIn(0f, g.segment)
                if (filled > 0f) drawRoundRect(Palette.Rule, Offset(x, top), Size(filled, barH), corner)
                drawRoundRect(Palette.Rule, Offset(x + 0.6f * d, top + 0.6f * d), Size(g.segment - 1.2f * d, barH - 1.2f * d), corner, style = stroke)
            }
            StageStatus.NOT_STARTED ->
                drawRoundRect(Palette.RuleEmpty, Offset(x + 0.6f * d, top + 0.6f * d), Size(g.segment - 1.2f * d, barH - 1.2f * d), corner, style = stroke)
        }
    }

    // The design's end cap: a small house outline, the finished project.
    val cx = g.capLeft + g.cap / 2
    val houseW = g.cap * 0.62f
    val roofTop = top - 3f * d
    val eaves = top + barH * 0.35f
    val base = top + barH
    val house = Path().apply {
        moveTo(cx - houseW / 2, base)
        lineTo(cx - houseW / 2, eaves)
        lineTo(cx, roofTop)
        lineTo(cx + houseW / 2, eaves)
        lineTo(cx + houseW / 2, base)
        close()
    }
    drawPath(house, Palette.InkMuted, style = stroke)

    // Graduations: a tick under every hinge, a longer one and a numeral every fifth stage.
    val tickTop = top + barH + 3f * d
    for (i in 0 until stages.size) {
        val major = i == 0 || (i + 1) % 5 == 0
        val x = g.left(i) + g.segment / 2
        drawLine(Palette.RuleEmpty, Offset(x, tickTop), Offset(x, tickTop + (if (major) 4f else 2f) * d), strokeWidth = 1f * d)
        if (major) {
            val label = measurer.measure((i + 1).toString(), Measure.numeral.copy(color = Palette.InkFaint))
            val tx = (x - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
            val ty = tickTop + 5f * d
            if (ty + label.size.height <= size.height + 1f) drawText(label, topLeft = Offset(tx, ty))
        }
    }

    // NOW: a solid tag.
    nowStop?.let { s ->
        val x = g.center(s.coerceIn(0, stopCount - 1))
        drawPath(tag(x, 0f, tagH, d), Palette.Rule)
    }

    // PREVIEW: a hollow tag and a hairline through the rule.
    cursor?.let { c ->
        val lo = c.toInt().coerceIn(0, stopCount - 1)
        val hi = (lo + 1).coerceAtMost(stopCount - 1)
        val x = g.center(lo) + (g.center(hi) - g.center(lo)) * (c - lo)
        drawLine(Palette.Rule, Offset(x, tagH), Offset(x, top + barH + 2f * d), strokeWidth = 1.2f * d)
        drawPath(tag(x, 0f, tagH, d), Palette.Ground)
        drawPath(tag(x, 0f, tagH, d), Palette.Rule, style = Stroke(width = 1.4f * d))
    }
}

/** A downward tag, like the slider of a marking gauge. */
private fun tag(x: Float, top: Float, h: Float, d: Float): Path = Path().apply {
    val half = 5.5f * d
    moveTo(x - half, top)
    lineTo(x + half, top)
    lineTo(x + half, top + h * 0.45f)
    lineTo(x, top + h)
    lineTo(x - half, top + h * 0.45f)
    close()
}


/** Give the end stops a thumb radius of space. Use the same inset for drawing, taps and dragging. */
private fun railInset(width: Float, density: Float) = minOf(19f * density, width * 0.25f)

internal fun railStop(x: Float, width: Float, count: Int, density: Float): Float {
    if (width <= 0f || count <= 1) return 0f
    val pad = railInset(width, density)
    return ((x - pad) / (width - 2f * pad)).coerceIn(0f, 1f) * (count - 1)
}

internal fun railX(stop: Float, width: Float, count: Int, density: Float): Float {
    if (count <= 1) return width / 2f
    val pad = railInset(width, density)
    return pad + (width - 2f * pad) * (stop / (count - 1)).coerceIn(0f, 1f)
}

private fun DrawScope.drawStageRail(count: Int, saved: Int?, cursor: Float, held: Boolean, origin: Float, progress: Float) {
    val p = smoothstep(progress)
    if (p <= 0f) return
    val source = size.width * origin
    fun position(stop: Float) = Offset(lerp(source, railX(stop, size.width, count, density), p), center.y)
    val left = position(0f)
    val right = position((count - 1).toFloat())
    val thumb = position(cursor)
    val ink = Color(0xff102630)
    val edge = Offset(0f, 2.dp.toPx())
    fun track(color: Color, width: Float, end: Offset = right, offset: Offset = Offset.Zero) =
        drawLine(color, left + offset, end + offset, width * density, StrokeCap.Round)
    track(ink.copy(alpha = 0.19f), 14f, offset = edge)
    track(ink.copy(alpha = 0.76f), 11f)
    track(Color.White.copy(alpha = 0.71f), 8f)
    track(Palette.Accent, 8f, thumb)
    track(Color.White.copy(alpha = 0.58f), 1f, offset = -edge)
    repeat(count) { i ->
        val xy = position(i.toFloat())
        if (saved == i) {
            drawCircle(ink, 5.dp.toPx() * p, xy)
            drawCircle(Color.White, 3.dp.toPx() * p, xy)
        } else {
            drawCircle(ink.copy(alpha = 0.58f), 1.35.dp.toPx() * p, xy)
        }
    }
    val radius = (if (held) 17.dp else 15.dp).toPx() * p
    drawCircle(ink.copy(alpha = 0.32f), radius + 1.dp.toPx(), thumb + edge)
    drawCircle(Color.White.copy(alpha = 0.94f), radius, thumb)
    drawCircle(ink.copy(alpha = 0.48f), radius, thumb, style = Stroke(1.dp.toPx()))
    drawCircle(Palette.GlassAction, radius * 0.53f, thumb)
    drawCircle(Palette.Accent, radius * 0.34f, thumb)
}
