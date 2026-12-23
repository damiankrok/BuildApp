package com.buildplan.preview.photos

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** What stands on the far side of a wall's face. */
enum class PhotoSide { ROOM, OUTSIDE, UNNAMED }

/** An opening as it is seen on a face: metres from the face's left end and from its floor. */
data class FaceOpening(val objectId: String, val kind: String, val left: Double, val bottom: Double, val width: Double, val height: Double) {
    val right: Double get() = left + width
    val top: Double get() = bottom + height
}

/**
 * One side of a wall as someone standing before it sees it: from the corner on their left to the corner on their right,
 * from the floor up. In a room that is the room's own stretch of the wall, not the whole wall behind three rooms —
 * "42 cm from the left corner" is said about a corner one can put a tape measure to.
 *
 * All of it is read off the scene as it stands now, so a wall that was made longer is longer here too.
 */
class WallFace(
    val wallId: String,
    val side: PhotoSide,
    val roomId: String?,
    /** On the face, at the floor, at the left end. */
    val origin: Vec3,
    /** To the right, and out of the wall towards the viewer; both level. */
    val along: Vec3,
    val normal: Vec3,
    val width: Double,
    /** Up to the ceiling; null where the wall ends under a slope and no one height is true. */
    val height: Double?,
    /** How high the wall itself reaches over this stretch, at its highest. */
    val reach: Double,
    val openings: List<FaceOpening>,
) {
    /** Degrees round the vertical, as the camera counts them: where to stand to look at this face. */
    val facingDeg: Double get() = Math.toDegrees(atan2(normal.x, normal.z)).mod(360.0)

    /** [lift]: how far before the wall, metres. */
    fun point(p: Spot, lift: Double = 0.0): Vec3 = origin + along * p.x + Vec3.UP * p.y + normal * lift

    val bounds: Bounds get() {
        val h = height ?: min(reach, 2.7)
        return listOf(Spot(0.0, 0.0), Spot(width, 0.0), Spot(width, h), Spot(0.0, h)).map { Bounds.around(point(it)) }.reduce(Bounds::union)
    }

    companion object {
        val KINDS = setOf("wall", "wallPanel")

        /** The room's outline runs along the wall no farther from it than this, metres. */
        private const val NEAR = 0.32
        private const val WELD = 0.01

        /** A room's corner may stand this far beyond the wall's own end: the outlines were measured apart, metres. */
        private const val SLACK = 0.08

        /** Less wall than this between two corners is a nib nobody photographs. */
        private const val LEAST = 0.3
        private const val HOST = "hosting wall"

        /** The faces of [wall], the rooms' first; empty for anything that has no upright faces. */
        fun of(wall: SceneObject, scene: ModelScene): List<WallFace> {
            if (wall.kind !in KINDS) return emptyList()
            val mesh = Mesh.of(wall) ?: return emptyList()
            return listOf(mesh.normal, mesh.normal * -1.0).flatMap { side(wall, scene, mesh, it) }.sortedBy { it.side.ordinal }
        }

        /** The face a photo was taken of: the same room's if it still touches the wall, else the one turned the same way. */
        fun match(faces: List<WallFace>, side: PhotoSide?, roomId: String?, facingDeg: Double?): WallFace? {
            fun turn(f: WallFace) = if (facingDeg == null) 0.0 else abs((f.facingDeg - facingDeg + 540).mod(360.0) - 180)
            if (roomId != null) faces.filter { it.roomId == roomId }.minByOrNull(::turn)?.let { return it }
            if (side == null && facingDeg == null) return null
            return faces.filter { (roomId == null || it.roomId == null) && (side == null || it.side == side) && turn(it) < 60 }.minByOrNull(::turn)
                ?: faces.filter { facingDeg != null && it.roomId == null && turn(it) < 60 }.minByOrNull(::turn)
        }

        private fun side(wall: SceneObject, scene: ModelScene, mesh: Mesh, n: Vec3): List<WallFace> {
            val along = Vec3(n.z, 0.0, 0.0 - n.x)
            val plane = mesh.plane(n)
            val (from, to) = mesh.span(along)
            val floor = mesh.low
            fun face(kind: PhotoSide, room: String?, a: Double, b: Double, y: Double, ceiling: Double?): WallFace? {
                val width = b - a
                if (width < LEAST) return null
                val origin = along * a + n * plane + Vec3.UP * y
                val tops = mesh.tops(along, max(a, from), min(b, to))
                val high = (tops.maxOrNull() ?: mesh.high) - y
                val level = tops.isNotEmpty() && tops.max() - tops.min() < 0.05
                val height = listOfNotNull(if (level) high else null, ceiling?.minus(y)?.takeIf { it > 1.5 && it <= (tops.minOrNull() ?: mesh.high) - y + 0.4 }).minOrNull()
                return WallFace(wall.id, kind, room, origin, along, n, width, height?.takeIf { it > 0.2 }, max(high, 0.2), openings(wall, scene, origin, along, n, width))
            }

            val rooms = scene.objects.filter { it.kind == "room" && it.hasGeometry && it.bounds.min.y < mesh.high - 0.3 && it.bounds.max.y > floor - 0.5 }
            val taken = ArrayList<Pair<Double, Double>>()
            val faces = ArrayList<WallFace>()
            for (room in rooms) {
                val stretch = beside(room, n, along, plane, from, to) ?: continue
                taken += stretch
                // The rooms' floors lie a centimetre or two over the storey's own level: that level is the floor.
                val y = scene.levels.firstOrNull { it.id == room.levelId }?.elevation?.takeIf { abs(it - room.bounds.min.y) < 0.3 } ?: room.bounds.min.y
                val middle = (stretch.first + stretch.second) / 2
                val at = along * middle + n * (plane + 0.3)
                face(PhotoSide.ROOM, room.id, stretch.first, stretch.second, max(y, floor), ceiling(scene, at, max(y, floor)))?.let { faces += it }
            }
            // What no room lies along: the garden's side of an outer wall, or a room the model has no floor for.
            val gap = gaps(taken, from, to).maxByOrNull { it.second - it.first }?.takeIf { taken.isEmpty() || it.second - it.first > 0.9 }
            if (gap != null) {
                val outer = wall.metadata?.facts.orEmpty().none { it.value == "Interior" } && outside(rooms, n, along, plane, gap.first, gap.second)
                val (a, b) = if (outer) corners(wall, scene, n, along, plane, gap.first, gap.second) else gap
                if (outer || taken.isEmpty()) face(if (outer) PhotoSide.OUTSIDE else PhotoSide.UNNAMED, null, a, b, floor, null)?.let { faces += it }
            }
            return faces
        }

        private fun gaps(taken: List<Pair<Double, Double>>, from: Double, to: Double): List<Pair<Double, Double>> {
            val free = ArrayList<Pair<Double, Double>>()
            var at = from
            for (t in taken.sortedBy { it.first }) {
                if (t.first > at) free += at to t.first
                at = max(at, t.second)
            }
            if (at < to) free += at to to
            return free
        }

        /** The longest unbroken run of [room]'s outline along the face: where it starts and ends, along the wall. */
        private fun beside(room: SceneObject, n: Vec3, along: Vec3, plane: Double, from: Double, to: Double): Pair<Double, Double>? {
            val runs = ArrayList<Pair<Double, Double>>()
            for ((p, q) in Outline.of(room)) {
                val off = ((p + q) * 0.5 dot n) - plane
                if (off < 0.0 - NEAR / 2 || off > NEAR || abs((q - p) dot n) > 0.05 * (q - p).length) continue
                // The room lies on the viewer's side of its own edge.
                val a = p dot along; val b = q dot along
                val lo = max(min(a, b), from - SLACK); val hi = min(max(a, b), to + SLACK)
                if (hi - lo > 0.05) runs += lo to hi
            }
            if (runs.isEmpty() || (room.bounds.center dot n) < plane) return null
            runs.sortBy { it.first }
            val joined = ArrayList<Pair<Double, Double>>()
            for (r in runs) {
                val last = joined.lastOrNull()
                if (last != null && r.first <= last.second + 0.06) joined[joined.size - 1] = last.first to max(last.second, r.second) else joined += r
            }
            return joined.maxBy { it.second - it.first }
        }

        /** No room for a good step before the wall: that is the garden. */
        private fun outside(rooms: List<SceneObject>, n: Vec3, along: Vec3, plane: Double, from: Double, to: Double): Boolean {
            var open = 0
            for (i in 1..5) {
                val at = along * (from + (to - from) * i / 6)
                if ((1..12).none { s -> rooms.any { Outline.contains(it, at + n * (plane + s * 0.5)) } }) open++
            }
            return open >= 3
        }

        /** Seen from the garden a front runs to the house's corner, over the end of the wall round it. */
        private fun corners(wall: SceneObject, scene: ModelScene, n: Vec3, along: Vec3, plane: Double, from: Double, to: Double): Pair<Double, Double> {
            var a = from; var b = to
            for (o in scene.objects) {
                if (o.kind != "wall" || o.id == wall.id || !o.hasGeometry) continue
                if (o.bounds.max.y < wall.bounds.min.y + 0.5 || o.bounds.min.y > wall.bounds.max.y - 0.5) continue
                val c = o.bounds.corners()
                val ends = c.map { it dot along }; val lo = ends.min(); val hi = ends.max()
                if (hi - lo > 0.8 || abs(c.maxOf { it dot n } - plane) > 0.03) continue
                if (abs(hi - from) < 0.03) a = min(a, lo)
                if (abs(lo - to) < 0.03) b = max(b, hi)
            }
            return a to b
        }

        /** The underside of what lies over [at], when there is a slab there. */
        private fun ceiling(scene: ModelScene, at: Vec3, floor: Double): Double? = scene.objects
            .filter { it.kind == "slab" && it.hasGeometry && it.bounds.min.y > floor + 1.5 && it.bounds.min.y < floor + 6 && at.x in it.bounds.min.x..it.bounds.max.x && at.z in it.bounds.min.z..it.bounds.max.z }
            .minOfOrNull { it.bounds.min.y }

        private fun openings(wall: SceneObject, scene: ModelScene, origin: Vec3, along: Vec3, n: Vec3, width: Double): List<FaceOpening> {
            val found = ArrayList<FaceOpening>()
            for (hole in scene.objects) {
                if (hole.kind != "opening" || hole.metadata?.relations.orEmpty().none { it.role == HOST && it.targetId == wall.id }) continue
                val filling = scene.objects.firstOrNull { o -> o.kind in JOINERY && o.metadata?.relations.orEmpty().any { it.targetId == hole.id && it.role.startsWith("fills ") } }
                // The hole itself is seen by its reveals; without them, by what stands in it.
                val box = (if (hole.hasGeometry) hole else filling)?.takeIf { it.hasGeometry }?.bounds ?: continue
                val c = box.corners().map { it - origin }
                val left = c.minOf { it dot along }; val right = c.maxOf { it dot along }
                if (right < 0.05 || left > width - 0.05 || right - left < 0.1) continue
                found += FaceOpening((filling ?: hole).id, (filling ?: hole).kind, left, c.minOf { it.y }, right - left, box.size.y)
            }
            return found.sortedBy { it.left }
        }

        private val JOINERY = setOf("window", "door")
    }

    /** The wall's own upright faces. */
    private class Mesh(private val points: List<Vec3>, val normal: Vec3) {
        val low = points.minOf { it.y }
        val high = points.maxOf { it.y }

        fun plane(n: Vec3) = points.maxOf { it dot n }
        fun span(along: Vec3) = points.minOf { it dot along } to points.maxOf { it dot along }

        /** The wall's height at a few places between [a] and [b]. */
        fun tops(along: Vec3, a: Double, b: Double): List<Double> = if (b - a < 0.05) emptyList() else (0..TOPS).mapNotNull { i ->
            val u = a + 0.02 + (b - a - 0.04) * i / TOPS
            var top = Double.NEGATIVE_INFINITY
            for (t in 0 until points.size / 3) for (k in 0..2) {
                val p = points[t * 3 + k]; val q = points[t * 3 + (k + 1) % 3]
                val x0 = p dot along; val x1 = q dot along
                if (u < min(x0, x1) || u > max(x0, x1) || abs(x1 - x0) < 1e-9) continue
                top = max(top, p.y + (q.y - p.y) * (u - x0) / (x1 - x0))
            }
            top.takeIf { it.isFinite() }
        }

        companion object {
            private const val TOPS = 12

            fun of(o: SceneObject): Mesh? {
                val parts = o.parts.filter { it.part == GeometryPart.WALL || it.part == GeometryPart.WALL_PANEL }.ifEmpty { o.parts }
                val p = o.positions
                val points = ArrayList<Vec3>()
                val found = ArrayList<Pair<Vec3, DoubleArray>>()
                for (part in parts) for (t in part.first until part.first + part.count - 2 step 3) {
                    val c = List(3) { Vec3(p[(t + it) * 3].toDouble(), p[(t + it) * 3 + 1].toDouble(), p[(t + it) * 3 + 2].toDouble()) }
                    points += c
                    val cross = (c[1] - c[0]) cross (c[2] - c[0])
                    val flat = hypot(cross.x, cross.z)
                    if (flat < 1e-9 || abs(cross.y) > 0.05 * cross.length) continue
                    val m = Vec3(cross.x / flat, 0.0, cross.z / flat)
                    val same = found.firstOrNull { abs(it.first dot m) > 0.999 }
                    if (same != null) same.second[0] += flat else found += m to doubleArrayOf(flat)
                }
                val n = found.maxByOrNull { it.second[0] }?.first ?: return null
                return Mesh(points, n)
            }
        }
    }

    /** A room's floor: its edge, and what lies inside. */
    private object Outline {
        fun of(room: SceneObject): List<Pair<Vec3, Vec3>> {
            val count = HashMap<Pair<Long, Long>, Int>()
            val first = HashMap<Pair<Long, Long>, Pair<Vec3, Vec3>>()
            // Seen from above only: a thick floor has sides and an underside too.
            triangles(room) { t ->
                for (k in 0..2) {
                    val a = t[k]; val b = t[(k + 1) % 3]
                    val i = key(a); val j = key(b)
                    if (i == j) continue
                    val e = if (i < j) i to j else j to i
                    count[e] = (count[e] ?: 0) + 1
                    first.putIfAbsent(e, a to b)
                }
            }
            return count.filterValues { it == 1 }.keys.map { first.getValue(it) }
        }

        fun contains(room: SceneObject, p: Vec3): Boolean {
            if (p.x !in room.bounds.min.x..room.bounds.max.x || p.z !in room.bounds.min.z..room.bounds.max.z) return false
            var inside = false
            triangles(room) { t ->
                val s = List(3) { k -> val a = t[k]; val b = t[(k + 1) % 3]; (b.x - a.x) * (p.z - a.z) - (b.z - a.z) * (p.x - a.x) }
                if (s.all { it >= -1e-9 } || s.all { it <= 1e-9 }) inside = true
            }
            return inside
        }

        private fun key(p: Vec3): Long = (Math.round(p.x / WELD) shl 32) xor (Math.round(p.z / WELD) and 0xffffffffL)

        private inline fun triangles(room: SceneObject, use: (List<Vec3>) -> Unit) {
            val p = room.positions
            for (part in room.parts) for (t in part.first until part.first + part.count - 2 step 3) {
                val c = List(3) { Vec3(p[(t + it) * 3].toDouble(), p[(t + it) * 3 + 1].toDouble(), p[(t + it) * 3 + 2].toDouble()) }
                val up = (c[1] - c[0]) cross (c[2] - c[0])
                if (up.y > 0.5 * up.length && up.length > 1e-9) use(c)
            }
        }
    }
}
