package com.buildplan.preview.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.ui.edit.HandleStage

/** A handle on the fence: where it is in the world and on the screen, and which way is out of the plot there. */
internal class HandleSpot(val handle: PlotHandle, val at: Offset, val out: Offset, val place: Vec3 = Vec3.ZERO)

/** An arrow at the chosen handle, along a line of the fence or square to it. [along]: the finger moves a corner this one way only. */
internal class PlotArrow(val handle: PlotHandle, val from: Vec3, val tip: Vec3, val way: Vec3, val foot: Offset, val head: Offset, val along: Vec3?)

/** What a finger has taken: a handle, and the one way it may go when it was taken by an arrow. */
internal class PlotGrip(val handle: PlotHandle, val along: Vec3?)

/** A length to be written: beside the handle of its side, or on the side itself. */
internal class LabelSpot(val handle: PlotHandle, val box: Rect)

/**
 * Handles and measures on the screen, plain arithmetic. Every handle is where it belongs on the fence and goes nowhere
 * else, however the plot is turned. Labels never overlap one another or a handle and never leave the window; only the
 * chosen one is always shown.
 */
internal object PlotHandles {
    /** What is meant by a touch at [p]: an arrow of the chosen handle, else the nearest handle, the chosen one and the corners a little before the rest. */
    fun grip(spots: List<HandleSpot>, arrows: List<PlotArrow>, p: Offset, chosen: PlotHandle, dp: Float): PlotGrip? {
        val spot = spots.map { it to (it.at - p).getDistance() / dp }.filter { it.second < 30 }
            .minByOrNull { (s, d) -> d - when { s.handle == chosen -> 8f; s.handle.kind == PlotHandle.Kind.CORNER || s.handle.kind == PlotHandle.Kind.KNOT || s.handle.kind == PlotHandle.Kind.FAR -> 5f; else -> 0f } }
        if (spot != null && spot.second < 15) return PlotGrip(spot.first.handle, null)
        val arrow = arrows.map { it to HandleStage.beside(p, it.foot, it.head) / dp }.filter { it.second < 24 }.minByOrNull { it.second }
        return if (arrow != null && (spot == null || arrow.second < spot.second)) PlotGrip(arrow.first.handle, arrow.first.along) else spot?.let { PlotGrip(it.first.handle, null) }
    }

    /** [spots]: what carries a label, the handles and, where a side has none, its middle; [grips]: every handle there is. */
    fun labels(spots: List<HandleSpot>, sizes: Map<PlotHandle, Size>, chosen: PlotHandle, window: Rect, grip: Float, grips: List<Offset> = spots.map { it.at }): List<LabelSpot> {
        val placed = ArrayList<LabelSpot>()
        for (s in spots.sortedBy { if (it.handle == chosen) 0 else 1 }) {
            val size = sizes[s.handle] ?: continue
            if (size.width > window.width || size.height > window.height) continue
            fun box(way: Offset): Rect {
                val c = s.at + Offset(way.x * (size.width/2 + grip), way.y * (size.height/2 + grip))
                val x = (c.x - size.width/2).coerceIn(window.left, window.right - size.width)
                val y = (c.y - size.height/2).coerceIn(window.top, window.bottom - size.height)
                return Rect(Offset(x, y), size)
            }
            val side = Offset(-s.out.y, s.out.x)
            val options = listOf(s.out * -1f, side, side * -1f, s.out).map(::box)
            fun free(r: Rect, clear: Boolean) = placed.none { it.box.overlaps(r) } && (!clear || grips.none { r.inflate(grip * 0.5f).contains(it) })
            val box = options.firstOrNull { free(it, true) } ?: if (s.handle == chosen) options.firstOrNull { !it.contains(s.at) } ?: options[0] else null
            if (box != null) placed += LabelSpot(s.handle, box)
        }
        return placed
    }
}
