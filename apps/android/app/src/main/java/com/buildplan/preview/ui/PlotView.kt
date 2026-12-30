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
import androidx.compose.ui.unit.dp
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.FenceLine
import com.buildplan.preview.presentation.FenceWays
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotOpening
import com.buildplan.preview.presentation.Terrain
import com.buildplan.preview.ui.edit.AxisSight
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/** Projected world-space fence. Changing a handle never rebuilds the scene. */
internal class FencePreview(val plot: Plot, val origin: Vec3, val ways: FenceWays? = null, private val lie: Terrain.Form? = null) {
    /** A place of the plot in the world, on the ground as it lies. */
    fun on(p: Vec3) = origin + p + Vec3.UP * high(p)
    private fun high(p: Vec3) = if (lie == null || lie.level) 0.0 else lie.at(p.x, p.z)

    val rail = Vec3.UP * 1.29
    /** Half as high: the openings. */
    private val waist = Vec3.UP * 0.7

    /** The middle of a side; where a gate or the wicket stands there, the middle of the longest fence beside it. */
    private fun middle(side: Int): Vec3 {
        if (plot.round) return plot.oval(side * PI / 2, FenceLine.RIM)
        val a = plot.corner(side)
        val long = plot.length(side)
        val along = plot.along(side)
        val open = listOfNotNull(ways?.gate, ways?.wicket).filter { it.side == side }.map { w -> (((w.a + w.b) * 0.5 - a) dot along) to w.half }.sortedBy { it.first }
        if (open.all { (at, half) -> abs(at - long / 2) > half + 1.7 }) return a + along * (long / 2)
        var from = 0.0
        var best = 0.0 to 0.0
        for ((at, half) in open + (long to 0.0)) { if (at - half - from > best.second - best.first) best = from to at - half; from = at + half }
        return a + along * ((best.first + best.second) / 2)
    }

    /** The fence's own line at a handle, level: a bar lies along it, an opening is carried along it. */
    fun line(h: PlotHandle): Vec3 = out(h).let { Vec3(-it.z, 0.0, it.x) }

    /** Which way is out of the plot at a handle, level. */
    fun out(h: PlotHandle): Vec3 = when (h.kind) {
        PlotHandle.Kind.CORNER -> (plot.away(h.index - 1).let { a -> a + plot.away(h.index) }).let { if (it.length < 0.05) plot.along(h.index) * -1.0 else it.normalized() }
        PlotHandle.Kind.SIDE -> plot.away(h.index)
        PlotHandle.Kind.GATE -> ways?.gate?.out ?: Vec3.ZERO
        PlotHandle.Kind.WICKET -> ways?.wicket?.out ?: Vec3.ZERO
        PlotHandle.Kind.DRIVE -> ways?.garage?.let { Vec3(it.dx, 0.0, it.dz) } ?: Vec3.ZERO
        PlotHandle.Kind.PATH -> ways?.door?.let { Vec3(it.dx, 0.0, it.dz) } ?: Vec3.ZERO
        else -> {
            // Away from the middle of the plot: only the way a number is written beside it.
            val at = spot(h) ?: Vec3.ZERO
            Vec3(at.x - plot.offsetX, 0.0, at.z - plot.offsetZ).let { if (it.length < 0.05) Vec3(0.0, 0.0, 1.0) else it.normalized() }
        }
    }

    /** Where a height is held, in plan. */
    private fun spot(h: PlotHandle): Vec3? {
        val n = plot.knots.size
        fun half(a: Vec3, b: Vec3) = (a + b) * 0.5
        return when (h.kind) {
            PlotHandle.Kind.KNOT -> plot.knots.getOrNull(h.index)
            PlotHandle.Kind.BANK -> if (h.index >= n) null else if (plot.round) plot.oval((h.index + 0.5) * PI / 4, FenceLine.RIM) else half(plot.knots[h.index], plot.knots[(h.index + 1) % n])
            PlotHandle.Kind.FAR -> if (h.index >= n) null else plot.outer(h.index)
            PlotHandle.Kind.SHORE -> if (h.index >= n) null else if (plot.round) plot.oval((h.index + 0.5) * PI / 4, FenceLine.RIM - plot.relief.beyond) else half(plot.outer(h.index), plot.outer(h.index + 1))
            PlotHandle.Kind.HUMP -> Terrain.Form.own(plot).getOrNull(h.index)
            else -> null
        }?.copy(y = 0.0)
    }

    fun anchor(h: PlotHandle): Vec3 = when (h.kind) {
        PlotHandle.Kind.CORNER -> on(plot.corner(h.index)) + rail
        PlotHandle.Kind.SIDE -> on(middle(h.index)) + rail
        PlotHandle.Kind.GATE -> ways?.gate.let { if (it == null) origin else on((it.a + it.b) * 0.5) + waist }
        PlotHandle.Kind.WICKET -> ways?.wicket.let { if (it == null) origin else on((it.a + it.b) * 0.5) + waist }
        // A step out of the house, or a wall would hide what is to be taken hold of.
        PlotHandle.Kind.DRIVE, PlotHandle.Kind.PATH -> (if (h.kind == PlotHandle.Kind.DRIVE) ways?.garage else ways?.door).let { if (it == null) origin else on(Vec3(it.x, 0.0, it.z) + out(h) * 0.35) + Vec3.UP * 0.3 }
        PlotHandle.Kind.KNOT, PlotHandle.Kind.BANK -> on(spot(h) ?: Vec3.ZERO) + rail
        else -> on(spot(h) ?: Vec3.ZERO) + Vec3.UP * 0.18
    }

    /** The ground itself, for the eye while it is shaped: lines along and across it, each a row of places. */
    val net: List<List<Vec3>> by lazy {
        val land = plot.land
        val out = ArrayList<List<Vec3>>()
        fun lines(from: Double, to: Double, lo: Double, hi: Double, place: (Double, Double) -> Vec3) {
            val n = ceil((to - from) / MESH).toInt(); val m = ceil((hi - lo) / 0.75).toInt()
            for (i in 1 until n) {
                var run = ArrayList<Vec3>()
                for (k in 0..m) {
                    val p = place(from + (to - from) * i / n, lo + (hi - lo) * k / m)
                    if (land.inside(p.x, p.z, 0.05)) run += on(p) + Vec3.UP * 0.05 else { if (run.size > 1) out += run; run = ArrayList() }
                }
                if (run.size > 1) out += run
            }
        }
        lines(-land.west, land.east, -land.rear, land.front) { a, b -> Vec3(a, 0.0, b) }
        lines(-land.rear, land.front, -land.west, land.east) { a, b -> Vec3(b, 0.0, a) }
        val edge = land.outline()
        out += (edge + edge.first()).zipWithNext().flatMap { (a, b) -> val n = ceil((b - a).length / 0.75).toInt().coerceAtLeast(1); List(n) { on(a + (b - a) * (it.toDouble() / n)) } }.let { it + it.first() }
        out
    }

    /** The ground under the brush, closer than the net: lines across it, half a metre apart. */
    fun rings(at: Vec3, radius: Double): List<List<Vec3>> = buildList {
        val n = ceil(radius / 0.5).toInt()
        for (k in -n..n) {
            val d = k * 0.5
            val half = kotlin.math.sqrt((radius * radius - d * d).coerceAtLeast(0.0))
            if (half < 0.2) continue
            val m = ceil(half * 2 / 0.4).toInt().coerceAtLeast(2)
            add(List(m + 1) { i -> on(at + Vec3(d, 0.0, -half + 2 * half * i / m)) + Vec3.UP * 0.06 })
            add(List(m + 1) { i -> on(at + Vec3(-half + 2 * half * i / m, 0.0, d)) + Vec3.UP * 0.06 })
        }
    }

    /** The drive and the path as they would run, for the eye while they are moved: their middle lines on the ground, and half their width. */
    val lanes: List<Pair<List<Vec3>, Double>> by lazy {
        listOfNotNull(ways?.drive?.let { it to 1.4 }, ways?.footpath?.let { it to com.buildplan.preview.presentation.Scenery.PATH_WIDTH_M / 2 }).map { (axis, half) ->
            val n = ceil(axis.length / 0.4).toInt().coerceAtLeast(1)
            List(n + 1) { i -> axis.at(axis.length * i / n).let { p -> on(Vec3(p.x - origin.x, 0.0, p.z - origin.z)) + Vec3.UP * 0.12 } } to half
        }
    }

    val posts = buildList {
        if (plot.round) {
            val n = ceil(PI*max(plot.width,plot.depth)/2.45).toInt().coerceIn(24,128)
            for (i in 0 until n) add(on(plot.oval(2*PI*i/n, FenceLine.RIM)))
        } else {
            for (i in plot.corners.indices) {
                val a = plot.corner(i)
                val delta = plot.corner(i + 1) - a
                val count = ceil(delta.length/2.45).toInt().coerceAtLeast(1)
                for (j in 0 until count) add(on(a+delta*(j.toDouble()/count)))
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

    /** The side touched at [p] and the metres along it. Null away from the fence. */
    fun touched(p: Offset, projection: SceneProjection, tolerance: Float): PlotOpening? {
        if (plot.round) {
            touching(p, projection, tolerance) ?: return null
            val hit = (projection.onPlane(p.x, p.y, origin.y+rail.y*0.5) ?: return null) - origin
            // The side of the rectangle round the oval that the touch lies nearest to.
            val box = Plot(com.buildplan.preview.presentation.PlotShape.CUSTOM, plot.west, plot.east, plot.rear, plot.front)
            val side = box.corners.indices.minBy { FenceLine.apart(hit.copy(y = 0.0), box.corner(it), box.corner(it + 1)) }
            return PlotOpening(side, ((hit - box.corner(side)) dot box.along(side)).coerceIn(0.0, box.length(side)))
        }
        var best: PlotOpening? = null
        var gap = tolerance
        for (side in plot.corners.indices) for (dy in listOf(Vec3.ZERO, rail * 0.5, rail)) {
            val a = projection.screen(on(plot.corner(side)) + dy) ?: continue
            val b = projection.screen(on(plot.corner(side + 1)) + dy) ?: continue
            val d = toSegment(p, a, b)
            if (d >= gap) continue
            val hit = (projection.onPlane(p.x, p.y, on(plot.corner(side)).y+dy.y) ?: continue) - origin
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

    /** What the fingers can take hold of, on the screen as it is now; what is out of [window] cannot be seen and is not there. */
    fun spots(session: PlotSession, projection: SceneProjection, window: Rect, gap: Float): List<HandleSpot> = session.handles(plot).mapNotNull { h ->
        val place = anchor(h)
        val p = projection.screen(place)?.takeIf { window.contains(it) } ?: return@mapNotNull null
        val v = (projection.screen(place + out(h)) ?: return@mapNotNull null) - p
        // A short side among many has no handle of its own until it is chosen.
        if (!plot.round && h.kind == PlotHandle.Kind.SIDE && h != session.chosen) {
            val a = projection.screen(on(plot.corner(h.index)) + rail); val b = projection.screen(on(plot.corner(h.index + 1)) + rail)
            if (a != null && b != null && (a - b).getDistance() < gap * 1.8f) return@mapNotNull null
        }
        HandleSpot(h, p, v / v.getDistance().coerceAtLeast(0.01f), place)
    }

    /** The arrows at the chosen handle: a side goes out and in, an opening along the fence, a corner on along either of its sides. */
    fun arrows(session: PlotSession, projection: SceneProjection, dp: Float): List<PlotArrow> {
        val h = session.chosen
        if (h !in session.handles(plot)) return emptyList()
        val at = anchor(h)
        if (projection.screen(at) == null) return emptyList()
        val unit = dp / AxisSight.scale({ projection.screen(it) }, at)
        val ways = when (h.kind) {
            PlotHandle.Kind.CORNER -> listOf(plot.along(h.index - 1), plot.along(h.index) * -1.0).map { it to it }
            PlotHandle.Kind.SIDE -> out(h).let { listOf(it to null, it * -1.0 to null) }
            PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> line(h).let { listOf(it to null, it * -1.0 to null) }
            // Along the wall it leaves.
            PlotHandle.Kind.DRIVE, PlotHandle.Kind.PATH -> line(h).let { listOf(it to it, it * -1.0 to it) }
            else -> listOf(Vec3.UP to null, Vec3.UP * -1.0 to null)
        }
        return ways.mapNotNull { (way, along) ->
            val from = at + way * ((if (h.kind == PlotHandle.Kind.GATE || h.kind == PlotHandle.Kind.WICKET) 19 else 14) * unit)
            val tip = at + way * (ARROW * unit)
            PlotArrow(h, from, tip, way, projection.screen(from) ?: return@mapNotNull null, projection.screen(tip) ?: return@mapNotNull null, along)
        }
    }

    companion object {
        /** From a handle to the tip of its arrow, dp. */
        const val ARROW = 46
        /** Between two lines of the ground's net, metres. */
        private const val MESH = 2.0
    }
}

/** The place of the ground, as it lies, under a point of the screen, [above] metres over it: plane after plane until the ray has met it. */
internal fun SceneProjection.onGround(x: Float, y: Float, lot: com.buildplan.preview.presentation.Scenery, above: Double = 0.0): Vec3? {
    var high = 0.0
    var at = onPlane(x, y, lot.groundY + above) ?: return null
    repeat(12) {
        val h = lot.terrain.at(at.x, at.z)
        if (abs(h - high) < 0.004) return at
        high += (h - high) * 0.7
        at = onPlane(x, y, lot.groundY + high + above) ?: return at
    }
    return at
}

internal fun SceneProjection.screen(p: Vec3) = project<Offset?>(p, { null }) { x, y -> Offset(x,y) }

/** What the editor's drawing leaves for its hands: where the numbers stand on the screen. */
internal class PlotStage {
    var labels: List<LabelSpot> = emptyList()

    companion object {
        /** The window's free part, [margin] pixels inside. */
        fun window(width: Int, height: Int, insets: ContentInsets, margin: Float) = Rect(insets.left+margin, insets.top+margin,
            (width-insets.right-margin).coerceAtLeast(insets.left+margin+1), (height-insets.bottom-margin).coerceAtLeast(insets.top+margin+1))
    }
}

/**
 * The hands on the fence while the plot is edited. A touch that starts on a handle is that handle's, a tap on a number
 * types it and a tap on the fence chooses the side it is in. Any other touch is left to the camera. Runs before the camera's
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
            if (session.brush != null) {
                val view = eyes()
                fun under(p: Offset) = view.onGround(p.x, p.y, lot.scenery)?.let { (it - origin).copy(y = 0.0) }
                var at = under(down.position) ?: return@awaitEachGesture
                // Off the land, or with a second finger, it is the camera's.
                if (!session.draft.land.inside(at.x, at.z, 0.0)) return@awaitEachGesture
                var began = false
                var last = System.nanoTime()
                while (true) {
                    // It goes on working under a finger that stands still.
                    val event = withTimeoutOrNull(16) { awaitPointerEvent(PointerEventPass.Initial) }
                    val now = System.nanoTime()
                    val change = event?.changes?.firstOrNull { it.id == down.id }
                    if (event != null) {
                        if (!began && event.changes.count { it.pressed } > 1) return@awaitEachGesture
                        event.changes.forEach { it.consume() }
                        if (change == null || !change.pressed) { session.rubbed(); break }
                        under(change.position)?.let { at = it }
                    }
                    // A moment's grace, so a pinch leaves no dent.
                    if (!began && now - last < 70_000_000L) continue
                    if (!began) { began = true; last = now - 16_000_000L; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    if (now - last < 12_000_000L) continue
                    session.rub(at, ((now - last) / 1e9).coerceAtMost(0.15))
                    last = now
                }
                return@awaitEachGesture
            }
            var projection = eyes()
            val start = FencePreview(session.draft, origin, session.ways(), session.form())
            val gap = Sizes.touch.toPx()
            val spots = start.spots(session, projection, PlotStage.window(size.width, size.height, model.contentInsets, 0f), gap)
            val grabbed = PlotHandles.grip(spots, start.arrows(session, projection, density), down.position, session.chosen, density)
            val label = if (spots.any { (it.at - down.position).getDistance() < 16.dp.toPx() }) null
                else session.stage.labels.firstOrNull { it.box.inflate(((44.dp.toPx() - it.box.height) / 2).coerceAtLeast(0f)).contains(down.position) }
            if (grabbed == null || label != null) {
                // Lifted in place on a number: it is typed. On the fence itself: that side is chosen.
                val number = label?.let { session.numberOf(it.handle) }
                val on = if (number == null && !session.shaping) start.touched(down.position, projection, 22.dp.toPx()) else null
                // The land in hand: a touch on the ground sets a place of its own there.
                val ground = if (number == null && session.shaping) projection.onGround(down.position.x, down.position.y, lot.scenery) else null
                if (number == null && on == null && ground == null) return@awaitEachGesture
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (change.isConsumed || event.changes.count { it.pressed } > 1 || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                    if (change.pressed) continue
                    change.consume()
                    if (number != null) session.typeInto(number) else if (ground != null) { if (session.addHump((ground - origin).copy(y = 0.0))) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) } else if (on != null) { session.choose(PlotHandle(PlotHandle.Kind.SIDE, on.side)); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    return@awaitEachGesture
                }
            }
            down.consume()
            val held = start.anchor(grabbed.handle)
            val plane = held.y
            // A height follows the finger along the plumb line through it, as that looks on the screen.
            var plumb = Offset.Zero
            var begun = Offset.Zero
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
                    val rises = grabbed.handle.rises
                    if (rises) {
                        plumb = (projection.screen(held + Vec3.UP) ?: continue) - (projection.screen(held) ?: continue)
                        begun = now.position
                    }
                    val at = if (rises) held else projection.onPlane(now.position.x, now.position.y, plane) ?: continue
                    if (!session.take(grabbed.handle, at - origin, grabbed.along)) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); return@awaitEachGesture }
                    pulling = true
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                if (pulling && now.pressed && grabbed.handle.rises) {
                    val by = now.position - begun
                    // Seen nearly from above a metre is hardly any screen at all: a finger still has some way to go for it.
                    val long = plumb.getDistance().coerceAtLeast(18.dp.toPx())
                    val along = if (plumb.getDistance() < 1f) Offset(0f, -1f) else plumb / plumb.getDistance()
                    when (session.lift(((by.x * along.x + by.y * along.y) / long).toDouble())) {
                        PlotTick.CAUGHT -> haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        PlotTick.STOPPED -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        PlotTick.NONE -> Unit
                    }
                } else if (pulling && now.pressed) {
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
                    if (pulling) session.drop() else session.choose(grabbed.handle)
                    break
                }
            }
        }
    }
}
