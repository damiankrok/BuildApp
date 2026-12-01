package com.buildplan.preview.presentation

import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * How a door or a window opens when the owner taps it: presentation of what the model already says, never a second
 * truth about the building. The motion is read from the object's own compiled geometry and its facts:
 *
 * - a door with a leaf SWINGS about the leaf's hinge edge — the end of the leaf away from its handle (the handle is
 *   compiled on the latch side) — towards the inside of the building, a quarter turn less a little;
 * - a door that is one solid panel and no leaf (a sectional garage door) ROLLS UP into its head;
 * - a window whose panes the model names as operable (fact "Operation": "Sliding, Fixed", …) moves those panes:
 *   a sliding pane glides over its fixed neighbour, a tilting pane tips inward about its bottom edge;
 * - a window of one undivided pane, with no operation named, does not move: there is no sash to move.
 *
 * Only which triangles move and how is decided here; the triangles, their parts and the element's id stay the
 * object's own — the moving part answers a tap with the same id. Coordinates are the render frame (metres, y up).
 */
class OpeningMotion private constructor(
    val type: Kind,
    /** Per part of the object (index for index with `SceneObject.parts`), the triangles that move, ascending. */
    val movingTriangles: List<IntArray>,
    private val pivotX: Double,
    private val pivotY: Double,
    private val pivotZ: Double,
    /** SWING: radians about +y at full opening. TILT: radians about the hinge axis. */
    private val angle: Double,
    /** TILT: the horizontal hinge axis (unit, in the xz plane). SLIDE: the travel at full opening. */
    private val ax: Double,
    private val az: Double,
    /** ROLL_UP: the panel's bottom (the pivot is its top). SLIDE: travel inward, applied in full at once. */
    private val extra: Double,
    private val nx: Double,
    private val nz: Double,
) {
    enum class Kind { SWING, ROLL_UP, SLIDE, TILT }

    val movesAnything: Boolean get() = movingTriangles.any { it.isNotEmpty() }

    /**
     * The column-major 4×4 transform of the moving triangles at openness [t] (0 closed, 1 open), as Filament's
     * `TransformManager.setTransform` takes it.
     */
    fun transformAt(t: Float): FloatArray {
        val k = t.coerceIn(0f, 1f).toDouble()
        return when (type) {
            Kind.SWING -> aboutVertical(angle * k)
            Kind.ROLL_UP -> {
                // Scale y about the panel's top: the panel folds up into the head, never through the wall above.
                val s = 1.0 - (1.0 - ROLLED_SHARE) * k
                column(
                    1.0, 0.0, 0.0, 0.0,
                    0.0, s, 0.0, 0.0,
                    0.0, 0.0, 1.0, 0.0,
                    0.0, pivotY * (1 - s), 0.0, 1.0,
                )
            }
            Kind.SLIDE -> {
                // First a step to the inside (over the fixed pane, not through it), then the glide along the wall.
                val step = (k / STEP_SHARE).coerceAtMost(1.0)
                val glide = ((k - STEP_SHARE) / (1 - STEP_SHARE)).coerceIn(0.0, 1.0)
                translation(nx * extra * step + ax * glide, 0.0, nz * extra * step + az * glide)
            }
            Kind.TILT -> aboutHorizontal(angle * k)
        }
    }

    private fun aboutVertical(theta: Double): FloatArray {
        val c = cos(theta)
        val s = sin(theta)
        // T(p) · R_y(θ) · T(−p), R_y = [[c, 0, s], [0, 1, 0], [−s, 0, c]]
        val tx = pivotX - (c * pivotX + s * pivotZ)
        val tz = pivotZ - (-s * pivotX + c * pivotZ)
        return column(
            c, 0.0, -s, 0.0,
            0.0, 1.0, 0.0, 0.0,
            s, 0.0, c, 0.0,
            tx, 0.0, tz, 1.0,
        )
    }

    private fun aboutHorizontal(theta: Double): FloatArray {
        // Rodrigues about the unit axis (ax, 0, az) through the pivot.
        val c = cos(theta)
        val s = sin(theta)
        val x = ax
        val z = az
        val r00 = c + x * x * (1 - c); val r01 = -z * s; val r02 = x * z * (1 - c)
        val r10 = z * s; val r11 = c; val r12 = -x * s
        val r20 = z * x * (1 - c); val r21 = x * s; val r22 = c + z * z * (1 - c)
        val tx = pivotX - (r00 * pivotX + r01 * pivotY + r02 * pivotZ)
        val ty = pivotY - (r10 * pivotX + r11 * pivotY + r12 * pivotZ)
        val tz = pivotZ - (r20 * pivotX + r21 * pivotY + r22 * pivotZ)
        return column(
            r00, r10, r20, 0.0,
            r01, r11, r21, 0.0,
            r02, r12, r22, 0.0,
            tx, ty, tz, 1.0,
        )
    }

    companion object {
        /** A swinging leaf stops a little short of square to its wall, as a door on its stop does. */
        val SWING_RADIANS = Math.toRadians(88.0)

        /** A tilting pane tips this far inward about its bottom edge. */
        val TILT_RADIANS = Math.toRadians(12.0)

        /** What is left of a rolled-up panel, as a share of its height (the drum's band in the head). */
        const val ROLLED_SHARE = 0.06

        /** A sliding pane steps this far inside its fixed neighbour before it glides, metres. */
        const val SLIDE_STEP_M = 0.06

        /** The share of the opening spent on that first step. */
        const val STEP_SHARE = 0.15

        /** How much of its own width a sliding pane travels. */
        const val SLIDE_SHARE = 0.92

        private const val EPS = 1e-6

        /** How far either side of a door or a window a room's floor is looked for, metres. */
        private const val PROBE_M = 0.45

        /**
         * The motion of [obj], or null when it has none (not a door or window, or a window of one pane with no
         * operation named). [inside]: a point inside the building in plan (its centre), which way "in" is.
         */
        fun of(obj: SceneObject, insideX: Double, insideZ: Double, indoors: Indoors? = null): OpeningMotion? {
            // Read off the parts, as every presentation is, never off what the object is called: a leaf or a
            // panel makes a door's motion, a pane a window's.
            val parts = obj.parts.map { it.part }.toSet()
            val motion = when {
                GeometryPart.DOOR_LEAF in parts || GeometryPart.DOOR_PANEL in parts -> door(obj, insideX, insideZ, indoors)
                GeometryPart.WINDOW_GLASS in parts -> window(obj, insideX, insideZ, indoors)
                else -> null
            }
            return motion?.takeIf { it.movesAnything }
        }

        /** The motion of every door and window of [scene] that opens, by id; "inside" read off the rooms' floors. */
        fun allOf(scene: ModelScene): Map<String, OpeningMotion> {
            val c = scene.bounds.center
            val indoors = Indoors.of(scene)
            return scene.objects.filter { it.hasGeometry }
                .mapNotNull { o -> of(o, c.x, c.z, indoors)?.let { o.id to it } }.toMap()
        }

        private fun door(obj: SceneObject, insideX: Double, insideZ: Double, indoors: Indoors?): OpeningMotion? {
            val leaf = trianglesOf(obj, GeometryPart.DOOR_LEAF)
            if (leaf.isEmpty()) {
                val panel = trianglesOf(obj, GeometryPart.DOOR_PANEL)
                if (panel.isEmpty()) return null
                var top = Double.NEGATIVE_INFINITY
                var bottom = Double.POSITIVE_INFINITY
                forEachVertex(obj, GeometryPart.DOOR_PANEL) { _, y, _ -> top = maxOf(top, y); bottom = minOf(bottom, y) }
                val moving = obj.parts.map { if (it.part == GeometryPart.DOOR_PANEL) all(it.count / 3) else IntArray(0) }
                return OpeningMotion(Kind.ROLL_UP, moving, 0.0, top, 0.0, 0.0, 0.0, 0.0, bottom, 0.0, 0.0)
            }
            val frame = planFrame(obj, GeometryPart.DOOR_LEAF, insideX, insideZ, indoors) ?: return null
            // The hinge is the leaf's end away from its handle; with no handle, the near end along the wall.
            val handleU = centroidU(obj, GeometryPart.DOOR_HANDLE, frame)
            val hingeU = if (handleU == null) frame.uMin else if (abs(handleU - frame.uMin) > abs(handleU - frame.uMax)) frame.uMin else frame.uMax
            val freeU = if (hingeU == frame.uMin) frame.uMax else frame.uMin
            val px = frame.cx + frame.ux * (hingeU - frame.uc)
            val pz = frame.cz + frame.uz * (hingeU - frame.uc)
            // Which way round carries the free end to the inside: rotating v by +90° about y gives (v.z, −v.x).
            val vx = frame.ux * (freeU - hingeU)
            val vz = frame.uz * (freeU - hingeU)
            val sign = if (vz * frame.inX - vx * frame.inZ >= 0) 1.0 else -1.0
            val leafU = frame.uMin - 0.02..frame.uMax + 0.02
            val moving = obj.parts.map { part ->
                when (part.part) {
                    GeometryPart.DOOR_LEAF, GeometryPart.DOOR_HANDLE -> all(part.count / 3)
                    // a leaf's own pane moves with it; a sidelight beside the leaf stays
                    GeometryPart.DOOR_GLASS -> selectTriangles(obj, part.first, part.count) { cx, _, cz -> frame.u(cx, cz) in leafU }
                    else -> IntArray(0)
                }
            }
            return OpeningMotion(Kind.SWING, moving, px, 0.0, pz, sign * SWING_RADIANS, 0.0, 0.0, 0.0, 0.0, 0.0)
        }

        private fun window(obj: SceneObject, insideX: Double, insideZ: Double, indoors: Indoors?): OpeningMotion? {
            val operations = obj.metadata?.facts?.firstOrNull { it.label == "Operation" }?.value
                ?.split(',')?.map { it.trim().uppercase() } ?: return null
            if (operations.none { it == "SLIDING" || it.contains("TILT") }) return null
            val frame = planFrame(obj, GeometryPart.WINDOW_GLASS, insideX, insideZ, indoors) ?: return null
            val panes = operations.size
            val width = (frame.uMax - frame.uMin) / panes
            val paneOf = { u: Double -> ((u - frame.uMin) / width).toInt().coerceIn(0, panes - 1) }
            val moverIndex = operations.indexOfFirst { it == "SLIDING" }.takeIf { it >= 0 }
                ?: operations.indexOfFirst { it.contains("TILT") }
            val op = operations[moverIndex]
            val moving = obj.parts.map { part ->
                if (part.part != GeometryPart.WINDOW_GLASS) IntArray(0)
                else selectTriangles(obj, part.first, part.count) { cx, _, cz -> paneOf(frame.u(cx, cz)) == moverIndex }
            }
            if (op == "SLIDING") {
                // Over the fixed neighbour: towards the next pane, or the previous one at the end of the row.
                val towards = if (moverIndex + 1 < panes) 1.0 else -1.0
                val travel = towards * width * SLIDE_SHARE
                return OpeningMotion(Kind.SLIDE, moving, 0.0, 0.0, 0.0, 0.0, frame.ux * travel, frame.uz * travel, SLIDE_STEP_M, frame.inX, frame.inZ)
            }
            // Tilt about the pane's bottom edge, its top tipping inward.
            var bottomY = Double.POSITIVE_INFINITY
            forEachVertex(obj, GeometryPart.WINDOW_GLASS) { _, y, _ -> bottomY = minOf(bottomY, y) }
            val centreU = frame.uMin + width * (moverIndex + 0.5)
            val px = frame.cx + frame.ux * (centreU - frame.uc)
            val pz = frame.cz + frame.uz * (centreU - frame.uc)
            // Rotating about the axis u by +θ lifts +n's side: choose the sign that brings the top inward.
            val sign = if (frame.inX * (-frame.uz) + frame.inZ * frame.ux >= 0) 1.0 else -1.0
            return OpeningMotion(Kind.TILT, moving, px, bottomY, pz, sign * TILT_RADIANS, frame.ux, frame.uz, 0.0, frame.inX, frame.inZ)
        }

        /** The wall's direction in plan (u), the leaf or pane's extent along it, and which way is inside. */
        private class PlanFrame(val ux: Double, val uz: Double, val cx: Double, val cz: Double, val uMin: Double, val uMax: Double, val inX: Double, val inZ: Double) {
            val uc: Double get() = (uMin + uMax) / 2
            fun u(x: Double, z: Double): Double = (x - cx) * ux + (z - cz) * uz + uc
        }

        private fun planFrame(obj: SceneObject, part: GeometryPart, insideX: Double, insideZ: Double, indoors: Indoors?): PlanFrame? {
            var n = 0
            var mx = 0.0
            var mz = 0.0
            forEachVertex(obj, part) { x, _, z -> mx += x; mz += z; n++ }
            if (n == 0) return null
            mx /= n; mz /= n
            var sxx = 0.0
            var szz = 0.0
            var sxz = 0.0
            forEachVertex(obj, part) { x, _, z -> val dx = x - mx; val dz = z - mz; sxx += dx * dx; szz += dz * dz; sxz += dx * dz }
            // The principal axis in plan: along the wall (the thin axis is the leaf's or the pane's thickness).
            val phi = 0.5 * atan2(2 * sxz, sxx - szz)
            val ux = cos(phi)
            val uz = sin(phi)
            var lo = Double.POSITIVE_INFINITY
            var hi = Double.NEGATIVE_INFINITY
            forEachVertex(obj, part) { x, _, z -> val u = (x - mx) * ux + (z - mz) * uz; lo = minOf(lo, u); hi = maxOf(hi, u) }
            if (hi - lo < EPS) return null
            // The centre of the extent, not the vertex mean: a handle-side bevel must not shift the hinge.
            val mid = (lo + hi) / 2
            val cx = mx + ux * mid
            val cz = mz + uz * mid
            // Inside (+n = u rotated by +90° in plan: (−uz, ux)): the side with a room's floor and not the other —
            // a building's centre can stand on the door's own wall line (an L-shaped plan); then, and between two
            // rooms, the side facing the centre.
            var inX = -uz
            var inZ = ux
            val plus = indoors?.contains(cx + inX * PROBE_M, cz + inZ * PROBE_M)
            val minus = indoors?.contains(cx - inX * PROBE_M, cz - inZ * PROBE_M)
            val flip = when {
                plus == true && minus == false -> false
                minus == true && plus == false -> true
                else -> (insideX - cx) * inX + (insideZ - cz) * inZ < 0
            }
            if (flip) { inX = -inX; inZ = -inZ }
            val len = hypot(inX, inZ).takeIf { it > EPS } ?: return null
            return PlanFrame(ux, uz, cx, cz, lo - mid, hi - mid, inX / len, inZ / len)
        }

        private fun centroidU(obj: SceneObject, part: GeometryPart, frame: PlanFrame): Double? {
            var n = 0
            var s = 0.0
            forEachVertex(obj, part) { x, _, z -> s += frame.u(x, z); n++ }
            return if (n == 0) null else s / n
        }

        private fun trianglesOf(obj: SceneObject, part: GeometryPart): List<Int> =
            obj.parts.withIndex().filter { it.value.part == part && it.value.count > 0 }.map { it.index }

        private inline fun forEachVertex(obj: SceneObject, part: GeometryPart, f: (Double, Double, Double) -> Unit) {
            for (p in obj.parts) {
                if (p.part != part) continue
                for (v in p.first until p.first + p.count) f(obj.positions[v * 3].toDouble(), obj.positions[v * 3 + 1].toDouble(), obj.positions[v * 3 + 2].toDouble())
            }
        }

        private inline fun selectTriangles(obj: SceneObject, first: Int, count: Int, keep: (Double, Double, Double) -> Boolean): IntArray {
            val out = ArrayList<Int>()
            for (t in 0 until count / 3) {
                val v = first + t * 3
                var cx = 0.0; var cy = 0.0; var cz = 0.0
                for (k in 0 until 3) { cx += obj.positions[(v + k) * 3]; cy += obj.positions[(v + k) * 3 + 1]; cz += obj.positions[(v + k) * 3 + 2] }
                if (keep(cx / 3, cy / 3, cz / 3)) out.add(t)
            }
            return out.toIntArray()
        }

        private fun all(n: Int): IntArray = IntArray(n) { it }

        private fun translation(x: Double, y: Double, z: Double): FloatArray = column(
            1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            x, y, z, 1.0,
        )

        private fun column(vararg m: Double): FloatArray = FloatArray(16) { m[it].toFloat() }

        /** For tests: a point moved by a column-major transform. */
        fun apply(m: FloatArray, x: Double, y: Double, z: Double): DoubleArray = doubleArrayOf(
            m[0] * x + m[4] * y + m[8] * z + m[12],
            m[1] * x + m[5] * y + m[9] * z + m[13],
            m[2] * x + m[6] * y + m[10] * z + m[14],
        )
    }
}

/**
 * The vertex order an opening object is uploaded in: within each part, the triangles that stay first, then the ones
 * that move, so each is one contiguous range of the same buffers ([stillCount] vertices from the part's first). The
 * order inside each group is the object's own; the part ranges are the object's own, so nothing else that reads the
 * object (edges, picking, the evidence raster) sees a difference.
 */
class OpeningLayout private constructor(val positions: FloatArray, val tangents: FloatArray, val stillCount: IntArray) {
    companion object {
        fun of(obj: SceneObject, motion: OpeningMotion): OpeningLayout {
            val positions = FloatArray(obj.positions.size)
            val tangents = FloatArray(obj.tangents.size)
            val still = IntArray(obj.parts.size)
            for ((i, part) in obj.parts.withIndex()) {
                val moving = motion.movingTriangles.getOrNull(i) ?: IntArray(0)
                val movingSet = moving.toHashSet()
                var out = part.first
                fun copy(t: Int) {
                    for (k in 0 until 3) {
                        val src = part.first + t * 3 + k
                        System.arraycopy(obj.positions, src * 3, positions, out * 3, 3)
                        System.arraycopy(obj.tangents, src * 4, tangents, out * 4, 4)
                        out++
                    }
                }
                for (t in 0 until part.count / 3) if (t !in movingSet) copy(t)
                still[i] = out - part.first
                for (t in moving) copy(t)
            }
            // Vertices outside every part (none in a well-formed object) keep their place.
            val covered = BooleanArray(obj.vertexCount)
            for (p in obj.parts) for (v in p.first until p.first + p.count) covered[v] = true
            for (v in 0 until obj.vertexCount) if (!covered[v]) {
                System.arraycopy(obj.positions, v * 3, positions, v * 3, 3)
                System.arraycopy(obj.tangents, v * 4, tangents, v * 4, 4)
            }
            return OpeningLayout(positions, tangents, still)
        }
    }
}

/** Whether a plan point lies on a room's floor: the room zones' own triangles, in plan. */
class Indoors private constructor(private val tris: DoubleArray) {
    fun contains(x: Double, z: Double): Boolean {
        for (t in 0 until tris.size / 6) {
            val o = t * 6
            if (inTriangle(x, z, tris[o], tris[o + 1], tris[o + 2], tris[o + 3], tris[o + 4], tris[o + 5])) return true
        }
        return false
    }

    companion object {
        fun of(scene: ModelScene): Indoors? {
            val out = ArrayList<Double>()
            for (o in scene.objects) for (p in o.parts) {
                if (p.part != GeometryPart.ROOM_FLOOR) continue
                for (v in p.first until p.first + p.count) { out.add(o.positions[v * 3].toDouble()); out.add(o.positions[v * 3 + 2].toDouble()) }
            }
            return if (out.isEmpty()) null else Indoors(out.toDoubleArray())
        }

        private fun inTriangle(px: Double, pz: Double, ax: Double, az: Double, bx: Double, bz: Double, cx: Double, cz: Double): Boolean {
            val d1 = (px - bx) * (az - bz) - (ax - bx) * (pz - bz)
            val d2 = (px - cx) * (bz - cz) - (bx - cx) * (pz - cz)
            val d3 = (px - ax) * (cz - az) - (cx - ax) * (pz - az)
            val neg = d1 < 0 || d2 < 0 || d3 < 0
            val pos = d1 > 0 || d2 > 0 || d3 > 0
            return !(neg && pos)
        }
    }
}
