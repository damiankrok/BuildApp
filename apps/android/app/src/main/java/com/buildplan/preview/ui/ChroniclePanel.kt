package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import com.buildplan.preview.costs.Chronicle
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.progress.ConstructionTimeline
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter

private val MONTH_NAME = DateTimeFormatter.ofPattern("LLLL yyyy", PRODUCT_LOCALE)

/** How tall the panel of the chronicle is, for the camera that must keep the house over it. */
internal fun chronicleHeight(fontScale: Float) = (176f + 60f * fontScale).dp

/** A month in which the house grew is looked at longer than one that only cost something. */
internal fun chronicleStep(grew: Boolean, months: Int): Long =
    ((if (grew) 1_500L else 620L) * (18f / months.coerceAtLeast(18)).coerceAtLeast(0.4f)).toLong()

/**
 * "Jak rósł dom" (1425): the bills month by month under the house, which stands as it was by then. The bars are the way
 * through the months too: a finger drawn over them builds the house and takes it down again. It plays once by itself.
 * It tells what the dates of the bills say and nothing more, and says so.
 */
@Composable
internal fun ChroniclePanel(chronicle: Chronicle, book: CostBook, progress: ProgressViewModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val months = chronicle.months
    val last = months.lastIndex
    val reduced = LocalMotionPolicy.current.reduced
    var at by rememberSaveable(book.houseId, months.size) { mutableIntStateOf(if (reduced) last else 0) }
    var playing by rememberSaveable(book.houseId, months.size) { mutableStateOf(!reduced) }
    val month = months[at.coerceIn(0, last)]
    val said = LocalTouchSound.current
    LaunchedEffect(at, chronicle) { progress.previewPaid(month.evidence) }
    LaunchedEffect(playing, chronicle) {
        while (playing && at < last) {
            delay(chronicleStep(at == 0 || months[at].evidence != months[at - 1].evidence, months.size))
            at++
        }
        playing = false
    }
    GlassSurface(modifier, shape = RoundedCornerShape(28.dp), tint = Palette.GlassNight, depth = Depth.tile, bright = LocalSceneBright.current, reading = true) {
        Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.s, top = Space.xs, bottom = Space.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.chronicle_title), Modifier.weight(1f).semantics { heading() }, color = glassMuted(), style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = onClose) { Icon(ShellIcons.close, stringResource(R.string.chronicle_close), tint = glassInk()) }
            }
            val name = month.month.format(MONTH_NAME)
            Row(Modifier.fillMaxWidth().padding(end = Space.s), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(name, Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(MoneyText.format(month.total), color = glassInk(), maxLines = 1,
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
            }
            val work = month.work?.let { categoryLabel(it, book.customCategories).substringBefore(" (") }
            val built = progress.view?.frame?.build?.let { buildWords(it) } ?: stringResource(R.string.chronicle_whole)
            Text(
                if (month.spent.isZero) stringResource(R.string.chronicle_nothing)
                else stringResource(R.string.chronicle_month, MoneyText.format(month.spent), work.orEmpty()),
                Modifier.padding(end = Space.s), color = glassInk(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.fillMaxWidth().padding(top = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                IconButton(onClick = {
                    if (!playing && at >= last) at = 0
                    playing = !playing
                }, modifier = Modifier.size(Sizes.touch)) {
                    Box(Modifier.size(42.dp).background(glassAction(), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (playing) ShellIcons.stop else ShellIcons.play, stringResource(if (playing) R.string.chronicle_stop else R.string.chronicle_play),
                            tint = glassOnAction(), modifier = Modifier.size(Sizes.iconSmall))
                    }
                }
                MonthBars(chronicle, at, name + ", " + MoneyText.format(month.total), Modifier.weight(1f).height(64.dp).padding(end = Space.s)) {
                    playing = false
                    if (it != at) { at = it; said(Touch.SNAP) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.xs, end = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(stringResource(R.string.chronicle_built, built), Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.chronicle_dates), color = glassMuted(), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/** One bar a month, as tall as what it cost; the ones already lived through are lit. Touch and draw to go there. */
@Composable
private fun MonthBars(chronicle: Chronicle, at: Int, says: String, modifier: Modifier, onMonth: (Int) -> Unit) {
    val months = chronicle.months
    val accent = glassAction()
    val rest = glassInk().copy(alpha = 0.20f)
    val base = glassInk().copy(alpha = 0.30f)
    val chosen by rememberUpdatedState(onMonth)
    Spacer(
        modifier
            .semantics {
                contentDescription = says
                progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..months.lastIndex.toFloat(), (months.size - 2).coerceAtLeast(0))
                setProgress { to -> chosen(Math.round(to).coerceIn(0, months.lastIndex)); true }
            }
            .pointerInput(chronicle) {
                fun month(x: Float) = (x / size.width * months.size).toInt().coerceIn(0, months.lastIndex)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    chosen(month(down.position.x))
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        chosen(month(change.position.x))
                    }
                }
            }
            .drawBehind {
                val step = size.width / months.size
                val gap = minOf(4.dp.toPx(), step * 0.3f)
                val foot = 2.dp.toPx()
                val round = CornerRadius(minOf(3.dp.toPx(), (step - gap) / 2))
                for ((i, m) in months.withIndex()) {
                    val x = i * step + gap / 2
                    val full = size.height - foot
                    val tall = if (m.spent.isZero) 0f else maxOf(3.dp.toPx(), full * (m.spent.minorUnits.toDouble() / chronicle.most).toFloat())
                    // The whole strip of the month is marked too, so a month of a small bill is found again.
                    if (i == at) drawRoundRect(accent.copy(alpha = 0.18f), Offset(x - gap / 2, 0f), Size(step, size.height), round)
                    drawRoundRect(when { i == at -> accent; i < at -> accent.copy(alpha = 0.55f); else -> rest }, Offset(x, full - tall), Size(step - gap, tall), round)
                    drawRect(if (i <= at) accent else base, Offset(x, full), Size(step - gap, foot))
                }
            },
    )
}

/** The ways from the amount: what was spent, how the house grew, or — while there are no bills — how it would look. */
@Composable
internal fun ShelfWays(empty: Boolean, chronicle: Boolean, ways: ShelfWayActions?, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        if (empty) Way(stringResource(R.string.sample_show), ShellIcons.play, Modifier.weight(1f), ways?.onSample)
        else {
            Way(stringResource(R.string.stats_title), ShellIcons.statistics, Modifier.weight(1f), ways?.onStats)
            if (chronicle) Way(stringResource(R.string.chronicle_title), ShellIcons.stages, Modifier.weight(1f), ways?.onChronicle)
        }
    }
}

internal class ShelfWayActions(val onStats: () -> Unit, val onChronicle: () -> Unit, val onSample: () -> Unit)

@Composable
private fun Way(label: String, icon: ImageVector, modifier: Modifier, onClick: (() -> Unit)?) {
    Box(modifier.height(Sizes.touch).then(if (onClick == null) Modifier else Modifier.clearClick(action = onClick)), contentAlignment = Alignment.Center) {
        Row(Modifier.fillMaxWidth().height(40.dp).background(glassFill(), CircleShape).border(1.dp, glassLine(), CircleShape).padding(horizontal = Space.m),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterHorizontally)) {
            Icon(icon, null, tint = glassAccent(), modifier = Modifier.size(Sizes.iconSmall))
            Text(label, color = glassInk(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Over everything the example shows: that it is one, and the way back to the owner's own bills in one tap. */
@Composable
internal fun SampleStrip(onEnd: () -> Unit, modifier: Modifier = Modifier) {
    GlassSurface(modifier, shape = CircleShape, tint = Palette.GlassNight, depth = Depth.tile, bright = LocalSceneBright.current, reading = true) {
        Row(Modifier.heightIn(min = SAMPLE_STRIP).padding(start = Space.l, end = Space.xs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Text(stringResource(R.string.sample_strip), Modifier.weight(1f, fill = false), color = glassInk(), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.heightIn(min = SAMPLE_STRIP).clearClick(action = onEnd).padding(horizontal = Space.m), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.sample_end), color = glassAccent(), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

internal val SAMPLE_STRIP = 44.dp
