package com.buildplan.preview.ui.edit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Where the gizmo stands for the camera of a frame: one tool in the middle of the thing, its arms along the house's own
 * lines, always as large on the screen. Nothing of it moves by itself — it lies where its lines lie and turns only as
 * the house does. Between the drawing, which lays it, and the finger, which takes it where it was last drawn.
 */
internal class HandleStage {
    /** An arm on the screen and in the house. */
    class Arm(val grip: Grip) {
        var seen = false
        var foot: Vec3 = Vec3.ZERO
        var tip: Vec3 = Vec3.ZERO
        var footAt = Offset.Zero
        var tipAt = Offset.Zero
        /** Out of the thing on the screen, a unit; nothing for the ball in the middle. */
        var out = Offset.Zero
        /** Long enough on the screen to be aimed at. */
        var clear = false
        /** A tile's corners in the house and on the screen; nothing for the others. */
        val corners = Array(4) { Vec3.ZERO }
        val cornersAt = Array(4) { Offset.Zero }
    }

    private var grips: List<Grip> = emptyList()
    var arms: List<Arm> = emptyList()
        private set
    /** The middle of the thing, and pixels a metre there. */
    var centre: Vec3 = Vec3.ZERO
        private set
    var scale = 1.0
        private set
    private var dp = 1f
    /** Of the tiles between the same two lines the one that is shown: it stays until another is turned well more to the eye. */
    private val shown = HashMap<Set<Grip.Tint>, Arm>()

    /** The ring's points in the house and on the screen; empty when there is none. */
    var ring: List<Vec3> = emptyList()
        private set
    val ringAt = ArrayList<Offset?>()
    /** Only its two sides are there: a slope's ring, on which up is steeper. */
    var sided = false
        private set

    /** Grows when the gizmo has been laid anew with the camera at rest. */
    var rested by mutableIntStateOf(0)

    /** The handle a finger at [p] takes: the middle, or else the nearest arm along its whole length. */
    fun under(p: Offset, reach: Float): String? {
        var best: Arm? = null
        var least = reach
        for (a in arms) {
            if (!a.seen) continue
            val d = when (a.grip.kind) {
                Grip.Kind.GHOST -> continue
                // What is under the finger is meant before what is beside it: a ball, then a tile, then an arm.
                Grip.Kind.FREE -> apart(p, a.tipAt).let { if (it <= BALL * dp) it - BALLS else it }
                Grip.Kind.FACE -> apart(p, a.footAt).let { if (it <= BALL * dp) it - BALLS else if (a.clear) minOf(it, beside(p, a.footAt, a.tipAt)) else it }
                Grip.Kind.TILE -> if (within(p, a.cornersAt)) -TILES else apart(p, a.tipAt)
                Grip.Kind.RING -> onRing(p)
                // A corner under the finger is meant before the arm beside it.
                Grip.Kind.CORNER -> apart(p, a.tipAt).let { if (it <= BALL * dp) it * 0.3f else it }
                else -> {
                    // A thing's one way has its ball in the middle, whichever way it points: straight at the eye too.
                    val ball = if (a.grip.lone) apart(p, (a.footAt + a.tipAt) / 2f) else Float.MAX_VALUE
                    if (ball <= BALL * dp) ball - BALLS
                    else if (!a.clear && arms.size > 1) ball else beside(p, a.footAt, a.tipAt)
                }
            }
            if (d < least) { least = d; best = a }
        }
        return best?.grip?.handle?.key
    }

    fun arm(key: String): Arm? = arms.firstOrNull { it.grip.handle.key == key }
    fun placeOf(key: String): Offset? = arm(key)?.takeIf { it.seen }?.tipAt

    /** Where in the house a finger at [p] takes the handle [key], and the ring it then goes round. */
    fun hold(key: String, p: Offset): Pair<Vec3, Ring?>? {
        val a = arm(key)?.takeIf { it.seen } ?: return null
        if (a.grip.kind != Grip.Kind.RING) return a.tip to null
        val i = ringAt.indices.minByOrNull { k -> ringAt[k]?.let { apart(it, p) } ?: Float.MAX_VALUE } ?: return null
        val from = ring[i]
        return from to Ring(centre, a.grip.way, from - centre, sided)
    }

    private fun onRing(p: Offset): Float {
        var d = Float.MAX_VALUE
        for (i in ringAt.indices) {
            val a = ringAt[i] ?: continue
            val b = ringAt[(i + 1) % ringAt.size] ?: continue
            d = min(d, beside(p, a, b))
        }
        return d
    }

    /**
     * Lay the gizmo about [middle]. [pull]: the hold whose handle the finger has, or one on its way back; [shift]: how far
     * it stands from where it was taken.
     */
    fun lay(next: List<Grip>, middle: Vec3?, projection: SceneProjection, window: Rect, pull: HandleHold?, shift: Vec3, dp: Float, eye: Vec3? = null) {
        if (next !== grips) { grips = next; arms = next.map(::Arm); shown.clear() }
        this.dp = dp
        ring = emptyList()
        ringAt.clear()
        for (a in arms) a.seen = false
        if (middle == null || next.isEmpty()) return
        val see = Sight { v -> projection.project<Offset?>(v, { null }) { x, y -> Offset(x, y) } }
        val held = pull?.let { arm(it.handle.key) }
        centre = inside(middle, see, window.deflate(min(ARM * 1.04f * dp, min(window.width, window.height) / 2.6f))) ?: return
        scale = AxisSight.scale(see, centre)
        // What is carried takes its gizmo along; an edge that is pulled takes only its arm.
        val carrying = held != null && (held.grip.both?.first ?: held.grip).kind.let { it == Grip.Kind.FREE || it == Grip.Kind.ARROW }
        if (carrying) centre += shift
        val unit = dp / scale
        for (a in arms) {
            val g = a.grip
            if (g.kind == Grip.Kind.TILE) continue
            val long = if (g.own != null) SHORT else if (g.kind == Grip.Kind.GHOST) STUB else ARM
            val base = g.own ?: centre
            a.tip = when (g.kind) { Grip.Kind.FREE -> centre; Grip.Kind.RING -> centre; Grip.Kind.CORNER -> base; else -> base + g.way * (long * unit) }
            a.foot = when {
                g.kind == Grip.Kind.FREE || g.kind == Grip.Kind.RING -> centre
                g.kind == Grip.Kind.CORNER || g.kind == Grip.Kind.FACE -> base
                g.lone -> base - g.way * (long * unit)
                else -> base + g.way * ((if (g.own != null) 3f else INNER) * unit)
            }
            if (a === held && (g.kind == Grip.Kind.SIZE || g.kind == Grip.Kind.CORNER)) a.tip += shift
            if (a === held && g.kind == Grip.Kind.FACE) { a.foot += shift; a.tip += shift }
            // Under a tile both its arms go, each by its own share.
            if (!carrying && held?.grip?.both?.let { it.first === g || it.second === g } == true) a.tip += g.way * (shift dot g.way)
            val foot = see.at(a.foot) ?: continue
            val tip = see.at(a.tip) ?: continue
            a.seen = true
            a.footAt = foot; a.tipAt = tip
            val d = apart(foot, tip)
            a.clear = d > ARM * LEAST_SHARE * dp
            a.out = if (g.kind == Grip.Kind.FREE || g.kind == Grip.Kind.CORNER || d < 0.5f) Offset.Zero else (tip - foot) / d
            if (g.kind == Grip.Kind.RING) {
                sided = g.handle.axes[0].param != "rotation"
                val across = if (abs(g.way.y) > 0.9) Vec3(1.0, 0.0, 0.0) else Vec3(-g.way.z, 0.0, g.way.x).normalized()
                ring = List(ROUND) { k -> centre + Ring.spun(across * (RING * unit), g.way, 2 * PI * k / ROUND) }
                ring.mapTo(ringAt) { v -> if (sided && abs((v - centre).y) > RING * unit * SIDES) null else see.at(v) }
                a.tipAt = ringAt[0] ?: tip
                a.out = (a.tipAt - tip).let { o -> o.getDistance().let { if (it < 0.5f) Offset.Zero else o / it } }
            }
        }
        tiles(see, held, if (carrying) Vec3.ZERO else shift, unit, eye)
    }

    /** The tiles between the arms: of those between the same two lines only the one that is turned to the eye. */
    private fun tiles(see: Sight, held: Arm?, shift: Vec3, unit: Double, eye: Vec3?) {
        val to = eye?.let { (it - centre).normalized() }
        for ((lines, all) in arms.filter { it.grip.kind == Grip.Kind.TILE }.groupBy { a -> a.grip.both!!.let { setOf(it.first.tint, it.second.tint) } }) {
            fun turned(a: Arm) = a.grip.both!!.let { (p, q) -> if (to == null) 0.0 else (p.way dot to) + (q.way dot to) } + if (shown[lines] === a) 0.15 else 0.0
            val a = held?.takeIf { it in all } ?: all.maxByOrNull(::turned) ?: continue
            shown[lines] = a
            val (p, q) = a.grip.both!!
            val by = if (a === held) shift else Vec3.ZERO
            for ((k, s) in TILE.withIndex()) {
                a.corners[k] = centre + p.way * (s.first * unit) + q.way * (s.second * unit) + by
                a.cornersAt[k] = see.at(a.corners[k]) ?: Offset.Unspecified
            }
            if (a.cornersAt.any { it == Offset.Unspecified }) continue
            a.foot = centre
            a.tip = (a.corners[0] + a.corners[2]) * 0.5
            a.tipAt = see.at(a.tip) ?: continue
            a.footAt = a.tipAt
            // Seen from its edge it is a line no finger could aim at; while it is held it stays.
            val u = a.cornersAt[1] - a.cornersAt[0]
            val v = a.cornersAt[3] - a.cornersAt[0]
            a.clear = abs(u.x * v.y - u.y * v.x) > LEAST_TILE * (TILE_OUT - TILE_IN) * (TILE_OUT - TILE_IN) * dp * dp
            a.seen = a.clear || a === held
        }
    }

    /** [p], or the place nearest to it that is in the picture: a gizmo out of sight helps nobody. */
    private fun inside(p: Vec3, see: Sight, window: Rect): Vec3? {
        val o = see.at(p) ?: return null
        val to = Offset(o.x.coerceIn(window.left, max(window.left, window.right)), o.y.coerceIn(window.top, max(window.top, window.bottom)))
        if (apart(o, to) < 0.5f) return p
        val ways = listOf(Vec3(1.0, 0.0, 0.0), Vec3.UP, Vec3(0.0, 0.0, 1.0))
        var at = p
        // The least step in the house that goes that far on the screen; the lens bends it, so a few of them.
        repeat(4) {
            val here = see.at(at) ?: return p
            val j = ways.map { w -> see.at(at + w * 0.05)?.let { (it - here) / 0.05f } ?: return p }
            val a = j.sumOf { (it.x * it.x).toDouble() }; val b = j.sumOf { (it.x * it.y).toDouble() }; val c = j.sumOf { (it.y * it.y).toDouble() }
            val det = a * c - b * b
            if (abs(det) < 1e-6) return p
            val d = to - here
            val u = (d.x * c - d.y * b) / det
            val v = (d.y * a - d.x * b) / det
            for ((i, w) in ways.withIndex()) at += w * (j[i].x * u + j[i].y * v)
        }
        return at
    }

    companion object {
        /** From the middle to an arm's tip, dp. */
        const val ARM = 84f
        const val INNER = 19f
        /** An arm that stands at its own edge. */
        const val SHORT = 50f
        const val BALL = 17f
        const val RING = 72f
        /** An arm that all but points at the eye cannot be aimed at. */
        const val LEAST_SHARE = 0.2f
        /** Points round the ring. */
        const val ROUND = 60
        /** How high the two sides of a slope's ring go, of its radius. */
        const val SIDES = 0.72

        /** A way that cannot be gone. */
        const val STUB = 46f
        /** A tile, from the middle along either of its arms. */
        const val TILE_IN = 27.0
        const val TILE_OUT = 51.0
        private val TILE = listOf(TILE_IN to TILE_IN, TILE_OUT to TILE_IN, TILE_OUT to TILE_OUT, TILE_IN to TILE_OUT)
        private const val LEAST_TILE = 0.24
        private const val BALLS = 1e6f
        private const val TILES = 1e5f

        private fun within(p: Offset, c: Array<Offset>): Boolean {
            var left = 0
            for (i in c.indices) { val a = c[i]; val b = c[(i + 1) % c.size]; if ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x) > 0) left++ }
            return left == 0 || left == c.size
        }

        /** From [p] to the line between [a] and [b]. */
        fun beside(p: Offset, a: Offset, b: Offset): Float {
            val w = b - a
            val l = w.x * w.x + w.y * w.y
            val t = if (l < 1e-3f) 0f else (((p.x - a.x) * w.x + (p.y - a.y) * w.y) / l).coerceIn(0f, 1f)
            return hypot(p.x - a.x - w.x * t, p.y - a.y - w.y * t)
        }
    }
}
