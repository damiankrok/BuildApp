package com.buildplan.preview.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * K1.6, live in K1.7, the backdrop of every pane in K1.8: the frosted house behind the workspace's liquid glass.
 *
 * The model is drawn by Filament on its own surface, which the window cannot sample (see [GlassSurface]), so the
 * glass cannot blur what lies under it by itself. Instead a small copy of the surface (1/[DOWNSCALE] of its size,
 * [android.view.PixelCopy] on API 24+, or a TextureView's own bitmap) is frosted off the main thread ([Frost]) and drawn
 * inside each pane through its lens ([drawLiquidBackdrop]), aligned to where the surface stands in the window.
 *
 * K1.8: one copy serves every pane (the house pill, the counter, the header capsule, the dock, the "+" and the card).
 * K1.9 (OWNER on APK 1394: "it needs optimising"): a new copy when the camera moved (at most every [REST_REFRESH_MS]);
 * for the house's own animation with the camera standing (smoke, "Żywy dom") at most every [ANIMATED_REFRESH_MS]; while
 * a modal pane is up ([hold]: the "+" menu, the card) only for a camera move — the copy is frozen. Never two at once, on
 * one background thread, into reused buffers and two output bitmaps written in turn; and never more often than
 * [COST_SHARE]× the time the last copy and frost took. A still house costs one copy. Without a copy (no surface, a
 * refused copy) every pane is the plain matte glass.
 *
 * The viewport registers its canvas as [source], its frame count as [frames] and its camera as [camera]; the workspace
 * calls [ensure] while it shows the house and [release] when it goes; panes read [frosted] (in the draw phase only).
 */
@Stable
class HouseBackdrop {
    /** Copy the surface downscaled by the given factor, into the bitmap given (or a new one); answered on the main thread. Set by the viewport. */
    internal var source: ((Int, Bitmap?, (Bitmap?) -> Unit) -> Unit)? = null

    /** Where the surface's top-left stands in the window, and its size, read when a copy is taken. */
    internal var sourceOrigin: () -> IntOffset = { IntOffset.Zero }
    internal var sourceSize: () -> IntSize = { IntSize.Zero }

    /** How many frames the renderer has drawn: a change means the picture behind the glass changed. */
    internal var frames: () -> Long = { 0L }

    /** K1.9: where the camera stands (any value with equality): a change means the house moved, not only its smoke. */
    internal var camera: () -> Any? = { null }

    /** How long the last copy and the last frost took (ms), for the device check of the live glass's cost. */
    var lastCopyMs = 0L
        private set
    var lastFrostMs = 0L
        private set

    private var live: Job? = null
    private var framesAtCopy = -1L
    private var cameraAtCopy: Any? = null
    private var holds = 0

    /** The last frosted copy, or null. */
    var frosted: FrostedHouse? by mutableStateOf(null)
        private set

    private var generation = 0

    /** A copy is being taken or frosted: never two at once. */
    private var pending = false

    /** K1.9: the buffers a copy and its frost reuse (one copy in flight at a time, so one set serves). */
    private var copyBitmap: Bitmap? = null
    private var pixels = IntArray(0)
    private val work = Frost.Work()

    /** Two output bitmaps, written in turn: the one the panes draw is never the one being written. */
    private val outputs = arrayOfNulls<Bitmap>(2)
    private var nextOutput = 0

    /** The shortest time between two live copies now. */
    val interval: Long
        get() = max(REST_REFRESH_MS, (lastCopyMs + lastFrostMs) * COST_SHARE)

    /**
     * K1.9: a large modal pane is up (the "+" menu, the cost card) — the shade takes every gesture, so the camera stands
     * still: the copy stays as it is (frozen) and is taken again only if the camera moves, never for the smoke or the
     * live house behind the shade. Was K1.8's "boost" (a copy every 80 ms while the card was open: the glass then
     * copied, frosted and redrew every pane up to a dozen times a second for as long as the card stood open).
     */
    fun hold() {
        holds++
    }

    /** A modal pane holds the copy now (the house behind it is under a shade). */
    val held: Boolean get() = holds > 0

    fun unhold() {
        holds = (holds - 1).coerceAtLeast(0)
    }

    /** Whether the copy should be taken again now, [sinceMs] after the last one ([refreshWanted]). */
    private fun wanted(sinceMs: Long): Boolean = refreshWanted(
        held = holds > 0,
        cameraMoved = camera() != cameraAtCopy,
        drew = frames() != framesAtCopy,
        hasCopy = frosted != null,
        sinceMs = sinceMs,
        interval = interval,
    )

    /**
     * The glass is up: take and frost a copy unless one is there or on its way, and keep it following the house while
     * the glass stays.
     */
    fun ensure(scope: CoroutineScope) {
        if (frosted == null && !pending) capture(scope)
        if (live?.isActive != true) {
            live = scope.launch {
                var last = SystemClock.uptimeMillis()
                while (isActive) {
                    delay(TICK_MS)
                    val now = SystemClock.uptimeMillis()
                    if (!pending && wanted(now - last)) {
                        last = now
                        capture(this@launch)
                    }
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
        cameraAtCopy = camera()
        val asked = SystemClock.uptimeMillis()
        copy(DOWNSCALE, copyBitmap) { bitmap ->
            lastCopyMs = SystemClock.uptimeMillis() - asked
            if (gen != generation) return@copy
            if (bitmap == null) {
                pending = false
                return@copy
            }
            copyBitmap = bitmap
            val origin = sourceOrigin()
            val size = sourceSize()
            scope.launch {
                try {
                    val house = withContext(FrostThread) {
                        val started = SystemClock.uptimeMillis()
                        val w = bitmap.width
                        val h = bitmap.height
                        if (pixels.size != w * h) pixels = IntArray(w * h)
                        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                        val out = Frost.frost(pixels, w, h, BLUR_RADIUS, Palette.Ground.toArgb(), work)
                        val slot = nextOutput
                        val target = outputs[slot]?.takeIf { it.width == w && it.height == h }
                            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { outputs[slot] = it }
                        target.setPixels(out, 0, w, 0, 0, w, h)
                        nextOutput = 1 - slot
                        val scaleX = if (size.width > 0) size.width.toFloat() / w else DOWNSCALE.toFloat()
                        val scaleY = if (size.height > 0) size.height.toFloat() / h else DOWNSCALE.toFloat()
                        FrostedHouse(target, origin, scaleX, scaleY, BrightnessGrid.of(out, w, h)).also {
                            lastFrostMs = SystemClock.uptimeMillis() - started
                        }
                    }
                    android.util.Log.d(LOG_TAG, "frost copy $lastCopyMs ms, frost $lastFrostMs ms, ${house.width}x${house.height}, held=${holds > 0}, next ≥ $interval ms")
                    if (gen == generation) frosted = house
                } finally {
                    // Done, dropped or cancelled with the glass's scope: the next copy may go.
                    if (gen == generation) pending = false
                }
            }
        }
    }

    /** Forget the copy (the workspace is gone): the next one takes a fresh copy. */
    fun release() {
        live?.cancel()
        live = null
        framesAtCopy = -1L
        cameraAtCopy = null
        generation++
        pending = false
        frosted = null
    }

    companion object {
        /**
         * The copy is this many times smaller than the surface. K1.8: 4 (was 8) — the lens bends the picture near each
         * pane's rim, and a small pill's rim is only a few copy pixels wide at 1/8; at 1/4 its bend stays crisp.
         */
        const val DOWNSCALE = 4

        /**
         * The blur's box radius in copy pixels: three passes of 7, σ ≈ 3.5 copy pixels ≈ 14 screen pixels — the middle
         * of a pane is clear-frosted (the house's shapes and colours told apart, no edge competing with the words).
         */
        const val BLUR_RADIUS = 3

        /** How often the live glass asks whether a copy is wanted. */
        const val TICK_MS = 80L

        /** The shortest time between two copies while the camera moves (the small panes over a turning house). */
        const val REST_REFRESH_MS = 160L

        /**
         * K1.9: while only the house's own animation draws (smoke, "Żywy dom") and the camera stands, a copy at most this
         * often — the frost blurs a plume into a soft patch anyway, and each copy costs a GPU read-back and a redraw of
         * every pane.
         */
        const val ANIMATED_REFRESH_MS = 1_000L

        /** A copy waits at least this many times as long as the last copy and frost took (the glass's share of time). */
        const val COST_SHARE = 6L

        private const val LOG_TAG = "BuildPlanFrost"

        /**
         * K1.9: the frost runs on one thread of background priority (was the shared default pool): it never competes
         * with the main or the render thread for a core, and there is never more than one frost at a time.
         */
        private val FrostThread by lazy {
            java.util.concurrent.Executors.newSingleThreadExecutor { r ->
                Thread({
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                    r.run()
                }, "BuildPlanFrost").apply { isDaemon = true }
            }.asCoroutineDispatcher()
        }
    }
}

/**
 * K1.9: when the live glass takes a new copy. Without one, as soon as the cost share allows. Under a held (modal) pane
 * only for a camera move; otherwise for a camera move at most every [interval], and for the house's own animation (it
 * drew, the camera stood) at most every [HouseBackdrop.ANIMATED_REFRESH_MS].
 */
internal fun refreshWanted(held: Boolean, cameraMoved: Boolean, drew: Boolean, hasCopy: Boolean, sinceMs: Long, interval: Long): Boolean {
    if (sinceMs < interval) return false
    if (!hasCopy || cameraMoved) return true
    if (held) return false
    return drew && sinceMs >= HouseBackdrop.ANIMATED_REFRESH_MS
}

/**
 * The brightest frosted channel in each [TILE] × [TILE] block of a copy: what lies under a pane, asked in a handful of
 * reads, so each pane's tint can be as clear as its own backdrop allows ([GlassRecipe]).
 */
class BrightnessGrid private constructor(val cols: Int, val rows: Int, private val max: IntArray) {
    /** The brightest channel under the copy pixels [left, right) × [top, bottom) (clamped to the copy). */
    fun brightest(left: Float, top: Float, right: Float, bottom: Float): Int {
        if (cols == 0 || rows == 0) return 0
        val c0 = (floor(left / TILE).toInt()).coerceIn(0, cols - 1)
        val c1 = (ceil(right / TILE).toInt() - 1).coerceIn(0, cols - 1)
        val r0 = (floor(top / TILE).toInt()).coerceIn(0, rows - 1)
        val r1 = (ceil(bottom / TILE).toInt() - 1).coerceIn(0, rows - 1)
        var m = 0
        for (r in r0..r1) for (c in c0..c1) m = max(m, max[r * cols + c])
        return m
    }

    companion object {
        const val TILE = 4

        fun of(pixels: IntArray, w: Int, h: Int): BrightnessGrid {
            val cols = (w + TILE - 1) / TILE
            val rows = (h + TILE - 1) / TILE
            val out = IntArray(cols * rows)
            for (y in 0 until h) {
                val row = (y / TILE) * cols
                for (x in 0 until w) {
                    val p = pixels[y * w + x]
                    val v = maxOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
                    val i = row + x / TILE
                    if (v > out[i]) out[i] = v
                }
            }
            return BrightnessGrid(cols, rows, out)
        }
    }
}

/**
 * A frosted copy of the house: [bitmap] is [scaleX] × [scaleY] times smaller than the surface whose top-left stands at
 * [origin] in the window; [brightness] is its brightest channel by block.
 */
class FrostedHouse(val bitmap: Bitmap, val origin: IntOffset, val scaleX: Float, val scaleY: Float, val brightness: BrightnessGrid) {
    val image: ImageBitmap by lazy { bitmap.asImageBitmap() }
    val width: Int get() = bitmap.width
    val height: Int get() = bitmap.height

    /** A window rectangle in the copy's pixels. */
    fun toCopy(r: Rect): Rect = Rect((r.left - origin.x) / scaleX, (r.top - origin.y) / scaleY, (r.right - origin.x) / scaleX, (r.bottom - origin.y) / scaleY)

    /** The brightest frosted channel under a pane standing at [inWindow] with [size] (window pixels). */
    fun brightestUnder(inWindow: Offset, width: Float, height: Float): Int {
        val c = toCopy(Rect(inWindow.x, inWindow.y, inWindow.x + width, inWindow.y + height))
        return brightness.brightest(c.left, c.top, c.right, c.bottom)
    }
}

/** The house's backdrop for the liquid glass, provided by the workspace; null where there is no house. */
val LocalHouseBackdrop = staticCompositionLocalOf<HouseBackdrop?> { null }
