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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import android.os.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * K1.6, made live in K1.7: the frosted house behind the cost menu and the cost card.
 *
 * The model is drawn by Filament on its own surface, which the window cannot sample (see [GlassSurface]), so the
 * glass cannot blur what lies under it by itself. Instead a small copy of the surface (1/[DOWNSCALE] of its size,
 * [android.view.PixelCopy] on API 24+, or a TextureView's own bitmap) is frosted off the main thread ([Frost]) and
 * drawn inside the glass, aligned to where the surface stands in the window, under the glass's thin tint.
 *
 * K1.6 took that copy ONCE: the house kept moving behind the card (its smoke, its people, the sun) while the glass
 * showed a frozen picture of it. Now, while the glass is up, a new copy is taken whenever the renderer has drawn a
 * new frame since the last one — at most every [REFRESH_MS] (≈ 12 a second), and never while one is on its way. A
 * house that does not move draws no frames, so a still house costs one copy and nothing more; a house that moves
 * costs, per refresh, one downscaled GPU copy and a blur of ~40 000 pixels on a background thread
 * ([lastCopyMs] / [lastFrostMs] say how long, for the device check). Without a copy (no surface, a refused copy)
 * the glass is the plain dense glass.
 *
 * The viewport registers its canvas as [source] and its frame count as [frames]; the glass calls [ensure] while it
 * is up and [release] when it is gone, and reads [frosted].
 */
@Stable
class HouseBackdrop {
    /** Copy the surface downscaled by the given factor; answered on the main thread. Set by the viewport. */
    internal var source: ((Int, (Bitmap?) -> Unit) -> Unit)? = null

    /** Where the surface's top-left stands in the window, read when a copy is taken. */
    internal var sourceOrigin: () -> IntOffset = { IntOffset.Zero }

    /** How many frames the renderer has drawn: a change means the picture behind the glass changed. */
    internal var frames: () -> Long = { 0L }

    /** How long the last copy and the last frost took (ms), for the device check of the live glass's cost. */
    var lastCopyMs = 0L
        private set
    var lastFrostMs = 0L
        private set

    private var live: Job? = null
    private var framesAtCopy = -1L

    /** The last frosted copy, or null. */
    var frosted: FrostedHouse? by mutableStateOf(null)
        private set

    private var generation = 0

    /** A copy is being taken or frosted. */
    private var pending = false

    /**
     * The glass is up: take and frost a copy unless one is there or on its way (the "+" menu asks first, the card
     * after it), and keep it following the house while the glass stays.
     */
    fun ensure(scope: CoroutineScope) {
        if (frosted == null && !pending) capture(scope)
        if (live?.isActive != true) {
            live = scope.launch {
                while (isActive) {
                    delay(REFRESH_MS)
                    if (!pending && frosted != null && frames() != framesAtCopy) capture(this@launch)
                }
            }
        }
    }

    /** Take and frost a new copy; a newer request or a [release] in the meantime drops this one. */
    fun capture(scope: CoroutineScope) {
        val copy = source ?: return
        val gen = ++generation
        pending = true
        framesAtCopy = frames()
        val asked = SystemClock.uptimeMillis()
        copy(DOWNSCALE) { bitmap ->
            lastCopyMs = SystemClock.uptimeMillis() - asked
            if (gen != generation) return@copy
            if (bitmap == null) {
                pending = false
                return@copy
            }
            val origin = sourceOrigin()
            scope.launch {
                try {
                    val image = withContext(Dispatchers.Default) {
                        val started = SystemClock.uptimeMillis()
                        val w = bitmap.width
                        val h = bitmap.height
                        val pixels = IntArray(w * h)
                        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                        val out = Frost.frost(pixels, w, h, BLUR_RADIUS, Palette.Ground.toArgb())
                        Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888).asImageBitmap().also {
                            lastFrostMs = SystemClock.uptimeMillis() - started
                        }
                    }
                    android.util.Log.d(LOG_TAG, "frost copy $lastCopyMs ms, blur $lastFrostMs ms, ${image.width}x${image.height}")
                    if (gen == generation) frosted = FrostedHouse(image, origin, DOWNSCALE)
                } finally {
                    // Done, dropped or cancelled with the glass's scope: the next copy may go.
                    if (gen == generation) pending = false
                }
            }
        }
    }

    /** Forget the copy (the card is gone): the next card takes a fresh one. */
    fun release() {
        live?.cancel()
        live = null
        framesAtCopy = -1L
        generation++
        pending = false
        frosted = null
    }

    companion object {
        /** The copy is this many times smaller than the surface: the blur needs no more, and it costs little. */
        const val DOWNSCALE = 8

        /**
         * The blur's box radius in copy pixels. K1.7: 2 (was 3) — three passes of 5 copy pixels, σ ≈ 2.4 copy pixels,
         * about 20 screen pixels: soft enough that no edge competes with the words, sharp enough that the roof, the
         * lawn and the walls are still told apart (glass, not fog).
         */
        const val BLUR_RADIUS = 2

        /** The shortest time between two live copies (≈ 12 a second): enough for smoke and people to move behind glass. */
        const val REFRESH_MS = 80L

        private const val LOG_TAG = "BuildPlanFrost"
    }
}

/** A frosted copy of the house: [image] is [scale] times smaller than the surface whose top-left is [origin]. */
class FrostedHouse(val image: ImageBitmap, val origin: IntOffset, val scale: Int)

/**
 * K1.7: the frosted house inside a piece of glass whose top-left stands at [glassInWindow], faded by [alpha], with the
 * milk over it ([Palette.GlassMilk]) — what makes the copy read as frosted rather than as a dimmed photograph. The
 * glass's tint ([Palette.GlassFrost]) goes over this. One recipe for the "+" menu and the card, so the hand-over from
 * one to the other has nothing to jump.
 */
fun DrawScope.drawFrostedHouse(house: FrostedHouse, glassInWindow: Offset, alpha: Float) {
    if (alpha <= 0f) return
    drawImage(
        house.image,
        dstOffset = IntOffset((house.origin.x - glassInWindow.x).roundToInt(), (house.origin.y - glassInWindow.y).roundToInt()),
        dstSize = IntSize(house.image.width * house.scale, house.image.height * house.scale),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
    drawRect(Palette.GlassMilk, alpha = alpha)
}

/** The house's backdrop for frosted chrome, provided by the workspace; null where there is no house. */
val LocalHouseBackdrop = staticCompositionLocalOf<HouseBackdrop?> { null }
