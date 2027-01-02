@file:Suppress("unused")
package android.content.res

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import platform.Foundation.NSBundle

/** The files of the package: `assets/` beside the program. */
class AssetManager {
    private val root = File(NSBundle.mainBundle.resourcePath + "/assets")
    fun open(name: String): InputStream = FileInputStream(File(root, name))
    fun list(name: String): Array<String>? = (if (name.isEmpty()) root else File(root, name)).list()
    fun file(name: String) = File(root, name)
}
class Resources { fun getString(id: Int, vararg args: Any): String = com.buildplan.ios.word(id, args); val configuration = Configuration(); val displayMetrics = DisplayMetrics() }
class DisplayMetrics { val density get() = platform.UIKit.UIScreen.mainScreen.scale.toFloat() }
class Configuration(val screenWidthDp: Int = 0, val screenHeightDp: Int = 0, val fontScale: Float = 1f) {
    val orientation get() = if (screenWidthDp > screenHeightDp) ORIENTATION_LANDSCAPE else ORIENTATION_PORTRAIT
    val smallestScreenWidthDp get() = minOf(screenWidthDp, screenHeightDp)
    val uiMode = 0; val keyboard = KEYBOARD_NOKEYS; val hardKeyboardHidden = HARDKEYBOARDHIDDEN_YES
    companion object { const val ORIENTATION_PORTRAIT = 1; const val ORIENTATION_LANDSCAPE = 2; const val KEYBOARD_NOKEYS = 1; const val KEYBOARD_QWERTY = 2; const val HARDKEYBOARDHIDDEN_NO = 1; const val HARDKEYBOARDHIDDEN_YES = 2 }
}
