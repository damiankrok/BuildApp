package com.buildplan.preview.ui

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostCategory
import kotlinx.coroutines.awaitCancellation

/** What the cost card's keyboard writes into: the amount, or one of the card's texts. */
internal enum class KeyTarget(val figures: Boolean, val max: Int, val lines: Boolean = false) {
    AMOUNT(figures = true, max = Int.MAX_VALUE),
    NAME(figures = false, max = Cost.MAX_NAME),
    SEARCH(figures = false, max = CostCategory.Custom.MAX_LABEL),
    QUANTITY(figures = true, max = 24),
    NOTE(figures = false, max = Cost.MAX_NOTE, lines = true),
}

/**
 * The cost card's own keyboard (1415): which field it writes into, which pad it shows and what a key does. The system
 * keyboard never opens for these fields unless the owner asks for it ([systemAsked], [KeyPreference]) or needs it
 * (TalkBack, a hardware keyboard).
 *
 * The pads write straight into the field's [TextFieldState], so a key press redraws the field and the strip of offers
 * and composes nothing else of the card.
 */
@Stable
internal class KeyDesk(private val draft: CostDraft, start: KeyTarget?, replacing: Boolean) {
    /** The field being written into; null while no pad is up. */
    var target: KeyTarget? by mutableStateOf(start)
        private set

    /** The field of the pad on screen: [target], or while the pad folds away the one it served last. */
    var shown: KeyTarget by mutableStateOf(start ?: KeyTarget.AMOUNT)
        private set

    /** The pad is coming up from nothing, not turning from another pad. */
    var fresh = true
        private set

    /** The category list's search and new name. */
    val search = TextFieldState()

    /** The first figure takes the whole amount's place (an edited cost). */
    var replaceAmount by mutableStateOf(replacing)
        private set

    /** The owner tapped the small key for the system keyboard: it serves until the card is closed. */
    var systemAsked by mutableStateOf(false)

    var words by mutableStateOf(KeyWords.EMPTY)
    var clipboardHasText by mutableStateOf(false)

    private var signs by mutableStateOf(false)
    private var locked by mutableStateOf(false)
    /** Shift as the owner set it, for exactly this place in this text; any edit lets the automatic one decide again. */
    private var chosen by mutableStateOf<ChosenShift?>(null)

    private class ChosenShift(val on: Boolean, val length: Int, val caret: Int)

    val shift: Shift by derivedStateOf {
        val field = field
        when {
            locked -> Shift.LOCK
            field == null -> Shift.OFF
            else -> {
                val text = field.text
                val caret = field.selection.min
                val own = chosen?.takeIf { it.length == text.length && it.caret == caret }?.on
                if (own ?: KeyEditing.sentenceStart(text, caret)) Shift.ONCE else Shift.OFF
            }
        }
    }

    val board: PadBoard by derivedStateOf {
        val t = shown
        when {
            t.figures -> PadBoards.FIGURES
            signs -> if (t.lines) PadBoards.SIGNS_LINES else PadBoards.SIGNS
            else -> if (t.lines) PadBoards.LETTERS_LINES else PadBoards.LETTERS
        }
    }

    val offers: List<KeyOffer> by derivedStateOf {
        val t = shown
        val field = fieldOf(t)
        if (t.figures || field == null || !field.selection.collapsed) emptyList()
        else words.offers(field.text.toString(), field.selection.start, t.max, withNames = t == KeyTarget.NAME)
    }

    /** "Wklej" stands among the offers while the field is empty. */
    val offersPaste: Boolean by derivedStateOf { clipboardHasText && !shown.figures && fieldOf(shown)?.text?.isEmpty() == true }

    val field: TextFieldState? get() = this.target?.let(::fieldOf)

    fun fieldOf(target: KeyTarget): TextFieldState? = when (target) {
        KeyTarget.AMOUNT -> null
        KeyTarget.NAME -> draft.nameField
        KeyTarget.SEARCH -> search
        KeyTarget.QUANTITY -> draft.quantityField
        KeyTarget.NOTE -> draft.noteField
    }

    fun open(next: KeyTarget) {
        if (target == next) return
        fresh = target == null
        target = next
        shown = next
        signs = false
        locked = false
        chosen = null
    }

    fun close() {
        target = null
    }

    fun type(key: PadKey, variant: String? = null) {
        when (key.role) {
            KeyRole.LETTER -> insert((variant ?: key.text).let { if (shift == Shift.OFF) it else it.uppercase(PRODUCT_LOCALE) })
            KeyRole.SIGN -> insert(key.text)
            KeyRole.ENTER -> insert("\n")
            KeyRole.SPACE -> {
                insert(" ")
                // "25 " goes on with a word.
                turnTo(signs = false)
            }
            KeyRole.UNIT -> edit { text, from, to, max -> KeyEditing.unit(text, from, to, key.text, max) }
            KeyRole.FIGURE -> figure(key.text[0])
            KeyRole.BACKSPACE -> backspace()
            KeyRole.LAYER -> turnTo(signs = !signs)
            KeyRole.SHIFT -> shift(again = false)
            KeyRole.DONE -> close()
        }
    }

    private fun turnTo(signs: Boolean) {
        if (this.signs == signs) return
        fresh = false
        this.signs = signs
    }

    fun shift(again: Boolean) {
        val field = field ?: return
        val next = KeyEditing.shiftTap(shift, again)
        locked = next == Shift.LOCK
        chosen = ChosenShift(next == Shift.ONCE, field.text.length, field.selection.min)
    }

    /** False when there was nothing to take away (a held backspace then stops). */
    fun backspace(word: Boolean = false): Boolean {
        if (target == KeyTarget.AMOUNT) {
            if (draft.amountText.isEmpty()) return false
            draft.amountText = amountKey(draft.amountText, '⌫', draft.currency)
            replaceAmount = false
            return true
        }
        return edit { text, from, to, _ -> if (word) KeyEditing.deleteWord(text, from, to) else KeyEditing.backspace(text, from, to) }
    }

    /** The caret by whole characters, under a finger sliding on the space bar; true when it moved. */
    fun moveCaret(steps: Int): Boolean {
        val field = field ?: return false
        val now = if (steps < 0) field.selection.min else field.selection.max
        val next = KeyEditing.step(field.text, now, steps)
        if (next == now && field.selection.collapsed) return false
        field.edit { selection = TextRange(next) }
        return true
    }

    fun take(offer: KeyOffer) {
        field?.put(offer.change)
    }

    fun paste(text: String) {
        val t = target ?: return
        insert(if (t.lines) text else text.replace(LINE_BREAKS, " ").trim())
    }

    fun clear(target: KeyTarget) {
        fieldOf(target)?.clearText()
    }

    private fun figure(key: Char) {
        if (target == KeyTarget.AMOUNT) {
            draft.amountText = amountKey(if (replaceAmount) "" else draft.amountText, key, draft.currency)
            replaceAmount = false
        } else {
            edit { text, from, to, max -> KeyEditing.figure(text, from, to, key, max) }
        }
    }

    private fun insert(typed: String) {
        edit { text, from, to, max -> KeyEditing.insert(text, from, to, typed, max) }
    }

    private inline fun edit(change: (text: CharSequence, from: Int, to: Int, max: Int) -> TextChange?): Boolean {
        val t = target ?: return false
        val field = fieldOf(t) ?: return false
        field.put(change(field.text, field.selection.min, field.selection.max, t.max) ?: return false)
        return true
    }

    private fun TextFieldState.put(change: TextChange) = edit {
        replace(change.start, change.end, change.text)
        selection = TextRange(change.caret)
    }

    private companion object {
        val LINE_BREAKS = Regex("""\s*[\r\n]+\s*""")
    }
}

/**
 * Whatever reaches a field from elsewhere — its own paste menu, a hardware keyboard, the system keyboard — kept to
 * [KeyTarget.max] characters by cutting the end of what was just put in, and to one line where the field has one.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class FieldLimits(private val target: KeyTarget) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (!target.lines) {
            for (i in 0 until length) if (charAt(i) == '\n' || charAt(i) == '\r') replace(i, i + 1, " ")
        }
        if (length <= target.max) return
        if (changes.changeCount == 0) {
            delete(target.max, length)
            return
        }
        val put = changes.getRange(changes.changeCount - 1)
        val cut = KeyEditing.overflow(asCharSequence(), put.min, put.max, length - target.max) ?: return
        delete(cut.first, cut.last + 1)
        if (length > target.max) delete(target.max, length)
    }
}

/** The rule itself: a field under this asks for the system keyboard and never gets it. */
@OptIn(ExperimentalComposeUiApi::class)
internal val NoSystemKeyboard = PlatformTextInputInterceptor { _, _ -> awaitCancellation() }

@OptIn(ExperimentalComposeUiApi::class)
internal val AllowSystemKeyboard = PlatformTextInputInterceptor { request, next -> next.startInputMethod(request) }

/** Under the built-in keyboard a tap in a field shows nothing of the system's either. */
internal object SilentKeyboard : SoftwareKeyboardController {
    override fun show() = Unit
    override fun hide() = Unit
}

/** The owner's lasting choice of the system keyboard for the cost card (a long press on its small key). */
internal class KeyPreference(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("cost_keyboard", Context.MODE_PRIVATE)
    private var state by mutableStateOf(prefs.getBoolean(SYSTEM, false))
    var system: Boolean
        get() = state
        set(value) {
            state = value
            prefs.edit().putBoolean(SYSTEM, value).apply()
        }

    private companion object {
        const val SYSTEM = "system"
    }
}

/** Who else is typing: TalkBack exploring by touch or a hardware keyboard — both keep the system's own input. */
@Stable
internal class KeyAids(val touchExploration: Boolean, val hardwareKeyboard: Boolean, val accessibility: Boolean) {
    val needSystem: Boolean get() = touchExploration || hardwareKeyboard
}

@Composable
internal fun rememberKeyAids(): KeyAids {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var exploring by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    var enabled by remember(manager) { mutableStateOf(manager?.isEnabled == true) }
    DisposableEffect(manager) {
        val touch = AccessibilityManager.TouchExplorationStateChangeListener { exploring = it }
        val any = AccessibilityManager.AccessibilityStateChangeListener { enabled = it }
        manager?.addTouchExplorationStateChangeListener(touch)
        manager?.addAccessibilityStateChangeListener(any)
        onDispose {
            manager?.removeTouchExplorationStateChangeListener(touch)
            manager?.removeAccessibilityStateChangeListener(any)
        }
    }
    val hardware = configuration.keyboard == Configuration.KEYBOARD_QWERTY &&
        configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    return remember(exploring, hardware, enabled) { KeyAids(exploring, hardware, enabled) }
}

/** Keeps [KeyDesk.clipboardHasText]; only the clip's description is read, so the system announces no paste. */
@Composable
internal fun WatchClipboard(desk: KeyDesk) {
    val context = LocalContext.current
    // Another app's copy is seen on coming back: the listener is silent, and the clip hidden, while the window is away.
    val focused = LocalWindowInfo.current.isWindowFocused
    DisposableEffect(desk, context, focused) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        fun look() {
            val about = clipboard?.takeIf { it.hasPrimaryClip() }?.primaryClipDescription
            desk.clipboardHasText = about != null &&
                (about.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) || about.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML))
        }
        look()
        val changed = ClipboardManager.OnPrimaryClipChangedListener { look() }
        clipboard?.addPrimaryClipChangedListener(changed)
        onDispose { clipboard?.removePrimaryClipChangedListener(changed) }
    }
}

/** The clipboard's text, read only when the owner taps "Wklej". */
internal fun clipboardText(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
