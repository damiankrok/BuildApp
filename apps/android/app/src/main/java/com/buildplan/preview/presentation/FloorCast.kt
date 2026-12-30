package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.progress.StageSemanticRules
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * OWNER (1425): "zrób strop lany żeby był, bo taki będę chciał w projekcie".
 *
 * A floor of poured concrete on its way: the props and beams that carry it, the boards it is poured on, the edge boards
 * round it and round its stair hole, and the steel that lies in it. Found from the slab of the model itself — its own
 * outline and its own holes, wherever the house has one — and drawn only while the floor is being made. The concrete is
 * the model's slab, which rises from its underside over the steel. Every measure below is a DISPLAY ASSUMPTION; nothing
 * here says how the real floor is to be reinforced.
 */
internal class FloorCast private constructor(
    val id: String,
    /** The floor the props stand on, and the underside of the slab. */
    val foot: Double, val underside: Double, val top: Double,
    val props: BuildSite.Mesh?, val boards: BuildSite.Mesh?, val steel: BuildSite.Mesh?,
    /** Under a roof ([RoofSlab]) the model has no slab of its own: its concrete from above, and what the rooms see of it. */
    val upper: BuildSite.Mesh? = null, val under: BuildSite.Mesh? = null,
    /** It lies on the ground: no props, only boards round its edge (1433). */
    val onGround: Boolean = false,
) {
    val ofRoof: Boolean get() = upper != null

    fun keep(out: KeptBytes.Out) = out.run {
        text(id); double(foot); double(underside); double(top); flag(onGround)
        for (m in listOf(props, boards, steel, upper, under)) maybe(m) { it.keep(this) }
    }

    /** How far each of the works has got, 0..1: the first three are put together piece by piece. */
    data class Frame(val props: Float, val boards: Float, val steel: Float, /** The concrete under a roof. */ val slab: Float = 0f, /** Its underside is a finished ceiling. */ val ceiling: Boolean = false) {
        companion object {
            /** A slab under a roof with its boards struck. */
            fun lying(ceiling: Boolean) = Frame(0f, 0f, 0f, 1f, ceiling)

            /** As it stands while the concrete hardens. */
            val STANDING = Frame(1f, 1f, 1f, 1f)

            /** [ms] after the first prop; null once the boards are struck. [kept]: they stay under the fresh floor. */
            fun at(ms: Long, kept: Boolean): Frame? {
                if (ms >= STRUCK_MS) return if (kept) STANDING else null
                val left = if (kept) 1f else 1f - share((ms - STRIKE_MS) / (STRUCK_MS - STRIKE_MS).toFloat())
                // The steel lies whole and in sight before any concrete comes (OWNER, 1433).
                return Frame(share(ms / 420f) * left, share((ms - 160L) / 440f) * left, if (left < 1f) 0f else share((ms - 480L) / 620f), ease((ms - POUR_MS) / 620f))
            }

            private fun share(t: Float) = t.coerceIn(0f, 1f)
            private fun ease(t: Float) = share(t).let { it * it * (3 - 2 * it) }
        }
    }

    companion object {
        fun kept(from: KeptBytes.In): FloorCast = from.run {
            val id = text(); val foot = double(); val underside = double(); val top = double(); val onGround = flag()
            val m = List(5) { maybe { BuildSite.Mesh.kept(this) } }
            FloorCast(id, foot, underside, top, m[0], m[1], m[2], m[3], m[4], onGround)
        }

        /** When the concrete begins to rise, when it lies level, when the boards are struck and when they are gone. */
        const val POUR_MS = 1_300L
        const val POURED_MS = POUR_MS + 620L
        private const val STRIKE_MS = POURED_MS + 260L
        const val STRUCK_MS = STRIKE_MS + 420L

        private const val PROP_GAP = 1.15
        private const val PROP = 0.06
        private const val BEAM_HALF = 0.04
        private const val BEAM = 0.16
        private const val BOARD = 0.027
        private const val MESH_GAP = 0.20
        private const val BAR = 0.02
        private const val STIRRUP_GAP = 0.30
        /** A sheet of the deck. */
        private const val SHEET = 1.25
        /** How long the pieces of one kind take to be set, seconds. */
        private const val SPAN = 0.5

        /** The poured floors of [scene]: every slab over a storey, and the one that lies on the ground. */
        fun all(scene: ModelScene): List<FloorCast> = scene.objects.filter { it.kind == "slab" && it.hasGeometry }
            .mapNotNull { of(it, scene) }

        /** The concrete under each pitched roof, with what carries it while it hardens: known by the roof's own id. */
        fun underRoofs(slabs: Map<String, RoofSlab>): List<FloorCast> = slabs.map { (id, s) ->
            val upper = s.upper()
            FloorCast(id, s.floor, upper.bounds.min.y, upper.bounds.max.y, s.props(), s.boards(), s.steel(), upper, s.under())
        }

        /** The [steps] of a build with the walls [over] a poured floor raised only once it lies, as on a site. */
        fun between(floors: List<FloorCast>, over: Set<String>, steps: List<Set<String>>): List<Set<String>> {
            val at = steps.indexOfFirst { s -> floors.any { !it.ofRoof && !it.onGround && it.id in s } }
            if (at < 1 || over.isEmpty()) return steps
            return steps.mapIndexed { i, s -> if (i <= at) s - over else s }.let { it.subList(0, at + 1) + listOf(steps[at]) + it.subList(at + 1, it.size) }.filter { it.isNotEmpty() }
        }

        private fun of(slab: SceneObject, scene: ModelScene): FloorCast? {
            val plan = Plan(slab)
            val top = slab.bounds.max.y; val low = slab.bounds.min.y
            if (plan.area < 2.0 || top - low < 0.05) return null
            val onGround = StageSemanticRules.isBaseSlab(slab, scene)
            val foot = if (onGround) low else scene.levels.map { it.elevation }.filter { it < low - 1.2 }.maxOrNull() ?: return null
            val b = slab.bounds
            // From one end of the house to the other, as a deck is laid.
            fun along(p: Vec3) = SPAN * (0.7 * (p.x - b.min.x) / max(b.size.x, 0.1) + 0.3 * (p.z - b.min.z) / max(b.size.z, 0.1))
            val props = BuildSite.Builder(); val boards = BuildSite.Builder(); val steel = BuildSite.Builder()

            // Boards under the whole of it: their upper face is what the steel lies on, the lower one the ceiling below.
            if (!onGround) for (ring in plan.sheets(SHEET)) boards.piece(along(ring[0])) {
                for (i in 1 until ring.size - 1) {
                    val (p, q, r) = listOf(ring[0], ring[i], ring[i + 1])
                    quadless(Vec3(p.x, low - 0.003, p.z), Vec3(q.x, low - 0.003, q.z), Vec3(r.x, low - 0.003, r.z))
                    quadless(Vec3(p.x, low - BOARD, p.z), Vec3(r.x, low - BOARD, r.z), Vec3(q.x, low - BOARD, q.z))
                }
            }
            for (e in plan.edges) {
                val n = max(1, (e.length / (2 * SHEET)).roundToInt())
                for (i in 0 until n) {
                    val u0 = if (i == 0) -0.02 else e.length * i / n; val u1 = e.length * (i + 1) / n + if (i == n - 1) 0.02 else 0.0
                    boards.piece(along(e.a + e.dir * u0)) {
                        box(e.a.x + e.out.x * 0.02, e.a.z + e.out.z * 0.02, e.dir.x, e.dir.z, u0, u1, 0.0135, low - if (onGround) 0.12 else BOARD, top + 0.05)
                        // Out of doors a board on edge stands by its own stakes.
                        if (onGround && e.length > 0.4) { val m = e.a + e.dir * ((u0 + u1) / 2) + e.out * 0.06; box(m.x, m.z, e.dir.x, e.dir.z, -0.025, 0.025, 0.025, low - 0.12, top + 0.02) }
                    }
                }
            }

            // Beams across the shorter way, props under them.
            val alongX = b.size.x <= b.size.z
            val (wide, deep) = if (alongX) b.size.x to b.size.z else b.size.z to b.size.x
            fun at(u: Double, v: Double, y: Double) = if (alongX) Vec3(b.min.x + u, y, b.min.z + v) else Vec3(b.min.x + v, y, b.min.z + u)
            val rows = max(1, floor((deep - 0.8) / PROP_GAP).toInt())
            if (!onGround) for (i in 0..rows) {
                val v = 0.4 + (deep - 0.8) * i / rows
                for ((from, to) in plan.runs(wide) { at(it, v, 0.0) }) {
                    if (to - from < 0.6) continue
                    val a = at(from + 0.05, v, 0.0)
                    boards.piece(along(a)) { box(a.x, a.z, if (alongX) 1.0 else 0.0, if (alongX) 0.0 else 1.0, 0.0, to - from - 0.1, BEAM_HALF, low - BOARD - BEAM, low - BOARD) }
                    val n = max(1, floor((to - from - 0.5) / PROP_GAP).toInt())
                    for (k in 0..n) {
                        val p = at(from + 0.25 + (to - from - 0.5) * k / n, v, 0.0)
                        val head = low - BOARD - BEAM
                        props.piece(along(p)) {
                            bar(Vec3(p.x, foot, p.z), Vec3(p.x, foot + (head - foot) * 0.55, p.z), PROP)
                            bar(Vec3(p.x, foot + (head - foot) * 0.5, p.z), Vec3(p.x, head, p.z), PROP * 0.72)
                            box(p.x, p.z, 1.0, 0.0, -0.07, 0.07, 0.07, foot, foot + 0.012)
                            box(p.x, p.z, 1.0, 0.0, -0.09, 0.09, 0.05, head - 0.02, head)
                        }
                    }
                }
            }

            // The mesh, and round the edge the ring the walls carry.
            val lay = low + min(0.07, (top - low) * 0.3)
            // The bars of one way, then those across them, then the ring.
            fun net(count: Int, line: (Double) -> (Double) -> Vec3, span: Double, y: Double, begin: Double) {
                for (i in 0..count) {
                    val p = line(0.06 + i * MESH_GAP)
                    for ((from, to) in plan.runs(span) { p(it) }) if (to - from > 0.3) steel.piece(begin + 0.28 * i / max(1, count)) {
                        bar(p(from + 0.04).let { Vec3(it.x, y, it.z) }, p(to - 0.04).let { Vec3(it.x, y, it.z) }, BAR)
                    }
                }
            }
            net(((b.size.z - 0.1) / MESH_GAP).toInt(), { z -> { u -> Vec3(b.min.x + u, 0.0, b.min.z + z) } }, b.size.x, lay, 0.0)
            net(((b.size.x - 0.1) / MESH_GAP).toInt(), { x -> { u -> Vec3(b.min.x + x, 0.0, b.min.z + u) } }, b.size.z, lay + BAR, 0.20)
            val crown = top - 0.05
            for (e in plan.edges) {
                if (e.length < 0.5) continue
                fun rim(u: Double, inward: Double, y: Double) = Vec3(e.a.x + e.dir.x * u - e.out.x * inward, y, e.a.z + e.dir.z * u - e.out.z * inward)
                steel.piece(0.34 + 0.35 * along(e.a)) {
                    for (inward in doubleArrayOf(0.05, 0.22)) for (y in doubleArrayOf(lay, crown)) bar(rim(0.03, inward, y), rim(e.length - 0.03, inward, y), BAR * 1.1)
                    val n = max(1, (e.length / STIRRUP_GAP).toInt())
                    for (k in 0..n) {
                        val u = 0.05 + (e.length - 0.1) * k / n
                        bar(rim(u, 0.05, lay), rim(u, 0.05, crown), BAR * 0.7); bar(rim(u, 0.22, lay), rim(u, 0.22, crown), BAR * 0.7)
                        bar(rim(u, 0.05, crown), rim(u, 0.22, crown), BAR * 0.7)
                    }
                }
            }
            return FloorCast(slab.id, foot, low, top, props.build(), boards.build(), steel.build(), onGround = onGround)
        }

        private fun BuildSite.Builder.quadless(a: Vec3, b: Vec3, c: Vec3) {
            val n = ((b - a) cross (c - a)).takeIf { it.length > 1e-9 }?.normalized() ?: return
            val i = vertex(a, n); vertex(b, n); vertex(c, n)
            triangle(i, i + 1, i + 2)
        }
    }

    /** A slab from above: its upper faces, and the edges only one of them has. */
    internal class Plan(slab: SceneObject) {
        class Edge(val a: Vec3, val dir: Vec3, val length: Double, val out: Vec3)

        /** Wound to look up. */
        val faces: List<Triple<Vec3, Vec3, Vec3>>
        val edges: List<Edge>
        val area: Double

        init {
            val p = slab.positions
            val high = slab.bounds.max.y - 0.02
            faces = slab.parts.flatMap { part -> (part.first until part.first + part.count - 2 step 3).mapNotNull { v ->
                val (a, b, c) = (0..2).map { Vec3(p[(v + it) * 3].toDouble(), p[(v + it) * 3 + 1].toDouble(), p[(v + it) * 3 + 2].toDouble()) }
                val n = (b - a) cross (c - a)
                if (n.length < 1e-7 || n.y / n.length < 0.9 || min(a.y, min(b.y, c.y)) < high) null else Triple(a, b, c)
            } }
            area = faces.sumOf { (a, b, c) -> ((b - a) cross (c - a)).length / 2 }
            edges = faces.flatMap { (a, b, c) -> listOf(Triple(a, b, c), Triple(b, c, a), Triple(c, a, b)) }.mapNotNull { (a, b, third) ->
                val d = Vec3(b.x - a.x, 0.0, b.z - a.z)
                if (d.length < 0.02) return@mapNotNull null
                val dir = d.normalized()
                var out = Vec3(-dir.z, 0.0, dir.x)
                if ((third - a) dot out > 0) out = out * -1.0
                val m = (a + b) * 0.5
                // An edge two faces share, however either was cut, has the slab on both its sides.
                if (inside(m.x + out.x * 0.03, m.z + out.z * 0.03)) null else Edge(a, dir, d.length, out)
            }
        }

        /** The slab cut along a net of [side] metres: each piece a ring wound to look up. */
        fun sheets(side: Double): List<List<Vec3>> {
            val x0 = faces.minOf { min(it.first.x, min(it.second.x, it.third.x)) }; val z0 = faces.minOf { min(it.first.z, min(it.second.z, it.third.z)) }
            fun cut(ring: List<Vec3>, keep: (Vec3) -> Double): List<Vec3> = ring.indices.flatMap { i ->
                val a = ring[i]; val b = ring[(i + 1) % ring.size]; val s = keep(a); val t = keep(b)
                listOfNotNull(a.takeIf { s >= 0 }, if ((s >= 0) != (t >= 0)) a + (b - a) * (s / (s - t)) else null)
            }
            return faces.flatMap { (a, b, c) ->
                val xs = listOf(a.x, b.x, c.x); val zs = listOf(a.z, b.z, c.z)
                (floor((xs.min() - x0) / side).toInt()..floor((xs.max() - x0) / side).toInt()).flatMap { i -> (floor((zs.min() - z0) / side).toInt()..floor((zs.max() - z0) / side).toInt()).mapNotNull { k ->
                    val l = x0 + i * side; val f = z0 + k * side
                    cut(cut(cut(cut(listOf(a, b, c)) { it.x - l }) { l + side - it.x }) { it.z - f }) { f + side - it.z }.takeIf { it.size > 2 }
                } }
            }
        }

        fun inside(x: Double, z: Double) = faces.any { (a, b, c) ->
            val s = (b.x - a.x) * (z - a.z) - (b.z - a.z) * (x - a.x)
            val t = (c.x - b.x) * (z - b.z) - (c.z - b.z) * (x - b.x)
            val u = (a.x - c.x) * (z - c.z) - (a.z - c.z) * (x - c.x)
            s >= -1e-9 && t >= -1e-9 && u >= -1e-9 || s <= 1e-9 && t <= 1e-9 && u <= 1e-9
        }

        /** Where a line [span] long runs over the slab. */
        fun runs(span: Double, at: (Double) -> Vec3): List<Pair<Double, Double>> {
            val step = 0.05
            val out = ArrayList<Pair<Double, Double>>()
            var from = -1.0
            val n = (span / step).toInt() + 1
            for (i in 0..n) {
                val u = min(i * step, span)
                val on = i < n && at(u).let { inside(it.x, it.z) }
                if (on && from < 0) from = u
                if (!on && from >= 0) { out += from to u - step; from = -1.0 }
            }
            return out
        }
    }
}
