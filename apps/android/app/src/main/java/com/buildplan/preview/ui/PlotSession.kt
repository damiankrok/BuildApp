package com.buildplan.preview.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.buildplan.preview.R
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.presentation.FenceLine
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotShape

/** A piece of a side, or the cut between piece [index] and the next one. */
internal data class PlotHandle(val edge: Int, val index: Int = 0, val cut: Boolean = false)

/**
 * One visit to the plot editor: the draft, what is chosen and the way back. [draft] follows the finger; [settled] is
 * the draft at rest, which the camera frames and the island is rebuilt for. Every settled change is one step of undo.
 */
internal class PlotSession(val line: FenceLine, private val bounds: Bounds, start: Plot) {
    var draft by mutableStateOf(start)
        private set
    var settled by mutableStateOf(start)
        private set
    var chosen by mutableStateOf(PlotHandle(3))
        private set
    /** What the last action has to say, in place of the hint. */
    var notice by mutableStateOf<Int?>(null)
        private set
    private val past = mutableStateListOf<Plot>()
    val canUndo get() = past.isNotEmpty()

    fun choose(handle: PlotHandle) {
        chosen = handle
        notice = null
    }

    fun drag(next: Plot) { draft = next }
    fun cancelDrag() { draft = settled }

    fun settle() {
        if (draft == settled) return
        if (past.size == HISTORY) past.removeAt(0)
        past += settled
        settled = draft
        keepChoice()
    }

    fun change(next: Plot) {
        notice = null
        draft = next
        settle()
    }

    fun undo() {
        draft = past.removeLastOrNull() ?: return
        settled = draft
        notice = null
        keepChoice()
    }

    fun preset(shape: PlotShape) = change(Plot.preset(bounds, shape))

    /** The rectangle round the plot as it stands: every cut is gone, the furthest pieces stay where they are. */
    fun straighten() = change(with(settled) { Plot(PlotShape.CUSTOM, west, east, rear, front) })

    /** Cut side [edge] near [at]; the shorter new piece is chosen, ready to be pushed. */
    fun cut(edge: Int, at: Double, within: Double = 1.5): Boolean {
        val oval = draft.round
        val next = line.cut(draft, edge, at, within)
        if (next == null) {
            notice = if (draft.edge(edge).cuts.size >= FenceLine.MAX_CUTS) R.string.plot_cut_full else R.string.plot_cut_blocked
            return false
        }
        val made = next.edge(edge).cuts.indices.first { next.edge(edge).cuts[it] != draft.edge(edge).cuts.getOrNull(it) }
        fun length(k: Int) = next.span(edge, k).run { endInclusive - start }
        change(next)
        chosen = PlotHandle(edge, if (length(made) < length(made + 1)) made else made + 1)
        notice = if (oval) R.string.plot_cut_oval else R.string.plot_cut_done
        return true
    }

    /** Cut the chosen piece as near its middle as the gate and the shortest piece allow. */
    fun cutChosen(): Boolean {
        val span = draft.span(chosen.edge, chosen.index)
        return cut(chosen.edge, (span.start + span.endInclusive) / 2, (span.endInclusive - span.start) / 2)
    }

    fun removeCut(handle: PlotHandle = chosen) {
        if (!handle.cut) return
        change(line.removeCut(settled, handle.edge, handle.index))
        chosen = PlotHandle(handle.edge, handle.index.coerceAtMost(settled.edge(handle.edge).cuts.size))
    }

    /** One step without a finger: a piece away from the house, a cut along its side. */
    fun nudge(handle: PlotHandle, metres: Double) {
        chosen = handle
        change(moved(settled, handle, metres))
    }

    fun moved(from: Plot, handle: PlotHandle, metres: Double): Plot =
        if (handle.cut) line.moveCut(from, handle.edge, handle.index, from.edge(handle.edge).cuts[handle.index] + metres)
        else line.move(from, handle.edge, metres, handle.index)

    /** All handles in the order of the sides, each piece followed by its cut. */
    fun handles(p: Plot = draft): List<PlotHandle> = (0..3).flatMap { e ->
        val cuts = p.edge(e).cuts.size
        (0..cuts).flatMap { k -> listOfNotNull(PlotHandle(e, k), PlotHandle(e, k, true).takeIf { k < cuts }) }
    }

    private fun keepChoice() {
        val cuts = settled.edge(chosen.edge).cuts.size
        if (chosen.index >= cuts + if (chosen.cut) 0 else 1) chosen = PlotHandle(chosen.edge, cuts)
    }

    private companion object { const val HISTORY = 60 }
}
