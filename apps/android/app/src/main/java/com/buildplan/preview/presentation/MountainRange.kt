package com.buildplan.preview.presentation

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A mountain range on the horizon: a line of peaks as a field of heights, folded into ridges and then worn by water.
 *
 * OWNER (1415): the ranges had too little detail. They were made like the towers near by, from a solid eight steps high,
 * and read as smooth lumps. A slope that far off is a field of heights: ridges come from folded noise, and the gullies
 * between them from drops of rain that carry stone down and leave it where the slope eases. All of it happens once, at
 * the desk (`WorldStore`).
 */
internal class MountainRange(private val foot: Float, private val crown: Float, private val seed: Int, fine: Boolean) {
    /** Cells of the drawn grid along and across the range; the water runs on one twice as fine. */
    private val nu = if (fine) 104 else 78
    private val nv = if (fine) 62 else 46
    private val mu = nu * 2 + 1
    private val mv = nv * 2 + 1
    /** Half the length and half the width of the field, and one step of the fine grid. */
    val long = foot * 1.75f
    private val step = 2 * long / (mu - 1)
    val wide = step * (mv - 1) / 2
    private val h = FloatArray(mu * mv)

    private class Peak(val u: Float, val v: Float, val top: Float, val reach: Float)

    init {
        val n = WorldNoise
        val count = 6
        val peaks = List(count) { i ->
            val along = (i - (count - 1) / 2f) / count
            Peak(along * 2.25f * foot + 0.16f * foot * (n.hash(i, seed, 6) - 0.5f), 0.34f * foot * (n.hash(i, seed, 7) - 0.5f),
                1f - 0.62f * abs(along) - 0.42f * n.hash(i, seed, 2), foot * (0.62f + 0.30f * n.hash(i, seed, 3)))
        }
        val best = peaks.maxOf { it.top }
        WorldNoise.parallel(mv) { j ->
            for (i in 0 until mu) {
                val u = -long + i * step; val v = -wide + j * step
                val k = 1f / foot
                val bu = u + 0.20f * foot * n.value(u * 1.7f * k + seed, 1f, v * 1.7f * k); val bv = v + 0.20f * foot * n.value(u * 1.7f * k + seed, 7f, v * 1.7f * k)
                var body = 0f; var off = 9f
                for (p in peaks) {
                    val d = hypot(bu - p.u, (bv - p.v) * 1.15f) / p.reach
                    off = min(off, d)
                    if (d < 1f) { val s = 1f - d; body = smoothMax(body, p.top / best * s * (0.55f + 0.45f * s), 0.05f) }
                }
                // Folded noise: each finer fold is strongest on the crest of the coarser one.
                var f = 2.1f * k; var a = 0.55f; var sum = 0f; var keep = 1f
                for (o in 0 until 6) {
                    val r = 1f - abs(n.value(bu * f + seed * 1.3f, o * 3.1f, bv * f + o * 5f)) * 1.35f
                    val s = max(r, 0f).let { it * it } * keep
                    sum += a * s
                    keep = (s * 1.7f).coerceIn(0f, 1f)
                    f *= 2.07f; a *= 0.5f
                }
                // Beyond the last slope the field sinks, or it would lie in the valleys of the cloud like a lake.
                h[j * mu + i] = crown * (body * (0.62f + 0.62f * sum) - 0.02f - 0.35f * max(0f, off - 0.92f))
            }
        }
        wear(if (fine) 26_000 else 16_000)
        blunt()
        val top = h.max()
        for (i in h.indices) h[i] *= crown / top
    }

    private fun smoothMax(a: Float, b: Float, k: Float): Float { val t = (0.5f + 0.5f * (a - b) / k).coerceIn(0f, 1f); return mix(b, a, t) + k * t * (1 - t) }

    /** Drops of rain, one after another: each takes stone where it runs fast and lays it down where it slows. */
    private fun wear(drops: Int) {
        val high = crown
        for (d in 0 until drops) {
            var x = 1f + (mu - 3) * Scenery.hash01(d * 2 + seed * 7919).toFloat(); var y = 1f + (mv - 3) * Scenery.hash01(d * 2 + 1 + seed * 104729).toFloat()
            var dx = 0f; var dy = 0f; var speed = 1f; var water = 1f; var load = 0f
            for (life in 0 until 34) {
                val i = x.toInt(); val j = y.toInt()
                if (i !in 1 until mu - 2 || j !in 1 until mv - 2) break
                val fx = x - i; val fy = y - j; val o = j * mu + i
                val a = h[o]; val b = h[o + 1]; val c = h[o + mu]; val e = h[o + mu + 1]
                val here = (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + e * fx) * fy
                if (here < -0.01f * high) break
                val gx = (b - a) * (1 - fy) + (e - c) * fy; val gy = (c - a) * (1 - fx) + (e - b) * fx
                dx = dx * 0.08f - gx * 0.92f; dy = dy * 0.08f - gy * 0.92f
                val l = hypot(dx, dy); if (l < 1e-6f) break
                dx /= l; dy /= l; x += dx; y += dy
                val i1 = x.toInt(); val j1 = y.toInt()
                if (i1 !in 1 until mu - 2 || j1 !in 1 until mv - 2) break
                val f1 = x - i1; val g1 = y - j1; val q = j1 * mu + i1
                val next = (h[q] * (1 - f1) + h[q + 1] * f1) * (1 - g1) + (h[q + mu] * (1 - f1) + h[q + mu + 1] * f1) * g1
                val drop = (next - here) / high
                val room = max(-drop, 0.0012f) * speed * water * 3.2f
                if (load > room || drop > 0) {
                    val lay = high * if (drop > 0) min(drop, load) else (load - room) * 0.3f
                    load -= lay / high
                    h[o] += lay * (1 - fx) * (1 - fy); h[o + 1] += lay * fx * (1 - fy); h[o + mu] += lay * (1 - fx) * fy; h[o + mu + 1] += lay * fx * fy
                } else {
                    val take = min((room - load) * 0.36f, -drop) * high
                    load += take / high
                    // Out of a small round of ground, not one point, or the drops drill holes.
                    for (t in -1..1) for (s in -1..1) h[o + t * mu + s] -= take * KERNEL[(t + 1) * 3 + s + 1]
                }
                speed = sqrt(max(speed * speed - drop * 9f, 0.02f)); water *= 0.97f
            }
        }
    }

    /** What the water left standing alone is a needle, one cell wide: it is taken down to what its neighbours would hold up. */
    private fun blunt() = repeat(3) {
        val was = h.copyOf()
        for (j in 1 until mv - 1) for (i in 1 until mu - 1) {
            val o = j * mu + i
            val round = max(max(was[o - 1] + was[o + 1], was[o - mu] + was[o + mu]), max(was[o - mu - 1] + was[o + mu + 1], was[o - mu + 1] + was[o + mu - 1])) / 2
            h[o] = min(was[o], round + 0.45f * step)
        }
    }

    private fun at(i: Int, j: Int) = h[j.coerceIn(0, mv - 1) * mu + i.coerceIn(0, mu - 1)]

    /** How much of the sky the place sees, 0..1. */
    private fun open(i: Int, j: Int): Float {
        val here = at(i, j); var sum = 0f
        for (k in 0 until 8) {
            var steep = 0f
            for (r in STRIDES) steep = max(steep, (at(i + (DX[k] * r), j + (DY[k] * r)) - here) / (r * step * if (k and 1 == 1) 1.414f else 1f))
            sum += 1f - steep / sqrt(1f + steep * steep)
        }
        return sum / 8
    }

    /**
     * The range at ([x], [z]) turned by [turn], its zero [deck] high, everything [metre] times its own size; [cloud] is
     * the height of the cloud beside a place. What lies under the cloud is left out.
     */
    fun mesh(x: Double, z: Double, turn: Float, metre: Float, deck: Float, cloud: (Float, Float) -> Float): WorldMesh {
        val n = WorldNoise
        val cs = cos(turn); val sn = sin(turn)
        val out = MeshBuilder()
        val index = IntArray((nu + 1) * (nv + 1)) { -1 }
        fun px(u: Float, v: Float) = (x + (u * cs - v * sn) * metre).toFloat()
        fun pz(u: Float, v: Float) = (z + (u * sn + v * cs) * metre).toFloat()
        val beside = FloatArray(index.size); val high = FloatArray(index.size)
        for (b in 0..nv) for (a in 0..nu) {
            val u = -long + a * 2 * step; val v = -wide + b * 2 * step
            beside[b * (nu + 1) + a] = cloud(px(u, v), pz(u, v)); high[b * (nu + 1) + a] = deck + at(a * 2, b * 2) * metre
        }
        val under = 0.006f * crown * metre
        fun vertex(a: Int, b: Int): Int {
            val o = b * (nu + 1) + a
            if (index[o] >= 0) return index[o]
            val i = a * 2; val j = b * 2
            val u = -long + i * step; val v = -wide + j * step; val y = at(i, j)
            val gu = (at(i + 1, j) - at(i - 1, j)) / (2 * step); val gv = (at(i, j + 1) - at(i, j - 1)) / (2 * step)
            val l = 1f / sqrt(1f + gu * gu + gv * gv)
            val nx = (-gu * cs + gv * sn) * l; val nz = (-gu * sn - gv * cs) * l
            val t = (y / crown).coerceIn(0f, 1f)
            val proud = (y - (at(i - 3, j) + at(i + 3, j) + at(i, j - 3) + at(i, j + 3)) / 4) / (3 * step)
            val patch = n.value(u * 5f / foot + seed, 2f, v * 5f / foot); val fine = n.value(u * 17f / foot + seed, 5f, v * 17f / foot)
            // Bare rock where it is steep, beds of it in two tones; grass and forest below, snow above where it can lie.
            val bed = n.value(u * 1.1f / foot + 3f, t * 17f + 0.6f * patch, v * 1.1f / foot + seed)
            val warm = ramp(-0.35f, 0.4f, bed)
            val pale = ramp(-0.12f, 0.35f, proud) * 0.75f
            val sky = open(i, j)
            val lies = ramp(0.50f, 0.74f, l + 0.10f * fine)
            val snow = ramp(0.44f, 0.60f, t + 0.08f * patch - 0.06f * ramp(0f, 0.3f, proud)) * ramp(0.30f, 0.50f, l + 0.14f * fine)
            val meadow = lies * ramp(0.62f, 0.44f, t + 0.10f * patch)
            val forest = ramp(0.40f, 0.62f, l + 0.10f * patch) * ramp(0.40f, 0.24f, t + 0.12f * patch + 0.05f * fine)
            var r = 0f; var g = 0f; var bl = 0f
            for (c in 0..2) {
                var w = mix(COLD[c], WARM[c], warm)
                w = mix(w, PALE[c], pale)
                w *= 0.72f + 0.42f * sky
                w = mix(w, mix(MEADOW[c], DRY[c], ramp(-0.4f, 0.5f, fine)), meadow * 0.9f)
                w = mix(w, FOREST[c] * (0.8f + 0.5f * (fine + 0.5f)), forest)
                w = mix(w, SNOW[c], snow)
                when (c) { 0 -> r = w; 1 -> g = w; else -> bl = w }
            }
            return out.vertex(px(u, v), high[o], pz(u, v), nx, l, nz, r, g, bl, ramp(0.25f, 0.95f, sky), deck = beside[o]).also { index[o] = it }
        }
        for (b in 0 until nv) for (a in 0 until nu) {
            val o = b * (nu + 1) + a
            val corners = intArrayOf(o, o + 1, o + nu + 1, o + nu + 2)
            if (corners.all { high[it] < beside[it] - under }) continue
            // The fold follows the crest or the gully, never across it.
            if (abs(high[o] - high[o + nu + 2]) < abs(high[o + 1] - high[o + nu + 1])) {
                out.triangle(vertex(a, b), vertex(a + 1, b + 1), vertex(a + 1, b)); out.triangle(vertex(a, b), vertex(a, b + 1), vertex(a + 1, b + 1))
            } else {
                out.triangle(vertex(a, b), vertex(a, b + 1), vertex(a + 1, b)); out.triangle(vertex(a + 1, b), vertex(a, b + 1), vertex(a + 1, b + 1))
            }
        }
        return out.build()
    }

    private companion object {
        val KERNEL = floatArrayOf(0.06f, 0.11f, 0.06f, 0.11f, 0.32f, 0.11f, 0.06f, 0.11f, 0.06f)
        val STRIDES = intArrayOf(1, 2, 4, 8, 14)
        val DX = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
        val DY = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
        // Linear albedo, as in [RockForm]: colder and paler, for the air already lies between.
        val PALE = floatArrayOf(0.52f, 0.51f, 0.49f)
        val WARM = floatArrayOf(0.35f, 0.315f, 0.275f)
        val COLD = floatArrayOf(0.20f, 0.215f, 0.24f)
        val MEADOW = floatArrayOf(0.115f, 0.175f, 0.052f)
        val DRY = floatArrayOf(0.205f, 0.215f, 0.085f)
        val FOREST = floatArrayOf(0.028f, 0.062f, 0.024f)
        val SNOW = floatArrayOf(0.90f, 0.905f, 0.93f)
    }
}
