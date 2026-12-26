package com.buildplan.preview.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import com.buildplan.preview.costs.Breakdown
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostRegion
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.Place
import com.buildplan.preview.costs.Spending
import com.buildplan.preview.costs.StoreyPlan
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.SpendingForm
import com.buildplan.preview.scene.ModelScene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class SpendingLine(val key: String, val title: String, val amount: Money, val color: Color) {
    val shortTitle: String get() = title.substringBefore(" (").ifBlank { title }
}
internal data class SpendingSlice(val line: SpendingLine, val share: Double, val grouped: Boolean = false) {
    val color get() = line.color
}

internal val OtherInk = Color(0xFF99A5B1)
private val chartInks = listOf(
    0xFF72DCC0, 0xFFFFBD78, 0xFF8DAFFE, 0xFFE992A3, 0xFFB8A0EE, 0xFF87CDDF,
    0xFF72DCC0, 0xFFC1D886, 0xFFED9276, 0xFF8DAFFE, 0xFF6AC0B3, 0xFFE5ADCD,
    0xFF9BC486, 0xFFFFBD78, 0xFF6AADE5, 0xFFB8A0EE, 0xFFC6D48C, 0xFFECB968,
    0xFF7EC990, 0xFFAB98EE, 0xFF86B5CF, 0xFFDF9987,
).map { Color(it) }
private val categoryInks = CostCatalog.BUILT_IN.mapIndexed { i, category -> category.key to chartInks[i % chartInks.size] }.toMap()
private fun keyInk(key: String) = chartInks[Math.floorMod(key.hashCode(), chartInks.size)]

@Composable
internal fun spendingLines(
    spending: Spending, book: CostBook, breakdown: Breakdown, choices: CostTargetChoices, atHouse: Boolean,
): List<SpendingLine> {
    val lines = when (breakdown) {
        Breakdown.STAGE -> spending.stages.map { (key, amount) ->
            SpendingLine(key?.key.orEmpty(), stringResource(key?.labelRes() ?: R.string.stats_no_stage), amount,
                key?.let { chartInks[it.ordinal % chartInks.size] } ?: OtherInk)
        }
        Breakdown.CATEGORY -> spending.categories.map { (key, amount) ->
            SpendingLine(key, categoryLabel(key, book.customCategories), amount, categoryInks[key] ?: keyInk(key))
        }
        Breakdown.TYPE -> spending.types.map { (type, amount) ->
            SpendingLine(type.name, stringResource(type.labelRes()), amount, chartInks[type.ordinal])
        }
        Breakdown.PLACE -> spending.places.entries.mapIndexed { index, (key, child) ->
            val title = when (key) {
                Place.DIRECT -> stringResource(if (atHouse) R.string.stats_general_house else R.string.stats_general_floor)
                Place.OUTSIDE -> stringResource(R.string.costs_target_outside)
                Place.UNKNOWN -> stringResource(R.string.stats_unmapped)
                else -> if (atHouse) storeyLabel(key.substringAfter(':'), choices)
                    else choices.plan.region(key.substringAfter(':'))?.let { statisticsRoomLabel(it, choices) }
                        ?: stringResource(R.string.stats_unmapped)
            }
            SpendingLine(key, title, child.total, chartInks[index % chartInks.size])
        }
    }
    return remember(lines) { rankedLines(lines) }
}

/** Custom categories and different stages can map to the same swatch. Give each visible slice a distinct ink. */
internal fun rankedLines(lines: List<SpendingLine>): List<SpendingLine> {
    val ranked = lines.sortedWith(compareByDescending<SpendingLine> { it.amount.minorUnits }.thenBy { it.key })
    val used = mutableSetOf<Color>()
    // A missing stage normally uses grey too. Reserve it for the combined tail when both occur.
    if (ranked.size > TOP_SLICES + 1) used.add(OtherInk)
    return ranked.map { line ->
        if (used.add(line.color)) line
        else line.copy(color = chartInks.firstOrNull { used.add(it) } ?: line.color)
    }
}

@Composable
internal fun pieSlices(lines: List<SpendingLine>, total: Money): List<SpendingSlice> {
    val other = stringResource(R.string.stats_other)
    return remember(lines, total, other) { sliceData(lines, total, other) }
}

internal fun percent(share: Double): String = when {
    share > 0 && share < 0.001 -> "<0,1%"
    share >= 0.9995 && share < 1.0 -> ">99,9%"
    else -> String.format(PRODUCT_LOCALE, "%.1f", share * 100).removeSuffix(",0").removeSuffix(".0") + "%"
}

/** A sector's words, measured when the numbers change; the camera only moves them. */
private class SectorLabel(val middle: Double, val share: Double, val color: Color, val full: TextLayoutResult, val number: TextLayoutResult)
private class Leader(val anchor: Offset, val elbow: Offset, val label: SectorLabel)

/** What answered the last touch, in the model's metres: a room's floor, a storey's block or the plot. */
private sealed interface Touched {
    class Floor(val triangles: List<Vec3>) : Touched
    class Block(val corners: List<Vec3>) : Touched
    class Lawn(val edge: List<Vec3>) : Touched
}

/**
 * Everything the statistics write onto the picture: the ring on the ground, its labels, the open storey's rooms
 * with their amounts, and the short light over what was just touched. Drawn over the 3D view with the very camera
 * the frame was made with. It is drawn again when that camera, the ring or the light moves, and otherwise not at all.
 */
@Composable
internal fun SpendingDrawing(
    model: PreviewViewModel, scene: ModelScene, pie: SpendingPiePosition, slices: List<SpendingSlice>,
    focus: StatisticsFocus, storey: StoreyPlan?, rooms: List<CostRegion>, roomTotals: Map<String, String>, yard: Yard,
    /** The rooms of the open storey that stand as blocks, with their full height and shade; empty when none do. */
    blocks: List<SpendingForm.Block>,
    /** "390 zł/m²" for each of them. */
    prices: Map<String, String>,
    /** The sector whose entries are open: the others step back. */
    chosen: String?, touches: Int, reveal: () -> Float,
    /** The glass as it stands in this frame: nothing is written under it, also while the camera is still on its way. */
    glass: () -> Rect,
) {
    val motion = LocalMotionPolicy.current
    val ring = remember { RingMotion(pie) }
    LaunchedEffect(pie, slices) { ring.go(pie, slices, motion.reduced) }
    // What stands in the scene is made of these same numbers, once a frame, by whoever draws the frame.
    val solids = remember { SpendingSolids() }
    SideEffect {
        solids.ring = ring; solids.chosen = chosen; solids.onLawn = focus.roomId == null
        solids.blocks = blocks; solids.reduced = motion.reduced; solids.reveal = reveal
        solids.floorReady = { model.statisticsFloorReady }
    }
    DisposableEffect(model) {
        model.spendingForm = solids::at
        onDispose { if (model.spendingForm != null) model.spendingForm = null }
    }

    // The light over what was touched: once, half a second, then nothing.
    var touched by remember { mutableStateOf<Touched?>(null) }
    val light = remember { Animatable(0f) }
    val seen = remember { intArrayOf(touches) }
    LaunchedEffect(touches, focus) {
        if (touches == seen[0]) return@LaunchedEffect
        seen[0] = touches
        touched = touchedOf(focus, scene, storey, rooms, yard) ?: return@LaunchedEffect
        light.snapTo(1f)
        if (motion.reduced) {
            kotlinx.coroutines.delay(LIGHT_MS.toLong())
            light.snapTo(0f)
        } else light.animateTo(0f, tween(LIGHT_MS))
        touched = null
    }
    val floorIn = animateFloatAsState(if (model.statisticsFloorReady) 1f else 0f, motion.enter(), label = "statisticsFloor")

    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(color = Paper, fontFeatureSettings = "tnum")
    val floor = storey?.floorElevation(scene)
    val selected = focus.roomId
    val house = remember(scene, selected) { if (selected != null) emptyList() else scene.bounds.base() }
    Spacer(Modifier.fillMaxSize().graphicsLayer { alpha = reveal() }.drawWithContent {
        val pane = glass()
        // The panel has the foot of an upright window, or the side of a wide one.
        if (pane.width > size.width * 0.6f) clipRect(bottom = pane.top) { this@drawWithContent.drawContent() }
        else clipRect(left = pane.right) { this@drawWithContent.drawContent() }
    }.drawWithCache {
        val margin = 6.dp.toPx()
        val pad = 7.dp.toPx()
        val labelWidth = (size.width * 0.36f - 2 * pad).toInt().coerceAtLeast(1)
        var middle = 0.0
        val labels = slices.mapNotNull { slice ->
            val at = middle + slice.share / 2
            middle += slice.share
            // A sliver has no room for a word beside it; its row in the panel has them all.
            if (slice.share < LABEL_FROM) return@mapNotNull null
            // Percentage first so it survives truncation.
            SectorLabel(at, slice.share, slice.color,
                measurer.measure(percent(slice.share) + "  " + slice.line.shortTitle, style, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = labelWidth)),
                measurer.measure(percent(slice.share), style, maxLines = 1))
        }
        val borders = if (floor == null) emptyList() else rooms.sortedBy { it.id == selected }.map { room ->
            (room.id == selected) to room.region.edges.map { Vec3(it.a.x, floor, it.a.z) to Vec3(it.b.x, floor, it.b.z) }
        }
        val tint = if (floor == null || selected == null) emptyList() else rooms.find { it.id == selected }?.let { floorOf(it, floor) }.orEmpty()
        // The large room amounts get first choice of space. A dot still marks the
        // selectable floor when a room is empty or the printed amounts would collide.
        val tags = if (floor == null || selected != null) emptyList() else {
            rooms.sortedByDescending { it.region.areaM2 }.map { room ->
                val at = room.region.labelAt
                Triple(room, Vec3(at.x, floor + (blocks.firstOrNull { it.shape.id == room.id }?.height ?: 0f), at.z), roomTotals[room.id]?.let { total ->
                    // The room's own sum first; what a square metre of it cost under it, where there is room for two lines.
                    val price = prices[room.id]?.let {
                        measurer.measure(androidx.compose.ui.text.buildAnnotatedString {
                            append(total); append("\n")
                            pushStyle(androidx.compose.ui.text.SpanStyle(fontSize = style.fontSize * 0.86f, color = Paper.copy(alpha = 0.72f))); append(it); pop()
                        }, style.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), maxLines = 2)
                    }
                    listOfNotNull(price, measurer.measure(total, style, maxLines = 1))
                }.orEmpty())
            }
        }
        val occupied = ArrayList<Rect>(tags.size)
        val outline = Path()
        val line = 1.dp.toPx()
        val leaders = ArrayList<Leader>(labels.size)
        val base = ArrayList<Offset>(house.size)
        val gap = (labels.maxOfOrNull { it.full.size.height } ?: 0) + pad * 2
        onDrawBehind {
            val projection = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
            fun pixel(x: Double, y: Double, z: Double): Offset = projection.project(x, y, z, { Offset.Unspecified }) { a, b -> Offset(a, b) }
            fun pixel(p: Vec3): Offset = pixel(p.x, p.y, p.z)
            val frame = model.statisticsInsets
            val leftEdge = frame.left + margin
            val rightEdge = size.width - frame.right - margin

            fun fill(triangles: List<Vec3>, color: Color) {
                outline.reset()
                for (i in triangles.indices step 3) {
                    val a = pixel(triangles[i])
                    val b = pixel(triangles[i + 1])
                    val c = pixel(triangles[i + 2])
                    if (a.isUnspecified || b.isUnspecified || c.isUnspecified) continue
                    outline.moveTo(a.x, a.y); outline.lineTo(b.x, b.y); outline.lineTo(c.x, c.y); outline.close()
                }
                drawPath(outline, color)
            }
            val glow = light.value
            if (glow > 0f) touched?.let { what ->
                if (what is Touched.Floor) fill(what.triangles, Palette.Accent.copy(alpha = 0.42f * glow)) else {
                    val points = (if (what is Touched.Block) what.corners else (what as Touched.Lawn).edge).map(::pixel)
                    if (points.none { it.isUnspecified }) {
                        val round = if (what is Touched.Block) RingLabels.hull(points) else points
                        outline.reset()
                        round.forEachIndexed { i, p -> if (i == 0) outline.moveTo(p.x, p.y) else outline.lineTo(p.x, p.y) }
                        outline.close()
                        drawPath(outline, Palette.Accent.copy(alpha = (if (what is Touched.Block) 0.34f else 0.2f) * glow))
                        drawPath(outline, Palette.Accent.copy(alpha = glow), style = Stroke(2.dp.toPx()))
                    }
                }
            }

            val open = floorIn.value
            if (open > 0f && floor != null) {
                if (tint.isNotEmpty()) fill(tint, Palette.Accent.copy(alpha = 0.17f * open))
                for ((active, edges) in borders) {
                    // The blocks show their rooms themselves.
                    if (!active && blocks.isNotEmpty()) continue
                    outline.reset()
                    for ((from, to) in edges) {
                        val a = pixel(from)
                        if (a.isUnspecified) continue
                        val b = pixel(to)
                        if (b.isUnspecified) continue
                        outline.moveTo(a.x, a.y)
                        outline.lineTo(b.x, b.y)
                    }
                    drawPath(outline, Palette.Ground.copy(alpha = 0.65f * open), style = Stroke(if (active) 4.5.dp.toPx() else 1.8.dp.toPx()))
                    drawPath(outline, if (active) Palette.Accent.copy(alpha = open) else Paper.copy(alpha = 0.8f * open),
                        style = Stroke(if (active) 2.5.dp.toPx() else 0.65.dp.toPx()))
                }
                occupied.clear()
                for ((room, point, words) in tags) {
                    val p = pixel(point)
                    if (p.isUnspecified) continue
                    val a = pixel(room.region.bounds.minX, point.y, room.region.bounds.minZ)
                    val b = pixel(room.region.bounds.maxX, point.y, room.region.bounds.maxZ)
                    if (a.isUnspecified || b.isUnspecified) continue
                    var rect = Rect.Zero
                    val label = words.firstOrNull { said ->
                        // The second line only where the block is still seen round the words.
                        if (said.lineCount > 1 && (abs(b.x - a.x) < said.size.width * 1.35f || abs(b.y - a.y) < said.size.height * 1.7f)) return@firstOrNull false
                        rect = Rect(p.x - said.size.width / 2f - pad, p.y - (said.size.height + pad) / 2f, p.x + said.size.width / 2f + pad, p.y + (said.size.height + pad) / 2f)
                        rect.left >= leftEdge && rect.right <= rightEdge && rect.top >= frame.top && rect.bottom <= size.height - frame.bottom && occupied.none { it.overlaps(rect) }
                    }
                    if (label == null) {
                        val dot = Rect(p, pad)
                        if (dot.left >= leftEdge && dot.right <= rightEdge && dot.top >= frame.top &&
                            dot.bottom <= size.height - frame.bottom && occupied.none { it.overlaps(dot) }) {
                            occupied.add(dot)
                            drawCircle(Paper, pad, p, alpha = open)
                            drawCircle(Palette.GlassAccent, pad * 0.79f, p, alpha = open)
                        }
                        continue
                    }
                    occupied.add(rect.inflate(margin))
                    drawRoundRect(Palette.Sheet.copy(alpha = 0.9f * open), rect.topLeft, rect.size, CornerRadius(minOf(rect.height / 2, 13.dp.toPx())))
                    drawText(label, topLeft = Offset(rect.left + pad, rect.top + pad / 2), alpha = open)
                }
            }

            // The ring itself stands in the scene ([SpendingSolids]); here is only where its words may go.
            val t = ring.t
            val at = ring.change.place(t)
            val rise = at.radius * SpendingForm.HEIGHT
            val c = Vec3(at.center.x, at.center.y + rise, at.center.z)
            var chartLeft = Float.MAX_VALUE
            var chartRight = -Float.MAX_VALUE
            for (i in 0 until STEPS_PER_TURN) {
                val angle = 2 * PI * i / STEPS_PER_TURN
                val v = pixel(c.x + cos(angle) * at.radius, c.y, c.z + sin(angle) * at.radius)
                if (v.isUnspecified) return@onDrawBehind
                chartLeft = minOf(chartLeft, v.x)
                chartRight = maxOf(chartRight, v.x)
            }

            // The words come once the ring has landed.
            val words = smoothstep((t - 0.62f) / 0.38f)
            if (words <= 0f || labels.isEmpty()) return@onDrawBehind
            val center = pixel(c)
            if (center.isUnspecified || center.x !in 0f..size.width || center.y !in 0f..size.height) return@onDrawBehind
            leaders.clear()
            for (label in labels) {
                val angle = 2 * PI * label.middle - PI / 2
                val anchor = pixel(c.x + cos(angle) * at.radius * 0.9, c.y, c.z + sin(angle) * at.radius * 0.9)
                val elbow = pixel(c.x + cos(angle) * at.radius * 1.15, c.y, c.z + sin(angle) * at.radius * 1.15)
                if (anchor.isUnspecified || elbow.isUnspecified) continue
                leaders.add(Leader(anchor, elbow, label))
            }
            base.clear()
            for (corner in house) pixel(corner).let { if (!it.isUnspecified) base.add(it) }
            val low = frame.top + gap / 2
            val high = size.height - frame.bottom - gap / 2
            if (low >= high) return@onDrawBehind
            leaders.sortBy { it.elbow.y }
            for (side in 0..1) {
                val right = side == 1
                // A side with no room for every word keeps the largest shares; the rest are rows in the panel.
                var count = leaders.count { (it.elbow.x >= center.x) == right }
                val reach = if (right) RingLabels.footOver(base, chartRight + margin, rightEdge) else RingLabels.footOver(base, leftEdge, chartLeft - margin)
                val room = ((high - maxOf(low, reach?.let { it + gap / 2 } ?: low)) / gap).toInt() + 1
                var least = 0.0
                while (count > room && count > 0) {
                    least = leaders.filter { (it.elbow.x >= center.x) == right && it.label.share > least }.minOfOrNull { it.label.share } ?: break
                    count = leaders.count { (it.elbow.x >= center.x) == right && it.label.share > least }
                }
                var left = count
                var next = low
                for (leader in leaders) {
                    if ((leader.elbow.x >= center.x) != right || leader.label.share <= least) continue
                    left--
                    // Never slide a label over the ring or under the landscape panel.
                    val edge = if (right) maxOf(chartRight, leader.elbow.x) + margin else minOf(chartLeft, leader.elbow.x) - margin
                    val space = if (right) rightEdge - edge else edge - leftEdge
                    val label = leader.label.full.takeIf { it.size.width + pad * 2 <= space && !it.hasVisualOverflow } ?: leader.label.number
                    val w = label.size.width + 2 * pad
                    if (w > space) continue
                    val h = label.size.height + pad
                    val x = if (right) edge else edge - w
                    // Below the house's foot in the label's own strip: the words lie on the lawn, not on a wall.
                    val clear = RingLabels.footOver(base, x, x + w)?.let { it + h / 2 + margin } ?: low
                    val from = maxOf(next, clear)
                    val y = leader.elbow.y.coerceIn(from, maxOf(from, high - left * gap))
                    if (y > high) break
                    next = y + gap
                    val join = Offset(if (right) x else x + w, y)
                    drawLine(LeaderInk, leader.anchor, leader.elbow, strokeWidth = line, alpha = words)
                    drawLine(LeaderInk, leader.elbow, join, strokeWidth = line, alpha = words)
                    drawCircle(LeaderInk, 3 * line, leader.anchor, alpha = words)
                    drawCircle(leader.label.color, 2 * line, leader.anchor, alpha = words)
                    drawRoundRect(Palette.Ground.copy(alpha = 0.90f * words), Offset(x, y - h / 2), Size(w, h), CornerRadius(h / 2))
                    drawText(label, topLeft = Offset(x + pad, y - label.size.height / 2f), alpha = words)
                }
            }
        }
    })
}

private fun floorOf(room: CostRegion, y: Double): List<Vec3> =
    room.region.triangles.let { tri -> (tri.indices step 2).map { i -> Vec3(tri[i], y, tri[i + 1]) } }

private fun Bounds.base(): List<Vec3> =
    listOf(Vec3(min.x, min.y, min.z), Vec3(max.x, min.y, min.z), Vec3(max.x, min.y, max.z), Vec3(min.x, min.y, max.z))

private fun touchedOf(focus: StatisticsFocus, scene: ModelScene, storey: StoreyPlan?, rooms: List<CostRegion>, yard: Yard): Touched? = when {
    focus.yard -> Touched.Lawn(yard.outline())
    storey == null -> null
    focus.roomId != null -> rooms.firstOrNull { it.id == focus.roomId }?.let { Touched.Floor(floorOf(it, storey.floorElevation(scene))) }
    else -> {
        val y = storey.floorElevation(scene)
        val top = scene.levels.filter { it.elevation > y + 0.01 }.minOfOrNull { it.elevation } ?: scene.bounds.max.y
        val b = storey.bounds
        Touched.Block(Bounds(Vec3(b.minX, y, b.minZ), Vec3(b.maxX, top, b.maxZ)).corners())
    }
}

private val Paper = Color(0xFFF6F4ED)
private val LeaderInk = Color(0xFF262C2B)
private const val STEPS_PER_TURN = 40
private const val LABEL_FROM = 0.03
private const val LIGHT_MS = 620

/**
 * The ring and the blocks for the frame about to be drawn. It reads the same animations as the words beside them, so
 * the two never part; the lift of a chosen sector and the blocks' growth are its own.
 */
internal class SpendingSolids {
    var ring: RingMotion? = null
    var chosen: String? = null
    var onLawn = true
    var blocks: List<SpendingForm.Block> = emptyList()
    var reduced = false
    var reveal: () -> Float = { 1f }
    var floorReady: () -> Boolean = { true }

    private val lifts = HashMap<String, Float>()
    private val heights = HashMap<String, Float>()
    private var standing: List<SpendingForm.Block> = emptyList()
    private var last = 0L

    /** Towards [to], most of the way in a tenth of a second; exactly there at the end, so nothing is drawn for ever. */
    private fun near(from: Float, to: Float, ms: Float): Float = if (reduced || abs(to - from) < 0.002f) to else from + (to - from) * (1f - exp(-ms / 95f))

    fun at(nowMs: Long): SpendingForm? {
        val motion = ring ?: return null
        val ms = (nowMs - last).coerceIn(0L, 50L).toFloat()
        last = nowMs
        val shown = reveal()
        if (shown <= 0f) { heights.clear(); return null }
        val t = motion.t
        val change = motion.change
        val picked = chosen
        val sectors = change.arcs.map { arc ->
            val key = arc.key
            val lift = near(lifts[key] ?: 0f, if (picked != null && key == picked) 1f else 0f, ms).also { lifts[key] = it }
            val aside = near(lifts["-" + key] ?: 0f, if (picked != null && key != picked) 1f else 0f, ms).also { lifts["-" + key] = it }
            SpendingForm.Sector(arc.start(t).toFloat(), arc.sweep(t).toFloat(), lift * 0.5f, arc.color(t).toArgb(), aside)
        }.filter { it.turns > 0.0004f }
        val place = change.place(t)
        // Blocks of a storey just left go down where they stand; the new one's come up once its floor is seen.
        val wanted = if (floorReady()) blocks else emptyList()
        val all = wanted + standing.filter { old -> wanted.none { it.shape === old.shape } }
        standing = all.mapNotNull { b ->
            val to = if (wanted.any { it.shape === b.shape }) b.height else 0f
            val h = near(heights[b.shape.id] ?: 0f, to, ms * 0.55f)
            if (h <= 0f && to == 0f) { heights.remove(b.shape.id); null } else { heights[b.shape.id] = h; b }
        }
        return SpendingForm(
            SpendingForm.Ring(place.center, place.radius, smoothstep(shown), onLawn, sectors),
            standing.map { it.copy(height = (heights[it.shape.id] ?: 0f) * smoothstep(shown)) },
        )
    }
}
