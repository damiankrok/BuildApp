package com.buildplan.preview.ui.sketch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.sketch.SketchDraft
import com.buildplan.preview.sketch.SketchHand
import com.buildplan.preview.sketch.SketchHole
import com.buildplan.preview.sketch.SketchLevel
import com.buildplan.preview.sketch.SketchPart
import com.buildplan.preview.sketch.SketchPoint
import com.buildplan.preview.sketch.SketchRooms
import com.buildplan.preview.sketch.SketchStair
import com.buildplan.preview.sketch.SketchWall
import com.buildplan.preview.ui.Measure
import com.buildplan.preview.ui.Palette
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** What a touch of the sheet does. */
internal sealed interface SketchTool {
    /** Take what is there and move it. */
    data object Hand : SketchTool
    data object Wall : SketchTool
    data class Put(val kind: SketchHole) : SketchTool
    data object Stair : SketchTool
}

/** Where the plan lies on the sheet: pixels to the metre, and the pixel of (0, 0); z goes up. */
internal class SheetView(val scale: Float, val origin: Offset) {
    fun at(p: SketchPoint) = Offset(origin.x + p.x.toFloat() * scale, origin.y - p.z.toFloat() * scale)
    fun plan(o: Offset) = SketchPoint(((o.x - origin.x) / scale).toDouble(), ((origin.y - o.y) / scale).toDouble())

    fun zoomed(by: Float, about: Offset, pan: Offset): SheetView {
        val next = (scale * by).coerceIn(6f, 600f)
        val k = next / scale
        return SheetView(next, about + pan - (about - origin) * k)
    }

    companion object {
        fun fit(draft: SketchDraft, size: Size, margin: Float): SheetView {
            val all = draft.levels.flatMap { it.outline }
            val (x0, x1) = all.minOf { it.x } to all.maxOf { it.x }
            val (z0, z1) = all.minOf { it.z } to all.maxOf { it.z }
            val scale = minOf((size.width - 2 * margin) / (x1 - x0).toFloat().coerceAtLeast(1f), (size.height - 2 * margin) / (z1 - z0).toFloat().coerceAtLeast(1f)).coerceIn(6f, 600f)
            return SheetView(scale, Offset(size.width / 2 - ((x0 + x1) / 2).toFloat() * scale, size.height / 2 + ((z0 + z1) / 2).toFloat() * scale))
        }
    }
}

/**
 * The plan being drawn. One finger takes what is under it and moves it, or draws a wall; two move and enlarge the
 * sheet. Everything joins as it moves: what the finger lifts from is what the house will be.
 */
@Composable
internal fun SketchCanvas(
    draft: SketchDraft,
    storey: Int,
    picture: ImageBitmap?,
    tool: SketchTool,
    chosen: SketchPart?,
    sheet: Int,
    enabled: Boolean,
    onChoose: (SketchPart?) -> Unit,
    onBegin: () -> Unit,
    onChange: (SketchLevel) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val level = draft.levels[storey]
    val stairs = storey < draft.levels.lastIndex || draft.attic
    val rooms = remember(level.outline, level.walls) { SketchRooms.of(level).let { it to tinted(it) } }
    var view by remember(sheet) { mutableStateOf<SheetView?>(null) }
    var line by remember { mutableStateOf<SketchWall?>(null) }
    val now by rememberUpdatedState(level)
    val nowTool by rememberUpdatedState(tool)
    val nowStairs by rememberUpdatedState(stairs)
    val plan by rememberUpdatedState(draft)
    val choose by rememberUpdatedState(onChoose)
    val begin by rememberUpdatedState(onBegin)
    val change by rememberUpdatedState(onChange)
    val haptics = LocalHapticFeedback.current
    val words = rememberTextMeasurer()
    val figures = Measure.inline

    Canvas(
        modifier.fillMaxSize().clipToBounds().semantics { contentDescription = label }.pointerInput(sheet, enabled) {
            if (!enabled) return@pointerInput
            val reach = 26.dp.toPx()
            val margin = 48.dp.toPx()
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                fun seen() = view ?: SheetView.fit(plan, Size(size.width.toFloat(), size.height.toFloat()), margin)
                val start = seen().plan(down.position)
                val at = down.position
                val part = SketchHand.partAt(now, start, (reach / seen().scale).toDouble(), nowStairs)
                var moving = false
                var two = false
                var from: SketchLevel? = null
                do {
                    val event = awaitPointerEvent()
                    val fingers = event.changes.filter { it.pressed }
                    if (fingers.size > 1) {
                        // the second finger takes the sheet; what the first one had begun is taken back
                        if (!two) { two = true; line = null; from?.let(change) }
                        val v = seen()
                        view = v.zoomed(event.calculateZoom(), event.calculateCentroid(useCurrent = false), event.calculatePan())
                    } else if (!two && fingers.size == 1) {
                        val p = fingers[0].position
                        if (!moving && (p - at).getDistance() > slop) {
                            moving = true
                            if (nowTool != SketchTool.Wall && part != null) { begin(); from = now; choose(part) }
                        }
                        if (moving) {
                            val v = seen()
                            val to = v.plan(p)
                            val base = from
                            if (nowTool == SketchTool.Wall) {
                                val next = SketchHand.drawnWall(now, start, to)
                                if ((next == null) != (line == null)) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                line = next
                            } else if (part != null && base != null) {
                                val next = moved(base, part, start, to)
                                if (next != now) change(next)
                            } else {
                                view = SheetView(v.scale, v.origin + (p - fingers[0].previousPosition))
                            }
                        }
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                } while (event.changes.any { it.pressed })
                if (two) return@awaitEachGesture
                val drew = line
                line = null
                if (moving) {
                    if (drew != null) { begin(); change(SketchHand.addWall(now, drew)); choose(SketchPart.Wall(now.walls.lastIndex + 1)) }
                    return@awaitEachGesture
                }
                // a touch: something small under the finger is chosen, whatever the tool; else the tool does its work
                when (val t = nowTool) {
                    is SketchTool.Put -> if (part is SketchPart.Opening) choose(part) else SketchHand.opening(now, t.kind, start)?.let {
                        begin(); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val i = now.openings.size
                        change(now.copy(openings = now.openings + it)); choose(SketchPart.Opening(i))
                    }
                    SketchTool.Stair -> {
                        begin()
                        change(now.copy(stair = SketchHand.stairAt(now, start, now.stair?.direction ?: "PLUS_Z"))); choose(SketchPart.Stair)
                    }
                    else -> choose(part)
                }
            }
        },
    ) {
        val v = view ?: SheetView.fit(draft, size, 48.dp.toPx())
        raster(v)
        draft.pictureOf(storey)?.let { p ->
            if (picture != null) {
                val corner = v.at(SketchPoint(p.x, p.z + p.height * p.metresPerPixel))
                val k = (p.metresPerPixel * v.scale).toFloat()
                rotate(-p.turned.toFloat(), corner + Offset(p.width * k / 2, p.height * k / 2)) {
                    drawImage(picture, dstOffset = IntOffset(corner.x.roundToInt(), corner.y.roundToInt()), dstSize = IntSize((p.width * k).roundToInt().coerceAtLeast(1), (p.height * k).roundToInt().coerceAtLeast(1)), alpha = 0.55f, filterQuality = FilterQuality.Medium)
                }
            }
        }
        if (storey > 0) drawPath(ring(draft.levels[storey - 1].outline, v), Palette.InkFaint, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
        rooms.second?.let { tint ->
            val corner = v.at(SketchPoint(rooms.first.x0, rooms.first.z0 + rooms.first.nz * SketchRooms.CELL))
            val k = (SketchRooms.CELL * v.scale).toFloat()
            drawImage(tint, dstOffset = IntOffset(corner.x.roundToInt(), corner.y.roundToInt()), dstSize = IntSize((tint.width * k).roundToInt().coerceAtLeast(1), (tint.height * k).roundToInt().coerceAtLeast(1)))
        }
        house(level, chosen, v, over = picture != null)
        for (r in rooms.first.rooms) length(r.area, v.at(r.middle), words, figures, false, unit = " m²")
        if (stairs) level.stair?.let { stair(it, chosen == SketchPart.Stair, v) }
        line?.let { drawLine(Palette.Accent, v.at(it.a), v.at(it.b), 0.14f * v.scale, StrokeCap.Butt); length((it.b - it.a).length, (v.at(it.a) + v.at(it.b)) / 2f + Offset(0f, -16.dp.toPx()), words, figures, true) }
        sizes(level, chosen, v, words, figures)
    }
}

private fun moved(l: SketchLevel, part: SketchPart, from: SketchPoint, to: SketchPoint): SketchLevel = when (part) {
    is SketchPart.Corner -> SketchHand.moveCorner(l, part.i, l.outline[part.i] + (to - from))
    is SketchPart.Side -> SketchHand.moveSide(l, part.i, l.outline[part.i] + (to - from))
    is SketchPart.Wall -> SketchHand.moveWall(l, part.i, l.walls[part.i].a + (to - from))
    is SketchPart.WallEnd -> SketchHand.moveWallEnd(l, part.i, part.end, to)
    is SketchPart.Opening -> SketchHand.moveOpening(l, part.i, to)
    SketchPart.Stair -> l.stair?.let { s -> l.copy(stair = SketchHand.stairAt(l, SketchHand.stairMiddle(s) + (to - from), s.direction)) } ?: l
}

private fun ring(points: List<SketchPoint>, v: SheetView) = Path().apply { points.forEachIndexed { i, p -> v.at(p).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }

/** Every room in a colour of its own, a pixel a cell: what the drawing falls into is seen before it is a house. */
private fun tinted(r: SketchRooms): ImageBitmap? {
    if (r.rooms.isEmpty()) return null
    val pixels = IntArray(r.nx * r.nz) { c -> val n = r.of[(r.nz - 1 - c / r.nx) * r.nx + c % r.nx]; if (n == 0) 0 else ROOM_TINTS[(n - 1) % ROOM_TINTS.size] }
    return android.graphics.Bitmap.createBitmap(pixels, r.nx, r.nz, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

private val ROOM_TINTS = intArrayOf(0x4D5FD3B0, 0x4DE9C58A, 0x4D8FC7EE, 0x4DC9B3F0, 0x4DF0A3A3, 0x4DB9D977, 0x4DF0B3DC)

/** A line a metre, a stronger one every five; none where they would run together. */
private fun DrawScope.raster(v: SheetView) {
    val step = if (v.scale < 14.dp.toPx()) 5 else 1
    val (a, b) = v.plan(Offset(0f, size.height)) to v.plan(Offset(size.width, 0f))
    fun tone(i: Int) = Palette.Hairline.copy(alpha = if (i % 5 == 0) 0.9f else 0.4f)
    var x = floor(a.x / step).toInt() * step
    while (x <= b.x) { val p = v.at(SketchPoint(x.toDouble(), 0.0)).x; drawLine(tone(x), Offset(p, 0f), Offset(p, size.height), 1f); x += step }
    var z = floor(a.z / step).toInt() * step
    while (z <= b.z) { val p = v.at(SketchPoint(0.0, z.toDouble())).y; drawLine(tone(z), Offset(0f, p), Offset(size.width, p), 1f); z += step }
}

private fun DrawScope.house(l: SketchLevel, chosen: SketchPart?, v: SheetView, over: Boolean) {
    val outline = ring(l.outline, v)
    val wall = (SketchHand.WALL_M * v.scale).toFloat()
    val body = if (over) Palette.Accent.copy(alpha = 0.55f) else Color(0xFFD9DEE4)
    drawPath(outline, if (over) Palette.Accent.copy(alpha = 0.06f) else Palette.Raised)
    // half of a stroke twice as wide as the wall lies inside the outline
    clip(outline) { drawPath(outline, body, style = Stroke(wall * 2)) }
    for ((i, w) in l.walls.withIndex()) {
        val on = (chosen as? SketchPart.Wall)?.i == i || (chosen as? SketchPart.WallEnd)?.i == i
        drawLine(if (on) Palette.Accent else body, v.at(w.a), v.at(w.b), ((w.thickness ?: 0.12) * v.scale).toFloat().coerceAtLeast(3.dp.toPx()), StrokeCap.Square)
        if (on) for (p in listOf(w.a, w.b)) knob(v.at(p), (chosen as? SketchPart.WallEnd)?.end == (p === w.b))
    }
    for ((i, o) in l.openings.withIndex()) {
        val (mid, u) = SketchHand.standing(l, o) ?: continue
        val on = (chosen as? SketchPart.Opening)?.i == i
        val (a, b) = v.at(mid - u * (o.width / 2)) to v.at(mid + u * (o.width / 2))
        val inside = l.walls.any { w -> val d = w.b - w.a; abs((d cross (mid - w.a)) / d.length.coerceAtLeast(1e-9)) < 0.01 && ((mid - w.a) dot d) in 0.0..(d dot d) }
        val deep = if (inside) (0.16f * v.scale).coerceAtLeast(5.dp.toPx()) else wall * 1.04f
        drawLine(if (over) Color.White else Palette.Ground, a, b, deep)
        val ink = if (on) Palette.Accent else tone(o.kind)
        val across = v.at(mid + SketchPoint(-u.z, u.x)) - v.at(mid)
        val n = across / across.getDistance().coerceAtLeast(1e-3f)
        when (o.kind) {
            SketchHole.WINDOW, SketchHole.BALCONY_DOOR -> for (k in listOf(-0.16f, 0.16f)) drawLine(ink, a + n * (deep * k), b + n * (deep * k), 2.dp.toPx())
            SketchHole.DOOR -> {
                drawLine(ink, a, a + n * (o.width * v.scale).toFloat(), 2.dp.toPx())
                val way = (b - a) / (b - a).getDistance().coerceAtLeast(1e-3f)
                val r = (o.width * v.scale).toFloat()
                val arc = Path().apply { for (k in 0..12) { val t = Math.PI / 2 * k / 12; val p = a + way * (r * kotlin.math.cos(t).toFloat()) + n * (r * kotlin.math.sin(t).toFloat()); if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                drawPath(arc, ink.copy(alpha = 0.7f), style = Stroke(1.2.dp.toPx()))
            }
            SketchHole.GARAGE_DOOR -> drawLine(ink, a, b, 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))
            SketchHole.PASSAGE -> for (p in listOf(a, b)) drawLine(ink, p - n * (deep / 2), p + n * (deep / 2), 2.dp.toPx())
        }
        if (on) drawCircle(Palette.Accent, deep * 0.5f + 7.dp.toPx(), (a + b) / 2f, style = Stroke(1.5.dp.toPx()))
    }
    (chosen as? SketchPart.Side)?.let { s -> if (s.i < l.outline.size) drawLine(Palette.Accent, v.at(l.outline[s.i]), v.at(l.outline[(s.i + 1) % l.outline.size]), 4.dp.toPx(), StrokeCap.Round) }
    for ((i, p) in l.outline.withIndex()) knob(v.at(p), (chosen as? SketchPart.Corner)?.i == i)
}

private fun tone(kind: SketchHole) = when (kind) {
    SketchHole.WINDOW, SketchHole.BALCONY_DOOR -> Color(0xFF8FC7EE)
    SketchHole.DOOR, SketchHole.PASSAGE -> Color(0xFFE9C58A)
    SketchHole.GARAGE_DOOR -> Color(0xFFC9B3F0)
}

private fun DrawScope.knob(at: Offset, on: Boolean) {
    drawCircle(Palette.Ground, 9.dp.toPx(), at)
    drawCircle(if (on) Palette.Accent else Palette.Ink, if (on) 8.dp.toPx() else 6.dp.toPx(), at)
}

private fun DrawScope.stair(s: SketchStair, on: Boolean, v: SheetView) {
    val (a, b) = SketchHand.stairBox(s)
    val top = v.at(SketchPoint(a.x, b.z))
    val box = Size(((b.x - a.x) * v.scale).toFloat(), ((b.z - a.z) * v.scale).toFloat())
    val ink = if (on) Palette.Accent else Palette.Ink
    drawRect(Palette.Raised.copy(alpha = 0.8f), top, box)
    drawRect(ink, top, box, style = Stroke(1.5.dp.toPx()))
    val along = s.direction.endsWith("Z")
    for (k in 1..8) { val t = k / 9f
        if (along) drawLine(ink.copy(alpha = 0.6f), Offset(top.x, top.y + box.height * t), Offset(top.x + box.width, top.y + box.height * t), 1.dp.toPx())
        else drawLine(ink.copy(alpha = 0.6f), Offset(top.x + box.width * t, top.y), Offset(top.x + box.width * t, top.y + box.height), 1.dp.toPx())
    }
    drawCircle(ink, 4.dp.toPx(), v.at(s.at + (SketchHand.stairMiddle(s) - s.at) * 0.3))
}

private fun DrawScope.sizes(l: SketchLevel, chosen: SketchPart?, v: SheetView, words: TextMeasurer, style: TextStyle) {
    for (i in l.outline.indices) {
        val a = l.outline[i]; val b = l.outline[(i + 1) % l.outline.size]
        val out = SketchHand.outward(l, i)
        val at = v.at((a + b) * 0.5) + Offset(out.x.toFloat(), -out.z.toFloat()) * 20.dp.toPx()
        length((b - a).length, at, words, style, (chosen as? SketchPart.Side)?.i == i)
    }
    val w = (chosen as? SketchPart.Wall)?.i ?: (chosen as? SketchPart.WallEnd)?.i
    if (w != null) l.walls.getOrNull(w)?.let { length((it.b - it.a).length, v.at((it.a + it.b) * 0.5) + Offset(0f, -18.dp.toPx()), words, style, true) }
}

private fun DrawScope.length(m: Double, at: Offset, words: TextMeasurer, style: TextStyle, on: Boolean, unit: String = "") {
    val t = words.measure(String.format(PRODUCT_LOCALE, if (unit.isEmpty()) "%.2f" else "%.1f", m) + unit, style.copy(color = if (on) Palette.Accent else if (unit.isEmpty()) Palette.Ink else Palette.InkMuted))
    val p = at - Offset(t.size.width / 2f, t.size.height / 2f)
    val pad = 4.dp.toPx()
    drawRoundRect(Palette.Ground.copy(alpha = 0.78f), p - Offset(pad, pad / 2), Size(t.size.width + 2 * pad, t.size.height + pad), androidx.compose.ui.geometry.CornerRadius(pad))
    drawText(t, topLeft = p)
}

private fun DrawScope.clip(path: Path, block: DrawScope.() -> Unit) { drawContext.canvas.save(); drawContext.canvas.clipPath(path); block(); drawContext.canvas.restore() }
