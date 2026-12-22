package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * What shows between the turf of a [Brow] and the stone under it: a belt of earth with roots and pebbles, as deep as
 * the stone leaves room for and gone where it comes up to the grass, and a boulder here and there that has weathered out
 * of the edge. Part of the rock's own mesh and draw, coloured per vertex.
 *
 * The belt begins inside the turf and is led on inwards until it is inside the stone ([foot]), so whatever the stone
 * does, nothing can be seen between them. [earth]: how deep it is at a place; [rock]: how far a point stands outside the
 * stone (negative inside), metres, true to about [sure].
 */
internal class BrowEarth(brow: Brow, earth: (Float, Float) -> Float, private val sure: Float, rock: (Float, Float, Float) -> Float) {
    val foot = FloatArray(brow.size * 3)
    val mesh: WorldMesh

    private val out = MeshBuilder()
    private val rgb = FloatArray(3)

    private fun vertex(p: Vec3, n: Vec3, c: FloatArray, light: Double) =
        out.vertex(p.x.toFloat(), p.y.toFloat(), p.z.toFloat(), n.x.toFloat(), n.y.toFloat(), n.z.toFloat(), c[0], c[1], c[2], light.coerceIn(0.0, 1.0).toFloat())

    init {
        val n = brow.size
        val deep = DoubleArray(n) { i -> earth(brow.ring[i].x.toFloat(), brow.ring[i].z.toFloat()).toDouble() }
        belt(brow, deep, rock)
        for (i in 0 until n) {
            val h = Scenery.hash01(i * 17 + 5)
            if (deep[i] > 0.16 && h < 0.24) root(brow, i, deep[i])
            if (deep[i] > 0.10 && h > 0.86) pebble(brow, i, deep[i])
        }
        var last = -9
        for (i in 0 until n) if (i - last > 9 && n - i > 5 && Scenery.hash01(i * 23 + 9) < 0.055) { last = i; boulder(brow, i) }
        mesh = out.build()
    }

    private fun lumps(p: Vec3, often: Double, salt: Float) = WorldNoise.value((p.x * often).toFloat(), (p.y * often).toFloat() + salt, (p.z * often).toFloat()).toDouble()

    private fun belt(brow: Brow, deep: DoubleArray, rock: (Float, Float, Float) -> Float) {
        val n = brow.size
        val rows = List(ROWS) { k ->
            List(n) { i ->
                val r = brow.roll[i]; val q = brow.hang[i]; val h = deep[i]
                val lump = (lumps(brow.ring[i], 1.7, 31f + k * 3) * 0.7 + (Scenery.hash01(i * 13 + k) - 0.5) * 0.6) * min(1.0, h * 4)
                when (k) {
                    0 -> brow.at(i, r * 0.55, q * 0.55)
                    1 -> brow.at(i, r * 0.62, q + 0.03)
                    2 -> brow.at(i, r * 0.50 + 0.07 * lump, q + 0.05 + 0.32 * h)
                    3 -> brow.at(i, r * 0.20 + 0.10 * lump, q + 0.08 + 0.68 * h)
                    4 -> brow.at(i, -0.06 + 0.05 * lump, q + 0.12 + h * 1.02)
                    else -> {
                        val y = q + 0.18 + h
                        // Inwards and a little down, as short a way as there is to where stone is all round it, or the most of it.
                        var found = brow.at(i, -LONGEST, y); var way = Double.MAX_VALUE; var most = Float.MAX_VALUE
                        for (lower in LOWER) {
                            var a = 0.2
                            while (a <= LONGEST && a + 1.5 * lower < way) {
                                val p = brow.at(i, -a, y + lower)
                                val x = p.x.toFloat(); val u = p.y.toFloat(); val z = p.z.toFloat()
                                // The worst of the place and of six round it: at a corner the drawn stone falls short of the measured.
                                val d = maxOf(maxOf(rock(x, u, z) + 0.7f * sure, rock(x - sure, u, z), rock(x + sure, u, z)), maxOf(rock(x, u, z - sure), rock(x, u, z + sure)), maxOf(rock(x, u - sure, z), rock(x, u + sure, z)))
                                if (d < -0.4f * sure) { found = p; way = a + 1.5 * lower; most = d }
                                else if (way == Double.MAX_VALUE && d < most) { found = p; most = d }
                                a += 0.12
                            }
                        }
                        found.also { foot[i * 3] = it.x.toFloat(); foot[i * 3 + 1] = it.y.toFloat(); foot[i * 3 + 2] = it.z.toFloat() }
                    }
                }
            }
        }
        val first = out.vertices
        for (k in 0 until ROWS) for (i in 0 until n) {
            val along = rows[k][(i + 1) % n] - rows[k][(i + n - 1) % n]
            val down = rows[min(k + 1, ROWS - 1)][i] - rows[(k - 1).coerceAtLeast(0)][i]
            val p = rows[k][i]
            // Dark topsoil under the grass, paler and drier below.
            val dry = (k / 4.0).coerceAtMost(1.0) * (0.55 + 0.45 * lumps(p, 0.8, 7f)) + 0.10 * (Scenery.hash01(i * 5 + k * 11) - 0.5)
            for (c in 0..2) rgb[c] = mix(DARK[c], DRY[c], dry.toFloat().coerceIn(0f, 1f))
            vertex(p, (along cross down).normalized(), rgb, LIGHT[k])
        }
        for (k in 0 until ROWS) for (i in 0 until n) {
            // The last strip closes it behind, inside the stone and the turf.
            val a = first + k * n; val b = first + (k + 1) % ROWS * n; val j = (i + 1) % n
            out.triangle(a + i, a + j, b + i); out.triangle(a + j, b + j, b + i)
        }
    }

    /** A root out of the earth: down along it, then free over the stone, thinner and thinner. */
    private fun root(brow: Brow, i: Int, deep: Double) {
        fun h(q: Int) = Scenery.hash01(i * 41 + q)
        val o = brow.out[i]; val side = Vec3(-o.z, 0.0, o.x)
        val thick = 0.016 + 0.026 * h(1)
        val long = deep * 0.8 + 0.25 + 0.55 * h(2)
        val sway = (h(3) - 0.5) * 0.9
        for (c in 0..2) rgb[c] = mix(BARK[c], PALE[c], h(4).toFloat())
        val first = out.vertices
        for (k in 0..JOINTS) {
            val t = k.toDouble() / JOINTS
            // It leaves the earth in a bow and falls back towards it.
            val mid = brow.at(i, brow.roll[i] * 0.45 + 0.11 * sin(t * PI * 0.9) + 0.03 * (h(9 + k) - 0.5), brow.hang[i] - 0.03 + long * t) + side * (sway * long * t * (0.4 + 0.6 * t) + 0.05 * (h(20 + k) - 0.5))
            if (k == JOINTS) { vertex(mid, o, rgb, 0.8); break }
            for (e in 0..2) {
                val a = e * 2 * PI / 3
                val n = o * cos(a) + side * sin(a)
                vertex(mid + n * (thick * (1 - 0.7 * t)), n, rgb, 0.45 + 0.4 * t)
            }
        }
        for (k in 0 until JOINTS) for (e in 0..2) {
            val f = (e + 1) % 3
            val a = first + k * 3 + e; val b = first + k * 3 + f
            if (k == JOINTS - 1) out.triangle(a, b, first + JOINTS * 3) else { out.triangle(a, b, a + 3); out.triangle(b, b + 3, a + 3) }
        }
        out.triangle(first, first + 2, first + 1)
    }

    private fun pebble(brow: Brow, i: Int, deep: Double) {
        val h = Scenery.hash01(i * 37 + 2)
        val size = 0.035 + 0.07 * h * h
        stone(brow.at(i, brow.roll[i] * (0.52 - 0.3 * h), brow.hang[i] + 0.08 + deep * (0.2 + 0.5 * Scenery.hash01(i * 37 + 3))), size, 1.0, i, 0.75, false)
    }

    private fun boulder(brow: Brow, i: Int) {
        val h = Scenery.hash01(i * 43 + 1)
        val size = 0.24 + 0.24 * h
        stone(brow.at(i, brow.roll[i] - 0.10, size * 0.50), size, 0.62, i + 700, 1.0, true)
    }

    /** One rounded, broken stone; [fine]: with every face cut in four. */
    private fun stone(at: Vec3, size: Double, flat: Double, seed: Int, light: Double, fine: Boolean) {
        val points = ArrayList(BuildSite.BALL)
        var faces = BuildSite.FACES
        if (fine) {
            val middles = HashMap<Int, Int>()
            fun middle(a: Int, b: Int) = middles.getOrPut(minOf(a, b) * 64 + maxOf(a, b)) { points += (points[a] + points[b]).normalized(); points.lastIndex }
            val cut = ArrayList<Int>(faces.size * 4)
            for (f in faces.indices step 3) {
                val a = faces[f]; val b = faces[f + 1]; val c = faces[f + 2]
                val ab = middle(a, b); val bc = middle(b, c); val ca = middle(c, a)
                cut += listOf(a, ab, ca, b, bc, ab, c, ca, bc, ab, bc, ca)
            }
            faces = cut.toIntArray()
        }
        val turn = Scenery.hash01(seed * 3 + 1) * PI; val tone = Scenery.hash01(seed * 5 + 2)
        val first = out.vertices
        for ((k, d) in points.withIndex()) {
            val r = size * (1 + 0.42 * WorldNoise.value((d.x * 1.3).toFloat() + seed, (d.y * 1.3).toFloat(), (d.z * 1.3).toFloat()) + 0.18 * (Scenery.hash01(seed * 41 + k) - 0.5))
            val x = d.x * cos(turn) - d.z * sin(turn); val z = d.x * sin(turn) + d.z * cos(turn)
            for (c in 0..2) rgb[c] = mix(GREY[c], MOSS[c], if (fine) ramp(0.35f, 0.95f, d.y.toFloat() + 0.5f * (tone.toFloat() - 0.6f)) else 0f) * (0.8f + 0.35f * tone.toFloat())
            vertex(at + Vec3(x * r, d.y * flat * r, z * r), Vec3(x, d.y / flat, z).normalized(), rgb, light * (0.72 + 0.28 * d.y))
        }
        for (f in faces.indices step 3) out.triangle(first + faces[f], first + faces[f + 1], first + faces[f + 2])
    }

    private companion object {
        const val ROWS = 6
        const val JOINTS = 4
        /** How far in the belt may be led before it gives up, and how much lower than it would end by itself. */
        const val LONGEST = 2.6
        val LOWER = doubleArrayOf(0.0, 0.15, 0.3, 0.5, 0.75, 1.0)
        // Linear albedo, as the stone's own.
        val DARK = floatArrayOf(0.085f, 0.052f, 0.030f)
        val DRY = floatArrayOf(0.300f, 0.195f, 0.115f)
        val BARK = floatArrayOf(0.150f, 0.090f, 0.050f)
        val PALE = floatArrayOf(0.330f, 0.225f, 0.130f)
        val GREY = floatArrayOf(0.400f, 0.390f, 0.365f)
        val MOSS = floatArrayOf(0.115f, 0.165f, 0.045f)
        /** The light that reaches each row: none inside the turf, most where the belt stands free. */
        val LIGHT = doubleArrayOf(0.25, 0.38, 0.62, 0.78, 0.66, 0.4)
    }
}
