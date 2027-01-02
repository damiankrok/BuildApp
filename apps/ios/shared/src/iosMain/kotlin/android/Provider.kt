@file:Suppress("unused")
package android.provider
object Settings {
    const val ACTION_APP_NOTIFICATION_SETTINGS = "settings"; const val EXTRA_APP_PACKAGE = "app"
    object Global { const val ANIMATOR_DURATION_SCALE = "animations"; fun getUriFor(n: String) = android.net.Uri(java.io.File(n)); fun getFloat(r: android.content.ContentResolver, n: String, or: Float) = if (platform.UIKit.UIAccessibilityIsReduceMotionEnabled()) 0f else or }
}
