package com.buildplan.preview.presentation

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.stream.IntStream
import kotlin.math.floor

/**
 * The one small picture the building site is drawn with (`materials/soil.mat`, `materials/masonry.mat`): lumps of
 * broken earth of three sizes, tiling every 3.2 m. Red and green are the slope of its surface, blue its height, alpha
 * the tone of each lump. Also the roughness of plaster and concrete, from farther away. Made in code, once, off the UI
 * thread; its smaller levels are averages, so relief fades with distance instead of crawling.
 */
internal object SiteTextures {
    const val SIZE = 512
    const val METRES = 3.2

    class Picture(val size: Int, val levels: List<ByteBuffer>)

    val clumps: Picture by lazy { picture() }

    private fun hash(x: Int, y: Int, n: Int): Float {
        var h = x * 374761393 + y * 668265263 + n * 1274126177
        h = (h xor (h ushr 13)) * 1103515245
        h = h xor (h ushr 16)
        return (h and 0xffffff) / 16777216f
    }

    /** Lumps on a lattice of [cells] a side: how high the ground stands at (x, y) in 0..1 of a tile, and whose lump it is. */
    private fun lumps(x: Float, y: Float, cells: Int, seed: Int, out: FloatArray) {
        val u = x * cells; val v = y * cells
        val i = floor(u).toInt(); val k = floor(v).toInt()
        var best = 0f; var tone = 0.5f
        for (b in -1..1) for (a in -1..1) {
            val ci = (i + a).mod(cells); val ck = (k + b).mod(cells)
            val size = 0.45f + 0.55f * hash(ci, ck, seed)
            val dx = i + a + 0.2f + 0.6f * hash(ci, ck, seed + 1) - u
            val dy = k + b + 0.2f + 0.6f * hash(ci, ck, seed + 2) - v
            // A lump is a little longer one way than the other, and turned.
            val t = hash(ci, ck, seed + 3) * 3.1416f
            val c = kotlin.math.cos(t); val s = kotlin.math.sin(t)
            val p = (dx * c + dy * s) * 0.82f; val q = (dy * c - dx * s) * 1.18f
            val d = (p * p + q * q) / (size * size * 0.62f)
            if (d >= 1f) continue
            val h = (1f - d) * size
            if (h > best) { best = h; tone = hash(ci, ck, seed + 4) }
        }
        out[0] = best; out[1] = tone
    }

    private fun picture(): Picture {
        val n = SIZE
        val height = FloatArray(n * n); val tone = FloatArray(n * n)
        IntStream.range(0, n).parallel().forEach { j ->
            val q = FloatArray(2)
            for (i in 0 until n) {
                val x = (i + 0.5f) / n; val y = (j + 0.5f) / n
                lumps(x, y, 9, 11, q); val large = q[0]; val whose = q[1]
                lumps(x, y, 24, 31, q); val middle = q[0]; val small = q[1]
                lumps(x, y, 71, 57, q)
                height[j * n + i] = 0.46f * large + 0.34f * middle + 0.17f * q[0]
                tone[j * n + i] = if (middle > 0.25f) small else whose
            }
        }
        val sorted = height.copyOf().also { it.sort() }
        val lo = sorted[n * n / 50]; val hi = sorted[n * n - n * n / 50]
        // Slopes from the lumps as they would lie: the tallest about nine centimetres high.
        val metres = 0.090f / (hi - lo)
        val cell = (METRES / n).toFloat()
        var level = FloatArray(n * n * 4)
        for (j in 0 until n) for (i in 0 until n) {
            val at = j * n + i
            fun h(a: Int, b: Int) = height[b.mod(n) * n + a.mod(n)]
            level[at * 4] = 0.5f + 0.5f * ((h(i + 1, j) - h(i - 1, j)) * metres / (2 * cell)).coerceIn(-1f, 1f)
            level[at * 4 + 1] = 0.5f + 0.5f * ((h(i, j + 1) - h(i, j - 1)) * metres / (2 * cell)).coerceIn(-1f, 1f)
            level[at * 4 + 2] = ((height[at] - lo) / (hi - lo)).coerceIn(0f, 1f)
            level[at * 4 + 3] = tone[at]
        }
        val levels = ArrayList<ByteBuffer>()
        var side = n
        while (true) {
            val bytes = ByteBuffer.allocateDirect(side * side * 4).order(ByteOrder.nativeOrder())
            for (f in level) bytes.put((f * 255f + 0.5f).toInt().toByte())
            bytes.rewind()
            levels += bytes
            if (side == 1) break
            val half = side / 2
            val from = level
            level = FloatArray(half * half * 4) { v ->
                val c = v % 4; val i = v / 4 % half * 2; val j = v / 4 / half * 2
                (from[(j * side + i) * 4 + c] + from[(j * side + i + 1) * 4 + c] + from[((j + 1) * side + i) * 4 + c] + from[((j + 1) * side + i + 1) * 4 + c]) / 4
            }
            side = half
        }
        return Picture(n, levels)
    }
}
