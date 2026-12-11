package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostRegion
import com.buildplan.preview.costs.CostStatistics
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.costs.StoreyPlan
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.progress.ConstructionStageKey as Stage
import com.buildplan.preview.scene.ModelScene
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

internal data class StatisticsFocus(val levelId: String? = null, val roomId: String? = null) {
    fun storey(choices: CostTargetChoices): StoreyPlan? = choices.plan.storeys.firstOrNull { it.levelId == levelId }

    fun pie(scene: ModelScene, choices: CostTargetChoices): SpendingPiePosition {
        val storey = storey(choices)
        val room = roomId?.let(choices.plan::region)
        return if (storey != null && room != null) {
            SpendingPiePosition.inRoom(room.region, storey.floorElevation(scene))
        } else SpendingPiePosition.beside(scene.bounds)
    }

    fun parent(): StatisticsFocus? = when {
        roomId != null -> StatisticsFocus(levelId)
        levelId != null -> StatisticsFocus()
        else -> null
    }
}

@Composable
internal fun HouseStatistics(
    model: PreviewViewModel,
    scene: ModelScene,
    book: CostBook,
    choices: CostTargetChoices,
    focus: StatisticsFocus,
    onFocus: (StatisticsFocus) -> Unit,
    onBack: () -> Unit,
    onTop: (Int) -> Unit,
    onBottom: (Int) -> Unit,
) {
    var sample by remember { mutableStateOf(false) }
    var byStage by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    val sampleActive = sample && book.costs.isEmpty()
    val shownBook = remember(book, choices, sampleActive) {
        if (sampleActive) exampleCosts(book, choices) else book
    }
    val stats = remember(shownBook, choices) { CostStatistics(shownBook, choices) }
    val plan = choices.plan
    val storey = focus.storey(choices)
    val room = focus.roomId?.let(plan::region)
    val spending = remember(stats, focus) { stats.spending(focus.levelId?.let(plan::storeyKeyOf), focus.roomId) }
    val title = when {
        room != null -> statisticsRoomLabel(room, choices)
        storey != null -> statisticsStoreyLabel(storey, choices)
        else -> stringResource(R.string.stats_house)
    }
    val lines = spendingLines(spending.categories, spending.stages, shownBook, byStage)
    val slices = pieSlices(lines, spending.total)
    val pie = remember(scene, choices, focus) { focus.pie(scene, choices) }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val measure = rememberTextMeasurer(cacheSize = 48)
        val labelStyle = MaterialTheme.typography.labelMedium.copy(color = Palette.Ink)
        val rooms = remember(storey, plan) { storey?.let { plan.regionsOn(it.levelId) }.orEmpty() }
        val floor = storey?.floorElevation(scene)
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val projection = model.statisticsProjection(size.width.roundToInt(), size.height.roundToInt())
            if (floor != null && model.statisticsFloorReady(System.currentTimeMillis())) drawFloorBorders(projection, rooms, focus.roomId, floor)
            if (slices.isNotEmpty()) drawSpendingPie(projection, pie, slices, measure, labelStyle, model.contentInsets.top, model.contentInsets.bottom)
        }

        Column(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .onSizeChanged { onTop(it.height) }
                .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            Column(
                Modifier.fillMaxWidth().background(Palette.Sheet, RoundedCornerShape(Radius.tile)).padding(vertical = Space.xs),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(ShellIcons.back, stringResource(R.string.stats_back), tint = Palette.Ink) }
                    Column(Modifier.weight(1f).padding(end = Space.s)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            stringResource(if (sampleActive) R.string.stats_sample else R.string.stats_spent),
                            style = MaterialTheme.typography.labelMedium,
                            color = Palette.InkMuted,
                        )
                    }
                    Text(
                        MoneyText.format(spending.total),
                        modifier = Modifier.padding(end = Space.m).weight(0.9f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        color = Palette.Ink,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.s),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    PillChip(stringResource(R.string.stats_house), selected = storey == null, onClick = { onFocus(StatisticsFocus()) })
                    for (level in plan.storeys) {
                        PillChip(
                            statisticsStoreyLabel(level, choices), selected = focus.levelId == level.levelId,
                            onClick = { onFocus(StatisticsFocus(level.levelId)) },
                        )
                    }
                }
            }
        }

        val panelMax = maxHeight * if (maxHeight < 460.dp) 0.30f else if (details) 0.44f else 0.34f
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .onSizeChanged { onBottom(it.height) }
                .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = Space.m, vertical = Space.s)
                .background(Palette.Sheet, RoundedCornerShape(Radius.tile))
                .heightIn(max = panelMax)
                .verticalScroll(rememberScrollState())
                .padding(Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                PillChip(stringResource(R.string.stats_categories), selected = !byStage, onClick = { byStage = false })
                PillChip(stringResource(R.string.stats_stages), selected = byStage, onClick = { byStage = true })
                if (lines.isNotEmpty()) TextButton(onClick = { details = !details }) {
                    Text(stringResource(if (details) R.string.stats_hide_details else R.string.stats_details), color = Palette.Accent)
                }
            }
            if (storey != null && room == null && rooms.isNotEmpty()) {
                Text(stringResource(R.string.stats_choose_room), color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    for (candidate in rooms) {
                        PillChip(statisticsRoomLabel(candidate, choices), selected = false, onClick = {
                            onFocus(StatisticsFocus(storey.levelId, candidate.id))
                        })
                    }
                }
            }
            if (spending.total.isZero) {
                Text(stringResource(R.string.stats_empty), color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium)
                if (book.costs.isEmpty() && !sampleActive) {
                    TextButton(onClick = { sample = true }) { Text(stringResource(R.string.stats_show_sample), color = Palette.Accent) }
                }
            } else if (details) {
                for (line in lines) {
                    val slice = slices.firstOrNull { it.line == line }
                    SpendingRow(
                        line.title, line.amount,
                        slice?.percentage ?: percent(line.amount.minorUnits.toDouble() / spending.total.minorUnits),
                        slice?.color,
                    )
                }
            }
            if (storey == null) {
                SpendingRow(stringResource(R.string.stage_design), spending.design)
                SpendingRow(stringResource(R.string.stats_shell_open), spending.openShell)
                SpendingRow(stringResource(R.string.stats_shell_closed), spending.closedShell)
                Text(stringResource(R.string.stats_shell_explanation), color = Palette.InkMuted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun SpendingRow(label: String, amount: Money, share: String? = null, color: Color? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.xs, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(label, color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        if (share != null) Text(share, color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium)
        Text(MoneyText.format(amount), color = Palette.Ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun statisticsStoreyLabel(level: StoreyPlan, choices: CostTargetChoices): String {
    val key = choices.plan.storeyKeyOf(level.levelId)
    return choices.storey(key.orEmpty())?.let { storeyLabel(it) } ?: level.levelLabel.ifBlank {
        stringResource(R.string.stats_storey, level.levelIndex)
    }
}

@Composable
private fun statisticsRoomLabel(room: CostRegion, choices: CostTargetChoices): String =
    LocalOwnerNames.current[room.id] ?: regionLabel(room, choices, short = true)

private data class SpendingLine(val key: String, val title: String, val amount: Money)
private data class SpendingSlice(val line: SpendingLine, val share: Double, val color: Color) {
    val percentage = percent(share)
}

@Composable
private fun spendingLines(
    categories: Map<String, Money>,
    stages: Map<Stage?, Money>,
    book: CostBook,
    byStage: Boolean,
): List<SpendingLine> {
    val lines = if (byStage) stages.map { (key, amount) ->
        SpendingLine(key?.key.orEmpty(), stringResource(key?.labelRes() ?: R.string.stats_no_stage), amount)
    } else categories.map { (key, amount) -> SpendingLine(key, categoryLabel(key, book.customCategories), amount) }
    return lines.sortedByDescending { it.amount.minorUnits }
}

@Composable
private fun pieSlices(lines: List<SpendingLine>, total: Money): List<SpendingSlice> {
    if (total.isZero) return emptyList()
    val visible = if (lines.size <= PieColors.size) lines else lines.take(PieColors.size - 1) + SpendingLine(
        "remaining", stringResource(R.string.stats_other),
        Money.sum(lines.drop(PieColors.size - 1).map { it.amount }, total.currency),
    )
    return visible.mapIndexed { i, line -> SpendingSlice(line, line.amount.minorUnits.toDouble() / total.minorUnits, PieColors[i]) }
}

private data class Leader(val edge: Offset, val outside: Offset, val slice: SpendingSlice)

private fun DrawScope.drawSpendingPie(
    projection: SceneProjection,
    placement: SpendingPiePosition,
    slices: List<SpendingSlice>,
    text: TextMeasurer,
    style: TextStyle,
    topInset: Int,
    bottomInset: Int,
) {
    val center = projection.project(placement.center)?.offset() ?: return
    if (center.x !in 0f..size.width || center.y !in 0f..size.height) return
    var angle = -PI / 2
    val leaders = mutableListOf<Leader>()
    for (slice in slices) {
        val sweep = 2 * PI * slice.share
        val steps = ceil(sweep / (PI / 26)).toInt().coerceAtLeast(1)
        val sector = Path().apply { moveTo(center.x, center.y) }
        for (i in 0..steps) {
            val p = projection.project(placement.at(angle + sweep * i / steps))?.offset() ?: return
            sector.lineTo(p.x, p.y)
        }
        sector.close()
        drawPath(sector, slice.color)
        drawPath(sector, Palette.Ground.copy(alpha = 0.7f), style = Stroke(width = 1.dp.toPx()))
        val mid = angle + sweep / 2
        val edge = projection.project(placement.at(mid))?.offset() ?: return
        val outside = projection.project(placement.at(mid, 1.14))?.offset() ?: return
        leaders += Leader(edge, outside, slice)
        angle += sweep
    }

    // Sort each side vertically and open space between labels when small adjacent slices share an angle.
    val margin = 8.dp.toPx()
    val gap = 25.dp.toPx()
    val minY = topInset + gap
    val maxY = size.height - bottomInset - gap
    if (maxY <= minY) return
    val labelW = min(142.dp.toPx(), size.width * 0.39f)
    for ((right, labels) in leaders.groupBy { it.outside.x >= center.x }) {
        var occupied = minY - gap
        val sorted = labels.sortedBy { it.outside.y }
        for ((index, leader) in sorted.withIndex()) {
            val lastFree = (maxY - (sorted.lastIndex - index) * gap).coerceAtLeast(occupied + gap)
            val y = leader.outside.y.coerceIn(occupied + gap, lastFree)
            if (y > maxY) break
            occupied = y
            val share = text.measure(leader.slice.percentage, style, maxLines = 1)
            val pad = 5.dp.toPx()
            val label = text.measure(
                leader.slice.line.title,
                style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = (labelW - share.size.width - pad).roundToInt().coerceAtLeast(1)),
            )
            val w = label.size.width + share.size.width + pad * 3
            val h = maxOf(label.size.height, share.size.height) + pad
            val rail = if (right) leader.outside.x + 17.dp.toPx() else leader.outside.x - 17.dp.toPx() - w
            val x = rail.coerceIn(margin, (size.width - margin - w).coerceAtLeast(margin))
            val join = Offset(if (right) x else x + w, y)
            val drawLeader = { a: Offset, b: Offset ->
                drawLine(Palette.Ground, a, b, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                drawLine(leader.slice.color, a, b, strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
            drawLeader(leader.edge, leader.outside)
            drawLeader(leader.outside, join)
            drawRoundRect(Palette.Sheet, Offset(x, y - h / 2), Size(w, h), CornerRadius(5.dp.toPx()))
            drawText(label, topLeft = Offset(x + pad, y - label.size.height / 2f))
            drawText(share, color = leader.slice.color, topLeft = Offset(x + w - share.size.width - pad, y - share.size.height / 2f))
        }
    }
}

private fun DrawScope.drawFloorBorders(projection: SceneProjection, rooms: List<CostRegion>, selected: String?, y: Double) {
    for (room in rooms) {
        val active = room.id == selected
        for (edge in room.region.edges) {
            val a = projection.project(Vec3(edge.a.x, y, edge.a.z))?.offset() ?: continue
            val b = projection.project(Vec3(edge.b.x, y, edge.b.z))?.offset() ?: continue
            drawLine(Palette.Ground.copy(alpha = 0.7f), a, b, strokeWidth = if (active) 4.dp.toPx() else 2.dp.toPx())
            drawLine(if (active) Palette.Accent else Palette.Ink.copy(alpha = 0.7f), a, b, strokeWidth = if (active) 2.dp.toPx() else 0.7.dp.toPx())
        }
    }
}

private fun SceneProjection.Pixel.offset() = Offset(x, y)

private fun percent(share: Double): String =
    if (share > 0.0 && share < 0.001) "<0,1%" else String.format(PRODUCT_LOCALE, "%.1f%%", share * 100)

private val PieColors = listOf(
    Color(0xFF63D6B6), Color(0xFFF3B563), Color(0xFF82AFFA),
    Color(0xFFE58CAF), Color(0xFFB6A1F0), Color(0xFFCDD88A),
)

/** Temporary data for the demo button in an empty ledger. It is never passed to the store. */
private fun exampleCosts(book: CostBook, choices: CostTargetChoices): CostBook {
    val examples = mutableListOf<Cost>()
    fun sample(category: String, stage: Stage, amount: Long, target: CostTarget) {
        examples += Cost(
            "stats-example-${examples.size}", category, Money.ofMajorUnits(amount, book.currency),
            LocalDate.of(2026, 1, 1), category, false, target, CostType.OTHER, stage, null, null, 0, 0,
        )
    }

    sample("formalities_design", Stage.DESIGN, 14_500, CostTarget.WholeHouse)
    sample("groundworks_foundations", Stage.FOUNDATIONS, 54_200, CostTarget.WholeHouse)
    sample("roof", Stage.ROOF, 71_800, CostTarget.WholeHouse)
    for ((i, storey) in choices.plan.storeys.withIndex()) {
        val key = choices.plan.storeyKeyOf(storey.levelId) ?: continue
        sample("walls", Stage.WALLS, if (i == 0) 58_600 else 26_800, CostTarget.Storey(key))
        sample("windows_doors_gate", Stage.JOINERY, if (i == 0) 32_900 else 15_400, CostTarget.Storey(key))
        for ((j, room) in choices.plan.regionsOn(storey.levelId).withIndex()) {
            val target = CostTarget.Rooms(listOf(RoomShare(room.ref, Shares.FULL)))
            sample("electrical", Stage.ELECTRICAL, 800L + 190L * j, target)
            sample("flooring", Stage.FINISHING, 1_200L + 310L * j, target)
            sample("painting", Stage.FINISHING, 460L + 75L * j, target)
        }
    }
    return book.copy(costs = examples)
}
