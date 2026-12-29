package com.buildplan.preview.ui.edit

import com.buildplan.preview.edit.DrawnLeaf
import com.buildplan.preview.edit.DrawnLevel
import com.buildplan.preview.edit.DrawnOpening
import com.buildplan.preview.edit.DrawnPoint
import com.buildplan.preview.edit.DrawnRoom
import com.buildplan.preview.edit.DrawnWall
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What a line of the plan is part of: its weight on the screen, its pen on paper, its layer in the drawing file. */
internal enum class PlanLayer { BESIDE, STAIR, WALL_IN, WALL_OUT, WALL_LOW, HOLE, OPENING, LEAF, CHIMNEY, WAS }

/** One shape of the plan in metres, x to the right and y down, the front of the house at the foot. */
internal class PlanMark(val layer: PlanLayer, val id: String?, val at: DoubleArray, val closed: Boolean, val filled: Boolean = false)

/** The plan of a storey as shapes: the same ones on the screen, on paper and in the drawing file. */
internal object PlanMarks {
    fun of(level: DrawnLevel): List<PlanMark> {
        val out = ArrayList<PlanMark>()
        for (b in level.beside) out += PlanMark(PlanLayer.BESIDE, b.id, flat(b.polygon), closed = true)
        for (s in level.stairs) {
            if (s.outline.size > 2 && s.treads.isEmpty()) out += PlanMark(PlanLayer.STAIR, s.id, flat(s.outline), closed = true)
            for (t in s.treads) out += PlanMark(PlanLayer.STAIR, s.id, flat(t), closed = true)
            if (s.way.size > 1) {
                out += PlanMark(PlanLayer.STAIR, s.id, flat(s.way), closed = false)
                arrow(s.way[s.way.size - 2], s.way.last())?.let { out += PlanMark(PlanLayer.STAIR, s.id, it, closed = false) }
            }
        }
        for (w in level.walls.sortedBy { it.outside }) out += PlanMark(if (w.low) PlanLayer.WALL_LOW else if (w.outside) PlanLayer.WALL_OUT else PlanLayer.WALL_IN, w.id, flat(w.polygon), closed = true, filled = !w.low)
        for (o in level.openings) {
            for (q in o.quads) if (q.size == 4) {
                out += PlanMark(PlanLayer.HOLE, o.id, flat(q), closed = true, filled = true)
                hole(o, q, out)
            }
            for (l in o.leaves) leaf(o.id, l, out)
        }
        for (c in level.chimneys) {
            out += PlanMark(PlanLayer.CHIMNEY, c.id, flat(c.polygon), closed = true)
            if (c.polygon.size == 4) for (i in 0..1) out += PlanMark(PlanLayer.CHIMNEY, c.id, flat(listOf(c.polygon[i], c.polygon[i + 2])), closed = false)
        }
        return out
    }

    /** The walls that stood elsewhere, or stand no more. */
    fun was(old: DrawnLevel, now: DrawnLevel): List<PlanMark> {
        val here = now.walls.associateBy { it.id }
        return old.walls.filter { w -> here[w.id]?.polygon?.let { same(it, w.polygon) } != true }.map { PlanMark(PlanLayer.WAS, it.id, flat(it.polygon), closed = true) }
    }

    fun flat(p: List<DrawnPoint>): DoubleArray = DoubleArray(p.size * 2) { i -> p[i / 2].let { if (i % 2 == 0) it.x else ModelFrame.z(it.z) } }

    private fun same(a: List<DrawnPoint>, b: List<DrawnPoint>) = a.size == b.size && a.indices.all { abs(a[it].x - b[it].x) < 0.01 && abs(a[it].z - b[it].z) < 0.01 }

    private fun hole(o: DrawnOpening, q: List<DrawnPoint>, out: MutableList<PlanMark>) {
        fun line(a: DrawnPoint, b: DrawnPoint) { out += PlanMark(PlanLayer.OPENING, o.id, flat(listOf(a, b)), closed = false) }
        fun mid(a: DrawnPoint, b: DrawnPoint, t: Double = 0.5) = DrawnPoint(a.x + (b.x - a.x) * t, a.z + (b.z - a.z) * t)
        line(q[0], q[3])
        line(q[1], q[2])
        when (o.kind) {
            "WINDOW", "BALCONY_DOOR" -> {
                line(q[0], q[1])
                if (o.kind == "WINDOW") line(q[3], q[2])
                line(mid(q[0], q[3], 0.42), mid(q[1], q[2], 0.42))
                line(mid(q[0], q[3], 0.58), mid(q[1], q[2], 0.58))
            }
            "GARAGE_DOOR" -> { line(mid(q[0], q[3], 0.35), mid(q[1], q[2], 0.35)); line(mid(q[0], q[3], 0.6), mid(q[1], q[2], 0.6)) }
            "DOOR" -> if (o.leaves.isEmpty()) line(mid(q[0], q[3]), mid(q[1], q[2]))
        }
    }

    private fun leaf(id: String, l: DrawnLeaf, out: MutableList<PlanMark>) {
        out += PlanMark(PlanLayer.LEAF, id, flat(listOf(l.hinge, l.open)), closed = false)
        val r = hypot(l.shut.x - l.hinge.x, l.shut.z - l.hinge.z)
        val from = atan2(l.shut.z - l.hinge.z, l.shut.x - l.hinge.x)
        var by = atan2(l.open.z - l.hinge.z, l.open.x - l.hinge.x) - from
        while (by > PI) by -= 2 * PI
        while (by < -PI) by += 2 * PI
        out += PlanMark(PlanLayer.LEAF, id, flat(List(ARC + 1) { i -> (from + by * i / ARC).let { DrawnPoint(l.hinge.x + r * cos(it), l.hinge.z + r * sin(it)) } }), closed = false)
    }

    private fun arrow(from: DrawnPoint, to: DrawnPoint): DoubleArray? {
        val d = hypot(to.x - from.x, to.z - from.z)
        if (d < 1e-6) return null
        val ux = (to.x - from.x) / d; val uz = (to.z - from.z) / d
        fun wing(s: Double) = DrawnPoint(to.x - ux * 0.16 + uz * s, to.z - uz * 0.16 - ux * s)
        return flat(listOf(wing(0.09), to, wing(-0.09)))
    }

    private const val ARC = 10
}

/** What a finger on the plan points at. */
internal object FlatPick {
    /** Things of the storey at [p], nearest first: an opening, a wall, what stands there, then the room, then the terrace. [reach] in metres. */
    fun at(level: DrawnLevel, p: Vec3, reach: Double): List<String> {
        val q = DrawnPoint(p.x, ModelFrame.z(p.z))
        val out = ArrayList<String>()
        level.openings.map { o -> o.id to o.quads.minOfOrNull { away(q, it) }.let { it ?: Double.MAX_VALUE } }.filter { it.second <= reach }.sortedBy { it.second }.mapTo(out) { it.first }
        level.walls.map { it.id to away(q, it.polygon) }.filter { it.second <= reach }.sortedBy { it.second }.mapTo(out) { it.first }
        level.chimneys.filter { away(q, it.polygon) <= reach / 2 }.mapTo(out) { it.id }
        level.stairs.filter { s -> s.outline.size > 2 && inside(q, s.outline) }.mapTo(out) { it.id }
        roomAt(level, q)?.let { out += it.id }
        level.beside.filter { inside(q, it.polygon) }.mapTo(out) { it.id }
        return out.distinct()
    }

    fun roomAt(level: DrawnLevel, q: DrawnPoint): DrawnRoom? = level.rooms.firstOrNull { r -> inside(q, r.polygon) && r.holes.none { inside(q, it) } }

    /** What a wall drawn to [p] stands on: the room there, or else the nearest wall of the storey, which says how high it is. */
    fun footing(level: DrawnLevel, p: Vec3): String? {
        val q = DrawnPoint(p.x, ModelFrame.z(p.z))
        return roomAt(level, q)?.id ?: level.walls.minByOrNull { away(q, it.polygon) }?.id
    }

    /** The wall an opening is put in at [p]: the one nearest to it within [reach]. */
    fun wall(level: DrawnLevel, p: Vec3, reach: Double): String? {
        val q = DrawnPoint(p.x, ModelFrame.z(p.z))
        return level.walls.filter { !it.low }.map { it.id to away(q, it.polygon) }.filter { it.second <= reach }.minByOrNull { it.second }?.first
    }

    fun inside(p: DrawnPoint, poly: List<DrawnPoint>): Boolean {
        var hit = false
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[(i + poly.size - 1) % poly.size]
            if ((a.z > p.z) != (b.z > p.z) && p.x < (b.x - a.x) * (p.z - a.z) / (b.z - a.z) + a.x) hit = !hit
        }
        return hit
    }

    /** Metres from [p] to the shape; none inside it. */
    fun away(p: DrawnPoint, poly: List<DrawnPoint>): Double {
        if (poly.isEmpty()) return Double.MAX_VALUE
        if (inside(p, poly)) return 0.0
        return poly.indices.minOf { i ->
            val a = poly[i]; val b = poly[(i + 1) % poly.size]
            val dx = b.x - a.x; val dz = b.z - a.z
            val l2 = dx * dx + dz * dz
            val t = if (l2 < 1e-12) 0.0 else (((p.x - a.x) * dx + (p.z - a.z) * dz) / l2).coerceIn(0.0, 1.0)
            hypot(a.x + dx * t - p.x, a.z + dz * t - p.z)
        }
    }
}

/** Where a wall stops just short of another: a room that is not closed. */
internal object WallGaps {
    /** From an end of [wall] to what it ought to meet, for each end that does not. */
    fun of(level: DrawnLevel, wall: DrawnWall): List<Pair<DrawnPoint, DrawnPoint>> {
        val p = wall.polygon.ifEmpty { return emptyList() }
        val u = Carry.along(wall)
        val ux = u.x.toDouble(); val uz = ModelFrame.z(u.y.toDouble())
        val mx = p.sumOf { it.x } / p.size; val mz = p.sumOf { it.z } / p.size
        val half = p.maxOf { abs((it.x - mx) * ux + (it.z - mz) * uz) }
        val others = level.walls.filter { it.id != wall.id && !it.low }.map { it.polygon }
        return listOf(1.0, -1.0).mapNotNull { s ->
            fun at(d: Double) = DrawnPoint(mx + ux * s * (half + d), mz + uz * s * (half + d))
            if (others.any { FlatPick.away(at(0.0), it) < TOUCHES }) return@mapNotNull null
            var d = STEP
            while (d <= MOST && others.none { FlatPick.inside(at(d), it) }) d += STEP
            if (d > MOST) null else at(0.0) to at(d)
        }
    }

    private const val TOUCHES = 0.02
    private const val STEP = 0.01
    /** A wall that ends farther from the next one was meant to. */
    private const val MOST = 0.8
}

/** What can be pulled on the plan: the engine's own handles, those that go somewhere over the floor. */
internal object FlatHandles {
    fun of(sheet: EditSheet): List<EditHandle> {
        val out = ArrayList<EditHandle>()
        for (h in sheet.handles) {
            val corner = h.isCornerOfHouse
            if (h.shape != "SIDE" && h.shape != "MOVE" && !corner || h.frame == "LOCAL") continue
            // where the corner itself can be taken, the end of the wall is it
            if (h.shape == "SIDE" && sheet.handles.any { it.isCornerOfHouse && it.key == h.key.asCorner }) continue
            val axes = h.axes.filter { it.perMetre == 0.0 || abs(it.axis.y) < 0.2 }
            if (axes.none { it.perMetre != 0.0 }) continue
            if (out.none { it.key == h.key }) out += h.copy(axes = axes)
        }
        return out
    }

    /** The one that takes the whole thing along, for a finger that took the thing itself. */
    fun carrier(handles: List<EditHandle>): EditHandle? =
        handles.firstOrNull { h -> h.shape == "MOVE" } ?: handles.firstOrNull { h -> h.axes.any { it.perMetre != 0.0 && it.param in CARRY } }

    /** A corner the walls meet in, which goes any way over the floor. */
    val EditHandle.isCornerOfHouse get() = key == "cornerStart" || key == "cornerEnd"
    private val String.asCorner get() = "corner" + replaceFirstChar(Char::uppercase)

    private val CARRY = setOf("push", "offset")
}
