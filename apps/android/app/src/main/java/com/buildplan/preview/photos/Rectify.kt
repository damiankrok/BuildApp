package com.buildplan.preview.photos

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A photo seen straight on: [width] × [height] pixels of a piece of wall, from its left top corner. */
class StraightPhoto(val width: Int, val height: Int, val pixels: IntArray)

object Rectify {
    /**
     * The piece of wall from [left] to [right] and [bottom] to [top], metres, as the photo shows it. Where the photo
     * does not reach, nothing: those pixels are clear.
     */
    fun of(pixels: IntArray, width: Int, height: Int, ruler: PhotoRuler, left: Double, right: Double, bottom: Double, top: Double, longest: Int, stop: () -> Boolean = { false }): StraightPhoto? {
        val w = right - left; val h = top - bottom
        if (w <= 0 || h <= 0 || pixels.size < width * height) return null
        val k = longest / max(w, h)
        val outW = (w * k).roundToInt().coerceAtLeast(2); val outH = (h * k).roundToInt().coerceAtLeast(2)
        val m = ruler.photoMatrix()
        val out = IntArray(outW * outH)
        for (y in 0 until outH) {
            if (stop()) return null
            val v = top - (y + 0.5) * h / outH
            for (x in 0 until outW) {
                val u = left + (x + 0.5) * w / outW
                val d = m[6] * u + m[7] * v + m[8]
                if (d <= 1e-7) continue
                val px = (m[0] * u + m[1] * v + m[2]) / d * width - 0.5
                val py = (m[3] * u + m[4] * v + m[5]) / d * height - 0.5
                if (px < -0.5 || py < -0.5 || px > width - 0.5 || py > height - 0.5) continue
                out[y * outW + x] = blend(pixels, width, height, px, py)
            }
        }
        return StraightPhoto(outW, outH, out)
    }

    /** Between the four nearest pixels. */
    private fun blend(p: IntArray, w: Int, h: Int, x: Double, y: Double): Int {
        val cx = x.coerceIn(0.0, w - 1.0); val cy = y.coerceIn(0.0, h - 1.0)
        val x0 = cx.toInt(); val y0 = cy.toInt()
        val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
        val fx = ((cx - x0) * 256).toInt(); val fy = ((cy - y0) * 256).toInt()
        val a = p[y0 * w + x0]; val b = p[y0 * w + x1]; val c = p[y1 * w + x0]; val d = p[y1 * w + x1]
        var out = 0xFF shl 24
        var shift = 0
        while (shift <= 16) {
            val top = ((a ushr shift) and 0xFF) * (256 - fx) + ((b ushr shift) and 0xFF) * fx
            val low = ((c ushr shift) and 0xFF) * (256 - fx) + ((d ushr shift) and 0xFF) * fx
            out = out or ((((top * (256 - fy) + low * fy) ushr 16) and 0xFF) shl shift)
            shift += 8
        }
        return out
    }
}
