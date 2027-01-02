package com.buildplan.preview.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import com.buildplan.preview.scene.ViewerState
import kotlinx.coroutines.CoroutineScope
import platform.UIKit.UIView

/** When the light or the look changes, the picture there was stays a moment over the new one and lets go. */
@Stable
internal class LookFade(@Suppress("UNUSED_PARAMETER") scope: CoroutineScope) {
    private var shown: ViewerState? = null
    private var over: UIView? = null
    private var wait = 0
    fun before(next: ViewerState, view: android.view.View, allowed: Boolean) {
        val last = shown
        if (last === next) return
        shown = next
        if (!allowed || last == null || sameLight(last, next)) return
        val ui = view.ui ?: return
        val kept = ui.snapshotViewAfterScreenUpdates(false) ?: return
        over?.removeFromSuperview()
        kept.setFrame(ui.bounds); ui.addSubview(kept)
        over = kept; wait = 2
    }
    fun drawn() {
        val old = over ?: return
        if (wait <= 0 || --wait > 0) return
        UIView.animateWithDuration(0.46, { old.alpha = 0.0 }) { old.removeFromSuperview(); if (over === old) over = null }
    }
    private fun sameLight(a: ViewerState, b: ViewerState) =
        a.presentation == b.presentation && a.style == b.style && a.effects == b.effects && a.weather.picture == b.weather.picture
    @Composable fun Picture() {}
}
