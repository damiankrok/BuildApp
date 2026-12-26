package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.TangentFrames
import com.buildplan.preview.scene.Visibility
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.min

/** What a piece of the snow lies on, as far as the renderer has to know: it moves with it, or hides with it. */
internal enum class SnowPlace { HOUSE, GROUND, PIT, FENCE, GATE, WICKET }

/** What the plot looks like while the house is in this state. */
internal data class SnowGround(
    /** The garden is laid: its path is there, and with [fence] the drive and everything on the edge of the plot. */
    val lawn: Boolean = true,
    val fence: Boolean = true,
    val pit: Boolean = false,
    val footings: Boolean = false,
    val foundation: Boolean = false,
    /** The slab the site lays for a house that has none of its own. */
    val slab: Boolean = false,
)

/** One draw of snow, ready for the card. */
internal class SnowPart(val place: SnowPlace, sheet: SnowSheet, chosen: IntArray, names: List<String>, over: (Int) -> Boolean = { false }) {
    /** The triangles of one owner, side by side; the plot and the fence have none ("" as an id). */
    class Run(val owner: String, val first: Int, val count: Int, /** On what stands over the lowest storey. */ val over: Boolean = false)

    val vertexCount: Int
    val indices: IntArray
    val runs: List<Run>
    val bounds: Bounds
    val vertices: ByteBuffer
    val triangleCount get() = indices.size / 3

    init {
        val order = chosen.sortedBy { sheet.owners[it] * 2 + if (over(it)) 1 else 0 }
        val moved = IntArray(sheet.vertices) { -1 }
        val back = IntArray(sheet.vertices)
        val whose = ByteArray(sheet.vertices)
        var n = 0
        indices = IntArray(order.size * 3)
        val found = ArrayList<Run>()
        var first = 0
        for ((q, t) in order.withIndex()) {
            for (e in 0..2) {
                val v = sheet.indices[t * 3 + e]
                if (moved[v] < 0) { whose[n] = found.size.coerceAtMost(255).toByte(); back[n] = v; moved[v] = n++ }
                indices[q * 3 + e] = moved[v]
            }
            if (q == order.lastIndex || sheet.owners[order[q + 1]] != sheet.owners[t] || over(order[q + 1]) != over(t)) {
                found += Run(names.getOrElse(sheet.owners[t]) { "" }, first * 3, (q + 1 - first) * 3, over(t))
                first = q + 1
            }
        }
        runs = found
        vertexCount = n
        vertices = ByteBuffer.allocateDirect(n * STRIDE).order(ByteOrder.nativeOrder())
        val lo = FloatArray(3) { Float.MAX_VALUE }; val hi = FloatArray(3) { -Float.MAX_VALUE }
        for (q in 0 until n) {
            val v = back[q]
            for (a in 0..2) { val x = sheet.positions[v * 3 + a]; vertices.putFloat(x); lo[a] = min(lo[a], x); hi[a] = maxOf(hi[a], x) }
            val t = TangentFrames.fromNormal(Vec3(sheet.normals[v * 3].toDouble(), sheet.normals[v * 3 + 1].toDouble(), sheet.normals[v * 3 + 2].toDouble()))
            for (a in 0..3) vertices.putShort((t[a] * 32767f).toInt().toShort())
            for (a in 0..3) vertices.putShort((sheet.ways[v * 4 + a] / WAY).coerceIn(-1f, 1f).times(32767f).toInt().toShort())
            vertices.put((kotlin.math.sqrt(sheet.marks[v * 3] / SnowBody.WIDE.toFloat()).coerceIn(0.02f, 1f) * 255f + 0.5f).toInt().toByte())
            vertices.put((sheet.marks[v * 3 + 1].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
            vertices.put(whose[q])
            vertices.put((sheet.marks[v * 3 + 2].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
        }
        vertices.rewind()
        // Room for the deepest snow and its lips.
        bounds = Bounds(Vec3(lo[0] - 0.3, lo[1] - 0.2, lo[2] - 0.3), Vec3(hi[0] + 0.3, hi[1] + 0.9, hi[2] + 0.3))
    }

    /** A vertex as the material draws it while [depth] metres lie on open ground: the arithmetic of `snow.mat`. */
    fun drawn(v: Int, depth: Double): Vec3 {
        val o = v * STRIDE
        val cap = ((vertices.get(o + 28).toInt() and 255) / 255.0).let { it * it * SnowBody.WIDE }
        val lies = SnowBody.capped(cap, depth)
        fun way(a: Int) = vertices.getShort(o + 20 + a * 2) / 32767.0 * WAY * lies
        return Vec3(vertices.getFloat(o) + way(0), vertices.getFloat(o + 4) + way(1) + way(3), vertices.getFloat(o + 8) + way(2))
    }

    /**
     * Whose snow a line from [from] along [along] meets first: a touch on the snow is a touch on what it lies on. ""
     * is the plot, null a miss.
     */
    fun ownerAt(from: Vec3, along: Vec3, depth: Double): String? {
        var best = Double.MAX_VALUE
        var owner: String? = null
        val points = arrayOfNulls<Vec3>(vertexCount)
        fun at(i: Int) = indices[i].let { v -> points[v] ?: drawn(v, depth).also { points[v] = it } }
        for (r in runs) for (t in r.first until r.first + r.count step 3) {
            // Möller–Trumbore
            val a = at(t); val e = at(t + 1) - a; val f = at(t + 2) - a
            val p = along cross f
            val det = e dot p
            if (kotlin.math.abs(det) < 1e-12) continue
            val s = from - a
            val u = (s dot p) / det
            if (u < 0 || u > 1) continue
            val q = s cross e
            val v = (along dot q) / det
            if (v < 0 || u + v > 1) continue
            val far = (f dot q) / det
            if (far > 1e-6 && far < best) { best = far; owner = r.owner }
        }
        return owner
    }

    companion object {
        /** Position (3 floats), tangent frame (4 shorts), the way of the snow (4 shorts, of [WAY]), cap, light, the number of the owner's run and how level the surface is (4 bytes). */
        const val STRIDE = 32
        /** What a full short of a way means, metres for a metre of depth. The material knows the same number. */
        const val WAY = 4f
    }
}

/**
 * OWNER (1416): "śnieg powinien przykrywać warstwy z rzutu z góry … jakby serio tam była grubsza warstwa śniegu, tak aby
 * się układała i ładnie zaokrąglała i delikatnie może nawet wystawała poza mury". The snow on a house and its plot as
 * real bodies: where the sky sees a surface ([SnowGrid]), smooth and rounded with lips over the edges ([SnowBody]),
 * with loaves on the rails ([SnowRails]).
 *
 * It is made for what stands now — a finished house, bare block walls, an open pit — from the scene's own triangles,
 * so no rule here names a house. Looking into a finished house takes away what lay on the parts taken off and adds
 * nothing: every triangle has its owner ([SnowPart.runs]).
 */
internal class SnowCover private constructor(val parts: List<SnowPart>, private val lawn: Footing?) {
    val triangleCount get() = parts.sumOf { it.triangleCount }

    /** How much of the depth lies on the ground at a place: 0 under a roof, about 1 in the open. */
    fun share(x: Double, z: Double): Float = lawn?.at(x, z) ?: 0f

    /** The ground's snow, half a metre fine: what walks on it has to know. */
    private class Footing(val x0: Double, val z0: Double, val nx: Int, val nz: Int) {
        val share = FloatArray(nx * nz)
        fun cell(x: Double, z: Double): Int {
            val i = Math.floor((x - x0) / CELL).toInt(); val k = Math.floor((z - z0) / CELL).toInt()
            return if (i in 0 until nx && k in 0 until nz) k * nx + i else -1
        }
        fun at(x: Double, z: Double) = cell(x, z).let { if (it < 0) 0f else share[it] }
        companion object { const val CELL = 0.5 }
    }

    companion object {
        const val MOST_TRIANGLES = 150_000
        private const val FINE = 0.045
        private const val FINE_POINTS = 240_000
        private const val COARSE = 0.14
        private const val COARSE_POINTS = 120_000

        /** Never carries snow, or only as loaves: too thin for the grid, or it moves. */
        private fun rail(p: GeometryPart) = p == GeometryPart.RAILING_POST || p == GeometryPart.RAILING_RAIL
        private fun ignored(p: GeometryPart) = p.isRoofModule || when (p) {
            GeometryPart.RAILING_INFILL, GeometryPart.ROOM_FLOOR, GeometryPart.STAIR_PLACEHOLDER, GeometryPart.UNKNOWN_ASSEMBLY,
            GeometryPart.DOOR_HANDLE, GeometryPart.WINDOW_HANDLE -> true
            else -> false
        }
        private fun kind(p: GeometryPart): Byte = when (p) {
            GeometryPart.ROOFLIGHT_GLASS, GeometryPart.ROOFLIGHT_FRAME -> SnowGrid.PANE
            // What opens and shuts throws its snow off.
            GeometryPart.WINDOW_GLASS, GeometryPart.DOOR_GLASS, GeometryPart.DOOR_LEAF, GeometryPart.DOOR_PANEL -> SnowGrid.BARE
            GeometryPart.SLAB -> SnowGrid.SLAB
            else -> SnowGrid.SNOW
        }

        /**
         * The snow on the objects [standing] of [scene]. [garden]: the plot, or null for a house shown without one.
         * [covers]: the tiles, which stand off the roof's plane and reach past it.
         */
        fun of(scene: ModelScene, standing: Set<String>, covers: Collection<RoofCoverBatch>, garden: Garden?, ground: SnowGround = SnowGround()): SnowCover {
            // The bottom of a pit is seen from afar, and its strips and stems are all edges.
            val net = if (ground.pit) 1.45 else 1.0
            val made = make(scene, standing, covers, garden, ground, net)
            // A plan cut up by many bare walls has more edges than a phone wants to draw: once more, on a coarser net.
            return if (made.triangleCount <= MOST_TRIANGLES) made else make(scene, standing, covers, garden, ground, net * 1.25)
        }

        private fun make(scene: ModelScene, standing: Set<String>, covers: Collection<RoofCoverBatch>, garden: Garden?, ground: SnowGround, coarser: Double): SnowCover {
            val objects = scene.objects.filter { it.hasGeometry && it.id in standing }
            val names = objects.map { it.id }
            val plot = garden?.spec?.land
            val lie = garden?.scenery?.terrain ?: Terrain.NONE
            val groundY = garden?.scenery?.groundY ?: 0.0
            val site = garden?.site
            val earth = objects.size; val hollow = earth + 1
            val tiles = covers.associateBy { it.objectId }
            val cx = garden?.scenery?.centreX ?: 0.0; val cz = garden?.scenery?.centreZ ?: 0.0

            fun raster(g: SnowGrid) {
                for ((n, o) in objects.withIndex()) {
                    val cover = tiles[o.id]
                    for (p in o.parts) if (!rail(p.part) && !ignored(p.part)) {
                        val lift = if (cover != null && (p.part == GeometryPart.ROOF || p.part == GeometryPart.ROOF_PLANE)) TILE_LIFT else 0.0
                        g.add(o.positions, p.first, p.count, n, kind(p.part), lift)
                    }
                    if (cover != null) for (t in cover.indices.indices step 3) {
                        val q = cover.positions; val a = cover.indices[t] * 3; val b = cover.indices[t + 1] * 3; val c = cover.indices[t + 2] * 3
                        g.add(q[a].toDouble(), q[a + 1].toDouble(), q[a + 2].toDouble(), q[b].toDouble(), q[b + 1].toDouble(), q[b + 2].toDouble(),
                            q[c].toDouble(), q[c + 1].toDouble(), q[c + 2].toDouble(), n, SnowGrid.SNOW, onlyNew = true)
                    }
                }
                g.bridge()
                if (garden == null || plot == null) return
                fun mesh(m: BuildSite.Mesh?, owner: Int, kind: Byte = SnowGrid.SNOW) {
                    if (m == null) return
                    for (t in 0 until m.indexCount step 3) {
                        val q = m.positions; val a = m.triangles.getInt(t * 4) * 3; val b = m.triangles.getInt(t * 4 + 4) * 3; val c = m.triangles.getInt(t * 4 + 8) * 3
                        g.add(q[a].toDouble(), q[a + 1].toDouble(), q[a + 2].toDouble(), q[b].toDouble(), q[b + 1].toDouble(), q[b + 2].toDouble(),
                            q[c].toDouble(), q[c + 1].toDouble(), q[c + 2].toDouble(), owner, kind)
                    }
                }
                val holes = if (ground.pit && site != null) site.edges else emptyList()
                val flat = g.facet(0f, 0f, earth, SnowGrid.SNOW)
                val brow = Brow.of(plot)
                for (k in 0 until g.nz) {
                    val z = g.z(k)
                    val spans = brow.spans(z - cz)
                    for (i in 0 until g.nx) {
                        val x = g.x(i)
                        if (spans.count { it < x - cx } % 2 == 1 && holes.count { within(it, x, z) } % 2 == 0) g.put(k * g.nx + i, (groundY + lie.at(x, z)).toFloat(),
                            if (lie.level || lie.steep(x, z) < 0.03) flat else g.facet(lie.slopeX(x, z).toFloat(), lie.slopeZ(x, z).toFloat(), earth, SnowGrid.SNOW))
                    }
                }
                // And on over the brow until it falls too steeply, along an evener line than the turf's own.
                val n = brow.size
                val over = List(n) { i ->
                    fun mean(a: DoubleArray) = (-2..2).sumOf { a[(i + it + n) % n] } / 5
                    brow.at(i, 0.92 * mean(brow.roll), 0.56 * mean(brow.hang))
                }
                for (i in 0 until n) {
                    fun up(p: Vec3) = p.y + groundY + lie.at(p.x + cx, p.z + cz)
                    fun lay(a: Vec3, b: Vec3, c: Vec3) = g.add(a.x + cx, up(a), a.z + cz, b.x + cx, up(b), b.z + cz, c.x + cx, up(c), c.z + cz, earth, SnowGrid.SNOW)
                    val j = (i + 1) % n
                    lay(brow.ring[i], brow.ring[j], over[i]); lay(brow.ring[j], over[j], over[i])
                }
                if (ground.pit && site != null) {
                    mesh(site.pit, hollow); mesh(site.heap, earth)
                    if (ground.footings) mesh(site.footings, hollow)
                    if (ground.foundation) mesh(site.foundation, hollow)
                }
                if (ground.slab) mesh(site?.slab, earth, SnowGrid.SLAB)
                if (ground.fence) garden.packed.paving?.let { g.add(it.positions, 0, it.count, earth, SnowGrid.SNOW) }
                if (ground.lawn) garden.scenery.path?.let { a ->
                    // The path as the snow sees it: one low swell, not a row of slabs.
                    val y = groundY + 0.045; val w = Scenery.PATH_WIDTH_M / 2
                    val pieces = if (a.bent || !lie.level) Math.ceil((a.length - 0.15) / 0.5).toInt() else 1
                    for (piece in 0 until pieces) {
                        val from = 0.15 + (a.length - 0.15) * piece / pieces; val to = 0.15 + (a.length - 0.15) * (piece + 1) / pieces
                        val p = a.at(from, -w); val q = a.at(from, w); val r = a.at(to, w); val s = a.at(to, -w)
                        val up = (q.z - p.z) * (r.x - p.x) - (q.x - p.x) * (r.z - p.z) > 0
                        val u = if (up) q else s; val v = if (up) s else q
                        fun high(o: Vec3) = y + lie.at(o.x, o.z)
                        g.add(p.x, high(p), p.z, u.x, high(u), u.z, r.x, high(r), r.z, earth, SnowGrid.SNOW)
                        g.add(p.x, high(p), p.z, r.x, high(r), r.z, v.x, high(v), v.z, earth, SnowGrid.SNOW)
                    }
                }
            }

            val sheet = SnowSheet()
            var box = objects.fold(Bounds.EMPTY) { b, o -> b.union(o.bounds) }
            if (ground.pit && site?.pit != null) box = box.union(site.pit.bounds)
            var lawn: Footing? = null
            var fine: SnowGrid? = null
            if (!box.isEmpty) {
                fine = SnowGrid.over(box.min.x - EDGE, box.min.z - EDGE, box.max.x + EDGE, box.max.z + EDGE, FINE * coarser, FINE_POINTS)
                raster(fine)
                fine.connect()
            }
            // The ground is one wide body, laid from a coarser grid, and with it all that it runs on over: a terrace a
            // hand high, the paving, the heaps. The fine grid says what belongs to it.
            val taken = HashSet<Int>()
            if (garden != null && plot != null) {
                val coarse = SnowGrid.over(cx - plot.west - BROW, cz - plot.rear - BROW, cx + plot.east + BROW, cz + plot.front + BROW, COARSE * coarser, COARSE_POINTS)
                raster(coarse)
                coarse.connect()
                val mine = IntArray((fine?.bodies ?: 0) + 1); val whole = IntArray(mine.size)
                val base = HashMap<Int, IntArray>()
                for (c in 0 until coarse.size) {
                    val name = coarse.label[c]
                    if (name == 0) continue
                    val e = base.getOrPut(name) { IntArray(2) }
                    e[0]++
                    if (coarse.owner(coarse.open(c)) == earth) e[1]++
                }
                if (fine != null) {
                    // Under every point of the fine grid the nearest of the coarse one.
                    for (c in 0 until fine.size) {
                        val name = fine.label[c]
                        if (name == 0) continue
                        whole[name]++
                        val i = Math.round((fine.x(c % fine.nx) - coarse.x0) / coarse.step).toInt(); val k = Math.round((fine.z(c / fine.nx) - coarse.z0) / coarse.step).toInt()
                        val g = if (i in 0 until coarse.nx && k in 0 until coarse.nz) coarse.label[k * coarse.nx + i] else 0
                        if (fine.owner(fine.open(c)) == earth || g != 0 && base.getValue(g)[1] > 0) mine[name]++
                    }
                    for (n in 1 until mine.size) if (mine[n] * 2 > whole[n]) taken += n
                }
                val wanted = HashSet<Int>()
                for ((name, e) in base) if (e[1] > 0) wanted += name
                if (fine != null) {
                    // A piece the fine grid gives to the ground and the coarse one keeps apart: most of its points have to say so,
                    // or a roof would be laid twice for one point at its edge.
                    val shared = HashMap<Int, Int>()
                    for (c in 0 until coarse.size) {
                        val name = coarse.label[c]
                        if (name == 0 || name in wanted) continue
                        val i = Math.round((coarse.x(c % coarse.nx) - fine.x0) / fine.step).toInt(); val k = Math.round((coarse.z(c / coarse.nx) - fine.z0) / fine.step).toInt()
                        if (i in 0 until fine.nx && k in 0 until fine.nz && fine.label[k * fine.nx + i] in taken) shared.merge(name, 1, Int::plus)
                    }
                    for ((name, n) in shared) if (n * 2 > base.getValue(name)[0]) wanted += name
                }
                val feet = Footing(coarse.x0, coarse.z0, (coarse.nx * coarse.step / Footing.CELL).toInt() + 1, (coarse.nz * coarse.step / Footing.CELL).toInt() + 1)
                lay(coarse, sheet, { it in wanted }, open = true) { x, z, rise -> feet.cell(x, z).let { if (it >= 0) feet.share[it] = maxOf(feet.share[it], rise) } }
                lawn = feet
            }
            fine?.let { f -> lay(f, sheet, { it !in taken }, open = false) }

            fun above(x: Double, z: Double): Float {
                val f = fine ?: return SnowGrid.NOTHING
                val i = Math.round((x - f.x0) / f.step).toInt(); val k = Math.round((z - f.z0) / f.step).toInt()
                return if (i in 0 until f.nx && k in 0 until f.nz) f.top[k * f.nx + i] else SnowGrid.NOTHING
            }
            val rails = SnowRails()
            for ((n, o) in objects.withIndex()) for (p in o.parts) if (rail(p.part)) rails.find(o.positions, p.first, p.count, n)
            rails.lay(sheet, ::above)
            val built = sheet.triangles
            val fence = ArrayList<Triple<SnowPlace, Int, Int>>()
            if (garden != null && ground.fence) for ((place, meshes) in listOf(
                SnowPlace.FENCE to listOf(garden.packed.panels, garden.packed.caps), SnowPlace.GATE to listOf(garden.packed.gate), SnowPlace.WICKET to listOf(garden.packed.wicket))) {
                val first = sheet.triangles
                val tops = SnowRails()
                for (m in meshes) if (m != null) tops.find(m.positions, 0, m.count, earth)
                tops.lay(sheet, ::above)
                fence += Triple(place, first, sheet.triangles)
            }

            // One draw for what is always shown together; the plot, the pit and what opens each their own.
            val groups = LinkedHashMap<Pair<SnowPlace, String>, ArrayList<Int>>()
            for (t in 0 until built) {
                val own = sheet.owners[t]
                val key = when {
                    own == hollow -> SnowPlace.PIT to ""
                    own >= earth || own < 0 -> SnowPlace.GROUND to ""
                    else -> SnowPlace.HOUSE to Visibility.classOf(objects[own])
                }
                groups.getOrPut(key) { ArrayList() } += t
            }
            for ((place, a, b) in fence) if (b > a) groups[place to ""] = (a until b).toCollection(ArrayList())
            fun over(t: Int): Boolean {
                val at = objects.getOrNull(sheet.owners[t])?.storey?.at ?: return false
                return (0..2).sumOf { sheet.positions[sheet.indices[t * 3 + it] * 3 + 1].toDouble() } > 3 * at + 0.06
            }
            return SnowCover(groups.map { (key, list) -> SnowPart(key.first, sheet, list.toIntArray(), names, ::over) }, lawn)
        }

        private fun lay(g: SnowGrid, sheet: SnowSheet, wanted: (Int) -> Boolean, open: Boolean, felt: ((Double, Double, Float) -> Unit)? = null) {
            val boxes = arrayOfNulls<IntArray>(g.bodies + 1)
            for (c in 0 until g.size) {
                val i = c % g.nx; val k = c / g.nx
                g.named(c) { name ->
                    val b = boxes[name] ?: intArrayOf(i, k, i, k).also { boxes[name] = it }
                    if (i < b[0]) b[0] = i
                    if (i > b[2]) b[2] = i
                    if (k > b[3]) b[3] = k
                }
            }
            for (name in 1..g.bodies) if (wanted(name)) boxes[name]?.let { SnowBody(g, name, open).lay(sheet, it, felt) }
        }

        private fun within(ring: List<Vec3>, x: Double, z: Double): Boolean {
            var odd = false
            for (i in ring.indices) {
                val a = ring[i]; val b = ring[(i + 1) % ring.size]
                if ((a.z > z) != (b.z > z) && x < a.x + (b.x - a.x) * (z - a.z) / (b.z - a.z)) odd = !odd
            }
            return odd
        }

        /** Room round the house on the fine grid, metres. */
        private const val EDGE = 0.7
        /** Room round the plot for its brow and the lip of snow on it. */
        private const val BROW = Brow.MOST + 0.6
        /** The middle of the tiles' own height over the roof's plane. */
        private const val TILE_LIFT = 0.058
    }
}

/** From the centimetres that lie outside to the metres the picture shows, and how it gets from one to the other. */
internal object SnowShown {
    /**
     * DISPLAY ASSUMPTION: a toy of a house a hand high needs more than its scale to look snowed in, and less than its
     * scale when it is buried. 1 cm is a dusting (1.3 cm shown, in patches), 5 cm thin (6), 20 cm generous (20),
     * 60 cm deep (40). It never falls while the cover grows.
     */
    fun of(cover: Float): Float = if (cover <= 0f) 0f else (MOST * (1 - exp(-cover / 38f)))
    private const val MOST = 0.5f

    /** Below this the snow lies in patches; the material that can leave some out is dearer, so it is drawn with only here. */
    const val PATCHY = 0.05f

    /** How white the rest of the plot is — leaves, rock, clods of earth — while [depth] metres are shown. */
    fun whiteness(depth: Float): Float = (depth / 0.07f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
}

/**
 * The snow growing and melting on screen: it follows what should lie there like a weight on a soft spring that never
 * swings past, a whole usual fall in about five seconds and a few centimetres in two. A finger on the slider only moves
 * the goal, many times a second, and the snow keeps on its way after it. At rest it hands out the same number, so
 * nothing is drawn for it.
 */
internal class SnowFall {
    var depth = 0f
        private set
    private var speed = 0f
    private var goal = 0f
    private var lastMs = 0L

    val resting get() = depth == goal

    fun step(target: Float, nowMs: Long, instant: Boolean): Float {
        val ms = (nowMs - lastMs).coerceIn(0, 50)
        lastMs = nowMs
        goal = target
        if (instant) { depth = goal; speed = 0f }
        if (resting) return depth
        // A long way is taken slowly, the last of it briskly.
        val pull = 2.3f - 1.3f * (kotlin.math.abs(goal - depth) / 0.2f).coerceAtMost(1f)
        var left = ms / 1000f
        while (left > 0f) {
            val t = left.coerceAtMost(0.01f)
            speed += (pull * pull * (goal - depth) - 2f * pull * speed) * t
            depth = (depth + speed * t).coerceAtLeast(0f)
            left -= t
        }
        if (kotlin.math.abs(goal - depth) < 0.0006f && kotlin.math.abs(speed) < 0.004f) { depth = goal; speed = 0f }
        return depth
    }

    /** Straight to nothing: the snow of another state of the house begins anew. */
    fun reset() { depth = 0f; goal = 0f; speed = 0f }
}
