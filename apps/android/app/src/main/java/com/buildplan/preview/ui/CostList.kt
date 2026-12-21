package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.imePadding
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.progress.ConstructionStageKey
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.MoneyText

/**
 * The cost list (K1): this house's recorded costs, newest first — category, target (rooms with their colours) and
 * amount — under the total, with the way to add one. A row opens the entry card to edit or delete it. Modal like the
 * card: an opaque sheet on a scrim that takes the gesture and closes; its head stands outside the scroll.
 */
@Composable
fun CostListSheet(costs: CostsViewModel, onAdd: () -> Unit, onEdit: (String) -> Unit, onDismiss: () -> Unit) = LensControls {
    val book = costs.book ?: return@LensControls
    val choices = costs.choices
    var query by rememberSaveable(book.houseId.value) { mutableStateOf("") }
    val searching = query.isNotBlank()
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val result = if (searching) filteredCosts(book, choices, query) else remember(book) {
        CostResults(book.newestFirst, book.total)
    }
    val rows = result?.rows.orEmpty()
    val amount = result?.let { MoneyText.format(it.total) }.orEmpty()
    androidx.activity.compose.BackHandler { if (searching) query = "" else onDismiss() }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Palette.Scrim.copy(alpha = 0.6f))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        onDismiss()
                    }
                }
                .clearAndSetSemantics { },
        )
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(top = Space.m), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier
                    .widthIn(max = Sizes.contentMax)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .touchLens()
                    .solidToFinger()
                    .background(Palette.Sheet, RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet))
                    .navigationBarsPadding(),
            ) {
                val count = rows.size
                // K1.6: one head — the total is the title (it was "Koszty" over a second, larger line with the total).
                Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs, top = Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                        Text(
                            if (costs.readOnly && book.costs.isEmpty()) stringResource(R.string.costs_unavailable)
                            else if (result == null) stringResource(R.string.costs_searching)
                            else if (costs.readOnly) stringResource(R.string.costs_partial_total, amount)
                            else stringResource(if (searching) R.string.costs_filtered else R.string.costs_counter, amount),
                            // K1.7: money in tabular figures everywhere in the cost flow.
                            style = if (amount.length > 13) Measure.inline
                                else MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                            color = Palette.Ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (result != null && (!costs.readOnly || book.costs.isNotEmpty())) Text(pluralStringResource(R.plurals.costs_list_count, count, count), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val close = stringResource(R.string.costs_close)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = close }) {
                        Icon(ShellIcons.close, contentDescription = null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
                    }
                }
                Column(Modifier.padding(horizontal = Space.l).padding(top = Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    costs.problem?.let { p ->
                        Text(
                            stringResource(
                                when (p) {
                                    CostProblem.UNSUPPORTED -> R.string.costs_problem_unsupported
                                    CostProblem.CORRUPT -> R.string.costs_problem_corrupt
                                    CostProblem.DROPPED -> R.string.costs_problem_dropped
                                    CostProblem.UNREADABLE -> R.string.costs_problem_unreadable
                                    CostProblem.NO_BACKUP -> R.string.costs_problem_no_backup
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.InkMuted,
                        )
                    }
                    if (book.costs.isNotEmpty() || query.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val label = stringResource(R.string.costs_search)
                            GlassField(query, { query = it }, label, modifier = Modifier.weight(1f),
                                placeholder = label, captionShown = false)
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                Icon(ShellIcons.close, stringResource(R.string.costs_clear_search), tint = Palette.InkMuted)
                            }
                            if (!costs.readOnly) IconButton(onClick = { focus.clearFocus(); onAdd() }) {
                                Icon(CostIcons.plus, stringResource(R.string.costs_menu_add), tint = Palette.Accent)
                            }
                        }
                    } else if (!costs.readOnly) {
                        InkButton(stringResource(R.string.costs_menu_add), onClick = onAdd, icon = CostIcons.plus, modifier = Modifier.padding(bottom = Space.s))
                    }
                }
                PanelRule(inset = 0.dp)
                val list = rememberLazyListState()
                androidx.compose.runtime.LaunchedEffect(query) { if (list.firstVisibleItemIndex > 0) list.scrollToItem(0) }
                if (result == null) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), color = Palette.Accent)
                } else if (rows.isEmpty() && (!costs.readOnly || searching)) {
                    Text(
                        stringResource(if (searching) R.string.costs_no_results else R.string.costs_list_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.InkMuted,
                        modifier = Modifier.padding(Space.l),
                    )
                }
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).fadeBelowFold(list, Palette.Sheet),
                    contentPadding = PaddingValues(bottom = Space.xl),
                ) {
                    items(rows, key = { it.id }) { cost ->
                        CostRow(cost, book.customCategories, choices, enabled = !costs.readOnly, onClick = { focus.clearFocus(); onEdit(cost.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CostRow(cost: Cost, custom: List<CostCategory.Custom>, choices: CostTargetChoices, enabled: Boolean, onClick: () -> Unit) {
    val category = categoryLabel(cost.categoryKey, custom)
    val minorWord = stringResource(R.string.costs_list_minor)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.costs_list_edit), onClick = onClick)
            .padding(horizontal = Space.l, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        TargetPlans(cost.target, choices)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(cost.name, style = MaterialTheme.typography.bodyLarge, color = Palette.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // K1.6: category and a target that is not rooms share one line; rooms keep theirs (names and shares).
            val detail = listOfNotNull(
                category.takeUnless { it.equals(cost.name, ignoreCase = true) },
                minorWord.takeIf { cost.minor },
                if (cost.target !is CostTarget.Rooms) targetText(cost.target, choices) else null,
            ).joinToString(" · ")
            if (detail.isNotEmpty()) Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = Palette.InkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (cost.target is CostTarget.Rooms) TargetLine(cost.target, choices)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(MoneyText.format(cost.amount), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(shortDayText(cost.date, java.time.LocalDate.now()), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Rooms in one line, each with its colour from the split and its share. */
@Composable
private fun TargetLine(target: CostTarget.Rooms, choices: CostTargetChoices) {
    // K1 shares that land on one region (two rows of one open plan) are shown as that region, once
    val resolved = choices.plan.resolveTarget(target)
    val shown = resolved.shares
    val equalRoomCount = if (resolved.equalAmounts) shown.size else 0
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        shown.forEachIndexed { i, share ->
            if (i >= ROOMS_IN_ROW) return@forEachIndexed
            Box(Modifier.size(8.dp).background(RoomColors.of(i), CircleShape))
            val words = if (shown.size > 1) "${roomLabel(share.room, choices)} ${sharePercentText(share.basisPoints, equalRoomCount)} %" else roomLabel(share.room, choices)
            Text(words, style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        if (shown.size > ROOMS_IN_ROW) Text("+${shown.size - ROOMS_IN_ROW}", style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted, maxLines = 1)
    }
}

/**
 * K1.5: a small plan of each storey the cost touches — its rooms filled with their split colours, or the whole storey
 * lit — beside the row's words, which still name the rooms and their shares. A cost for the whole house, outside, or
 * rooms the plan cannot find shows none.
 */
@Composable
private fun TargetPlans(target: CostTarget, choices: CostTargetChoices) {
    val plan = choices.plan
    if (plan.isEmpty) return
    val drawn: List<Pair<com.buildplan.preview.costs.StoreyPlan, PlanSelection>> = when (target) {
        is CostTarget.Storey -> listOfNotNull(plan.storeyOf(target.storeyKey)?.let { it to PlanSelection(storey = true) })
        is CostTarget.Rooms -> {
            val chosen = plan.resolveShares(target.shares).mapIndexedNotNull { i, s -> plan.resolve(s.room)?.let { r -> r to (RoomColors.of(i) to s.basisPoints) } }
            chosen.map { it.first.region.levelId }.distinct().mapNotNull { level ->
                plan.storeys.firstOrNull { it.levelId == level }?.let { s ->
                    s to PlanSelection(regions = chosen.filter { it.first.region.levelId == level }.associate { it.first.id to it.second })
                }
            }
        }
        else -> emptyList()
    }
    if (drawn.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xxs)) {
        for ((storey, selection) in drawn.take(2)) PlanThumbnail(plan, storey, selection, Modifier.size(THUMB))
    }
}

/** The list's small plan. */
private val THUMB = 44.dp

/** How many rooms a list row names before "+n". */
private const val ROOMS_IN_ROW = 3


private val accentMarks = Regex("""\p{M}+""")
internal fun searchText(text: String): String = java.text.Normalizer.normalize(
    text.lowercase().replace('ł', 'l').replace('\u00A0', ' ').replace('\u202F', ' '), java.text.Normalizer.Form.NFD,
).replace(accentMarks, "")

internal class CostSearch(book: CostBook, labels: (Cost) -> String) {
    private val date = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val index = book.newestFirst.map { cost ->
        cost to searchText(listOf(cost.name, cost.note.orEmpty(), cost.date, date.format(cost.date),
            MoneyText.editable(cost.amount), MoneyText.format(cost.amount, alwaysMinor = true), labels(cost)).joinToString(" "))
    }

    fun find(query: String): List<Cost> {
        val words = searchText(query).split(' ').filter(String::isNotBlank)
        return index.mapNotNull { (cost, text) -> cost.takeIf { words.all(text::contains) } }
    }
}

private data class CostResults(val rows: List<Cost>, val total: Money)

@Composable
private fun filteredCosts(book: CostBook, choices: CostTargetChoices, query: String): CostResults? {
    val index = rememberSearchIndex(book, choices) ?: return null
    // Keep the last complete page until both the new rows and their exact subtotal are ready.
    // Replacing the book drops the page immediately. A cancelled query cannot publish stale results.
    var page by remember(index) { mutableStateOf<CostResults?>(null) }
    androidx.compose.runtime.LaunchedEffect(index, query) {
        page = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val rows = index.find(query)
            CostResults(rows, rows.fold(Money.zero(book.currency)) { total, row -> total + row.amount })
        }
    }
    return page
}

@Composable
private fun rememberSearchIndex(book: CostBook, choices: CostTargetChoices): CostSearch? {
    val categories = (CostCatalog.BUILT_IN + book.customCategories).associate { it.key to categoryLabel(it) }
    val types = CostType.entries.associateWith { stringResource(it.labelRes()) }
    val stages = ConstructionStageKey.entries.associateWith { stringResource(it.labelRes()) }
    val floors = choices.storeys.associate { it.key to storeyLabel(it) }
    val rooms = choices.plan.regions.associate { it.id to regionLabel(it, choices) }
    val house = stringResource(R.string.costs_target_house)
    val outside = stringResource(R.string.costs_target_outside)
    return androidx.compose.runtime.key(book, choices, rooms, categories, floors, types, stages, house, outside) {
        androidx.compose.runtime.produceState<CostSearch?>(null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                CostSearch(book) { cost ->
                    val where = when (val t = cost.target) {
                        CostTarget.WholeHouse -> house
                        CostTarget.Outside -> outside
                        is CostTarget.Storey -> floors[t.storeyKey].orEmpty()
                        is CostTarget.Rooms -> t.rooms.joinToString(" ") { ref ->
                            val region = choices.plan.resolve(ref)
                            if (region != null) listOfNotNull(rooms[region.id], floors[region.storeyKey]).joinToString(" ")
                            else ref.tableKeys.mapNotNull { choices.room(it)?.label }.joinToString(" ")
                        }
                    }
                    listOfNotNull(categories[cost.categoryKey], types[cost.type], stages[cost.stage], where).joinToString(" ")
                }
            }
        }
    }.value
}
