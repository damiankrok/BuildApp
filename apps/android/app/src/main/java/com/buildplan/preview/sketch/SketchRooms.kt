package com.buildplan.preview.sketch

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

/**
 * What rooms a drawn storey falls into, and the ways between them nobody drew (OWNER, 1444: "wykrycia naturalnego
 * przejścia z pomieszczenia do pomieszczenia"). A plan read off a picture has gaps where its doors were: a wall that
 * stops short of another is carried on over the gap, with a door or an open passage in it, and the two sides are two
 * rooms. Only a gap that parts two rooms is closed; what it puts there is a wall and an opening like any other.
 */
class SketchRooms private constructor(val x0: Double, val z0: Double, val nx: Int, val nz: Int, /** Which room a cell is in, from 1; 0 none. */ val of: IntArray, val rooms: List<Room>) {
    class Room(val area: Double, val middle: SketchPoint)

    companion object {
        const val CELL = 0.1
        /** Smaller than this is a niche or a shaft, not a room. */
        private const val LEAST = 1.2
        private const val FAR_ON = 2.4
        private const val FAR_ASIDE = 1.35
        /** Up to this wide a gap is a door with a bit of wall by it, wider it is open. */
        private const val DOOR_GAP = 1.6

        fun of(l: SketchLevel): SketchRooms = of(l, l.walls)

        private fun of(l: SketchLevel, walls: List<SketchWall>): SketchRooms {
            val x0 = l.outline.minOf { it.x }; val z0 = l.outline.minOf { it.z }
            val nx = ceil((l.outline.maxOf { it.x } - x0) / CELL).toInt().coerceIn(1, 700)
            val nz = ceil((l.outline.maxOf { it.z } - z0) / CELL).toInt().coerceIn(1, 700)
            val solid = BooleanArray(nx * nz)
            fun close(a: SketchPoint, b: SketchPoint, half: Double) {
                // Never thinner than the cells are: nothing leaks through at a slant.
                val h = maxOf(half, CELL * 0.75)
                val d = b - a
                val long = (d dot d).coerceAtLeast(1e-9)
                val i0 = ((min(a.x, b.x) - h - x0) / CELL).toInt().coerceIn(0, nx - 1); val i1 = ((maxOf(a.x, b.x) + h - x0) / CELL).toInt().coerceIn(0, nx - 1)
                val k0 = ((min(a.z, b.z) - h - z0) / CELL).toInt().coerceIn(0, nz - 1); val k1 = ((maxOf(a.z, b.z) + h - z0) / CELL).toInt().coerceIn(0, nz - 1)
                for (k in k0..k1) for (i in i0..i1) {
                    val p = SketchPoint(x0 + (i + 0.5) * CELL, z0 + (k + 0.5) * CELL)
                    if ((p - (a + d * (((p - a) dot d) / long).coerceIn(0.0, 1.0))).length <= h) solid[k * nx + i] = true
                }
            }
            for (k in 0 until nz) for (i in 0 until nx) if (!SketchHand.inside(l.outline, SketchPoint(x0 + (i + 0.5) * CELL, z0 + (k + 0.5) * CELL))) solid[k * nx + i] = true
            // The outline is the outer face: twice as wide about it lies as deep as the wall.
            for (i in l.outline.indices) close(l.outline[i], l.outline[(i + 1) % l.outline.size], SketchHand.WALL_M)
            for (w in walls) close(w.a, w.b, (w.thickness ?: 0.12) / 2)
            val of = IntArray(nx * nz)
            val rooms = ArrayList<Room>()
            val queue = IntArray(nx * nz)
            for (start in of.indices) {
                if (solid[start] || of[start] != 0) continue
                val n = rooms.size + 1
                var head = 0; var tail = 0
                queue[tail++] = start; of[start] = n
                var sx = 0.0; var sz = 0.0
                while (head < tail) {
                    val c = queue[head++]; val i = c % nx; val k = c / nx
                    sx += i; sz += k
                    for (to in intArrayOf(if (i > 0) c - 1 else -1, if (i < nx - 1) c + 1 else -1, if (k > 0) c - nx else -1, if (k < nz - 1) c + nx else -1)) if (to >= 0 && !solid[to] && of[to] == 0) { of[to] = n; queue[tail++] = to }
                }
                if (tail * CELL * CELL < LEAST) { for (q in 0 until tail) { of[queue[q]] = 0; solid[queue[q]] = true }; continue }
                // The cell of the room nearest to its centre of weight: in a room with a corner the centre may lie outside.
                val mx = sx / tail; val mz = sz / tail
                val mid = (0 until tail).minBy { q -> val i = queue[q] % nx - mx; val k = queue[q] / nx - mz; i * i + k * k }.let { queue[it] }
                rooms += Room(tail * CELL * CELL, SketchPoint(x0 + (mid % nx + 0.5) * CELL, z0 + (mid / nx + 0.5) * CELL))
            }
            return SketchRooms(x0, z0, nx, nz, of, rooms)
        }

        /** How many rooms worth parting: a gap is not closed to cut a corner off one. */
        private fun apart(l: SketchLevel, walls: List<SketchWall>) = of(l, walls).rooms.count { it.area >= 2.5 }

        private class Gap(val wall: SketchWall, val width: Double)

        /** [l] with the gaps between its rooms closed by a wall with a way through. The same [l] when it has none. */
        fun linked(l: SketchLevel): SketchLevel {
            val found = ArrayList<Gap>()
            for ((i, w) in l.walls.withIndex()) for (second in listOf(false, true)) {
                val end = if (second) w.b else w.a
                val from = if (second) w.a else w.b
                val long = (end - from).length
                if (long < 0.3) continue
                val u = (end - from) * (1 / long)
                if (touches(l, i, end)) continue
                val on = reach(l, i, end, u, FAR_ON)
                // Round the corner only where there is nothing straight on: a door beside the end of a wall.
                val ways = listOfNotNull(on) + listOf(SketchPoint(-u.z, u.x), SketchPoint(u.z, -u.x)).mapNotNull { reach(l, i, end, it, FAR_ASIDE) }
                for (to in ways) {
                    val width = (to - end).length
                    if (width > 0.3 && found.none { same(it.wall, end, to) }) found += Gap(SketchWall(end, to, w.thickness?.coerceAtMost(0.2)), width)
                }
            }
            if (found.isEmpty()) return l
            var kept: List<Gap> = found
            var count = apart(l, l.walls + kept.map { it.wall })
            if (count <= apart(l, l.walls)) return l
            // The widest go first: a room is closed by its narrowest gaps.
            for (g in found.sortedByDescending { it.width }) {
                val less = kept - g
                val n = apart(l, l.walls + less.map { it.wall })
                if (n >= count) { kept = less; count = n }
            }
            var next = l
            for (g in kept) {
                next = SketchHand.addWall(next, g.wall)
                // A hand's breadth of a gap is a badly read corner, not a way.
                if (g.width < 0.62) continue
                val door = g.width <= DOOR_GAP
                next = next.copy(openings = next.openings + SketchOpening(if (door) SketchHole.DOOR else SketchHole.PASSAGE, (g.wall.a + g.wall.b) * 0.5, if (door) min(0.9, g.width - 0.1) else g.width - 0.3))
            }
            return next
        }

        private fun same(w: SketchWall, a: SketchPoint, b: SketchPoint) = (w.a - a).length < 0.3 && (w.b - b).length < 0.3 || (w.a - b).length < 0.3 && (w.b - a).length < 0.3

        private fun lines(l: SketchLevel, but: Int): List<Pair<SketchWall, Double>> =
            l.outline.indices.map { SketchWall(l.outline[it], l.outline[(it + 1) % l.outline.size]) to SketchHand.WALL_M } + l.walls.filterIndexed { j, _ -> j != but }.map { it to (it.thickness ?: 0.12) / 2 }

        private fun touches(l: SketchLevel, but: Int, p: SketchPoint) = lines(l, but).any { (w, half) ->
            val d = w.b - w.a
            (p - (w.a + d * (((p - w.a) dot d) / (d dot d).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0))).length < half + 0.12
        }

        /** Where a wall carried on from [p] along [u] comes to another, no further than [most]: across one, or at the end of one in its own line. */
        private fun reach(l: SketchLevel, but: Int, p: SketchPoint, u: SketchPoint, most: Double): SketchPoint? {
            var best = most
            var at: SketchPoint? = null
            for ((w, half) in lines(l, but)) {
                // An outside wall is given by its outer face: the way ends at its inner one.
                val deep = if (half == SketchHand.WALL_M) half else 0.0
                val d = w.b - w.a
                val long = d.length
                if (long < 1e-6) continue
                val v = d * (1 / long)
                val sin = u cross v
                if (abs(sin) > 0.35) {
                    // The walls read off a picture stop a little short of their corners.
                    val t = ((w.a - p) cross v) / sin - deep / abs(sin)
                    val s = ((w.a - p) cross u) / sin
                    if (t > 0.1 && t < best && s > -0.3 && s < long + 0.3) { best = t; at = if (deep > 0) p + u * t else w.a + v * s.coerceIn(0.0, long) }
                } else if (deep == 0.0) for (e in listOf(w.a, w.b)) {
                    val t = (e - p) dot u
                    if (t > 0.1 && t < best && abs((e - p) cross u) < 0.3) { best = t; at = e }
                }
            }
            return at
        }
    }
}
