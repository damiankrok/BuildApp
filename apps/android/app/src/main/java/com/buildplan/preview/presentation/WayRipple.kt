package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/**
 * OWNER (1427): "kostka do drzwi i do garażu powinna też robić falę jak taras, jak się go dotknie i przy odśnieżaniu".
 *
 * The drive and the footpath answer a touch as a terrace does ([DeckRipple]): every paver and every slab hops by itself
 * as the crest passes, from the house to the gate, round a bend as well. The crest goes where the front of the clearing
 * goes ([SnowSweep]), so under snow it is the wave that throws it off.
 */
internal class WayRipple(val id: String, private val axis: PathAxis, private val half: Double) {
    private val past = SnowSweep.past(id)
    private val sweepMs = SnowSweep.laneMs(axis.length, past)
    /** Until a crest has left the last paver behind. */
    val durationMs: Long = generateSequence(0L) { it + 20 }.first { place(it) > axis.length + CLEAR_M }
    private val starts = ArrayDeque<Long>()

    /** How deep inside the way ([x], [z]) lies, metres; not above zero beside it. */
    fun inside(x: Double, z: Double): Double = half - axis.distanceTo(x, z)

    fun tap(now: Long) {
        still(now)
        val spaced = starts.lastOrNull()?.plus(280L) ?: now
        if (starts.size < DeckRipple.MOST) starts.addLast(maxOf(now, spaced))
    }

    fun still(now: Long): Boolean {
        while (starts.isNotEmpty() && now - starts.first() >= durationMs) starts.removeFirst()
        return starts.isEmpty()
    }

    /** Metres from the house after [ms]: off the way at first, then where the snow is just being cleared. */
    fun place(ms: Long): Double = (ms.toDouble() / sweepMs - SnowSweep.LANE_FROM) / SnowSweep.LANE_SHARE * (axis.length + past) - (CLEAR_M - 0.35) * exp(-ms / 260.0)

    /** Where crest [i] is now, metres from the house; [DeckRipple.NONE] when there is none. */
    fun front(i: Int, now: Long): Float {
        val ms = now - (starts.getOrNull(i) ?: return DeckRipple.NONE)
        return if (ms in 0 until durationMs) place(ms).toFloat() else DeckRipple.NONE
    }

    /** As [DeckRipple.heard]. */
    fun heard(now: Long): Pair<Vec3, Float>? {
        var loud = 0.0; var at = 0.0
        for (i in 0 until DeckRipple.MOST) {
            val f = front(i, now)
            if (f == DeckRipple.NONE) continue
            val on = minOf(f / 1.4 + 1, (axis.length - f) / 1.4 + 1).coerceIn(0.0, 1.0)
            if (on > loud) { loud = on; at = f.toDouble().coerceIn(0.0, axis.length) }
        }
        return if (loud <= 0.0) null else axis.at(at) to loud.toFloat()
    }

    /** What the material is told: metres for one of a piece's own steps and where step 0 is, and what the pieces roll about. */
    class Laid(val scale: Double, val from: Double, val heading: Float)

    companion object {
        /** A piece stirs this far ahead of the crest and lies again this far behind it (`technical.mat`, GARDEN). */
        const val CLEAR_M = 2.0

        /** The ways of [garden] that can wave. */
        fun of(scene: ModelScene, garden: Garden): List<WayRipple> = listOfNotNull(
            garden.scenery.path?.let { WayRipple(SnowSweep.PATH, it, Scenery.PATH_WIDTH_M / 2 + 0.05) },
            Plot.driveway(scene, garden.spec)?.takeIf { garden.paving.isNotEmpty() }?.let { WayRipple(SnowSweep.DRIVE, it, Plot.drivewayHalf(scene)) })

        /** A piece's own number, 0 until 1, the same for all that lies on it. */
        fun number(foot: Vec3): Double = sin(foot.x * 12.9898 + foot.z * 78.233).let { val v = it * 43758.5453; v - floor(v) } * 0.96

        /** Along the slabs of the footpath a step is a centimetre. */
        const val SLAB_STEP = 0.01

        fun slabs(axis: PathAxis) = Laid(SLAB_STEP, 0.0, atan2(axis.acrossZ, axis.acrossX).toFloat())

        /**
         * Per vertex of the footpath's [mesh], which is drawn in the frame of its start: where it is from its slab's
         * middle, in the world, and how far down the path the slab lies with its number behind the point.
         */
        fun slabs(mesh: SceneryMesh, axis: PathAxis): FloatArray {
            val n = mesh.positions.size / 3
            val at = generateSequence(0.15) { it + 0.75 }.takeWhile { it + 0.55 <= axis.length }.toList()
            val out = FloatArray(n * 4)
            if (at.isEmpty()) return out
            val per = n / at.size
            check(per * at.size == n)
            for ((k, s) in at.withIndex()) {
                val run = k * per until (k + 1) * per
                fun middle(a: Int) = (run.minOf { mesh.positions[it * 3 + a] } + run.maxOf { mesh.positions[it * 3 + a] }) / 2
                val cx = middle(0); val cy = middle(1); val cz = middle(2)
                val w = floor((s + 0.275) / SLAB_STEP) + number(Vec3(k * 0.37, 0.0, k * 1.91))
                for (v in run) {
                    val x = mesh.positions[v * 3] - cx; val z = mesh.positions[v * 3 + 2] - cz
                    out[v * 4] = (x * axis.acrossX + z * axis.dirX).toFloat()
                    out[v * 4 + 1] = mesh.positions[v * 3 + 1] - cy
                    out[v * 4 + 2] = (x * axis.acrossZ + z * axis.dirZ).toFloat()
                    out[v * 4 + 3] = w.toFloat()
                }
            }
            return out
        }
    }
}
