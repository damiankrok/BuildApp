package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun StatisticsBar(
    layout: StatisticsLayout, onLayout: (StatisticsLayout) -> Unit, goBack: Boolean,
    onLeft: () -> Unit, onClose: () -> Unit, onFit: () -> Unit, choices: CostTargetChoices,
    focus: StatisticsFocus, onFocus: (StatisticsFocus) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s),
        verticalAlignment = Alignment.CenterVertically) {
        GlassSurface(bright = LocalSceneBright.current, tint = Palette.GlassNight, shape = CircleShape) {
            IconButton(onClick = onLeft) {
                Icon(if (goBack) ShellIcons.back else ShellIcons.close,
                    stringResource(if (goBack) R.string.stats_back else R.string.stats_exit), tint = glassInk())
            }
        }
        GlassSurface(Modifier.weight(1f), bright = LocalSceneBright.current, tint = Palette.GlassNight, shape = RoundedCornerShape(Radius.pill)) {
            val scroll = rememberScrollState()
            val small = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp /
                androidx.compose.ui.platform.LocalDensity.current.fontScale < 340
            Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                @Composable fun tab(name: String, level: String?) {
                    val active = focus.levelId == level
                    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                    LaunchedEffect(active) { if (active) bring.bringIntoView() }
                    Box(Modifier.bringIntoViewRequester(bring)
                        .selectable(active, role = Role.Tab) { onFocus(StatisticsFocus(level)) }
                        .heightIn(min = Sizes.touch).widthIn(min = Sizes.touch).padding(3.dp)
                        .clip(CircleShape).background(if (active) glassAction() else Color.Transparent)
                        .padding(horizontal = Space.s), contentAlignment = Alignment.Center) {
                        if (level == null && small) Icon(ShellIcons.house, name,
                            tint = if (active) glassOnAction() else glassInk(), modifier = Modifier.size(Sizes.iconSmall))
                        else Text(name, maxLines = 1, color = if (active) glassOnAction() else glassInk(),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
                tab(stringResource(R.string.stats_house), null)
                // Keep the home target outside the gesture area of the scrolling floors.
                Row(Modifier.weight(1f).fadeContentPastEnd(scroll).horizontalScroll(scroll),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (floor in choices.plan.storeys) tab(statisticsStoreyLabel(floor, choices), floor.levelId)
                }
            }
        }
        Box {
            GlassSurface(bright = LocalSceneBright.current, tint = Palette.GlassNight, shape = CircleShape) {
                val current = stringResource(layout.label)
                IconButton(onClick = { menu = true }, modifier = Modifier.semantics { stateDescription = current }) {
                    Icon(ShellIcons.more, stringResource(R.string.home_layout), tint = glassInk())
                }
            }
            LensControls {
                DropdownMenu(modifier = Modifier.touchLens(), expanded = menu, onDismissRequest = { menu = false },
                    containerColor = glassPopup(), shape = RoundedCornerShape(Radius.tile)) {
                    for (item in StatisticsLayout.entries) {
                        DropdownMenuItem(
                            text = { Text(stringResource(item.label), color = glassInk()) },
                            trailingIcon = { if (layout == item) Icon(ShellIcons.check, null, tint = glassAccent()) },
                            modifier = Modifier.semantics { selected = item == layout },
                            onClick = { menu = false; onLayout(item) },
                        )
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.stats_reset_view), color = glassInk()) },
                        onClick = { menu = false; onFit() })
                    if (goBack) DropdownMenuItem(text = { Text(stringResource(R.string.stats_exit), color = glassInk()) },
                        onClick = { menu = false; onClose() })
                }
            }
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
            Icon(ShellIcons.chevronRight, stringResource(R.string.stats_previous_room), Modifier.rotate(180f), tint = glassAccent())
        }
        val text = remember(amount) { MoneyText.format(amount) }
        val stack = narrow || text.length >= 13
        val clickable = Modifier.weight(1f).then(if (onPick == null) Modifier else Modifier.clickable(
            role = Role.Button, onClickLabel = stringResource(R.string.stats_locations), onClick = onPick,
        )).heightIn(min = 60.dp).padding(vertical = Space.xs).semantics(mergeDescendants = true) { heading() }
        @Composable fun name() {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.animation.Crossfade(title, Modifier.weight(1f, fill = false),
                    animationSpec = LocalMotionPolicy.current.enter(), label = "roomTitle") { value ->
                    Text(value, color = glassInk(),
                        style = if (stack) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (onPick != null) Icon(ShellIcons.chevronDown, null, Modifier.padding(start = Space.xs).size(16.dp), tint = glassAccent())
            }
        }
        @Composable fun contextLine(modifier: Modifier = Modifier) {
            Text(caption, modifier, color = glassMuted(), style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        @Composable fun sum() {
            val size = when {
                text.length > 16 -> 18.sp
                stack -> 22.sp
                text.length <= 9 -> 30.sp
                else -> 23.sp
            }
            Text(text, style = Measure.inline.copy(fontSize = size, lineHeight = size * 1.1f), color = glassInk())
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
            Icon(ShellIcons.chevronRight, stringResource(R.string.stats_next_room), tint = glassAccent())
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
        LensControls {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().fillMaxHeight(0.78f).padding(horizontal = Space.l)
                .touchLens().clip(RoundedCornerShape(Radius.sheet)).background(glassPopup()).padding(Space.m)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.stats_locations), Modifier.weight(1f).padding(start = Space.s).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, color = glassInk())
                    IconButton(onClick = onClose) { Icon(ShellIcons.close, stringResource(R.string.stats_exit_picker), tint = glassMuted()) }
                }
                val state = rememberLazyListState((targets.indexOf(focus) - 2).coerceAtLeast(0))
                LazyColumn(Modifier.fillMaxWidth().fadeBelowFold(state, glassPopup()).selectableGroup(), state = state) {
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
                            .background(if (active) glassWash() else Color.Transparent)
                            .selectable(active, role = Role.RadioButton) { onFocus(next) }
                            .heightIn(min = 60.dp).padding(horizontal = Space.s, vertical = Space.xs),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            if (floor != null) {
                                val selection = if (room == null) PlanSelection(storey = true)
                                    else PlanSelection(regions = mapOf(room.id to (Palette.Accent to Shares.FULL)))
                                PlanThumbnail(plan, floor, selection, Modifier.size(48.dp))
                            } else Icon(ShellIcons.house, null, Modifier.size(48.dp).padding(Space.m), tint = glassInk())
                            Column(Modifier.weight(1f)) {
                                Text(name, style = if (room == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                    color = if (active) glassAccent() else glassInk())
                                // The section header may be scrolled away, and names repeat between floors.
                                if (room != null && floor != null) Text(statisticsStoreyLabel(floor, choices),
                                    style = MaterialTheme.typography.labelSmall, color = glassMuted())
                            }
                            if (active) Icon(ShellIcons.check, null, Modifier.size(16.dp), tint = glassAccent())
                            StatAmount(amount)
                        }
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
            Text(group.word(), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, color = glassAccent(),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(ShellIcons.chevronDown, null, Modifier.size(16.dp), tint = glassAccent())
        }
        DropdownMenu(modifier = Modifier.touchLens(), expanded = open, onDismissRequest = { open = false }, containerColor = glassPopup()) {
            for (candidate in Breakdown.entries) {
                if (candidate == Breakdown.PLACE && !allowPlaces) continue
                DropdownMenuItem(text = { Text(candidate.word(), color = if (group == candidate) glassAccent() else glassInk()) },
                    trailingIcon = { if (group == candidate) Icon(ShellIcons.check, null, tint = glassAccent()) },
                    onClick = { open = false; onSelect(candidate) })
            }
        }
    }
}
