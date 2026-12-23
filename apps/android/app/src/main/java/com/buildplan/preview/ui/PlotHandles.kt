package com.buildplan.preview.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/** Where a handle belongs on the fence, and which way is out of the plot, on the screen. [long]: pixels its side runs there. */
internal class HandleAnchor(val handle: PlotHandle, val at: Offset, val out: Offset, val long: Float = Float.MAX_VALUE)

/** A handle as placed: at its anchor, or stepped aside on a stem where there is no room for two fingers. */
internal class HandleSpot(val handle: PlotHandle, val anchor: Offset, val at: Offset, val out: Offset)

/** A length to be written: beside the handle of its side, or on the side itself. */
internal class LabelSpot(val handle: PlotHandle, val box: Rect)

/**
 * Handles and measures on the screen, plain arithmetic. A corner is where it is: nothing moves it. The handle of a side
 * stands outside the fence on a stem and the openings' inside it, each a full touch target from every other handle
 * where the window has the room; the small dot that gives a new corner is there only where it is free. A handle under a
 * finger ([held]) keeps its distance from the fence, so it never jumps away mid-drag. Labels never overlap one another
 * or a handle and never leave the window; only the chosen one is always shown.
 */
internal object PlotHandles {
    /** Out of the way by so many targets: straight first, then along the side, where the window's edge is near. */
    private val STEPS = listOf(0.95f to 0f, 0.95f to 0.7f, 0.95f to -0.7f, 1.8f to 0f, 0.95f to 1.4f, 0.95f to -1.4f, 1.8f to 1f, 1.8f to -1f, -0.95f to 0f,
        0f to 1.1f, 0f to -1.1f, -0.95f to 1f, -0.95f to -1f, 2.6f to 0f, -1.8f to 0f)

    private fun rank(h: PlotHandle) = when (h.kind) {
        PlotHandle.Kind.CORNER -> 0
        PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> 1
        PlotHandle.Kind.SIDE -> 2
        PlotHandle.Kind.ADD -> 3
    }

    fun place(anchors: List<HandleAnchor>, window: Rect, gap: Float, chosen: PlotHandle? = null, held: HandleSpot? = null): List<HandleSpot> {
        val spots = LinkedHashMap<PlotHandle, HandleSpot>()
        fun inWindow(p: Offset) = Offset(
            p.x.coerceIn(window.left, window.right.coerceAtLeast(window.left)),
            p.y.coerceIn(window.top, window.bottom.coerceAtLeast(window.top)))
        fun near(p: Offset) = spots.values.minOfOrNull { (it.at - p).getDistance() } ?: Float.MAX_VALUE
        for (a in anchors.sortedBy { if (it.handle == held?.handle) -1f else rank(it.handle) + if (it.handle == chosen) -0.5f else 0f }) {
            if (a.handle == held?.handle) {
                spots[a.handle] = HandleSpot(a.handle, a.at, inWindow(a.at + (held.at - held.anchor)), a.out)
                continue
            }
            if (a.handle.kind == PlotHandle.Kind.CORNER) {
                spots[a.handle] = HandleSpot(a.handle, a.at, inWindow(a.at), a.out)
                continue
            }
            if (a.handle.kind == PlotHandle.Kind.ADD) {
                if (a.at == inWindow(a.at) && a.long > gap * 2 && near(a.at) >= gap * 0.8f) spots[a.handle] = HandleSpot(a.handle, a.at, a.at, a.out)
                continue
            }
            // A short side among many has no handle of its own until it is chosen.
            if (a.long < gap * 1.2f && a.handle != chosen) continue
            val inwards = a.handle.kind != PlotHandle.Kind.SIDE
            var best = a.at
            var clear = -1f
            for ((step, aside) in if (inwards) listOf(0f to 0f) + STEPS else STEPS) {
                val p = inWindow(a.at + a.out * (step * (if (inwards) -gap else gap)) + Offset(-a.out.y, a.out.x) * (aside * gap))
                val room = near(p)
                if (room > clear) { best = p; clear = room }
                if (room >= gap) break
            }
            if (clear < gap * 0.6f && a.handle != chosen && !inwards) continue
            spots[a.handle] = HandleSpot(a.handle, a.at, best, a.out)
        }
        return anchors.mapNotNull { spots[it.handle] }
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
            val options = listOf(s.out, side, side * -1f, s.out * -1f).map(::box)
            fun free(r: Rect, clear: Boolean) = placed.none { it.box.overlaps(r) } && (!clear || grips.none { r.inflate(grip * 0.5f).contains(it) })
            val box = options.firstOrNull { free(it, true) } ?: if (s.handle == chosen) options.firstOrNull { !it.contains(s.at) } ?: options[0] else null
            if (box != null) placed += LabelSpot(s.handle, box)
        }
        return placed
    }
}
