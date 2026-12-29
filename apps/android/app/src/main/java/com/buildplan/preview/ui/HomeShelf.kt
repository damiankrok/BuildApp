package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import com.buildplan.preview.presentation.PresentationMode
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.R
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText

/**
 * A shelf part while the handle travels (1412): the column makes room for [slot] of it, and the part itself is
 * drawn whole from the slot's top, the rest hanging below and fading with what is hidden. Never clipped: a slot
 * that cut the glass to its height showed the rounded panel sliced flat along the shelf's foot, and cut the
 * finger's lens and the depth under the glass with it.
 */
internal data class ShelfReveal(val slot: Int, val drawnTop: Int, val drawnHeight: Int, val alpha: Float) {
    companion object {
        fun of(height: Int, portion: Float): ShelfReveal {
            val p = portion.coerceIn(0f, 1f)
            return ShelfReveal(slot = (height * p).roundToInt(), drawnTop = 0, drawnHeight = height, alpha = smoothstep(p))
        }
    }
}

// Measure content at its final size, making room for more of it as the handle travels.
private fun Modifier.reveal(portion: () -> Float) = layout { measurable, constraints ->
    val child = measurable.measure(constraints.copy(minHeight = 0))
    val frame = ShelfReveal.of(child.height, portion())
    layout(child.width, frame.slot) {
        // Fade the drawing, not an offscreen copy clipped to the part: the glass's depth and lens stay whole.
        child.placeWithLayer(0, frame.drawnTop) {
            alpha = ShelfReveal.of(child.height, portion()).alpha
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    }
}

@Composable
internal fun HomeShelf(
    total: Money?, readOnly: Boolean, card: CostCardLink, progress: ProgressViewModel,
    chosen: PresentationMode, onLook: (PresentationMode) -> Unit,
    stop: ShelfStop, onStop: (ShelfStop) -> Unit, modifier: Modifier,
    statistics: StatisticsLink, onList: () -> Unit, onAdd: () -> Unit,
    /** The ways under the amount; [chronicle]: there are months enough to look back on. */
    ways: ShelfWayActions, chronicle: Boolean,
) {
    val policy = LocalMotionPolicy.current
    val rests = remember(total == null) { ShelfStop.rests(total != null) }
    val current = if (stop in rests) stop else ShelfStop.COSTS
    val density = LocalDensity.current
    val motion = remember { ShelfMotion(current) }
    val said = LocalTouchSound.current
    LaunchedEffect(current, motion.held, policy.reduced) {
        if (motion.held) return@LaunchedEffect
        val from = motion.position
        motion.settle(current, if (policy.reduced) null else if (current.open) policy.morphOpen() else policy.morphClose())
        if (from != current.extent) said(Touch.REST)
    }
    val state = rememberDraggableState { motion.drag(-it) }
    val drag = Modifier.draggable(state, Orientation.Vertical,
        onDragStarted = { motion.grab(rests) },
        onDragStopped = { velocity -> onStop(motion.release(-velocity, density.density)) })
    // What the next pull can bring is composed as the finger takes hold, not in the frame it first shows.
    val nothing = rests.first().extent
    val glassOut by remember(nothing) { derivedStateOf { motion.position > nothing || motion.held } }
    val looksOut by remember { derivedStateOf { !motion.direct && (motion.position > 0f && motion.position < 2f || motion.held && motion.position >= 0f) } }
    val stagesOut by remember { derivedStateOf { motion.position > 1f || motion.direct || motion.held && motion.position == 1f } }
    val looksLive by remember { derivedStateOf { !motion.direct && motion.position in 0.6f..1.4f } }
    val row = rememberScrollState()
    val places = remember { LookPlaces() }
    val estimate = with(density) { ShelfFootprint.below(fontScale).dp.toPx() }
    val least = with(density) { MORPH_TRAVEL.toPx() }
    Box(modifier) {
        if (glassOut) ShelfGlass(
            motion,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(top = 32.dp)
                // Without a cost the glass itself comes up from nothing; it is never a bare rounded sliver.
                .reveal { if (total == null) 1f else motion.frame.out }
                .graphicsLayer {
                    // The statistics are this very glass on its way: it is never drawn twice.
                    alpha = if (statistics.open) 0f else if (total == null) smoothstep(motion.position / 0.35f) else 1f
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .onGloballyPositioned { statistics.glass = it.boundsInRoot() }
                .then(drag),
        ) {
            Layout(contents = listOf(
                {
                    if (total != null) Column(Modifier.fillMaxWidth()) {
                        AmountFace(total, readOnly, statistics, AmountActions(card, onList, onAdd, ways.onStats))
                        if (!readOnly && !total.isZero) ShelfWays(chronicle, ways, Modifier.padding(start = Space.m, end = Space.m, bottom = Space.xs))
                        BuildStateLine(progress, Modifier.padding(start = Space.m, end = Space.m, bottom = Space.xs))
                    } else Box(Modifier.fillMaxWidth().height(16.dp)) // The handle's own strip.
                },
                {
                    if (looksOut) LookRow(chosen, row, places, onLook, live = looksLive)
                },
                {
                    if (stagesOut) StageStrip(progress, onClose = { onStop(ShelfStop.COSTS) },
                        active = current == ShelfStop.STAGES && !motion.held,
                        unfold = { motion.frame.unfold }, origin = places.origin)
                },
            )) { (amounts, looks, strips), constraints ->
                val wide = constraints.copy(minHeight = 0)
                val amount = amounts.firstOrNull()?.measure(wide)
                val top = amount?.height ?: 0
                val room = wide.copy(maxHeight = (constraints.maxHeight - top).coerceAtLeast(0))
                val look = looks.firstOrNull()?.measure(room)
                val strip = strips.firstOrNull()?.measure(room)
                motion.span = ShelfSpan(top.toFloat(), look?.height?.toFloat() ?: motion.lookHeight(estimate),
                    strip?.height?.toFloat() ?: motion.stagesHeight(estimate), least)
                val frame = motion.frame
                layout(constraints.maxWidth, top + frame.below(motion.span.look.roundToInt(), motion.span.stages.roundToInt())) {
                    amount?.place(0, 0)
                    // Pinned under the cost and uncovered by the growing glass, never carried by it.
                    look?.placeWithLayer(0, top) {
                        val now = motion.frame
                        alpha = now.looks
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        if (policy.reduced) return@placeWithLayer
                        // The row draws together into the chosen look; from the same place the stages' axis unfolds.
                        val size = 1f - 0.6f * now.gathered
                        scaleX = size
                        scaleY = size
                        translationY = 26.dp.toPx() * now.gathered
                        transformOrigin = TransformOrigin(places.centre, 0.5f)
                    }
                    strip?.place(0, top)
                }
            }
        }
        ShelfHandle(current, onStop, Modifier.align(Alignment.TopCenter), drag)
    }
}

/** The one glass of the shelf: it thickens for reading as the looks and the stages come out under the cost. */
@Composable
private fun ShelfGlass(motion: ShelfMotion, modifier: Modifier, content: @Composable () -> Unit) {
    val bright = LocalSceneBright.current
    val glass = rememberLiquidGlass()
    Box(
        modifier.panelLens().solidToFinger().placeLiquid(glass).matteGlass(
            SHELF_SHAPE,
            tint = { if (bright) lerp(Palette.GlassLight, Palette.GlassReading, motion.position.coerceIn(0f, 1f)) else Palette.GlassNight },
            liquid = glass, clearFinish = { bright },
        ),
    ) {
        LensControls { CompositionLocalProvider(LocalBrightGlass provides bright, content = content) }
    }
}

@Composable
private fun ShelfHandle(current: ShelfStop, onStop: (ShelfStop) -> Unit, modifier: Modifier, drag: Modifier) {
    val label = stringResource(when (current) {
        ShelfStop.HANDLE -> R.string.shelf_costs
        ShelfStop.COSTS -> R.string.shelf_look
        ShelfStop.LOOK -> R.string.shelf_stages
        ShelfStop.STAGES -> R.string.shelf_stages_close
    })
    // The tap goes up; what a pull down does is said beside it.
    val back = stringResource(if (current == ShelfStop.STAGES) R.string.shelf_look_back else R.string.shelf_look_close)
    val stages = stringResource(R.string.shelf_stages)
    // The last 16 dp of the 48 dp hit target overlap the top inset of
    // the glass. Once the sheet slides past it, only the handle stays.
    Box(modifier.width(92.dp).height(Sizes.touch)
        .then(drag).touchLens().clearClick(label = label) { onStop(current.tapped()) }
        .semantics {
            contentDescription = label
            customActions = listOfNotNull(
                if (current.open) CustomAccessibilityAction(back) { onStop(current.back()); true } else null,
                if (current == ShelfStop.COSTS) CustomAccessibilityAction(stages) { onStop(ShelfStop.STAGES); true } else null,
            )
        }.padding(bottom = 5.dp),
        contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.width(58.dp).height(6.dp).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.32f)).padding(1.dp)
            .clip(CircleShape).background(Color.White.copy(alpha = 0.95f)))
    }
}

private val SHELF_SHAPE = RoundedCornerShape(28.dp)

/** How far the finger goes from the looks to the stages: their heights hardly differ, so the way is given. */
private val MORPH_TRAVEL = 96.dp

internal class AmountActions(val card: CostCardLink, val onList: () -> Unit, val onAdd: () -> Unit, val onStats: () -> Unit)

/** How large the total is written, on the shelf and in the panel alike: its glass travels, the figure keeps its size. */
internal fun totalSize(text: String) = if (text.length > 13) 20.sp else 26.sp

/**
 * The amount's words: "Wydano", the total and "Dodaj". Without [actions] it is the same face with no figure, drawn
 * in the travelling glass while its words leave (the figure travels on its own).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun AmountFace(total: Money, readOnly: Boolean, statistics: StatisticsLink?, actions: AmountActions?) {
    Column(Modifier.fillMaxWidth().padding(start = Space.m, end = Space.m, top = 16.dp, bottom = Space.s)) {
        val ink = glassInk()
        val accent = glassAction()
        val text = MoneyText.format(total)
        val exact = stringResource(R.string.costs_counter, text)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth / LocalDensity.current.fontScale < 308.dp || text.length > 13
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                val touch = if (actions == null) Modifier else Modifier
                    .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button,
                        onClickLabel = stringResource(R.string.costs_counter_open),
                        onClick = actions.onList,
                        onLongClickLabel = stringResource(R.string.stats_title),
                        onLongClick = if (readOnly) null else actions.onStats)
                    .semantics(mergeDescendants = true) { stateDescription = exact }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(Radius.tile))
                    .heightIn(min = Sizes.touch).then(touch)
                    .padding(horizontal = Space.s, vertical = Space.xs)) {
                    Text(stringResource(R.string.home_spent), Modifier.clearAndSetSemantics {}, color = glassMuted(), style = MaterialTheme.typography.labelMedium)
                    Text(animatedSpend(total), Modifier.clearAndSetSemantics {}
                        .then(if (actions == null) Modifier.alpha(0f)
                            else Modifier.onGloballyPositioned { statistics?.number = it.boundsInRoot() }),
                        color = ink, style = Measure.inline.copy(fontSize = totalSize(text), lineHeight = 29.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val add = stringResource(R.string.costs_menu_add)
                if (!readOnly) Row((if (actions == null) Modifier else Modifier.onGloballyPositioned { actions.card.seen(it.boundsInRoot(), 0f) })
                    .heightIn(min = Sizes.touch).widthIn(min = Sizes.touch)
                    .clip(RoundedCornerShape(16.dp)).background(accent)
                    .then(if (actions == null) Modifier else Modifier.clearClick(action = actions.onAdd)).padding(horizontal = Space.m),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterHorizontally)) {
                    val onAccent = glassOnAction()
                    Icon(CostIcons.plus, null, tint = onAccent, modifier = Modifier.size(Sizes.icon))
                    // Beside a long amount its words stand in two lines: a bare "+" does not say what it adds.
                    Text(if (compact) add.replaceFirst(' ', '\n') else add, color = onAccent, maxLines = 2,
                        style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}
