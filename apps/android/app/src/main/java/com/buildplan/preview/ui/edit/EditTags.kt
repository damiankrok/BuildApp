package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import kotlin.math.abs

/** Where a distance is measured on the house, in the picture's frame. */
internal class Tape(val param: String, val from: Vec3, val to: Vec3, private val number: Double) {
    val length: Double = (to - from).length

    /**
     * The same tape with the thing carried by [way]: the end that lies on the thing goes along, the wall's stays.
     * [centre]: the middle of the thing; [grip]: where the handle that is pulled stands, or null when all of it moves.
     */
    fun moved(way: Vec3, centre: Vec3, grip: Vec3?): Pair<Tape, Double> {
        if (length < 1e-6) return this to number
        val dir = (to - from) * (1 / length)
        val near = if ((to - centre).length < (from - centre).length) to else from
        // The other side of a window stays where it is when this one is pulled.
        if (grip != null && abs((near - grip) dot dir) > SAME_M) return this to number
        val along = dir * (way dot dir)
        val next = if (near === to) Tape(param, from, to + along, number) else Tape(param, from + along, to, number)
        return next to number + next.length - length
    }

    companion object {
        private const val SAME_M = 0.08

        fun of(p: EditParam): Tape? {
            if (p.line.size != 2) return null
            return Tape(p.key, ModelFrame.point(p.line[0]), ModelFrame.point(p.line[1]), p.number ?: return null)
        }
    }
}

/** Which distances are drawn on the house and where their numbers lie. Plain arithmetic: no Android, no drawing. */
internal object TagRule {
    /** Numbers that say how far it is to something: tapes, and what the owner measures by. */
    fun isDistance(key: String) = key.startsWith("distance")

    /** A tape's number lies on it: in the middle, or where there is room along it. */
    fun onTape(a: Offset, b: Offset, size: Size, window: Rect, taken: (Rect) -> Boolean): Rect? {
        for (t in floatArrayOf(0.5f, 0.3f, 0.7f)) {
            val c = a + (b - a) * t
            val box = Rect(c.x - size.width / 2, c.y - size.height / 2, c.x + size.width / 2, c.y + size.height / 2)
            if (box.left >= window.left && box.right <= window.right && box.top >= window.top && box.bottom <= window.bottom && !taken(box)) return box
        }
        return null
    }
}
