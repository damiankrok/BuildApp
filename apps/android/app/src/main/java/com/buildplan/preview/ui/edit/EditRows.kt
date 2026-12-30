package com.buildplan.preview.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import com.buildplan.preview.ui.fadeContentBelowFold
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.ui.LocalTouchSound
import com.buildplan.preview.ui.Measure
import com.buildplan.preview.ui.ShellIcons
import com.buildplan.preview.ui.Sizes
import com.buildplan.preview.ui.Space
import com.buildplan.preview.ui.Touch
import com.buildplan.preview.ui.glassAccent
import com.buildplan.preview.ui.glassAction
import com.buildplan.preview.ui.glassFill
import com.buildplan.preview.ui.glassInk
import com.buildplan.preview.ui.glassMuted
import com.buildplan.preview.ui.glassOnAction
import com.buildplan.preview.ui.glassWash
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonPrimitive

/** The words over the numbers: "Przesuń", "Wymiary", "Kształt", "Obróć", "Wygląd". Only what this thing can have done to it, always all of it in sight. */
@Composable
internal fun TabRow(session: EditSession, sheet: EditSheet) {
    val speak = LocalTouchSound.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = Space.xs).clip(RoundedCornerShape(15.dp)).background(glassFill()).selectableGroup()) {
        for (tab in session.tabs) {
            val on = tab == session.tab
            Box(Modifier.weight(1f).heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(if (on) glassWash() else Color.Transparent)
                .selectable(on, role = Role.Tab) { speak(Touch.SWITCH); session.open(tab) }.padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
                Text(tabWord(tab, sheet), color = if (on) glassAccent() else glassInk().copy(alpha = 0.85f), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A roof is not turned but tilted; what has no shape to change but a kind says so. */
@Composable
private fun tabWord(tab: EditTab, sheet: EditSheet): String = stringResource(when {
    tab == EditTab.TURN && sheet.params.none { it.key == "rotation" } -> R.string.house_edit_tab_tilt
    tab == EditTab.SHAPE && EditTab.params(sheet, tab).let { all -> all.isNotEmpty() && all.all { it.group == "MODULE" } } -> R.string.edit_groups_MODULE
    else -> tab.word
})

/** Every number, choice and colour under the chosen word, side by side and all in sight; more than fit are pages. */
@Composable
internal fun SheetCells(session: EditSession, sheet: EditSheet, scene: ModelScene, modifier: Modifier) {
    val tab = session.tab
    val all = remember(sheet, tab) { EditTab.params(sheet, tab) }
    val paint = all.firstOrNull { it.type == "COLOUR" }
    // One choice by itself needs no door to it.
    val alone = all.singleOrNull()?.takeIf { it.type == "CHOICE" && it.options.size <= 8 }
    val cells = if (alone != null) emptyList() else all.filter { it !== paint }
    val wide = LocalDensity.current.fontScale < 1.25f
    val pages = remember(cells, wide) { pagesOf(cells, if (wide) 6 else 3, if (wide) 4 else 3) }
    var at by remember(sheet.target, tab) { mutableIntStateOf(0) }
    val now = at.coerceIn(0, pages.lastIndex)
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = Space.xs), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in pages[now].chunked(if (wide) 2 else 1)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (raw in row) key(sheet.target, raw.key) { Cell(session, sheet, session.shown(raw), Modifier.weight(1f).fillMaxHeight()) }
        }
        if (pages.size > 1) Pager(now, pages.size) { at = it }
        alone?.let { ChoiceGrid(session, sheet, session.shown(it), paramWord(it.key, sheet.kind)) }
        paint?.let { ColourGrid(session, sheet, session.shown(it), scene) }
    }
}

/**
 * OWNER (1434): "jak wybierzesz edytuj materiały i po naciśnięciu elementu do wyboru kolor i materiał". What the thing is
 * made of and its colour, both in sight, and how much of the house gets the same.
 */
@Composable
internal fun MaterialCells(session: EditSession, sheet: EditSheet, scene: ModelScene, modifier: Modifier) {
    val all = remember(sheet) { EditTab.params(sheet, EditTab.LOOK) }
    val finish = all.firstOrNull { it.key == "finish" }
    val scope = all.firstOrNull { it.key == "scope" }
    val scroll = rememberScrollState()
    Column(modifier.fillMaxWidth().fadeContentBelowFold(scroll).verticalScroll(scroll).padding(horizontal = 14.dp, vertical = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        scope?.let { Breadth(session, session.shown(it)) }
        finish?.let { ChoiceGrid(session, sheet, session.shown(it), paramWord(it.key, sheet.kind)) }
        val paints = all.filter { it.type == "COLOUR" }
        for (p in paints) {
            // A window has its frame, a door its frame and its leaf: which is which has to be said.
            if (paints.size > 1) Text(paramWord(p.key, sheet.kind), Modifier.padding(start = 4.dp).clearAndSetSemantics { }, color = glassMuted(), style = MaterialTheme.typography.labelLarge)
            ColourGrid(session, sheet, session.shown(p), scene)
        }
        for (p in all) if (p !== scope && p !== finish && p.type != "COLOUR") Cell(session, sheet, session.shown(p), Modifier.fillMaxWidth())
    }
}

/** "Tylko to", "Całą elewację", "Cały dom". */
@Composable
private fun Breadth(session: EditSession, p: EditParam) {
    val speak = LocalTouchSound.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(glassFill()).selectableGroup()) {
        for (o in p.options) {
            val on = o == p.word
            Box(Modifier.weight(1f).heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(if (on) glassWash() else Color.Transparent)
                .selectable(on, role = Role.RadioButton) { speak(Touch.SWITCH); session.set(p.key, JsonPrimitive(o)) }.padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
                Text(optionWord(p.key, o), color = if (on) glassAccent() else glassInk().copy(alpha = 0.85f), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Pager(now: Int, of: Int, onPage: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        StepButton(ShellIcons.chevronRight, stringResource(R.string.house_edit_page_before), now > 0, 180f) { if (now > 0) onPage(now - 1) }
        Text(stringResource(R.string.house_edit_page, now + 1, of), Modifier.padding(horizontal = Space.m), color = glassMuted(), style = MaterialTheme.typography.labelLarge)
        StepButton(ShellIcons.chevronRight, stringResource(R.string.house_edit_page_next), now < of - 1) { if (now < of - 1) onPage(now + 1) }
    }
}

@Composable
private fun Cell(session: EditSession, sheet: EditSheet, p: EditParam, modifier: Modifier) {
    val name = paramWord(p.key, sheet.kind)
    val plate = modifier.heightIn(min = 66.dp).clip(RoundedCornerShape(16.dp)).background(glassFill().let { it.copy(alpha = it.alpha * 0.7f) })
    @Composable fun Name(m: Modifier = Modifier) = Text(name, m.clearAndSetSemantics { }, color = glassMuted(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    when {
        p.fixed || p.type !in CONTROLS -> Column(plate.semantics(mergeDescendants = true) { }.padding(horizontal = 12.dp, vertical = 7.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(name, color = glassMuted(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (p.type in CONTROLS) valueWord(p) else p.value?.content.orEmpty(), Modifier.padding(bottom = 6.dp), color = glassMuted(), style = Measure.inline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        p.type == "TOGGLE" -> {
            val on = p.on == true
            Row(plate.toggleable(on, role = Role.Switch) { session.set(p.key, JsonPrimitive(it)) }.padding(start = 12.dp, end = Space.s), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = glassAction(), checkedThumbColor = glassOnAction(), uncheckedTrackColor = glassFill(), uncheckedThumbColor = glassMuted(), uncheckedBorderColor = glassMuted()))
            }
        }
        p.type == "CHOICE" || p.type == "COLOUR" -> Column(plate.clickable(role = Role.Button) { session.options(p.key) }.semantics(mergeDescendants = true) { contentDescription = name }.padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 6.dp)) {
            Name()
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val rgb = p.word?.let(EditColours::parse)
                if (p.type == "COLOUR") Box(Modifier.size(24.dp).background(rgb?.let(EditColours::of) ?: glassFill(), CircleShape))
                else p.word?.let { o -> if (p.key == "finish") FinishScrap(o, colourOf(session, sheet), Modifier.width(34.dp)) else EditDrawings.option(p.key, o)?.let { EditDrawingView(it, Modifier.width(34.dp)) } }
                Text(if (p.type == "COLOUR") rgb?.let { colourWord(it) } ?: valueWord(p) else valueWord(p), Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Icon(ShellIcons.chevronRight, null, tint = glassMuted(), modifier = Modifier.size(16.dp))
            }
        }
        else -> Column(plate.padding(top = 7.dp)) {
            Name(Modifier.padding(horizontal = 12.dp))
            NumberSteps(session, p, name)
        }
    }
}

private val CONTROLS = setOf("CHOICE", "TOGGLE", "COLOUR", "LENGTH", "AREA", "ANGLE", "COUNT")

private fun colourOf(session: EditSession, sheet: EditSheet): Color? = sheet.params.firstOrNull { it.key == "colour" }?.let(session::shown)?.word?.let(EditColours::parse)?.let(EditColours::of)

@Composable
private fun colourWord(rgb: Int): String { val (shelf, i) = remember(rgb) { EditColours.nearest(rgb) }; return stringArrayResource(shelf.names)[i].replaceFirstChar { it.uppercaseChar() } }

/** Everything a choice can be, or the colours of a second thing: a page of its own, all of it in sight. */
@Composable
internal fun OptionPage(session: EditSession, key: String, scene: ModelScene) {
    val sheet = session.sheet ?: return
    val p = sheet.params.firstOrNull { it.key == key }?.let(session::shown) ?: return
    val name = paramWord(key, sheet.kind)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        PageHead(name, session::home)
        Box(Modifier.padding(horizontal = 14.dp, vertical = Space.xs)) { if (p.type == "COLOUR") ColourGrid(session, sheet, p, scene) else ChoiceGrid(session, sheet, p, name) }
    }
}

/**
 * What is changed most of the thing in hand, on one line: to where it goes, an arrow each way as the picture has it, or
 * its one great number. False when it has neither.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickRow(session: EditSession, sheet: EditSheet): Boolean {
    val carrier = if (sheet.kind == "ROOM") null else FlatHandles.carrier(session.handles)
    val ways = carrier?.let(session::waysOf).orEmpty().filter { it.axis.perMetre != 0.0 }
    val main = if (ways.isNotEmpty()) null else sheet.params.filter { (it.type == "AREA" || it.type == "LENGTH") && it.number != null && !(it.min != null && it.max != null && it.max - it.min < 0.005) }
        .let { all -> all.firstOrNull { it.type == "AREA" } ?: all.firstOrNull() }
    if (ways.isEmpty() && main == null) return false
    val long = ways.isNotEmpty() && session.handles.any { h -> h.key != carrier?.key && h.axes.any { it.param == "offsetStart" || it.param == "offsetEnd" } }
    val corners = ways.isNotEmpty() && with(FlatHandles) { session.handles.any { it.isCornerOfHouse } }
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp)) {
        if (main != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(paramWord(main.key, sheet.kind), Modifier.weight(1f).padding(end = Space.s).clearAndSetSemantics { }, color = glassInk(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.width(190.dp)) { NumberSteps(session, session.shown(main), paramWord(main.key, sheet.kind)) }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            for (w in ways) for (up in listOf(false, true)) {
                val to = w.way * (if (up == w.axis.perMetre > 0) 1.0 else -1.0)
                val turn = Math.toDegrees(kotlin.math.atan2(to.z, to.x)).toFloat()
                StepButton(ShellIcons.chevronRight, stringResource(side(turn)), true, turn) { n -> repeat(n) { session.nudge(carrier!!.key, w.param, up) } }
            }
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                if (long || corners) QuietButton(stringResource(if (corners) (if (session.ends) R.string.house_edit_corners_done else R.string.house_edit_corners) else if (session.ends) R.string.house_edit_ends_done else R.string.house_edit_ends), { session.showEnds(!session.ends) })
                QuietButton(stringResource(R.string.house_edit_more), { session.showMore(true) })
            }
        }
    }
    return true
}

/** Which way an arrow turned by [degrees] points, clockwise from the right. */
private fun side(degrees: Float): Int = when (Math.floorMod(Math.round(degrees / 90f), 4)) {
    0 -> R.string.house_edit_go_right
    1 -> R.string.house_edit_go_down
    2 -> R.string.house_edit_go_left
    else -> R.string.house_edit_go_up
}

/** A size: less and more in round steps, and the number itself, which opens the keypad. */
@Composable
private fun NumberSteps(session: EditSession, p: EditParam, name: String) {
    val value = valueWord(p)
    val less = stringResource(R.string.house_edit_less, name)
    val more = stringResource(R.string.house_edit_greater, name)
    val type = stringResource(R.string.house_edit_type)
    val n = p.number
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton(EditIcons.minus, less, n == null || p.min == null || n > p.min + 1e-6) { session.step(p.key, false, it) }
        Box(Modifier.weight(1f).heightIn(min = Sizes.touch).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = type) { session.type(p.key) }
            .semantics(mergeDescendants = true) {
                contentDescription = name
                stateDescription = value
                customActions = listOf(CustomAccessibilityAction(less) { session.step(p.key, false); true }, CustomAccessibilityAction(more) { session.step(p.key, true); true })
            }, contentAlignment = Alignment.Center) {
            if (n != null) Text(value, Modifier.clearAndSetSemantics { }, color = glassInk(), style = Measure.inline, maxLines = 1, softWrap = false)
            else Text(value, Modifier.clearAndSetSemantics { }, color = glassMuted(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        StepButton(EditIcons.plus, more, n == null || p.max == null || n < p.max - 1e-6) { session.step(p.key, true, it) }
    }
}

/** One tap is one step, given at the touch itself, so that one shorter than a frame counts; held down it goes on, quicker and quicker. At the limit it is faint, and a tap says what the limit is. */
@Composable
internal fun StepButton(icon: ImageVector, label: String, free: Boolean, turn: Float = 0f, step: (Int) -> Unit) {
    val go by rememberUpdatedState(step)
    var down by remember { mutableStateOf(false) }
    LaunchedEffect(down) {
        if (!down) return@LaunchedEffect
        delay(420)
        // Eight metres are not walked in centimetres.
        for (n in 0..Int.MAX_VALUE) { go(if (n < 6) 1 else if (n < 16) 5 else 10); delay(90) }
    }
    Box(Modifier.size(Sizes.touch).semantics { contentDescription = label; role = Role.Button; onClick { go(1); true } }
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); down = true; go(1); waitForUpOrCancellation(); down = false } }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(38.dp).background(if (down) glassInk().copy(alpha = 0.18f) else glassFill(), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = glassInk().copy(alpha = if (free) 1f else 0.3f), modifier = Modifier.size(20.dp).rotate(turn))
        }
    }
}

/** A choice in pictures where a picture says it, in words where none is drawn: rows of them, none beyond the edge. */
@Composable
private fun ChoiceGrid(session: EditSession, sheet: EditSheet, p: EditParam, name: String) {
    val colour = if (p.key == "finish") colourOf(session, sheet) else null
    // Wide enough for the longest single word under a picture, at any type size.
    val least = 78.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val across = (maxWidth / least).toInt().coerceIn(2, 6).coerceAtMost(p.options.size.coerceAtLeast(2))
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in p.options.chunked(across)) Row(Modifier.fillMaxWidth()) {
                for (o in row) Option(session, p, o, name, colour, Modifier.weight(1f))
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Option(session: EditSession, p: EditParam, o: String, name: String, colour: Color?, modifier: Modifier) {
    val on = o == p.word
    val label = optionWord(p.key, o)
    Column(modifier.clip(RoundedCornerShape(14.dp)).selectable(on, role = Role.RadioButton) { if (!on) session.set(p.key, JsonPrimitive(o)) }
        .semantics { contentDescription = "$name: $label" }.padding(horizontal = 3.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val accent = glassAction()
        Box(Modifier.drawBehind {
            if (on) { val out = 3.dp.toPx(); drawRoundRect(accent, Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), CornerRadius(12.dp.toPx() + out), style = Stroke(2.2.dp.toPx())) }
        }) {
            // The one it has now is shown in its colour; the others as they are by nature.
            if (p.key == "finish") FinishScrap(o, if (on) colour else null, Modifier.width(62.dp))
            else Box(Modifier.background(glassFill(), RoundedCornerShape(12.dp)).padding(horizontal = 6.dp, vertical = 4.dp)) { EditDrawingView(EditDrawings.option(p.key, o) ?: UNKNOWN, Modifier.width(50.dp)) }
            if (on) Box(Modifier.align(Alignment.BottomEnd).padding(2.dp).size(16.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(ShellIcons.check, null, tint = glassOnAction(), modifier = Modifier.size(12.dp))
            }
        }
        Text(label, Modifier.clearAndSetSemantics { }, color = glassInk(), style = MaterialTheme.typography.labelSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Colours to touch, two rows of them: any at all, what this house already wears, then as many that suit the thing as fit. */
@Composable
private fun ColourGrid(session: EditSession, sheet: EditSheet, p: EditParam, scene: ModelScene) {
    val name = paramWord(p.key, sheet.kind)
    val now = p.word?.let(EditColours::parse)
    // The order holds while colours are tried: a swatch must not run from under the finger.
    val house = remember(sheet.target, scene.key) { EditColours.ofHouse(scene) }
    val shelf = EditColours.shelf(sheet, p)
    val all = house + shelf.colours.filter { c -> house.none { EditColours.distance(it, c) < 12 } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val across = (maxWidth / Sizes.touch).toInt().coerceAtLeast(4)
        val shown = all.take(across * 2 - 1)
        Column(Modifier.selectableGroup()) {
            for (row in (listOf<Int?>(null) + shown).chunked(across)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (c in row) if (c == null) Any(stringResource(R.string.house_edit_colour_other), now?.takeIf { it !in shown }) { session.paint(p.key) }
                    else Swatch(c, c == now, name) { session.set(p.key, JsonPrimitive(EditColours.hex(c))) }
                repeat(across - row.size) { Spacer(Modifier.size(Sizes.touch)) }
            }
        }
    }
}

@Composable
private fun Swatch(rgb: Int, on: Boolean, of: String, onClick: () -> Unit) {
    val (shelf, i) = remember(rgb) { EditColours.nearest(rgb) }
    val spoken = "$of: ${stringArrayResource(shelf.names)[i]}"
    val colour = EditColours.of(rgb)
    val accent = glassAction()
    val line = glassInk().copy(alpha = 0.22f)
    Box(Modifier.size(Sizes.touch).clip(CircleShape).selectable(on, role = Role.RadioButton, onClick = onClick).semantics { contentDescription = spoken }.drawBehind {
        val r = 17.dp.toPx()
        drawCircle(colour, r)
        drawCircle(line, r, style = Stroke(1.dp.toPx()))
        if (on) drawCircle(accent, r + 3.5.dp.toPx(), style = Stroke(2.2.dp.toPx()))
    }, contentAlignment = Alignment.Center) {
        if (on) Icon(ShellIcons.check, null, tint = if (colour.luminance() > 0.4f) Color(0xFF101820) else Color.White, modifier = Modifier.size(18.dp))
    }
}

/** "Inny kolor": the whole circle of them, or the odd one the thing has now. */
@Composable
private fun Any(label: String, own: Int?, onClick: () -> Unit) {
    val accent = glassAction()
    val line = glassInk().copy(alpha = 0.22f)
    Box(Modifier.size(Sizes.touch).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }.drawBehind {
        val r = 17.dp.toPx()
        drawCircle(Brush.sweepGradient(WHEEL, center), r)
        if (own != null) { drawCircle(EditColours.of(own), r * 0.72f); drawCircle(accent, r + 3.5.dp.toPx(), style = Stroke(2.2.dp.toPx())) } else drawCircle(Color.White.copy(alpha = 0.85f), r * 0.42f)
        drawCircle(line, r, style = Stroke(1.dp.toPx()))
    }, contentAlignment = Alignment.Center) {
        if (own == null) Icon(EditIcons.plus, null, tint = Color(0xFF101820), modifier = Modifier.size(11.dp))
    }
}

internal val WHEEL: List<Color> = List(13) { EditColours.of(EditColours.rgb(it * 30f % 360f, 0.72f, 0.92f)) }
