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

internal data class SpendingLine(val key: String, val title: String, val amount: Money, val color: Color)
internal data class SpendingSlice(val line: SpendingLine, val share: Double) {
    val color get() = line.color
}

internal val OtherInk = Color(0xFFA7A99D)
private val chartInks = listOf(0xFF92AD9D, 0xFFD4AB76, 0xFFC58267, 0xFF88AFC4, 0xFF73999A, 0xFFAA93AD,
    0xFFDBBE79, 0xFF83A9BA, 0xFFC69282, 0xFFB2B99A, 0xFF9CAAC1, 0xFFA39080, 0xFF8AACA4, 0xFFAF9678,
    0xFFB7A1B5, 0xFFD9AD95, 0xFF799CAD, 0xFF8B95AB, 0xFF9CA979, 0xFFC9A889, 0xFFA8B5C9, 0xFF9D8F9F).map { Color(it) }
private val categoryInks = CostCatalog.BUILT_IN.mapIndexed { i, category -> category.key to chartInks[i] }.toMap()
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
    return remember(lines) { lines.sortedWith(compareByDescending<SpendingLine> { it.amount.minorUnits }.thenBy { it.key }) }
}

@Composable
internal fun pieSlices(lines: List<SpendingLine>, total: Money): List<SpendingSlice> {
    val other = stringResource(R.string.stats_other)
    return remember(lines, total, other) {
        if (total.isZero) return@remember emptyList()
        val visible = if (lines.size <= 6) lines else lines.take(5) + SpendingLine("remaining", other,
            Money.sum(lines.drop(5).map { it.amount }, total.currency), OtherInk)
        visible.map { SpendingSlice(it, it.amount.minorUnits.toDouble() / total.minorUnits) }
    }
}

internal fun percent(share: Double): String = when {
    share > 0 && share < 0.001 -> "<0,1%"
    else -> String.format(PRODUCT_LOCALE, "%.1f", share * 100).removeSuffix(",0").removeSuffix(".0") + "%"
}

private data class Sector(
    val outline: List<Vec3>, val anchor: Vec3, val elbow: Vec3, val label: TextLayoutResult, val color: Color,
)
private data class Leader(val anchor: Offset, val elbow: Offset, val sector: Sector)

@Composable
internal fun SpendingDrawing(model: PreviewViewModel, pie: SpendingPiePosition, slices: List<SpendingSlice>,
    rooms: List<CostRegion>, selected: String?, floor: Double?) {
    val measurer = rememberTextMeasurer()
    val ink = Color(0xFF262C2B)
    val paper = Color(0xFFF6F4ED)
    val style = MaterialTheme.typography.labelMedium.copy(color = ink, fontFeatureSettings = "tnum")
    // Content (including font scale and available width) changes this cache. Camera motion only projects it.
    Box(Modifier.fillMaxSize().graphicsLayer().drawWithCache {
        val margin = 6.dp.toPx()
        val pad = 5.dp.toPx()
        val labelWidth = (size.width * 0.40f - 2 * pad).toInt().coerceAtLeast(1)
        var angle = -PI / 2
        val sectors = slices.map { slice ->
            val start = angle
            val sweep = 2 * PI * slice.share
            angle += sweep
            val steps = ceil(sweep / (PI / 26)).toInt().coerceAtLeast(1)
            val arc = (0..steps).map { start + sweep * it / steps }
            val outline = arc.map { pie.at(it) } + arc.asReversed().map { pie.at(it, 0.48) }
            val mid = start + sweep / 2
            // Percentage first so it survives truncation. Full names are available in the ledger below.
            val label = measurer.measure(percent(slice.share) + "  " + slice.line.title, style,
                maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = labelWidth))
            Sector(outline, pie.at(mid, 0.96), pie.at(mid, 1.15), label, slice.color)
        }
        val borders = if (floor == null) emptyList() else rooms.sortedBy { it.id == selected }.map { room ->
            (room.id == selected) to room.region.edges.map { Vec3(it.a.x, floor, it.a.z) to Vec3(it.b.x, floor, it.b.z) }
        }
        val outline = Path()
        val gap = (sectors.maxOfOrNull { it.label.size.height } ?: 0) + pad * 2
        val stroke = Stroke(width = 0.8.dp.toPx())
        val leaders = ArrayList<Leader>(sectors.size)
        onDrawBehind {
            val projection = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
            fun pixel(p: Vec3): Offset = projection.project(p, { Offset.Unspecified }) { x, y -> Offset(x, y) }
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
                drawPath(outline, Palette.Ground.copy(alpha = 0.65f), style = Stroke(if (active) 3.dp.toPx() else 1.8.dp.toPx()))
                drawPath(outline, if (active) Palette.Accent else paper.copy(alpha = 0.8f),
                    style = Stroke(if (active) 1.6.dp.toPx() else 0.65.dp.toPx()))
            }
            if (sectors.isEmpty()) return@onDrawBehind
            val center = pixel(pie.center)
            if (center.isUnspecified) return@onDrawBehind
            if (center.x !in 0f..size.width || center.y !in 0f..size.height) return@onDrawBehind
            leaders.clear()
            for (sector in sectors) {
                outline.reset()
                for ((i, point) in sector.outline.withIndex()) {
                    val v = pixel(point)
                    if (v.isUnspecified) return@onDrawBehind
                    if (i == 0) outline.moveTo(v.x, v.y) else outline.lineTo(v.x, v.y)
                }
                outline.close()
                drawPath(outline, sector.color)
                drawPath(outline, ink.copy(alpha = 0.62f), style = stroke)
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
                    val label = leader.sector.label
                    val w = label.size.width + 2 * pad
                    val h = label.size.height + pad
                    val x = (if (right) leader.elbow.x + margin else leader.elbow.x - margin - w)
                        .coerceIn(margin, maxOf(margin, size.width - margin - w))
                    val join = Offset(if (right) x else x + w, y)
                    drawLine(ink, leader.anchor, leader.elbow, strokeWidth = 1.dp.toPx())
                    drawLine(ink, leader.elbow, join, strokeWidth = 1.dp.toPx())
                    drawRoundRect(paper, Offset(x, y - h / 2), Size(w, h), CornerRadius(2.dp.toPx()))
                    drawText(label, topLeft = Offset(x + pad, y - label.size.height / 2f))
                }
            }
        }
    })
}
