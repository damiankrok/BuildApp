package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The four small pictures the island's world is drawn with, painted in code once per process: no file, nothing
 * downloaded. They replace the noise the materials used to compute for every pixel. All but the leaves repeat
 * seamlessly. RGBA, 8 bits, rows top first.
 */
internal object WorldTextures {
    /** One picture and its smaller copies. */
    class Picture(val size: Int, val levels: List<ByteArray>)

    /**
     * Broken limestone: the surface's tilt (rg), its hollows (b, dark in cracks) and its patches (a). Upright: cracks
     * run mostly down the picture, beds across it.
     */
    fun stone(): Picture {
        val n = 512
        val height = FloatArray(n * n); val patch = FloatArray(n * n)
        WorldNoise.parallel(n) { y ->
            val c = FloatArray(3)
            for (x in 0 until n) {
                val u = x / n.toFloat(); val v = y / n.toFloat()
                val wu = u + 0.018f * WorldNoise.tile(u * 6, v * 6, 6, 6, 3) + 0.006f * WorldNoise.tile(u * 20, v * 20, 20, 20, 9)
                val wv = v + 0.014f * WorldNoise.tile(u * 7, v * 5, 7, 5, 5)
                WorldNoise.cells2(wu * 7, wv * 4, 7, 4, 17, c)
                val gap1 = c[1] - c[0]
                var h = 0.42f * c[2] + 0.55f * min(1f, gap1 / 0.13f)
                // Every block's face is a little tilted.
                h += 0.22f * (c[2] - 0.5f) * WorldNoise.tile(u * 14, v * 8, 14, 8, 2)
                WorldNoise.cells2(wu * 17 + 0.4f * wv, wv * 9, 17, 9, 41, c)
                h += 0.20f * c[2] + 0.20f * min(1f, (c[1] - c[0]) / 0.16f)
                val grooves = 1f - abs(WorldNoise.tile(wu * 26, v * 5, 26, 5, 23))
                h -= 0.20f * grooves.pow(7)
                h += 0.10f * WorldNoise.tile(u * 38, v * 34, 38, 34, 7) + 0.055f * WorldNoise.tile(u * 90, v * 90, 90, 90, 8)
                height[y * n + x] = h
                patch[y * n + x] = 0.5f + 0.5f * (0.6f * WorldNoise.tile(u * 5, v * 6, 5, 6, 31) + 0.4f * WorldNoise.tile(u * 24, v * 11, 24, 11, 37))
            }
        }
        return relief(n, height, 7.5f) { i -> floatArrayOf(((height[i] - 0.15f) / 1.15f).coerceIn(0f, 1f), patch[i]) }
    }

    /** Heaped cloud: the puffs' tilt (rg), their height (b, dark in the creases) and a finer set of puffs (a). */
    fun billows(): Picture {
        val n = 512
        val height = FloatArray(n * n); val fine = FloatArray(n * n)
        WorldNoise.parallel(n) { y ->
            val c = FloatArray(3)
            for (x in 0 until n) {
                val u = x / n.toFloat(); val v = y / n.toFloat()
                fun puffs(k: Int, seed: Int, bend: Float): Float {
                    WorldNoise.cells2(u * k + bend * WorldNoise.tile(u * k, v * k, k, k, seed), v * k + bend * WorldNoise.tile(u * k, v * k, k, k, seed + 1), k, k, seed, c)
                    return sqrt(max(0f, 1f - c[0] * c[0] * 1.15f)) * (0.72f + 0.28f * c[2])
                }
                val a = puffs(4, 11, 0.3f); val b = puffs(9, 23, 0.3f); val d = puffs(21, 51, 0.25f); val e = puffs(45, 77, 0.2f)
                height[y * n + x] = 0.46f * a + 0.30f * b + 0.16f * d + 0.08f * e
                fine[y * n + x] = 0.5f * b + 0.35f * d + 0.15f * e
            }
        }
        return relief(n, height, 11f) { i -> floatArrayOf(((height[i] - 0.38f) / 0.52f).coerceIn(0f, 1f), ((fine[i] - 0.4f) / 0.5f).coerceIn(0f, 1f)) }
    }

    /** Falling water: broad threads (r), fine threads (g), foam (b), and drops (a). Threads run down the picture. */
    fun water(): Picture {
        val n = 256
        val out = ByteArray(n * n * 4)
        WorldNoise.parallel(n) { y ->
            val c = FloatArray(3)
            for (x in 0 until n) {
                val u = x / n.toFloat(); val v = y / n.toFloat()
                val w = u + 0.012f * WorldNoise.tile(u * 4, v * 3, 4, 3, 2)
                val r = 0.5f + 0.34f * WorldNoise.tile(w * 9, v * 2, 9, 2, 12) + 0.24f * WorldNoise.tile(w * 21, v * 3, 21, 3, 14)
                val g = 0.5f + 0.30f * WorldNoise.tile(w * 40, v * 4, 40, 4, 19) + 0.26f * WorldNoise.tile(w * 74, v * 6, 74, 6, 21)
                WorldNoise.cells2(u * 9, v * 9, 9, 9, 33, c)
                val puff = sqrt(max(0f, 1f - c[0] * c[0] * 1.2f))
                WorldNoise.cells2(u * 22, v * 20, 22, 20, 35, c)
                val b = 0.6f * puff + 0.4f * sqrt(max(0f, 1f - c[0] * c[0] * 1.2f))
                WorldNoise.cells2(u * 34, v * 13, 34, 13, 61, c)
                val a = (1f - c[0] * (1.1f + 1.4f * c[2])).coerceIn(0f, 1f)
                val o = (y * n + x) * 4
                out[o] = byte(r); out[o + 1] = byte(g); out[o + 2] = byte(b); out[o + 3] = byte(a)
            }
        }
        return Picture(n, mips(n, out, false))
    }

    /**
     * Leaves, cut out by alpha: a broad-leaved spray and a fine dense one above, four hanging strands below. The
     * colour is only light and shade; the vertex gives the green.
     */
    fun leaves(): Picture {
        val n = 512
        val shade = FloatArray(n * n) { 0.62f }
        val alpha = FloatArray(n * n)
        var k = 0
        fun h(): Float { k++; return WorldNoise.hash(k, k shr 8, 5) }
        // One leaf: from its stalk at (x, y) along [a], [long] pixels, with a pale rib and one darker half.
        fun leaf(x: Float, y: Float, a: Float, long: Float, wide: Float, light: Float, x0: Int, y0: Int, x1: Int, y1: Int) {
            val c = cos(a); val s = sin(a)
            val r = long + 2
            for (py in max(y0, (y - r).toInt())..min(y1 - 1, (y + r).toInt())) for (px in max(x0, (x - r).toInt())..min(x1 - 1, (x + r).toInt())) {
                val dx = px + 0.5f - x; val dy = py + 0.5f - y
                val t = (dx * c + dy * s) / long
                if (t < 0f || t > 1f) continue
                val across = (-dx * s + dy * c)
                val half = wide * 0.5f * (sin(PI.toFloat() * t.pow(0.75f))).coerceAtLeast(0f)
                val cover = (half - abs(across) + 0.5f).coerceIn(0f, 1f)
                if (cover <= 0f) continue
                val i = py * n + px
                val body = light * (if (across > 0) 1f else 0.82f) * (0.82f + 0.24f * t) + 0.12f * (1f - abs(across) / 0.9f).coerceIn(0f, 1f)
                shade[i] = mix(shade[i], body, cover)
                alpha[i] = max(alpha[i], cover)
            }
        }
        fun spray(left: Int, top: Int, side: Int, count: Int, long: Float, wide: Float) {
            for (q in 0 until count) {
                // From the back and the edge to the front and the middle.
                val f = 1f - q / count.toFloat()
                val a = q * 2.399963f + h()
                val r = side * 0.40f * sqrt(f) * (0.75f + 0.3f * h())
                val x = left + side / 2f + r * cos(a); val y = top + side / 2f + r * sin(a)
                leaf(x - long * 0.35f * cos(a), y - long * 0.35f * sin(a), a + (h() - 0.5f) * 1.7f, long * (0.75f + 0.45f * h()), wide * (0.8f + 0.4f * h()),
                    (0.42f + 0.5f * (1f - f)) * (0.8f + 0.35f * h()), left + 2, top + 2, left + side - 2, top + side - 2)
            }
        }
        spray(0, 0, 256, 78, 46f, 19f)
        spray(256, 0, 256, 300, 21f, 10f)
        for (column in 0 until 4) {
            val left = column * 128; val fine = column % 2 == 1
            val strands = if (fine) 5 else 3
            for (q in 0 until strands) {
                val x0 = left + 64f + (q - (strands - 1) / 2f) * (if (fine) 19f else 27f)
                val end = 512f - 246f * (0.02f + 0.42f * h()) * (if (q == strands / 2) 0.1f else 1f)
                val bend = 6.28f * h()
                var y = 256f
                val gap = if (fine) 4.2f else 6.2f
                while (y < end) {
                    val t = (y - 256f) / (end - 256f)
                    val x = x0 + 5f * sin(bend + t * 5f)
                    val size = (if (fine) 11f else 19f) * (1f - 0.45f * t)
                    val side = if (h() < 0.5f) -1f else 1f
                    leaf(x, y, (PI / 2).toFloat() - side * (0.35f + 0.75f * h()), size, size * 0.44f, (0.55f + 0.4f * h()) * (1f - 0.15f * t), left + 2, 257, left + 126, 511)
                    y += gap * (0.7f + 0.6f * h())
                }
            }
        }
        val out = ByteArray(n * n * 4)
        for (i in 0 until n * n) { val b = byte(shade[i]); out[i * 4] = b; out[i * 4 + 1] = b; out[i * 4 + 2] = b; out[i * 4 + 3] = byte(alpha[i]) }
        return Picture(n, mips(n, out, true))
    }

    private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()

    /** A tilt map of a repeating height field, with two more numbers per texel. */
    private fun relief(n: Int, height: FloatArray, strength: Float, more: (Int) -> FloatArray): Picture {
        val out = ByteArray(n * n * 4)
        for (y in 0 until n) for (x in 0 until n) {
            val i = y * n + x
            val dx = (height[y * n + (x + 1) % n] - height[y * n + (x + n - 1) % n]) * strength
            val dy = (height[((y + 1) % n) * n + x] - height[((y + n - 1) % n) * n + x]) * strength
            val l = 1f / sqrt(dx * dx + dy * dy + 1f)
            val m = more(i)
            out[i * 4] = byte(0.5f - 0.5f * dx * l); out[i * 4 + 1] = byte(0.5f - 0.5f * dy * l); out[i * 4 + 2] = byte(m[0]); out[i * 4 + 3] = byte(m[1])
        }
        return Picture(n, mips(n, out, false))
    }

    /** Half-size copies down to one texel. A cut-out keeps its share of covered area, so far leaves do not thin away. */
    private fun mips(size: Int, first: ByteArray, cut: Boolean): List<ByteArray> {
        val out = arrayListOf(first)
        val covered = if (cut) (3 until first.size step 4).count { (first[it].toInt() and 255) > 127 } / (first.size / 4f) else 0f
        var n = size
        var from = first
        while (n > 1) {
            val m = n / 2
            val to = ByteArray(m * m * 4)
            for (y in 0 until m) for (x in 0 until m) for (c in 0..3) {
                val a = (2 * y * n + 2 * x) * 4 + c; val b = a + 4; val d = a + n * 4; val e = d + 4
                to[(y * m + x) * 4 + c] = (((from[a].toInt() and 255) + (from[b].toInt() and 255) + (from[d].toInt() and 255) + (from[e].toInt() and 255) + 2) / 4).toByte()
            }
            from = to
            out += if (!cut || m < 2) to else {
                val sorted = IntArray(m * m) { to[it * 4 + 3].toInt() and 255 }.also { it.sort() }
                val edge = sorted[((1f - covered) * (sorted.size - 1)).toInt()].coerceIn(24, 230)
                val gain = 128f / edge
                to.copyOf().also { for (i in 3 until it.size step 4) it[i] = min(255f, (it[i].toInt() and 255) * gain).toInt().toByte() }
            }
            n = m
        }
        return out
    }
}
