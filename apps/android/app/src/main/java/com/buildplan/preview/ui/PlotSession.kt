package com.buildplan.preview.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.buildplan.preview.presentation.Relief
import com.buildplan.preview.presentation.Sculpt
import com.buildplan.preview.presentation.Terrain
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * What can be taken hold of: a corner, a whole side, an opening. While the land is shaped (1423) it is heights: of the
 * ground at a corner of the fence ([Kind.KNOT]) or along a whole side ([Kind.BANK]), the same on the edge of the land
 * beyond the fence ([Kind.FAR], [Kind.SHORE]), and of a place of its own ([Kind.HUMP]).
 */
internal data class PlotHandle(val kind: Kind, val index: Int = 0) {
    enum class Kind { CORNER, SIDE, GATE, WICKET, DRIVE, PATH, KNOT, BANK, FAR, SHORE, HUMP }
    /** It goes up and down. */
    val rises get() = kind >= Kind.KNOT
}

/** A number of the plot that can be typed. */
internal sealed interface PlotNumber {
    data class Length(val side: Int) : PlotNumber
    data class Setback(val side: Int) : PlotNumber
    data class Angle(val corner: Int) : PlotNumber
    data class Diagonal(val a: Int, val b: Int) : PlotNumber
    /** From the first corner of its side to the middle of the opening. */
    data class Place(val gate: Boolean) : PlotNumber
    /** How far the land goes on past the fence. */
    data object Beyond : PlotNumber
    /** How high the ground is there; it is pulled, not typed. */
    data class Height(val at: PlotHandle) : PlotNumber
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
    /** The lie of the land is in hand, not the line of the fence. */
    var shaping by mutableStateOf(false)
        private set
    /** The ground is filled up, taken away and smoothed under the finger: which of them; null while it is not. */
    var brush by mutableStateOf<Sculpt.Brush?>(null)
        private set
    /** Metres from the middle of the brush to its rim, and how fast it works, 0..1. */
    var reach by mutableFloatStateOf(1.8f)
    var force by mutableFloatStateOf(0.5f)
    /** Where the brush is on the ground while it works. */
    var stroking by mutableStateOf<Vec3?>(null)
        private set
    val stage = PlotStage()
    private val past = mutableStateListOf<State>()
    val canUndo get() = past.isNotEmpty()

    fun ways(p: Plot = draft) = FenceWays.draft(line.facts, p)

    fun form(p: Plot = draft) = Terrain.Form(line.bed, p, ways(p))

    /** The brushes come to hand, or the points again. */
    fun sculpt(with: Sculpt.Brush) {
        shapeLand(true)
        brush = with
        notice = null
    }

    /** One moment of a stroke with the brush at [at], [seconds] long. False where the ground cannot be worked. */
    fun rub(at: Vec3, seconds: Double): Boolean {
        val with = brush ?: return false
        val p = draft
        if (!p.land.inside(at.x, at.z, 0.0)) { stroking = null; return false }
        notice = null
        // Whoever fills a hollow up wants to see the ground as it lies.
        val now = if (p.relief.uneven) p else p.copy(relief = p.relief.copy(uneven = true))
        val f = form(now)
        val power = seconds * (0.15 + 0.85 * force)
        val by = if (with == Sculpt.Brush.SMOOTH) 1 - kotlin.math.exp(-9 * power) else 0.75 * power
        val made = now.relief.sculpt.stroke(with, at.x, at.z, reach.toDouble(), by, { x, z -> f.at(x, z) }) { x, z -> line.bed.most(Vec3(x, 0.0, z)) * f.open(x, z) }
        draft = now.copy(relief = now.relief.copy(sculpt = made))
        stroking = at
        return true
    }

    /** The finger is up: one stroke is one step of undo. */
    fun rubbed() {
        stroking = null
        if (draft != settled) settle(typed)
    }

    /** All that lies by nature and all that was set, or a lawn like a table. */
    fun chooseUneven(on: Boolean) {
        notice = null
        change(settled.copy(relief = settled.relief.copy(uneven = on)))
    }

    fun shapeLand(on: Boolean) {
        brush = null
        if (on == shaping) return
        shaping = on
        notice = null
        chosen = PlotHandle(if (on) PlotHandle.Kind.BANK else PlotHandle.Kind.SIDE, chosen.index.takeIf { !chosen.rises || chosen.kind != PlotHandle.Kind.HUMP }?.coerceIn(0, if (on) settled.knots.size - 1 else settled.sides - 1) ?: 0)
    }

    fun choose(handle: PlotHandle) {
        chosen = handle
        notice = null
    }

    fun chooseSnapping(on: Boolean) { snapping = on }

    // --- under the finger --------------------------------------------------------------------------------------------

    /** One drag, always worked out from the plot it began with, so that nothing adds up on the way. */
    private inner class Pull(val handle: PlotHandle, val from: Plot, val begun: Vec3, val along: Vec3?) {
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

    /** Take [handle] with a finger at [at]; [along]: a corner taken by an arrow goes this way only. */
    fun take(handle: PlotHandle, at: Vec3, along: Vec3? = null): Boolean {
        notice = null
        chosen = handle
        lifted = 0.0
        pull = Pull(handle, settled, at, along)
        return true
    }

    /** The finger is at [at]; [reach] metres are near on the screen. */
    fun pull(at: Vec3, reach: Double): PlotTick {
        val p = pull ?: return PlotTick.NONE
        val by = (at - p.begun).let { d -> if (p.along == null) d else p.along * (d dot p.along) }
        var limit: PlotLimit? = null
        val before = p.held
        val old = draft
        when (p.handle.kind) {
            PlotHandle.Kind.CORNER -> {
                val i = p.handle.index
                val raw = p.from.corner(i) + by
                // Along its own side nothing draws it off the line.
                val caught = if (p.along != null) PlotSnap.Catch(p.from.corner(i) + p.along * round((by dot p.along), if (snapping) 0.1 else 0.01))
                    else if (snapping) PlotSnap.corner(p.from, i, raw, reach, p.held) else PlotSnap.Catch(Vec3(round(raw.x * 100) / 100, 0.0, round(raw.z * 100) / 100))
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
            PlotHandle.Kind.DRIVE, PlotHandle.Kind.PATH -> {
                val done = line.moveStart(p.from, p.handle.kind == PlotHandle.Kind.DRIVE, startOf(p.handle, p.from) + by)
                limit = done.limit
                if (done.limit == null) draft = done.plot
            }
            else -> return PlotTick.NONE
        }
        draft = lying(p.from, draft)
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

    // --- the lie of the land -----------------------------------------------------------------------------------------

    /** [to] with the ground of [from]: a fence that was moved takes its heights along. */
    private fun lying(from: Plot, to: Plot) = kept(from, if (to.relief == from.relief || from.relief == Relief.FLAT) to else to.copy(relief = from.relief.follow(from, to)))

    /** Where the ways begin at the house is said of the house: another fence changes nothing about it. */
    private fun kept(from: Plot, to: Plot) = if (to.driveFrom != null || to.pathFrom != null || from.driveFrom == null && from.pathFrom == null) to else to.copy(driveFrom = from.driveFrom, pathFrom = from.pathFrom)

    /** Where the drive or the path begins now, in plan. */
    fun startOf(h: PlotHandle, p: Plot = draft): Vec3 = ways(p).let { w -> if (h.kind == PlotHandle.Kind.DRIVE) w.garage else w.door }?.let { Vec3(it.x, 0.0, it.z) } ?: Vec3.ZERO

    /** The places whose height a handle holds. */
    fun places(h: PlotHandle, p: Plot = draft): List<Vec3> = when (h.kind) {
        PlotHandle.Kind.KNOT -> listOfNotNull(p.knots.getOrNull(h.index))
        PlotHandle.Kind.BANK -> if (h.index < p.knots.size) listOf(p.knots[h.index], p.knots[(h.index + 1) % p.knots.size]) else emptyList()
        PlotHandle.Kind.FAR -> if (h.index < p.knots.size) listOf(p.outer(h.index)) else emptyList()
        PlotHandle.Kind.SHORE -> if (h.index < p.knots.size) listOf(p.outer(h.index), p.outer(h.index + 1)) else emptyList()
        PlotHandle.Kind.HUMP -> listOfNotNull(Terrain.Form.own(p).getOrNull(h.index))
        else -> emptyList()
    }

    /** How high the ground was said to be at a place a handle holds. */
    private fun said(p: Plot, h: PlotHandle, at: Vec3, i: Int): Double = p.relief.find(at)?.y ?: if (h.kind == PlotHandle.Kind.FAR || h.kind == PlotHandle.Kind.SHORE) p.relief.find(p.knots[(h.index + i) % p.knots.size])?.y ?: 0.0 else 0.0

    /** Metres over the level of the house, the middle of a side. */
    fun height(h: PlotHandle, p: Plot = draft): Double? = places(h, p).mapIndexed { i, at -> said(p, h, at, i) }.takeIf { it.isNotEmpty() }?.average()

    private var lifted = 0.0

    /** [h] on [from] higher or lower by [by] metres, as far as a bank can stand. The second value: it can go no further. */
    private fun raised(from: Plot, h: PlotHandle, by: Double, step: Double): Pair<Plot, Boolean> {
        var relief = from.relief
        var stopped = false
        val middle = height(h, from) ?: return from to true
        // The whole of it by the same: a side keeps its fall.
        val real = round((middle + by) / step) * step - middle
        for ((i, at) in places(h, from).withIndex()) {
            val want = said(from, h, at, i) + real
            val most = line.bed.most(at)
            val y = want.coerceIn(-most, most)
            if (abs(want - y) > 1e-6) stopped = true
            val outer = h.kind == PlotHandle.Kind.FAR || h.kind == PlotHandle.Kind.SHORE
            relief = relief.set(at, y, keep = outer || h.kind == PlotHandle.Kind.HUMP)
        }
        return from.copy(relief = relief.copy(uneven = true)) to stopped
    }

    /** The handle in hand has gone up by [metres] since it was taken. */
    fun lift(metres: Double): PlotTick {
        val p = pull ?: return PlotTick.NONE
        val old = height(p.handle) ?: return PlotTick.NONE
        val (next, stopped) = raised(p.from, p.handle, metres, if (snapping) 0.1 else 0.01)
        draft = next
        notice = if (stopped) R.string.plot_limit_steep else null
        val tick = when {
            stopped && !p.stopped -> PlotTick.STOPPED
            snapping && abs((height(p.handle) ?: old)) < 1e-6 && abs(old) > 1e-6 -> PlotTick.CAUGHT
            else -> PlotTick.NONE
        }
        p.stopped = stopped
        return tick
    }

    /** One step without a finger. */
    fun raise(h: PlotHandle, by: Double) {
        choose(h)
        val (next, stopped) = raised(settled, h, by, 0.01)
        change(next)
        if (stopped) notice = R.string.plot_limit_steep
    }

    /** Back to the level of the house; a hump goes altogether. */
    fun flatten(h: PlotHandle = chosen) {
        notice = null
        var relief = settled.relief
        for (at in places(h, settled)) relief = relief.without(at)
        change(settled.copy(relief = relief))
    }

    fun flattenAll() {
        notice = null
        change(settled.copy(relief = settled.relief.copy(points = emptyList(), sculpt = Sculpt.NONE)))
    }

    /** A place of its own on the ground, ready to be pulled. False where nothing can rise. */
    fun addHump(at: Vec3): Boolean {
        val p = settled
        if (!p.land.inside(at.x, at.z, 0.6) || line.bed.most(at) < 0.25) { notice = R.string.plot_hump_house; return false }
        if (p.relief.points.size >= Relief.MOST) { notice = R.string.plot_hump_full; return false }
        val near = handles(p).filter { it.rises }.firstOrNull { h -> h.kind != PlotHandle.Kind.BANK && h.kind != PlotHandle.Kind.SHORE && places(h, p).any { (it - at).copy(y = 0.0).length < 0.9 } }
        if (near != null) { choose(near); return true }
        val y = round(form(p).at(at.x, at.z) * 100) / 100
        change(p.copy(relief = p.relief.set(at, y, keep = true)))
        chosen = PlotHandle(PlotHandle.Kind.HUMP, Terrain.Form.own(settled).lastIndex)
        notice = R.string.plot_hump_done
        return true
    }

    /** The land goes on [metres] past the fence. */
    fun widen(metres: Double) {
        notice = null
        val p = settled
        val next = p.copy(relief = p.relief.copy(beyond = (round(metres * 10) / 10).coerceIn(0.0, Relief.FURTHEST)))
        val far = p.relief.points.filter { q -> p.relief.beyond > 0 && p.knots.indices.any { i -> (p.outer(i) - q).copy(y = 0.0).length < Relief.SAME } }
        // What was said of the old edge is said of the new one.
        var relief = far.fold(next.relief) { r, q -> r.without(q) }
        if (next.relief.beyond > 0) for (i in p.knots.indices) far.firstOrNull { (p.outer(i) - it).copy(y = 0.0).length < Relief.SAME }?.let { relief = relief.set(next.outer(i), it.y, keep = true) }
        relief = relief.copy(points = relief.points.filter { next.land.inside(it.x, it.z, 0.0) || next.knots.any { k -> (k - it).copy(y = 0.0).length < Relief.SAME } })
        change(next.copy(relief = relief))
    }

    fun drop() {
        endPull()
        settle(PlotMeasures.holding(draft, typedFor(draft)))
    }

    fun cancelPull() {
        endPull()
        draft = settled
        stroking = null
        keepChoice()
    }

    private fun round(v: Double, step: Double) = round(v / step) * step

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
        draft = if (next.relief == Relief.FLAT && next.knots != settled.knots) lying(settled, next) else kept(settled, next)
        settle(measures)
    }

    /** The drive or the path begins where it was found to: at the garage, at the front door. */
    fun startFound(car: Boolean) {
        val done = line.moveStart(settled, car, null)
        notice = done.limit?.let(::words)
        if (done.limit == null) { draft = done.plot; settle(PlotMeasures.holding(done.plot, typedFor(done.plot))) }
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
        if (h.rises) return raise(h, by.y)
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
            PlotHandle.Kind.DRIVE, PlotHandle.Kind.PATH -> line.moveStart(p, h.kind == PlotHandle.Kind.DRIVE, startOf(h, p) + by)
            else -> return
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
        is PlotNumber.Beyond -> p.relief.beyond
        is PlotNumber.Height -> height(n.at, p)
    }

    /** The number written beside a handle on the picture. */
    fun numberOf(h: PlotHandle): PlotNumber? = when (h.kind) {
        PlotHandle.Kind.CORNER -> PlotNumber.Angle(h.index)
        PlotHandle.Kind.SIDE -> if (draft.round) PlotNumber.Setback(h.index) else PlotNumber.Length(h.index)
        PlotHandle.Kind.GATE, PlotHandle.Kind.WICKET -> if (draft.round) null else PlotNumber.Place(h.kind == PlotHandle.Kind.GATE)
        PlotHandle.Kind.DRIVE, PlotHandle.Kind.PATH -> null
        else -> PlotNumber.Height(h)
    }

    fun typeInto(n: PlotNumber?) {
        if (n is PlotNumber.Height) return choose(n.at)
        typing = n
        notice = null
        when (n) {
            is PlotNumber.Length -> chosen = PlotHandle(PlotHandle.Kind.SIDE, n.side)
            is PlotNumber.Setback -> chosen = PlotHandle(PlotHandle.Kind.SIDE, n.side)
            is PlotNumber.Angle -> chosen = PlotHandle(PlotHandle.Kind.CORNER, n.corner)
            is PlotNumber.Diagonal -> chosen = PlotHandle(PlotHandle.Kind.CORNER, n.a)
            is PlotNumber.Place -> chosen = PlotHandle(if (n.gate) PlotHandle.Kind.GATE else PlotHandle.Kind.WICKET)
            is PlotNumber.Beyond, is PlotNumber.Height, null -> Unit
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
            is PlotNumber.Beyond -> { if (v !in 0.0..Relief.FURTHEST) { notice = R.string.plot_limit_beyond; return false }; widen(v) }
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
        if (brush != null) return@buildList
        if (shaping) {
            for (i in p.knots.indices) { add(PlotHandle(PlotHandle.Kind.KNOT, i)); add(PlotHandle(PlotHandle.Kind.BANK, i)) }
            if (p.relief.beyond >= BROAD) for (i in p.knots.indices) { add(PlotHandle(PlotHandle.Kind.FAR, i)); add(PlotHandle(PlotHandle.Kind.SHORE, i)) }
            for (i in Terrain.Form.own(p).indices) add(PlotHandle(PlotHandle.Kind.HUMP, i))
            return@buildList
        }
        for (i in 0 until p.sides) {
            if (!p.round) add(PlotHandle(PlotHandle.Kind.CORNER, i))
            add(PlotHandle(PlotHandle.Kind.SIDE, i))
        }
        val w = ways(p)
        if (w.gate != null) add(PlotHandle(PlotHandle.Kind.GATE))
        if (w.wicket != null) add(PlotHandle(PlotHandle.Kind.WICKET))
        if (w.garage != null) add(PlotHandle(PlotHandle.Kind.DRIVE))
        if (w.door != null) add(PlotHandle(PlotHandle.Kind.PATH))
    }

    private fun keepChoice() {
        val c = chosen
        val ok = when (c.kind) {
            PlotHandle.Kind.CORNER -> !settled.round && c.index < settled.corners.size
            PlotHandle.Kind.SIDE -> c.index < settled.sides
            PlotHandle.Kind.GATE -> ways(settled).gate != null
            PlotHandle.Kind.WICKET -> ways(settled).wicket != null
            else -> c in handles(settled)
        }
        if (!ok) chosen = if (shaping) PlotHandle(PlotHandle.Kind.BANK, 0) else PlotHandle(PlotHandle.Kind.SIDE, c.index.coerceIn(0, settled.sides - 1))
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
        PlotLimit.START -> R.string.plot_limit_start
    }

    private companion object {
        const val HISTORY = 60
        /** A narrower strip past the fence has no heights of its own: it goes with the fence. */
        const val BROAD = 1.0
    }
}
