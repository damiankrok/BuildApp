package com.buildplan.preview.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import com.buildplan.preview.render.FilamentCanvas
import com.buildplan.preview.render.RenderSurfaceKind

/**
 * The canvas of the house still being read (OWNER, 1434: "aplikacja długo się zatrzymuje na 96%"). The engine, its
 * materials and the programs of the house used to begin when the reading was over; now they are made beside it. There
 * is one engine at a time as before: the viewport takes this canvas for its own and closes it, and one that nobody
 * took is closed here.
 */
internal class CanvasAhead {
    private var spare: FilamentCanvas? = null

    fun make(context: Context, surface: RenderSurfaceKind) {
        if (spare == null) spare = FilamentCanvas(context, surface).also { it.modelRenderer.readyAhead() }
    }

    fun take(surface: RenderSurfaceKind): FilamentCanvas? = spare?.also { spare = null }?.let { if (it.surfaceKind == surface) it else { it.destroy(); null } }

    fun drop() { spare?.destroy(); spare = null }
}

internal val LocalCanvasAhead = staticCompositionLocalOf<CanvasAhead?> { null }

@Composable
internal fun rememberCanvasAhead(model: PreviewViewModel): CanvasAhead {
    val context = LocalContext.current
    val ahead = remember { CanvasAhead() }
    LaunchedEffect(model.loadCycle) {
        // The loading mark is on the screen first, and the viewport of the house before has let go of its engine.
        repeat(3) { withFrameNanos { } }
        if (model.screen is ScreenState.Loading) ahead.make(context, model.renderSurfaceKind)
    }
    DisposableEffect(ahead) { onDispose { ahead.drop() } }
    return ahead
}
