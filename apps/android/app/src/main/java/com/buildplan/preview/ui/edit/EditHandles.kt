package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.camera.TapRay
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The handles of one element on the screen: each on its place, or stepped aside on a stem where they would lie on one
 * another. The places move with the camera without a jump, because they are found the same way in every frame. Arrays
 * are kept: nothing is made while the camera moves.
 */
internal class HandleField(val count: Int) {
    /** Where each belongs, px. */
    val anchorX = FloatArray(count)
    val anchorY = FloatArray(count)
    /** Out of the element on the screen, a unit; nothing for a handle that carries the whole of it. */
    val outX = FloatArray(count)
    val outY = FloatArray(count)
    /** In the picture at all. */
    val seen = BooleanArray(count)
    val x = FloatArray(count)
    val y = FloatArray(count)

    fun set(i: Int, at: Offset?, out: Offset) {
        seen[i] = at != null
        anchorX[i] = at?.x ?: 0f
        anchorY[i] = at?.y ?: 0f
        outX[i] = out.x
        outY[i] = out.y
    }

    /** At least [gap] apart, all inside [window]; [held] keeps the place it has. */
    fun spread(gap: Float, window: Rect, held: Int = -1) {
        for (i in 0 until count) {
            if (!seen[i]) continue
            // What lies well outside the free picture is not dragged to its edge: there is nothing of the element there.
            if (i != held && (anchorX[i] < window.left - gap || anchorX[i] > window.right + gap || anchorY[i] < window.top - gap || anchorY[i] > window.bottom + gap)) {
                seen[i] = false
                continue
            }
            x[i] = anchorX[i]
            y[i] = anchorY[i]
        }
        val rounds = PULLED + FREE
        for (round in 0 until rounds) {
            var moved = false
            for (i in 0 until count) for (j in i + 1 until count) {
                if (!seen[i] || !seen[j]) continue
                var dx = x[j] - x[i]
                var dy = y[j] - y[i]
                var d = sqrt(dx * dx + dy * dy)
                if (d >= gap) continue
                if (d < 0.5f) {
                    // On the very same spot: each goes the way it points.
                    dx = outX[j] - outX[i]
                    dy = outY[j] - outY[i]
                    d = sqrt(dx * dx + dy * dy)
                    if (d < 0.1f) { dx = if (j % 2 == 0) 1f else 0.4f; dy = if (j % 2 == 0) 0.3f else 1f; d = sqrt(dx * dx + dy * dy) }
                    val s = 0.5f * gap / d
                    push(i, -dx * s * 0.5f, -dy * s * 0.5f, held)
                    push(j, dx * s * 0.5f, dy * s * 0.5f, held)
                } else {
                    val s = (gap - d) / d * 0.52f
                    push(i, -dx * s, -dy * s, held)
                    push(j, dx * s, dy * s, held)
                }
                moved = true
            }
            if (round < PULLED) for (i in 0 until count) if (seen[i] && i != held) {
                x[i] += (anchorX[i] - x[i]) * 0.08f
                y[i] += (anchorY[i] - y[i]) * 0.08f
            }
            for (i in 0 until count) if (seen[i] && i != held) {
                x[i] = x[i].coerceIn(window.left, max(window.left, window.right))
                y[i] = y[i].coerceIn(window.top, max(window.top, window.bottom))
            }
            if (!moved && round >= PULLED) break
        }
    }

    private fun push(i: Int, dx: Float, dy: Float, held: Int) {
        if (i == held) return
        x[i] += dx
        y[i] += dy
    }

    /** The handle a finger at [p] takes: the nearest within [reach], one in plain sight before one [behind] the house. */
    fun under(p: Offset, reach: Float, behind: (Int) -> Boolean): Int {
        var best = -1
        var score = Float.MAX_VALUE
        for (i in 0 until count) {
            if (!seen[i]) continue
            val dx = x[i] - p.x
            val dy = y[i] - p.y
            val d = sqrt(dx * dx + dy * dy)
            if (d > reach) continue
            val s = if (behind(i)) d + reach else d
            if (s < score) { best = i; score = s }
        }
        return best
    }

    private companion object {
        const val PULLED = 18
        const val FREE = 22
    }
}

/** What the house hides from the eye. Worked out once the camera rests, off the main thread. */
internal object HandleSight {
    /** For each of [points] whether something of [objects] stands before it. A handle lies on a face, so the last few centimetres do not count. */
    fun behind(eye: Vec3, points: List<Vec3>, objects: List<SceneObject>): BooleanArray = BooleanArray(points.size) { i ->
        val way = points[i] - eye
        val length = way.length
        if (length < 1e-6) return@BooleanArray false
        val ray = TapRay.Ray(eye, way * (1 / length))
        objects.any { o -> meets(o.bounds, eye, way) && TapRay.hit(o, ray)?.let { it < length - SKIN } == true }
    }

    /** Whether the way from [eye] by [way] goes through the box. */
    fun meets(b: Bounds, eye: Vec3, way: Vec3): Boolean {
        var near = 0.0
        var far = 1.0
        fun slab(o: Double, v: Double, lo: Double, hi: Double): Boolean {
            if (abs(v) < 1e-12) return o in lo..hi
            val a = (lo - o) / v
            val c = (hi - o) / v
            near = max(near, min(a, c))
            far = min(far, max(a, c))
            return near <= far
        }
        return slab(eye.x, way.x, b.min.x - 1e-3, b.max.x + 1e-3) && slab(eye.y, way.y, b.min.y - 1e-3, b.max.y + 1e-3) && slab(eye.z, way.z, b.min.z - 1e-3, b.max.z + 1e-3)
    }

    private const val SKIN = 0.12
}

/** Where the live number stands: beside the finger, never under it and never outside the picture. */
internal object NumberPlace {
    /**
     * @param finger the touch
     * @param width the number's box
     * @param away how far its middle keeps from the finger
     * @param way the way the finger is dragging: the number keeps out of it
     */
    fun of(finger: Offset, width: Float, height: Float, away: Float, way: Offset, window: Rect): Offset {
        val upright = abs(way.y) >= abs(way.x)
        // Over the finger, where the hand is not; with an upright drag beside it, so it does not run ahead of the finger.
        val options = if (upright) listOf(Offset(away + width / 2, -away * 0.4f), Offset(-away - width / 2, -away * 0.4f), Offset(0f, -away - height / 2))
            else listOf(Offset(0f, -away - height / 2), Offset(away + width / 2, -away * 0.4f), Offset(-away - width / 2, -away * 0.4f))
        fun box(o: Offset) = Rect(finger.x + o.x - width / 2, finger.y + o.y - height / 2, finger.x + o.x + width / 2, finger.y + o.y + height / 2)
        val best = options.firstOrNull { box(it).let { b -> b.left >= window.left && b.right <= window.right && b.top >= window.top && b.bottom <= window.bottom } } ?: options[0]
        val b = box(best)
        return Offset(b.left.coerceIn(window.left, max(window.left, window.right - width)), b.top.coerceIn(window.top, max(window.top, window.bottom - height)))
    }
}
