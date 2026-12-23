package com.buildplan.preview.presentation

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One bird of each kind as triangles, one unit from wing tip to wing tip, looking along +z. Every vertex knows two
 * places: spread, and folded as a bird sits; the wings carry how far out along the arm they are, so `birds.mat` can
 * bend them at the shoulder and at the wrist. A few hundred triangles: close by it is a bird with a beak, an eye-stripe
 * and legs, and from across the garden it is the right silhouette, which is all anyone ever sees of one.
 */
internal class BirdShape(
    val positions: FloatArray, val folded: FloatArray, val normals: FloatArray,
    /** sRGB, and how much sky reaches it. */
    val colours: FloatArray,
    /** Left -1 … 1 right along a wing, 0 on the body; below -1.5 or above 1.5 the tail, by the side of it. */
    val arm: FloatArray, val indices: ShortArray,
    /** Half the body's width at the shoulder, the shoulder's height, where along the wing the wrist is, and how high it stands. */
    val shoulder: FloatArray,
) {
    val vertexCount get() = positions.size / 3

    /** 36 bytes a vertex: place, folded place, normal with the arm, colour. */
    val packed: ByteBuffer by lazy {
        val b = ByteBuffer.allocateDirect(vertexCount * STRIDE).order(ByteOrder.nativeOrder())
        for (v in 0 until vertexCount) {
            for (c in 0..2) b.putFloat(positions[v * 3 + c])
            for (c in 0..2) b.putFloat(folded[v * 3 + c])
            for (c in 0..2) b.putShort((normals[v * 3 + c].coerceIn(-1f, 1f) * 32767).toInt().toShort())
            b.putShort((arm[v] / 2f * 32767).toInt().toShort())
            for (c in 0..3) b.put((colours[v * 4 + c].coerceIn(0f, 1f) * 255 + 0.5f).toInt().toByte())
        }
        b.rewind() as ByteBuffer
    }

    companion object {
        const val STRIDE = 36
        fun of(kind: BirdKind): BirdShape = made.getValue(kind)
        private val made by lazy { BirdKind.entries.associateWith { Maker(it).build() } }
    }

    /** The measures of a kind, in wing spans. */
    private class Look(
        val length: Float, val girth: Float, val tall: Float,
        /** The wing's width at the body and just before its tip, how far the tip lies behind the shoulder, and where the wrist is. */
        val root: Float, val tip: Float, val sweep: Float, val wrist: Float, val fingers: Boolean,
        val tail: Float, val fan: Float, val fork: Float, val beak: Float, val head: Float, val leg: Float,
        val back: Int, val belly: Int, val crown: Int, val cheek: Int, val wing: Int, val under: Int, val tailTone: Int, val beakTone: Int,
    )

    private class Maker(private val kind: BirdKind) {
        private val look = when (kind) {
            BirdKind.SWALLOW -> Look(0.36f, 0.052f, 0.050f, 0.135f, 0.030f, 0.17f, 0.34f, false, 0.24f, 0.050f, 0.16f, 0.022f, 0.92f, 0.03f,
                0x242c44, 0xeaddc9, 0x222a42, 0x9a4a35, 0x20263a, 0xada192, 0x1d2335, 0x15171c)
            BirdKind.CROW -> Look(0.36f, 0.066f, 0.066f, 0.205f, 0.120f, 0.04f, 0.42f, true, 0.17f, 0.085f, -0.02f, 0.066f, 0.86f, 0.065f,
                0x8d8f92, 0x9a9b9d, 0x17181c, 0x17181c, 0x1a1b20, 0x24262b, 0x17181c, 0x1b1c20)
            BirdKind.TIT -> Look(0.48f, 0.105f, 0.105f, 0.27f, 0.13f, 0.05f, 0.40f, false, 0.25f, 0.062f, 0.02f, 0.034f, 0.94f, 0.075f,
                0x7f8f45, 0xf2d13c, 0x17181d, 0xf6f4ec, 0x6d8496, 0xa9b3b6, 0x54687c, 0x1c1d20)
            BirdKind.BUZZARD -> Look(0.34f, 0.066f, 0.062f, 0.235f, 0.150f, 0.02f, 0.44f, true, 0.17f, 0.105f, -0.03f, 0.026f, 0.80f, 0.05f,
                0x574a3f, 0xcdbfa9, 0x584b40, 0x78685a, 0x504338, 0xded3c0, 0x84725f, 0x3a3228)
            BirdKind.OWL -> Look(0.34f, 0.088f, 0.088f, 0.220f, 0.170f, 0.02f, 0.44f, false, 0.12f, 0.085f, -0.02f, 0.014f, 1.16f, 0.05f,
                0x8a6d4e, 0xe0d2b6, 0x8f7354, 0xd9c7a6, 0x846649, 0xe3d6bc, 0x7d6145, 0x5a4b36)
            BirdKind.BAT -> Look(0.25f, 0.050f, 0.048f, 0.200f, 0.090f, 0.09f, 0.40f, false, 0.05f, 0.050f, -0.02f, 0.010f, 0.95f, 0f,
                0x3a2f2a, 0x4a3d36, 0x3a2f2a, 0x3a2f2a, 0x2b2422, 0x352b28, 0x2b2422, 0x2b2422)
        }

        private val p = ArrayList<Float>(); private val f = ArrayList<Float>(); private val n = ArrayList<Float>(); private val c = ArrayList<Float>(); private val a = ArrayList<Float>()
        private val order = ArrayList<Short>()
        private val xs = look.girth * 0.62f
        private val ys = look.tall * 0.42f
        /** The wing's leading edge at the body. */
        private val zs = look.length * 0.20f

        private fun vertex(x: Float, y: Float, z: Float, fx: Float, fy: Float, fz: Float, nx: Float, ny: Float, nz: Float, tone: Int, sky: Float, arm: Float = 0f): Int {
            p += listOf(x, y, z); f += listOf(fx, fy, fz)
            val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            n += listOf(nx / l, ny / l, nz / l)
            c += listOf((tone shr 16 and 255) / 255f, (tone shr 8 and 255) / 255f, (tone and 255) / 255f, sky)
            a += arm
            return a.size - 1
        }

        private fun quad(i: Int, j: Int, k: Int, l: Int) { for (v in intArrayOf(i, j, k, i, k, l)) order += v.toShort() }

        private fun mix(x: Int, y: Int, t: Float): Int {
            fun ch(s: Int) = ((x shr s and 255) * (1 - t) + (y shr s and 255) * t).toInt().coerceIn(0, 255)
            return ch(16) shl 16 or (ch(8) shl 8) or ch(0)
        }

        /** Half-width and half-height of the body at [t], 0 the tail's root … 1 the tip of the head. */
        private fun round(t: Float): Float {
            val trunk = sin(PI.toFloat() * (t / 0.86f).coerceIn(0f, 1f).toDouble().pow(0.62).toFloat()).coerceAtLeast(0f).toDouble().pow(0.75).toFloat()
            val h = (t - 0.84f) / 0.155f
            val head = if (abs(h) < 1f) sqrt(1 - h * h) * 0.70f * look.head else 0f
            return max(max(trunk * (1f - 0.12f * t), head), if (t < 0.5f) 0.16f else 0f)
        }

        private fun body() {
            val rings = 15; val sides = 10
            val L = look.length
            val at = Array(rings) { r ->
                val t = r / (rings - 1f)
                val w = round(t)
                val z = L * (t - 0.52f)
                // A bird's breast hangs, its back is nearly straight.
                val lift = look.tall * (0.16f * (t - 0.45f) + if (t > 0.72f) 0.16f * ((t - 0.72f) / 0.28f) else 0f)
                IntArray(sides) { s ->
                    val u = 2 * PI.toFloat() * s / sides
                    val x = sin(u) * w * look.girth
                    val y = cos(u) * w * look.tall * (if (cos(u) < 0f) 1.12f else 0.92f) + lift
                    val slope = -(round(min(1f, t + 0.05f)) - round(max(0f, t - 0.05f))) * look.girth / (0.1f * L)
                    val high = cos(u)
                    var tone = mix(look.belly, look.back, smooth((high + 0.25f) / 0.45f))
                    if (t > 0.70f) {
                        val crown = if (kind == BirdKind.SWALLOW) (if (high < 0.1f && t > 0.8f) look.cheek else look.crown)
                            else if (abs(high) < 0.45f && t > 0.74f && t < 0.93f) look.cheek else look.crown
                        tone = mix(tone, crown, smooth((t - 0.70f) / 0.06f))
                    }
                    // The great tit's tie.
                    if (kind == BirdKind.TIT && high < -0.92f && t > 0.30f) tone = look.crown
                    if (kind == BirdKind.BUZZARD || kind == BirdKind.OWL) tone = mix(tone, look.back, 0.35f * (Scenery.hash01(r * 37 + s * 101).toFloat()))
                    vertex(x, y, z, x, y, z, sin(u) / look.girth, cos(u) / look.tall, slope / look.girth, tone, 0.62f + 0.38f * (high * 0.5f + 0.5f))
                }
            }
            for (r in 0 until rings - 1) for (s in 0 until sides) { val q = (s + 1) % sides; quad(at[r][s], at[r + 1][s], at[r + 1][q], at[r][q]) }
            // The beak: four sides to a point, a little below the middle of the head.
            val z0 = L * 0.445f; val y0 = look.tall * 0.30f; val r0 = look.beak * 0.34f + 0.006f
            val tip = floatArrayOf(0f, y0 - look.beak * (if (kind == BirdKind.BUZZARD || kind == BirdKind.OWL) 0.55f else 0.12f), L * 0.48f + look.beak)
            for (s in 0 until 4) {
                val u = PI.toFloat() / 2 * s; val q = u + PI.toFloat() / 2
                val nx = sin((u + q) / 2); val ny = cos((u + q) / 2)
                val i = vertex(sin(u) * r0, y0 + cos(u) * r0, z0, sin(u) * r0, y0 + cos(u) * r0, z0, nx, ny, 0.3f, look.beakTone, 0.9f)
                val j = vertex(sin(q) * r0, y0 + cos(q) * r0, z0, sin(q) * r0, y0 + cos(q) * r0, z0, nx, ny, 0.3f, look.beakTone, 0.9f)
                val k = vertex(tip[0], tip[1], tip[2], tip[0], tip[1], tip[2], nx, ny, 0.3f, look.beakTone, 0.9f)
                for (v in intArrayOf(i, k, j)) order += v.toShort()
            }
            if (look.leg > 0f) for (side in intArrayOf(-1, 1)) {
                // Drawn up in flight, put down to sit: the feet are where the perch is, the bird leans over them.
                val lx = side * look.girth * 0.34f; val top = -look.tall * 0.55f; val w = 0.010f
                val foot = floatArrayOf(lx, top - look.leg * 0.86f, -look.leg * 0.50f)
                for (s in 0 until 3) {
                    val u = 2 * PI.toFloat() * s / 3; val q = 2 * PI.toFloat() * (s + 1) / 3
                    val nx = sin((u + q) / 2); val nz = cos((u + q) / 2)
                    val v = listOf(u, q).map { e -> vertex(lx, top + 0.01f, 0f, lx + sin(e) * w, top + 0.02f, cos(e) * w, nx, 0f, nz, 0x4a4238, 0.5f) }
                    val b = listOf(u, q).map { e -> vertex(lx, top + 0.01f, 0f, foot[0] + sin(e) * w * 1.4f, foot[1], foot[2] + cos(e) * w * 2.2f, nx, 0f, nz, 0x4a4238, 0.7f) }
                    quad(v[0], b[0], b[1], v[1])
                }
            }
        }

        private fun wing(side: Int) {
            val along = 9; val chords = 5
            val reach = 0.5f - xs
            // Folded, the tip lies over the root of the tail and the hand under the arm.
            val end = -look.length * 0.46f - look.tail * (if (kind == BirdKind.SWALLOW) 0.62f else 0.26f)
            for (up in intArrayOf(1, -1)) {
                val grid = Array(along) { i ->
                    val u = i / (along - 1f)
                    // The arm keeps its width; the hand runs out to a point, or to fingers.
                    val hand = ((u - look.wrist) / (1 - look.wrist)).coerceIn(0f, 1f)
                    var width = if (u < look.wrist) look.root * (1f + 0.04f * sin(PI.toFloat() * u / look.wrist)) else look.root + (look.tip - look.root) * hand
                    if (!look.fingers) width *= sqrt((1f - hand.toDouble().pow(if (kind == BirdKind.SWALLOW || kind == BirdKind.BAT) 2.2 else 4.0)).coerceAtLeast(0.006)).toFloat()
                    else width *= 1f - 0.30f * smooth((hand - 0.72f) / 0.28f)
                    val front = zs + look.root * 0.16f * sin(PI.toFloat() * min(1f, u / max(look.wrist * 1.5f, 0.1f)) * 0.5f) - look.sweep * hand.toDouble().pow(1.35).toFloat()
                    IntArray(chords) { k ->
                        val s = k / (chords - 1f)
                        val x = side * (xs + reach * u)
                        var z = front - width * s
                        // The trailing edge is feathers: a broad wing's hand ends in separate ones.
                        if (look.fingers && k == chords - 1 && i >= along - 4) z += width * (if (i % 2 == 0) 0.22f else -0.10f)
                        val thick = (0.20f * (1 - u) + 0.05f) * look.tall * sin(PI.toFloat() * min(1f, s * 1.35f + 0.12f)).coerceAtLeast(0f)
                        val camber = look.root * 0.09f * sin(PI.toFloat() * min(1f, s * 1.2f)) * (1 - 0.5f * u)
                        val y = ys + camber + up * thick * 0.5f
                        // Folded: along the flank, the leading edge below, the tip crossing over the tail.
                        val fz = (zs - 0.01f) + (end - zs) * (if (u < look.wrist) u / look.wrist * 0.16f else 0.16f + 0.84f * hand) - 0.02f * s
                        val t = (fz / look.length + 0.52f).coerceIn(0f, 1f)
                        val wide = round(t) * look.girth * (if (fz < -look.length * 0.5f) 0.35f else 1.05f) * (0.62f + 0.38f * s)
                        val fx = side * (wide + 0.006f + (if (up > 0) 0.006f else 0f))
                        val fy = look.tall * 0.62f - (1 - s) * look.tall * 1.05f * (1 - 0.70f * hand)
                        val edge = smooth((s - 0.55f) / 0.35f); val far = smooth((u - 0.62f) / 0.3f)
                        var tone = if (up > 0) look.wing else look.under
                        when (kind) {
                            BirdKind.BUZZARD -> tone = if (up > 0) mix(tone, 0x35281d, 0.8f * max(edge * 0.6f, far)) else mix(tone, 0x33271d, max(edge * 0.75f, far * 0.95f))
                            BirdKind.CROW -> tone = mix(tone, 0x0c0d10, 0.5f * far)
                            BirdKind.TIT -> { if (up > 0 && abs(u - 0.42f) < 0.07f && s in 0.2f..0.8f) tone = 0xeef1ee; tone = mix(tone, 0x39434d, 0.6f * edge) }
                            BirdKind.OWL -> tone = mix(tone, 0x4c3a29, if ((i * 3 + k) % 4 == 0) 0.7f else 0.1f)
                            else -> Unit
                        }
                        vertex(x, y, z, fx, fy, fz, side * -0.12f * up, up.toFloat(), 0.22f * (0.4f - s) * up, tone, if (up > 0) 1f else 0.72f, side * max(u, 0.002f))
                    }
                }
                for (i in 0 until along - 1) for (k in 0 until chords - 1) {
                    val q = intArrayOf(grid[i][k], grid[i + 1][k], grid[i + 1][k + 1], grid[i][k + 1])
                    if ((side > 0) == (up > 0)) quad(q[0], q[1], q[2], q[3]) else quad(q[3], q[2], q[1], q[0])
                }
            }
        }

        private fun tail() {
            val spokes = 7
            val z0 = -look.length * 0.44f; val w0 = look.girth * 0.30f
            for (up in intArrayOf(1, -1)) {
                val inner = IntArray(spokes); val middle = IntArray(spokes); val outer = IntArray(spokes)
                for (i in 0 until spokes) {
                    val s = 2f * i / (spokes - 1) - 1
                    val len = look.tail * (1f + look.fork / max(look.tail, 0.01f) * (abs(s).toDouble().pow(3.0).toFloat() - 0.35f))
                    val tone = if (up > 0) look.tailTone else mix(look.tailTone, look.under, 0.45f)
                    val y = up * 0.004f
                    fun at(r: Float): Int {
                        val x = s * (w0 + (look.fan - w0) * r)
                        val z = z0 - len * r
                        return vertex(x, y + 0.01f * (1 - r), z, x * 0.55f, y + 0.01f * (1 - r), z, 0f, up.toFloat(), 0f, tone, if (up > 0) 1f else 0.7f, if (s < 0) -1.75f else 1.75f)
                    }
                    inner[i] = at(0f); middle[i] = at(0.55f); outer[i] = at(1f)
                }
                for (i in 0 until spokes - 1) for ((r, q) in listOf(inner to middle, middle to outer))
                    if (up > 0) quad(r[i], r[i + 1], q[i + 1], q[i]) else quad(q[i], q[i + 1], r[i + 1], r[i])
            }
        }

        private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

        fun build(): BirdShape {
            body(); wing(1); wing(-1); tail()
            return BirdShape(p.toFloatArray(), f.toFloatArray(), n.toFloatArray(), c.toFloatArray(), a.toFloatArray(), order.toShortArray(), floatArrayOf(xs, ys, look.wrist,
                (0.55f * look.tall + 0.86f * look.leg) * cos(Birds.STANDING) + 0.50f * look.leg * sin(Birds.STANDING)))
        }
    }
}
