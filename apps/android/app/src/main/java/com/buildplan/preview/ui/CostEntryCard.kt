package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.costs.QuantityUnit
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.progress.ConstructionStageKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The entry card (K1): one cost, added or edited. Modal to the end — an opaque card on a scrim that takes every
 * gesture and closes — with its head and its actions outside the scroll, so "Zapisz" is always in view, also over
 * the keyboard. Amount, name, date, category, the "drobne" flag and the target come first; quantity, type, stage and
 * note wait under "Więcej".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CostEntryCard(costs: CostsViewModel, draft: CostDraft, onDismiss: () -> Unit) {
    val book = costs.book ?: return
    val choices = costs.choices
    val custom = book.customCategories
    val categoryName = draft.categoryKey?.let { categoryLabel(it, custom) }.orEmpty()
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        // The scrim: it takes the gesture (nothing under the card can be touched) and a tap on it closes.
        Box(
            Modifier
                .fillMaxSize()
                .background(Palette.Scrim.copy(alpha = 0.6f))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                        var up = false
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                            up = event.changes.none { it.pressed }
                        } while (!up)
                        onDismiss()
                    }
                }
                .clearAndSetSemantics { },
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(top = Space.l)
                .widthIn(max = CARD_MAX_WIDTH)
                .fillMaxWidth()
                .solidToFinger()
                .background(Palette.Sheet, RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)),
        ) {
            PanelHeader(
                title = stringResource(if (draft.editing != null) R.string.costs_entry_edit else R.string.costs_entry_new),
                closeLabel = stringResource(R.string.costs_close),
                onClose = onDismiss,
                modifier = Modifier.padding(top = Space.s),
            )
            val scroll = rememberScrollState()
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fadeBelowFold(scroll, Palette.Sheet)
                    .verticalScroll(scroll)
                    .padding(horizontal = Space.l)
                    .padding(bottom = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                AmountField(draft)
                NameField(draft, book.nameSuggestions(draft.name))
                DateRow(draft)
                CategorySection(costs, draft, CostCatalog.ordered(book.recentCategoryKeys(), custom))
                MinorRow(draft)
                TargetSection(draft, choices)
                Foldout(stringResource(R.string.costs_more), draft.moreOpen, onToggle = { draft.moreOpen = !draft.moreOpen }) {
                    MoreSection(draft)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Hairline))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                if (draft.editing != null) {
                    TextButton(onClick = { costs.deleteDraft() }, modifier = Modifier.heightIn(min = Sizes.touch)) {
                        Text(stringResource(R.string.costs_delete), color = Palette.Error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(Modifier.weight(1f))
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = Sizes.touch)) {
                    Text(stringResource(R.string.costs_cancel), color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                InkButton(stringResource(R.string.costs_save), onClick = { costs.saveDraft(categoryName) }, enabled = draft.canSave && !costs.readOnly)
            }
        }
    }
}

@Composable
private fun AmountField(draft: CostDraft) {
    val focus = remember { FocusRequester() }
    // A new cost starts at the amount, with the numeric keypad up: the one thing every entry has.
    LaunchedEffect(Unit) { if (draft.editing == null) runCatching { focus.requestFocus() } }
    OutlinedTextField(
        value = draft.amountText,
        onValueChange = { text -> draft.amountText = text.filter { it.isDigit() || it == ',' || it == '.' || it == ' ' }.take(16) },
        label = { Text(stringResource(R.string.costs_amount)) },
        suffix = { Text(MoneyText.symbol(com.buildplan.preview.costs.CurrencyCode.PLN)) },
        singleLine = true,
        isError = draft.amountInvalid,
        supportingText = { Text(stringResource(if (draft.amountInvalid) R.string.costs_amount_invalid else R.string.costs_amount_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = MaterialTheme.typography.headlineSmall,
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
private fun NameField(draft: CostDraft, suggestions: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        OutlinedTextField(
            value = draft.name,
            onValueChange = { draft.name = it.take(com.buildplan.preview.costs.Cost.MAX_NAME) },
            label = { Text(stringResource(R.string.costs_name)) },
            placeholder = { Text(stringResource(R.string.costs_name_placeholder)) },
            supportingText = { Text(stringResource(R.string.costs_name_default)) },
            singleLine = true,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (suggestions.isNotEmpty()) {
            Text(stringResource(R.string.costs_name_suggestions), style = MaterialTheme.typography.labelMedium, color = Palette.InkMuted)
            val row = rememberScrollState()
            Row(
                Modifier.fillMaxWidth().fadePastEnd(row, Palette.Sheet).horizontalScroll(row),
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                for (s in suggestions) PillChip(s, selected = false, onClick = { draft.name = s }, role = Role.Button)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRow(draft: CostDraft) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()
    val text = if (draft.date == today) stringResource(R.string.costs_date_today, dayText(today)) else dayText(draft.date)
    val change = stringResource(R.string.costs_date_change)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.touch)
            .clickable(role = Role.Button, onClickLabel = change) { picking = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Text(stringResource(R.string.costs_date), style = MaterialTheme.typography.labelLarge, color = Palette.InkMuted)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(ShellIcons.chevronRight, contentDescription = null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
    }
    if (picking) {
        // The picker speaks UTC midnights; a cost's date is a calendar day with no zone, so it is read back in UTC.
        val state = rememberDatePickerState(initialSelectedDateMillis = draft.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { draft.date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text(stringResource(R.string.costs_date_ok), color = Palette.Accent) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.costs_cancel), color = Palette.Ink) } },
            colors = DatePickerDefaults.colors(containerColor = Palette.Sheet),
        ) {
            DatePicker(state = state, colors = DatePickerDefaults.colors(containerColor = Palette.Sheet))
        }
    }
}

@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.InkMuted, modifier = modifier.semantics { heading() })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorySection(costs: CostsViewModel, draft: CostDraft, ordered: List<CostCategory>) {
    var all by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        FieldLabel(stringResource(R.string.costs_category))
        if (draft.categoryKey == null) Text(stringResource(R.string.costs_category_required), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
        val shown = if (all) ordered else ordered.take(FIRST_CATEGORIES).let { first ->
            // The chosen one stays in view even when it is not among the first.
            val chosen = ordered.firstOrNull { it.key == draft.categoryKey }
            if (chosen != null && chosen !in first) first + chosen else first
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (c in shown) PillChip(categoryLabel(c), selected = draft.categoryKey == c.key, onClick = { draft.chooseCategory(c) })
            PillChip("+ " + stringResource(R.string.costs_category_custom), selected = false, onClick = { adding = !adding }, role = Role.Button)
        }
        if (ordered.size > FIRST_CATEGORIES) {
            QuietAction(
                if (all) stringResource(R.string.costs_category_fewer) else stringResource(R.string.costs_category_all, ordered.size),
                onClick = { all = !all },
            )
        }
        if (adding) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(CostCategory.Custom.MAX_LABEL) },
                    label = { Text(stringResource(R.string.costs_category_custom_label)) },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.weight(1f),
                )
                LineButton(stringResource(R.string.costs_category_custom_add), enabled = newName.isNotBlank(), onClick = {
                    costs.addCategory(newName)?.let { draft.chooseCategory(it) }
                    newName = ""
                    adding = false
                })
            }
        }
    }
}

@Composable
private fun MinorRow(draft: CostDraft) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.touch)
            .toggleable(value = draft.minor, role = Role.Switch, onValueChange = { draft.minor = it }),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.costs_minor), style = MaterialTheme.typography.bodyLarge, color = Palette.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.costs_minor_detail), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
        }
        Switch(
            checked = draft.minor,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.OnAccent, uncheckedTrackColor = Palette.Raised, uncheckedBorderColor = Palette.RuleEmpty, uncheckedThumbColor = Palette.InkMuted),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetSection(draft: CostDraft, choices: CostTargetChoices) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        FieldLabel(stringResource(R.string.costs_target))
        val kinds = TargetKind.entries.filter { it != TargetKind.ROOMS || choices.hasRooms || draft.targetKind == TargetKind.ROOMS }
            .filter { it != TargetKind.STOREY || choices.storeys.isNotEmpty() || draft.targetKind == TargetKind.STOREY }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (k in kinds) {
                PillChip(
                    stringResource(
                        when (k) {
                            TargetKind.HOUSE -> R.string.costs_target_house
                            TargetKind.STOREY -> R.string.costs_target_storey
                            TargetKind.ROOMS -> R.string.costs_target_rooms
                            TargetKind.OUTSIDE -> R.string.costs_target_outside
                        },
                    ),
                    selected = draft.targetKind == k,
                    onClick = { draft.targetKind = k },
                )
            }
        }
        if (!choices.hasRooms) Text(stringResource(R.string.costs_target_no_rooms), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
        when (draft.targetKind) {
            TargetKind.STOREY -> {
                if (draft.storeyKey == null) Text(stringResource(R.string.costs_storey_required), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    for (s in choices.storeys) PillChip(storeyLabel(s), selected = draft.storeyKey == s.key, onClick = { draft.storeyKey = s.key })
                }
            }
            TargetKind.ROOMS -> RoomsSection(draft, choices)
            else -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomsSection(draft: CostDraft, choices: CostTargetChoices) {
    val picked = draft.shares.map { it.roomKey }
    if (picked.isEmpty()) Text(stringResource(R.string.costs_rooms_required), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
    for (storey in choices.storeys) {
        val rooms = choices.roomsOf(storey.key)
        if (rooms.isEmpty()) continue
        Text(storeyLabel(storey), style = MaterialTheme.typography.labelMedium, color = Palette.InkMuted, modifier = Modifier.padding(top = Space.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (room in rooms) {
                val order = picked.indexOf(room.key)
                PillChip(
                    stringResource(R.string.costs_room_with_area, room.label, stringResource(R.string.costs_area, areaText(room.areaM2))),
                    selected = order >= 0,
                    onClick = { draft.toggleRoom(room.key) },
                    role = Role.Checkbox,
                    dot = if (order >= 0) RoomColors.of(order) else null,
                )
            }
        }
    }
    // A key the table no longer has (an edited old cost) stays listed and can be unpicked.
    val orphans = picked.filter { choices.room(it) == null }
    if (orphans.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (key in orphans) PillChip(roomLabel(key, choices), selected = true, onClick = { draft.toggleRoom(key) }, role = Role.Checkbox, dot = RoomColors.of(picked.indexOf(key)))
        }
    }
    when {
        picked.size == 1 -> Text(stringResource(R.string.costs_rooms_single), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
        picked.size >= 2 -> SplitSection(draft, choices)
    }
}

/** The split: a bar of the rooms' colours with draggable borders, and each room's share in % and zł, live. */
@Composable
private fun SplitSection(draft: CostDraft, choices: CostTargetChoices) {
    val shares = draft.shares
    val amount = draft.amount ?: Money.zero(com.buildplan.preview.costs.CurrencyCode.PLN)
    val parts = Shares.allocate(amount, shares.map { it.basisPoints })
    Column(Modifier.padding(top = Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FieldLabel(stringResource(R.string.costs_split_title), Modifier.weight(1f))
            val equal = Shares.equal(shares.size) == shares.map { it.basisPoints }
            TextButton(onClick = { draft.equalShares() }, enabled = !equal, modifier = Modifier.heightIn(min = Sizes.touch)) {
                Text(stringResource(R.string.costs_split_equal), color = if (equal) Palette.InkFaint else Palette.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(stringResource(R.string.costs_split_hint), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
        ShareBar(shares.map { it.basisPoints }, shares.indices.map { RoomColors.of(it) }, onChange = { draft.setShareBasisPoints(it) })
        val more = stringResource(R.string.costs_share_more)
        val less = stringResource(R.string.costs_share_less)
        shares.forEachIndexed { i, share ->
            val name = roomLabel(share.roomKey, choices)
            val percent = stringResource(R.string.costs_percent, percentText(share.basisPoints))
            val money = MoneyText.format(parts[i])
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    // One node per room for TalkBack: the name, then its share and amount as the state; the share
                    // moves by 1 % with the two actions (the bar's borders are for the finger).
                    .semantics(mergeDescendants = true) {
                        stateDescription = "$percent, $money"
                        customActions = listOf(
                            CustomAccessibilityAction(more) { draft.nudgeShare(i, 100); true },
                            CustomAccessibilityAction(less) { draft.nudgeShare(i, -100); true },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Box(Modifier.size(14.dp).background(RoomColors.of(i), CircleShape))
                Text(name, style = MaterialTheme.typography.bodyMedium, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(percent, style = MaterialTheme.typography.bodyMedium, color = Palette.InkMuted, maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
                Text(money, style = MaterialTheme.typography.bodyMedium, color = Palette.Ink, maxLines = 1, modifier = Modifier.widthIn(min = 88.dp).clearAndSetSemantics { }, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

/**
 * The colour bar. Each border between two rooms is a handle; dragging it moves only those two rooms' shares, in
 * whole per cent, held between its neighbours. Two borders on one spot (a room at 0 %) are told apart by the
 * direction of the drag: leftwards takes the left one, rightwards the right one, so a room squeezed to nothing can
 * always be opened again.
 */
@Composable
private fun ShareBar(shares: List<Int>, colors: List<Color>, onChange: (List<Int>) -> Unit) {
    val current by rememberUpdatedState(shares)
    val change by rememberUpdatedState(onChange)
    val density = LocalDensity.current
    val handleReach = with(density) { (Sizes.touch / 2).toPx() }
    BoxWithConstraints(Modifier.fillMaxWidth().height(Sizes.touch).clearAndSetSemantics { }) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(shares.size, width) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val edges = borders(current).map { it / Shares.FULL.toFloat() * width }
                        val nearest = edges.minOfOrNull { abs(it - down.position.x) } ?: return@awaitEachGesture
                        if (nearest > handleReach) return@awaitEachGesture
                        val group = edges.indices.filter { abs(edges[it] - down.position.x) <= nearest + 1f }
                        down.consume()
                        var divider: Int? = if (group.size == 1) group[0] else null
                        do {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (divider == null) {
                                val dx = c.position.x - down.position.x
                                if (abs(dx) > 1f) divider = if (dx < 0) group.min() else group.max()
                            }
                            divider?.let { d ->
                                val bp = (c.position.x / width * Shares.FULL).roundToInt()
                                val moved = Shares.moveDivider(current, d, bp)
                                if (moved != current) change(moved)
                            }
                            c.consume()
                        } while (c.pressed)
                    }
                },
        ) {
            val barH = 20.dp.toPx()
            val top = (size.height - barH) / 2f
            var x = 0f
            val gap = 2.dp.toPx()
            shares.forEachIndexed { i, bp ->
                val w = bp / Shares.FULL.toFloat() * size.width
                if (w > 0f) {
                    drawRoundRect(
                        color = colors[i],
                        topLeft = Offset(x + if (i > 0) gap / 2 else 0f, top),
                        size = Size((w - (if (i > 0) gap / 2 else 0f) - (if (i < shares.size - 1) gap / 2 else 0f)).coerceAtLeast(0f), barH),
                        cornerRadius = CornerRadius(barH / 2f),
                    )
                }
                x += w
            }
            // The handles: a light knob with a dark rim on each border.
            for (edge in borders(shares)) {
                val cx = edge / Shares.FULL.toFloat() * size.width
                drawCircle(Palette.Ground, radius = 13.dp.toPx(), center = Offset(cx, size.height / 2f))
                drawCircle(Palette.Ink, radius = 10.dp.toPx(), center = Offset(cx, size.height / 2f))
            }
        }
    }
}

/** The borders between rooms, in basis points from the bar's start. */
private fun borders(shares: List<Int>): List<Int> = shares.dropLast(1).runningReduce { acc, bp -> acc + bp }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoreSection(draft: CostDraft) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        OutlinedTextField(
            value = draft.quantityText,
            onValueChange = { text -> draft.quantityText = text.filter { it.isDigit() || it == ',' || it == '.' }.take(12) },
            label = { Text(stringResource(R.string.costs_quantity)) },
            singleLine = true,
            isError = draft.quantityInvalid,
            supportingText = if (draft.quantityInvalid) ({ Text(stringResource(R.string.costs_quantity_invalid)) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        FieldLabel(stringResource(R.string.costs_unit))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (u in QuantityUnit.entries) PillChip(stringResource(u.labelRes()), selected = draft.unit == u, onClick = { draft.unit = if (draft.unit == u) null else u })
        }
        FieldLabel(stringResource(R.string.costs_type))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (t in CostType.entries) PillChip(stringResource(t.labelRes()), selected = draft.type == t, onClick = { draft.type = t })
        }
        FieldLabel(stringResource(R.string.costs_stage))
        Text(stringResource(R.string.costs_stage_note), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            PillChip(stringResource(R.string.costs_stage_none), selected = draft.stage == null, onClick = { draft.chooseStage(null) })
            for (s in ConstructionStageKey.entries) PillChip(stringResource(s.labelRes()), selected = draft.stage == s, onClick = { draft.chooseStage(s) })
        }
        OutlinedTextField(
            value = draft.note,
            onValueChange = { draft.note = it.take(com.buildplan.preview.costs.Cost.MAX_NOTE) },
            label = { Text(stringResource(R.string.costs_note)) },
            minLines = 2,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** How many category chips stand before "Wszystkie kategorie". */
private const val FIRST_CATEGORIES = 8

/** The card's width on a wide window: a readable column, not the whole tablet. */
private val CARD_MAX_WIDTH = 600.dp
