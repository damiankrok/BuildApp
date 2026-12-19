package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.buildplan.preview.R
import com.buildplan.preview.presentation.FenceLine
import com.buildplan.preview.presentation.LampTint
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotShape
import com.buildplan.preview.presentation.PresentationMode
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

@Composable
internal fun PlotDialog(model: PreviewViewModel, close: () -> Unit) {
    val house = model.scene ?: return
    val b = house.bounds
    val line = remember(house) { FenceLine(house) }
    var draft by remember(house) { mutableStateOf(model.garden?.spec ?: Plot.preset(b)) }
    var edge by remember { mutableIntStateOf(3) }
    val shapes = stringArrayResource(R.array.plot_shapes)
    val edges = stringArrayResource(R.array.plot_edges)
    val ink = Color(0xfff0f5f7)
    val muted = Color(0xffbdcbd3)
    val accent = Color(0xff8be1c8)
    val minRange = max(b.size.x, b.size.z) * 0.5 + 2.0
    var range by remember { mutableDoubleStateOf(max(minRange, maxOf(draft.west, draft.east, draft.rear, draft.front) + 2.0)) }
    fun fit() { range = max(minRange, maxOf(draft.west, draft.east, draft.rear, draft.front) + 2.0) }
    fun sideAt(p: Plot, at: Offset, w: Int, h: Int): Int {
        val scale = min(w,h) / (range*2)
        val x = (at.x - w/2f) / scale
        val z = (at.y - h/2f) / scale
        return (0..3).minBy { i ->
            val coord = when (i) { 0 -> -x; 1 -> x; 2 -> -z; else -> z }
            abs(coord - (p.side(i)-FenceLine.RIM))
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(14.dp),
            color = Color(0xff19242d), contentColor = ink, shape = RoundedCornerShape(26.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.plot_title), style = MaterialTheme.typography.titleLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlotShape.entries.forEach { kind ->
                        val active = kind == draft.shape
                        Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (active) accent else Color.White.copy(alpha = 0.08f))
                            .clickable(role = Role.RadioButton) {
                                draft = if (kind == PlotShape.CUSTOM) line.decode(draft.copy(shape = kind).encode()) else Plot.preset(b,kind)
                                fit()
                            }.semantics { selected = active }.padding(horizontal = 11.dp), contentAlignment = Alignment.Center) {
                            Text(shapes[kind.ordinal], color = if (active) Color(0xff112521) else ink, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                val radius = draft.east - FenceLine.RIM
                val width = draft.width - 2*FenceLine.RIM
                val depth = draft.depth - 2*FenceLine.RIM
                val area = if (draft.round) PI * radius * radius else width * depth
                Text(String.format(Locale.forLanguageTag("pl"), "%.1f × %.1f m   ·   %.0f m²", width, depth, area),
                    style = MaterialTheme.typography.titleMedium, color = accent)
                Canvas(Modifier.fillMaxWidth().height(223.dp).clip(RoundedCornerShape(16.dp))
                    .background(Color(0xff101b23))
                    .pointerInput(house) {
                        detectTapGestures { at -> edge = sideAt(draft,at,size.width,size.height) }
                    }.pointerInput(house) {
                        var start = draft
                        var drag = Offset.Zero
                        var scale = 1f
                        detectDragGestures(onDragStart = { at ->
                            start = draft
                            scale = (min(size.width,size.height) / (range*2)).toFloat()
                            edge = sideAt(start,at,size.width,size.height)
                            drag = Offset.Zero
                        }, onDragEnd = { fit() }, onDragCancel = { draft = start; fit() }) { change, delta ->
                            change.consume()
                            drag += delta
                            val amount = (if (edge < 2) drag.x else drag.y).toDouble() / scale
                            draft = line.move(start,edge,if (edge % 2 == 0) -amount else amount)
                        }
                    }) {
                    val k = (size.minDimension / (2 * range)).toFloat()
                    val l = center.x - (draft.west - FenceLine.RIM).toFloat()*k
                    val r = center.x + (draft.east - FenceLine.RIM).toFloat()*k
                    val t = center.y - (draft.rear - FenceLine.RIM).toFloat()*k
                    val f = center.y + (draft.front - FenceLine.RIM).toFloat()*k
                    val lawn = Color(0xff28514a)
                    if (draft.round) {
                        drawCircle(lawn, r-center.x)
                        drawCircle(accent, r-center.x, style = Stroke(1.5.dp.toPx()))
                    } else {
                        drawRect(lawn, Offset(l,t),Size(r-l,f-t))
                        drawRect(accent, Offset(l,t),Size(r-l,f-t),style = Stroke(1.5.dp.toPx()))
                    }
                    // The drawing and the 3D fence use the same wall faces.
                    val centre = b.center
                    fun point(x: Double,z: Double) = center + Offset((x-centre.x).toFloat()*k,(z-centre.z).toFloat()*k)
                    val walls = line.walls.ifEmpty { listOf(line.outline) }
                    for (wall in walls) {
                        drawRect(Color(0xffdee9e6),point(wall.min.x,wall.min.z),
                            Size(max(1.5f,wall.size.x.toFloat()*k),max(1.5f,wall.size.z.toFloat()*k)))
                    }
                    for ((a,z) in line.anchors(draft,0.0)) {
                        drawLine(Color(0xffffcc83),point(a.x,a.z),point(z.x,z.z),3.dp.toPx())
                    }
                    listOf(Offset(l,center.y),Offset(r,center.y),Offset(center.x,t),Offset(center.x,f)).forEachIndexed { i, point ->
                        drawCircle(if (i==edge) Color(0xffffcc83) else ink, 6.dp.toPx(), point)
                    }
                }
                val margin = line.clearance(draft,edge)
                val label = when {
                    draft.round -> stringResource(R.string.plot_round_info)
                    margin < 0.001 -> stringResource(R.string.plot_wall_anchor,edges[edge])
                    else -> stringResource(R.string.plot_distance,edges[edge],margin)
                }
                Text(label, color = accent, style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (distance in listOf(0.0,0.5,1.0,3.0)) {
                        val active = !draft.round && abs(margin-distance)<0.001
                        TextButton(onClick = { draft = line.set(draft,edge,distance); fit() },
                            modifier = Modifier.heightIn(min=48.dp).semantics { selected = active },
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = if (active) accent else Color.White.copy(alpha=0.07f),
                                contentColor = if (active) Color(0xff112521) else ink)) {
                            Text(if (distance == 0.0) stringResource(R.string.plot_at_wall) else
                                String.format(Locale.forLanguageTag("pl"),"%.1f m",distance))
                        }
                    }
                }
                Text(stringResource(R.string.plot_hint), color = muted, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { edge = (edge + 1) % 4 }, modifier = Modifier.weight(1f)) {
                        Text(edges[edge] + "  ›", color = ink)
                    }
                    for (step in listOf(-0.5, 0.5)) TextButton(onClick = { draft = line.move(draft,edge,step); fit() }) {
                        Text(if (step < 0) "− 0,5 m" else "+ 0,5 m", color = accent)
                    }
                }
                if (!model.aliveOn || !model.viewer.presentation.showsScenery || model.viewer.presentation == PresentationMode.MODEL)
                    Text(stringResource(R.string.plot_activate), color = muted, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = close) { Text(stringResource(R.string.plot_cancel), color = ink) }
                    Button(onClick = { model.applyPlot(draft); close() },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xff132522))) {
                        Text(stringResource(R.string.plot_save))
                    }
                }
            }
        }
    }
}
