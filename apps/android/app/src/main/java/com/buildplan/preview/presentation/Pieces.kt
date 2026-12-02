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
            val c = bounds.getValue(r).center
            val o = v * STRIDE
            out[o] = c.x.toFloat(); out[o + 1] = c.z.toFloat()
            out[o + 2] = 0f; out[o + 3] = numberOf(c.x, c.y, c.z)
            out[o + 4] = 0f; out[o + 5] = 1f; out[o + 6] = 0f; out[o + 7] = c.y.toFloat()
        }
        return out
    }

    /** A piece's own number in [0, 1), from where its centre is: the same piece, the same number, every time. */
    fun numberOf(x: Double, y: Double, z: Double): Float {
        val v = sin(x * 12.9898 + y * 37.719 + z * 78.233) * 43758.5453
        return (v - floor(v)).toFloat().coerceIn(0f, 0.999f)
    }

    private fun at(obj: SceneObject, v: Int) =
        com.buildplan.preview.math.Vec3(obj.positions[v * 3].toDouble(), obj.positions[v * 3 + 1].toDouble(), obj.positions[v * 3 + 2].toDouble())

    /** Vertex → the representative vertex of its piece, over every piece part of [obj]. */
    private fun components(obj: SceneObject): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        for (part in obj.parts) {
            if (part.part !in PIECE_PARTS || part.count < 3) continue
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
            for (i in 0 until part.count) out[part.first + i] = part.first + find(i)
        }
        return out
    }
}

/**
 * v3.58.0: the pieces of a covering assembling — the front runs along the longer side of the element in plan; ahead
 * of it nothing lies yet, behind it each piece grows about its own centre while it comes down into its place (the
 * `pieces` material's `assemble`). Pure arithmetic over the frame clock.
 */
object PieceAssembly {
    /** How long the front takes to cross the element. */
    const val DURATION_MS = 1_700L

    /** The stretch behind the front in which a piece is arriving, metres — the material's own band. */
    const val BAND_M = 1.6

    /** How early or late a piece may meet the front, metres either way — the material's own spread. */
    const val SPREAD_M = 0.35

    /** The height a piece comes down from, metres. */
    const val DROP_M = 0.45

    /** The `assemble` of an element that is on its way and whose pieces have not begun: none of them is there. */
    val PENDING: List<Float> = listOf(1f, 0f, -1e6f, DROP_M.toFloat())

    /**
     * The material's `assemble` for an element of [bounds] [elapsedMs] after it took its place: (direction x,
     * direction z, the front's position along the direction, the drop). Null once every piece lies in its place.
     */
    fun params(bounds: Bounds, elapsedMs: Long): FloatArray? {
        if (elapsedMs >= DURATION_MS || bounds.isEmpty) return null
        val alongX = bounds.max.x - bounds.min.x >= bounds.max.z - bounds.min.z
        val lo = if (alongX) bounds.min.x else bounds.min.z
        val hi = if (alongX) bounds.max.x else bounds.max.z
        val k = (elapsedMs.coerceAtLeast(0L).toDouble() / DURATION_MS)
        // eased at both ends: the first pieces do not snap in, the last do not hang
        val e = 0.5 - 0.5 * kotlin.math.cos(PI * k)
        val front = (lo - SPREAD_M) + (hi - lo + BAND_M + 2 * SPREAD_M) * (0.15 * k + 0.85 * e)
        return floatArrayOf(if (alongX) 1f else 0f, if (alongX) 0f else 1f, front.toFloat(), DROP_M.toFloat())
    }
}
