package com.buildplan.preview.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.R
import com.buildplan.preview.costs.Breakdown
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostRegion
import com.buildplan.preview.costs.CostStatistics
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.costs.Place
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.costs.Spending
import com.buildplan.preview.costs.StoreyPlan
import com.buildplan.preview.presentation.RoomBlock
import com.buildplan.preview.presentation.SpendingForm
import com.buildplan.preview.scene.ModelScene
import java.time.LocalDate
import kotlin.math.roundToInt

/** What the statistics count now: the whole, one storey, one room of it, or the yard, which is counted on its own. */
internal data class StatisticsFocus(val levelId: String? = null, val roomId: String? = null, val yard: Boolean = false) : java.io.Serializable {
    fun storey(choices: CostTargetChoices): StoreyPlan? = levelId?.let { id -> choices.plan.storeys.firstOrNull { it.levelId == id } }

    val whole: Boolean get() = levelId == null && !yard

    fun spending(statistics: CostStatistics, choices: CostTargetChoices): Spending =
        if (yard) statistics.yard() else statistics.spending(levelId?.let(choices.plan::storeyKeyOf), roomId)

    fun target(choices: CostTargetChoices): CostTarget? = when {
        yard -> CostTarget.Outside
        roomId != null -> choices.plan.region(roomId)?.takeIf { it.region.levelId == levelId }
            ?.let { CostTarget.Rooms(listOf(RoomShare(it.ref, Shares.FULL))) }
        levelId != null -> choices.plan.storeyKeyOf(levelId)?.let { CostTarget.Storey(it) }
        else -> CostTarget.WholeHouse
    }

    fun preset(choices: CostTargetChoices, book: CostBook, group: Breakdown, key: String?): CostPreset? {
        val scope = target(choices) ?: return null
        if (key == null) return CostPreset(scope)
        return when (group) {
            Breakdown.CATEGORY -> CostCatalog.resolve(key, book.customCategories)?.let { CostPreset(scope, category = it) }
            Breakdown.TYPE -> CostType.entries.find { it.name == key }?.let { CostPreset(scope, type = it) }
            Breakdown.STAGE -> CostPreset(scope, stageKey = key)
            Breakdown.PLACE -> when {
                key == Place.DIRECT -> CostPreset(scope)
                key == Place.OUTSIDE -> CostPreset(CostTarget.Outside)
                key.startsWith("floor:") -> choices.storey(key.substringAfter(':'))?.let { CostPreset(CostTarget.Storey(it.key)) }
                key.startsWith("room:") -> choices.plan.region(key.substringAfter(':'))?.let {
                    CostPreset(CostTarget.Rooms(listOf(RoomShare(it.ref, Shares.FULL))))
                }
                else -> null // A missing plan location is not a valid new target.
            }
        }
    }

    /** Where a line of the places leads: a storey, a room, the yard; null for what lies in none of them. */
    fun within(key: String, choices: CostTargetChoices): StatisticsFocus? = when {
        key == Place.OUTSIDE -> StatisticsFocus(yard = true)
        key.startsWith("floor:") -> choices.plan.storeys.firstOrNull { choices.plan.storeyKeyOf(it.levelId) == key.substringAfter(':') }?.let { StatisticsFocus(it.levelId) }
        key.startsWith("room:") -> choices.plan.region(key.substringAfter(':'))?.let { StatisticsFocus(it.region.levelId, it.id) }
        else -> null
    }

    fun parent(): StatisticsFocus? = when {
        roomId != null -> StatisticsFocus(levelId)
        levelId != null || yard -> StatisticsFocus()
        else -> null
    }
}

/** What the panel shows under its head: the breakdown, or the entries it is made of. */
private data class StatisticsPage(val focus: StatisticsFocus, val group: Breakdown, val entries: Boolean, val filter: String?)

/**
 * The statistics of what the house has cost (1414): one glass at the foot, grown out of the amount, and one ring on
 * the ground. The scope is chosen by touching the house itself ([StatisticsTouch]), by the small section of the
 * house in the panel, or by a parent in the trail over it. The look of the house is not touched.
 */
@Composable
internal fun HouseStatistics(
    model: PreviewViewModel,
    scene: ModelScene,
    yard: Yard,
    book: CostBook,
    /** The sums made ahead ([CostsViewModel.statistics]); null only in the moment before the first are ready. */
    ready: CostStatistics?,
    choices: CostTargetChoices,
    focus: StatisticsFocus,
    link: StatisticsLink,
    frame: StatisticsFrame,
    onFocus: (StatisticsFocus) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    /** The glass is the amount again. */
    onGone: () -> Unit,
    onEdit: (String) -> Unit,
    onAdd: (CostPreset) -> Unit,
    editable: Boolean,
    /** A whole build in example bills; null while it is what is shown. */
    onSample: (() -> Unit)?,
    /** The months of the bills on the house; null while there is only one. */
    onChronicle: (() -> Unit)?,
    editing: Boolean,
    chartTap: ChartTap,
    modifier: Modifier = Modifier,
) {
    val motion = LocalMotionPolicy.current
    var selectedGroup by rememberSaveable { mutableStateOf(Breakdown.CATEGORY) }
    val byPlace = focus.whole || (focus.levelId != null && focus.roomId == null)
    val group = if (!byPlace && selectedGroup == Breakdown.PLACE) Breakdown.CATEGORY else selectedGroup
    var entries by rememberSaveable(focus) { mutableStateOf(false) }
    var filter by rememberSaveable(focus) { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable(focus, group) { mutableStateOf(false) }
    val stats = ready?.takeIf { it.book.houseId == book.houseId } ?: remember(book.houseId, choices) { CostStatistics(book, choices) }
    val shownBook = stats.book
    val editableHere = editable

    // The glass: out of the amount and back into it, on one critically damped spring that keeps its speed when turned.
    val gone by rememberUpdatedState(onGone)
    LaunchedEffect(link.leaving, motion.reduced) {
        if (link.leaving) {
            if (motion.reduced) link.progress.snapTo(0f) else link.progress.animateTo(0f, motion.morphClose())
            gone()
        } else if (motion.reduced || link.glass.isEmpty) link.progress.snapTo(1f)
        else link.progress.animateTo(1f, motion.morphOpen())
    }

    val storey = focus.storey(choices)
    val spending = remember(stats, focus) { focus.spending(stats, choices) }
    val lines = spendingLines(spending, shownBook, group, choices, focus.whole)
    val slices = pieSlices(lines, spending.total)
    val scope = scopeName(focus, choices)
    val rooms = remember(storey, choices) { storey?.let { choices.plan.regionsOn(it.levelId) }.orEmpty() }
    val roomTotals = remember(stats, rooms, focus.roomId) {
        if (focus.roomId != null) emptyMap() else rooms.mapNotNull { place ->
            val total = stats.spending(room = place.id).total
            if (total.isZero) null else place.id to MoneyText.format(total)
        }.toMap()
    }
    // A place is gone to; of anything else the bills are shown.
    fun openLine(key: String) {
        val place = if (group == Breakdown.PLACE) focus.within(key, choices) else null
        if (place != null) onFocus(place) else { filter = key; entries = true }
    }
    fun openSlice(slice: SpendingSlice) {
        if (slice.grouped) { entries = false; expanded = !expanded } else openLine(slice.line.key)
    }
    // Two rooms with a price at least: one block alone compares nothing.
    val solids = remember(rooms, scene) { rooms.filter { it.region.areaM2 > 0.5 }.map { RoomBlock(it.id, it.region, storey?.floorElevation(scene) ?: 0.0) } }
    val perM2 = remember(stats, rooms, focus.roomId) {
        if (focus.roomId != null) emptyMap() else rooms.filter { it.region.areaM2 > 0.5 }.mapNotNull { r ->
            stats.spending(room = r.id).total.takeIf { !it.isZero }?.let { r.id to it.minorUnits / 100.0 / r.region.areaM2 }
        }.toMap().takeIf { it.size >= 2 }.orEmpty()
    }
    val blocks = remember(solids, perM2) {
        val heights = SpendingForm.heights(perM2.values.toList())
        perM2.keys.withIndex().mapNotNull { (i, id) -> solids.firstOrNull { it.id == id }?.let { SpendingForm.Block(it, heights[i].toFloat(), SpendingForm.shade(heights[i])) } }
    }
    val pricePerM2 = perM2.mapValues { (_, v) -> stringResource(R.string.stats_per_m2, MoneyText.number(Money.ofMajorUnits(Math.round(v), book.currency)).substringBefore(',')) }
    val pie = remember(scene, choices, focus, yard) { focus.pie(scene, choices, yard) }
    SideEffect {
        chartTap.consume = tap@{ x, y ->
            if (slices.isEmpty() || link.leaving) return@tap false
            val projection = model.statisticsProjection(model.viewportWidthPx, model.viewportHeightPx)
            // The blocks and the ring are touched where they are seen, on top; the highest first.
            if (model.statisticsFloorReady) for (b in blocks.sortedByDescending { it.height }) {
                val on = projection.onPlane(x, y, b.shape.floor + b.height) ?: continue
                if (rooms.first { it.id == b.shape.id }.region.contains(com.buildplan.preview.costs.PlanPoint(on.x, on.z))) {
                    link.touches++
                    onFocus(StatisticsFocus(focus.levelId, b.shape.id))
                    return@tap true
                }
            }
            val point = projection.onPlane(x, y, pie.center.y + pie.radius * SpendingForm.HEIGHT) ?: return@tap false
            val hit = slices.hitSlice((point.x - pie.center.x) / pie.radius, (point.z - pie.center.z) / pie.radius) ?: return@tap false
            openSlice(hit)
            true
        }
    }
    androidx.activity.compose.BackHandler(enabled = !editing, onBack = { if (entries) entries = false else onBack() })

    Box(modifier.fillMaxSize()) {
        SpendingDrawing(
            model, scene, pie, slices, focus, storey, rooms, roomTotals, yard, blocks, pricePerM2,
            chosen = filter.takeIf { entries && group == selectedGroup }, touches = link.touches,
            reveal = { StatisticsLink.panelWords(link.progress.value) }, glass = { link.rect(frame.panel) },
        )
        StatisticsGlass(link, frame, face = {
            Column {
                AmountFace(stats.spending().total, !editable && onSample != null, null, null)
                if (book.costs.isNotEmpty()) ShelfWays(chronicle = onChronicle != null, ways = null, Modifier.padding(start = Space.m, end = Space.m, bottom = Space.xs))
            }
        }) {
            Column(Modifier.fillMaxSize().padding(top = Space.xs)) {
                Row(Modifier.fillMaxWidth().arriving(link), verticalAlignment = Alignment.CenterVertically) {
                    ScopeTrail(focus, choices, onFocus, Modifier.weight(1f).padding(start = Space.s))
                    val here = remember(focus, group, choices, shownBook) { focus.preset(choices, shownBook, group, null) }
                    if (editableHere && here != null && !entries) AddHere(scope) { onAdd(here) }
                    IconButton(onClick = onClose) { Icon(ShellIcons.close, stringResource(R.string.stats_exit), tint = glassInk()) }
                }
                Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, bottom = Space.s),
                    horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                    // On the way home the figure is the amount's again: the whole.
                    val total = if (link.leaving) stats.spending().total else spending.total
                    val exact = stringResource(R.string.stats_scope_total, scope, MoneyText.format(total))
                    Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = exact; liveRegion = LiveRegionMode.Polite }) {
                        Text(stringResource(R.string.home_spent), Modifier.arriving(link),
                            color = glassMuted(), style = MaterialTheme.typography.labelMedium)
                        TravellingTotal(total, link)
                        val month = if (focus.whole) thisMonth(shownBook) else null
                        if (month != null) Text(stringResource(R.string.stats_month, MoneyText.format(month)), Modifier.arriving(link), color = glassInk(),
                            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(scopeCaption(focus, spending, stats.spending().total, rooms.isNotEmpty(), blocks.isNotEmpty()), Modifier.arriving(link), color = glassMuted(),
                            style = MaterialTheme.typography.labelMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    HouseSection(focus, choices, stats, rooms, onFocus, Modifier.arriving(link))
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = Space.l).height(1.dp).arriving(link).background(glassLine()))
                AnimatedContent(
                    StatisticsPage(focus, group, entries, filter.takeIf { entries }),
                    Modifier.fillMaxWidth().weight(1f).arriving(link),
                    // Two dense lists never share the same lines: the old one is gone before the new one comes.
                    transitionSpec = { fadeIn(motion.enterDelayed()) togetherWith fadeOut(motion.exit()) },
                    label = "statisticsPage",
                ) { page ->
                    // A page on its way out keeps its own numbers.
                    val part = remember(stats, page.focus) { page.focus.spending(stats, choices) }
                    val own = spendingLines(part, shownBook, page.group, choices, page.focus.whole)
                    val preset = remember(page, choices, shownBook) { page.focus.preset(choices, shownBook, page.group, page.filter) }
                    val name = scopeName(page.focus, choices)
                    if (page.entries) EntriesPage(
                        page.focus, part.entries(shownBook, page.group, page.filter), shownBook,
                        title = page.filter?.let { k -> own.firstOrNull { it.key == k }?.title } ?: stringResource(R.string.stats_entries),
                        addLabel = page.filter?.let { k -> own.firstOrNull { it.key == k }?.title } ?: name,
                        canEdit = editableHere && shownBook === book, onBack = { entries = false }, onEdit = onEdit,
                        onAdd = preset?.takeIf { editableHere }?.let { p -> { onAdd(p) } },
                    ) else Column(Modifier.fillMaxSize()) {
                        BreakdownSwitch(page.group, byPlace, { selectedGroup = it }, Modifier.fillMaxWidth().padding(horizontal = Space.l))
                        if (own.isEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = Space.l)) {
                            PanelNote(stringResource(R.string.stats_empty))
                            if (book.costs.isEmpty() && onSample != null) Row(
                                Modifier.height(Sizes.touch).background(glassFill(), CircleShape).clearClick(action = onSample).padding(horizontal = Space.l),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s),
                            ) {
                                Icon(ShellIcons.play, null, tint = glassAccent(), modifier = Modifier.size(Sizes.iconSmall))
                                Text(stringResource(R.string.sample_show), color = glassInk(), style = MaterialTheme.typography.labelLarge)
                            }
                        } else SpendingLedger(
                            own, pieSlices(own, part.total), part.total, expanded, ::openSlice, ::openLine,
                            Modifier.padding(horizontal = Space.l),
                        ) {
                            Column {
                                FootWay(stringResource(R.string.stats_all_entries)) { filter = null; entries = true }
                                if (page.focus.whole && onChronicle != null) FootWay(stringResource(R.string.chronicle_title), onChronicle)
                                if (page.focus.whole) Milestones(part)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The one glass of the statistics, wherever it is between the amount and the panel. Its rectangle is read in layout
 * alone and the words are measured once, pinned where they will stand: a frame of the way re-lays one node.
 */
@Composable
private fun StatisticsGlass(link: StatisticsLink, frame: StatisticsFrame, face: @Composable () -> Unit, content: @Composable () -> Unit) {
    val liquid = rememberLiquidGlass()
    val bright = LocalSceneBright.current
    val shape = RoundedCornerShape(28.dp)
    val panel = frame.panel
    /** A child laid out for [at] and pinned there, while the glass round it moves. */
    fun Modifier.pinned(at: () -> Rect) = layout { measurable, constraints ->
        val rect = at()
        val glass = link.rect(panel)
        val placeable = measurable.measure(Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(rect.left.roundToInt() - glass.left.roundToInt(), rect.top.roundToInt() - glass.top.roundToInt())
        }
    }
    val travelling by remember { derivedStateOf { link.progress.value < 0.3f } }
    Box(
        Modifier
            .layout { measurable, constraints ->
                val glass = link.rect(panel)
                val placeable = measurable.measure(Constraints.fixed(glass.width.roundToInt(), glass.height.roundToInt()))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(glass.left.roundToInt(), glass.top.roundToInt()) }
            }
            .touchLens()
            .solidToFinger()
            .placeLiquid(liquid)
            .matteGlass(
                shape,
                tint = {
                    if (bright) androidx.compose.ui.graphics.lerp(Palette.GlassLight, Palette.GlassReading, link.progress.value.coerceIn(0f, 1f))
                    else Palette.GlassNight
                },
                depth = { lerp(Depth.tile.value, Depth.panel.value, link.progress.value.coerceIn(0f, 1f)).dp },
                liquid = liquid, clearFinish = { bright },
            ),
    ) {
        LensControls {
            CompositionLocalProvider(LocalBrightGlass provides bright) {
                if (travelling && !link.glass.isEmpty) Box(
                    Modifier.pinned { link.glass }.graphicsLayer {
                        alpha = StatisticsLink.amountWords(link.progress.value)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }.clearAndSetSemantics { },
                ) { face() }
                Box(
                    Modifier.pinned { panel }.pointerInput(link) {
                        // Words still on their way, or already leaving, take no tap.
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (link.leaving || link.progress.value < 0.9f) event.changes.forEach { it.consume() }
                            }
                        }
                    },
                ) { content() }
            }
        }
    }
}

/** The figure itself goes from the amount to the panel's head and back; it is never faded or drawn twice. */
@Composable
private fun TravellingTotal(total: Money, link: StatisticsLink) {
    val text = MoneyText.format(total)
    var home by remember { mutableStateOf(Rect.Zero) }
    val counting = animatedSpend(total)
    Text(
        // Folding back it is the amount already: no digits still running when the shelf takes over.
        if (link.leaving) text else counting,
        Modifier.onPlaced { home = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }.graphicsLayer {
            val from = link.number
            val p = link.progress.value.coerceIn(0f, 1f)
            if (p < 1f && !from.isEmpty && home != Rect.Zero) {
                translationX = (from.left - home.left) * (1f - p)
                translationY = (from.top - home.top) * (1f - p)
            }
            transformOrigin = TransformOrigin(0f, 0f)
        },
        color = glassInk(), style = Measure.inline.copy(fontSize = totalSize(text), lineHeight = 29.sp),
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun AddHere(name: String, onAdd: () -> Unit) {
    val label = stringResource(R.string.stats_scope_add, name)
    IconButton(onClick = onAdd) {
        Box(Modifier.size(38.dp).background(glassAction(), CircleShape), contentAlignment = Alignment.Center) {
            Icon(CostIcons.plus, label, tint = glassOnAction(), modifier = Modifier.size(Sizes.icon))
        }
    }
}

/** The bills behind a line of the breakdown, or behind the whole scope. */
@Composable
private fun EntriesPage(
    focus: StatisticsFocus, rows: List<com.buildplan.preview.costs.CostPortion>, book: CostBook, title: String, addLabel: String,
    canEdit: Boolean, onBack: () -> Unit, onEdit: (String) -> Unit, onAdd: (() -> Unit)?,
) = Column(Modifier.fillMaxSize().padding(horizontal = Space.s)) {
    val subtotal = remember(rows) { Money.sum(rows.map { it.amount }, book.currency) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(ShellIcons.back, stringResource(R.string.stats_to_chart), tint = glassInk()) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = glassInk(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pluralStringResource(R.plurals.costs_list_count, rows.size, rows.size), color = glassMuted(), style = MaterialTheme.typography.labelMedium)
        }
        StatAmount(subtotal)
        if (onAdd != null) AddHere(addLabel, onAdd) else Spacer(Modifier.width(Space.s))
    }
    val shared = remember(rows) { rows.any { it.amount != it.cost.amount } }
    val list = rememberSaveable(focus, title, saver = LazyListState.Saver) { LazyListState() }
    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = Space.s).fadeContentBelowFold(list), state = list) {
        if (rows.isNotEmpty() && canEdit) item {
            PanelNote(stringResource(if (shared) R.string.stats_share_hint else R.string.stats_edit_hint))
        }
        if (rows.isEmpty()) item { PanelNote(stringResource(R.string.stats_no_entries)) }
        items(rows, key = { it.cost.id }) { (cost, share) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
                .then(if (canEdit) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.costs_list_edit)) {
                    onEdit(cost.id)
                } else Modifier).padding(vertical = Space.xs),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Column(Modifier.weight(1f)) {
                    Text(cost.name,
                        color = glassInk(), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(shortDayText(cost.date, LocalDate.now()), color = glassMuted(), style = MaterialTheme.typography.labelMedium)
                }
                Column(horizontalAlignment = Alignment.End) {
                    StatAmount(share)
                    if (share != cost.amount) Text(stringResource(R.string.stats_part_of, MoneyText.format(cost.amount)),
                        color = glassMuted(), style = MaterialTheme.typography.labelSmall)
                }
                if (canEdit) Icon(ShellIcons.chevronRight, null, tint = glassMuted(), modifier = Modifier.size(16.dp))
            }
            PanelRule(inset = 0.dp)
        }
    }
}

@Composable
private fun FootWay(label: String, onClick: () -> Unit) = TextButton(onClick = onClick) {
    Text(label, color = glassAccent())
    Icon(ShellIcons.chevronRight, null, tint = glassAccent())
}

/** What the current month has cost so far; nothing is said of a month with no bill. */
@Composable
private fun thisMonth(book: CostBook): Money? = remember(book) {
    val now = java.time.YearMonth.now()
    book.costs.filter { java.time.YearMonth.from(it.date) == now }.takeIf { it.isNotEmpty() }?.let { bills -> Money.sum(bills.map { it.amount }, book.currency) }
}

@Composable
private fun Milestones(spending: Spending) = Column {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) {
        Text(stringResource(R.string.stats_milestones), color = glassAccent())
        Icon(if (open) ShellIcons.chevronUp else ShellIcons.chevronDown, null, tint = glassAccent())
    }
    if (open) {
        for ((label, amount) in listOf(R.string.stage_design to spending.design,
            R.string.stats_shell_open to spending.openShell, R.string.stats_shell_closed to spending.closedShell)) {
            Row(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
                Text(stringResource(label), Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.bodyMedium)
                StatAmount(amount)
            }
        }
        PanelNote(stringResource(R.string.stats_shell_explanation))
    }
}

/** The one line under the total that says what is in it, or what to touch next. */
@Composable
private fun scopeCaption(focus: StatisticsFocus, spending: Spending, whole: Money, hasRooms: Boolean, blocks: Boolean): String {
    val part = if (whole.isZero || spending.total.isZero) null else percent(spending.total.minorUnits.toDouble() / whole.minorUnits)
    return when {
        focus.whole -> spending.places[Place.OUTSIDE]?.let { stringResource(R.string.stats_with_yard, MoneyText.format(it.total)) }
            ?: stringResource(R.string.stats_touch_house)
        focus.yard -> if (part == null) stringResource(R.string.stats_yard_empty) else stringResource(R.string.stats_yard_share, part)
        focus.roomId != null -> if (part == null) stringResource(R.string.stats_touch_wall) else stringResource(R.string.stats_share, part)
        // How much of the storey is put to its rooms, or the blocks would seem to be all of it.
        blocks -> Money.sum(spending.places.filterKeys { it.startsWith("room:") }.values.map { it.total }, spending.total.currency).let {
            stringResource(R.string.stats_rooms_assigned, MoneyText.format(it))
        }
        else -> spending.places[Place.DIRECT]?.let { stringResource(R.string.stats_floor_shared, MoneyText.format(it.total)) }
            ?: if (hasRooms) stringResource(R.string.stats_floor_caption) else part?.let { stringResource(R.string.stats_share, it) }.orEmpty()
    }
}

@Composable
internal fun scopeName(focus: StatisticsFocus, choices: CostTargetChoices): String {
    if (focus.yard) return stringResource(R.string.costs_target_outside)
    focus.roomId?.let(choices.plan::region)?.let { return statisticsRoomLabel(it, choices) }
    return focus.storey(choices)?.let { statisticsStoreyLabel(it, choices) } ?: stringResource(R.string.stats_house)
}

@Composable
private fun PanelNote(label: String) {
    Text(label, Modifier.padding(vertical = Space.s), color = glassMuted(), style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun StatAmount(amount: Money) {
    Text(remember(amount) { MoneyText.format(amount) }, color = glassInk(),
        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
}

@Composable
internal fun statisticsStoreyLabel(level: StoreyPlan, choices: CostTargetChoices): String {
    val key = choices.plan.storeyKeyOf(level.levelId)
    return choices.storey(key.orEmpty())?.let { storeyLabel(it) } ?: level.levelLabel.ifBlank {
        stringResource(R.string.stats_storey, level.levelIndex)
    }
}

@Composable
internal fun statisticsRoomLabel(room: CostRegion, choices: CostTargetChoices): String =
    LocalOwnerNames.current[room.id] ?: regionLabel(room, choices, short = true)
