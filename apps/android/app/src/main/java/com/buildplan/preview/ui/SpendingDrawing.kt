package com.buildplan.preview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostRegion
import com.buildplan.preview.costs.Money
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.costs.Breakdown
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.Place
import com.buildplan.preview.costs.Spending
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt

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

private data class Sector(
    val outline: List<Vec3>, val anchor: Vec3, val elbow: Vec3, val label: TextLayoutResult,
    val number: TextLayoutResult, val color: Color,
)
private data class Leader(val anchor: Offset, val elbow: Offset, val sector: Sector)

@Composable
internal fun SpendingDrawing(model: PreviewViewModel, pie: SpendingPiePosition, slices: List<SpendingSlice>,
    rooms: List<CostRegion>, selected: String?, floor: Double?, roomTotals: Map<String, String>) {
    val measurer = rememberTextMeasurer()
    val ink = Color(0xFF262C2B)
    val paper = Color(0xFFF6F4ED)
    val style = MaterialTheme.typography.labelMedium.copy(color = paper, fontFeatureSettings = "tnum")
    // Content (including font scale and available width) changes this cache. Camera motion only projects it.
    Box(Modifier.fillMaxSize().graphicsLayer().drawWithCache {
        val margin = 6.dp.toPx()
        val pad = 7.dp.toPx()
        val labelWidth = (size.width * 0.36f - 2 * pad).toInt().coerceAtLeast(1)
        var angle = -PI / 2
        val sectors = slices.map { slice ->
            val start = angle
            val sweep = 2 * PI * slice.share
            angle += sweep
            val steps = ceil(sweep / (PI / 45)).toInt().coerceAtLeast(1)
            val air = if (slices.size == 1) 0.0 else minOf(0.034, sweep * 0.12)
            val arc = (0..steps).map { start + air / 2 + (sweep - air) * it / steps }
            val outline = arc.map { pie.at(it) } + arc.asReversed().map { pie.at(it, INNER_RADIUS) }
            val mid = start + sweep / 2
            // Percentage first so it survives truncation. Full names are available in the ledger below.
            val number = measurer.measure(percent(slice.share), style, maxLines = 1)
            val label = measurer.measure(percent(slice.share) + "  " + slice.line.shortTitle, style,
                maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = labelWidth))
            Sector(outline, pie.at(mid, 0.96), pie.at(mid, 1.15), label, number, slice.color)
        }
        val borders = if (floor == null) emptyList() else rooms.sortedBy { it.id == selected }.map { room ->
            (room.id == selected) to room.region.edges.map { Vec3(it.a.x, floor, it.a.z) to Vec3(it.b.x, floor, it.b.z) }
        }
        val tint = if (floor == null || selected == null) emptyList() else {
            val region = rooms.find { it.id == selected }?.region
            val tri = region?.triangles ?: doubleArrayOf()
            (tri.indices step 2).map { i -> Vec3(tri[i], floor, tri[i + 1]) }
        }
        // The large room amounts get first choice of space. A dot still marks the
        // selectable floor when a room is empty or the printed amounts would collide.
        val tags = if (floor == null || selected != null) emptyList() else {
            rooms.sortedByDescending { it.region.areaM2 }.map { room ->
                val at = room.region.labelAt
                Vec3(at.x, floor, at.z) to roomTotals[room.id]?.let { measurer.measure(it, style, maxLines = 1) }
            }
        }
        val occupied = ArrayList<Rect>(tags.size)
        val outline = Path()
        val gap = (sectors.maxOfOrNull { it.label.size.height } ?: 0) + pad * 2
        val stroke = Stroke(width = 0.7.dp.toPx())
        val leaders = ArrayList<Leader>(sectors.size)
        onDrawBehind {
            val projection = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
            fun pixel(p: Vec3): Offset = projection.project(p, { Offset.Unspecified }) { x, y -> Offset(x, y) }
            val frame = model.contentInsets
            val leftEdge = frame.left + margin
            val rightEdge = size.width - frame.right - margin
            if (model.statisticsFloorReady && tint.isNotEmpty()) {
                outline.reset()
                for (i in tint.indices step 3) {
                    val a = pixel(tint[i])
                    val b = pixel(tint[i + 1])
                    val c = pixel(tint[i + 2])
                    if (a.isUnspecified || b.isUnspecified || c.isUnspecified) continue
                    outline.moveTo(a.x, a.y)
                    outline.lineTo(b.x, b.y)
                    outline.lineTo(c.x, c.y)
                    outline.close()
                }
                drawPath(outline, Palette.Accent.copy(alpha = 0.17f))
            }
            if (model.statisticsFloorReady) for ((active, edges) in borders) {
                outline.reset()
                for ((from, to) in edges) {
                    val a = pixel(from)
                    if (a.isUnspecified) continue
                    val b = pixel(to)
                    if (b.isUnspecified) continue
                    outline.moveTo(a.x, a.y)
                    outline.lineTo(b.x, b.y)
                }
                drawPath(outline, Palette.Ground.copy(alpha = 0.65f), style = Stroke(if (active) 4.5.dp.toPx() else 1.8.dp.toPx()))
                drawPath(outline, if (active) Palette.Accent else paper.copy(alpha = 0.8f),
                    style = Stroke(if (active) 2.5.dp.toPx() else 0.65.dp.toPx()))
            }
            if (model.statisticsFloorReady && tags.isNotEmpty()) {
                occupied.clear()
                for ((point, label) in tags) {
                    val p = pixel(point)
                    if (p.isUnspecified) continue
                    val w = (label?.size?.width ?: 0) / 2f + pad
                    val h = ((label?.size?.height ?: 0) + pad) / 2f
                    val rect = Rect(p.x - w, p.y - h, p.x + w, p.y + h)
                    if (label == null || rect.left < leftEdge || rect.right > rightEdge || rect.top < frame.top ||
                        rect.bottom > size.height - frame.bottom || occupied.any { it.overlaps(rect) }) {
                        val dot = Rect(p, pad)
                        if (dot.left >= leftEdge && dot.right <= rightEdge && dot.top >= frame.top &&
                            dot.bottom <= size.height - frame.bottom && occupied.none { it.overlaps(dot) }) {
                            occupied.add(dot)
                            drawCircle(paper, pad, p)
                            drawCircle(Palette.GlassAccent, pad * 0.79f, p)
                        }
                        continue
                    }
                    occupied.add(rect.inflate(margin))
                    drawRoundRect(Palette.Sheet.copy(alpha = 0.9f), rect.topLeft, rect.size, CornerRadius(rect.height / 2))
                    drawText(label, topLeft = Offset(rect.left + pad, rect.top + pad / 2))
                }
            }
            if (sectors.isEmpty()) return@onDrawBehind
            val center = pixel(pie.center)
            if (center.isUnspecified) return@onDrawBehind
            if (center.x !in 0f..size.width || center.y !in 0f..size.height) return@onDrawBehind
            var chartLeft = center.x
            var chartRight = center.x
            leaders.clear()
            for (sector in sectors) {
                outline.reset()
                for ((i, point) in sector.outline.withIndex()) {
                    val v = pixel(point)
                    if (v.isUnspecified) return@onDrawBehind
                    chartLeft = minOf(chartLeft, v.x)
                    chartRight = maxOf(chartRight, v.x)
                    if (i == 0) outline.moveTo(v.x, v.y) else outline.lineTo(v.x, v.y)
                }
                outline.close()
                drawPath(outline, sector.color)
                drawPath(outline, Palette.Sheet.copy(alpha = 0.85f), style = stroke)
                val anchor = pixel(sector.anchor)
                if (anchor.isUnspecified) continue
                val elbow = pixel(sector.elbow)
                if (elbow.isUnspecified) continue
                leaders.add(Leader(anchor, elbow, sector))
            }
            val low = model.contentInsets.top + gap / 2
            val high = size.height - model.contentInsets.bottom - gap / 2
            if (low >= high) return@onDrawBehind
            leaders.sortBy { it.elbow.y }
            for (side in 0..1) {
                val right = side == 1
                val count = leaders.count { (it.elbow.x >= center.x) == right }
                var left = count
                var next = low
                for (leader in leaders) {
                    if ((leader.elbow.x >= center.x) != right) continue
                    left--
                    val y = leader.elbow.y.coerceIn(next, maxOf(next, high - left * gap))
                    if (y > high) break
                    next = y + gap
                    // Never slide a label over the ring or under the landscape panel.
                    val edge = if (right) maxOf(chartRight, leader.elbow.x) + margin else minOf(chartLeft, leader.elbow.x) - margin
                    val space = if (right) rightEdge - edge else edge - leftEdge
                    val label = leader.sector.label.takeIf { it.size.width + pad * 2 <= space && !it.hasVisualOverflow }
                        ?: leader.sector.number
                    val w = label.size.width + 2 * pad
                    if (w > space) continue
                    val h = label.size.height + pad
                    val x = if (right) edge else edge - w
                    val join = Offset(if (right) x else x + w, y)
                    drawLine(ink, leader.anchor, leader.elbow, strokeWidth = 1.dp.toPx())
                    drawLine(ink, leader.elbow, join, strokeWidth = 1.dp.toPx())
                    drawCircle(ink, 3.dp.toPx(), leader.anchor)
                    drawCircle(leader.sector.color, 2.dp.toPx(), leader.anchor)
                    drawRoundRect(Palette.Ground.copy(alpha = 0.90f), Offset(x, y - h / 2), Size(w, h), CornerRadius(h / 2))
                    drawText(label, topLeft = Offset(x + pad, y - label.size.height / 2f))
                }
            }
        }
    })
}
