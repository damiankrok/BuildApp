package com.buildplan.preview.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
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
import com.buildplan.preview.ui.Measure
import com.buildplan.preview.ui.ShellIcons
import com.buildplan.preview.ui.Sizes
import com.buildplan.preview.ui.Space
import com.buildplan.preview.ui.fadeContentBelowFold
import com.buildplan.preview.ui.fadeContentPastEnd
import com.buildplan.preview.ui.glassAccent
import com.buildplan.preview.ui.glassAction
import com.buildplan.preview.ui.glassFill
import com.buildplan.preview.ui.glassInk
import com.buildplan.preview.ui.glassLine
import com.buildplan.preview.ui.glassMuted
import com.buildplan.preview.ui.glassOnAction
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonPrimitive

/** The groups of a sheet in the vocabulary's order; one nobody has heard of comes last, never lost. */
internal fun groupsOf(sheet: EditSheet): List<String> = sheet.params.map { it.group }.distinct().sortedBy { g -> EditWords.groups.keys.indexOf(g).let { if (it < 0) Int.MAX_VALUE else it } }

/** Every number, choice and colour the engine offers, a group at a time: whatever the thing is, and whatever comes. */
@Composable
internal fun SheetRows(session: EditSession, sheet: EditSheet, scene: ModelScene, modifier: Modifier) {
    val groups = remember(sheet) { groupsOf(sheet) }
    if (groups.isEmpty()) return
    // The group stays from one wall to the next: whoever paints goes on painting.
    var wanted by rememberSaveable { mutableStateOf(groups.first()) }
    val group = if (wanted in groups) wanted else groups.first()
    Column(modifier.fillMaxWidth()) {
        if (groups.size > 1) GroupRow(groups, group) { wanted = it }
        val scroll = key(sheet.target, group) { rememberScrollState() }
        // How far it is to the wall is said once: the place along the wall is the same number under another name.
        val rows = sheet.params.filter { it.group == group && !(it.key == "offset" && sheet.params.any { d -> d.key == "distanceStart" }) }
        Column(Modifier.fillMaxWidth().heightIn(max = if (rows.any { it.type == "CHOICE" || it.type == "COLOUR" }) PICTURES_MOST else ROWS_MOST).fadeContentBelowFold(scroll, 26.dp).verticalScroll(scroll).padding(start = 18.dp, end = 10.dp)) {
            for (raw in rows) key(sheet.target, raw.key) {
                val p = session.shown(raw)
                val name = paramWord(p.key, sheet.kind)
                when (p.type) {
                    "CHOICE" -> if (p.options.size > 1) ChoiceRow(session, sheet, p, name, alone = rows.size == 1 || name == word(EditWords.groups[group], group)) else PlainRow(name, valueWord(p))
                    "TOGGLE" -> ToggleRow(p, name) { session.set(p.key, JsonPrimitive(it)) }
                    "COLOUR" -> ColourRow(session, sheet, p, name, scene)
                    // A number that cannot be anything else here is only said.
                    "LENGTH", "AREA", "ANGLE", "COUNT" -> if (p.min != null && p.max != null && p.max - p.min < 0.005) PlainRow(name, valueWord(p)) else NumberRow(session, p, name)
                    // A kind of value this build has no control for: it is said, not hidden and not guessed at.
                    else -> PlainRow(name, p.value?.content.orEmpty())
                }
            }
        }
    }
}

/**
 * What is changed most of the thing in hand, on one line: to where it goes, an arrow each way as the picture has it, or
 * its one great number. False when it has neither.
 */
@Composable
internal fun QuickRow(session: EditSession, sheet: EditSheet): Boolean {
    val carrier = if (sheet.kind == "ROOM") null else FlatHandles.carrier(session.handles)
    val ways = carrier?.let(session::waysOf).orEmpty().filter { it.axis.perMetre != 0.0 }
    val main = if (ways.isNotEmpty()) null else sheet.params.filter { (it.type == "AREA" || it.type == "LENGTH") && it.number != null && !(it.min != null && it.max != null && it.max - it.min < 0.005) }
        .let { all -> all.firstOrNull { it.type == "AREA" } ?: all.firstOrNull() }
    if (ways.isEmpty() && main == null) return false
    val long = ways.isNotEmpty() && session.handles.any { h -> h.key != carrier?.key && h.axes.any { it.param == "offsetStart" || it.param == "offsetEnd" } }
    val corners = ways.isNotEmpty() && with(FlatHandles) { session.handles.any { it.isCornerOfHouse } }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp)) {
        if (main != null) NumberRow(session, session.shown(main), paramWord(main.key, sheet.kind))
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            for (w in ways) for (up in listOf(false, true)) {
                val to = w.way * (if (up == w.axis.perMetre > 0) 1.0 else -1.0)
                val turn = Math.toDegrees(kotlin.math.atan2(to.z, to.x)).toFloat()
                StepButton(ShellIcons.chevronRight, stringResource(side(turn)), true, turn) { n -> repeat(n) { session.nudge(carrier!!.key, w.param, up) } }
            }
            Row(Modifier.weight(1f).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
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

@Composable
private fun PlainRow(name: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(value, Modifier.padding(end = Space.s), color = glassMuted(), style = Measure.inline, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GroupRow(groups: List<String>, chosen: String, onChoose: (String) -> Unit) {
    val scroll = rememberScrollState()
    Row(Modifier.fillMaxWidth().fadeContentPastEnd(scroll, alsoBefore = true).horizontalScroll(scroll).padding(horizontal = 8.dp).selectableGroup()) {
        val accent = glassAccent()
        for (g in groups) {
            val on = g == chosen
            Box(Modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).selectable(on, role = Role.Tab) { onChoose(g) }.drawBehind {
                if (on) drawRoundRect(accent, Offset(10.dp.toPx(), size.height - 8.dp.toPx()), Size(size.width - 20.dp.toPx(), 2.5.dp.toPx()), CornerRadius(2.dp.toPx()))
            }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                Text(word(EditWords.groups[g], g), color = if (on) glassInk() else glassMuted(), style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** A size: less and more in round steps, and the number itself, which opens the keypad. */
@Composable
private fun NumberRow(session: EditSession, p: EditParam, name: String) {
    val value = valueWord(p)
    val less = stringResource(R.string.house_edit_less, name)
    val more = stringResource(R.string.house_edit_greater, name)
    val type = stringResource(R.string.house_edit_type)
    val n = p.number
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f).padding(end = Space.s).clearAndSetSemantics { }, color = glassInk(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        StepButton(EditIcons.minus, less, n == null || p.min == null || n > p.min + 1e-6) { session.step(p.key, false, it) }
        Box(Modifier.widthIn(min = 82.dp).heightIn(min = Sizes.touch).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = type) { session.type(p.key) }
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

@Composable
private fun ToggleRow(p: EditParam, name: String, onSet: (Boolean) -> Unit) {
    val on = p.on == true
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).toggleable(on, role = Role.Switch, onValueChange = onSet).padding(end = Space.s), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = glassAction(), checkedThumbColor = glassOnAction(), uncheckedTrackColor = glassFill(), uncheckedThumbColor = glassMuted(), uncheckedBorderColor = glassMuted()))
    }
}

/** A choice in pictures where a picture says it, in words where none is drawn. */
@Composable
private fun ChoiceRow(session: EditSession, sheet: EditSheet, p: EditParam, name: String, alone: Boolean) {
    val scroll = rememberScrollState()
    val places = remember(p.options) { IntArray(p.options.size) }
    val at = p.options.indexOf(p.word)
    LaunchedEffect(Unit) { if (at > 0) scroll.scrollTo((places[at] - scroll.viewportSize / 3).coerceAtLeast(0)) }
    Column(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        if (!alone) Text(name, Modifier.clearAndSetSemantics { }, color = glassMuted(), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth().fadeContentPastEnd(scroll, alsoBefore = true).horizontalScroll(scroll).selectableGroup()) {
            val colour = if (p.key == "finish") sheet.params.firstOrNull { it.key == "colour" }?.let(session::shown)?.word?.let(EditColours::parse)?.let(EditColours::of) else null
            // Wide enough for the longest single word under a picture, at any type size.
            val wide = 86.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
            for ((i, o) in p.options.withIndex()) {
                val on = o == p.word
                val label = optionWord(p.key, o)
                Column(Modifier.width(wide).onPlaced { places[i] = it.positionInParent().x.toInt() }.clip(RoundedCornerShape(14.dp))
                    .selectable(on, role = Role.RadioButton) { if (!on) session.set(p.key, JsonPrimitive(o)) }.semantics { contentDescription = "$name: $label" }.padding(horizontal = 4.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val accent = glassAction()
                    Box(Modifier.drawBehind {
                        if (on) { val out = 3.dp.toPx(); drawRoundRect(accent, Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), CornerRadius(12.dp.toPx() + out), style = Stroke(2.2.dp.toPx())) }
                    }) {
                        val drawn = EditDrawings.option(p.key, o)
                        when {
                            // The one it has now is shown in its colour; the others as they are by nature.
                            p.key == "finish" -> FinishScrap(o, if (on) colour else null, Modifier.width(62.dp))
                            else -> Box(Modifier.background(glassFill(), RoundedCornerShape(12.dp)).padding(horizontal = 6.dp, vertical = 4.dp)) { EditDrawingView(drawn ?: UNKNOWN, Modifier.width(50.dp)) }
                        }
                        if (on) Box(Modifier.align(Alignment.BottomEnd).padding(2.dp).size(16.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(ShellIcons.check, null, tint = glassOnAction(), modifier = Modifier.size(12.dp))
                        }
                    }
                    Text(label, Modifier.clearAndSetSemantics { }, color = glassInk(), style = MaterialTheme.typography.labelSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Colours to touch: what this house already wears, then a few that suit the thing, then any at all. */
@Composable
private fun ColourRow(session: EditSession, sheet: EditSheet, p: EditParam, name: String, scene: ModelScene) {
    val now = p.word?.let(EditColours::parse)
    // The order holds while colours are tried: a swatch must not run from under the finger.
    val house = remember(sheet.target, scene.key) { EditColours.ofHouse(scene) }
    val shelf = EditColours.shelf(sheet, p)
    val rest = shelf.colours.filter { c -> house.none { EditColours.distance(it, c) < 12 } }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        Text(name, Modifier.clearAndSetSemantics { }, color = glassMuted(), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth().fadeContentPastEnd(scroll, alsoBefore = true).horizontalScroll(scroll).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            Any(stringResource(R.string.house_edit_colour_other), now?.takeIf { c -> house.none { it == c } && rest.none { it == c } }) { session.paint(p.key) }
            Spacer(Modifier.width(Space.xs))
            for (c in house) Swatch(c, c == now, name) { session.set(p.key, JsonPrimitive(EditColours.hex(c))) }
            if (house.isNotEmpty() && rest.isNotEmpty()) Box(Modifier.padding(horizontal = 6.dp).size(1.dp, 28.dp).background(glassLine()))
            for (c in rest) Swatch(c, c == now, name) { session.set(p.key, JsonPrimitive(EditColours.hex(c))) }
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

/** Two rows and a half: the house over the glass stays in sight, and the cut row says there is more. */
private val ROWS_MOST = 140.dp

/** A row of colours over a whole row of pictures with its words. */
private val PICTURES_MOST = 184.dp
