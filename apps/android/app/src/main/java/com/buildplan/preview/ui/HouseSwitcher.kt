package com.buildplan.preview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.scene.SceneEntry
import com.buildplan.preview.ui.brand.BrandMarkPose
import com.buildplan.preview.ui.brand.drawBrandMark
import kotlin.math.roundToInt

/*
 * H1 (OWNER: "in the top-left corner, by the house name, the app's logo, and then the glass list of houses slides
 * out"). The house pill carries the logo; a tap grows the same piece of glass downward into the list of houses —
 * the house menu over an open house — with the way to add one by its link inline, and this house's other matters
 * at the list's foot. One glass, the dock's morph (MorphSurface) on its hanging path; modal to the end.
 */

/** Cache the transparent, tightly cropped brand vector at the actual display size. */
@Composable
internal fun AppLogo(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clearAndSetSemantics { }
            .drawWithCache {
                val w = size.width.roundToInt().coerceAtLeast(1)
                val h = size.height.roundToInt().coerceAtLeast(1)
                val image = ImageBitmap(w, h)
                CanvasDrawScope().draw(this, layoutDirection, Canvas(image), size) {
                    inset(size.minDimension * LOGO_PAD) { drawBrandMark(BrandMarkPose(), LOGO_ART_BOX, Offset.Zero) }
                }
                onDrawBehind { drawImage(image) }
            },
    )
}

/**
 * Where the house list hangs open, by arithmetic: from the pill's own top-left corner, as wide as the space allows up
 * to [maxWidth] (never narrower than the pill), down to [footClear] above the foot of the space (the dock's row stays
 * in view, so the list never covers the whole screen) and never past the keyboard. Pure, so the rule is a unit test.
 */
internal object SwitcherLayout {
    /**
     * [pill]: the pill in the host's pixels. [spaceRight] / [spaceBottom]: the edges of the space the chrome may use
     * (inside the system bars and the margin). [keyboardTop]: the keyboard's top edge in the same pixels, null when it
     * is down. [maxHeight]: the tallest the list may be on a tall window.
     */
    fun frame(
        pill: Rect,
        spaceRight: Float,
        spaceBottom: Float,
        maxWidth: Float,
        maxHeight: Float,
        footClear: Float,
        gap: Float,
        keyboardTop: Float?,
    ): PanelFrame {
        val width = minOf(spaceRight - pill.left, maxWidth).coerceAtLeast(pill.width)
        var bottom = spaceBottom - footClear
        if (keyboardTop != null) bottom = minOf(bottom, keyboardTop - gap)
        bottom = minOf(bottom, pill.top + maxHeight)
        // A window too short for a list still gets the pill's own glass, never a negative one.
        bottom = maxOf(bottom, pill.bottom)
        return PanelFrame(x = pill.left, bottom = bottom, width = width, maxHeight = bottom - pill.top, hangs = true)
    }
}

/**
 * The shade under the open list: light, so the house stays in view, but it takes every gesture, and a tap on it
 * closes the list. Drawn by the list's own progress; it answers the finger only while the list is asked for.
 */
@Composable
internal fun SwitcherShade(morph: Animatable<Float, *>, asked: Boolean, onClose: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Palette.Scrim, alpha = SWITCHER_SHADE_ALPHA * morph.value.coerceIn(0f, 1f)) }
            .then(
                if (!asked) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false).consume()
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                            onClose()
                        }
                    }
                },
            )
            .clearAndSetSemantics { },
    )
    // Back closes the list before anything under it (a selection, a panel): composed only while it is asked for,
    // so its handler is the newest and answers first.
    if (asked) BackHandler(onBack = onClose)
}

/**
 * The glass list of houses (H1), the house pill grown open. Its head stands where the pill stood (the logo in the
 * same place, the name of the list, the way to fold it back up) and outside the scroll; then the houses, this
 * house's matters and the developer gallery, scrolling and faded at the cut; then, outside the scroll at the foot,
 * adding a house by its link.
 */
@Composable
internal fun HouseSwitcherPanel(
    preview: PreviewViewModel,
    analyzer: AnalyzerViewModel,
    costsSummary: String?,
    onPick: (SceneEntry) -> Unit,
    onOpenSheet: (Sheet) -> Unit,
    onOpenTask: () -> Unit,
    onClose: () -> Unit,
) {
    val title = stringResource(R.string.house_saved_heading)
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Sizes.touch).padding(start = LOGO_INSET, end = Space.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppLogo(Modifier.size(LOGO_SIZE))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = Palette.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = Space.s).semantics { heading() },
            )
            val close = stringResource(R.string.switcher_close)
            IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = close }) {
                // The pill's chevron turned over: the list folds back up into it.
                Icon(ShellIcons.chevronUp, contentDescription = null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Hairline))
        val scroll = rememberScrollState()
        Column(
            Modifier
                .weight(1f, fill = false)
                .fadeContentBelowFold(scroll, alsoAbove = true)
                .verticalScroll(scroll),
        ) {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpenSheet(Sheet.TOOLS) }
                    .heightIn(min = Sizes.touch).padding(horizontal = Space.m, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Icon(ShellIcons.look, null, tint = Palette.Ink, modifier = Modifier.size(Sizes.icon))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tools_look), color = Palette.Ink, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(preview.viewer.presentation.labelRes()), color = Palette.InkMutedOnGlass,
                        style = MaterialTheme.typography.bodyMedium)
                }
                Icon(ShellIcons.chevronRight, null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Hairline))
            HouseRows(preview, analyzer, onPick)
            GalleryRow(preview, onOpenSheet)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Hairline))
        LinkEntry(analyzer, onOpenTask)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Hairline))
        ThisHouseStrip(onOpenSheet, costsSummary)
    }
}

/**
 * This house's other matters at the list's foot, outside the scroll, as one strip of equal tiles — a mark over a
 * short name (and the costs' total) — so the houses keep the panel's height: its stages, its source, its costs.
 */
@Composable
private fun ThisHouseStrip(onOpenSheet: (Sheet) -> Unit, costsSummary: String?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.s).padding(bottom = Space.xs)) {
        Text(
            stringResource(R.string.menu_this_house),
            style = MaterialTheme.typography.labelMedium,
            color = Palette.InkMuted,
            modifier = Modifier.padding(start = Space.s, top = Space.s).semantics { heading() },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xxs)) {
            StripTile(ShellIcons.stages, stringResource(R.string.switcher_stages), null, Modifier.weight(1f)) { onOpenSheet(Sheet.STAGES) }
            StripTile(ShellIcons.page, stringResource(R.string.switcher_source), null, Modifier.weight(1f)) { onOpenSheet(Sheet.SOURCE) }
            // K1: the costs with their total — absent where costs are not kept.
            if (costsSummary != null) {
                StripTile(ShellIcons.receipt, stringResource(R.string.menu_costs), costsSummary, Modifier.weight(1f)) { onOpenSheet(Sheet.COSTS) }
            }
        }
    }
}

@Composable
private fun StripTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, supporting: String?, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .heightIn(min = STRIP_TILE_HEIGHT)
            .clip(RoundedCornerShape(Radius.control))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.xs, vertical = Space.s),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.xxs, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = Palette.Ink, modifier = Modifier.size(Sizes.icon))
        Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (supporting != null) {
            Text(supporting, style = MaterialTheme.typography.labelSmall, color = Palette.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Adding a house by its link, inline: the same link, paste, check and start as the analysis task
 * ([AnalyzerViewModel.onLinkChange], [AnalyzerViewModel.pasteLink], [AnalyzerViewModel.analyze] — one validation,
 * the single-https-link rule and the link taken out of copied text with its title). Where no analyzer is set up the
 * action opens the task, which says why. A run in progress or failed is said under it, with the way to the task;
 * the task's settings and details are one quiet action away ("Więcej").
 */
@Composable
private fun LinkEntry(analyzer: AnalyzerViewModel, onOpenTask: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    // Starting the analysis puts the keyboard away: what follows is progress to watch, not text to type.
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val start = {
        if (!analyzer.isConfigured) {
            onOpenTask()
        } else {
            focus.clearFocus()
            keyboard?.hide()
            analyzer.analyze()
        }
    }
    val busy = analyzer.runtimeBusy
    Column(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.l, bottom = Space.m)) {
        Text(
            stringResource(R.string.house_add_action),
            style = MaterialTheme.typography.labelMedium,
            color = Palette.InkMuted,
            modifier = Modifier.padding(top = Space.m, bottom = Space.xxs).semantics { heading() },
        )
        OutlinedTextField(
            value = analyzer.link,
            onValueChange = analyzer::onLinkChange,
            label = { Text(stringResource(R.string.analyzer_link), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            placeholder = { Text(stringResource(R.string.switcher_link_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = {
                TextButton(
                    onClick = { analyzer.pasteLink(clipboard.getText()?.text) },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = Sizes.touch),
                ) { Text(stringResource(R.string.analyzer_paste), color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
            singleLine = true,
            enabled = !busy,
            isError = analyzer.linkProblem != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { start() }),
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth().padding(top = Space.xxs),
        )
        analyzer.linkProblem?.let { problem ->
            Row(
                Modifier.fillMaxWidth().padding(top = Space.xs).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Icon(ShellIcons.caution, contentDescription = null, tint = Palette.Error, modifier = Modifier.size(Sizes.iconSmall))
                Text(problem, style = MaterialTheme.typography.bodySmall, color = Palette.Error, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            val moreLabel = stringResource(R.string.switcher_more_label)
            Row(
                Modifier
                    .heightIn(min = Sizes.touch)
                    .clickable(role = Role.Button, onClickLabel = moreLabel, onClick = onOpenTask)
                    .semantics(mergeDescendants = true) { contentDescription = moreLabel }
                    .padding(end = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xxs),
            ) {
                Text(stringResource(R.string.switcher_more), style = MaterialTheme.typography.labelLarge, color = Palette.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(ShellIcons.chevronRight, contentDescription = null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
            }
            Box(Modifier.weight(1f))
            InkButton(
                stringResource(R.string.switcher_analyze),
                onClick = start,
                enabled = !busy && analyzer.link.isNotBlank(),
                icon = ShellIcons.link,
                disabledContainer = Color.Transparent,
                disabledBorder = Palette.Hairline,
            )
        }
        AnalysisLine(analyzer, onOpenTask)
    }
}

/** A tile of the "this house" strip: a mark over a name (and a figure). */
private val STRIP_TILE_HEIGHT: Dp = 64.dp

/** The logo's side in the pill and in the list's head. */
internal val LOGO_SIZE: Dp = 42.dp

/** From the pill's start edge to the logo: the same inset above and below it in a 48 dp pill. */
internal val LOGO_INSET: Dp = 5.dp

/** The widest the house list may be. */
internal val SWITCHER_MAX_WIDTH: Dp = 420.dp

/** The tallest the house list may be, on a tall window. */
internal val SWITCHER_MAX_HEIGHT: Dp = 640.dp

/** The shade under the open list: the house stays in view. */
private const val SWITCHER_SHADE_ALPHA = 0.32f

/** The logo tile: its corner and the margin round the mark, as shares of its side. */
private const val LOGO_PAD = 0.025f

/** The mark's own box in the art's coordinates: the roof's ends and ridge, the chimney, the shadow under the house. */
private val LOGO_ART_BOX = floatArrayOf(212f, 228f, 1034f, 958f)

/** The launcher's night blue, top to bottom, and the tile's lit edge. */
