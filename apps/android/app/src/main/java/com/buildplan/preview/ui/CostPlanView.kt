package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.R
import com.buildplan.preview.costs.CostPlan
import com.buildplan.preview.costs.CostRegion
import com.buildplan.preview.costs.PlanBounds
import com.buildplan.preview.costs.PlanHit
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.costs.StoreyPlan
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * K1.5: the storey plan the owner picks rooms on. Drawn from the model's own triangles ([com.buildplan.preview.costs.FloorPlans])
 * in an architectural hand: light floors, thick dark exterior walls, thinner interior walls, gaps where the doors are,
 * a pale line where a window is, small names inside the rooms. A chosen room is filled with its split colour and
 * carries its share as a badge (never colour alone); a chosen storey lights its exterior walls.
 */

/** The plan's inks: a light sheet of paper on the dark card. */
object PlanInk {
    val Paper = Color(0xFFDDE2E7)
    val Floor = Color(0xFFF8F9FA)
    val Exterior = Color(0xFF1A1F25)
    val Interior = Color(0xFF5A636D)
    val Window = Color(0xFFBFDDF2)
    val Name = Color(0xFF353D46)
    val Outline = Color(0xFF1A1F25)
    val Badge = Color(0xF21A1F25)
    val OnBadge = Color(0xFFF8F9FA)

    /** The chosen storey's walls: the accent, deepened to read on paper. */
    val StoreyWall = Color(0xFF17876B)
    val StoreyHalo = Color(0x8C7FE3C4)
    val StoreyWash = Color(0x337FE3C4)
}

/** What the plan shows as chosen: each chosen region's colour and share; or the whole storey. */
data class PlanSelection(val regions: Map<String, Pair<Color, Int>> = emptyMap(), val storey: Boolean = false)

/** The plan in metres → the canvas in pixels: [scale] pixels per metre, then [tx], [tz]. */
private class PlanTransform(val scale: Float, val tx: Float, val tz: Float) {
    fun toScreen(p: PlanPoint) = Offset((p.x * scale + tx).toFloat(), (p.z * scale + tz).toFloat())

    fun toPlan(o: Offset) = PlanPoint(((o.x - tx) / scale).toDouble(), ((o.y - tz) / scale).toDouble())
}

/** The house fitted to [size] with [padPx] around it. */
private fun fit(frame: PlanBounds, size: Size, padPx: Float): PlanTransform {
    val w = max(1f, size.width - 2 * padPx)
    val h = max(1f, size.height - 2 * padPx)
    val fw = max(frame.width, 0.5).toFloat()
    val fd = max(frame.depth, 0.5).toFloat()
    val s = min(w / fw, h / fd)
    return PlanTransform(s, (size.width - fw * s) / 2f - frame.minX.toFloat() * s, (size.height - fd * s) / 2f - frame.minZ.toFloat() * s)
}

/** One storey's shapes as paths in metres, made once per storey. */
private class StoreyPaths(storey: StoreyPlan) {
    val regions: Map<String, Path> = storey.regions.associate { r ->
        r.id to Path().apply {
            for (t in 0 until r.triangleCount) {
                val o = t * 6
                moveTo(r.triangles[o].toFloat(), r.triangles[o + 1].toFloat())
                lineTo(r.triangles[o + 2].toFloat(), r.triangles[o + 3].toFloat())
                lineTo(r.triangles[o + 4].toFloat(), r.triangles[o + 5].toFloat())
                close()
            }
        }
    }
    val outlines: Map<String, Path> = storey.regions.associate { r ->
        r.id to Path().apply {
            for (e in r.edges) {
                moveTo(e.a.x.toFloat(), e.a.z.toFloat())
                lineTo(e.b.x.toFloat(), e.b.z.toFloat())
            }
        }
    }
    val exterior: List<Path> = storey.walls.filter { it.exterior }.map { wallPath(it.loops) }
    val interior: List<Path> = storey.walls.filter { !it.exterior }.map { wallPath(it.loops) }

    private fun wallPath(loops: List<List<PlanPoint>>) = Path().apply {
        fillType = PathFillType.EvenOdd
        for (loop in loops) {
            moveTo(loop[0].x.toFloat(), loop[0].z.toFloat())
            for (p in loop.drop(1)) lineTo(p.x.toFloat(), p.z.toFloat())
            close()
        }
    }
}

/** The drawing itself, shared by the picker and the list's small plan. */
private fun DrawScope.drawStorey(storey: StoreyPlan, paths: StoreyPaths, t: PlanTransform, selection: PlanSelection, fine: Boolean) {
    val px = 1f / t.scale
    withTransform({
        translate(t.tx, t.tz)
        scale(t.scale, t.scale, pivot = Offset.Zero)
    }) {
        for (r in storey.regions) {
            val chosen = selection.regions[r.id]
            drawPath(paths.regions.getValue(r.id), chosen?.first ?: PlanInk.Floor)
        }
        if (selection.storey) for (r in storey.regions) drawPath(paths.regions.getValue(r.id), PlanInk.StoreyWash)
        // a chosen room's outline: its shape stays readable whatever its colour
        for (r in storey.regions) {
            if (selection.regions[r.id] == null) continue
            drawPath(paths.outlines.getValue(r.id), PlanInk.Outline, style = Stroke(width = (if (fine) 1.5f else 1f) * density * px))
        }
        for (p in paths.interior) drawPath(p, PlanInk.Interior)
        if (selection.storey) for (p in paths.exterior) drawPath(p, PlanInk.StoreyHalo, style = Stroke(width = 7f * density * px))
        for (p in paths.exterior) drawPath(p, if (selection.storey) PlanInk.StoreyWall else PlanInk.Exterior)
        if (fine) {
            for (w in storey.windows) {
                drawLine(
                    PlanInk.Window,
                    Offset(w.line.a.x.toFloat(), w.line.a.z.toFloat()),
                    Offset(w.line.b.x.toFloat(), w.line.b.z.toFloat()),
                    strokeWidth = 3f * density * px,
                    cap = StrokeCap.Butt,
                )
            }
        }
    }
}

/**
 * The picker: one storey, a tap toggles the room under the finger or (on the exterior walls) the whole storey; two
 * fingers zoom and pan, one finger pans once zoomed in (at rest a vertical drag still scrolls the card).
 */
@Composable
fun CostPlanPicker(
    plan: CostPlan,
    storey: StoreyPlan,
    storeyName: String,
    /** The names written inside the rooms (short). */
    labels: Map<String, String>,
    /** The names TalkBack says (whole). */
    spokenLabels: Map<String, String>,
    selection: PlanSelection,
    onRegion: (CostRegion) -> Unit,
    onStorey: () -> Unit,
    modifier: Modifier = Modifier,
    /** K1.6: a plan in half the card's width — a name is written only where it fits whole. */
    compact: Boolean = false,
) {
    val paths = remember(storey) { StoreyPaths(storey) }
    val measurer = rememberTextMeasurer()
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val currentStorey by rememberUpdatedState(storey)
    val tapRegion by rememberUpdatedState(onRegion)
    val tapStorey by rememberUpdatedState(onStorey)
    val regions = plan.regionsOn(storey.levelId)

    val selectedNames = regions.filter { selection.regions[it.id] != null }
        .joinToString(", ") { "${spokenLabels[it.id].orEmpty()} ${percentText(selection.regions.getValue(it.id).second)} %" }
    val state = when {
        selection.storey -> stringResource(R.string.costs_plan_state_storey)
        selectedNames.isNotEmpty() -> stringResource(R.string.costs_plan_state_rooms, selectedNames)
        else -> stringResource(R.string.costs_plan_state_none)
    }
    val description = stringResource(R.string.costs_plan_description, storeyName)
    val selectWords = regions.associate { r ->
        val name = spokenLabels[r.id].orEmpty()
        r.id to if (selection.regions[r.id] != null) stringResource(R.string.costs_plan_unselect, name) else stringResource(R.string.costs_plan_select, name)
    }
    val storeyWords = stringResource(R.string.costs_plan_select_storey, storeyName)

    run {
        Box(
            modifier
                .clip(RoundedCornerShape(Radius.control))
                .background(PlanInk.Paper),
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .semantics {
                        contentDescription = description
                        stateDescription = state
                        customActions = regions.map { r -> CustomAccessibilityAction(selectWords.getValue(r.id)) { tapRegion(r); true } } +
                            CustomAccessibilityAction(storeyWords) { tapStorey(); true }
                    }
                    .pointerInput(plan) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var travelled = 0f
                            var multi = false
                            var handled = false
                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.count { it.pressed }
                                if (pressed >= 2) {
                                    multi = true
                                    val z = event.calculateZoom()
                                    val c = event.calculateCentroid()
                                    val next = (zoom * z).coerceIn(1f, MAX_ZOOM)
                                    val base = (c - pan) / zoom
                                    pan = clampPan(c - base * next + event.calculatePan(), next, size.width.toFloat(), size.height.toFloat())
                                    zoom = next
                                    event.changes.forEach { it.consume() }
                                } else {
                                    val c = event.changes.firstOrNull { it.id == down.id }
                                    if (c != null) {
                                        travelled += c.positionChange().getDistance()
                                        if (c.isConsumed) handled = true
                                        if (zoom > 1.01f && travelled > viewConfiguration.touchSlop && !handled) {
                                            pan = clampPan(pan + c.positionChange(), zoom, size.width.toFloat(), size.height.toFloat())
                                            c.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                            if (!multi && !handled && travelled <= viewConfiguration.touchSlop) {
                                val base = fit(plan.frame, Size(size.width.toFloat(), size.height.toFloat()), PAD.toPx())
                                val t = PlanTransform(base.scale * zoom, base.tx * zoom + pan.x, base.tz * zoom + pan.y)
                                val slop = TAP_REACH.toPx() / t.scale
                                when (val hit = currentStorey.hit(t.toPlan(down.position), slop.toDouble())) {
                                    PlanHit.Storey -> tapStorey()
                                    is PlanHit.Region -> plan.region(hit.id)?.let { tapRegion(it) }
                                    null -> Unit
                                }
                            }
                        }
                    },
            ) {
                val base = fit(plan.frame, size, PAD.toPx())
                val t = PlanTransform(base.scale * zoom, base.tx * zoom + pan.x, base.tz * zoom + pan.y)
                drawStorey(storey, paths, t, selection, fine = true)
                drawNames(storey, labels, selection, t, measurer, compact)
            }
            if (zoom > 1.01f) {
                // K1.6: an icon, not a word — on a half-width plan the word covered a room.
                val fitWords = stringResource(R.string.costs_plan_fit)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(Sizes.touch)
                        .clickable(role = Role.Button) {
                            zoom = 1f
                            pan = Offset.Zero
                        }
                        .semantics { contentDescription = fitWords },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(32.dp).background(PlanInk.Badge, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(ShellIcons.fit, contentDescription = null, tint = PlanInk.OnBadge, modifier = Modifier.size(Sizes.iconSmall))
                    }
                }
            }
        }
    }
}

/** Names inside the rooms, and each chosen room's share as a badge. A name that does not fit is cut with an ellipsis. */
private fun DrawScope.drawNames(storey: StoreyPlan, labels: Map<String, String>, selection: PlanSelection, t: PlanTransform, measurer: TextMeasurer, compact: Boolean) {
    val nameStyle = TextStyle(color = PlanInk.Name, fontSize = if (compact) 10.sp else 11.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
    val badgeStyle = TextStyle(color = PlanInk.OnBadge, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    for (r in storey.regions) {
        val tl = t.toScreen(PlanPoint(r.bounds.minX, r.bounds.minZ))
        val br = t.toScreen(PlanPoint(r.bounds.maxX, r.bounds.maxZ))
        val w = abs(br.x - tl.x)
        val h = abs(br.y - tl.y)
        val at = t.toScreen(r.labelAt)
        val chosen = selection.regions[r.id]
        val badge: TextLayoutResult? = chosen?.let { measurer.measure("${percentText(it.second)} %", badgeStyle) }
        val badgeH = badge?.let { it.size.height + 4.dp.toPx() } ?: 0f
        val name: TextLayoutResult? = if (w >= 34.dp.toPx() && h >= 20.dp.toPx()) {
            val text = labels[r.id].orEmpty()
            val maxWidth = max(1, (w * 0.9f).roundToInt())
            // a second line only between words: a word too long for the room is cut with an ellipsis, never split
            val wordsFit = text.split(' ').all { measurer.measure(it, nameStyle).size.width <= maxWidth }
            measurer.measure(
                text,
                nameStyle,
                overflow = TextOverflow.Ellipsis,
                maxLines = if (wordsFit && h - badgeH >= 40.dp.toPx()) 2 else 1,
                constraints = Constraints(maxWidth = maxWidth),
            ).takeUnless { compact && (it.hasVisualOverflow || !wordsFit) }
        } else {
            null
        }
        val total = (name?.size?.height ?: 0) + badgeH
        var y = at.y - total / 2f
        if (name != null) {
            drawText(name, topLeft = Offset(at.x - name.size.width / 2f, y))
            y += name.size.height + 2.dp.toPx()
        }
        if (badge != null) {
            val padX = 6.dp.toPx()
            val bw = badge.size.width + 2 * padX
            val bh = badge.size.height + 2.dp.toPx()
            drawRoundRect(PlanInk.Badge, topLeft = Offset(at.x - bw / 2f, y), size = Size(bw, bh), cornerRadius = CornerRadius(bh / 2f))
            drawText(badge, topLeft = Offset(at.x - badge.size.width / 2f, y + 1.dp.toPx()))
        }
    }
}

/** Keep the zoomed drawing covering the view: it can be moved, never pushed off. */
private fun clampPan(p: Offset, zoom: Float, w: Float, h: Float): Offset =
    Offset(p.x.coerceIn(w - w * zoom, 0f), p.y.coerceIn(h - h * zoom, 0f))

/** The list's small plan of a cost: the storey with its chosen rooms (or the whole storey) filled; nothing to touch. */
@Composable
fun PlanThumbnail(plan: CostPlan, storey: StoreyPlan, selection: PlanSelection, modifier: Modifier = Modifier) {
    val paths = remember(storey) { StoreyPaths(storey) }
    Canvas(
        modifier
            .clip(RoundedCornerShape(Radius.tick * 3))
            .background(PlanInk.Paper)
            .clearAndSetSemantics { },
    ) {
        drawStorey(storey, paths, fit(plan.frame, size, 3.dp.toPx()), selection, fine = false)
    }
}

/** How far into the drawing two fingers can zoom. */
private const val MAX_ZOOM = 6f

/** The paper's margin round the house. */
private val PAD = 14.dp

/** How far from a room or a wall a fingertip still counts, on screen. */
private val TAP_REACH = 14.dp
