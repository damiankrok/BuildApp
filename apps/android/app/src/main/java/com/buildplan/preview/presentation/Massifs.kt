package com.buildplan.preview.presentation

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What stands out of the cloud sea: karst towers in groups below the island, bigger groups farther out, mountain
 * ranges towards the horizon and two more floating islands in the haze. In span units like [CloudSea].
 *
 * OWNER (1414): the pillars of 1412 were "bubbles without character". Each group here is a handful of sheer towers of
 * different height and girth fused at the foot, carved and broken by the island's own rules ([RockForm]) and wooded on
 * top and on ledges with real leaf cards ([Greenery]). A nearer group has finer triangles.
 */
internal object Massifs {
    enum class Kind { NEAR, MIDDLE, RANGE, ISLAND }

    /** A group: where it stands, how far its foot reaches, how high its highest top is (span units). */
    class Site(val kind: Kind, val x: Double, val z: Double, val foot: Double, val crown: Double, val seed: Int) {
        val distance get() = hypot(x, z)
    }

    private fun h(i: Int) = Scenery.hash01(i)

    /** Nearest first. The bearings are spread by the golden angle, so no quarter of the view is empty. */
    val sites: List<Site> by lazy {
        val out = ArrayList<Site>()
        var k = 0
        fun ring(kind: Kind, count: Int, from: Double, to: Double, turn: Double, foot: (Int, Double) -> Double, crown: (Int, Double) -> Double) {
            var placed = 0; var tries = 0
            while (placed < count && tries++ < 300) {
                k++
                val bearing = turn + placed * 2.399963 + (h(k * 31 + 7) - 0.5) * 0.7
                val d = from + (to - from) * h(k * 17 + 3)
                val x = d * cos(bearing); val z = d * sin(bearing)
                val f = foot(k, d)
                if (d > CloudSea.CAMERA_REACH && d - 1.6 * f < CloudSea.CAMERA_REACH) continue
                if (out.any { hypot(it.x - x, it.z - z) < 1.25 * (it.foot + f) + 0.2 }) continue
                out += Site(kind, x, z, f, crown(k, d), k)
                placed++
            }
        }
        ring(Kind.NEAR, 6, 1.75, 3.9, 0.55, { i, _ -> 0.32 + 0.16 * h(i * 13) }, { i, _ -> 0.62 + 0.62 * h(i * 19 + 1) })
        ring(Kind.MIDDLE, 9, 4.8, 11.0, 1.2, { i, d -> (0.40 + 0.075 * d) * (0.75 + 0.5 * h(i * 13)) }, { i, _ -> 0.75 + 0.5 * h(i * 19 + 1) })
        ring(Kind.MIDDLE, 6, 17.5, 26.0, 0.2, { i, d -> (0.5 + 0.09 * d) * (0.75 + 0.5 * h(i * 13)) }, { i, d -> (1.6 + 0.11 * d) * (0.7 + 0.6 * h(i * 19 + 1)) })
        ring(Kind.ISLAND, 2, 16.5, 20.0, 3.9, { i, _ -> 1.7 + 0.6 * h(i) }, { i, _ -> 3.6 + 0.9 * h(i * 5) })
        ring(Kind.RANGE, 11, 28.0, 66.0, 0.9, { i, d -> (0.17 + 0.09 * h(i * 13)) * d }, { i, d -> (0.105 + 0.075 * h(i * 19 + 1)) * d })
        out.sortedBy { it.distance - it.foot }
    }

    /**
     * Rock and leaves of every group, ordered into parts the camera can cull: the near groups one by one (one that
     * would stand inside a wide plot is left out by itself), the others by bearing. Part k is indices [rockStarts]
     * k until k + 1, and stands clear of an island that reaches no farther than [clear] k spans.
     */
    class Group(val rock: WorldMesh, val leaves: WorldMesh, val rockStarts: IntArray, val leafStarts: IntArray, val clear: DoubleArray)

    private const val BEARINGS = 8

    @Volatile private var made: Group? = null
    /** Let the arrays go once they are packed. */
    fun release() { made = null }
    val all: Group get() = synchronized(this) { made ?: build().also { made = it } }

    private fun build(): Group {
        val single = sites.filter { it.kind == Kind.NEAR }
        val turn = 2 * Math.PI / BEARINGS
        val parts = single.map { listOf(it) } + (0 until BEARINGS).map { b ->
            sites.filter { it.kind != Kind.NEAR && ((kotlin.math.atan2(it.z, it.x) + 2 * Math.PI) % (2 * Math.PI) / turn).toInt().coerceAtMost(BEARINGS - 1) == b }
        }.filter { it.isNotEmpty() }
        // The deck first: every group asks for the height of the cloud at its foot.
        CloudSea.heightAt(0f, 0f)
        val raised = parts.map { group -> group.map { raise(it) }.let { all -> join(all.map { it.first }) to join(all.map { it.second }) } }
        return Group(join(raised.map { it.first }), join(raised.map { it.second }), starts(raised.map { it.first }), starts(raised.map { it.second }),
            DoubleArray(parts.size) { k -> parts[k].minOf { it.distance - it.foot * 1.25 } })
    }

    private fun starts(list: List<WorldMesh>) = IntArray(list.size + 1).also { for (i in list.indices) it[i + 1] = it[i] + list[i].indices.size }

    private fun join(list: List<WorldMesh>): WorldMesh {
        fun cat(of: (WorldMesh) -> FloatArray): FloatArray {
            val out = FloatArray(list.sumOf { of(it).size }); var o = 0
            for (m in list) { val a = of(m); a.copyInto(out, o); o += a.size }
            return out
        }
        val idx = IntArray(list.sumOf { it.indices.size }); var o = 0; var first = 0
        for (m in list) { for (v in m.indices) idx[o++] = v + first; first += m.vertexCount }
        return WorldMesh(cat { it.positions }, cat { it.normals }, cat { it.colours }, cat { it.places }, cat { it.decks }, idx)
    }

    private class Tower(val x: Float, val z: Float, val r: Float, val top: Float, val lx: Float, val lz: Float, val wide: Float, val turn: Float) {
        private val cs = cos(turn); private val sn = sin(turn)
        fun at(px: Float, y: Float, pz: Float): Float {
            val t = (y / top).coerceIn(-0.3f, 1.2f)
            val dx = px - x - lx * y; val dz = pz - z - lz * y
            val a = (dx * cs + dz * sn) / wide; val b = (-dx * sn + dz * cs) * wide
            val across = sqrt(a * a + b * b)
            val s = (1f - t).coerceAtLeast(0f)
            // A tower keeps its girth, a little wider at the foot.
            val w = r * (1f + 0.32f * s)
            // Sheer sides, a rounded crown.
            val up = y - top + 0.55f * w * ((across / w).coerceAtMost(1f)).let { it * it }
            return max(across - w, up)
        }
    }

    private fun raise(site: Site): Pair<WorldMesh, WorldMesh> {
        if (site.kind == Kind.ISLAND) return drift(site)
        if (site.kind == Kind.RANGE) return range(site) to MeshBuilder().build()
        val n = WorldNoise
        val s = site.seed
        // One metre of rock, in spans: larger for the groups farther out, so their forms stay readable.
        val metre = (when (site.kind) { Kind.NEAR -> 0.043; else -> 0.036 + 0.0075 * site.distance }).toFloat()
        val foot = (site.foot / metre).toFloat(); val crown = (site.crown / metre).toFloat()
        val base = CloudSea.heightAt(site.x.toFloat(), site.z.toFloat())
        val low = (-0.75f * CloudSea.cell(site.distance).toFloat() / (1f + site.distance.toFloat() / 80f)) / metre
        val towers = ArrayList<Tower>()
        val count = 3 + (h(s * 3) * 3.4).toInt()
        val spin = (6.28 * h(s * 5)).toFloat()
        for (i in 0 until count) {
            val a = spin + i * 2.399963f
            val out = if (i == 0) 0.12f * foot else foot * (0.38f + 0.5f * n.hash(i, s, 1))
            val share = if (i == 0) 1f else 0.34f + 0.52f * n.hash(i, s, 2)
            val r = foot * (if (i == 0) 0.36f else 0.17f + 0.15f * n.hash(i, s, 3))
            towers += Tower(out * cos(a), out * sin(a), r, crown * share * 0.94f, 0.05f * (n.hash(i, s, 4) - 0.5f), 0.05f * (n.hash(i, s, 5) - 0.5f), 1f + 0.35f * (n.hash(i, s, 8) - 0.5f), a)
        }
        val step = if (site.kind == Kind.NEAR) 1.1f else 1.85f
        val pad = 3f
        val half = foot * 1.25f + pad
        val nx = (2 * half / step).toInt() + 2; val ny = ((crown + 2.2f - low) / step).toInt() + 2
        val solid = Volume(nx, ny, nx)
        val cells = Array(nx) { FloatArray(4) }
        val k0 = 1.5f
        solid.fill { i, j, k ->
            val px = -half + i * step; val y = low + j * step; val pz = -half + k * step
            var d = 9f
            for (t in towers) d = blendMin(d, t.at(px, y, pz), 1.6f)
            if (d < 4.5f && d > -4.5f) d += RockForm.relief(px * k0 + s * 13f, y * k0, pz * k0, cells[k]) / k0
            d
        }
        solid.refine(1.4f) { i, j, k, v -> v + 0.85f * RockForm.blocks(-half + i * step + s * 13f, low + j * step, -half + k * step, cells[k]) }
        solid.tidy()
        val net = solid.surface()
        val verts = net.points.size / 3
        val pos = FloatArray(verts * 3)
        for (v in 0 until verts) {
            pos[v * 3] = (site.x + (-half + net.points[v * 3] * step) * metre).toFloat()
            pos[v * 3 + 1] = (low + net.points[v * 3 + 1] * step) * metre
            pos[v * 3 + 2] = (site.z + (-half + net.points[v * 3 + 2] * step) * metre).toFloat()
        }
        val nor = WorldMesh.smoothNormals(pos, net.indices)
        val col = FloatArray(verts * 4); val decks = FloatArray(verts)
        val out = MeshBuilder(); val g = Greenery(out, s and 255)
        val rgb = FloatArray(3)
        for (v in 0 until verts) {
            val gx = net.points[v * 3]; val gy = net.points[v * 3 + 1]; val gz = net.points[v * 3 + 2]
            val ax = nor[v * 3]; val ay = nor[v * 3 + 1]; val az = nor[v * 3 + 2]
            var light = 1f
            for (q in REACH.indices) {
                val r = REACH[q] / step
                light -= WEIGHT[q] * (1f - solid.sample(gx + ax * r, gy + ay * r, gz + az * r) / REACH[q]).coerceIn(0f, 1.25f)
            }
            val r = 1.1f / step
            val proud = (solid.sample(gx - ax * r, gy - ay * r, gz - az * r) + solid.sample(gx + ax * r, gy + ay * r, gz + az * r)) / 1.1f
            val px = -half + gx * step; val y = low + gy * step; val pz = -half + gz * step
            val patch = n.value(px * 0.17f + s, y * 0.12f, pz * 0.17f)
            val green = max(ramp(0.2f, 0.65f, ay + 0.3f * patch), 0.75f * ramp(0.05f, 0.6f, patch) * ramp(-0.1f, 0.2f, ay))
            val lit = light.coerceIn(0.15f, 1f)
            RockForm.colour(px + s, y, pz, proud * 1.3f, lit, green, rgb)
            col[v * 4] = rgb[0]; col[v * 4 + 1] = rgb[1]; col[v * 4 + 2] = rgb[2]; col[v * 4 + 3] = lit
            val deck = CloudSea.heightAt(pos[v * 3], pos[v * 3 + 2])
            decks[v] = deck
            if (pos[v * 3 + 1] < min(deck, base) - 0.02f) continue
            // Woods on the crowns, shrubs on the ledges: larger and fewer on the farther groups.
            val a = n.hash(v, v shr 8, s)
            val near = site.kind == Kind.NEAR
            val high = ramp(0.3f, 0.95f, y / crown)
            if (ay > 0.42f && a < (if (near) 0.22f + 0.38f * high else 0.30f + 0.4f * high)) {
                val size = (if (near) 0.98f else 1.4f) * (0.75f + 0.75f * n.hash(v, 5, s)) * (if (near) 1.05f else 0.85f)
                val room = CloudSea.CAMERA_CLEARANCE.toFloat() - 0.14f - pos[v * 3 + 1]
                val rr = if (site.distance < CloudSea.CAMERA_REACH) min(size * metre, room * 0.7f) else size * metre
                if (rr > 0.2f * metre) g.bush(pos[v * 3], pos[v * 3 + 1] + rr * 0.45f, pos[v * 3 + 2], rr, rr * 1.05f, if (near) 10 else 6, 0.6f + 0.4f * lit, 0.15f + 0.6f * n.hash(v, 7, s), if (n.hash(v, 8, s) < 0.3f) 0 else 1, deck)
            } else if (near && ay in -0.6f..0.3f && a < 0.05f * high + 0.02f) {
                val l = hypot(ax, az).coerceAtLeast(0.05f)
                g.vine(pos[v * 3] + ax * 0.2f * metre, pos[v * 3 + 1], pos[v * 3 + 2] + az * 0.2f * metre, ax / l, az / l, (1.2f + 3.6f * n.hash(v, 9, s)) * metre, 0.8f * metre, max(0.5f, lit), 0.2f + 0.4f * n.hash(v, 10, s), deck)
            }
        }
        return WorldMesh(pos, nor, col, FloatArray(verts * 2), decks, above(pos, decks, net.indices)) to out.build()
    }

    /** Without what is all inside the cloud: beside a heap that leans it came out of the cloud's flank as a flat grey slab. */
    private fun above(pos: FloatArray, decks: FloatArray, idx: IntArray): IntArray {
        val out = IntArray(idx.size); var n = 0
        for (t in idx.indices step 3) if ((0..2).any { pos[idx[t + it] * 3 + 1] > decks[idx[t + it]] - 0.03f }) for (c in 0..2) out[n++] = idx[t + c]
        return out.copyOf(n)
    }

    /** A line of worn mountains. The nearer ones are drawn on a finer grid. */
    private fun range(site: Site): WorldMesh {
        val metre = (0.004 * site.distance).toFloat()
        val base = CloudSea.heightAt(site.x.toFloat(), site.z.toFloat()).coerceIn(-0.4f, 0.2f) * 0.5f
        return MountainRange((site.foot / metre).toFloat(), (site.crown / metre).toFloat(), site.seed, site.distance < 46)
            .mesh(site.x, site.z, (6.28 * h(site.seed * 5)).toFloat(), metre, base, CloudSea::heightAt)
    }

    /** A floating island far off: the owner's own rock on a rounder plot, coarse, with a wood on it. */
    private fun drift(site: Site): Pair<WorldMesh, WorldMesh> {
        val plot = Plot(PlotShape.CUSTOM, 15.0, 17.0, 12.0, 14.0)
        val made = FloatingIsland.build(plot, 1e6f, 3.7f)
        val k = (site.foot / 16.0).toFloat()
        val turn = (6.28 * h(site.seed)).toFloat(); val c = cos(turn); val s = sin(turn)
        fun place(m: WorldMesh): WorldMesh {
            val p = FloatArray(m.positions.size); val n = FloatArray(p.size)
            for (v in p.indices step 3) {
                p[v] = (site.x + (m.positions[v] * c - m.positions[v + 2] * s) * k).toFloat(); p[v + 1] = (site.crown + m.positions[v + 1] * k).toFloat(); p[v + 2] = (site.z + (m.positions[v] * s + m.positions[v + 2] * c) * k).toFloat()
                n[v] = m.normals[v] * c - m.normals[v + 2] * s; n[v + 1] = m.normals[v + 1]; n[v + 2] = m.normals[v] * s + m.normals[v + 2] * c
            }
            return WorldMesh(p, n, m.colours, m.places, FloatArray(m.vertexCount) { MeshBuilder.NO_CLOUD }, m.indices)
        }
        // A wood on the top, where the owner's island has its lawn.
        val b = MeshBuilder(); val g = Greenery(b, 77)
        for (i in 0 until 46) {
            val a = i * 2.399963f; val r = 12.5f * sqrt((i + 0.5f) / 46f)
            val size = 1.6f + 1.7f * WorldNoise.hash(i, 2, site.seed)
            g.bush(1f + r * cos(a), size * 0.55f, 1f + r * sin(a) * 0.85f, size, size * 1.05f, 6, 0.95f, 0.2f + 0.5f * WorldNoise.hash(i, 3, 1), 1, MeshBuilder.NO_CLOUD)
        }
        return place(made.rock) to join(listOf(place(made.leaves), place(b.build())))
    }

    private val REACH = floatArrayOf(1.1f, 2.6f, 5f)
    private val WEIGHT = floatArrayOf(0.32f, 0.28f, 0.26f)
}
