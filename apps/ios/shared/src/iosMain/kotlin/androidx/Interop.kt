package androidx.compose.ui.viewinterop
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
/** A view of the phone under the app's own drawing; the fingers stay with the app. */
@Composable fun AndroidView(factory: (android.content.Context) -> android.view.View, modifier: Modifier = Modifier, update: (android.view.View) -> Unit = {}) =
    UIKitView(factory = { requireNotNull(factory(android.content.Context.one).ui) }, modifier = modifier, properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false))
