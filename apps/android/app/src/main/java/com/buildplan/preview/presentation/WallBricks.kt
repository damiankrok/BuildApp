package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.TangentFrames
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * OWNER (1424): "chciałbym, aby dom też się budował z cegiełek pojedynczych, a nie ze ścian od razu … to też nie może za
 * długo trwać".
 *
 * Every wall as the blocks it is laid of, each a block of its own with the moment it is laid: the ground floor's first
 * course goes round the house first, the gables' last blocks last. The bond is the one the `masonry` material draws
 * ([WallFrame]: the same courses, the same halves at every opening), cut to the wall's own faces, so the wall of the
 * model takes the blocks' place when the last one is down and nothing is seen to change. The blocks are drawn only while
 * they are being laid; they are no part of the model and have no id — a tap on them is a tap on nothing.
 *
 * Made once per scene off the UI thread, buffers included.
 */
internal class WallBricks private constructor(val walls: List<Wall>, /** The openings whose reveals belong to these walls, by the wall's id. */ private val openings: Map<String, List<String>>) {
    val count get() = walls.sumOf { it.count }
    val byId: Map<String, Wall> = walls.associateBy { it.id }

    fun keep(out: KeptBytes.Out) = out.run {
        list(walls) { w ->
            text(w.id)
            w.frame.let { f ->
                text(f.id)
                for (v in doubleArrayOf(f.originX, f.originZ, f.dirX, f.dirZ, f.length, f.thickness, f.base, f.top)) double(v)
                flag(f.exterior); list(f.openings) { double(it.from); double(it.to); double(it.sill); double(it.head) }
            }
            float(w.first); float(w.end); int(w.count); box(w.bounds); int(w.vertexCount); int(w.indexCount); buffer(w.vertices); buffer(w.indices)
        }
        list(openings.entries) { (id, own) -> text(id); list(own, ::text) }
    }

    /** Everything whose own surfaces wait while the walls [laying] are being laid. */
    fun hidden(laying: Set<String>): Set<String> = laying.flatMapTo(HashSet()) { openings[it].orEmpty() + it }

    /** How long the walls [ids] take from their first block to the last one's place, in milliseconds; 0 for none of them. */
    fun spanMs(ids: Collection<String>): Long {
        val laid = ids.mapNotNull { byId[it] }
        return if (laid.isEmpty()) 0 else ((laid.maxOf { it.end } - laid.minOf { it.first }) * 1000).toLong()
    }

    /** [first]: when its first block sets off; [end]: when its last one lies, in seconds of the house's own laying. */
    class Wall(val id: String, val frame: WallFrame, val first: Float, val end: Float, val count: Int, val bounds: Bounds, val vertexCount: Int, val indexCount: Int, val vertices: ByteBuffer, val indices: ByteBuffer) {
        companion object {
            /** Position, tangent frame, the block's middle and when it is laid. */
            const val STRIDE = 36
        }
    }

    /**
     * What the renderer draws of the walls at a moment. [laid]: each wall being laid, with the seconds of the laying it
     * has reached; [finish]: how much of the house's height wears its finish, the rest still raw, or null when nothing is raw.
     */
    data class Frame(val laid: Map<String, Float>, val finish: Float?, /** The floors being poured (`FloorCast`), by the slab's id. */ val floors: Map<String, FloorCast.Frame> = emptyMap()) {
        companion object { val REST = Frame(emptyMap(), null) }
    }

    companion object {
        /** From the first block to the last one's place in the wall, however many there are. */
        const val DURATION_MS = 2_500L

        /** One block's way (the material's own 0.42 s). */
        private const val FLIGHT_MS = 420L

        /** The plaster going up over the blocks, once the house stands. */
        const val FINISH_MS = 850L

        /** A house of more blocks than this is built of its outer walls alone; the inner ones are set in place whole. */
        const val MOST = 9_000

        /** So two walls that share a corner never fight for the same face. */
        private const val INSET = 0.0015
        private const val LEAST = 0.02

        val NONE = WallBricks(emptyList(), emptyMap())

        fun kept(from: KeptBytes.In): WallBricks = from.run {
            val walls = list {
                val id = text(); val named = text(); val m = DoubleArray(8) { double() }; val exterior = flag()
                val openings = list { val a = double(); val b = double(); val c = double(); WallFrame.Opening(a, b, c, double()) }
                val first = float(); val end = float(); val count = int(); val box = box(); val vertices = int(); val indices = int(); val v = buffer()
                Wall(id, WallFrame(named, m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], exterior, openings), first, end, count, box, vertices, indices, v, buffer())
            }
            WallBricks(walls, list { val id = text(); id to list(::text) }.toMap())
        }

        fun of(scene: ModelScene, plan: StagePlan): WallBricks {
            val laid = scene.objects.mapNotNull { o ->
                val frame = plan.walls[o.id] ?: return@mapNotNull null
                // Only what is laid of blocks from end to end: a frame cast round a gable is not.
                if (!o.hasGeometry || o.parts.none { plan.of(o, it)?.kind == StagePlan.Kind.WALL } || o.parts.any { plan.of(o, it)?.kind == StagePlan.Kind.CAST }) null else o to frame
            }
            if (laid.isEmpty()) return NONE
            val low = laid.minOf { it.second.base }; val high = laid.maxOf { it.second.top }
            val middle = laid.fold(Vec3.ZERO) { s, (o, _) -> s + o.bounds.center } * (1.0 / laid.size)
            var cut = laid.map { (o, f) -> Triple(o, f, blocks(o, f)) }
            if (cut.sumOf { it.third.size } > MOST) cut = cut.filter { it.second.exterior }
            val last = (DURATION_MS - FLIGHT_MS) / 1000.0
            val walls = cut.filter { it.third.isNotEmpty() }.map { (o, f, blocks) ->
                mesh(o.id, f, blocks) { c, n ->
                    // Course by course; within a course round the house, so each wall grows in steps and none waits for another.
                    val rise = (c.y - low) / max(high - low, 0.1)
                    val round = kotlin.math.atan2(c.z - middle.z, c.x - middle.x) / (2 * Math.PI) + 0.5
                    last * (0.87 * rise + 0.11 * round + 0.02 * n).coerceIn(0.0, 1.0)
                }
            }
            val kept = walls.mapTo(HashSet()) { it.id }
            return WallBricks(walls, plan.reveals.entries.filter { it.value in kept }.groupBy({ it.value }, { it.key }))
        }

        /** One block: along from/to, up from/to at either end of it. */
        internal class Block(val from: Double, val to: Double, val y0: Double, val y1: Double, /** Its top at the two ends: a gable's last blocks are cut to the rake. */ val top0: Double, val top1: Double, val row: Int, val number: Int)

        internal fun blocks(wall: SceneObject, f: WallFrame): List<Block> {
            val faces = Faces(wall, f)
            val lintels = lintels(f)
            val out = ArrayList<Block>()
            val height = f.top - f.base
            val rows = kotlin.math.ceil(height / f.course - 1e-6).toInt()
            for (row in 0 until rows) {
                val v0 = row * f.course; val v1 = min((row + 1) * f.course, height)
                // A course is cut where a sill or a lintel runs through it.
                val levels = (listOf(v0, v1) + f.openings.flatMap { listOf(it.sill, it.head) }.filter { it > v0 + LEAST && it < v1 - LEAST }).sorted()
                for ((a, b) in levels.zipWithNext()) {
                    val at = (a + b) / 2
                    var piers = listOf(0.0 to f.length)
                    for (o in f.openings) if (at > o.sill && at < o.head) piers = piers.flatMap { (p, q) -> listOf(p to min(q, o.from), max(p, o.to) to q).filter { it.second - it.first > LEAST } }
                    for ((p, q) in piers) {
                        val halves = max(1.0, floor((q - p) / (WallFrame.BLOCK * 0.5) + 0.5))
                        val pitch = (q - p) / halves
                        val odd = Math.floorMod(row + f.parity, 2)
                        var n = 0
                        while (true) {
                            // The bond of the material: a block is two halves, every other course begins with one.
                            val from = max(p, p + pitch * (2 * n - odd)); val to = min(q, p + pitch * (2 * n + 2 - odd))
                            if (from >= q - 1e-6) break
                            for (r in aroundLintels(lintels, from, to, a, b)) faces.cut(r[0], r[1], r[2], r[3], row, n)?.let(out::add)
                            n++
                        }
                    }
                }
            }
            for (l in lintels) faces.cut(l[0], l[1], l[2], l[3], (l[2] / f.course).toInt(), 0)?.let(out::add)
            return out
        }

        /**
         * 1433: over an opening lies one lintel, borne by the wall on both sides, where the `masonry` material draws it: along
         * from, to and height from, to. None where another opening begins straight above; two never lie in one another.
         */
        internal fun lintels(f: WallFrame): List<DoubleArray> {
            val out = ArrayList<DoubleArray>()
            for (o in f.openings.sortedBy { it.from }) {
                if (o.sill + o.head < 0.05) continue
                var u0 = max(0.0, o.from - BEARING); var u1 = min(f.length, o.to + BEARING)
                val v0 = o.head; val v1 = o.head + f.course * LINTEL
                val level = f.openings.filter { it !== o && it.head > v0 + LEAST && it.sill < v1 - LEAST }
                if (level.any { it.from < o.to - LEAST && it.to > o.from + LEAST }) continue
                for (q in level) if (q.to <= o.from + LEAST) u0 = max(u0, q.to) else u1 = min(u1, q.from)
                for (q in out) if (q[2] < v1 && q[3] > v0 && q[1] > u0) u0 = q[1]
                if (u1 - u0 > LEAST) out += doubleArrayOf(u0, u1, v0, v1)
            }
            return out
        }
        private const val BEARING = 0.19
        private const val LINTEL = 0.96

        /** What is left of a block (along from, to; height from, to) where [lintels] lie: beside them, under them and over them. */
        private fun aroundLintels(lintels: List<DoubleArray>, from: Double, to: Double, y0: Double, y1: Double): List<DoubleArray> {
            var left = listOf(doubleArrayOf(from, to, y0, y1))
            for ((u0, u1, v0, v1) in lintels) left = left.flatMap { r ->
                if (r[1] <= u0 || r[0] >= u1 || r[3] <= v0 || r[2] >= v1) listOf(r)
                else listOf(
                    doubleArrayOf(r[0], u0, r[2], r[3]), doubleArrayOf(u1, r[1], r[2], r[3]),
                    doubleArrayOf(max(r[0], u0), min(r[1], u1), r[2], v0), doubleArrayOf(max(r[0], u0), min(r[1], u1), v1, r[3]),
                )
            }
            return left.filter { it[1] - it[0] > LEAST && it[3] - it[2] > LEAST }
        }

        /** How high and how low the wall's own faces reach along it: a wall under a rake, a dormer's cheek on a slope. */
        private class Faces(wall: SceneObject, f: WallFrame) {
            private val step = 0.05
            private val n = max(2, (f.length / step).roundToInt() + 1)
            private val gap = f.length / (n - 1)
            private val high = DoubleArray(n) { Double.NEGATIVE_INFINITY }
            private val low = DoubleArray(n) { Double.POSITIVE_INFINITY }

            init {
                val p = wall.positions
                for (part in wall.parts) for (v in part.first until part.first + part.count - 2 step 3) {
                    val u = DoubleArray(3) { f.along(p[(v + it) * 3].toDouble(), p[(v + it) * 3 + 2].toDouble()) }
                    val y = DoubleArray(3) { p[(v + it) * 3 + 1] - f.base }
                    for (e in 0..2) {
                        val a = e; val b = (e + 1) % 3
                        val from = min(u[a], u[b]); val to = max(u[a], u[b])
                        for (i in max(0, floor(from / gap).toInt())..min(n - 1, kotlin.math.ceil(to / gap).toInt())) {
                            // A hair in from the wall's ends, whose own edges stand upright.
                            val x = (i * gap).coerceIn(1e-4, f.length - 1e-4)
                            if (x < from - 1e-4 || x > to + 1e-4) continue
                            val h = if (to - from < 1e-6) null else y[a] + (y[b] - y[a]) * ((x - u[a]) / (u[b] - u[a])).coerceIn(0.0, 1.0)
                            for (z in if (h != null) doubleArrayOf(h) else doubleArrayOf(y[a], y[b])) { high[i] = max(high[i], z); low[i] = min(low[i], z) }
                        }
                    }
                }
            }

            private fun at(of: DoubleArray, u: Double): Double {
                val x = (u / gap).coerceIn(0.0, n - 1.0); val i = min(x.toInt(), n - 2)
                return of[i] + (of[i + 1] - of[i]) * (x - i)
            }

            fun cut(from: Double, to: Double, y0: Double, y1: Double, row: Int, number: Int): Block? {
                val a = min(y1, at(high, from)); val b = min(y1, at(high, to))
                val foot = max(y0, min(at(low, from), at(low, to)))
                if (!a.isFinite() || !b.isFinite() || max(a, b) - foot < LEAST) return null
                return Block(from, to, foot, y1, max(a, foot + 0.002), max(b, foot + 0.002), row, number)
            }
        }

        private fun mesh(id: String, f: WallFrame, blocks: List<Block>, whenLaid: (Vec3, Double) -> Double): Wall {
            // Two ends, two sides and the top; its underside is never seen.
            val vertices = ByteBuffer.allocateDirect(blocks.size * 20 * Wall.STRIDE).order(ByteOrder.nativeOrder())
            val indices = ByteBuffer.allocateDirect(blocks.size * 30 * 4).order(ByteOrder.nativeOrder())
            val half = f.thickness / 2 - INSET * (1 + f.parity)
            val along = Vec3(f.dirX, 0.0, f.dirZ); val aside = Vec3(-f.dirZ, 0.0, f.dirX)
            val frames = listOf(along * -1.0, along, aside * -1.0, aside).map { TangentFrames.fromNormal(it) }
            var box = Bounds.EMPTY
            var base = 0
            var first = Float.MAX_VALUE; var end = 0f
            for (b in blocks) {
                fun at(u: Double, v: Double, y: Double) = Vec3(f.originX + f.dirX * u - f.dirZ * v, f.base + y, f.originZ + f.dirZ * u + f.dirX * v)
                val c = at((b.from + b.to) / 2, 0.0, (b.y0 + (b.top0 + b.top1) / 2) / 2)
                val number = Pieces.numberOf(c.x, c.y, c.z).toDouble()
                val laid = whenLaid(c, number).toFloat()
                first = min(first, laid); end = max(end, laid + FLIGHT_MS / 1000f)
                val p = arrayOf(at(b.from, -half, b.y0), at(b.to, -half, b.y0), at(b.to, half, b.y0), at(b.from, half, b.y0),
                    at(b.from, -half, b.top0), at(b.to, -half, b.top1), at(b.to, half, b.top1), at(b.from, half, b.top0))
                for (q in p) box = box.union(Bounds.around(q))
                val rake = TangentFrames.fromNormal((Vec3.UP * (b.to - b.from) - along * (b.top1 - b.top0)).normalized())
                fun face(i0: Int, i1: Int, i2: Int, i3: Int, q: FloatArray) {
                    for (i in intArrayOf(i0, i1, i2, i3)) {
                        vertices.putFloat(p[i].x.toFloat()).putFloat(p[i].y.toFloat()).putFloat(p[i].z.toFloat())
                        for (k in 0..3) vertices.putShort((q[k] * 32767f).toInt().toShort())
                        vertices.putFloat(c.x.toFloat()).putFloat(c.y.toFloat()).putFloat(c.z.toFloat()).putFloat(laid)
                    }
                    for (i in intArrayOf(0, 1, 2, 0, 2, 3)) indices.putInt(base + i)
                    base += 4
                }
                face(0, 3, 7, 4, frames[0]); face(1, 5, 6, 2, frames[1])
                face(0, 4, 5, 1, frames[2]); face(3, 2, 6, 7, frames[3])
                face(4, 7, 6, 5, rake)
            }
            vertices.rewind(); indices.rewind()
            // The blocks come down from above and a little from the side.
            val drawn = Bounds(box.min - Vec3(0.8, 0.2, 0.8), box.max + Vec3(0.8, 1.6, 0.8))
            return Wall(id, f, first, end, blocks.size, drawn, base, blocks.size * 30, vertices, indices)
        }
    }
}
