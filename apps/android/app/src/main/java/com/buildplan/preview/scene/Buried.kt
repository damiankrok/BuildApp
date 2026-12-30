package com.buildplan.preview.scene

import com.buildplan.preview.math.Vec3
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Faces of a house that stand against another of its solids: the end of a wall where the next one begins, the top of a
 * wall under the storey above or under the roof. They are there because a storey can be taken away and a wall chosen by
 * itself, but where they come out at the surface they share an edge with what is seen, and one sample in four of a pixel
 * on that edge was theirs: the thin dashed lines between two walls that are one plane (OWNER, 1435).
 *
 * The same is true of a face that lies inside another solid: the wall under a coat of paint that is a thin plate of its
 * own, the end of a balcony that runs into the band beside it.
 *
 * A face only partly covered is cut along the edge of what covers it, so the covered piece is marked and what can be seen
 * is not. The surface stays the same surface; only its triangles are more. A marked piece is drawn from a little further
 * away (`technical.mat`): whatever stands before it always covers it, and nothing moves on the screen.
 *
 * The mark is the sign of the tangent frame: a quaternion and its negative are the same turn.
 */
internal object Buried {
    /** What is cut and marked. The roof covers, but of its own faces only the upright ones are: its covering is laid from the others. */
    private val SOLID = setOf(
        GeometryPart.WALL, GeometryPart.SURFACE_REGION, GeometryPart.WALL_PANEL, GeometryPart.SLAB, GeometryPart.CHIMNEY,
        GeometryPart.LINEAR_SOLID, GeometryPart.ROOF_TRIM, GeometryPart.BALCONY,
    )

    /** One solid ends and the next begins within this much, metres; [LAP_M] is how far they may stand in one another. */
    private const val AGAINST_M = 0.003
    private const val LAP_M = 0.0004

    /** One solid is looked for this deep inside another; deeper ones change nothing that was seen. */
    private const val DEEP_M = 0.1

    /** A piece smaller than this (m², as seen along its axis) is not worth a triangle. */
    private const val LEAST_AREA = 1e-6
    private const val ON_LINE_M = 1e-5

    /** A face whose normal rises less than this stands upright. */
    private const val UPRIGHT = 0.1

    /** Corners of a convex polygon, x and y by turns. */
    private class Shape(val xy: DoubleArray) {
        val size get() = xy.size / 2
        val area: Double get() {
            var a = 0.0
            for (i in 0 until size) { val j = (i + 1) % size; a += xy[i * 2] * xy[j * 2 + 1] - xy[j * 2] * xy[i * 2 + 1] }
            return a / 2
        }
        val x0 = lowest(0); val x1 = highest(0); val y0 = lowest(1); val y1 = highest(1)
        private fun lowest(k: Int): Double { var m = Double.MAX_VALUE; for (i in k until xy.size step 2) m = min(m, xy[i]); return m }
        private fun highest(k: Int): Double { var m = -Double.MAX_VALUE; for (i in k until xy.size step 2) m = max(m, xy[i]); return m }
        /** What the two have in common; both go round to the left. */
        fun with(o: Shape): Shape? {
            var left: Shape = this
            for (i in 0 until o.size) { val j = (i + 1) % o.size; left = left.beside(o.xy[i * 2], o.xy[i * 2 + 1], o.xy[j * 2], o.xy[j * 2 + 1], 1) ?: return null }
            return left
        }

        fun meets(o: Shape) = o.x0 < x1 && o.x1 > x0 && o.y0 < y1 && o.y1 > y0

        /** What of it lies to the [side] (1 left, -1 right) of the line from a to b; null when that is nothing. */
        fun beside(ax: Double, ay: Double, bx: Double, by: Double, side: Int): Shape? {
            val length = hypot(bx - ax, by - ay)
            val d = DoubleArray(size) { side * ((bx - ax) * (xy[it * 2 + 1] - ay) - (by - ay) * (xy[it * 2] - ax)) / length }
            if (d.all { it >= -ON_LINE_M }) return this
            val out = ArrayList<Double>(xy.size + 2)
            for (i in 0 until size) {
                val j = (i + 1) % size
                if (d[i] >= -ON_LINE_M) { out.add(xy[i * 2]); out.add(xy[i * 2 + 1]) }
                if (d[i] > ON_LINE_M && d[j] < -ON_LINE_M || d[i] < -ON_LINE_M && d[j] > ON_LINE_M) {
                    val t = d[i] / (d[i] - d[j])
                    out.add(xy[i * 2] + t * (xy[j * 2] - xy[i * 2])); out.add(xy[i * 2 + 1] + t * (xy[j * 2 + 1] - xy[i * 2 + 1]))
                }
            }
            return if (out.size < 6) null else Shape(out.toDoubleArray()).takeIf { it.area > LEAST_AREA }
        }
    }

    private class Face(val of: Int, val at: Int, val out: Boolean, val offset: Double, val shape: Shape, val turned: Boolean) {
        /** The pieces that are seen and those that are not; null when it is all the one ([covered]) or the other. */
        var seen: List<Shape>? = null
        var hidden: List<Shape>? = null
        var covered = false

        /** How far [g] lies before this face; less than nothing is behind it. */
        fun to(g: Face): Double = if (out) g.offset - offset else offset - g.offset
    }

    /** The faces that look one way or straight back, from the one end of the house to the other. */
    private class Way {
        val all = ArrayList<Face>()
        val byThing = HashMap<Int, ArrayList<Face>>()

        fun add(f: Face) { all.add(f); byThing.getOrPut(f.of) { ArrayList() }.add(f) }

        /** Those between [from] and [to] metres before [f]. */
        inline fun near(f: Face, from: Double, to: Double, what: (Face) -> Unit) {
            val low = if (f.out) f.offset + from else f.offset - to
            val high = if (f.out) f.offset + to else f.offset - from
            var at = all.binarySearch { it.offset.compareTo(low) }.let { if (it < 0) -it - 1 else it }
            while (at > 0 && all[at - 1].offset >= low) at--
            while (at < all.size && all[at].offset <= high) what(all[at++])
        }
    }

    /** The same objects, their covered faces marked and the partly covered ones cut. */
    fun settle(objects: List<SceneObject>): List<SceneObject> {
        val ways = HashMap<Long, Way>()
        val faces = ArrayList<Pair<Face, Way>>()
        for ((i, o) in objects.withIndex()) for (p in o.parts) {
            val solid = p.part in SOLID
            if (!solid && p.part != GeometryPart.ROOF || p.motion != null) continue
            for (t in p.first / 3 until (p.first + p.count) / 3) {
                val (key, f) = faceOf(i, o, t) ?: continue
                val way = ways.getOrPut(key) { Way() }
                way.add(f)
                if (solid || abs(ModelFrame.triangleNormal(o.positions, t).y) < UPRIGHT) faces.add(f to way)
            }
        }
        for (way in ways.values) way.all.sortBy { it.offset }
        val changed = HashMap<Int, HashMap<Int, Face>>()
        for ((f, way) in faces) {
            lookBack(f, way)
            if (f.covered || f.seen != null) changed.getOrPut(f.of) { HashMap() }[f.at] = f
        }
        return objects.mapIndexed { i, o -> changed[i]?.let { remade(o, it) } ?: o }
    }

    /** The way a triangle looks, the same for straight back, and the triangle as it is seen from there. */
    private fun faceOf(of: Int, o: SceneObject, t: Int): Pair<Long, Face>? {
        val n = ModelFrame.triangleNormal(o.positions, t)
        val (a, b) = axes(n)
        val lead = if (a == 0 && b == 2) n.y else if (a == 1) n.x else n.z
        val out = lead > 0
        val s = if (out) 1.0 else -1.0
        val p = o.positions; val i = t * 9
        val offset = s * (n.x * p[i] + n.y * p[i + 1] + n.z * p[i + 2])
        val flat = Shape(DoubleArray(6) { p[i + it / 2 * 3 + if (it % 2 == 0) a else b].toDouble() })
        val turned = flat.area < 0
        val shape = if (turned) Shape(DoubleArray(6) { flat.xy[(if (it < 2) 0 else if (it < 4) 4 else 2) + it % 2] }) else flat
        if (shape.area < LEAST_AREA) return null
        return key((s * n.x * 200).roundToInt(), (s * n.y * 200).roundToInt(), (s * n.z * 200).roundToInt()) to
            Face(of, t, out, offset, shape, turned)
    }

    /** The two axes a face is seen best along. */
    private fun axes(n: Vec3): Pair<Int, Int> {
        val x = abs(n.x); val y = abs(n.y); val z = abs(n.z)
        return if (y >= x && y >= z) 0 to 2 else if (x >= z) 1 to 2 else 0 to 1
    }

    private fun key(x: Int, y: Int, z: Int): Long = ((x + 256).toLong() shl 20) or ((y + 256).toLong() shl 10) or (z + 256).toLong()

    /** The [covers] of [f] by solids it lies inside of: from the face behind it that looks back to the one before it that does not. */
    private fun inside(f: Face, way: Way, covers: MutableList<Shape>) {
        val behind = ArrayList<Face>()
        way.near(f, -DEEP_M, -LAP_M) { if (it.of != f.of && it.shape.meets(f.shape)) behind.add(it) }
        for (g in behind) {
            if (g.out == f.out) continue
            // The same solid ends again before it comes to this face.
            if (behind.any { it.of == g.of && it.out == f.out && g.to(it) < -ON_LINE_M * 10 && it.shape.meets(g.shape) }) continue
            for (h in way.byThing[g.of].orEmpty())
                if (h.out == f.out && f.to(h) > LAP_M && h.shape.meets(f.shape) && h.shape.meets(g.shape)) g.shape.with(h.shape)?.let { covers.add(it) }
        }
    }

    /** Take from [f] what the faces looking back at it cover. */
    private fun lookBack(f: Face, way: Way) {
        val near = ArrayList<Shape>()
        // Outwards from this face, or it is the other side of the same thin board.
        way.near(f, -LAP_M, AGAINST_M) { if (it.out != f.out && it.shape.meets(f.shape)) near.add(it.shape) }
        inside(f, way, near)
        if (near.isEmpty()) return
        near.sortByDescending { it.area }
        var seen = listOf(f.shape)
        val hidden = ArrayList<Shape>()
        for (g in near) {
            val c = g.xy
            val left = ArrayList<Shape>(seen.size + 2)
            for (s in seen) {
                var inside: Shape? = s
                val outside = ArrayList<Shape>(3)
                for (i in 0 until g.size) {
                    val j = (i + 1) % g.size
                    val from = inside ?: break
                    from.beside(c[i * 2], c[i * 2 + 1], c[j * 2], c[j * 2 + 1], -1)?.takeIf { it !== from || !within(from, c, i, j) }?.let { outside.add(it) }
                    inside = from.beside(c[i * 2], c[i * 2 + 1], c[j * 2], c[j * 2 + 1], 1)
                }
                if (inside == null) left.add(s) else { left.addAll(outside); hidden.add(inside) }
            }
            seen = left
            if (seen.isEmpty()) break
        }
        if (hidden.isEmpty()) return
        if (seen.isEmpty()) f.covered = true else { f.seen = seen; f.hidden = hidden }
    }

    /** Whether all of [s] lies on the line itself: neither side of it. */
    private fun within(s: Shape, c: DoubleArray, i: Int, j: Int): Boolean = s.beside(c[i * 2], c[i * 2 + 1], c[j * 2], c[j * 2 + 1], 1) === s

    /** [o] with its [faces] marked or cut. */
    private fun remade(o: SceneObject, faces: Map<Int, Face>): SceneObject {
        fun pieces(t: Int): Int = faces[t]?.let { f -> f.seen?.let { s -> (s + f.hidden!!).sumOf { it.size - 2 } } } ?: 1
        val total = (0 until o.vertexCount / 3).sumOf { pieces(it) }
        val positions = FloatArray(total * 9)
        val tangents = FloatArray(total * 12)
        val starts = IntArray(o.vertexCount / 3 + 1)
        var at = 0
        fun put(corners: FloatArray, t: Int, hidden: Boolean) {
            corners.copyInto(positions, at * 9)
            for (v in 0..2) for (k in 0..3) tangents[at * 12 + v * 4 + k] = o.tangents[t * 12 + v * 4 + k]
            if (hidden) hide(tangents, at)
            at++
        }
        for (t in 0 until o.vertexCount / 3) {
            starts[t] = at
            val whole = o.positions.copyOfRange(t * 9, t * 9 + 9)
            val f = faces[t]
            val seen = f?.seen
            if (f == null || seen == null) { put(whole, t, f != null); continue }
            for ((k, shapes) in listOf(seen, f.hidden!!).withIndex()) for (s in shapes) for (i in 1 until s.size - 1)
                put(onFace(whole, f, s, intArrayOf(0, if (f.turned) i + 1 else i, if (f.turned) i else i + 1)), t, k == 1)
        }
        starts[o.vertexCount / 3] = at
        fun moved(p: ScenePart): ScenePart { val a = starts[p.first / 3]; return p.over(a * 3, (starts[(p.first + p.count) / 3] - a) * 3) }
        return SceneObject(
            id = o.id, kind = o.kind, levelId = o.levelId, positions = positions, tangents = tangents, parts = o.parts.map { moved(it) },
            bounds = o.bounds, triangleCount = total, metadata = o.metadata, moduleParts = o.moduleParts.map { moved(it) },
        )
    }

    /** Three corners of [s] back in space, on the triangle [whole] that [f] was; a corner it had stays that corner exactly. */
    private fun onFace(whole: FloatArray, f: Face, s: Shape, corners: IntArray): FloatArray {
        val c = f.shape.xy
        val order = if (f.turned) intArrayOf(0, 2, 1) else intArrayOf(0, 1, 2)
        val ux = c[2] - c[0]; val uy = c[3] - c[1]; val vx = c[4] - c[0]; val vy = c[5] - c[1]
        val det = ux * vy - uy * vx
        val out = FloatArray(9)
        for ((n, corner) in corners.withIndex()) {
            val x = s.xy[corner * 2]; val y = s.xy[corner * 2 + 1]
            val same = (0..2).firstOrNull { abs(c[it * 2] - x) < ON_LINE_M && abs(c[it * 2 + 1] - y) < ON_LINE_M }
            val l = ((x - c[0]) * vy - (y - c[1]) * vx) / det
            val m = (ux * (y - c[1]) - uy * (x - c[0])) / det
            for (k in 0..2) {
                fun p(i: Int) = whole[order[i] * 3 + k].toDouble()
                out[n * 3 + k] = (if (same != null) p(same) else p(0) + l * (p(1) - p(0)) + m * (p(2) - p(0))).toFloat()
            }
        }
        return out
    }

    /** Marks triangle [t] of a mesh whose tangent frames are [q]. */
    fun hide(q: FloatArray, t: Int) {
        for (v in t * 3 until t * 3 + 3) {
            for (k in 0..2) q[v * 4 + k] = -q[v * 4 + k]
            q[v * 4 + 3] = -max(q[v * 4 + 3], LEAST_W)
        }
    }

    /** Half a turn has no w of its own; this much of one is no turn anybody sees. */
    private const val LEAST_W = 1e-4f

    /** Whether triangle [t] of [o] is marked. */
    fun isMarked(o: SceneObject, t: Int): Boolean = o.tangents[t * 12 + 3] < 0
}
