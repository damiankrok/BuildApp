package com.buildplan.preview.presentation

import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** Somewhere to sit, in the frame of the plot (metres from the middle of the house, height over the lawn). */
internal class Perch(val x: Float, val y: Float, val z: Float, val kind: Kind, /** Which way it is open: the way to leave. */ val outX: Float, val outZ: Float) {
    enum class Kind { RIDGE, FENCE, TREE }
}

/**
 * The air over one plot, for whoever flies in it: how low one may come above every place, and where to sit down.
 *
 * [floor] is not the height of what stands there but the lowest surface over it that rises nowhere steeper than
 * [SLOPE]. A bird that never sinks below it never meets a wall in front of it: every way up is one it can fly. That is
 * the whole of the birds' obstacle avoidance, one look into a table, and it cannot fail in a corner nobody thought of.
 */
internal class BirdAir private constructor(
    val centreX: Float, val groundY: Float, val centreZ: Float,
    /** The lawn's own half-width, metres, and one span of the island's world. */
    val lawn: Float, val span: Float,
    private val cells: Int, private val low: FloatArray, val perches: List<Perch>,
) {
    val ridge = perches.filter { it.kind == Perch.Kind.RIDGE }
    val small = perches.filter { it.kind != Perch.Kind.RIDGE }

    /** The lowest a bird may be over ([x], [z]). */
    fun floor(x: Float, z: Float): Float {
        val u = (x / CELL + cells / 2f - 0.5f).coerceIn(0f, cells - 1.001f)
        val v = (z / CELL + cells / 2f - 0.5f).coerceIn(0f, cells - 1.001f)
        val i = u.toInt(); val j = v.toInt()
        val a = u - i; val b = v - j
        val k = j * cells + i
        return (low[k] * (1 - a) + low[k + 1] * a) * (1 - b) + (low[k + cells] * (1 - a) + low[k + cells + 1] * a) * b
    }

    companion object {
        const val CELL = 1f
        const val SLOPE = 0.7f
        private const val DEEP = -60f

        fun of(scene: ModelScene, garden: Garden, plants: PlantBed, covers: List<RoofCoverBatch>): BirdAir {
            val plot = garden.spec.land; val lie = garden.scenery.terrain
            val cx = garden.scenery.centreX; val cz = garden.scenery.centreZ; val gy = garden.scenery.groundY
            val span = IslandSky.span(plot, scene.bounds.radius)
            val n = (span * 2 * 2.5f / CELL).toInt().coerceIn(48, 190) / 2 * 2
            val raw = FloatArray(n * n) { DEEP }
            fun raise(x: Double, z: Double, y: Double) {
                val i = floor(x / CELL + n / 2.0).toInt(); val j = floor(z / CELL + n / 2.0).toInt()
                if (i in 0 until n && j in 0 until n && y > raw[j * n + i]) raw[j * n + i] = y.toFloat()
            }
            // Everything solid, by triangles small enough that no cell between two corners is missed.
            fun triangle(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, ex: Double, ey: Double, ez: Double, deep: Int) {
                val ab = hypot(ax - bx, az - bz); val be = hypot(bx - ex, bz - ez); val ea = hypot(ex - ax, ez - az)
                if (deep == 0 || max(ab, max(be, ea)) < CELL * 0.8) { raise(ax, az, ay); raise(bx, bz, by); raise(ex, ez, ey); return }
                val px = (ax + bx) / 2; val py = (ay + by) / 2; val pz = (az + bz) / 2
                val qx = (bx + ex) / 2; val qy = (by + ey) / 2; val qz = (bz + ez) / 2
                val rx = (ex + ax) / 2; val ry = (ey + ay) / 2; val rz = (ez + az) / 2
                triangle(ax, ay, az, px, py, pz, rx, ry, rz, deep - 1); triangle(px, py, pz, bx, by, bz, qx, qy, qz, deep - 1)
                triangle(rx, ry, rz, qx, qy, qz, ex, ey, ez, deep - 1); triangle(px, py, pz, qx, qy, qz, rx, ry, rz, deep - 1)
            }
            for (o in scene.objects) for (part in o.parts) {
                if (part.part == GeometryPart.ROOM_FLOOR) continue
                val p = o.positions
                var v = part.first
                while (v + 2 < part.first + part.count) {
                    val a = v * 3; val b = a + 3; val e = a + 6
                    triangle(p[a] - cx, p[a + 1] - gy, p[a + 2] - cz, p[b] - cx, p[b + 1] - gy, p[b + 2] - cz, p[e] - cx, p[e + 1] - gy, p[e + 2] - cz, 6)
                    v += 3
                }
            }
            for (c in covers) for (v in 0 until c.vertexCount) raise(c.positions[v * 3] - cx, c.positions[v * 3 + 2] - cz, c.positions[v * 3 + 1] - gy)
            for (q in plants.plants) {
                val r = q.spread + 0.2
                var x = -r
                while (x <= r) { var z = -r; while (z <= r) { if (x * x + z * z <= r * r) raise(q.x + x, q.z + z, q.height + 0.15 + lie.at(cx + q.x, cz + q.z)); z += 0.5 }; x += 0.5 }
            }
            val line = garden.spec.outline()
            for (k in line.indices) {
                val a = line[k]; val b = line[(k + 1) % line.size]
                val steps = (hypot(b.x - a.x, b.z - a.z) / 0.5).toInt() + 1
                for (s in 0..steps) { val x = a.x + (b.x - a.x) * s / steps; val z = a.z + (b.z - a.z) * s / steps; raise(x, z, 1.45 + lie.at(cx + x, cz + z)) }
            }
            // The lawn, and beyond it the brow of the rock; farther out there is only the cloud below.
            for (j in 0 until n) for (i in 0 until n) {
                val x = (i + 0.5 - n / 2) * CELL; val z = (j + 0.5 - n / 2) * CELL
                if (plot.inside(x, z, -2.5)) raise(x, z, lie.at(cx + x, cz + z))
            }
            val sea = CloudSea.level(plot)
            for (m in Massifs.sites) {
                if (m.distance - m.foot > 2.6) break
                val r = m.foot * 1.3 * span
                var x = -r
                while (x <= r) { var z = -r; while (z <= r) { if (x * x + z * z <= r * r) raise(m.x * span + x, m.z * span + z, sea + m.crown * 1.12 * span); z += 0.9 }; x += 0.9 }
            }
            for (k in raw.indices) if (raw[k] < sea + 0.35f * span) raw[k] = (sea + 0.35f * span).toFloat()
            // One cell to every side first: what stands at the edge of a cell reaches into the next.
            val low = FloatArray(n * n)
            for (j in 0 until n) for (i in 0 until n) {
                var h = DEEP
                for (b in max(0, j - 1)..minOf(n - 1, j + 1)) for (a in max(0, i - 1)..minOf(n - 1, i + 1)) h = max(h, raw[b * n + a])
                low[j * n + i] = h
            }
            val straight = SLOPE * CELL; val across = straight * sqrt(2f)
            fun ease(k: Int, i: Int, j: Int, di: Int, dj: Int, fall: Float) {
                val a = i + di; val b = j + dj
                if (a in 0 until n && b in 0 until n) low[k] = max(low[k], low[b * n + a] - fall)
            }
            for (j in 0 until n) for (i in 0 until n) { val k = j * n + i; ease(k, i, j, -1, 0, straight); ease(k, i, j, 0, -1, straight); ease(k, i, j, -1, -1, across); ease(k, i, j, 1, -1, across) }
            for (j in n - 1 downTo 0) for (i in n - 1 downTo 0) { val k = j * n + i; ease(k, i, j, 1, 0, straight); ease(k, i, j, 0, 1, straight); ease(k, i, j, 1, 1, across); ease(k, i, j, -1, 1, across) }

            val reach = (0 until 16).maxOf { a -> val t = a * Math.PI / 8; plot.reach(0.0, 0.0, kotlin.math.cos(t), kotlin.math.sin(t)) }
            val air = BirdAir(cx.toFloat(), gy.toFloat(), cz.toFloat(), reach.toFloat(), span, n, low, emptyList())
            val perches = (ridgeOf(scene, covers, cx, gy, cz) + fenceOf(garden, cx, cz) + treesOf(plants) { q -> lie.at(cx + q.x, cz + q.z).toFloat() })
                // Only what stands clear: next to a wall there is no way in.
                .filter { air.floor(it.x, it.z) - it.y < 0.45f }
            return BirdAir(cx.toFloat(), gy.toFloat(), cz.toFloat(), reach.toFloat(), span, n, low, perches)
        }

        /** Places along the highest line of the biggest tiled roof, clear of its chimneys. */
        private fun ridgeOf(scene: ModelScene, covers: List<RoofCoverBatch>, cx: Double, gy: Double, cz: Double): List<Perch> {
            val c = covers.maxByOrNull { it.bounds.size.x * it.bounds.size.z } ?: return emptyList()
            val all = listOfNotNull(c.positions, c.flashing?.positions)
            val top = all.maxOf { p -> var h = -1e9f; for (v in 1 until p.size step 3) h = max(h, p[v]); h }
            var x0 = 1e9f; var x1 = -1e9f; var z0 = 1e9f; var z1 = -1e9f
            for (p in all) for (v in 0 until p.size / 3) if (p[v * 3 + 1] > top - 0.12f) {
                x0 = minOf(x0, p[v * 3]); x1 = max(x1, p[v * 3]); z0 = minOf(z0, p[v * 3 + 2]); z1 = max(z1, p[v * 3 + 2])
            }
            val alongX = x1 - x0 >= z1 - z0
            val from = (if (alongX) x0 else z0) + 0.45f; val to = (if (alongX) x1 else z1) - 0.45f
            if (to - from < 0.8f) return emptyList()
            val over = scene.objects.filter { it.hasGeometry && it.bounds.max.y > top + 0.15 }.map { it.bounds.padded(0.6) }
            return buildList {
                var s = from
                while (s <= to) {
                    // Whether the covering goes this far up here; the sheet over it is one long piece with corners only at its ends.
                    var h = -1e9f
                    for (p in all) for (v in 0 until p.size / 3) {
                        val a = if (alongX) p[v * 3] else p[v * 3 + 2]
                        if (abs(a - s) < 0.16f && p[v * 3 + 1] > h) h = p[v * 3 + 1]
                    }
                    val x = if (alongX) s else (x0 + x1) / 2; val z = if (alongX) (z0 + z1) / 2 else s
                    if (h > top - 0.3f && over.none { x > it.min.x && x < it.max.x && z > it.min.z && z < it.max.z }) {
                        val side = if (size % 2 == 0) 1f else -1f
                        add(Perch((x - cx).toFloat(), (top - gy).toFloat(), (z - cz).toFloat(), Perch.Kind.RIDGE, if (alongX) 0f else side, if (alongX) side else 0f))
                    }
                    s += 0.85f
                }
            }
        }

        private fun fenceOf(garden: Garden, cx: Double, cz: Double) = garden.posts.map { p ->
            val x = (p.x - cx).toFloat(); val z = (p.z - cz).toFloat()
            val d = hypot(x, z).coerceAtLeast(0.1f)
            Perch(x, POST_M + garden.scenery.terrain.at(p.x, p.z).toFloat(), z, Perch.Kind.FENCE, x / d, z / d)
        }

        /** Tops that hardly move in the wind, or the bird would hang beside them. */
        private fun treesOf(plants: PlantBed, ground: (Plant) -> Float) = plants.plants.filter { (it.kind.tree || it.kind == PlantKind.BIRDBATH) && it.kind.sway <= 0.09 }.map { q ->
            val top = PlantShapes.of(q.kind, PlantShapes.variantOf(q.seed)).high[1] * q.size.toFloat()
            Perch(q.x.toFloat(), top - 0.05f + ground(q), q.z.toFloat(), Perch.Kind.TREE, 0f, 1f)
        }

        /** The cap of a fence post. */
        const val POST_M = 1.40f
    }
}
