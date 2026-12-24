package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Which boxes a look goes through. */
internal object HandleSight {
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
        fun box(o: Offset): Rect {
            val x = (finger.x + o.x - width / 2).coerceIn(window.left, max(window.left, window.right - width))
            val y = (finger.y + o.y - height / 2).coerceIn(window.top, max(window.top, window.bottom - height))
            return Rect(x, y, x + width, y + height)
        }
        // Over the finger, where the hand is not; with an upright drag beside it, so it does not run ahead of the finger.
        val options = if (upright) listOf(Offset(away + width / 2, -away * 0.4f), Offset(-away - width / 2, -away * 0.4f), Offset(0f, -away - height / 2), Offset(0f, away + height / 2))
            else listOf(Offset(0f, -away - height / 2), Offset(away + width / 2, -away * 0.4f), Offset(-away - width / 2, -away * 0.4f), Offset(0f, away + height / 2))
        return (options.firstOrNull { !box(it).inflate(away * 0.45f).contains(finger) } ?: options[0]).let { box(it).topLeft }
    }
}
