package com.buildplan.preview.presentation

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * OWNER (1418): "dopracuj ziemię i trawę, bo słabo wygląda". The two pictures the ground is drawn with
 * (`materials/soil.mat`), each a tile painted from thousands of single things lying over one another, not from noise:
 * the blades of a mown lawn, and crumbs, clods and stones of dug earth. Red and green are the slope of what lies on
 * top, blue how high it lies, alpha its own tone. Made in code, once, off the UI thread; the engine makes the smaller
 * levels, plain averages, so the detail fades with distance instead of crawling.
 */
internal object GroundTextures {
    const val SIZE = 512
    /** How many metres one tile covers. */
    const val TURF_M = 1.05
    const val EARTH_M = 2.1

    /** Where they are kept between two starts of the app; set by the app at its start. */
    @Volatile var store: KeptHouse? = null

    val turf: SiteTextures.Picture by lazy { store?.picture("turf", ::blades) ?: blades() }
    /** How many metres [lay] covers before it comes again. */
    const val LAY_M = 24.0

    /** How unevenly things grow: r patches of a stride, g of a few metres, b clover, a daisies. Each runs like spilt water, never along a grid. */
    val lay: SiteTextures.Picture by lazy { store?.picture("lay", ::growth) ?: growth() }
    val earth: SiteTextures.Picture by lazy { store?.picture("earth", ::crumbs) ?: crumbs() }

    /** All of them, on the calling (background) thread. */
    fun warm() { turf; earth; lay }

    private class Dice(private var state: Int) {
        fun next(): Float { state = state * 1103515245 + 12345; return ((state ushr 9) and 0x3fffff) / 4194304f }
        fun next(a: Float, b: Float) = a + (b - a) * next()
    }

    private fun blades(): SiteTextures.Picture {
        val n = SIZE
        val high = FloatArray(n * n); val sx = FloatArray(n * n); val sy = FloatArray(n * n); val tone = FloatArray(n * n) { 0.30f }
        val dice = Dice(7129)
        repeat(BLADES) {
            // Longest and highest blades last or first makes no difference: the higher one covers.
            var x = dice.next() * n; var y = dice.next() * n
            var way = dice.next() * 2f * PI.toFloat()
            val bend = dice.next(-0.020f, 0.020f)
            val long = dice.next(9f, 21f)
            val wide = dice.next(0.75f, 1.45f)
            val foot = dice.next(0.05f, 0.42f); val rise = dice.next(0.38f, 0.66f)
            val roll = dice.next(-0.75f, 0.75f)
            // One in fifteen has withered.
            val own = if (dice.next() < 0.045f) dice.next(0.90f, 1f) else dice.next(0.05f, 0.80f)
            val steps = (long * 1.6f).toInt()
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val c = cos(way); val d = sin(way)
                val w = wide * (1f - t * t * 0.85f)
                // It rises, arches over and its tip comes down again.
                val z = foot + rise * (1.7f * t - 0.95f * t * t)
                val climb = rise * (1.7f - 1.9f * t) * 0.9f
                var a = -w
                while (a <= w) {
                    val i = Math.floorMod((x - d * a).toInt(), n); val k = Math.floorMod((y + c * a).toInt(), n)
                    val at = k * n + i
                    if (z > high[at]) {
                        high[at] = z; tone[at] = own
                        // Folded along its middle, turned a little to one side, and leaning the way it grows.
                        val fold = roll + 0.35f * a / w
                        sx[at] = -d * fold - c * climb * 0.8f; sy[at] = c * fold - d * climb * 0.8f
                    }
                    a += 0.6f
                }
                x += c * long / steps; y += d * long / steps; way += bend
            }
        }
        return picture { at, out -> out[0] = 0.5f + 0.5f * sx[at]; out[1] = 0.5f + 0.5f * sy[at]; out[2] = high[at] * 1.05f; out[3] = tone[at] }
    }

    private fun growth(): SiteTextures.Picture {
        val n = LAY
        val fields = intArrayOf(19, 7, 6, 5).mapIndexed { c, cells -> field(n, cells, 11 + 17 * c) }
        val bytes = ByteBuffer.allocateDirect(n * n * 4).order(ByteOrder.nativeOrder())
        for (at in 0 until n * n) for (f in fields) bytes.put((f[at].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
        bytes.rewind()
        return SiteTextures.Picture(n, bytes)
    }

    /** Four octaves over [cells] to a side, pulled out of their lattice by two others; its middle 0.5, two thirds of it within 0.2. */
    private fun field(n: Int, cells: Int, seed: Int): FloatArray {
        val out = FloatArray(n * n)
        WorldNoise.parallel(n) { k ->
            for (i in 0 until n) {
                val x = i.toFloat() / n; val y = k.toFloat() / n
                val u = x + 0.55f / cells * WorldNoise.tile(x * cells, y * cells, cells, cells, seed + 1) + 0.25f / cells * WorldNoise.tile(x * cells * 3, y * cells * 3, cells * 3, cells * 3, seed + 2)
                val v = y + 0.55f / cells * WorldNoise.tile(x * cells, y * cells, cells, cells, seed + 3) + 0.25f / cells * WorldNoise.tile(x * cells * 3, y * cells * 3, cells * 3, cells * 3, seed + 4)
                var sum = 0f; var of = cells; var part = 1f
                repeat(4) { o -> sum += part * WorldNoise.tile(u * of, v * of, of, of, seed + 5 + o); of = of * 2 + 1; part *= 0.52f }
                out[k * n + i] = sum
            }
        }
        val mean = out.average().toFloat()
        var spread = 0.0
        for (v in out) spread += (v - mean) * (v - mean)
        val by = 0.2f / sqrt(spread / out.size).toFloat()
        for (i in out.indices) out[i] = 0.5f + (out[i] - mean) * by
        return out
    }

    private fun crumbs(): SiteTextures.Picture {
        val n = SIZE
        val high = FloatArray(n * n); val tone = FloatArray(n * n)
        WorldNoise.parallel(n) { k ->
            for (i in 0 until n) {
                val x = i.toFloat() / n; val y = k.toFloat() / n
                val at = k * n + i
                high[at] = 6.5f * WorldNoise.tile(x * 5, y * 5, 5, 5, 3) + 3.2f * WorldNoise.tile(x * 13, y * 13, 13, 13, 5) + 1.4f * WorldNoise.tile(x * 37, y * 37, 37, 37, 9) + 0.8f * WorldNoise.tile(x * 111, y * 111, 111, 111, 17)
                tone[at] = 0.36f + 0.12f * WorldNoise.tile(x * 61, y * 61, 61, 61, 29)
            }
        }
        val ground = high.copyOf()
        val dice = Dice(40213)
        // Few large ones, many small: from a fist down to a grain.
        for (pass in PASSES) repeat(pass.count) {
            val cx = dice.next() * n; val cy = dice.next() * n
            val r = dice.next(pass.from, pass.to)
            // Clods lie together where the ground was dug, and hardly any where it is trodden.
            val here = WorldNoise.tile(cx / n * 4, cy / n * 4, 4, 4, 41)
            if (here * 0.8f + 0.55f < dice.next() * pass.gathers) return@repeat
            val stone = dice.next() < pass.stones
            val own = if (stone) dice.next(0.84f, 1f) else dice.next(0.06f, 0.70f)
            val turn = dice.next() * PI.toFloat(); val c = cos(turn); val d = sin(turn)
            val slim = dice.next(0.68f, 1f)
            val foot = ground[Math.floorMod(cy.toInt(), n) * n + Math.floorMod(cx.toInt(), n)]
            val tall = r * (if (stone) dice.next(0.35f, 0.6f) else dice.next(0.55f, 0.95f)) * 0.62f
            // Broken, not rolled: a few flat sides at angles of its own.
            val sides = FloatArray(5) { it * 1.2566f + dice.next(-0.5f, 0.5f) }
            val cut = FloatArray(5) { dice.next(0.62f, 1.05f) }
            val reach = (r + 1.5f).toInt()
            for (b in -reach..reach) for (a in -reach..reach) {
                val u = (a * c + b * d) / r; val v = (b * c - a * d) / (r * slim)
                var q = sqrt(u * u + v * v)
                if (!stone) for (f in 0..4) q = max(q, (u * cos(sides[f]) + v * sin(sides[f])) / cut[f])
                if (q >= 1f) continue
                val z = foot - 0.15f * tall + tall * (if (stone) sqrt(1f - q * q) else min1(1.45f * (1f - q * q)))
                val at = Math.floorMod(cy.toInt() + b, n) * n + Math.floorMod(cx.toInt() + a, n)
                if (z > high[at]) { high[at] = z; tone[at] = own }
            }
        }
        val sorted = high.copyOf().also { it.sort() }
        val lo = sorted[n * n / 100]; val hi = sorted[n * n - n * n / 100]
        fun h(i: Int, k: Int) = high[Math.floorMod(k, n) * n + Math.floorMod(i, n)]
        return picture { at, out ->
            val i = at % n; val k = at / n
            // A slope of one and a quarter fills the byte.
            out[0] = 0.5f + (h(i + 1, k) - h(i - 1, k)) * 0.5f * 0.4f
            out[1] = 0.5f + (h(i, k + 1) - h(i, k - 1)) * 0.5f * 0.4f
            out[2] = (high[at] - lo) / (hi - lo)
            out[3] = tone[at]
        }
    }

    private fun min1(v: Float) = if (v > 1f) 1f else v

    private class Pass(val count: Int, val from: Float, val to: Float, val gathers: Float, val stones: Float)

    private inline fun picture(texel: (Int, FloatArray) -> Unit): SiteTextures.Picture {
        val bytes = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder())
        val out = FloatArray(4)
        for (at in 0 until SIZE * SIZE) {
            texel(at, out)
            for (c in 0..3) bytes.put((out[c].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
        }
        bytes.rewind()
        return SiteTextures.Picture(SIZE, bytes)
    }

    private const val LAY = 256
    private const val BLADES = 27_000
    private val PASSES = listOf(Pass(90, 7f, 13f, 1.5f, 0.05f), Pass(700, 3.5f, 7f, 1.2f, 0.10f), Pass(5200, 1.8f, 3.5f, 1.0f, 0.09f), Pass(15000, 1.0f, 1.8f, 0.8f, 0.05f))
}
