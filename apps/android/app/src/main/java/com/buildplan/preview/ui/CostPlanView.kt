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
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
import com.buildplan.preview.costs.DoorSymbol
import com.buildplan.preview.costs.PlanDoorSymbol
import com.buildplan.preview.costs.PlanSymbols
import com.buildplan.preview.costs.PlanWindowSymbol
import androidx.compose.ui.unit.em
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * K1.5, restyled in K1.8, drawn on the glass in K1.9: the storey plan the owner picks rooms on. Drawn from the model's
 * own triangles ([com.buildplan.preview.costs.FloorPlans]) as an architect draws a plan, inverted for the dark glass of
 * the card (OWNER on APK 1394: "no white paper — the plans belong to the card"): walls cut and filled solid in light ink
 * at their real thickness (so the exterior walls stand heavy and the partitions, a third as thick, clearly thinner and a
 * step quieter), a door swing at every door gap (a quarter arc and the leaf) and a window as thin double lines across
 * its wall, both thinner and muted. No paper and no floor fill: an unchosen room is only its drawing on the glass. A
 * chosen room is filled with its split colour, outlined and carries its share as a badge (never colour alone); a chosen
 * storey lights its exterior walls in mint, washes its floors and carries a check in its corner. The storey's name is
 * not written (the owner tells the storeys by their shape); TalkBack hears it. Which way a door swings is a display
 * assumption ([com.buildplan.preview.costs.PlanSymbols]), never read from the project.
 */

/**
 * The plan's inks on the card's glass. Each keeps its contrast over the palest pane the adaptive tint allows
 * (`CostCardCompactTest`): the exterior walls as the card's ink (7:1), the partitions and the names as
 * its muted ink (4.5:1), the door and window symbols as a graphic (3:1).
 */
object PlanInk {
    val Exterior = Palette.Ink
    val Interior = Color(0xFFC7CED6)

    /** Door swings and window lines: thin, quieter than the walls so the walls lead. */
    val Symbol = Color(0xFF9BA5B0)
    val Name = Palette.InkMutedOnGlass

    /** Words and the outline on a chosen room's light colour. */
    val NameOnFill = Color(0xFF0E1216)
    val Outline = Color(0xFF0E1216)
    val Badge = Color(0xF20E1216)
    val OnBadge = Color(0xFFF8F9FA)

    /** The chosen storey's walls: the accent (chosen), with a halo, a wash over its floors and a check. */
    val StoreyWall = Palette.Accent
    val StoreyHalo = Color(0x667FE3C4)
    val StoreyWash = Color(0x247FE3C4)
}

/** What the plan shows as chosen: each chosen region's colour and share; or the whole storey. */
data class PlanSelection(
    val regions: Map<String, Pair<Color, Int>> = emptyMap(),
    val storey: Boolean = false,
    val equalRoomCount: Int = 0,
)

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
    return PlanTransform(s, (size.width - fw * s) / 2f - frame.minX.toFloat() * s, padPx + (h - fd * s) / 2f - frame.minZ.toFloat() * s)
}

/**
 * One storey's shapes as paths in metres. K1.9: made once per house and storey, off the main thread ([PlanGeometry]):
 * a card opening no longer builds thousands of triangles' paths and every door's swing in the middle of its morph.
 */
internal class StoreyPaths(storey: StoreyPlan, circulation: (com.buildplan.preview.costs.PlanRegion) -> Boolean = { PlanSymbols.isCirculation(it) }) {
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

    /** K1.8: the doors' swings and the windows' lines (the swing is a display assumption, [PlanSymbols]). */
    val doors: List<PlanDoorSymbol> = PlanSymbols.doors(storey, circulation)
    val windows: List<PlanWindowSymbol> = PlanSymbols.windows(storey)

    private fun wallPath(loops: List<List<PlanPoint>>) = Path().apply {
        fillType = PathFillType.EvenOdd
        for (loop in loops) {
            moveTo(loop[0].x.toFloat(), loop[0].z.toFloat())
            for (p in loop.drop(1)) lineTo(p.x.toFloat(), p.z.toFloat())
            close()
        }
    }
}

/**
 * K1.9: each storey's paths, kept per storey of the house together with the names that tell its halls (a door swings
 * out of a hall), made on a worker thread the first time a plan asks and reused by every later card and the list.
 */
internal object PlanGeometry {
    // By names too: the picker writes them, the list's small plans do not, and neither may push the other's out (1414).
    private val cache = java.util.WeakHashMap<StoreyPlan, Map<Map<String, String>, StoreyPaths>>()

    /** The paths if they are made already, else null (the plan draws once [of] has made them). */
    fun cached(storey: StoreyPlan, names: Map<String, String>): StoreyPaths? = synchronized(this) { cache[storey]?.get(names) }

    /** The paths, made now if need be (call it off the main thread). */
    fun of(storey: StoreyPlan, names: Map<String, String>): StoreyPaths {
        cached(storey, names)?.let { return it }
        val made = StoreyPaths(storey) { r -> PlanSymbols.isCirculation(r, listOfNotNull(names[r.id])) }
        synchronized(this) { cache[storey] = (cache[storey].orEmpty().entries.map { it.key to it.value }.takeLast(1) + (names to made)).toMap() }
        return made
    }
}

/** The storey's paths, made off the main thread on first use; null for the frames until they are. */
@Composable
private fun rememberStoreyPaths(storey: StoreyPlan, names: Map<String, String>): StoreyPaths? {
    val made = remember(storey, names) { mutableStateOf(PlanGeometry.cached(storey, names)) }
    LaunchedEffect(made) {
        if (made.value == null) made.value = withContext(Dispatchers.Default) { PlanGeometry.of(storey, names) }
    }
    return made.value
}

/** The drawing itself, shared by the picker and the list's small plan: on the glass, no paper and no floor fill. */
private fun DrawScope.drawStorey(storey: StoreyPlan, paths: StoreyPaths, t: PlanTransform, selection: PlanSelection, fine: Boolean) {
    val px = 1f / t.scale
    withTransform({
        translate(t.tx, t.tz)
        scale(t.scale, t.scale, pivot = Offset.Zero)
    }) {
        // only a chosen room has a floor colour; every other room is its drawing on the glass
        for (r in storey.regions) {
            val chosen = selection.regions[r.id] ?: continue
            drawPath(paths.regions.getValue(r.id), chosen.first)
        }
        if (selection.storey) for (r in storey.regions) drawPath(paths.regions.getValue(r.id), PlanInk.StoreyWash)
        // a chosen room's outline, dark between its light colour and the light walls: its shape stays readable
        for (r in storey.regions) {
            if (selection.regions[r.id] == null) continue
            drawPath(paths.outlines.getValue(r.id), PlanInk.Outline, style = Stroke(width = (if (fine) 3f else 2f) * density * px))
        }
        for (p in paths.interior) drawPath(p, PlanInk.Interior)
        if (selection.storey) for (p in paths.exterior) drawPath(p, PlanInk.StoreyHalo, style = Stroke(width = 6f * density * px))
        for (p in paths.exterior) drawPath(p, if (selection.storey) PlanInk.StoreyWall else PlanInk.Exterior)
        if (fine) {
            val thin = 0.9f * density * px
            for (w in paths.windows) drawWindow(w, thin)
            for (d in paths.doors) drawDoor(d, thin)
        }
    }
}

private fun PlanPoint.o() = Offset(x.toFloat(), z.toFloat())

/** A window: the wall opened across its thickness, thin lines at both faces and the glazing between. */
private fun DrawScope.drawWindow(w: PlanWindowSymbol, thin: Float) {
    val nx = w.nx.toFloat()
    val nz = w.nz.toFloat()
    val a = w.a.o()
    val b = w.b.o()
    val out = Offset(nx * w.outer.toFloat(), nz * w.outer.toFloat())
    val inn = Offset(-nx * w.inner.toFloat(), -nz * w.inner.toFloat())
    val opening = Path().apply {
        moveTo((a + out).x, (a + out).y)
        lineTo((b + out).x, (b + out).y)
        lineTo((b + inn).x, (b + inn).y)
        lineTo((a + inn).x, (a + inn).y)
        close()
    }
    // K1.9: the wall opened under the window is cut out of the plan's own layer (no paper to paint it with: the glass
    // shows through)
    drawPath(opening, Color.Black, blendMode = BlendMode.Clear)
    drawLine(PlanInk.Symbol, a + out, b + out, strokeWidth = thin, cap = StrokeCap.Butt)
    drawLine(PlanInk.Symbol, a + inn, b + inn, strokeWidth = thin, cap = StrokeCap.Butt)
    drawLine(PlanInk.Symbol, a, b, strokeWidth = thin, cap = StrokeCap.Butt)
}

/** A door: each leaf a line from its hinge, open at right angles, and the quarter arc its free end sweeps; a door too wide to swing, two thin lines across the gap. */
private fun DrawScope.drawDoor(d: PlanDoorSymbol, thin: Float) {
    if (d.symbol == DoorSymbol.PLAIN) {
        drawLine(PlanInk.Symbol, d.a.o(), d.b.o(), strokeWidth = thin, cap = StrokeCap.Butt)
        drawLine(PlanInk.Symbol, d.faceA.o(), d.faceB.o(), strokeWidth = thin, cap = StrokeCap.Butt)
        return
    }
    for (leaf in d.leaves) {
        val h = leaf.hinge.o()
        val r = leaf.radius.toFloat()
        val start = Math.toDegrees(kotlin.math.atan2(leaf.shut.z - leaf.hinge.z, leaf.shut.x - leaf.hinge.x)).toFloat()
        val end = Math.toDegrees(kotlin.math.atan2(leaf.open.z - leaf.hinge.z, leaf.open.x - leaf.hinge.x)).toFloat()
        var sweep = end - start
        while (sweep > 180f) sweep -= 360f
        while (sweep <= -180f) sweep += 360f
        drawArc(PlanInk.Symbol, start, sweep, useCenter = false, topLeft = Offset(h.x - r, h.y - r), size = Size(2 * r, 2 * r), style = Stroke(width = thin * 0.85f))
        drawLine(PlanInk.Symbol, h, leaf.open.o(), strokeWidth = thin * 1.6f, cap = StrokeCap.Butt)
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
    /** The storey's name: said by TalkBack, never written on the plan (K1.9). */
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
    val paths = rememberStoreyPaths(storey, spokenLabels)
    val measurer = rememberTextMeasurer()
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val currentStorey by rememberUpdatedState(storey)
    val tapRegion by rememberUpdatedState(onRegion)
    val tapStorey by rememberUpdatedState(onStorey)
    val regions = plan.regionsOn(storey.levelId)

    val selectedNames = regions.filter { selection.regions[it.id] != null }
        .joinToString(", ") { "${spokenLabels[it.id].orEmpty()} ${sharePercentText(selection.regions.getValue(it.id).second, selection.equalRoomCount)} %" }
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

    Box(
        modifier
            // K1.6: drawn into its own layer, re-rasterised only when the plan itself changes — a caret blinking in the
            // card, or the card's own redraws, then cost the plan's thousands of triangles nothing. K1.9: the layer is
            // also what a window's opening is cut out of (no paper: the card's glass shows through).
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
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
                            val base = fit(plan.frameOf(currentStorey), Size(size.width.toFloat(), size.height.toFloat()), PAD.toPx())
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
            val drawn = paths ?: return@Canvas
            val base = fit(plan.frameOf(storey), size, PAD.toPx())
            val t = PlanTransform(base.scale * zoom, base.tx * zoom + pan.x, base.tz * zoom + pan.y)
            drawStorey(storey, drawn, t, selection, fine = true)
            drawNames(storey, labels, selection, t, measurer, compact)
        }
        if (selection.storey) {
            // the whole storey chosen: a check in the plan's corner, so it is never told by the walls' colour alone
            Box(
                Modifier.align(Alignment.TopStart).padding(Space.xxs).size(20.dp).background(PlanInk.StoreyWall, CircleShape).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Icon(ShellIcons.check, contentDescription = null, tint = Palette.OnAccent, modifier = Modifier.size(14.dp))
            }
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

/**
 * What a room's label on the plan says (K1.9): its name where it helps choosing; a bare area ("5,8 m²", an unnamed room)
 * only on a full-size plan — on a half-width plan figures in every corner are clutter, and TalkBack still hears them.
 */
internal fun planLabel(label: String, compact: Boolean): String? = when {
    label.isBlank() -> null
    label.trimEnd().endsWith("m²") -> if (compact) null else label.replace(" m²", " m²")
    else -> label.uppercase(com.buildplan.preview.PRODUCT_LOCALE)
}

/** Names inside the rooms, and each chosen room's share as a badge. A name that does not fit whole is left out. */
private fun DrawScope.drawNames(storey: StoreyPlan, labels: Map<String, String>, selection: PlanSelection, t: PlanTransform, measurer: TextMeasurer, compact: Boolean) {
    // K1.8: a plan's room names: condensed capitals, a little tracking, quiet ink (dark on a chosen room's colour).
    val nameStyle = TextStyle(
        color = PlanInk.Name,
        fontFamily = MeasureFamily,
        fontSize = if (compact) 10.sp else 11.sp,
        letterSpacing = 0.06.em,
        textAlign = TextAlign.Center,
        fontWeight = FontWeight.SemiBold,
    )
    val badgeStyle = TextStyle(color = PlanInk.OnBadge, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    for (r in storey.regions) {
        val tl = t.toScreen(PlanPoint(r.bounds.minX, r.bounds.minZ))
        val br = t.toScreen(PlanPoint(r.bounds.maxX, r.bounds.maxZ))
        val w = abs(br.x - tl.x)
        val h = abs(br.y - tl.y)
        val at = t.toScreen(r.labelAt)
        val chosen = selection.regions[r.id]
        val badge: TextLayoutResult? = chosen?.let { measurer.measure("${sharePercentText(it.second, selection.equalRoomCount)} %", badgeStyle) }
        val badgeH = badge?.let { it.size.height + 4.dp.toPx() } ?: 0f
        val text = planLabel(labels[r.id].orEmpty(), compact)
        val name: TextLayoutResult? = if (text != null && w >= 34.dp.toPx() && h >= 20.dp.toPx()) {
            val maxWidth = max(1, (w * 0.9f).roundToInt())
            // a second line only between words: a word too long for the room leaves the name out, never split
            val style = if (chosen != null) nameStyle.copy(color = PlanInk.NameOnFill) else nameStyle
            val wordsFit = text.split(' ').all { measurer.measure(it, style).size.width <= maxWidth }
            measurer.measure(
                text,
                style,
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
            // held inside the room's box (an L-shaped room's label point can stand near its edge; at font scale 1.3 a
            // centred name then ran under the wall)
            val left = min(max(at.x - name.size.width / 2f, min(tl.x, br.x)), max(tl.x, br.x) - name.size.width)
            drawText(name, topLeft = Offset(left, y))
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
    val paths = rememberStoreyPaths(storey, emptyMap())
    Canvas(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .clearAndSetSemantics { },
    ) {
        val drawn = paths ?: return@Canvas
        drawStorey(storey, drawn, fit(plan.frame, size, 2.dp.toPx()), selection, fine = false)
    }
}

/** How far into the drawing two fingers can zoom. */
private const val MAX_ZOOM = 6f

/** The margin round the house: K1.9, small — no paper's edge to keep off, the plan uses its whole cell. */
private val PAD = 4.dp

/** How far from a room or a wall a fingertip still counts, on screen. */
private val TAP_REACH = 14.dp
