package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.scene.SceneObject

/**
 * The wave a touch sends over a terrace: the roof's own crest ([RoofRipple]), lower, over the boards and slabs. It runs
 * across the boards, one row after another, and faster than the roof's: a terrace is a few metres deep, and nobody waits
 * for the crest to come to it. Several touches are several crests; the terrace is drawn as it always is.
 */
internal class DeckRipple(val id: String, private val bounds: Bounds, boardsAlongX: Boolean?) {
    constructor(obj: SceneObject) : this(obj.id, obj.bounds, Pieces.runAlongX(obj))

    /** Whether the crest travels along x. */
    val alongX: Boolean = boardsAlongX?.let { !it } ?: (bounds.size.x > bounds.size.z)
    private val near = if (alongX) bounds.min.x else bounds.min.z
    private val far = if (alongX) bounds.max.x else bounds.max.z
    val durationMs: Long = ((far - near + 2 * CLEAR_M) / SPEED_M_S * 1000).toLong()
    private val starts = ArrayDeque<Long>()

    fun tap(now: Long) {
        still(now)
        val spaced = starts.lastOrNull()?.plus(280L) ?: now
        if (starts.size < MOST) starts.addLast(maxOf(now, spaced))
    }

    /** Whether every crest has run out. */
    fun still(now: Long): Boolean {
        while (starts.isNotEmpty() && now - starts.first() >= durationMs) starts.removeFirst()
        return starts.isEmpty()
    }

    /** Where crest [i] is now, metres along its way; [NONE] when there is none. */
    fun front(i: Int, now: Long): Float {
        val ms = now - (starts.getOrNull(i) ?: return NONE)
        if (ms !in 0 until durationMs) return NONE
        return (far + CLEAR_M - (far - near + 2 * CLEAR_M) * ms / durationMs).toFloat()
    }

    /** The share of its way, 0..1, at which a crest crosses ([x], [z]). */
    fun crossing(x: Double, z: Double): Double {
        var a = 0.0
        var b = 1.0
        repeat(18) { val m = (a + b) / 2; if (RoofRipple.crest(alongX, x, z, far + CLEAR_M - (far - near + 2 * CLEAR_M) * m) < 0) a = m else b = m }
        return (a + b) / 2
    }

    /** The place of the crest that is over the terrace now and the most of it, 0..1: for the ear. Null while none is. */
    fun heard(now: Long): Pair<com.buildplan.preview.math.Vec3, Float>? {
        var loud = 0.0
        var at = 0.0
        for (i in 0 until MOST) {
            val f = front(i, now)
            if (f == NONE) continue
            val on = minOf((f - near) / 1.4 + 1, (far - f) / 1.4 + 1).coerceIn(0.0, 1.0)
            if (on > loud) { loud = on; at = f.toDouble().coerceIn(near, far) }
        }
        if (loud <= 0.0) return null
        val c = bounds.center
        return (if (alongX) com.buildplan.preview.math.Vec3(at, c.y, c.z) else com.buildplan.preview.math.Vec3(c.x, c.y, at)) to loud.toFloat()
    }

    companion object {
        /** How high a board hops, metres: under the seat of a garden chair. */
        const val HEIGHT = 0.17f
        /** The crest winds this far either way of its line, its own width with it (`crestDistance`, `materialVertex`). */
        const val CLEAR_M = 4.05
        const val SPEED_M_S = 7.0
        const val MOST = 5
        const val NONE = 10_000f
    }
}
