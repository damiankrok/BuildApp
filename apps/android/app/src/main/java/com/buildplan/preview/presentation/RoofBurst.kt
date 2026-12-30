package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.*

/**
 * OWNER (1416): "jak będzie dachówka podskakiwać, a będzie na niej śnieg, to powinna wyrzucać takie elementy śniegu …
 * podobnie z mgiełką wodną przy opadach deszczu". What the tiles' wave throws off one roof: pieces of snow, crumbs and
 * powder, or fine spray when it rains.
 *
 * Everything a piece will ever do is settled here, once per roof: the tile it leaves, the moment the crest reaches that
 * tile, how it is thrown, where it comes down on the slope, how long it slides, when it leaves the eaves and where it
 * ends. The vertex stage only evaluates those few numbers at the wave's clock ([at] is the same arithmetic), so a burst
 * costs one uniform a frame and nothing at rest.
 */
internal class RoofBurst private constructor(val cloud: Cloud, val bounds: Bounds) {
    val wind get() = cloud.wind

    /** What a wave throws: [CHUNKS] are solid, [POWDER] and [SPRAY] are soft and drawn blended. */
    enum class Kind { CHUNKS, POWDER, SPRAY }

    /**
     * The pieces in the order they are drawn: any first share of them is an even thinning of all, so a gentle wave
     * draws fewer indices of the same buffer.
     */
    class Cloud(val kind: Kind, val wind: Vec3, val pieces: FloatArray, val starts: IntArray, val vertices: ByteBuffer, val indices: ByteBuffer, val vertexCount: Int) {
        val count get() = pieces.size / FIELDS
        val indexCount get() = starts.last()
        /** Seconds from the start of the wave until the last piece has gone. */
        val lasts = (0 until count).maxOfOrNull { pieces[it * FIELDS + BORN] + pieces[it * FIELDS + END] }?.plus(FADE_S) ?: 0f

        fun field(i: Int, f: Int) = pieces[i * FIELDS + f]
        /** The indices that draw the first [share] of the pieces. */
        fun drawn(share: Float) = starts[(count * share.coerceIn(0f, 1f)).roundToInt()]

        /** Where piece [i] is [t] seconds after the wave set off; its birthplace before it is born. */
        fun at(i: Int, t: Float): Vec3 {
            val o = i * FIELDS
            val p = Vec3(pieces[o].toDouble(), pieces[o + 1].toDouble(), pieces[o + 2].toDouble())
            val v = Vec3(pieces[o + 4].toDouble(), pieces[o + 5].toDouble(), pieces[o + 6].toDouble())
            val n = Vec3(pieces[o + 12].toDouble(), pieces[o + 13].toDouble(), pieces[o + 14].toDouble())
            val solid = kind == Kind.CHUNKS
            return path(wind, p, v, pieces[o + 7].toDouble(), if (solid) 1.0 else n.y, if (solid) n else null,
                pieces[o + 8].toDouble(), pieces[o + 9].toDouble(), (t - pieces[o + BORN]).toDouble().coerceIn(0.0, pieces[o + END].toDouble()))
        }
    }

    /** One wave's share of its roof's buffers: snow or water, how many solid and soft pieces, and how large they are. */
    data class Dose(val snow: Boolean, val solid: Float, val soft: Float, val size: Float)

    companion object {
        /** Numbers a piece: P(3) born · V(3) drag · down slid end size · N(3) seed. For a soft piece N is (which, weight, growth). */
        const val FIELDS = 16
        const val BORN = 3
        const val DOWN = 8
        const val SLID = 9
        const val END = 10
        const val SIZE = 11
        const val STRIDE = 72

        const val MOST_PIECES = 640
        const val MOST_CRUMBS = 1500
        const val MOST_VEILS = 170
        const val MOST_DROPS = 900
        const val MOST_MISTS = 60

        /** How long a piece takes to go once it has landed. */
        const val FADE_S = 0.22f
        const val GRAVITY = 9.81
        /** The air the light pieces drift with goes the wave's way, along the ridge: never into a wall under the eaves. */
        const val WIND = 1.5
        /** What a slope gives a sliding piece, after friction, and what it keeps of its speed when it comes down. */
        const val SLIDE = 6.0
        const val KEPT = 0.7

        /**
         * What a wave throws in [weather] off a roof as wet as [wet] with [lying] metres of snow drawn on it: which kinds,
         * how many of them and how large. Null for a dry roof, and while the snow has not come down on it yet.
         */
        fun dose(weather: HouseWeather, wet: Float, touched: Boolean, lying: Float = SnowShown.of(weather.cover)): Dose? {
            if (lying > TRACE_M) {
                val deep = ((lying - TRACE_M) / (USUAL_M - TRACE_M)).coerceIn(0f, 1f)
                val more = ((lying - USUAL_M) / (SnowShown.of(HouseWeather.MOST_COVER) - USUAL_M)).coerceIn(0f, 1f)
                // A dusting holds no pieces: only powder flies off it, and a few crumbs.
                // OWNER (1422): the deeper it lies, the more of it comes down, and in larger lumps.
                val solid = (0.05f + 0.55f * deep + 0.40f * more) * (if (lying < DUSTING_M) 0.4f else 1f)
                val size = 0.32f + 0.56f * deep + 0.42f * more
                val soft = 0.32f + 0.42f * deep + 0.26f * more
                // The house's own wave only ruffles the snow, as the layer itself shows it: some powder and a few small lumps.
                return if (touched) Dose(true, solid, soft, size) else Dose(true, solid * SnowWaves.IDLE * 0.5f, soft * SnowWaves.IDLE, size * 0.6f)
            }
            if (weather.cover > 0f || weather.falls != Falling.RAIN && wet <= 0.35f) return null
            val rain = (wet * (0.45f + 0.55f * weather.fall)).coerceIn(0f, 1f)
            return if (rain > 0.05f) Dose(false, 0f, if (touched) rain else rain * 0.55f, if (touched) 1f else 0.9f) else null
        }

        /** Metres of snow as drawn (`SnowShown`): less is a trace, less than the second a dusting, the third is what twenty centimetres show. */
        const val TRACE_M = 0.004f
        const val DUSTING_M = 0.027f
        private val USUAL_M = SnowShown.of(HouseWeather.USUAL_COVER)

        /** Where a thrown piece is [t] seconds after it left: the air drags it towards its falling speed. */
        fun flight(wind: Vec3, p: Vec3, v: Vec3, k: Double, weight: Double, t: Double): Vec3 {
            val e = (1 - exp(-k * t)) / k
            val end = falling(wind, k, weight)
            return p + (v - end) * e + end * t
        }

        private fun falling(wind: Vec3, k: Double, weight: Double) = wind * (k / (k + 1.5)) + Vec3(0.0, -GRAVITY * weight / k, 0.0)
        private fun speed(wind: Vec3, v: Vec3, k: Double, weight: Double, t: Double) = falling(wind, k, weight).let { it + (v - it) * exp(-k * t) }

        /** Down the slope with normal [n]. */
        private fun down(n: Vec3) = Vec3(n.x * n.y, n.y * n.y - 1.0, n.z * n.y).normalized()

        /** Thrown until [t1], sliding on the slope [n] until [t2], then falling again. */
        fun path(wind: Vec3, p: Vec3, v: Vec3, k: Double, weight: Double, n: Vec3?, t1: Double, t2: Double, t: Double): Vec3 {
            if (t <= t1 || n == null) return flight(wind, p, v, k, weight, t)
            val on = flight(wind, p, v, k, weight, t1)
            val hit = speed(wind, v, k, weight, t1)
            val d = down(n)
            val side = n cross d
            val along = max(0.35, (hit dot d) * KEPT)
            val across = (hit dot side) * KEPT * 0.5
            val s = min(t, t2) - t1
            val off = on + d * (along * s + 0.5 * SLIDE * s * s) + side * (across * s)
            if (t <= t2) return off
            return flight(wind, off, d * (along + SLIDE * s) + side * across, k, weight, t - t2)
        }

        /** The moment, seconds after the wave set off, when its crest crosses ([x], [z]). */
        fun crossing(roof: Bounds, x: Double, z: Double): Double {
            // The crest only ever comes nearer, bend and all, so halving finds the one crossing.
            var a = 0.0
            var b = 1.0
            repeat(24) {
                val m = (a + b) / 2
                if (RoofRipple.crest(roof, x, z, RoofRipple.front(roof, m.toFloat()).toDouble()) < 0) a = m else b = m
            }
            return (a + b) / 2 * RoofRipple.DURATION_MS / 1000.0
        }

        /** Both clouds of a snowy roof, or the one of a wet one; empty when [id] carries no covering. */
        fun of(scene: ModelScene, id: String, tiles: RoofCoverBatch, groundY: Double, snow: Boolean): List<RoofBurst> {
            val roof = scene.objectById(id) ?: return emptyList()
            if (tiles.tileCount == 0) return emptyList()
            val land = Landing(scene, id, groundY)
            val sowing = Sowing(roof.bounds, tiles, land)
            return if (snow) {
                val solids = sowing.chunks()
                listOf(finish(Kind.CHUNKS, sowing.wind, solids), finish(Kind.POWDER, sowing.wind, sowing.powder(solids)))
            } else listOf(finish(Kind.SPRAY, sowing.wind, sowing.spray()))
        }

        /** Pieces that something else than a roof throws ([SnowSweep]): each [FIELDS] numbers. */
        fun thrown(kind: Kind, wind: Vec3, pieces: List<FloatArray>): RoofBurst = finish(kind, wind, pieces)

        private fun finish(kind: Kind, wind: Vec3, pieces: List<FloatArray>): RoofBurst {
            val all = FloatArray(pieces.size * FIELDS)
            for ((i, p) in pieces.withIndex()) p.copyInto(all, i * FIELDS)
            val cloud = if (kind == Kind.CHUNKS) solid(wind, all) else soft(kind, wind, all)
            var box = Bounds.EMPTY
            for (i in 0 until cloud.count) {
                val born = cloud.field(i, BORN)
                for (s in 0..8) box = box.union(Bounds.around(cloud.at(i, born + cloud.field(i, END) * s / 8f)))
            }
            return RoofBurst(cloud, if (pieces.isEmpty()) box else box.padded(1.8))
        }

        // ---------------------------------------------------------------------------------------------------------------
        // Shapes
        // ---------------------------------------------------------------------------------------------------------------

        private class Shape(val points: List<Vec3>, val normals: List<Vec3>, val faces: IntArray)

        private fun icosphere(fine: Boolean): Pair<List<Vec3>, IntArray> {
            val g = (1 + sqrt(5.0)) / 2
            val p = listOf(Vec3(-1.0, g, 0.0), Vec3(1.0, g, 0.0), Vec3(-1.0, -g, 0.0), Vec3(1.0, -g, 0.0), Vec3(0.0, -1.0, g), Vec3(0.0, 1.0, g),
                Vec3(0.0, -1.0, -g), Vec3(0.0, 1.0, -g), Vec3(g, 0.0, -1.0), Vec3(g, 0.0, 1.0), Vec3(-g, 0.0, -1.0), Vec3(-g, 0.0, 1.0)).mapTo(ArrayList()) { it.normalized() }
            val f = intArrayOf(0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11, 1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8,
                3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9, 4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1)
            if (!fine) return p to f
            val out = ArrayList<Int>()
            val middles = HashMap<Pair<Int, Int>, Int>()
            fun middle(a: Int, b: Int) = middles.getOrPut(min(a, b) to max(a, b)) { p += ((p[a] + p[b]) * 0.5).normalized(); p.lastIndex }
            for (t in f.indices step 3) {
                val a = f[t]; val b = f[t + 1]; val c = f[t + 2]
                val ab = middle(a, b); val bc = middle(b, c); val ca = middle(c, a)
                out += listOf(a, ab, ca, b, bc, ab, c, ca, bc, ab, bc, ca)
            }
            return p to out.toIntArray()
        }

        /** Broken snow: a lump whose sides were cut flat where it tore off, never one shape twice. The longest reach is 1. */
        private fun broken(seed: Int, fine: Boolean): Shape {
            val r = Random(seed * 7919L + 13)
            val (ball, faces) = icosphere(fine)
            val cuts = List(5 + r.nextInt(3)) { Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalized() to 0.42 + 0.42 * r.nextDouble() }
            val flat = when (seed % 4) { 0 -> 0.17 + 0.10 * r.nextDouble(); 1 -> 0.30 + 0.10 * r.nextDouble(); 2 -> 0.45; else -> 0.60 + 0.3 * r.nextDouble() }
            val narrow = 0.34 + 0.5 * r.nextDouble()
            var p = ball.map { d ->
                val lump = 1 + 0.42 * PlanMask.lumps(d.x * 1.7 + seed, d.y * 1.7, d.z * 1.7 + 5) + (if (fine) 0.26 * PlanMask.lumps(d.x * 4.1, d.y * 4.1 + seed, d.z * 4.1) else 0.0)
                var q = d * lump
                // Pressed towards the cut rather than onto it: the broken edge is crumbly, not a crystal's.
                for ((n, h) in cuts) { val over = (q dot n) - h; if (over > 0) q = q - n * (over * 0.72) }
                Vec3(q.x, q.y * flat, q.z * narrow)
            }
            val reach = p.maxOf { it.length }
            p = p.map { it * (1 / reach) }
            val normals = Array(p.size) { Vec3.ZERO }
            for (t in faces.indices step 3) {
                val n = (p[faces[t + 1]] - p[faces[t]]) cross (p[faces[t + 2]] - p[faces[t]])
                for (c in 0..2) normals[faces[t + c]] = normals[faces[t + c]] + n
            }
            return Shape(p, normals.map { it.normalized() }, faces)
        }

        private fun crumb(seed: Int): Shape {
            val r = Random(seed * 104729L + 3)
            fun reach() = 0.55 + 0.45 * r.nextDouble()
            val p = listOf(Vec3(reach(), 0.1, 0.0), Vec3(-reach(), 0.0, 0.12), Vec3(0.1, reach(), 0.0), Vec3(0.0, -reach(), 0.1), Vec3(0.0, 0.1, reach()), Vec3(0.1, 0.0, -reach()))
            return Shape(p, p.map { it.normalized() }, intArrayOf(0, 2, 4, 2, 1, 4, 1, 3, 4, 3, 0, 4, 2, 0, 5, 1, 2, 5, 3, 1, 5, 0, 3, 5))
        }

        private fun buffer(size: Int) = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
        private fun short(v: Double) = (v.coerceIn(-1.0, 1.0) * 32767).toInt().toShort()

        private fun ByteBuffer.piece(p: FloatArray, o: Int) {
            for (f in 0 until 12) putFloat(p[o + f])
            for (f in 12..14) putShort(short(p[o + f].toDouble()))
            putShort(short(p[o + 15].toDouble()))
        }

        private fun solid(wind: Vec3, pieces: FloatArray): Cloud {
            val fine = List(8) { broken(it, true) }
            val plain = List(8) { broken(it, false) }
            val crumbs = List(4) { crumb(it) }
            val n = pieces.size / FIELDS
            val shapes = List(n) { i ->
                val size = pieces[i * FIELDS + SIZE]
                val which = (pieces[i * FIELDS + 15] * 997).toInt()
                when { size > 0.13f -> fine[which % 8]; size > CRUMB -> plain[which % 8]; else -> crumbs[which % 4] }
            }
            val total = shapes.sumOf { it.points.size }
            val vertices = buffer(total * STRIDE)
            val indices = buffer(shapes.sumOf { it.faces.size } * 2)
            val starts = IntArray(n + 1)
            var first = 0
            for ((i, s) in shapes.withIndex()) {
                val size = pieces[i * FIELDS + SIZE].toDouble()
                for ((v, q) in s.points.withIndex()) {
                    vertices.putFloat((q.x * size).toFloat()).putFloat((q.y * size).toFloat()).putFloat((q.z * size).toFloat())
                    s.normals[v].let { n -> for (c in doubleArrayOf(n.x, n.y, n.z, 1.0)) vertices.put(((c * 0.5 + 0.5) * 255).roundToInt().toByte()) }
                    vertices.piece(pieces, i * FIELDS)
                }
                for (f in s.faces) indices.putShort((first + f).toShort())
                first += s.points.size
                starts[i + 1] = starts[i] + s.faces.size
            }
            vertices.rewind(); indices.rewind()
            require(total <= 65535) { "a burst has more vertices than its indices can name" }
            return Cloud(Kind.CHUNKS, wind, pieces, starts, vertices, indices, total)
        }

        /** One square facing the eye a piece. */
        private fun soft(kind: Kind, wind: Vec3, pieces: FloatArray): Cloud {
            val n = pieces.size / FIELDS
            val vertices = buffer(n * 4 * STRIDE)
            val indices = buffer(n * 12)
            for (i in 0 until n) {
                for (c in 0..3) {
                    vertices.putFloat(if (c == 1 || c == 2) 1f else -1f).putFloat(if (c > 1) 1f else -1f).putFloat(0f)
                    vertices.putInt(0)
                    vertices.piece(pieces, i * FIELDS)
                }
                for (c in intArrayOf(0, 1, 2, 0, 2, 3)) indices.putShort((i * 4 + c).toShort())
            }
            vertices.rewind(); indices.rewind()
            return Cloud(kind, wind, pieces, IntArray(n + 1) { it * 6 }, vertices, indices, n * 4)
        }

        /** Smaller than this, half its length in metres, a piece is a crumb; no slab is larger than the other. */
        const val CRUMB = 0.05f
        const val LARGEST = 0.40
    }

    /** What a falling piece can come down on: the roof's own slopes, then whatever stands under the eaves, then the ground. */
    private class Landing(scene: ModelScene, id: String, val groundY: Double) {
        val planes = requireNotNull(scene.objectById(id)).let { RoofCover.planesOf(it, RoofCover.laidOn(it, scene)) }
        private val box = planes.fold(Bounds.EMPTY) { b, p -> (0 until p.triangleCount * 3).fold(b) { a, v -> a.union(Bounds.around(p.at(p.region[v * 2], p.region[v * 2 + 1], 0.0))) } }.padded(REACH)
        private val nx = ceil(box.size.x / STEP).toInt() + 1
        private val nz = ceil(box.size.z / STEP).toInt() + 1
        private val plane = ByteArray(nx * nz) { -1 }
        private val top = FloatArray(nx * nz) { groundY.toFloat() }

        private fun cell(x: Double, z: Double): Int {
            val i = ((x - box.min.x) / STEP).toInt(); val k = ((z - box.min.z) / STEP).toInt()
            return if (x < box.min.x || z < box.min.z || i >= nx || k >= nz) -1 else k * nx + i
        }

        private fun sweep(a: Vec3, b: Vec3, c: Vec3, visit: (Int, Double) -> Unit) {
            val n = ceil(max((b - a).length, max((c - a).length, (c - b).length)) / (STEP * 0.6)).toInt().coerceIn(1, 1500)
            for (i in 0..n) for (k in 0..n - i) {
                val p = a + (b - a) * (i.toDouble() / n) + (c - a) * (k.toDouble() / n)
                val at = cell(p.x, p.z)
                if (at >= 0) visit(at, p.y)
            }
        }

        init {
            for ((n, p) in planes.withIndex()) for (t in 0 until p.triangleCount) {
                fun v(c: Int) = p.at(p.region[t * 6 + c * 2], p.region[t * 6 + c * 2 + 1], 0.0)
                sweep(v(0), v(1), v(2)) { at, _ -> if (n < 127) plane[at] = n.toByte() }
            }
            // The planes stop a hand short of the ridge, under its cap: a piece that crosses it has not left the roof.
            val laid = plane.copyOf()
            for (k in GAP until nz - GAP) for (i in GAP until nx - GAP) {
                val at = k * nx + i
                if (laid[at] >= 0) continue
                for (d in intArrayOf(1, nx)) {
                    val a = (1..GAP).firstOrNull { laid[at - it * d] >= 0 } ?: continue
                    if ((1..GAP - a + 1).any { laid[at + it * d] >= 0 }) plane[at] = laid[at - a * d]
                }
            }
            for (o in scene.objects) {
                if (o.id == id || !o.hasGeometry || o.bounds.max.x < box.min.x || o.bounds.min.x > box.max.x || o.bounds.max.z < box.min.z || o.bounds.min.z > box.max.z) continue
                val p = o.positions
                fun v(i: Int) = Vec3(p[i * 3].toDouble(), p[i * 3 + 1].toDouble(), p[i * 3 + 2].toDouble())
                for (t in 0 until p.size / 9) sweep(v(t * 3), v(t * 3 + 1), v(t * 3 + 2)) { at, y -> if (y > top[at]) top[at] = y.toFloat() }
            }
        }

        /** The slope over ([x], [z]), or null past the eaves. */
        fun slope(x: Double, z: Double): CoverPlane? = cell(x, z).takeIf { it >= 0 }?.let { planes.getOrNull(plane[it].toInt()) }
        fun height(p: CoverPlane, x: Double, z: Double) = p.origin.y - ((x - p.origin.x) * p.normal.x + (z - p.origin.z) * p.normal.z) / p.normal.y
        /** The highest thing at ([x], [z]) that is not this roof. */
        fun under(x: Double, z: Double): Double = cell(x, z).let { if (it < 0) groundY else top[it].toDouble() }

        companion object { const val STEP = 0.16; const val REACH = 3.0; const val GAP = 4 }
    }

    /** Sows the pieces over the tiles, each with its whole way worked out. Two builds of one roof are the same. */
    private class Sowing(private val roof: Bounds, tiles: RoofCoverBatch, private val land: Landing) {
        private val random = Random(20_416)
        private inner class Tile(val number: Int, val at: Vec3, val normal: Vec3) {
            /** When the crest is here. */
            val time by lazy(LazyThreadSafetyMode.NONE) { crossing(roof, at.x, at.z) }
        }

        /** How fast the crest runs, metres a second: a piece leaves a little before or after it, in metres of roof. */
        private val pace = (max(roof.size.x, roof.size.z) + 9.1) * 1000 / RoofRipple.DURATION_MS
        private val field: List<Tile>
        private val travel = if (roof.size.x > roof.size.z) Vec3(-1.0, 0.0, 0.0) else Vec3(0.0, 0.0, -1.0)
        val wind = travel * WIND
        /** A small roof throws less than a large one: what a square metre gives, up to the caps. */
        private val area: Double

        init {
            val d = tiles.tileData
            val seen = ArrayList<Tile>()
            var last: Vec3? = null
            // Every vertex of a tile carries the tile's own centre, and a tile's vertices lie together.
            for (o in 0 until tiles.vertexCount * Pieces.STRIDE step Pieces.STRIDE) {
                val at = Vec3(d[o].toDouble(), d[o + 7].toDouble(), d[o + 1].toDouble())
                if (last == at) continue
                last = at
                val up = Vec3(d[o + 4].toDouble(), d[o + 5].toDouble(), d[o + 6].toDouble()).normalized()
                // A sheet as long as the slope gives along all of it, as far as it goes.
                val reach = if (d[o + 2] > 1.5f) d[o + 2] - 2.0 else 0.0
                val slope = (Vec3.UP - up * up.y).let { if (it.length > 1e-3) it.normalized() else Vec3(0.0, 0.0, 1.0) }
                val n = (reach / 0.25).toInt()
                for (k in -n..n) {
                    val p = at + slope * (k * 0.25)
                    if (k == 0 || land.planes.any { q -> (p - q.origin).let { v -> kotlin.math.abs(v dot q.normal) < 0.05 && q.isOn(v dot q.across, v dot q.up) } }) seen += Tile(seen.size, p, up)
                }
            }
            field = seen
            area = land.planes.sumOf { it.area }
        }

        private fun even(a: Double, b: Double) = a + (b - a) * random.nextDouble()
        private fun anywhere() = field[random.nextInt(field.size)]

        /** Snow breaks away in patches: some of the slope gives a lot, the rest a little, and most of it lies by the eaves. */
        private fun tile(): Tile {
            while (true) {
                val t = field[random.nextInt(field.size)]
                val patch = 0.5 + 0.5 * PlanMask.lumps(t.at.x * 0.62 + 3, t.at.y * 0.62, t.at.z * 0.62)
                val low = 1 - (t.at.y - roof.min.y) / (roof.size.y + 0.01)
                if (random.nextDouble() < (0.05 + 0.95 * patch * patch * patch * patch * 1.6) * (0.30 + 0.70 * low)) return t
            }
        }
        /** Many small, few large: the tail of a power law between [least] and [most]. */
        private fun tailed(least: Double, most: Double, a: Double): Double {
            val cut = 1 - (least / most).pow(a)
            return least * (1 - random.nextDouble() * cut).pow(-1 / a)
        }

        private fun piece(p: Vec3, born: Double, v: Vec3, k: Double, t1: Double, t2: Double, end: Double, size: Double, n: Vec3) = floatArrayOf(
            p.x.toFloat(), p.y.toFloat(), p.z.toFloat(), born.toFloat(), v.x.toFloat(), v.y.toFloat(), v.z.toFloat(), k.toFloat(),
            t1.toFloat(), t2.toFloat(), end.toFloat(), size.toFloat(), n.x.toFloat(), n.y.toFloat(), n.z.toFloat(), random.nextFloat())

        fun chunks(): List<FloatArray> {
            val out = ArrayList<FloatArray>()
            val solid = min(MOST_PIECES, (area * 5.6).roundToInt())
            val fine = min(MOST_CRUMBS, (area * 10.5).roundToInt())
            val from = List(solid) { tile() }
            for (t in from) out += thrown(tailed(0.055, LARGEST, 1.15), t)
            // Two crumbs in three break off a piece and go its way; the rest fly on their own.
            repeat(fine) {
                val size = tailed(0.015, CRUMB.toDouble(), 0.9)
                out += if (solid > 0 && it % 3 != 0) random.nextInt(solid).let { i -> thrown(size, beside(from[i]), out[i]) } else thrown(size, tile())
            }
            return shuffled(out)
        }

        private fun shuffled(all: MutableList<FloatArray>): List<FloatArray> { java.util.Collections.shuffle(all, random); return all }

        /** A tile beside [tile]: tiles lie course by course, so its neighbours in the list are its neighbours on the roof. */
        private fun beside(tile: Tile): Tile {
            val next = field[(tile.number + random.nextInt(5) - 2).coerceIn(0, field.lastIndex)]
            return if ((next.at - tile.at).length < 0.8) next else tile
        }

        /** A piece off [tile]; with [parent] a crumb that keeps to the piece it broke off. */
        private fun thrown(size: Double, tile: Tile, parent: FloatArray? = null): FloatArray {
            val crumb = size < CRUMB
            val n = tile.normal
            val side = (n cross Vec3.UP).normalized()
            val d = n cross side
            val slope = if (d.y < 0) d else d * -1.0
            // Large pieces are lazy, crumbs are flung.
            val light = 1 - (size / LARGEST).coerceIn(0.0, 1.0)
            val v = if (parent != null) Vec3(parent[4].toDouble(), parent[5].toDouble(), parent[6].toDouble()) * even(0.8, 1.15) +
                Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()) * 0.32 else n * even(1.3, 2.3 + 1.9 * light) + Vec3.UP * even(0.9, 2.1 + 1.8 * light) + travel * even(0.1, 1.4) +
                slope * even(0.6, 2.4) + side * (random.nextGaussian() * (0.35 + 0.35 * light))
            val k = if (parent != null) even(0.35, 0.8) else if (crumb) even(0.7, 2.2) else 0.22 + 0.3 * light
            val rest = size * 0.45 + 0.05
            val p = tile.at + n * (rest + 0.05 * random.nextDouble()) + side * even(-0.15, 0.15)
            val born = tile.time + even(-0.35, 1.0) / pace
            // The hop: until it comes down on a slope, or is past the eaves already.
            var t = 0.0
            var on: CoverPlane? = null
            var over = false
            while (t < LONGEST) {
                t += TICK
                val q = flight(wind, p, v, k, 1.0, t)
                val under = land.slope(q.x, q.z)
                if (under == null) { over = true; break }
                if (q.y <= land.height(under, q.x, q.z) + rest / under.normal.y) { on = under; break }
            }
            if (over) return piece(p, born, v, k, LONGEST, LONGEST, fall(t) { flight(wind, p, v, k, 1.0, it) }, size, n)
            val plane = on ?: return piece(p, born, v, k, t, t, t, size, n)
            val t1 = t
            // Some of it stays where it came down; most goes down with the rest.
            if (random.nextDouble() < (if (crumb) 0.22 else 0.08)) return piece(p, born, v, k, t1, t1, t1, size, plane.normal)
            fun slid(s: Double) = path(wind, p, v, k, 1.0, plane.normal, t1, LONGEST, s)
            while (t < LONGEST) {
                t += TICK
                val q = slid(t)
                val under = land.slope(q.x, q.z)
                // Off a dormer onto the slope below it: a fall like any other.
                if (under != null && under !== plane && land.height(under, q.x, q.z) < q.y - 0.3) break
                // A stack or a dormer in the way, or the valley of another slope: it ends there.
                if (under != null && (under !== plane || land.under(q.x, q.z) > q.y + 0.35)) return piece(p, born, v, k, t1, t, t, size, plane.normal)
                if (under == null) break
            }
            val t2 = t
            return piece(p, born, v, k, t1, t2, fall(t2) { path(wind, p, v, k, 1.0, plane.normal, t1, t2, it) }, size, plane.normal)
        }

        /** From [from] on in free air: when it reaches the ground, or whatever stands higher there. */
        private inline fun fall(from: Double, at: (Double) -> Vec3): Double {
            var t = from
            while (t < LONGEST) {
                t += TICK
                val q = at(t)
                if (q.y <= land.groundY + 0.01) return t
                // The first hand's breadth past the eaves is still the gutter's and the verge's.
                if (t > from + 0.12 && q.y <= land.under(q.x, q.z)) return t
                if (t > from + 0.05 && land.slope(q.x, q.z)?.let { q.y <= land.height(it, q.x, q.z) } == true) return t
            }
            return t
        }

        /** Powder: a veil off the crest, more of it where the snow pours over the eaves, and a puff where a piece lands. */
        fun powder(solids: List<FloatArray>): List<FloatArray> {
            val out = ArrayList<FloatArray>()
            val most = min(MOST_VEILS, (area * 1.15).roundToInt().coerceAtLeast(24))
            val large = solids.filter { it[SIZE] > 0.09f }
            val over = large.filter { it[SLID] > it[DOWN] && it[END] > it[SLID] + 0.3f }
            for (i in 0 until most) {
                val from = if (i % 10 < 4 || large.isEmpty()) null else (if (i % 10 < 8 && over.isNotEmpty()) over else large).let { it[random.nextInt(it.size)] }
                if (from == null) {
                    val t = tile()
                    val v = t.normal * even(0.9, 2.0) + Vec3.UP * even(0.5, 1.4) + travel * even(0.0, 1.2)
                    out += piece(t.at + t.normal * 0.15, t.time + even(0.0, 0.9) / pace, v, even(1.8, 2.8), NEVER, NEVER, even(2.2, 4.4), even(0.5, 1.1), Vec3(0.0, even(0.05, 0.12), 1.0))
                } else {
                    val a = Vec3(from[0].toDouble(), from[1].toDouble(), from[2].toDouble())
                    val v0 = Vec3(from[4].toDouble(), from[5].toDouble(), from[6].toDouble())
                    val n = Vec3(from[12].toDouble(), from[13].toDouble(), from[14].toDouble())
                    fun way(t: Double) = path(wind, a, v0, from[7].toDouble(), 1.0, n, from[DOWN].toDouble(), from[SLID].toDouble(), t)
                    val eaves = i % 10 < 8
                    val at = from[if (eaves) SLID else END].toDouble() + if (eaves) 0.05 else 0.0
                    val v = (way(at) - way(at - 0.05)) * 20.0
                    if (eaves) out += piece(way(at), from[BORN] + at, v * 0.75, even(1.0, 1.7), NEVER, NEVER, even(1.7, 3.2), even(0.45, 0.95), Vec3(0.3, even(0.14, 0.28), 0.9))
                    else out += piece(way(at) + Vec3.UP * 0.05, from[BORN] + at, Vec3(random.nextGaussian() * 0.5, 0.8, random.nextGaussian() * 0.5), 3.0, NEVER, NEVER, even(1.0, 2.0), even(0.28, 0.55), Vec3(0.6, 0.06, 0.8))
                }
            }
            return shuffled(out)
        }

        /** Water: drops flung off the crest and over the eaves, and a mist of the finest that hangs and goes. */
        fun spray(): List<FloatArray> {
            val out = ArrayList<FloatArray>()
            val drops = min(MOST_DROPS, (area * 6.2).roundToInt())
            repeat(drops) {
                val t = anywhere()
                val side = (t.normal cross Vec3.UP).normalized()
                val size = tailed(0.008, 0.028, 1.5)
                val v = t.normal * even(1.2, 3.6) + Vec3.UP * even(0.4, 2.2) + travel * even(-0.3, 2.0) + side * (random.nextGaussian() * 0.8)
                val p = t.at + t.normal * 0.08
                val k = even(0.8, 1.9)
                var s = 0.0
                while (s < LONGEST) {
                    s += TICK
                    val q = flight(wind, p, v, k, 1.0, s)
                    val under = land.slope(q.x, q.z)
                    if (under == null) { s = fall(s) { flight(wind, p, v, k, 1.0, it) }; break }
                    if (q.y <= land.height(under, q.x, q.z) + 0.02) break
                }
                out += piece(p, t.time + even(-0.4, 0.9) / pace, v, k, NEVER, NEVER, s, size, Vec3(1.0, 1.0, 0.0))
            }
            repeat(min(MOST_MISTS, (area * 0.42).roundToInt().coerceAtLeast(12))) {
                val t = anywhere()
                val v = t.normal * even(0.8, 1.9) + Vec3.UP * even(0.2, 1.0) + travel * even(0.0, 1.0)
                out += piece(t.at + t.normal * 0.12, t.time + even(-0.1, 0.7) / pace, v, even(2.0, 3.2), NEVER, NEVER, even(0.8, 1.5), even(0.28, 0.55), Vec3(0.0, even(0.08, 0.2), 0.8))
            }
            return shuffled(out)
        }

        private companion object {
            const val TICK = 0.02
            /** Nothing is in the air longer than this, seconds. */
            const val LONGEST = 5.0
            const val NEVER = 99.0
        }
    }
}
