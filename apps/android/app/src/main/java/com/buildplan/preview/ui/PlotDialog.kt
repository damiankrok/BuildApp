package com.buildplan.preview.ui
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.buildplan.preview.presentation.PlotSnap
import com.buildplan.preview.presentation.Sculpt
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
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
import com.buildplan.preview.presentation.LampTint
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotShape
import com.buildplan.preview.ui.edit.AxisSight
import com.buildplan.preview.ui.edit.GizmoPaint
import com.buildplan.preview.ui.edit.Sight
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
                val rim = FencePreview(lot.spec, Vec3(sc.centreX, sc.groundY, sc.centreZ), lie = com.buildplan.preview.presentation.Terrain.Form(com.buildplan.preview.presentation.Terrain.bed(scene), lot.spec, com.buildplan.preview.presentation.FenceWays.of(scene, lot.spec)))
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
    val origin = remember(scene) { with(garden.scenery) { Vec3(centreX,groundY,centreZ) } }
    val draft = session.draft
    val preview = remember(draft) { session.ways(draft).let { FencePreview(draft, origin, it, session.form(draft)) } }
    androidx.activity.compose.BackHandler { if (session.typing != null) session.typeInto(null) else model.endPlot() }
    // While a number is typed the plot stays as it was framed; turned by hand, the camera is the owner's.
    LaunchedEffect(session.settled, insets, session.typing == null, session.shaping) { if (insets.bottom > 0 && session.typing == null) model.framePlot(session.settled, insets, session.shaping) }
    // The finger moves lines only. Lawn, fence and island are rebuilt once it lifts, off this thread.
    LaunchedEffect(session.settled) { model.landscape(session.settled) }
    val cover = remember(scene) { HouseCover(scene) }
    PlotOverlay(session, preview, cover, { model.contentInsets }, model::outlineEye) { w, h -> model.statisticsProjection(w, h) }
    PlotPanel(session, model::choosePlotSnap, { model.endPlot(it) }, measured)
}

/** "3", "3–4": corners go by numbers, a side by the two it runs between. */
@Composable
private fun handleName(plot: Plot, h: PlotHandle): String = when (h.kind) {
    PlotHandle.Kind.CORNER -> stringResource(R.string.plot_corner_name, h.index + 1)
    PlotHandle.Kind.SIDE -> if (plot.round) stringArrayResource(R.array.plot_edges)[h.index] else stringResource(R.string.plot_side_name, h.index + 1, (h.index + 1) % plot.corners.size + 1)
    PlotHandle.Kind.GATE -> stringResource(R.string.plot_gate)
    PlotHandle.Kind.WICKET -> stringResource(R.string.plot_wicket)
    PlotHandle.Kind.DRIVE -> stringResource(R.string.plot_drive_start)
    PlotHandle.Kind.PATH -> stringResource(R.string.plot_path_start)
    PlotHandle.Kind.KNOT -> stringResource(if (plot.round) R.string.plot_place_name else R.string.plot_corner_name, h.index + 1)
    PlotHandle.Kind.BANK -> stringResource(if (plot.round) R.string.plot_places_name else R.string.plot_side_name, h.index + 1, (h.index + 1) % plot.knots.size + 1)
    PlotHandle.Kind.FAR -> stringResource(R.string.plot_far_name, "${h.index + 1}")
    PlotHandle.Kind.SHORE -> stringResource(R.string.plot_far_name, "${h.index + 1}–${(h.index + 1) % plot.knots.size + 1}")
    PlotHandle.Kind.HUMP -> stringResource(R.string.plot_hump_name, h.index + 1)
}

@Composable
internal fun PlotOverlay(session: PlotSession, preview: FencePreview, cover: HouseCover, free: () -> ContentInsets, eye: () -> Vec3, projection: (Int, Int) -> SceneProjection) {
    val density = LocalDensity.current
    val gap = with(density) { Sizes.touch.toPx() }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val style = MaterialTheme.typography.labelLarge.copy(color = Color.White)
    val plot = preview.plot
    val chosen = session.chosen
    val typed = session.typed
    // Words are laid out once per draft, not on every frame of the camera's move.
    val sign = stringResource(R.string.plot_typed_sign)
    val words = session.handles(plot).mapNotNull { h ->
        val n = session.numberOf(h) ?: return@mapNotNull null
        val v = session.value(n, plot) ?: return@mapNotNull null
        // Of the heights those are written that are not nothing.
        if (h.kind != PlotHandle.Kind.SIDE && h != chosen && !(h.rises && h.kind != PlotHandle.Kind.BANK && h.kind != PlotHandle.Kind.SHORE && abs(v) > 0.005)) return@mapNotNull null
        h to if (h.rises && abs(v) >= 0.005) stringResource(R.string.plot_height, v) else (if (session.isTyped(n)) "$sign " else "") + stringResource(if (n is PlotNumber.Angle) R.string.plot_degrees else R.string.plot_metres, v)
    }.toMap()
    val measuredWords = remember(words, style, density) { words.mapValues { measurer.measure(it.value, style, maxLines = 1) } }
    val numbers = remember(plot.sides, style, density) { List(plot.knots.size) { measurer.measure("${it + 1}", style.copy(fontSize = 12.sp, color = Color(0xff122935)), maxLines = 1) } }
    val typing = session.typing as? PlotNumber.Diagonal
    val paint = remember { GizmoPaint() }

    Canvas(Modifier.fillMaxSize()) {
        val insets = free()
        val proj = projection(size.width.roundToInt(), size.height.roundToInt())
        val mint = Color(0xff83ffe0)
        val ink = Color(0xff122935)
        val amber = Color(0xffffd27a)
        val rail = preview.rail
        fun stroke(a: Vec3, b: Vec3, width: Float, color: Color, effect: PathEffect? = null) {
            val u = proj.screen(a) ?: return
            val v = proj.screen(b) ?: return
            drawLine(color,u,v,width,StrokeCap.Round,effect)
        }
        val posts = preview.posts
        if (session.shaping) {
            // The net lies on the ground, so the house stands before what is behind it.
            val house = cover.seen { proj.screen(it) }
            for (line in preview.net) {
                val seen = line.map { p -> proj.screen(p)?.takeIf { !house.hides(it) } }
                for (i in 1 until seen.size) drawLine(mint.copy(alpha = 0.42f), seen[i - 1] ?: continue, seen[i] ?: continue, 1.1.dp.toPx(), StrokeCap.Round)
            }
        }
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
        for ((lane, half) in preview.lanes) for (i in 1 until lane.size) {
            val v = (lane[i] - lane[i - 1]).copy(y = 0.0)
            val across = Vec3(v.z, 0.0, -v.x) * (half / v.length.coerceAtLeast(1e-6))
            for (side in listOf(across, across * -1.0)) stroke(lane[i - 1] + side, lane[i] + side, 1.3.dp.toPx(), amber.copy(alpha = 0.85f))
        }
        // What the finger is drawn to: thin lines a little longer than what they join, a square at a right angle, ticks on equal sides.
        val dash = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))
        for (m in session.marks) {
            val v = (m.b - m.a).normalized()
            val a = preview.on(m.a) + rail; val b = preview.on(m.b) + rail
            when (m.kind) {
                PlotSnap.Kind.EQUAL -> {
                    val c = (a + b) * 0.5; val across = Vec3(-v.z, 0.0, v.x)
                    for (d in listOf(-0.12, 0.12)) stroke(c + v * d - across * 0.35, c + v * d + across * 0.35, 2.dp.toPx(), amber)
                }
                PlotSnap.Kind.MIDDLE -> { val c = (a + b) * 0.5; val across = Vec3(-v.z, 0.0, v.x); stroke(c - across, c + across, 1.6.dp.toPx(), amber) }
                else -> {
                    val on = if (m.kind == PlotSnap.Kind.SQUARE) 0.0 else 3.0
                    stroke(a - v * on, b + v * 3.0, 1.4.dp.toPx(), amber, dash)
                }
            }
        }
        val squares = session.marks.filter { it.kind == PlotSnap.Kind.SQUARE }
        for ((x, y) in squares.zipWithNext()) if ((x.a - y.a).length < 1e-6) {
            val c = preview.on(x.a) + rail; val u = (x.b - x.a).normalized() * 0.7; val v = (y.b - y.a).normalized() * 0.7
            stroke(c + u, c + u + v, 1.6.dp.toPx(), amber); stroke(c + v, c + u + v, 1.6.dp.toPx(), amber)
        }
        if (typing != null && !plot.round && maxOf(typing.a, typing.b) < plot.corners.size)
            stroke(preview.on(plot.corner(typing.a)) + rail, preview.on(plot.corner(typing.b)) + rail, 1.6.dp.toPx(), amber, dash)

        val spots = preview.spots(session, proj, PlotStage.window(size.width.roundToInt(), size.height.roundToInt(), insets, 0f), gap)
        // Past its limit a handle gives a little under the finger, ever less, and goes no further.
        val give = session.strain.let { s -> if (s.length < 0.01 || !session.pulling) Vec3.ZERO else s * (0.7 / (0.7 + s.length) * 0.6) }
        val arrows = preview.arrows(session, proj, 1.dp.toPx())
        // The rim of the brush on the ground, and a line up as high as it reaches there.
        session.stroking?.let { at ->
            val rim = List(41) { i -> val a = i * Math.PI / 20; preview.on(at + Vec3(kotlin.math.cos(a), 0.0, kotlin.math.sin(a)) * session.reach.toDouble()) + Vec3.UP * 0.07 }
            for ((a, b) in rim.zipWithNext()) stroke(a, b, 2.4.dp.toPx(), amber)
            for (ring in preview.rings(at, session.reach.toDouble())) for ((a, b) in ring.zipWithNext()) stroke(a, b, 1.2.dp.toPx(), amber.copy(alpha = 0.7f))
        }
        val eye = eye()
        val sight = Sight { proj.screen(it) }
        paint.run {
            for (s in spots.sortedByDescending { (it.place - eye).length }) {
                val on = s.handle == chosen
                val colour = if (on) mint else Color.White
                val at = if (on) s.place + give else s.place
                if (on && give.length > 0.0) stroke(s.place, at, 2.dp.toPx(), amber)
                val unit = 1.dp.toPx() / AxisSight.scale(sight, at)
                val along = preview.line(s.handle)
                when (s.handle.kind) {
                    // A knob on its own post.
                    PlotHandle.Kind.DRIVE, PlotHandle.Kind.PATH -> proj.screen(at)?.let { p -> ball(p, 9.dp.toPx(), if (on) mint else amber, 1f) }
                    PlotHandle.Kind.CORNER, PlotHandle.Kind.KNOT, PlotHandle.Kind.FAR, PlotHandle.Kind.HUMP -> proj.screen(at)?.let { p ->
                        ball(p, 11.dp.toPx(), colour, 1f)
                        if (s.handle.kind != PlotHandle.Kind.HUMP) numbers.getOrNull(s.handle.index)?.let { drawText(it, topLeft = p - Offset(it.size.width / 2f, it.size.height / 2f)) }
                    }
                    // A bar that lies on the fence.
                    PlotHandle.Kind.SIDE, PlotHandle.Kind.BANK, PlotHandle.Kind.SHORE -> rod(proj, eye, at - along * (19 * unit), at + along * (19 * unit), along, 4.6 * unit, colour, 1f)
                    // A leaf that stands in its opening.
                    PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> {
                        val wide = (if (s.handle.kind == PlotHandle.Kind.GATE) 17 else 10) * unit
                        val across = along cross Vec3.UP
                        val points = List(8) { k -> at + along * (if (k and 1 == 0) -wide else wide) + Vec3.UP * (if (k and 2 == 0) -9 * unit else 9 * unit) + across * (if (k and 4 == 0) -1.8 * unit else 1.8 * unit) }
                        body(proj, eye, points, GizmoPaint.CUBE, colour, 1f)
                    }
                }
            }
            for (a in arrows.sortedByDescending { (it.tip - eye).length }) {
                val unit = 1.dp.toPx() / AxisSight.scale(sight, a.from)
                val neck = a.tip + give - a.way * (16 * unit)
                rod(proj, eye, a.from + give, neck, a.way, 2.4 * unit, mint, 1f)
                cone(proj, eye, neck, a.way, 7.2 * unit, 16 * unit, mint, 1f)
            }
        }
        val pad = 7.dp.toPx()
        val sizes = measuredWords.mapValues { (_, t) -> Size(t.size.width+2*pad, t.size.height+pad) }
        // A side too short for a handle still says how long it is, where there is room.
        val bearers = spots.filter { it.handle in sizes } + sizes.keys.filter { h -> spots.none { it.handle == h } }.mapNotNull { h ->
            val at = preview.anchor(h)
            val p = proj.screen(at) ?: return@mapNotNull null
            val q = proj.screen(at + preview.out(h)) ?: return@mapNotNull null
            HandleSpot(h, p, (q - p) / (q - p).getDistance().coerceAtLeast(0.01f))
        }
        val labels = PlotHandles.labels(bearers, sizes, chosen, PlotStage.window(size.width.roundToInt(), size.height.roundToInt(), insets, 6.dp.toPx()), 16.dp.toPx(),
            spots.map { it.at } + arrows.flatMap { a -> List(4) { a.foot + (a.head - a.foot) * (it / 3f) } })
        session.stage.labels = labels
        for (label in labels) {
            val on = label.handle == chosen
            val held = session.numberOf(label.handle)?.let(session::isTyped) == true && typed.isNotEmpty()
            drawRoundRect(if (on) ink else ink.copy(alpha=0.72f),label.box.topLeft,label.box.size,CornerRadius(label.box.height/2))
            if (on || held) drawRoundRect(if (on) mint else amber.copy(alpha = 0.8f),label.box.topLeft,label.box.size,CornerRadius(label.box.height/2),style = Stroke(1.4.dp.toPx()))
            drawText(measuredWords.getValue(label.handle),topLeft = label.box.topLeft+Offset(pad,pad/2))
        }
    }
}

@Composable
internal fun BoxScope.PlotPanel(session: PlotSession, onSnap: (Boolean) -> Unit, onEnd: (Plot?) -> Unit, measured: (Int) -> Unit) {
    val windowHeight = LocalConfiguration.current.screenHeightDp.dp
    val said = LocalTouchSound.current
    Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { measured(it.height) }
        .navigationBarsPadding().padding(12.dp)) {
        GlassSurface(Modifier.widthIn(max = 480.dp), reading = true, bright = LocalSceneBright.current) {
            val typing = session.typing
            if (typing != null) PlotKeys(session, typing)
            else Column(Modifier.fillMaxWidth().heightIn(max = (windowHeight * 0.55f).coerceAtLeast(200.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
                PlotHead(session, onSnap)
                LandSwitch(session)
                // Only the middle scrolls in a low window: the way out and the way to save are always there.
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(stringResource(session.notice ?: hint(session)), Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (session.notice == null) glassMuted() else glassInk(), style = MaterialTheme.typography.bodySmall)
                    if (session.brush != null) BrushRows(session)
                    else {
                        ChosenRow(session)
                        HandleRow(session)
                    }
                    if (session.shaping) UnevenSwitch(session)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onEnd(null) }, modifier = Modifier.heightIn(min = Sizes.touch)) {
                        Text(stringResource(R.string.plot_cancel), color = glassInk(), maxLines = 1)
                    }
                    TextButton(onClick = { said(Touch.UNDO); session.undo() }, enabled = session.canUndo, modifier = Modifier.heightIn(min = Sizes.touch)) {
                        Text(stringResource(R.string.plot_undo), color = if (session.canUndo) glassInk() else glassMuted().copy(alpha = 0.5f), maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { onEnd(session.settled) }, modifier = Modifier.heightIn(min = Sizes.touch), colors = ButtonDefaults.buttonColors(
                        containerColor = glassAction(), contentColor = glassOnAction())) {
                        Text(stringResource(R.string.plot_save), maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun hint(session: PlotSession) = when {
    session.brush != null -> R.string.plot_hint_sculpt
    session.shaping -> R.string.plot_hint_land
    session.draft.round -> R.string.plot_hint_oval
    session.chosen.kind == PlotHandle.Kind.DRIVE || session.chosen.kind == PlotHandle.Kind.PATH -> R.string.plot_hint_start
    session.chosen.kind == PlotHandle.Kind.GATE || session.chosen.kind == PlotHandle.Kind.WICKET -> R.string.plot_hint_gate
    else -> R.string.plot_hint
}

/** The name, what the plot measures now, and the magnet. */
@Composable
private fun PlotHead(session: PlotSession, onSnap: (Boolean) -> Unit) {
    val draft = session.draft
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.plot_title), style = MaterialTheme.typography.titleMedium, color = glassInk(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val spoken = stringResource(R.string.plot_size_spoken, draft.area, draft.area / 100, draft.perimeter)
            Text(stringResource(R.string.plot_size, draft.area, draft.area / 100, draft.perimeter), Modifier.semantics { contentDescription = spoken },
                style = MaterialTheme.typography.bodyMedium, color = glassInk(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        com.buildplan.preview.ui.edit.MagnetSwitch(session.snapping, named = false) { onSnap(it) }
    }
}

/** What the hands are on: the line of the fence, how high its corners stand, or the ground itself. */
@Composable
private fun LandSwitch(session: PlotSession) {
    val now = if (session.brush != null) 2 else if (session.shaping) 1 else 0
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(15.dp)).background(glassFill()), verticalAlignment = Alignment.CenterVertically) {
        for ((i, name) in listOf(R.string.plot_mode_shape, R.string.plot_mode_land, R.string.plot_mode_sculpt).withIndex()) {
            val on = now == i
            Box(Modifier.weight(1f).heightIn(min = Sizes.touch).padding(3.dp).clip(RoundedCornerShape(12.dp)).background(if (on) glassAction() else Color.Transparent)
                .clickable(role = Role.Tab) { if (i == 2) { if (!on) session.sculpt(Sculpt.Brush.FILL) } else session.shapeLand(i == 1) }.semantics { selected = on }, contentAlignment = Alignment.Center) {
                Text(stringResource(name), color = if (on) glassOnAction() else glassInk(),
                    style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Filling up, taking away and smoothing, how wide the brush is and how fast it works (OWNER, 1434). */
@Composable
private fun BrushRows(session: PlotSession) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((brush, name) in listOf(Sculpt.Brush.FILL to R.string.plot_brush_fill, Sculpt.Brush.TAKE to R.string.plot_brush_take, Sculpt.Brush.SMOOTH to R.string.plot_brush_smooth)) {
            val on = session.brush == brush
            Box(Modifier.weight(1f).heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(if (on) glassAccent().copy(alpha = 0.22f) else glassFill())
                .clickable(role = Role.RadioButton) { session.sculpt(brush) }.semantics { selected = on }, contentAlignment = Alignment.Center) {
                Text(stringResource(name), color = if (on) glassAccent() else glassInk(), style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    BrushSlider(stringResource(R.string.plot_brush_size), stringResource(R.string.plot_metres, session.reach * 2.0), session.reach, 0.6f..4f) { session.reach = it }
    BrushSlider(stringResource(R.string.plot_brush_force), stringResource(R.string.plot_percent, (session.force * 100).roundToInt()), session.force, 0f..1f) { session.force = it }
}

@Composable
private fun BrushSlider(name: String, said: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(64.dp), color = glassInk(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Slider(value, onChange, Modifier.weight(1f).heightIn(min = Sizes.touch).semantics { contentDescription = name; stateDescription = said }, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = glassAccent(), activeTrackColor = glassAccent()))
        Text(said, Modifier.width(56.dp), color = glassMuted(), style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
    }
}

/** The ground as the land lies, or level like a table. */
@Composable
private fun UnevenSwitch(session: PlotSession) {
    val on = session.draft.relief.uneven
    Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).toggleable(on, role = Role.Switch) { session.chooseUneven(it) }, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.plot_uneven), Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = glassAccent()))
    }
}

/** The numbers of what is chosen, each to be typed, and what can be done with it. */
@Composable
private fun ChosenRow(session: PlotSession) {
    val draft = session.draft
    val h = session.chosen
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when (h.kind) {
            PlotHandle.Kind.CORNER -> if (!draft.round && h.index < draft.corners.size) {
                NumberChip(session, PlotNumber.Angle(h.index), stringResource(R.string.plot_angle))
                val n = draft.corners.size
                for (k in 0 until n) if (k != h.index && k != (h.index + 1) % n && k != (h.index + n - 1) % n)
                    NumberChip(session, PlotNumber.Diagonal(h.index, k), stringResource(R.string.plot_diagonal, h.index + 1, k + 1))
                ActionChip(stringResource(R.string.plot_corner_remove), enabled = n > 3) { session.removeCorner() }
            }
            PlotHandle.Kind.SIDE -> if (h.index < draft.sides) {
                if (!draft.round) NumberChip(session, PlotNumber.Length(h.index), stringResource(R.string.plot_length))
                NumberChip(session, PlotNumber.Setback(h.index), stringResource(R.string.plot_setback))
                ActionChip(stringResource(R.string.plot_corner_add)) { session.addCorner(h.index) }
                if (abs(session.askew(h.index)) > 0.02) ActionChip(stringResource(R.string.plot_straighten)) { session.straighten(h.index) }
            }
            PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> {
                val gate = h.kind == PlotHandle.Kind.GATE
                val side = (if (gate) session.ways().gate else session.ways().wicket)?.side ?: 0
                if (!draft.round) NumberChip(session, PlotNumber.Place(gate), stringResource(R.string.plot_from_corner, side + 1))
                ActionChip(stringResource(if (gate) R.string.plot_gate_ahead else R.string.plot_wicket_ahead), enabled = (if (gate) draft.gate else draft.wicket) != null) { session.ahead(gate) }
            }
            PlotHandle.Kind.DRIVE, PlotHandle.Kind.PATH -> {
                val car = h.kind == PlotHandle.Kind.DRIVE
                ActionChip(stringResource(if (car) R.string.plot_start_garage else R.string.plot_start_door), enabled = (if (car) draft.driveFrom else draft.pathFrom) != null) { session.startFound(car) }
                ActionChip(stringResource(if (car) R.string.plot_gate_ahead_start else R.string.plot_wicket_ahead_start), enabled = (if (car) draft.gate else draft.wicket) != null) { session.ahead(car) }
            }
            else -> {
                ActionChip(stringResource(R.string.plot_lower)) { session.raise(h, -0.25) }
                ActionChip(stringResource(R.string.plot_raise)) { session.raise(h, 0.25) }
                ActionChip(stringResource(if (h.kind == PlotHandle.Kind.HUMP) R.string.plot_hump_remove else R.string.plot_flatten),
                    enabled = h.kind == PlotHandle.Kind.HUMP || abs(session.height(h) ?: 0.0) > 0.005) { session.flatten(h) }
                NumberChip(session, PlotNumber.Beyond, stringResource(R.string.plot_beyond))
                ActionChip(stringResource(R.string.plot_beyond_less), enabled = draft.relief.beyond > 0) { session.widen(draft.relief.beyond - 1) }
                ActionChip(stringResource(R.string.plot_beyond_more), enabled = draft.relief.beyond < com.buildplan.preview.presentation.Relief.FURTHEST) { session.widen(draft.relief.beyond + 1) }
                if (!draft.relief.level) ActionChip(stringResource(R.string.plot_flatten_all)) { session.flattenAll() }
            }
        }
    }
}

@Composable
private fun NumberChip(session: PlotSession, n: PlotNumber, name: String) {
    val v = session.value(n) ?: return
    val typed = session.isTyped(n)
    val degrees = n is PlotNumber.Angle
    val said = stringResource(if (degrees) R.string.plot_degrees else R.string.plot_metres, v)
    val state = if (typed) stringResource(R.string.plot_typed) else ""
    val press = stringResource(R.string.plot_type)
    Row(Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(glassFill()).clickable(role = Role.Button, onClickLabel = press) { session.typeInto(n) }
        .semantics(mergeDescendants = true) { if (typed) stateDescription = state }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = glassMuted(), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Spacer(Modifier.width(7.dp))
        Text((if (typed) stringResource(R.string.plot_typed_sign) + " " else "") + said, color = glassInk(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
private fun ActionChip(name: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = Sizes.touch), contentPadding = PaddingValues(horizontal = 14.dp)) {
        Text(name, color = if (enabled) glassAccent() else glassMuted().copy(alpha = 0.5f), maxLines = 1)
    }
}

/** Everything there is on the fence, for whoever cannot take hold of it on the picture, and the ready-made shapes at the end. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HandleRow(session: PlotSession) {
    val draft = session.draft
    val shapes = stringArrayResource(R.array.plot_shapes)
    val steps = stringArrayResource(R.array.plot_steps)
    val add = stringResource(R.string.plot_corner_add)
    val remove = stringResource(R.string.plot_corner_remove)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        for (h in session.handles()) key(h) {
            val active = h == session.chosen
            val seen = remember { BringIntoViewRequester() }
            LaunchedEffect(active) { if (active) seen.bringIntoView() }
            val name = handleName(draft, h)
            val actions = when (h.kind) {
                PlotHandle.Kind.CORNER, PlotHandle.Kind.DRIVE, PlotHandle.Kind.PATH -> listOf(steps[0] to Vec3(-0.5, 0.0, 0.0), steps[1] to Vec3(0.5, 0.0, 0.0), steps[2] to Vec3(0.0, 0.0, -0.5), steps[3] to Vec3(0.0, 0.0, 0.5))
                PlotHandle.Kind.SIDE -> listOf(steps[4] to Vec3(0.5, 0.0, 0.0), steps[5] to Vec3(-0.5, 0.0, 0.0))
                PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> listOf(steps[6] to Vec3(0.5, 0.0, 0.0), steps[7] to Vec3(-0.5, 0.0, 0.0))
                else -> listOf(steps[8] to Vec3(0.0, 0.25, 0.0), steps[9] to Vec3(0.0, -0.25, 0.0))
            }
            TextButton(onClick = { session.choose(h) }, modifier = Modifier.heightIn(min = Sizes.touch).widthIn(min = Sizes.touch).bringIntoViewRequester(seen).semantics {
                selected = active
                contentDescription = name
                // The same work as the handles, for whoever cannot drag them.
                customActions = actions.map { (label, by) -> CustomAccessibilityAction(label) { session.nudge(h, by); true } } + when (h.kind) {
                    PlotHandle.Kind.SIDE -> listOf(CustomAccessibilityAction(add) { session.addCorner(h.index) })
                    PlotHandle.Kind.CORNER -> listOf(CustomAccessibilityAction(remove) { session.removeCorner(h.index) })
                    else -> emptyList()
                }
            }) {
                Text(when { h.kind == PlotHandle.Kind.CORNER || h.kind == PlotHandle.Kind.KNOT -> "${h.index + 1}"; h.kind == PlotHandle.Kind.BANK -> "${h.index + 1}–${(h.index + 1) % draft.knots.size + 1}"; h.kind == PlotHandle.Kind.SIDE && !draft.round -> "${h.index + 1}–${(h.index + 1) % draft.corners.size + 1}"; else -> name },
                    color = if (active) glassAccent() else glassInk(), fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    textDecoration = if (active) TextDecoration.Underline else null, maxLines = 1)
            }
        }
        if (session.shaping) return@Row
        Spacer(Modifier.width(10.dp))
        shapes.forEachIndexed { i, name ->
            val shape = PlotShape.entries[i]
            val active = if (shape == PlotShape.RECTANGLE) !draft.round && !draft.irregular && draft.shape != PlotShape.SQUARE else draft.shape == shape
            TextButton(onClick = { session.preset(shape) }, modifier = Modifier.heightIn(min = Sizes.touch).semantics { selected = active }) {
                Text(name,color = if (active) glassAccent() else glassMuted(), maxLines = 1)
            }
        }
    }
}

/** A number typed on the app's own keypad. The first figure takes the place of the number there is; "Gotowe" sets it. */
@Composable
private fun PlotKeys(session: PlotSession, n: PlotNumber) {
    val old = session.value(n) ?: 0.0
    val degrees = n is PlotNumber.Angle
    val name = when (n) {
        is PlotNumber.Length -> stringResource(R.string.plot_length) + " " + handleName(session.draft, PlotHandle(PlotHandle.Kind.SIDE, n.side))
        is PlotNumber.Setback -> handleName(session.draft, PlotHandle(PlotHandle.Kind.SIDE, n.side)) + ": " + stringResource(R.string.plot_setback_long)
        is PlotNumber.Angle -> stringResource(R.string.plot_angle) + ", " + handleName(session.draft, PlotHandle(PlotHandle.Kind.CORNER, n.corner))
        is PlotNumber.Diagonal -> stringResource(R.string.plot_diagonal, n.a + 1, n.b + 1)
        is PlotNumber.Place -> stringResource(if (n.gate) R.string.plot_gate else R.string.plot_wicket) + ": " +
            stringResource(R.string.plot_from_corner, ((if (n.gate) session.ways().gate else session.ways().wicket)?.side ?: 0) + 1)
        is PlotNumber.Beyond, is PlotNumber.Height -> stringResource(R.string.plot_beyond)
    }
    val aids = rememberKeyAids()
    // The pad writes into a text the desk owns; of the cost it was made for only that text is used here.
    val desk = remember(n) { KeyDesk(CostDraft(null, java.time.LocalDate.now()), KeyTarget.QUANTITY, replacing = false) }
    val field = remember(desk) { checkNotNull(desk.fieldOf(KeyTarget.QUANTITY)) }
    val text = field.text.toString()
    val typed = text.replace(',', '.').replace(" ", "").toDoubleOrNull()
    // The pad's own "Gotowe" closes the desk: the number is set, or the pad stays with the reason why not.
    LaunchedEffect(desk.target) {
        if (desk.target != null) return@LaunchedEffect
        if (text.isEmpty() || typed != null && session.type(n, typed)) session.typeInto(null) else desk.open(KeyTarget.QUANTITY)
    }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f).semantics { heading() }, color = glassInk(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = { session.typeInto(null) }, modifier = Modifier.heightIn(min = Sizes.touch)) { Text(stringResource(R.string.plot_cancel), color = glassInk(), maxLines = 1) }
        }
        val was = stringResource(if (degrees) R.string.plot_degrees else R.string.plot_metres, old)
        val figures = if (degrees) stringResource(R.string.plot_figures_degrees, old) else stringResource(R.string.plot_figures, old)
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.Bottom) {
            Text(text.ifEmpty { figures }, Modifier.weight(1f).semantics { contentDescription = text.ifEmpty { was }; liveRegion = LiveRegionMode.Polite },
                color = if (session.notice != null) glassError() else if (text.isEmpty()) glassMuted().copy(alpha = 0.6f) else glassInk(),
                style = Measure.amount.copy(fontSize = 36.sp, lineHeight = 42.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(if (degrees) R.string.plot_unit_degrees else R.string.plot_unit), color = glassMuted(), style = Measure.amountUnit)
        }
        Text(session.notice?.let { stringResource(it) } ?: stringResource(R.string.plot_was, was), Modifier.padding(horizontal = 18.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = if (session.notice != null) glassError() else glassMuted(), style = MaterialTheme.typography.bodyMedium, minLines = 1, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val low = LocalConfiguration.current.screenHeightDp < 480
        KeyPad(desk, onSystem = {}, spoken = aids.accessibility, modifier = Modifier.fillMaxWidth().height(KeyPadSize.strip + KeyPadSize.foot + (if (low) KeyPadSize.rowLow else KeyPadSize.row) * 4))
    }
}
