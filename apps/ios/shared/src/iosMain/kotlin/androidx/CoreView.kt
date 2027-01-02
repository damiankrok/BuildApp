package androidx.core.view
object WindowCompat { class Insets { var isAppearanceLightNavigationBars = false; var isAppearanceLightStatusBars = false }; fun getInsetsController(w: android.view.Window, v: android.view.View) = Insets() }
