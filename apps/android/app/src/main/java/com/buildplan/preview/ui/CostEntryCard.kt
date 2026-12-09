package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.costs.QuantityUnit
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.progress.ConstructionStageKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Where the cost card grows from and returns to (K1.6): the "+" glass, as the workspace last placed it. The glass
 * rectangles are plain fields, read at the moment of a tap (the "+" reports them each time it is placed); what
 * the workspace must react to is state.
 */
@Stable
class CostCardLink {
    /** The "+" glass in the root as last placed, and as last placed at rest (the tile). */
    private var glass: Rect = Rect.Zero
    var tile: Rect = Rect.Zero
        private set

    /** Where the open card grows from: the menu glass at the moment "Dodaj koszt" was tapped; null rises from below. */
    var origin: Rect? by mutableStateOf(null)

    /** The card's glass is on screen — opening, open or closing. The "+" stands aside meanwhile. */
    var alive by mutableStateOf(false)

    fun seen(rect: Rect, progress: Float) {
        glass = rect
        if (progress == 0f) tile = rect
    }

    /** The card is about to grow out of the menu glass as it stands now. */
    fun growFromMenu() {
        origin = glass.takeUnless { it.isEmpty }
    }
}

/** One end of the card's morph: a rectangle in the root and the glass it is there. */
private class MorphEnd(val rect: Rect, val tint: Color, val corner: Dp, val depth: Dp)

/**
 * The entry card (K1, reshaped in K1.6): one cost, added or edited, on frosted glass over the house.
 *
 * It is not a second card popping up: the "+" menu's glass grows on into it — position, size, corner, tint and
 * depth, the same matte glass ([matteGlass]) along the dock's morph spring — and on close it shrinks back into the
 * "+" tile (opened from the list, it rises from and sinks to the bottom edge). Its words arrive only once the glass
 * is nearly the card, as in the dock's [MorphSurface]. With animations off both are a cut.
 *
 * The glass is frosted (K1.7): a live, low-resolution copy of the house ([HouseBackdrop]) — blurred, its colour lifted
 * and its glare folded ([Frost]) — under milk and a thin graphite tint ([Palette.GlassFrost]), with a whole light rim
 * and a soft inner light from the top edge; the same recipe as the "+" menu it grows from. Without a copy, or over
 * the cost list, it is the opaque glass.
 * Either way nothing under it shows through as words, so the dock beneath never stacks a second layer of text.
 *
 * Modal to the end: a light shade over everything else takes every gesture, and a tap on it closes; the title and
 * the actions stand outside the scroll, the actions also over the keyboard. Bottom-anchored, as tall as its content
 * up to all but [HOUSE_PEEK] of the height, so a band of the house stays in view.
 */
@Composable
fun CostCardHost(
    costs: CostsViewModel,
    link: CostCardLink,
    /**
     * The card stands over the house (not over the cost list): it is frosted with the house, and a card grown out of
     * the "+" goes back into it. Over the list it is chrome over chrome — the opaque glass, rising from the bottom.
     */
    overHouse: Boolean,
) {
    val motion = LocalMotionPolicy.current
    val backdrop = LocalHouseBackdrop.current
    val density = LocalDensity.current
    val draft = costs.draft
    var shown by remember { mutableStateOf(draft) }
    val progress = remember { Animatable(if (draft != null) 1f else 0f) }
    // Where the glass grows from (while opening and open) and goes back to (while closing); null: the bottom edge.
    // The opening end is decided in the very composition the draft appears in: the "+" glass has stood aside in that
    // same frame, so the card's glass must already be there, at the menu's place (no frame without either).
    // K1.8: the menu and the card are the same liquid glass over the house; these tints are only the fallback without a copy.
    val openEnd = remember(draft) {
        draft?.let { link.origin?.let { MorphEnd(it, Palette.GlassDense, Radius.panel, Depth.panel) } }
    }
    var closeEnd by remember { mutableStateOf<MorphEnd?>(null) }
    val end = if (draft != null) openEnd else closeEnd
    val toTile by rememberUpdatedState(overHouse)
    LaunchedEffect(draft) {
        if (draft != null) {
            shown = draft
            link.alive = true
            if (motion.reduced) progress.snapTo(1f) else progress.animateTo(1f, motion.morphOpen())
        } else if (shown != null) {
            closeEnd = link.tile.takeIf { toTile && link.origin != null && !it.isEmpty }?.let { MorphEnd(it, Palette.Glass, Radius.tile, Depth.tile) }
            if (motion.reduced) progress.snapTo(0f) else progress.animateTo(0f, motion.morphClose())
            shown = null
            closeEnd = null
            link.alive = false
            link.origin = null
        }
    }
    // K1.8: a large pane over the house — the backdrop follows the house closely while it is up.
    if (draft != null && overHouse && backdrop != null) {
        androidx.compose.runtime.DisposableEffect(backdrop) {
            backdrop.boost()
            onDispose { backdrop.unboost() }
        }
    }
    val current = draft ?: shown ?: return
    val book = costs.book ?: return
    // With animations off the glass is where it is going from the first frame: a cut, not one frame at the "+".
    val target = if (draft != null) 1f else 0f
    val read = { if (motion.reduced) target else progress.value.coerceIn(0f, 1f) }
    val live by remember { derivedStateOf { progress.value >= CARD_LIVE_AT } }
    androidx.activity.compose.BackHandler(enabled = draft != null) { costs.closeDraft() }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.ime)
    val ime = WindowInsets.ime
    val geometry = remember { CardGeometry() }
    // K1.8: liquid glass over the house (the same recipe as the "+" it grows out of); over the list, the opaque glass.
    val glass = rememberLiquidGlass(overHouse)
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                geometry.hostInRoot = it.positionInRoot()
                geometry.hostInWindow = it.positionInWindow()
            },
    ) {
        // The shade: light, so the house stays in view, but it takes every gesture; a tap on it closes the card.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Palette.Scrim, alpha = SHADE_ALPHA * read()) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        if (costs.draft != null) costs.closeDraft()
                    }
                }
                .clearAndSetSemantics { },
        )
        val shape = remember { CardShape { geometry.corner } }
        Layout(
            content = {
                Box(
                    Modifier
                        .graphicsLayer { alpha = cardContentAlpha(read()) }
                        .pointerInput(Unit) {
                            // A card still growing (or already closing) takes no tap: its words are not there yet.
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (progress.value < CARD_LIVE_AT) event.changes.forEach { it.consume() }
                                }
                            }
                        }
                        .then(if (live) Modifier else Modifier.clearAndSetSemantics { }),
                ) { CardContent(costs, current, book, live) }
            },
            modifier = Modifier
                // Placed in the host's own pixels: this node fills it, the glass after it is only the current rectangle.
                .layout { measurable, constraints ->
                    geometry.hostW = constraints.maxWidth
                    geometry.hostH = constraints.maxHeight
                    val placeable = measurable.measure(Constraints())
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(geometry.left, geometry.top) }
                }
                .solidToFinger()
                .matteGlass(
                    shape,
                    // Without a copy (or over the list): the opaque glass, from the tile's tint while it grows.
                    tint = {
                        val to = Palette.GlassOpaque.copy(alpha = 1f)
                        end?.let { androidx.compose.ui.graphics.lerp(it.tint, to, read()) } ?: to
                    },
                    depth = { end?.let { lerp(it.depth.value, Depth.panel.value, read()).dp } ?: Depth.panel },
                    liquid = glass,
                ),
        ) { measurables, _ ->
            val w = geometry.hostW
            val h = geometry.hostH
            val left = insets.getLeft(this, layoutDirection)
            val right = insets.getRight(this, layoutDirection)
            val top = insets.getTop(this)
            val bottom = insets.getBottom(this)
            val margin = Space.m.roundToPx()
            val availW = (w - left - right - 2 * margin).coerceAtLeast(1)
            val availH = (h - top - bottom - 2 * margin).coerceAtLeast(1)
            val cardW = minOf(availW, CARD_MAX_WIDTH.roundToPx())
            // With the keyboard up the card may take all that is left; otherwise a band of the house stays in view above
            // it (K1.8: a band, no longer a share — the common path fits a phone's card unscrolled).
            val cardMaxH = if (ime.getBottom(this) > 0) availH else (availH - HOUSE_PEEK.roundToPx()).coerceAtLeast(availH / 2)
            val content = measurables.first().measure(Constraints(minWidth = cardW, maxWidth = cardW, maxHeight = cardMaxH))
            val cardLeft = left + margin + (availW - cardW) / 2
            val cardBottom = h - bottom - margin
            val card = Rect(cardLeft.toFloat(), (cardBottom - content.height).toFloat(), (cardLeft + cardW).toFloat(), cardBottom.toFloat())
            val t = read()
            val from = end?.rect?.translate(-geometry.hostInRoot) ?: card.translate(0f, card.height + bottom + margin)
            val rect = Rect(lerp(from.left, card.left, t), lerp(from.top, card.top, t), lerp(from.right, card.right, t), lerp(from.bottom, card.bottom, t))
            geometry.corner = with(density) { lerp((end?.corner ?: Radius.panel).toPx(), Radius.panel.toPx(), t) }
            val l = rect.left.roundToInt()
            val r = rect.right.roundToInt().coerceAtLeast(l + 1)
            val tp = rect.top.roundToInt()
            val b = rect.bottom.roundToInt().coerceAtLeast(tp + 1)
            geometry.left = l
            geometry.top = tp
            // The lens follows the glass also when only its place changes (the keyboard lifting the card).
            glass?.inWindow = geometry.hostInWindow + Offset(l.toFloat(), tp.toFloat())
            // The words are pinned where the open card stands; the growing glass reveals them, never carries them.
            layout(r - l, b - tp) { content.place(card.left.roundToInt() - l, card.top.roundToInt() - tp) }
        }
    }
}

/** The card's place, from the inner measurement to the outer placement and the drawing of the same pass. */
private class CardGeometry {
    var left = 0
    var top = 0
    var hostW = 0
    var hostH = 0
    var corner = 0f
    var hostInRoot = Offset.Zero
    var hostInWindow = Offset.Zero
}

/** A rounded rectangle whose corner is read at draw time (the morph's corner). */
private class CardShape(private val corner: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner().coerceAtMost(minOf(size.width, size.height) / 2f))))
}

/** The card's words, by progress: only once the glass is nearly the card (they leave in a closing card's first frames). */
internal fun cardContentAlpha(p: Float): Float = smoothstep((p - CARD_WORDS_FROM) / (1f - CARD_WORDS_FROM))

/**
 * The card (K1.7): a head, one scroll, the actions. The scroll reads like a receipt line before it reads like a form —
 * the amount, large, standing on its dimension line with the name under it; then when and under what; then what the
 * money was for, on the plans; the rest folded away.
 */
@Composable
private fun CardContent(costs: CostsViewModel, draft: CostDraft, book: com.buildplan.preview.costs.CostBook, live: Boolean) {
    val choices = costs.choices
    val custom = book.customCategories
    val categoryName = draft.categoryKey?.let { categoryLabel(it, custom) }.orEmpty()
    // K1.8: the keyboard put away (Back) puts the typing away too: a field left focused under a hidden keyboard brought
    // the keyboard back at the next tap anywhere on the card (seen in K1.7 and K1.8 after choosing a category).
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val imeUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var imeWasUp by remember { mutableStateOf(false) }
    LaunchedEffect(imeUp) {
        if (imeWasUp && !imeUp) focusManager.clearFocus()
        imeWasUp = imeUp
    }
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(if (draft.editing != null) R.string.costs_entry_edit else R.string.costs_entry_new),
            style = MaterialTheme.typography.titleMedium,
            color = Palette.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Space.l, end = Space.l, top = Space.m).semantics { heading() },
        )
        val scroll = rememberScrollState()
        // K1.8: the common path — amount, name and day, category, what for on the plans, the split — fits a phone's
        // card unscrolled at font scale 1.0; sections a step apart (16 dp), each field's own caption close above it.
        Column(
            Modifier
                .weight(1f, fill = false)
                .fadeContentBelowFold(scroll)
                .verticalScroll(scroll)
                .padding(horizontal = Space.l)
                .padding(top = Space.xxs, bottom = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                AmountField(draft, live)
                NameAndDate(draft, book.nameSuggestions(draft.name))
            }
            val every = CostCatalog.ordered(emptyList(), custom)
            val recent = book.recentCategoryKeys().mapNotNull { k -> every.firstOrNull { it.key == k } }.take(RECENT_CATEGORIES)
            CategorySection(costs, draft, recent, every, custom)
            TargetSection(draft, choices)
            Foldout(stringResource(R.string.costs_more), draft.moreOpen, onToggle = { draft.moreOpen = !draft.moreOpen }) {
                MoreSection(draft)
            }
        }
        // The actions, outside the scroll: always in reach, also over the keyboard. A hairline says where the scroll ends.
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.GlassRimLow))
        Row(
            Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.m, top = Space.xs, bottom = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            if (draft.editing != null) {
                CardTextAction(stringResource(R.string.costs_delete), color = Palette.Error, icon = CostIcons.trash, onClick = { costs.deleteDraft() })
            }
            Box(Modifier.weight(1f))
            CardTextAction(stringResource(R.string.costs_cancel), color = Palette.Ink, onClick = { costs.closeDraft() })
            InkButton(
                stringResource(R.string.costs_save),
                onClick = { costs.saveDraft(categoryName) },
                enabled = draft.canSave && !costs.readOnly,
                // On glass a disabled action is an outline, not a dark hole in the pane.
                disabledContainer = Color.Transparent,
                disabledBorder = Palette.RuleEmpty,
                modifier = Modifier.widthIn(min = SAVE_MIN_WIDTH),
            )
        }
    }
}

/** A text action at the card's foot: ink words in a 48 dp target, no Material button shape around them. */
@Composable
private fun CardTextAction(text: String, color: Color, onClick: () -> Unit, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Row(
        Modifier
            .heightIn(min = Sizes.touch)
            .clip(RoundedCornerShape(Radius.control))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(Sizes.iconSmall))
        Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The line under a field, drawn like a dimension line on a drawing: a hairline with a short tick at each end. At
 * rest faint; while the field is being typed into, ink and twice as heavy (not mint: the mint means chosen or
 * measured, never focus); wrong, the error colour beside a caution mark and words.
 */
@Composable
private fun DimensionLine(focused: Boolean, error: Boolean, ticks: Boolean, modifier: Modifier = Modifier) {
    val color = when {
        error -> Palette.Error
        focused -> Palette.Ink
        else -> Palette.RuleEmpty
    }
    val weight = if (focused || error) 2.dp else 1.dp
    Canvas(modifier.fillMaxWidth().height(if (ticks) DIMENSION_TICK else weight)) {
        val stroke = weight.toPx()
        val y = size.height - stroke / 2f
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
        if (ticks) {
            val tick = 1.dp.toPx()
            drawLine(color, Offset(tick / 2f, 0f), Offset(tick / 2f, size.height), strokeWidth = tick)
            drawLine(color, Offset(size.width - tick / 2f, 0f), Offset(size.width - tick / 2f, size.height), strokeWidth = tick)
        }
    }
}

/** Under a field gone wrong: a caution mark and a short example of what fits — never a red paragraph. */
@Composable
private fun FieldProblem(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        Icon(ShellIcons.caution, contentDescription = null, tint = Palette.Error, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.Error, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The amount — the hero of the card (K1.7). Large condensed tabular figures grouped while they are typed
 * ("12 450,00"), the unit set quieter right after them, standing on a dimension line with "Kwota brutto" under it.
 * The number keypad; only figures and one comma get in, at most two places after it. No outlined box.
 */
@Composable
private fun AmountField(draft: CostDraft, live: Boolean) {
    val focus = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // A new cost starts at the amount, with the numeric keypad up: the one thing every entry has. Only once the card
    // stands open — a keyboard rising mid-morph would move the card it is growing into.
    LaunchedEffect(live) { if (live && draft.editing == null) runCatching { focus.requestFocus() } }
    val label = stringResource(R.string.costs_amount)
    val problem = stringResource(R.string.costs_amount_invalid)
    val unit = MoneyText.symbol(com.buildplan.preview.costs.CurrencyCode.PLN)
    val shown = groupAmount(draft.amountText)
    val style = Measure.amount.copy(fontSize = amountSize(shown.length), lineHeight = amountSize(shown.length) * 1.1f)
    var textRight by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val unitGap = Space.m
    // The unit's baseline on the figure's: both faces are the same, so the difference of their descents.
    val unitLift = with(LocalDensity.current) { ((style.lineHeight.toPx() - Measure.amountUnit.lineHeight.toPx()) * 0.18f).toDp() }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { runCatching { focus.requestFocus() } },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            BasicTextField(
                value = draft.amountText,
                onValueChange = { draft.amountText = amountInput(it) },
                singleLine = true,
                textStyle = style.copy(color = Palette.Ink),
                cursorBrush = SolidColor(Palette.Ink),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                visualTransformation = AmountGrouping,
                interactionSource = interaction,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    .semantics {
                        contentDescription = label
                        if (draft.amountInvalid) error(problem)
                    },
                onTextLayout = { textRight = it.getLineRight(0) },
                decorationBox = { inner ->
                    // The unit follows the figure, wherever it ends: placed after the drawn text, not after the field's
                    // minimum width (an empty text field is ten "H" wide, which left "zł" floating mid-line).
                    Box(Modifier.fillMaxWidth().padding(top = Space.xxs)) {
                        inner()
                        Text(
                            unit,
                            style = Measure.amountUnit,
                            color = Palette.InkMutedOnGlass,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .offset { IntOffset((textRight + unitGap.toPx()).roundToInt(), -unitLift.roundToPx()) }
                                .clearAndSetSemantics { },
                        )
                    }
                },
            )
            // K1.8: the field's name at the end of its own line, not on a row of its own (the card fits unscrolled).
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = Palette.InkMutedOnGlass,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = Space.s, bottom = Space.s).widthIn(max = AMOUNT_LABEL_MAX).clearAndSetSemantics { },
            )
        }
        DimensionLine(focused = focused, error = draft.amountInvalid, ticks = true, modifier = Modifier.padding(top = Space.xxs))
        // A wrong amount is said where it is and announced (a live region), not only coloured.
        if (draft.amountInvalid) FieldProblem(problem, Modifier.padding(top = Space.xs).semantics { liveRegion = LiveRegionMode.Polite })
    }
}

/**
 * A plain field on glass (K1.7): its name small above, the words, a line under — the same grammar as a dock tile's
 * caption over its state. Replaces Material's outlined box, which on glass read as a form pasted onto the pane.
 */
@Composable
private fun GlassField(
    value: String,
    onValueChange: (String) -> Unit,
    caption: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    problem: String? = null,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val focus = remember { FocusRequester() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = FIELD_MIN_HEIGHT)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { runCatching { focus.requestFocus() } },
        verticalArrangement = Arrangement.spacedBy(Space.xxs),
    ) {
        Text(caption, style = MaterialTheme.typography.labelMedium, color = if (focused) Palette.Ink else Palette.InkMutedOnGlass, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 2,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Ink),
            cursorBrush = SolidColor(Palette.Ink),
            keyboardOptions = keyboardOptions,
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .semantics {
                    contentDescription = caption
                    if (problem != null) error(problem)
                },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = Palette.InkMutedOnGlass, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
            },
        )
        DimensionLine(focused = focused, error = problem != null, ticks = false)
        if (problem != null) FieldProblem(problem, Modifier.padding(top = Space.xxs).clearAndSetSemantics { })
    }
}

/**
 * K1.8: the name and the day on one line where they fit (a phone at font scale 1.0), stacked where they do not (font
 * scale 1.3, a narrow window): the name is the wider of the two, the day a short "dziś, 9 grudnia".
 */
@Composable
private fun NameAndDate(draft: CostDraft, suggestions: List<String>) {
    val interaction = remember { MutableInteractionSource() }
    val typing by interaction.collectIsFocusedAsState()
    val wide = LocalDensity.current.fontScale <= SIDE_BY_SIDE_MAX_FONT_SCALE
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (wide && maxWidth >= SIDE_BY_SIDE_MIN_WIDTH) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                    NameField(draft, interaction, Modifier.weight(1.45f))
                    DateField(draft, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    NameField(draft, interaction)
                    DateField(draft)
                }
            }
        }
        // Earlier names only while the name is being typed (the keyboard is up then, and the card may take the height).
        if (typing) NameSuggestions(draft, suggestions)
    }
}

@Composable
private fun NameField(draft: CostDraft, interaction: MutableInteractionSource, modifier: Modifier = Modifier) {
    GlassField(
        value = draft.name,
        onValueChange = { draft.name = it.take(com.buildplan.preview.costs.Cost.MAX_NAME) },
        caption = stringResource(R.string.costs_name),
        placeholder = stringResource(R.string.costs_name_placeholder),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        interaction = interaction,
        modifier = modifier,
    )
}

@Composable
private fun NameSuggestions(draft: CostDraft, suggestions: List<String>) {
    if (suggestions.isEmpty()) return
    val row = rememberScrollState()
    Row(
        Modifier.fillMaxWidth().fadeContentPastEnd(row).horizontalScroll(row),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        for (s in suggestions) PillChip(s, selected = false, onClick = { draft.name = s }, role = Role.Button)
    }
}

/** The day: a field that opens the calendar — its caption above, the day, a chevron, the same line under. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(draft: CostDraft, modifier: Modifier = Modifier) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()
    val day = if (draft.date.year == today.year) dayOfYearText(draft.date) else dayText(draft.date)
    val text = if (draft.date == today) stringResource(R.string.costs_date_today, day) else day
    val caption = stringResource(R.string.costs_date)
    val change = stringResource(R.string.costs_date_change)
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = FIELD_MIN_HEIGHT)
            .clickable(role = Role.Button, onClickLabel = change) { picking = true }
            .semantics(mergeDescendants = true) { contentDescription = caption; stateDescription = text },
        verticalArrangement = Arrangement.spacedBy(Space.xxs),
    ) {
        Text(caption, style = MaterialTheme.typography.labelMedium, color = Palette.InkMutedOnGlass, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
        Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).clearAndSetSemantics { })
            Icon(ShellIcons.chevronRight, contentDescription = null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(Sizes.iconSmall))
        }
        DimensionLine(focused = false, error = false, ticks = false)
    }
    if (picking) {
        // The picker speaks UTC midnights; a cost's date is a calendar day with no zone, so it is read back in UTC.
        val state = rememberDatePickerState(initialSelectedDateMillis = draft.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { draft.date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text(stringResource(R.string.costs_date_ok), color = Palette.Ink) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.costs_cancel), color = Palette.InkMuted) } },
            colors = DatePickerDefaults.colors(containerColor = Palette.Sheet),
        ) {
            DatePicker(state = state, colors = DatePickerDefaults.colors(containerColor = Palette.Sheet))
        }
    }
}

/** A section's name on the card: small, muted on glass, a heading for TalkBack. */
@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.InkMutedOnGlass, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.semantics { heading() })
}

/**
 * The "drobne / akcesoria" mark as a check box on a pill (K1.7, was a Material switch on its own row): it is a
 * property of what was bought, so it stands at the end of the category's head. Chosen: the box filled with a tick,
 * the mint wash and rim — never the colour alone.
 */
@Composable
private fun MinorToggle(draft: CostDraft) {
    val shape = RoundedCornerShape(Radius.pill)
    val on = draft.minor
    Row(
        Modifier
            .heightIn(min = Sizes.touch)
            .clip(shape)
            .toggleable(value = on, role = Role.Checkbox, onValueChange = { draft.minor = it })
            .padding(vertical = Space.xs)
            .background(if (on) Palette.AccentWash else Color.Transparent, shape)
            .border(if (on) 1.5.dp else 1.dp, if (on) Palette.Accent else Palette.GlassRimHigh, shape)
            .padding(start = Space.s, end = Space.m, top = Space.xs, bottom = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        val box = RoundedCornerShape(4.dp)
        Box(
            Modifier
                .size(18.dp)
                .background(if (on) Palette.Accent else Color.Transparent, box)
                .border(1.5.dp, if (on) Palette.Accent else Palette.InkMutedOnGlass, box),
            contentAlignment = Alignment.Center,
        ) {
            if (on) Icon(ShellIcons.check, contentDescription = null, tint = Palette.OnAccent, modifier = Modifier.size(14.dp))
        }
        Text(
            stringResource(R.string.costs_minor),
            style = MaterialTheme.typography.labelLarge,
            color = Palette.Ink,
            fontWeight = if (on) FontWeight.SemiBold else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The category (K1.8): one compact field — its caption, the chosen category (or "Wybierz"), a chevron — with the
 * "drobne / akcesoria" check at the end of the same line. A tap opens the list in place, inside the card (no second
 * pane over the glass): the categories used lately first, then every category in the catalogue's order, then the
 * owner's own; the list scrolls within a bounded height. A choice closes it. K1.7's row of chips took two lines and,
 * at font scale 1.3, a column of buttons.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategorySection(costs: CostsViewModel, draft: CostDraft, recent: List<CostCategory>, every: List<CostCategory>, custom: List<CostCategory.Custom>) {
    var open by rememberSaveable(draft) { mutableStateOf(false) }
    val caption = stringResource(R.string.costs_category)
    val value = draft.categoryKey?.let { categoryLabel(it, custom) }
    val none = stringResource(R.string.costs_category_none)
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    val toggleWords = stringResource(if (open) R.string.costs_category_close else R.string.costs_category_open)
    val shown = remember { BringIntoViewRequester() }
    LaunchedEffect(open) { if (open) shown.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(shown)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = FIELD_MIN_HEIGHT)
                    .clickable(role = Role.Button, onClickLabel = toggleWords) { open = !open }
                    .semantics(mergeDescendants = true) {
                        contentDescription = caption
                        stateDescription = "${value ?: none}, $state"
                    },
                verticalArrangement = Arrangement.spacedBy(Space.xxs),
            ) {
                Text(caption, style = MaterialTheme.typography.labelMedium, color = if (open) Palette.Ink else Palette.InkMutedOnGlass, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
                Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        value ?: none,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (value != null) Palette.Ink else Palette.InkMutedOnGlass,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).clearAndSetSemantics { },
                    )
                    Icon(
                        ShellIcons.chevronDown,
                        contentDescription = null,
                        tint = Palette.InkMutedOnGlass,
                        modifier = Modifier.size(Sizes.iconSmall).graphicsLayer { rotationZ = if (open) 180f else 0f },
                    )
                }
                DimensionLine(focused = open, error = false, ticks = false)
            }
            MinorToggle(draft)
        }
        val motion = LocalMotionPolicy.current
        androidx.compose.animation.AnimatedVisibility(visible = open, enter = motion.foldEnter(), exit = motion.foldExit()) {
            CategoryList(costs, draft, recent, every, onChosen = { open = false })
        }
    }
}

/**
 * The open category list: rows of 48 dp, one choice (a check and heavier words mark it, never the colour alone), in a
 * bounded height that scrolls on its own and fades at its cut edge. "Ostatnio używane" leads when there is anything
 * recent; the owner's own category is added at its end.
 */
@Composable
private fun CategoryList(costs: CostsViewModel, draft: CostDraft, recent: List<CostCategory>, every: List<CostCategory>, onChosen: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()
    val choose = { c: CostCategory ->
        draft.chooseCategory(c)
        adding = false
        onChosen()
    }
    Column(Modifier.padding(top = Space.xs)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.GlassRimLow))
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = CATEGORY_LIST_MAX)
                .fadeContentBelowFold(scroll)
                .verticalScroll(scroll)
                .selectableGroup(),
        ) {
            if (recent.isNotEmpty()) {
                ListHeading(stringResource(R.string.costs_category_recent))
                for (c in recent) CategoryRow(categoryLabel(c), draft.categoryKey == c.key) { choose(c) }
                ListHeading(stringResource(R.string.costs_category_every))
            }
            for (c in every) CategoryRow(categoryLabel(c), draft.categoryKey == c.key) { choose(c) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Sizes.touch)
                    .clickable(role = Role.Button) { adding = !adding }
                    .padding(horizontal = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Icon(CostIcons.plus, contentDescription = null, tint = Palette.Ink, modifier = Modifier.size(Sizes.iconSmall))
                Text(stringResource(R.string.costs_category_custom), style = MaterialTheme.typography.bodyLarge, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (adding) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    GlassField(
                        value = newName,
                        onValueChange = { newName = it.take(CostCategory.Custom.MAX_LABEL) },
                        caption = stringResource(R.string.costs_category_custom_label),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        modifier = Modifier.weight(1f),
                    )
                    LineButton(stringResource(R.string.costs_category_custom_add), enabled = newName.isNotBlank(), onClick = {
                        costs.addCategory(newName)?.let { choose(it) }
                        newName = ""
                        adding = false
                    })
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.GlassRimLow))
    }
}

/** A small heading inside the category list. */
@Composable
private fun ListHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = Palette.InkMutedOnGlass,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = Space.xs, top = Space.s, bottom = Space.xxs).semantics { heading() },
    )
}

/** One category in the list: a radio row, 48 dp, the chosen one with a check and semibold words. */
@Composable
private fun CategoryRow(label: String, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.touch)
            .clip(RoundedCornerShape(Radius.control))
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
            .background(if (chosen) Palette.AccentWash else Color.Transparent)
            .padding(horizontal = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        Box(Modifier.size(Sizes.iconSmall), contentAlignment = Alignment.Center) {
            if (chosen) Icon(ShellIcons.check, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(Sizes.iconSmall))
        }
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = Palette.Ink,
            fontWeight = if (chosen) FontWeight.SemiBold else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetSection(draft: CostDraft, choices: CostTargetChoices) {
    if (!choices.plan.isEmpty) {
        PlanTargetSection(draft, choices)
        return
    }
    // No plan of the model (a scene with neither rooms nor walls): K1's choices, as one segmented control.
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        FieldLabel(stringResource(R.string.costs_target))
        val kinds = TargetKind.entries.filter { it != TargetKind.ROOMS || choices.hasRooms || draft.targetKind == TargetKind.ROOMS }
            .filter { it != TargetKind.STOREY || choices.storeys.isNotEmpty() || draft.targetKind == TargetKind.STOREY }
        Segmented(
            kinds.map { k ->
                Segment(
                    stringResource(
                        when (k) {
                            TargetKind.HOUSE -> R.string.costs_target_house
                            TargetKind.STOREY -> R.string.costs_target_storey
                            TargetKind.ROOMS -> R.string.costs_target_rooms
                            TargetKind.OUTSIDE -> R.string.costs_target_outside
                        },
                    ),
                    selected = draft.targetKind == k,
                    onClick = { draft.targetKind = k },
                )
            },
        )
        when (draft.targetKind) {
            TargetKind.STOREY -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    for (s in choices.storeys) PillChip(storeyLabel(s), selected = draft.storeyKey == s.key, onClick = { draft.storeyKey = s.key })
                }
            }
            TargetKind.ROOMS -> RoomsSection(draft, choices)
            else -> Unit
        }
    }
}

/** One choice of a [Segmented] control. */
private class Segment(val label: String, val selected: Boolean, val onClick: () -> Unit)

/**
 * K1.7: one control of exclusive choices — a single outlined track split by hairlines — instead of loose pills. The
 * chosen segment carries the mint wash, a check and a heavier label, so it is never told by colour alone; none may
 * be chosen (the plans below hold the choice then).
 */
@Composable
private fun Segmented(segments: List<Segment>, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radius.control)
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .border(1.dp, Palette.GlassRimHigh, shape)
            .selectableGroup(),
    ) {
        segments.forEachIndexed { i, seg ->
            if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(Palette.GlassRimHigh))
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = Sizes.touch)
                    .selectable(selected = seg.selected, role = Role.RadioButton, onClick = seg.onClick)
                    .background(if (seg.selected) Palette.AccentWash else Color.Transparent)
                    .padding(horizontal = Space.s, vertical = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (seg.selected) {
                    Icon(ShellIcons.check, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(Sizes.iconSmall))
                    Box(Modifier.width(Space.xs))
                }
                Text(
                    seg.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = Palette.Ink,
                    fontWeight = if (seg.selected) FontWeight.SemiBold else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomsSection(draft: CostDraft, choices: CostTargetChoices) {
    val picked = draft.shares.map { it.room }
    val pickedIds = picked.map { it.identity }
    for (storey in choices.storeys) {
        val rooms = choices.roomsOf(storey.key)
        if (rooms.isEmpty()) continue
        Text(storeyLabel(storey), style = MaterialTheme.typography.labelMedium, color = Palette.InkMutedOnGlass, modifier = Modifier.padding(top = Space.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (room in rooms) {
                val ref = com.buildplan.preview.costs.RoomRef.table(room.key)
                val order = pickedIds.indexOf(ref.identity)
                PillChip(
                    stringResource(R.string.costs_room_with_area, room.label, stringResource(R.string.costs_area, areaText(room.areaM2))),
                    selected = order >= 0,
                    onClick = { draft.toggleRoom(ref) },
                    role = Role.Checkbox,
                    dot = if (order >= 0) RoomColors.of(order) else null,
                )
            }
        }
    }
    // A room the table no longer has (an edited old cost) stays listed and can be unpicked.
    val orphans = picked.filter { r -> r.regionId != null || r.tableKeys.size != 1 || choices.room(r.tableKeys[0]) == null }
    if (orphans.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (r in orphans) PillChip(roomLabel(r, choices), selected = true, onClick = { draft.toggleRoom(r) }, role = Role.Checkbox, dot = RoomColors.of(pickedIds.indexOf(r.identity)))
        }
    }
    if (picked.size >= 2) SplitSection(draft, choices)
}

/**
 * K1.5, laid out again in K1.6 and K1.7: what a cost is for. One segmented control — "Cały dom" | "Na zewnątrz" —
 * and under it every storey's plan at once, two side by side at one scale: a tap on a room picks it, a tap on a
 * storey's exterior walls that whole storey (its name above the plan then carries a check). The plans are the third
 * answer of the same control: while the whole house or the outside is chosen they step back (dimmed, still live —
 * a tap on a room is the way back); while rooms or a storey are chosen, neither segment is. Two fingers zoom one
 * plan; the button beside "Na co" stacks the plans at the card's full width for small rooms. Under them the split
 * bar, with only each room's share: which colour is which room, the plans say.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanTargetSection(draft: CostDraft, choices: CostTargetChoices) {
    val plan = choices.plan
    val shares = draft.shares
    val rooms = draft.targetKind == TargetKind.ROOMS
    val onPlans = draft.targetKind == TargetKind.ROOMS || draft.targetKind == TargetKind.STOREY
    val colorOf = shares.mapIndexed { i, s -> s.room.identity to i }.toMap()
    var stacked by rememberSaveable { mutableStateOf(false) }
    val motion = LocalMotionPolicy.current
    val plansAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (onPlans) 1f else PLANS_ASIDE_ALPHA,
        motion.settle(),
        label = "plans",
    )
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        // K1.8: the caption, then the segmented control and the plans' layout button on one line (was a line each).
        Text(
            stringResource(R.string.costs_target),
            style = MaterialTheme.typography.labelMedium,
            color = Palette.InkMutedOnGlass,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            Segmented(
                listOf(
                    Segment(stringResource(R.string.costs_target_house), draft.targetKind == TargetKind.HOUSE) { draft.chooseKind(TargetKind.HOUSE) },
                    Segment(stringResource(R.string.costs_target_outside), draft.targetKind == TargetKind.OUTSIDE) { draft.chooseKind(TargetKind.OUTSIDE) },
                ),
                modifier = Modifier.weight(1f),
            )
            if (plan.storeys.size > 1) {
                val words = stringResource(if (stacked) R.string.costs_plan_side else R.string.costs_plan_stacked)
                Box(
                    Modifier
                        .size(Sizes.touch)
                        .clip(RoundedCornerShape(Radius.control))
                        .clickable(role = Role.Button) { stacked = !stacked }
                        .semantics { contentDescription = words },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (stacked) CostIcons.sideBySide else CostIcons.stacked, contentDescription = null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(Sizes.iconSmall))
                }
            }
        }
        Box(Modifier.height(Space.xs))
        PlanGrid(count = plan.storeys.size, columns = if (stacked) 1 else 2, aspect = (plan.frame.depth / maxOf(plan.frame.width, 0.5)).toFloat()) { index, compact, mapModifier ->
            val storey = plan.storeys[index]
            val storeyKey = plan.storeyKeyOf(storey.levelId) ?: "LEVEL#${storey.levelIndex}"
            val storeyName = storeyLabel(choices.storey(storeyKey) ?: storeyChoiceOf(storey))
            val wholeStorey = draft.targetKind == TargetKind.STOREY && draft.storeyKey == storeyKey
            Box(Modifier.graphicsLayer { alpha = plansAlpha }) {
                CostPlanPicker(
                    plan = plan,
                    storey = storey,
                    storeyName = storeyName,
                    labels = plan.regionsOn(storey.levelId).associate { it.id to regionLabel(it, choices, short = true) },
                    spokenLabels = plan.regionsOn(storey.levelId).associate { it.id to regionLabel(it, choices) },
                    selection = PlanSelection(
                        regions = if (!rooms) emptyMap() else shares.mapNotNull { s ->
                            val region = plan.resolve(s.room) ?: return@mapNotNull null
                            region.id to (RoomColors.of(colorOf.getValue(s.room.identity)) to s.basisPoints)
                        }.toMap(),
                        storey = wholeStorey,
                    ),
                    onRegion = { draft.toggleRoom(it.ref) },
                    onStorey = { draft.toggleStorey(storeyKey) },
                    modifier = mapModifier,
                    compact = compact,
                    // the band grows with the font scale (the name is in sp), so the name never sits on the top wall
                    headerPad = PLAN_NAME_BAND + with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() },
                )
                // K1.8: the storey's name written on the plan's paper, in the band kept for it at its top (it stood on
                // a line of its own above); with a check when the whole storey is chosen — never the walls' colour alone.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.xxs),
                    modifier = Modifier.padding(start = Space.s, top = Space.xs, end = Space.s).clearAndSetSemantics { },
                ) {
                    if (wholeStorey) Icon(ShellIcons.check, contentDescription = null, tint = PlanInk.StoreyWall, modifier = Modifier.size(14.dp))
                    Text(
                        storeyName,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (wholeStorey) PlanInk.StoreyWall else PlanInk.Name,
                        fontWeight = if (wholeStorey) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // Chosen rooms no plan shows (gone from the model): named, and can be let go.
        if (rooms) {
            val lost = shares.filter { s -> plan.resolve(s.room) == null }
            if (lost.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    for (s in lost) PillChip(roomLabel(s.room, choices), selected = true, onClick = { draft.toggleRoom(s.room) }, role = Role.Checkbox, dot = RoomColors.of(colorOf.getValue(s.room.identity)))
                }
            }
            if (shares.size >= 2) SplitSection(draft, choices)
        }
    }
}

/**
 * The storeys' plans in rows of [columns], each cell the same size — so every plan, fitted to the house's one frame,
 * is drawn at one scale. A single plan, or a lone last one, keeps the cell's size and stands centred. A cell's
 * height follows the house's proportions ([aspect], depth over width), held within reason.
 */
@Composable
private fun PlanGrid(count: Int, columns: Int, aspect: Float, cell: @Composable (index: Int, compact: Boolean, mapModifier: Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = columns.coerceIn(1, maxOf(1, count))
        val gap = Space.s
        val cellW = (maxWidth - gap * (cols - 1)) / cols
        val compact = cols > 1
        // K1.8: half-width plans at most 176 dp tall (the card fits a phone unscrolled); stacked ones keep 340 dp.
        val mapH = (cellW * aspect.coerceIn(0.55f, 1.3f)).coerceAtMost(if (compact) 176.dp else 340.dp)
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            for (row in (0 until count).chunked(cols)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)) {
                    for (i in row) {
                        Box(Modifier.width(cellW)) { cell(i, compact, Modifier.fillMaxWidth().height(mapH)) }
                    }
                }
            }
        }
    }
}

/** A plan storey as a storey choice, for its name when the choices do not list it. */
private fun storeyChoiceOf(s: com.buildplan.preview.costs.StoreyPlan) =
    com.buildplan.preview.costs.StoreyChoice(key = "LEVEL#${s.levelIndex}", role = null, levelIndex = s.levelIndex, levelLabel = s.levelLabel.ifBlank { null })

/**
 * The split: a bar of the rooms' colours with draggable borders and, under each colour, only its share in per cent —
 * the plan says which colour is which room. TalkBack hears each room by name with its share and amount, and moves
 * the share by 1 % with two actions (the bar's borders are for the finger). K1.7: "Po równo" is an ink action (the
 * mint means chosen or measured, never an action), the shares are tabular figures, the handles are grips.
 */
@Composable
private fun SplitSection(draft: CostDraft, choices: CostTargetChoices) {
    val shares = draft.shares
    val amount = draft.amount ?: Money.zero(com.buildplan.preview.costs.CurrencyCode.PLN)
    val parts = Shares.allocate(amount, shares.map { it.basisPoints })
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FieldLabel(stringResource(R.string.costs_split_title), Modifier.weight(1f))
            val equal = Shares.equal(shares.size) == shares.map { it.basisPoints }
            if (!equal) {
                CardTextAction(stringResource(R.string.costs_split_equal), color = Palette.Ink, onClick = { draft.equalShares() })
            } else {
                // Already equal: said, not offered (a button that does nothing is not a button).
                Text(
                    stringResource(R.string.costs_split_equal),
                    style = MaterialTheme.typography.labelLarge,
                    color = Palette.InkMutedOnGlass,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.heightIn(min = Sizes.touch).padding(horizontal = Space.m).wrapContentHeight(),
                )
            }
        }
        ShareBar(shares.map { it.basisPoints }, shares.indices.map { RoomColors.of(it) }, onChange = { draft.setShareBasisPoints(it) })
        val more = stringResource(R.string.costs_share_more)
        val less = stringResource(R.string.costs_share_less)
        val described = shares.mapIndexed { i, s ->
            stringResource(R.string.costs_share_described, roomLabel(s.room, choices), stringResource(R.string.costs_percent, percentText(s.basisPoints)), MoneyText.format(parts[i]))
        }
        SharePercents(shares.map { it.basisPoints }) { i ->
            Text(
                stringResource(R.string.costs_percent, percentText(shares[i].basisPoints)),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = Palette.Ink,
                maxLines = 1,
                modifier = Modifier
                    .heightIn(min = 24.dp)
                    .padding(horizontal = Space.xxs)
                    .clearAndSetSemantics {
                        contentDescription = described[i]
                        customActions = listOf(
                            CustomAccessibilityAction(more) { draft.nudgeShare(i, 100); true },
                            CustomAccessibilityAction(less) { draft.nudgeShare(i, -100); true },
                        )
                    },
            )
        }
    }
}

/**
 * Each share's label centred under its colour on the bar, held inside the bar's width; a label that would run into
 * the one before it moves along rather than over it.
 */
@Composable
private fun SharePercents(shares: List<Int>, label: @Composable (Int) -> Unit) {
    androidx.compose.ui.layout.Layout(content = { shares.indices.forEach { label(it) } }, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            var start = 0
            var lastEnd = 0
            placeables.forEachIndexed { i, p ->
                val centre = (start + shares[i] / 2.0) / Shares.FULL * width
                var x = (centre - p.width / 2.0).roundToInt().coerceIn(0, maxOf(0, width - p.width))
                if (i > 0 && x < lastEnd) x = minOf(lastEnd, maxOf(0, width - p.width))
                p.place(x, 0)
                lastEnd = x + p.width
                start += shares[i]
            }
        }
    }
}

/**
 * The colour bar. Each border between two rooms is a handle; dragging it moves only those two rooms' shares, in
 * whole per cent, held between its neighbours. Two borders on one spot (a room at 0 %) are told apart by the
 * direction of the drag: leftwards takes the left one, rightwards the right one, so a room squeezed to nothing can
 * always be opened again. K1.7: a slimmer bar on a faint track; each handle an ink grip with a dark rim.
 */
@Composable
private fun ShareBar(shares: List<Int>, colors: List<Color>, onChange: (List<Int>) -> Unit) {
    val current by rememberUpdatedState(shares)
    val change by rememberUpdatedState(onChange)
    val density = LocalDensity.current
    val handleReach = with(density) { (Sizes.touch / 2).toPx() }
    BoxWithConstraints(Modifier.fillMaxWidth().height(Sizes.touch).clearAndSetSemantics { }) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(shares.size, width) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val edges = borders(current).map { it / Shares.FULL.toFloat() * width }
                        val nearest = edges.minOfOrNull { abs(it - down.position.x) } ?: return@awaitEachGesture
                        if (nearest > handleReach) return@awaitEachGesture
                        val group = edges.indices.filter { abs(edges[it] - down.position.x) <= nearest + 1f }
                        down.consume()
                        var divider: Int? = if (group.size == 1) group[0] else null
                        do {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (divider == null) {
                                val dx = c.position.x - down.position.x
                                if (abs(dx) > 1f) divider = if (dx < 0) group.min() else group.max()
                            }
                            divider?.let { d ->
                                val bp = (c.position.x / width * Shares.FULL).roundToInt()
                                val moved = Shares.moveDivider(current, d, bp)
                                if (moved != current) change(moved)
                            }
                            c.consume()
                        } while (c.pressed)
                    }
                },
        ) {
            val barH = SHARE_BAR_HEIGHT.toPx()
            val top = (size.height - barH) / 2f
            var x = 0f
            val gap = 3.dp.toPx()
            shares.forEachIndexed { i, bp ->
                val w = bp / Shares.FULL.toFloat() * size.width
                if (w > 0f) {
                    drawRoundRect(
                        color = colors[i],
                        topLeft = Offset(x + if (i > 0) gap / 2 else 0f, top),
                        size = Size((w - (if (i > 0) gap / 2 else 0f) - (if (i < shares.size - 1) gap / 2 else 0f)).coerceAtLeast(0f), barH),
                        cornerRadius = CornerRadius(barH / 2f),
                    )
                }
                x += w
            }
            // The handles: an upright ink grip on each border, rimmed dark so it stands on any colour.
            val gripW = 6.dp.toPx()
            val gripH = 28.dp.toPx()
            val rim = 2.dp.toPx()
            for (edge in borders(shares)) {
                val cx = edge / Shares.FULL.toFloat() * size.width
                val cy = size.height / 2f
                drawRoundRect(Palette.Ground, topLeft = Offset(cx - gripW / 2 - rim, cy - gripH / 2 - rim), size = Size(gripW + 2 * rim, gripH + 2 * rim), cornerRadius = CornerRadius(gripW / 2 + rim))
                drawRoundRect(Palette.Ink, topLeft = Offset(cx - gripW / 2, cy - gripH / 2), size = Size(gripW, gripH), cornerRadius = CornerRadius(gripW / 2))
            }
        }
    }
}

/** The borders between rooms, in basis points from the bar's start. */
private fun borders(shares: List<Int>): List<Int> = shares.dropLast(1).runningReduce { acc, bp -> acc + bp }

/**
 * What is folded under "Więcej": quantity with its unit, the kind of cost, the stage, a note. K1.7: every list of
 * choices is one row that scrolls sideways (the seventeen stages wrapped into a column before), the fields are the
 * card's own plain fields.
 */
@Composable
private fun MoreSection(draft: CostDraft) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            GlassField(
                value = draft.quantityText,
                onValueChange = { text -> draft.quantityText = text.filter { it.isDigit() || it == ',' || it == '.' }.take(12) },
                caption = stringResource(R.string.costs_quantity),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                problem = if (draft.quantityInvalid) stringResource(R.string.costs_quantity_invalid) else null,
            )
            ChoiceRow {
                for (u in QuantityUnit.entries) PillChip(stringResource(u.labelRes()), selected = draft.unit == u, onClick = { draft.unit = if (draft.unit == u) null else u })
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            FieldLabel(stringResource(R.string.costs_type))
            ChoiceRow {
                for (t in CostType.entries) PillChip(stringResource(t.labelRes()), selected = draft.type == t, onClick = { draft.type = t })
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            FieldLabel(stringResource(R.string.costs_stage))
            ChoiceRow {
                PillChip(stringResource(R.string.costs_stage_none), selected = draft.stage == null, onClick = { draft.chooseStage(null) })
                for (s in ConstructionStageKey.entries) PillChip(stringResource(s.labelRes()), selected = draft.stage == s, onClick = { draft.chooseStage(s) })
            }
        }
        GlassField(
            value = draft.note,
            onValueChange = { draft.note = it.take(com.buildplan.preview.costs.Cost.MAX_NOTE) },
            caption = stringResource(R.string.costs_note),
            singleLine = false,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}

/** One row of choices that scrolls sideways, faded at the cut end so it never looks complete. */
@Composable
private fun ChoiceRow(content: @Composable () -> Unit) {
    val row = rememberScrollState()
    Row(Modifier.fillMaxWidth().fadeContentPastEnd(row).horizontalScroll(row), horizontalArrangement = Arrangement.spacedBy(Space.xs)) { content() }
}

/**
 * What the amount field lets in (K1.7): figures and one decimal comma (a dot becomes the comma), at most two places
 * after it and 12 figures before it; spaces and anything else are dropped, leading zeros folded ("007" → "7",
 * ",5" → "0,5"). The field holds this raw text; the grouping is only drawn ([AmountGrouping]).
 */
internal fun amountInput(typed: String): String {
    val sb = StringBuilder()
    var comma = false
    var decimals = 0
    var whole = 0
    for (ch in typed) {
        when {
            ch.isDigit() && ch in '0'..'9' -> if (comma) {
                if (decimals < 2) { sb.append(ch); decimals++ }
            } else if (whole < 12) {
                sb.append(ch)
                whole++
            }
            (ch == ',' || ch == '.') && !comma -> { comma = true; sb.append(',') }
        }
    }
    var text = sb.toString()
    val cut = text.indexOf(',').let { if (it < 0) text.length else it }
    var intPart = text.substring(0, cut).trimStart('0')
    if (intPart.isEmpty() && (cut > 0 || comma)) intPart = "0"
    text = intPart + text.substring(cut)
    return text
}

/** "12450,5" drawn as "12 450,5": a narrow no-break space between thousands. */
internal fun groupAmount(raw: String): String {
    val cut = raw.indexOf(',').let { if (it < 0) raw.length else it }
    val whole = raw.substring(0, cut)
    val grouped = StringBuilder()
    whole.forEachIndexed { i, ch ->
        if (i > 0 && (whole.length - i) % 3 == 0) grouped.append(GROUP_SPACE)
        grouped.append(ch)
    }
    return grouped.toString() + raw.substring(cut)
}

/** The grouping of the amount, drawn only: the cursor and the text keep the raw figures. */
internal object AmountGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val shown = groupAmount(raw)
        // For each raw offset, where it stands in the drawn text (a separator stands before the figure after it).
        val toShown = IntArray(raw.length + 1)
        var s = 0
        var r = 0
        while (r < raw.length) {
            if (shown[s] == GROUP_SPACE) s++
            toShown[r] = s
            s++
            r++
        }
        toShown[raw.length] = shown.length
        val toRaw = IntArray(shown.length + 1)
        for (o in 0..raw.length) toRaw[toShown[o]] = o
        // A drawn separator maps to the figure after it.
        for (t in shown.length - 1 downTo 0) if (shown[t] == GROUP_SPACE) toRaw[t] = toRaw[t + 1]
        return TransformedText(
            AnnotatedString(shown),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = toShown[offset.coerceIn(0, raw.length)]
                override fun transformedToOriginal(offset: Int): Int = toRaw[offset.coerceIn(0, shown.length)]
            },
        )
    }
}

/** The amount's size by how long it is drawn: the figure steps down rather than running out of the card. */
private fun amountSize(chars: Int) = when {
    chars <= 9 -> 40.sp
    chars <= 12 -> 34.sp
    else -> 28.sp
}

/** "Kwota brutto" beside the figure takes at most this much of the line. */
private val AMOUNT_LABEL_MAX = 112.dp

/** "8 grudnia" — a day of this year needs no year. */
private fun dayOfYearText(date: LocalDate): String = java.time.format.DateTimeFormatter.ofPattern("d MMMM", com.buildplan.preview.PRODUCT_LOCALE).format(date)

/** The narrow no-break space between thousands of an amount being typed. */
private const val GROUP_SPACE = ' '

/** The open category list's height: five and a half rows, so it is plain that it scrolls. */
private val CATEGORY_LIST_MAX = 264.dp

/** How many recently used categories lead the list. */
private const val RECENT_CATEGORIES = 3

/** The card's width on a wide window: a readable column, not the whole tablet. */
private val CARD_MAX_WIDTH = 600.dp

/** The name and the day stand side by side up to this font scale, and from this width of the card's column. */
private const val SIDE_BY_SIDE_MAX_FONT_SCALE = 1.15f
private val SIDE_BY_SIDE_MIN_WIDTH = 300.dp

/** A field's height: caption, one line of words, its line — at least a touch target and a breath. */
private val FIELD_MIN_HEIGHT = 56.dp

/** The ticks at the ends of the amount's dimension line. */
private val DIMENSION_TICK = 8.dp

/** "Zapisz" is never narrower than this: the one action of the card reads as the one action. */
private val SAVE_MIN_WIDTH = 112.dp

/** The split bar's height (K1.7: 14 dp, was 20 — a measure, not a slab). */
private val SHARE_BAR_HEIGHT = 14.dp

/** The band at the top of each plan's paper where its storey's name is written: its line, and this much around it. */
private val PLAN_NAME_BAND = 6.dp

/** How far the plans step back while the whole house or the outside is chosen. */
private const val PLANS_ASIDE_ALPHA = 0.5f

/** Without the keyboard the card leaves at least this much of the house in view above it. */
internal val HOUSE_PEEK = 48.dp

/** The card's words arrive from this much of the morph on (so they are never seen cut by a growing edge). */
private const val CARD_WORDS_FROM = 0.85f

/** From this much open the card answers the finger and TalkBack. */
private const val CARD_LIVE_AT = 0.95f

/** How long the frosted copy takes to fade in under the glass's tint (the card and the "+" menu). */
internal const val FROST_IN_MS = 220

/** The shade over the house while the card is open: light — the house stays in view — but it takes the gesture. */
private const val SHADE_ALPHA = 0.28f
