package com.buildplan.preview

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.buildplan.preview.render.RenderDiagnostics
import com.buildplan.preview.render.RenderSurfaceKind
import com.buildplan.preview.ui.PreviewViewModel
import com.buildplan.preview.ui.ShellState
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The P0 gate of INTEGRATION-003C, kept under the house-first shell of
 * INTEGRATION-004A: the house must be drawn when it is reached the way the
 * owner reaches it — a cold start lands on the house workspace — and again
 * after leaving it for the analyzer task and coming back. A launch that
 * names the workspace by its extra (the path every earlier screenshot took)
 * is checked beside it.
 *
 * Two questions are asked separately, because a blank viewport has two very
 * different causes:
 *
 * 1. Did the renderer draw? The viewport's own [RenderDiagnostics]: a swap
 *    chain, a size, an uploaded model with renderables in the scene, a finite
 *    camera and frames drawn. And the render surface's own pixels (PixelCopy
 *    of a SurfaceView, or a TextureView's bitmap): what Filament produced.
 * 2. Did the screen show it? The display, as the compositor put it together
 *    (UiAutomation's screenshot), compared with those surface pixels over
 *    the same region. A house on the surface and a flat colour on the screen
 *    is a compositing failure, not a rendering one.
 *
 * Instrumentation arguments (optional):
 *   renderSurface   SURFACE_VIEW or TEXTURE_VIEW; absent = the app's default
 *   reportName      prefix of the evidence files (default: the surface kind)
 *
 * Evidence — PNGs of the surface and the screen, and one JSON per step — goes
 * to the app's external files folder, `model-entry/`, which CI pulls.
 */
@RunWith(AndroidJUnit4::class)
class ModelEntryDeviceTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val surface: RenderSurfaceKind? = RenderSurfaceKind.decode(args.getString("renderSurface"))
    private val reportName = args.getString("reportName") ?: (surface?.name ?: "default")
    private val out = File(app.getExternalFilesDir(null), "model-entry").apply { mkdirs() }
    private val json = Json { prettyPrint = true }
    private val copyThread = HandlerThread("pixel-copy").apply { start() }

    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        // No engine may be left over from an earlier test in this process.
        assertEquals("live Filament engines before the test", 0, RenderDiagnostics.liveEngines.get())
    }

    @After
    fun tearDown() {
        scenario?.close()
        copyThread.quitSafely()
    }

    @Test
    fun coldStartDrawsTheHouseAndAgainAfterTheAnalyzerTask() {
        val scenario = launch(extraPlace = null).also { this.scenario = it }
        val model = viewModelOf(scenario)

        // Cold start lands on the house: the workspace is the root (INTEGRATION-004A).
        val first = awaitRenderer(model, "first entry")
        val house = SemanticsMatcher("open the house switcher") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == app.getString(R.string.house_pill_open)
        }
        compose.onNode(house).assertExists()
        val firstPixels = evidence(scenario, first, "$reportName-house-first")

        // The analyzer task takes the screen: the viewport and its engine are gone.
        compose.onNode(house).performClick()
        for (step in listOf(R.string.house_add_action, R.string.add_house_sketch)) {
            val row = hasText(app.getString(step)) and hasClickAction()
            compose.waitUntil(TIMEOUT_MS) { compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(row).performClick()
        }
        compose.waitUntil(TIMEOUT_MS) { model.renderDiagnostics == null }
        compose.onNode(hasText(app.getString(R.string.sketch_title))).assertExists()
        assertTrue("the first viewport was destroyed on leaving the house", first.destroyed)
        assertEquals("no engine on the analyzer task", 0, RenderDiagnostics.liveEngines.get())
        captureScreen("$reportName-analyzer-task")

        // Back returns to the same house.
        Espresso.pressBack()
        val second = awaitRenderer(model, "second entry")
        val secondPixels = evidence(scenario, second, "$reportName-house-again")

        assertDisplayed(firstPixels, "first entry")
        assertDisplayed(secondPixels, "second entry")
    }

    @Test
    fun direct3dLaunchDrawsTheHouse() {
        val scenario = launch(extraPlace = "MODEL").also { this.scenario = it }
        val model = viewModelOf(scenario)
        val diagnostics = awaitRenderer(model, "direct launch")
        val pixels = evidence(scenario, diagnostics, "$reportName-direct-3d")
        assertDisplayed(pixels, "direct launch")
    }

    // -----------------------------------------------------------------------

    private fun launch(extraPlace: String?): ActivityScenario<MainActivity> {
        val intent = Intent(app, MainActivity::class.java)
        extraPlace?.let { intent.putExtra(ShellState.EXTRA_PLACE, it) }
        surface?.let { intent.putExtra(RenderSurfaceKind.EXTRA, it.name) }
        return ActivityScenario.launch(intent)
    }

    private fun viewModelOf(scenario: ActivityScenario<MainActivity>): PreviewViewModel {
        var model: PreviewViewModel? = null
        scenario.onActivity { model = ViewModelProvider(it)[PreviewViewModel::class.java] }
        return checkNotNull(model)
    }

    /** Wait until the viewport says it is drawing the model, then let it draw a little longer. */
    private fun awaitRenderer(model: PreviewViewModel, step: String): RenderDiagnostics {
        try {
            compose.waitUntil(TIMEOUT_MS) { model.renderDiagnostics?.ready == true }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            // Not ready in time: keep what the counters did say, and what the screen showed.
            val summary = model.renderDiagnostics?.summary() ?: "no viewport composed"
            File(out, "$reportName-${step.replace(' ', '-')}-not-ready.txt").writeText(summary + "\n")
            captureScreen("$reportName-${step.replace(' ', '-')}-not-ready")
            throw AssertionError("$step: the renderer was not ready after $TIMEOUT_MS ms: $summary", e)
        }
        val diagnostics = checkNotNull(model.renderDiagnostics) { "$step: no viewport is composed" }
        val target = diagnostics.framesRendered.get() + SETTLE_FRAMES
        compose.waitUntil(TIMEOUT_MS) { diagnostics.framesRendered.get() >= target }
        instrumentation.waitForIdleSync()

        assertTrue("$step: swap chain alive (${diagnostics.summary()})", diagnostics.swapChainAlive)
        assertTrue("$step: swap chain created at least once", diagnostics.swapChainsCreated.get() >= 1)
        assertTrue("$step: surface resized at least once", diagnostics.resizes.get() >= 1)
        assertTrue("$step: viewport has a size", diagnostics.viewportWidth > 0 && diagnostics.viewportHeight > 0)
        assertTrue("$step: UiHelper ready", diagnostics.uiHelperReady)
        assertTrue("$step: model uploaded", diagnostics.modelUploads >= 1)
        assertTrue("$step: renderables in the scene", diagnostics.sceneRenderables > 0 && diagnostics.visibleObjects > 0)
        assertTrue("$step: camera finite", diagnostics.cameraFinite)
        assertTrue("$step: several frames drawn", diagnostics.framesRendered.get() >= SETTLE_FRAMES)
        assertEquals("$step: exactly one Filament engine", 1, RenderDiagnostics.liveEngines.get())
        return diagnostics
    }

    private data class Pixels(val surface: RegionStats?, val screen: RegionStats)

    /**
     * Save the surface's own pixels and the screen's, over the viewport's
     * middle (clear of the top strip and the dock), with the counters.
     */
    private fun evidence(scenario: ActivityScenario<MainActivity>, diagnostics: RenderDiagnostics, name: String): Pixels {
        var renderView: View? = null
        var onScreen = Rect()
        scenario.onActivity { activity ->
            renderView = findRenderView(activity.window.decorView)
            renderView?.let { v ->
                val at = IntArray(2)
                v.getLocationOnScreen(at)
                onScreen = Rect(at[0], at[1], at[0] + v.width, at[1] + v.height)
            }
        }
        val view = checkNotNull(renderView) { "$name: no render view in the hierarchy" }
        val middle = { w: Int, h: Int -> Rect((w * 0.15).toInt(), (h * 0.30).toInt(), (w * 0.85).toInt(), (h * 0.65).toInt()) }

        val surfaceBitmap = surfacePixels(scenario, view)
        val surfaceStats = surfaceBitmap?.let { bmp ->
            save(bmp, "$name-surface")
            RegionStats.of(bmp, middle(bmp.width, bmp.height))
        }

        val screen = instrumentation.uiAutomation.takeScreenshot()
        save(screen, "$name-screen")
        val region = middle(onScreen.width(), onScreen.height()).apply { offset(onScreen.left, onScreen.top) }
        val screenStats = RegionStats.of(screen, region)

        val report = buildJsonObject {
            put("step", name)
            put("surfaceKind", diagnostics.surfaceKind.name)
            put("renderView", view.javaClass.simpleName)
            put("renderViewOnScreen", onScreen.flattenToString())
            put("diagnostics", diagnostics.summary())
            put("framesRendered", diagnostics.framesRendered.get())
            put("framesSkipped", diagnostics.framesSkipped.get())
            put("swapChainsCreated", diagnostics.swapChainsCreated.get())
            put("resizes", diagnostics.resizes.get())
            put("viewport", "${diagnostics.viewportWidth}x${diagnostics.viewportHeight}")
            put("sceneRenderables", diagnostics.sceneRenderables)
            put("visibleObjects", diagnostics.visibleObjects)
            put("cameraFinite", diagnostics.cameraFinite)
            put("liveEngines", RenderDiagnostics.liveEngines.get())
            put("surfacePixels", surfaceStats?.toJson() ?: JsonObject(emptyMap()))
            put("screenPixels", screenStats.toJson())
            surfaceStats?.let { put("surfaceScreenCorrelation", RegionStats.correlation(it.grid, screenStats.grid)) }
        }
        File(out, "$name.json").writeText(json.encodeToString(JsonObject.serializer(), report))
        return Pixels(surfaceStats, screenStats)
    }

    /**
     * What the screen shows must be what the renderer drew. When the surface
     * holds a picture, the screen over the same region must hold the same
     * picture: comparable detail (luminance spread, colours) and the same
     * layout of light and dark (the correlation of a coarse luminance grid).
     *
     * "Not the background colour" is not enough: in run 57 an opaque tool
     * dock covered the viewport with one flat colour that was not the
     * background, and a check on that alone passed a blank 3D.
     */
    private fun assertDisplayed(pixels: Pixels, step: String) {
        val surface = pixels.surface ?: throw AssertionError("$step: the render surface's pixels could not be read")
        assertTrue("$step: the renderer drew no picture (${surface.toJson()})", surface.luminanceStdDev >= PICTURE_STD_DEV)
        val screen = pixels.screen
        val correlation = RegionStats.correlation(surface.grid, screen.grid)
        val facts = "surface ${surface.toJson()}, screen ${screen.toJson()}, correlation $correlation"
        assertTrue("$step: the screen is flat where the renderer drew the house — $facts", screen.distinctColours >= MIN_SCREEN_COLOURS)
        assertTrue("$step: the screen has far less detail than the surface — $facts", screen.luminanceStdDev >= surface.luminanceStdDev * 0.4)
        assertTrue("$step: the screen does not show the surface's picture — $facts", correlation >= MIN_CORRELATION)
    }

    private fun surfacePixels(scenario: ActivityScenario<MainActivity>, view: View): Bitmap? = when (view) {
        is TextureView -> {
            var bmp: Bitmap? = null
            scenario.onActivity { bmp = view.bitmap }
            bmp
        }
        is SurfaceView -> {
            if (view.width <= 0 || view.height <= 0) {
                null
            } else {
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                val done = CountDownLatch(1)
                var result = -1
                PixelCopy.request(view, bmp, { r -> result = r; done.countDown() }, Handler(copyThread.looper))
                done.await(10, TimeUnit.SECONDS)
                if (result == PixelCopy.SUCCESS) bmp else null
            }
        }
        else -> null
    }

    private fun findRenderView(root: View): View? {
        if (root is SurfaceView || root is TextureView) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) findRenderView(root.getChildAt(i))?.let { return it }
        return null
    }

    private fun captureScreen(name: String) {
        save(instrumentation.uiAutomation.takeScreenshot(), "$name-screen")
    }

    private fun save(bitmap: Bitmap, name: String) {
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val TIMEOUT_MS = 30_000L
        const val SETTLE_FRAMES = 30L

        /** Luminance spread (0–255) above which a region holds a picture rather than a flat fill. */
        const val PICTURE_STD_DEV = 8.0

        /** Fewest distinct colours (5 bits per channel) the screen's middle may have while showing a model. */
        const val MIN_SCREEN_COLOURS = 16

        /** Least correlation between the surface's and the screen's coarse luminance grids. */
        const val MIN_CORRELATION = 0.5
    }
}

/**
 * Pixel facts over one rectangle: how much of it differs from the viewport
 * background (#12151A, the colour of the window, the Compose surface and
 * Filament's clear alike), and how many distinct colours it holds.
 */
class RegionStats(
    val region: String,
    val pixels: Int,
    val nonBackgroundFraction: Double,
    val distinctColours: Int,
    val meanLuminance: Double,
    val luminanceStdDev: Double,
    /** Mean luminance of each cell of a GRID × GRID division of the region, row by row. */
    val grid: DoubleArray,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("region", region)
        put("pixels", pixels)
        put("nonBackgroundFraction", nonBackgroundFraction)
        put("distinctColours", distinctColours)
        put("meanLuminance", meanLuminance)
        put("luminanceStdDev", luminanceStdDev)
    }

    companion object {
        private const val BG_R = 0x12
        private const val BG_G = 0x15
        private const val BG_B = 0x1a
        private const val TOLERANCE = 12

        private const val GRID = 12

        fun of(bitmap: Bitmap, rect: Rect): RegionStats {
            val r = Rect(rect)
            if (!r.intersect(0, 0, bitmap.width, bitmap.height)) return RegionStats(rect.flattenToString(), 0, 0.0, 0, 0.0, 0.0, DoubleArray(GRID * GRID))
            var count = 0
            var differs = 0
            var sum = 0.0
            var sumSq = 0.0
            val cellSum = DoubleArray(GRID * GRID)
            val cellCount = IntArray(GRID * GRID)
            val colours = HashSet<Int>()
            val row = IntArray(r.width())
            for (y in r.top until r.bottom) {
                bitmap.getPixels(row, 0, r.width(), r.left, y, r.width(), 1)
                val gy = ((y - r.top) * GRID / r.height()).coerceAtMost(GRID - 1)
                for ((x, c) in row.withIndex()) {
                    val red = (c shr 16) and 0xff
                    val green = (c shr 8) and 0xff
                    val blue = c and 0xff
                    count++
                    if (kotlin.math.abs(red - BG_R) > TOLERANCE || kotlin.math.abs(green - BG_G) > TOLERANCE || kotlin.math.abs(blue - BG_B) > TOLERANCE) differs++
                    val l = 0.2126 * red + 0.7152 * green + 0.0722 * blue
                    sum += l
                    sumSq += l * l
                    val cell = gy * GRID + (x * GRID / r.width()).coerceAtMost(GRID - 1)
                    cellSum[cell] += l
                    cellCount[cell]++
                    colours.add(((red shr 3) shl 10) or ((green shr 3) shl 5) or (blue shr 3))
                }
            }
            val mean = if (count == 0) 0.0 else sum / count
            val std = if (count == 0) 0.0 else kotlin.math.sqrt((sumSq / count - mean * mean).coerceAtLeast(0.0))
            val grid = DoubleArray(GRID * GRID) { if (cellCount[it] == 0) 0.0 else cellSum[it] / cellCount[it] }
            return RegionStats(r.flattenToString(), count, if (count == 0) 0.0 else differs.toDouble() / count, colours.size, mean, std, grid)
        }

        /** Pearson correlation of two equal-length grids; 0 when either is flat. */
        fun correlation(a: DoubleArray, b: DoubleArray): Double {
            if (a.size != b.size || a.isEmpty()) return 0.0
            val ma = a.average()
            val mb = b.average()
            var num = 0.0
            var da = 0.0
            var db = 0.0
            for (i in a.indices) {
                num += (a[i] - ma) * (b[i] - mb)
                da += (a[i] - ma) * (a[i] - ma)
                db += (b[i] - mb) * (b[i] - mb)
            }
            return if (da <= 1e-9 || db <= 1e-9) 0.0 else num / kotlin.math.sqrt(da * db)
        }
    }
}
