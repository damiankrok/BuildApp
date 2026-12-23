package com.buildplan.preview.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.buildplan.preview.R
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.FenceLine
import com.buildplan.preview.presentation.FenceWays
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotLimit
import com.buildplan.preview.presentation.PlotMeasure
import com.buildplan.preview.presentation.PlotMeasures
import com.buildplan.preview.presentation.PlotOpening
import com.buildplan.preview.presentation.PlotShape
import com.buildplan.preview.presentation.PlotSnap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/** What can be taken hold of: a corner, a whole side, the place on a side where a new corner is pulled out, an opening. */
internal data class PlotHandle(val kind: Kind, val index: Int = 0) {
    enum class Kind { CORNER, SIDE, ADD, GATE, WICKET }
}

/** A number of the plot that can be typed. */
internal sealed interface PlotNumber {
    data class Length(val side: Int) : PlotNumber
    data class Setback(val side: Int) : PlotNumber
    data class Angle(val corner: Int) : PlotNumber
    data class Diagonal(val a: Int, val b: Int) : PlotNumber
    /** From the first corner of its side to the middle of the opening. */
    data class Place(val gate: Boolean) : PlotNumber
}

/** What a finger feels at a step of a drag. */
internal enum class PlotTick { NONE, CAUGHT, STOPPED }

/**
 * One visit to the plot editor: the draft, what is chosen, what was typed and the way back. [draft] follows the finger;
 * [settled] is the draft at rest, which the camera frames and the island is rebuilt for. Every settled change is one
 * step of undo. Places are metres in plan from the centre of the model, as in [Plot].
 */
internal class PlotSession(val line: FenceLine, start: Plot, typed: List<PlotMeasure> = emptyList(), snap: Boolean = true) {
    private class State(val plot: Plot, val typed: List<PlotMeasure>)

    var draft by mutableStateOf(start)
        private set
    var settled by mutableStateOf(start)
        private set
    /** The measures typed from a map that still hold. */
    var typed by mutableStateOf(PlotMeasures.holding(start, typed))
        private set
    var chosen by mutableStateOf(PlotHandle(PlotHandle.Kind.SIDE, 1))
        private set
    /** What the last action has to say, in place of the hint. */
    var notice by mutableStateOf<Int?>(null)
        private set
    /** Drawn to whole measures, right angles and lines ("Przyciąganie"). */
    var snapping by mutableStateOf(snap)
        private set
    /** What the finger is drawn to at this moment. */
    var marks by mutableStateOf<List<PlotSnap.Mark>>(emptyList())
        private set
    /** How far the finger has gone past the point the fence stopped at. */
    var strain by mutableStateOf(Vec3.ZERO)
        private set
    /** The number being typed on the keypad. */
    var typing by mutableStateOf<PlotNumber?>(null)
        private set
    val stage = PlotStage()
    private val past = mutableStateListOf<State>()
    val canUndo get() = past.isNotEmpty()

    fun ways(p: Plot = draft) = FenceWays.draft(line.facts, p)

    fun choose(handle: PlotHandle) {
        chosen = handle
        notice = null
    }

    fun chooseSnapping(on: Boolean) { snapping = on }

    // --- under the finger --------------------------------------------------------------------------------------------

    /** One drag, always worked out from the plot it began with, so that nothing adds up on the way. */
    private inner class Pull(val handle: PlotHandle, val from: Plot, val begun: Vec3) {
        var held = emptySet<String>()
        var last = if (handle.kind == PlotHandle.Kind.CORNER) from.corner(handle.index) else Vec3.ZERO
        var stopped = false
        val clear = if (handle.kind == PlotHandle.Kind.SIDE) line.clearance(from, handle.index) else 0.0
        /** Where the opening would stand if nobody had moved it. */
        val ahead: PlotOpening? = if (handle.kind != PlotHandle.Kind.GATE && handle.kind != PlotHandle.Kind.WICKET) null else {
            val gate = handle.kind == PlotHandle.Kind.GATE
            val w = ways(if (gate) from.copy(gate = null) else from.copy(wicket = null))
            (if (gate) w.gate else w.wicket)?.let { PlotOpening(it.side, if (from.round) it.middle else it.middle - w.track.startOf(it.side)) }
        }
    }
    private var pull: Pull? = null
    val pulling get() = pull != null

    /** Take [handle] with a finger at [at]; false when there is nothing to take there. The middle of a side gives a new corner. */
    fun take(handle: PlotHandle, at: Vec3): Boolean {
        notice = null
        var from = settled
        var real = handle
        if (handle.kind == PlotHandle.Kind.ADD) {
            val made = line.addCorner(settled, handle.index, settled.length(handle.index) / 2)
            if (made.limit != null) { notice = words(made.limit); return false }
            from = made.plot
            real = PlotHandle(PlotHandle.Kind.CORNER, made.index)
            draft = from
        }
        chosen = real
        pull = Pull(real, from, at)
        return true
    }

    /** The finger is at [at]; [reach] metres are near on the screen. */
    fun pull(at: Vec3, reach: Double): PlotTick {
        val p = pull ?: return PlotTick.NONE
        val by = at - p.begun
        var limit: PlotLimit? = null
        val before = p.held
        val old = draft
        when (p.handle.kind) {
            PlotHandle.Kind.CORNER -> {
                val i = p.handle.index
                val raw = p.from.corner(i) + by
                val caught = if (snapping) PlotSnap.corner(p.from, i, raw, reach, p.held) else PlotSnap.Catch(Vec3(round(raw.x * 100) / 100, 0.0, round(raw.z * 100) / 100))
                val done = line.moveCorner(p.from, i, caught.to, p.last)
                limit = done.limit
                p.last = done.plot.corner(i)
                p.held = if (limit == null) caught.held else emptySet()
                marks = if (limit == null) caught.marks else emptyList()
                strain = if (limit == null) Vec3.ZERO else raw - p.last
                draft = done.plot
            }
            PlotHandle.Kind.SIDE -> {
                val out = p.from.away(p.handle.index)
                val raw = by dot out
                val caught = if (snapping) PlotSnap.side(p.from, p.handle.index, raw, p.clear, reach, p.held) else PlotSnap.Catch(round(raw * 100) / 100)
                val done = line.moveSide(p.from, p.handle.index, caught.to)
                limit = done.limit
                p.held = if (limit == null) caught.held else emptySet()
                marks = if (limit == null) caught.marks else emptyList()
                chosen = PlotHandle(PlotHandle.Kind.SIDE, done.index)
                strain = if (limit == null || p.from.round) Vec3.ZERO else out * (raw - ((done.plot.corner(done.index) - p.from.corner(p.handle.index)) dot out))
                draft = done.plot
            }
            PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> {
                val gate = p.handle.kind == PlotHandle.Kind.GATE
                val track = ways(p.from).track
                val s = track.place(at)
                val side = track.side(s)
                val raw = PlotOpening(side, s - track.startOf(side))
                val caught = if (snapping) PlotSnap.opening(p.from, raw, p.ahead, reach, p.held) else PlotSnap.Catch<PlotOpening?>(raw)
                val done = line.moveOpening(p.from, gate, caught.to)
                limit = done.limit
                p.held = caught.held
                marks = caught.marks
                if (done.limit == null) draft = done.plot
            }
            PlotHandle.Kind.ADD -> Unit
        }
        if (limit != null) notice = words(limit) else if (p.stopped) notice = null
        val stopped = limit != null
        val tick = when {
            stopped && !p.stopped -> PlotTick.STOPPED
            draft != old && p.held.isNotEmpty() && !before.containsAll(p.held) -> PlotTick.CAUGHT
            else -> PlotTick.NONE
        }
        p.stopped = stopped
        return tick
    }

    fun drop() {
        endPull()
        settle(PlotMeasures.holding(draft, typedFor(draft)))
    }

    fun cancelPull() {
        endPull()
        draft = settled
        keepChoice()
    }

    private fun endPull() {
        pull = null
        marks = emptyList()
        strain = Vec3.ZERO
    }

    /** The typed measures with the corners as [next] numbers them: a corner pulled out of a side comes in between. */
    private fun typedFor(next: Plot): List<PlotMeasure> {
        if (next.round || settled.round) return emptyList()
        var all = typed
        val grown = next.corners.size - settled.corners.size
        if (grown == 0) return all
        // The corners that stayed where they were keep what was typed between them.
        val to = settled.corners.map { q -> next.corners.indexOfFirst { (it - q).length < 1e-4 } }
        all = all.mapNotNull { m -> when (m) {
            is PlotMeasure.Span -> if (to[m.a] < 0 || to[m.b] < 0) null else PlotMeasure.Span(to[m.a], to[m.b], m.metres)
            is PlotMeasure.Angle -> if (to[m.at] < 0) null else PlotMeasure.Angle(to[m.at], m.degrees)
        } }
        return all
    }

    // --- one step at a time ------------------------------------------------------------------------------------------

    private fun settle(measures: List<PlotMeasure>) {
        if (draft != settled || measures != typed) {
            if (draft != settled) {
                if (past.size == HISTORY) past.removeAt(0)
                past += State(settled, typed)
            }
            settled = draft
            typed = measures
        }
        keepChoice()
    }

    private fun change(next: Plot, measures: List<PlotMeasure> = PlotMeasures.holding(next, typedFor(next))) {
        draft = next
        settle(measures)
    }

    fun undo() {
        val s = past.removeLastOrNull() ?: return
        draft = s.plot
        settled = s.plot
        typed = s.typed
        notice = null
        keepChoice()
    }

    /** A ready-made shape; the rectangle goes round what stands, so nothing that was measured is lost for good. */
    fun preset(shape: PlotShape) {
        notice = null
        val p = settled
        val next = if (shape == PlotShape.RECTANGLE && (p.irregular || p.round)) Plot(PlotShape.CUSTOM, p.west, p.east, p.rear, p.front).takeIf { line.limit(it, p) == null } else null
        change(next ?: line.preset(shape), emptyList())
    }

    /** A corner on side [side], [at] metres along it or in its middle: it is chosen, ready to be moved. */
    fun addCorner(side: Int, at: Double = line.cornered(settled).length(side) / 2): Boolean {
        val oval = settled.round
        val made = line.addCorner(settled, side, at)
        if (made.limit != null) { notice = words(made.limit); return false }
        change(made.plot, if (oval) emptyList() else PlotMeasures.renumber(typed, made.index, 1).filterNot { it is PlotMeasure.Span && it.a == side && it.b == (side + 2) % made.plot.corners.size })
        chosen = PlotHandle(PlotHandle.Kind.CORNER, made.index)
        notice = if (oval) R.string.plot_corner_oval else R.string.plot_corner_done
        return true
    }

    fun removeCorner(i: Int = chosen.index): Boolean {
        val next = line.removeCorner(settled, i)
        if (next.limit != null) { notice = words(next.limit); return false }
        change(next.plot, PlotMeasures.holding(next.plot, PlotMeasures.renumber(typed, i, -1)))
        chosen = PlotHandle(PlotHandle.Kind.CORNER, next.index)
        notice = R.string.plot_corner_gone
        return true
    }

    /** One step without a finger: a corner across the plan, a side away from the house, an opening along the fence. */
    fun nudge(handle: PlotHandle, by: Vec3) {
        val h = handle
        choose(h)
        val p = settled
        val done = when (h.kind) {
            PlotHandle.Kind.CORNER -> line.moveCorner(p, h.index, p.corner(h.index) + by)
            PlotHandle.Kind.SIDE -> line.moveSide(p, h.index, by.x)
            PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> {
                val gate = h.kind == PlotHandle.Kind.GATE
                val place = placeOf(gate) ?: return
                line.moveOpening(p, gate, PlotOpening(place.side, place.at + by.x))
            }
            PlotHandle.Kind.ADD -> return
        }
        done.limit?.let { notice = words(it) }
        change(done.plot)
        if (h.kind == PlotHandle.Kind.SIDE) chosen = PlotHandle(PlotHandle.Kind.SIDE, done.index)
    }

    /** The gate back straight ahead of the garage, the wicket of the front door. */
    fun ahead(gate: Boolean) = line.moveOpening(settled, gate, null).let { if (it.limit != null) notice = words(it.limit) else { notice = null; change(it.plot) } }

    private fun placeOf(gate: Boolean, p: Plot = settled): PlotOpening? = ways(p).let { w -> (if (gate) w.gate else w.wicket)?.let { PlotOpening(it.side, if (p.round) it.middle else it.middle - w.track.startOf(it.side)) } }

    // --- numbers -----------------------------------------------------------------------------------------------------

    fun value(n: PlotNumber, p: Plot = draft): Double? = when (n) {
        is PlotNumber.Length -> if (p.round) null else p.length(n.side)
        is PlotNumber.Setback -> line.clearance(p, n.side)
        is PlotNumber.Angle -> p.angle(n.corner)
        is PlotNumber.Diagonal -> (p.corner(n.a) - p.corner(n.b)).length
        is PlotNumber.Place -> if (p.round) null else placeOf(n.gate, p)?.at
    }

    /** The number written beside a handle on the picture. */
    fun numberOf(h: PlotHandle): PlotNumber? = when (h.kind) {
        PlotHandle.Kind.CORNER -> PlotNumber.Angle(h.index)
        PlotHandle.Kind.SIDE -> if (draft.round) PlotNumber.Setback(h.index) else PlotNumber.Length(h.index)
        PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> if (draft.round) null else PlotNumber.Place(h.kind == PlotHandle.Kind.GATE)
        PlotHandle.Kind.ADD -> null
    }

    fun typeInto(n: PlotNumber?) {
        typing = n
        notice = null
        when (n) {
            is PlotNumber.Length -> chosen = PlotHandle(PlotHandle.Kind.SIDE, n.side)
            is PlotNumber.Setback -> chosen = PlotHandle(PlotHandle.Kind.SIDE, n.side)
            is PlotNumber.Angle -> chosen = PlotHandle(PlotHandle.Kind.CORNER, n.corner)
            is PlotNumber.Diagonal -> chosen = PlotHandle(PlotHandle.Kind.CORNER, n.a)
            is PlotNumber.Place -> chosen = PlotHandle(if (n.gate) PlotHandle.Kind.GATE else PlotHandle.Kind.WICKET)
            null -> Unit
        }
    }

    fun isTyped(n: PlotNumber) = measure(n, 0.0)?.let { m -> typed.any { PlotMeasures.same(it, m) } } == true

    private fun measure(n: PlotNumber, v: Double): PlotMeasure? = when (n) {
        is PlotNumber.Length -> if (settled.round) null else PlotMeasure.Span(n.side, (n.side + 1) % settled.corners.size, v)
        is PlotNumber.Diagonal -> PlotMeasure.Span(n.a, n.b, v)
        is PlotNumber.Angle -> PlotMeasure.Angle(n.corner, v)
        else -> null
    }

    /**
     * A number typed. A length or an angle holds from now on, with all that were typed before it: that is how the measures
     * of a survey map, one by one, lead to its shape. False, with the reason, when it cannot be.
     */
    fun type(n: PlotNumber, v: Double): Boolean {
        notice = null
        if (!v.isFinite()) return false
        val new = measure(n, v)
        if (new != null) {
            if (n is PlotNumber.Angle && v !in FenceLine.SHARPEST..360 - FenceLine.SHARPEST) { notice = R.string.plot_limit_sharp; return false }
            if (n !is PlotNumber.Angle && v < FenceLine.SHORTEST) { notice = R.string.plot_limit_short; return false }
            val ring = PlotMeasures.meet(settled, typed, new)
            if (ring == null) { notice = R.string.plot_not_closed; return false }
            val placed = line.around(ring, settled)
            if (placed == null) { notice = if (Plot.shoelace(ring) > 1) words(line.limit(of(ring), settled) ?: PlotLimit.HOUSE) else R.string.plot_not_closed; return false }
            change(of(placed), typed.filterNot { PlotMeasures.same(it, new) } + new)
            return true
        }
        val p = settled
        when (n) {
            is PlotNumber.Setback -> {
                val alone = line.setBack(p, n.side, v)
                if (alone.limit == null && abs(line.clearance(alone.plot, alone.index) - v) < 0.06 && PlotMeasures.holding(alone.plot, typed).size == typed.size) {
                    change(alone.plot)
                    chosen = PlotHandle(PlotHandle.Kind.SIDE, alone.index)
                    return true
                }
                if (typed.isEmpty()) { notice = words(alone.limit ?: PlotLimit.HOUSE); return false }
                // The shape was measured: it moves as a whole, and the house finds its place on it.
                val out = p.away(n.side)
                var by = 0.0
                repeat(12) { by += v - line.clearance(moved(p, out * by), n.side) }
                val q = moved(p, out * by)
                val wrong = line.limit(q, p) ?: if (abs(line.clearance(q, n.side) - v) > 0.02) PlotLimit.HOUSE else null
                if (wrong != null) { notice = words(wrong); return false }
                change(q, typed)
            }
            is PlotNumber.Place -> {
                val at = placeOf(n.gate) ?: return false
                val done = line.moveOpening(p, n.gate, PlotOpening(at.side, v))
                val got = placeOf(n.gate, done.plot)
                if (done.limit != null || got == null || got.side != at.side || abs(got.at - v) > 0.02) { notice = R.string.plot_limit_gate_place; return false }
                change(done.plot)
            }
            else -> return false
        }
        return true
    }

    private fun of(ring: List<Vec3>) = settled.let { p ->
        fun carried(o: PlotOpening?) = o?.let { PlotOpening(it.side, it.at.coerceAtMost((ring[(it.side + 1) % ring.size] - ring[it.side]).length)) }
        Plot.of(ring, carried(p.gate), carried(p.wicket))
    }

    private fun moved(p: Plot, by: Vec3) = Plot.of(p.corners.map { it + by }, p.gate, p.wicket)

    /** Degrees side [side] is off the house's own directions. */
    fun askew(side: Int, p: Plot = draft): Double = if (p.round) 0.0 else p.along(side).let { v -> Math.toDegrees(atan2(v.z, v.x)).let { it - round(it / 90) * 90 } }

    /** Side [side] in line with the house: the whole plot turns when it was measured, else the side alone about its first corner. */
    fun straighten(side: Int) {
        notice = null
        val p = settled
        val t = -Math.toRadians(askew(side, p))
        fun turned(q: Vec3, about: Vec3) = (q - about).let { Vec3(about.x + it.x * cos(t) - it.z * sin(t), 0.0, about.z + it.x * sin(t) + it.z * cos(t)) }
        val n = p.corners.size
        val ring = if (typed.isEmpty()) p.corners.toMutableList().also { it[(side + 1) % n] = turned(p.corner(side + 1), p.corner(side)) }
            else p.corners.let { all -> val m = all.reduce(Vec3::plus) * (1.0 / n); all.map { turned(it, m) } }
        val placed = if (Plot.shoelace(ring) > 1) (if (typed.isEmpty()) ring.takeIf { line.limit(of(it), p) == null } else line.around(ring, p)) else null
        if (placed == null) { notice = words(if (Plot.shoelace(ring) > 1) line.limit(of(ring), p) ?: PlotLimit.HOUSE else PlotLimit.SHORT); return }
        change(of(placed), if (typed.isEmpty()) emptyList() else typed)
    }

    /** Everything there is to choose, round the fence: a side after each corner, and the openings at the end. */
    fun handles(p: Plot = draft): List<PlotHandle> = buildList {
        for (i in 0 until p.sides) {
            if (!p.round) add(PlotHandle(PlotHandle.Kind.CORNER, i))
            add(PlotHandle(PlotHandle.Kind.SIDE, i))
        }
        val w = ways(p)
        if (w.gate != null) add(PlotHandle(PlotHandle.Kind.GATE))
        if (w.wicket != null) add(PlotHandle(PlotHandle.Kind.WICKET))
    }

    private fun keepChoice() {
        val c = chosen
        val ok = when (c.kind) {
            PlotHandle.Kind.CORNER -> !settled.round && c.index < settled.corners.size
            PlotHandle.Kind.SIDE -> c.index < settled.sides
            PlotHandle.Kind.GATE -> ways(settled).gate != null
            PlotHandle.Kind.WICKET -> ways(settled).wicket != null
            PlotHandle.Kind.ADD -> false
        }
        if (!ok) chosen = PlotHandle(PlotHandle.Kind.SIDE, c.index.coerceIn(0, settled.sides - 1))
    }

    private fun words(limit: PlotLimit) = when (limit) {
        PlotLimit.HOUSE -> R.string.plot_limit_house
        PlotLimit.TERRACE -> R.string.plot_limit_terrace
        PlotLimit.FAR -> R.string.plot_limit_far
        PlotLimit.SHORT -> R.string.plot_limit_short
        PlotLimit.SHARP -> R.string.plot_limit_sharp
        PlotLimit.NARROW -> R.string.plot_limit_narrow
        PlotLimit.GATE -> R.string.plot_limit_gate
        PlotLimit.FULL -> R.string.plot_limit_full
        PlotLimit.FEW -> R.string.plot_limit_few
    }

    private companion object { const val HISTORY = 60 }
}
