package com.buildplan.preview.ui.sketch

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.ui.CopyFault
import com.buildplan.preview.sketch.SketchDraft
import com.buildplan.preview.sketch.SketchHand
import com.buildplan.preview.sketch.SketchHole
import com.buildplan.preview.sketch.SketchLevel
import com.buildplan.preview.sketch.SketchPart
import com.buildplan.preview.sketch.SketchRoof
import com.buildplan.preview.sketch.SketchShapes
import com.buildplan.preview.ui.InkButton
import com.buildplan.preview.ui.LineButton
import com.buildplan.preview.ui.Measure
import com.buildplan.preview.ui.Palette
import com.buildplan.preview.ui.PillChip
import com.buildplan.preview.ui.Radius
import com.buildplan.preview.ui.SectionHeading
import com.buildplan.preview.ui.ShellIcons
import com.buildplan.preview.ui.Sizes
import com.buildplan.preview.ui.Space
import com.buildplan.preview.ui.StatusText
import com.buildplan.preview.ui.edit.EditDrawing
import com.buildplan.preview.ui.edit.EditDrawingView
import com.buildplan.preview.ui.edit.EditDrawings
import com.buildplan.preview.ui.edit.EditIcons
import com.buildplan.preview.ui.edit.EditNumbers
import com.buildplan.preview.ui.edit.EditUnit
import com.buildplan.preview.ui.edit.EditWords
import com.buildplan.preview.ui.edit.StepButton
import kotlin.math.abs

/**
 * A house drawn by its owner (1431): the plan with a finger, or over a picture of one, then the roof, and the engine
 * builds the rest. Two pages, so that the plan has the whole screen while it is drawn.
 */
@Composable
internal fun SketchScreen(model: SketchViewModel, picking: Boolean, onPicking: () -> Unit, onBack: () -> Unit, onOpenHouse: (String) -> Unit) {
    var roofPage by rememberSaveable { mutableStateOf(false) }
    var storey by rememberSaveable { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf<SketchTool>(SketchTool.Hand) }
    var chosen by remember { mutableStateOf<SketchPart?>(null) }
    var asking by remember { mutableStateOf<SizeAsked?>(null) }
    var clearing by remember { mutableStateOf(false) }
    /** Which storey the picture being chosen is of; kept while the phone's own picker is open. */
    var readTo by rememberSaveable { mutableIntStateOf(0) }
    val draft = model.draft
    val at = storey.coerceIn(0, draft.levels.lastIndex)
    val level = draft.levels[at]
    val busy = model.working != null
    val name = stringResource(R.string.sketch_house_name)
    LaunchedEffect(model.sheet, at) { chosen = null }
    LaunchedEffect(model.built) { model.built?.let { if (it.left.isEmpty()) { model.opened(); onOpenHouse(it.key) } } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) { roofPage = false; model.read(uri, readTo.coerceIn(0, model.draft.levels.lastIndex)) } }
    val choosePicture = { storey = 0; readTo = 0; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    LaunchedEffect(picking) { if (picking) { onPicking(); choosePicture() } }
    BackHandler(enabled = busy || roofPage || chosen != null) { if (busy) model.stop() else if (chosen != null) chosen = null else roofPage = false }

    Column(Modifier.fillMaxSize().background(Palette.Ground).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Tap(ShellIcons.back, stringResource(R.string.analyzer_back)) { if (roofPage) roofPage = false else onBack() }
            Text(stringResource(if (roofPage) R.string.sketch_title_roof else R.string.sketch_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Tap(EditIcons.undo, stringResource(R.string.sketch_undo), enabled = model.canUndo && !busy) { chosen = null; model.undo() }
            TextButton(onClick = { clearing = true }, enabled = !busy, modifier = Modifier.heightIn(min = Sizes.touch)) { Text(stringResource(R.string.sketch_new), color = Palette.InkMuted, maxLines = 1) }
        }
        if (!roofPage) {
            Storeys(draft, at, busy, onChoose = { storey = it; tool = SketchTool.Hand }, onAdd = { model.set(draft.copy(levels = draft.levels + upper(draft.levels.last()))); storey = draft.levels.size },
                onRemove = { model.set(draft.copy(levels = draft.levels.dropLast(1))); storey = draft.levels.lastIndex - 1 })
            Box(Modifier.weight(1f).fillMaxWidth()) {
                SketchCanvas(draft, at, model.pictures[at], tool, chosen, model.sheet, !busy, onChoose = { chosen = it }, onBegin = model::remember, onChange = { next -> model.level(at, { next }, step = false) }, label = stringResource(R.string.sketch_sheet))
                Said(model, Modifier.align(Alignment.TopCenter))
                if (busy) Working(model, Modifier.align(Alignment.Center))
            }
            Column(Modifier.fillMaxWidth().background(Palette.Raised).padding(vertical = Space.s)) {
                val part = chosen
                if (part != null && holds(level, part)) PartRow(model, at, level, part, onAsk = { asking = it }, onChoose = { chosen = it })
                else if (tool == SketchTool.Hand && level.walls.isEmpty() && level.openings.isEmpty() && at == 0 && model.pictures[0] == null) Shapes(onShape = { model.level(at, { l -> SketchHand.replaced(l, it) }) }, onPicture = choosePicture, enabled = !busy)
                else {
                    StatusText(stringResource(hint(tool)), Modifier.padding(horizontal = Space.l, vertical = Space.s))
                    if (tool == SketchTool.Hand) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        if (at > 0) LineButton(stringResource(R.string.sketch_storey_picture), { readTo = at; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy)
                        if (at > 0 && level.walls.isEmpty()) LineButton(stringResource(R.string.sketch_storey_like), { model.level(at, { l -> likeBelow(l, draft.levels[at - 1]) }) }, enabled = !busy && draft.levels[at - 1].walls.isNotEmpty())
                        if (level.walls.isNotEmpty()) LineButton(stringResource(R.string.sketch_ways), { model.findWays(at) }, enabled = !busy)
                    }
                }
                Tools(tool, stairs = at < draft.levels.lastIndex || draft.attic || draft.levels.size < 3, enabled = !busy) {
                    // Stairs lead somewhere: with no storey above there is one now, as large as this one.
                    if (it == SketchTool.Stair && at == draft.levels.lastIndex && !draft.attic) model.set(draft.copy(levels = draft.levels + upper(level)))
                    tool = it; chosen = null
                }
                InkButton(stringResource(R.string.sketch_next), onClick = { chosen = null; tool = SketchTool.Hand; roofPage = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = Space.l))
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.l).widthIn(max = Sizes.contentMax), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                RoofPage(draft, enabled = !busy, onSet = { model.set(it) }, onName = { model.set(draft.copy(name = it), step = false) })
                Said(model, Modifier)
            }
            Column(Modifier.fillMaxWidth().background(Palette.Raised).padding(horizontal = Space.l, vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                StatusText(stringResource(R.string.sketch_own_use))
                if (busy) Working(model, Modifier.fillMaxWidth()) else InkButton(stringResource(R.string.sketch_build), onClick = { model.build(name) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    asking?.let { a -> SizeDialog(a, onClose = { asking = null }) }
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false }, containerColor = Palette.Sheet,
        title = { Text(stringResource(R.string.sketch_clear_title)) }, text = { Text(stringResource(R.string.sketch_clear_body)) },
        confirmButton = { TextButton({ clearing = false; storey = 0; roofPage = false; chosen = null; tool = SketchTool.Hand; model.clear() }) { Text(stringResource(R.string.sketch_clear_yes), color = Palette.Ink) } },
        dismissButton = { TextButton({ clearing = false }) { Text(stringResource(R.string.analyzer_keep), color = Palette.InkMuted) } },
    )
    model.built?.takeIf { it.left.isNotEmpty() }?.let { house ->
        AlertDialog(
            onDismissRequest = { model.opened() }, containerColor = Palette.Sheet,
            title = { Text(stringResource(R.string.sketch_left_title)) },
            text = { Text(leftWords(house)) },
            confirmButton = { TextButton({ model.opened(); onOpenHouse(house.key) }) { Text(stringResource(R.string.sketch_left_open), color = Palette.Ink) } },
            dismissButton = { TextButton({ model.opened() }) { Text(stringResource(R.string.sketch_left_back), color = Palette.InkMuted) } },
        )
    }
}

/** A storey on the last one: the same outside walls, nothing inside yet. */
private fun upper(below: SketchLevel) = SketchLevel(below.outline)

/** The inside walls of the storey [below], with the doors in them, as far as they stand inside this one. */
private fun likeBelow(l: SketchLevel, below: SketchLevel): SketchLevel {
    val walls = below.walls.filter { SketchHand.inside(l.outline, (it.a + it.b) * 0.5) }
    return l.copy(walls = walls, openings = l.openings + below.openings.filter { it.kind == SketchHole.PASSAGE || it.kind == SketchHole.DOOR && walls.any { w -> val d = w.b - w.a; abs((it.at - w.a) cross d) / d.length < 0.1 && ((it.at - w.a) dot d) in 0.0..(d dot d) } })
}

private fun holds(l: SketchLevel, p: SketchPart) = when (p) {
    is SketchPart.Corner -> p.i < l.outline.size
    is SketchPart.Side -> p.i < l.outline.size
    is SketchPart.Wall -> p.i < l.walls.size
    is SketchPart.WallEnd -> p.i < l.walls.size
    is SketchPart.Opening -> p.i < l.openings.size
    SketchPart.Stair -> l.stair != null
}

@StringRes
private fun hint(t: SketchTool): Int = when (t) {
    SketchTool.Hand -> R.string.sketch_hint_hand
    SketchTool.Wall -> R.string.sketch_hint_wall
    is SketchTool.Put -> if (t.kind == SketchHole.PASSAGE) R.string.sketch_hint_passage else R.string.sketch_hint_put
    SketchTool.Stair -> R.string.sketch_hint_stair
}

@Composable
private fun leftWords(house: SketchHouse): String {
    val lines = house.left.map { n ->
        if (n.code != "SKETCH_LEFT_OUT") return@map EditWords.notices[n.code]?.let { stringResource(it) } ?: n.code
        val what = if (n.target == "STAIR") stringResource(R.string.sketch_tool_stair) else EditWords.additions[n.target]?.let { stringResource(it) } ?: n.target.orEmpty()
        stringResource(R.string.sketch_left_line, what, n.count ?: 1)
    }
    return lines.joinToString("\n")
}

@Composable
private fun Tap(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(Sizes.touch).semantics { contentDescription = label }, enabled = enabled) { Icon(icon, null, tint = if (enabled) Palette.Ink else Palette.InkFaint.copy(alpha = 0.4f), modifier = Modifier.size(Sizes.icon)) }
}

@Composable
private fun Said(model: SketchViewModel, modifier: Modifier) {
    val w = model.word ?: return
    val why = w.refusal?.let { EditWords.refusals[it] }?.let { stringResource(it) }
    Row(modifier.padding(Space.s).widthIn(max = 520.dp).background(Palette.Sheet, RoundedCornerShape(Radius.control)).border(1.dp, Palette.Hairline, RoundedCornerShape(Radius.control)).padding(start = Space.m).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        Text(listOfNotNull(stringResource(w.text), why).joinToString(" "), Modifier.weight(1f, fill = false).padding(vertical = Space.s), style = MaterialTheme.typography.bodyMedium, color = Palette.Ink)
        if (w.text == R.string.sketch_broken) CopyFault()
        Tap(ShellIcons.close, stringResource(R.string.analyzer_close)) { model.said() }
    }
}

@Composable
private fun Working(model: SketchViewModel, modifier: Modifier) {
    val work = model.working ?: return
    Row(modifier.background(Palette.Sheet, RoundedCornerShape(Radius.control)).padding(horizontal = Space.m, vertical = Space.s).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Palette.Accent)
        Text(stringResource(if (work == SketchWork.READING) R.string.sketch_reading else R.string.sketch_building), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = Palette.Ink)
        TextButton({ model.stop() }, Modifier.heightIn(min = Sizes.touch)) { Text(stringResource(R.string.analyzer_cancel), color = Palette.InkMuted) }
    }
}

@Composable
private fun Storeys(draft: SketchDraft, at: Int, busy: Boolean, onChoose: (Int) -> Unit, onAdd: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.l, vertical = Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        for (i in draft.levels.indices) PillChip(storeyName(i), i == at, { onChoose(i) }, enabled = !busy)
        if (draft.levels.size < 3) PillChip(stringResource(R.string.sketch_storey_add), false, onAdd, role = Role.Button, enabled = !busy, icon = EditIcons.plus)
        if (at > 0 && at == draft.levels.lastIndex) PillChip(stringResource(R.string.sketch_storey_remove), false, onRemove, role = Role.Button, enabled = !busy, icon = EditIcons.minus)
    }
}

@Composable
private fun storeyName(i: Int) = if (i == 0) stringResource(R.string.sketch_storey_ground) else stringResource(R.string.sketch_storey_upper, i)

private val shapes = listOf("M8 8H40V28H8Z", "M8 6H24V16H40V30H8Z", "M6 6H42V18H32V30H16V18H6Z", "M8 6H18V18H30V6H40V30H8Z").map { EditDrawing(it) }
private val shapeNames = listOf(R.string.sketch_shape_rectangle, R.string.sketch_shape_l, R.string.sketch_shape_t, R.string.sketch_shape_u)

@Composable
private fun Shapes(onShape: (List<com.buildplan.preview.sketch.SketchPoint>) -> Unit, onPicture: () -> Unit, enabled: Boolean) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        for ((i, d) in shapes.withIndex()) Picture(d, stringResource(shapeNames[i]), false, enabled) { onShape(SketchShapes.all[i]) }
        Picture(plan, stringResource(R.string.sketch_from_picture), false, enabled, onPicture)
    }
}

private val plan = EditDrawing("M5 5H43V31H5ZM5 25L16 15L25 23L32 18L43 27M34 12A2.5 2.5 0 1 0 34 11.9")
private val hand = EditDrawing("M24 6V30M12 18H36M24 6L20.5 9.5M24 6L27.5 9.5M24 30L20.5 26.5M24 30L27.5 26.5M12 18L15.5 14.5M12 18L15.5 21.5M36 18L32.5 14.5M36 18L32.5 21.5")
private val steps = EditDrawing("M7 31V26H15V20H23V14H31V8H41")

@Composable
private fun Tools(tool: SketchTool, stairs: Boolean, enabled: Boolean, onTool: (SketchTool) -> Unit) {
    val all = buildList {
        add(SketchTool.Hand); add(SketchTool.Wall)
        for (k in SketchHole.entries) add(SketchTool.Put(k))
        if (stairs) add(SketchTool.Stair)
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.l, vertical = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        for (t in all) {
            val (drawing, words) = when (t) {
                SketchTool.Hand -> hand to R.string.sketch_tool_hand
                SketchTool.Wall -> checkNotNull(EditDrawings.addition("PARTITION")) to R.string.sketch_tool_wall
                is SketchTool.Put -> checkNotNull(EditDrawings.addition(t.kind.name)) to EditWords.additions.getValue(t.kind.name)
                SketchTool.Stair -> steps to R.string.sketch_tool_stair
            }
            Picture(drawing, stringResource(words), t == tool, enabled) { onTool(t) }
        }
    }
}

@Composable
private fun Picture(d: EditDrawing, words: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.control)
    Column(
        Modifier.width(82.dp).selectable(on, enabled = enabled, role = Role.RadioButton, onClick = onClick).background(if (on) Palette.AccentWash else Palette.Sheet, shape).border(if (on) 1.5.dp else 1.dp, if (on) Palette.Accent else Palette.Hairline, shape).padding(Space.s),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        EditDrawingView(d, Modifier.width(44.dp))
        Text(words, style = MaterialTheme.typography.labelMedium, color = if (enabled) Palette.Ink else Palette.InkFaint, maxLines = 2, minLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
    }
}

/** A length to type: what it is now, and what happens to the new one. [rescale]: the whole plan may be made to fit it. */
private class SizeAsked(@StringRes val title: Int, val now: Double, val range: ClosedFloatingPointRange<Double>, val rescale: ((Double) -> Unit)? = null, val set: (Double) -> Unit)

/** The chosen part: what it measures, and what can be done with it. */
@Composable
private fun PartRow(model: SketchViewModel, storey: Int, l: SketchLevel, part: SketchPart, onAsk: (SizeAsked) -> Unit, onChoose: (SketchPart?) -> Unit) {
    val change = { f: (SketchLevel) -> SketchLevel -> model.level(storey, f) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.l), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        when (part) {
            is SketchPart.Side -> {
                val long = SketchHand.sideLength(l, part.i)
                Length(R.string.sketch_side, long, { by -> change { SketchHand.setSide(it, part.i, EditNumbers.clean(SketchHand.sideLength(it, part.i) + by)) } }) {
                    onAsk(SizeAsked(R.string.sketch_side, long, 0.5..60.0, rescale = if (model.pictures[0] != null) { v -> model.set(model.draft.scaled(v / long)) } else null) { v -> change { SketchHand.setSide(it, part.i, v) } })
                }
                LineButton(stringResource(R.string.sketch_side_step), { change { SketchHand.stepIn(it, part.i) }; onChoose(null) })
            }
            is SketchPart.Corner -> {
                Text(stringResource(R.string.sketch_corner), color = Palette.Ink, style = MaterialTheme.typography.bodyLarge)
                LineButton(stringResource(R.string.sketch_corner_remove), { change { SketchHand.removeCorner(it, part.i) }; onChoose(null) }, enabled = l.outline.size > 3)
            }
            is SketchPart.Wall, is SketchPart.WallEnd -> {
                val i = (part as? SketchPart.Wall)?.i ?: (part as SketchPart.WallEnd).i
                Text(stringResource(R.string.sketch_tool_wall) + " " + EditNumbers.say((l.walls[i].b - l.walls[i].a).length, EditUnit.METRE), color = Palette.Ink, style = MaterialTheme.typography.bodyLarge)
                LineButton(stringResource(R.string.analyzer_delete), { change { SketchHand.removeWall(it, i) }; onChoose(null) })
            }
            is SketchPart.Opening -> {
                val o = l.openings[part.i]
                Length(EditWords.additions.getValue(o.kind.name), o.width, { by -> change { SketchHand.setWidth(it, part.i, EditNumbers.clean((it.openings[part.i].width + by).coerceIn(0.4, 8.0))) } }) {
                    onAsk(SizeAsked(EditWords.additions.getValue(o.kind.name), o.width, 0.4..8.0) { v -> change { SketchHand.setWidth(it, part.i, v) } })
                }
                // Taken for a door, or for an open way: the one is made the other.
                if (o.kind.within) LineButton(stringResource(if (o.kind == SketchHole.DOOR) R.string.sketch_to_passage else R.string.sketch_to_door), {
                    change { it.copy(openings = it.openings.mapIndexed { j, x -> if (j == part.i) x.copy(kind = if (x.kind == SketchHole.DOOR) SketchHole.PASSAGE else SketchHole.DOOR) else x }) }
                })
                LineButton(stringResource(R.string.analyzer_delete), { change { it.copy(openings = it.openings.filterIndexed { j, _ -> j != part.i }) }; onChoose(null) })
            }
            SketchPart.Stair -> {
                Text(stringResource(R.string.sketch_tool_stair), color = Palette.Ink, style = MaterialTheme.typography.bodyLarge)
                LineButton(stringResource(R.string.sketch_stair_turn), { change { x -> x.copy(stair = x.stair?.let { SketchHand.stairTurned(x, it) }) } })
                LineButton(stringResource(R.string.analyzer_delete), { change { it.copy(stair = null) }; onChoose(null) })
            }
        }
    }
}

/** A length with a step down and up; the number itself opens the keypad. */
@Composable
private fun Length(@StringRes title: Int, value: Double, onStep: (Double) -> Unit, onType: () -> Unit) = Stepper(stringResource(title), EditNumbers.say("LENGTH", value), { n -> onStep(n * 0.1) }, onType)

@Composable
private fun Stepper(name: String, value: String, onStep: (Int) -> Unit, onType: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.padding(end = Space.s), color = Palette.Ink, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        StepButton(EditIcons.minus, stringResource(R.string.house_edit_less, name), true) { onStep(-it) }
        Box(Modifier.widthIn(min = 82.dp).heightIn(min = Sizes.touch).then(if (onType != null) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.house_edit_type), onClick = onType) else Modifier), contentAlignment = Alignment.Center) {
            Text(value, color = Palette.Ink, style = Measure.inline, maxLines = 1, softWrap = false)
        }
        StepButton(EditIcons.plus, stringResource(R.string.house_edit_greater, name), true) { onStep(it) }
    }
}

@Composable
private fun SizeDialog(a: SizeAsked, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val typed = EditNumbers.read(text, "LENGTH", EditUnit.METRE, false, a.range.start, a.range.endInclusive)
    val good = typed != null && typed.fits
    val set = { by: (Double) -> Unit -> if (typed != null && typed.fits) { by(typed.value); onClose() } }
    AlertDialog(
        onDismissRequest = onClose, containerColor = Palette.Sheet,
        title = { Text(stringResource(a.title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                OutlinedTextField(text, { text = it }, singleLine = true, isError = text.isNotBlank() && !good, label = { Text(stringResource(R.string.sketch_length)) }, placeholder = { Text(EditNumbers.say("LENGTH", a.now)) },
                    supportingText = { Text(stringResource(R.string.sketch_length_range, EditNumbers.say("LENGTH", a.range.start), EditNumbers.say("LENGTH", a.range.endInclusive))) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { set(a.rescale ?: a.set) }))
                if (a.rescale != null) {
                    Text(stringResource(R.string.sketch_rescale_why), style = MaterialTheme.typography.bodyMedium, color = Palette.InkMuted)
                    LineButton(stringResource(R.string.sketch_only_side), { set(a.set) }, enabled = good)
                }
            }
        },
        confirmButton = { TextButton({ set(a.rescale ?: a.set) }, enabled = good) { Text(stringResource(if (a.rescale != null) R.string.sketch_rescale else R.string.sketch_set), color = if (good) Palette.Ink else Palette.InkFaint) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.analyzer_close), color = Palette.InkMuted) } },
    )
}

private val roofs = mapOf(
    SketchRoof.GABLE to (EditDrawing("M4 20L14 7H36L45 20H24M14 7L24 20H4", "M7 20V31H21V20M21 31H42V20") to R.string.sketch_roof_gable),
    SketchRoof.HIP to (EditDrawing("M4 20L15 8H33L44 20ZM15 8L20 20M33 8L28 20", "M7 20V31H41V20") to R.string.sketch_roof_hip),
    SketchRoof.SHED to (EditDrawing("M5 11L43 19", "M9 12V31H39V18") to R.string.sketch_roof_shed),
    SketchRoof.FLAT to (EditDrawing("M6 12H42V15.5H6Z", "M9 15.5V31H39V15.5") to R.string.sketch_roof_flat),
)

/** The roof over what was drawn, and whether anybody lives under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoofPage(draft: SketchDraft, enabled: Boolean, onSet: (SketchDraft) -> Unit, onName: (String) -> Unit) {
    SectionHeading(stringResource(R.string.sketch_roof_kind))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        for ((k, d) in roofs) Picture(d.first, stringResource(d.second), k == draft.roof, enabled) { if (k != draft.roof) onSet(draft.copy(roof = k, pitch = k.pitch)) }
    }
    if (draft.roof != SketchRoof.FLAT) Stepper(stringResource(R.string.sketch_pitch), EditNumbers.say(draft.pitch.toDouble(), EditUnit.DEGREE), { n -> if (enabled) onSet(draft.copy(pitch = (draft.pitch + n).coerceIn(draft.roof.pitches))) }, null)
    if (draft.roof == SketchRoof.GABLE) Choice(R.string.sketch_ridge, listOf(null to R.string.sketch_ridge_auto, "X" to R.string.sketch_ridge_x, "Z" to R.string.sketch_ridge_z), draft.ridge, enabled) { onSet(draft.copy(ridge = it)) }
    if (draft.roof == SketchRoof.SHED) Choice(R.string.sketch_high, listOf(null to R.string.sketch_ridge_auto, "MIN_Z" to R.string.sketch_high_front, "MAX_Z" to R.string.sketch_high_back, "MIN_X" to R.string.sketch_high_left, "MAX_X" to R.string.sketch_high_right), draft.high, enabled) { onSet(draft.copy(high = it)) }
    if (draft.roof != SketchRoof.FLAT) {
        Choice(R.string.sketch_attic, listOf(false to R.string.sketch_attic_empty, true to R.string.sketch_attic_rooms), draft.attic, enabled) { onSet(draft.copy(knee = if (it) draft.knee ?: 1.2 else null)) }
        if (draft.attic) {
            Stepper(stringResource(R.string.sketch_knee), EditNumbers.say("LENGTH", draft.knee ?: 1.2), { n -> if (enabled) onSet(draft.copy(knee = EditNumbers.clean(((draft.knee ?: 1.2) + n * 0.1).coerceIn(0.4, 2.2)))) }, null)
            if (draft.levels.last().stair == null) StatusText(stringResource(R.string.sketch_attic_stair))
        }
    }
    SectionHeading(stringResource(R.string.sketch_name))
    OutlinedTextField(draft.name, { onName(it.take(60)) }, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true, placeholder = { Text(stringResource(R.string.sketch_house_name)) })
    StatusText(stringResource(R.string.sketch_later))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(@StringRes title: Int, options: List<Pair<T, Int>>, now: T, enabled: Boolean, onChoose: (T) -> Unit) {
    SectionHeading(stringResource(title))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        for ((v, words) in options) PillChip(stringResource(words), v == now, { onChoose(v) }, enabled = enabled)
    }
}
