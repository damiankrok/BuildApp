package com.buildplan.preview.ui.edit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.edit.DrawnLevel
import com.buildplan.preview.edit.DrawnPoint
import com.buildplan.preview.edit.DrawnRoom
import com.buildplan.preview.edit.DrawnWall
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.edit.EditRun
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.ui.LocalMotionPolicy
import com.buildplan.preview.ui.MeasureFamily
import com.buildplan.preview.ui.Palette
import com.buildplan.preview.ui.PreviewViewModel
import com.buildplan.preview.ui.StoreyCut
import com.buildplan.preview.ui.Touch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** The open storey as the camera over it sees it: places of the house to pixels, and a finger to a place at a height. */
internal class Over(private val projection: SceneProjection) : Sight {
    override fun at(p: Vec3): Offset? = projection.project<Offset?>(p, { null }) { x, y -> Offset(x, y) }
    fun on(o: Offset, y: Double): Vec3? = projection.onPlane(o.x, o.y, y)

    /** Pixels a metre at [p]. */
    fun scale(p: Vec3): Float {
        val a = at(p) ?: return 1f
        val b = at(p + Vec3(1.0, 0.0, 0.0)) ?: return 1f
        return apart(a, b).coerceAtLeast(1f)
    }
}

/** What a finger that begins to move over the open storey takes. */
internal object Carry {
    /** The way a wall runs in the picture's floor, a unit; its longest side says. */
    fun along(w: DrawnWall): Offset {
        var best = Offset(1f, 0f)
        var long = 0.0
        for (i in w.polygon.indices) {
            val a = w.polygon[i]; val b = w.polygon[(i + 1) % w.polygon.size]
            val dx = b.x - a.x; val dz = ModelFrame.z(b.z) - ModelFrame.z(a.z)
            val l = hypot(dx, dz)
            if (l > long + 1e-9) { long = l; best = Offset((dx / l).toFloat(), (dz / l).toFloat()) }
        }
        return best
    }

    /**
     * The finger landed at [p] and has gone by [way]. Across a wall it takes the wall, along it the window or the door it
     * landed on. Along a bare wall that is not [chosen] nothing is taken: the picture moves.
     */
    fun of(level: DrawnLevel, p: Vec3, way: Offset, reach: Double, chosen: String?, near: Double = reach): String? {
        val q = DrawnPoint(p.x, ModelFrame.z(p.z))
        val opening = level.openings.map { o -> o to (o.quads.minOfOrNull { FlatPick.away(q, it) } ?: Double.MAX_VALUE) }
            .filter { it.second <= if (it.first.id == chosen) near else reach }.minByOrNull { it.second }?.first
        val wall = opening?.let { o -> level.walls.firstOrNull { it.id == o.wallId } }
            ?: level.walls.map { w -> w to FlatPick.away(q, w.polygon) }.filter { it.second <= if (it.first.id == chosen) near else reach }.minByOrNull { it.second }?.first
            ?: return opening?.id
        val long = way.getDistance()
        if (long < 1e-3f) return null
        val u = along(wall)
        val share = abs(way.x * u.x + way.y * u.y) / long
        if (opening != null) return if (share > (if (opening.id == chosen) FIRM else HALF)) opening.id else wall.id
        return if (share > ALONG && wall.id != chosen) null else wall.id
    }

    /** How near to a wall counts at [p]: never so much of a small room that its floor cannot be touched. */
    fun reach(level: DrawnLevel, p: Vec3, wanted: Double): Double {
        val room = FlatPick.roomAt(level, DrawnPoint(p.x, ModelFrame.z(p.z)))?.polygon ?: return wanted
        val least = minOf(room.maxOf { it.x } - room.minOf { it.x }, room.maxOf { it.z } - room.minOf { it.z })
        return minOf(wanted, least / 3)
    }

    private const val HALF = 0.71f
    private const val FIRM = 0.35f
    private const val ALONG = 0.87f
}

/**
 * The house from above, a storey at a time: the camera stands over the real house with its roof off, and every hand is on
 * its walls. A wall, a window or a door is taken where it is and carried under the finger; the rooms on both sides say
 * their new size on their floors. The engine keeps every rule: here a finger's way is turned into the same edits the
 * handles on the house make.
 */
@Composable
internal fun EditAbove(model: PreviewViewModel, scene: ModelScene, insets: ContentInsets, names: Map<String, String>) {
    val now = model.houseEdit
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    val session = now?.session
    val flat = session?.flat == true
    val storey = session?.storey
    LaunchedEffect(now, flat, storey, insets, model.viewportWidthPx, model.viewportHeightPx) { if (now != null) model.lookDown(storey.takeIf { flat }, insets) }
    val over by remember(model) { derivedStateOf { model.overStorey } }
    val motion = LocalMotionPolicy.current
    val on = flat && over
    val paper = flat && session?.draft != null
    val shown = animateFloatAsState(if (on) 1f else 0f, if (on) motion.enter() else motion.quickExit(), label = "aboveShown")
    val gone by remember { derivedStateOf { shown.value <= 0f } }
    val edit = last ?: return
    if (!flat && gone) return
    // A house that is not built yet is not seen before its sketch.
    Storey(model, scene, edit, names) { if (paper) 1f else shown.value }
}

@Composable
private fun Storey(model: PreviewViewModel, scene: ModelScene, edit: HouseEdit, names: Map<String, String>, strength: () -> Float) {
    val session = edit.session
    val ready = session.status is EditorStatus.Ready
    LaunchedEffect(ready) { if (ready) session.unroll() }
    val standing = session.plan
    val level = (session.ghost ?: standing)?.levels?.firstOrNull { it.id == session.storey }
    val before = standing?.levels?.firstOrNull { it.id == session.storey }
    // What is taken in hand on another storey brings its storey along; what stands on none of them, the whole house.
    val chosen = session.chosen
    LaunchedEffect(chosen, standing, session.sheet) {
        if (chosen == null || standing == null || session.sheet?.target != chosen || session.sheet?.kind == "LEVEL") return@LaunchedEffect
        val l = standing.levels.firstOrNull { l -> l.walls.any { it.id == chosen } || l.openings.any { it.id == chosen } || l.rooms.any { it.id == chosen } }
        if (l != null) { if (l.id != session.storey) session.turnTo(l.id) }
        else if (session.storey?.let { EditPick.objectOf(chosen) in StoreyCut.liftedOff(scene, it) } == true) session.rise()
    }

    var stroke by remember { mutableStateOf<Pair<Vec3, Vec3>?>(null) }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val haptics = LocalHapticFeedback.current
    val levelNow by rememberUpdatedState(before)
    val sceneNow by rememberUpdatedState(scene)
    val taps = remember { Tapes() }
    val description = stringResource(R.string.house_edit_plan)
    val gap = stringResource(R.string.house_edit_gap, "%s")
    val why = session.why?.let { saidWord(EditWord.Refused(it, null)) }
    val pick = level?.rooms.orEmpty().map { r -> r.id to stringResource(R.string.house_edit_plan_pick, names[r.id] ?: EditNumbers.say("AREA", r.area)) }
    val tops = remember(scene, session.storey, session.sketched) { Tops(scene, session.storey, level = session.sketched, cutOf = model::cutOf) }
    val topsNow by rememberUpdatedState(tops)

    Canvas(
        Modifier.fillMaxSize().graphicsLayer { alpha = strength().coerceIn(0f, 1f) }.semantics {
            contentDescription = description
            customActions = pick.map { (id, words) -> CustomAccessibilityAction(words) { session.choose(id); true } }
        }.pointerInput(session) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                // The camera is still on its way: a wall under it could not be aimed at.
                if (!model.overStorey) {
                    do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
                    return@awaitEachGesture
                }
                model.onTouch(true, System.currentTimeMillis())
                model.onGestureStart(System.currentTimeMillis())
                try {
                    val slop = viewConfiguration.touchSlop
                    val storey = levelNow
                    val high = topsNow
                    val floor = high.floor
                    // The camera stands still for as long as a wall is in hand: one sight for the whole pull.
                    var sight = Over(model.statisticsProjection(size.width, size.height))
                    val metre = sight.scale(Vec3(sceneNow.bounds.center.x, high.usual, sceneNow.bounds.center.z)).toDouble()
                    /** On the tops of the walls, where they are seen and touched. */
                    fun up(o: Offset): Vec3 = sight.on(o, high.usual) ?: Vec3.ZERO
                    fun low(o: Offset): Vec3 = sight.on(o, floor) ?: Vec3.ZERO
                    val at = up(down.position)
                    val reach = storey?.let { Carry.reach(it, at, WALL.toPx() / metre) } ?: 0.3
                    val near = storey?.let { Carry.reach(it, at, HELD.toPx() / metre) } ?: 0.3
                    val place = session.page as? EditPage.Place
                    val part = session.page as? EditPage.Part
                    val run = if (part == null) null else session.sheet?.takeIf { it.target == part.target }?.run
                    /** The end of the part that is held: true the farther one. */
                    val knob = if (part == null || run == null) null else listOf(false to part.part.from, true to part.part.to)
                        .mapNotNull { (far, t) -> sight.at(at(WallParts.middle(run, t), high.of(part.target), Vec3.ZERO))?.let { far to apart(it, down.position) } }
                        .filter { it.second <= KNOB.toPx() }.minByOrNull { it.second }?.first
                    val long = place != null && place.what in EditSession.LONG
                    val end = if (place != null || part != null || !session.ends) null else ends(session, sight, high, OUT.toPx())
                        .map { it.first to apart(it.second, down.position) }.filter { it.second <= HELD.toPx() }.minByOrNull { it.second }?.first
                    val tape = if (place == null && part == null && end == null) taps.under(down.position, 40.dp.toPx()) else null
                    val sheetBefore = session.sheet
                    var held = false
                    var waiting: String? = null
                    var moving = false
                    var pinched = false
                    var refused = false

                    fun take(handle: EditHandle): Boolean {
                        val from = handle.point.let { Vec3(it.x, high.of(EditPick.objectOf(session.chosen ?: "")), it.z) }
                        return session.grab(handle.key, down.position, sight, model.outlineEye(), density, from).also { if (it) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    }

                    /** The spot an opening goes to, or null where there is no wall for it. */
                    fun opening(o: Offset): EditSpot? {
                        val p = up(o)
                        val wall = storey?.let { FlatPick.wall(it, p, WALL.toPx() / metre * 1.6) } ?: return null
                        return EditSpot(wall, Vec3(p.x, floor + OVER_FLOOR, p.z))
                    }
                    fun foot(o: Offset): EditSpot = low(o).let { EditSpot(storey?.let { s -> FlatPick.footing(s, it) }, it) }

                    if (place != null && !long && place.what != null) opening(down.position)?.let { session.hover(it) }
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (!held && waiting == null && pressed >= 2) {
                            pinched = true
                            stroke = null
                            if (place != null) session.unhover()
                            model.onManipulating(true)
                            val c = event.calculateCentroid()
                            val by = event.calculatePan()
                            val zoom = event.calculateZoom()
                            model.slideAbove(by.x, by.y, if (zoom > 0f) 1.0 / zoom else 1.0, c.x, c.y)
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        event.changes.forEach { it.consume() }
                        if (change == null) { session.cancelPull(); session.unhover(); stroke = null; break }
                        if (pinched) { if (pressed == 0) break else continue }
                        val way = change.position - down.position
                        if (!moving && way.getDistance() > slop) {
                            moving = true
                            if (end != null) held = take(end)
                            else if (place == null && part == null) {
                                // A number is the thing's own: pulled, it takes the thing along.
                                val things = storey?.let { FlatPick.at(it, low(down.position), reach) }.orEmpty()
                                val thing = if (tape != null) session.chosen
                                    else storey?.let { Carry.of(it, at, way, reach, session.chosen, near) } ?: session.chosen?.takeIf { it == things.firstOrNull() && session.sheet?.kind != "ROOM" }
                                val mine = session.sheet?.takeIf { it.target == session.chosen && it.target == thing }
                                val whole = mine?.let { FlatHandles.carrier(session.handles) }
                                if (whole != null) held = take(whole)
                                else if (thing != null && mine == null) { session.choose(thing); waiting = thing }
                            }
                        }
                        if (waiting != null) {
                            val found = session.sheet
                            if (found != null && found !== sheetBefore && found.target == session.chosen) {
                                waiting = null
                                FlatHandles.carrier(session.handles)?.let { held = take(it) }
                            }
                        }
                        when {
                            knob != null && run != null -> if (moving) (session.page as? EditPage.Part)?.let { p ->
                                val next = WallParts.pulled(run, p.part, knob, WallParts.along(run, up(change.position)))
                                if (next != p.part) { session.part(next); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            }
                            held -> {
                                val tick = session.pull(change.position, change.uptimeMillis)
                                if (tick == PullTick.CAUGHT) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); model.senses.touch(Touch.SNAP) }
                                else if (tick == PullTick.STEP) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); model.senses.touch(Touch.NOTCH) }
                                else if (tick == PullTick.LIMIT) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (session.blocked != refused) { refused = session.blocked; if (refused) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                            }
                            place != null && place.what != null && change.pressed && change.position != change.previousPosition ->
                                if (long) { if (moving) { foot(change.position).let { to -> stroke = low(down.position) to to.at; session.hover(to, low(down.position)) } } }
                                else opening(change.position)?.let { session.hover(it) } ?: session.unhover()
                            moving && place == null && waiting == null -> {
                                model.onManipulating(true)
                                val by = change.position - change.previousPosition
                                model.slideAbove(by.x, by.y, 1.0, change.position.x, change.position.y)
                            }
                        }
                        if (!change.pressed) {
                            stroke = null
                            when {
                                held -> { session.letGo(); haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                                long && moving -> session.draw(foot(down.position), foot(change.position))
                                long -> session.place(listOf(foot(change.position)))
                                place != null -> opening(change.position).let { s -> session.place(listOfNotNull(s ?: low(change.position).takeIf { place.what != null && place.what !in EditSession.ON_PLAN }?.let { EditSpot(null, it) })) }
                                moving -> Unit
                                part != null -> if (run != null && WallParts.beside(run, at) <= near + run.across.let { hypot(it.x, it.z) } / 2) {
                                    session.part(WallParts.touched(run, part.part, WallParts.along(run, at).coerceIn(0.0, run.length)))
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else Unit
                                tape != null -> { session.type(tape); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                storey != null -> {
                                    // Walls are touched on their tops, the floor where it lies.
                                    val walls = FlatPick.at(storey, at, reach).filter { id -> storey.walls.any { it.id == id } || storey.openings.any { it.id == id } }
                                    session.touch(down.position, (walls + FlatPick.at(storey, low(down.position), 0.0)).distinct(), 22.dp.toPx(), at)
                                }
                            }
                            break
                        }
                    }
                } finally {
                    model.onManipulating(false)
                    model.onTouch(false, System.currentTimeMillis())
                }
            }
        },
    ) {
        session.pulse
        taps.clear()
        if (strength() <= 0f) return@Canvas
        val paper = session.sketched
        if (paper) drawRect(SketchPaper.SHEET)
        val here = level ?: return@Canvas
        if (paper && !model.overStorey) return@Canvas
        val sight = Over(model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt()))
        val picked = session.sheet?.target?.takeIf { it == session.chosen } ?: session.chosen
        val busy = session.hold != null || session.settling != null
        val gone = session.gone
        val live = session.live
        fun lead(id: String): Vec3 = live?.lead(id, gone) ?: Vec3.ZERO
        if (paper) SketchPaper.run { under(here, tops.usual, sight, measurer) }
        here.rooms.firstOrNull { it.id == picked }?.let { r -> path(r.polygon, if (paper) tops.usual else tops.floor, Vec3.ZERO, sight)?.let { drawPath(it, Palette.Accent, 0.22f); drawPath(it, Palette.Accent, style = Stroke(2.dp.toPx())) } }
        // Where the thing in hand stood, for as long as it is carried.
        if (busy && picked != null) before?.walls?.firstOrNull { it.id == picked }?.let { w ->
            path(w.polygon, tops.of(w.id), Vec3.ZERO, sight)?.let { drawPath(it, WAS, style = Stroke(1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))) }
        }
        val wall = session.why?.target
        for (w in here.walls.sortedBy { it.id == picked }) {
            val p = path(w.polygon, tops.of(w.id), lead(w.id), sight) ?: continue
            val lit = w.id == picked
            val stops = session.blocked && (w.id == wall || lit)
            drawPath(p, if (stops) BLOCKED else if (lit) Palette.Accent else CUT, if (lit || stops) 0.95f else if (w.low) 0.25f else if (paper) 1f else 0.82f)
            if (!paper || lit) drawPath(p, if (lit) Color.Black else Color.White, if (lit) 0.6f else 0.5f, Stroke(1.dp.toPx()))
        }
        for (o in here.openings) {
            val y = tops.of(o.wallId)
            val by = lead(o.id)
            val lit = o.id == picked
            if (paper) { SketchPaper.run { opening(o, y, by, sight, if (session.blocked && lit) BLOCKED else if (lit) Palette.Accent else null) }; continue }
            for (q in o.quads) path(q, y, by, sight)?.let { p ->
                drawPath(p, if (session.blocked && lit) BLOCKED else if (lit) Palette.Accent else if (o.kind in GLAZED) GLASS else DOOR)
                drawPath(p, Color.Black, 0.6f, Stroke(1.dp.toPx()))
            }
            for (l in o.leaves) {
                val a = sight.at(at(l.hinge, y, by)) ?: continue
                val b = sight.at(at(l.open, y, by)) ?: continue
                drawLine(if (lit) Palette.Accent else CUT, a, b, 1.6.dp.toPx())
            }
        }
        here.walls.firstOrNull { it.id == picked }?.let { w ->
            for ((a, b) in WallGaps.of(here, w)) {
                val y = tops.of(w.id)
                val p = sight.at(at(a, y, lead(w.id))) ?: continue
                val q = sight.at(at(b, y, lead(w.id))) ?: continue
                drawLine(BLOCKED, p, q, 4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                if (busy) continue
                val words = measurer.measure(gap.format(java.util.Locale.ROOT, EditNumbers.say("LENGTH", kotlin.math.hypot(a.x - b.x, a.z - b.z))), TextStyle(color = Color.Black, fontFamily = MeasureFamily, fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                val box = Size(words.size.width + 12.dp.toPx(), words.size.height + 4.dp.toPx())
                val place = Offset((p.x + q.x - box.width) / 2, minOf(p.y, q.y) - box.height - 6.dp.toPx())
                drawRoundRect(BLOCKED, place, box, CornerRadius(7.dp.toPx()))
                drawText(words, topLeft = place + Offset(6.dp.toPx(), 2.dp.toPx()))
                taps.add(null, Rect(place, box))
            }
        }
        (session.page as? EditPage.Part)?.let { p -> session.sheet?.takeIf { it.target == p.target }?.run?.let { part(it, p.part, tops.of(p.target), sight, measurer, taps) } }
        val hold = session.hold ?: session.settling
        val grab = if (busy || session.page != EditPage.Sheet) null else FlatHandles.carrier(session.handles)
        grab?.let { h -> arrows(h, sight, tops.of(EditPick.objectOf(session.chosen ?: "")), taps) }
        if (!busy && session.ends) for ((h, p) in ends(session, sight, tops, OUT.toPx())) knob(p, taps, h)
        rooms(here, before, picked, names, if (paper) tops.usual else tops.floor, sight, measurer, busy, taps, paper)
        if (!busy && session.page == EditPage.Sheet) tapes(session, tops, sight, measurer, taps)
        stroke?.let { (a, b) -> val p = sight.at(a); val r = sight.at(b); if (p != null && r != null) { drawLine(Color.Black, p, r, 5.dp.toPx(), StrokeCap.Round, alpha = 0.5f); drawLine(Palette.Accent, p, r, 3.dp.toPx(), StrokeCap.Round) } }
        (session.page as? EditPage.Place)?.start?.takeIf { stroke == null }?.let { sight.at(it) }?.let { drawCircle(Palette.Accent, 6.dp.toPx(), it) }
        for (g in session.caught) if (g.line.size == 2) {
            val a = sight.at(ModelFrame.point(g.line[0]).let { Vec3(it.x, tops.usual, it.z) }) ?: continue
            val b = sight.at(ModelFrame.point(g.line[1]).let { Vec3(it.x, tops.usual, it.z) }) ?: continue
            drawLine(Palette.Accent, a, b, 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        }
        if (session.hold != null && hold != null) said(why?.takeIf { session.blocked } ?: hold.read.joinToString("  ") { it.said }, session.finger, session.blocked, measurer)
    }
}

/** How high the walls of the open storey are seen: a touch is meant for their tops. */
internal class Tops(private val scene: ModelScene, storey: String?, /** On paper everything is drawn in one plane. */ private val level: Boolean = false, private val cutOf: (String) -> Double?) {
    val floor: Double = scene.levels.firstOrNull { it.id == storey }?.elevation ?: scene.bounds.min.y
    private val known = HashMap<String, Double>()
    /** The height most walls of it end at. */
    val usual: Double = scene.objects.filter { it.kind == "wall" && it.levelId == storey && it.hasGeometry }.map { top(it.id) }.sorted().let { if (it.isEmpty()) floor + USUAL_M else it[it.size / 2] }

    /** A gable goes up to a point: it is touched where its ends are, as high as the walls beside it. */
    fun of(id: String): Double = if (level) usual else known.getOrPut(id) { top(id).let { if (it > usual + GABLE_M) usual else it } }

    private fun top(id: String): Double {
        val o = scene.objectById(id)?.takeIf { it.hasGeometry } ?: return floor + USUAL_M
        return minOf(o.bounds.max.y, cutOf(id) ?: Double.MAX_VALUE).coerceAtLeast(floor)
    }

    private companion object { const val USUAL_M = 2.6; const val GABLE_M = 1.5 }
}

/** The numbers that can be tapped as they were drawn last, and what else of the picture is taken. */
private class Tapes {
    private val boxes = ArrayList<Pair<String?, Rect>>()
    fun clear() = boxes.clear()
    fun add(key: String?, box: Rect) { boxes += key to box }
    fun taken(box: Rect) = boxes.any { it.second.overlaps(box) }
    fun under(p: Offset, least: Float): String? = boxes.filter { (key, b) ->
        val gx = (least - b.width).coerceAtLeast(0f) / 2; val gy = (least - b.height).coerceAtLeast(0f) / 2
        key != null && p.x in b.left - gx..b.right + gx && p.y in b.top - gy..b.bottom + gy
    }.minByOrNull { apart(it.second.center, p) }?.first
}

internal fun at(p: DrawnPoint, y: Double, by: Vec3) = Vec3(p.x + by.x, y + by.y, ModelFrame.z(p.z) + by.z)

internal fun path(p: List<DrawnPoint>, y: Double, by: Vec3, sight: Over): Path? {
    if (p.size < 3) return null
    val out = Path()
    for ((i, q) in p.withIndex()) (sight.at(at(q, y, by)) ?: return null).let { if (i == 0) out.moveTo(it.x, it.y) else out.lineTo(it.x, it.y) }
    out.close()
    return out
}

/** The ends of the wall in hand, or the sides of the window: held beyond them, so the finger does not cover them. */
private fun ends(session: EditSession, sight: Over, tops: Tops, out: Float): List<Pair<EditHandle, Offset>> {
    val whole = FlatHandles.carrier(session.handles) ?: return emptyList()
    val y = tops.of(EditPick.objectOf(session.chosen ?: ""))
    val middle = sight.at(whole.point.let { Vec3(it.x, y, it.z) }) ?: return emptyList()
    return session.handles.filter { h -> h.key != whole.key && (h.axes.any { it.param in ENDS } || with(FlatHandles) { h.isCornerOfHouse }) }.mapNotNull { h ->
        val p = sight.at(h.point.let { Vec3(it.x, y, it.z) }) ?: return@mapNotNull null
        val d = apart(p, middle)
        if (d < 1f) null else h to p + (p - middle) / d * out
    }
}

/** On both sides of the thing in hand an arrow: it goes there. */
private fun DrawScope.arrows(h: EditHandle, sight: Over, y: Double, taps: Tapes) {
    val point = h.point.let { Vec3(it.x, y, it.z) }
    val middle = sight.at(point) ?: return
    val r = 13.dp.toPx()
    for (a in h.axes) if (a.perMetre != 0.0) {
        val far = sight.at(point + a.way) ?: continue
        val long = apart(far, middle)
        if (long < 1f) continue
        val u = (far - middle) / long
        val side = Offset(-u.y, u.x)
        for (s in floatArrayOf(1f, -1f)) {
            val foot = middle + u * s * r
            val tip = foot + u * s * 12.dp.toPx()
            val p = Path().apply { moveTo(tip.x, tip.y); (foot + side * 9.dp.toPx()).let { lineTo(it.x, it.y) }; (foot - side * 9.dp.toPx()).let { lineTo(it.x, it.y) }; close() }
            drawPath(p, Color.Black, 0.55f, Stroke(3.dp.toPx()))
            drawPath(p, Color.White)
        }
    }
    val room = 30.dp.toPx()
    taps.add(null, Rect(middle.x - room, middle.y - room, middle.x + room, middle.y + room))
}

/** The part of the wall that is to go, its length, and its two ends to be held. */
private fun DrawScope.part(run: EditRun, s: Stretch, y: Double, sight: Over, measurer: TextMeasurer, taps: Tapes) {
    val shape = path(WallParts.ground(run, s), y, Vec3.ZERO, sight) ?: return
    drawPath(shape, BLOCKED, 0.72f)
    drawPath(shape, Color.Black, 0.7f, Stroke(1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
    val a = sight.at(at(WallParts.middle(run, s.from), y, Vec3.ZERO)) ?: return
    val b = sight.at(at(WallParts.middle(run, s.to), y, Vec3.ZERO)) ?: return
    val text = measurer.measure(EditNumbers.say("LENGTH", s.length), TextStyle(color = Color.Black, fontFamily = MeasureFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
    val box = Size(text.size.width + 12.dp.toPx(), text.size.height + 4.dp.toPx())
    val place = Offset((a.x + b.x - box.width) / 2, (a.y + b.y - box.height) / 2)
    drawRoundRect(BLOCKED, place, box, CornerRadius(7.dp.toPx()))
    drawText(text, topLeft = place + Offset(6.dp.toPx(), 2.dp.toPx()))
    taps.add(null, Rect(place, box))
    for (p in listOf(a, b)) {
        drawCircle(Color.Black, 12.dp.toPx(), p, 0.5f)
        drawCircle(Color.White, 10.dp.toPx(), p)
        drawCircle(BLOCKED, 5.dp.toPx(), p)
        val r = 14.dp.toPx()
        taps.add(null, Rect(p.x - r, p.y - r, p.x + r, p.y + r))
    }
}

private fun DrawScope.knob(p: Offset, taps: Tapes, h: EditHandle) {
    drawCircle(Color.Black, 12.dp.toPx(), p, 0.5f)
    drawCircle(Color.White, 10.dp.toPx(), p)
    drawCircle(Palette.Accent, 5.dp.toPx(), p)
    val r = 18.dp.toPx()
    if (h.axes.isNotEmpty()) taps.add(null, Rect(p.x - r, p.y - r, p.x + r, p.y + r))
}

/** Over the finger: how far it has gone, or why it goes no farther. */
private fun DrawScope.said(words: String, finger: Offset, blocked: Boolean, measurer: TextMeasurer) {
    if (words.isEmpty()) return
    val edge = 12.dp.toPx()
    val text = measurer.measure(words, TextStyle(color = if (blocked) Color.Black else Palette.OnAccent, fontFamily = MeasureFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
        TextOverflow.Ellipsis, maxLines = 2, constraints = Constraints(maxWidth = (size.width * 0.7f).roundToInt()))
    val w = text.size.width + 20.dp.toPx()
    val h = text.size.height + 10.dp.toPx()
    val x = (finger.x - w / 2).coerceIn(edge, (size.width - w - edge).coerceAtLeast(edge))
    val y = (finger.y - 76.dp.toPx() - h).let { if (it < edge) finger.y + 60.dp.toPx() else it }
    drawRoundRect(if (blocked) BLOCKED else Palette.Accent, Offset(x, y), Size(w, h), CornerRadius(h / 2))
    drawText(text, topLeft = Offset(x + 10.dp.toPx(), y + 5.dp.toPx()))
}

/** What each room is and how large, on its floor. While a wall is carried, only those that change: how large, and by how much. */
private fun DrawScope.rooms(level: DrawnLevel, before: DrawnLevel?, picked: String?, names: Map<String, String>, floor: Double, sight: Over, measurer: TextMeasurer, busy: Boolean, taps: Tapes, paper: Boolean = false) {
    val was = before?.rooms.orEmpty().associateBy { it.id }
    for (r in level.rooms) {
        val old = was[r.id]?.area
        val changing = busy && (old == null || abs(old - r.area) >= 0.05)
        val (w, h) = box(r, floor, sight) ?: continue
        if (w < 26.dp.toPx() || h < 16.dp.toPx()) continue
        val c = sight.at(at(r.at, floor, Vec3.ZERO)) ?: continue
        val most = (w * 0.94f).roundToInt().coerceAtLeast(1)
        // On paper a name is written on it; what changes under the finger is still said on a plate.
        val bare = paper && !changing
        val ink = if (bare) SketchPaper.INK else Color.White
        val name = if (busy) null else names[r.id]?.let { measurer.measure(it, TextStyle(color = ink, fontFamily = MeasureFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center), TextOverflow.Ellipsis, maxLines = if (h > 64.dp.toPx()) 2 else 1, constraints = Constraints(maxWidth = most)) }
        val words = EditNumbers.say("AREA", r.area) + if (changing && old != null) " (${difference(r.area - old)})" else ""
        val area = measurer.measure(words, TextStyle(color = if (changing) Palette.Accent else ink, fontFamily = MeasureFamily, fontSize = if (changing || r.id == picked) 17.sp else 14.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, softWrap = false)
        val lines = ArrayList<TextLayoutResult>()
        if (name != null && h >= name.size.height + area.size.height + 8.dp.toPx()) lines += name
        lines += area
        val pad = 6.dp.toPx()
        val wide = lines.maxOf { it.size.width } + 2 * pad
        val tall = lines.sumOf { it.size.height } + pad
        val plate = Rect(c.x - wide / 2, c.y - tall / 2, c.x + wide / 2, c.y + tall / 2)
        val seen = if (busy && !changing) 0.4f else 1f
        if (!bare) drawRoundRect(PLATE, plate.topLeft, plate.size, CornerRadius(9.dp.toPx()), alpha = 0.72f * seen)
        var y = plate.top + pad / 2
        for (l in lines) { drawText(l, topLeft = Offset(c.x - l.size.width / 2f, y), alpha = seen); y += l.size.height }
        taps.add(null, plate)
    }
}

/** "+0,9": by how much a room has grown. */
internal fun difference(by: Double): String = (if (by < 0) "−" else "+") + EditNumbers.say("AREA", abs(by)).substringBefore(" ").substringBefore("\u00A0")

private fun box(r: DrawnRoom, floor: Double, sight: Over): Pair<Float, Float>? {
    if (r.polygon.isEmpty()) return null
    val a = sight.at(at(DrawnPoint(r.polygon.minOf { it.x }, r.polygon.minOf { it.z }), floor, Vec3.ZERO)) ?: return null
    val b = sight.at(at(DrawnPoint(r.polygon.maxOf { it.x }, r.polygon.maxOf { it.z }), floor, Vec3.ZERO)) ?: return null
    return abs(b.x - a.x) to abs(b.y - a.y)
}

/** The distances of the thing in hand, on their own lines: a tap types them. */
private fun DrawScope.tapes(session: EditSession, tops: Tops, sight: Over, measurer: TextMeasurer, taps: Tapes) {
    val sheet = session.sheet?.takeIf { it.target == session.chosen } ?: return
    val y = tops.of(EditPick.objectOf(sheet.target))
    val style = TextStyle(color = Palette.OnAccent, fontFamily = MeasureFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    for (raw in sheet.params) {
        if (raw.line.size != 2 || abs(raw.line[0].y - raw.line[1].y) > 0.05 || raw.key == "thickness") continue
        val p = session.shown(raw)
        val (a, b) = raw.line.map { v -> sight.at(ModelFrame.point(v).let { Vec3(it.x, y, it.z) }) ?: return }
        if (apart(a, b) < 14.dp.toPx()) continue
        val text = measurer.measure(EditNumbers.say(p.type, p.number ?: continue), style, maxLines = 1)
        val pad = 6.dp.toPx()
        val size = Size(text.size.width + 2 * pad, text.size.height + 4.dp.toPx())
        // Along its own line there is mostly a place where nothing else stands.
        val place = SHARES.map { a + (b - a) * it }.map { Rect(it.x - size.width / 2, it.y - size.height / 2, it.x + size.width / 2, it.y + size.height / 2) }.firstOrNull { !taps.taken(it) } ?: continue
        drawLine(Color.Black, a, b, 3.dp.toPx(), alpha = 0.4f)
        drawLine(Palette.Accent, a, b, 1.6.dp.toPx())
        val u = (b - a) / apart(a, b)
        val t = Offset(-u.y, u.x) * 5.dp.toPx()
        for (e in listOf(a, b)) drawLine(Palette.Accent, e - t, e + t, 1.6.dp.toPx())
        drawRoundRect(Palette.Accent, place.topLeft, size, CornerRadius(7.dp.toPx()))
        drawText(text, topLeft = Offset(place.left + pad, place.top + 2.dp.toPx()))
        taps.add(raw.key, place)
    }
}

private val ENDS = setOf("offsetStart", "offsetEnd")
private val GLAZED = setOf("WINDOW", "BALCONY_DOOR")
/** The cut face of a wall: dark, so it stands out from any floor in any light. */
private val CUT = Color(0xFF1C242C)
private val GLASS = Color(0xFFBFE4F7)
private val DOOR = Color(0xFFF3EEE4)
private val PLATE = Color(0xFF10161C)
private val WAS = Color(0xFFF2B25C)
private val BLOCKED = Color(0xFFFF8A80)
private val SHARES = floatArrayOf(0.5f, 0.3f, 0.7f, 0.15f, 0.85f)
/** How near a wall a finger may land: the one in hand is found from farther. */
private val WALL = 16.dp
private val HELD = 24.dp
/** How near an end of the part that is to go a finger may land. */
private val KNOB = 30.dp
/** How far beyond its end a wall is held to make it longer. */
private val OUT = 28.dp
/** An opening is pointed at where a hand would: a metre over the floor. */
private const val OVER_FLOOR = 1.0
