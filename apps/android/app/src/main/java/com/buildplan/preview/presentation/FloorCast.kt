package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.progress.StageSemanticRules
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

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
) {
    val ofRoof: Boolean get() = upper != null

    /** How far each of the works has got, 0..1. */
    data class Frame(val props: Float, val boards: Float, val steel: Float, /** The concrete under a roof. */ val slab: Float = 0f, /** Its underside is a finished ceiling. */ val ceiling: Boolean = false) {
        companion object {
            /** A slab under a roof with its boards struck. */
            fun lying(ceiling: Boolean) = Frame(0f, 0f, 0f, 1f, ceiling)

            /** As it stands while the concrete hardens. */
            val STANDING = Frame(1f, 1f, 1f, 1f)

            /** [ms] after the first prop; null once the boards are struck. [kept]: they stay under the fresh floor. */
            fun at(ms: Long, kept: Boolean): Frame? {
                if (ms >= STRUCK_MS) return if (kept) STANDING else null
                val gone = if (kept) 0f else ease((ms - STRIKE_MS) / (STRUCK_MS - STRIKE_MS).toFloat())
                return Frame(ease(ms / 340f) * (1 - gone), ease((ms - 200L) / 300f) * (1 - gone), ease((ms - 430L) / 320f) * (1 - gone), ease((ms - POUR_MS) / 620f))
            }

            private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        }
    }

    companion object {
        /** When the concrete begins to rise, when it lies level, when the boards are struck and when they are gone. */
        const val POUR_MS = 760L
        const val POURED_MS = POUR_MS + 620L
        private const val STRIKE_MS = POURED_MS + 260L
        const val STRUCK_MS = STRIKE_MS + 340L

        private const val PROP_GAP = 1.15
        private const val PROP = 0.06
        private const val BEAM_HALF = 0.04
        private const val BEAM = 0.16
        private const val BOARD = 0.027
        private const val MESH_GAP = 0.20
        private const val BAR = 0.02
        private const val STIRRUP_GAP = 0.30

        /** The poured floors of [scene]: every slab over a storey, none that lies on the ground. */
        fun all(scene: ModelScene): List<FloorCast> = scene.objects.filter { it.kind == "slab" && it.hasGeometry && !StageSemanticRules.isBaseSlab(it, scene) }
            .mapNotNull { of(it, scene) }

        /** The concrete under each pitched roof, with what carries it while it hardens: known by the roof's own id. */
        fun underRoofs(slabs: Map<String, RoofSlab>): List<FloorCast> = slabs.map { (id, s) ->
            val upper = s.upper()
            FloorCast(id, s.floor, upper.bounds.min.y, upper.bounds.max.y, s.props(), s.boards(), s.steel(), upper, s.under())
        }

        /** The [steps] of a build with the walls [over] a poured floor raised only once it lies, as on a site. */
        fun between(floors: List<FloorCast>, over: Set<String>, steps: List<Set<String>>): List<Set<String>> {
            val at = steps.indexOfFirst { s -> floors.any { !it.ofRoof && it.id in s } }
            if (at < 1 || over.isEmpty()) return steps
            return steps.mapIndexed { i, s -> if (i <= at) s - over else s }.let { it.subList(0, at + 1) + listOf(steps[at]) + it.subList(at + 1, it.size) }.filter { it.isNotEmpty() }
        }

        private fun of(slab: SceneObject, scene: ModelScene): FloorCast? {
            val plan = Plan(slab)
            val top = slab.bounds.max.y; val low = slab.bounds.min.y
            if (plan.area < 2.0 || top - low < 0.05) return null
            val foot = scene.levels.map { it.elevation }.filter { it < low - 1.2 }.maxOrNull() ?: return null
            val b = slab.bounds
            val props = BuildSite.Builder(); val boards = BuildSite.Builder(); val steel = BuildSite.Builder()

            // Boards under the whole of it: their upper face is what the steel lies on, the lower one the ceiling below.
            for ((p, q, r) in plan.faces) {
                boards.quadless(Vec3(p.x, low - 0.003, p.z), Vec3(q.x, low - 0.003, q.z), Vec3(r.x, low - 0.003, r.z))
                boards.quadless(Vec3(p.x, low - BOARD, p.z), Vec3(r.x, low - BOARD, r.z), Vec3(q.x, low - BOARD, q.z))
            }
            for (e in plan.edges) boards.box(e.a.x + e.out.x * 0.02, e.a.z + e.out.z * 0.02, e.dir.x, e.dir.z, -0.02, e.length + 0.02, 0.0135, low - BOARD, top + 0.05)

            // Beams across the shorter way, props under them.
            val alongX = b.size.x <= b.size.z
            val (wide, deep) = if (alongX) b.size.x to b.size.z else b.size.z to b.size.x
            fun at(u: Double, v: Double, y: Double) = if (alongX) Vec3(b.min.x + u, y, b.min.z + v) else Vec3(b.min.x + v, y, b.min.z + u)
            val rows = max(1, floor((deep - 0.8) / PROP_GAP).toInt())
            for (i in 0..rows) {
                val v = 0.4 + (deep - 0.8) * i / rows
                for ((from, to) in plan.runs(wide) { at(it, v, 0.0) }) {
                    if (to - from < 0.6) continue
                    val a = at(from + 0.05, v, 0.0)
                    boards.box(a.x, a.z, if (alongX) 1.0 else 0.0, if (alongX) 0.0 else 1.0, 0.0, to - from - 0.1, BEAM_HALF, low - BOARD - BEAM, low - BOARD)
                    val n = max(1, floor((to - from - 0.5) / PROP_GAP).toInt())
                    for (k in 0..n) {
                        val p = at(from + 0.25 + (to - from - 0.5) * k / n, v, 0.0)
                        val head = low - BOARD - BEAM
                        props.bar(Vec3(p.x, foot, p.z), Vec3(p.x, foot + (head - foot) * 0.55, p.z), PROP)
                        props.bar(Vec3(p.x, foot + (head - foot) * 0.5, p.z), Vec3(p.x, head, p.z), PROP * 0.72)
                        props.box(p.x, p.z, 1.0, 0.0, -0.07, 0.07, 0.07, foot, foot + 0.012)
                        props.box(p.x, p.z, 1.0, 0.0, -0.09, 0.09, 0.05, head - 0.02, head)
                    }
                }
            }

            // The mesh, and round the edge the ring the walls carry.
            val lay = low + min(0.07, (top - low) * 0.3)
            fun net(count: Int, line: (Double) -> (Double) -> Vec3, span: Double, y: Double) {
                for (i in 0..count) {
                    val p = line(0.06 + i * MESH_GAP)
                    for ((from, to) in plan.runs(span) { p(it) }) if (to - from > 0.3)
                        steel.bar(p(from + 0.04).let { Vec3(it.x, y, it.z) }, p(to - 0.04).let { Vec3(it.x, y, it.z) }, BAR)
                }
            }
            net(((b.size.z - 0.1) / MESH_GAP).toInt(), { z -> { u -> Vec3(b.min.x + u, 0.0, b.min.z + z) } }, b.size.x, lay)
            net(((b.size.x - 0.1) / MESH_GAP).toInt(), { x -> { u -> Vec3(b.min.x + x, 0.0, b.min.z + u) } }, b.size.z, lay + BAR)
            val crown = top - 0.05
            for (e in plan.edges) {
                if (e.length < 0.5) continue
                fun rim(u: Double, inward: Double, y: Double) = Vec3(e.a.x + e.dir.x * u - e.out.x * inward, y, e.a.z + e.dir.z * u - e.out.z * inward)
                for (inward in doubleArrayOf(0.05, 0.22)) for (y in doubleArrayOf(lay, crown)) steel.bar(rim(0.03, inward, y), rim(e.length - 0.03, inward, y), BAR * 1.1)
                val n = max(1, (e.length / STIRRUP_GAP).toInt())
                for (k in 0..n) {
                    val u = 0.05 + (e.length - 0.1) * k / n
                    steel.bar(rim(u, 0.05, lay), rim(u, 0.05, crown), BAR * 0.7); steel.bar(rim(u, 0.22, lay), rim(u, 0.22, crown), BAR * 0.7)
                    steel.bar(rim(u, 0.05, crown), rim(u, 0.22, crown), BAR * 0.7)
                }
            }
            return FloorCast(slab.id, foot, low, top, props.build(), boards.build(), steel.build())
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
