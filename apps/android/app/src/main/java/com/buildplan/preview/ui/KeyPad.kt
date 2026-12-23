package com.buildplan.preview.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The pad's measures; every pad has the same, so turning one into another moves nothing around it. */
internal object KeyPadSize {
    val strip = Sizes.touch
    val row = 50.dp
    /** The least a row shrinks to where the window is low (a phone on its side). */
    val rowLow = 38.dp
    val foot = 8.dp
    val side = 5.dp
    val gapY = 5.dp
}

/** One thing in the strip over the keys. */
private class StripItem(val kind: Kind, val label: String, val left: Float, val right: Float, val offer: KeyOffer? = null) {
    enum class Kind { SYSTEM, OFFER, PASTE, DONE }
}

/**
 * The built-in keyboard (1415): the strip of offers and four rows of keys, drawn as one canvas with its own hit
 * testing. The keys look and press like the amount's pad has since 1412; letters, signs and figures are three boards of
 * the same size, and a board turns into another by each key moving out of the old one's place.
 *
 * A letter is written when the finger lifts — or as soon as another finger comes down, so quick typing with two thumbs
 * loses nothing. Nothing here composes while the owner types: the canvas redraws, and the field.
 */
@Composable
internal fun KeyPad(
    desk: KeyDesk,
    /** The small key for the system keyboard, where the field is a text. */
    onSystem: (always: Boolean) -> Unit,
    /** Per-key nodes for accessibility services (Switch Access, TalkBack on the amount); left out when none runs. */
    spoken: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val context = LocalContext.current
    val policy = LocalMotionPolicy.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val type = MaterialTheme.typography
    val done = stringResource(R.string.amount_done)
    val pasteWord = stringResource(R.string.keys_paste)
    val replaceWords = stringResource(R.string.amount_replace)
    val always = stringResource(R.string.keys_system_always)
    val spaceWord = stringResource(R.string.keys_space)
    val accent = glassAction()
    val tones = PadTones(glassInk(), glassMuted(), accent, accent.copy(alpha = Palette.AccentWash.alpha))
    val art = remember(measurer, density, type, tones) { PadArt(measurer, density.density, type.titleLarge, type.bodyMedium, type.labelLarge, done, spaceWord, tones) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val board = desk.board
    val last = remember { arrayOfNulls<PadBoard>(1) }
    val turn = remember(board) { PadTurn(if (desk.fresh || policy.reduced) null else last[0], board).also { last[0] = board } }
    LaunchedEffect(turn) { if (turn.from != null) turn.progress.animateTo(1f, policy.settle()) }
    val grid = remember(board, size, density) {
        if (size.width == 0) null else with(density) { gridOf(board, size) }
    }
    val before = remember(turn, size, density) { turn.from?.takeIf { size.width > 0 }?.let { with(density) { gridOf(it, size) } } }
    val strip = remember(desk, art, size) {
        derivedStateOf { if (size.width == 0) emptyList() else stripOf(desk, art, size.width.toFloat(), pasteWord) }
    }
    val scope = rememberCoroutineScope()
    val press = remember(policy.reduced) { PadPress(policy.reduced, scope) }
    val said = LocalTouchSound.current
    val touches = remember(desk, press, view, said) { PadTouches(desk, press, view) { said(Touch.KEY) } }
    touches.grid = grid
    touches.strips = strip
    touches.stripHeight = with(density) { KeyPadSize.strip.toPx() }
    touches.dp = density.density
    touches.always = always
    touches.onSystem = onSystem
    touches.onPaste = { clipboardText(context)?.let(desk::paste) }
    LaunchedEffect(board) { touches.boardChanged() }
    // The letters' shapes are laid out in small steps while the first pad is already up, so turning into them is one frame's work.
    LaunchedEffect(art) {
        for (keys in (PadBoards.LETTERS.keys + PadBoards.SIGNS.keys).chunked(5)) {
            kotlinx.coroutines.delay(WARM_STEP_MS)
            for (key in keys) { art.of(key, upper = true); art.of(key, upper = false) }
        }
    }

    Box(modifier.onSizeChanged { size = it }) {
        Canvas(Modifier.fillMaxSize().pointerInput(touches) { with(touches) { listen() } }) {
            press.tick
            val g = grid ?: return@Canvas
            val head = KeyPadSize.strip.toPx()
            val t = if (turn.from == null) 1f else turn.progress.value
            drawStrip(strip.value, press, art, head, if (desk.replaceAmount && desk.shown == KeyTarget.AMOUNT) replaceWords else null)
            translate(top = head) { drawBoard(g, before, turn, t, press, art, desk) }
            touches.popover?.let { drawPopover(it, touches.popoverChoice, art, desk.shift != Shift.OFF) }
        }
        if (spoken && grid != null) SpokenKeys(desk, grid, strip, onSystem) { touches.onPaste() }
    }
}

private fun androidx.compose.ui.unit.Density.gridOf(board: PadBoard, size: IntSize) = PadGrid(
    board, size.width.toFloat(), size.height - KeyPadSize.strip.toPx(), KeyPadSize.side.toPx(), KeyPadSize.foot.toPx(),
    gapX = (if (board === PadBoards.FIGURES) 6.dp else 4.dp).toPx(), gapY = KeyPadSize.gapY.toPx(),
)

/** One board giving way to another: for each new key, the old key it comes out of. */
@Stable
private class PadTurn(val from: PadBoard?, val to: PadBoard) {
    val progress = Animatable(if (from == null) 1f else 0f)
    private var sources: IntArray? = null

    fun source(i: Int, before: PadGrid, now: PadGrid): Int {
        val known = sources ?: IntArray(now.count) { before.at(now.centerX(it), now.centerY(it)) }.also { sources = it }
        return known[i]
    }
}

// ---------------------------------------------------------------------------------------------------------------- touch

/** How strongly each key is lit: full while a finger is on it, then gone within [FADE_MS]. Plain arrays, one tick. */
@Stable
private class PadPress(private val reduced: Boolean, private val scope: CoroutineScope) {
    private val glow = FloatArray(MOST_KEYS)
    private val held = IntArray(MOST_KEYS)
    var tick by mutableIntStateOf(0)
        private set
    private var fading: Job? = null

    fun of(i: Int): Float = glow[i]

    fun down(i: Int) {
        held[i]++
        glow[i] = 1f
        tick++
    }

    fun up(i: Int) {
        if (held[i] > 0) held[i]--
        if (held[i] == 0) { if (reduced) glow[i] = 0f else if (fading?.isActive != true) fading = scope.launch { fade() } }
        tick++
    }

    /** Another board: its keys start unlit. */
    fun clear() {
        glow.fill(0f)
        held.fill(0)
        tick++
    }

    /** Runs only while something is still dimming; a key let go meanwhile is taken along. */
    private suspend fun fade() {
        var then = withFrameNanos { it }
        do {
            withFrameNanos { now ->
                val step = (now - then) / 1e6f / FADE_MS
                then = now
                for (i in glow.indices) if (held[i] == 0 && glow[i] > 0f) glow[i] = (glow[i] - step).coerceAtLeast(0f)
                tick++
            }
        } while (glow.indices.any { held[it] == 0 && glow[it] > 0f })
    }

    private companion object {
        const val FADE_MS = 140f
    }
}

/** The small choice over a held key: its [labels], one of them lit under the finger. */
private class PadPopover(val key: Int, val labels: List<String>, val left: Float, val top: Float, val cell: Float, val height: Float, val foot: Float)

@Stable
private class PadTouches(private val desk: KeyDesk, private val press: PadPress, private val view: View, private val tap: () -> Unit) {
    var grid: PadGrid? = null
    lateinit var strips: State<List<StripItem>>
    private val strip: List<StripItem> get() = strips.value
    var stripHeight = 0f
    var dp = 1f
    var always = ""
    var onSystem: (Boolean) -> Unit = {}
    var onPaste: () -> Unit = {}

    var popover by mutableStateOf<PadPopover?>(null)
        private set
    var popoverChoice by mutableIntStateOf(0)
        private set

    private enum class Phase { PENDING, REPEAT, CARET, POPOVER, SPENT }

    /** A finger on the pad: the key (or, from [STRIP] on, the strip item) it is on and what it has become. */
    private class Finger(val id: PointerId, var slot: Int, var x: Float, var y: Float, var since: Long) {
        var phase = Phase.PENDING
        var nextAt = Long.MAX_VALUE
        var repeats = 0
        var lit = true
    }

    private val fingers = ArrayList<Finger>(4)
    private var shiftAt = 0L

    suspend fun PointerInputScope.listen() {
        awaitPointerEventScope {
            try {
                while (true) {
                    val due = fingers.minOfOrNull { it.nextAt } ?: Long.MAX_VALUE
                    val event = if (due == Long.MAX_VALUE) awaitPointerEvent()
                    else withTimeoutOrNull((due - SystemClock.uptimeMillis()).coerceAtLeast(1L)) { awaitPointerEvent() }
                    if (event == null) {
                        held(SystemClock.uptimeMillis())
                        continue
                    }
                    for (c in event.changes) {
                        val finger = fingers.firstOrNull { it.id == c.id }
                        when {
                            c.changedToDown() -> down(c.id, c.position, c.uptimeMillis)
                            finger == null -> Unit
                            // A gesture taken away by the system arrives as an "up" already consumed: nothing is typed.
                            c.changedToUpIgnoreConsumed() -> { if (!c.isConsumed) lift(finger, c.uptimeMillis); drop(finger) }
                            else -> move(finger, c.position, c.uptimeMillis)
                        }
                        c.consume()
                    }
                }
            } finally {
                while (fingers.isNotEmpty()) drop(fingers.last())
            }
        }
    }

    private fun slotAt(p: Offset): Int {
        if (p.y < stripHeight) return strip.indexOfFirst { p.x >= it.left && p.x < it.right }.let { if (it < 0) NOTHING else STRIP + it }
        return grid?.at(p.x, p.y - stripHeight) ?: NOTHING
    }

    private fun keyOf(slot: Int): PadKey? = if (slot in 0 until STRIP) grid?.board?.keys?.getOrNull(slot) else null

    private fun down(id: PointerId, at: Offset, now: Long) {
        // Rollover: the key under the first thumb is written before the second one's.
        for (f in fingers) if (f.phase == Phase.PENDING || f.phase == Phase.POPOVER) { lift(f, now); f.phase = Phase.SPENT; dim(f) }
        val slot = slotAt(at)
        if (slot == NOTHING) return
        val finger = Finger(id, slot, at.x, at.y, now)
        fingers += finger
        press.down(slot)
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        tap()
        val key = keyOf(slot)
        when {
            key?.role == KeyRole.BACKSPACE -> {
                finger.phase = Phase.REPEAT
                finger.nextAt = if (desk.backspace()) now + REPEAT_AFTER_MS else Long.MAX_VALUE
            }
            holds(slot) -> finger.nextAt = now + LONG_PRESS_MS
        }
    }

    /** Whether a long press on it offers anything. */
    private fun holds(slot: Int): Boolean =
        if (slot >= STRIP) strip.getOrNull(slot - STRIP)?.kind == StripItem.Kind.SYSTEM else keyOf(slot)?.variants?.isNotEmpty() == true

    private fun move(finger: Finger, at: Offset, now: Long) {
        when (finger.phase) {
            Phase.PENDING -> {
                val key = keyOf(finger.slot)
                if (key?.role == KeyRole.SPACE) {
                    if (abs(at.x - finger.x) > CARET_SLOP * dp) {
                        finger.phase = Phase.CARET
                        finger.x = at.x
                    }
                    return
                }
                val slot = slotAt(at)
                if (slot == finger.slot) return
                if (abs(at.x - finger.x) < SLIDE_SLOP * dp && abs(at.y - finger.y) < SLIDE_SLOP * dp) return
                dim(finger)
                // A finger that landed a key too far may slide to the right one; the pad's own keys only let go.
                if (key?.role in WRITING && keyOf(slot)?.role in WRITING) {
                    finger.slot = slot
                    finger.x = at.x
                    finger.y = at.y
                    finger.lit = true
                    press.down(slot)
                    finger.nextAt = if (holds(slot)) now + LONG_PRESS_MS else Long.MAX_VALUE
                } else {
                    finger.phase = Phase.SPENT
                    finger.nextAt = Long.MAX_VALUE
                }
            }
            Phase.CARET -> {
                val steps = ((at.x - finger.x) / (CARET_STEP * dp)).toInt()
                if (steps != 0) {
                    finger.x += steps * CARET_STEP * dp
                    if (desk.moveCaret(steps)) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            Phase.POPOVER -> popover?.let { p ->
                val next = if (at.y > p.foot) -1 else ((at.x - p.left) / p.cell).toInt().coerceIn(0, p.labels.size - 1)
                if (next != popoverChoice) {
                    popoverChoice = next
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            Phase.REPEAT, Phase.SPENT -> Unit
        }
    }

    /** A held finger's time has come: the popover of a letter, or the next of backspace's repeats. */
    private fun held(now: Long) {
        for (f in fingers) {
            if (f.nextAt > now) continue
            f.nextAt = Long.MAX_VALUE
            if (f.phase == Phase.REPEAT) {
                f.repeats++
                val word = f.repeats > WORDS_AFTER
                if (desk.backspace(word)) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    f.nextAt = now + backspacePause(f.repeats)
                }
            } else if (f.phase == Phase.PENDING) {
                val g = grid ?: continue
                f.phase = Phase.POPOVER
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                popoverChoice = 0
                popover = if (f.slot >= STRIP) {
                    val item = strip.getOrNull(f.slot - STRIP) ?: continue
                    PadPopover(f.slot, listOf(always), item.left + 4 * dp, stripHeight - 2 * dp, POPOVER_WIDE * dp, POPOVER_HEIGHT * dp, stripHeight + 2 * POPOVER_HEIGHT * dp)
                } else {
                    val labels = g.board.keys[f.slot].variants
                    val cell = POPOVER_CELL * dp
                    val edge = 4 * dp
                    val left = (g.centerX(f.slot) - cell / 2).coerceIn(edge, (g.width - edge - cell * labels.size).coerceAtLeast(edge))
                    val top = stripHeight + g.top[f.slot] - (POPOVER_HEIGHT + 6) * dp
                    PadPopover(f.slot, labels, left, top.coerceAtLeast(2 * dp), cell, POPOVER_HEIGHT * dp, stripHeight + g.bottom[f.slot] + g.bottom[0])
                }
            }
        }
    }

    /** The finger lifts (or another comes down): what it was on is written. */
    private fun lift(finger: Finger, now: Long) {
        val slot = finger.slot
        when (finger.phase) {
            Phase.PENDING -> {
                if (slot >= STRIP) {
                    val item = strip.getOrNull(slot - STRIP) ?: return
                    when (item.kind) {
                        StripItem.Kind.SYSTEM -> onSystem(false)
                        StripItem.Kind.OFFER -> item.offer?.let(desk::take)
                        StripItem.Kind.PASTE -> onPaste()
                        StripItem.Kind.DONE -> desk.close()
                    }
                    return
                }
                val key = keyOf(slot) ?: return
                if (key.role == KeyRole.SHIFT) {
                    desk.shift(again = now - shiftAt < DOUBLE_TAP_MS)
                    shiftAt = now
                } else {
                    desk.type(key)
                }
            }
            Phase.POPOVER -> {
                val chosen = popoverChoice
                popover = null
                if (slot >= STRIP) { if (chosen >= 0) onSystem(true) }
                else keyOf(slot)?.let { desk.type(it, it.variants.getOrNull(chosen)) }
            }
            Phase.REPEAT, Phase.CARET, Phase.SPENT -> Unit
        }
    }

    private fun drop(finger: Finger) {
        if (finger.phase == Phase.POPOVER) popover = null
        dim(finger)
        fingers.remove(finger)
    }

    private fun dim(finger: Finger) {
        if (finger.lit) press.up(finger.slot)
        finger.lit = false
        finger.nextAt = Long.MAX_VALUE
    }

    /** The keys have changed under the fingers (letters to signs): a finger still down belongs to none of them. */
    fun boardChanged() {
        for (f in fingers) { f.phase = Phase.SPENT; dim(f) }
        popover = null
        press.clear()
    }

    private companion object {
        val WRITING = setOf(KeyRole.LETTER, KeyRole.SIGN, KeyRole.UNIT, KeyRole.FIGURE)
        const val LONG_PRESS_MS = 340L
        const val DOUBLE_TAP_MS = 320L
        const val REPEAT_AFTER_MS = 380L
        /** After this many repeats of a held backspace whole words go. */
        const val WORDS_AFTER = 18
        const val SLIDE_SLOP = 10f
        const val CARET_SLOP = 10f
        const val CARET_STEP = 9f
        const val POPOVER_CELL = 44f
        const val POPOVER_WIDE = 132f
        const val POPOVER_HEIGHT = 46f
    }
}

/** The pause before a held backspace's next bite: from 95 ms down to 35, then words at a readable pace. */
internal fun backspacePause(repeats: Int): Long = if (repeats > 18) 130L else (95L - repeats * 5L).coerceAtLeast(35L)

// -------------------------------------------------------------------------------------------------------------- drawing

/** The pad's lettering and marks, measured once for a density and font scale and kept. */
/** What the keys are written with: light on dark glass, dark on bright glass. */
private data class PadTones(val ink: Color, val muted: Color, val accent: Color, val wash: Color)

private class PadArt(
    private val measurer: TextMeasurer,
    val dp: Float,
    title: TextStyle,
    body: TextStyle,
    label: TextStyle,
    val done: String,
    val space: String,
    val tones: PadTones,
) {
    private val figure = title.copy(fontFeatureSettings = "tnum")
    private val letter = title.copy(fontWeight = FontWeight.Medium, fontSize = 21.sp)
    private val sign = title.copy(fontWeight = FontWeight.Medium, fontSize = 20.sp, fontFeatureSettings = "tnum")
    private val unit = label.copy(fontSize = 16.sp)
    private val word = label
    private val small = label.copy(fontSize = 12.sp)
    val offer = body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium)

    private val known = HashMap<String, TextLayoutResult>(96)
    private val offers = object : LinkedHashMap<String, TextLayoutResult>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TextLayoutResult>?) = size > 40
    }

    fun of(key: PadKey, upper: Boolean): TextLayoutResult? = when (key.role) {
        KeyRole.LETTER -> letter(if (upper) key.text.uppercase(PRODUCT_LOCALE) else key.text)
        KeyRole.SIGN -> known.getOrPut(key.text) { measurer.measure(key.text, sign, maxLines = 1) }
        KeyRole.FIGURE -> known.getOrPut("#" + key.text) { measurer.measure(key.text, figure, maxLines = 1) }
        KeyRole.UNIT -> known.getOrPut(key.text) { measurer.measure(key.text, unit, maxLines = 1) }
        KeyRole.LAYER -> known.getOrPut(key.text) { measurer.measure(key.text, word, maxLines = 1) }
        KeyRole.DONE -> known.getOrPut(done) { measurer.measure(done, word, maxLines = 1) }
        KeyRole.SPACE -> known.getOrPut(space) { measurer.measure(space, small, maxLines = 1) }
        KeyRole.SHIFT, KeyRole.BACKSPACE, KeyRole.ENTER -> null
    }

    fun letter(text: String) = known.getOrPut(text) { measurer.measure(text, letter, maxLines = 1) }

    /** One line of the strip, cut with an ellipsis at [width]. */
    fun offer(text: String, width: Int = Int.MAX_VALUE): TextLayoutResult = offers.getOrPut("$width $text") {
        measurer.measure(text, offer, overflow = TextOverflow.Ellipsis, maxLines = 1,
            constraints = if (width == Int.MAX_VALUE) Constraints() else Constraints(maxWidth = width.coerceAtLeast(1)))
    }

    private fun path(build: Path.() -> Unit) = Path().apply(build)
    private fun Path.at(x: Float, y: Float) = moveTo(x * dp, y * dp)
    private fun Path.to(x: Float, y: Float) = lineTo(x * dp, y * dp)

    val stroke = Stroke(1.7f * dp, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val shift = path { at(0f, -8f); to(8f, 0f); to(4f, 0f); to(4f, 6f); to(-4f, 6f); to(-4f, 0f); to(-8f, 0f); close() }
    val lock = path { at(-4f, 9.5f); to(4f, 9.5f) }
    val backspace = path {
        at(-10f, 0f); to(-4.5f, -6.5f); to(9f, -6.5f); to(9f, 6.5f); to(-4.5f, 6.5f); close()
        at(-0.5f, -2.7f); to(4.9f, 2.7f); at(4.9f, -2.7f); to(-0.5f, 2.7f)
    }
    val enter = path { at(8f, -6f); to(8f, 1.5f); to(-7f, 1.5f); at(-2.5f, -3f); to(-7f, 1.5f); to(-2.5f, 6f) }
    val system = path {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(-10f * dp, -6.5f * dp, 10f * dp, 6.5f * dp, CornerRadius(2.5f * dp)))
        for (x in floatArrayOf(-6f, -2f, 2f, 6f)) { at(x, -2.2f); to(x + 0.1f, -2.2f) }
        at(-4f, 2.6f); to(4f, 2.6f)
    }
}

private fun stripOf(desk: KeyDesk, art: PadArt, width: Float, pasteWord: String): List<StripItem> {
    val dp = art.dp
    val items = ArrayList<StripItem>(5)
    if (desk.shown.figures) {
        val w = art.offer(art.done).size.width + 36 * dp
        items += StripItem(StripItem.Kind.DONE, art.done, width - w, width)
        return items
    }
    val from = STRIP_SYSTEM * dp
    items += StripItem(StripItem.Kind.SYSTEM, "", 0f, from)
    val offers = desk.offers
    val words = (if (desk.offersPaste) listOf(pasteWord) else emptyList()) + offers.map { it.shown }
    if (words.isEmpty()) return items
    val room = width - from - 6 * dp
    val most = room * 0.62f
    val wanted = words.map { minOf(art.offer(it).size.width + 24 * dp, most) }
    var count = 0
    var sum = 0f
    while (count < minOf(wanted.size, KeyWords.OFFERS) && (count == 0 || sum + wanted[count] <= room)) sum += wanted[count++]
    val extra = (room - sum) / count
    var x = from
    for (i in 0 until count) {
        val right = x + wanted[i] + extra
        val paste = desk.offersPaste && i == 0
        items += StripItem(if (paste) StripItem.Kind.PASTE else StripItem.Kind.OFFER, words[i], x, right,
            if (paste) null else offers[if (desk.offersPaste) i - 1 else i])
        x = right
    }
    return items
}

private fun DrawScope.drawStrip(strip: List<StripItem>, press: PadPress, art: PadArt, height: Float, message: String?) {
    val middle = height / 2
    strip.forEachIndexed { i, item ->
        val glow = press.of(STRIP + i)
        if (glow > 0f) {
            drawRoundRect(art.tones.ink, Offset(item.left + 2.dp.toPx(), 6.dp.toPx()), Size(item.right - item.left - 4.dp.toPx(), height - 12.dp.toPx()),
                CornerRadius(10.dp.toPx()), alpha = 0.16f * glow)
        }
        val center = (item.left + item.right) / 2
        when (item.kind) {
            StripItem.Kind.SYSTEM -> translate(center, middle) { drawPath(art.system, art.tones.muted, alpha = 0.8f, style = art.stroke) }
            else -> {
                val text = art.offer(item.label, (item.right - item.left - 16.dp.toPx()).roundToInt())
                val color = if (item.kind == StripItem.Kind.OFFER) art.tones.ink else art.tones.accent
                drawText(text, color, Offset(center - text.size.width / 2f, middle - text.size.height / 2f))
            }
        }
        if (item.kind == StripItem.Kind.OFFER && i > 1) {
            drawRect(art.tones.ink, Offset(item.left, middle - 9.dp.toPx()), Size(1.dp.toPx(), 18.dp.toPx()), alpha = 0.14f)
        }
    }
    if (message != null) {
        val room = (strip.firstOrNull()?.left ?: size.width) - 20.dp.toPx()
        val text = art.offer(message, room.roundToInt())
        drawText(text, art.tones.muted, Offset(14.dp.toPx(), middle - text.size.height / 2f))
    }
}

private fun DrawScope.drawBoard(now: PadGrid, before: PadGrid?, turn: PadTurn, t: Float, press: PadPress, art: PadArt, desk: KeyDesk) {
    val turning = before != null && t < 1f
    val upper = desk.shift != Shift.OFF
    val corner = CornerRadius((if (now.board === PadBoards.FIGURES) 14.dp else 12.dp).toPx())
    if (turning && before != null) {
        val away = 1f - smoothstep(t / 0.55f)
        if (away > 0f) for (i in 0 until before.count) {
            val key = before.board.keys[i]
            drawKeyPlate(key, before.left[i], before.top[i], before.right[i], before.bottom[i], corner, 0f, art.tones, away, Shift.OFF)
            drawKeyFace(key, before.centerX(i), before.centerY(i), before.right[i] - before.left[i], art, away * away, upper, Shift.OFF)
        }
    }
    val shown = if (turning) smoothstep(t / 0.8f) else 1f
    val words = if (turning) smoothstep((t - 0.3f) / 0.7f) else 1f
    for (i in 0 until now.count) {
        val key = now.board.keys[i]
        var l = now.left[i]
        var tp = now.top[i]
        var r = now.right[i]
        var b = now.bottom[i]
        if (turning && before != null) {
            // Out of the old key that stood here: several small keys leave one large, or many meet in one.
            val s = turn.source(i, before, now)
            l = lerp(before.left[s], l, t)
            r = lerp(before.right[s], r, t)
            tp = lerp(before.top[s], tp, t)
            b = lerp(before.bottom[s], b, t)
        }
        drawKeyPlate(key, l, tp, r, b, corner, press.of(i), art.tones, shown, desk.shift)
        drawKeyFace(key, (l + r) / 2, (tp + b) / 2, r - l, art, words, upper, desk.shift)
    }
}

private fun DrawScope.drawKeyPlate(key: PadKey, l: Float, t: Float, r: Float, b: Float, corner: CornerRadius, glow: Float, tones: PadTones, alpha: Float, shift: Shift) {
    val at = Offset(l, t)
    val size = Size(r - l, b - t)
    val quiet = when (key.role) {
        KeyRole.BACKSPACE, KeyRole.LAYER, KeyRole.ENTER -> true
        KeyRole.SHIFT -> shift == Shift.OFF
        KeyRole.FIGURE -> key.text == ","
        else -> false
    }
    if (key.role == KeyRole.DONE) drawRoundRect(tones.wash, at, size, corner, alpha = alpha)
    val rest = if (quiet) 0.035f else if (key.role == KeyRole.DONE) 0f else 0.085f
    drawRoundRect(tones.ink, at, size, corner, alpha = (rest + PRESSED * glow) * alpha)
}

private fun DrawScope.drawKeyFace(key: PadKey, x: Float, y: Float, width: Float, art: PadArt, alpha: Float, upper: Boolean, shift: Shift) {
    if (alpha <= 0f) return
    when (key.role) {
        KeyRole.SHIFT -> translate(x, y) {
            val on = shift != Shift.OFF
            if (on) drawPath(art.shift, art.tones.ink, alpha = alpha, style = Fill)
            drawPath(art.shift, if (on) art.tones.ink else art.tones.muted, alpha = alpha, style = art.stroke)
            if (shift == Shift.LOCK) drawPath(art.lock, art.tones.accent, alpha = alpha, style = art.stroke)
        }
        KeyRole.BACKSPACE -> translate(x, y) { drawPath(art.backspace, art.tones.accent, alpha = alpha, style = art.stroke) }
        KeyRole.ENTER -> translate(x, y) { drawPath(art.enter, art.tones.muted, alpha = alpha, style = art.stroke) }
        else -> {
            val text = art.of(key, upper) ?: return
            val color = when (key.role) {
                KeyRole.DONE -> art.tones.accent
                KeyRole.FIGURE -> if (key.text == ",") art.tones.accent else art.tones.ink
                KeyRole.SPACE, KeyRole.LAYER -> art.tones.muted
                else -> art.tones.ink
            }
            // A word set very large steps down into its key instead of running over its neighbours.
            val fit = ((width - 4.dp.toPx()) / text.size.width).coerceAtMost(1f)
            val at = Offset(x - text.size.width / 2f, y - text.size.height / 2f)
            if (fit < 1f && fit > 0f) scale(fit, Offset(x, y)) { drawText(text, color, at, alpha = alpha) } else drawText(text, color, at, alpha = alpha)
        }
    }
}

private fun DrawScope.drawPopover(p: PadPopover, chosen: Int, art: PadArt, upper: Boolean) {
    val corner = CornerRadius(12.dp.toPx())
    val at = Offset(p.left, p.top)
    val size = Size(p.cell * p.labels.size, p.height)
    val edge = 1.dp.toPx()
    drawRoundRect(Color.Black, at + Offset(0f, 3.dp.toPx()), size, corner, alpha = 0.35f)
    drawRoundRect(POPOVER, at, size, corner)
    drawRoundRect(Palette.GlassRimHigh, at, size, corner, style = Stroke(edge))
    p.labels.forEachIndexed { i, label ->
        val x = p.left + i * p.cell
        if (i == chosen) {
            val inset = 3.dp.toPx()
            drawRoundRect(Palette.Accent, Offset(x + inset, p.top + inset), Size(p.cell - 2 * inset, p.height - 2 * inset), CornerRadius(9.dp.toPx()))
        }
        val text = if (label.length > 1) art.offer(label, (p.cell - 12.dp.toPx()).roundToInt()) else art.letter(if (upper) label.uppercase(PRODUCT_LOCALE) else label)
        drawText(text, if (i == chosen) Palette.OnAccent else Palette.Ink, Offset(x + (p.cell - text.size.width) / 2f, p.top + (p.height - text.size.height) / 2f))
    }
}

// ------------------------------------------------------------------------------------------------------------- semantics

/** The keys as nodes for accessibility services: each its name and its click, nothing drawn. */
@Composable
private fun SpokenKeys(desk: KeyDesk, grid: PadGrid, strips: State<List<StripItem>>, onSystem: (Boolean) -> Unit, paste: () -> Unit) {
    val strip = strips.value
    val shift = desk.shift
    val backspace = stringResource(R.string.amount_backspace)
    val comma = stringResource(R.string.amount_comma)
    val dot = stringResource(R.string.keys_dot)
    val space = stringResource(R.string.keys_space)
    val enter = stringResource(R.string.keys_enter)
    val capitals = stringResource(R.string.keys_shift)
    val signs = stringResource(R.string.keys_signs)
    val letters = stringResource(R.string.keys_letters)
    val system = stringResource(R.string.keys_system)
    val done = stringResource(R.string.amount_done)
    val state = stringResource(when (shift) { Shift.OFF -> R.string.keys_shift_off; Shift.ONCE -> R.string.keys_shift_once; Shift.LOCK -> R.string.keys_shift_lock })
    val head = KeyPadSize.strip
    Layout(content = {
        for (key in grid.board.keys) {
            val words = when (key.role) {
                KeyRole.BACKSPACE -> backspace
                KeyRole.SPACE -> space
                KeyRole.ENTER -> enter
                KeyRole.SHIFT -> capitals
                KeyRole.LAYER -> if (grid.board === PadBoards.LETTERS || grid.board === PadBoards.LETTERS_LINES) signs else letters
                KeyRole.DONE -> done
                else -> when (key.text) { "," -> comma; "." -> dot; else -> if (shift == Shift.OFF) key.text else key.text.uppercase(PRODUCT_LOCALE) }
            }
            Box(Modifier.semantics {
                contentDescription = words
                role = Role.Button
                if (key.role == KeyRole.SHIFT) stateDescription = state
                onClick { desk.type(key); true }
            })
        }
        for (item in strip) Box(Modifier.semantics {
            contentDescription = if (item.kind == StripItem.Kind.SYSTEM) system else item.label
            role = Role.Button
            onClick {
                when (item.kind) {
                    StripItem.Kind.SYSTEM -> onSystem(false)
                    StripItem.Kind.OFFER -> item.offer?.let(desk::take)
                    StripItem.Kind.PASTE -> paste()
                    StripItem.Kind.DONE -> desk.close()
                }
                true
            }
        })
    }, modifier = Modifier.fillMaxSize()) { nodes, constraints ->
        val top = head.roundToPx()
        val placed = nodes.mapIndexed { i, node ->
            val w = if (i < grid.count) grid.right[i] - grid.left[i] else strip[i - grid.count].let { it.right - it.left }
            val h = if (i < grid.count) grid.bottom[i] - grid.top[i] else top.toFloat()
            node.measure(Constraints.fixed(w.roundToInt().coerceAtLeast(0), h.roundToInt().coerceAtLeast(0)))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.forEachIndexed { i, node ->
                if (i < grid.count) node.place(grid.left[i].roundToInt(), top + grid.top[i].roundToInt())
                else node.place(strip[i - grid.count].left.roundToInt(), 0)
            }
        }
    }
}

/** Slots: a board's keys from 0, the strip's items from here. */
private const val STRIP = 48
private const val MOST_KEYS = STRIP + 8
private const val NOTHING = -1

/** How much a key brightens under the finger. */
private const val PRESSED = 0.17f

private const val WARM_STEP_MS = 24L

/** The small key for the system keyboard, dp. */
private const val STRIP_SYSTEM = 46f

/** The popover stands over keys and strip, so it is opaque. */
private val POPOVER = Color(0xFF28303A)
