@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package android.graphics.pdf

import android.graphics.Bitmap
import com.buildplan.ios.toByteArray
import com.buildplan.ios.toData
import com.buildplan.ios.ui
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFURLRef
import platform.CoreGraphics.*
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL
import platform.UIKit.drawAtPoint

/** A PDF read by the phone itself. */
class PdfRenderer(at: android.os.ParcelFileDescriptor) : AutoCloseable {
    private val doc = CGPDFDocumentCreateWithURL(CFBridgingRetain(NSURL.fileURLWithPath(at.file.path)) as CFURLRef?) ?: throw java.io.IOException("not a pdf")
    init { if (!CGPDFDocumentIsUnlocked(doc)) { CGPDFDocumentRelease(doc); throw java.lang.SecurityException("locked") } }
    val pageCount: Int get() = CGPDFDocumentGetNumberOfPages(doc).toInt()
    fun openPage(i: Int) = Page(requireNotNull(CGPDFDocumentGetPage(doc, (i + 1).toULong())))
    override fun close() = CGPDFDocumentRelease(doc)
    class Page internal constructor(private val page: CGPDFPageRef) : AutoCloseable {
        private val turned = CGPDFPageGetRotationAngle(page) % 180 != 0
        private val size = CGPDFPageGetBoxRect(page, kCGPDFCropBox).useContents { size.width to size.height }
        val width get() = (if (turned) size.second else size.first).toInt()
        val height get() = (if (turned) size.first else size.second).toInt()
        fun render(on: Bitmap, clip: Any?, by: Any?, mode: Int) {
            val w = on.width; val h = on.height; val px = ByteArray(w * h * 4) { -1 }
            val space = CGColorSpaceCreateDeviceRGB()
            px.usePinned { p ->
                val c = CGBitmapContextCreate(p.addressOf(0), w.toULong(), h.toULong(), 8u, w.toULong() * 4u, space, CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little)
                // The phone's own fitting only makes a page smaller, so it is grown by hand first.
                val k = minOf(w.toDouble() / width.coerceAtLeast(1), h.toDouble() / height.coerceAtLeast(1))
                CGContextScaleCTM(c, k, k)
                CGContextConcatCTM(c, CGPDFPageGetDrawingTransform(page, kCGPDFCropBox, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), 0, true))
                CGContextDrawPDFPage(c, page); CGContextRelease(c)
            }
            CGColorSpaceRelease(space)
            on.take(px)
        }
        override fun close() {}
        companion object { const val RENDER_MODE_FOR_DISPLAY = 1 }
    }
}

/** Pages drawn with the phone's own pen: lines and letters, sharp at any size. */
class PdfDocument {
    class PageInfo private constructor(val width: Int, val height: Int) { class Builder(private val w: Int, private val h: Int, n: Int) { fun create() = PageInfo(w, h) } }
    class Page internal constructor(val canvas: android.graphics.Canvas)
    private val data = platform.Foundation.NSMutableData()
    init { platform.UIKit.UIGraphicsBeginPDFContextToData(data, CGRectMake(0.0, 0.0, 595.0, 842.0), null) }
    private var open = true
    fun startPage(i: PageInfo): Page { platform.UIKit.UIGraphicsBeginPDFPageWithInfo(CGRectMake(0.0, 0.0, i.width.toDouble(), i.height.toDouble()), null); return Page(Sheet(platform.UIKit.UIGraphicsGetCurrentContext())) }
    fun finishPage(p: Page) {}
    fun writeTo(to: java.io.OutputStream) { close(); to.write(data.toByteArray()) }
    fun close() { if (open) { open = false; platform.UIKit.UIGraphicsEndPDFContext() } }

    private class Sheet(private val c: CGContextRef?) : android.graphics.Canvas() {
        override fun drawColor(v: Int) {}
        override fun drawBitmap(b: Bitmap, x: Float, y: Float, p: android.graphics.Paint?) = drawBitmap(b, null, android.graphics.RectF(x, y, x + b.width, y + b.height), p)
        override fun drawBitmap(b: Bitmap, m: android.graphics.Matrix, p: android.graphics.Paint?) = error("a page takes pictures straight")
        override fun drawBitmap(b: Bitmap, from: Any?, to: android.graphics.RectF, p: android.graphics.Paint?) {
            val o = java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 88, o)
            platform.UIKit.UIImage(data = o.toByteArray().toData()).drawInRect(CGRectMake(to.left.toDouble(), to.top.toDouble(), (to.right - to.left).toDouble(), (to.bottom - to.top).toDouble()))
        }
        override fun save(): Int { CGContextSaveGState(c); return 0 }
        override fun restore() = CGContextRestoreGState(c)
        override fun rotate(degrees: Float, x: Float, y: Float) { CGContextTranslateCTM(c, x.toDouble(), y.toDouble()); CGContextRotateCTM(c, degrees * kotlin.math.PI / 180); CGContextTranslateCTM(c, -x.toDouble(), -y.toDouble()) }
        override fun drawText(t: String, x: Float, y: Float, p: android.graphics.Paint) {
            val how = p.letters(); val w = p.measureText(t)
            val left = x - when (p.textAlign) { android.graphics.Paint.Align.LEFT -> 0f; android.graphics.Paint.Align.CENTER -> w / 2; android.graphics.Paint.Align.RIGHT -> w }
            val up = (how[platform.UIKit.NSFontAttributeName] as platform.UIKit.UIFont).ascender
            (t as platform.Foundation.NSString).drawAtPoint(CGPointMake(left.toDouble(), y - up), how)
        }
        override fun drawPath(path: android.graphics.Path, p: android.graphics.Paint) {
            CGContextBeginPath(c)
            path.steps.forEach { s -> when (s.kind) { 0 -> CGContextMoveToPoint(c, s.x.toDouble(), s.y.toDouble()); 1 -> CGContextAddLineToPoint(c, s.x.toDouble(), s.y.toDouble()); else -> CGContextClosePath(c) } }
            val ink = ui(p.color)
            if (p.style == android.graphics.Paint.Style.FILL) { ink.setFill(); CGContextFillPath(c) }
            else {
                ink.setStroke(); CGContextSetLineWidth(c, p.strokeWidth.toDouble())
                val dash = p.pathEffect
                if (dash == null) CGContextSetLineDash(c, 0.0, null, 0u) else DoubleArray(dash.gaps.size) { dash.gaps[it].toDouble() }.usePinned { CGContextSetLineDash(c, dash.phase.toDouble(), it.addressOf(0), dash.gaps.size.toULong()) }
                CGContextStrokePath(c)
            }
        }
    }
}
