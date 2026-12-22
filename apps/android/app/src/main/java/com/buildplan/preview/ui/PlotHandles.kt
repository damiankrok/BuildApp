package com.buildplan.preview.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/** Where a handle belongs on the fence, and which way is out of the plot, on the screen. */
internal class HandleAnchor(val handle: PlotHandle, val at: Offset, val out: Offset)

/** A handle as placed: at its anchor, or stepped aside on a stem where the pieces are too short for two fingers. */
internal class HandleSpot(val handle: PlotHandle, val anchor: Offset, val at: Offset, val out: Offset)

internal class LabelSpot(val handle: PlotHandle, val box: Rect)

/**
 * Handles and metre labels on the screen, plain arithmetic. Two handles are a full touch target apart wherever the
 * window has the room: pieces step outwards and cuts step inwards in rows. A handle under a finger ([held]) keeps its
 * distance from the fence, so it never jumps away mid-drag. Labels never overlap one another or a handle and never
 * leave the window; only the chosen one is always shown.
 */
internal object PlotHandles {
    /** Out of the way by so many targets: straight first, then along the side, where the window's edge is near. */
    private val STEPS = listOf(0f to 0f, 0.86f to 0f, 1.72f to 0f, -0.86f to 0f, 0f to 1f, 0f to -1f, -0.86f to 1f, -0.86f to -1f,
        0.86f to 1f, 0.86f to -1f, 2.58f to 0f, -1.72f to 0f, -1.72f to 1f, -1.72f to -1f)

    fun place(anchors: List<HandleAnchor>, window: Rect, gap: Float, held: HandleSpot? = null): List<HandleSpot> {
        val spots = HashMap<PlotHandle, HandleSpot>()
        fun inWindow(p: Offset) = Offset(
            p.x.coerceIn(window.left, window.right.coerceAtLeast(window.left)),
            p.y.coerceIn(window.top, window.bottom.coerceAtLeast(window.top)))
        for (a in anchors.sortedBy { if (it.handle == held?.handle) 0 else if (it.handle.cut) 1 else 2 }) {
            if (a.handle == held?.handle) {
                spots[a.handle] = HandleSpot(a.handle, a.at, inWindow(a.at + (held.at - held.anchor)), a.out)
                continue
            }
            val way = if (a.handle.cut) -1f else 1f
            var best = a.at
            var clear = -1f
            for ((step, aside) in STEPS) {
                val p = inWindow(a.at + a.out * (step * way * gap) + Offset(-a.out.y, a.out.x) * (aside * gap))
                val near = spots.values.minOfOrNull { (it.at - p).getDistance() } ?: Float.MAX_VALUE
                if (near > clear) { best = p; clear = near }
                if (near >= gap) break
            }
            spots[a.handle] = HandleSpot(a.handle, a.at, best, a.out)
        }
        return anchors.map { spots.getValue(it.handle) }
    }

    fun labels(spots: List<HandleSpot>, sizes: Map<PlotHandle, Size>, chosen: PlotHandle, window: Rect, grip: Float): List<LabelSpot> {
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
            val options = listOf(s.out, s.out * -1f, side, side * -1f).map(::box)
            fun free(r: Rect, grips: Boolean) = placed.none { it.box.overlaps(r) } &&
                (!grips || spots.none { r.inflate(grip * 0.5f).contains(it.at) })
            val box = options.firstOrNull { free(it, true) } ?: if (s.handle == chosen) options.firstOrNull { !it.contains(s.at) } ?: options[0] else null
            if (box != null) placed += LabelSpot(s.handle, box)
        }
        return placed
    }
}
