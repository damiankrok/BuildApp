package com.buildplan.preview.presentation

import com.buildplan.preview.scene.BundleMotion
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * How a door, a window or a rooflight opens when the owner taps it: the motion the model's compiler stated for the
 * element's moving pieces (v3.55 joinery modules: a sash, a leaf with its pane and handle, a sectional door's
 * sections), played back. Nothing is inferred here — not a hinge from a handle, not "inside" from the rooms, not a
 * pane from a fact: an element whose bundle states no motion does not move.
 *
 * Each [Group] is the parts that move together and the transform that moves them; one element can hold several (two
 * sashes). The parts, their triangles and the element's id stay the object's own: a moving piece answers a tap with
 * the same id. The bundle's world frame is mirrored into the render frame ([ModelFrame]) here, once.
 */
class OpeningMotion private constructor(val groups: List<Group>) {

    /** Every part index of the object that moves, in any group. */
    val movingParts: Set<Int> = groups.flatMap { it.parts.toList() }.toSet()

    class Group(
        /** Part indices of the object (index for index with `SceneObject.parts`) that move together, ascending. */
        val parts: IntArray,
        /** The compiler's name for the motion (SWING, TILT, TURN, SLIDING, ROLL_UP, CENTRE_PIVOT, TOP_HUNG). */
        val operation: String,
        private val motion: BundleMotion,
    ) {
        /** v3.55.4: the group's second way of opening (a turn-tilt sash), or null. */
        val alternateOperation: String? = motion.alternate?.operation

        /**
         * The column-major 4×4 transform of this group at openness [t], render frame: 0 closed, 1 open the first way.
         * v3.55.4: a negative [t] is the second way ([alternateOperation]) by -t; a group with no second way plays -t
         * as t, so every element opens whichever sign it is given.
         */
        fun transformAt(t: Float): FloatArray {
            val k = abs(t).coerceIn(0f, 1f).toDouble()
            val second = motion.alternate?.takeIf { t < 0f }
            (second?.rotate ?: motion.rotate)?.let { r ->
                val o = ModelFrame.point(r.origin)
                // A mirror turns a rotation about a into one about the mirrored a by the opposite angle.
                val a = ModelFrame.point(r.axis)
                return rotation(o.x, o.y, o.z, a.x, a.y, a.z, -Math.toRadians(r.degrees) * k)
            }
            motion.translate?.let { m ->
                // First the step out of the pane's plane (over its fixed neighbour, not through it), then the glide.
                val step = (k / STEP_SHARE).coerceAtMost(1.0)
                val glide = ((k - STEP_SHARE) / (1 - STEP_SHARE)).coerceIn(0.0, 1.0)
                val s = ModelFrame.point(m.step)
                val g = ModelFrame.point(m.travel)
                return translation(s.x * step + g.x * glide, s.y * step + g.y * glide, s.z * step + g.z * glide)
            }
            motion.track?.let { tr -> return trackAt(tr, k) }
            motion.fold?.let { f ->
                // Scale y about the head: the sections fold up into it, never through the wall above.
                val s = 1.0 - (1.0 - f.keep) * k
                return column(
                    1.0, 0.0, 0.0, 0.0,
                    0.0, s, 0.0, 0.0,
                    0.0, 0.0, 1.0, 0.0,
                    0.0, f.top * (1 - s), 0.0, 1.0,
                )
            }
            return IDENTITY.copyOf()
        }
    }

    /** v3.55.4: whether any group opens a second way (a turn-tilt sash). */
    val hasAlternate: Boolean = groups.any { it.alternateOperation != null }

    /** The transform of every group at openness [t], group for group. */
    fun transformsAt(t: Float): List<FloatArray> = groups.map { it.transformAt(t) }

    companion object {
        /** The share of the opening spent on a sliding pane's first step. */
        const val STEP_SHARE = 0.15

        private val IDENTITY = column(
            1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            0.0, 0.0, 0.0, 1.0,
        )

        /** The motion [obj]'s bundle states, or null when no part of it moves. */
        fun of(obj: SceneObject): OpeningMotion? {
            val byGroup = sortedMapOf<Int, Pair<BundleMotion, MutableList<Int>>>()
            for ((i, part) in obj.parts.withIndex()) {
                val m = part.motion ?: continue
                if (m.rotate == null && m.translate == null && m.fold == null && m.track == null) continue
                byGroup.getOrPut(m.group) { m to mutableListOf() }.second.add(i)
            }
            if (byGroup.isEmpty()) return null
            return OpeningMotion(byGroup.values.map { (m, parts) -> Group(parts.toIntArray(), m.operation, m) })
        }

        /** The motion of every element of [scene] that opens, by id. */
        fun allOf(scene: ModelScene): Map<String, OpeningMotion> =
            scene.objects.filter { it.hasGeometry }.mapNotNull { o -> of(o)?.let { o.id to it } }.toMap()

        /**
         * A section on its track at openness [k]: its bottom and top end each moved [BundleTrack.height] × k along the
         * path (up the opening, then on under the ceiling), the section turned from upright to the chord between them.
         * Render frame (the bundle's world mirrored once).
         */
        private fun trackAt(tr: com.buildplan.preview.scene.BundleTrack, k: Double): FloatArray {
            val o = ModelFrame.point(tr.origin)
            val up = ModelFrame.point(tr.up)
            val inw = ModelFrame.point(tr.inward)
            fun at(s: Double): com.buildplan.preview.math.Vec3 = o + up * minOf(s, tr.height) + inw * maxOf(0.0, s - tr.height)
            val b0 = o + up * tr.start
            val pb = at(tr.start + tr.height * k)
            val pt = at(tr.start + tr.size + tr.height * k)
            val d = (pt - pb).normalized()
            // the turn about the horizontal axis up × inward that carries `up` onto `d`
            val theta = kotlin.math.atan2(d dot inw, d dot up)
            val axis = up cross inw
            val r = rotation(0.0, 0.0, 0.0, axis.x, axis.y, axis.z, theta)
            // x' = pb + R (x − b0): R's translation column is zero, so t = pb − R b0
            val rb = apply(r, b0.x, b0.y, b0.z)
            r[12] = (pb.x - rb[0]).toFloat(); r[13] = (pb.y - rb[1]).toFloat(); r[14] = (pb.z - rb[2]).toFloat()
            return r
        }

        /** Rodrigues about the unit axis (ax, ay, az) through (px, py, pz), by [theta] radians. */
        private fun rotation(px: Double, py: Double, pz: Double, ax0: Double, ay0: Double, az0: Double, theta: Double): FloatArray {
            val l = hypot(hypot(ax0, ay0), az0).takeIf { it > 1e-12 } ?: return IDENTITY.copyOf()
            val x = ax0 / l
            val y = ay0 / l
            val z = az0 / l
            val c = cos(theta)
            val s = sin(theta)
            val t = 1 - c
            val r00 = c + x * x * t; val r01 = x * y * t - z * s; val r02 = x * z * t + y * s
            val r10 = y * x * t + z * s; val r11 = c + y * y * t; val r12 = y * z * t - x * s
            val r20 = z * x * t - y * s; val r21 = z * y * t + x * s; val r22 = c + z * z * t
            val tx = px - (r00 * px + r01 * py + r02 * pz)
            val ty = py - (r10 * px + r11 * py + r12 * pz)
            val tz = pz - (r20 * px + r21 * py + r22 * pz)
            return column(
                r00, r10, r20, 0.0,
                r01, r11, r21, 0.0,
                r02, r12, r22, 0.0,
                tx, ty, tz, 1.0,
            )
        }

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
