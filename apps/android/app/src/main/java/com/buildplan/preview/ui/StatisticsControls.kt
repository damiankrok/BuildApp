package com.buildplan.preview.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.costs.*

internal class ChartTap {
    var consume: (Float, Float) -> Boolean = { _, _ -> false }
}

/** Where the statistics are, from the whole down: "Cały dom › Parter › Salon". Every parent is the way back to it. */
@Composable
internal fun ScopeTrail(focus: StatisticsFocus, choices: CostTargetChoices, onFocus: (StatisticsFocus) -> Unit, modifier: Modifier) {
    val motion = LocalMotionPolicy.current
    AnimatedContent(focus, modifier, contentAlignment = Alignment.CenterStart,
        transitionSpec = { fadeIn(motion.enterDelayed()) togetherWith fadeOut(motion.quickExit()) }, label = "scopeTrail") { here ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            val parents = generateSequence(here.parent()) { it.parent() }.toList().asReversed()
            for (parent in parents) {
                val name = scopeName(parent, choices)
                val back = stringResource(R.string.stats_up_to, name)
                Box(Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = back) { onFocus(parent) }
                    .heightIn(min = Sizes.touch).widthIn(min = Sizes.touch).padding(horizontal = Space.s), contentAlignment = Alignment.Center) {
                    Text(name, color = glassAccent(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(ShellIcons.chevronRight, null, Modifier.size(14.dp), tint = glassMuted())
            }
            Text(scopeName(here, choices), Modifier.weight(1f, fill = false).heightIn(min = Sizes.touch).wrapContentHeight()
                .padding(horizontal = Space.s).semantics { heading() },
                color = glassInk(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The house in section, small enough for a thumb: its storeys one on another under the roof, and the yard beside the
 * lowest. The lit part is what is being counted; all of it is lit for the whole. It says where the statistics are
 * and changes it, so no storey needs a tab. Touching the lit part again goes back to the whole.
 */
@Composable
internal fun HouseSection(
    focus: StatisticsFocus, choices: CostTargetChoices, stats: CostStatistics, rooms: List<CostRegion>,
    onFocus: (StatisticsFocus) -> Unit, modifier: Modifier = Modifier,
) {
    val storeys = remember(choices) { choices.plan.storeys.sortedByDescending { it.levelIndex } }
    // Three storeys and more share the height two would take a little more of; the targets stay a thumb wide.
    val slab = if (storeys.size <= 2) Sizes.touch else 40.dp
    val yardFocus = StatisticsFocus(yard = true)
    Row(modifier.selectableGroup(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(SECTION_GAP)) {
        if (storeys.isNotEmpty()) Column(Modifier.width(SECTION_HOUSE_WIDTH), verticalArrangement = Arrangement.spacedBy(SECTION_GAP)) {
            for ((i, storey) in storeys.withIndex()) {
                val here = StatisticsFocus(storey.levelId)
                val name = statisticsStoreyLabel(storey, choices)
                val inside = focus.levelId == storey.levelId
                val actions = if (!inside) emptyList() else rooms.map { room ->
                    val label = stringResource(R.string.stats_go_to, statisticsRoomLabel(room, choices))
                    CustomAccessibilityAction(label) { onFocus(StatisticsFocus(storey.levelId, room.id)); true }
                }
                SectionPart(
                    roofed = i == 0, lit = inside, all = focus.whole,
                    says = stringResource(R.string.stats_scope_total, name, MoneyText.format(here.spending(stats, choices).total)),
                    actions = actions, onClick = { onFocus(if (focus == here) StatisticsFocus() else here) },
                    // A bungalow's roof stands on its only storey.
                    modifier = Modifier.fillMaxWidth().height(if (i == 0 && storeys.size == 1) 68.dp else slab),
                ) { ink ->
                    Text(name, Modifier.align(Alignment.BottomCenter).padding(start = Space.xs, end = Space.xs, bottom = if (i == 0) 5.dp else (slab - 16.dp) / 2),
                        color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        SectionPart(
            roofed = false, lawn = true, lit = focus.yard, all = focus.whole,
            says = stringResource(R.string.stats_scope_total, stringResource(R.string.costs_target_outside), MoneyText.format(stats.yard().total)),
            actions = emptyList(), onClick = { onFocus(if (focus.yard) StatisticsFocus() else yardFocus) },
            modifier = Modifier.size(SECTION_YARD_WIDTH, Sizes.touch),
        ) { ink ->
            Icon(CostIcons.tree, null, Modifier.align(Alignment.Center).padding(bottom = 6.dp).size(24.dp), tint = ink)
        }
    }
}

@Composable
private fun SectionPart(
    roofed: Boolean, lit: Boolean, all: Boolean, says: String, actions: List<CustomAccessibilityAction>, onClick: () -> Unit,
    modifier: Modifier, lawn: Boolean = false, content: @Composable BoxScope.(androidx.compose.ui.graphics.Color) -> Unit,
) {
    val motion = LocalMotionPolicy.current
    val on = animateFloatAsState(if (lit) 1f else 0f, motion.settle(), label = "sectionLit")
    val shared = animateFloatAsState(if (all) 1f else 0f, motion.settle(), label = "sectionShared")
    val accent = glassAction()
    val ink = glassInk()
    Box(
        modifier
            .selectable(lit, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = says; if (actions.isNotEmpty()) customActions = actions }
            .drawWithCache {
                val round = 5.dp.toPx()
                val path = Path().apply {
                    val inset = round / 2
                    if (roofed) {
                        moveTo(inset, size.height - inset)
                        lineTo(inset, size.height * 0.5f)
                        lineTo(size.width / 2, inset)
                        lineTo(size.width - inset, size.height * 0.5f)
                        lineTo(size.width - inset, size.height - inset)
                        close()
                    }
                }
                val join = Stroke(round, join = StrokeJoin.Round)
                onDrawBehind {
                    val body = lerp(lerp(ink.copy(alpha = 0.10f), accent.copy(alpha = 0.30f), shared.value), accent, on.value)
                    when {
                        // One layer: the rounded joins and the body must not darken where they meet.
                        roofed -> {
                            drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), androidx.compose.ui.graphics.Paint().apply { alpha = body.alpha })
                            drawPath(path, body.copy(alpha = 1f), style = Fill)
                            drawPath(path, body.copy(alpha = 1f), style = join)
                            drawContext.canvas.restore()
                        }
                        lawn -> {
                            val turf = 10.dp.toPx()
                            drawRoundRect(body.copy(alpha = body.alpha * (0.35f + 0.65f * on.value)), size = size, cornerRadius = CornerRadius(round))
                            drawRoundRect(body, Offset(0f, size.height - turf), Size(size.width, turf), CornerRadius(round))
                        }
                        else -> drawRoundRect(body, size = size, cornerRadius = CornerRadius(round))
                    }
                }
            },
    ) {
        content(if (lit) glassOnAction() else ink)
    }
}

private val SECTION_GAP = 3.dp
private val SECTION_HOUSE_WIDTH = 86.dp
private val SECTION_YARD_WIDTH = 50.dp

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
