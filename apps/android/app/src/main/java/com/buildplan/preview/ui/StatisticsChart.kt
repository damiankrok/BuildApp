package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.R
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText

/** Each sector also has a full-height clickable legend row, including the smallest fractions. */
@Composable
private fun SpendingRing(slices: List<SpendingSlice>, onSlice: (SpendingSlice) -> Unit, modifier: Modifier) {
    val tap by rememberUpdatedState(onSlice)
    val main = slices.first()
    Box(modifier.clearAndSetSemantics { }.pointerInput(slices) {
        detectTapGestures { point ->
            val radius = minOf(size.width, size.height) / 2.0
            val x = (point.x - size.width / 2.0) / radius
            val y = (point.y - size.height / 2.0) / radius
            (if (kotlin.math.hypot(x, y) < INNER_RADIUS) main else slices.hitSlice(x, y))?.let(tap)
        }
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = size.minDimension * (1f - INNER_RADIUS.toFloat()) / 2
            val start = Offset(width / 2, width / 2)
            val bounds = Size(size.width - width, size.height - width)
            var angle = -90f
            for (slice in slices) {
                val sweep = (360 * slice.share).toFloat()
                val gap = if (slices.size == 1) 0f else minOf(2.4f, sweep * 0.12f)
                drawArc(slice.color, angle + gap / 2, sweep - gap, false, start, bounds, style = Stroke(width))
                angle += sweep
            }
        }
        Column(Modifier.fillMaxWidth(0.58f), horizontalAlignment = Alignment.CenterHorizontally) {
            val label = remember(main.share) { percent(main.share) }
            Text(label, color = main.color, style = Measure.inline.copy(fontSize = if (label.length > 4) 20.sp else 25.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(main.line.shortTitle, color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun SpendingChart(
    layout: StatisticsLayout, lines: List<SpendingLine>, slices: List<SpendingSlice>, total: Money,
    list: LazyListState, expanded: Boolean, onSlice: (SpendingSlice) -> Unit,
    onOpen: (String) -> Unit, footer: @Composable () -> Unit,
) {
    val listMode = layout == StatisticsLayout.LIST
    val hasTail = slices.lastOrNull()?.grouped == true
    val visible = remember(lines, slices, expanded, listMode) {
        when {
            listMode || !hasTail -> lines
            expanded -> slices.map { it.line } + lines.drop(TOP_SLICES)
            else -> slices.map { it.line }
        }
    }
    var area by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().onSizeChanged { area = it }) {
        val width = with(LocalDensity.current) { area.width.toDp() }
        val height = with(LocalDensity.current) { area.height.toDp() }
        val donut = layout == StatisticsLayout.RING
        val scale = LocalDensity.current.fontScale
        val beside = donut && width >= 300.dp && height >= 114.dp && scale < 1.35f
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (beside) {
                val side = minOf(height - 4.dp, width * 0.39f, 182.dp)
                SpendingRing(slices, onSlice, Modifier.size(side))
                Spacer(Modifier.width(Space.m))
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight().fadeBelowFold(list, Palette.Sheet, 18.dp),
                state = list, contentPadding = PaddingValues(bottom = Space.s)) {
                if (donut && !beside) item {
                    Box(Modifier.fillMaxWidth().padding(vertical = Space.s), contentAlignment = Alignment.Center) {
                        SpendingRing(slices, onSlice, Modifier.size(minOf(164.dp, width, height * 0.88f)))
                    }
                }
                itemsIndexed(visible, key = { index, line ->
                    if (!listMode && hasTail && index == TOP_SLICES) "summary" else "cost:" + line.key
                }) { index, line ->
                    val tail = !listMode && hasTail && index == TOP_SLICES
                    val child = !listMode && hasTail && index > TOP_SLICES
                    val share = line.amount.minorUnits.toDouble() / total.minorUnits
                    val label = remember(share) { percent(share) }
                    val compact = beside || width < 338.dp || scale > 1.2f
                    val color = if (child) OtherInk else line.color
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        if (tail) onSlice(slices.last()) else onOpen(line.key)
                    }.heightIn(min = Sizes.touch).padding(start = if (child) Space.m else 0.dp, top = 5.dp, bottom = 5.dp),
                        verticalArrangement = Arrangement.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            if (!listMode) Box(Modifier.size(9.dp).background(color, CircleShape))
                            Column(Modifier.weight(1f)) {
                                Text(if (compact && !listMode) line.shortTitle else line.title, color = Palette.Ink, style = MaterialTheme.typography.bodyMedium,
                                    maxLines = if (compact) 2 else 3, overflow = TextOverflow.Ellipsis)
                                if (compact) Text(MoneyText.format(line.amount), color = Palette.InkMutedOnGlass,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                            }
                            Text(label, color = if (compact) color else Palette.InkMutedOnGlass,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                            if (!compact) StatAmount(line.amount)
                            if (tail || !compact) Icon(
                                when {
                                    !tail -> ShellIcons.chevronRight
                                    expanded -> ShellIcons.chevronUp
                                    else -> ShellIcons.chevronDown
                                }, null, tint = Palette.InkFaint, modifier = Modifier.size(14.dp),
                            )
                        }
                        if (listMode) {
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.fillMaxWidth().height(5.dp).background(Palette.Hairline, CircleShape)) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(share.toFloat().coerceIn(0f, 1f)).background(color, CircleShape))
                            }
                        }
                    }
                    if (!listMode) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Hairline))
                }
                item { footer() }
            }
        }
    }
}
