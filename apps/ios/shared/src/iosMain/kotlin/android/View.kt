@file:Suppress("unused")
package android.view

import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UISelectionFeedbackGenerator
import platform.UIKit.UIView

object HapticFeedbackConstants { const val LONG_PRESS = 0; const val VIRTUAL_KEY = 1; const val KEYBOARD_TAP = 3; const val CLOCK_TICK = 4; const val CONTEXT_CLICK = 6; const val CONFIRM = 16; const val REJECT = 17; const val GESTURE_END = 13; const val SEGMENT_TICK = 26; const val TOGGLE_ON = 21; const val TOGGLE_OFF = 22 }
class Window { val decorView = View(null) }
open class View(val ui: UIView?) {
    var keepScreenOn: Boolean get() = platform.UIKit.UIApplication.sharedApplication.idleTimerDisabled; set(v) { platform.UIKit.UIApplication.sharedApplication.idleTimerDisabled = v }
    val parent: Any? get() = null
    val isAttachedToWindow get() = true
    val resources = android.content.res.Resources()
    fun announceForAccessibility(t: CharSequence) { platform.UIKit.UIAccessibilityPostNotification(platform.UIKit.UIAccessibilityAnnouncementNotification, t.toString()) }
    fun performHapticFeedback(kind: Int): Boolean {
        when (kind) {
            HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.SEGMENT_TICK -> UISelectionFeedbackGenerator().selectionChanged()
            HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.REJECT -> UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium).impactOccurred()
            else -> UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight).impactOccurred()
        }
        return true
    }
}
