package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What carries one box onto another: every axis scaled and moved by itself, about the origin of the scene. */
data class Stretch(val sx: Float, val sy: Float, val sz: Float, val tx: Float, val ty: Float, val tz: Float) {
    fun of(p: Vec3): Vec3 = Vec3(p.x * sx + tx, p.y * sy + ty, p.z * sz + tz)

    /** This after [m], a column-major 4×4. */
    fun after(m: FloatArray): FloatArray = FloatArray(16) { i ->
        val w = m[i / 4 * 4 + 3]
        when (i % 4) { 0 -> sx * m[i] + tx * w; 1 -> sy * m[i] + ty * w; 2 -> sz * m[i] + tz * w; else -> m[i] }
    }

    companion object {
        private const val THIN_M = 1e-4
        private const val SAME_M = 5e-4

        /** Null when they are the same to half a millimetre. */
        fun between(own: Bounds, shown: Bounds): Stretch? {
            if ((own.min - shown.min).length < SAME_M && (own.max - shown.max).length < SAME_M) return null
            fun s(a: Double, b: Double, c: Double, d: Double) = if (b - a < THIN_M) 1.0 else max(d - c, 1e-3) / (b - a)
            val x = s(own.min.x, own.max.x, shown.min.x, shown.max.x)
            val y = s(own.min.y, own.max.y, shown.min.y, shown.max.y)
            val z = s(own.min.z, own.max.z, shown.min.z, shown.max.z)
            return Stretch(x.toFloat(), y.toFloat(), z.toFloat(), (shown.min.x - own.min.x * x).toFloat(), (shown.min.y - own.min.y * y).toFloat(), (shown.min.z - own.min.z * z).toFloat())
        }
    }
}

/**
 * The house on its way from one shape to the next while it is edited. The engine answers in steps — an answer to the
 * finger now and then, a new house once it has lifted. What is drawn follows them on springs: every thing has a box it is
 * seen in, and that box goes softly to where the thing belongs now. A thing pulled, let go of, refused, typed anew or
 * taken back never jumps; what is new springs up in its place, what is taken away sinks into it.
 *
 * Of the picture only: the shapes are the compiler's, the box merely carries the mesh of one of them. All springs obey the
 * same law, so what met before and meets after meets on the way too.
 */
internal class HouseFlow {
    private class Spring(val at: DoubleArray) {
        val speed = DoubleArray(6)
        var goal: DoubleArray = at
        var still = false
    }

    private val springs = HashMap<String, Spring>()
    private var scene: ModelScene? = null
    private var leaving: Set<String> = emptySet()

    /** Something is on its way: a frame is wanted. */
    var running = false
        private set

    fun clear() {
        springs.clear()
        scene = null
        leaving = emptySet()
        running = false
    }

    /**
     * Where everything belongs in this frame: in [house] as [live] has it, the thing in hand having gone [gone]; what is
     * [parting] goes away. [flat]: the open storey seen from above, where heights are cut and go nowhere.
     */
    fun aim(house: ModelScene, live: LiveHouse?, gone: Vec3, parting: Set<String>, flat: Boolean) {
        val before = scene
        if (before !== house) {
            if (before != null && before.key == house.key) turn(before, house) else springs.clear()
            scene = house
        }
        leaving = parting
        val made = live?.made.orEmpty()
        for (o in made) if (!o.bounds.isEmpty) to(o.id, numbers(o.bounds, live!!.lead(o.id, gone)), flat) { house.objectById(o.id)?.takeIf { it.hasGeometry }?.let { numbers(it.bounds) } ?: seed(o) }
        if (live != null) for (id in live.moved.keys) house.boxed(id)?.let { o -> to(id, numbers(o.bounds, live.place(id, gone)), flat) { numbers(o.bounds) } }
        for (id in parting) house.boxed(id)?.let { o -> to(id, seed(o), flat) { numbers(o.bounds) } }
        val held = HashSet<String>(parting)
        made.mapTo(held) { it.id }
        live?.let { held += it.moved.keys }
        val done = ArrayList<String>()
        for ((id, s) in springs) if (id !in held) {
            val o = house.boxed(id)
            if (o == null) { done += id; continue }
            if (s.still && s.goal.contentEquals(numbers(o.bounds))) done += id else to(id, numbers(o.bounds), flat) { s.at }
        }
        done.forEach(springs::remove)
        running = springs.values.any { !it.still }
    }

    private fun ModelScene.boxed(id: String): SceneObject? = objectById(id)?.takeIf { it.hasGeometry && !it.bounds.isEmpty }

    private inline fun to(id: String, goal: DoubleArray, flat: Boolean, from: () -> DoubleArray) {
        val s = springs.getOrPut(id) { Spring(from().copyOf()) }
        if (flat) for (i in HEIGHTS) { s.at[i] = goal[i]; s.speed[i] = 0.0 }
        if (!s.goal.contentEquals(goal) || s.at === s.goal) { s.goal = goal; s.still = false }
        if (!s.still && s.near()) { goal.copyInto(s.at); s.speed.fill(0.0); s.still = true }
    }

    private fun Spring.near() = at.indices.all { abs(at[it] - goal[it]) < 4e-4 && abs(speed[it]) < 6e-3 }

    /** Another house stands now: what it has in another place or size sets out from where it was seen. */
    private fun turn(from: ModelScene, to: ModelScene) {
        val pair = halves(from, to)
        springs.keys.removeAll { to.boxed(it) == null || it in pair }
        for (o in to.objects) {
            if (!o.hasGeometry || o.bounds.isEmpty || o.id in springs || o.id in pair) continue
            val was = from.boxed(o.id)
            if (was == null) springs[o.id] = Spring(seed(o))
            else if (was.bounds != o.bounds) springs[o.id] = Spring(numbers(was.bounds))
        }
    }

    /** The thing just let go of settles: it gives a little under its own weight, a window springs in its opening. */
    fun land(id: String) {
        val o = scene?.boxed(id) ?: return
        val s = springs.getOrPut(id) { Spring(numbers(o.bounds)) }
        s.still = false
        if (ObjectLift.kindOf(o.parts.map { it.part }) == LiftKind.POP) for (i in 0..2) { s.speed[i] -= POP_SPEED; s.speed[i + 3] += POP_SPEED }
        else s.speed[4] -= LAND_SPEED
        running = true
    }

    /** [held]: a finger is on it, and it is to keep up; else it swings a little past its place and comes back. */
    fun step(ms: Double, held: Boolean) {
        val w = if (held) HELD else FREE
        val c = 2.0 * w * if (held) 1.0 else SWING
        var left = min(ms, 64.0) / 1000.0
        while (left > 1e-6) {
            val dt = min(left, 0.004)
            for ((id, s) in springs) if (!s.still) {
                // What goes away goes at once and does not come back from it.
                val stiff = if (id in leaving) AWAY else w
                val damp = if (id in leaving) 2.0 * AWAY else c
                for (i in 0..5) {
                    s.speed[i] += ((s.goal[i] - s.at[i]) * stiff * stiff - s.speed[i] * damp) * dt
                    s.at[i] += s.speed[i] * dt
                }
            }
            left -= dt
        }
    }

    /** Everything is where it belongs, without a movement. */
    fun arrive() {
        for (s in springs.values) { s.goal.copyInto(s.at); s.speed.fill(0.0); s.still = true }
        running = false
    }

    /** What carries the mesh with the box [own], drawn for [id], to where it is seen; null when it is at home. */
    fun stretch(id: String, own: Bounds): Stretch? = springs[id]?.at?.let { Stretch.between(own, box(it)) }

    /** The box [id] is seen in while it is not simply where the house has it. */
    fun seen(id: String): Bounds? = springs[id]?.at?.let(::box)

    /** The things of the standing house that are not at home. */
    fun astray(): Map<String, Stretch> {
        val house = scene ?: return emptyMap()
        if (springs.isEmpty()) return emptyMap()
        val out = HashMap<String, Stretch>(springs.size)
        for (id in springs.keys) house.boxed(id)?.let { o -> stretch(id, o.bounds)?.let { out[id] = it } }
        return out
    }

    /** All that is leaving is as good as gone. */
    fun gone(ids: Set<String>): Boolean = ids.all { id ->
        val o = scene?.boxed(id) ?: return@all true
        val s = springs[id] ?: return@all false
        s.at[4] - s.at[1] < (o.bounds.max.y - o.bounds.min.y) * 0.28
    }

    companion object {
        /** How stiff they are, per second: under a finger, let go, on their way out. */
        private const val HELD = 34.0
        private const val FREE = 17.0
        private const val AWAY = 24.0
        /** Under one they swing past their place, a twentieth of the way. */
        private const val SWING = 0.69
        private const val LAND_SPEED = 1.1
        private const val POP_SPEED = 0.45
        private const val INSIDE_M = 0.05
        private val HEIGHTS = intArrayOf(1, 4)

        private fun numbers(b: Bounds, by: Vec3 = Vec3.ZERO) =
            doubleArrayOf(b.min.x + by.x, b.min.y + by.y, b.min.z + by.z, b.max.x + by.x, b.max.y + by.y, b.max.z + by.z)

        // On the way over its place a box may be told inside out for a moment.
        private fun box(n: DoubleArray) = Bounds(Vec3(min(n[0], n[3]), min(n[1], n[4]), min(n[2], n[5])), Vec3(max(n[0], n[3]), max(n[1], n[4]), max(n[2], n[5])))

        /** What a thing springs from and sinks into: joinery the middle of its opening, all else its own foot. */
        private fun seed(o: SceneObject): DoubleArray {
            val b = o.bounds
            val pops = ObjectLift.kindOf(o.parts.map { it.part }) == LiftKind.POP
            val wide = if (pops) 0.12 else 0.94
            val c = b.center
            val half = (b.max - b.min) * 0.5
            val y0 = if (pops) c.y - half.y * wide else b.min.y
            val y1 = if (pops) c.y + half.y * wide else b.min.y + half.y * 0.04
            return doubleArrayOf(c.x - half.x * wide, y0, c.z - half.z * wide, c.x + half.x * wide, y1, c.z + half.z * wide)
        }

        /** What is no more in [to] and goes away before the eyes; not a half that has only been joined to its other one. */
        fun leavers(from: ModelScene, to: ModelScene): Set<String> {
            val pair = halves(from, to)
            return from.objects.mapNotNullTo(HashSet()) { o -> o.id.takeIf { o.hasGeometry && !o.bounds.isEmpty && it !in pair && to.objectById(it)?.hasGeometry != true } }
        }

        /** A thing cut in two or made whole again is the same thing to the eye: none of its parts comes, goes or stretches. */
        internal fun halves(from: ModelScene, to: ModelScene): Set<String> {
            val out = HashSet<String>()
            fun parted(whole: ModelScene, parts: ModelScene) {
                val fresh = parts.objects.filter { it.hasGeometry && !it.bounds.isEmpty && whole.objectById(it.id)?.hasGeometry != true }
                if (fresh.isEmpty()) return
                for (o in whole.objects) {
                    if (!o.hasGeometry || o.bounds.isEmpty || parts.objectById(o.id)?.bounds == o.bounds) continue
                    val kind = o.parts.firstOrNull()?.part ?: continue
                    val mine = fresh.filter { f -> f.parts.firstOrNull()?.part == kind && f.kind == o.kind && inside(f.bounds, o.bounds) }
                    if (mine.isNotEmpty()) { out += o.id; mine.mapTo(out) { it.id } }
                }
            }
            parted(from, to)
            parted(to, from)
            return out
        }

        private fun inside(a: Bounds, b: Bounds): Boolean = a.min.x > b.min.x - INSIDE_M && a.min.y > b.min.y - INSIDE_M && a.min.z > b.min.z - INSIDE_M &&
            a.max.x < b.max.x + INSIDE_M && a.max.y < b.max.y + INSIDE_M && a.max.z < b.max.z + INSIDE_M
    }
}
