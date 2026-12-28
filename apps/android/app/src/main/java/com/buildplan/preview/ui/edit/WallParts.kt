package com.buildplan.preview.ui.edit

import com.buildplan.preview.edit.DrawnPoint
import com.buildplan.preview.edit.EditRun
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import kotlin.math.abs

/** A stretch of a wall, metres from its start. */
internal data class Stretch(val from: Double, val to: Double) {
    val length: Double get() = to - from
    operator fun contains(t: Double) = t in from..to
}

/** Which part of a wall is meant to go: the engine says where other walls meet it, the finger chooses among those. */
internal object WallParts {
    /** The least a part can be. */
    const val LEAST_M = 0.1
    /** This close to where a part ends, a pulled end stops there. */
    private const val CATCH_M = 0.12
    private const val STEP_M = 0.05

    /** How far along the wall [p] lies, and how far beside its middle; [p] in the picture's frame. */
    fun along(run: EditRun, p: Vec3): Double = (p.x - run.start.x) * run.along.x + (ModelFrame.z(p.z) - run.start.z) * run.along.z

    fun beside(run: EditRun, p: Vec3): Double {
        val x = p.x - run.start.x - run.across.x / 2
        val z = ModelFrame.z(p.z) - run.start.z - run.across.z / 2
        return abs(x * run.along.z - z * run.along.x)
    }

    /** The part the finger was on, or the longest. */
    fun first(run: EditRun, near: Double?): Stretch = run.pieces.map { Stretch(it.from, it.to) }.let { all ->
        near?.let { t -> all.minByOrNull { if (t in it) 0.0 else minOf(abs(t - it.from), abs(t - it.to)) } } ?: all.maxBy { it.length }
    }

    /** A touch at [t]: a part beside what is chosen joins it, one of several chosen stays alone. */
    fun touched(run: EditRun, now: Stretch, t: Double): Stretch {
        val hit = first(run, t)
        return if (hit.from >= now.from - EPS && hit.to <= now.to + EPS) hit else Stretch(minOf(now.from, hit.from), maxOf(now.to, hit.to))
    }

    /** One end carried to [t]; it stops where a part ends and never passes the other end. */
    fun pulled(run: EditRun, now: Stretch, end: Boolean, t: Double): Stretch {
        val stops = run.pieces.flatMap { listOf(it.from, it.to) } + listOf(0.0, run.length)
        val at = stops.minByOrNull { abs(it - t) }?.takeIf { abs(it - t) <= CATCH_M } ?: (Math.round(t / STEP_M) * STEP_M)
        return if (end) now.copy(to = at.coerceIn(minOf(now.from + LEAST_M, run.length), run.length)) else now.copy(from = at.coerceIn(0.0, maxOf(now.to - LEAST_M, 0.0)))
    }

    /** The ground of the stretch: along the one face and back along the other, in the model's frame. */
    fun ground(run: EditRun, s: Stretch): List<DrawnPoint> {
        fun p(t: Double, k: Double) = DrawnPoint(run.start.x + run.along.x * t + run.across.x * k, run.start.z + run.along.z * t + run.across.z * k)
        return listOf(p(s.from, 0.0), p(s.to, 0.0), p(s.to, 1.0), p(s.from, 1.0))
    }

    /** The middle of the wall at [t], where its end is held. */
    fun middle(run: EditRun, t: Double) = DrawnPoint(run.start.x + run.along.x * t + run.across.x / 2, run.start.z + run.along.z * t + run.across.z / 2)

    fun whole(run: EditRun, s: Stretch) = s.from <= EPS && s.to >= run.length - EPS

    private const val EPS = 1e-6
}
