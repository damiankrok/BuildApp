package com.buildplan.preview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import com.buildplan.preview.costs.BoardFilter
import com.buildplan.preview.costs.BoardLine
import com.buildplan.preview.costs.BoardSide
import com.buildplan.preview.costs.BoardTable
import com.buildplan.preview.costs.BoardView
import com.buildplan.preview.costs.CostBoard
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.costs.Place
import com.buildplan.preview.progress.ConstructionStageKey
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.sqrt
import kotlinx.coroutines.launch

/** The two pictures of the board; the third way of looking, on the house itself, leaves it. */
private enum class BoardShape { SUMMARY, TABLE }

/**
 * The board (1419): the whole ledger on one sheet. Categories, places, stages, kinds and months stand beside each other
 * from the start, the bills under them; a touch on any line narrows all the rest to it, on the same screen. The table
 * is every room against every category. Nothing has to be opened room by room; the house is still one touch away.
 */
@Composable
internal fun CostBoardSheet(
    costs: CostsViewModel,
    onAdd: (CostPreset?) -> Unit,
    onEdit: (String) -> Unit,
    onRepeat: (String) -> Unit,
    /** The same place, shown on the house. */
    onHouse: (StatisticsFocus) -> Unit,
    onDismiss: () -> Unit,
    /** The house's name, for the report. */
    title: String,
) = LensControls {
    val book = costs.book ?: return@LensControls
    val choices = costs.choices
    val house = book.houseId.value
    var query by rememberSaveable(house) { mutableStateOf("") }
    var filter by rememberSaveable(house) { mutableStateOf(BoardFilter()) }
    var shape by rememberSaveable { mutableStateOf(BoardShape.SUMMARY) }
    var columns by rememberSaveable { mutableStateOf(BoardSide.CATEGORY) }
    var reporting by rememberSaveable { mutableStateOf(false) }
    val board = costs.statistics?.let { s -> remember(s, choices) { CostBoard(s, choices) } }
    val found = foundBills(book, choices, query)
    val searching = query.isNotBlank()
    val view = board?.let { b -> remember(b, filter, found) { b.view(filter, found) } }
    val words = boardWords(book, choices)
    val focus = LocalFocusManager.current
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun choose(next: BoardFilter) { focus.clearFocus(); filter = next }
    fun preset(): CostPreset? = if (filter.isEmpty || board == null) null else board.target(filter[BoardSide.PLACE])?.let { target ->
        CostPreset(target, category = filter[BoardSide.CATEGORY]?.let { CostCatalog.resolve(it, book.customCategories) },
            stageKey = filter[BoardSide.STAGE]?.takeIf { it.isNotEmpty() }, type = filter[BoardSide.TYPE]?.let { t -> CostType.entries.find { it.name == t } })
    }
    BackHandler { if (searching) query = "" else if (!filter.isEmpty) filter = BoardFilter() else onDismiss() }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Palette.Scrim.copy(alpha = 0.6f)).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                onDismiss()
            }
        }.clearAndSetSemantics { })
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(top = Space.s), contentAlignment = Alignment.BottomCenter) {
            val empty = book.costs.isEmpty()
            Column(Modifier.widthIn(max = Sizes.contentMax).fillMaxWidth()
                .then(if (empty) Modifier.heightIn(max = maxHeight) else Modifier.fillMaxHeight())
                .touchLens().solidToFinger()
                .background(Palette.Sheet, RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet))
                .navigationBarsPadding()) {
                BoardHead(costs, book, view, board, narrowed = !filter.isEmpty || searching, onAdd = { focus.clearFocus(); onAdd(preset()) }, onDismiss = onDismiss)
                BoardTrouble(costs.problem)
                if (empty) {
                    Text(stringResource(R.string.costs_list_empty), Modifier.padding(horizontal = Space.l, vertical = Space.s), style = MaterialTheme.typography.bodyMedium, color = Palette.InkMuted)
                    return@Column
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.m).padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    BoardTab(R.string.board_summary, shape == BoardShape.SUMMARY) { shape = BoardShape.SUMMARY }
                    BoardTab(R.string.board_table, shape == BoardShape.TABLE) { focus.clearFocus(); shape = BoardShape.TABLE }
                    if (!costs.readOnly && !choices.plan.isEmpty) BoardTab(R.string.board_house, false, ShellIcons.cube) { focus.clearFocus(); onHouse(focusOf(filter[BoardSide.PLACE], choices)) }
                    if (!costs.readOnly) BoardTab(R.string.board_report, false, ShellIcons.page) { focus.clearFocus(); reporting = true }
                }
                // The table takes the height: there a search is seen only while it holds.
                if (shape == BoardShape.SUMMARY || searching) Row(Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(top = Space.s), verticalAlignment = Alignment.CenterVertically) {
                    val label = stringResource(R.string.costs_search)
                    GlassField(query, { query = it }, label, modifier = Modifier.weight(1f), placeholder = label, captionShown = false)
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(ShellIcons.close, stringResource(R.string.costs_clear_search), tint = Palette.InkMuted) }
                }
                if (!filter.isEmpty) Chosen(filter, words, view?.entries?.size, onLetGo = { choose(filter.without(it)) }, onBills = if (shape == BoardShape.SUMMARY) ({
                    scope.launch { list.animateScrollToItem(BILLS_AT) }
                }) else ({ shape = BoardShape.SUMMARY; scope.launch { list.scrollToItem(BILLS_AT) } }))
                PanelRule(inset = 0.dp)
                if (reporting && view != null) CostReportDialog(costs, book, view, choices, title, filter, words::word) { reporting = false }
                when {
                    view == null || board == null || searching && found == null -> androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), color = Palette.Accent)
                    shape == BoardShape.TABLE -> {
                        val table = remember(board, columns, filter, found) { board.table(columns, filter, found) }
                        Table(table, columns, { columns = it }, filter, words, ::choose) { place, key ->
                            choose(filter.with(BoardSide.PLACE, place).with(columns, key))
                            shape = BoardShape.SUMMARY
                            scope.launch { list.scrollToItem(BILLS_AT) }
                        }
                    }
                    else -> Summary(view, filter, words, list, book, choices, !costs.readOnly, ::choose, onRepeat) { focus.clearFocus(); onEdit(it) }
                }
            }
        }
    }
}

/** A card's ground on the sheet. */
private val PLATE = Palette.Ink.copy(alpha = 0.06f)

/** The bills are this item of the summary's list, under the cards and the months. */
private const val BILLS_AT = 3

/** The place of the board as the house shows it. */
private fun focusOf(place: String?, choices: CostTargetChoices): StatisticsFocus = when {
    place == null -> StatisticsFocus()
    place == Place.OUTSIDE -> StatisticsFocus(yard = true)
    CostBoard.roomOf(place) != null -> choices.plan.region(CostBoard.roomOf(place)!!)?.let { StatisticsFocus(it.region.levelId, it.id) } ?: StatisticsFocus()
    else -> CostBoard.storeyOf(place)?.let(choices.plan::storeyOf)?.let { StatisticsFocus(it.levelId) } ?: StatisticsFocus()
}

/** The bills a search has found; null without a search, and while the first answer is on its way. */
@Composable
private fun foundBills(book: CostBook, choices: CostTargetChoices, query: String): Set<String>? {
    val index = rememberSearchIndex(book, choices)
    var found by remember(index) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(index, query) {
        found = if (query.isBlank() || index == null) null
            else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { index.find(query).mapTo(HashSet()) { it.id } }
    }
    return found
}

/** What each line of the board is called, read once for all its cards. */
private class BoardWords(private val of: Map<BoardSide, Map<String, String>>, private val gone: String) {
    fun word(side: BoardSide, key: String): String = of[side]?.get(key) ?: if (side == BoardSide.MONTH) monthText(key, MONTH_LONG) else gone
}

private val MONTH_LONG = DateTimeFormatter.ofPattern("LLLL yyyy", PRODUCT_LOCALE)
private val MONTH_SHORT = DateTimeFormatter.ofPattern("LLL", PRODUCT_LOCALE)
private fun monthText(key: String, as_: DateTimeFormatter): String = YearMonth.parse(key).format(as_)

@Composable
private fun boardWords(book: CostBook, choices: CostTargetChoices): BoardWords {
    val categories = (CostCatalog.BUILT_IN + book.customCategories).associate { it.key to categoryLabel(it) }
    val stages = ConstructionStageKey.entries.associate { it.key to stringResource(it.labelRes()) } + ("" to stringResource(R.string.costs_stage_none))
    val types = CostType.entries.associate { it.name to stringResource(it.labelRes()) }
    val shared = stringResource(R.string.board_shared)
    val places = buildMap {
        put(Place.DIRECT, stringResource(R.string.costs_target_house))
        put(Place.OUTSIDE, stringResource(R.string.costs_target_outside))
        put(Place.UNKNOWN, stringResource(R.string.stats_unmapped))
        for (s in choices.storeys) {
            val name = storeyLabel(s)
            put(Place.floor(s.key), name)
            put(CostBoard.own(Place.floor(s.key)), "$name · $shared")
        }
        for (r in choices.plan.regions) put(Place.room(r.id), regionLabel(r, choices))
    }
    val gone = stringResource(R.string.stats_unmapped)
    return remember(categories, stages, types, places, gone) {
        BoardWords(mapOf(BoardSide.CATEGORY to categories, BoardSide.STAGE to stages, BoardSide.TYPE to types, BoardSide.PLACE to places), gone)
    }
}

private fun BoardSide.title(): Int = when (this) {
    BoardSide.CATEGORY -> R.string.stats_categories
    BoardSide.PLACE -> R.string.stats_places
    BoardSide.STAGE -> R.string.stats_stages
    BoardSide.TYPE -> R.string.stats_types
    BoardSide.MONTH -> R.string.board_months
}

/** To the złoty: the board compares, the bill under it is exact. */
internal fun roundText(money: Money, symbol: Boolean = true): String {
    val whole = Math.floorDiv(money.minorUnits + 50, 100L)
    val text = MoneyText.number(Money(whole * 100, money.currency))
    return if (whole == 0L && !money.isZero) "<1" else if (symbol) text + "\u00A0" + MoneyText.symbol(money.currency) else text
}

@Composable
private fun BoardHead(costs: CostsViewModel, book: CostBook, view: BoardView?, board: CostBoard?, narrowed: Boolean, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val amount = MoneyText.format(if (narrowed && view != null) view.total else book.total)
    Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs, top = Space.m), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(
                if (costs.readOnly && book.costs.isEmpty()) stringResource(R.string.costs_unavailable)
                else if (costs.readOnly) stringResource(R.string.costs_partial_total, amount)
                else stringResource(if (narrowed) R.string.board_chosen else R.string.costs_counter, amount),
                style = if (amount.length > 13) Measure.inline else MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                color = Palette.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (costs.sampled) Text(stringResource(R.string.sample_strip), style = MaterialTheme.typography.labelMedium, color = Palette.Accent)
            val month = board?.let { b -> remember(b) { b.spentIn(YearMonth.now()) } }
            val under = when {
                view == null || book.costs.isEmpty() -> null
                narrowed -> stringResource(R.string.board_part, percentOf(view.total, book.total), roundText(book.total))
                else -> stringResource(R.string.board_month, roundText(month ?: view.total), pluralStringResource(R.plurals.costs_list_count, view.entries.size, view.entries.size))
            }
            if (under != null) Text(under, style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!costs.readOnly && book.costs.isNotEmpty()) IconButton(onClick = onAdd, modifier = Modifier.size(Sizes.touch)) {
            Box(Modifier.size(40.dp).background(Palette.Accent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(CostIcons.plus, stringResource(R.string.costs_menu_add), tint = Palette.OnAccent, modifier = Modifier.size(Sizes.icon))
            }
        }
        val close = stringResource(R.string.costs_close)
        IconButton(onClick = onDismiss, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = close }) {
            Icon(ShellIcons.close, contentDescription = null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
        }
    }
}

/** A share in whole percent; what is less than one says so. */
internal fun percentOf(part: Money, whole: Money): String {
    if (whole.isZero) return "0"
    val p = part.minorUnits.toDouble() / whole.minorUnits * 100
    return if (p > 0 && p < 1) "<1" else Math.round(p).toString()
}

@Composable
private fun BoardTrouble(problem: CostProblem?) {
    val words = when (problem) {
        null -> return
        CostProblem.UNSUPPORTED -> R.string.costs_problem_unsupported
        CostProblem.CORRUPT -> R.string.costs_problem_corrupt
        CostProblem.DROPPED -> R.string.costs_problem_dropped
        CostProblem.UNREADABLE -> R.string.costs_problem_unreadable
        CostProblem.NO_BACKUP -> R.string.costs_problem_no_backup
    }
    Text(stringResource(words), Modifier.padding(horizontal = Space.l, vertical = Space.xs), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
}

@Composable
private fun RowScope.BoardTab(words: Int, on: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(Radius.control))
        .background(if (on) Palette.AccentWash else PLATE)
        .selectable(on, role = if (icon == null) Role.Tab else Role.Button, onClick = onClick).padding(horizontal = Space.xs),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterHorizontally)) {
        if (icon != null) Icon(icon, null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
        Text(stringResource(words), color = if (on) Palette.Accent else Palette.Ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What the board is narrowed to, each with its way back, and the bills behind it. */
@Composable
private fun Chosen(filter: BoardFilter, words: BoardWords, bills: Int?, onLetGo: (BoardSide) -> Unit, onBills: () -> Unit) {
    val row = rememberScrollState()
    Row(Modifier.fillMaxWidth().padding(top = Space.s).fadeContentPastEnd(row).horizontalScroll(row).padding(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        for ((side, key) in filter.chosen) {
            val word = words.word(side, key)
            val drop = stringResource(R.string.board_let_go, word)
            Row(Modifier.heightIn(min = 44.dp).clip(CircleShape).background(Palette.AccentWash).clickable(role = Role.Button, onClickLabel = drop) { onLetGo(side) }
                .padding(start = Space.m, end = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                if (side == BoardSide.CATEGORY) CategoryGlyph(key, 16.dp)
                Text(word, color = Palette.Ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Icon(ShellIcons.close, null, tint = Palette.Accent, modifier = Modifier.size(14.dp))
            }
        }
        if (bills != null) Row(Modifier.heightIn(min = 44.dp).clip(CircleShape).background(PLATE).clickable(role = Role.Button, onClick = onBills).padding(horizontal = Space.m),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(pluralStringResource(R.plurals.costs_list_count, bills, bills), color = Palette.Ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Icon(ShellIcons.chevronDown, null, tint = Palette.InkMuted, modifier = Modifier.size(14.dp))
        }
    }
}

// ------------------------------------------------------------------------------------------------------- everything at once

@Composable
private fun Summary(
    view: BoardView, filter: BoardFilter, words: BoardWords, list: LazyListState, book: CostBook, choices: CostTargetChoices, canEdit: Boolean,
    choose: (BoardFilter) -> Unit, onRepeat: (String) -> Unit, onEdit: (String) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // Two cards beside each other while a name and an amount fit in half the sheet.
    val beside = maxWidth / LocalDensity.current.fontScale >= 260.dp
    LazyColumn(state = list, modifier = Modifier.fillMaxSize().fadeBelowFold(list, Palette.Sheet), contentPadding = PaddingValues(top = Space.s, bottom = Space.xl)) {
        for ((left, right, most) in CARDS) item(key = left.name) {
            val cards: @Composable (Modifier) -> Unit = { m ->
                Card(left, view.lines.getValue(left), most, filter, words, choose, m)
                Card(right, view.lines.getValue(right), most, filter, words, choose, m)
            }
            if (beside) Row(Modifier.padding(horizontal = Space.m).padding(bottom = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) { cards(Modifier.weight(1f)) }
            else Column(Modifier.padding(horizontal = Space.m).padding(bottom = Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) { cards(Modifier.fillMaxWidth()) }
        }
        item(key = "months") { Months(view.lines.getValue(BoardSide.MONTH), filter, words, choose) }
        item(key = "bills") {
            Text(stringResource(R.string.stats_entries), Modifier.padding(start = Space.l, top = Space.m, bottom = Space.xs).semantics { heading() },
                color = Palette.Ink, style = MaterialTheme.typography.titleSmall)
            if (view.entries.isEmpty()) Text(stringResource(R.string.costs_no_results), Modifier.padding(horizontal = Space.l, vertical = Space.s), color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium)
        }
        items(view.entries, key = { it.cost.id }) { (cost, amount) ->
            CostRow(cost, amount, book.customCategories, choices, canEdit, onRepeat = { onRepeat(cost.id) }) { onEdit(cost.id) }
        }
    }
}

/** Which cards stand beside each other, and how many lines of them are seen at once. */
private val CARDS = listOf(Triple(BoardSide.CATEGORY, BoardSide.PLACE, 5), Triple(BoardSide.STAGE, BoardSide.TYPE, 4))

@Composable
private fun Card(side: BoardSide, lines: List<BoardLine>, most: Int, filter: BoardFilter, words: BoardWords, choose: (BoardFilter) -> Unit, modifier: Modifier) {
    var whole by rememberSaveable(side) { mutableStateOf(false) }
    val chosen = filter[side]
    Column(modifier.clip(RoundedCornerShape(Radius.tile)).background(PLATE).padding(vertical = Space.xs)) {
        Text(stringResource(side.title()), Modifier.padding(horizontal = Space.m, vertical = Space.xs).semantics { heading() }, color = Palette.InkMuted, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        if (lines.isEmpty()) Text("–", Modifier.padding(horizontal = Space.m, vertical = Space.s), color = Palette.InkMuted)
        val total = remember(lines) { lines.sumOf { it.amount.minorUnits } }.coerceAtLeast(1)
        val top = lines.maxOfOrNull { it.amount.minorUnits }?.coerceAtLeast(1) ?: 1
        // The chosen line is always seen, however small it is.
        val seen = if (whole || lines.size <= most + 1) lines else lines.take(most).let { t -> if (chosen == null || t.any { it.key == chosen }) t else t.dropLast(1) + lines.filter { it.key == chosen } }
        for (line in seen) Line(side, line, words.word(side, line.key), line.amount.minorUnits.toFloat() / top, line.amount.minorUnits.toDouble() / total, chosen) { choose(filter.toggle(side, line.key)) }
        if (lines.size > most + 1) Text(
            if (whole) stringResource(R.string.board_less) else stringResource(R.string.board_more, lines.size - most),
            Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(role = Role.Button) { whole = !whole }.padding(horizontal = Space.m, vertical = Space.s),
            color = Palette.Accent, style = MaterialTheme.typography.labelLarge, maxLines = 1,
        )
    }
}

/** A name, its amount and its share; the bar under them is measured against the largest line of the card. */
@Composable
private fun Line(side: BoardSide, line: BoardLine, word: String, length: Float, share: Double, chosen: String?, onClick: () -> Unit) {
    val on = chosen == line.key
    val bar = if (on) Palette.Accent else Palette.Accent.copy(alpha = 0.55f)
    Column(Modifier.fillMaxWidth().background(if (on) Palette.AccentWash else Color.Transparent).selectable(on, role = Role.Checkbox, onClick = onClick)
        .padding(horizontal = Space.m, vertical = 5.dp)
        .drawBehind {
            val h = 3.dp.toPx()
            drawRoundRect(Palette.Hairline, Offset(0f, size.height - h), Size(size.width, h), CornerRadius(h))
            drawRoundRect(bar, Offset(0f, size.height - h), Size((size.width * length).coerceAtLeast(h), h), CornerRadius(h))
        }.padding(bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            if (side == BoardSide.CATEGORY) CategoryGlyph(line.key, 15.dp)
            Text(word, Modifier.weight(1f), color = if (chosen == null || on) Palette.Ink else Palette.InkMuted, style = MaterialTheme.typography.bodySmall,
                fontWeight = if (on) FontWeight.SemiBold else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(roundText(line.amount), Modifier.weight(1f), color = if (chosen == null || on) Palette.Ink else Palette.InkMuted,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val percent = share * 100
            Text(if (percent < 1) "<1%" else "${Math.round(percent)}%", color = Palette.InkMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/** The months in a row of columns, the latest at the end; empty ones between them stand too, so a pause in the works is seen. */
@Composable
private fun Months(lines: List<BoardLine>, filter: BoardFilter, words: BoardWords, choose: (BoardFilter) -> Unit) {
    // One month alone says what the total has said.
    if (lines.isEmpty() || lines.size == 1 && filter[BoardSide.MONTH] == null) return
    val months = remember(lines) {
        val sums = lines.associate { YearMonth.parse(it.key) to it.amount.minorUnits }
        val last = sums.keys.max()
        val first = maxOf(sums.keys.min(), last.minusMonths(MOST_MONTHS - 1L))
        generateSequence(first) { it.plusMonths(1).takeIf { n -> n <= last } }.map { it to (sums[it] ?: 0L) }.toList()
    }
    val currency = lines.first().amount.currency
    val top = months.maxOf { it.second }.coerceAtLeast(1)
    val row = rememberScrollState(Int.MAX_VALUE)
    val chosen = filter[BoardSide.MONTH]
    Column(Modifier.padding(horizontal = Space.m).fillMaxWidth().clip(RoundedCornerShape(Radius.tile)).background(PLATE).padding(vertical = Space.xs)) {
        Text(stringResource(R.string.board_months), Modifier.padding(horizontal = Space.m, vertical = Space.xs).semantics { heading() }, color = Palette.InkMuted, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fadeContentPastEnd(row, alsoBefore = true).horizontalScroll(row).padding(horizontal = Space.s), verticalAlignment = Alignment.Bottom) {
            for ((month, amount) in months) {
                val key = month.toString()
                val on = chosen == key
                val said = "${words.word(BoardSide.MONTH, key)}, ${roundText(Money(amount, currency))}"
                Column(Modifier.width(54.dp).clip(RoundedCornerShape(Radius.control)).background(if (on) Palette.AccentWash else Color.Transparent)
                    .selectable(on, enabled = amount > 0, role = Role.Checkbox) { choose(filter.toggle(BoardSide.MONTH, key)) }
                    .semantics(mergeDescendants = true) { contentDescription = said }.padding(vertical = Space.xs), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (amount == 0L) "" else shortText(Money(amount, currency)), Modifier.clearAndSetSemantics { }, color = if (chosen == null || on) Palette.Ink else Palette.InkMuted,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), maxLines = 1)
                    Box(Modifier.padding(top = 2.dp).height(BAR), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(22.dp).height((BAR * (amount.toFloat() / top)).coerceAtLeast(2.dp))
                            .background(if (amount == 0L) Palette.Hairline else if (chosen == null || on) Palette.Accent else Palette.Accent.copy(alpha = 0.4f), RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)))
                    }
                    Text(monthText(key, MONTH_SHORT), Modifier.clearAndSetSemantics { }.padding(top = 3.dp), color = Palette.InkMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    // The year where it begins, and at the first column.
                    Text(if (month.monthValue == 1 || month == months.first().first) month.year.toString() else "", Modifier.clearAndSetSemantics { }, color = Palette.InkMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

private val BAR = 56.dp
private const val MOST_MONTHS = 24

/** An amount for a narrow place: "950", "8,9 tys.", "120 tys.", "1,2 mln". */
internal fun shortText(money: Money): String {
    val zl = money.minorUnits / 100.0
    fun one(v: Double) = String.format(PRODUCT_LOCALE, if (v < 9.95) "%.1f" else "%.0f", v).removeSuffix(",0")
    return when {
        zl < 999.5 -> roundText(money, symbol = false)
        zl < 999_500 -> one(zl / 1_000) + "\u00A0tys."
        else -> one(zl / 1_000_000) + "\u00A0mln"
    }
}

// ------------------------------------------------------------------------------------------------------- every room, every line

/** The names and the sums stand still at the left; the columns pass beside them. */
@Composable
private fun Table(
    table: BoardTable, side: BoardSide, onSide: (BoardSide) -> Unit, filter: BoardFilter, words: BoardWords,
    choose: (BoardFilter) -> Unit, onCell: (place: String, key: String) -> Unit,
) = Column(Modifier.fillMaxSize()) {
    val across = rememberScrollState()
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
    val name = 94.dp * scale
    val sum = 64.dp * scale
    val cell = 61.dp * scale
    val sides = rememberScrollState()
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs).fadeContentPastEnd(sides).horizontalScroll(sides).padding(horizontal = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        for (s in listOf(BoardSide.CATEGORY, BoardSide.STAGE, BoardSide.TYPE, BoardSide.MONTH))
            PillChip(stringResource(s.title()), selected = s == side, onClick = { onSide(s) }, role = Role.Tab)
    }
    val chosen = filter[side]
    Row(Modifier.fillMaxWidth().background(PLATE).padding(start = Space.m), verticalAlignment = Alignment.Bottom) {
        Text(stringResource(R.string.board_place), Modifier.width(name).padding(vertical = Space.s), color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        Text(stringResource(R.string.board_together), Modifier.width(sum).padding(vertical = Space.s, horizontal = Space.xs), color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1, textAlign = TextAlign.End)
        Row(Modifier.weight(1f).fadeContentPastEnd(across).horizontalScroll(across), verticalAlignment = Alignment.Bottom) {
            for (c in table.columns) {
                val on = chosen == c.key
                Column(Modifier.width(cell).heightIn(min = Sizes.touch).background(if (on) Palette.AccentWash else Color.Transparent).selectable(on, role = Role.Checkbox) { choose(filter.toggle(side, c.key)) }
                    .padding(horizontal = 3.dp, vertical = Space.xs), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    if (side == BoardSide.CATEGORY) CategoryGlyph(c.key, 18.dp)
                    Text(words.word(side, c.key), color = if (on) Palette.Accent else Palette.Ink, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    val list = rememberLazyListState()
    LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth().fadeBelowFold(list, Palette.Sheet), contentPadding = PaddingValues(bottom = Space.m)) {
        items(table.rows, key = { it.place }) { row ->
            val storey = row.kind == BoardTable.Kind.STOREY
            val place = words.word(BoardSide.PLACE, row.place)
            val on = filter[BoardSide.PLACE] == row.place
            TableRow(
                head = if (CostBoard.isOwn(row.place)) stringResource(R.string.board_shared).replaceFirstChar { it.uppercase() } else place, strong = storey || row.kind == BoardTable.Kind.HOUSE, inset = row.kind == BoardTable.Kind.PART, on = on, total = row.total,
                name, sum, cell, across, onHead = { choose(filter.toggle(BoardSide.PLACE, row.place)) }, table.columns.map { it.key },
            ) { key ->
                val amount = row.cells[key]
                val shade = if (amount == null || storey || table.largest.isZero) 0f else sqrt(amount.minorUnits.toFloat() / table.largest.minorUnits) * 0.42f
                Cell(amount, cell, storey, shade, if (amount == null) null else "$place, ${words.word(side, key)}, ${roundText(amount)}") { onCell(row.place, key) }
            }
        }
    }
    // The sums of the columns, always in sight.
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Hairline))
    TableRow(stringResource(R.string.board_together), true, false, false, table.total, name, sum, cell, across, null, table.columns.map { it.key }) { key ->
        Cell(table.columns.first { it.key == key }.amount, cell, true, 0f, null, null)
    }
}

@Composable
private fun TableRow(
    head: String, strong: Boolean, inset: Boolean, on: Boolean, total: Money, name: Dp, sum: Dp, cell: Dp, across: ScrollState, onHead: (() -> Unit)?, keys: List<String>, content: @Composable (String) -> Unit,
) = Row(Modifier.fillMaxWidth().background(if (on) Palette.AccentWash else if (strong) PLATE.copy(alpha = 0.04f) else Color.Transparent).padding(start = Space.m).height(ROW), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.fillMaxHeight().then(if (onHead == null) Modifier else Modifier.selectable(on, role = Role.Checkbox, onClick = onHead)), verticalAlignment = Alignment.CenterVertically) {
        Text(head, Modifier.width(name).padding(start = if (inset) Space.s else 0.dp, end = Space.xs), color = if (on) Palette.Accent else Palette.Ink, style = MaterialTheme.typography.bodySmall,
            fontWeight = if (strong) FontWeight.SemiBold else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (total.isZero) "–" else roundText(total, symbol = false), Modifier.width(sum).padding(horizontal = Space.xs), color = if (total.isZero) Palette.InkMuted else Palette.Ink,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Row(Modifier.weight(1f).fadeContentPastEnd(across).horizontalScroll(across)) {
        for (key in keys) content(key)
        if (keys.isEmpty()) Spacer(Modifier.width(cell))
    }
}

@Composable
private fun Cell(amount: Money?, width: Dp, strong: Boolean, shade: Float, said: String?, onClick: (() -> Unit)?) {
    Box(Modifier.width(width).height(ROW).padding(1.dp).background(Palette.Accent.copy(alpha = shade), RoundedCornerShape(6.dp))
        .then(if (amount == null || onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
        .then(if (said == null) Modifier else Modifier.semantics(mergeDescendants = true) { contentDescription = said }),
        contentAlignment = Alignment.CenterEnd) {
        if (amount != null) Text(roundText(amount, symbol = false), Modifier.padding(end = Space.xs).then(if (said == null) Modifier else Modifier.clearAndSetSemantics { }), color = Palette.Ink,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), fontWeight = if (strong) FontWeight.SemiBold else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
        else Text("·", Modifier.padding(end = Space.s).clearAndSetSemantics { }, color = Palette.InkFaint)
    }
}

private val ROW = 42.dp
