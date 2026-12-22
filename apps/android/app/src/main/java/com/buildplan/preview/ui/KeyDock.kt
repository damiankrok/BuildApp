package com.buildplan.preview.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Where the pad stands in the card and how far it is out (1415). The pad comes out from under the field being written,
 * widens and settles at the card's foot; what stood there gives way to it, and the card's glass keeps its size and place.
 */
@Stable
internal class KeyDockState(open: Boolean) {
    val out = Animatable(if (open) 1f else 0f)
    /** How far the card's contents are raised, so a field low on the card stays over the pad. */
    val lift = Animatable(0f)

    private var body: LayoutCoordinates? = null
    private val anchors = HashMap<KeyTarget, LayoutCoordinates>()
    private val bottoms = mutableStateMapOf<KeyTarget, Float>()
    var height by mutableFloatStateOf(0f)
        private set
    var pad by mutableFloatStateOf(0f)
        private set
    var width = 0f
        private set
    private var measuredHeight = 0f
    private var measuredPad = 0f

    /** From the dock's measuring; state is written only when it changed, and never read there. */
    fun measured(width: Int, height: Int, pad: Int) {
        this.width = width.toFloat()
        if (measuredHeight != height.toFloat()) { measuredHeight = height.toFloat(); this.height = measuredHeight }
        if (measuredPad != pad.toFloat()) { measuredPad = pad.toFloat(); this.pad = measuredPad }
    }

    val progress: Float get() = out.value.coerceIn(0f, 1f)

    /** The contents themselves; a field placed before them is measured again against them. */
    fun contents(at: LayoutCoordinates) {
        body = at
        for ((target, field) in anchors) if (field.isAttached) anchor(target, field)
    }

    /** A field's foot in the contents as they lie unraised. */
    fun anchor(target: KeyTarget, at: LayoutCoordinates) {
        anchors[target] = at
        val on = body ?: return
        if (!on.isAttached || !at.isAttached) return
        val y = on.localPositionOf(at, Offset(0f, at.size.height.toFloat())).y
        if (bottoms[target] != y) bottoms[target] = y
    }

    fun wantedLift(target: KeyTarget?, margin: Float): Float {
        // The category list makes room for the pad by itself.
        if (target == null || target == KeyTarget.SEARCH || height == 0f) return 0f
        val foot = bottoms[target] ?: return 0f
        return (foot + margin - (height - pad)).coerceIn(0f, pad)
    }

    /** The pad's rectangle in the card, from a line under [target]'s field to its place at the foot. */
    fun plate(target: KeyTarget): Rect {
        val p = progress
        val end = Rect(0f, height - pad, width, height)
        if (p >= 1f) return end
        val on = body
        val at = anchors[target]
        val start = if (on?.isAttached == true && at?.isAttached == true) {
            val corner = on.localPositionOf(at, Offset.Zero)
            val y = corner.y + at.size.height - lift.value
            Rect(corner.x, y, corner.x + at.size.width, y)
        } else {
            Rect(0f, height, width, height)
        }
        return Rect(lerp(start.left, end.left, p), lerp(start.top, end.top, p), lerp(start.right, end.right, p), lerp(start.bottom, end.bottom, p))
    }
}

/** Marks a field (with whatever must stay in view beside it) as the place the pad comes out from under. */
internal fun Modifier.keyAnchor(dock: KeyDockState, target: KeyTarget): Modifier = onGloballyPositioned { dock.anchor(target, it) }

/**
 * The card's contents with the pad docked over their foot. Only drawing and placing follow the motion: the contents are
 * composed and measured once, and the card grows only where the pad and one field would not fit into it at all.
 */
@Composable
internal fun KeyDock(desk: KeyDesk, dock: KeyDockState, spoken: Boolean, onSystem: (always: Boolean) -> Unit, contents: @Composable () -> Unit) {
    val policy = LocalMotionPolicy.current
    val open = desk.target != null
    LaunchedEffect(open) {
        when {
            policy.reduced -> dock.out.snapTo(if (open) 1f else 0f)
            open -> dock.out.animateTo(1f, policy.morphOpen())
            else -> dock.out.animateTo(0f, policy.morphClose())
        }
    }
    val margin = with(androidx.compose.ui.platform.LocalDensity.current) { Space.m.toPx() }
    val lift by remember(desk, dock, margin) { derivedStateOf { dock.wantedLift(desk.target, margin) } }
    LaunchedEffect(lift) {
        if (policy.reduced) dock.lift.snapTo(lift)
        else dock.lift.animateTo(lift, spring(Spring.DampingRatioNoBouncy, if (open) MotionPolicy.MORPH_OPEN_STIFFNESS else MotionPolicy.MORPH_CLOSE_STIFFNESS, 0.5f))
    }
    val seen by remember(desk, dock) { derivedStateOf { desk.target != null || dock.out.value > 0f } }
    Layout(
        content = {
            Box(
                Modifier.drawWithContent {
                    if (dock.progress <= 0f) {
                        drawContent()
                    } else {
                        // The pad is the card's own glass: what it covers is not drawn under it.
                        val hole = dock.plate(desk.shown)
                        clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) { this@drawWithContent.drawContent() }
                    }
                },
            ) {
                Box(Modifier.offset { IntOffset(0, -dock.lift.value.roundToInt()) }.onGloballyPositioned(dock::contents)) { contents() }
            }
            if (seen) {
                KeyPad(
                    desk, onSystem, spoken,
                    Modifier
                        .solidToFinger()
                        .graphicsLayer {
                            val plate = dock.plate(desk.shown)
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = plate.left
                            translationY = plate.top - (dock.height - dock.pad)
                            scaleX = if (dock.width > 0f) plate.width / dock.width else 1f
                            scaleY = if (dock.pad > 0f) plate.height / dock.pad else 1f
                            alpha = smoothstep((dock.progress - 0.2f) / 0.6f)
                        },
                )
            }
        },
        modifier = Modifier.drawBehind {
            if (dock.progress <= 0f) return@drawBehind
            val plate = dock.plate(desk.shown)
            val p = dock.progress
            val corner = CornerRadius(lerp(Radius.control.toPx(), Radius.tile.toPx(), p))
            val line = 1.dp.toPx()
            // Drawn past the card's foot, so only its upper corners are round there; the card's own clip ends it.
            val size = Size(plate.width, plate.height + corner.y * p)
            clipRect(top = plate.top) {
                drawRoundRect(Palette.Ink, plate.topLeft, size, corner, alpha = 0.03f)
                drawRoundRect(Palette.GlassRimHigh, plate.topLeft, size, corner, alpha = lerp(1f, 0.55f, p), style = Stroke(line))
            }
        },
    ) { nodes, constraints ->
        val low = constraints.maxHeight
        val strip = KeyPadSize.strip.roundToPx() + KeyPadSize.foot.roundToPx()
        val row = ((low - strip - LEAST_VIEW.roundToPx()) / 4).coerceIn(KeyPadSize.rowLow.roundToPx(), KeyPadSize.row.roundToPx())
        val pad = strip + 4 * row
        val body = nodes[0].measure(constraints.copy(minHeight = 0))
        val needed = minOf(pad + LEAST_VIEW.roundToPx(), low)
        val height = if (needed > body.height) lerp(body.height.toFloat(), needed.toFloat(), dock.progress).roundToInt() else body.height
        dock.measured(body.width, height, pad)
        val keys = nodes.getOrNull(1)?.measure(Constraints.fixed(body.width, pad))
        layout(body.width, height) {
            body.place(0, 0)
            keys?.place(0, height - pad)
        }
    }
}

/**
 * A text field of the cost card (1415). Written with the built-in keyboard: it has the caret, selection and paste menu
 * of any text field, but the system keyboard is refused at the source ([NoSystemKeyboard]). With [system] it is the
 * plain field it was until 1414.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun KeyField(
    desk: KeyDesk,
    dock: KeyDockState,
    target: KeyTarget,
    caption: String,
    system: Boolean,
    /** The way back to the built-in keyboard; null where the system's input is needed, not chosen. */
    onBuiltIn: (() -> Unit)?,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    captionShown: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    problem: String? = null,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
    /** False where a larger block with the field in it is the anchor. */
    anchored: Boolean = true,
) {
    val state = desk.fieldOf(target) ?: return
    val focus = remember { FocusRequester() }
    val focused by interaction.collectIsFocusedAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val limits = remember(target) { FieldLimits(target) }
    val writing = desk.target == target
    // The first word on focus is always "not focused": only a focus that was here and left closes the pad.
    var had by remember { mutableStateOf(false) }
    // The pad was restored with the card (a turned phone), or came here from another field: the caret follows it.
    LaunchedEffect(writing) { if (writing && !focused) runCatching { focus.requestFocus() } }
    LaunchedEffect(system) {
        if (system && focused) {
            // The field asks for the system keyboard again in the next frame, now under no refusal.
            withFrameNanos { }
            keyboard?.show()
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .then(if (anchored) Modifier.keyAnchor(dock, target) else Modifier)
            .heightIn(min = if (captionShown) FIELD_MIN_HEIGHT else Sizes.touch)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { runCatching { focus.requestFocus() } },
        verticalArrangement = Arrangement.spacedBy(Space.xxs, Alignment.Bottom),
    ) {
        if (captionShown) {
            Text(caption, style = MaterialTheme.typography.labelMedium, color = if (focused) Palette.Ink else Palette.InkMutedOnGlass,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            InterceptPlatformTextInput(if (system) AllowSystemKeyboard else NoSystemKeyboard) {
                CompositionLocalProvider(LocalSoftwareKeyboardController provides if (system) keyboard else SilentKeyboard) {
                    BasicTextField(
                        state = state,
                        inputTransformation = limits,
                        lineLimits = if (target.lines) TextFieldLineLimits.MultiLine(2, NOTE_LINES) else TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.Ink),
                        cursorBrush = SolidColor(if (system) Palette.Ink else Palette.Accent),
                        keyboardOptions = keyboardOptions,
                        interactionSource = interaction,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focus)
                            .onFocusChanged {
                                val left = had && !it.isFocused
                                had = it.isFocused
                                when {
                                    // The system's input serves this field: no pad stays up for another.
                                    system -> if (it.isFocused) desk.close()
                                    it.isFocused -> desk.open(target)
                                    left && desk.target == target -> desk.close()
                                }
                            }
                            .semantics {
                                contentDescription = caption
                                if (problem != null) error(problem)
                            },
                        decorator = { inner ->
                            Box(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
                                if (placeholder != null && state.text.isEmpty()) {
                                    Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = Palette.InkMutedOnGlass, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                inner()
                            }
                        },
                    )
                }
            }
            if (focused || writing) {
                if (system && onBuiltIn != null) {
                    FieldMark(KeyboardMark, stringResource(R.string.keys_built_in)) {
                        onBuiltIn()
                        keyboard?.hide()
                        scope.launch { desk.open(target) }
                    }
                }
                val filled by remember(state) { derivedStateOf { state.text.isNotEmpty() } }
                if (filled) FieldMark(ShellIcons.close, stringResource(R.string.keys_clear)) { desk.clear(target) }
            }
        }
        DimensionLine(focused = focused || writing, error = problem != null, ticks = false)
        if (problem != null) FieldProblem(problem, Modifier.padding(top = Space.xxs).clearAndSetSemantics { })
    }
}

/** A small mark at a field's end. As wide as a finger, and no taller than the field's line, so it moves nothing. */
@Composable
private fun FieldMark(icon: ImageVector, words: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = Sizes.touch, height = 40.dp)
            .clip(RoundedCornerShape(Radius.control))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = words },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(Sizes.iconSmall))
    }
}

/** The app's own keyboard, as the way back to it from the system's. */
private val KeyboardMark: ImageVector by lazy {
    ImageVector.Builder(name = "Keyboard", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(3f, 6f); lineTo(21f, 6f); lineTo(21f, 18f); lineTo(3f, 18f); close()
            moveTo(7f, 10f); lineTo(7.1f, 10f)
            moveTo(12f, 10f); lineTo(12.1f, 10f)
            moveTo(17f, 10f); lineTo(17.1f, 10f)
            moveTo(8f, 14f); lineTo(16f, 14f)
        }
        .build()
}

/** What stays in view over the pad at the very least: one field and a breath. */
private val LEAST_VIEW = 92.dp

/** A long note scrolls in its field instead of pushing the card about. */
private const val NOTE_LINES = 5
