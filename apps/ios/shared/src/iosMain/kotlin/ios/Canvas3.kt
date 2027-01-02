@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
package com.buildplan.preview.render

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import com.google.android.filament.SwapChain
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSRunLoop
import platform.Foundation.NSRunLoopCommonModes
import platform.Foundation.NSSelectorFromString
import platform.QuartzCore.CADisplayLink
import platform.QuartzCore.CAFrameRateRangeMake
import platform.QuartzCore.CAMetalLayer
import platform.UIKit.UIScreen
import platform.UIKit.UIView
import platform.UIKit.UIViewMeta
import platform.darwin.NSObject

/** The iPhone's [FilamentCanvas]: a Metal layer, its swap chain and the frame loop, drawn on demand as on Android. */
class FilamentCanvas(context: Context, val surfaceKind: RenderSurfaceKind = RenderSurfaceKind.DEFAULT) {
    val diagnostics = RenderDiagnostics(surfaceKind)
    private val metal = MetalView(::laidOut)
    val view = View(metal)
    val modelRenderer = FilamentModelRenderer(context.assets, diagnostics)
    private val handler = Handler(Looper.getMainLooper())
    private var swapChain: SwapChain? = null
    private var link: CADisplayLink? = null
    private var destroyed = false
    var onFrame: ((Long) -> Int)? = null
    internal var onFrameDrawn: (() -> Unit)? = null
    private var pendingFrames = SETTLE_FRAMES
    private var slowFrames = false
    private var evenFrames = false
    private var lastFrameNanos = 0L

    fun preferSlowFrames(slow: Boolean) { if (slow != slowFrames) { slowFrames = slow; pace() } }
    fun preferEvenFrames(even: Boolean) { if (even != evenFrames) { evenFrames = even; lastFrameNanos = 0L; pace() } }
    private fun pace() {
        val most = if (slowFrames) 30f else if (evenFrames) 60f else 120f
        link?.preferredFrameRateRange = CAFrameRateRangeMake(if (slowFrames) 15f else 30f, most, most)
    }
    fun requestRender() { pendingFrames = SETTLE_FRAMES }

    private fun laidOut(width: Int, height: Int) {
        if (destroyed || width <= 0 || height <= 0) return
        if (swapChain == null) {
            swapChain = modelRenderer.createSwapChain(metal.layer, 0)
            diagnostics.swapChainsCreated.incrementAndGet(); diagnostics.swapChainAlive = true; diagnostics.uiHelperReady = true
        }
        if (width == diagnostics.surfaceWidth && height == diagnostics.surfaceHeight) return
        diagnostics.resizes.incrementAndGet(); diagnostics.surfaceWidth = width; diagnostics.surfaceHeight = height
        modelRenderer.setViewport(width, height)
        requestRender()
    }

    private fun frame(nanos: Long) {
        if (destroyed) return
        if (evenFrames) { if (FramePace.skips(nanos - lastFrameNanos)) return; lastFrameNanos = nanos }
        diagnostics.frameCallbacks.incrementAndGet()
        val wanted = onFrame?.invoke(nanos) ?: 0
        if (wanted > pendingFrames) pendingFrames = wanted
        if (pendingFrames <= 0) { diagnostics.framesIdle.incrementAndGet(); return }
        val chain = swapChain
        if (chain != null && modelRenderer.render(chain, nanos)) { onFrameDrawn?.invoke(); pendingFrames -= 1; diagnostics.framesRendered.incrementAndGet() }
        else diagnostics.framesSkipped.incrementAndGet()
    }

    fun pick(x: Int, y: Int, onResult: (PickOutcome) -> Unit) { modelRenderer.pick(x, y, handler, onResult); requestRender() }
    fun resume() {
        if (destroyed || link != null) return
        requestRender(); diagnostics.resumed = true
        link = CADisplayLink.displayLinkWithTarget(Beat(::frame), NSSelectorFromString("beat:")).also { it.addToRunLoop(NSRunLoop.mainRunLoop, NSRunLoopCommonModes) }
        pace()
    }
    fun pause() { link?.invalidate(); link = null; diagnostics.resumed = false }
    fun destroy() {
        if (destroyed) return
        pause(); destroyed = true
        swapChain?.let { modelRenderer.destroySwapChain(it) }; swapChain = null; diagnostics.swapChainAlive = false
        modelRenderer.destroy(); diagnostics.destroyed = true
    }
    companion object { const val SETTLE_FRAMES = 3 }
}

private class Beat(private val frame: (Long) -> Unit) : NSObject() {
    @ObjCAction fun beat(link: CADisplayLink) = frame((link.targetTimestamp * 1e9).toLong())
}

private class MetalView(private val laidOut: (Int, Int) -> Unit) : UIView(CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init { opaque = true; userInteractionEnabled = false }
    override fun layoutSubviews() {
        super.layoutSubviews()
        val scale = (window?.screen ?: UIScreen.mainScreen).nativeScale
        val (w, h) = bounds.useContents { size.width * scale to size.height * scale }
        (layer as CAMetalLayer).let { it.contentsScale = scale; it.drawableSize = CGSizeMake(w, h) }
        laidOut(w.toInt(), h.toInt())
    }
    companion object : UIViewMeta() { override fun layerClass() = CAMetalLayer }
}
