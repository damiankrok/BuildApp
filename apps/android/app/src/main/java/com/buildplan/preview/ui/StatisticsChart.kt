package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

internal const val TOP_SLICES = 7
internal const val INNER_RADIUS = com.buildplan.preview.presentation.SpendingForm.INNER

/** Combine the tail only in a pie, and keep it separate from any user-defined category key. */
internal fun sliceData(lines: List<SpendingLine>, total: Money, other: String): List<SpendingSlice> {
    if (total.isZero) return emptyList()
    val grouped = lines.size > TOP_SLICES + 1
    val visible = if (!grouped) lines else lines.take(TOP_SLICES) + SpendingLine(
        "remaining", other, Money.sum(lines.drop(TOP_SLICES).map { it.amount }, total.currency), OtherInk,
    )
    return visible.mapIndexed { i, line ->
        SpendingSlice(line, line.amount.minorUnits.toDouble() / total.minorUnits, grouped && i == TOP_SLICES)
    }
}

/** Clockwise from twelve o'clock, in chart radii. Works in display space or after unprojecting onto a floor. */
internal fun List<SpendingSlice>.hitSlice(x: Double, y: Double): SpendingSlice? {
    if (isEmpty() || hypot(x, y) !in INNER_RADIUS..1.0) return null
    val fraction = (atan2(x, -y) / (2 * PI) + 1.0) % 1.0
    var end = 0.0
    for (slice in this) {
        end += slice.share
        if (fraction < end) return slice
    }
    return last()
}

/** The ring's legend and the breakdown in full: a row for each sector, however thin, with its amount and share. */
@Composable
internal fun SpendingLedger(
    lines: List<SpendingLine>, slices: List<SpendingSlice>, total: Money, expanded: Boolean,
    onSlice: (SpendingSlice) -> Unit, onOpen: (String) -> Unit, modifier: Modifier = Modifier, footer: @Composable () -> Unit,
) {
    val hasTail = slices.lastOrNull()?.grouped == true
    val visible = remember(lines, slices, expanded) {
        if (!hasTail) lines else slices.map { it.line } + if (expanded) lines.drop(TOP_SLICES) else emptyList()
    }
    val list = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val reduced = LocalMotionPolicy.current.reduced
    // The tail unfolds under the last row in view: bring it up. Not on the way in, when it was already open.
    var wasExpanded by remember { mutableStateOf(expanded) }
    LaunchedEffect(expanded) {
        if (expanded && !wasExpanded) {
            if (reduced) list.scrollToItem(TOP_SLICES) else list.animateScrollToItem(TOP_SLICES)
        }
        wasExpanded = expanded
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val narrow = maxWidth / LocalDensity.current.fontScale < 300.dp
        LazyColumn(Modifier.fillMaxSize().fadeContentBelowFold(list, 18.dp), state = list, contentPadding = PaddingValues(bottom = Space.s)) {
            itemsIndexed(visible, key = { index, line -> if (hasTail && index == TOP_SLICES) "summary" else "cost:" + line.key }) { index, line ->
                val tail = hasTail && index == TOP_SLICES
                val child = hasTail && index > TOP_SLICES
                val share = remember(line, total) { percent(line.amount.minorUnits.toDouble() / total.minorUnits) }
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { if (tail) onSlice(slices.last()) else onOpen(line.key) }) {
                    Row(Modifier.heightIn(min = 47.dp).padding(start = if (child) Space.m else 0.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        Box(Modifier.size(10.dp).background(if (child) OtherInk else line.color, CircleShape))
                        Column(Modifier.weight(1f)) {
                            Text(line.shortTitle, color = glassInk(), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (narrow) Text(MoneyText.format(line.amount), color = glassMuted(),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                        }
                        Text(share, color = glassMuted(), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                        if (!narrow) StatAmount(line.amount)
                        Icon(when { !tail -> ShellIcons.chevronRight; expanded -> ShellIcons.chevronUp; else -> ShellIcons.chevronDown },
                            null, tint = glassMuted(), modifier = Modifier.size(14.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(glassLine()))
                }
            }
            item { footer() }
        }
    }
}
