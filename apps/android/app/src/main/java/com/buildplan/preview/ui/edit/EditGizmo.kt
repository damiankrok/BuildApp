package com.buildplan.preview.ui.edit

import androidx.compose.ui.geometry.Offset
import com.buildplan.preview.edit.EditAxis
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** What a pull does with the thing in hand: the owner chooses, and the gizmo shows only that. */
internal enum class GizmoMode { MOVE, SIZE, SHAPE, TURN }

/** One part of the gizmo a finger can take. */
internal class Grip(
    val handle: EditHandle,
    val kind: Kind,
    /** Out of the middle, a unit of the picture's frame; for the ring its axis. */
    val way: Vec3,
    /** The edge it stands at, where the gizmo has two arms for one direction; null: it stands in the middle. */
    val own: Vec3? = null,
    val tint: Tint = Tint.UP,
    /** The thing goes along this one line only: the arrow points both ways, and the middle belongs to it. */
    val lone: Boolean = false,
) {
    enum class Kind { /** The ball in the middle: every way at once. */ FREE, ARROW, SIZE, RING, /** A ball on a corner, which goes any way across its face. */ CORNER }

    /** Its own colour for each way, whichever tool is shown. */
    enum class Tint { ALONG, ACROSS, UP, TURN }
}

/**
 * The gizmo of a thing: one tool in its middle, whose arms lie along the very lines they move. The engine says what can
 * be pulled and how far ([EditSheet.handles]); here it is sorted into the three things an owner does — move, size, turn.
 */
internal object Gizmo {
    /** Whether the thing has a slope of its own to be moved by. */
    fun sloped(sheet: EditSheet?): Boolean = sheet?.handles.orEmpty().any { it.frame == LOCAL }

    fun modes(sheet: EditSheet, local: Boolean): Set<GizmoMode> = GizmoMode.entries.filterTo(LinkedHashSet()) { grips(sheet, local, it).isNotEmpty() }

    fun grips(sheet: EditSheet, local: Boolean, mode: GizmoMode): List<Grip> {
        val all = framed(sheet, local)
        val ways = Tints()
        return when (mode) {
            GizmoMode.MOVE -> {
                val free = all.filter { it.shape == "MOVE" && parted(it).size > 1 }
                val carried = distinct(all.filter { it.shape != CORNER && it.shape != TURN }.flatMap(::parted).filter(::carries))
                val arrows = carried + outward(all, carried)
                free.take(1).map { Grip(it, Grip.Kind.FREE, Vec3(0.0, 0.0, 0.0)) } +
                    arrows.map { h -> h.lead.way.let { Grip(h, Grip.Kind.ARROW, it, tint = ways.of(it), lone = arrows.size == 1 || carried.size == 1 && h === carried[0]) } }
            }
            GizmoMode.SIZE -> {
                val arms = distinct(all.filter { it.shape != CORNER && it.shape != TURN && it.shape != "MOVE" }.flatMap(::parted).filterNot { carries(it) || it.lead.param in TYPED })
                // Two sides that go the same way would lie on one another in the middle: then each side keeps its arm.
                val level = arms.filter { abs(it.lead.way.y) < 0.7 }
                val apart = level.indices.any { i -> (0 until i).any { j -> level[i].lead.way dot level[j].lead.way > 0.9 } }
                arms.map { h -> h.lead.way.let { w -> Grip(h, Grip.Kind.SIZE, w, own = if (apart && h in level) h.point else null, tint = ways.of(w)) } }
            }
            GizmoMode.SHAPE -> all.filter { it.shape == CORNER && !leans(it) }.mapNotNull(::cornered)
            // Turned by its ring, and tipped by its head: both are how it stands.
            GizmoMode.TURN -> all.filter { it.shape == TURN }.take(1).map { Grip(it, Grip.Kind.RING, it.axes[0].way, tint = Grip.Tint.TURN) } +
                all.filter { it.shape == CORNER && leans(it) }.mapNotNull(::cornered)
        }
    }

    /** A corner goes two ways; an edge square to itself. */
    private fun cornered(h: EditHandle): Grip? {
        val lead = h.axes.firstOrNull { it.perMetre != 0.0 } ?: return null
        return if (parted(h).size > 1) Grip(h, Grip.Kind.CORNER, Vec3.ZERO, own = h.point, tint = Grip.Tint.TURN)
        else Grip(h, Grip.Kind.SIZE, lead.way, own = h.point, tint = Grip.Tint.UP)
    }

    /** Whether it tips the thing out of plumb. */
    private fun leans(h: EditHandle): Boolean = h.axes.any { it.param in LEANS }

    /** The middle of the thing, as its handles say it: it stays where it is whatever tool is shown. */
    fun middle(sheet: EditSheet, local: Boolean): Vec3? {
        val all = framed(sheet, local)
        all.firstOrNull { it.shape == TURN }?.let { return it.point }
        all.firstOrNull { it.shape == "MOVE" }?.let { return it.point }
        val sides = all.filter { it.shape == "SIDE" }.ifEmpty { all }.map { it.point }
        if (sides.isEmpty()) return null
        return Vec3(
            (sides.minOf { it.x } + sides.maxOf { it.x }) / 2, (sides.minOf { it.y } + sides.maxOf { it.y }) / 2, (sides.minOf { it.z } + sides.maxOf { it.z }) / 2,
        )
    }

    fun handle(sheet: EditSheet, key: String): EditHandle? = sheet.handles.firstOrNull { it.key == key } ?: sheet.handles.flatMap(::parted).firstOrNull { it.key == key }

    private fun framed(sheet: EditSheet, local: Boolean) =
        if (sloped(sheet)) sheet.handles.filter { it.frame == null || it.frame == if (local) LOCAL else WORLD } else sheet.handles

    /** A handle that goes several ways as one for each way, with the numbers it only keeps. */
    private fun parted(h: EditHandle): List<EditHandle> {
        val ways = ArrayList<EditAxis>()
        for (a in h.axes) if (a.perMetre != 0.0 && ways.none { abs(it.way dot a.way) > 0.999 }) ways += a
        return if (ways.size < 2) listOf(h).filter { ways.isNotEmpty() }
            else ways.map { a -> EditHandle("${h.key}:${a.param}", h.shape, h.at, h.axes.filter { it.perMetre == 0.0 || abs(it.way dot a.way) > 0.999 }, h.frame) }
    }

    private val EditHandle.lead: EditAxis get() = axes.first { it.perMetre != 0.0 }

    /**
     * OWNER (1435): "możliwość ruchu wszystkiego w każdą stronę". Where nothing takes the thing whole along a line, because it
     * is fastened there — a railing to its floor, a frame to its wall — its one free end goes that way instead.
     */
    private fun outward(all: List<EditHandle>, carried: List<EditHandle>): List<EditHandle> {
        val ends = distinct(all.filter { it.shape == "SIDE" || it.shape == "TOP" }.flatMap(::parted).filterNot(::carries))
        fun along(a: EditHandle, b: EditHandle) = abs(a.lead.way dot b.lead.way) > 0.7
        return ends.filter { e -> carried.none { along(it, e) } && ends.none { it !== e && along(it, e) } }
    }

    /** Whether it takes the thing somewhere else and leaves it as large as it is. */
    private fun carries(h: EditHandle): Boolean = h.shape == "MOVE" || h.lead.param in PLACES

    /** The eaves round a roof all lift the same roof: one arm says it. */
    private fun distinct(all: List<EditHandle>): List<EditHandle> {
        val out = ArrayList<EditHandle>()
        for (h in all) if (out.none { it.lead.param == h.lead.param && it.lead.way dot h.lead.way > 0.98 }) out += h
        return out
    }

    /** The first level way and the one across it, and up. */
    private class Tints {
        private var first: Vec3? = null
        fun of(way: Vec3): Grip.Tint {
            if (abs(way.y) > 0.7) return Grip.Tint.UP
            val f = first ?: way.also { first = it }
            return if (abs(f dot way) > 0.7) Grip.Tint.ALONG else Grip.Tint.ACROSS
        }
    }

    const val TURN = "TURN"
    private val LEANS = setOf("lean", "leanX", "leanZ")
    private const val CORNER = "CORNER"
    private const val LOCAL = "LOCAL"
    private const val WORLD = "WORLD"
    /** Sideways the ridge goes by its number: a sixth arm in the middle of a roof would only be in the way of the others. */
    private val TYPED = setOf("ridgeOffset")
    private val PLACES = setOf("offset", "sill", "push", "x", "z", "elevation", "slide", "across", "eaveHeight")
}

/**
 * The ring a thing is turned by, taken hold of at [from] out of its [centre]. A thing turned in the plan turns the way
 * the finger goes round; a slope has no such way, and there up is steeper.
 */
internal class Ring(private val centre: Vec3, axis: Vec3, private val from: Vec3, rising: Boolean) {
    private val radius = from.length
    private val round: Vec3 = axis.normalized().let { n ->
        // A turn that is right-handed in the model is left-handed in the picture, where z is looked at in a mirror.
        val plain = n * ModelFrame.Z_SIGN
        if (rising && (plain cross from).y < 0) plain * -1.0 else plain
    }
    val perMetre: Double = 180 / (PI * radius)

    /** The place on the ring [arc] metres round from where it was taken. */
    fun at(arc: Double): Vec3 = centre + spun(from, round, arc / radius)

    /** How far round, metres, the ring is nearest to [target] on the screen, looked for about [near]. */
    fun follow(sight: Sight, target: Offset, near: Double): Double {
        fun off(arc: Double): Double = sight.at(at(arc))?.let { apart(it, target).toDouble() } ?: Double.MAX_VALUE
        var best = near
        var least = off(near)
        val step = radius * PI / 45
        for (k in 1..15) for (s in intArrayOf(1, -1)) { val a = near + s * k * step; val d = off(a); if (d < least) { least = d; best = a } }
        var h = step / 2
        repeat(9) {
            for (a in doubleArrayOf(best - h, best + h)) { val d = off(a); if (d < least) { least = d; best = a } }
            h /= 2
        }
        val whole = radius * PI
        return best.coerceIn(-whole, whole)
    }

    companion object {
        /** [v] turned about the unit [axis] by [angle], right-handed. */
        fun spun(v: Vec3, axis: Vec3, angle: Double): Vec3 = v * cos(angle) + (axis cross v) * sin(angle) + axis * ((axis dot v) * (1 - cos(angle)))
    }
}
