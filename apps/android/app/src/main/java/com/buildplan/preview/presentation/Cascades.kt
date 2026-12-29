package com.buildplan.preview.presentation

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Water that falls over rock (OWNER, 1433: "zrób także audyt wodospadów, bo teraz wyglądają słabo i kwadratowo, więcej
 * efektów potrzeba, aby były prawdziwsze").
 *
 * What was square: one path for the whole width, hung as two flat sheets with straight sides, three flat cards of spray.
 * Now the width falls in columns, each worked out by itself: it leaves the sill with its own speed, falls, strikes what
 * stands in its way, runs over it, churned white, and falls again from its edge. So one fall is a stair of falls, folded
 * as deep as the rock under it, and its sides wander. Where it strikes, soft puffs burst and drops fly, and over the
 * cloud it falls into mist rolls outwards. Everything is worked out once, off the UI thread; `water.mat` and `spray.mat`
 * move it with one number.
 */
internal object Cascades {
    /** A place water leaves rock: the middle of its lip, the way it faces (level, unit), half its width, where it ends. */
    class Lip(val x: Float, val y: Float, val z: Float, val ox: Float, val oz: Float, val half: Float, val bottom: Float, val seed: Float,
        /** How far back it comes out of the rock, and how far its sill stands out. */
        val back: Float, val sill: Float,
        /** Metres to one unit of all these. */
        val metre: Float = 1f,
        /** How wide its threads are drawn: far falls are drawn broader than they are. */
        val coarse: Float = 1f,
        /** Whether it ends in the cloud, or thins out in the air. */
        val cloud: Boolean = true)

    /** Where the rock lets water be: the nearest place at or beyond [out] from the lip, [across] from its middle, at height [y], that is clear of it. */
    fun interface Rock { fun clear(across: Float, y: Float, out: Float): Float }

    /** The falls of one place: two meshes for the card. */
    class Mesh(val water: ByteBuffer, val waterIndices: ByteBuffer, val waterVertices: Int, val waterCount: Int,
        val spray: ByteBuffer, val sprayIndices: ByteBuffer, val sprayVertices: Int, val sprayCount: Int) {
        /** The same water higher or lower by [by] at each place: the rock it leaves has been bent. */
        fun lifted(by: (Float, Float, Float) -> Float): Mesh {
            fun moved(b: ByteBuffer, stride: Int): ByteBuffer {
                val out = ByteBuffer.allocateDirect(b.capacity()).order(ByteOrder.nativeOrder())
                out.put(b.duplicate().apply { rewind() }); out.rewind()
                for (o in 0 until out.capacity() step stride) out.putFloat(o + 4, out.getFloat(o + 4) + by(out.getFloat(o), out.getFloat(o + 4), out.getFloat(o + 8)))
                return out
            }
            return Mesh(moved(water, WATER_STRIDE), waterIndices, waterVertices, waterCount, moved(spray, SPRAY_STRIDE), sprayIndices, sprayVertices, sprayCount)
        }
    }

    /** Position, (across −1..1, seconds fallen, share of the way, the fall's number + 1 for the veil), (across in metres, foam). */
    const val WATER_STRIDE = 36
    /** Where it bursts, (corner x, corner y, its own moment, its kind), (size in metres, bearing). */
    const val SPRAY_STRIDE = 36
    const val PUFF = 0f
    const val DROP = 1f
    const val MIST = 2f

    private const val ROWS = 44
    private const val CAVE = 4
    /** Metres a second squared: a fall seen from as far as an island is is slower than one stood under. */
    private const val PULL = 5.5f

    class Builder {
        private var water = FloatArray(9 * 4096); private var vertices = 0
        private var faces = IntArray(6 * 4096); private var count = 0
        private var spray = FloatArray(9 * 1024); private var puffs = 0

        private fun vertex(x: Float, y: Float, z: Float, u: Float, time: Float, share: Float, own: Float, metres: Float, foam: Float) {
            if ((vertices + 1) * 9 > water.size) water = water.copyOf(water.size * 2)
            val o = vertices++ * 9
            water[o] = x; water[o + 1] = y; water[o + 2] = z; water[o + 3] = u; water[o + 4] = time; water[o + 5] = share; water[o + 6] = own; water[o + 7] = metres; water[o + 8] = foam
        }
        private fun face(a: Int, b: Int, c: Int) { if (count + 3 > faces.size) faces = faces.copyOf(faces.size * 2); faces[count++] = a; faces[count++] = b; faces[count++] = c }

        private fun burst(x: Float, y: Float, z: Float, kind: Float, size: Float, bearing: Float, seed: Float) {
            if ((puffs + 1) * 36 > spray.size) spray = spray.copyOf(spray.size * 2)
            for ((k, c) in CORNERS.withIndex()) {
                val o = (puffs * 4 + k) * 9
                spray[o] = x; spray[o + 1] = y; spray[o + 2] = z; spray[o + 3] = c[0]; spray[o + 4] = c[1]; spray[o + 5] = seed; spray[o + 6] = kind; spray[o + 7] = size; spray[o + 8] = bearing
            }
            puffs++
        }

        fun pour(lip: Lip, rock: Rock) {
            val m = lip.metre
            val drop = lip.y - lip.bottom
            val across = (lip.half * m / lip.coarse * 2.6f).toInt().coerceIn(3, 13)
            val rows = if (drop * m / lip.coarse < 7f) ROWS / 2 else ROWS
            val n = across + 1
            fun h(i: Int) = Scenery.hash01(i * 7 + (lip.seed * 9973).toInt()).toFloat()
            val out = Array(n) { FloatArray(rows) }; val time = Array(n) { FloatArray(rows) }; val foam = Array(n) { FloatArray(rows) }
            // Rows close together under the lip, where it bends.
            val y = FloatArray(rows) { j -> if (j < CAVE) lip.y else lip.y - 0.02f / m - (drop - 0.02f / m) * ((j - CAVE + 1f) / (rows - CAVE)).pow(1.22f) }
            class Hit(val a: Int, val y: Float, val out: Float, val hard: Float)
            val hits = ArrayList<Hit>()
            for (a in 0 until n) {
                val q = (2f * a / across - 1f) * lip.half * 0.94f
                for (j in 0 until CAVE) {
                    out[a][j] = mix(-lip.back, lip.sill, j / (CAVE - 1f)); time[a][j] = j * lip.back / 3 * m / 2.2f / lip.coarse; foam[a][j] = 0.12f + 0.3f * (j / (CAVE - 1f)) * h(a * 3 + 1)
                }
                // In metres and seconds from here on.
                var o = lip.sill * m; var fallen = 0f; var t = time[a][CAVE - 1]; var white = foam[a][CAVE - 1]
                var vo = (0.50f + 0.45f * h(a * 3 + 2)) * sqrt(lip.coarse); var vy = 0.5f
                var j = CAVE; var last = -9f
                val dt = 0.02f * sqrt(lip.coarse)
                var guard = 0
                while (j < rows && guard++ < 6000) {
                    vy += PULL * lip.coarse.coerceAtMost(3f) * dt
                    // Thin water does not fall ever faster.
                    vy *= 1f - 0.10f * dt
                    vo *= 1f - 0.35f * dt
                    fallen += vy * dt; o += vo * dt; t += dt / sqrt(lip.coarse)
                    white *= exp(-dt * 0.85f)
                    val free = rock.clear(q, lip.y - fallen / m, o / m) * m
                    val pushed = free - o
                    if (pushed > 0.02f) {
                        o = free
                        val hard = min(1f, pushed * 1.6f / lip.coarse) * min(1f, vy / 3f)
                        white = max(white, min(1f, 0.35f + hard))
                        t += min(pushed, 2f * lip.coarse) / 3f / lip.coarse
                        if (hard > 0.30f && fallen - last > 1.2f * lip.coarse) { hits += Hit(a, fallen, o, hard); last = fallen }
                        vy *= 1f - 0.72f * hard
                        vo = max(vo * 0.5f, (0.7f + 0.8f * h(a * 5 + guard % 7)) * sqrt(lip.coarse))
                    }
                    while (j < rows && lip.y - fallen / m <= y[j]) { out[a][j] = o / m; time[a][j] = t; foam[a][j] = white; j++ }
                }
                while (j < rows) { out[a][j] = out[a][j - 1]; time[a][j] = time[a][j - 1] + 0.1f; foam[a][j] = white; j++ }
                // What is thrown out by an edge bends out a little above it, not in one row.
                for (r in rows - 2 downTo CAVE) out[a][r] = max(out[a][r], out[a][r + 1] - 1.1f * (y[r] - y[r + 1]))
            }
            // Water holds on to its neighbour: the folds are soft.
            repeat(2) { for (f in listOf(out, time, foam)) for (j in 0 until rows) {
                var before = f[0][j]
                for (a in 1 until n - 1) { val own = f[a][j]; f[a][j] = 0.5f * own + 0.25f * (before + f[a + 1][j]); before = own }
            } }

            fun wander(j: Int, side: Int) = 1f + 0.22f * ((WorldNoise.value(j * 0.21f, lip.seed * 57f, side * 9f) - 0.5f) * 2f) * ramp(0.02f, 0.35f, j / (rows - 1f))
            for (veil in 0..1) {
                val first = vertices
                for (j in 0 until rows) {
                    val f = ((lip.y - y[j]) / drop).coerceIn(0f, 1f).let { if (j < CAVE) 0.004f * j else max(it, 0.013f) }
                    val fit = (1f - 0.16f * ramp(0.03f, 0.18f, f) + 0.50f * f * f) * (if (veil == 1) 1.10f else 1f)
                    val left = wander(j, 0); val right = wander(j, 1)
                    for (a in 0 until n) {
                        val u = 2f * a / across - 1f
                        val q = u * lip.half * fit * mix(left, right, a / across.toFloat())
                        // Rounded off at the sides; every other column a little prouder, so it falls in ropes.
                        val round = ((1f - u * u) * 0.24f * lip.half + (if (a % 2 == 0) 0.09f else -0.03f) * lip.coarse / m) * ramp(0.03f, 0.2f, f)
                        val o = out[a][j] + round + (if (veil == 1) (0.12f + 0.55f * f) * min(1f, lip.half * m) / m * (0.6f + 0.8f * h(a * 11 + 5)) else 0f)
                        vertex(lip.x + lip.ox * o - lip.oz * q, y[j] + (if (veil == 1) 0.04f / m else 0f), lip.z + lip.oz * o + lip.ox * q,
                            u, time[a][j], f, lip.seed + veil, q * m / lip.coarse, foam[a][j])
                    }
                }
                for (j in 0 until rows - 1) for (a in 0 until across) {
                    val c = first + j * n + a
                    face(c, c + n, c + 1); face(c + 1, c + n, c + n + 1)
                }
            }

            val facing = atan2(lip.oz, lip.ox)
            fun at(a: Float, o: Float): Pair<Float, Float> { val q = (2f * a / across - 1f) * lip.half; return lip.x + lip.ox * o - lip.oz * q to lip.z + lip.oz * o + lip.ox * q }
            var k = 0
            fun own() = h(900 + k++)
            val big = lip.coarse
            for (hit in hits) {
                val (x, z) = at(hit.a + 0.6f * (own() - 0.5f), hit.out / m + 0.1f / m)
                val yy = lip.y - hit.y / m
                repeat(if (hit.hard > 0.6f) 3 else 2) { burst(x, yy, z, PUFF, (0.45f + 0.55f * hit.hard) * (0.8f + 0.5f * own()) * big, facing + 2.2f * (own() - 0.5f), own()) }
                repeat(3) { burst(x, yy, z, DROP, (0.045f + 0.03f * own()) * big, facing + 2.8f * (own() - 0.5f), own()) }
            }
            // Drops torn off the lip and off the falling sides.
            repeat((3 + 3 * lip.half * m / big).toInt().coerceAtMost(12)) {
                val a = own() * across; val j = CAVE + (own() * own() * (rows - CAVE) * 0.8f).toInt()
                val (x, z) = at(a, out[a.toInt().coerceIn(0, n - 1)][j] + 0.15f / m)
                burst(x, y[j], z, DROP, (0.035f + 0.035f * own()) * big, facing + 2f * (own() - 0.5f), own())
            }
            // The foot: puffs where it goes in, and mist that rolls away over the cloud.
            val foot = (rows - 1 - (rows * (if (lip.cloud) 0.10f else 0.3f)).toInt())
            val wide = lip.half * m / big
            repeat((4 + 3.2f * wide).toInt().coerceAtMost(16)) {
                val a = own() * across
                val (x, z) = at(a, out[a.toInt().coerceIn(0, n - 1)][foot])
                val low = y[foot] + (own() - 0.35f) * 1.4f * big / m
                burst(x, low, z, PUFF, (0.9f + 0.8f * own() + 0.25f * wide) * big, own() * 6.28f, own())
                burst(x, low - 0.3f * big / m, z, MIST, (1.6f + 1.4f * own() + 0.45f * wide) * big, own() * 6.28f, own())
            }
        }

        fun build(): Mesh {
            fun bytes(n: Int) = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
            val w = bytes(vertices * WATER_STRIDE); w.asFloatBuffer().put(water, 0, vertices * 9)
            val wi = bytes(count * 4); wi.asIntBuffer().put(faces, 0, count)
            val s = bytes(puffs * 4 * SPRAY_STRIDE); s.asFloatBuffer().put(spray, 0, puffs * 36)
            val si = bytes(puffs * 24); val q = si.asIntBuffer()
            for (p in 0 until puffs) for (c in intArrayOf(0, 1, 2, 0, 2, 3)) q.put(p * 4 + c)
            return Mesh(w, wi, vertices, count, s, si, puffs * 4, puffs * 6)
        }
    }

    private val CORNERS = arrayOf(floatArrayOf(-1f, -1f), floatArrayOf(1f, -1f), floatArrayOf(1f, 1f), floatArrayOf(-1f, 1f))
}
