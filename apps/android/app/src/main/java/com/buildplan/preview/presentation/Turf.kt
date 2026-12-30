package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.TangentFrames
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * OWNER (1418): grass that stands on the painted lawn (`materials/blades.mat`). [tuft] is the one bunch of blades the
 * lawn near the eye is planted with, some [NEAR_TUFTS] times, by the graphics card alone; [fringe] is the longer grass
 * a mower leaves at walls, posts, paving and along the brow, each blade in its place, and [round] the same at the feet
 * of what grows in the garden. Plain arrays, made off the UI thread; nothing is drawn by lot.
 */
internal object Turf {
    /** Three fields of a third each. */
    const val NEAR_TUFTS = 3_000
    private const val TUFT_BLADES = 9
    /** How tall the lawn is mown, metres. */
    const val MOWN = 0.055

    /** Blades ready for the card. [rooted]: every vertex also says where its blade grows from. */
    class Blades(val vertices: ByteBuffer, val indices: ByteBuffer, val vertexCount: Int, val indexCount: Int, val rooted: Boolean, val low: FloatArray, val high: FloatArray) {
        val triangleCount get() = indexCount / 3
        val bytes get() = vertices.capacity() + indices.capacity()
    }

    fun stride(rooted: Boolean) = if (rooted) 36 else 24

    private class Growing(val rooted: Boolean) {
        val p = ArrayList<FloatArray>(); val index = ArrayList<Int>()

        /**
         * One blade from [foot] to [tip], [half] a width at its foot, bending on its way: up first, then over. It is lit
         * mostly as the lawn it stands in, a little as itself. [parts] pieces and a point.
         */
        fun blade(foot: Vec3, tip: Vec3, half: Double, own: Double, parts: Int, facing: Vec3) {
            val way = tip - foot
            val flat = hypot(way.x, way.z)
            val side = if (flat > 1e-6) Vec3(-way.z / flat, 0.0, way.x / flat) else Vec3(1.0, 0.0, 0.0)
            val first = p.size
            for (k in 0..parts) {
                val t = k.toDouble() / parts
                val arch = t * t * (1.6 - 0.6 * t)
                val at = Vec3(foot.x + way.x * arch, foot.y + way.y * (t * (1.35 - 0.35 * t)), foot.z + way.z * arch)
                val w = half * (1 - t * t)
                val n = facing.normalized()
                for (s in if (k == parts) doubleArrayOf(0.0) else doubleArrayOf(-1.0, 1.0)) {
                    val v = at + side * (w * s)
                    val lit = (n + side * (0.35 * s)).normalized()
                    p += floatArrayOf(v.x.toFloat(), v.y.toFloat(), v.z.toFloat(), lit.x.toFloat(), lit.y.toFloat(), lit.z.toFloat(), t.toFloat(), own.toFloat(), foot.x.toFloat(), foot.y.toFloat(), foot.z.toFloat())
                }
            }
            for (k in 0 until parts) {
                val a = first + k * 2
                index += a; index += a + 1; index += a + 2
                if (k < parts - 1) { index += a + 1; index += a + 3; index += a + 2 }
            }
        }

        fun build(): Blades {
            val out = ByteBuffer.allocateDirect(max(1, p.size) * stride(rooted)).order(ByteOrder.nativeOrder())
            val low = FloatArray(3) { Float.MAX_VALUE }; val high = FloatArray(3) { -Float.MAX_VALUE }
            for (v in p) {
                for (a in 0..2) { out.putFloat(v[a]); if (v[a] < low[a]) low[a] = v[a]; if (v[a] > high[a]) high[a] = v[a] }
                for (q in TangentFrames.fromNormal(Vec3(v[3].toDouble(), v[4].toDouble(), v[5].toDouble()))) out.putShort((q * 32767).toInt().toShort())
                for (a in 6..7) out.putShort((v[a].coerceIn(0f, 1f) * 65535 + 0.5f).toInt().toShort())
                if (rooted) for (a in 8..10) out.putFloat(v[a])
            }
            out.rewind()
            val order = ByteBuffer.allocateDirect(max(1, index.size) * 4).order(ByteOrder.nativeOrder())
            for (i in index) order.putInt(i)
            order.rewind()
            return Blades(out, order, p.size, index.size, rooted, low, high)
        }
    }

    private fun h(i: Int) = Scenery.hash01(i)

    /** A bunch of blades about the origin, [MOWN] tall. */
    val tuft: Blades by lazy {
        val out = Growing(false)
        for (i in 0 until TUFT_BLADES) {
            val a = i * 2.399963 + 0.4; val r = 0.055 * kotlin.math.sqrt((i + 0.5) / TUFT_BLADES)
            val foot = Vec3(r * cos(a), -0.004, r * sin(a))
            val turn = a + 2.2 * (h(i * 7 + 1) - 0.5); val lean = MOWN * (0.25 + 0.65 * h(i * 7 + 2)); val tall = MOWN * (0.72 + 0.5 * h(i * 7 + 3))
            out.blade(foot, foot + Vec3(lean * cos(turn), tall, lean * sin(turn)), 0.0026 + 0.0012 * h(i * 7 + 4), h(i * 7 + 5), 2, Vec3(cos(turn) * 0.35, 1.0, sin(turn) * 0.35))
        }
        out.build()
    }

    /** Blades to the square metre of the lawn itself, seen from near. */
    const val METRE_BLADES = 124
    /** Indices of one of them. */
    const val METRE_BLADE_INDICES = 9

    /**
     * A square metre of the lawn (`blades.mat`, MEADOW), its blades spread so that the first few of them are spread as
     * evenly as all: from afar only those are drawn. Position: the side, nothing, the number; the root in the metre.
     */
    val metre: Blades by lazy {
        val out = ByteBuffer.allocateDirect(METRE_BLADES * 5 * stride(true)).order(ByteOrder.nativeOrder())
        val order = ByteBuffer.allocateDirect(METRE_BLADES * METRE_BLADE_INDICES * 4).order(ByteOrder.nativeOrder())
        val up = TangentFrames.fromNormal(Vec3.UP)
        for (i in 0 until METRE_BLADES) {
            val x = (0.5 + (i + 1) * 0.7548776662466927) % 1.0; val z = (0.5 + (i + 1) * 0.5698402909980532) % 1.0
            for ((side, t) in listOf(-1f to 0f, 1f to 0f, -1f to 0.55f, 1f to 0.55f, 0f to 1f)) {
                out.putFloat(side); out.putFloat(0f); out.putFloat((i + 0.5f) / METRE_BLADES)
                for (q in up) out.putShort((q * 32767).toInt().toShort())
                out.putShort((t * 65535).toInt().toShort()); out.putShort((h(i * 5 + 3) * 65535).toInt().toShort())
                out.putFloat(x.toFloat()); out.putFloat(z.toFloat()); out.putFloat(0f)
            }
            for (v in intArrayOf(0, 1, 2, 1, 3, 2, 2, 3, 4)) order.putInt(i * 5 + v)
        }
        out.rewind(); order.rewind()
        Blades(out, order, METRE_BLADES * 5, METRE_BLADES * METRE_BLADE_INDICES, true, floatArrayOf(0f, -2f, 0f), floatArrayOf(FIELD.toFloat(), 2f, FIELD.toFloat()))
    }

    /** The lawn is drawn in squares of this many metres. */
    const val FIELD = 8

    /** The share of the blades that stand [away] metres from the eye at the nearest: `keep` in the material. */
    fun share(away: Double): Double = (1.0 - (away - 9.0) * 0.030).coerceIn(0.30, 1.0)

    /**
     * The corners (west, rear) of the squares of [map]'s plot that have any lawn in them, on whole metres of the world:
     * the material finds the square of a blade from where each of its corners was put, which the camera rounds, and a
     * whole metre is the same whichever way it was rounded (OWNER, 1435: "takie placki wyskakują").
     */
    fun fields(map: GroundMap): List<Pair<Double, Double>> {
        val wide = 1.0 / map.du; val deep = 1.0 / map.dv
        val west = kotlin.math.floor(map.west.toDouble()); val rear = kotlin.math.floor(map.rear.toDouble())
        val across = kotlin.math.ceil((map.west + wide - west) / FIELD).toInt()
        // Every texel is asked: a strip of lawn at the fence can be narrower than any step.
        val grown = sortedSetOf<Int>()
        val n = GroundMap.SIZE
        for (k in 0 until n) for (i in 0 until n) {
            val x = map.west + (i + 0.5) / n * wide; val z = map.rear + (k + 0.5) / n * deep
            if (map.at(x, z, 2) > 0.5f) grown += ((z - rear) / FIELD).toInt() * across + ((x - west) / FIELD).toInt()
        }
        return grown.map { west + it % across * FIELD to rear + it / across * FIELD }
    }

    /** The uncut grass of one plot: where [map] says a mower cannot reach. In the world's own frame. */
    fun fringe(map: GroundMap, groundY: Double, terrain: Terrain = Terrain.NONE): Blades {
        val out = Growing(true)
        val across = 1.0 / map.du; val deep = 1.0 / map.dv
        // On a wide plot a little less to the metre, so a garden never costs more than a set amount.
        val step = max(STEP, STEP * kotlin.math.sqrt((across + deep) / 95.0))
        val nx = (across / step).toInt(); val nz = (deep / step).toInt()
        for (k in 0 until nz) for (i in 0 until nx) {
            val seed = k * 4096 + i
            val x = map.west + (i + h(seed * 3 + 1)) * step; val z = map.rear + (k + h(seed * 3 + 2)) * step
            val near = map.at(x, z, 1).toDouble()
            if (near < 0.30 || map.at(x, z, 2) < 0.6f) continue
            if (h(seed * 3 + 3) > 0.16 + 0.95 * near * near - 0.7 * map.at(x, z, 0)) continue
            // Away from what it grows against, and thicker here and there.
            val e = 0.09
            val gx = (map.at(x - e, z, 1) - map.at(x + e, z, 1)).toDouble(); val gz = (map.at(x, z - e, 1) - map.at(x, z + e, 1)).toDouble()
            bunch(out, Vec3(x, groundY + terrain.at(x, z), z), Vec3(gx, 0.0, gz) * 0.12, 0.05 + (0.055 + 0.085 * h(seed * 5 + 4)) * near, 4, seed)
        }
        return out.build()
    }

    /** The grass at the foot of each plant, which no mower reaches either; nothing under a bench or a lawn's own flowers. */
    fun round(bed: PlantBed, cx: Double, groundY: Double, cz: Double, terrain: Terrain = Terrain.NONE): Blades {
        val out = Growing(true)
        for (p in bed.plants) {
            val r = p.kind.foot * p.size
            val n = (2 * PI * (r + 0.05) / 0.10).toInt().coerceIn(5, 16)
            for (i in 0 until n) {
                val seed = p.seed * 131 + i
                val a = (i + 0.8 * h(seed)) * 2 * PI / n; val d = r * 0.85 + 0.02 + 0.10 * h(seed + 7)
                val x = cx + p.x + d * cos(a); val z = cz + p.z + d * sin(a)
                bunch(out, Vec3(x, groundY + terrain.at(x, z), z), Vec3(cos(a), 0.0, sin(a)) * 0.03, 0.07 + 0.08 * h(seed + 3), 4, seed * 17 + 5)
            }
        }
        return out.build()
    }

    private fun bunch(out: Growing, at: Vec3, lean: Vec3, tall: Double, blades: Int, seed: Int) {
        for (j in 0 until blades) {
            val a = j * 2.399963 + 6.28 * h(seed * 11 + 1); val r = 0.022 * h(seed * 13 + j)
            val foot = at + Vec3(r * cos(a), -0.012, r * sin(a))
            val high = tall * (0.62 + 0.6 * h(seed * 7 + j * 5)); val fan = high * (0.18 + 0.5 * h(seed * 19 + j * 3))
            out.blade(foot, foot + lean * (high / 0.12) + Vec3(fan * cos(a), high, fan * sin(a)), 0.0034 + 0.0018 * h(seed * 23 + j), h(seed * 29 + j), 2, Vec3(cos(a) * 0.4, 1.0, sin(a) * 0.4))
        }
    }

    private const val STEP = 0.118
}
