package com.buildplan.preview.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.R
import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.ui.CostDraft
import com.buildplan.preview.ui.KeyDesk
import com.buildplan.preview.ui.KeyPad
import com.buildplan.preview.ui.KeyPadSize
import com.buildplan.preview.ui.KeyTarget
import com.buildplan.preview.ui.Measure
import com.buildplan.preview.ui.Sizes
import com.buildplan.preview.ui.Space
import com.buildplan.preview.ui.glassAccent
import com.buildplan.preview.ui.glassError
import com.buildplan.preview.ui.glassFill
import com.buildplan.preview.ui.glassInk
import com.buildplan.preview.ui.glassMuted
import com.buildplan.preview.ui.glassWash
import com.buildplan.preview.ui.rememberKeyAids
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * A number typed on the app's own keypad. The number the thing has now is what the first figure replaces; the unit is
 * the one it is said in, and one that makes no sense gives way to the other ("90" is 90 cm for a window).
 */
@Composable
internal fun KeysPage(session: EditSession, key: String) {
    val p = session.param(key)?.let(session::shown) ?: return
    val length = p.type == "LENGTH"
    val said = EditUnit.of(p.type, p.number ?: p.min)
    var unit by remember(key) { mutableStateOf(said) }
    var pinned by remember(key) { mutableStateOf(false) }
    var minus by remember(key) { mutableStateOf(false) }
    val aids = rememberKeyAids()
    // The pad writes into a text the desk owns; of the cost it was made for only that text is used here.
    val desk = remember(key) { KeyDesk(CostDraft(null, LocalDate.now()), KeyTarget.QUANTITY, replacing = false) }
    val field = remember(desk) { checkNotNull(desk.fieldOf(KeyTarget.QUANTITY)) }
    val text = field.text.toString()
    val typed = EditNumbers.read((if (minus) "-" else "") + text, p.type, unit, pinned, p.min, p.max)
    fun set(): Boolean {
        if (text.isEmpty()) { session.home(); return true }
        val t = typed?.takeIf { it.fits } ?: return false
        session.home()
        session.set(key, EditNumbers.json(p, t.value))
        return true
    }
    // The pad's own "Gotowe" closes the desk: the number is set, or the pad stays with what is wrong.
    LaunchedEffect(desk.target) { if (desk.target == null && !set()) desk.open(KeyTarget.QUANTITY) }
    val shownUnit = typed?.unit?.takeIf { length } ?: unit
    val wrong = text.isNotEmpty() && typed?.fits != true
    Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        PageHead(paramWord(key, session.sheet?.kind), session::home)
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = Space.m), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            val old = p.number?.let { EditNumbers.digits(it, unit) } ?: "0"
            val spoken = if (text.isEmpty()) valueWord(p) else (if (minus) "\u2212" else "") + text
            Text((if (minus) "\u2212" else "") + text.ifEmpty { old }, Modifier.weight(1f).semantics { contentDescription = spoken; liveRegion = LiveRegionMode.Polite },
                color = if (wrong) glassError() else if (text.isEmpty()) glassMuted().copy(alpha = 0.55f) else glassInk(), style = Measure.amount.copy(fontSize = 38.sp, lineHeight = 42.sp), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            if ((p.min ?: 0.0) < 0) {
                val sign = stringResource(R.string.house_edit_minus)
                Box(Modifier.size(Sizes.touch).clip(CircleShape).background(if (minus) glassWash() else glassFill()).clickable(role = Role.Button) { minus = !minus }.semantics { contentDescription = sign }, contentAlignment = Alignment.Center) {
                    Text("±", color = glassInk(), style = Measure.inline)
                }
            }
            if (length) UnitSwitch(shownUnit) { unit = it; pinned = true }
            else if (said.sign.isNotEmpty()) Text(said.sign, color = glassMuted(), style = Measure.amountUnit)
        }
        val range = rangeWord(p)
        val read = typed?.takeIf { length && it.fits && text.isNotEmpty() }?.let { "= " + EditNumbers.say(p.type, it.value) }
        Text(if (wrong) range ?: "" else read ?: range ?: "", Modifier.padding(horizontal = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = if (wrong) glassError() else glassMuted(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val low = LocalConfiguration.current.screenHeightDp < 480
        KeyPad(desk, onSystem = {}, spoken = aids.accessibility, modifier = Modifier.fillMaxWidth().height(KeyPadSize.strip + KeyPadSize.foot + (if (low) KeyPadSize.rowLow else KeyPadSize.row) * 4))
    }
}

/** What the number may be: "od 40 cm do 3,20 m". */
@Composable
private fun rangeWord(p: EditParam): String? {
    val low = p.min?.let { EditNumbers.say(p.type, it) }
    val high = p.max?.let { EditNumbers.say(p.type, it) }
    return when {
        low != null && high != null -> stringResource(R.string.house_edit_range, low, high)
        low != null -> stringResource(R.string.house_edit_from, low)
        high != null -> stringResource(R.string.house_edit_to, high)
        else -> null
    }
}

@Composable
private fun UnitSwitch(unit: EditUnit, onUnit: (EditUnit) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(15.dp)).background(glassFill()).selectableGroup()) {
        for ((u, label, spoken) in listOf(Triple(EditUnit.METRE, R.string.house_edit_metres, R.string.house_edit_metres_word), Triple(EditUnit.CENTIMETRE, R.string.house_edit_centimetres, R.string.house_edit_centimetres_word))) {
            val on = u == unit
            val words = stringResource(spoken)
            Box(Modifier.widthIn(min = Sizes.touch).heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(if (on) glassWash() else Color.Transparent).selectable(on, role = Role.RadioButton) { onUnit(u) }.semantics { contentDescription = words }, contentAlignment = Alignment.Center) {
                Text(stringResource(label), color = if (on) glassAccent() else glassMuted(), style = MaterialTheme.typography.titleSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

/** Any colour at all: three strips, each a thing to slide or to hear and adjust. The house wears it when the finger lifts. */
@Composable
internal fun ColourPage(session: EditSession, key: String) {
    val p = session.param(key)?.let(session::shown) ?: return
    val start = remember(key) { EditColours.hsv(p.word?.let(EditColours::parse) ?: 0xD3D3CF) }
    var hue by remember(key) { mutableFloatStateOf(start[0]) }
    var saturation by remember(key) { mutableFloatStateOf(start[1]) }
    var bright by remember(key) { mutableFloatStateOf(start[2]) }
    val rgb = EditColours.rgb(hue, saturation, bright)
    fun wear() = session.set(key, JsonPrimitive(EditColours.hex(EditColours.rgb(hue, saturation, bright))))
    val (shelf, i) = EditColours.nearest(rgb)
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = Space.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PageHead(paramWord(key, session.sheet?.kind), session::home) }
            Text(stringArrayResource(shelf.names)[i], Modifier.widthIn(max = 110.dp), color = glassMuted(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = glassInk().copy(alpha = 0.22f)
            Box(Modifier.padding(horizontal = Space.m).size(40.dp).drawBehind { drawCircle(EditColours.of(rgb)); drawCircle(line, style = Stroke(1.dp.toPx())) })
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            Strip(stringResource(R.string.house_edit_hue), hue / 360f, WHEEL_LINE, stringResource(R.string.house_edit_degrees, hue.roundToInt()), { hue = (it * 360f).coerceAtMost(359.9f) }, ::wear)
            Strip(stringResource(R.string.house_edit_saturation), saturation, listOf(EditColours.of(EditColours.rgb(hue, 0f, bright)), EditColours.of(EditColours.rgb(hue, 1f, bright))), stringResource(R.string.house_edit_percent, (saturation * 100).roundToInt()), { saturation = it }, ::wear)
            Strip(stringResource(R.string.house_edit_brightness), bright, listOf(Color.Black, EditColours.of(EditColours.rgb(hue, saturation, 1f))), stringResource(R.string.house_edit_percent, (bright * 100).roundToInt()), { bright = it }, ::wear)
        }
    }
}

@Composable
private fun Strip(name: String, at: Float, colours: List<Color>, spoken: String, onMove: (Float) -> Unit, onLift: () -> Unit) {
    val ink = glassInk()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Text(name, Modifier.width(78.dp * LocalDensity.current.fontScale), color = glassInk(), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Box(Modifier.weight(1f).height(Sizes.touch).semantics {
            contentDescription = name
            stateDescription = spoken
            progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
            setProgress { onMove(it.coerceIn(0f, 1f)); onLift(); true }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val r = 14.dp.toPx()
                fun share(x: Float) = ((x - r) / (size.width - 2 * r).coerceAtLeast(1f)).coerceIn(0f, 1f)
                val down = awaitFirstDown()
                down.consume()
                onMove(share(down.position.x))
                horizontalDrag(down.id) { it.consume(); onMove(share(it.position.x)) }
                onLift()
            }
        }.drawBehind {
            val r = 14.dp.toPx()
            val high = 20.dp.toPx()
            val top = (size.height - high) / 2
            drawRoundRect(Brush.horizontalGradient(colours, startX = r, endX = size.width - r), Offset(0f, top), Size(size.width, high), CornerRadius(high / 2))
            drawRoundRect(ink, Offset(0f, top), Size(size.width, high), CornerRadius(high / 2), alpha = 0.2f, style = Stroke(1.dp.toPx()))
            val c = Offset(r + at * (size.width - 2 * r), size.height / 2)
            drawCircle(Color.Black, r + 1.dp.toPx(), c, 0.35f)
            drawCircle(Color.White, r, c)
            drawCircle(ink, r - 5.dp.toPx(), c, 0.8f, Stroke(1.5.dp.toPx()))
        })
    }
}

/** Once round the hues, as a line. */
private val WHEEL_LINE: List<Color> = List(13) { EditColours.of(EditColours.rgb((it * 30f).coerceAtMost(359f), 0.8f, 0.92f)) }
