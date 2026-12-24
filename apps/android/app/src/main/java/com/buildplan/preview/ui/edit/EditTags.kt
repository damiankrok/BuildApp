package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import kotlin.math.abs
import kotlin.math.max

/** A number standing on the house: touched, it is typed. [handle]: the one it belongs to, which it also carries; null: a tape's. */
internal class Tag(val box: Rect, val param: String, val handle: String?)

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

/** Which numbers stand on the house and where. Plain arithmetic: no Android, no drawing. */
internal object TagRule {
    /** Numbers that say how far it is to something: tapes, and what the owner measures by. */
    fun isDistance(key: String) = key.startsWith("distance")

    /**
     * The numbers of a handle at rest, by way. A corner repeats its two sides. A thing whose distances lie on tapes has
     * no use for where it stands along its wall; how high it stands no tape says.
     */
    fun ways(h: EditHandle, ways: List<HandleWay>, tapes: Boolean): List<HandleWay> = when (h.shape) {
        "CORNER", Gizmo.ARROW -> emptyList()
        "MOVE" -> if (tapes) ways.filter { abs(it.way.y) > 0.5 } else ways
        else -> ways
    }

    /** A place for a [size] beside [at], [clear] pixels off it, first the way [out]; null when every one is taken. */
    fun place(at: Offset, out: Offset, size: Size, clear: Float, window: Rect, taken: (Rect) -> Boolean): Rect? {
        val o = if (out == Offset.Zero) Offset(0f, 1f) else out
        val side = Offset(-o.y, o.x)
        for (way in arrayOf(o, side, side * -1f, o * -1f)) {
            val c = at + Offset(way.x * (size.width / 2 + clear), way.y * (size.height / 2 + clear))
            val box = Rect(c.x - size.width / 2, c.y - size.height / 2, c.x + size.width / 2, c.y + size.height / 2)
            if (box.left >= window.left && box.right <= window.right && box.top >= window.top && box.bottom <= window.bottom && !taken(box)) return box
        }
        return null
    }

    /** A tape's number lies on it: in the middle, or where there is room along it. */
    fun onTape(a: Offset, b: Offset, size: Size, window: Rect, taken: (Rect) -> Boolean): Rect? {
        for (t in floatArrayOf(0.5f, 0.3f, 0.7f)) {
            val c = a + (b - a) * t
            val box = Rect(c.x - size.width / 2, c.y - size.height / 2, c.x + size.width / 2, c.y + size.height / 2)
            if (box.left >= window.left && box.right <= window.right && box.top >= window.top && box.bottom <= window.bottom && !taken(box)) return box
        }
        return null
    }

    /** The number a finger at [p] touches: its box grown to a target of [least] pixels, the nearest middle first. */
    fun under(p: Offset, tags: List<Tag>, least: Float): Tag? = tags.filter { t ->
        val gx = max(0f, least - t.box.width) / 2
        val gy = max(0f, least - t.box.height) / 2
        p.x >= t.box.left - gx && p.x <= t.box.right + gx && p.y >= t.box.top - gy && p.y <= t.box.bottom + gy
    }.minByOrNull { apart(it.box.center, p) }
}
