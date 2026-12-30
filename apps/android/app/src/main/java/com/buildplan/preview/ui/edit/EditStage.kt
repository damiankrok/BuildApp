package com.buildplan.preview.ui.edit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.ui.ElementOutline
import com.buildplan.preview.ui.ElementOutlineOverlay
import com.buildplan.preview.ui.LocalMotionPolicy
import com.buildplan.preview.ui.Measure
import com.buildplan.preview.ui.PreviewViewModel
import com.buildplan.preview.ui.Sizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** The outline of the thing in hand, its gizmo, the change under the finger and its number, over the house. */
@Composable
internal fun EditStage(model: PreviewViewModel, scene: ModelScene, edit: HouseEdit, strength: () -> Float) {
    val session = edit.session
    val stage = edit.stage
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val chosen = session.chosen
    var outline by remember { mutableStateOf<ElementOutline?>(null) }
    val told = session.sheet?.takeIf { it.target == chosen }
    val loops = told?.outline.orEmpty()
    // 1436: what is painted is a surface and not the thing that was touched: until the engine has said which, there is no line.
    val asking = session.painting && told == null
    LaunchedEffect(scene, chosen, loops, asking) {
        if (loops.isNotEmpty()) { outline = outlineOf(loops); return@LaunchedEffect }
        if (asking) { outline = null; return@LaunchedEffect }
        // A wall made longer keeps its old lines until the new ones are ready; another thing starts without any.
        if (chosen == null || scene.objectById(chosen) == null && scene.levels.none { it.id == chosen }) { outline = null; return@LaunchedEffect }
        outline = withContext(Dispatchers.Default) { outlineOf(chosen, scene) }
    }
    val rise = remember(chosen) { Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(chosen) { rise.animateTo(1f, motion.enter()) }
    outline?.takeIf { chosen != null }?.let { o ->
        ElementOutlineOverlay(model, o, { if (loops.isEmpty()) chosen?.let(model::seenIn) else null }) { strength() * rise.value * if (loops.isNotEmpty() && session.live?.let { it.made.isNotEmpty() || it.moved.isNotEmpty() } == true) 0f else if (session.lines != null) 0.35f else 1f }
    }

    // The gizmo comes out of the thing it belongs to, a touch past its size and back.
    val spread = remember(chosen, session.handles.isEmpty()) { Animatable(if (motion.reduced) 1f else 0.35f) }
    LaunchedEffect(spread) { spread.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 520f)) }

    val back = remember { Animatable(0f) }
    val haptics = LocalHapticFeedback.current
    val speak = com.buildplan.preview.ui.LocalTouchSound.current
    val refused = session.refused
    LaunchedEffect(refused) {
        refused ?: return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        speak(com.buildplan.preview.ui.Touch.REFUSED)
        if (motion.reduced) back.snapTo(0f) else { back.snapTo(1f); back.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)) }
        session.returned()
    }

    // The numbers come up once the camera has come to rest.
    val handles = session.handles
    LaunchedEffect(handles, scene) {
        stage.still = false
        if (handles.isEmpty()) return@LaunchedEffect
        while (true) {
            // Looked at now and then while the camera moves, not in each of its frames.
            var eye = model.outlineEye()
            do { val before = eye; delay(REST_MS); eye = model.outlineEye() } while (eye != before)
            stage.still = true
            stage.rested++
            snapshotFlow { model.outlineEye() }.first { it != eye }
            stage.still = false
        }
    }

    val kind = session.sheet?.kind
    val labels = (handles.flatMap { it.axes }.map { it.param } + listOf("length", "width")).distinct().associateWith { paramWord(it, kind) }
    val guides = EditWords.guides.mapValues { stringResource(it.value) }
    // The last number stays where the finger left it for a moment, to be touched and typed.
    val riding = session.riding
    LaunchedEffect(riding) { riding?.let { delay(RIDE_MS); session.rodeOut(it) } }
    for (t in session.caught.mapNotNull { it.target }.filter { it != chosen }.distinct().take(2)) key(t) { GuideOutline(model, scene, t, strength) }
    val tagsIn = animateFloatAsState(if (stage.still && session.hold == null && session.page == EditPage.Sheet) 1f else 0f, if (stage.still) motion.enter() else motion.quickExit(), label = "tags")
    val least = stringResource(R.string.house_edit_least)
    val most = stringResource(R.string.house_edit_most)
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val number = remember(measurer, labels, guides, least, most) { LiveNumber(measurer, labels, guides, least, most) }
    val numbers = remember(session.sheet, session.local, session.mode, labels, measurer) { HouseNumbers(measurer, session, labels) }
    val tagStyle = MaterialTheme.typography.labelLarge.copy(color = Color.White)
    val small = MaterialTheme.typography.labelMedium.copy(color = Color.White.copy(alpha = 0.82f))
    val path = remember { Path() }
    val paint = remember { GizmoPaint() }
    Canvas(Modifier.fillMaxSize()) {
        session.pulse
        val alpha = strength().coerceIn(0f, 1f)
        if (alpha <= 0.01f) return@Canvas
        val projection = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
        session.lines?.let { drawLines(it, projection, path, alpha, session.blocked) }
        (session.page as? EditPage.Place)?.start?.let { drawStart(it, projection, alpha) }

        val hold = session.hold
        val pull = hold ?: session.settling ?: session.refused
        val share = if (hold != null || session.settling != null) 1.0 else back.value.toDouble()
        val shift = if (pull == null) Vec3.ZERO else (pull.point - pull.from) * share
        val free = model.statisticsInsets
        val edge = 26.dp.toPx()
        val window = Rect(free.left + edge, free.top + edge, (size.width - free.right - edge).coerceAtLeast(free.left + edge + 1), (size.height - free.bottom - edge).coerceAtLeast(free.top + edge + 1))
        model.flowPulse
        stage.lay(session.grips, if (pull == null) session.middle?.plus(model.drift(chosen)) else session.middle, projection, window, pull?.takeIf { share > 0 }, shift, 1.dp.toPx() * spread.value)
        if (hold != null) drawAlignment(hold, session.sheet, projection, alpha)
        stage.tags.clear()
        // The tapes lie under the gizmo, the numbers over it.
        numbers.run { drawTapes(stage, projection, window, tagStyle, hold ?: session.settling, if (hold != null || session.settling != null) alpha else alpha * tagsIn.value) }
        val eye = model.outlineEye()
        paint.run { gizmo(stage, projection, eye, hold ?: session.settling, shift, alpha * ((spread.value - 0.35f) / 0.4f).coerceIn(0f, 1f)) }
        numbers.run { drawTags(stage, window, tagStyle, riding = session.riding?.handle?.key, alpha = alpha * tagsIn.value) }
        (hold ?: session.riding)?.let { with(number) { drawNumber(it, session.finger, hold != null && session.blocked, small, window, stage) } }
    }

    if (model.touchExploration) SpokenHandles(session, stage)
}

/** The line round a side of the house, seen from outside it. */
internal fun outlineOf(loops: List<List<BundleVec3>>): ElementOutline {
    val lines = ArrayList<Float>()
    val normals = ArrayList<Float>()
    for (loop in loops) {
        val p = loop.map(ModelFrame::point)
        // Newell's sum: whichever way the loop bends it is the way it faces.
        var n = Vec3(0.0, 0.0, 0.0)
        for (i in p.indices) n += p[i] cross p[(i + 1) % p.size]
        n = n.normalized()
        for (i in p.indices) {
            val q = p[(i + 1) % p.size]
            for (v in listOf(p[i], q)) { lines += v.x.toFloat(); lines += v.y.toFloat(); lines += v.z.toFloat() }
            repeat(2) { normals += n.x.toFloat(); normals += n.y.toFloat(); normals += n.z.toFloat() }
        }
    }
    return ElementOutline(lines.toFloatArray(), normals.toFloatArray())
}

/** The lines round an element, or round a whole storey, which has no shape of its own. */
private fun outlineOf(id: String, scene: ModelScene): ElementOutline? {
    scene.objectById(id)?.let { return if (it.hasGeometry) ElementOutline.of(it) else null }
    val box = scene.objects.filter { it.levelId == id && it.hasGeometry && it.kind == "wall" }.map { it.bounds }.reduceOrNull(Bounds::union) ?: return null
    val c = box.corners()
    val sides = listOf(Vec3(0.0, 0.0, -1.0), Vec3(1.0, 0.0, 0.0), Vec3(0.0, 0.0, 1.0), Vec3(-1.0, 0.0, 0.0))
    val edges = ArrayList<Pair<Pair<Vec3, Vec3>, Pair<Vec3, Vec3>>>()
    for (i in 0..3) {
        edges += (c[i] to c[(i + 1) % 4]) to (sides[i] to Vec3(0.0, -1.0, 0.0))
        edges += (c[i + 4] to c[(i + 1) % 4 + 4]) to (sides[i] to Vec3.UP)
        edges += (c[i] to c[i + 4]) to (sides[i] to sides[(i + 3) % 4])
    }
    fun flat(p: Pair<Vec3, Vec3>) = floatArrayOf(p.first.x.toFloat(), p.first.y.toFloat(), p.first.z.toFloat(), p.second.x.toFloat(), p.second.y.toFloat(), p.second.z.toFloat())
    return ElementOutline(edges.flatMap { flat(it.first).asList() }.toFloatArray(), edges.flatMap { flat(it.second).asList() }.toFloatArray())
}

private fun DrawScope.drawLines(lines: PreviewLines, projection: SceneProjection, path: Path, alpha: Float, blocked: Boolean) {
    path.rewind()
    val p = lines.at
    var k = 0
    while (k + 5 < p.size) {
        projection.project(p[k].toDouble(), p[k + 1].toDouble(), p[k + 2].toDouble(), {}) { ax, ay ->
            projection.project(p[k + 3].toDouble(), p[k + 4].toDouble(), p[k + 5].toDouble(), {}) { bx, by -> path.moveTo(ax, ay); path.lineTo(bx, by) }
        }
        k += 6
    }
    val dim = if (blocked) 0.4f else 1f
    drawPath(path, INK, alpha = alpha * 0.55f * dim, style = Stroke(3.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, if (blocked) WARN else MINT, alpha = alpha * dim, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawStart(at: Vec3, projection: SceneProjection, alpha: Float) {
    projection.project(at, {}) { x, y ->
        drawCircle(INK, 12.dp.toPx(), Offset(x, y), alpha * 0.8f)
        drawCircle(MINT, 9.dp.toPx(), Offset(x, y), alpha, Stroke(2.dp.toPx()))
        drawCircle(MINT, 3.5.dp.toPx(), Offset(x, y), alpha)
    }
}

/** The thin line a handle has fallen level with. */
private fun DrawScope.drawAlignment(hold: HandleHold, sheet: EditSheet?, projection: SceneProjection, alpha: Float) {
    for ((i, place) in hold.places.withIndex()) {
        if (place.snap < 0) continue
        val axis = hold.ways[i].way
        val along = if (abs(axis.y) < 0.5) Vec3.UP
            else (hold.ways.firstOrNull { abs(it.way.y) < 0.5 }?.way ?: sheet?.handles?.firstNotNullOfOrNull { h -> h.axes.firstOrNull { abs(it.way.y) < 0.5 }?.way }) ?: Vec3(1.0, 0.0, 0.0)
        val p = hold.edge
        // The engine's own line where it gives one; else the plain level or plumb through the handle.
        val line = hold.ways[i].magnets[place.snap].guide?.line?.takeIf { it.size == 2 }
        projection.project(line?.get(0)?.let(ModelFrame::point) ?: (p - along * ALIGNED_M), {}) { ax, ay -> projection.project(line?.get(1)?.let(ModelFrame::point) ?: (p + along * ALIGNED_M), {}) { bx, by ->
            drawLine(INK, Offset(ax, ay), Offset(bx, by), 2.6.dp.toPx(), alpha = 0.4f * alpha)
            drawLine(MINT, Offset(ax, ay), Offset(bx, by), 1.dp.toPx(), alpha = 0.95f * alpha)
        } }
    }
}

/** The number beside the finger. Its words are laid out when they change, not when it moves. */
private class LiveNumber(
    private val measurer: TextMeasurer, private val labels: Map<String, String>, private val guides: Map<String, String>,
    private val least: String, private val most: String,
) {
    private var said: List<AxisPlace>? = null
    private var figures: List<Pair<TextLayoutResult, TextLayoutResult?>> = emptyList()

    fun DrawScope.drawNumber(hold: HandleHold, finger: Offset, blocked: Boolean, small: TextStyle, window: Rect, stage: HandleStage) {
        if (said !== hold.places) {
            said = hold.places
            val axes = hold.ways
            figures = axes.mapIndexed { i, a ->
                val p = hold.places[i]
                val edge = when (p.limit) { 1 -> most; -1 -> least; else -> null }
                val r = hold.read.getOrNull(i) ?: return
                val line = p.snap.takeIf { it >= 0 }?.let { a.magnets[it].guide }?.let { guides[it.code] }
                val under = listOfNotNull(if (axes.size > 1) labels[r.param] else null, edge, line).joinToString(", ")
                measurer.measure(r.said, Measure.inline.copy(color = Color.White, fontSize = Measure.inline.fontSize * 1.1f), maxLines = 1, softWrap = false) to
                    under.takeIf { it.isNotEmpty() }?.let { measurer.measure(it, small, maxLines = 1, softWrap = false) }
            }
        }
        val pad = 12.dp.toPx()
        val gap = 16.dp.toPx()
        var w = pad * 2 - gap
        var h = 0f
        for ((a, b) in figures) { w += maxOf(a.size.width, b?.size?.width ?: 0) + gap; h = maxOf(h, a.size.height + (b?.size?.height ?: 0).toFloat()) }
        h += 10.dp.toPx()
        val at = NumberPlace.of(finger, w, h, 46.dp.toPx(), hold.way, window)
        drawRoundRect(INK, at, Size(w, h), CornerRadius(minOf(h / 2, 17.dp.toPx())), alpha = 0.94f)
        drawRoundRect(if (blocked || hold.places.any { it.limit != 0 }) WARN else MINT, at, Size(w, h), CornerRadius(minOf(h / 2, 17.dp.toPx())), style = Stroke(1.4.dp.toPx()))
        var x = at.x + pad
        var k = 0
        for ((a, b) in figures) {
            val wide = maxOf(a.size.width, b?.size?.width ?: 0)
            stage.tags += Tag(Rect(x - gap / 2, at.y, x + wide + gap / 2, at.y + h), hold.ways[k++].param, hold.handle.key)
            val top = at.y + (h - a.size.height - (b?.size?.height ?: 0)) / 2
            drawText(a, topLeft = Offset(x + (wide - a.size.width) / 2f, top))
            b?.let { drawText(it, topLeft = Offset(x + (wide - it.size.width) / 2f, top + a.size.height)) }
            x += wide + gap
        }
    }
}

/** The numbers that stand on the house while nothing is pulled: beside each handle, and on the tapes to the walls about it. */
private class HouseNumbers(private val measurer: TextMeasurer, private val session: EditSession, private val labels: Map<String, String>) {
    private val sheet = session.sheet
    private val tapes = sheet?.params.orEmpty().filter { TagRule.isDistance(it.key) }.mapNotNull(Tape::of)
    private val ways = session.gizmo.associateWith { g -> TagRule.ways(g.kind, session.waysOf(g.handle), tapes.isNotEmpty()) }
    private val centre: Vec3? = session.middle
    private val texts = HashMap<String, TextLayoutResult>()

    private companion object { const val NAMED_MOST = 4 }

    private fun text(words: String, style: TextStyle): TextLayoutResult {
        if (texts.size > 80) texts.clear()
        return texts.getOrPut(words) { measurer.measure(words, style, maxLines = 1, softWrap = false) }
    }

    private fun DrawScope.boxOf(t: TextLayoutResult) = Size(t.size.width + 16.dp.toPx(), t.size.height + 7.dp.toPx())

    /** Nothing lies on another number nor on a handle. */
    private fun DrawScope.taken(stage: HandleStage, box: Rect): Boolean {
        for (t in stage.tags) if (t.box.inflate(3.dp.toPx()).overlaps(box)) return true
        val near = box.inflate(11.dp.toPx())
        for (a in stage.arms) if (a.seen && near.contains(a.tipAt)) return true
        return false
    }

    private fun DrawScope.tag(box: Rect, text: TextLayoutResult, alpha: Float) {
        val round = CornerRadius(box.height / 2)
        drawRoundRect(INK, box.topLeft, box.size, round, alpha = 0.86f * alpha)
        drawRoundRect(Color.White, box.topLeft, box.size, round, alpha = 0.3f * alpha, style = Stroke(1.dp.toPx()))
        drawText(text, topLeft = Offset(box.left + (box.width - text.size.width) / 2, box.top + (box.height - text.size.height) / 2), alpha = alpha)
    }

    fun DrawScope.drawTapes(stage: HandleStage, projection: SceneProjection, window: Rect, style: TextStyle, pull: HandleHold?, alpha: Float) {
        if (alpha <= 0.01f || centre == null) return
        for (tape in tapes) {
            val (t, value) = if (pull == null) tape to session.now(tape.param)
                else tape.moved(pull.point - pull.from, centre, pull.handle.point.takeIf { session.mode != GizmoMode.MOVE })
            if (t.length < 0.02) continue
            projection.project(t.from, {}) { ax, ay -> projection.project(t.to, {}) { bx, by ->
                val a = Offset(ax, ay)
                val b = Offset(bx, by)
                val long = apart(a, b)
                if (long > 14.dp.toPx()) {
                    val w = (b - a) / long
                    val tick = Offset(-w.y, w.x) * 6.dp.toPx()
                    // A tape between two short stops, dark under light so it is read over any wall.
                    for (pass in 0..1) {
                        val c = if (pass == 0) INK else Color.White
                        val wide = (if (pass == 0) 3.6f else 1.5f).dp.toPx()
                        val strong = if (pass == 0) 0.6f * alpha else alpha
                        drawLine(c, a, b, wide, StrokeCap.Round, alpha = strong)
                        drawLine(c, a - tick, a + tick, wide, StrokeCap.Round, alpha = strong)
                        drawLine(c, b - tick, b + tick, wide, StrokeCap.Round, alpha = strong)
                    }
                    val words = text(EditNumbers.say("LENGTH", value.coerceAtLeast(0.0)), style)
                    TagRule.onTape(a, b, boxOf(words), window) { taken(stage, it) }?.let { box ->
                        tag(box, words, alpha)
                        if (pull == null) stage.tags += Tag(box, tape.param, null)
                    }
                }
            } }
        }
    }

    fun DrawScope.drawTags(stage: HandleStage, window: Rect, style: TextStyle, riding: String?, alpha: Float) {
        if (alpha <= 0.01f) return
        val clear = 19.dp.toPx()
        for ((g, own) in ways) {
            val a = stage.arm(g.handle.key)?.takeIf { it.seen } ?: continue
            if (g.handle.key == riding) continue
            for (w in own) {
                val said = session.reading(w.param, session.now(w.param)).said
                // A few arms say in words what they do; where there is no room for that, the number by itself.
                val named = labels[w.param]?.takeIf { ways.size <= NAMED_MOST }?.let { text("$it $said", style) }
                fun DrawScope.placed(t: TextLayoutResult) = TagRule.place(a.tipAt, a.out, boxOf(t), clear, window) { taken(stage, it) }?.let { it to t }
                val (box, words) = named?.let { placed(it) } ?: placed(text(said, style)) ?: continue
                tag(box, words, alpha)
                stage.tags += Tag(box, w.param, g.handle.key)
            }
        }
    }
}

/** What a handle has fallen in line with, picked out quietly. */
@Composable
private fun GuideOutline(model: PreviewViewModel, scene: ModelScene, id: String, strength: () -> Float) {
    var outline by remember(scene, id) { mutableStateOf<ElementOutline?>(null) }
    LaunchedEffect(scene, id) { outline = withContext(Dispatchers.Default) { outlineOf(scene.objectById(id)?.let { EditPick.meant(it, scene).id } ?: id, scene) } }
    outline?.let { ElementOutlineOverlay(model, it) { strength() * 0.5f } }
}

/** The handles for whoever hears them: each a thing to adjust, where it stands. */
@Composable
private fun SpokenHandles(session: EditSession, stage: HandleStage) {
    val density = LocalDensity.current
    val less = stringResource(R.string.house_edit_less)
    val more = stringResource(R.string.house_edit_greater)
    val type = stringResource(R.string.house_edit_type)
    stage.rested
    // The arms say what the ball in the middle says.
    for (h in session.grips.filter { it.kind != Grip.Kind.FREE }.map { it.handle }) for ((k, a) in session.waysOf(h).withIndex()) key(h.key, a.param) {
        val value = session.now(a.param)
        val read = session.reading(a.param, value)
        val name = paramWord(read.param, session.sheet?.kind)
        val spoken = read.said
        val range = a.axis.min.toFloat()..a.axis.max.toFloat().coerceAtLeast(a.axis.min.toFloat() + 1e-3f)
        val touch = Sizes.touch
        Box(
            Modifier.offset {
                val at = stage.placeOf(h.key) ?: Offset(-10_000f, 0f)
                val half = with(density) { touch.toPx() / 2 }
                IntOffset((at.x - half).roundToInt(), (at.y - half + k * half).roundToInt())
            }.size(touch).semantics {
                contentDescription = name
                stateDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat().coerceIn(range), range)
                setProgress { asked -> if (asked == value.toFloat()) false else { session.nudge(h.key, a.param, asked > value); true } }
                customActions = listOf(
                    CustomAccessibilityAction(less.format(name)) { session.nudge(h.key, a.param, false); true },
                    CustomAccessibilityAction(more.format(name)) { session.nudge(h.key, a.param, true); true },
                    CustomAccessibilityAction(type) { session.type(a.param, h.key); true },
                )
            },
        )
    }
}

private val INK get() = GizmoPaint.INK
private val MINT get() = GizmoPaint.MINT
private val WARN = Color(0xffffb59f)

/** The camera has come to rest when it has not moved for this long. */
private const val REST_MS = 90L

/** How long the last number waits to be touched. */
private const val RIDE_MS = 3_200L

/** Half the length of an alignment line. */
private const val ALIGNED_M = 7.0
