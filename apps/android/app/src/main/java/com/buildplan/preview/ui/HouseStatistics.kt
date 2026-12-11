package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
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
import com.buildplan.preview.progress.ConstructionStageKey as Stage
import com.buildplan.preview.scene.ModelScene
import java.time.LocalDate

internal data class StatisticsFocus(val levelId: String? = null, val roomId: String? = null) : java.io.Serializable {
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
    onClose: () -> Unit,
    onEdit: (String) -> Unit,
    editable: Boolean,
    editing: Boolean,
    onTop: (Int) -> Unit,
    onBottom: (Int) -> Unit,
) {
    var sample by rememberSaveable { mutableStateOf(false) }
    var byStage by rememberSaveable { mutableStateOf(false) }
    var entries by rememberSaveable(focus.levelId, focus.roomId) { mutableStateOf(false) }
    var filter by rememberSaveable(focus.levelId, focus.roomId) { mutableStateOf<String?>(null) }
    var milestones by rememberSaveable { mutableStateOf(false) }
    val sampleActive = sample && book.costs.isEmpty()
    val shownBook = remember(book, choices, sampleActive) {
        if (sampleActive) exampleCosts(book, choices) else book
    }
    val snapshot = androidx.compose.runtime.key(shownBook, choices) {
        androidx.compose.runtime.produceState<CostStatistics?>(null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { CostStatistics(shownBook, choices) }
        }
    }
    val stats = snapshot.value
    if (stats == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(color = Palette.Accent)
        }
        return
    }
    val plan = choices.plan
    val storey = focus.storey(choices)
    val room = focus.roomId?.let(plan::region)
    val spending = remember(stats, focus) { stats.spending(focus.levelId?.let(plan::storeyKeyOf), focus.roomId) }
    val floorName = storey?.let { statisticsStoreyLabel(it, choices) }
    val title = room?.let { statisticsRoomLabel(it, choices) } ?: floorName ?: stringResource(R.string.stats_house)
    val lines = spendingLines(spending.categories, spending.stages, shownBook, byStage)
    val slices = pieSlices(lines, spending.total)
    val pie = remember(scene, choices, focus) { focus.pie(scene, choices) }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val rooms = remember(storey, plan) { storey?.let { plan.regionsOn(it.levelId) }.orEmpty() }
    fun showEntries(key: String?) { filter = key; entries = true }
    fun back() { if (entries) entries = false else onBack() }
    androidx.activity.compose.BackHandler(enabled = entries && !editing) { entries = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 460.dp
        SpendingDrawing(model, pie, slices, rooms, focus.roomId, storey?.floorElevation(scene))

        Column(
            Modifier.align(Alignment.TopCenter).widthIn(max = 680.dp).fillMaxWidth()
                .onSizeChanged { onTop(it.height) }
                .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = Space.m)
                .background(Palette.Sheet, RoundedCornerShape(Radius.tile)).solidToFinger(),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::back) { Icon(ShellIcons.back, stringResource(R.string.stats_back), tint = Palette.Ink) }
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                    Text(if (room != null && floorName != null) floorName else stringResource(R.string.stats_title),
                        color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium)
                    Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Column(Modifier.weight(1.05f).padding(horizontal = Space.xs), horizontalAlignment = Alignment.End) {
                    Text(stringResource(if (sampleActive) R.string.stats_sample else R.string.stats_spent),
                        style = MaterialTheme.typography.labelMedium, color = Palette.InkMuted)
                    Text(MoneyText.format(spending.total), style = MaterialTheme.typography.titleLarge.copy(fontFamily = MeasureFamily),
                        color = Palette.Ink)
                }
                if (focus.levelId != null || entries) IconButton(onClick = onClose) {
                    Icon(ShellIcons.close, stringResource(R.string.stats_exit), tint = Palette.InkMuted)
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = Space.s)) {
                StatTab(stringResource(R.string.stats_house), storey == null) { onFocus(StatisticsFocus()) }
                for (level in plan.storeys) StatTab(statisticsStoreyLabel(level, choices), focus.levelId == level.levelId) {
                    onFocus(StatisticsFocus(level.levelId))
                }
            }
        }

        val panelMax = maxHeight * if (compact) 0.40f else if (entries || milestones) 0.49f else 0.36f
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 680.dp).fillMaxWidth()
                .onSizeChanged { onBottom(it.height) }
                .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = Space.s, vertical = Space.xs)
                .heightIn(max = panelMax).background(Palette.Sheet, RoundedCornerShape(Radius.tile)).solidToFinger()
                .padding(horizontal = Space.m),
        ) {
            if (entries) {
                val selected = filter
                val filterName = selected?.let { key ->
                    if (byStage) stringResource(Stage.of(key)?.labelRes() ?: R.string.stats_no_stage)
                    else categoryLabel(key, shownBook.customCategories)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { entries = false }) {
                        Icon(ShellIcons.back, stringResource(R.string.stats_to_chart), tint = Palette.Ink)
                    }
                    Text(filterName ?: stringResource(R.string.stats_entries), style = MaterialTheme.typography.titleSmall, color = Palette.Ink,
                        modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val rows = remember(spending, shownBook, byStage, selected) {
                    shownBook.newestFirst.filter { cost ->
                        cost.id in spending.allocations && (selected == null ||
                            (if (byStage) cost.stage?.key.orEmpty() else cost.categoryKey) == selected)
                    }
                }
                LazyColumn(Modifier.fillMaxWidth()) {
                    if (rows.isNotEmpty() && !sampleActive && editable) item { PanelNote(stringResource(R.string.stats_edit_hint)) }
                    if (rows.isEmpty()) item { PanelNote(stringResource(R.string.stats_no_entries)) }
                    items(rows, key = { it.id }) { cost ->
                        val share = spending.allocations.getValue(cost.id)
                        val canEdit = !sampleActive && editable
                        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
                            .then(if (canEdit) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.costs_list_edit)) {
                                onEdit(cost.id)
                            } else Modifier).padding(vertical = Space.xs),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            Column(Modifier.weight(1f)) {
                                Text(if (sampleActive) categoryLabel(cost.categoryKey, shownBook.customCategories) else cost.name,
                                    color = Palette.Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(shortDayText(cost.date), color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                StatAmount(share)
                                if (share != cost.amount) Text(stringResource(R.string.stats_part_of, MoneyText.format(cost.amount)),
                                    color = Palette.InkMuted, style = MaterialTheme.typography.labelSmall)
                            }
                            if (canEdit) Icon(ShellIcons.chevronRight, null, tint = Palette.InkMuted, modifier = Modifier.size(16.dp))
                        }
                        PanelRule(inset = 0.dp)
                    }
                }
            } else {
                val listState = androidx.compose.runtime.key(focus, byStage) { androidx.compose.foundation.lazy.rememberLazyListState() }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.selectableGroup()) {
                        StatTab(stringResource(R.string.stats_categories), !byStage) { byStage = false }
                        StatTab(stringResource(R.string.stats_stages), byStage) { byStage = true }
                    }
                    if (lines.isNotEmpty()) TextButton(onClick = { showEntries(null) }) {
                        Text(stringResource(R.string.stats_entries), color = Palette.Accent)
                    }
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().fadeBelowFold(listState, Palette.Sheet)) {
                    if (storey != null && room == null && rooms.isNotEmpty()) item {
                        PanelNote(stringResource(R.string.stats_choose_room))
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                            for (candidate in rooms) TextButton(onClick = { onFocus(StatisticsFocus(storey.levelId, candidate.id)) }) {
                                Text(statisticsRoomLabel(candidate, choices), color = Palette.Accent)
                            }
                        }
                    }
                    if (lines.isEmpty()) item {
                        PanelNote(stringResource(R.string.stats_empty))
                        if (book.costs.isEmpty() && !sampleActive) TextButton(onClick = { sample = true }) {
                            Text(stringResource(R.string.stats_show_sample), color = Palette.Accent)
                        }
                    }
                    items(lines, key = { it.key }) { line ->
                        val color = slices.firstOrNull { it.line.key == line.key }?.color ?: OtherInk
                        Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).clickable(
                            role = Role.Button, onClickLabel = stringResource(R.string.stats_entries),
                        ) { showEntries(line.key) }, horizontalArrangement = Arrangement.spacedBy(Space.s),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(color, CircleShape))
                            Text(line.title, Modifier.weight(1f), color = Palette.Ink, style = MaterialTheme.typography.bodyMedium)
                            Text(remember(line.amount, spending.total) { percent(line.amount.minorUnits.toDouble() / spending.total.minorUnits) },
                                style = MaterialTheme.typography.labelMedium, color = Palette.InkMuted)
                            StatAmount(line.amount)
                            Icon(ShellIcons.chevronRight, null, tint = Palette.InkFaint, modifier = Modifier.size(16.dp))
                        }
                        PanelRule(inset = 0.dp)
                    }
                    if (storey == null && lines.isNotEmpty()) item {
                        TextButton(onClick = { milestones = !milestones }) {
                            Text(stringResource(R.string.stats_milestones), color = Palette.Accent)
                            Icon(if (milestones) ShellIcons.chevronUp else ShellIcons.chevronDown, null, tint = Palette.Accent)
                        }
                        if (milestones) {
                            for ((label, amount) in listOf(R.string.stage_design to spending.design,
                                R.string.stats_shell_open to spending.openShell, R.string.stats_shell_closed to spending.closedShell)) {
                                Row(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
                                    Text(stringResource(label), Modifier.weight(1f), color = Palette.Ink, style = MaterialTheme.typography.bodyMedium)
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

@Composable
private fun PanelNote(label: String) {
    Text(label, Modifier.padding(vertical = Space.s), color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun StatAmount(amount: Money) {
    Text(remember(amount) { MoneyText.format(amount) }, color = Palette.Ink,
        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
}

@Composable
private fun StatTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.selectable(selected = selected, role = Role.Tab, onClick = onClick)
        .heightIn(min = Sizes.touch).padding(horizontal = Space.s),
        verticalArrangement = Arrangement.Center) {
        Text(label, color = if (selected) Palette.Ink else Palette.InkMuted, style = MaterialTheme.typography.labelLarge)
        Box(Modifier.padding(top = 3.dp).size(20.dp, 2.dp).background(if (selected) Palette.Accent else Color.Transparent))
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
