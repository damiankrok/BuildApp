package com.buildplan.preview.sound

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One turn of a loop out of what the codec gave back. The file holds the turn and then its own beginning again, so
 * wherever the codec has moved it, any stretch of one turn's length closes on itself; what the codec heard differently
 * at the two ends is laid over itself across [SEAM] samples.
 */
internal fun turnOf(decoded: ShortArray, frames: Int): ShortArray? {
    val at = 1024
    if (decoded.size < at + frames + SEAM) return null
    return ShortArray(frames) { i ->
        val a = decoded[at + i].toInt()
        if (i >= SEAM) a.toShort()
        else { val t = i / SEAM.toFloat(); (a * t + decoded[at + frames + i] * (1 - t)).toInt().toShort() }
    }
}

private const val SEAM = 512

/**
 * The world's quiet part, mixed by hand into one stereo stream: its loops, and now and then a bird. Plain arithmetic, so
 * a test can listen to it. Nothing here allocates once it runs.
 *
 * A loop is mono; its right side is the same turn heard half a turn later, which is as wide as two microphones a street
 * apart and costs nothing. Every level glides ([GLIDE_S]), so weather and hours cross over by themselves.
 */
internal class WorldMixer {
    private class Loop(val data: ShortArray) { var at = 0 }
    private class Voice { var data: ShortArray? = null; var at = 0f; var step = 1f; var left = 0f; var right = 0f; var k = 1f; var held = 0f
        var id = 0; var toLeft = 0f; var toRight = 0f; var toK = 1f }

    private val loops = arrayOfNulls<Loop>(Bed.entries.size)
    private val gain = FloatArray(Bed.entries.size)
    private val pan = FloatArray(Bed.entries.size)
    private val open = FloatArray(Bed.entries.size) { 1f }
    private val lowL = FloatArray(Bed.entries.size)
    private val lowR = FloatArray(Bed.entries.size)
    private val voices = Array(VOICES) { Voice() }
    private val mix = FloatArray(BLOCK * 2)

    /** What the levels go towards. */
    val target = WorldLevels()
    /** The owner's volume, 0..1, and whether the world is to be heard at all now. */
    var volume = 1f
    var audible = true
    private var master = 0f

    fun has(bed: Bed) = loops[bed.ordinal] != null
    fun put(bed: Bed, turn: ShortArray) { loops[bed.ordinal] = Loop(turn) }
    fun drop(bed: Bed) { loops[bed.ordinal] = null; gain[bed.ordinal] = 0f }
    fun level(bed: Bed) = gain[bed.ordinal]

    fun sing(data: ShortArray, song: Song) {
        // With both throats busy the older song goes on; the new one is simply not heard.
        val v = voices.firstOrNull { it.data == null } ?: return
        v.at = 0f; v.step = song.rate; v.held = 0f
        v.id = song.id
        aim(v, song)
        v.left = v.toLeft; v.right = v.toRight; v.k = v.toK
        v.data = data
    }

    /** The bird has flown on, or the ear has: [song] goes on from where it is now. */
    fun aim(song: Song) { for (v in voices) if (v.data != null && v.id == song.id && song.id != 0) aim(v, song) }

    private fun aim(v: Voice, song: Song) {
        val a = (song.pan + 1f) * PI.toFloat() / 4f
        v.toLeft = song.gain * cos(a); v.toRight = song.gain * sin(a)
        v.toK = opening(song.lid)
    }

    /** Nothing to hear now, and nothing on its way: the stream may stop. */
    val idle: Boolean get() = master < 1e-3f && !(audible && wanted) || !wanted && voices.all { it.data == null } && gain.all { it < 1e-4f }
    private val wanted get() = volume > 0f && (!target.silent || voices.any { it.data != null })

    /** Be silent at once: a call, or the screen gone. It comes back gently. */
    fun cut() { master = 0f }

    /** Write [frames] stereo frames (at most [BLOCK]) into [out]. */
    fun render(out: ShortArray, frames: Int) {
        val n = frames.coerceAtMost(BLOCK)
        java.util.Arrays.fill(mix, 0, n * 2, 0f)
        val glide = 1f - exp(-n / (GLIDE_S * SOUND_RATE))
        for (b in loops.indices) {
            val loop = loops[b] ?: continue
            val from = gain[b]
            val to = from + (target.gain[b] - from) * glide
            gain[b] = if (target.gain[b] == 0f && to < 1e-4f) 0f else to
            pan[b] += (target.pan[b] - pan[b]) * glide
            open[b] += (opening(target.lid[b]) - open[b]) * glide
            if (from < 1e-4f && to < 1e-4f) continue
            val a = (pan[b] + 1f) * PI.toFloat() / 4f
            val left = cos(a) * SQRT2; val right = sin(a) * SQRT2
            val data = loop.data
            var i = loop.at
            var j = (loop.at + data.size / 2) % data.size
            var l = lowL[b]; var r = lowR[b]
            val k = open[b]
            val slope = (to - from) / n
            var g = from
            for (f in 0 until n) {
                l += (data[i] - l) * k; r += (data[j] - r) * k
                mix[f * 2] += l * g * left; mix[f * 2 + 1] += r * g * right
                g += slope
                if (++i == data.size) i = 0
                if (++j == data.size) j = 0
            }
            loop.at = i; lowL[b] = l; lowR[b] = r
        }
        for (v in voices) {
            val data = v.data ?: continue
            var at = v.at
            var held = v.held
            var left = v.left; var right = v.right; var k = v.k
            val dl = (v.toLeft - left) / n; val dr = (v.toRight - right) / n; val dk = (v.toK - k) / n
            for (f in 0 until n) {
                left += dl; right += dr; k += dk
                val i = at.toInt()
                if (i + 1 >= data.size) { v.data = null; break }
                val s = data[i] + (data[i + 1] - data[i]) * (at - i)
                held += (s - held) * k
                mix[f * 2] += held * left; mix[f * 2 + 1] += held * right
                at += v.step
            }
            v.at = at; v.held = held
            v.left = v.toLeft; v.right = v.toRight; v.k = v.toK
        }
        val from = master
        val aim = if (audible) volume else 0f
        val pace = 1f - exp(-n / ((if (aim < from) LEAVE_S else ENTER_S) * SOUND_RATE))
        master = from + (aim - from) * pace
        if (aim == 0f && master < 1e-3f) master = 0f
        val slope = (master - from) / n
        var g = from
        for (f in 0 until n) {
            out[f * 2] = bounded(mix[f * 2] * g); out[f * 2 + 1] = bounded(mix[f * 2 + 1] * g)
            g += slope
        }
    }

    /** Straight up to two thirds, then bending: never a hard edge. */
    private fun bounded(x: Float): Short {
        val a = abs(x)
        if (a <= KNEE) return x.toInt().toShort()
        val y = KNEE + (32767f - KNEE) * (1f - 1f / (1f + (a - KNEE) / (32767f - KNEE)))
        return (if (x < 0) -y else y).toInt().toShort()
    }

    companion object {
        /** An eighth of a second at a time: the thread wakes eight times a second and no more. */
        const val BLOCK = 4096
        const val VOICES = 2
        const val GLIDE_S = 1.3f
        const val ENTER_S = 1.6f
        const val LEAVE_S = 0.18f
        private const val KNEE = 21_845f
        private val SQRT2 = sqrt(2f)

        /** The step of a one-pole filter that lets through up to [hz]. */
        fun opening(hz: Float): Float = if (hz >= WorldLevels.OPEN) 1f else 1f - exp(-2f * PI.toFloat() * hz / SOUND_RATE)
    }
}
