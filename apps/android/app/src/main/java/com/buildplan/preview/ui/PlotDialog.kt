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
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.Offset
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
    private val x = plot.width/2 - rim
    private val z = plot.depth/2 - rim
    private val c = origin + Vec3(plot.offsetX, 0.0, plot.offsetZ)
    val rail = Vec3.UP * 1.29
    val handles = listOf(c + Vec3(-x,0.0,0.0), c + Vec3(x,0.0,0.0),
        c + Vec3(0.0,0.0,-z), c + Vec3(0.0,0.0,z)).map { it + rail }
    val posts = buildList {
        if (plot.round) {
            val n = ceil(2*PI*max(x,z)/2.45).toInt().coerceIn(24,128)
            for (i in 0 until n) add(origin + plot.oval(2*PI*i/n, rim))
        } else {
            val corners = listOf(Vec3(-x,0.0,-z),Vec3(x,0.0,-z),Vec3(x,0.0,z),Vec3(-x,0.0,z))
            for (i in corners.indices) {
                val a = corners[i]
                val delta = corners[(i+1)%4] - a
                val count = ceil(delta.length/2.45).toInt().coerceAtLeast(1)
                for (j in 0 until count) add(c+a+delta*(j.toDouble()/count))
            }
        }
    }

    fun near(p: Offset, projection: SceneProjection, tolerance: Float): Boolean {
        for (dy in listOf(Vec3.ZERO, rail)) for (i in posts.indices) {
            val a = projection.screen(posts[i]+dy) ?: continue
            val b = projection.screen(posts[(i+1)%posts.size]+dy) ?: continue
            val v = b-a
            val w = p-a
            val t = ((v.x*w.x+v.y*w.y)/v.getDistanceSquared().coerceAtLeast(1f)).coerceIn(0f,1f)
            if ((w-v*t).getDistance() <= tolerance) return true
        }
        return false
    }
}

private fun SceneProjection.screen(p: Vec3) = project<Offset?>(p, { null }) { x, y -> Offset(x,y) }

internal fun Modifier.holdPlotEdge(model: PreviewViewModel, enabled: Boolean) =
    pointerInput(model, enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val lot = model.garden ?: return@awaitEachGesture
            val sc = lot.scenery
            val rim = FencePreview(lot.spec, Vec3(sc.centreX, sc.groundY, sc.centreZ))
            val projection = SceneProjection(model.camera, model.poseAt(System.currentTimeMillis()),
                size.width, size.height, model.contentInsets)
            if (!rim.near(first.position, projection, 30.dp.toPx())) return@awaitEachGesture
            val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                do {
                    val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                    val p = changes.singleOrNull()
                } while (p != null && p.pressed && p.id == first.id &&
                    (p.position - first.position).getDistance() <= viewConfiguration.touchSlop)
                true
            }
            if (cancelled == null) model.beginPlot()
        }
    }

@Composable
internal fun BoxScope.PlotEditor(model: PreviewViewModel, scene: ModelScene, insets: ContentInsets, measured: (Int) -> Unit) {
    val garden = model.garden ?: return
    val line = remember(scene) { FenceLine(scene) }
    val origin = remember(garden) { with(garden.scenery) { Vec3(centreX,groundY,centreZ) } }
    var draft by remember(garden) { mutableStateOf(garden.spec) }
    var frame by remember { mutableStateOf(draft) }
    var edge by remember { mutableIntStateOf(0) }
    var numeric by remember { mutableStateOf(false) }
    val sides = stringArrayResource(R.array.plot_edges)
    val shapes = stringArrayResource(R.array.plot_shapes)
    val preview = remember(draft) { FencePreview(draft, origin) }
    val current by rememberUpdatedState(preview)
    androidx.activity.compose.BackHandler { model.endPlot() }
    LaunchedEffect(frame, insets) { if (insets.bottom > 0) model.framePlot(frame, insets) }
    Canvas(Modifier.fillMaxSize().pointerInput(scene) {
        var anchor: Vec3? = null
        var start = current
        var fixed: SceneProjection? = null
        detectDragGestures(
            onDragStart = { p ->
                start = current
                val proj = model.statisticsProjection(size.width, size.height)
                val nearest = start.handles.map { h ->
                    proj.screen(h)?.let { (it-p).getDistance() } ?: Float.MAX_VALUE
                }
                val best = nearest.indices.minBy { nearest[it] }
                if (nearest[best] < 44.dp.toPx()) {
                    edge = best
                    fixed = proj
                    anchor = proj.onPlane(p.x, p.y, start.handles[best].y)
                }
            },
            onDragEnd = { anchor = null; frame = draft },
            onDragCancel = { anchor = null; draft = frame },
        ) { change, _ ->
            val from = anchor ?: return@detectDragGestures
            val p = change.position
            val d = (fixed?.onPlane(p.x, p.y, from.y) ?: return@detectDragGestures) - from
            draft = line.move(start.plot, edge, when(edge) { 0 -> -d.x; 1 -> d.x; 2 -> -d.z; else -> d.z })
            change.consume()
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
        preview.handles.forEachIndexed { i, p ->
            val direction = if (i<2) Vec3(0.0,0.0,1.0) else Vec3(1.0,0.0,0.0)
            val pos = proj.screen(p) ?: return@forEachIndexed
            val v = (proj.screen(p+direction) ?: return@forEachIndexed) - pos
            val half = v * (19.dp.toPx()/v.getDistance().coerceAtLeast(0.1f))
            drawLine(ink,pos-half,pos+half,10.dp.toPx(),StrokeCap.Round)
            drawLine(if (edge==i) mint else Color.White,pos-half,pos+half,6.dp.toPx(),StrokeCap.Round)
        }
    }
    val distance = line.clearance(draft,edge)
    Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { measured(it.height) }
        .navigationBarsPadding().padding(12.dp)) {
        GlassSurface(Modifier.widthIn(max = 480.dp), reading = true, bright = LocalSceneBright.current) {
            Column(Modifier.fillMaxWidth().heightIn(max = 224.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.plot_title), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, color = glassInk())
                    Text(stringResource(R.string.plot_size,draft.width,draft.depth),
                        style = MaterialTheme.typography.titleMedium, color = glassInk())
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    shapes.forEachIndexed { i, name ->
                        val active = draft.shape.ordinal==i || (i==2 && draft.shape==PlotShape.CUSTOM)
                        TextButton(onClick = {
                            if (!active || draft.round) {
                                draft = Plot.preset(scene.bounds, PlotShape.entries[i])
                                frame = draft
                            }
                        }, modifier = Modifier.semantics { selected = active }) {
                            Text(name,color = if (active) glassAccent() else glassMuted())
                        }
                    }
                }
                Text(stringResource(R.string.plot_hint), color = glassMuted(), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    sides.forEachIndexed { i, name ->
                        TextButton(onClick = { edge = i; numeric = true }) {
                            Text(stringResource(R.string.plot_side,name,line.clearance(draft,i)),
                                color = if (i==edge) glassAccent() else glassInk())
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { model.endPlot() }) { Text(stringResource(R.string.plot_cancel), color = glassInk()) }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { model.endPlot(draft) }, colors = ButtonDefaults.buttonColors(
                        containerColor = glassAction(), contentColor = glassOnAction())) {
                        Text(stringResource(R.string.plot_save))
                    }
                }
            }
        }
    }
    if (numeric) {
        var value by remember { mutableStateOf(String.format(Locale.getDefault(),"%.1f",distance)) }
        val parsed = value.replace(',','.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
        val candidate = parsed?.let { line.set(draft,edge,it) }
        val ok = candidate != null && abs(line.clearance(candidate,edge) - parsed) <= 0.051
        LensControls {
            AlertDialog(modifier = Modifier.touchLens(), onDismissRequest = { numeric = false }, title = { Text(sides[edge]) },
                text = {
                    OutlinedTextField(value, { value = it }, singleLine = true, isError = !ok,
                        label = { Text(stringResource(R.string.plot_metres)) },
                        supportingText = { if (!ok && candidate != null) Text(stringResource(R.string.plot_side,
                            sides[edge],line.clearance(candidate,edge))) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                }, confirmButton = {
                    TextButton(enabled = ok, onClick = { draft = candidate ?: draft; frame = draft; numeric = false }) {
                        Text(stringResource(R.string.plot_save))
                    }
                }, dismissButton = { TextButton(onClick = { numeric = false }) { Text(stringResource(R.string.plot_cancel)) } })
        }
    }
}
