package com.buildplan.preview.ui
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.presentation.FenceLine
import com.buildplan.preview.presentation.LampTint
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotShape
import java.util.Locale
import kotlin.math.*

@Composable
internal fun LightColours(model: PreviewViewModel) {
    val names = stringArrayResource(R.array.lamp_tints)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(stringResource(R.string.light_colour) + " · " + names[model.tint.ordinal],
            color = Palette.Ink, style = MaterialTheme.typography.labelLarge)
        Row {
            LampTint.entries.forEach { tint ->
                val active = tint == model.tint
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.RadioButton) { model.chooseTint(tint) }
                    .semantics { contentDescription = names[tint.ordinal]; selected = active }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(35.dp).border(if (active) 2.dp else 0.dp,
                        if (active) Palette.Accent else Color.Transparent, CircleShape)
                        .padding(5.dp).background(Color(tint.red, tint.green, tint.blue), CircleShape))
                }
            }
        }
        PowerSlider(model, false, stringResource(R.string.light_house_level))
        PowerSlider(model, true, stringResource(R.string.light_garden_level))
    }
}

@Composable
private fun PowerSlider(model: PreviewViewModel, outside: Boolean, title: String) {
    val value = if (outside) model.lampLevels.garden else model.lampLevels.house
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Palette.Ink, style = MaterialTheme.typography.labelLarge)
        Text("$value%", color = Palette.Accent, style = MaterialTheme.typography.labelLarge)
    }
    Slider(
        value = value.toFloat(),
        valueRange = 0f..200f,
        onValueChange = { model.adjustPower(outside, it.roundToInt()) },
        onValueChangeFinished = model::savePower,
        modifier = Modifier.widthIn(min = 224.dp).semantics {
            contentDescription = title
            stateDescription = "$value%"
        },
        colors = SliderDefaults.colors(thumbColor = Palette.Accent, activeTrackColor = Palette.Accent,
            inactiveTrackColor = Palette.RuleEmpty),
    )
}

/** Projected world-space fence. Changing a handle never rebuilds the scene. */
private class FencePreview(val plot: Plot, val origin: Vec3) {
    private val rim = FenceLine.RIM
    val rail = Vec3.UP * 1.29
    /** Which way is out of side [edge]. */
    fun out(edge: Int) = when (edge) {
        0 -> Vec3(-1.0,0.0,0.0)
        1 -> Vec3(1.0,0.0,0.0)
        2 -> Vec3(0.0,0.0,-1.0)
        else -> Vec3(0.0,0.0,1.0)
    }
    private fun point(edge: Int, along: Double, distance: Double) =
        origin + out(edge)*(distance-rim) + if (edge < 2) Vec3(0.0,0.0,along) else Vec3(along,0.0,0.0)

    /** A piece's handle stands on its middle, a cut's in the middle of the step it makes. */
    fun anchor(h: PlotHandle): Vec3 {
        val e = plot.edge(h.edge)
        return rail + if (h.cut) point(h.edge, e.cuts[h.index], (e.distances[h.index] + e.distances[h.index+1])/2)
            else plot.span(h.edge, h.index).run { point(h.edge, (start+endInclusive)/2, e.distances[h.index]) }
    }

    val posts = buildList {
        if (plot.round) {
            val n = ceil(PI*max(plot.width,plot.depth)/2.45).toInt().coerceIn(24,128)
            for (i in 0 until n) add(origin + plot.oval(2*PI*i/n, rim))
        } else {
            val ring = plot.outline(rim)
            for (i in ring.indices) {
                val a = ring[i]
                val delta = ring[(i+1)%ring.size] - a
                val count = ceil(delta.length/2.45).toInt().coerceAtLeast(1)
                for (j in 0 until count) add(origin+a+delta*(j.toDouble()/count))
            }
        }
    }

    fun near(p: Offset, projection: SceneProjection, tolerance: Float): Boolean = touching(p, projection, tolerance) != null

    /** The middle of the piece of fence under [p]. */
    fun touching(p: Offset, projection: SceneProjection, tolerance: Float): Vec3? {
        for (dy in listOf(Vec3.ZERO, rail)) for (i in posts.indices) {
            val a = projection.screen(posts[i]+dy) ?: continue
            val b = projection.screen(posts[(i+1)%posts.size]+dy) ?: continue
            if (toSegment(p, a, b) <= tolerance) return (posts[i]+posts[(i+1)%posts.size])*0.5+dy
        }
        return null
    }

    /** The side touched at [p] and the coordinate along it, for a cut. Null away from the fence. */
    fun touched(p: Offset, projection: SceneProjection, tolerance: Float): Pair<Int, Double>? {
        var best: Pair<Int, Double>? = null
        var gap = tolerance
        for (edge in 0..3) for (k in plot.edge(edge).distances.indices) {
            val span = plot.span(edge, k)
            val distance = plot.edge(edge).distances[k]
            for (dy in listOf(Vec3.ZERO, rail * 0.5, rail)) {
                val a = projection.screen(point(edge, span.start, distance)+dy) ?: continue
                val b = projection.screen(point(edge, span.endInclusive, distance)+dy) ?: continue
                val d = toSegment(p, a, b)
                if (d >= gap) continue
                val hit = projection.onPlane(p.x, p.y, origin.y+dy.y) ?: continue
                gap = d
                best = edge to (if (edge < 2) hit.z-origin.z else hit.x-origin.x).coerceIn(span)
            }
        }
        // The oval is drawn away from its box, so any touch on the drawn fence counts for the nearest side.
        if (plot.round && near(p, projection, tolerance)) {
            val hit = (projection.onPlane(p.x, p.y, origin.y+rail.y*0.5) ?: return best) - origin
            val x = (hit.x-plot.offsetX)/plot.width
            val z = (hit.z-plot.offsetZ)/plot.depth
            return if (abs(x) > abs(z)) (if (x < 0) 0 else 1) to hit.z else (if (z < 0) 2 else 3) to hit.x
        }
        return if (plot.round) null else best
    }

    private fun toSegment(p: Offset, a: Offset, b: Offset): Float {
        val v = b-a
        val w = p-a
        val t = ((v.x*w.x+v.y*w.y)/v.getDistanceSquared().coerceAtLeast(1f)).coerceIn(0f,1f)
        return (w-v*t).getDistance()
    }
}

/** What the fingers can take hold of, on the screen as it is now. */
private fun FencePreview.spots(session: PlotSession, projection: SceneProjection, window: Rect, gap: Float, held: HandleSpot?): List<HandleSpot> =
    PlotHandles.place(session.handles(plot).mapNotNull { h ->
        val at = anchor(h)
        val p = projection.screen(at) ?: return@mapNotNull null
        val q = projection.screen(at + out(h.edge)) ?: return@mapNotNull null
        val v = q-p
        HandleAnchor(h, p, v / v.getDistance().coerceAtLeast(0.01f))
    }, window, gap, held)

private fun SceneProjection.screen(p: Vec3) = project<Offset?>(p, { null }) { x, y -> Offset(x,y) }

/** What a held finger rests on outside the house. */
internal sealed interface HeldGround {
    class Fence(val at: Vec3) : HeldGround
    class Lawn(val plant: PlantHit?) : HeldGround
}

/**
 * A finger held still on the house or in the garden ([plot]): [onHold] says where, and what of the plot is there. The
 * pick then decides between the two ([HoldMeaning]). Moving past the slop or a second finger is no hold.
 */
internal fun Modifier.holdHouse(model: PreviewViewModel, scene: ModelScene, enabled: Boolean, plot: Boolean, onHold: (Offset, HeldGround?) -> Unit) =
    pointerInput(model, scene, enabled, plot) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val lot = if (plot) model.garden else null
            val ground = lot?.let {
                val sc = lot.scenery
                val rim = FencePreview(lot.spec, Vec3(sc.centreX, sc.groundY, sc.centreZ))
                val projection = SceneProjection(model.camera, model.poseAt(System.currentTimeMillis()),
                    size.width, size.height, model.contentInsets)
                rim.touching(first.position, projection, 30.dp.toPx())?.let { HeldGround.Fence(it) } ?: run {
                    val view = GardenView(model, lot.ground, scene, size.width, size.height)
                    val plants = lot.plants.plants
                    if (view.garden(first.position, plants, 12.dp.toPx())) HeldGround.Lawn(view.plant(first.position, plants, 12.dp.toPx())) else null
                }
            }
            val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                do {
                    val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                    val p = changes.singleOrNull()
                } while (p != null && p.pressed && p.id == first.id &&
                    (p.position - first.position).getDistance() <= viewConfiguration.touchSlop)
                true
            }
            if (cancelled == null) onHold(first.position, ground)
        }
    }

@Composable
internal fun BoxScope.PlotEditor(model: PreviewViewModel, scene: ModelScene, insets: ContentInsets, measured: (Int) -> Unit) {
    val session = model.plotSession ?: return
    val garden = model.garden ?: return
    val line = session.line
    val origin = remember(scene) { with(garden.scenery) { Vec3(centreX,groundY,centreZ) } }
    var numeric by remember { mutableStateOf<PlotHandle?>(null) }
    val draft = session.draft
    val preview = remember(draft) { FencePreview(draft, origin) }
    val haptics = LocalHapticFeedback.current
    androidx.activity.compose.BackHandler { model.endPlot() }
    LaunchedEffect(session.settled, insets) { if (insets.bottom > 0) model.framePlot(session.settled, insets) }
    // The finger moves lines only. Lawn, fence and island are rebuilt once it lifts, off this thread.
    LaunchedEffect(session.settled) { model.landscape(session.settled) }
    PlotOverlay(model, session, preview, insets, haptics)
    PlotPanel(model, session, measured) { numeric = it }
    numeric?.let { handle ->
        val distance = line.clearance(draft, handle.edge, handle.index)
        var value by remember(handle) { mutableStateOf(String.format(Locale.getDefault(),"%.1f",distance)) }
        val parsed = value.replace(',','.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
        val candidate = parsed?.let { line.set(draft,handle.edge,it,handle.index) }
        val allowed = candidate?.let { line.clearance(it,handle.edge,handle.index) }
        val ok = parsed != null && allowed != null && abs(allowed - parsed) <= 0.051
        LensControls {
            AlertDialog(modifier = Modifier.touchLens(), onDismissRequest = { numeric = null }, title = { Text(handleName(draft, handle)) },
                text = {
                    OutlinedTextField(value, { value = it }, singleLine = true, isError = !ok,
                        label = { Text(stringResource(R.string.plot_metres)) },
                        supportingText = { if (!ok && allowed != null) Text(stringResource(R.string.plot_side, handleName(draft, handle), allowed)) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                }, confirmButton = {
                    TextButton(enabled = ok, onClick = { candidate?.let(session::change); numeric = null }) {
                        Text(stringResource(R.string.plot_save))
                    }
                }, dismissButton = { TextButton(onClick = { numeric = null }) { Text(stringResource(R.string.plot_cancel)) } })
        }
    }
}

@Composable
private fun handleName(plot: Plot, h: PlotHandle): String {
    val side = stringArrayResource(R.array.plot_edges)[h.edge]
    return if (h.cut) stringResource(R.string.plot_cut_name, side, h.index+1)
        else if (plot.edge(h.edge).cuts.isEmpty()) side else "$side ${h.index+1}"
}

@Composable
private fun PlotOverlay(
    model: PreviewViewModel, session: PlotSession, preview: FencePreview, insets: ContentInsets,
    haptics: androidx.compose.ui.hapticfeedback.HapticFeedback,
) {
    val density = LocalDensity.current
    val gap = with(density) { Sizes.touch.toPx() }
    val current by rememberUpdatedState(preview)
    val frame by rememberUpdatedState(insets)
    var held by remember { mutableStateOf<HandleSpot?>(null) }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(color = Color.White)
    // Words are laid out once per draft, not on every frame of the camera's move.
    val words = session.handles(preview.plot).mapNotNull { h ->
        val text = if (!h.cut) stringResource(R.string.plot_distance, session.line.clearance(preview.plot, h.edge, h.index))
            else if (h == session.chosen) {
                fun length(k: Int) = preview.plot.span(h.edge, k).run { endInclusive - start }
                stringResource(R.string.plot_lengths, length(h.index), length(h.index+1))
            } else return@mapNotNull null
        h to text
    }.toMap()
    val measuredWords = remember(words, style, density) { words.mapValues { measurer.measure(it.value, style, maxLines = 1) } }
    fun window(width: Int, height: Int, margin: Float) = Rect(frame.left+margin, frame.top+margin,
        (width-frame.right-margin).coerceAtLeast(frame.left+margin+1), (height-frame.bottom-margin).coerceAtLeast(frame.top+margin+1))

    Canvas(Modifier.fillMaxSize().pointerInput(session) {
        val reach = 30.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown()
            val start = current
            val projection = model.statisticsProjection(size.width, size.height)
            val spots = start.spots(session, projection, window(size.width, size.height, 24.dp.toPx()), gap, null)
            val grabbed = spots.minByOrNull { (it.at-down.position).getDistance() }?.takeIf { (it.at-down.position).getDistance() < reach }
            if (grabbed != null) {
                session.choose(grabbed.handle)
                down.consume()
            }
            val slop = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            if (grabbed == null) {
                // Lifted in place, on the fence itself: the side is cut there.
                if (slop == null && currentEvent.changes.none { it.pressed }) start.touched(down.position, projection, 24.dp.toPx())?.let { (edge, at) ->
                    if (session.cut(edge, at)) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                return@awaitEachGesture
            }
            if (slop == null) return@awaitEachGesture
            held = grabbed
            val handle = grabbed.handle
            val plane = start.anchor(handle).y
            val from = projection.onPlane(slop.position.x, slop.position.y, plane)
            var level = start.plot.outline().size
            val along = if (handle.edge < 2) Vec3(0.0,0.0,1.0) else Vec3(1.0,0.0,0.0)
            val way = if (handle.cut) along else start.out(handle.edge)
            val lifted = drag(slop.id) { change ->
                val to = projection.onPlane(change.position.x, change.position.y, plane)
                if (from != null && to != null) {
                    val next = session.moved(start.plot, handle, (to-from) dot way)
                    if (next != session.draft) session.drag(next)
                    // A tick when a piece falls level with its neighbour, or leaves it.
                    val corners = next.outline().size
                    if (corners != level) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    level = corners
                }
                change.consume()
            }
            if (lifted) session.settle() else session.cancelDrag()
            held = null
        }
    }) {
        val proj = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
        val mint = Color(0xff83ffe0)
        val ink = Color(0xff122935)
        val rail = preview.rail
        fun stroke(a: Vec3, b: Vec3, width: Float, color: Color) {
            val u = proj.screen(a) ?: return
            val v = proj.screen(b) ?: return
            drawLine(color,u,v,width,StrokeCap.Round)
        }
        val posts = preview.posts
        for (i in posts.indices) {
            val a = posts[i]
            val b = posts[(i+1)%posts.size]
            stroke(a,a+rail,3.dp.toPx(),ink.copy(alpha=0.76f))
            stroke(a,a+rail,1.4.dp.toPx(),mint)
            for (j in 0..3) {
                val dy = rail*(j/3.0)
                stroke(a+dy,b+dy,if (j==3) 2.dp.toPx() else 1.dp.toPx(),ink.copy(alpha=0.55f))
                if (j==3) stroke(a+dy,b+dy,1.dp.toPx(),mint)
            }
            for (j in 1..5) {
                val p = a+(b-a)*(j/6.0)
                stroke(p,p+rail,0.7.dp.toPx(),mint.copy(alpha=0.7f))
            }
        }
        val spots = preview.spots(session, proj, window(size.width.roundToInt(), size.height.roundToInt(), 24.dp.toPx()), gap, held)
        for (s in spots) {
            val chosen = s.handle == session.chosen
            val paint = if (chosen) mint else Color.White
            if ((s.at-s.anchor).getDistance() > 2.dp.toPx()) {
                drawLine(ink.copy(alpha=0.7f),s.anchor,s.at,3.dp.toPx(),StrokeCap.Round)
                drawLine(paint.copy(alpha=0.9f),s.anchor,s.at,1.4.dp.toPx(),StrokeCap.Round)
            }
            if (s.handle.cut) {
                drawCircle(ink,11.dp.toPx(),s.at)
                drawCircle(paint,8.dp.toPx(),s.at)
                // The mark of a cut: a line in two halves across the side.
                val m = s.out * 4.5.dp.toPx()
                val g = s.out * 1.5.dp.toPx()
                drawLine(ink,s.at-m,s.at-g,2.dp.toPx(),StrokeCap.Round)
                drawLine(ink,s.at+g,s.at+m,2.dp.toPx(),StrokeCap.Round)
            } else {
                val half = Offset(-s.out.y,s.out.x) * 15.dp.toPx()
                drawLine(ink,s.at-half,s.at+half,11.dp.toPx(),StrokeCap.Round)
                drawLine(paint,s.at-half,s.at+half,7.dp.toPx(),StrokeCap.Round)
            }
        }
        val pad = 7.dp.toPx()
        val sizes = measuredWords.mapValues { (_, t) -> Size(t.size.width+2*pad, t.size.height+pad) }
        for (label in PlotHandles.labels(spots, sizes, session.chosen, window(size.width.roundToInt(), size.height.roundToInt(), 6.dp.toPx()), 16.dp.toPx())) {
            val chosen = label.handle == session.chosen
            drawRoundRect(if (chosen) ink else ink.copy(alpha=0.72f),label.box.topLeft,label.box.size,CornerRadius(label.box.height/2))
            if (chosen) drawRoundRect(mint,label.box.topLeft,label.box.size,CornerRadius(label.box.height/2),style = Stroke(1.4.dp.toPx()))
            drawText(measuredWords.getValue(label.handle),topLeft = label.box.topLeft+Offset(pad,pad/2))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoxScope.PlotPanel(model: PreviewViewModel, session: PlotSession, measured: (Int) -> Unit, numeric: (PlotHandle) -> Unit) {
    val draft = session.draft
    val shapes = stringArrayResource(R.array.plot_shapes)
    val further = stringResource(R.string.plot_further)
    val closer = stringResource(R.string.plot_closer)
    val cutHere = stringResource(R.string.plot_cut)
    val remove = stringResource(R.string.plot_cut_remove)
    val windowHeight = LocalConfiguration.current.screenHeightDp.dp
    Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { measured(it.height) }
        .navigationBarsPadding().padding(12.dp)) {
        GlassSurface(Modifier.widthIn(max = 480.dp), reading = true, bright = LocalSceneBright.current) {
            Column(Modifier.fillMaxWidth().heightIn(max = (windowHeight * 0.55f).coerceAtLeast(200.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.plot_title), style = MaterialTheme.typography.titleMedium, color = glassInk())
                Text(stringResource(R.string.plot_size,draft.width,draft.depth,draft.area),
                    style = MaterialTheme.typography.bodyMedium, color = glassInk(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Only the middle scrolls in a low window: the way out and the way to save are always there.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        shapes.forEachIndexed { i, name ->
                            val active = !draft.irregular && (draft.shape.ordinal==i || (i==2 && draft.shape==PlotShape.CUSTOM))
                            TextButton(onClick = { if (!active || draft.round) session.preset(PlotShape.entries[i]) },
                                modifier = Modifier.heightIn(min = Sizes.touch).semantics { selected = active }) {
                                Text(name,color = if (active) glassAccent() else glassMuted(), maxLines = 1)
                            }
                        }
                        if (draft.irregular) TextButton(onClick = session::straighten, modifier = Modifier.heightIn(min = Sizes.touch)) {
                            Text(stringResource(R.string.plot_straighten), color = glassInk(), maxLines = 1)
                        }
                    }
                    Text(stringResource(session.notice ?: R.string.plot_hint), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (session.notice == null) glassMuted() else glassInk(), style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val chosen = session.chosen
                        OutlinedButton(onClick = { if (chosen.cut) session.removeCut() else session.cutChosen() },
                            modifier = Modifier.heightIn(min = Sizes.touch), contentPadding = PaddingValues(horizontal = 14.dp)) {
                            Text(if (chosen.cut) remove else cutHere, color = glassAccent(), maxLines = 1)
                        }
                        Spacer(Modifier.width(6.dp))
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                            for (h in session.handles()) key(h) {
                                val active = h == chosen
                                val seen = remember { BringIntoViewRequester() }
                                LaunchedEffect(active) { if (active) seen.bringIntoView() }
                                val name = handleName(draft, h)
                                val label = if (h.cut) stringResource(R.string.plot_cut_chip, h.index+1)
                                    else stringResource(R.string.plot_side, name, session.line.clearance(draft,h.edge,h.index))
                                // The same work as the handles, for whoever cannot drag them.
                                val steps = if (!h.cut) listOf(further, closer) else if (h.edge < 2)
                                    listOf(stringResource(R.string.plot_cut_down), stringResource(R.string.plot_cut_up))
                                    else listOf(stringResource(R.string.plot_cut_on), stringResource(R.string.plot_cut_back))
                                TextButton(onClick = { session.choose(h); if (!h.cut) numeric(h) },
                                    modifier = Modifier.heightIn(min = Sizes.touch).bringIntoViewRequester(seen).semantics {
                                        selected = active
                                        if (h.cut) contentDescription = name
                                        customActions = listOf(
                                            CustomAccessibilityAction(steps[0]) { session.nudge(h, 0.5); true },
                                            CustomAccessibilityAction(steps[1]) { session.nudge(h, -0.5); true },
                                            CustomAccessibilityAction(if (h.cut) remove else cutHere) {
                                                session.choose(h)
                                                if (h.cut) { session.removeCut(); true } else session.cutChosen()
                                            })
                                    }) {
                                    Text(label, color = if (active) glassAccent() else glassInk(), maxLines = 1)
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { model.endPlot() }, modifier = Modifier.heightIn(min = Sizes.touch)) {
                        Text(stringResource(R.string.plot_cancel), color = glassInk(), maxLines = 1)
                    }
                    TextButton(onClick = { model.senses.touch(Touch.UNDO); session.undo() }, enabled = session.canUndo, modifier = Modifier.heightIn(min = Sizes.touch)) {
                        Text(stringResource(R.string.plot_undo), color = if (session.canUndo) glassInk() else glassMuted().copy(alpha = 0.5f), maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { model.endPlot(session.settled) }, modifier = Modifier.heightIn(min = Sizes.touch), colors = ButtonDefaults.buttonColors(
                        containerColor = glassAction(), contentColor = glassOnAction())) {
                        Text(stringResource(R.string.plot_save), maxLines = 1)
                    }
                }
            }
        }
    }
}
