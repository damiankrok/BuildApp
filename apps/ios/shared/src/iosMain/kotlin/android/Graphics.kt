@file:Suppress("unused", "UNUSED_PARAMETER")
package android.graphics

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect as SkRect

object Color {
    const val TRANSPARENT = 0; const val WHITE = -1; const val BLACK = -0x1000000
    fun red(c: Int) = c shr 16 and 255; fun green(c: Int) = c shr 8 and 255; fun blue(c: Int) = c and 255; fun alpha(c: Int) = c ushr 24
    fun rgb(r: Int, g: Int, b: Int) = BLACK or (r shl 16) or (g shl 8) or b
    fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    fun parseColor(t: String) = t.removePrefix("#").toLong(16).let { if (t.length <= 7) it or 0xff000000L else it }.toInt()
}

/** A picture in memory: Skia's, which draws the whole app here, with a pixel as Android has it (blue first, premultiplied). */
class Bitmap internal constructor(val skia: org.jetbrains.skia.Bitmap) {
    enum class Config { ARGB_8888, RGB_565, ALPHA_8, HARDWARE }
    enum class CompressFormat { JPEG, PNG, WEBP }
    val width get() = skia.width; val height get() = skia.height; val byteCount get() = width * height * 4; val allocationByteCount get() = byteCount
    var isRecycled = false; private set
    val config = Config.ARGB_8888
    fun recycle() { isRecycled = true }
    fun eraseColor(c: Int) { skia.erase(c) }
    fun getPixels(out: IntArray, at: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) {
        val b = skia.readPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL), w * 4, x, y) ?: error("pixels")
        for (j in 0 until h) for (i in 0 until w) out[at + j * stride + i] = b.getIntAt((j * w + i) * 4)
    }
    fun setPixels(from: IntArray, at: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) {
        val part = of(IntArray(w * h) { from[at + it / w * stride + it % w] }, w, h)
        org.jetbrains.skia.Canvas(skia).drawImage(Image.makeFromBitmap(part.skia), x.toFloat(), y.toFloat(), org.jetbrains.skia.Paint().apply { blendMode = org.jetbrains.skia.BlendMode.SRC }); skia.notifyPixelsChanged()
    }
    fun getPixel(x: Int, y: Int) = skia.getColor(x, y)
    fun rgba(): ByteArray = skia.readPixels(ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL), width * 4, 0, 0) ?: error("pixels")
    fun compress(f: CompressFormat, quality: Int, to: OutputStream): Boolean {
        val d = Image.makeFromBitmap(skia).encodeToData(if (f == CompressFormat.PNG) EncodedImageFormat.PNG else EncodedImageFormat.JPEG, quality) ?: return false
        to.write(d.bytes); return true
    }
    fun copy(c: Config, mutable: Boolean) = createBitmap(this)
    fun copyPixelsFromBuffer(b: java.nio.IntBuffer) { val px = ByteArray(byteCount); b.bytes.copyInto(px, 0, b.start, b.start + px.size); swap(px); take(px) }
    fun copyPixelsToBuffer(b: java.nio.ByteBuffer) { b.put(rgba()) }
    private fun swap(px: ByteArray) { for (i in px.indices step 4) { val r = px[i]; px[i] = px[i + 2]; px[i + 2] = r } }
    internal fun take(px: ByteArray) { skia.installPixels(px) }
    companion object {
        private fun blank(w: Int, h: Int) = org.jetbrains.skia.Bitmap().also { check(it.allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL))); it.erase(0) }
        private fun of(px: IntArray, w: Int, h: Int): Bitmap {
            val bytes = ByteArray(w * h * 4)
            for (i in 0 until w * h) bytes.setIntAt(i * 4, px[i])
            val image = Image.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL), bytes, w * 4)
            return Bitmap(blank(w, h)).also { org.jetbrains.skia.Canvas(it.skia).drawImage(image, 0f, 0f); it.skia.notifyPixelsChanged() }
        }
        fun createBitmap(w: Int, h: Int, c: Config = Config.ARGB_8888) = Bitmap(blank(w, h))
        fun createBitmap(px: IntArray, w: Int, h: Int, c: Config) = of(px, w, h)
        fun createBitmap(from: Bitmap) = createBitmap(from, 0, 0, from.width, from.height)
        fun createBitmap(from: Bitmap, x: Int, y: Int, w: Int, h: Int) = Bitmap(blank(w, h)).also { Canvas(it).drawBitmap(from, -x.toFloat(), -y.toFloat(), null) }
        fun createBitmap(from: Bitmap, x: Int, y: Int, w: Int, h: Int, m: Matrix?, smooth: Boolean): Bitmap {
            val turn = m ?: Matrix()
            val corners = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat()).also { turn.mapPoints(it) }
            val l = minOf(corners[0], corners[2], corners[4], corners[6]); val t = minOf(corners[1], corners[3], corners[5], corners[7])
            val r = maxOf(corners[0], corners[2], corners[4], corners[6]); val b = maxOf(corners[1], corners[3], corners[5], corners[7])
            val out = Bitmap(blank(kotlin.math.round(r - l).toInt().coerceAtLeast(1), kotlin.math.round(b - t).toInt().coerceAtLeast(1)))
            Canvas(out).drawBitmap(from, Matrix().apply { postTranslate(-x.toFloat(), -y.toFloat()); postConcat(turn); postTranslate(-l, -t) }, Paint(Paint.FILTER_BITMAP_FLAG))
            return out
        }
        fun createScaledBitmap(from: Bitmap, w: Int, h: Int, smooth: Boolean) = Bitmap(blank(w, h)).also { o ->
            org.jetbrains.skia.Canvas(o.skia).drawImageRect(Image.makeFromBitmap(from.skia), SkRect.makeWH(from.width.toFloat(), from.height.toFloat()), SkRect.makeWH(w.toFloat(), h.toFloat()), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true); o.skia.notifyPixelsChanged() }
    }
}

object BitmapFactory {
    class Options { var inJustDecodeBounds = false; var outWidth = -1; var outHeight = -1; var inSampleSize = 1; var inPreferredConfig = Bitmap.Config.ARGB_8888; var inMutable = false; var inScaled = false; var outMimeType: String? = null }
    private fun made(b: ByteArray, o: Options?): Bitmap? {
        // The phone's own reader knows every kind a camera writes, HEIC too, which Skia here does not.
        val image = com.buildplan.ios.readPicture(b, if (o == null || o.inJustDecodeBounds) 1 else o.inSampleSize, o?.inJustDecodeBounds == true) { w, h -> o?.outWidth = w; o?.outHeight = h } ?: return null
        o?.outWidth = image.width; o?.outHeight = image.height
        return image
    }
    fun decodeByteArray(b: ByteArray, at: Int, n: Int, o: Options? = null) = made(if (at == 0 && n == b.size) b else b.copyOfRange(at, at + n), o)
    fun decodeFile(path: String, o: Options? = null): Bitmap? = try { made(File(path).readBytes(), o) } catch (e: java.io.IOException) { null }
    fun decodeStream(from: InputStream?, pad: Any? = null, o: Options? = null): Bitmap? = from?.let { made(it.readBytes(), o) }
}

class ImageDecoder private constructor(private val bytes: ByteArray, private val w: Int, private val h: Int) {
    class Source internal constructor(internal val bytes: ByteArray)
    class ImageInfo(val size: Size)
    class Size(val width: Int, val height: Int)
    var allocator = 0; var isMutableRequired = false; private var sample = 1; private var to: Size? = null
    fun setTargetSize(w: Int, h: Int) { to = Size(w, h) }
    fun setTargetSampleSize(n: Int) { sample = n }
    companion object {
        const val ALLOCATOR_SOFTWARE = 1
        fun createSource(r: android.content.ContentResolver, u: android.net.Uri) = Source(u.file.readBytes())
        fun decodeBitmap(s: Source, how: (ImageDecoder, ImageInfo, Source) -> Unit = { _, _, _ -> }): Bitmap {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(s.bytes, 0, s.bytes.size, size)
            if (size.outWidth <= 0) throw java.io.IOException("not a picture")
            val turn = PhotoUp.of(s.bytes); val w = if (turn.sideways) size.outHeight else size.outWidth; val h = if (turn.sideways) size.outWidth else size.outHeight
            val d = ImageDecoder(s.bytes, w, h); how(d, ImageInfo(Size(w, h)), s)
            val raw = BitmapFactory.decodeByteArray(s.bytes, 0, s.bytes.size) ?: throw java.io.IOException("not a picture")
            val up = if (turn.none) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, turn.matrix(), true)
            val goal = d.to ?: Size(w / d.sample, h / d.sample)
            return if (goal.width == up.width && goal.height == up.height) up else Bitmap.createScaledBitmap(up, goal.width.coerceAtLeast(1), goal.height.coerceAtLeast(1), true)
        }
    }
}
/** The camera's own word on which way is up, as Android's decoder follows it by itself. */
private class PhotoUp(private val o: Int) {
    val none get() = o !in 2..8; val sideways get() = o in 5..8
    fun matrix() = Matrix().apply { if (o == 2 || o == 4 || o == 5 || o == 7) postScale(-1f, 1f); postRotate(when (o) { 3, 4 -> 180f; 6, 7 -> 90f; 5, 8 -> 270f; else -> 0f }) }
    companion object { fun of(b: ByteArray) = PhotoUp(android.media.ExifInterface(java.io.ByteArrayInputStream(b)).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 0)) }
}

/** Rows of a 3×3, as Android keeps them. */
class Matrix {
    internal var m = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    private fun times(a: FloatArray, b: FloatArray) = FloatArray(9) { a[it / 3 * 3] * b[it % 3] + a[it / 3 * 3 + 1] * b[it % 3 + 3] + a[it / 3 * 3 + 2] * b[it % 3 + 6] }
    fun reset() { m = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f) }
    fun set(o: Matrix) { m = o.m.copyOf() }
    fun setValues(v: FloatArray) { m = v.copyOf(9) }
    fun getValues(v: FloatArray) { m.copyInto(v) }
    fun postConcat(o: Matrix): Boolean { m = times(o.m, m); return true }
    fun preConcat(o: Matrix): Boolean { m = times(m, o.m); return true }
    fun postScale(x: Float, y: Float): Boolean { m = times(floatArrayOf(x, 0f, 0f, 0f, y, 0f, 0f, 0f, 1f), m); return true }
    fun postTranslate(x: Float, y: Float): Boolean { m = times(floatArrayOf(1f, 0f, x, 0f, 1f, y, 0f, 0f, 1f), m); return true }
    fun postRotate(deg: Float): Boolean { val a = deg / 180.0 * kotlin.math.PI; val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat(); m = times(floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f), m); return true }
    fun setScale(x: Float, y: Float) { reset(); postScale(x, y) }
    fun setTranslate(x: Float, y: Float) { reset(); postTranslate(x, y) }
    fun mapPoints(p: FloatArray) { for (i in 0 until p.size / 2) { val x = p[2 * i]; val y = p[2 * i + 1]; val w = m[6] * x + m[7] * y + m[8]; p[2 * i] = (m[0] * x + m[1] * y + m[2]) / w; p[2 * i + 1] = (m[3] * x + m[4] * y + m[5]) / w } }
    /** Four points onto four points: the perspective that lays a photograph on a wall. */
    fun setPolyToPoly(src: FloatArray, si: Int, dst: FloatArray, di: Int, n: Int): Boolean {
        require(n == 4)
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val x = src[si + 2 * i].toDouble(); val y = src[si + 2 * i + 1].toDouble(); val u = dst[di + 2 * i].toDouble(); val v = dst[di + 2 * i + 1].toDouble()
            a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u); a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
        }
        for (c in 0 until 8) {
            val p = (c until 8).maxByOrNull { kotlin.math.abs(a[it][c]) }!!; if (kotlin.math.abs(a[p][c]) < 1e-12) return false
            val t = a[c]; a[c] = a[p]; a[p] = t
            for (r in 0 until 8) if (r != c) { val k = a[r][c] / a[c][c]; for (j in c until 9) a[r][j] -= k * a[c][j] }
        }
        m = FloatArray(9) { if (it == 8) 1f else (a[it][8] / a[it][it]).toFloat() }
        return true
    }
    internal fun skia() = Matrix33(*m)
}
class BlurMaskFilter(internal val radius: Float, blur: Blur) { enum class Blur { NORMAL } }
open class Shader
/** The same little programs Android runs, which are Skia's there too. */
class RuntimeShader(text: String) : Shader() {
    private val effect = try { org.jetbrains.skia.RuntimeEffect.makeForShader(text) } catch (e: RuntimeException) { throw IllegalArgumentException(e.message) }
    internal val said = org.jetbrains.skia.RuntimeShaderBuilder(effect)
    fun setFloatUniform(n: String, a: Float) = said.uniform(n, a)
    fun setFloatUniform(n: String, a: Float, b: Float) = said.uniform(n, a, b)
    fun setFloatUniform(n: String, a: Float, b: Float, c: Float, d: Float) = said.uniform(n, a, b, c, d)
}
class RenderEffect(internal val filter: org.jetbrains.skia.ImageFilter) { companion object { fun createRuntimeShaderEffect(s: RuntimeShader, name: String) = RenderEffect(org.jetbrains.skia.ImageFilter.makeRuntimeShader(s.said, name, null)) } }
class RectF(val left: Float, val top: Float, val right: Float, val bottom: Float)
class Typeface internal constructor(internal val bold: Boolean) { companion object { val DEFAULT = Typeface(false); val DEFAULT_BOLD = Typeface(true) } }
class DashPathEffect(internal val gaps: FloatArray, internal val phase: Float)
class Path(internal val of: org.jetbrains.skia.Path = org.jetbrains.skia.Path()) {
    internal class Step(val kind: Int, val x: Float, val y: Float)
    internal val steps = ArrayList<Step>()
    fun moveTo(x: Float, y: Float) { of.moveTo(x, y); steps.add(Step(0, x, y)) }
    fun lineTo(x: Float, y: Float) { of.lineTo(x, y); steps.add(Step(1, x, y)) }
    fun close() { of.closePath(); steps.add(Step(2, 0f, 0f)) }
}
class Paint(flags: Int = 0) {
    enum class Style { FILL, STROKE }
    enum class Cap { BUTT, ROUND, SQUARE }
    enum class Join { MITER, ROUND, BEVEL }
    enum class Align { LEFT, CENTER, RIGHT }
    var color = Color.BLACK; var isAntiAlias = flags and ANTI_ALIAS_FLAG != 0; var isFilterBitmap = flags and FILTER_BITMAP_FLAG != 0; var strokeWidth = 1f; var style = Style.FILL; var maskFilter: BlurMaskFilter? = null
    var alpha: Int get() = color ushr 24; set(v) { color = color and 0xffffff or (v shl 24) }
    var strokeCap = Cap.BUTT; var strokeJoin = Join.MITER; var pathEffect: DashPathEffect? = null; var textSize = 12f; var typeface = Typeface.DEFAULT; var textAlign = Align.LEFT
    /** The phone draws every sign of the app's own list. */
    fun hasGlyph(t: String) = t.isNotEmpty()
    internal fun letters() = mapOf<Any?, Any?>(platform.UIKit.NSFontAttributeName to platform.UIKit.UIFont.systemFontOfSize(textSize.toDouble(), if (typeface.bold) platform.UIKit.UIFontWeightBold else platform.UIKit.UIFontWeightRegular), platform.UIKit.NSForegroundColorAttributeName to com.buildplan.ios.ui(color))
    fun measureText(t: String): Float = com.buildplan.ios.wide(t, letters())
    internal fun skia() = org.jetbrains.skia.Paint().also { p ->
        p.color = color; p.isAntiAlias = isAntiAlias; p.strokeWidth = strokeWidth; if (style == Style.STROKE) p.mode = org.jetbrains.skia.PaintMode.STROKE
        if (strokeCap == Cap.ROUND) p.strokeCap = org.jetbrains.skia.PaintStrokeCap.ROUND; if (strokeJoin == Join.ROUND) p.strokeJoin = org.jetbrains.skia.PaintStrokeJoin.ROUND
        maskFilter?.let { p.maskFilter = org.jetbrains.skia.MaskFilter.makeBlur(org.jetbrains.skia.FilterBlurMode.NORMAL, it.radius * 0.57735f + 0.5f) }
    }
    companion object { const val ANTI_ALIAS_FLAG = 1; const val FILTER_BITMAP_FLAG = 2; const val LINEAR_TEXT_FLAG = 64; const val SUBPIXEL_TEXT_FLAG = 128 }
}
/** What can be drawn on: a picture in memory, or a page of a PDF ([android.graphics.pdf.PdfDocument]). */
abstract class Canvas {
    abstract fun drawColor(v: Int)
    abstract fun drawBitmap(b: Bitmap, x: Float, y: Float, p: Paint?)
    abstract fun drawBitmap(b: Bitmap, m: Matrix, p: Paint?)
    abstract fun drawBitmap(b: Bitmap, from: Any?, to: RectF, p: Paint?)
    abstract fun save(): Int
    abstract fun restore()
    abstract fun rotate(degrees: Float, x: Float, y: Float)
    abstract fun drawText(t: String, x: Float, y: Float, p: Paint)
    abstract fun drawPath(path: Path, p: Paint)
}
fun Canvas(on: Bitmap): Canvas = object : Canvas() {
    private val c = org.jetbrains.skia.Canvas(on.skia)
    override fun drawColor(v: Int) { c.clear(v); on.skia.notifyPixelsChanged() }
    override fun drawBitmap(b: Bitmap, x: Float, y: Float, p: Paint?) { c.drawImage(Image.makeFromBitmap(b.skia), x, y, p?.skia()); on.skia.notifyPixelsChanged() }
    override fun drawBitmap(b: Bitmap, m: Matrix, p: Paint?) { c.save(); c.concat(m.skia()); com.buildplan.ios.drawWhole(c, b, p); c.restore(); on.skia.notifyPixelsChanged() }
    override fun drawBitmap(b: Bitmap, from: Any?, to: RectF, p: Paint?) = drawBitmap(b, Matrix().apply { postScale((to.right - to.left) / b.width, (to.bottom - to.top) / b.height); postTranslate(to.left, to.top) }, p)
    override fun save() = c.save()
    override fun restore() { c.restore() }
    override fun rotate(degrees: Float, x: Float, y: Float) { c.translate(x, y); c.rotate(degrees); c.translate(-x, -y) }
    override fun drawText(t: String, x: Float, y: Float, p: Paint) = error("words are drawn on paper only")
    override fun drawPath(path: Path, p: Paint) { c.drawPath(path.of, p.skia()); on.skia.notifyPixelsChanged() }
}
