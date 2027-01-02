package androidx.compose.ui.window
interface DialogWindowProvider { val window: android.view.Window }
/** A sheet over the whole screen draws under its edges here too. */
@androidx.compose.ui.ExperimentalComposeUiApi
fun DialogProperties(dismissOnBackPress: Boolean = true, dismissOnClickOutside: Boolean = true, usePlatformDefaultWidth: Boolean = true, decorFitsSystemWindows: Boolean) =
    DialogProperties(dismissOnBackPress = dismissOnBackPress, dismissOnClickOutside = dismissOnClickOutside, usePlatformDefaultWidth = usePlatformDefaultWidth, usePlatformInsets = decorFitsSystemWindows)
