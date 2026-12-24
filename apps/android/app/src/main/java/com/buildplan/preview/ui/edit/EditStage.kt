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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import com.buildplan.preview.edit.EditHandle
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
import kotlin.math.sqrt

/**
 * The handles of the thing in hand between the drawing, which places them for the camera of each frame, and the finger,
 * which takes them where they were last drawn. Kept arrays; nothing is made while the camera moves.
 */
internal class HandleStage {
    private var handles: List<EditHandle> = emptyList()
    var field = HandleField(0)
        private set
    private var at = DoubleArray(0)
    private var way = DoubleArray(0)
    /** The first axis of each handle on the screen, a unit. */
    val wayX = Holder()
    val wayY = Holder()
    /** Handles that go along one line only. */
    var lone = BooleanArray(0)
        private set
    /** How steeply the way of handle [i] goes up, −1 to 1. */
    fun rise(i: Int): Double = way.getOrElse(i * 3 + 1) { 0.0 }

    /** What the house hides: a handle there is faint, and gives way to one in plain sight. */
    var behind: BooleanArray by mutableStateOf(BooleanArray(0))
    /** Grows when the handles have been placed anew with the camera at rest. */
    var rested by mutableIntStateOf(0)

    /** The numbers as they were last drawn. */
    val tags = ArrayList<Tag>()
    /** The camera stands still: the numbers come up on the house. */
    var still by mutableStateOf(false)

    /** The number under a finger. A handle's own middle is the handle's, whatever lies over it. */
    fun tagAt(p: Offset, dp: Float): Tag? {
        val tag = TagRule.under(p, tags, 44f * dp) ?: return null
        if (tag.box.contains(p)) return tag
        val handle = field.under(p, 27f * dp) { false }
        return if (handle >= 0) null else tag
    }

    class Holder { var a = FloatArray(0) }

    fun under(p: Offset, reach: Float): String? {
        val i = field.under(p, reach) { behind.getOrElse(it) { false } }
        return handles.getOrNull(i)?.key
    }

    fun placeOf(key: String): Offset? = index(key).takeIf { it >= 0 && field.seen[it] }?.let { Offset(field.x[it], field.y[it]) }
    /** How far a handle stands aside of its place. */
    fun standOf(key: String): Offset? = index(key).takeIf { it >= 0 && field.seen[it] }?.let { Offset(field.x[it] - field.anchorX[it], field.y[it] - field.anchorY[it]) }
    fun index(key: String): Int = handles.indexOfFirst { it.key == key }

    private fun take(next: List<EditHandle>) {
        if (next === handles) return
        handles = next
        val n = next.size
        field = HandleField(n)
        at = DoubleArray(n * 3)
        way = DoubleArray(n * 3)
        wayX.a = FloatArray(n)
        wayY.a = FloatArray(n)
        lone = BooleanArray(n) { i -> next[i].axes.all { abs(it.way dot next[i].axes[0].way) > 0.999 } }
        for ((i, h) in next.withIndex()) {
            val p = h.point
            at[i * 3] = p.x; at[i * 3 + 1] = p.y; at[i * 3 + 2] = p.z
            val a = h.axes.firstOrNull()?.way ?: Vec3.UP
            way[i * 3] = a.x; way[i * 3 + 1] = a.y; way[i * 3 + 2] = a.z
        }
    }

    /** Place [next] for the camera of this frame. [moved] stands at [movedAt]: the finger has it, or it is on its way back. */
    fun lay(next: List<EditHandle>, projection: SceneProjection, window: Rect, gap: Float, moved: Int, movedAt: Vec3?, stand: Offset, arrow: Float) {
        take(next)
        val f = field
        val n = f.count
        var cx = 0f
        var cy = 0f
        var seen = 0
        for (i in 0 until n) {
            val shifted = if (i == moved) movedAt else null
            val x = shifted?.x ?: at[i * 3]
            val y = shifted?.y ?: at[i * 3 + 1]
            val z = shifted?.z ?: at[i * 3 + 2]
            f.seen[i] = projection.project(x, y, z, { false }) { sx, sy -> f.anchorX[i] = sx; f.anchorY[i] = sy; true }
            if (!f.seen[i]) continue
            cx += f.anchorX[i]; cy += f.anchorY[i]; seen++
            var dx = 0f
            var dy = -1f
            projection.project(x + way[i * 3] * 0.1, y + way[i * 3 + 1] * 0.1, z + way[i * 3 + 2] * 0.1, {}) { sx, sy ->
                val vx = sx - f.anchorX[i]
                val vy = sy - f.anchorY[i]
                val d = sqrt(vx * vx + vy * vy)
                if (d > 0.35f) { dx = vx / d; dy = vy / d }
            }
            wayX.a[i] = dx
            wayY.a[i] = dy
            // An arrow is as long on the screen however far the house is.
            if (handles[i].shape == Gizmo.ARROW) { f.anchorX[i] += dx * arrow; f.anchorY[i] += dy * arrow }
        }
        if (seen == 0) return
        cx /= seen
        cy /= seen
        for (i in 0 until n) {
            if (!f.seen[i]) continue
            val rx = f.anchorX[i] - cx
            val ry = f.anchorY[i] - cy
            when (handles[i].shape) {
                "MOVE" -> { f.outX[i] = 0f; f.outY[i] = 0f }
                "SIDE", "TOP", Gizmo.ARROW -> { val s = if (wayX.a[i] * rx + wayY.a[i] * ry < 0) -1f else 1f; f.outX[i] = wayX.a[i] * s; f.outY[i] = wayY.a[i] * s }
                else -> { val d = sqrt(rx * rx + ry * ry); f.outX[i] = if (d > 0.5f) rx / d else 0f; f.outY[i] = if (d > 0.5f) ry / d else -1f }
            }
        }
        f.spread(gap, window, moved)
        if (moved in 0 until n && f.seen[moved]) {
            f.x[moved] = (f.anchorX[moved] + stand.x).coerceIn(window.left, window.right.coerceAtLeast(window.left))
            f.y[moved] = (f.anchorY[moved] + stand.y).coerceIn(window.top, window.bottom.coerceAtLeast(window.top))
        }
    }
}

/** The outline of the thing in hand, its handles, the change under the finger and its number, over the house. */
@Composable
internal fun EditStage(model: PreviewViewModel, scene: ModelScene, edit: HouseEdit, strength: () -> Float) {
    val session = edit.session
    val stage = edit.stage
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val chosen = session.chosen
    var outline by remember { mutableStateOf<ElementOutline?>(null) }
    val loops = session.sheet?.takeIf { it.target == chosen }?.outline.orEmpty()
    LaunchedEffect(scene, chosen, loops) {
        if (loops.isNotEmpty()) { outline = outlineOf(loops); return@LaunchedEffect }
        // A wall made longer keeps its old lines until the new ones are ready; another thing starts without any.
        if (chosen == null || scene.objectById(chosen) == null && scene.levels.none { it.id == chosen }) { outline = null; return@LaunchedEffect }
        outline = withContext(Dispatchers.Default) { outlineOf(chosen, scene) }
    }
    val rise = remember(chosen) { Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(chosen) { rise.animateTo(1f, motion.enter()) }
    outline?.takeIf { chosen != null }?.let { o ->
        ElementOutlineOverlay(model, o) { strength() * rise.value * if (session.lines != null) 0.35f else 1f }
    }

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

    // What the house hides is asked once the camera has come to rest.
    val handles = session.handles
    val sceneNow by rememberUpdatedState(scene)
    LaunchedEffect(handles, scene, model.viewer) {
        stage.behind = BooleanArray(handles.size)
        stage.still = false
        if (handles.isEmpty()) return@LaunchedEffect
        val points = handles.map { it.point }
        while (true) {
            // Looked at now and then while the camera moves, not in each of its frames.
            var eye = model.outlineEye()
            do { val before = eye; delay(REST_MS); eye = model.outlineEye() } while (eye != before)
            stage.still = true
            val shown = model.viewer.visibleObjectIds(sceneNow).mapNotNull { sceneNow.objectById(it) }.filter { it.hasGeometry && it.kind != "room" }
            stage.behind = withContext(Dispatchers.Default) { HandleSight.behind(eye, points, shown) }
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
    val numbers = remember(session.sheet, session.local, measurer) { HouseNumbers(measurer, session) }
    val tagStyle = MaterialTheme.typography.labelLarge.copy(color = Color.White)
    val small = MaterialTheme.typography.labelMedium.copy(color = Color.White.copy(alpha = 0.82f))
    val path = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        session.pulse
        val alpha = strength().coerceIn(0f, 1f)
        if (alpha <= 0.01f) return@Canvas
        val projection = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
        session.lines?.let { drawLines(it, projection, path, alpha, session.blocked) }
        (session.page as? EditPage.Place)?.start?.let { drawStart(it, projection, alpha) }

        val hold = session.hold
        val pull = hold ?: session.settling ?: session.refused
        val moved = pull?.let { stage.index(it.handle.key) } ?: -1
        val share = if (hold != null || session.settling != null) 1f else back.value
        val at = if (pull == null || share == 0f) null else if (share == 1f) pull.point else pull.handle.point + (pull.point - pull.handle.point) * share.toDouble()
        val free = model.statisticsInsets
        val edge = 26.dp.toPx()
        val window = Rect(free.left + edge, free.top + edge, (size.width - free.right - edge).coerceAtLeast(free.left + edge + 1), (size.height - free.bottom - edge).coerceAtLeast(free.top + edge + 1))
        // The first frame of a new sheet finds the handle by its key only after the handles are laid.
        stage.lay(session.handles, projection, window, Sizes.touch.toPx(), moved, at, pull?.stand ?: Offset.Zero, ARROW.toPx())
        val f = stage.field
        if (hold != null) drawAlignment(hold, session.sheet, projection, alpha)
        stage.tags.clear()
        // The tapes lie under the handles, their numbers and the handles' own over them.
        numbers.run { drawTapes(stage, projection, window, tagStyle, hold ?: session.settling, if (hold != null || session.settling != null) alpha else alpha * tagsIn.value) }
        for (i in 0 until f.count) {
            if (!f.seen[i] || i == moved) continue
            val hidden = stage.behind.getOrElse(i) { false }
            drawHandle(session.handles[i].shape, stage, i, if (hold != null) 0.28f * alpha else if (hidden) 0.34f * alpha else alpha, false)
        }
        if (moved in 0 until f.count && f.seen[moved]) drawHandle(session.handles[moved].shape, stage, moved, alpha, true)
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
        val p = hold.point
        // The engine's own line where it gives one; else the plain level or plumb through the handle.
        val line = hold.ways[i].magnets[place.snap].guide?.line?.takeIf { it.size == 2 }
        projection.project(line?.get(0)?.let(ModelFrame::point) ?: (p - along * ALIGNED_M), {}) { ax, ay -> projection.project(line?.get(1)?.let(ModelFrame::point) ?: (p + along * ALIGNED_M), {}) { bx, by ->
            drawLine(INK, Offset(ax, ay), Offset(bx, by), 2.6.dp.toPx(), alpha = 0.4f * alpha)
            drawLine(MINT, Offset(ax, ay), Offset(bx, by), 1.dp.toPx(), alpha = 0.95f * alpha)
        } }
    }
}

private fun DrawScope.drawHandle(shape: String, stage: HandleStage, i: Int, alpha: Float, held: Boolean) {
    val f = stage.field
    val at = Offset(f.x[i], f.y[i])
    val anchor = Offset(f.anchorX[i], f.anchorY[i])
    val paint = if (held) MINT else Color.White
    if (shape != Gizmo.ARROW && apart(at, anchor) > 3.dp.toPx()) {
        drawLine(INK, anchor, at, 3.dp.toPx(), StrokeCap.Round, alpha = 0.7f * alpha)
        drawLine(paint, anchor, at, 1.4.dp.toPx(), StrokeCap.Round, alpha = 0.9f * alpha)
        drawCircle(INK, 3.4.dp.toPx(), anchor, 0.7f * alpha)
        drawCircle(paint, 2.dp.toPx(), anchor, alpha)
    }
    val w = Offset(stage.wayX.a[i], stage.wayY.a[i])
    when (shape) {
        Gizmo.ARROW -> {
            // Its own colour for each way, as builders of worlds know it: the shaft from the middle, the head to take hold of.
            val ink = if (held) MINT else if (abs(stage.rise(i)) > 0.7) UPWARD else LEVEL
            val foot = at - w * (ARROW.toPx() - 17.dp.toPx())
            drawLine(INK, foot, at, 6.dp.toPx(), StrokeCap.Round, alpha = 0.85f * alpha)
            drawLine(ink, foot, at, 3.4.dp.toPx(), StrokeCap.Round, alpha = alpha)
            val tip = at + w * 11.dp.toPx()
            val side = Offset(-w.y, w.x) * 7.5.dp.toPx()
            val head = Path().apply { moveTo(tip.x, tip.y); lineTo(at.x + side.x, at.y + side.y); lineTo(at.x - side.x, at.y - side.y); close() }
            drawPath(head, INK, 0.85f * alpha, Stroke(3.dp.toPx(), join = StrokeJoin.Round))
            drawPath(head, ink, alpha)
        }
        "MOVE" -> {
            drawCircle(INK, 15.5.dp.toPx(), at, 0.9f * alpha)
            drawCircle(paint, 13.dp.toPx(), at, alpha)
            val r = 8.2.dp.toPx()
            // Four ways, or the one it has: an inner wall goes to and fro.
            val lone = stage.lone[i]
            for (k in 0..if (lone) 1 else 3) {
                val d = if (lone) w * (if (k == 0) 1f else -1f) else when (k) { 0 -> Offset(1f, 0f); 1 -> Offset(-1f, 0f); 2 -> Offset(0f, 1f); else -> Offset(0f, -1f) }
                drawLine(INK, at + d * 1.5.dp.toPx(), at + d * r, 1.9.dp.toPx(), StrokeCap.Round, alpha = alpha)
                chevron(at + d * r, d, 2.8.dp.toPx(), 1.9.dp.toPx(), INK, alpha)
            }
        }
        "CORNER" -> {
            drawCircle(INK, 10.5.dp.toPx(), at, 0.9f * alpha)
            drawCircle(paint, 8.dp.toPx(), at, alpha)
        }
        else -> {
            // The fence's own bar across the way it goes, with the two ways marked.
            val half = Offset(-w.y, w.x) * 13.dp.toPx()
            drawLine(INK, at - half, at + half, 11.dp.toPx(), StrokeCap.Round, alpha = 0.92f * alpha)
            drawLine(paint, at - half, at + half, 7.dp.toPx(), StrokeCap.Round, alpha = alpha)
            val out = w * 11.5.dp.toPx()
            chevron(at + out, w, 4.4.dp.toPx(), 4.6.dp.toPx(), INK, 0.8f * alpha)
            chevron(at - out, w * -1f, 4.4.dp.toPx(), 4.6.dp.toPx(), INK, 0.8f * alpha)
            chevron(at + out, w, 4.4.dp.toPx(), 2.1.dp.toPx(), paint, alpha)
            chevron(at - out, w * -1f, 4.4.dp.toPx(), 2.1.dp.toPx(), paint, alpha)
        }
    }
}

/** An arrow's head at [tip] pointing [way]. */
private fun DrawScope.chevron(tip: Offset, way: Offset, size: Float, width: Float, color: Color, alpha: Float) {
    val across = Offset(-way.y, way.x)
    drawLine(color, tip, tip - way * size + across * size, width, StrokeCap.Round, alpha = alpha)
    drawLine(color, tip, tip - way * size - across * size, width, StrokeCap.Round, alpha = alpha)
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
private class HouseNumbers(private val measurer: TextMeasurer, private val session: EditSession) {
    private val sheet = session.sheet
    private val tapes = sheet?.params.orEmpty().filter { TagRule.isDistance(it.key) }.mapNotNull(Tape::of)
    private val ways = session.gizmo.associateWith { h -> TagRule.ways(h, session.waysOf(h), tapes.isNotEmpty()) }
    private val centre: Vec3? = session.gizmo.takeIf { it.isNotEmpty() }?.let { all -> all.map { it.point }.reduce(Vec3::plus) * (1.0 / all.size) }
    private val texts = HashMap<String, TextLayoutResult>()

    private fun text(words: String, style: TextStyle): TextLayoutResult {
        if (texts.size > 80) texts.clear()
        return texts.getOrPut(words) { measurer.measure(words, style, maxLines = 1, softWrap = false) }
    }

    private fun DrawScope.boxOf(t: TextLayoutResult) = Size(t.size.width + 16.dp.toPx(), t.size.height + 7.dp.toPx())

    /** Nothing lies on another number nor on a handle. */
    private fun DrawScope.taken(stage: HandleStage, box: Rect): Boolean {
        for (t in stage.tags) if (t.box.inflate(3.dp.toPx()).overlaps(box)) return true
        val near = box.inflate(15.dp.toPx())
        for (i in 0 until stage.field.count) if (stage.field.seen[i] && near.contains(Offset(stage.field.x[i], stage.field.y[i]))) return true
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
                else tape.moved(pull.point - pull.handle.point, centre, pull.handle.point.takeIf { pull.handle.shape != "MOVE" && pull.handle.shape != Gizmo.ARROW })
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
        val f = stage.field
        val clear = 19.dp.toPx()
        for ((h, own) in ways) {
            val i = stage.index(h.key)
            if (i !in 0 until f.count || !f.seen[i] || h.key == riding) continue
            // What the house hides says nothing: its number would hang on the wall before it.
            if (stage.behind.getOrElse(i) { false }) continue
            for (w in own) {
                val words = text(session.reading(w.param, session.now(w.param)).said, style)
                val box = TagRule.place(Offset(f.x[i], f.y[i]), Offset(f.outX[i], f.outY[i]), boxOf(words), clear, window) { taken(stage, it) } ?: continue
                tag(box, words, alpha)
                stage.tags += Tag(box, w.param, h.key)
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
    // An arrow says what the whole says.
    for (h in session.handles.filter { it.shape != Gizmo.ARROW }) for ((k, a) in session.waysOf(h).withIndex()) key(h.key, a.param) {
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

private val MINT = Color(0xff83ffe0)
private val INK = Color(0xff122935)
private val WARN = Color(0xffffb59f)
private val LEVEL = Color(0xffff7a66)
private val UPWARD = Color(0xff6fb2ff)

/** How far from the middle of a thing its arrows' heads are. */
private val ARROW = 54.dp

/** The camera has come to rest when it has not moved for this long. */
private const val REST_MS = 90L

/** How long the last number waits to be touched. */
private const val RIDE_MS = 3_200L

/** Half the length of an alignment line. */
private const val ALIGNED_M = 7.0
