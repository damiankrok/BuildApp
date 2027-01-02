package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.TangentFrames
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * OWNER (1415): what there is before there is a house. OWNER (1424): "tam naprawdę nie kopie się jak na piwnicę, tylko
 * po obrysie domu … i nie ma tam tylu murowanych elementów, ale więcej betonu." OWNER (1433): "raz się leje i szalowanie
 * jest też szersze, szersze niż cegły."
 *
 * The bare plot, the trenches, the shuttering, the reinforcement in it, the footings poured once between the boards up to
 * the ground slab, the insulation round them and the slab of one scene on one [Plot], in the render frame. Nothing of it is in the model or says anything about the real
 * foundations: a trench runs under each outer wall and each thick inner one, the earth between them stays where it is,
 * and every measure not read from the scene is a DISPLAY ASSUMPTION named below.
 *
 * The trenches are not cut out of the lawn's mesh. [mouth] is a lid nobody sees: drawn after the pit and before
 * everything else, it writes only depth, so ground, grass and the island's rock behind it are not drawn and the pit is.
 * The hole is real to the eye from every side, and the same one works in any look and over any ground.
 *
 * Made once per plot off the UI thread, buffers included.
 */
internal class BuildSite private constructor(
    /** The earth of the whole plot with its clods and its tufts of grass. */
    val ground: Mesh,
    val pit: Mesh?,
    val mouth: Mesh?,
    /** The plot as it was bought: its heaps, its hollows' rims and the weeds on them, over [ground] (OWNER, 1433); it goes down flat when the plot is levelled. */
    val rough: Mesh?,
    /** What was dug out, beside the pit; null where the plot has no room for it. */
    val heap: Mesh?,
    /** Bars and stirrups, made up beforehand and set between the boards whole. */
    val cages: Mesh?,
    /** One pour, from the floor of the trenches to the underside of the slab, wider than any wall on it. */
    val footings: Mesh?,
    /** The boards it is poured between, a panel at a time, with their studs and ties. */
    val shutters: Mesh?,
    /** Hard boards round the outside of the house, once the shuttering is off. */
    val insulation: Mesh?,
    /** For a scene that has no ground slab of its own. */
    val slab: Mesh?,
    val groundY: Double,
    val floorY: Double,
    val footingTop: Double,
    val slabBottom: Double,
    /** The edges of the trenches at the surface: the outer ones turn one way, those round the earth left standing the other. */
    internal val edges: List<List<Vec3>>,
) {
    val meshes get() = listOfNotNull(ground, pit, mouth, rough, heap, cages, footings, shutters, insulation, slab)
    val triangleCount get() = meshes.sumOf { it.indexCount / 3 }

    fun keep(out: KeptBytes.Out) = out.run {
        ground.keep(this)
        for (m in listOf(pit, mouth, rough, heap, cages, footings, shutters, insulation, slab)) maybe(m) { it.keep(this) }
        for (y in doubleArrayOf(groundY, floorY, footingTop, slabBottom)) double(y)
        list(edges) { ring -> list(ring, ::point) }
    }

    /** One draw, ready for the card: position, tangent frame and four bytes the material reads. */
    class Mesh private constructor(
        val positions: FloatArray, val vertexCount: Int, val indexCount: Int, val bounds: Bounds, val vertices: ByteBuffer, val triangles: ByteBuffer,
        /** Of something put together of single pieces: per vertex its own piece's middle and when that is laid, in seconds. */
        val moments: ByteBuffer?,
        /** When the last piece lies. */
        val seconds: Float,
    ) {
        fun keep(out: KeptBytes.Out) = out.run {
            floats(positions); int(indexCount); box(bounds); buffer(vertices); buffer(triangles); maybe(moments, ::buffer); float(seconds)
        }

        companion object {
            const val STRIDE = 24
            /** One piece's way to its place (the `bricks` material's own). */
            const val FLIGHT = 0.42f

            fun of(positions: FloatArray, normals: FloatArray, marks: ByteArray, indices: IntArray, moments: FloatArray? = null): Mesh {
                val count = positions.size / 3
                val vertices = ByteBuffer.allocateDirect(count * STRIDE).order(ByteOrder.nativeOrder())
                val low = DoubleArray(3) { Double.POSITIVE_INFINITY }; val high = DoubleArray(3) { Double.NEGATIVE_INFINITY }
                for (v in 0 until count) {
                    for (c in 0..2) {
                        val p = positions[v * 3 + c]
                        vertices.putFloat(p)
                        low[c] = minOf(low[c], p.toDouble()); high[c] = maxOf(high[c], p.toDouble())
                    }
                    val q = TangentFrames.fromNormal(Vec3(normals[v * 3].toDouble(), normals[v * 3 + 1].toDouble(), normals[v * 3 + 2].toDouble()).normalized())
                    for (c in 0..3) vertices.putShort((q[c] * 32767f).toInt().toShort())
                    vertices.put(marks, v * 4, 4)
                }
                vertices.rewind()
                val triangles = ByteBuffer.allocateDirect(indices.size * 4).order(ByteOrder.nativeOrder()).also { it.asIntBuffer().put(indices) }
                return Mesh(positions, count, indices.size, if (count == 0) Bounds.EMPTY else Bounds(Vec3(low[0], low[1], low[2]), Vec3(high[0], high[1], high[2])), vertices, triangles,
                    moments?.let { m -> ByteBuffer.allocateDirect(m.size * 4).order(ByteOrder.nativeOrder()).also { b -> b.asFloatBuffer().put(m) } },
                    moments?.let { m -> (3 until m.size step 4).maxOf { m[it] } + FLIGHT } ?: 0f)
            }

            fun kept(from: KeptBytes.In): Mesh = from.run {
                val positions = floats(); val indices = int(); val box = box(); val vertices = buffer(); val triangles = buffer(); val moments = maybe(::buffer)
                Mesh(positions, positions.size / 3, indices, box, vertices, triangles, moments, float())
            }
        }
    }

    /** Marks: grass, how loose the earth is (not trodden), light that reaches it, its own tone. */
    internal class Builder {
        val positions = ArrayList<Float>(); val normals = ArrayList<Float>(); val marks = ArrayList<Byte>(); val indices = ArrayList<Int>()
        val size get() = positions.size / 3
        private val moments = ArrayList<Float>()

        /** What [make] adds is one piece, laid at [seconds]. */
        inline fun piece(seconds: Double, make: Builder.() -> Unit) { val from = size; make(); laid(from, seconds) }

        fun laid(from: Int, seconds: Double) {
            if (from == size) return
            still(from)
            val n = size - from
            val c = FloatArray(3) { a -> ((from until size).sumOf { positions[it * 3 + a].toDouble() } / n).toFloat() }
            repeat(n) { for (v in c) moments += v; moments += seconds.toFloat() }
        }

        /** All of it is made up beforehand and comes in one: drawn with the material of single pieces, each of them in its place. */
        fun whole() = apply { still(size) }

        /** Vertices up to [to] that belong to no piece lie there from the start. */
        private fun still(to: Int) { while (moments.size < to * 4) { val v = moments.size / 4; for (a in 0..2) moments += positions[v * 3 + a]; moments += -1f } }

        fun vertex(p: Vec3, n: Vec3, grass: Double = 0.0, loose: Double = 0.0, light: Double = 1.0, tone: Double = 0.5): Int {
            positions += p.x.toFloat(); positions += p.y.toFloat(); positions += p.z.toFloat()
            normals += n.x.toFloat(); normals += n.y.toFloat(); normals += n.z.toFloat()
            for (m in doubleArrayOf(grass, loose, light, tone)) marks += (m.coerceIn(0.0, 1.0) * 255 + 0.5).toInt().toByte()
            return size - 1
        }

        fun triangle(a: Int, b: Int, c: Int) { indices += a; indices += b; indices += c }

        fun quad(a: Vec3, b: Vec3, c: Vec3, d: Vec3) {
            val n = ((b - a) cross (c - a)).normalized()
            val i = vertex(a, n); vertex(b, n); vertex(c, n); vertex(d, n)
            triangle(i, i + 1, i + 2); triangle(i, i + 2, i + 3)
        }

        /** A block along (dx, dz) from its middle line, without its underside. */
        fun box(ax: Double, az: Double, dx: Double, dz: Double, from: Double, to: Double, half: Double, y0: Double, y1: Double) {
            fun at(u: Double, v: Double, y: Double) = Vec3(ax + dx * u - dz * v, y, az + dz * u + dx * v)
            val s = doubleArrayOf(from, to, to, from); val w = doubleArrayOf(-half, -half, half, half)
            for (i in 0..3) { val j = (i + 1) % 4; quad(at(s[j], w[j], y0), at(s[i], w[i], y0), at(s[i], w[i], y1), at(s[j], w[j], y1)) }
            quad(at(s[0], w[0], y1), at(s[3], w[3], y1), at(s[2], w[2], y1), at(s[1], w[1], y1))
        }

        /** A bar from [a] to [b], [thick] square, without its ends. */
        fun bar(a: Vec3, b: Vec3, thick: Double) {
            val d = (b - a).normalized()
            val u = (if (kotlin.math.abs(d.y) > 0.9) Vec3(1.0, 0.0, 0.0) cross d else Vec3.UP cross d).normalized() * (thick / 2)
            val v = (d cross u).normalized() * (thick / 2)
            val c = arrayOf(u + v, v - u, (u + v) * -1.0, u - v)
            for (i in 0..3) { val j = (i + 1) % 4; quad(a + c[i], a + c[j], b + c[j], b + c[i]) }
        }

        /** Every cell of [mask] where [field] is below [limit], as level strips at [y] looking up. */
        fun cover(mask: PlanMask, field: FloatArray, limit: Double, y: Double, light: Double = 1.0, loose: Double = 0.0) {
            val h = mask.step / 2
            for (k in 0 until mask.nz) {
                var i = 0
                while (i < mask.nx) {
                    if (field[k * mask.nx + i] >= limit) { i++; continue }
                    val from = i
                    while (i < mask.nx && field[k * mask.nx + i] < limit) i++
                    val x0 = mask.x(from) - h; val x1 = mask.x(i - 1) + h; val z0 = mask.z(k) - h; val z1 = mask.z(k) + h
                    val a = vertex(Vec3(x0, y, z0), Vec3.UP, light = light, loose = loose); vertex(Vec3(x0, y, z1), Vec3.UP, light = light, loose = loose)
                    vertex(Vec3(x1, y, z1), Vec3.UP, light = light, loose = loose); vertex(Vec3(x1, y, z0), Vec3.UP, light = light, loose = loose)
                    triangle(a, a + 1, a + 2); triangle(a, a + 2, a + 3)
                }
            }
        }

        /** Smooth normals over the vertices from [first] on, from the triangles that share them. */
        fun smooth(first: Int, from: Int) {
            val sum = Array(size - first) { Vec3.ZERO }
            fun p(i: Int) = Vec3(positions[i * 3].toDouble(), positions[i * 3 + 1].toDouble(), positions[i * 3 + 2].toDouble())
            for (t in from until indices.size step 3) {
                val a = indices[t]; val b = indices[t + 1]; val c = indices[t + 2]
                val n = (p(b) - p(a)) cross (p(c) - p(a))
                for (v in intArrayOf(a, b, c)) if (v >= first) sum[v - first] = sum[v - first] + n
            }
            for (i in sum.indices) {
                val n = sum[i].takeIf { it.length > 1e-12 }?.normalized() ?: Vec3.UP
                val v = (first + i) * 3
                normals[v] = n.x.toFloat(); normals[v + 1] = n.y.toFloat(); normals[v + 2] = n.z.toFloat()
            }
        }

        /** Laid out on the level, carried up and down with the ground. */
        fun bend(terrain: Terrain) = apply {
            for (v in 0 until size) {
                val i = v * 3
                val x = positions[i].toDouble(); val z = positions[i + 2].toDouble()
                val n = terrain.lean(Vec3(normals[i].toDouble(), normals[i + 1].toDouble(), normals[i + 2].toDouble()), x, z)
                positions[i + 1] = positions[i + 1] + terrain.at(x, z).toFloat()
                normals[i] = n.x.toFloat(); normals[i + 1] = n.y.toFloat(); normals[i + 2] = n.z.toFloat()
            }
        }

        fun build(): Mesh? = if (indices.isEmpty()) null else
            Mesh.of(positions.toFloatArray(), normals.toFloatArray(), marks.toByteArray(), indices.toIntArray(), if (moments.isEmpty()) null else { still(size); moments.toFloatArray() })
    }

    companion object {
        fun kept(from: KeptBytes.In): BuildSite = from.run {
            val ground = Mesh.kept(this)
            val m = List(9) { maybe { Mesh.kept(this) } }
            val y = DoubleArray(4) { double() }
            BuildSite(ground, m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], m[8], y[0], y[1], y[2], y[3], list { list(::point) })
        }

        /** DISPLAY ASSUMPTIONS, metres: a trench down to where the ground does not freeze, just wide enough to stand boards in. */
        const val DEPTH = 1.0
        const val STRIP_WIDTH = 0.60
        private const val BESIDE = 0.17
        private const val SLOPE = 0.13
        /** An island of earth smaller than this falls in: square metres. */
        private const val LEAST_ISLAND = 1.2
        private const val BOARD = 0.03
        /** A panel of the shuttering, a cage and a board of insulation, along the wall. */
        private const val PANEL = 1.20
        private const val CAGE = 1.80
        private const val HARD = 1.25
        private const val HARD_THICK = 0.08
        private const val STIRRUP_GAP = 0.60
        /** Thicker than in a real cage: thinner than a pixel a bar only glitters (OWNER, 1443). */
        private const val BAR = 0.050
        private const val TIE = 0.036
        /** The boards toward the house first, then those outside. */
        private const val OUTSIDE_AFTER = 0.25
        /** How long the pieces of one kind take to be set round the house, seconds. */
        private const val ROUND = 0.55
        private const val SLAB = 0.28
        private const val LEAST_BEARING = 0.165
        private const val STEP = 0.10
        private const val CLODS = 240
        private const val TUFTS = 34
        private const val WEEDS = 900
        private const val UNDER = 0.11

        fun of(scene: ModelScene, plot: Plot, scenery: Scenery): BuildSite {
            val b = scene.bounds
            val cx = scenery.centreX; val cz = scenery.centreZ
            val groundY = Plot.grade(scene)
            val frames = WallFrame.all(scene)
            val onGround = scene.objects.filter { it.hasGeometry && it.levelId == scene.groundLevelId }
            val walls = onGround.filter { o -> frames[o.id]?.let { it.base < groundY + 0.6 } == true }
            // The slab the scene itself lays on the ground, with whatever it carries out of doors left aside.
            val slabs = onGround.filter { o -> o.kind == "slab" && o.bounds.max.y < groundY + 0.35 }

            val mask = PlanMask.over(b.min.x, b.min.z, b.max.x, b.max.z, 2.4, STEP)
            for (o in walls + slabs) mask.add(o)
            for (o in onGround) if (o.kind == "room") mask.add(o)
            mask.close(0.35)
            val house = mask.signed()
            // How far each cell lies inside the plot.
            val ring = plot.outline()
            fun within(x: Double, z: Double): Double {
                val px = x - cx; val pz = z - cz
                var near = Double.MAX_VALUE
                for (i in ring.indices) {
                    val p = ring[i]; val q = ring[(i + 1) % ring.size]
                    val ex = q.x - p.x; val ez = q.z - p.z
                    val t = (((px - p.x) * ex + (pz - p.z) * ez) / (ex * ex + ez * ez).coerceAtLeast(1e-9)).coerceIn(0.0, 1.0)
                    near = min(near, hypot(px - p.x - ex * t, pz - p.z - ez * t))
                }
                return if (plot.inside(px, pz)) near else -near
            }
            // What the trenches run under: each wall that carries, on past its ends by its strip's own half, so the corners are filled.
            val bearers = walls.map { frames.getValue(it.id) }.filter { w -> (w.exterior || w.thickness >= LEAST_BEARING) && w.length >= 0.4 && w.base <= groundY + 0.35 }
                .map { w -> Strip(w, max(STRIP_WIDTH, w.thickness + 0.2) / 2) }
            val strip = FloatArray(house.size) { c -> val x = mask.x(c % mask.nx); val z = mask.z(c / mask.nx); (bearers.minOfOrNull { it.distance(x, z) } ?: 99.0).toFloat() }
            // Room for a man's boot beside the strip, less where the fence stands closer than that.
            val dug = FloatArray(house.size) { c ->
                val d = strip[c] - BESIDE - SLOPE
                if (d > 0.6) d.toFloat()
                else max(d, 0.14 - within(mask.x(c % mask.nx), mask.z(c / mask.nx))).toFloat()
            }
            fallIn(mask, dug)
            val edges = mask.rings(dug).filter { kotlin.math.abs(PlanMask.area(it)) > 0.6 }.map { rounded(PlanMask.even(it, 0.26)) }

            val floorY = groundY - DEPTH
            val pit = Builder(); val mouth = Builder()
            for (edge in edges) dig(edge, groundY, pit) { x, z -> bearers.minOf { it.distance(x, z) } }
            pit.cover(mask, dug, 0.0, floorY, light = 0.62, loose = 1.0)
            // A hand wider than the trench: the spilled earth of the lip is drawn already and hides the difference.
            mouth.cover(mask, dug, 0.10, groundY + 0.02)

            val slabBottom = slabs.minOfOrNull { it.bounds.min.y } ?: ((walls.minOfOrNull { frames.getValue(it.id).base } ?: groundY) - SLAB)
            // Poured once, up to where the slab lies on it.
            val footingTop = slabBottom - 0.004
            val strips = Builder(); val cages = Builder(); val shutters = Builder(); val hard = Builder()
            fun round(p: Vec3) = ROUND * (kotlin.math.atan2(p.z - cz, p.x - cx) / (2 * PI) + 0.5)
            for (s in bearers) {
                val w = s.wall
                strips.box(w.originX, w.originZ, w.dirX, w.dirZ, s.from, s.to, s.half, floorY - 0.05, footingTop)
                cage(cages, s, floorY, footingTop)
                board(shutters, s, bearers, floorY, footingTop) { p -> round(p) + if (mask.at(house, p.x, p.z) > 0.0) OUTSIDE_AFTER else 0.0 }
                insulate(hard, s, bearers, floorY, footingTop) { p -> mask.at(house, p.x, p.z) > 0.0 }
            }

            val slab = if (slabs.isNotEmpty()) null else Builder().also { s ->
                val top = slabBottom + SLAB - 0.004
                for (o in mask.outlines(house)) {
                    val r = PlanMask.simple(o, 0.09)
                    if (r.size < 3) continue
                    for (i in r.indices) { val q = r[(i + 1) % r.size]; s.quad(q.at(slabBottom), r[i].at(slabBottom), r[i].at(top), q.at(top)) }
                    s.sheet(r.map { it.at(top) })
                }
            }.build()

            val ground = Builder()
            val brow = Brow.of(plot)
            val middle = Vec3(cx, groundY, cz)
            earth(ground, brow, middle)
            // Crumbs where the earth breaks off over the rock.
            for (i in 0 until brow.size step 3) {
                val h = Scenery.hash01(i * 29 + 11)
                if (h > 0.35) clod(ground, brow.rows[1 + (h * 7).toInt() % 3][i] + middle, 0.05 + 0.10 * h * h, i + 5000)
            }
            val trees = scenery.planting.plants.filter { it.kind.tree }.map { Vec3(it.x + cx, groundY, it.z + cz) }
            val drive = Plot.driveway(scene, plot); val driveHalf = Plot.drivewayHalf(scene)
            val piles = ArrayList<Pair<Vec3, Double>>()
            val heap = heap(plot, cx, cz, groundY, piles, scenery.terrain, islands(mask, dug, groundY)) { x, z, r ->
                mask.at(house, x, z) > r + 0.95 && within(x, z) > r + 0.35 && trees.none { hypot(it.x - x, it.z - z) < r + 0.7 } &&
                    (drive?.distanceTo(x, z) ?: 99.0) > r + 1.7 && (scenery.path?.distanceTo(x, z) ?: 99.0) > r + 0.8
            }
            scatter(ground, plot, cx, cz, groundY) { x, z -> mask.at(house, x, z) > 0.95 &&
                // The drive may be paved long before the garden is made.
                (drive?.distanceTo(x, z) ?: 99.0) > driveHalf + 0.2 && piles.none { hypot(it.first.x - x, it.first.z - z) < it.second } }
            val bed = Terrain.bed(scene)
            val rough = rough(cx, cz, plot, groundY) { x, z ->
                // It stays until the garden is made (OWNER, 1434): clear of the pit, the terraces and the drive.
                min(min(bed.clear(x, z) - 0.15, (drive?.distanceTo(x, z) ?: 99.0) - driveHalf - 0.3), min(within(x, z) - 0.25, trees.minOfOrNull { hypot(it.x - x, it.z - z) - 0.2 } ?: 9.0))
            }
            return BuildSite(requireNotNull(ground.bend(scenery.terrain).build()), pit.build(), mouth.build(), rough?.bend(scenery.terrain)?.build(), heap, cages.whole().build(), strips.build(), shutters.build(), hard.whole().build(), slab,
                groundY, floorY, footingTop, slabBottom, edges)
        }

        private fun Vec3.at(y: Double) = Vec3(x, y, z)

        /** How finely the untouched plot is drawn, metres, and its highest heap. */
        private const val ROUGH_STEP = 0.40
        private const val ROUGH_HIGH = 0.52

        /**
         * No plot is ever flat (OWNER, 1433: "nierówności terenu i wyrównanie jako etap"): low heaps a few metres wide
         * with smaller ones on them and weeds over the tops, over the even earth. They die away toward the fence and the
         * trees, [room] metres from either, and between them the even earth itself shows.
         */
        private fun rough(cx: Double, cz: Double, plot: Plot, y: Double, room: (Double, Double) -> Double): Builder? {
            fun soft(x: Double, z: Double, seed: Int): Double {
                val i = kotlin.math.floor(x).toInt(); val k = kotlin.math.floor(z).toInt(); val a = x - i; val b = z - k
                fun h(p: Int, q: Int) = Scenery.hash01((i + p) * 374_761 + (k + q) * 668_265 + seed)
                fun s(t: Double) = t * t * (3 - 2 * t)
                return (h(0, 0) * (1 - s(a)) + h(1, 0) * s(a)) * (1 - s(b)) + (h(0, 1) * (1 - s(a)) + h(1, 1) * s(a)) * s(b)
            }
            val reach = max(max(plot.west, plot.east), max(plot.rear, plot.front)) + 0.5
            val n = (2 * reach / ROUGH_STEP).toInt() + 1
            val high = DoubleArray(n * n) { c ->
                val x = cx - reach + (c % n) * ROUGH_STEP; val z = cz - reach + (c / n) * ROUGH_STEP
                val edge = (room(x, z) / 1.6).coerceIn(0.0, 1.0)
                if (edge <= 0.0) 0.0 else {
                    val h = 0.62 * soft(x * 0.27, z * 0.27, 11) + 0.27 * soft(x * 0.62 + 9, z * 0.62, 23) + 0.11 * soft(x * 1.5, z * 1.5 + 4, 37)
                    (((h - 0.44) / 0.42).coerceAtLeast(0.0)).coerceAtMost(1.0).let { it * (2 - it) } * edge * edge * (3 - 2 * edge) * ROUGH_HIGH
                }
            }
            if (high.none { it > 0.05 }) return null
            val out = Builder()
            val at = IntArray(n * n) { -1 }
            fun corner(c: Int): Int {
                if (at[c] < 0) {
                    val x = cx - reach + (c % n) * ROUGH_STEP; val z = cz - reach + (c / n) * ROUGH_STEP
                    val green = ((soft(x * 0.8, z * 0.8, 61) - 0.42) * 3).coerceIn(0.0, 0.85) * (high[c] / 0.12).coerceAtMost(1.0)
                    // Its rim lies a hair under the even earth, so it has no edge.
                    at[c] = out.vertex(Vec3(x, y + high[c] - 0.012, z), Vec3.UP, grass = green, loose = 0.75 - 0.6 * green, light = 0.78 + 0.22 * (high[c] / ROUGH_HIGH), tone = 0.3 + 0.5 * soft(x, z, 5))
                }
                return at[c]
            }
            for (k in 0 until n - 1) for (i in 0 until n - 1) {
                val c = k * n + i
                if (max(max(high[c], high[c + 1]), max(high[c + n], high[c + n + 1])) <= 0.0) continue
                val a = corner(c); val b = corner(c + 1); val d = corner(c + n); val e = corner(c + n + 1)
                if ((i + k) % 2 == 0) { out.triangle(a, d, e); out.triangle(a, e, b) } else { out.triangle(a, d, b); out.triangle(b, d, e) }
            }
            out.smooth(0, 0)
            // Weeds, thickest on the tops.
            for (s in 0 until WEEDS) {
                val x = cx + (Scenery.hash01(s * 5 + 301) * 2 - 1) * reach; val z = cz + (Scenery.hash01(s * 5 + 302) * 2 - 1) * reach
                val i = ((x - cx + reach) / ROUGH_STEP).toInt(); val k = ((z - cz + reach) / ROUGH_STEP).toInt()
                if (i !in 0 until n - 1 || k !in 0 until n - 1) continue
                val h = min(min(high[k * n + i], high[k * n + i + 1]), min(high[(k + 1) * n + i], high[(k + 1) * n + i + 1]))
                if (h > 0.05 + 0.14 * Scenery.hash01(s * 5 + 303)) weed(out, Vec3(x, y + h - 0.02, z), 0.16 + 0.30 * Scenery.hash01(s * 5 + 304), s)
            }
            return out
        }

        /** A tuft of tall blades, each a leaning triangle seen from both sides. */
        private fun weed(out: Builder, at: Vec3, tall: Double, seed: Int) {
            for (b in 0 until 7) {
                val turn = (b + Scenery.hash01(seed * 17 + b)) * 2 * PI / 7; val long = tall * (0.6 + 0.6 * Scenery.hash01(seed * 23 + b))
                val dx = cos(turn); val dz = sin(turn); val w = 0.016 + 0.05 * tall * 0.4
                val foot = Vec3(at.x + dx * 0.03, at.y, at.z + dz * 0.03)
                val tip = Vec3(at.x + dx * long * 0.55, at.y + long, at.z + dz * long * 0.55)
                val n = Vec3(dx * 0.35, 1.0, dz * 0.35).normalized()
                val l = out.vertex(foot + Vec3(-dz * w, 0.0, dx * w), n, grass = 0.9, light = 0.35)
                val r = out.vertex(foot + Vec3(dz * w, 0.0, -dx * w), n, grass = 0.9, light = 0.35)
                val t = out.vertex(tip, n, grass = 1.0, light = 1.0)
                out.triangle(l, r, t); out.triangle(r, l, t)
            }
        }

        /** An even ring with its corners worn. */
        private fun rounded(ring: List<Vec3>): List<Vec3> {
            var r = ring
            repeat(2) { r = r.indices.map { i -> r[i] * 0.5 + (r[(i + r.size - 1) % r.size] + r[(i + 1) % r.size]) * 0.25 } }
            return r
        }

        /** A flat or nearly flat polygon, looking up. */
        private fun Builder.sheet(ring: List<Vec3>, light: Double = 1.0, loose: Double = 0.0) {
            val first = size
            for (p in ring) vertex(p, Vec3.UP, light = light, loose = loose)
            val faces = try { SceneryShapes.triangles(ring) } catch (e: IllegalStateException) {
                // A worn edge that touches itself: a fan from the middle covers it all the same.
                val middle = ring.fold(Vec3.ZERO, Vec3::plus) * (1.0 / ring.size)
                val m = vertex(middle, Vec3.UP, light = light, loose = loose)
                for (i in ring.indices) triangle(first + (i + 1) % ring.size, first + i, m)
                return
            }
            // `triangles` turns from x to z, which seen from above is clockwise: turned over to look up.
            for ((a, b, c) in faces) triangle(first + a, first + c, first + b)
        }

        /** One wall's strip along it: [half] wide each way, from [from] to [to]. */
        private class Strip(val wall: WallFrame, val half: Double) {
            val from = wall.thickness / 2 - half
            val to = wall.length - from

            fun along(x: Double, z: Double) = (x - wall.originX) * wall.dirX + (z - wall.originZ) * wall.dirZ
            fun aside(x: Double, z: Double) = -(x - wall.originX) * wall.dirZ + (z - wall.originZ) * wall.dirX
            fun at(u: Double, v: Double, y: Double) = Vec3(wall.originX + wall.dirX * u - wall.dirZ * v, y, wall.originZ + wall.dirZ * u + wall.dirX * v)

            /** Metres to the strip in plan: negative inside. */
            fun distance(x: Double, z: Double): Double {
                val a = kotlin.math.abs(along(x, z) - (from + to) / 2) - (to - from) / 2
                val b = kotlin.math.abs(aside(x, z)) - half
                return hypot(max(a, 0.0), max(b, 0.0)) + min(max(a, b), 0.0)
            }

            /** The stretch of the line through [p] along [d] that runs inside the strip, or null. */
            fun crosses(p: Vec3, d: Vec3): Pair<Double, Double>? {
                var lo = -1e9; var hi = 1e9
                for ((o, v, a, b) in listOf(
                    doubleArrayOf(along(p.x, p.z), d.x * wall.dirX + d.z * wall.dirZ, from, to),
                    doubleArrayOf(aside(p.x, p.z), -d.x * wall.dirZ + d.z * wall.dirX, -half, half))) {
                    if (kotlin.math.abs(v) < 1e-6) { if (o < a + 1e-6 || o > b - 1e-6) return null } else {
                        val s = (a - o) / v; val t = (b - o) / v
                        lo = max(lo, min(s, t)); hi = min(hi, max(s, t))
                    }
                }
                return if (hi - lo > 1e-4) lo to hi else null
            }
        }

        /** Earth too small to stand by itself between two trenches is dug away with them. */
        private fun fallIn(mask: PlanMask, dug: FloatArray) {
            val seen = BooleanArray(dug.size)
            val stack = ArrayDeque<Int>()
            for (start in dug.indices) {
                if (seen[start] || dug[start] < 0) continue
                val cells = ArrayList<Int>()
                seen[start] = true; stack.addLast(start)
                while (stack.isNotEmpty()) {
                    val c = stack.removeLast(); cells += c
                    val i = c % mask.nx; val k = c / mask.nx
                    for ((a, b) in listOf(i - 1 to k, i + 1 to k, i to k - 1, i to k + 1)) {
                        if (a !in 0 until mask.nx || b !in 0 until mask.nz) continue
                        val n = b * mask.nx + a
                        if (!seen[n] && dug[n] >= 0) { seen[n] = true; stack.addLast(n) }
                    }
                }
                if (cells.size * mask.step * mask.step < LEAST_ISLAND) for (c in cells) dug[c] = -0.02f
            }
        }

        /** Where a heap fits on the earth left between the trenches: the widest places first, at most three. */
        private fun islands(mask: PlanMask, dug: FloatArray, y: Double): List<Pair<Vec3, Double>> {
            val out = ArrayList<Pair<Vec3, Double>>()
            // How far each cell of an island lies from the nearest trench: its own field, which grows to the island's middle.
            for (c in dug.indices.sortedByDescending { dug[it] }) {
                if (out.size == 3 || dug[c] < 0.55f) break
                val x = mask.x(c % mask.nx); val z = mask.z(c / mask.nx)
                val size = (dug[c] * 0.78).coerceAtMost(1.35)
                if (mask.inside[c] && out.none { hypot(it.first.x - x, it.first.z - z) < it.second + size + 0.5 }) out += Vec3(x, y, z) to size
            }
            return out
        }

        /** Four bars held by stirrups: they stand clear of the boards on every side. */
        private fun cage(out: Builder, s: Strip, floorY: Double, top: Double) {
            val from = s.from + 0.07; val to = s.to - 0.07
            val wide = s.half - 0.08; val low = floorY + 0.07; val high = top - 0.06
            val n = max(1, ((to - from) / CAGE).roundToInt())
            for (c in 0 until n) {
                val a = from + (to - from) * c / n; val b = from + (to - from) * (c + 1) / n
                out.run {
                    for (v in doubleArrayOf(-wide, wide)) for (y in doubleArrayOf(low, high)) bar(s.at(a, v, y), s.at(b, v, y), BAR)
                    val ties = max(1, ((b - a) / STIRRUP_GAP).roundToInt())
                    for (i in 0 until ties) {
                        val u = a + (b - a) * (i + 0.5) / ties
                        bar(s.at(u, -wide, low), s.at(u, wide, low), TIE); bar(s.at(u, -wide, high), s.at(u, wide, high), TIE)
                        bar(s.at(u, -wide, low), s.at(u, -wide, high), TIE); bar(s.at(u, wide, low), s.at(u, wide, high), TIE)
                    }
                }
            }
        }

        /** The stretches of the strip's side at [aside] that no other strip fills. */
        private fun open(s: Strip, all: List<Strip>, from: Double, to: Double, aside: Double): List<Pair<Double, Double>> {
            var open = listOf(from to to)
            val line = s.at(0.0, aside, 0.0); val d = Vec3(s.wall.dirX, 0.0, s.wall.dirZ)
            for (o in all) if (o !== s) o.crosses(line, d)?.let { (a, b) -> open = open.flatMap { (f, t) -> listOf(f to min(t, a), max(f, b) to t).filter { it.second - it.first > 0.09 } } }
            return open
        }

        /** Panels on every open side of the strip, studs and a waler behind them. Nothing lies across the concrete. */
        private fun board(out: Builder, s: Strip, all: List<Strip>, low: Double, top: Double, whenLaid: (Vec3) -> Double) {
            val high = top + 0.05
            fun Builder.beside(u0: Double, u1: Double, v: Double, half: Double, y0: Double, y1: Double) { val p = s.at(0.0, v, 0.0); box(p.x, p.z, s.wall.dirX, s.wall.dirZ, u0, u1, half, y0, y1) }
            for (side in intArrayOf(-1, 1)) {
                // Looked for just outside the strip's own face; out to the far side of the board that comes round the corner.
                val v = side * (s.half + BOARD / 2)
                for ((f, t) in open(s, all, s.from - BOARD, s.to + BOARD, v)) {
                    val n = max(1, kotlin.math.ceil((t - f) / PANEL - 0.15).toInt())
                    for (i in 0 until n) {
                        val a = f + (t - f) * i / n; val b = f + (t - f) * (i + 1) / n
                        out.piece(whenLaid(s.at((a + b) / 2, v, low))) {
                            beside(a + 0.004, b - 0.004, v, BOARD / 2, low, high)
                            val back = side * (s.half + BOARD + 0.03)
                            if (b - a > 0.3) for (u in doubleArrayOf(a + 0.07, (a + b) / 2, b - 0.07)) beside(u - 0.03, u + 0.03, back, 0.03, low, high - 0.03)
                            for (y in doubleArrayOf(low + 0.24, high - 0.20)) beside(a + 0.02, b - 0.02, side * (s.half + BOARD + 0.075), 0.022, y, y + 0.07)
                        }
                    }
                }
            }
            for ((u, p) in ends(s, all)) out.piece(whenLaid(p)) { box(s.at(u, 0.0, 0.0).x, s.at(u, 0.0, 0.0).z, -s.wall.dirZ, s.wall.dirX, -s.half - BOARD, s.half + BOARD, BOARD / 2, low, high) }
        }

        /** Where a strip ends by itself, half a board beyond its end: closed with a board of its own. */
        private fun ends(s: Strip, all: List<Strip>) = listOf(s.from - BOARD / 2 to s.from + 0.02, s.to + BOARD / 2 to s.to - 0.02).mapNotNull { (u, inside) ->
            fun filled(u: Double, give: Double) = s.at(u, 0.0, 0.0).let { p -> all.any { it !== s && it.along(p.x, p.z) in it.from + give..it.to - give && kotlin.math.abs(it.aside(p.x, p.z)) < it.half - give } }
            if (filled(u, 0.0) || filled(inside, 0.005)) null else u to s.at(u, 0.0, 0.0)
        }

        /** Hard boards on the sides that look away from the house, two rows of them in bond. */
        private fun insulate(out: Builder, s: Strip, all: List<Strip>, low: Double, top: Double, outside: (Vec3) -> Boolean) {
            val rows = 2
            for (side in intArrayOf(-1, 1)) {
                val v = side * (s.half + HARD_THICK / 2 + 0.002)
                for ((f, t) in open(s, all, s.from - HARD_THICK, s.to + HARD_THICK, v)) {
                    if (!outside(s.at((f + t) / 2, side * (s.half + 0.25), 0.0))) continue
                    for (row in 0 until rows) {
                        val y0 = low + (top - low) * row / rows; val y1 = low + (top - low) * (row + 1) / rows
                        var a = f; var b = f + if (row % 2 == 0) HARD else HARD / 2
                        while (a < t - 0.02) {
                            if (t - b < 0.2) b = t
                            val p = s.at(0.0, v, 0.0); val u0 = a + 0.005; val u1 = min(b, t) - 0.005
                            out.box(p.x, p.z, s.wall.dirX, s.wall.dirZ, u0, u1, HARD_THICK / 2, y0 + 0.004, y1 - 0.004)
                            a = b; b += HARD
                        }
                    }
                }
            }
        }

        /** One edge of a trench: a worn lip and a wall of earth cut steep, with ledges, down to the floor. */
        private fun dig(edge: List<Vec3>, groundY: Double, pit: Builder, strip: (Double, Double) -> Double) {
            val n = edge.size
            val out = List(n) { i ->
                val d = edge[(i + 1) % n] - edge[(i + n - 1) % n]
                // The outer rings turn from x to z and the others back, so the earth is always on the (dz, −dx) hand.
                Vec3(d.z, 0.0, -d.x).normalized()
            }
            val rows = doubleArrayOf(0.0, 0.06, 0.16, 0.30, 0.46, 0.63, 0.82, 1.0)
            val first = pit.size; val from = pit.indices.size
            fun crest(p: Vec3) = 0.055 + 0.035 * PlanMask.lumps(p.x * 1.7, 3.0, p.z * 1.7)
            // The lip: spilled earth lying on the ground outside, up to the crest.
            for ((i, p) in edge.withIndex()) {
                val q = p + out[i] * (0.26 + 0.12 * PlanMask.lumps(p.x * 1.3, 8.0, p.z * 1.3))
                pit.vertex(q.at(groundY - 0.015), Vec3.UP, loose = 1.0, tone = 0.55)
            }
            for ((r, t) in rows.withIndex()) for ((i, p) in edge.withIndex()) {
                // Stops short of the strip, also where the fence leaves no room.
                val room = (strip(p.x, p.z) - 0.03).coerceAtLeast(0.0)
                val ledge = 0.05 * sin(t * PI) * PlanMask.lumps(p.x * 0.9, t * 5.0, p.z * 0.9)
                val inset = min(SLOPE * (0.75 * t + 0.25 * t * t), room * t) + if (r == 0) 0.0 else min(ledge, room * 0.3)
                val y = if (r == 0) crest(p) else -DEPTH * t + 0.05 * sin(t * PI) * PlanMask.lumps(p.x * 1.1, 11.0 + t * 4, p.z * 1.1)
                pit.vertex((p - out[i] * inset).at(groundY + y), Vec3.UP, loose = 1.0, light = 1.0 - 0.45 * t * t, tone = 0.5 + 0.3 * PlanMask.lumps(p.x * 2.3, t * 9, p.z * 2.3))
            }
            for (r in 0 until rows.size) for (i in 0 until n) {
                val j = (i + 1) % n
                val a = first + r * n + i; val b = first + r * n + j; val c = a + n; val d = b + n
                pit.triangle(a, d, b); pit.triangle(a, c, d)
            }
            pit.smooth(first, from)
        }

        /** The plot itself: earth to its brow and over it, closed underneath. */
        private fun earth(out: Builder, brow: Brow, at: Vec3) {
            val first = out.size
            // Rolling over it crumbles and is no longer trodden.
            // The level part is a net, so that it can be bent; its first points are the edge's.
            for (p in brow.net.points) out.vertex(p + at, Vec3.UP, tone = 0.4 + 0.3 * PlanMask.lumps(p.x * 1.3, 4.0, p.z * 1.3))
            val rolls = out.size
            for ((k, row) in brow.rows.withIndex()) if (k > 0) for ((i, p) in row.withIndex()) out.vertex(p + at, brow.facing[k][i], loose = min(0.7, k * 0.3), tone = 0.4 + 0.3 * PlanMask.lumps(p.x * 1.3, 4.0, p.z * 1.3))
            for ((a, b, c) in brow.net.faces) out.triangle(first + a, first + c, first + b)
            val n = brow.size
            for (k in 1 until brow.rows.size) for (i in 0 until n) {
                val j = (i + 1) % n
                val top = if (k == 1) first else rolls + (k - 2) * n; val low = rolls + (k - 1) * n
                out.triangle(top + i, top + j, low + i); out.triangle(top + j, low + j, low + i)
            }
            val fringe = out.size
            for (p in brow.rows.last()) out.vertex(p + at, Vec3(0.0, -1.0, 0.0), loose = 1.0, light = 0.2)
            for (p in brow.net.points) out.vertex(Vec3(p.x + at.x, at.y - UNDER, p.z + at.z), Vec3(0.0, -1.0, 0.0), loose = 1.0, light = 0.2)
            for (i in 0 until n) { val j = (i + 1) % n; out.triangle(fringe + i, fringe + j, fringe + n + i); out.triangle(fringe + j, fringe + n + j, fringe + n + i) }
            for ((a, b, c) in brow.net.faces) out.triangle(fringe + n + a, fringe + n + b, fringe + n + c)
        }

        private fun heap(plot: Plot, cx: Double, cz: Double, y: Double, piles: MutableList<Pair<Vec3, Double>>, terrain: Terrain, inside: List<Pair<Vec3, Double>>, free: (Double, Double, Double) -> Boolean): Mesh? {
            val out = Builder()
            for (size in doubleArrayOf(2.7, 2.2, 1.7, 1.25)) {
                if (piles.size == 2) break
                val places = ArrayList<Vec3>()
                var x = -plot.west
                while (x < plot.east) {
                    var z = -plot.rear
                    while (z < plot.front) {
                        if (free(x + cx, z + cz, size) && piles.none { hypot(it.first.x - x - cx, it.first.z - z - cz) < it.second + size + 0.4 }) places += Vec3(x + cx, y, z + cz)
                        z += 0.45
                    }
                    x += 0.45
                }
                // Beside the house towards its back: where it hides least of what is being built.
                val at = places.minByOrNull { hypot(it.x - cx, it.z - cz) + 0.35 * (it.z - cz) } ?: continue
                piles += at to size
                mound(out, at, size)
            }
            // And what was thrown up on the earth between the trenches.
            for ((at, size) in inside) mound(out, at, size)
            return out.bend(terrain).build()
        }

        private fun mound(out: Builder, at: Vec3, size: Double) {
            val first = out.size; val from = out.indices.size
            val rings = 9; val sides = 34
            out.vertex(at + Vec3(0.0, 0.5 * size, 0.0), Vec3.UP, loose = 1.0)
            for (r in 1..rings) for (i in 0 until sides) {
                val a = i * 2 * PI / sides
                val t = r.toDouble() / rings
                val wide = size * (0.92 + 0.1 * PlanMask.lumps(cos(a) * 1.6 + at.x, 2.0, sin(a) * 1.6 + at.z)) * (if (cos(a) > 0) 1.0 else 0.9)
                val px = at.x + cos(a) * wide * t; val pz = at.z + sin(a) * wide * t * 0.86
                val h = 0.5 * size * (1 - t * t * (3 - 2 * t)) + 0.13 * (1 - t) * PlanMask.lumps(px * 1.9, 5.0, pz * 1.9) + 0.05 * PlanMask.lumps(px * 5.0, 5.0, pz * 5.0) * (1 - t * t)
                out.vertex(Vec3(px, at.y + if (r == rings) -0.02 else max(0.0, h), pz), Vec3.UP, loose = 1.0, light = 1.0 - 0.18 * t * t, tone = 0.5 + 0.3 * PlanMask.lumps(px * 2, 1.0, pz * 2))
            }
            for (i in 0 until sides) out.triangle(first, first + 1 + (i + 1) % sides, first + 1 + i)
            for (r in 0 until rings - 1) for (i in 0 until sides) {
                val a = first + 1 + r * sides + i; val b = first + 1 + r * sides + (i + 1) % sides
                out.triangle(a, b, b + sides); out.triangle(a, b + sides, a + sides)
            }
            out.smooth(first, from)
            for (k in 0 until 26) {
                val a = k * 2.399963; val r = size * (0.45 + 0.62 * Scenery.hash01(k * 5 + 77))
                val t = r / size
                clod(out, Vec3(at.x + cos(a) * r, at.y + if (t < 0.9) 0.5 * size * (1 - t * t * (3 - 2 * t)) else 0.0, at.z + sin(a) * r * 0.86), 0.06 + 0.13 * Scenery.hash01(k * 11 + 3), k + 900)
            }
        }

        /** Clods over the whole plot, and here and there a tuft of grass left standing. */
        private fun scatter(out: Builder, plot: Plot, cx: Double, cz: Double, y: Double, free: (Double, Double) -> Boolean) {
            fun place(k: Int): Vec3? {
                val x = -plot.west + plot.width * ((0.5 + k * 0.7548776662) % 1.0); val z = -plot.rear + plot.depth * ((0.5 + k * 0.5698402909) % 1.0)
                return if (plot.inside(x, z, 0.35) && free(x + cx, z + cz)) Vec3(x + cx, y, z + cz) else null
            }
            for (k in 0 until CLODS) {
                val h = Scenery.hash01(k * 7 + 5)
                val at = place(k / 4) ?: continue
                // Lumps lie where a shovel dropped them: a few together, one of them larger.
                val a = k * 2.399963; val r = if (k % 4 == 0) 0.0 else 0.10 + 0.34 * Scenery.hash01(k * 3 + 1)
                val p = Vec3(at.x + r * cos(a), at.y, at.z + r * sin(a))
                if (plot.inside(p.x - cx, p.z - cz, 0.35) && free(p.x, p.z)) clod(out, p, if (k % 4 == 0) 0.030 + 0.085 * h * h * h else 0.012 + 0.026 * h, k)
            }
            for (k in 0 until TUFTS) {
                val at = place(k * 3 + 1000) ?: continue
                val blades = 9
                for (j in 0 until blades) {
                    val a = j * 2.399963 + k; val lean = 0.05 + 0.09 * Scenery.hash01(k * 31 + j); val tall = 0.14 + 0.16 * Scenery.hash01(k * 17 + j * 3)
                    val foot = at + Vec3(cos(a) * 0.05, -0.01, sin(a) * 0.05); val across = Vec3(-sin(a), 0.0, cos(a)) * 0.022
                    val tip = foot + Vec3(cos(a) * lean, tall, sin(a) * lean)
                    val n = Vec3(cos(a) * 0.4, 0.9, sin(a) * 0.4).normalized()
                    val i = out.vertex(foot - across, n, grass = 1.0, light = 0.6); out.vertex(foot + across, n, grass = 1.0, light = 0.6); out.vertex(tip, n, grass = 1.0)
                    out.triangle(i, i + 1, i + 2); out.triangle(i, i + 2, i + 1)
                }
            }
        }

        private fun clod(out: Builder, at: Vec3, size: Double, seed: Int) {
            val first = out.size; val from = out.indices.size
            val turn = Scenery.hash01(seed * 3 + 1) * PI; val tone = Scenery.hash01(seed * 13 + 2)
            val flat = 0.55 + 0.3 * Scenery.hash01(seed * 5 + 9)
            for ((i, d) in BALL.withIndex()) {
                val r = size * (0.78 + 0.44 * Scenery.hash01(seed * 41 + i))
                val x = d.x * cos(turn) - d.z * sin(turn); val z = d.x * sin(turn) + d.z * cos(turn)
                out.vertex(Vec3(at.x + x * r, at.y + (d.y * flat + 0.32) * r, at.z + z * r), Vec3.UP, loose = 1.0, light = if (d.y < -0.2) 0.55 else 1.0, tone = tone)
            }
            for (f in FACES.indices step 3) out.triangle(first + FACES[f], first + FACES[f + 1], first + FACES[f + 2])
            out.smooth(first, from)
        }

        internal val BALL: List<Vec3> = run {
            val g = (1 + kotlin.math.sqrt(5.0)) / 2
            listOf(Vec3(-1.0, g, 0.0), Vec3(1.0, g, 0.0), Vec3(-1.0, -g, 0.0), Vec3(1.0, -g, 0.0), Vec3(0.0, -1.0, g), Vec3(0.0, 1.0, g),
                Vec3(0.0, -1.0, -g), Vec3(0.0, 1.0, -g), Vec3(g, 0.0, -1.0), Vec3(g, 0.0, 1.0), Vec3(-g, 0.0, -1.0), Vec3(-g, 0.0, 1.0)).map { it.normalized() }
        }
        internal val FACES = intArrayOf(0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11, 1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8,
            3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9, 4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1)
    }
}
