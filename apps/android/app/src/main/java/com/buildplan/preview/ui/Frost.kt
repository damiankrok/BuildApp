package com.buildplan.preview.ui

/**
 * K1.6: frosting a still copy of the house for the cost card's glass. Pure arithmetic on ARGB pixels (no Android),
 * so the rule is a unit test: the copy is already small (the surface downscaled), three box passes each way make
 * it a soft Gaussian, every pixel is laid over the ground colour (the copy carries no transparency into the card),
 * and its brightness is held under [CAP] so the card's tint over the palest wall still keeps text readable
 * ([FrostTest] checks the contrast over pure white).
 */
object Frost {
    /** The brightest a channel of the frosted copy may be, of 255: a white wall reads as pale, never as glare. */
    const val CAP = 150

    /** Box passes each way: three approximate a Gaussian closely enough that no box edge shows. */
    private const val PASSES = 3

    /**
     * The frosted pixels of [src] ([w] × [h], ARGB), blurred by boxes of [radius] pixels, laid over [ground]
     * (an opaque RGB) and held under [CAP]. Always opaque.
     */
    fun frost(src: IntArray, w: Int, h: Int, radius: Int, ground: Int): IntArray {
        require(w > 0 && h > 0 && src.size == w * h) { "pixels do not match $w × $h" }
        val r = FloatArray(w * h)
        val g = FloatArray(w * h)
        val b = FloatArray(w * h)
        val gr = (ground shr 16) and 0xFF
        val gg = (ground shr 8) and 0xFF
        val gb = ground and 0xFF
        for (i in src.indices) {
            val p = src[i]
            val a = ((p ushr 24) and 0xFF) / 255f
            r[i] = ((p shr 16) and 0xFF) * a + gr * (1f - a)
            g[i] = ((p shr 8) and 0xFF) * a + gg * (1f - a)
            b[i] = (p and 0xFF) * a + gb * (1f - a)
        }
        if (radius > 0) {
            val tmp = FloatArray(w * h)
            for (channel in arrayOf(r, g, b)) {
                repeat(PASSES) {
                    boxRows(channel, tmp, w, h, radius)
                    boxColumns(tmp, channel, w, h, radius)
                }
            }
        }
        val scale = CAP / 255f
        return IntArray(w * h) { i ->
            val rr = (r[i] * scale).toInt().coerceIn(0, CAP)
            val gg2 = (g[i] * scale).toInt().coerceIn(0, CAP)
            val bb = (b[i] * scale).toInt().coerceIn(0, CAP)
            (0xFF shl 24) or (rr shl 16) or (gg2 shl 8) or bb
        }
    }

    /** One horizontal box pass, edges held (the copy's border pixel repeats past the edge). */
    private fun boxRows(src: FloatArray, dst: FloatArray, w: Int, h: Int, radius: Int) {
        val span = 2 * radius + 1
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (k in -radius..radius) sum += src[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                dst[row + x] = sum / span
                sum += src[row + (x + radius + 1).coerceAtMost(w - 1)] - src[row + (x - radius).coerceAtLeast(0)]
            }
        }
    }

    /** One vertical box pass, edges held. */
    private fun boxColumns(src: FloatArray, dst: FloatArray, w: Int, h: Int, radius: Int) {
        val span = 2 * radius + 1
        for (x in 0 until w) {
            var sum = 0f
            for (k in -radius..radius) sum += src[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                dst[y * w + x] = sum / span
                sum += src[(y + radius + 1).coerceAtMost(h - 1) * w + x] - src[(y - radius).coerceAtLeast(0) * w + x]
            }
        }
    }
}
