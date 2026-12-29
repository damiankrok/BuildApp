package com.buildplan.preview.presentation

import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.progress.BuildState
import com.buildplan.preview.progress.RoomFinish
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup

/**
 * Which room lies in front of a wall, for every wall at once: each storey as a small plan whose cells name a room. The
 * walls themselves are shared between the rooms on either side, so the material looks up the cell its face looks into
 * (`materials/masonry.mat`) and one room can be plastered while the next is still bare blocks.
 *
 * The rooms are found once per scene, off the UI thread. A change of finish only writes [codes] again: a few hundred
 * kilobytes, no geometry. Cells inside the house that no room claims — a wall's own thickness, a scene without rooms —
 * go to the nearest room, or, with none about, to the storey as a whole.
 */
internal class FinishMap private constructor(
    val levels: List<String>, val originX: Double, val originZ: Double, val width: Double, val depth: Double,
    /** Per cell 0 out of doors, 1 the storey itself, else 2 + the room's place in [rooms]. */
    private val cells: ShortArray, val rooms: List<Pair<String, String>>,
    /** World height of [lids]' 0, and metres to one of its steps. */
    val foot: Double, val rise: Double,
    /** Per cell how high its storey's own roof reaches there, 255 where it has none. */
    private val lids: ByteArray,
) {
    val height get() = SIDE * levels.size

    /** What the material reads, two bytes a cell: [codes], and the height above which the cell is out of doors after all. */
    fun texels(state: BuildState?): ByteArray {
        val codes = codes(state)
        return ByteArray(codes.size * 2) { if (it and 1 == 0) codes[it / 2] else lids[it / 2] }
    }

    /** 0 out of doors, else 1 + the finish. A house with no [state] is finished. */
    fun codes(state: BuildState?): ByteArray {
        val byRoom = ByteArray(rooms.size) { i -> code(state?.insideOf(rooms[i].first, rooms[i].second) ?: RoomFinish.PAINT) }
        val byLevel = ByteArray(levels.size) { i -> code(state?.insideOf(null, levels[i]) ?: RoomFinish.PAINT) }
        return ByteArray(cells.size) { c ->
            when (val v = cells[c].toInt()) {
                0 -> 0
                1 -> byLevel[c / (SIDE * SIDE)]
                else -> byRoom[v - 2]
            }
        }
    }

    /** The room (or the storey: null) whose finish a point of the plan takes; for tests and nothing else. */
    fun roomAt(levelId: String, x: Double, z: Double): Pair<Boolean, String?> {
        val v = cells[cell(levelId, x, z)].toInt()
        return (v == 0) to if (v < 2) null else rooms[v - 2].first
    }

    /** World height a wall of the storey is out of doors above, though it stands over a room; null: it never is. */
    fun lidAt(levelId: String, x: Double, z: Double): Double? =
        (lids[cell(levelId, x, z)].toInt() and 0xFF).takeIf { it < 255 }?.let { foot + it * rise }

    private fun cell(levelId: String, x: Double, z: Double): Int {
        val i = ((x - originX) / width * SIDE).toInt().coerceIn(0, SIDE - 1)
        val k = ((z - originZ) / depth * SIDE).toInt().coerceIn(0, SIDE - 1)
        return (levels.indexOf(levelId) * SIDE + k) * SIDE + i
    }

    companion object {
        const val SIDE = 256
        private const val GAPS = 0.7
        private const val MARGIN = GAPS + 0.4

        /** Codes of `masonry.mat`, in its order; the finish of a face out of doors is not in the map. */
        fun code(f: RoomFinish): Byte = when (f) {
            RoomFinish.BLOCKS -> 1
            RoomFinish.PLASTER -> 2
            RoomFinish.BOARDS -> 3
            RoomFinish.SMOOTH -> 4
            RoomFinish.PAINT -> 5
        }

        fun of(scene: ModelScene): FinishMap? {
            val b = scene.bounds
            val levels = scene.levels.sortedBy { it.index }.map { it.id }.take(8)
            if (b.isEmpty || levels.isEmpty()) return null
            // More room round the house than [GAPS] closes: at the plan's own edge a wall would otherwise look indoors.
            val x0 = b.min.x - MARGIN; val z0 = b.min.z - MARGIN
            val width = b.size.x + 2 * MARGIN; val depth = b.size.z + 2 * MARGIN
            // Square cells for the distances, then the plan's own grid.
            val step = maxOf(width, depth) / SIDE
            val rooms = ArrayList<Pair<String, String>>()
            val cells = ShortArray(levels.size * SIDE * SIDE)
            val lids = ByteArray(cells.size) { -1 }
            val rise = b.size.y / 254
            for ((l, level) in levels.withIndex()) {
                val on = scene.objects.filter { it.hasGeometry && it.levelId == level }
                val mask = PlanMask(x0, z0, step, SIDE, SIDE)
                for (o in on) if (o.kind == "wall" || o.kind == "wallPanel" && o.parts.none {
                    // A frame stands clear of the wall behind it: its plan would shut that recess off as if it were a room.
                    it.part == GeometryPart.ROOF_TRIM || it.semanticGroup == SemanticGroup.FACADE_FRAME
                }) mask.add(o)
                val owner = ShortArray(SIDE * SIDE)
                for (o in on) if (o.kind == "room") {
                    val region = FloorPlans.regionOf(o, level) ?: continue
                    rooms += o.id to level
                    val r = region.bounds
                    for (k in mask.row(r.minZ)..mask.row(r.maxZ)) for (i in mask.column(r.minX)..mask.column(r.maxX))
                        if (region.contains(PlanPoint(mask.x(i), mask.z(k)))) { owner[k * SIDE + i] = (rooms.size + 1).toShort(); mask.inside[k * SIDE + i] = true }
                }
                mask.close(GAPS)
                // Every inner cell no room claims takes the nearest claimed one, out of doors counting too: the outer
                // half of a wall's reveal belongs to the facade, the inner half to the room.
                val queue = IntArray(SIDE * SIDE); var head = 0; var tail = 0
                val taken = BooleanArray(SIDE * SIDE)
                for (c in owner.indices) if (owner[c].toInt() != 0 || !mask.inside[c]) { taken[c] = true; queue[tail++] = c }
                val named = owner.any { it.toInt() != 0 }
                if (!named) for (c in owner.indices) owner[c] = if (mask.inside[c]) 1 else 0
                else while (head < tail) {
                    val c = queue[head++]
                    val i = c % SIDE; val k = c / SIDE
                    for (d in 0..3) {
                        val a = i + DX[d]; val e = k + DZ[d]
                        if (a !in 0 until SIDE || e !in 0 until SIDE) continue
                        val q = e * SIDE + a
                        if (!taken[q]) { taken[q] = true; owner[q] = owner[c]; queue[tail++] = q }
                    }
                }
                // A parapet stands higher than the roof behind it: from there up its inner side is a facade as well, and so
                // is the taller part of the house next to a garage (1433).
                val top = FloatArray(SIDE * SIDE) { -Float.MAX_VALUE }
                for (o in on) if (o.kind == "roof") mask.crown(o, top) { it.part == GeometryPart.ROOF }
                for (k in 0 until SIDE) for (i in 0 until SIDE) {
                    val from = mask.row(z0 + (k + 0.5) * depth / SIDE) * SIDE + mask.column(x0 + (i + 0.5) * width / SIDE)
                    cells[(l * SIDE + k) * SIDE + i] = owner[from]
                    if (top[from] > -Float.MAX_VALUE) lids[(l * SIDE + k) * SIDE + i] = ((top[from] - b.min.y) / rise).toInt().coerceIn(0, 254).toByte()
                }
            }
            return FinishMap(levels, x0, z0, width, depth, cells, rooms, b.min.y, rise, lids)
        }

        private val DX = intArrayOf(1, -1, 0, 0)
        private val DZ = intArrayOf(0, 0, 1, -1)
    }
}
