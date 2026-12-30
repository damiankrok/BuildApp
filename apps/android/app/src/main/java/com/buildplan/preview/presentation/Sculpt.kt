package com.buildplan.preview.presentation

import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * OWNER (1434): "chce mieć możliwość ustawienia go ręcznie, trochę samemu jak w sculptingu, opcja napełniania oraz jej
 * przeciwieństwo i łagodzenia".
 *
 * What the owner's hand has filled up and taken away, millimetres of ground over a grid of [STEP] metres in plan, from the
 * middle of the model as everything of a [Plot] is. It holds only the patch that was touched and never changes: [stroke]
 * makes the next one. [at] reads it round, without the grid showing.
 */
internal class Sculpt private constructor(private val i0: Int, private val k0: Int, private val nx: Int, private val nz: Int, private val mm: ShortArray) {
    enum class Brush { FILL, TAKE, SMOOTH }

    val empty get() = nx == 0

    private fun cell(i: Int, k: Int): Double {
        val a = i - i0; val b = k - k0
        return if (a < 0 || b < 0 || a >= nx || b >= nz) 0.0 else mm[b * nx + a] / 1000.0
    }

    /** Metres filled up (or taken away) at a place. */
    fun at(x: Double, z: Double): Double {
        val u = x / STEP; val w = z / STEP
        val i = floor(u + 0.5).toInt(); val k = floor(w + 0.5).toInt()
        if (i < i0 - 1 || k < k0 - 1 || i > i0 + nx || k > k0 + nz) return 0.0
        // Three by three about the nearest, so the slope has no steps either.
        val a = u - i; val b = w - k
        val a0 = 0.5 * (0.5 - a) * (0.5 - a); val a2 = 0.5 * (0.5 + a) * (0.5 + a); val a1 = 1 - a0 - a2
        val b0 = 0.5 * (0.5 - b) * (0.5 - b); val b2 = 0.5 * (0.5 + b) * (0.5 + b); val b1 = 1 - b0 - b2
        fun row(q: Int) = cell(i - 1, q) * a0 + cell(i, q) * a1 + cell(i + 1, q) * a2
        return row(k - 1) * b0 + row(k) * b1 + row(k + 1) * b2
    }

    /**
     * [brush] of [radius] metres over ([x], [z]), [by] metres of ground in its middle (for [Brush.SMOOTH]: that share of
     * the way to its surroundings, 0..1). [ground]: how high it lies there now, all told; [most]: how far from the level
     * of the house it may go there.
     */
    fun stroke(brush: Brush, x: Double, z: Double, radius: Double, by: Double, ground: (Double, Double) -> Double, most: (Double, Double) -> Double): Sculpt {
        val r = (radius / STEP).toInt() + 1
        val ci = (x / STEP).roundToInt(); val ck = (z / STEP).roundToInt()
        val li = if (empty) ci - r else min(i0, ci - r); val lk = if (empty) ck - r else min(k0, ck - r)
        val hi = if (empty) ci + r else max(i0 + nx - 1, ci + r); val hk = if (empty) ck + r else max(k0 + nz - 1, ck + r)
        val wide = hi - li + 1; val deep = hk - lk + 1
        if (wide.toLong() * deep > MOST) return this
        val out = ShortArray(wide * deep) { c -> val i = li + c % wide - i0; val k = lk + c / wide - k0; if (i in 0 until nx && k in 0 until nz) mm[k * nx + i] else 0 }
        for (k in ck - r..ck + r) for (i in ci - r..ci + r) {
            val px = i * STEP; val pz = k * STEP
            val t = hypot(px - x, pz - z) / radius
            if (t >= 1) continue
            val soft = (1 - t * t) * (1 - t * t)
            val now = ground(px, pz)
            val add = when (brush) {
                Brush.FILL -> by * soft
                Brush.TAKE -> -by * soft
                Brush.SMOOTH -> {
                    val d = min(1.0, radius * 0.5)
                    ((ground(px - d, pz) + ground(px + d, pz) + ground(px, pz - d) + ground(px, pz + d)) / 4 - now) * by.coerceIn(0.0, 1.0) * soft
                }
            }
            val far = most(px, pz)
            // Never past what a bank can stand; what already is does not jump back.
            val next = (now + add).coerceIn(min(-far, now), max(far, now))
            val c = (k - lk) * wide + i - li
            out[c] = (out[c] + ((next - now) * 1000).roundToInt()).coerceIn(-LIMIT, LIMIT).toShort()
        }
        return trimmed(li, lk, wide, deep, out)
    }

    override fun equals(other: Any?) = other is Sculpt && nx == other.nx && nz == other.nz && (nx == 0 || i0 == other.i0 && k0 == other.k0 && mm.contentEquals(other.mm))
    override fun hashCode() = 31 * (31 * nx + nz) + mm.contentHashCode()

    /** Row by row the steps from one cell to the next, small numbers in one byte. */
    fun encode(): String {
        val bytes = ByteArrayOutputStream()
        var was = 0; var still = 0
        fun put(v: Int) { var q = v; while (q >= 0x80) { bytes.write(q and 0x7f or 0x80); q = q ushr 7 }; bytes.write(q) }
        fun rest() { if (still > 0) { put(0); put(still); still = 0 } }
        for (v in mm) { val d = v - was; was = v.toInt(); if (d == 0) still++ else { rest(); put(d shl 1 xor (d shr 31)) } }
        rest()
        return "$i0,$k0,$nx,$nz," + Base64.getEncoder().withoutPadding().encodeToString(bytes.toByteArray())
    }

    companion object {
        const val STEP = 0.5
        /** Cells of the largest patch: no plot is as large. */
        private const val MOST = 60_000L
        private const val LIMIT = 9_000
        val NONE = Sculpt(0, 0, 0, 0, ShortArray(0))

        /**
         * Metres of ground a second under the middle of the brush at a [force] of 0..1 (OWNER, 1435: "siła ustawiona na 100% za
         * mało różnicy robi"). Every tenth of the scale is half as much again as the one before: a trowel at one end, an
         * excavator at the other, and the middle where it was.
         */
        fun speed(force: Float): Double = 0.10 * 60.0.pow(force.toDouble().coerceIn(0.0, 1.0))

        /** How fast [Brush.SMOOTH] goes to the surroundings, a second. */
        fun easing(force: Float): Double = 1.2 * 30.0.pow(force.toDouble().coerceIn(0.0, 1.0))

        /** Without the rows and columns where nothing is left. */
        private fun trimmed(i0: Int, k0: Int, nx: Int, nz: Int, mm: ShortArray): Sculpt {
            var w = nx; var e = -1; var n = nz; var s = -1
            for (c in mm.indices) if (abs(mm[c].toInt()) > 0) { val i = c % nx; val k = c / nx; w = min(w, i); e = max(e, i); n = min(n, k); s = max(s, k) }
            if (e < 0) return NONE
            if (w == 0 && n == 0 && e == nx - 1 && s == nz - 1) return Sculpt(i0, k0, nx, nz, mm)
            val wide = e - w + 1
            return Sculpt(i0 + w, k0 + n, wide, s - n + 1, ShortArray(wide * (s - n + 1)) { c -> mm[(n + c / wide) * nx + w + c % wide] })
        }

        fun decode(text: String): Sculpt? {
            val f = text.split(',')
            if (f.size != 5) return null
            val n = f.take(4).map { it.toIntOrNull() ?: return null }
            if (n[2] <= 0 || n[3] <= 0 || n[2].toLong() * n[3] > MOST || abs(n[0]) > 4000 || abs(n[1]) > 4000) return null
            val bytes = runCatching { Base64.getDecoder().decode(f[4]) }.getOrNull() ?: return null
            val out = ShortArray(n[2] * n[3])
            var at = 0; var c = 0; var was = 0
            fun take(): Int? { var v = 0; var shift = 0; while (at < bytes.size && shift < 32) { val b = bytes[at++].toInt(); v = v or (b and 0x7f shl shift); if (b and 0x80 == 0) return v; shift += 7 }; return null }
            while (c < out.size) {
                val v = take() ?: return null
                if (v == 0) { val run = take() ?: return null; if (run <= 0 || run > out.size - c) return null; repeat(run) { out[c++] = was.toShort() } }
                else { was += v ushr 1 xor -(v and 1); if (abs(was) > LIMIT) return null; out[c++] = was.toShort() }
            }
            return trimmed(n[0], n[1], n[2], n[3], out)
        }
    }
}
