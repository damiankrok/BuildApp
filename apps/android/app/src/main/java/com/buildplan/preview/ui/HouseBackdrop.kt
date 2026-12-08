package com.buildplan.preview.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * K1.6: the frosted house behind the cost card.
 *
 * The model is drawn by Filament on its own surface, which the window cannot sample (see [GlassSurface]), so the
 * card cannot blur what lies under it live. While the card is open the house stands still (the turntable pauses,
 * the card takes every gesture), so ONE copy of the surface, taken as the card opens and frosted once off the main
 * thread ([Frost]), is what lies under the card for as long as it stays: drawn inside the card's glass, aligned to
 * where the surface stands in the window, under the glass's tint. Works on every API the app runs on (PixelCopy is
 * API 24); without a copy (no surface, a refused copy) the card is the plain dense glass.
 *
 * The viewport registers its canvas as [source]; the card asks for [capture] and reads [frosted].
 */
@Stable
class HouseBackdrop {
    /** Copy the surface downscaled by the given factor; answered on the main thread. Set by the viewport. */
    internal var source: ((Int, (Bitmap?) -> Unit) -> Unit)? = null

    /** Where the surface's top-left stands in the window, read when a copy is taken. */
    internal var sourceOrigin: () -> IntOffset = { IntOffset.Zero }

    /** The last frosted copy, or null. */
    var frosted: FrostedHouse? by mutableStateOf(null)
        private set

    private var generation = 0

    /** A copy is being taken or frosted. */
    private var pending = false

    /** Take and frost a copy unless one is there or on its way (the "+" menu asks first, the card after it). */
    fun ensure(scope: CoroutineScope) {
        if (frosted == null && !pending) capture(scope)
    }

    /** Take and frost a new copy; a newer request or a [release] in the meantime drops this one. */
    fun capture(scope: CoroutineScope) {
        val copy = source ?: return
        val gen = ++generation
        pending = true
        copy(DOWNSCALE) { bitmap ->
            if (gen != generation) return@copy
            if (bitmap == null) {
                pending = false
                return@copy
            }
            val origin = sourceOrigin()
            scope.launch {
                val image = withContext(Dispatchers.Default) {
                    val w = bitmap.width
                    val h = bitmap.height
                    val pixels = IntArray(w * h)
                    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                    val out = Frost.frost(pixels, w, h, BLUR_RADIUS, Palette.Ground.toArgb())
                    Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
                }
                if (gen == generation) {
                    frosted = FrostedHouse(image, origin, DOWNSCALE)
                    pending = false
                }
            }
        }
    }

    /** Forget the copy (the card is gone): the next card takes a fresh one. */
    fun release() {
        generation++
        pending = false
        frosted = null
    }

    companion object {
        /** The copy is this many times smaller than the surface: the blur needs no more, and it costs little. */
        const val DOWNSCALE = 8

        /** The blur's box radius in copy pixels (× [DOWNSCALE] on screen, three passes: about 20 dp soft). */
        const val BLUR_RADIUS = 3
    }
}

/** A frosted copy of the house: [image] is [scale] times smaller than the surface whose top-left is [origin]. */
class FrostedHouse(val image: ImageBitmap, val origin: IntOffset, val scale: Int)

/** The house's backdrop for frosted chrome, provided by the workspace; null where there is no house. */
val LocalHouseBackdrop = staticCompositionLocalOf<HouseBackdrop?> { null }
