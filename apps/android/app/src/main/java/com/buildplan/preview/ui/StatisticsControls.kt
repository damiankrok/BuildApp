package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.buildplan.preview.R
import com.buildplan.preview.costs.*

internal class ChartTap {
    var consume: (Float, Float) -> Boolean = { _, _ -> false }
}

@Composable
internal fun StatisticsBar(
    layout: StatisticsLayout, onLayout: (StatisticsLayout) -> Unit, goBack: Boolean,
    onLeft: () -> Unit, onClose: () -> Unit, modifier: Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
        GlassSurface(bright = true, shape = CircleShape) {
            IconButton(onClick = onLeft) {
                Icon(if (goBack) ShellIcons.back else ShellIcons.fit,
                    stringResource(if (goBack) R.string.stats_back else R.string.stats_reset_view), tint = glassInk())
            }
        }
        GlassSurface(Modifier.weight(1f), bright = true, shape = RoundedCornerShape(Radius.pill)) {
            val scroll = rememberScrollState()
            Row(Modifier.fillMaxWidth().selectableGroup().fadeContentPastEnd(scroll).horizontalScroll(scroll),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                for (item in StatisticsLayout.entries) {
                    val active = item == layout
                    Box(Modifier.selectable(active, role = Role.Tab) { onLayout(item) }
                        .heightIn(min = Sizes.touch).widthIn(min = Sizes.touch).padding(3.dp)
                        .clip(CircleShape).background(if (active) Palette.Sheet else Color.Transparent)
                        .padding(horizontal = Space.m), contentAlignment = Alignment.Center) {
                        Text(stringResource(item.label), color = if (active) Palette.Accent else glassInk(),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        GlassSurface(bright = true, shape = CircleShape) {
            IconButton(onClick = onClose) { Icon(ShellIcons.close, stringResource(R.string.stats_exit), tint = glassInk()) }
        }
    }
}

@Composable
internal fun FloorTabs(choices: CostTargetChoices, focus: StatisticsFocus, onFocus: (StatisticsFocus) -> Unit) {
    if (choices.plan.storeys.isEmpty()) return
    val scroll = rememberScrollState()
    GlassSurface(bright = true, shape = RoundedCornerShape(Radius.pill)) {
        Row(Modifier.selectableGroup().fadeContentPastEnd(scroll).horizontalScroll(scroll).padding(horizontal = Space.xs)) {
            @Composable fun tab(name: String, level: String?) {
                val selected = focus.levelId == level
                Column(Modifier.selectable(selected, role = Role.Tab) { onFocus(StatisticsFocus(level)) }
                    .heightIn(min = Sizes.touch).padding(horizontal = Space.m),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(name, style = MaterialTheme.typography.labelLarge, color = if (selected) glassAccent() else glassInk())
                    Box(Modifier.padding(top = 3.dp).size(18.dp, 2.dp).background(if (selected) glassAccent() else Color.Transparent))
                }
            }
            tab(stringResource(R.string.stats_house), null)
            for (floor in choices.plan.storeys) tab(statisticsStoreyLabel(floor, choices), floor.levelId)
        }
    }
}

@Composable
internal fun ScopeNavigator(
    focus: StatisticsFocus, rooms: List<CostRegion>, title: String, caption: String, amount: Money,
    onFocus: (StatisticsFocus) -> Unit, onPick: (() -> Unit)?, narrow: Boolean,
) {
    val ids = remember(rooms) { rooms.map { it.id } }
    val step by rememberUpdatedState<(Int) -> Unit> { onFocus(focus.step(ids, it)) }
    val canStep = ids.size > 1 || (focus.roomId == null && ids.isNotEmpty())
    val swipe = if (!canStep) Modifier else Modifier.pointerInput(focus, ids) {
        var drag = 0f
        detectHorizontalDragGestures(
            onDragStart = { drag = 0f },
            onHorizontalDrag = { change, dx -> change.consume(); drag += dx },
            onDragEnd = { if (kotlin.math.abs(drag) >= 36.dp.toPx()) step(if (drag < 0) 1 else -1) },
        )
    }
    Row(Modifier.fillMaxWidth().then(swipe).heightIn(min = 68.dp)
        .padding(horizontal = if (canStep) 0.dp else Space.l), verticalAlignment = Alignment.CenterVertically) {
        if (canStep) IconButton(onClick = { step(-1) }) {
            Icon(ShellIcons.chevronRight, stringResource(R.string.stats_previous_room), Modifier.rotate(180f), tint = Palette.Accent)
        }
        val text = remember(amount) { MoneyText.format(amount) }
        val stack = narrow || text.length >= 13
        val clickable = Modifier.weight(1f).then(if (onPick == null) Modifier else Modifier.clickable(
            role = Role.Button, onClickLabel = stringResource(R.string.stats_locations), onClick = onPick,
        )).heightIn(min = 60.dp).padding(vertical = Space.xs).semantics(mergeDescendants = true) { heading() }
        @Composable fun name() {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f, fill = false), color = Palette.Ink,
                    style = if (stack) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (onPick != null) Icon(ShellIcons.chevronDown, null, Modifier.padding(start = Space.xs).size(16.dp), tint = Palette.Accent)
            }
        }
        @Composable fun contextLine(modifier: Modifier = Modifier) {
            Text(caption, modifier, color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        @Composable fun sum() {
            val size = when {
                text.length > 16 -> 18.sp
                stack -> 22.sp
                text.length <= 9 -> 30.sp
                else -> 23.sp
            }
            Text(text, style = Measure.inline.copy(fontSize = size, lineHeight = size * 1.1f), color = Palette.Ink)
        }
        if (stack) {
            Column(clickable, verticalArrangement = Arrangement.Center) {
                name()
                if (text.length > 14 || focus.roomId == null) {
                    contextLine()
                    sum()
                } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    contextLine(Modifier.weight(1f))
                    sum()
                }
            }
        } else {
            Row(clickable, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Column(Modifier.weight(1f)) {
                    contextLine()
                    name()
                }
                sum()
            }
        }
        if (canStep) IconButton(onClick = { step(1) }) {
            Icon(ShellIcons.chevronRight, stringResource(R.string.stats_next_room), tint = Palette.Accent)
        }
    }
}

@Composable
internal fun LocationDialog(
    choices: CostTargetChoices, stats: CostStatistics, focus: StatisticsFocus,
    onFocus: (StatisticsFocus) -> Unit, onClose: () -> Unit,
) {
    val plan = choices.plan
    val targets = remember(plan) {
        buildList {
            add(StatisticsFocus())
            for (floor in plan.storeys) {
                add(StatisticsFocus(floor.levelId))
                for (room in plan.regionsOn(floor.levelId)) add(StatisticsFocus(floor.levelId, room.id))
            }
        }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().fillMaxHeight(0.78f).padding(horizontal = Space.l)
            .clip(RoundedCornerShape(Radius.sheet)).background(Palette.Sheet).padding(Space.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.stats_locations), Modifier.weight(1f).padding(start = Space.s).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, color = Palette.Ink)
                IconButton(onClick = onClose) { Icon(ShellIcons.close, stringResource(R.string.stats_exit_picker), tint = Palette.InkMuted) }
            }
            val state = rememberLazyListState((targets.indexOf(focus) - 2).coerceAtLeast(0))
            LazyColumn(Modifier.fillMaxWidth().fadeBelowFold(state, Palette.Sheet).selectableGroup(), state = state) {
                items(targets.size) { i ->
                    val next = targets[i]
                    val floor = next.storey(choices)
                    val room = next.roomId?.let(plan::region)
                    val name = room?.let { statisticsRoomLabel(it, choices) } ?: floor?.let { statisticsStoreyLabel(it, choices) }
                        ?: stringResource(R.string.stats_house)
                    val amount = stats.spending(next.levelId?.let(plan::storeyKeyOf), next.roomId).total
                    val active = next == focus
                    if (room == null && i != 0) PanelRule(inset = Space.s)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.control))
                        .background(if (active) Palette.AccentWash else Color.Transparent)
                        .selectable(active, role = Role.RadioButton) { onFocus(next) }
                        .heightIn(min = 60.dp).padding(horizontal = Space.s, vertical = Space.xs),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        if (floor != null) {
                            val selection = if (room == null) PlanSelection(storey = true)
                                else PlanSelection(regions = mapOf(room.id to (Palette.Accent to Shares.FULL)))
                            PlanThumbnail(plan, floor, selection, Modifier.size(48.dp))
                        } else Icon(ShellIcons.house, null, Modifier.size(48.dp).padding(Space.m), tint = Palette.Ink)
                        Column(Modifier.weight(1f)) {
                            Text(name, style = if (room == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                color = if (active) Palette.Accent else Palette.Ink)
                            // The section header may be scrolled away, and names repeat between floors.
                            if (room != null && floor != null) Text(statisticsStoreyLabel(floor, choices),
                                style = MaterialTheme.typography.labelSmall, color = Palette.InkMuted)
                        }
                        if (active) Icon(ShellIcons.check, null, Modifier.size(16.dp), tint = Palette.Accent)
                        StatAmount(amount)
                    }
                }
            }
        }
    }
}

@Composable
private fun Breakdown.word(): String = stringResource(when (this) {
    Breakdown.CATEGORY -> R.string.stats_categories
    Breakdown.STAGE -> R.string.stats_stages
    Breakdown.PLACE -> R.string.stats_places
    Breakdown.TYPE -> R.string.stats_types
})

@Composable
internal fun BreakdownMenu(group: Breakdown, allowPlaces: Boolean, onSelect: (Breakdown) -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = stringResource(R.string.stats_grouping)) { open = true }
            .heightIn(min = Sizes.touch).padding(horizontal = Space.s),
            horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(group.word(), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, color = Palette.Accent,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(ShellIcons.chevronDown, null, Modifier.size(16.dp), tint = Palette.Accent)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Palette.Sheet) {
            for (candidate in Breakdown.entries) {
                if (candidate == Breakdown.PLACE && !allowPlaces) continue
                DropdownMenuItem(text = { Text(candidate.word(), color = if (group == candidate) Palette.Accent else Palette.Ink) },
                    trailingIcon = { if (group == candidate) Icon(ShellIcons.check, null, tint = Palette.Accent) },
                    onClick = { open = false; onSelect(candidate) })
            }
        }
    }
}
