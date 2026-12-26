package com.buildplan.preview.presentation

import com.buildplan.preview.costs.PlanRegion
import com.buildplan.preview.math.Vec3
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The statistics as things that stand in the scene (1425): the ring of the breakdown and a block on each room's floor.
 * Nothing here is part of the house or can be picked; it is told once a frame what to draw.
 *
 * The ring's sectors are all of one height, so the share of the angle is the share of the solid too; a sector is told
 * apart by being lifted, never by being taller. A block has the outline of its room and the height of what a square
 * metre of it cost, so its volume is the money.
 */
internal data class SpendingForm(val ring: Ring?, val blocks: List<Block>) {
    /** [from] and [turns] in turns from noon, clockwise; [lift] in ring heights; [colour] sRGB; [back]: 1 stands aside for the chosen one. */
    data class Sector(val from: Float, val turns: Float, val lift: Float, val colour: Int, val back: Float)

    /** Lies on the lawn (and then on the snow of it) or on a floor. [rise] 0..1 out of the ground. */
    data class Ring(val center: Vec3, val radius: Double, val rise: Float, val onLawn: Boolean, val sectors: List<Sector>)

    /** [height] in metres as it stands now. */
    data class Block(val shape: RoomBlock, val height: Float, val colour: Int)

    companion object {
        const val INNER = 0.60
        /** Of the outer radius. */
        const val HEIGHT = 0.17
        /** The tallest block, metres: under the top of the walls round it. */
        const val TALLEST = 2.1

        /** What a room's block is high: in one measure for the storey, its dearest square metre [TALLEST]. */
        fun heights(perM2: List<Double>): List<Double> {
            val most = perM2.maxOrNull()?.takeIf { it > 0 } ?: return perM2.map { 0.0 }
            return perM2.map { it / most * TALLEST }
        }

        /** The same measure once more in the colour, so a low block and a high one differ from straight above too. */
        fun shade(height: Double): Int {
            val t = Math.pow((height / TALLEST).coerceIn(0.0, 1.0), 0.8)
            fun c(shift: Int) = ((LOW shr shift and 255) + ((HIGH shr shift and 255) - (LOW shr shift and 255)) * t).toInt()
            return (255 shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
        private const val LOW = 0xDDEFE6
        private const val HIGH = 0x0B7D68
    }
}

/** A room's floor drawn in from its walls, so it stands as a thing of its own and raised one metre; whoever draws it scales it to its height. */
internal class RoomBlock(val id: String, region: PlanRegion, val floor: Double) {
    val vertices: ByteBuffer
    val indices: ByteBuffer
    val vertexCount: Int
    val indexCount: Int
    val minX = region.bounds.minX; val maxX = region.bounds.maxX; val minZ = region.bounds.minZ; val maxZ = region.bounds.maxZ

    init {
        val t = region.triangles
        // Each corner of the outline moves in along both the walls that meet there.
        val inward = HashMap<Long, DoubleArray>()
        class Side(val ax: Double, val az: Double, val bx: Double, val bz: Double, val nx: Double, val nz: Double)
        val sides = region.edges.mapNotNull { e ->
            val dx = e.b.x - e.a.x; val dz = e.b.z - e.a.z; val l = hypot(dx, dz)
            if (l < 1e-4) return@mapNotNull null
            var nx = -dz / l; var nz = dx / l
            val mx = (e.a.x + e.b.x) / 2; val mz = (e.a.z + e.b.z) / 2
            if (!region.contains(com.buildplan.preview.costs.PlanPoint(mx + nx * 0.02, mz + nz * 0.02))) { nx = -nx; nz = -nz }
            for (p in listOf(e.a, e.b)) {
                val sum = inward.getOrPut(key(p.x, p.z)) { DoubleArray(4) }
                // Two walls in one line push once, two at a corner push each its own way.
                if (sum[0] * nx + sum[1] * nz < 0.7 * hypot(sum[0], sum[1]) || sum[2] == 0.0) { sum[0] += nx; sum[1] += nz; sum[2] += 1.0 }
            }
            Side(e.a.x, e.a.z, e.b.x, e.b.z, nx, nz)
        }
        fun moved(x: Double, z: Double): Pair<Double, Double> = inward[key(x, z)]?.let { x + it[0] * INSET to z + it[1] * INSET } ?: (x to z)

        val count = t.size / 2 + sides.size * 4
        val v = SolidWriter(count)
        val ix = ArrayList<Int>()
        for (i in 0 until t.size / 6) {
            val p = (0..2).map { moved(t[i * 6 + it * 2], t[i * 6 + it * 2 + 1]) }
            val up = (p[1].second - p[0].second) * (p[2].first - p[0].first) - (p[1].first - p[0].first) * (p[2].second - p[0].second)
            val at = v.size
            for ((x, z) in p) v.put(x.toFloat(), 1f, z.toFloat(), 0f, 1f, 0f)
            ix += at; ix += if (up >= 0) at + 1 else at + 2; ix += if (up >= 0) at + 2 else at + 1
        }
        for (s in sides) {
            val a = moved(s.ax, s.az); val b = moved(s.bx, s.bz)
            // Looks out of the room's middle: away from [nx], [nz].
            val turn = (b.first - a.first) * -s.nz - (b.second - a.second) * -s.nx
            val (p, q) = if (turn >= 0) a to b else b to a
            val at = v.size
            val nx = -s.nx.toFloat(); val nz = -s.nz.toFloat()
            v.put(p.first.toFloat(), 0f, p.second.toFloat(), nx, 0f, nz); v.put(q.first.toFloat(), 0f, q.second.toFloat(), nx, 0f, nz)
            v.put(q.first.toFloat(), 1f, q.second.toFloat(), nx, 0f, nz); v.put(p.first.toFloat(), 1f, p.second.toFloat(), nx, 0f, nz)
            ix += at; ix += at + 2; ix += at + 1; ix += at; ix += at + 3; ix += at + 2
        }
        vertices = v.done(); vertexCount = v.size
        indices = SolidWriter.ints(ix.toIntArray()); indexCount = ix.size
    }

    private fun key(x: Double, z: Double) = Math.round(x * 500) * 4_000_003L + Math.round(z * 500)

    companion object { const val INSET = 0.18 }
}

/** Position and packed tangent frame, ready for the card. */
internal class SolidWriter(vertices: Int) {
    private val out: ByteBuffer = ByteBuffer.allocateDirect(vertices * STRIDE).order(java.nio.ByteOrder.nativeOrder())
    var size = 0
        private set

    fun put(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float) {
        out.putFloat(x).putFloat(y).putFloat(z)
        // The shortest turn that takes z to the normal; w stays positive, as a frame of the right hand wants it.
        val w = 1f + nz
        val l = sqrt(nx * nx + ny * ny + w * w)
        if (l < 1e-3f) { out.putShort(Short.MAX_VALUE).putShort(0).putShort(0).putShort(1) }
        else { val k = 32766f / l; out.putShort((-ny * k).toInt().toShort()).putShort((nx * k).toInt().toShort()).putShort(0).putShort(maxOf(1, (w * k).toInt()).toShort()) }
        size++
    }

    fun done(): ByteBuffer = out.also { it.rewind() }
    fun restart() { out.clear(); size = 0 }

    companion object {
        const val STRIDE = 20
        fun ints(values: IntArray): ByteBuffer = ByteBuffer.allocateDirect(values.size * 4).order(java.nio.ByteOrder.nativeOrder()).also { it.asIntBuffer().put(values) }
    }
}

/** One sector of the ring as a solid of a fixed number of corners, so that it can turn and grow without a new mesh. */
internal object SectorSolid {
    private const val STEPS = 56
    private const val STRIPS = 5
    const val VERTICES = STRIPS * 2 * (STEPS + 1) + 2 * 6
    const val INDICES = STRIPS * STEPS * 6 + 2 * 4 * 3
    /** Between two sectors, in outer radii, the same width all the way in. */
    private const val GAP = 0.022
    private const val EDGE = 0.022

    /** Across the band, outside to inside: how far out and how high (of the radius). */
    private val PROFILE = arrayOf(
        doubleArrayOf(1.0, 0.0), doubleArrayOf(1.0, SpendingForm.HEIGHT - EDGE), doubleArrayOf(1.0 - EDGE, SpendingForm.HEIGHT),
        doubleArrayOf(SpendingForm.INNER + EDGE, SpendingForm.HEIGHT), doubleArrayOf(SpendingForm.INNER, SpendingForm.HEIGHT - EDGE), doubleArrayOf(SpendingForm.INNER, 0.0),
    )

    fun indices(): ByteBuffer {
        val out = IntArray(INDICES)
        var n = 0
        for (s in 0 until STRIPS) for (i in 0 until STEPS) {
            val a = (s * (STEPS + 1) + i) * 2
            out[n++] = a; out[n++] = a + 1; out[n++] = a + 2; out[n++] = a + 1; out[n++] = a + 3; out[n++] = a + 2
        }
        val ends = STRIPS * 2 * (STEPS + 1)
        for (k in 1..4) { out[n++] = ends; out[n++] = ends + k + 1; out[n++] = ends + k }
        for (k in 1..4) { out[n++] = ends + 6; out[n++] = ends + 6 + k; out[n++] = ends + 6 + k + 1 }
        return SolidWriter.ints(out)
    }

    /** About the ring's own middle, on the ground; [whole]: the only sector, with no gap to a neighbour. */
    fun write(out: SolidWriter, radius: Double, from: Double, turns: Double, whole: Boolean) {
        out.restart()
        val a0 = 2 * PI * from - PI / 2; val sweep = 2 * PI * turns
        // The gap is a slot with straight sides: it takes more of the angle the nearer the middle.
        fun inset(r: Double) = if (whole) 0.0 else min(GAP / 2 / r, sweep * 0.42)
        for (s in 0 until STRIPS) {
            val p = PROFILE[s]; val q = PROFILE[s + 1]
            // Out of the profile: to the side it was drawn from.
            val dr = q[0] - p[0]; val dy = q[1] - p[1]; val l = hypot(dr, dy)
            val nr = dy / l; val ny = -dr / l
            for (i in 0..STEPS) for (c in arrayOf(p, q)) {
                val e = inset(c[0])
                val a = a0 + e + (sweep - 2 * e) * i / STEPS
                val x = cos(a); val z = sin(a)
                out.put((x * c[0] * radius).toFloat(), (c[1] * radius).toFloat(), (z * c[0] * radius).toFloat(), (x * nr).toFloat(), ny.toFloat(), (z * nr).toFloat())
            }
        }
        for (end in 0..1) {
            val a = if (end == 0) a0 else a0 + sweep
            val side = if (end == 0) 1.0 else -1.0
            val nx = (sin(a) * side).toFloat(); val nz = (-cos(a) * side).toFloat()
            for (c in PROFILE) {
                val b = a + side * inset(c[0])
                out.put((cos(b) * c[0] * radius).toFloat(), (c[1] * radius).toFloat(), (sin(b) * c[0] * radius).toFloat(), nx, 0f, nz)
            }
        }
        out.done()
    }
}
