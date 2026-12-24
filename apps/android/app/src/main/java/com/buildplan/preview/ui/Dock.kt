package com.buildplan.preview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.paneTitle
import com.buildplan.preview.presentation.SiteMotion
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.ProgressAvailability

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.progress.ProgressView
import com.buildplan.preview.scene.VisibilityMode
import kotlin.math.roundToInt

/** Public choices. The ground view also takes off roofs owned by the lowest storey. */
internal enum class HouseView(val mode: VisibilityMode, val label: Int) {
    WHOLE(VisibilityMode.ALL, R.string.view_whole),
    OPEN(VisibilityMode.ROOF_OFF, R.string.layer_roof_off),
    GROUND(VisibilityMode.CUTAWAY, R.string.storey_ground),
}

/**
 * Where a panel stands open, in the workspace's own pixels: its start edge,
 * its bottom edge, its width and the tallest it may grow. Its height is its
 * content's, up to [maxHeight].
 *
 * The frame is the box the panel may fill, [x] … [x] + [width] by [top] …
 * [bottom]. A dock panel stands on its foot ([bottom]) and grows upward; a
 * panel that [hangs] (H1: the house list out of the house pill) hangs from
 * [top] and grows downward.
 */
@Immutable
data class PanelFrame(val x: Float, val bottom: Float, val width: Float, val maxHeight: Float, val hangs: Boolean = false) {
    /** The highest the panel may reach; where a hanging panel's top edge stands. */
    val top: Float get() = bottom - maxHeight
}

/**
 * The dock and where its panels stand open, by arithmetic (round D): a function of the window alone. No label,
 * no open panel, no selection, no keyboard is an input, so nothing a tile shows or a panel does can move a slot,
 * a frame or anything laid out by them. Pure, so the rule is a unit test.
 */
@Immutable
data class DockLayout(
    val layersSlot: Rect,
    val stagesSlot: Rect,
    val layersFrame: PanelFrame,
    val stagesFrame: PanelFrame,
) {
    /** The dock's row: its left edge, width and top. */
    val left: Float get() = layersSlot.left
    val width: Float get() = stagesSlot.right - layersSlot.left
    val top: Float get() = layersSlot.top

    companion object {
        /** The Widok tile's share of the row; the Etapy tile takes the rest (both say two lines). */
        const val LAYERS_SHARE = 0.5f

        /**
         * [containerW] × [containerH]: the space inside the safe insets and the outer margin. [sidePanel]: a phone
         * on its side (the dock and its panels stand in one column at the start, the house beside it). [dockMaxW]:
         * the width a readable column allows. [headerBottom]: the foot of the header row, which an open panel never
         * covers.
         */
        fun of(
            containerW: Float,
            containerH: Float,
            sidePanel: Boolean,
            gap: Float,
            tileH: Float,
            headerBottom: Float,
            dockMaxW: Float,
        ): DockLayout {
            val dockW = minOf(containerW, dockMaxW)
            val dockLeft = if (sidePanel) 0f else ((containerW - dockW) / 2f).coerceAtLeast(0f)
            val dockTop = containerH - tileH
            val layersW = Math.round((dockW - gap) * LAYERS_SHARE).toFloat()
            val layersSlot = Rect(dockLeft, dockTop, dockLeft + layersW, containerH)
            val stagesSlot = Rect(dockLeft + layersW + gap, dockTop, dockLeft + dockW, containerH)
            val bottom = dockTop - gap
            // Never below one tile: a very short window still gets a glass that is at least the tile it grew from.
            val room = (bottom - headerBottom - gap).coerceAtLeast(tileH)
            // Both panels stand in the dock's own column, as wide as the row they grew out of: upright (also on a
            // tablet) under the house, on its side the whole height of the column beside the house (round D), so an
            // open panel never covers what it changes.
            val frame = if (sidePanel) {
                PanelFrame(dockLeft, bottom, dockW, room)
            } else {
                PanelFrame(dockLeft, bottom, dockW, minOf(room, (containerH * PANEL_MAX_SHARE).coerceAtLeast(tileH)))
            }
            return DockLayout(layersSlot, stagesSlot, frame, frame)
        }
    }
}

/*
 * The morph's path (round D). Two stages, so the glass never crosses the other tile:
 *  LIFT  (p 0 … LIFT_END): the tile rises straight up in its own column, its size unchanged, until its foot
 *        stands above the dock;
 *  GROW  (p GROW_FROM … 1): with its foot fixed above the dock, it widens and grows upward into the panel.
 * The two overlap a little (GROW_FROM < LIFT_END) so the motion is one gesture, not two; by GROW_FROM the foot is
 * already clear of the dock's top edge. The tile's words are gone during the lift; the panel's arrive only once
 * the glass is nearly the panel, pinned where they will stand and revealed by the growing edges — never sliding,
 * never readable while cut.
 */
internal const val LIFT_END = 0.45f
internal const val GROW_FROM = 0.38f
internal const val TILE_GONE_AT = 0.2f

internal fun smoothstep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** How far the glass has risen out of its slot, 0 … 1. */
internal fun liftOf(p: Float): Float = smoothstep(p / LIFT_END)

/** How far the glass has grown from the tile into the panel, 0 … 1: corner, tint and depth follow this. */
internal fun growOf(p: Float): Float = smoothstep((p - GROW_FROM) / (1f - GROW_FROM))

/**
 * The growth on either path: a dock panel lifts first and grows after; a hanging panel (the house pill's list) has
 * nothing to clear — the pill already stands where the list hangs — so it grows from the first frame.
 */
internal fun growOf(p: Float, hangs: Boolean): Float = if (hangs) smoothstep(p) else growOf(p)

/** The tile's words, by progress: there at rest, gone early in the lift. */
internal fun tileAlpha(p: Float): Float = (1f - p / TILE_GONE_AT).coerceIn(0f, 1f)

/** The panel's content, by progress: only once the glass is nearly the panel. */
internal fun panelAlpha(p: Float, hangs: Boolean = false): Float =
    smoothstep((growOf(p, hangs) - PANEL_FROM_GROWTH) / (1f - PANEL_FROM_GROWTH))

/**
 * The panel's words arrive only once the glass has grown this much (round D): by then it already holds them, so
 * they are never seen cut by a growing edge — and a closing panel's words leave in its very first frames.
 */
internal const val PANEL_FROM_GROWTH = 0.93f

internal fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * The rectangle the morphing glass occupies at progress [p], in the workspace's pixels, given the tile it
 * starts from, the panel's frame and the panel's own height: first it rises in its own column (LIFT), then it
 * grows from there into the panel with its foot fixed (GROW). See [LIFT_END].
 */
internal fun morphRect(tile: Rect, frame: PanelFrame, panelHeight: Float, p: Float): Rect {
    if (frame.hangs) {
        // H1: the pill's own top edge is where the list hangs from; it widens and drops in one movement.
        val grow = growOf(p, hangs = true)
        val top = lerp(tile.top, frame.top, grow)
        val height = lerp(tile.height, panelHeight.coerceAtMost(frame.maxHeight), grow)
        val left = lerp(tile.left, frame.x, grow)
        val width = lerp(tile.width, frame.width, grow)
        return Rect(left, top, left + width, top + height)
    }
    val lift = liftOf(p)
    val grow = growOf(p)
    val bottom = lerp(tile.bottom, frame.bottom, lift)
    val height = lerp(tile.height, panelHeight.coerceAtMost(frame.maxHeight), grow)
    val left = lerp(tile.left, frame.x, grow)
    val width = lerp(tile.width, frame.width, grow)
    return Rect(left, bottom - height, left + width, bottom)
}

/**
 * One piece of glass that is a dock tile at progress 0 and its panel at 1.
 *
 * There is never a second surface: the tile IS this glass at rest, and opening
 * grows the same glass — position, size, corner radius, tint, depth — into the
 * panel along the two-stage path of [morphRect], so it never passes over the
 * other tile. The progress is read only in layout and draw, so a frame of the
 * morph re-lays out one node and recomposes nothing. The rectangles come from
 * the window's size alone (the dock is laid out by arithmetic, not measured),
 * so a window that turns mid-morph moves the glass with it, and nothing a tile
 * or a panel shows can move anything else. The glass is solid to the finger
 * over exactly its current rectangle, and nothing outside it is.
 */
@Composable
fun MorphSurface(
    progress: () -> Float,
    /** The tile's slot in the dock. */
    tile: Rect,
    frame: PanelFrame,
    /** The tile's words are composed (false only while the panel stands fully open). */
    tileShown: Boolean,
    /** The panel's content is composed (only while the glass is opening, open or closing). */
    panelShown: Boolean,
    tileContent: @Composable () -> Unit,
    panelContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    /** The resting glass's opacity (the chrome steps back while a finger turns the model); an open panel stays. */
    restAlpha: () -> Float = { 1f },
    /** K1.6: where the glass stands in the root, with its progress, each time it is placed (the cost card grows on from it). */
    onGlass: ((Rect, Float) -> Unit)? = null,
    /** K1.8: the workspace's liquid glass ([LiquidGlass]) — every tile and the panel it grows into, and the "+" menu. */
    liquid: Boolean = true,
    brightTile: Boolean = false,
    brightPanel: Boolean = false,
    /** The resting glass's corner (H1: the house pill is a pill, the dock's tiles are tiles), at most half its height. */
    tileCorner: androidx.compose.ui.unit.Dp = Radius.tile,
) {
    if (tile.isEmpty) return
    val hangs = frame.hangs
    val glassSeen by rememberUpdatedState(onGlass)
    val density = LocalDensity.current
    val read by rememberUpdatedState(progress)
    val rest by rememberUpdatedState(restAlpha)
    val shape = remember(density, tileCorner, tile.height, hangs) {
        val from = minOf(with(density) { tileCorner.toPx() }, tile.height / 2f)
        MorphShape(from = from, to = with(density) { Radius.panel.toPx() }) { growOf(read(), hangs) }
    }
    val tileW = tile.width.roundToInt()
    val tileH = tile.height.roundToInt()
    val panelW = frame.width.roundToInt()
    val panelMax = frame.maxHeight.roundToInt().coerceAtLeast(tileH)
    val rise = with(density) { PANEL_LIFT.toPx() }
    // Measured once per layout and shared with the placement below, so the content is pinned where it will stand.
    val geometry = remember { MorphGeometry() }
    val glass = rememberLiquidGlass(liquid)
    Layout(
        contents = listOf(
            {
                if (tileShown) {
                    Box(Modifier.graphicsLayer { alpha = tileAlpha(read()) }) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalBrightGlass provides brightTile) { LensControls { tileContent() } }
                    }
                }
            },
            {
                if (panelShown) {
                    // Live only once it stands open: a half-faded panel takes no tap and is not read out (round D).
                    val live by remember { derivedStateOf { read() >= PANEL_LIVE_AT } }
                    Box(
                        Modifier
                            .graphicsLayer {
                                val a = panelAlpha(read(), hangs)
                                alpha = a
                                // Fade the drawing, not an offscreen copy cut at the content's edge.
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                // A hanging list settles downward into place, a rising panel upward.
                                translationY = (1f - a) * if (hangs) -rise else rise
                            }
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (read() < PANEL_LIVE_AT) event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                            .then(if (live) Modifier else Modifier.clearAndSetSemantics {}),
                    ) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalBrightGlass provides brightPanel) { LensControls { panelContent() } }
                    }
                }
            },
        ),
        modifier = modifier
            // Placed in the workspace's own coordinates: this node fills it, the glass after it is only the rectangle.
            .layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints())
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(geometry.left, geometry.top)
                }
            }
            .onGloballyPositioned {
                glassSeen?.invoke(it.boundsInRoot(), read())
            }
            .placeLiquid(glass)
            // On the glass-sized node: the resting tile recedes with the header, continuously with the morph.
            .graphicsLayer {
                alpha = lerp(rest(), 1f, growOf(read(), hangs))
                // Fade the drawing, not an offscreen copy clipped to the glass: the depth outside its edge stays.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .touchLens()
            .solidToFinger()
            .matteGlass(
                shape,
                tint = {
                    lerp(
                        if (brightTile) Palette.GlassLight else Palette.GlassNight,
                        if (brightPanel) Palette.GlassReading else Palette.GlassNight,
                        growOf(read(), hangs),
                    )
                },
                depth = { lerp(Depth.tile.value, Depth.panel.value, growOf(read(), hangs)).dp },
                liquid = glass,
                clearFinish = { brightPanel || (brightTile && growOf(read(), hangs) < 0.5f) },
            ),
    ) { (tileMeasurables, panelMeasurables), _ ->
        val p = read()
        val panel = panelMeasurables.firstOrNull()?.measure(Constraints(minWidth = panelW, maxWidth = panelW, maxHeight = panelMax))
        val words = tileMeasurables.firstOrNull()?.measure(Constraints.fixed(tileW, tileH))
        val panelH = (panel?.height ?: tileH).toFloat().coerceAtMost(frame.maxHeight)
        val rect = morphRect(tile, frame, panelH, p)
        // Integer edges first, sizes from them: the rim never shimmers by a pixel of independent rounding.
        val l = rect.left.roundToInt()
        val r = rect.right.roundToInt().coerceAtLeast(l + 1)
        val t = rect.top.roundToInt()
        val b = rect.bottom.roundToInt().coerceAtLeast(t + 1)
        geometry.left = l
        geometry.top = t
        layout(r - l, b - t) {
            // The tile's words stay at the tile's place in the glass's column; the panel's are pinned to where the
            // open panel stands, so the growing edges reveal them instead of carrying them.
            if (hangs) {
                words?.place(tile.left.roundToInt() - l, rect.top.roundToInt() - t)
                panel?.place(frame.x.roundToInt() - l, frame.top.roundToInt() - t)
            } else {
                words?.place(tile.left.roundToInt() - l, (rect.bottom - tileH).roundToInt() - t)
                panel?.place(frame.x.roundToInt() - l, (frame.bottom - panelH).roundToInt() - t)
            }
        }
    }
}

/** The glass's top-left corner, from the inner measurement to the outer placement of the same layout pass. */
private class MorphGeometry {
    var left = 0
    var top = 0
}

/** How far the panel's content rises into place as it fades in. */
private val PANEL_LIFT = 6.dp

/** The tile's "opens upward" mark beside its caption. */
private val CHEVRON_SIZE = 14.dp

/** From this much open the panel's content answers the finger and TalkBack. */
private const val PANEL_LIVE_AT = 0.95f

/** A rounded rectangle whose corner follows the morph: the tile's radius at rest, the panel's when open. */
internal class MorphShape(private val from: Float, private val to: Float, private val progress: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = lerp(from, to, progress()).coerceAtMost(minOf(size.width, size.height) / 2f)
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
    }
}

// ---------------------------------------------------------------------------
// The tiles
// ---------------------------------------------------------------------------

/** The mark of each layer, one family: a sectioned house, what is shown drawn solid, what is hidden faint. */
internal fun VisibilityMode.mark(): ImageVector = when (this) {
    VisibilityMode.ALL -> ShellIcons.layerAll
    VisibilityMode.ROOF_OFF -> ShellIcons.layerRoofOff
    VisibilityMode.GROUND_ONLY, VisibilityMode.CUTAWAY -> ShellIcons.layerGround
    VisibilityMode.UPPER_ONLY -> ShellIcons.layerUpper
}

/** A panel's head, outside its scroll: the mark, what it is, and the one way to close it. */
@Composable
internal fun PanelTop(icon: ImageVector, title: String, onClose: () -> Unit, supporting: String? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Space.l, end = Space.xs, top = Space.xs)
            .semantics { paneTitle = title },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = glassInk(), modifier = Modifier.size(Sizes.icon))
        Column(Modifier.weight(1f).padding(start = Space.m, top = Space.xs, bottom = Space.xs)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = glassInk(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodySmall, color = glassMuted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val close = stringResource(R.string.pane_close)
        IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = close }) {
            Icon(ShellIcons.close, contentDescription = null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
        }
    }
}

internal fun areaValue(m2: Double): String = String.format(java.util.Locale.ROOT, "%.1f", m2).replace('.', ',')

/**
 * The stages in the shelf's own glass (1417): the axis unfolds out of the look it was pulled up from. Only the
 * explicit list action opens the editor, in the same glass grown taller.
 */
@Composable
internal fun StageStrip(
    progress: ProgressViewModel,
    onClose: () -> Unit,
    active: Boolean,
    unfold: () -> Float,
    origin: Float,
    modifier: Modifier = Modifier,
) {
    val view = progress.view
    var listOpen by rememberSaveable { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    BackHandler(enabled = listOpen && active) { listOpen = false }
    val pane = stringResource(R.string.stages_panel_title)
    if (view == null) {
        PanelTop(ShellIcons.stages, stringResource(R.string.house_loading), onClose)
        return
    }
    val names = stopNames(view.stages)
    val returnLabel = stringResource(if (view.summary.unset && view.nowBuild == null) R.string.timeline_return_design else R.string.timeline_return_now)
    // The film left half way leaves no stage behind; one the owner has chosen stays when the panel folds.
    val filming by rememberUpdatedState(playing)
    DisposableEffect(progress) { onDispose { if (filming) progress.returnToNow() } }
    LaunchedEffect(playing, active) {
        if (!active || !playing) {
            if (playing) progress.returnToNow()
            playing = false
            return@LaunchedEffect
        }
        val last = view.nowStop ?: names.lastIndex
        val session = progress.session
        for (stop in 0..last) {
            val key = view.stages.getOrNull(stop)?.stageKey
            if (key != null && session?.projection?.hasGeometry(key) == false) continue
            progress.previewStop(stop)
            // The pit, the footings and the foundation walls are all this one stop.
            kotlinx.coroutines.delay(PLAYBACK_STEP_MS + if (key == ConstructionStageKey.FOUNDATIONS) SiteMotion.LEAD_MS else 0L)
        }
        progress.returnToNow()
        playing = false
    }
    val selected = view.previewStop ?: view.nowStop ?: names.lastIndex
    val build = view.nowBuild?.takeIf { view.previewStop == null }
    val current = build?.takeIf { view.summary.unset }?.let { buildWords(it).replaceFirstChar(Char::titlecase) } ?: names.getOrNull(selected) ?: names.last()
    val listLabel = if (view.summary.unset && view.summary.availability == ProgressAvailability.EDITABLE)
        stringResource(R.string.stages_set_where) else stringResource(R.string.stages_list_open, view.stages.size)
    val preview = view.previewStop != null
    val status = when {
        preview -> stringResource(R.string.stages_scrub_preview)
        build != null -> buildLine(build)
        view.summary.unset -> listLabel
        else -> stringResource(R.string.stages_weighted, view.summary.percentText.orEmpty())
    }
    val state = when {
        preview -> stringResource(R.string.timeline_preview_of, current)
        view.summary.unset -> current
        else -> nowWords(view)
    }
    val motion = LocalMotionPolicy.current
    AnimatedContent(listOpen, modifier, transitionSpec = { pageChange(motion, 0) }, label = "stagesList") { list ->
        if (list) Column(Modifier.fillMaxWidth().semantics { paneTitle = pane }) {
            PanelTop(ShellIcons.stages, pane, { listOpen = false }, supporting = savedLine(view))
            StagesScreen(progress, onShowInModel = { stage ->
                if (stage == null) progress.returnToNow() else progress.preview(stage)
                listOpen = false
            }, modifier = Modifier.weight(1f, fill = false), compact = true)
        } else Column(Modifier.fillMaxWidth().padding(start = Space.m, end = Space.m, bottom = Space.xs).semantics { paneTitle = pane }) {
            Row(
                Modifier.fillMaxWidth().weight(1f, fill = false).graphicsLayer {
                    val p = smoothstep((unfold() - ShelfFrame.STAGES_FROM) / 0.5f)
                    alpha = p
                    translationY = 12.dp.toPx() * (1f - p)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                StageAction(
                    if (playing) ShellIcons.stop else ShellIcons.play,
                    stringResource(if (playing) R.string.stages_play_stop else R.string.stages_play),
                    active,
                ) {
                    if (playing) progress.returnToNow()
                    playing = !playing
                }
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(glassFill())
                        .clearClick(enabled = active, label = listLabel) {
                            playing = false
                            progress.returnToNow()
                            listOpen = true
                        }.heightIn(min = Sizes.touch).padding(horizontal = Space.m, vertical = Space.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(current, style = MaterialTheme.typography.titleSmall, color = glassInk(),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(status, style = MaterialTheme.typography.labelMedium, color = glassAccent(),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(ShellIcons.chevronUp, null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
                }
                StageAction(ShellIcons.close, stringResource(R.string.pane_close), active, onClose)
            }
            FoldingRule(
                stages = view.stages, nowStop = view.nowStop, previewStop = view.previewStop,
                onScrub = if (active) ({ stop -> playing = false; progress.previewStop(stop) }) else null,
                onReturnToNow = if (preview) ({ playing = false; progress.returnToNow() }) else null,
                returnToNowLabel = returnLabel, description = stringResource(R.string.timeline_rule_description),
                stateText = state, stopName = { names[it] }, unfold = { ((unfold() - RAIL_FROM) / (1f - RAIL_FROM)).coerceIn(0f, 1f) },
                origin = origin, playback = playing,
            )
        }
    }
}

/** The axis starts out of the chosen look before the stages' words are there. */
private const val RAIL_FROM = 0.2f

@Composable
private fun StageAction(icon: ImageVector, label: String, active: Boolean, action: () -> Unit) {
    // On the shelf's glass, so a fill and not a second pane of glass.
    Box(Modifier.size(Sizes.touch).clip(CircleShape).background(glassFill()).clearClick(active, action = action), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = glassInk(), modifier = Modifier.size(Sizes.icon))
    }
}

/** The head's second line: the saved weighted percentage and the date; or plainly that nothing is set. */
@Composable
private fun savedLine(view: ProgressView): String {
    val summary = view.summary
    val percent = summary.percentText
    if (summary.unset || percent == null) return stringResource(R.string.progress_unset)
    val date = summary.savedAtEpochMs?.let { stringResource(R.string.progress_saved_on, savedDate(it)) }
    return listOfNotNull(stringResource(R.string.stages_weighted, percent), date).joinToString(". ")
}

/** "Dach, 40% etapu — montaż więźby" or "ostatnio zakończony: Fundamenty": the stage the saved record stands at. */
@Composable
private fun nowWords(view: ProgressView): String {
    val summary = view.summary
    summary.currentStage?.let { stage ->
        val name = stringResource(stage.labelRes())
        // UI-CRITIQUE: the stage, ITS completion named as the stage's (the head's figure is the weighted
        // one), and what is being done now — the owner's own words, glanceable without opening the editor.
        val stagePart = summary.currentStageCompletionPercent?.let { stringResource(R.string.progress_now_stage_percent, name, it) } ?: name
        return summary.currentTask?.let { stringResource(R.string.progress_now_with_task, stagePart, it) } ?: stagePart
    }
    summary.lastDone?.let { return stringResource(R.string.progress_last_done, stringResource(it.labelRes())) }
    return summary.percentText.orEmpty()
}

/** The widest a panel grows: on a phone upright it is the dock's width; on a wide window, a readable column. */
internal val PANEL_MAX_WIDTH = 440.dp


/** Upright, the open panel leaves the top of the house in view: at most this share of the workspace's height. */
internal const val PANEL_MAX_SHARE = 0.62f

/** A layer card's height in the row of four: the mark over a name of up to two lines. */
private val LAYER_CARD_HEIGHT = 76.dp

/** How long "Odtwórz budowę" stays on each stage. */
private const val PLAYBACK_STEP_MS = 750L
