package androidx.compose.ui.platform
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
val LocalContext: ProvidableCompositionLocal<android.content.Context> = staticCompositionLocalOf { android.content.Context.one }
val LocalView: ProvidableCompositionLocal<android.view.View> = staticCompositionLocalOf { android.view.View(null) }
val LocalConfiguration: ProvidableCompositionLocal<android.content.res.Configuration> = compositionLocalOf { android.content.res.Configuration() }
