package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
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

internal enum class ShelfStop(val extent: Float) {
    HANDLE(-1f), COSTS(0f), STAGES(1f);

    fun release(travel: Float, velocityDp: Float, hasCosts: Boolean): ShelfStop {
        val direction = when {
            velocityDp > 480f -> 1
            velocityDp < -480f -> -1
            travel >= 0.26f -> 1
            travel <= -0.26f -> -1
            else -> return this
        }
        val next = entries[(ordinal + direction).coerceIn(0, entries.lastIndex)]
        return if (!hasCosts && next == COSTS) (if (direction > 0) STAGES else HANDLE) else next
    }
}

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
    stop: ShelfStop, onStop: (ShelfStop) -> Unit, modifier: Modifier,
    statistics: StatisticsLink, onList: () -> Unit, onAdd: () -> Unit, onStats: () -> Unit,
) {
    val policy = LocalMotionPolicy.current
    val current = if (total == null && stop == ShelfStop.COSTS) ShelfStop.HANDLE else stop
    val density = LocalDensity.current.density
    var travel by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val state = rememberDraggableState { delta ->
        travel = (travel - delta / (density * 108f)).coerceIn(-1f, 1f)
    }
    val target = current.extent + if (dragging) travel * (if (total == null) 2 else 1) else 0f
    val extent = animateFloatAsState(target.coerceIn(-1f, 1f),
        if (dragging || policy.reduced) snap() else policy.settle(), label = "shelf")
    val drag = Modifier.draggable(state, Orientation.Vertical,
        onDragStarted = { travel = 0f; dragging = true },
        onDragStopped = { velocity ->
            dragging = false
            onStop(current.release(travel, -velocity / density, total != null))
        })
    val costsVisible by remember { derivedStateOf { extent.value > -1f } }
    val stagesVisible by remember { derivedStateOf { extent.value > 0f } }
    val action = stringResource(when {
        current == ShelfStop.STAGES -> R.string.shelf_close
        current == ShelfStop.HANDLE && total != null -> R.string.shelf_costs
        else -> R.string.shelf_stages
    })
    val next = when {
        current == ShelfStop.HANDLE && total == null -> ShelfStop.STAGES
        current == ShelfStop.COSTS -> ShelfStop.STAGES
        else -> ShelfStop.COSTS
    }
    Box(modifier) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(top = 32.dp)) {
            if (total != null && (costsVisible || dragging)) {
                AmountRow(total, readOnly, card, progress, statistics, onList, onAdd, onStats,
                    Modifier.reveal { extent.value + 1f }.then(drag))
            }
            if (stagesVisible) {
                StageStrip(progress, onClose = { onStop(ShelfStop.COSTS) },
                    active = current == ShelfStop.STAGES && !dragging,
                    unfold = { extent.value.coerceIn(0f, 1f) }, origin = 0.5f,
                    modifier = Modifier.weight(1f, fill = false).reveal { extent.value }.padding(top = Space.s))
            }
        }
        // The last 16 dp of the 48 dp hit target overlap the top inset of
        // the glass. Once the sheet slides past it, only the handle stays.
        Box(Modifier.align(Alignment.TopCenter).width(92.dp).height(Sizes.touch)
            .then(drag).touchLens().clearClick(label = action) { onStop(next) }
            .semantics { contentDescription = action }.padding(bottom = 5.dp),
            contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.width(58.dp).height(6.dp).clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.32f)).padding(1.dp)
                .clip(CircleShape).background(Color.White.copy(alpha = 0.95f)))
        }
    }
}

@Composable
private fun AmountRow(
    total: Money, readOnly: Boolean, card: CostCardLink, progress: ProgressViewModel, statistics: StatisticsLink,
    onList: () -> Unit, onAdd: () -> Unit, onStats: () -> Unit, modifier: Modifier,
) {
    GlassSurface(
        modifier
            .onGloballyPositioned { statistics.glass = it.boundsInRoot() }
            // The statistics are this very glass on its way: it is never drawn twice.
            .graphicsLayer { alpha = if (statistics.open) 0f else 1f },
        shape = RoundedCornerShape(28.dp), tint = Palette.GlassNight, bright = LocalSceneBright.current,
    ) {
        Column(Modifier.fillMaxWidth()) {
            AmountFace(total, readOnly, statistics, AmountActions(card, onList, onAdd, onStats))
            BuildStateLine(progress, Modifier.padding(start = Space.m, end = Space.m, bottom = Space.xs))
        }
    }
}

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
                        onClickLabel = stringResource(if (readOnly) R.string.costs_counter_open else R.string.stats_title),
                        onClick = if (readOnly) actions.onList else actions.onStats,
                        onLongClickLabel = stringResource(R.string.costs_counter_open),
                        onLongClick = if (readOnly) null else actions.onList)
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
                    Icon(CostIcons.plus, if (compact) add else null, tint = onAccent, modifier = Modifier.size(Sizes.icon))
                    if (!compact) Text(add, color = onAccent, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}
