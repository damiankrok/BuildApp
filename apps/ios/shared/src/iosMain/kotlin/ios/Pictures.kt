@file:OptIn(ExperimentalForeignApi::class)
package com.buildplan.ios

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.UIKit.sizeWithAttributes
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import platform.CoreFoundation.CFDataCreate
import platform.Foundation.CFBridgingRelease
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceRef

internal fun imageSource(b: ByteArray): CGImageSourceRef? = if (b.isEmpty()) null else b.usePinned { p -> CFDataCreate(null, p.addressOf(0).reinterpret(), b.size.toLong()) }?.let { CGImageSourceCreateWithData(it, null) }

/** [bytes] as the phone reads them, a [sample]-th of their size; only their [size] when [onlySize]. */
internal fun readPicture(bytes: ByteArray, sample: Int, onlySize: Boolean, size: (Int, Int) -> Unit): Bitmap? {
    val source = imageSource(bytes) ?: return null
    if (onlySize) {
        val said = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0u, null)) as? Map<Any?, *> ?: return null
        size((said["PixelWidth"] as? Number)?.toInt() ?: return null, (said["PixelHeight"] as? Number)?.toInt() ?: return null)
        return null
    }
    val image = CGImageSourceCreateImageAtIndex(source, 0u, null) ?: return null
    val w = (CGImageGetWidth(image).toInt() / sample).coerceAtLeast(1); val h = (CGImageGetHeight(image).toInt() / sample).coerceAtLeast(1)
    val px = ByteArray(w * h * 4); val space = CGColorSpaceCreateDeviceRGB()
    px.usePinned { p ->
        val c = CGBitmapContextCreate(p.addressOf(0), w.toULong(), h.toULong(), 8u, w.toULong() * 4u, space, CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little)
        CGContextDrawImage(c, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), image); CGContextRelease(c)
    }
    CGColorSpaceRelease(space); CGImageRelease(image)
    val info = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
    return Bitmap(org.jetbrains.skia.Bitmap().also { it.allocPixels(info); it.installPixels(info, px, w * 4) })
}

internal fun drawWhole(c: org.jetbrains.skia.Canvas, b: Bitmap, p: Paint?) {
    val r = Rect.makeWH(b.width.toFloat(), b.height.toFloat())
    c.drawImageRect(Image.makeFromBitmap(b.skia), r, r, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), p?.skia(), true)
}

// The few calls the app makes on the canvas under Compose, which is Skia's here.
fun org.jetbrains.skia.Canvas.drawBitmap(b: Bitmap, m: Matrix, p: Paint?) { save(); concat(m.skia()); drawWhole(this, b, p); restore() }
fun org.jetbrains.skia.Canvas.drawPath(path: android.graphics.Path, p: Paint) { drawPath(path.of, p.skia()) }
internal fun ui(c: Int) = platform.UIKit.UIColor(red = (c shr 16 and 255) / 255.0, green = (c shr 8 and 255) / 255.0, blue = (c and 255) / 255.0, alpha = (c ushr 24) / 255.0)
internal fun wide(t: String, how: Map<Any?, Any?>): Float = (t as platform.Foundation.NSString).sizeWithAttributes(how).useContents { width.toFloat() }
