package com.buildplan.preview.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import kotlin.math.roundToLong

/**
 * The cost chrome over the house (K1): the total counter under the house pill, the "+" tile that grows into the
 * small cost menu, and the notice with "Cofnij". All matte glass on the model, one layer each.
 */

/** The plus and the camera, in the shell's own outline grammar. */
object CostIcons {
    private fun outline(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
            .build()

    val plus: ImageVector by lazy {
        outline("Plus") {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }

    /** K1.9: the day of a cost — a calendar leaf, beside "dziś" on the date chip. */
    val calendar: ImageVector by lazy {
        outline("Calendar") {
            moveTo(4.5f, 6.5f); lineTo(19.5f, 6.5f); lineTo(19.5f, 19.5f); lineTo(4.5f, 19.5f); close()
            moveTo(4.5f, 10.5f); lineTo(19.5f, 10.5f)
            moveTo(8.5f, 4f); lineTo(8.5f, 8f)
            moveTo(15.5f, 4f); lineTo(15.5f, 8f)
        }
    }

    /** K1.9: "Na zewnątrz" — a tree beside the house segment ([ShellIcons.layerAll]) of the target control. */
    val tree: ImageVector by lazy {
        outline("Tree") {
            moveTo(12f, 20.5f); lineTo(12f, 13.5f)
            moveTo(12f, 3.5f)
            curveTo(15.6f, 3.5f, 18.5f, 6.4f, 18.5f, 10f)
            curveTo(18.5f, 12.5f, 16.5f, 14.5f, 14f, 14.5f)
            lineTo(10f, 14.5f)
            curveTo(7.5f, 14.5f, 5.5f, 12.5f, 5.5f, 10f)
            curveTo(5.5f, 6.4f, 8.4f, 3.5f, 12f, 3.5f)
            close()
            moveTo(8.5f, 20.5f); lineTo(15.5f, 20.5f)
        }
    }

    /** K1.9: "Po równo" — two equal halves on one bar, the split's own picture. */
    val equalSplit: ImageVector by lazy {
        outline("EqualSplit") {
            moveTo(3.5f, 9f); lineTo(20.5f, 9f); lineTo(20.5f, 15f); lineTo(3.5f, 15f); close()
            moveTo(12f, 6.5f); lineTo(12f, 17.5f)
        }
    }

    /** K1.7: "Usuń" on the card — a bin, so the one destructive word is not told by its colour alone. */
    val trash: ImageVector by lazy {
        outline("Trash") {
            moveTo(4.5f, 7f); lineTo(19.5f, 7f)
            moveTo(9.5f, 7f); lineTo(9.5f, 4.5f); lineTo(14.5f, 4.5f); lineTo(14.5f, 7f)
            moveTo(6.5f, 7f); lineTo(7.5f, 19.5f); lineTo(16.5f, 19.5f); lineTo(17.5f, 7f)
            moveTo(10.5f, 10.5f); lineTo(10.5f, 16f)
            moveTo(13.5f, 10.5f); lineTo(13.5f, 16f)
        }
    }

    /** 1419: the same bill once more — an arrow coming round. */
    val repeat: ImageVector by lazy {
        outline("Repeat") {
            moveTo(18.5f, 8.5f); curveTo(17.2f, 6.1f, 14.8f, 4.5f, 12f, 4.5f); curveTo(7.86f, 4.5f, 4.5f, 7.86f, 4.5f, 12f)
            curveTo(4.5f, 16.14f, 7.86f, 19.5f, 12f, 19.5f); curveTo(16.14f, 19.5f, 19.5f, 16.14f, 19.5f, 12f)
            moveTo(19f, 4.2f); lineTo(18.7f, 8.8f); lineTo(14.1f, 8.4f)
        }
    }

    val camera: ImageVector by lazy {
        outline("Camera") {
            moveTo(3.5f, 8f); lineTo(7.5f, 8f); lineTo(9f, 5.5f); lineTo(15f, 5.5f); lineTo(16.5f, 8f); lineTo(20.5f, 8f); lineTo(20.5f, 19f); lineTo(3.5f, 19f); close()
            moveTo(15.5f, 13f); curveTo(15.5f, 14.93f, 13.93f, 16.5f, 12f, 16.5f); curveTo(10.07f, 16.5f, 8.5f, 14.93f, 8.5f, 13f); curveTo(8.5f, 11.07f, 10.07f, 9.5f, 12f, 9.5f); curveTo(13.93f, 9.5f, 15.5f, 11.07f, 15.5f, 13f); close()
        }
    }
}

/** Shared count-up. A new total retargets from the actual displayed amount. */
@Composable
internal fun animatedSpend(total: Money): String {
    val motion = LocalMotionPolicy.current
    val target = total.minorUnits
    var shown by remember { mutableLongStateOf(target) }
    val from = remember { mutableLongStateOf(target) }
    val progress = remember { Animatable(1f) }
    val latest by rememberUpdatedState(target)
    LaunchedEffect(target, motion.reduced) {
        if (motion.reduced || shown == target) {
            shown = target
            return@LaunchedEffect
        }
        from.longValue = shown
        progress.snapTo(0f)
        progress.animateTo(1f, tween(COUNT_MS, easing = MotionPolicy.EmphasizedDecelerate)) {
            val change = latest - from.longValue
            val step = (change.toDouble() * value).roundToLong().coerceIn(minOf(change, 0L), maxOf(change, 0L))
            shown = from.longValue + step
        }
        shown = latest
    }
    return remember(shown, total.currency) { MoneyText.format(Money(shown, total.currency)) }
}

/**
 * "Wydano 128 450 zł": what has been spent on this house, always in view while the costs are kept. A change counts
 * up (or down) to the new total; with animations off it is a cut. The figure read out is always the exact total.
 */
@Composable
fun CostCounterPill(total: Money, onOpen: () -> Unit, modifier: Modifier = Modifier, unavailable: Boolean = false) {
    val number = animatedSpend(total)
    val text = if (unavailable) stringResource(R.string.costs_unavailable) else stringResource(R.string.costs_counter, number)
    val exact = if (unavailable) text else stringResource(R.string.costs_counter, MoneyText.format(total))
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum")
    val fullWidth = remember(exact, style, measurer) { measurer.measure(exact, style, maxLines = 1).size.width }
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(Radius.pill), bright = true) {
        Row(
            Modifier
                .heightIn(min = Sizes.touch)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.costs_counter_open), onClick = onOpen)
                // The running figure is not read mid-count: TalkBack hears the total it is counting to, as the state.
                .semantics(mergeDescendants = true) { stateDescription = exact }
                .padding(start = Space.m, end = Space.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Icon(ShellIcons.receipt, contentDescription = null, tint = glassInk(), modifier = Modifier.size(Sizes.iconSmall))
            // Tabular figures (K1.7): the count-up does not jitter the pill's width digit by digit.
            androidx.compose.foundation.layout.BoxWithConstraints {
                val short = !unavailable && fullWidth > constraints.maxWidth
                Text(if (short) number else text, style = if (short) Measure.inline else style, color = glassInk(),
                    maxLines = if (short) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
            }
        }
    }
}

/** The "+" tile at rest: the glass's own words while it is the tile. */
@Composable
fun CostFabTile(onOpen: () -> Unit) {
    val label = stringResource(R.string.costs_fab_open)
    Box(
        Modifier
            .fillMaxSize()
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(CostIcons.plus, contentDescription = null, tint = glassInk(), modifier = Modifier.size(Sizes.icon))
    }
}

/** The small menu the "+" grows into: add a cost; receipt scanning named, disabled, and said to come later. */
@Composable
fun CostMenu(onAdd: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onAdd)
                .padding(start = Space.l, end = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Icon(CostIcons.plus, contentDescription = null, tint = glassAccent(), modifier = Modifier.size(Sizes.icon))
            Text(stringResource(R.string.costs_menu_add), style = MaterialTheme.typography.bodyLarge, color = glassInk(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val close = stringResource(R.string.costs_fab_close)
            Box(
                Modifier
                    .size(Sizes.touch)
                    .clickable(role = Role.Button, onClick = onClose)
                    .semantics { contentDescription = close },
                contentAlignment = Alignment.Center,
            ) {
                Icon(ShellIcons.close, contentDescription = null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
            }
        }
        val soon = stringResource(R.string.costs_menu_scan_soon)
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                // Disabled, and said why in words: not a button that does nothing.
                .semantics(mergeDescendants = true) { stateDescription = soon }
                .padding(start = Space.l, end = Space.l, top = Space.xs, bottom = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Icon(CostIcons.camera, contentDescription = null, tint = glassMuted().copy(alpha = 0.75f), modifier = Modifier.size(Sizes.icon))
            // Two lines at most, broken between words (at font scale 1.3 one line cut "paragon" short).
            Text(stringResource(R.string.costs_menu_scan), style = MaterialTheme.typography.bodyLarge, color = glassMuted().copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            // K1.6: one short word in a badge instead of a second line of small print.
            Text(
                soon,
                style = MaterialTheme.typography.labelSmall,
                color = glassMuted(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .border(1.dp, Palette.Hairline, RoundedCornerShape(Radius.pill))
                    .padding(horizontal = Space.s, vertical = Space.xxs)
                    .clearAndSetSemantics { },
            )
        }
    }
}

/**
 * The notice after a save, an edit or a delete, with "Cofnij"; it leaves by itself. Chrome over chrome, so opaque.
 */
@Composable
fun CostNoticeBar(notice: CostNotice, onAction: () -> Unit, onGone: () -> Unit, modifier: Modifier = Modifier) {
    // K1.5: the time the system asks for a notice with an action (longer with TalkBack or a user's own setting),
    // never less than our own; read once per notice, so a recomposition does not restart the count.
    val accessibility = androidx.compose.ui.platform.LocalAccessibilityManager.current
    val gone by rememberUpdatedState(onGone)
    val said = LocalTouchSound.current
    LaunchedEffect(notice) {
        if (notice !is CostNotice.Deleted) said(if (notice is CostNotice.SaveFailed) Touch.REFUSED else Touch.SAVED)
        if (notice is CostNotice.SaveFailed) return@LaunchedEffect
        val ms = accessibility?.calculateRecommendedTimeoutMillis(NOTICE_MS, containsIcons = false, containsText = true, containsControls = true) ?: NOTICE_MS
        kotlinx.coroutines.delay(maxOf(NOTICE_MS, ms))
        gone()
    }
    val text = when (notice) {
        is CostNotice.Added -> stringResource(R.string.costs_saved, notice.cost.name)
        is CostNotice.Updated -> stringResource(R.string.costs_updated, notice.cost.name)
        is CostNotice.Deleted -> stringResource(R.string.costs_deleted, notice.cost.name)
        is CostNotice.SaveFailed -> stringResource(R.string.costs_save_failed)
    }
    // Fully opaque: over the cost list a row's words showed through the 95 % glass.
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(Radius.tile), tint = Palette.GlassOpaque.copy(alpha = 1f), depth = Depth.panel, liquid = false) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(start = Space.l, end = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.Ink, maxLines = if (notice is CostNotice.SaveFailed) 5 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = { if (notice !is CostNotice.SaveFailed) said(Touch.UNDO); onAction() }, modifier = Modifier.heightIn(min = Sizes.touch)) {
                Text(stringResource(if (notice is CostNotice.SaveFailed) R.string.costs_retry else R.string.costs_undo),
                    color = Palette.Accent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** How long the counter counts to a new total. */
private const val COUNT_MS = 650

/**
 * How long a notice stays before it leaves by itself (at least; longer when the system asks). K1.5: 5 s was short for
 * a notice whose one action undoes a delete — a tap that arrives as it leaves lands on the list row beneath it (seen
 * on the emulator, where one input takes about 6 s). 8 s, under Compose's own 10 s for a snackbar with an action.
 */
private const val NOTICE_MS = 8_000L
