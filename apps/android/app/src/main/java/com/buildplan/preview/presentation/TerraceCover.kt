package com.buildplan.preview.presentation

import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import kotlin.math.abs
import kotlin.math.round

/**
 * v3.55.4: what the shader needs to know about a terrace's covering laid as pieces (`TERRACE_COVER`), read from the
 * pieces' own vertices: the direction they run (the longest horizontal edge) and the row pitch (a board and its gap),
 * so each piece gets one tone of its own. The pieces lie on a grid anchored at the plan origin (the compiler's
 * `compileTerraceCover`), so a row's index is its position over the pitch. Nothing here names a house or a coordinate.
 */
object TerraceCover {
    const val DEFAULT_PITCH = 0.147f

    private fun vertex(o: SceneObject, i: Int) = Triple(o.positions[i * 3].toDouble(), o.positions[i * 3 + 1].toDouble(), o.positions[i * 3 + 2].toDouble())

    /** True when the pieces run along the render z axis. */
    fun alongZ(o: SceneObject?, part: ScenePart): Boolean {
        if (o == null || part.count < 3) return false
        var best = 0.0
        var z = false
        val n = minOf(part.count, 600) / 3 * 3
        for (t in 0 until n step 3) for (e in 0 until 3) {
            val (ax, ay, az) = vertex(o, part.first + t + e)
            val (bx, by, bz) = vertex(o, part.first + t + (e + 1) % 3)
            if (abs(ay - by) > 1e-4) continue
            val len = abs(ax - bx) + abs(az - bz)
            if (len > best) { best = len; z = abs(az - bz) > abs(ax - bx) }
        }
        return z
    }

    /** The row pitch across the pieces: the most common distance from a piece's edge to the next row's same edge. */
    fun pitchOf(o: SceneObject?, part: ScenePart): Float {
        if (o == null || part.count < 3) return DEFAULT_PITCH
        val z = alongZ(o, part)
        val across = HashSet<Long>()
        for (v in part.first until part.first + part.count) {
            val (x, _, zz) = vertex(o, v)
            across.add(round((if (z) x else zz) * 10000).toLong())
        }
        val sorted = across.sorted()
        if (sorted.size < 4) return DEFAULT_PITCH
        val counts = HashMap<Long, Int>()
        for (i in 0 until sorted.size - 2) counts.merge(sorted[i + 2] - sorted[i], 1, Int::plus)
        val pitch = counts.maxByOrNull { it.value }?.key ?: return DEFAULT_PITCH
        return (pitch / 10000.0).toFloat().takeIf { it > 0.02f } ?: DEFAULT_PITCH
    }
}
