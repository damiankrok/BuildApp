package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.*

/**
 * What a finger moving the fence is drawn to: in line with the house and square to it, a right angle, in line with
 * another corner, as long as another side, and failing all of these whole decimetres. Two at once where two are near.
 * Plain arithmetic in the plan; how near is near ([reach], metres) the screen says.
 */
internal object PlotSnap {
    enum class Kind { HOUSE, SQUARE, LINE, EQUAL, AHEAD, MIDDLE }

    /** A thin line that shows what the place is drawn to. For [Kind.SQUARE] the corner of the right angle is [a]. */
    class Mark(val kind: Kind, val a: Vec3, val b: Vec3)
    /** The place, and what holds it: [held] names it, so that a finger lets go later than it was caught. */
    class Catch<T>(val to: T, val marks: List<Mark> = emptyList(), val held: Set<String> = emptySet())

    private class Locus(val name: String, val kind: Kind, val p: Vec3, val dir: Vec3?, val r: Double, val worth: Double, val mark: (Vec3) -> List<Mark>) {
        fun nearest(q: Vec3) = if (dir != null) p + dir * ((q - p) dot dir) else p + (q - p).normalized() * r
        fun meets(o: Locus): List<Vec3> = when {
            dir != null && o.dir != null -> {
                val det = dir.x * o.dir.z - dir.z * o.dir.x
                if (abs(det) < 0.05) emptyList() else listOf(p + dir * (((o.p.x - p.x) * o.dir.z - (o.p.z - p.z) * o.dir.x) / det))
            }
            dir != null -> {
                val m = nearest(o.p); val h = o.r * o.r - (o.p - m).let { it dot it }
                if (h < 0) emptyList() else listOf(m + dir * sqrt(h), m - dir * sqrt(h))
            }
            o.dir != null -> o.meets(this)
            else -> {
                val v = o.p - p; val d = v.length
                if (d < 1e-6 || d > r + o.r || d < abs(r - o.r)) emptyList() else {
                    val along = (d * d + r * r - o.r * o.r) / (2 * d); val h = sqrt(max(0.0, r * r - along * along))
                    val u = v * (1 / d); val m = p + u * along; val w = Vec3(-u.z, 0.0, u.x) * h
                    listOf(m + w, m - w)
                }
            }
        }
    }

    private val X = Vec3(1.0, 0.0, 0.0)
    private val Z = Vec3(0.0, 0.0, 1.0)
    private fun tenth(v: Double) = round(v * 10) / 10
    private fun hundredth(v: Vec3) = Vec3(round(v.x * 100) / 100, 0.0, round(v.z * 100) / 100)

    /** Corner [i] of [p], wanted at [raw]. */
    fun corner(p: Plot, i: Int, raw: Vec3, reach: Double, held: Set<String> = emptySet()): Catch<Vec3> {
        val a = p.corner(i - 1); val b = p.corner(i + 1)
        val loci = ArrayList<Locus>()
        for ((n, step) in listOf(a to -1, b to 1)) {
            fun line(name: String, kind: Kind, d: Vec3, worth: Double, mark: (Vec3) -> List<Mark> = { q -> listOf(Mark(kind, n, q)) }) { loci += Locus("$name$step", kind, n, d, 0.0, worth, mark) }
            line("x", Kind.HOUSE, X, 0.0)
            line("z", Kind.HOUSE, Z, 0.0)
            val far = p.corner(i + 2 * step)
            val d = (n - far).normalized()
            line("square", Kind.SQUARE, Vec3(-d.z, 0.0, d.x), 0.10) { q -> listOf(Mark(Kind.SQUARE, n, q), Mark(Kind.SQUARE, n, far)) }
            line("on", Kind.LINE, d, 0.10) { q -> listOf(Mark(Kind.LINE, far, q)) }
            for (k in p.corners.indices) {
                // The two sides that meet here change with it.
                if (k == i || k == (i - 1).mod(p.corners.size)) continue
                val long = p.length(k)
                loci += Locus("as$k$step", Kind.EQUAL, n, null, long, 0.35) { q -> listOf(Mark(Kind.EQUAL, n, q), Mark(Kind.EQUAL, p.corner(k), p.corner(k + 1))) }
            }
        }
        loci += Locus("thales", Kind.SQUARE, (a + b) * 0.5, null, (a - b).length / 2, 0.05) { q -> listOf(Mark(Kind.SQUARE, q, a), Mark(Kind.SQUARE, q, b)) }
        for (k in p.corners.indices) if (k != i && k != (i + 1) % p.corners.size && k != (i - 1).mod(p.corners.size)) for ((n, d) in listOf("x" to X, "z" to Z)) {
            val q = p.corner(k)
            loci += Locus("$n@$k", Kind.LINE, q, d, 0.0, 0.25) { at -> listOf(Mark(Kind.LINE, q, at)) }
        }
        fun near(l: Locus) = (l.nearest(raw) - raw).length / (if (l.name in held) LET_GO else 1.0)
        val close = loci.map { it to near(it) }.filter { it.second < reach }.sortedBy { it.second + it.first.worth * reach }.take(7)
        // Two at once.
        var best: Triple<Vec3, Locus, Locus>? = null
        var least = Double.MAX_VALUE
        for ((n, x) in close.withIndex()) for (y in close.drop(n + 1)) for (q in x.first.meets(y.first)) {
            val off = (q - raw).length / (if (x.first.name in held && y.first.name in held) LET_GO else 1.0)
            val cost = off + (x.first.worth + y.first.worth) * reach
            if (off < reach * 1.3 && cost < least && (q - a).length > 0.4 && (q - b).length > 0.4) { least = cost; best = Triple(q, x.first, y.first) }
        }
        best?.let { (q, x, y) ->
            // Whatever else passes through the same place is shown with them.
            val all = (listOf(x, y) + close.map { it.first }.filter { (it.nearest(q) - q).length < 1e-4 }).distinctBy { it.name }
            return Catch(q, all.flatMap { it.mark(q) }, all.mapTo(HashSet()) { it.name })
        }
        close.firstOrNull()?.let { (l, _) ->
            val on = l.nearest(raw)
            // Along the line the nearest side keeps a whole number of decimetres.
            val from = if ((on - a).length < (on - b).length) listOf(a, b) else listOf(b, a)
            val q = from.firstNotNullOfOrNull { n -> l.meets(Locus("", Kind.LINE, n, null, tenth((on - n).length), 0.0) { emptyList() }).minByOrNull { (it - on).length }?.takeIf { (it - on).length < 0.12 } } ?: on
            return Catch(q, l.mark(q), setOf(l.name))
        }
        fun ring(n: Vec3) = Locus("", Kind.LINE, n, null, tenth((raw - n).length), 0.0) { emptyList() }
        return Catch(ring(a).meets(ring(b)).minByOrNull { (it - raw).length }?.takeIf { (it - raw).length < 0.15 } ?: hundredth(raw))
    }

    /** Side [side] of [p] pushed across itself by [raw] metres; [clear]: how far it stands from the house now. */
    fun side(p: Plot, side: Int, raw: Double, clear: Double, reach: Double, held: Set<String> = emptySet()): Catch<Double> {
        val whole = tenth(clear + raw) - clear
        if (p.round) return Catch(whole)
        val at = p.corner(side); val out = p.away(side); val u = p.along(side); val end = p.corner(side + 1)
        class Stop(val name: String, val m: Double, val worth: Double, val marks: List<Mark>)
        val stops = ArrayList<Stop>()
        stops += Stop("back", 0.0, 0.0, emptyList())
        for (k in p.corners.indices) if (k != side && k != (side + 1) % p.corners.size) {
            val q = p.corner(k); val m = (q - at) dot out
            val from = at + out * m; val to = end + out * m
            stops += Stop("@$k", m, 0.0, listOf(Mark(Kind.LINE, q, if ((from - q).length > (to - q).length) from else to)))
        }
        // The neighbours grow and shrink with it.
        for ((n, grow) in listOf(side - 1 to (p.along(side - 1) dot out), side + 1 to -(p.along(side + 1) dot out))) if (abs(grow) > 0.12) for (k in p.corners.indices) {
            if (k == side || k == n.mod(p.corners.size)) continue
            val m = (p.length(k) - p.length(n)) * grow
            val a = (if (n < side) at + p.along(n) * (m / grow) else end); val b = if (n < side) p.corner(n) else p.corner(side + 2)
            stops += Stop("=$k$grow", m, 0.3, listOf(Mark(Kind.EQUAL, b, if (n < side) a else end - p.along(n) * (m / grow)), Mark(Kind.EQUAL, p.corner(k), p.corner(k + 1))))
        }
        val best = stops.filter { abs(it.m - raw) < reach * (if (it.name in held) LET_GO else 1.0) }.minByOrNull { abs(it.m - raw) + it.worth * reach }
        return if (best == null) Catch(whole) else Catch(best.m, best.marks, if (best.marks.isEmpty()) emptySet() else setOf(best.name))
    }

    /** An opening wanted [raw] along its side: straight ahead of its door ([ahead], null as a place), the middle of the side, whole decimetres. */
    fun opening(p: Plot, raw: PlotOpening, ahead: PlotOpening?, reach: Double, held: Set<String> = emptySet()): Catch<PlotOpening?> {
        val pace = if (p.round) (p.width + p.depth) / 4 else 1.0
        fun near(at: Double, name: String) = abs(at - raw.at) * pace < reach * (if (name in held) LET_GO else 1.0)
        if (ahead != null && ahead.side == raw.side && near(ahead.at, "ahead")) return Catch(null, emptyList(), setOf("ahead"))
        if (p.round) return Catch(raw)
        val long = p.length(raw.side)
        if (near(long / 2, "middle")) return Catch(PlotOpening(raw.side, Plot.grid(long / 2)), listOf(Mark(Kind.MIDDLE, p.corner(raw.side), p.corner(raw.side + 1))), setOf("middle"))
        return Catch(PlotOpening(raw.side, tenth(raw.at)))
    }

    private const val LET_GO = 1.7
}
