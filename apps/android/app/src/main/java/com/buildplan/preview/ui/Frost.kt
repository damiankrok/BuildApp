package com.buildplan.preview.ui

import kotlin.math.exp

/**
 * K1.6, recut in K1.7: frosting a small copy of the house for the cost chrome's glass. Pure arithmetic on ARGB pixels
 * (no Android), so the rule is a unit test.
 *
 * K1.6 held every channel under 150 and laid a 72 % graphite tint over it: the house contributed a quarter of what
 * the card showed, so the card read as a flat grey slab with a smudge (OWNER, K1.7: "the glass still does not work").
 * Glass reads as glass when what is behind it stays recognisable — its shapes, its colours, its light — and only
 * its glare is taken away. So, in order:
 *  1. every pixel is laid over the ground colour (the copy carries no transparency into the card);
 *  2. three box passes each way — a soft Gaussian, small enough that a roof, a lawn and a wall stay told apart;
 *  3. the colour is lifted ([SATURATION]): blurred colour goes grey, real frosted glass keeps it;
 *  4. the glare is folded down hue by hue: a pixel's brightest channel follows a soft knee from [KNEE] to [CAP], so a
 *     white wall becomes a pale, still-white patch and the darks are untouched — not one flat cut for everything.
 * The glass's own tint over it is thin ([Palette.GlassFrost]); [CostCardGlassTest] checks that the card's words keep
 * their contrast over the palest pixel this can produce.
 */
object Frost {
    /** The brightest a channel of the frosted copy may become, of 255 (white folds to this, never past it). */
    const val CAP = 104

    /** Below this a channel is left as it is; above it the glare folds softly towards [CAP]. */
    const val KNEE = 60

    /** How much the blurred colour is lifted away from its own grey. */
    const val SATURATION = 1.4f

    /** Box passes each way: three approximate a Gaussian closely enough that no box edge shows. */
    private const val PASSES = 3

    /**
     * The frosted pixels of [src] ([w] × [h], ARGB), blurred by boxes of [radius] pixels, laid over [ground]
     * (an opaque RGB), lifted in colour and folded under [CAP]. Always opaque.
     */
    fun frost(src: IntArray, w: Int, h: Int, radius: Int, ground: Int, work: Work = Work()): IntArray {
        require(w > 0 && h > 0 && src.size == w * h) { "pixels do not match $w × $h" }
        work.fit(w * h)
        val r = work.r
        val g = work.g
        val b = work.b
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
            val tmp = work.tmp
            for (channel in arrayOf(r, g, b)) {
                repeat(PASSES) {
                    boxRows(channel, tmp, w, h, radius)
                    boxColumns(tmp, channel, w, h, radius)
                }
            }
        }
        val out = work.out
        for (i in 0 until w * h) out[i] = fold(r[i], g[i], b[i])
        return out
    }

    /**
     * K1.9: the frost's buffers, kept by the caller and reused copy after copy (K1.8 allocated about 5 MB a copy on a
     * phone's 1/4 copy — four float planes and two int arrays — a dozen times a second while the card was open). The
     * array [frost] returns is [out]: read it before the next frost with the same work.
     */
    class Work {
        var r = FloatArray(0); private set
        var g = FloatArray(0); private set
        var b = FloatArray(0); private set
        var tmp = FloatArray(0); private set
        var out = IntArray(0); private set

        internal fun fit(n: Int) {
            if (r.size == n) return
            r = FloatArray(n)
            g = FloatArray(n)
            b = FloatArray(n)
            tmp = FloatArray(n)
            out = IntArray(n)
        }
    }

    /** One pixel's colour lift and glare fold (steps 3 and 4), as an opaque ARGB. */
    internal fun fold(r0: Float, g0: Float, b0: Float): Int {
        val y = 0.2126f * r0 + 0.7152f * g0 + 0.0722f * b0
        var r = (y + (r0 - y) * SATURATION).coerceIn(0f, 255f)
        var g = (y + (g0 - y) * SATURATION).coerceIn(0f, 255f)
        var b = (y + (b0 - y) * SATURATION).coerceIn(0f, 255f)
        val m = maxOf(r, g, b)
        if (m > KNEE) {
            val room = (CAP - KNEE).toFloat()
            val folded = KNEE + room * (1f - exp(-(m - KNEE) / room))
            val k = folded / m
            r *= k
            g *= k
            b *= k
        }
        val rr = r.toInt().coerceIn(0, CAP)
        val gg = g.toInt().coerceIn(0, CAP)
        val bb = b.toInt().coerceIn(0, CAP)
        return (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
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
