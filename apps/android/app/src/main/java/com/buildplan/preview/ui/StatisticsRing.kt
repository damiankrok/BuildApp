package com.buildplan.preview.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** One sector on its way: where it starts and how wide it is, in turns of the ring from noon, before and after. */
internal class RingArc(
    val key: String,
    val start0: Double, val sweep0: Double, val color0: Color,
    val start1: Double, val sweep1: Double, val color1: Color,
) {
    fun start(t: Float) = start0 + (start1 - start0) * t
    fun sweep(t: Float) = sweep0 + (sweep1 - sweep0) * t
    fun color(t: Float) = lerp(color0, color1, t)
}

/**
 * One change of the ring: its place on the ground, its size and every sector, from what was drawn to what is
 * counted now. A sector the two have in common turns and grows into its new share; one that ends closes where it
 * stands and a new one opens where it will be. Pure numbers: at 0 exactly the old ring, at 1 exactly the new.
 */
internal class RingChange(
    val pie0: SpendingPiePosition, val pie1: SpendingPiePosition, val arcs: List<RingArc>,
) {
    fun place(t: Float): SpendingPiePosition = when {
        t <= 0f || pie0 == pie1 -> if (t <= 0f) pie0 else pie1
        t >= 1f -> pie1
        else -> SpendingPiePosition(pie0.center + (pie1.center - pie0.center) * t.toDouble(), pie0.radius + (pie1.radius - pie0.radius) * t)
    }

    /** The next change, begun from what is drawn at [t] — also in the middle of this one. */
    fun next(t: Float, pie: SpendingPiePosition, slices: List<SpendingSlice>): RingChange {
        val before = arcs.filter { it.sweep(t) > 1e-6 }.associateBy { it.key }
        val after = LinkedHashMap<String, RingArc>()
        var at = 0.0
        for (slice in slices) {
            val key = if (slice.grouped) TAIL else slice.line.key
            val old = before[key]
            after[key] = if (old != null) RingArc(key, old.start(t), old.sweep(t), old.color(t), at, slice.share, slice.color)
                else RingArc(key, at + slice.share / 2, 0.0, slice.color, at, slice.share, slice.color)
            at += slice.share
        }
        val leaving = before.values.filter { it.key !in after }.map {
            RingArc(it.key, it.start(t), it.sweep(t), it.color(t), it.start(t) + it.sweep(t) / 2, 0.0, it.color(t))
        }
        // From nothing the ring opens as one: every sector grows from noon in step, so it never shows in pieces.
        val opened = if (before.isEmpty()) after.values.map { RingArc(it.key, 0.0, 0.0, it.color1, it.start1, it.sweep1, it.color1) } else after.values
        return RingChange(place(t), pie, leaving + opened)
    }

    companion object {
        const val TAIL = "\u0000tail"
        fun at(pie: SpendingPiePosition) = RingChange(pie, pie, emptyList())
    }
}

/** The ring's one animation. Still, it changes nothing, so nothing is drawn again. */
@Stable
internal class RingMotion(pie: SpendingPiePosition) {
    var change by mutableStateOf(RingChange.at(pie))
        private set
    private val travel = Animatable(1f)
    val t: Float get() = travel.value

    suspend fun go(pie: SpendingPiePosition, slices: List<SpendingSlice>, reduced: Boolean) {
        val next = change.next(travel.value, pie, slices)
        if (reduced) {
            travel.snapTo(1f)
            change = next
            return
        }
        travel.snapTo(0f)
        change = next
        travel.animateTo(1f, tween(TRAVEL_MS, easing = Ease))
    }

    private companion object {
        const val TRAVEL_MS = 560
        val Ease = CubicBezierEasing(0.45f, 0f, 0.2f, 1f)
    }
}

/** The labels' geometry: they stand beside the ring, on the lawn, never over the house or the panel. */
internal object RingLabels {
    /**
     * How far down the picture the [outline] reaches between [left] and [right] (the lowest point of its edges
     * there), or null when it does not reach that strip at all. [outline] is a closed ring of screen points.
     */
    fun footOver(outline: List<Offset>, left: Float, right: Float): Float? {
        var foot: Float? = null
        for (i in outline.indices) {
            var a = outline[i]
            var b = outline[(i + 1) % outline.size]
            if (a.x > b.x) { val c = a; a = b; b = c }
            if (b.x < left || a.x > right) continue
            fun y(x: Float) = if (b.x - a.x < 1e-3f) maxOf(a.y, b.y) else a.y + (b.y - a.y) * ((x - a.x) / (b.x - a.x))
            val low = maxOf(y(maxOf(a.x, left)), y(minOf(b.x, right)))
            foot = maxOf(foot ?: low, low)
        }
        return foot
    }

    /** The convex outline round these points, for the light over what was touched. */
    fun hull(points: List<Offset>): List<Offset> {
        val sorted = points.sortedWith(compareBy({ it.x }, { it.y }))
        if (sorted.size < 3) return sorted
        fun half(run: List<Offset>): List<Offset> {
            val out = ArrayList<Offset>()
            for (p in run) {
                while (out.size >= 2) {
                    val a = out[out.size - 2]
                    val b = out[out.size - 1]
                    if ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x) > 0f) break
                    out.removeAt(out.size - 1)
                }
                out.add(p)
            }
            out.removeAt(out.size - 1)
            return out
        }
        return half(sorted) + half(sorted.asReversed())
    }
}
