package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Leaves as pictures of leaves: small cards cut out by the leaf picture ([WorldTextures.leaves]), many to a shrub, all
 * lit as the round bush they stand for. They are fixed in the world, never turned towards the camera.
 */
internal class Greenery(private val out: MeshBuilder, private val seed: Int) {
    private var k = 0
    private fun h(): Float { k++; return WorldNoise.hash(k, k shr 8, seed) }

    /**
     * A bush of [cards] cards at a point: [r] across, [ry] tall. [light] 0..1 is how much sky the place sees;
     * [tone] mixes its green. The picture is the broad-leaved ([picture] 0) or the fine, dense one (1).
     */
    fun bush(x: Float, y: Float, z: Float, r: Float, ry: Float, cards: Int, light: Float, tone: Float, picture: Int, deck: Float) {
        val u0 = if (picture == 1) 0.5f else 0f
        for (q in 0 until cards) {
            // Evenly round the bush, a little more on top.
            val v = 1f - 1.55f * (q + h()) / cards
            val a = q * 2.399963f + h() * 0.7f
            val s = sqrt((1f - v * v).coerceAtLeast(0f))
            val dx = s * cos(a); val dz = s * sin(a)
            val away = 0.45f + 0.3f * h()
            val cx = x + dx * r * away; val cy = y + v * ry * away; val cz = z + dz * r * away
            // The card leans half way between facing out and lying along the bush.
            val spin = h() * 2f * PI.toFloat()
            var nx = dx + 0.8f * (h() - 0.5f); var ny = v + 0.35f + 0.6f * (h() - 0.5f); var nz = dz + 0.8f * (h() - 0.5f)
            val l = 1f / sqrt(nx * nx + ny * ny + nz * nz); nx *= l; ny *= l; nz *= l
            var tx = cos(spin) - nx * (cos(spin) * nx + sin(spin) * nz); var ty = -ny * (cos(spin) * nx + sin(spin) * nz); var tz = sin(spin) - nz * (cos(spin) * nx + sin(spin) * nz)
            val tl = 1f / sqrt((tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-6f)); tx *= tl; ty *= tl; tz *= tl
            val bx = ny * tz - nz * ty; val by = nz * tx - nx * tz; val bz = nx * ty - ny * tx
            val size = r * (0.62f + 0.3f * h())
            val shade = (0.42f + 0.58f * (v * 0.5f + 0.5f)) * light
            green(tone + 0.35f * (h() - 0.5f), 0.8f + 0.35f * h())
            val first = out.vertices
            for (c in 0..3) {
                val su = if (c == 1 || c == 2) 1f else -1f; val sv = if (c >= 2) 1f else -1f
                val px = cx + (tx * su + bx * sv) * size; val py = cy + (ty * su + by * sv) * size * (ry / r).coerceIn(0.7f, 1.2f); val pz = cz + (tz * su + bz * sv) * size
                var ax = (px - x) / r; var ay = (py - y) / ry + 0.35f; var az = (pz - z) / r
                val al = 1f / sqrt((ax * ax + ay * ay + az * az).coerceAtLeast(1e-6f)); ax *= al; ay *= al; az *= al
                out.vertex(px, py, pz, ax, ay, az, rgb[0], rgb[1], rgb[2], (shade * (0.8f + 0.2f * (ay + 1f) * 0.5f)).coerceIn(0f, 1f), u0 + 0.25f + 0.24f * su, 0.25f - 0.24f * sv, deck)
            }
            out.triangle(first, first + 1, first + 2); out.triangle(first, first + 2, first + 3)
        }
    }

    /**
     * A creeper hanging [length] straight down from a point, [width] across, swinging a little out of line; (nx, nz)
     * points away from the rock.
     */
    fun vine(x: Float, y: Float, z: Float, nx: Float, nz: Float, length: Float, width: Float, light: Float, tone: Float, deck: Float) {
        val parts = (length / (width * 2.2f)).toInt().coerceIn(2, 6)
        val turn = (h() - 0.5f) * 1.6f
        val ax = nx * cos(turn) - nz * sin(turn); val az = nx * sin(turn) + nz * cos(turn)
        val sx = -az * width * 0.5f; val sz = ax * width * 0.5f
        green(tone, 0.75f + 0.3f * h())
        val picture = if (h() < 0.5f) 0f else 0.25f
        var ox = 0f; var oz = 0f
        var first = -1
        for (s in 0..parts) {
            val t = s.toFloat() / parts
            if (s > 0) { ox += (h() - 0.4f) * 0.16f * width; oz += (h() - 0.4f) * 0.16f * width }
            val w = 1f - 0.45f * t * t
            // The picture's strand once over the whole length: it ends in its own ragged tip.
            val v0 = 0.5f + 0.495f * t
            val a = out.vertex(x + sx * w + ox * ax, y - length * t, z + sz * w + oz * az, ax * 0.8f, 0.45f, az * 0.8f, rgb[0], rgb[1], rgb[2], light * (1f - 0.25f * t), picture + 0.01f, v0, deck)
            out.vertex(x - sx * w + ox * ax, y - length * t, z - sz * w + oz * az, ax * 0.8f, 0.45f, az * 0.8f, rgb[0], rgb[1], rgb[2], light * (1f - 0.25f * t), picture + 0.24f, v0, deck)
            if (s == 0) first = a else { val b = first + (s - 1) * 2; out.triangle(b, b + 1, b + 2); out.triangle(b + 1, b + 3, b + 2) }
        }
    }

    private val rgb = FloatArray(3)
    private fun green(tone: Float, bright: Float) {
        val t = tone.coerceIn(0f, 1f) * (GREENS.size - 1)
        val i = t.toInt().coerceAtMost(GREENS.size - 2)
        for (c in 0..2) rgb[c] = mix(GREENS[i][c], GREENS[i + 1][c], t - i) * bright
    }

    companion object {
        /** From a deep shaded green to a sunlit yellow one, linear. */
        private val GREENS = arrayOf(
            floatArrayOf(0.022f, 0.075f, 0.03f), floatArrayOf(0.045f, 0.13f, 0.032f),
            floatArrayOf(0.10f, 0.21f, 0.04f), floatArrayOf(0.21f, 0.30f, 0.065f),
        )
    }
}
