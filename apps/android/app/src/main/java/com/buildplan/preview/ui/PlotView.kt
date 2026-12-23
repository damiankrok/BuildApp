package com.buildplan.preview.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.FenceLine
import com.buildplan.preview.presentation.FenceWays
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotOpening
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max

/** Projected world-space fence. Changing a handle never rebuilds the scene. */
internal class FencePreview(val plot: Plot, val origin: Vec3, val ways: FenceWays? = null) {
    val rail = Vec3.UP * 1.29
    /** Half as high: the openings and the dot of a new corner. */
    private val waist = Vec3.UP * 0.7

    private fun middle(side: Int) = if (plot.round) plot.oval(side * PI / 2, FenceLine.RIM) else (plot.corner(side) + plot.corner(side + 1)) * 0.5

    /** Which way is out of the plot at a handle, level. */
    fun out(h: PlotHandle): Vec3 = when (h.kind) {
        PlotHandle.Kind.CORNER -> (plot.away(h.index - 1).let { a -> a + plot.away(h.index) }).let { if (it.length < 0.05) plot.along(h.index) * -1.0 else it.normalized() }
        PlotHandle.Kind.SIDE, PlotHandle.Kind.ADD -> plot.away(h.index)
        PlotHandle.Kind.GATE -> ways?.gate?.out ?: Vec3.ZERO
        PlotHandle.Kind.WICKET -> ways?.wicket?.out ?: Vec3.ZERO
    }

    fun anchor(h: PlotHandle): Vec3 = origin + when (h.kind) {
        PlotHandle.Kind.CORNER -> plot.corner(h.index) + rail
        PlotHandle.Kind.SIDE -> middle(h.index) + rail
        PlotHandle.Kind.ADD -> middle(h.index) + waist
        PlotHandle.Kind.GATE -> ways?.gate.let { if (it == null) Vec3.ZERO else (it.a + it.b) * 0.5 + waist }
        PlotHandle.Kind.WICKET -> ways?.wicket.let { if (it == null) Vec3.ZERO else (it.a + it.b) * 0.5 + waist }
    }

    val posts = buildList {
        if (plot.round) {
            val n = ceil(PI*max(plot.width,plot.depth)/2.45).toInt().coerceIn(24,128)
            for (i in 0 until n) add(origin + plot.oval(2*PI*i/n, FenceLine.RIM))
        } else {
            for (i in plot.corners.indices) {
                val a = plot.corner(i)
                val delta = plot.corner(i + 1) - a
                val count = ceil(delta.length/2.45).toInt().coerceAtLeast(1)
                for (j in 0 until count) add(origin+a+delta*(j.toDouble()/count))
            }
        }
    }

    /** The middle of the piece of fence under [p]. */
    fun touching(p: Offset, projection: SceneProjection, tolerance: Float): Vec3? {
        for (dy in listOf(Vec3.ZERO, rail)) for (i in posts.indices) {
            val a = projection.screen(posts[i]+dy) ?: continue
            val b = projection.screen(posts[(i+1)%posts.size]+dy) ?: continue
            if (toSegment(p, a, b) <= tolerance) return (posts[i]+posts[(i+1)%posts.size])*0.5+dy
        }
        return null
    }

    /** The side touched at [p] and the metres along it, for a new corner. Null away from the fence. */
    fun touched(p: Offset, projection: SceneProjection, tolerance: Float): PlotOpening? {
        if (plot.round) {
            touching(p, projection, tolerance) ?: return null
            val hit = (projection.onPlane(p.x, p.y, origin.y+rail.y*0.5) ?: return null) - origin
            // The oval is about to become the rectangle round it: the side the touch lies nearest to.
            val box = Plot(com.buildplan.preview.presentation.PlotShape.CUSTOM, plot.west, plot.east, plot.rear, plot.front)
            val side = box.corners.indices.minBy { FenceLine.apart(hit.copy(y = 0.0), box.corner(it), box.corner(it + 1)) }
            return PlotOpening(side, ((hit - box.corner(side)) dot box.along(side)).coerceIn(0.0, box.length(side)))
        }
        var best: PlotOpening? = null
        var gap = tolerance
        for (side in plot.corners.indices) for (dy in listOf(Vec3.ZERO, rail * 0.5, rail)) {
            val a = projection.screen(origin + plot.corner(side) + dy) ?: continue
            val b = projection.screen(origin + plot.corner(side + 1) + dy) ?: continue
            val d = toSegment(p, a, b)
            if (d >= gap) continue
            val hit = (projection.onPlane(p.x, p.y, origin.y+dy.y) ?: continue) - origin
            gap = d
            best = PlotOpening(side, ((hit - plot.corner(side)) dot plot.along(side)).coerceIn(0.0, plot.length(side)))
        }
        return best
    }

    private fun toSegment(p: Offset, a: Offset, b: Offset): Float {
        val v = b-a
        val w = p-a
        val t = ((v.x*w.x+v.y*w.y)/v.getDistanceSquared().coerceAtLeast(1f)).coerceIn(0f,1f)
        return (w-v*t).getDistance()
    }

    /** What the fingers can take hold of, on the screen as it is now. */
    fun spots(session: PlotSession, projection: SceneProjection, window: Rect, gap: Float, held: HandleSpot? = null): List<HandleSpot> {
        val all = session.handles(plot) + if (plot.round) emptyList() else plot.corners.indices.map { PlotHandle(PlotHandle.Kind.ADD, it) }
        return PlotHandles.place(all.mapNotNull { h ->
            val at = anchor(h)
            val p = projection.screen(at) ?: return@mapNotNull null
            val q = projection.screen(at + out(h)) ?: return@mapNotNull null
            val v = q-p
            val sided = !plot.round && (h.kind == PlotHandle.Kind.SIDE || h.kind == PlotHandle.Kind.ADD)
            val long = if (!sided) Float.MAX_VALUE else {
                val a = projection.screen(origin + plot.corner(h.index) + rail); val b = projection.screen(origin + plot.corner(h.index + 1) + rail)
                if (a == null || b == null) Float.MAX_VALUE else (a - b).getDistance()
            }
            HandleAnchor(h, p, v / v.getDistance().coerceAtLeast(0.01f), long)
        }, window, gap, session.chosen, held)
    }
}

internal fun SceneProjection.screen(p: Vec3) = project<Offset?>(p, { null }) { x, y -> Offset(x,y) }

/** What the editor's drawing leaves for its hands: where the numbers stand on the screen, and the handle that is held. */
internal class PlotStage {
    var labels: List<LabelSpot> = emptyList()
    var held: HandleSpot? = null

    companion object {
        /** The window's free part, [margin] pixels inside. */
        fun window(width: Int, height: Int, insets: ContentInsets, margin: Float) = Rect(insets.left+margin, insets.top+margin,
            (width-insets.right-margin).coerceAtLeast(insets.left+margin+1), (height-insets.bottom-margin).coerceAtLeast(insets.top+margin+1))
    }
}

/**
 * The hands on the fence while the plot is edited. A touch that starts on a handle is that handle's, a tap on a number
 * types it and a tap on the fence puts a corner there. Any other touch is left to the camera. Runs before the camera's
 * own gestures and consumes what it takes.
 */
internal fun Modifier.plotTouch(model: PreviewViewModel, haptics: HapticFeedback): Modifier {
    val session = model.plotSession ?: return this
    val lot = model.garden ?: return this
    val origin = with(lot.scenery) { Vec3(centreX, groundY, centreZ) }
    return pointerInput(session) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed || session.typing != null) return@awaitEachGesture
            fun eyes() = model.statisticsProjection(size.width, size.height)
            var projection = eyes()
            val start = FencePreview(session.draft, origin, session.ways())
            val gap = Sizes.touch.toPx()
            val grabbed = grab(start.spots(session, projection, PlotStage.window(size.width, size.height, model.contentInsets, 24.dp.toPx()), gap), down.position, session.chosen, this)
            val label = if (grabbed != null && (grabbed.at - down.position).getDistance() < 16.dp.toPx()) null
                else session.stage.labels.firstOrNull { it.box.inflate(((44.dp.toPx() - it.box.height) / 2).coerceAtLeast(0f)).contains(down.position) }
            if (grabbed == null || label != null) {
                // Lifted in place on a number: it is typed. On the fence itself: a corner stands there.
                val number = label?.let { session.numberOf(it.handle) }
                val on = if (number == null) start.touched(down.position, projection, 22.dp.toPx()) else null
                if (number == null && on == null) return@awaitEachGesture
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (change.isConsumed || event.changes.count { it.pressed } > 1 || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                    if (change.pressed) continue
                    change.consume()
                    if (number != null) session.typeInto(number) else if (on != null && session.addCorner(on.side, on.at)) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    return@awaitEachGesture
                }
            }
            down.consume()
            val plane = start.anchor(grabbed.handle).y
            var pulling = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                // A second finger before the handle has moved: it was a pinch all along, and the camera's.
                if (!pulling && event.changes.count { it.pressed } > 1) return@awaitEachGesture
                val lost = change == null || change.isConsumed
                event.changes.forEach { it.consume() }
                if (lost) { if (pulling) session.cancelPull(); break }
                val now = change!!
                if (!pulling && (now.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    projection = eyes()
                    // From where the slop was passed, so the fence does not jump under the finger.
                    val at = projection.onPlane(now.position.x, now.position.y, plane) ?: continue
                    if (!session.take(grabbed.handle, at - origin)) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); return@awaitEachGesture }
                    pulling = true
                    session.stage.held = if (grabbed.handle == session.chosen) grabbed else null
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                if (pulling && now.pressed) {
                    val to = projection.onPlane(now.position.x, now.position.y, plane)
                    val beside = projection.onPlane(now.position.x + 12.dp.toPx(), now.position.y, plane)
                    // The view is nearly flat at the far edge of a plot: a finger there still catches no more than half a metre.
                    if (to != null) when (session.pull(to - origin, (beside?.let { (it - to).length } ?: 0.3).coerceIn(0.05, 0.5))) {
                        PlotTick.CAUGHT -> haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        PlotTick.STOPPED -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        PlotTick.NONE -> Unit
                    }
                }
                if (!now.pressed) {
                    if (pulling) session.drop() else if (grabbed.handle.kind == PlotHandle.Kind.ADD) session.addCorner(grabbed.handle.index) else session.choose(grabbed.handle)
                    break
                }
            }
            session.stage.held = null
        }
    }
}

/** The handle meant by a touch at [p]: the nearest, the chosen one and the corners a little before the rest. */
private fun grab(spots: List<HandleSpot>, p: Offset, chosen: PlotHandle, density: Density): HandleSpot? = with(density) {
    val reach = 30.dp.toPx()
    spots.map { it to (it.at - p).getDistance() }.filter { it.second < reach }
        .minByOrNull { (s, d) -> d - when { s.handle == chosen -> 8.dp.toPx(); s.handle.kind == PlotHandle.Kind.CORNER -> 5.dp.toPx(); else -> 0f } }?.first
}
