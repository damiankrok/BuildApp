package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.SceneObject
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * v3.58.0 (OWNER: "taras też może się pojawiać deska po desce, ten dom może się zbudować na naszych oczach, trochę
 * jak w grach lego"): the parts of the model that are laid as separate small solids — a deck's boards, a terrace's
 * slabs (`TERRACE_COVER`) — told to the renderer piece by piece, so the `pieces` material can move each as one.
 *
 * Nothing is added to the model and nothing is inferred about it: a piece here is a connected solid of the part's
 * own triangles (two boards share no vertex — the compiler lays them a joint apart). There is no piece id and no
 * piece pick; a tap on a board is a tap on the terrace.
 */
object Pieces {
    /** The parts the compiler lays as separate pieces. */
    val PIECE_PARTS: Set<GeometryPart> = setOf(GeometryPart.TERRACE_COVER)

    /** Floats per vertex: the piece's centre in plan (x, z), 0, the piece's number, then up (0, 1, 0) and the centre's height. */
    const val STRIDE = 8

    /** The third float of a board or slab that runs along z: small enough never to tip it (the material's uv1.x). */
    const val ALONG_Z = 1f / 1024f

    /** Positions closer than this are one vertex of one piece (a tenth of a millimetre). */
    private const val WELD = 1e4

    /** How many pieces [obj]'s piece parts hold; 0 when it has none. */
    fun countOf(obj: SceneObject): Int = components(obj).values.toSet().size

    /**
     * [STRIDE] floats per vertex of [obj] — zero outside its piece parts — or null when it has no piece part. Every
     * vertex of a piece carries the same centre and number.
     */
    fun dataOf(obj: SceneObject): FloatArray? {
        val root = components(obj)
        if (root.isEmpty()) return null
        val bounds = HashMap<Int, Bounds>()
        for ((v, r) in root) bounds[r] = (bounds[r] ?: Bounds.EMPTY).union(Bounds.around(at(obj, v)))
        val out = FloatArray(obj.vertexCount * STRIDE)
        for ((v, r) in root) {
            val b = bounds.getValue(r)
            val c = b.center
            val o = v * STRIDE
            out[o] = c.x.toFloat(); out[o + 1] = c.z.toFloat()
            // v3.60.0: which way the piece runs — a border board runs across the rows it frames
            out[o + 2] = if (b.max.z - b.min.z > b.max.x - b.min.x) ALONG_Z else 0f
            out[o + 3] = numberOf(c.x, c.y, c.z)
            out[o + 4] = 0f; out[o + 5] = 1f; out[o + 6] = 0f; out[o + 7] = c.y.toFloat()
        }
        return out
    }

    /**
     * v3.60.0: whether [obj]'s pieces run along x (true) or along z (false) in plan — by their own summed extents;
     * null when it has no piece or they are as long one way as the other. Boards are laid row after row, so the
     * front that lays them runs ACROSS them.
     */
    fun runAlongX(obj: SceneObject): Boolean? {
        val root = components(obj)
        if (root.isEmpty()) return null
        val bounds = HashMap<Int, Bounds>()
        for ((v, r) in root) bounds[r] = (bounds[r] ?: Bounds.EMPTY).union(Bounds.around(at(obj, v)))
        var dx = 0.0
        var dz = 0.0
        for (b in bounds.values) { dx += b.max.x - b.min.x; dz += b.max.z - b.min.z }
        return if (dx > dz * 1.5) true else if (dz > dx * 1.5) false else null
    }

    /** A piece's own number in [0, 1), from where its centre is: the same piece, the same number, every time. */
    fun numberOf(x: Double, y: Double, z: Double): Float {
        val v = sin(x * 12.9898 + y * 37.719 + z * 78.233) * 43758.5453
        return (v - floor(v)).toFloat().coerceIn(0f, 0.999f)
    }

    /**
     * v3.60.0: the pieces of one run of [obj]'s vertices ([part]): [STRIDE] floats per vertex of the run, in the
     * run's own order, and how many pieces it holds. A roof module's rafters and battens come this way.
     */
    fun dataOf(obj: SceneObject, part: com.buildplan.preview.scene.ScenePart): Pair<FloatArray, Int> {
        val root = rootsOf(obj, part)
        val bounds = HashMap<Int, Bounds>()
        for (i in 0 until part.count) bounds[root[i]] = (bounds[root[i]] ?: Bounds.EMPTY).union(Bounds.around(at(obj, part.first + i)))
        val out = FloatArray(part.count * STRIDE)
        for (i in 0 until part.count) {
            val c = bounds.getValue(root[i]).center
            val o = i * STRIDE
            out[o] = c.x.toFloat(); out[o + 1] = c.z.toFloat()
            out[o + 2] = 0f; out[o + 3] = numberOf(c.x, c.y, c.z)
            out[o + 4] = 0f; out[o + 5] = 1f; out[o + 6] = 0f; out[o + 7] = c.y.toFloat()
        }
        return out to bounds.size
    }

    private fun at(obj: SceneObject, v: Int) =
        com.buildplan.preview.math.Vec3(obj.positions[v * 3].toDouble(), obj.positions[v * 3 + 1].toDouble(), obj.positions[v * 3 + 2].toDouble())

    /** Vertex → the representative vertex of its piece, over every piece part of [obj]. */
    private fun components(obj: SceneObject): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        for (part in obj.parts) {
            if (part.part !in PIECE_PARTS || part.count < 3) continue
            val root = rootsOf(obj, part)
            for (i in 0 until part.count) out[part.first + i] = part.first + root[i]
        }
        return out
    }

    /** For each vertex of [part]'s run (by its place in the run): the first vertex of the run in the same connected solid. */
    private fun rootsOf(obj: SceneObject, part: com.buildplan.preview.scene.ScenePart): IntArray {
        val parent = IntArray(part.count) { it }
        fun find(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            var k = i
            while (parent[k] != r) { val n = parent[k]; parent[k] = r; k = n }
            return r
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[maxOf(ra, rb)] = minOf(ra, rb)
        }
        val seen = HashMap<Triple<Long, Long, Long>, Int>()
        for (i in 0 until part.count) {
            val v = part.first + i
            val key = Triple((obj.positions[v * 3] * WELD).roundToLong(), (obj.positions[v * 3 + 1] * WELD).roundToLong(), (obj.positions[v * 3 + 2] * WELD).roundToLong())
            val first = seen.getOrPut(key) { i }
            if (first != i) union(first, i)
            // the three corners of a triangle are one piece
            if (i % 3 != 0) union(i - 1, i)
        }
        return IntArray(part.count) { find(it) }
    }
}

/**
 * v3.58.0: the pieces of an element assembling — the front runs along the longer side of the element in plan; ahead
 * of it nothing lies yet, behind it each piece arrives (the `pieces` material's `assemble`): a board, a batten or a
 * rafter grows about its own centre while it comes down into its place; a tile arrives as the wave (v3.59.0). Pure
 * arithmetic over the frame clock.
 */
object PieceAssembly {
    /** How long the front takes to cross an element whose pieces come straight down. */
    const val DURATION_MS = 1_700L

    /** The stretch behind the front in which a piece is arriving, metres — the material's own bands. */
    const val BAND_M = 1.6
    const val WAVE_BAND_M = 2.4

    /** How early or late a piece may meet the front, metres either way — the material's own spread. */
    const val SPREAD_M = 0.35

    /** The height a piece comes down from, metres. */
    const val DROP_M = 0.45

    /** v3.59.0: how high a tile rises with the crest of the wave it arrives in, metres. */
    const val WAVE_HEIGHT_M = 0.22

    /**
     * v3.60.0 (OWNER: "przy budowaniu musi być tak jak dachówki: pojedyncze deski podlatujące"): a terrace's pieces
     * arrive as the tiles do — each appears at the front, flies up over a crest this high and lies down — row after
     * row (the front runs across the boards), in this long.
     */
    const val DECK_CREST_M = 0.38
    const val DECK_DURATION_MS = 2_600L

    /** The `assemble` of an element that is on its way and whose pieces have not begun: none of them is there. */
    val PENDING: List<Float> = listOf(1f, 0f, -1e6f, DROP_M.toFloat())

    /**
     * The material's `assemble` for an element of [bounds] [elapsedMs] after its pieces began: (direction x,
     * direction z, the front's position along the direction, how they arrive). [asWave]: the pieces arrive as the
     * wave (tiles) — the last component is then minus the crest's height. Before the start no piece is there; null
     * once every piece lies in its place.
     */
    fun params(bounds: Bounds, elapsedMs: Long, durationMs: Long = DURATION_MS, asWave: Boolean = false, crestM: Double = WAVE_HEIGHT_M, frontAlongX: Boolean? = null): FloatArray? {
        if (elapsedMs >= durationMs || bounds.isEmpty) return null
        val alongX = frontAlongX ?: (bounds.max.x - bounds.min.x >= bounds.max.z - bounds.min.z)
        val lo = if (alongX) bounds.min.x else bounds.min.z
        val hi = if (alongX) bounds.max.x else bounds.max.z
        val k = (elapsedMs.coerceAtLeast(0L).toDouble() / durationMs)
        val band = if (asWave) WAVE_BAND_M else BAND_M
        // eased at both ends: the first pieces do not snap in, the last do not hang (a wave runs at an even pace)
        val e = 0.5 - 0.5 * kotlin.math.cos(PI * k)
        val pace = if (asWave) 0.6 * k + 0.4 * e else 0.15 * k + 0.85 * e
        val front = (lo - SPREAD_M) + (hi - lo + band + 2 * SPREAD_M) * pace
        return floatArrayOf(if (alongX) 1f else 0f, if (alongX) 0f else 1f, front.toFloat(), if (asWave) -crestM.toFloat() else DROP_M.toFloat())
    }
}

/**
 * v3.59.0 (OWNER, APK 1376: "listewki przylatują jak budowanie lego i na to animacja dachówek. Tak że jak się
 * listewki pojawią, to będzie widać, co jest pod nimi"; "[fala] powinna być właśnie animacją pojawiania się dachu"):
 * a tiled roof is BUILT, not set down — its rafters come in one by one, then its battens across them, then its
 * tiles arrive as a wave; while that goes on the roof's own body is not drawn, so the house under the timber is
 * seen between the members. When the last tile lies, the body and the flashings are there.
 *
 * [at] is what the renderer draws of one roof at a moment: the `assemble` of each kind of piece (null: all of them
 * lie in their place) and whether the roof is still BARE (its body and flashings not drawn).
 */
object RoofBuild {
    const val RAFTERS_MS = 1_200L
    const val BATTENS_FROM_MS = 800L
    const val BATTENS_MS = 1_300L
    const val TILES_FROM_MS = 1_900L
    const val TILES_MS = 2_600L

    /** When the roof is whole. */
    const val DURATION_MS = TILES_FROM_MS + TILES_MS

    class Frame(val rafters: List<Float>?, val battens: List<Float>?, val tiles: List<Float>?, val bare: Boolean) {
        override fun equals(other: Any?): Boolean = other is Frame && rafters == other.rafters && battens == other.battens && tiles == other.tiles && bare == other.bare
        override fun hashCode(): Int = listOf(rafters, battens, tiles, bare).hashCode()
    }

    /** A roof waiting for its turn: nothing of it is there. */
    val WAITING = Frame(PieceAssembly.PENDING, PieceAssembly.PENDING, PieceAssembly.PENDING, bare = true)

    /** The roof of [bounds] [elapsedMs] after its build began; null once it is whole. */
    fun at(bounds: Bounds, elapsedMs: Long): Frame? {
        if (elapsedMs < 0) return WAITING
        if (elapsedMs >= DURATION_MS) return null
        val a = PieceAssembly
        fun phase(from: Long, duration: Long, asWave: Boolean = false): List<Float>? =
            if (elapsedMs < from) a.PENDING else a.params(bounds, elapsedMs - from, duration, asWave)?.toList()
        return Frame(phase(0L, RAFTERS_MS), phase(BATTENS_FROM_MS, BATTENS_MS), phase(TILES_FROM_MS, TILES_MS, asWave = true), bare = true)
    }
}
