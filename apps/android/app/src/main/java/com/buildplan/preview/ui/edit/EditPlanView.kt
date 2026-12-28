package com.buildplan.preview.ui.edit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.R
import com.buildplan.preview.edit.DrawnLevel
import com.buildplan.preview.edit.DrawnPlan
import com.buildplan.preview.edit.DrawnRoom
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.ui.LocalMotionPolicy
import com.buildplan.preview.ui.MeasureFamily
import com.buildplan.preview.ui.Palette
import com.buildplan.preview.ui.PlanInk
import com.buildplan.preview.ui.PreviewViewModel
import com.buildplan.preview.ui.Touch
import kotlin.math.abs
import kotlin.math.roundToInt

/** How the plan lies on the screen: whole, or drawn nearer and moved. */
internal class PlanDesk {
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    val whole: Boolean get() = zoom in 0.99f..1.01f && pan == Offset.Zero
    fun fit() { zoom = 1f; pan = Offset.Zero }
}

/** The plan over the house and under everything that floats: there while the owner edits it lying down. */
@Composable
internal fun EditPlanLayer(model: PreviewViewModel, names: Map<String, String>) {
    val now = model.houseEdit
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    val lies = now?.session?.flat == true
    val motion = LocalMotionPolicy.current
    val shown = animateFloatAsState(if (lies) 1f else 0f, if (lies) motion.enter() else motion.exit(), label = "planShown")
    val gone by remember { derivedStateOf { shown.value <= 0f } }
    val edit = last ?: return
    if (!lies && gone) return
    EditPlanView(model, edit.session, edit.desk, names) { shown.value }
}

/**
 * "Rzut": the house as its floor plan over the whole screen, and every hand on it. A wall, a window or a door is taken
 * where it stands and carried; the rooms on both sides say their new size while it moves. The engine draws the plan and
 * keeps every rule: here a finger's way is turned into the same edits the handles on the house make.
 */
@Composable
private fun EditPlanView(model: PreviewViewModel, session: EditSession, desk: PlanDesk, names: Map<String, String>, strength: () -> Float) {
    val ready = session.status is EditorStatus.Ready
    LaunchedEffect(ready) { if (ready) session.unroll() }
    val standing = session.plan
    val shown = session.ghost ?: standing
    val level = shown?.levels?.firstOrNull { it.id == session.storey }
    val old = session.delivered?.levels?.firstOrNull { it.id == session.storey }
    val before = standing?.levels?.firstOrNull { it.id == session.storey }
    // What is taken in hand on another storey brings its storey along.
    val chosen = session.chosen
    LaunchedEffect(chosen, standing) {
        val l = standing?.levels?.firstOrNull { l -> chosen != null && (l.walls.any { it.id == chosen } || l.openings.any { it.id == chosen } || l.rooms.any { it.id == chosen }) } ?: return@LaunchedEffect
        if (l.id != session.storey && session.sheet?.kind != "LEVEL") session.turnTo(l.id)
    }

    var stroke by remember { mutableStateOf<Pair<Vec3, Vec3>?>(null) }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val free = model.statisticsInsets
    val topRoom = with(density) { if ((standing?.levels?.size ?: 0) > 1) TOP_ROOM.toPx() else 0f }
    fun view(size: Size): FlatView? {
        val p = standing ?: return null
        // The house's own sizes stand above it and at its left.
        val pad = with(density) { MARGIN.toPx() }
        val edge = with(density) { EDGE.toPx() }
        val x = free.left + pad
        val y = free.top + topRoom + pad
        return FlatView.fit(p, x, y, (size.width - free.right - edge - x).coerceAtLeast(1f), (size.height - free.bottom - edge - y).coerceAtLeast(1f)).moved(desk.zoom, desk.pan)
    }
    // The hand outlives any one drawing of the plan: it asks for the newest.
    val viewNow by rememberUpdatedState<(Size) -> FlatView?> { view(it) }
    val drawn = remember(level) { level?.let(PlanMarks::of).orEmpty() }
    val was = remember(level, old) { if (level != null && old != null) PlanMarks.was(old, level) else emptyList() }
    val now by rememberUpdatedState(before)
    val taps = remember { Tapes() }
    val description = stringResource(R.string.house_edit_plan)
    val pick = level?.rooms.orEmpty().map { r -> r.id to stringResource(R.string.house_edit_plan_pick, names[r.id] ?: EditNumbers.say("AREA", r.area)) }

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = strength().coerceIn(0f, 1f) }.background(PAPER)) {
        Canvas(
            Modifier.fillMaxSize().semantics {
                contentDescription = description
                customActions = pick.map { (id, words) -> CustomAccessibilityAction(words) { session.choose(id); true } }
            }.pointerInput(session) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val slop = viewConfiguration.touchSlop
                    val storey = now
                    val at = viewNow(Size(size.width.toFloat(), size.height.toFloat()))
                    val y = storey?.elevation ?: 0.0
                    fun spot(o: Offset): Vec3 = at?.on(o, y) ?: Vec3.ZERO
                    val reach = if (at == null) 0.3 else (REACH.toPx() / at.scale).toDouble()
                    val place = session.page as? EditPage.Place
                    val long = place != null && place.what in EditSession.LONG
                    val tape = if (place == null) taps.under(down.position, 40.dp.toPx()) else null
                    val handle = if (place != null || tape != null || at == null) null else session.handles
                        .map { it.key to apart(at.at(it.point), down.position) }.filter { it.second <= HANDLE.toPx() }.minByOrNull { it.second }?.first
                    // A wall, a window or a door under the finger is carried off at once; a room's floor moves the plan.
                    val thing = if (place != null || tape != null || handle != null || storey == null) null
                        else FlatPick.at(storey, spot(down.position), reach).firstOrNull()?.takeIf { id -> storey.walls.any { it.id == id } || storey.openings.any { it.id == id } }
                    val sheetBefore = session.sheet
                    var held = false
                    var waiting = false
                    var moving = false
                    var pinched = false

                    fun take(key: String): Boolean = at != null && session.grab(key, down.position, at, EYE, density.density).also { if (it) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

                    /** The spot an opening goes to, or null where there is no wall for it. */
                    fun opening(o: Offset): EditSpot? {
                        val p = spot(o)
                        val wall = storey?.let { FlatPick.wall(it, p, reach * 2.2) } ?: return null
                        return EditSpot(wall, Vec3(p.x, y + OVER_FLOOR, p.z))
                    }
                    fun foot(o: Offset): EditSpot = spot(o).let { EditSpot(storey?.let { s -> FlatPick.footing(s, it) }, it) }

                    if (place != null && !long && place.what != null) opening(down.position)?.let { session.hover(it) }
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (!held && pressed >= 2) {
                            pinched = true
                            stroke = null
                            if (place != null) session.unhover()
                            val c = event.calculateCentroid()
                            val next = (desk.zoom * event.calculateZoom()).coerceIn(0.8f, MOST_ZOOM)
                            val base = (c - desk.pan) / desk.zoom
                            desk.pan = held(c - base * next + event.calculatePan(), next, size.width.toFloat(), size.height.toFloat())
                            desk.zoom = next
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        event.changes.forEach { it.consume() }
                        if (change == null) { session.cancelPull(); session.unhover(); stroke = null; break }
                        if (pinched) { if (pressed == 0) break else continue }
                        val far = apart(change.position, down.position)
                        if (!moving && far > slop) {
                            moving = true
                            if (handle != null) held = take(handle)
                            else if (thing != null) {
                                val mine = session.sheet?.takeIf { it.target == session.chosen && it.target == thing }
                                val key = mine?.let { FlatHandles.carrier(session.handles) }?.key
                                if (key != null) held = take(key) else { session.choose(thing); waiting = true }
                            }
                        }
                        if (waiting) {
                            val found = session.sheet
                            if (found != null && found !== sheetBefore && found.target == session.chosen) {
                                waiting = false
                                FlatHandles.carrier(session.handles)?.let { held = take(it.key) }
                            }
                        }
                        when {
                            held -> {
                                val tick = session.pull(change.position, change.uptimeMillis)
                                if (tick != PullTick.NONE) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (tick == PullTick.CAUGHT) model.senses.touch(Touch.SNAP)
                            }
                            place != null && place.what != null && change.pressed && change.position != change.previousPosition ->
                                if (long) { if (moving) { foot(change.position).let { to -> stroke = spot(down.position) to to.at; session.hover(to, spot(down.position)) } } }
                                else opening(change.position)?.let { session.hover(it) } ?: session.unhover()
                            moving && place == null && thing == null && handle == null && !waiting ->
                                desk.pan = held(desk.pan + (change.position - change.previousPosition), desk.zoom, size.width.toFloat(), size.height.toFloat())
                        }
                        if (!change.pressed) {
                            stroke = null
                            when {
                                held -> { session.letGo(); haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                                long && moving -> session.draw(foot(down.position), foot(change.position))
                                long -> session.place(listOf(foot(change.position)))
                                place != null -> opening(change.position).let { s -> session.place(listOfNotNull(s ?: spot(change.position).takeIf { place.what != null && place.what !in EditSession.ON_PLAN }?.let { EditSpot(null, it) })) }
                                moving -> Unit
                                tape != null -> { session.type(tape); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                storey != null -> session.touch(down.position, FlatPick.at(storey, spot(down.position), reach), 22.dp.toPx())
                            }
                            break
                        }
                    }
                }
            },
        ) {
            session.pulse
            val at = view(size) ?: return@Canvas
            val here = level ?: return@Canvas
            val picked = session.sheet?.target?.takeIf { it == session.chosen } ?: session.chosen
            // The floor in hand lies under the walls.
            here.rooms.firstOrNull { it.id == picked }?.let { drawPath(path(PlanMarks.flat(it.polygon), at), PlanInk.StoreyWash) }
            for (m in drawn) mark(m, at, m.id == picked, session.blocked)
            for (m in was) drawPath(path(m.at, at), WAS, style = Stroke(1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
            taps.clear()
            val busy = session.hold != null || session.settling != null
            val number = TextStyle(color = PlanInk.Name, fontFamily = MeasureFamily, fontSize = 12.sp)
            if (!busy) overall(here, at, measurer, number)
            val label = rooms(here, before, picked, names, at, measurer, busy)
            if (!busy && session.page == EditPage.Sheet) tapes(session, at, measurer, taps, label)
            stroke?.let { (a, b) -> drawLine(Palette.Accent, at.at(a), at.at(b), 2.dp.toPx(), StrokeCap.Round) }
            (session.page as? EditPage.Place)?.start?.takeIf { stroke == null }?.let { drawCircle(Palette.Accent, 6.dp.toPx(), at.at(it)) }
            for (g in session.caught) if (g.line.size == 2) {
                val (a, b) = g.line.map { at.at(ModelFrame.point(it)) }
                drawLine(Palette.Accent, a, b, 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            }
            handles(session, at)
        }
    }
}

/** The numbers that can be tapped, as they were drawn last. */
private class Tapes {
    private val boxes = ArrayList<Pair<String, Rect>>()
    fun clear() = boxes.clear()
    fun add(key: String, box: Rect) { boxes += key to box }
    fun taken(box: Rect) = boxes.any { it.second.overlaps(box) }
    fun under(p: Offset, least: Float): String? = boxes.filter { (_, b) ->
        val gx = (least - b.width).coerceAtLeast(0f) / 2; val gy = (least - b.height).coerceAtLeast(0f) / 2
        p.x in b.left - gx..b.right + gx && p.y in b.top - gy..b.bottom + gy
    }.minByOrNull { apart(it.second.center, p) }?.first
}

private fun DrawScope.path(at: DoubleArray, view: FlatView, closed: Boolean = true) = Path().apply {
    for (i in 0 until at.size / 2) view.at(at[2 * i], at[2 * i + 1]).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
    if (closed) close()
}

private fun DrawScope.mark(m: PlanMark, view: FlatView, picked: Boolean, blocked: Boolean) {
    val lit = if (blocked) BLOCKED else Palette.Accent
    val p = path(m.at, view, m.closed)
    val thin = Stroke(1.dp.toPx())
    when (m.layer) {
        PlanLayer.WALL_OUT -> drawPath(p, if (picked) lit else PlanInk.Exterior)
        PlanLayer.WALL_IN -> drawPath(p, if (picked) lit else PlanInk.Interior)
        PlanLayer.WALL_LOW -> drawPath(p, if (picked) lit else PlanInk.Symbol, style = thin)
        PlanLayer.HOLE -> drawPath(p, PAPER)
        PlanLayer.OPENING -> drawPath(p, if (picked) lit else PlanInk.Symbol, style = if (picked) Stroke(2.dp.toPx()) else thin)
        PlanLayer.LEAF -> drawPath(p, if (picked) lit else PlanInk.Symbol, style = if (picked) Stroke(1.6.dp.toPx()) else thin)
        PlanLayer.CHIMNEY -> drawPath(p, if (picked) lit else PlanInk.Interior, style = thin)
        PlanLayer.STAIR -> drawPath(p, if (picked) lit else STAIR, style = thin)
        PlanLayer.BESIDE -> { drawPath(p, BESIDE); drawPath(p, if (picked) lit else STAIR, style = thin) }
        PlanLayer.WAS -> Unit
    }
}

/** The house's own width and depth, outside its walls. */
private fun DrawScope.overall(level: DrawnLevel, view: FlatView, measurer: TextMeasurer, style: TextStyle) {
    val b = level.bounds ?: return
    val a = view.at(b.minX, ModelFrame.z(b.maxZ))
    val c = view.at(b.maxX, ModelFrame.z(b.minZ))
    val off = 16.dp.toPx()
    dimension(Offset(a.x, a.y - off), Offset(c.x, a.y - off), EditNumbers.say("LENGTH", b.maxX - b.minX), measurer, style, PlanInk.Symbol)
    dimension(Offset(a.x - off, c.y), Offset(a.x - off, a.y), EditNumbers.say("LENGTH", b.maxZ - b.minZ), measurer, style, PlanInk.Symbol)
}

/** A line with a stroke across each end and its number in the middle; upright it reads upwards, as on any drawing. */
private fun DrawScope.dimension(a: Offset, b: Offset, said: String, measurer: TextMeasurer, style: TextStyle, ink: Color) {
    val text = measurer.measure(said, style, maxLines = 1)
    val upright = abs(b.x - a.x) < abs(b.y - a.y)
    val mid = (a + b) / 2f
    val half = text.size.width / 2f + 4.dp.toPx()
    val long = apart(a, b)
    val u = if (long < 1f) Offset(1f, 0f) else (b - a) / long
    if (long > 2 * half) { drawLine(ink, a, mid - u * half, 1.dp.toPx()); drawLine(ink, mid + u * half, b, 1.dp.toPx()) }
    val t = 4.dp.toPx()
    for (e in listOf(a, b)) drawLine(ink, Offset(e.x - t, e.y + t), Offset(e.x + t, e.y - t), 1.2.dp.toPx())
    if (long < text.size.width * 0.8f) return
    drawContext.canvas.save()
    if (upright) drawContext.transform.rotate(-90f, mid)
    drawText(text, topLeft = Offset(mid.x - text.size.width / 2f, mid.y - text.size.height / 2f))
    drawContext.canvas.restore()
}

/** What each room is and how large; one whose size is changing says so in the accent, with how much it was. Gives where the words of the [picked] one are. */
private fun DrawScope.rooms(level: DrawnLevel, before: DrawnLevel?, picked: String?, names: Map<String, String>, view: FlatView, measurer: TextMeasurer, busy: Boolean): Rect? {
    var taken: Rect? = null
    val was = before?.rooms.orEmpty().associateBy { it.id }
    for (r in level.rooms) {
        val old = was[r.id]?.area
        val changing = busy && (old == null || abs(old - r.area) >= 0.05)
        val (w, h) = box(r, view)
        if (w < 26.dp.toPx() || h < 16.dp.toPx()) continue
        val most = (w * 0.94f).roundToInt().coerceAtLeast(1)
        val name = names[r.id]?.let { measurer.measure(it, TextStyle(color = PlanInk.Name, fontFamily = MeasureFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center), TextOverflow.Ellipsis, maxLines = if (h > 64.dp.toPx()) 2 else 1, constraints = Constraints(maxWidth = most)) }
        val area = measurer.measure(EditNumbers.say("AREA", r.area), TextStyle(color = if (changing) Palette.Accent else Palette.Ink, fontFamily = MeasureFamily, fontSize = if (changing || r.id == picked) 18.sp else 14.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false)
        val lines = ArrayList<TextLayoutResult>()
        if (name != null && h >= name.size.height + area.size.height) lines += name
        lines += area
        if (changing && old != null) measurer.measure(EditNumbers.say("AREA", old), TextStyle(color = PlanInk.Name, fontFamily = MeasureFamily, fontSize = 12.sp, textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough), maxLines = 1, softWrap = false).let { if (h >= lines.sumOf { l -> l.size.height } + it.size.height) lines += it }
        val c = view.at(r.at)
        var y = c.y - lines.sumOf { it.size.height } / 2f
        if (r.id == picked) taken = Rect(c.x - lines.maxOf { it.size.width } / 2f, y, c.x + lines.maxOf { it.size.width } / 2f, c.y + lines.sumOf { it.size.height } / 2f)
        for (l in lines) { drawText(l, topLeft = Offset(c.x - l.size.width / 2f, y)); y += l.size.height }
    }
    return taken
}

private fun box(r: DrawnRoom, view: FlatView): Pair<Float, Float> =
    ((r.polygon.maxOf { it.x } - r.polygon.minOf { it.x }) * view.scale).toFloat() to ((r.polygon.maxOf { it.z } - r.polygon.minOf { it.z }) * view.scale).toFloat()

/** The distances of the thing in hand, on their own lines: a tap types them. */
private fun DrawScope.tapes(session: EditSession, view: FlatView, measurer: TextMeasurer, taps: Tapes, label: Rect?) {
    val sheet = session.sheet?.takeIf { it.target == session.chosen } ?: return
    val style = TextStyle(color = Palette.OnAccent, fontFamily = MeasureFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    for (raw in sheet.params) {
        if (raw.line.size != 2 || abs(raw.line[0].y - raw.line[1].y) > 0.05) continue
        val p = session.shown(raw)
        val a = view.at(ModelFrame.point(raw.line[0]))
        val b = view.at(ModelFrame.point(raw.line[1]))
        if (apart(a, b) < 14.dp.toPx()) continue
        val text = measurer.measure(EditNumbers.say(p.type, p.number ?: continue), style, maxLines = 1)
        val pad = 6.dp.toPx()
        val size = Size(text.size.width + 2 * pad, text.size.height + 4.dp.toPx())
        // Along its own line there is mostly a place where no other number stands.
        val place = SHARES.map { a + (b - a) * it }.map { Rect(it.x - size.width / 2, it.y - size.height / 2, it.x + size.width / 2, it.y + size.height / 2) }.firstOrNull { !taps.taken(it) && label?.overlaps(it) != true } ?: continue
        drawLine(Palette.Accent, a, b, 1.2.dp.toPx())
        val t = 4.dp.toPx()
        for (e in listOf(a, b)) drawLine(Palette.Accent, Offset(e.x - t, e.y + t), Offset(e.x + t, e.y - t), 1.6.dp.toPx())
        drawRoundRect(Palette.Accent, place.topLeft, size, CornerRadius(7.dp.toPx()))
        drawText(text, topLeft = Offset(place.left + pad, place.top + 2.dp.toPx()))
        taps.add(raw.key, place)
    }
}

/** Where the thing can be taken: a knob with an arrow each way it goes. */
private fun DrawScope.handles(session: EditSession, view: FlatView) {
    val hold = session.hold ?: session.settling
    for (h in session.handles) {
        val held = hold?.handle?.key == h.key
        if (hold != null && !held) continue
        val at = view.at(if (held && hold != null) hold.edge else h.point)
        val r = 9.dp.toPx()
        drawCircle(Color.Black, r + 1.5.dp.toPx(), at, 0.45f)
        drawCircle(if (held) Palette.Accent else Color.White, r, at)
        for (a in h.axes) if (a.perMetre != 0.0) {
            val u = Offset(a.way.x.toFloat(), a.way.z.toFloat())
            val side = Offset(-u.y, u.x)
            for (s in floatArrayOf(1f, -1f)) {
                val tip = at + u * s * (r + 9.dp.toPx())
                val foot = tip - u * s * 6.dp.toPx()
                drawPath(Path().apply { moveTo(tip.x, tip.y); (foot + side * 5.dp.toPx()).let { lineTo(it.x, it.y) }; (foot - side * 5.dp.toPx()).let { lineTo(it.x, it.y) }; close() }, if (held) Palette.Accent else Color.White)
            }
        }
    }
}

/** The drawing can be moved about, never lost from sight. */
private fun held(p: Offset, zoom: Float, w: Float, h: Float): Offset =
    Offset(p.x.coerceIn(w * 0.35f - w * zoom * 0.65f, w * 0.65f - w * zoom * 0.35f), p.y.coerceIn(h * 0.35f - h * zoom * 0.65f, h * 0.65f - h * zoom * 0.35f))

private val PAPER = Color(0xFF131A21)
private val STAIR = Color(0xFF66717D)
private val BESIDE = Color(0x0FFFFFFF)
private val WAS = Color(0xCCF2B25C)
private val BLOCKED = Color(0xFFFF8A80)
private val EYE = Vec3(0.0, 100.0, 0.0)
private val SHARES = floatArrayOf(0.5f, 0.3f, 0.7f, 0.15f, 0.85f)
private val REACH = 11.dp
private val HANDLE = 24.dp
private val MARGIN = 32.dp
private val EDGE = 14.dp
/** What the storeys take under the head of the screen. */
private val TOP_ROOM = 56.dp
private const val MOST_ZOOM = 8f
/** An opening is pointed at where a hand would: a metre over the floor. */
private const val OVER_FLOOR = 1.0
