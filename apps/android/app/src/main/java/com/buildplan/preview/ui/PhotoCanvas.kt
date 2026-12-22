package com.buildplan.preview.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.dp
import com.buildplan.preview.photos.Spot
import kotlin.math.max
import kotlin.math.min

/** One photo on the screen: fitted into its space, then as near as two fingers bring it. Read as it is drawn. */
@Stable
internal class PhotoZoom(private val photoWidth: Int, private val photoHeight: Int) {
    var space by mutableStateOf(Size.Zero)
        private set
    /** Room left round the fitted photo, so that a mark on its very corner can still be taken hold of. */
    var margin by mutableFloatStateOf(0f)
    var scale by mutableFloatStateOf(1f)
        private set
    private var shift by mutableStateOf(Offset.Zero)

    val near: Boolean get() = scale > 1.01f

    fun fill(size: Size) {
        if (size == space) return
        space = size
        shift = held(shift)
    }

    val rect: Rect get() {
        val k = min((space.width - 2 * margin) / photoWidth, (space.height - 2 * margin) / photoHeight).coerceAtLeast(1e-4f) * scale
        val w = photoWidth * k; val h = photoHeight * k
        val c = Offset(space.width / 2, space.height / 2) + shift
        return Rect(c.x - w / 2, c.y - h / 2, c.x + w / 2, c.y + h / 2)
    }

    fun screen(p: Spot): Offset = rect.let { Offset(it.left + (p.x * it.width).toFloat(), it.top + (p.y * it.height).toFloat()) }
    fun photo(p: Offset): Spot = rect.let { Spot(((p.x - it.left) / it.width).toDouble(), ((p.y - it.top) / it.height).toDouble()) }

    /** What is under [centre] stays under it. */
    fun zoom(factor: Float, centre: Offset, pan: Offset = Offset.Zero) {
        val next = (scale * factor).coerceIn(1f, MOST)
        val k = next / scale
        val c = Offset(space.width / 2, space.height / 2) + shift
        val moved = centre + (c - centre) * k + pan - Offset(space.width / 2, space.height / 2)
        scale = next
        shift = held(moved)
    }

    fun pan(by: Offset) { shift = held(shift + by) }

    /** In where the finger is, or back to the whole photo. */
    fun toggle(at: Offset) { if (near) reset() else zoom(DOUBLE, at) }

    fun reset() { scale = 1f; shift = Offset.Zero }

    private fun held(s: Offset): Offset {
        val r = rect
        val x = max(0f, (r.width + 2 * margin - space.width) / 2)
        val y = max(0f, (r.height + 2 * margin - space.height) / 2)
        return Offset(s.x.coerceIn(-x, x), s.y.coerceIn(-y, y))
    }

    companion object {
        const val MOST = 8f
        private const val DOUBLE = 3f
    }
}

/**
 * One finger that means something and two that move the picture. [grab] is asked at the first touch: whether this finger
 * takes hold of a thing at once. Otherwise a finger held still does ([held]), a quick one is a [tap], a moving one pans
 * a photo that is near — and is left to whoever turns the pages when it is not.
 */
internal suspend fun PointerInputScope.photoTouch(
    zoom: PhotoZoom,
    grab: (Offset) -> Boolean,
    held: Boolean,
    /** The finger that took hold: where it is; null once it has lifted (or was taken away: false). */
    drag: (Offset?, Boolean) -> Unit,
    tap: (Offset) -> Unit,
    double: ((Offset) -> Unit)?,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val slop = viewConfiguration.touchSlop
    var holding = grab(down.position)
    if (holding) { down.consume(); drag(down.position, true) }
    var two = false
    var moved = false
    var last = down.position
    val since = down.uptimeMillis
    while (true) {
        val wait = since + viewConfiguration.longPressTimeoutMillis - android.os.SystemClock.uptimeMillis()
        val event = if (!holding && held && !moved && !two) (if (wait > 0) withTimeoutOrNull(wait) { awaitPointerEvent() } else null) else awaitPointerEvent()
        if (event == null) { holding = true; drag(last, true); continue }
        val pressed = event.changes.filter { it.pressed }
        if (pressed.size >= 2) {
            // A second finger is about the picture, whatever the first had hold of.
            if (holding) { holding = false; drag(null, false) }
            two = true
            zoom.zoom(event.calculateZoom(), event.calculateCentroid(useCurrent = false).takeIf { it != Offset.Unspecified } ?: last, event.calculatePan())
            event.changes.forEach { it.consume() }
            continue
        }
        val c = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
        if (c.isConsumed && !holding) return@awaitEachGesture
        if (pressed.isEmpty()) {
            if (holding) { c.consume(); drag(null, true) }
            else if (!two && !moved) {
                c.consume()
                tap(c.position)
                if (double != null) {
                    val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown(requireUnconsumed = false) } ?: return@awaitEachGesture
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var e = awaitPointerEvent()
                        while (e.changes.any { it.pressed }) e = awaitPointerEvent()
                        e.changes.first()
                    } ?: return@awaitEachGesture
                    // A second finger that moved on is a swipe; one that touched elsewhere asks about that place.
                    if ((up.position - second.position).getDistance() > slop) return@awaitEachGesture
                    up.consume()
                    if ((second.position - c.position).getDistance() > slop * 6) tap(up.position) else double(c.position)
                }
            }
            return@awaitEachGesture
        }
        if (holding) { drag(c.position, true); c.consume() }
        else if (!two && (moved || (c.position - down.position).getDistance() > slop)) {
            if (zoom.near) { zoom.pan(c.position - last); c.consume() }
            moved = true
        } else if (two) { zoom.pan(c.position - last); c.consume() }
        last = c.position
    }
}

internal fun DrawScope.drawPhoto(image: ImageBitmap, rect: Rect, alpha: Float = 1f) {
    translate(rect.left, rect.top) {
        scale(rect.width / image.width, rect.height / image.height, Offset.Zero) {
            drawImage(image, alpha = alpha, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
        }
    }
}

/** A line that reads on plaster and on a dark cellar wall alike. */
internal fun DrawScope.drawRun(points: List<Offset>, colour: Color, width: Float) {
    if (points.isEmpty()) return
    val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    drawPath(path, Color.Black, alpha = 0.55f, style = Stroke(width + 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, colour, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A place on the photo: a ring with an open middle, so that what is aimed at is seen in it. */
internal fun DrawScope.drawAim(at: Offset, colour: Color, radius: Float, held: Boolean) {
    drawCircle(Color.Black, radius, at, alpha = 0.6f, style = Stroke(5.dp.toPx()))
    drawCircle(colour, radius, at, style = Stroke((if (held) 3 else 2).dp.toPx()))
    drawCircle(Color.Black, 2.6.dp.toPx(), at, alpha = 0.6f)
    drawCircle(colour, 1.5.dp.toPx(), at)
}

/** Where the lens stands for a finger at [finger]: over it, or beside it when there is no room over it. */
internal fun lensCentre(finger: Offset, radius: Float, space: Size, gap: Float): Offset {
    val over = finger.y - radius - gap
    if (over - radius >= 0f) return Offset(finger.x.coerceIn(radius, max(radius, space.width - radius)), over)
    val side = if (finger.x > space.width / 2) finger.x - radius - gap else finger.x + radius + gap
    return Offset(side.coerceIn(radius, max(radius, space.width - radius)), max(radius, finger.y - radius / 2))
}

/**
 * The lens: what lies at [at] on the screen, large, where the finger does not cover it. [over] draws the marks on it,
 * given the way from the screen's places to the lens's.
 */
internal fun DrawScope.drawLens(image: ImageBitmap, rect: Rect, at: Offset, finger: Offset, over: DrawScope.((Offset) -> Offset) -> Unit) {
    val radius = LENS.toPx()
    val c = lensCentre(finger, radius, size, 44.dp.toPx())
    val round = Path().apply { addOval(Rect(c, radius)) }
    val into = { p: Offset -> c + (p - at) * LENS_POWER }
    clipPath(round) {
        drawRect(Palette.Ground)
        drawPhoto(image, Rect(into(rect.topLeft), into(rect.bottomRight)))
        over(into)
        val gap = 7.dp.toPx()
        for (d in listOf(Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f))) {
            drawLine(Color.Black, c + d * gap, c + d * radius, 3.dp.toPx(), alpha = 0.45f)
            drawLine(Color.White, c + d * gap, c + d * radius, 1.2.dp.toPx())
        }
    }
    drawCircle(Color.Black, radius + 1.5.dp.toPx(), c, alpha = 0.5f, style = Stroke(4.dp.toPx()))
    drawCircle(Color.White, radius, c, style = Stroke(1.5.dp.toPx()))
}

private val LENS = 58.dp
private const val LENS_POWER = 2.8f
