package com.buildplan.preview.ui

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import com.buildplan.preview.scene.ViewerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * One picture melting into the next (1414, OWNER: "bez zbędnych przeskoków i flickering"). A new look, another part of
 * the day or another weather swaps the sky, the lamps and the materials in a single frame; the renderer cannot blend
 * two of them. So the last picture of the old one is kept at half size over the viewport and fades out over the new.
 * Nothing exists between two changes: one read-back, one bitmap, gone when the fade ends.
 */
@Stable
internal class LookFade(private val scope: CoroutineScope) {
    private var image by mutableStateOf<ImageBitmap?>(null)
    private var bitmap: Bitmap? = null
    private val alpha = Animatable(0f)
    private var fading: Job? = null
    private var framesToWait = 0
    private var shown: ViewerState? = null

    /** Before the renderer applies [next]: keep the present picture if the light is about to change under it. */
    fun before(next: ViewerState, view: android.view.View, allowed: Boolean) {
        val last = shown
        if (last === next) return
        shown = next
        if (!allowed || last == null || sameLight(last, next)) return
        val texture = view as? TextureView ?: return
        if (!texture.isAvailable || texture.width < 2 || texture.height < 2) return
        val kept = Bitmap.createBitmap(texture.width / 2, texture.height / 2, Bitmap.Config.ARGB_8888)
        texture.getBitmap(kept)
        // A change in the middle of a fade starts from what is seen: the new picture with the old one still over it.
        bitmap?.takeIf { alpha.value > 0f && it.width == kept.width && it.height == kept.height }?.let {
            android.graphics.Canvas(kept).drawBitmap(it, 0f, 0f, android.graphics.Paint().apply { alpha = (this@LookFade.alpha.value * 255).toInt() })
        }
        bitmap = kept
        image = kept.asImageBitmap()
        framesToWait = FRAMES_FIRST
        fading?.cancel()
        fading = null
        scope.launch { alpha.snapTo(1f) }
    }

    /** After each drawn frame: once the new picture has landed under it, the old one lets go. */
    fun drawn() {
        if (image == null || fading != null) return
        if (--framesToWait > 0) return
        fading = scope.launch {
            alpha.animateTo(0f, tween(FADE_MS))
            image = null
            bitmap = null
            fading = null
        }
    }

    private fun sameLight(a: ViewerState, b: ViewerState) =
        a.presentation == b.presentation && a.style == b.style && a.effects == b.effects && a.weather.picture == b.weather.picture

    @Composable
    fun Picture() {
        val picture = image ?: return
        Canvas(Modifier.fillMaxSize()) {
            drawImage(picture, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = alpha.value.coerceIn(0f, 1f), filterQuality = FilterQuality.Medium)
        }
    }

    private companion object {
        const val FADE_MS = 460
        const val FRAMES_FIRST = 2
    }
}
