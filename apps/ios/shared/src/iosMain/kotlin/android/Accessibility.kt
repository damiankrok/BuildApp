package android.view.accessibility
class AccessibilityManager { val isEnabled get() = platform.UIKit.UIAccessibilityIsVoiceOverRunning(); val isTouchExplorationEnabled get() = isEnabled
    fun interface TouchExplorationStateChangeListener { fun onTouchExplorationStateChanged(on: Boolean) }
    fun interface AccessibilityStateChangeListener { fun onAccessibilityStateChanged(on: Boolean) }
    fun addTouchExplorationStateChangeListener(l: TouchExplorationStateChangeListener) = true; fun removeTouchExplorationStateChangeListener(l: TouchExplorationStateChangeListener) = true
    fun addAccessibilityStateChangeListener(l: AccessibilityStateChangeListener) = true; fun removeAccessibilityStateChangeListener(l: AccessibilityStateChangeListener) = true }
