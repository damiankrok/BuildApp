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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.foundation.text.KeyboardActions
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
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.CurrencyCode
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
import androidx.compose.ui.text.rememberTextMeasurer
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
 * The card samples the GPU house layer when live glass is enabled. Its dense finish keeps the form and plan readable
 * over the house or the cost list.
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
    val density = LocalDensity.current
    val draft = costs.draft
    var shown by remember { mutableStateOf(draft) }
    val progress = remember { Animatable(if (draft != null) 1f else 0f) }
    // Where the glass grows from (while opening and open) and goes back to (while closing); null: the bottom edge.
    // The opening end is decided in the very composition the draft appears in: the "+" glass has stood aside in that
    // same frame, so the card's glass must already be there, at the menu's place (no frame without either).
    // The card starts with the finish of the menu it grows out of.
    val openEnd = remember(draft) {
        draft?.let { link.origin?.let { MorphEnd(it, Palette.GlassLight, Radius.panel, Depth.panel) } }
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
            closeEnd = link.tile.takeIf { toTile && link.origin != null && !it.isEmpty }?.let { MorphEnd(it, Palette.GlassLight, Radius.tile, Depth.tile) }
            if (motion.reduced) progress.snapTo(0f) else progress.animateTo(0f, motion.morphClose())
            shown = null
            closeEnd = null
            link.alive = false
            link.origin = null
        }
    }
    val current = draft ?: shown ?: return
    val book = costs.book ?: return
    // With animations off the glass is where it is going from the first frame: a cut, not one frame at the "+".
    val target = if (draft != null) 1f else 0f
    val read = { if (motion.reduced) target else progress.value.coerceIn(0f, 1f) }
    val live by remember { derivedStateOf { progress.value >= CARD_LIVE_AT } }
    androidx.activity.compose.BackHandler(enabled = draft != null) { costs.requestClose() }
    if (draft != null && (draft.discardRequested || draft.deleteRequested)) {
        val delete = draft.deleteRequested
        fun stay() { draft.deleteRequested = false; draft.discardRequested = false }
        LensControls {
            androidx.compose.material3.AlertDialog(
                modifier = Modifier.touchLens(),
                onDismissRequest = ::stay,
                containerColor = Palette.Sheet,
                title = { Text(stringResource(if (delete) R.string.costs_confirm_delete else R.string.costs_confirm_discard), color = Palette.Ink) },
                text = {
                    if (delete) draft.editing?.let { Text("${it.name} · ${MoneyText.format(it.amount)}", color = Palette.InkMuted) }
                    else Text(stringResource(R.string.costs_discard_detail), color = Palette.InkMuted)
                },
                confirmButton = {
                    TextButton(onClick = { if (delete) costs.deleteDraft() else costs.closeDraft() }) {
                        Text(stringResource(if (delete) R.string.costs_delete else R.string.costs_discard), color = Palette.Error)
                    }
                },
                dismissButton = { TextButton(onClick = ::stay) { Text(stringResource(R.string.costs_resume), color = Palette.Accent) } },
            )
        }
    }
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
                        if (costs.draft != null) costs.requestClose()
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
                ) { LensControls { CardContent(costs, current, book, live, geometry) } }
            },
            modifier = Modifier
                // Placed in the host's own pixels: this node fills it, the glass after it is only the current rectangle.
                .layout { measurable, constraints ->
                    geometry.hostW = constraints.maxWidth
                    geometry.hostH = constraints.maxHeight
                    val placeable = measurable.measure(Constraints())
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(geometry.left, geometry.top) }
                }
                .touchLens(still = { it.y > geometry.lettersFrom() })
                .solidToFinger()
                .matteGlass(
                    shape,
                    // A dense tint keeps the form legible as it grows out of the light menu.
                    tint = {
                        val to = if (overHouse && glass != null) Palette.GlassForm else Palette.GlassOpaque.copy(alpha = 1f)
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

    /** Below this height of the card letters are typed: no lens under those fingers. */
    var lettersFrom: () -> Float = { Float.POSITIVE_INFINITY }
}

/** A rounded rectangle whose corner is read at draw time (the morph's corner). */
private class CardShape(private val corner: () -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner().coerceAtMost(minOf(size.width, size.height) / 2f))))
}

/** The card's words, by progress: only once the glass is nearly the card (they leave in a closing card's first frames). */
internal fun cardContentAlpha(p: Float): Float = smoothstep((p - CARD_WORDS_FROM) / (1f - CARD_WORDS_FROM))

/** One receipt, with the amount, classification and target visible before saving. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardContent(costs: CostsViewModel, draft: CostDraft, book: com.buildplan.preview.costs.CostBook, live: Boolean, geometry: CardGeometry) {
    val choices = costs.choices
    val custom = book.customCategories
    val categoryName = draft.categoryKey?.let { categoryLabel(it, custom) }.orEmpty()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val context = androidx.compose.ui.platform.LocalContext.current
    // 1415: the card's own keyboard. A new cost opens on the amount's pad, as before.
    val desk = rememberSaveable(draft, saver = keyDeskSaver(draft)) {
        KeyDesk(draft, start = if (draft.editing == null) KeyTarget.AMOUNT else null, replacing = draft.amountText.isNotEmpty())
    }
    val dock = remember(desk) { KeyDockState(open = desk.target != null) }
    val aids = rememberKeyAids()
    val preference = remember(context) { KeyPreference(context) }
    val systemChosen = desk.systemAsked || preference.system
    val system = systemChosen || aids.needSystem
    val typing = CardTyping(desk, dock, system, onBuiltIn = if (aids.needSystem) null else { { desk.systemAsked = false; preference.system = false } })
    WatchClipboard(desk)
    androidx.compose.runtime.SideEffect {
        geometry.lettersFrom = { if (desk.target?.figures == false) dock.height - dock.pad else Float.POSITIVE_INFINITY }
    }
    val labels = CostCatalog.BUILT_IN.map { categoryLabel(it) } + custom.map { it.label }
    LaunchedEffect(desk, book, labels) {
        desk.words = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { KeyWords(book.recentNames(), labels) }
    }
    var picker by rememberSaveable(draft) { mutableStateOf<CostPicker?>(null) }
    fun showPicker(next: CostPicker?) {
        desk.close()
        focusManager.clearFocus()
        val opens = picker != next
        if (opens && next == CostPicker.CATEGORY) desk.clear(KeyTarget.SEARCH)
        picker = if (opens) next else null
    }
    androidx.activity.compose.BackHandler(enabled = picker != null) { showPicker(null) }
    // Back folds the pad away first.
    androidx.activity.compose.BackHandler(enabled = live && desk.target != null) { desk.close() }
    // The caret goes with the pad: none is left blinking in a field nothing writes into.
    LaunchedEffect(desk.target) {
        if (!system && (desk.target == null || desk.target == KeyTarget.AMOUNT)) focusManager.clearFocus()
    }
    // TalkBack or a hardware keyboard may come while a text is being written: the system's input takes over from the pad.
    LaunchedEffect(system) { if (system && desk.target != null && desk.target != KeyTarget.AMOUNT) desk.close() }
    // The system's keyboard, where the owner has it. Up or down, not how far: its slide must not compose the card again
    // at every frame. K1.8: put away (Back), it puts the typing away too — a field left focused under a hidden keyboard
    // brought it back at the next tap anywhere on the card.
    val imeInset = WindowInsets.ime
    val imeDensity = LocalDensity.current
    val imeUp by remember(imeInset, imeDensity) { androidx.compose.runtime.derivedStateOf { imeInset.getBottom(imeDensity) > 0 } }
    var imeWasUp by remember { mutableStateOf(imeUp) }
    LaunchedEffect(draft) { if (!system || desk.target != null) keyboard?.hide() }
    LaunchedEffect(imeUp) {
        if (system) {
            if (imeUp && !imeWasUp) desk.close()
            if (imeWasUp && !imeUp) focusManager.clearFocus()
        }
        imeWasUp = imeUp
    }
    val title = stringResource(if (draft.editing != null) R.string.costs_entry_edit else R.string.costs_entry_new)
    val every = remember(custom) { CostCatalog.ordered(emptyList(), custom) }
    val fields = remember { HashMap<CostPicker, androidx.compose.ui.layout.LayoutCoordinates>() }
    var card by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    KeyDock(desk, dock, spoken = aids.accessibility, onSystem = { always ->
        desk.systemAsked = true
        if (always) preference.system = true
        desk.close()
    }) {
    Box(Modifier.fillMaxWidth().onGloballyPositioned { card = it }) {
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
        val scroll = rememberScrollState()
        Column(
            Modifier
                .weight(1f, fill = false)
                .fadeContentBelowFold(scroll)
                .verticalScroll(scroll)
                .padding(horizontal = Space.l)
                .padding(top = Space.m, bottom = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            AmountField(draft, desk.target == KeyTarget.AMOUNT, Modifier.keyAnchor(dock, KeyTarget.AMOUNT)) {
                keyboard?.hide()
                picker = null
                if (desk.target == KeyTarget.AMOUNT) desk.close() else desk.open(KeyTarget.AMOUNT)
                if (system) focusManager.clearFocus()
            }
            NameLine(draft, book, typing)
            // The owner's own habit first; the works every house has make up the number while there is little of it.
            val recent = remember(book, every) {
                (book.frequentCategoryKeys() + USUAL_CATEGORIES).distinct().mapNotNull(every.associateBy { it.key }::get)
            }
            ClassificationSection(costs, draft, recent, every, picker, ::showPicker, fields::put)
            if (draft.editing == null) RecentTargets(draft, book, choices)
            TargetSection(draft, choices)
            SplitAmounts(draft, choices)
            val motion = LocalMotionPolicy.current
            val more = remember { BringIntoViewRequester() }
            var previouslyOpen by remember(draft) { mutableStateOf(draft.moreOpen) }
            LaunchedEffect(draft.moreOpen) {
                if (draft.moreOpen && !previouslyOpen) more.bringIntoView()
                previouslyOpen = draft.moreOpen
            }
            androidx.compose.animation.AnimatedVisibility(visible = draft.moreOpen, enter = motion.foldEnter(), exit = motion.foldExit()) {
                Column(Modifier.bringIntoViewRequester(more).padding(top = Space.xs)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.GlassRimLow))
                    Box(Modifier.padding(top = Space.m)) { MoreSection(draft, typing) }
                }
            }
        }
        // Derived: a figure or a letter composes the card's foot only when the hint or "Zapisz" changes with it.
        val hint by remember(draft, book) { derivedStateOf { cardHint(draft, book) } }
        val wrong by remember(draft, book) { derivedStateOf { hint == R.string.costs_limit || draft.amountInvalid || draft.quantityInvalid } }
        val canSave by remember(draft) { derivedStateOf { draft.canSave } }
        hint?.let { words -> Text(stringResource(words),
            modifier = Modifier.padding(horizontal = Space.l, vertical = Space.xs).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = if (wrong) Palette.Error else Palette.InkMutedOnGlass) }
            // In the hint's own place once nothing is missing: the next line of the same invoice.
            ?: if (draft.editing == null && canSave && !costs.readOnly) Row(
                Modifier.padding(horizontal = Space.s).heightIn(min = 44.dp).clip(RoundedCornerShape(Radius.control))
                    .clickable(role = Role.Button) { costs.saveDraft(categoryName, next = true) }.padding(horizontal = Space.s),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Icon(CostIcons.plus, null, tint = Palette.Accent, modifier = Modifier.size(Sizes.iconSmall))
                Text(stringResource(R.string.costs_save_next), color = Palette.Accent, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else Unit
        // The actions, outside the scroll: always in reach, also over the keyboard. A hairline says where the scroll ends.
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.GlassRimLow))
        Row(
            Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.m, top = Space.xs, bottom = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.xxs),
        ) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val compact = maxWidth / LocalDensity.current.fontScale < 90.dp
                MoreToggle(draft, compact, Modifier.widthIn(max = MORE_MAX_WIDTH))
            }
            if (draft.editing != null) {
                IconAction(CostIcons.trash, stringResource(R.string.costs_delete), tint = Palette.Error, onClick = { draft.deleteRequested = true })
                IconAction(ShellIcons.close, stringResource(R.string.costs_cancel), tint = Palette.Ink, onClick = costs::requestClose)
            } else {
                CardTextAction(stringResource(R.string.costs_cancel), color = Palette.Ink, onClick = costs::requestClose)
            }
            InkButton(
                stringResource(R.string.costs_save),
                onClick = { costs.saveDraft(categoryName) },
                enabled = hint == null && canSave && !costs.readOnly,
                // On glass a disabled action is an outline, not a dark hole in the pane.
                disabledContainer = Color.Transparent,
                disabledBorder = Palette.RuleEmpty,
                modifier = Modifier.widthIn(min = SAVE_MIN_WIDTH),
            )
        }
    }
    Box(Modifier.matchParentSize()) {
        PickerOverlay(picker, anchorBottom = { kind ->
            val field = fields[if (kind == CostPicker.CATEGORY) kind else CostPicker.TYPE]
            val on = card
            if (field?.isAttached != true || on?.isAttached != true) 0
            else on.localPositionOf(field, Offset(0f, field.size.height.toFloat())).y.roundToInt() + 4
        }, room = { if (desk.shown == KeyTarget.SEARCH) (dock.pad * dock.progress).roundToInt() else 0 }, close = { showPicker(null) }) { kind ->
            if (kind == CostPicker.CATEGORY) CategoryList(costs, draft, every, typing) { category -> draft.chooseCategory(category); showPicker(null) }
            else ClassificationOptions(draft, every.firstOrNull { it.key == draft.categoryKey }, kind) { showPicker(null) }
        }
    }
    }
    }
}

/** Which keyboard the card's fields are written with, and where its pad comes from. */
private class CardTyping(val desk: KeyDesk, val dock: KeyDockState, val system: Boolean, val onBuiltIn: (() -> Unit)?)

/** The pad and its field outlive a turned phone; the texts and carets do so in the draft. */
private fun keyDeskSaver(draft: CostDraft) = androidx.compose.runtime.saveable.listSaver<KeyDesk, Any?>(
    save = { listOf(it.target?.name, it.replaceAmount, it.systemAsked, it.search.text.toString()) },
    restore = { saved ->
        KeyDesk(draft, (saved[0] as String?)?.let(KeyTarget::valueOf), saved[1] as Boolean).also { desk ->
            desk.systemAsked = saved[2] as Boolean
            desk.search.setTextAndPlaceCursorAtEnd(saved[3] as String)
        }
    },
)

/** What still keeps the cost from being saved, in words; null when nothing does. */
private fun cardHint(draft: CostDraft, book: com.buildplan.preview.costs.CostBook): Int? = when {
    draft.amount?.let { !book.fits(it, draft.editing) } == true -> R.string.costs_limit
    draft.amountInvalid -> R.string.costs_amount_invalid
    draft.amount == null -> R.string.costs_missing_amount
    draft.categoryKey == null -> R.string.costs_missing_category
    draft.target == null -> R.string.costs_missing_target
    draft.quantityInvalid -> R.string.costs_quantity_invalid
    else -> null
}

/** Each chosen room's part of the amount, once there are two rooms and an amount. */
@Composable
private fun SplitAmounts(draft: CostDraft, choices: CostTargetChoices) {
    if (draft.shares.size < 2 || draft.amount == null) return
    val parts = draft.splitAmounts
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        draft.shares.forEachIndexed { index, share ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Box(Modifier.size(8.dp).background(RoomColors.of(index), CircleShape))
                Text(roomLabel(share.room, choices), Modifier.weight(1f), color = Palette.InkMutedOnGlass,
                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(MoneyText.format(parts[index]), color = Palette.Ink,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
            }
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

/** An action that is only a picture: a 48 dp target, its words for TalkBack ([description]). */
@Composable
private fun IconAction(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, tint: Color, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier
            .size(Sizes.touch)
            .clip(RoundedCornerShape(Radius.control))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) tint else tint.copy(alpha = DISABLED_ALPHA), modifier = Modifier.size(Sizes.icon))
    }
}

/**
 * "Więcej" (K1.9: in the actions' row, no longer a row of its own under the plans): quantity, kind, stage and note — what
 * only some costs have. A chevron says which way it folds; its state is said in words.
 */
@Composable
private fun MoreToggle(draft: CostDraft, compact: Boolean, modifier: Modifier = Modifier) {
    val open = draft.moreOpen
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Row(
        modifier
            .heightIn(min = Sizes.touch)
            .clip(RoundedCornerShape(Radius.control))
            .clickable(role = Role.Button) { draft.moreOpen = !open }
            .semantics(mergeDescendants = true) { stateDescription = state }
            .padding(horizontal = if (compact) Space.xs else Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xxs),
    ) {
        Text(
            stringResource(R.string.costs_more),
            style = MaterialTheme.typography.labelLarge,
            color = Palette.Ink,
            fontWeight = if (open) FontWeight.SemiBold else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!compact) Icon(
            ShellIcons.chevronUp,
            contentDescription = null,
            tint = Palette.InkMutedOnGlass,
            modifier = Modifier.size(Sizes.iconSmall).graphicsLayer { rotationZ = if (open) 180f else 0f },
        )
    }
}

/**
 * The line under a field, drawn like a dimension line on a drawing: a hairline with a short tick at each end. At
 * rest faint; while the field is being typed into, ink and twice as heavy (not mint: the mint means chosen or
 * measured, never focus); wrong, the error colour beside a caution mark and words.
 */
@Composable
internal fun DimensionLine(focused: Boolean, error: Boolean, ticks: Boolean, modifier: Modifier = Modifier) {
    val color = when {
        error -> glassError()
        focused -> glassInk()
        else -> if (LocalBrightGlass.current) glassInk().copy(alpha = 0.4f) else Palette.RuleEmpty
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
internal fun FieldProblem(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        Icon(ShellIcons.caution, contentDescription = null, tint = glassError(), modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = glassError(), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The amount — the hero of the card (K1.7). Large condensed tabular figures grouped while they are typed
 * ("12 450,00"), the unit set quieter right after them with "brutto" (K1.9: the field's name, once its own words at the
 * end of the line), standing on a dimension line; the day as a chip at the end of the same line (K1.9, was a field of
 * its own). The number keypad; only figures and one comma get in, at most two places after it. No outlined box.
 */
@Composable
private fun AmountField(draft: CostDraft, focused: Boolean, modifier: Modifier = Modifier, toggle: () -> Unit) {
    val label = stringResource(R.string.costs_amount)
    val problem = stringResource(R.string.costs_amount_invalid)
    val unit = MoneyText.symbol(draft.currency)
    val gross = stringResource(R.string.costs_amount_gross)
    val shown = groupAmount(draft.amountText).ifEmpty { "0" }
    val measurer = rememberTextMeasurer()
    val baseSize = amountSize(shown.length)
    val caret = rememberCaret(focused, draft.amountText)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        BoxWithConstraints(Modifier.weight(1f).heightIn(min = with(LocalDensity.current) { 44.sp.toDp() }), contentAlignment = Alignment.CenterStart) {
            // Reserve room for the unit even when Android scrolls a very long amount under the cursor.
            // Use the real width left by the date (including its year) and the user's current font scale.
            val density = LocalDensity.current
            fun widthOf(text: String, style: androidx.compose.ui.text.TextStyle) =
                with(density) { measurer.measure(text, style, maxLines = 1).size.width.toDp() }
            val unitWidth = widthOf(unit, Measure.amountUnit)
            val limit = (maxWidth - unitWidth - Space.s - 4.dp).coerceAtLeast(1.dp)
            // Android 14+ scales sp nonlinearly, so a width ratio cannot guarantee that the grosze fit.
            val style = remember(shown, limit, measurer) {
                val size = listOf(40.sp, 36.sp, 34.sp, 32.sp, 28.sp, 26.sp, 24.sp, 22.sp, 20.sp)
                    .firstOrNull { it <= baseSize && widthOf(shown, Measure.amount.copy(fontSize = it)) <= limit } ?: 18.sp
                Measure.amount.copy(fontSize = size, lineHeight = size * 1.1f)
            }
            val figure = widthOf(shown, style).coerceAtMost(limit)
            val showGross = figure + Space.s + unitWidth + Space.s + widthOf(gross, MaterialTheme.typography.labelMedium) + 2.dp <= maxWidth
            val unitLift = with(LocalDensity.current) { ((style.lineHeight.toPx() - Measure.amountUnit.lineHeight.toPx()) * 0.18f).toDp() }
            Column(Modifier.fillMaxWidth().heightIn(min = Sizes.touch)
                .clickable(role = Role.Button, onClick = toggle)
                .semantics {
                    contentDescription = label
                    stateDescription = shown + " " + unit
                    if (draft.amountInvalid) error(problem)
                    setText { input ->
                        draft.amountText = amountInput(input.text, draft.currency)
                        true
                    }
                }, verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Text(shown, style = style, color = if (draft.amountText.isEmpty()) Palette.InkMutedOnGlass else Palette.Ink,
                        maxLines = 1, modifier = Modifier.widthIn(max = limit).drawBehind {
                            if (caret.value) drawRect(Palette.Accent, Offset(size.width + 2.dp.toPx(), size.height * 0.14f), Size(2.dp.toPx(), size.height * 0.72f))
                        })
                    Text(unit, style = Measure.amountUnit, color = Palette.InkMutedOnGlass, maxLines = 1,
                        modifier = Modifier.offset(y = -unitLift))
                    if (showGross) Text(gross, style = MaterialTheme.typography.labelMedium,
                        color = Palette.InkMutedOnGlass, maxLines = 1, modifier = Modifier.offset(y = -unitLift))
                }
                DimensionLine(focused = focused, error = draft.amountInvalid, ticks = true, modifier = Modifier.padding(top = Space.xxs))
            }
        }
        DateChip(draft)
    }
}

/** Pure decimal entry. Never round an extra digit or turn overflow into a different amount. */
internal fun amountKey(raw: String, key: Char, currency: CurrencyCode): String {
    if (key == '⌫') return raw.dropLast(1)
    if (key == ',') return when {
        currency.minorUnitDigits == 0 || ',' in raw -> raw
        raw.isEmpty() -> "0,"
        else -> raw + ','
    }
    if (key !in '0'..'9') return raw
    val next = raw + key
    return if (Money.parse(next, currency) == null) raw else amountInput(next, currency)
}

/** The caret after the amount while its pad is up: half a second on, half off, on again with every key; no frames between. */
@Composable
private fun rememberCaret(writing: Boolean, text: String): androidx.compose.runtime.State<Boolean> {
    val on = remember { mutableStateOf(writing) }
    LaunchedEffect(writing, text) {
        on.value = writing
        while (writing) {
            kotlinx.coroutines.delay(CARET_MS)
            on.value = !on.value
        }
    }
    return on
}

/**
 * A plain field on glass (K1.7): its name small above, the words, a line under — the same grammar as a dock tile's
 * caption over its state. Replaces Material's outlined box, which on glass read as a form pasted onto the pane. K1.9:
 * [captionShown] false keeps the name for TalkBack only and the words in a 48 dp line (the name field: its placeholder
 * says what it is).
 */
@Composable
internal fun GlassField(
    value: String,
    onValueChange: (String) -> Unit,
    caption: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    problem: String? = null,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
    captionShown: Boolean = true,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val focus = remember { FocusRequester() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (captionShown) FIELD_MIN_HEIGHT else Sizes.touch)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { runCatching { focus.requestFocus() } },
        verticalArrangement = Arrangement.spacedBy(Space.xxs, Alignment.Bottom),
    ) {
        if (captionShown) {
            Text(caption, style = MaterialTheme.typography.labelMedium, color = if (focused) glassInk() else glassMuted(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 2,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = glassInk()),
            cursorBrush = SolidColor(glassInk()),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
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
                        Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = glassMuted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
 * K1.9: the name — one line, its placeholder saying what it is ("Nazwa, np. pustaki 25 cm"); a blank name takes the
 * category's. Earlier names appear as chips only while it is typed.
 */
@Composable
private fun NameLine(draft: CostDraft, book: com.buildplan.preview.costs.CostBook, typing: CardTyping) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        KeyField(
            typing.desk, typing.dock, KeyTarget.NAME,
            caption = stringResource(R.string.costs_name),
            system = typing.system,
            onBuiltIn = typing.onBuiltIn,
            placeholder = stringResource(R.string.costs_name_hint),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            interaction = interaction,
            captionShown = false,
        )
        // Under the system keyboard the earlier names stand here; the built-in one has them over its keys.
        if (typing.system && focused) NameSuggestions(draft, remember(book, draft.name) { book.nameSuggestions(draft.name) })
    }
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

/**
 * K1.9: the day as a chip at the end of the amount's line — a calendar leaf and "dziś" ("wczoraj", "8 gru", a year only
 * when not this year); a tap opens the calendar. TalkBack hears "Data" and the whole day.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateChip(draft: CostDraft) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()
    val short = when (draft.date) {
        today -> stringResource(R.string.costs_date_today_short)
        today.minusDays(1) -> stringResource(R.string.costs_date_yesterday)
        else -> shortDayText(draft.date, today)
    }
    val day = if (draft.date.year == today.year) dayOfYearText(draft.date) else dayText(draft.date)
    val full = if (draft.date == today) stringResource(R.string.costs_date_today, day) else day
    val caption = stringResource(R.string.costs_date)
    val change = stringResource(R.string.costs_date_change)
    val shape = RoundedCornerShape(Radius.pill)
    Row(
        Modifier
            .heightIn(min = Sizes.touch)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = change) { picking = true }
            .clearAndSetSemantics {
                contentDescription = caption
                stateDescription = full
                role = Role.Button
                onClick(label = change) { picking = true; true }
            }
            .padding(vertical = Space.xs)
            .border(1.dp, Palette.GlassRimHigh, shape)
            .padding(start = Space.s, end = Space.m, top = Space.xs, bottom = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        // Keep the entire earlier year and the grosze visible together at large text sizes.
        if (draft.date.year == today.year || LocalDensity.current.fontScale < 1.15f) {
            Icon(CostIcons.calendar, contentDescription = null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(Sizes.iconSmall))
        }
        Text(short, style = MaterialTheme.typography.labelLarge, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = DATE_CHIP_TEXT_MAX))
    }
    if (picking) {
        // The picker speaks UTC midnights; a cost's date is a calendar day with no zone, so it is read back in UTC.
        val state = rememberDatePickerState(initialSelectedDateMillis = draft.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            modifier = Modifier.touchLens(),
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

/** The accessory flag is independent of the selected category. Keep its meaning visible. */
@Composable
private fun MinorToggle(draft: CostDraft) {
    val on = draft.minor
    val words = stringResource(R.string.costs_minor)
    Row(
        Modifier
            .heightIn(min = Sizes.touch)
            .clip(RoundedCornerShape(Radius.control))
            .toggleable(value = on, role = Role.Checkbox, onValueChange = { draft.minor = it })
            .semantics { contentDescription = words }
            .background(if (on) Palette.AccentWash else Color.Transparent)
            .padding(horizontal = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (on) Icon(ShellIcons.check, null, tint = Palette.Accent, modifier = Modifier.size(Sizes.iconSmall))
        else EmojiGlyph(CategoryIcons.MINOR, size = Sizes.iconSmall)
        Text(stringResource(R.string.costs_form_minor_short), style = MaterialTheme.typography.labelMedium,
            color = if (on) Palette.Accent else Palette.InkMutedOnGlass, modifier = Modifier.clearAndSetSemantics { })
    }
}

private enum class CostPicker { CATEGORY, TYPE, STAGE }

/**
 * The open selector's list, laid over the card (1414, OWNER: "powinno się rozwinąć i przykryć coś, co jest pod spodem"):
 * it hangs from its field and covers what stands below, so nothing in the card moves. Too low on the card to hang, it
 * slides up over its field instead. A tap beside it, or Back, closes it. [room] is what the keyboard takes of the card's
 * foot while the list is searched: the list stands over it.
 */
@Composable
private fun PickerOverlay(open: CostPicker?, anchorBottom: (CostPicker) -> Int, room: () -> Int, close: () -> Unit, content: @Composable (CostPicker) -> Unit) {
    val policy = LocalMotionPolicy.current
    val grown = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(open) }
    if (open != null) shown = open
    LaunchedEffect(open) {
        if (open != null) {
            if (policy.reduced) grown.snapTo(1f) else grown.animateTo(1f, policy.morphOpen())
        } else {
            if (policy.reduced) grown.snapTo(0f) else grown.animateTo(0f, policy.morphClose())
            shown = null
        }
    }
    val kind = shown ?: return
    if (open != null) Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false).consume()
            do {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
            close()
        }
    }.clearAndSetSemantics { })
    val shape = RoundedCornerShape(Radius.tile)
    Box(
        Modifier
            .layout { measurable, constraints ->
                val side = Space.m.roundToPx()
                val foot = Space.s.roundToPx()
                val free = constraints.maxHeight - room()
                val list = measurable.measure(Constraints(
                    minWidth = constraints.maxWidth - 2 * side, maxWidth = constraints.maxWidth - 2 * side,
                    // It hangs where it opened: with the keys up it is shorter, not higher over the amount.
                    maxHeight = maxOf(free - foot - anchorBottom(kind), LEAST_LIST.roundToPx()).coerceAtMost(free - 2 * foot).coerceAtLeast(0),
                ))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    list.placeWithLayer(side, anchorBottom(kind).coerceAtMost(free - foot - list.height).coerceAtLeast(foot)) {
                        val p = grown.value.coerceIn(0f, 1f)
                        alpha = smoothstep(p / 0.4f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                        scaleY = 0.72f + 0.28f * p
                    }
                }
            }
            .solidToFinger()
            .matteGlass(shape, tint = Palette.GlassOpaque.copy(alpha = 1f), depth = Depth.panel)
            .padding(horizontal = Space.s, vertical = Space.xs),
    ) { content(kind) }
}

/** The search line and two choices: below this the list moves up instead of shrinking further. */
private val LEAST_LIST = 168.dp

/** One expanded selector at a time. A choice dismisses the keyboard and returns to the receipt. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassificationSection(
    costs: CostsViewModel,
    draft: CostDraft,
    recent: List<CostCategory>,
    every: List<CostCategory>,
    picker: CostPicker?,
    showPicker: (CostPicker?) -> Unit,
    /** Where the fields stand: a list hangs from its own (the type and the stage share a row). */
    onAnchor: (CostPicker, androidx.compose.ui.layout.LayoutCoordinates) -> Unit,
) {
    val open = picker == CostPicker.CATEGORY
    val caption = stringResource(R.string.costs_category)
    val value = draft.categoryKey?.let { categoryLabel(it, every.filterIsInstance<CostCategory.Custom>()) }
    val none = stringResource(R.string.costs_category_none)
    val state = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    val toggleWords = stringResource(if (open) R.string.costs_category_close else R.string.costs_category_open)
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Column(
                Modifier.weight(1f).heightIn(min = Sizes.touch)
                    .onGloballyPositioned { onAnchor(CostPicker.CATEGORY, it) }
                    .clickable(role = Role.Button, onClickLabel = toggleWords) { showPicker(CostPicker.CATEGORY) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = caption
                        stateDescription = "${value ?: none}, $state"
                    },
                verticalArrangement = Arrangement.Center,
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    val key = draft.categoryKey
                    if (key != null) CategoryGlyph(key) else Icon(ShellIcons.receipt, null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(22.dp))
                    Text(value ?: caption, style = MaterialTheme.typography.bodyLarge,
                        color = if (value != null) Palette.Ink else Palette.InkMutedOnGlass,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).clearAndSetSemantics { })
                    Icon(if (open) ShellIcons.chevronUp else ShellIcons.chevronDown, null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(Sizes.iconSmall))
                }
                DimensionLine(focused = open, error = false, ticks = false)
            }
            MinorToggle(draft)
        }
        // Nothing under the open list moves or leaves: the list lies over it ([PickerOverlay]).
        if (draft.categoryKey == null) BoxWithConstraints(Modifier.fillMaxWidth()) {
            // One fewer where a longer name would break in the middle of the word.
            val many = if (maxWidth / LocalDensity.current.fontScale < 290.dp) QUICK_CATEGORIES - 1 else QUICK_CATEGORIES
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (category in recent.take(many)) {
                val label = categoryLabel(category)
                val words = stringResource(R.string.costs_category_quick, label)
                CategoryTile(category.key, label, false, Modifier.weight(1f).semantics { contentDescription = words }) { draft.chooseCategory(category) }
            }
            CategoryTile(null, stringResource(R.string.costs_category_all), false, Modifier.weight(1f)) { showPicker(CostPicker.CATEGORY) }
            }
        }
        if (draft.categoryKey != null || draft.stageChosen || draft.typeChosen) {
            Row(Modifier.fillMaxWidth().onGloballyPositioned { onAnchor(CostPicker.TYPE, it) }, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                ClassificationField(stringResource(R.string.costs_type), stringResource(draft.type.labelRes()),
                    !draft.typeChosen, picker == CostPicker.TYPE, Modifier.weight(1f)) { showPicker(CostPicker.TYPE) }
                ClassificationField(stringResource(R.string.costs_stage), stringResource(draft.stage?.labelRes() ?: R.string.costs_stage_none),
                    !draft.stageChosen, picker == CostPicker.STAGE, Modifier.weight(1f)) { showPicker(CostPicker.STAGE) }
            }
        }
    }
}

/** A search result and a new category are distinct actions. Exact matches cannot be duplicated. */
@Composable
private fun CategoryList(costs: CostsViewModel, draft: CostDraft, every: List<CostCategory>, typing: CardTyping, choose: (CostCategory) -> Unit) {
    val query = typing.desk.search.text.toString()
    val labels = every.map { categoryLabel(it) }
    val visible = remember(every, labels, query) {
        every.filterIndexed { i, c -> CostCatalog.matches(c.key, labels[i], query) }
    }
    val create = remember(labels, query) {
        val key = CostCatalog.fold(query)
        key.isNotEmpty() && labels.none { CostCatalog.fold(it) == key }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(query) { scroll.scrollTo(0) }
    Column {
        val hint = stringResource(R.string.costs_form_search)
        KeyField(typing.desk, typing.dock, KeyTarget.SEARCH, caption = hint, system = typing.system, onBuiltIn = typing.onBuiltIn,
            captionShown = false, placeholder = hint,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done))
        Column(Modifier.fillMaxWidth().heightIn(max = CATEGORY_LIST_MAX)
            .fadeContentBelowFold(scroll).verticalScroll(scroll).selectableGroup()) {
            // Three beside each other: the whole catalogue is two short pulls, not a ladder of names.
            for (row in visible.chunked(TILES_IN_ROW)) Row(Modifier.fillMaxWidth().padding(bottom = Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                for (category in row) CategoryTile(category.key, categoryLabel(category), draft.categoryKey == category.key, Modifier.weight(1f)) { choose(category) }
                repeat(TILES_IN_ROW - row.size) { Box(Modifier.weight(1f)) }
            }
            if (create) {
                Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).clickable(role = Role.Button) {
                    costs.addCategory(query.trim())?.let(choose)
                }.padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Icon(CostIcons.plus, null, tint = Palette.Accent, modifier = Modifier.size(Sizes.iconSmall))
                    Text(stringResource(R.string.costs_form_create, query.trim()), style = MaterialTheme.typography.bodyLarge, color = Palette.Accent)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.GlassRimLow))
    }
}

/** One category: its picture over its name; the chosen one is washed and outlined. Without a [key]: the way to all of them. */
@Composable
private fun CategoryTile(key: String?, label: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.control)
    Column(
        modifier.heightIn(min = 60.dp).clip(shape)
            .background(if (chosen) Palette.AccentWash else Palette.Ink.copy(alpha = 0.06f))
            .then(if (chosen) Modifier.border(1.5.dp, Palette.Accent, shape) else Modifier)
            .selectable(selected = chosen, role = if (key == null) Role.Button else Role.RadioButton, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (key != null) CategoryGlyph(key, 20.dp) else Icon(ShellIcons.grid, null, tint = Palette.Accent, modifier = Modifier.size(20.dp))
        Text(label, color = if (key == null) Palette.Accent else Palette.Ink, style = MaterialTheme.typography.labelSmall, fontWeight = if (chosen) FontWeight.SemiBold else null,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Where the last bills went, each a touch away: a second bill for the same room is not looked for on the plan. */
@Composable
private fun RecentTargets(draft: CostDraft, book: com.buildplan.preview.costs.CostBook, choices: CostTargetChoices) {
    // The house and the yard have their own switch below.
    val places = remember(book, choices) {
        book.recentTargets().filter { it is CostTarget.Storey || it is CostTarget.Rooms }
            .map { if (it is CostTarget.Rooms) choices.plan.resolveTarget(it) else it }
            .filter { t -> t !is CostTarget.Rooms || t.rooms.all { choices.plan.resolve(it) != null } }.distinct().take(RECENT_TARGETS)
    }
    if (places.isEmpty()) return
    ChoiceRow {
        for (place in places) {
            val label = targetText(place, choices)
            val words = stringResource(R.string.costs_target_again, label)
            PillChip(label, selected = draft.target == place, onClick = { draft.chooseTarget(place) }, modifier = Modifier.widthIn(max = 220.dp).semantics { contentDescription = words })
        }
    }
}

private const val RECENT_TARGETS = 5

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
                    onClick = { draft.chooseKind(k) },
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
                // no plan to write the share on: a chosen room's chip carries it ([SharePlace.CHIP])
                val share = draft.shares.getOrNull(order)?.takeIf { picked.size >= 2 }
                val words = stringResource(R.string.costs_room_with_area, room.label, stringResource(R.string.costs_area, areaText(room.areaM2)))
                PillChip(
                    if (share != null) "$words ${stringResource(R.string.costs_percent, sharePercentText(share.basisPoints, draft.equalRoomCount))}" else words,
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
    if (picked.size >= 2) SplitBar(draft, choices)
}

/** One picture segment of an [IconSegmented] control: its picture, and its words for TalkBack. */
private class IconSegment(val icon: androidx.compose.ui.graphics.vector.ImageVector, val words: String, val selected: Boolean, val onClick: () -> Unit)

/**
 * K1.9: exclusive choices as pictures only — "Cały dom" (the house's section) and "Na zewnątrz" (a tree) — in one outlined
 * track, each 48 dp. The chosen one carries the mint wash, the mint picture and a check in its corner (never the colour
 * alone); TalkBack hears its words and "zaznaczone" as a radio button's state. None may be chosen (the plans hold it).
 */
@Composable
private fun IconSegmented(segments: List<IconSegment>, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radius.control)
    Row(
        modifier
            .height(Sizes.touch)
            .clip(shape)
            .border(1.dp, Palette.GlassRimHigh, shape)
            .selectableGroup(),
    ) {
        segments.forEachIndexed { i, seg ->
            if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(Palette.GlassRimHigh))
            Box(
                Modifier
                    .width(ICON_SEGMENT_WIDTH)
                    .fillMaxHeight()
                    .selectable(selected = seg.selected, role = Role.RadioButton, onClick = seg.onClick)
                    .semantics { contentDescription = seg.words }
                    .background(if (seg.selected) Palette.AccentWash else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(seg.icon, contentDescription = null, tint = if (seg.selected) Palette.Accent else Palette.Ink, modifier = Modifier.size(Sizes.icon))
                if (seg.selected) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(3.dp).size(13.dp).background(Palette.Accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(ShellIcons.check, contentDescription = null, tint = Palette.OnAccent, modifier = Modifier.size(10.dp))
                    }
                }
            }
        }
    }
}

/**
 * Where a chosen room's share is written, once (K1.9, OWNER on APK 1394: "the per cents are on the plan, don't repeat them
 * under the slider"): on its plan, as the room's badge; only a room no plan can show carries it on its chip. The split
 * bar never writes per cents (TalkBack hears them in its state).
 */
internal enum class SharePlace { PLAN_BADGE, CHIP }

internal fun sharePlace(onPlan: Boolean): SharePlace = if (onPlan) SharePlace.PLAN_BADGE else SharePlace.CHIP

/**
 * K1.5, laid out again in K1.6, K1.7 and K1.9: what a cost is for. Every storey's plan at once, two side by side at one
 * scale across the card's whole width, drawn on the card's glass (K1.9: no paper, no storey names): a tap on a room picks
 * it, a tap on a storey's exterior walls that whole storey. Under them one row: the two picture segments "Cały dom" |
 * "Na zewnątrz" and, once two rooms or more are chosen, the split bar — its per cents are on the plans. While the whole
 * house or the outside is chosen the plans step back (dimmed, still live — a tap on a room is the way back). Two fingers
 * zoom one plan (K1.9: the stacked layout and its button are gone — the plans are larger and zoom).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanTargetSection(draft: CostDraft, choices: CostTargetChoices) {
    val plan = choices.plan
    val shares = draft.shares
    val rooms = draft.targetKind == TargetKind.ROOMS
    val onPlans = draft.targetKind == TargetKind.ROOMS || draft.targetKind == TargetKind.STOREY
    val colorOf = shares.mapIndexed { i, s -> s.room.identity to i }.toMap()
    val motion = LocalMotionPolicy.current
    val plansAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (onPlans) 1f else PLANS_ASIDE_ALPHA,
        motion.settle(),
        label = "plans",
    )
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        PlanGrid(widths = plan.storeys.map { plan.frameOf(it).width.toFloat() }, depth = plan.frame.depth.toFloat()) { index, mapModifier ->
            val storey = plan.storeys[index]
            val storeyKey = plan.storeyKeyOf(storey.levelId) ?: "LEVEL#${storey.levelIndex}"
            val storeyName = storeyLabel(choices.storey(storeyKey) ?: storeyChoiceOf(storey))
            val wholeStorey = draft.targetKind == TargetKind.STOREY && draft.storeyKey == storeyKey
            val onStorey = plan.regionsOn(storey.levelId)
            CostPlanPicker(
                plan = plan,
                storey = storey,
                storeyName = storeyName,
                labels = onStorey.associate { it.id to regionLabel(it, choices, short = true) },
                spokenLabels = onStorey.associate { it.id to regionLabel(it, choices) },
                selection = PlanSelection(
                    regions = if (!rooms) emptyMap() else shares.mapNotNull { s ->
                        val region = plan.resolve(s.room) ?: return@mapNotNull null
                        region.id to (RoomColors.of(colorOf.getValue(s.room.identity)) to s.basisPoints)
                    }.toMap(),
                    storey = wholeStorey,
                    equalRoomCount = draft.equalRoomCount,
                ),
                onRegion = { draft.toggleRoom(it.ref) },
                onStorey = { draft.toggleStorey(storeyKey) },
                modifier = mapModifier.graphicsLayer { alpha = plansAlpha },
                compact = true,
            )
        }
        // Chosen rooms no plan shows (gone from the model): named with their share — the one place it is written.
        if (rooms) {
            val lost = shares.filter { s -> sharePlace(plan.resolve(s.room) != null) == SharePlace.CHIP }
            if (lost.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    for (s in lost) {
                        val words = "${roomLabel(s.room, choices)} ${stringResource(R.string.costs_percent, sharePercentText(s.basisPoints, draft.equalRoomCount))}"
                        PillChip(words, selected = true, onClick = { draft.toggleRoom(s.room) }, role = Role.Checkbox, dot = RoomColors.of(colorOf.getValue(s.room.identity)))
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            IconSegmented(
                listOf(
                    IconSegment(ShellIcons.layerAll, stringResource(R.string.costs_target_house), draft.targetKind == TargetKind.HOUSE) { draft.chooseKind(TargetKind.HOUSE) },
                    IconSegment(CostIcons.tree, stringResource(R.string.costs_target_outside), draft.targetKind == TargetKind.OUTSIDE) { draft.chooseKind(TargetKind.OUTSIDE) },
                ),
            )
            if (rooms && shares.size >= 2) {
                SplitBar(draft, choices, Modifier.weight(1f))
            } else {
                val selection = draft.target?.let { targetText(it, choices) } ?: stringResource(R.string.costs_missing_target)
                Text(
                    if (onPlans) selection else stringResource(R.string.costs_target_hint, selection),
                    style = MaterialTheme.typography.labelMedium,
                    color = Palette.InkMutedOnGlass,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * The storeys' plans, two to a row across the card's whole width (K1.9: they bleed into the card's side padding, a small
 * gap between them). K1.10: each cell is as wide as its own storey ([planRowCells]) at one shared scale and height, so a
 * narrower storey leaves no empty strip and both plans grow into the width it frees.
 */
@Composable
private fun PlanGrid(widths: List<Float>, depth: Float, cell: @Composable (index: Int, mapModifier: Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().bleed(PLAN_BLEED)) {
        val density = LocalDensity.current
        val rows = widths.indices.chunked(PLAN_COLUMNS)
        val available = maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(PLAN_GAP)) {
            for (row in rows) {
                val cells = with(density) {
                    planRowCells(
                        widths = row.map { widths[it] },
                        depth = depth,
                        availablePx = available.toPx(),
                        gapPx = PLAN_GAP.toPx(),
                        padPx = PLAN_PAD.toPx(),
                        maxHeightPx = PLAN_MAX_HEIGHT.toPx(),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PLAN_GAP, Alignment.CenterHorizontally)) {
                    row.forEachIndexed { k, i ->
                        val c = cells[k]
                        cell(i, with(density) { Modifier.width(c.width.toDp()).height(c.height.toDp()) })
                    }
                }
            }
        }
    }
}

/** One plan's cell on screen, in pixels. */
internal data class PlanCell(val width: Float, val height: Float)

/**
 * K1.10: the plans of one row share one scale (metres per pixel) and one height; each takes the width its own storey
 * needs (+ [padPx] each side), so a storey without the garage leaves no empty strip and the freed width enlarges both.
 * The scale is the largest at which the row fits [availablePx] and no plan is taller than [maxHeightPx].
 */
internal fun planRowCells(widths: List<Float>, depth: Float, availablePx: Float, gapPx: Float, padPx: Float, maxHeightPx: Float): List<PlanCell> {
    if (widths.isEmpty()) return emptyList()
    val w = widths.map { maxOf(it, 0.5f) }
    val d = maxOf(depth, 0.5f)
    val free = availablePx - gapPx * (w.size - 1) - 2 * padPx * w.size
    val scale = maxOf(0f, minOf(free / w.sum(), (maxHeightPx - 2 * padPx) / d))
    val h = d * scale + 2 * padPx
    return w.map { PlanCell(it * scale + 2 * padPx, h) }
}

/** Widen a child by [by] on each side, past its parent's padding (the plans use the card's whole width). */
private fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val px = by.roundToPx()
    val wide = constraints.copy(
        minWidth = (constraints.minWidth + 2 * px).coerceAtMost(constraints.maxWidth + 2 * px),
        maxWidth = constraints.maxWidth + 2 * px,
    )
    val placeable = measurable.measure(wide)
    layout(constraints.maxWidth, placeable.height) { placeable.place(-px, 0) }
}

/** A plan storey as a storey choice, for its name when the choices do not list it. */
private fun storeyChoiceOf(s: com.buildplan.preview.costs.StoreyPlan) =
    com.buildplan.preview.costs.StoreyChoice(key = "LEVEL#${s.levelIndex}", role = null, levelIndex = s.levelIndex, levelLabel = s.levelLabel.ifBlank { null })

/** What TalkBack hears as the split's state: every room with its share and its amount, in the bar's order. */
internal fun shareStateText(described: List<String>): String = described.joinToString("; ")

/**
 * The split (K1.9): only the bar of the rooms' colours with draggable borders, and a picture button "Po równo" — no per
 * cents under it: each room's share is written on its plan. TalkBack hears the bar as "Podział kwoty" with every room's
 * share and amount as its state, and moves a room's share by 1 % with two actions per room.
 */
@Composable
private fun SplitBar(draft: CostDraft, choices: CostTargetChoices, modifier: Modifier = Modifier) {
    val shares = draft.shares
    val parts = draft.splitAmounts
    val title = stringResource(R.string.costs_split_title)
    val described = shares.mapIndexed { i, s ->
        stringResource(R.string.costs_share_described, roomLabel(s.room, choices), stringResource(R.string.costs_percent, sharePercentText(s.basisPoints, draft.equalRoomCount)), MoneyText.format(parts[i]))
    }
    val actions = shares.flatMapIndexed { i, s ->
        val name = roomLabel(s.room, choices)
        listOf(
            CustomAccessibilityAction(stringResource(R.string.costs_share_more_room, name)) { draft.nudgeShare(i, 100); true },
            CustomAccessibilityAction(stringResource(R.string.costs_share_less_room, name)) { draft.nudgeShare(i, -100); true },
        )
    }
    val state = shareStateText(described)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        ShareBar(
            shares.map { it.basisPoints },
            shares.indices.map { RoomColors.of(it) },
            onChange = { draft.setShareBasisPoints(it) },
            modifier = Modifier.weight(1f).semantics {
                contentDescription = title
                stateDescription = state
                customActions = actions
            },
        )
        val equal = draft.splitIsEqual
        // Already equal: shown, not offered (a button that does nothing is not a button).
        IconAction(CostIcons.equalSplit, stringResource(R.string.costs_split_equal), tint = Palette.Ink, enabled = !equal, onClick = { draft.equalShares() })
    }
}

/**
 * The colour bar. Each border between two rooms is a handle; dragging it moves only those two rooms' shares, in
 * whole per cent, held between its neighbours. Two borders on one spot (a room at 0 %) are told apart by the
 * direction of the drag: leftwards takes the left one, rightwards the right one, so a room squeezed to nothing can
 * always be opened again. K1.7: a slimmer bar on a faint track; each handle an ink grip with a dark rim.
 */
@Composable
private fun ShareBar(shares: List<Int>, colors: List<Color>, onChange: (List<Int>) -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(shares)
    val change by rememberUpdatedState(onChange)
    val density = LocalDensity.current
    val handleReach = with(density) { (Sizes.touch / 2).toPx() }
    BoxWithConstraints(modifier.fillMaxWidth().height(Sizes.touch)) {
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

/** Quantity describes the invoice. The owner always enters the total amount. */
@Composable
private fun MoreSection(draft: CostDraft, typing: CardTyping) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.l)) {
        // The units belong to the figure: the pad comes out from under both.
        Column(Modifier.keyAnchor(typing.dock, KeyTarget.QUANTITY), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            KeyField(
                typing.desk, typing.dock, KeyTarget.QUANTITY,
                caption = stringResource(R.string.costs_quantity),
                system = typing.system,
                onBuiltIn = typing.onBuiltIn,
                anchored = false,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                problem = if (draft.quantityInvalid) stringResource(R.string.costs_quantity_invalid) else null,
            )
            ChoiceRow {
                for (u in QuantityUnit.entries) PillChip(stringResource(u.labelRes()), selected = draft.unit == u, onClick = { draft.unit = if (draft.unit == u) null else u })
            }
            if (!draft.quantityInvalid) Text(stringResource(R.string.costs_form_quantity_hint),
                style = MaterialTheme.typography.bodySmall, color = Palette.InkMutedOnGlass)
        }
        KeyField(
            typing.desk, typing.dock, KeyTarget.NOTE,
            caption = stringResource(R.string.costs_note),
            system = typing.system,
            onBuiltIn = typing.onBuiltIn,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}

/** Equal prominence for the two values that determine the expense breakdown. */
@Composable
private fun ClassificationField(
    caption: String, value: String, automatic: Boolean, expanded: Boolean, modifier: Modifier, toggle: () -> Unit,
) {
    val state = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    Row(modifier.heightIn(min = Sizes.touch).clickable(role = Role.Button, onClick = toggle)
        .semantics(mergeDescendants = true) { stateDescription = state },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        Column(Modifier.weight(1f)) {
            Text(if (automatic) stringResource(R.string.costs_form_suggested, caption) else caption,
                color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.labelMedium)
            Text(value, color = Palette.Ink, style = MaterialTheme.typography.bodyMedium)
        }
        Icon(if (expanded) ShellIcons.chevronUp else ShellIcons.chevronDown, null, tint = Palette.InkMutedOnGlass,
            modifier = Modifier.size(Sizes.iconSmall))
    }
}

@Composable
private fun ClassificationOptions(draft: CostDraft, category: CostCategory?, picker: CostPicker, close: () -> Unit) {
    val scroll = androidx.compose.runtime.key(picker) { rememberScrollState() }
    Column(Modifier.fillMaxWidth().heightIn(max = CATEGORY_LIST_MAX)
        .fadeContentBelowFold(scroll).verticalScroll(scroll).selectableGroup()) {
        @Composable fun option(words: String, checked: Boolean, choose: () -> Unit) {
            Row(Modifier.fillMaxWidth().selectable(checked, role = Role.RadioButton) { choose(); close() }
                .heightIn(min = Sizes.touch).padding(horizontal = Space.xs),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(words, Modifier.weight(1f), color = if (checked) Palette.Accent else Palette.Ink,
                    style = MaterialTheme.typography.bodyMedium, fontWeight = if (checked) FontWeight.SemiBold else null)
                if (checked) Icon(ShellIcons.check, null, tint = Palette.Accent, modifier = Modifier.size(Sizes.iconSmall))
            }
        }
        if (picker == CostPicker.TYPE) {
            val suggestion = stringResource(draft.suggestedType.labelRes())
            option(stringResource(R.string.costs_form_automatic, suggestion), !draft.typeChosen) { draft.chooseType(null) }
            for (type in CostType.entries) {
                option(stringResource(type.labelRes()), draft.typeChosen && draft.type == type) { draft.chooseType(type) }
            }
        } else {
            val suggestion = stringResource(draft.suggestedStage?.labelRes() ?: R.string.costs_stage_none)
            option(stringResource(R.string.costs_form_automatic, suggestion), !draft.stageChosen) { draft.suggestStage(category) }
            for (stage in listOf(null) + ConstructionStageKey.entries) {
                option(stringResource(stage?.labelRes() ?: R.string.costs_stage_none), draft.stageChosen && draft.stage == stage) { draft.chooseStage(stage) }
            }
        }
    }
}

/** One row of choices that scrolls sideways, faded at the cut end so it never looks complete. */
@Composable
private fun ChoiceRow(content: @Composable () -> Unit) {
    val row = rememberScrollState()
    Row(Modifier.fillMaxWidth().fadeContentPastEnd(row).horizontalScroll(row), horizontalArrangement = Arrangement.spacedBy(Space.xs)) { content() }
}

/** Only normalize unambiguous amounts. Leave invalid input visible and unsaveable for correction. */
private val dottedThousands = Regex("""[0-9]{1,3}(?:[.][0-9]{3})+,[0-9]{1,2}""")
internal fun amountInput(typed: String, currency: CurrencyCode = CurrencyCode.PLN): String {
    val raw = Money.withoutCurrencyLabel(typed, currency)
    // Reject a repeated currency suffix before the numeric parser can strip it again.
    if (raw.any { it.isLetter() || it == '€' }) return typed
    if (raw.isEmpty()) return ""
    val compact = if (dottedThousands.matches(raw)) raw.replace(".", "") else raw
    val normalized = compact.replace(" ", "").replace(" ", "").replace(" ", "").replace('.', ',')
    if (normalized == ",") return "0,"
    if (Money.parse(compact, currency) == null) return typed
    val whole = normalized.substringBefore(',').trimStart('0').ifEmpty { "0" }
    return whole + if (',' in normalized) "," + normalized.substringAfter(',') else ""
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

/** "8 grudnia" — a day of this year needs no year. */
private fun dayOfYearText(date: LocalDate): String = java.time.format.DateTimeFormatter.ofPattern("d MMMM", com.buildplan.preview.PRODUCT_LOCALE).format(date)

/** The date chip's short day: "8 gru", with the year only when it is not this year's. */
internal fun shortDayText(date: LocalDate, today: LocalDate): String =
    java.time.format.DateTimeFormatter.ofPattern(if (date.year == today.year) "d MMM" else "d MMM yyyy", com.buildplan.preview.PRODUCT_LOCALE).format(date).trimEnd('.')

/** The narrow no-break space between thousands of an amount being typed. */
private const val GROUP_SPACE = '\u202F'

/** The open category list's height: five and a half rows, so it is plain that it scrolls. */
private val CATEGORY_LIST_MAX = 320.dp

/** Latest named choices, shown only before the category is set. */
private const val QUICK_CATEGORIES = 4
private const val TILES_IN_ROW = 3

/** What stands on the card before the owner has a habit of their own. */
private val USUAL_CATEGORIES = listOf("walls", "electrical", "water_sewage", "roof", "transport")

/** The date chip's day never takes more than this of the amount's line. */
private val DATE_CHIP_TEXT_MAX = 112.dp

/** The card's width on a wide window: a readable column, not the whole tablet. */
private val CARD_MAX_WIDTH = 600.dp

/** A field's height: caption, one line of words, its line — at least a touch target and a breath. */
internal val FIELD_MIN_HEIGHT = 56.dp

/** The ticks at the ends of the amount's dimension line. */
private val DIMENSION_TICK = 8.dp

/** Half of the amount caret's blink. */
private const val CARET_MS = 500L

/** "Zapisz" is never narrower than this: the one action of the card reads as the one action. */
private val SAVE_MIN_WIDTH = 88.dp

/** The split bar's height (K1.7: 14 dp, was 20 — a measure, not a slab). */
private val SHARE_BAR_HEIGHT = 14.dp

/** A picture segment's width ("Cały dom", "Na zewnątrz"). */
private val ICON_SEGMENT_WIDTH = 52.dp

/** K1.9: the plans, two to a row, reach this far into the card's side padding, with this gap between them. */
private val PLAN_BLEED = 10.dp
private val PLAN_GAP = 6.dp

/** Must equal the picker's own margin round the house (CostPlanView PAD), so the cell's scale is the drawing's. */
private val PLAN_PAD = 4.dp
private const val PLAN_COLUMNS = 2

/** A plan cell is never taller than this (a deep house), so the card still fits a phone unscrolled. */
private val PLAN_MAX_HEIGHT = 230.dp

/** How far the plans step back while the whole house or the outside is chosen. */
private const val PLANS_ASIDE_ALPHA = 0.5f

/** A picture action that cannot act now is drawn at this alpha. */
private const val DISABLED_ALPHA = 0.38f

/** "Więcej" takes at most this much of the actions' row (an ellipsis at a large font scale, never pushing "Zapisz" off). */
private val MORE_MAX_WIDTH = 132.dp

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
