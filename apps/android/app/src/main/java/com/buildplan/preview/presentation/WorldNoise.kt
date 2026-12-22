package com.buildplan.preview.presentation

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * The noise the island's world is carved with: a smooth value noise and a cellular one over a fixed table of 256
 * numbers. Deterministic (the same bytes on every phone and every run), allocation-free and safe to call from several
 * threads at once.
 */
internal object WorldNoise {
    private val P = IntArray(512)
    private val V = FloatArray(256) { it / 127.5f - 1f }

    init {
        val order = IntArray(256) { it }
        var s = 20141
        fun next(n: Int): Int { s = s * 1103515245 + 12345; return ((s ushr 8) and 0x7fffff) % n }
        for (i in 255 downTo 1) { val j = next(i + 1); val t = order[i]; order[i] = order[j]; order[j] = t }
        for (i in 0 until 512) P[i] = order[i and 255]
    }

    private fun floorInt(v: Float): Int { val i = v.toInt(); return if (v < i) i - 1 else i }

    /** A stable pseudo-random number in [0, 1) for three integers. */
    fun hash(x: Int, y: Int, z: Int): Float = P[P[P[x and 255] + (y and 255)] + (z and 255)] / 256f

    /** Smooth value noise in [−1, 1], one feature per unit. */
    fun value(x: Float, y: Float, z: Float): Float {
        val xi = floorInt(x); val yi = floorInt(y); val zi = floorInt(z)
        val fx = x - xi; val fy = y - yi; val fz = z - zi
        val u = fx * fx * fx * (fx * (fx * 6 - 15) + 10)
        val v = fy * fy * fy * (fy * (fy * 6 - 15) + 10)
        val w = fz * fz * fz * (fz * (fz * 6 - 15) + 10)
        val a = P[xi and 255]; val b = P[(xi + 1) and 255]
        val y0 = yi and 255; val y1 = (yi + 1) and 255
        val z0 = zi and 255; val z1 = (zi + 1) and 255
        val aa = P[a + y0]; val ab = P[a + y1]; val ba = P[b + y0]; val bb = P[b + y1]
        val x00 = V[P[aa + z0]].let { it + (V[P[ba + z0]] - it) * u }
        val x10 = V[P[ab + z0]].let { it + (V[P[bb + z0]] - it) * u }
        val x01 = V[P[aa + z1]].let { it + (V[P[ba + z1]] - it) * u }
        val x11 = V[P[ab + z1]].let { it + (V[P[bb + z1]] - it) * u }
        val y0m = x00 + (x10 - x00) * v
        val y1m = x01 + (x11 - x01) * v
        return y0m + (y1m - y0m) * w
    }

    /** 1 along thin sheets where the noise crosses zero, falling to 0 beside them: clefts when taken away. */
    fun ridge(x: Float, y: Float, z: Float): Float = 1f - abs(value(x, y, z))

    /**
     * Cellular noise, one cell per unit: into [out] the distances to the nearest and the second nearest seed, the
     * nearest cell's own number in [0, 1) and how high the point lies on that cell's own tilted face (about ±0.5).
     */
    fun cells(x: Float, y: Float, z: Float, out: FloatArray) {
        val xi = floorInt(x); val yi = floorInt(y); val zi = floorInt(z)
        var f1 = 9f; var f2 = 9f; var id = 0
        var ox = 0f; var oy = 0f; var oz = 0f
        for (k in -1..1) for (j in -1..1) {
            val a = zi + k; val b = yi + j
            for (i in -1..1) {
                val h = P[P[P[(xi + i) and 255] + (b and 255)] + (a and 255)]
                val dx = xi + i + 0.15f + 0.7f * P[h] / 256f - x
                val dy = b + 0.15f + 0.7f * P[h + 1] / 256f - y
                val dz = a + 0.15f + 0.7f * P[h + 2] / 256f - z
                val d = dx * dx + dy * dy + dz * dz
                if (d < f1) { f2 = f1; f1 = d; id = h; ox = dx; oy = dy; oz = dz } else if (d < f2) f2 = d
            }
        }
        out[0] = sqrt(f1); out[1] = sqrt(f2); out[2] = P[id + 7] / 256f
        out[3] = ox * V[P[id + 11]] + 0.6f * oy * V[P[id + 13]] + oz * V[P[id + 17]]
    }

    /**
     * Forms on a tile of [px] × [py] cells in the plane, for the baked pictures: the highest of the forms standing at
     * the nine nearest cells, so they meet in natural creases. [round]: domes of different size, as in cloud;
     * otherwise tilted faces, as in broken stone. About 0..1.
     */
    fun forms(x: Float, y: Float, px: Int, py: Int, seed: Int, round: Boolean): Float {
        val xi = floor(x).toInt(); val yi = floor(y).toInt()
        var best = 0f
        for (j in -1..1) for (i in -1..1) {
            val cx = Math.floorMod(xi + i, px); val cy = Math.floorMod(yi + j, py)
            val h = P[P[P[(cx + seed) and 255] + cy] + (seed and 255)]
            val dx = xi + i + 0.1f + 0.8f * P[h] / 256f - x
            val dy = yi + j + 0.1f + 0.8f * P[h + 1] / 256f - y
            val d = dx * dx + dy * dy
            val v = if (round) {
                val r = 0.55f + 0.45f * P[h + 2] / 256f
                if (d < r * r) sqrt(r * r - d) else 0f
            } else 0.55f + 0.30f * V[P[h + 2]] + 0.62f * (dx * V[P[h + 3]] + dy * V[P[h + 4]]) - 0.42f * sqrt(d)
            if (v > best) best = v
        }
        return best
    }

    /** Value noise on a tile of [px] × [py] cells, [−1, 1]. */
    fun tile(x: Float, y: Float, px: Int, py: Int, seed: Int): Float {
        val xi = floor(x).toInt(); val yi = floor(y).toInt()
        val fx = x - xi; val fy = y - yi
        val u = fx * fx * (3 - 2 * fx); val v = fy * fy * (3 - 2 * fy)
        fun at(i: Int, j: Int) = V[P[P[P[(Math.floorMod(i, px) + seed) and 255] + (Math.floorMod(j, py) and 255)] + ((seed * 7) and 255)]]
        val a = at(xi, yi) + (at(xi + 1, yi) - at(xi, yi)) * u
        val b = at(xi, yi + 1) + (at(xi + 1, yi + 1) - at(xi, yi + 1)) * u
        return a + (b - a) * v
    }

    /** Run [work] for 0 until [n] on up to four threads and wait: only ever called off the UI thread. */
    fun parallel(n: Int, work: (Int) -> Unit) {
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        if (threads == 1 || n < 2) { for (i in 0 until n) work(i); return }
        val next = java.util.concurrent.atomic.AtomicInteger()
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable>()
        fun drain() {
            try {
                while (true) { val i = next.getAndIncrement(); if (i >= n) return; work(i) }
            } catch (t: Throwable) { failure.compareAndSet(null, t); next.set(n) }
        }
        val helpers = List(threads - 1) { Thread({ drain() }, "world-$it").apply { isDaemon = true; start() } }
        drain()
        for (h in helpers) h.join()
        failure.get()?.let { throw it }
    }
}

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun ramp(e0: Float, e1: Float, v: Float): Float {
    val t = ((v - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
/** The smaller of two distances, rounded where they meet over a width of [k]. */
internal fun blendMin(a: Float, b: Float, k: Float): Float {
    val h = (k - abs(a - b)).coerceAtLeast(0f) / k
    return minOf(a, b) - h * h * k * 0.25f
}
