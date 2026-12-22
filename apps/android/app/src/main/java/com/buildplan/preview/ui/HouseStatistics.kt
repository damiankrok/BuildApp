package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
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
import com.buildplan.preview.costs.StoreyPlan
import com.buildplan.preview.progress.ConstructionStageKey as Stage
import com.buildplan.preview.scene.ModelScene
import java.time.LocalDate
import kotlinx.coroutines.launch

internal data class StatisticsFocus(val levelId: String? = null, val roomId: String? = null) : java.io.Serializable {
    fun storey(choices: CostTargetChoices): StoreyPlan? = levelId?.let { id -> choices.plan.storeys.firstOrNull { it.levelId == id } }

    fun pie(scene: ModelScene, choices: CostTargetChoices): SpendingPiePosition {
        val storey = storey(choices)
        val room = roomId?.let(choices.plan::region)
        return if (storey != null && room != null) {
            SpendingPiePosition.inRoom(room.region, storey.floorElevation(scene))
        } else SpendingPiePosition.beside(scene.bounds)
    }

    fun target(choices: CostTargetChoices): CostTarget? = when {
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
    onClose: () -> Unit,
    /** Asked to close: the glass folds back into the amount, then [onGone]. */
    leaving: Boolean,
    onGone: () -> Unit,
    onEdit: (String) -> Unit,
    onAdd: (CostPreset) -> Unit,
    editable: Boolean,
    editing: Boolean,
    onTop: (Int) -> Unit,
    onBottom: (Int) -> Unit,
    onRight: (Int) -> Unit,
    chartTap: ChartTap,
    amountOrigin: androidx.compose.ui.geometry.Rect?,
) {
    var sample by rememberSaveable { mutableStateOf(false) }
    var selectedGroup by rememberSaveable { mutableStateOf(Breakdown.CATEGORY) }
    val group = if (focus.roomId != null && selectedGroup == Breakdown.PLACE) Breakdown.CATEGORY else selectedGroup
    var entries by rememberSaveable(focus.levelId, focus.roomId) { mutableStateOf(false) }
    var filter by rememberSaveable(focus.levelId, focus.roomId) { mutableStateOf<String?>(null) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable(focus, group) { mutableStateOf(false) }
    var milestones by rememberSaveable { mutableStateOf(false) }
    val sampleActive = sample && book.costs.isEmpty()
    val source = remember(book, choices, sampleActive) {
        if (sampleActive) exampleCosts(book, choices) else book
    }
    // Keep the last complete snapshot while an edit is being indexed. Never mix real and example data.
    var snapshot by remember(book.houseId, choices, sampleActive) { mutableStateOf<CostStatistics?>(null) }
    LaunchedEffect(source, choices, sampleActive) {
        snapshot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { CostStatistics(source, choices) }
    }
    val motion = LocalMotionPolicy.current
    val reveal = remember { androidx.compose.animation.core.Animatable(if (amountOrigin == null || motion.reduced) 1f else 0f) }
    val gone by androidx.compose.runtime.rememberUpdatedState(onGone)
    LaunchedEffect(leaving, motion.reduced, snapshot == null) {
        if (leaving) {
            if (!motion.reduced && snapshot != null) reveal.animateTo(0f, motion.morphClose())
            gone()
        } else if (snapshot != null) {
            if (motion.reduced) reveal.snapTo(1f) else reveal.animateTo(1f, motion.morphOpen())
        }
    }
    val stats = snapshot
    if (stats == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(color = Palette.Accent)
        }
        return
    }
    val shownBook = stats.book
    val plan = choices.plan
    val storey = focus.storey(choices)
    val room = focus.roomId?.let(plan::region)
    val spending = remember(stats, focus) { stats.spending(focus.levelId?.let(plan::storeyKeyOf), focus.roomId) }
    val floorName = storey?.let { statisticsStoreyLabel(it, choices) }
    val title = room?.let { statisticsRoomLabel(it, choices) } ?: floorName ?: stringResource(R.string.stats_house)
    val lines = spendingLines(spending, shownBook, group, choices, storey == null)
    val layout = model.statisticsLayout
    val listState = rememberSaveable(focus, group, layout, saver = LazyListState.Saver) { LazyListState() }
    val activeFilter = filter.takeIf { entries }
    val preset = remember(focus, choices, shownBook, group, activeFilter) { focus.preset(choices, shownBook, group, activeFilter) }
    val addLabel = lines.firstOrNull { it.key == activeFilter }?.title ?: title
    val slices = pieSlices(lines, spending.total)
    val pie = remember(scene, choices, focus) { focus.pie(scene, choices) }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val rooms = remember(storey, plan) { storey?.let { plan.regionsOn(it.levelId) }.orEmpty() }
    val scope = rememberCoroutineScope()
    val reduced = LocalMotionPolicy.current.reduced
    fun showEntries(key: String?) { filter = key; entries = true }
    fun back() { if (entries) entries = false else onBack() }
    fun move(next: StatisticsFocus) {
        picker = false
        filter = null
        entries = false
        if (next != focus) onFocus(next) else model.fitStatistics()
    }
    fun openSlice(slice: SpendingSlice) {
        if (!slice.grouped) {
            showEntries(slice.line.key)
        } else {
            expanded = !expanded
            if (expanded) scope.launch {
                if (reduced) listState.scrollToItem(TOP_SLICES)
                else listState.animateScrollToItem(TOP_SLICES)
            }
        }
    }
    androidx.activity.compose.BackHandler(enabled = entries && !editing) { entries = false }
    if (picker) LocationDialog(choices, stats, focus, ::move) { picker = false }
    val projected = layout.projectRing(storey != null, room != null)
    val roomTotals = remember(stats, rooms, projected, room) {
        if (projected || room != null) emptyMap() else rooms.mapNotNull { place ->
            val total = stats.spending(room = place.id).total
            if (total.isZero) null else place.id to MoneyText.format(total)
        }.toMap()
    }
    SideEffect {
        chartTap.consume = tap@{ x, y ->
            if (!projected || slices.isEmpty() || entries) return@tap false
            val point = model.statisticsProjection(model.viewportWidthPx, model.viewportHeightPx)
                .onPlane(x, y, pie.center.y) ?: return@tap false
            val hit = slices.hitSlice((point.x - pie.center.x) / pie.radius, (point.z - pie.center.z) / pie.radius)
                ?: return@tap false
            openSlice(hit)
            true
        }
    }
    val caption = when {
        sampleActive -> stringResource(R.string.stats_sample)
        room != null && floorName != null -> stringResource(R.string.stats_room_position,
            floorName, rooms.indexOfFirst { it.id == room.id } + 1, rooms.size)
        rooms.isNotEmpty() && spending.places[Place.DIRECT] != null -> stringResource(
            R.string.stats_floor_shared, MoneyText.format(spending.places.getValue(Place.DIRECT).total))
        rooms.isNotEmpty() -> stringResource(R.string.stats_floor_caption)
        else -> stringResource(R.string.stats_title)
    }

    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val maxWidth = if (viewport.width == 0) config.screenWidthDp.dp else with(density) { viewport.width.toDp() }
    val maxHeight = if (viewport.height == 0) config.screenHeightDp.dp else with(density) { viewport.height.toDp() }
    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }) {
        val side = maxWidth >= 660.dp && maxWidth > maxHeight * 1.25f
        val compact = maxHeight < 498.dp
        val panelWidth = if (side) minOf(maxWidth * 0.47f, 450.dp) else 0.dp
        val scale = LocalDensity.current.fontScale
        // The ring on the ground leaves with the glass it belongs to.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = smoothstep(reveal.value) }) {
            SpendingDrawing(model, pie, if (projected) slices else emptyList(), rooms, focus.roomId, storey?.floorElevation(scene), roomTotals)
        }
        Column(
            Modifier.align(Alignment.TopCenter).graphicsLayer {
                alpha = smoothstep(reveal.value)
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }.padding(end = panelWidth).widthIn(max = 620.dp).fillMaxWidth()
                .onSizeChanged { onTop(it.height) }
                .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = Space.m, vertical = Space.s),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            val goBack = focus.levelId != null || entries
            StatisticsBar(
                layout, { model.chooseStatisticsLayout(it); entries = false }, goBack,
                { if (goBack) back() else onClose() }, onClose, model::fitStatistics, choices, focus, ::move,
            )
        }
        val rows = remember(spending, shownBook, group, activeFilter, entries) {
            if (entries) spending.entries(shownBook, group, activeFilter) else emptyList()
        }
        val fraction = when {
            layout == StatisticsLayout.LIST -> 0.46f
            layout == StatisticsLayout.RING -> 0.414f
            else -> 0.335f
        }
        // Keep the title, gesture area and camera in place while drilling into the underlying bills.
        val panelLimit = if (!entries && lines.isEmpty()) 268.dp * scale.coerceAtLeast(1f) else 548.dp
        val panelHeight = if (compact) maxHeight * 0.54f else
            (maxHeight * fraction).coerceIn(minOf(258.dp * scale.coerceIn(1f, 1.28f), maxHeight * 0.49f, panelLimit), panelLimit)
        val footprint = if (side) Modifier.align(Alignment.CenterEnd).width(panelWidth).fillMaxSize()
            else Modifier.align(Alignment.BottomCenter).widthIn(max = 680.dp).fillMaxWidth()
        val anchor = remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        GlassSurface(
            modifier = footprint.onSizeChanged {
                onBottom(if (side) 0 else it.height)
                onRight(if (side) it.width else 0)
            }.windowInsetsPadding(if (side) insets.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                else insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = Space.s, vertical = Space.s)
                .then(if (side) Modifier.fillMaxSize() else Modifier.height(panelHeight))
                .onPlaced { anchor.value = it.positionInRoot() }
                .graphicsLayer {
                    val p = reveal.value.coerceIn(0f, 1f)
                    // Fade the drawing: an offscreen copy would cut the depth and the lens at the sheet's edge.
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                    if (amountOrigin != null && p < 1f && size.width > 0 && size.height > 0) {
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                        scaleX = lerp(amountOrigin.width / size.width, 1f, p)
                        scaleY = lerp(amountOrigin.height / size.height, 1f, p)
                        translationX = (amountOrigin.left - anchor.value.x) * (1f - p)
                        translationY = (amountOrigin.top - anchor.value.y) * (1f - p)
                        alpha = smoothstep(p / 0.48f)
                    }
                },
            shape = RoundedCornerShape(28.dp), tint = Palette.GlassNight, depth = Depth.panel,
            bright = LocalSceneBright.current, reading = true,
        ) {
            Column(Modifier.fillMaxSize()) {
                ScopeNavigator(focus, rooms, title, caption, spending.total, ::move,
                    if (plan.storeys.isNotEmpty()) ({ picker = true }) else null,
                    narrow = (if (side) panelWidth else maxWidth) / scale < 340.dp)
                Box(Modifier.fillMaxWidth().padding(horizontal = Space.l).height(1.dp).background(glassLine()))
                if (entries) {
                    Column(Modifier.fillMaxSize().padding(horizontal = Space.m)) {
                        val selected = filter
                        val subtotal = remember(rows) { Money.sum(rows.map { it.amount }, shownBook.currency) }
                        val filterName = selected?.let { k -> lines.firstOrNull { it.key == k }?.title }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { entries = false }) {
                                Icon(ShellIcons.back, stringResource(R.string.stats_to_chart), tint = glassInk())
                            }
                            Column(Modifier.weight(1f).padding(vertical = Space.xs)) {
                                Text(filterName ?: stringResource(R.string.stats_entries), style = MaterialTheme.typography.titleSmall,
                                    color = glassInk(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(pluralStringResource(R.plurals.costs_list_count, rows.size, rows.size),
                                    color = glassMuted(), style = MaterialTheme.typography.labelMedium)
                            }
                            StatAmount(subtotal)
                            if (editable && !sampleActive && preset != null) IconButton(onClick = { onAdd(preset) }) {
                                Icon(CostIcons.plus, stringResource(R.string.stats_scope_add, addLabel), tint = glassAccent())
                            }
                        }
                        val shared = remember(rows) { rows.any { it.amount != it.cost.amount } }
                        val entryList = rememberSaveable(focus, group, selected, saver = LazyListState.Saver) { LazyListState() }
                        LazyColumn(Modifier.fillMaxWidth().fadeContentBelowFold(entryList), state = entryList) {
                            if (rows.isNotEmpty() && !sampleActive && editable) item {
                                PanelNote(stringResource(if (shared) R.string.stats_share_hint else R.string.stats_edit_hint))
                            }
                            if (rows.isEmpty()) item { PanelNote(stringResource(R.string.stats_no_entries)) }
                            items(rows, key = { it.cost.id }) { (cost, share) ->
                                val canEdit = !sampleActive && editable && shownBook === source
                                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
                                    .then(if (canEdit) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.costs_list_edit)) {
                                        onEdit(cost.id)
                                    } else Modifier).padding(vertical = Space.xs),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(if (sampleActive) categoryLabel(cost.categoryKey, shownBook.customCategories) else cost.name,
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
                } else {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Space.s), verticalAlignment = Alignment.CenterVertically) {
                        BreakdownMenu(group, room == null, { selectedGroup = it }, Modifier.weight(1f))
                        if (lines.isNotEmpty()) TextButton(onClick = { showEntries(null) }) {
                            Text(stringResource(R.string.stats_entries), color = glassInk())
                            Icon(ShellIcons.chevronRight, null, Modifier.size(16.dp), tint = glassMuted())
                        }
                        if (sampleActive) {
                            IconButton(onClick = { sample = false }) {
                                Icon(ShellIcons.close, stringResource(R.string.stats_demo_end), tint = glassInk())
                            }
                        } else if (editable && preset != null) {
                            IconButton(onClick = { onAdd(preset) }) {
                                Box(Modifier.size(34.dp).background(glassWash(), CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(CostIcons.plus, stringResource(R.string.stats_scope_add, title), tint = glassAccent())
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxSize().padding(horizontal = Space.l)) {
                        if (lines.isEmpty()) {
                            LazyColumn(Modifier.fillMaxWidth()) {
                                item {
                                    PanelNote(stringResource(R.string.stats_empty))
                                    if (editable && !sampleActive && preset != null) TextButton(onClick = { onAdd(preset) }) {
                                        Text(stringResource(R.string.stats_scope_add, title), color = glassAccent())
                                    }
                                    if (book.costs.isEmpty() && !sampleActive) TextButton(onClick = { sample = true }) {
                                        Text(stringResource(R.string.stats_show_sample), color = glassAccent())
                                    }
                                }
                            }
                        } else {
                            SpendingChart(layout, lines, slices, spending.total, listState, expanded, ::openSlice, ::showEntries) {
                                if (storey == null) Column {
                                    TextButton(onClick = { milestones = !milestones }) {
                                        Text(stringResource(R.string.stats_milestones), color = glassAccent())
                                        Icon(if (milestones) ShellIcons.chevronUp else ShellIcons.chevronDown, null, tint = glassAccent())
                                    }
                                    if (milestones) {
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
                            }
                        }
                    }
                }
            }
        }
    }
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
