package com.buildplan.preview.presentation

import kotlin.math.*

/**
 * A small picture of a plant for the palette, drawn from the very model that stands in the garden: a plain rasteriser
 * with a depth map and one sun, run once per kind away from the main thread. ARGB, premultiplied, clear around it.
 */
internal object PlantPicture {
    private const val OVER = 3

    fun draw(mesh: PlantMesh, size: Int): IntArray {
        val n = size * OVER
        // Seen from the front, a little from the side and above.
        val cy = cos(0.45f); val sy = sin(0.45f); val cp = cos(0.36f); val sp = sin(0.36f)
        val count = mesh.vertexCount
        val x = FloatArray(count); val y = FloatArray(count); val z = FloatArray(count)
        var left = Float.MAX_VALUE; var right = -left; var low = left; var high = -left
        for (v in 0 until count) {
            val px = mesh.positions[v * 3]; val py = mesh.positions[v * 3 + 1]; val pz = mesh.positions[v * 3 + 2]
            val qz = px * sy + pz * cy
            x[v] = px * cy - pz * sy; y[v] = py * cp - qz * sp; z[v] = py * sp + qz * cp
            left = min(left, x[v]); right = max(right, x[v]); low = min(low, y[v]); high = max(high, y[v])
        }
        val scale = n * 0.92f / max(right - left, high - low)
        val ox = n / 2f - (left + right) / 2 * scale
        val oy = n * 0.96f + low * scale
        for (v in 0 until count) { x[v] = x[v] * scale + ox; y[v] = oy - y[v] * scale }
        val depth = FloatArray(n * n) { -Float.MAX_VALUE }
        val rgb = FloatArray(n * n * 3)
        val shade = FloatArray(count) { v ->
            val nx = mesh.normals[v * 3]; val ny = mesh.normals[v * 3 + 1]; val nz = mesh.normals[v * 3 + 2]
            val sun = (nx * -0.42f + ny * 0.72f + nz * 0.55f).coerceAtLeast(0f)
            (0.50f + 0.12f * ny + 0.62f * sun) * (0.45f + 0.55f * mesh.light[v])
        }
        for (t in mesh.indices.indices step 3) {
            val a = mesh.indices[t].toInt() and 0xffff; val b = mesh.indices[t + 1].toInt() and 0xffff; val c = mesh.indices[t + 2].toInt() and 0xffff
            val area = (x[b] - x[a]) * (y[c] - y[a]) - (y[b] - y[a]) * (x[c] - x[a])
            if (abs(area) < 1e-4f) continue
            for (j in max(0, floor(min(y[a], min(y[b], y[c]))).toInt())..min(n - 1, ceil(max(y[a], max(y[b], y[c]))).toInt()))
                for (i in max(0, floor(min(x[a], min(x[b], x[c]))).toInt())..min(n - 1, ceil(max(x[a], max(x[b], x[c]))).toInt())) {
                    val px = i + 0.5f; val py = j + 0.5f
                    val wb = ((px - x[a]) * (y[c] - y[a]) - (py - y[a]) * (x[c] - x[a])) / area
                    val wc = ((x[b] - x[a]) * (py - y[a]) - (y[b] - y[a]) * (px - x[a])) / area
                    val wa = 1 - wb - wc
                    if (wa < 0 || wb < 0 || wc < 0) continue
                    val d = wa * z[a] + wb * z[b] + wc * z[c]
                    val at = j * n + i
                    if (d <= depth[at]) continue
                    depth[at] = d
                    val s = wa * shade[a] + wb * shade[b] + wc * shade[c]
                    for (k in 0..2) rgb[at * 3 + k] = (wa * mesh.colours[a * 3 + k] + wb * mesh.colours[b * 3 + k] + wc * mesh.colours[c * 3 + k]) * s
                }
        }
        return IntArray(size * size) { at ->
            var r = 0f; var g = 0f; var b = 0f; var cover = 0
            for (j in 0 until OVER) for (i in 0 until OVER) {
                val q = (at / size * OVER + j) * n + at % size * OVER + i
                if (depth[q] == -Float.MAX_VALUE) continue
                cover++
                r += min(1f, rgb[q * 3]); g += min(1f, rgb[q * 3 + 1]); b += min(1f, rgb[q * 3 + 2])
            }
            fun byte(v: Float) = (v * 255 / (OVER * OVER)).roundToInt()
            (cover * 255 / (OVER * OVER) shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
        }
    }
}
