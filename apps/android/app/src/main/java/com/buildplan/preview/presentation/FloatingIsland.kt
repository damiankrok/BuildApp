package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The rock under the lawn, local to the lawn like every scenery item (y = 0 at the grass, metres).
 *
 * OWNER (1414): the underside must look like a piece torn out of a mountain, not a turned cone with bands of
 * stretched texture. So the rock is a solid ([Volume]), not a surface swept round an axis: a slab that follows the
 * plot, one main keel off its middle, several lesser ones of different depths, hanging teeth and loose blocks below,
 * all carved by the same clefts, beds and breaks ([RockForm]) and meshed with triangles of one size. The rim follows
 * the plot's own [Brow]: the stone comes up to the turf, or leaves a belt of earth and roots between them
 * ([BrowEarth]), and carries bushes and creepers ([Greenery]).
 *
 * The outline comes only from [Plot.rim], with every corner, and everything else from the distance to it: a plot with
 * pieces pushed out and in needs no rule of its own. Nothing is swept round a middle, so a notch stays open to the
 * depth of the rock and a pushed-out piece hangs on stone of its own.
 * Deterministic; generated once per plot off the UI thread.
 */
internal object FloatingIsland {
    /** The rock's depth below the lip, metres. */
    fun depth(plot: Plot) = (sqrt(plot.width * plot.depth) * 1.16).coerceIn(9.0, 42.0)

    /**
     * The rock, its greenery and the places its water leaves from. The first [stone] indices of [rock] are the stone
     * itself; the rest is the earth on it, whose inner edge [foot] ends inside the stone (x, y, z a station).
     */
    class Island(val rock: WorldMesh, val leaves: WorldMesh, val falls: List<Fall>, val centreX: Float, val centreZ: Float, val stone: Int, val foot: FloatArray) {
        /**
         * The same island under ground that is not level (1423): its top goes with the lawn, its keels hang where they hung,
         * and between them the stone is drawn out or pressed together. [cx], [cz]: where its middle is in the world.
         */
        fun bent(terrain: Terrain, cx: Double, cz: Double): Island {
            fun by(x: Float, y: Float, z: Float) = (terrain.at(x + cx, z + cz) * ramp(-DRAWN, -0.5f, y)).toFloat()
            fun bent(m: WorldMesh): WorldMesh {
                val p = m.positions.copyOf(); val n = m.normals.copyOf()
                for (v in 0 until m.vertexCount) {
                    val i = v * 3
                    p[i + 1] += by(p[i], p[i + 1], p[i + 2])
                    if (m.positions[i + 1] < -DRAWN) continue
                    val lean = ramp(-DRAWN, -0.5f, m.positions[i + 1])
                    val x = p[i] + cx; val z = p[i + 2] + cz
                    val nx = n[i] - (terrain.slopeX(x, z) * lean).toFloat() * n[i + 1]; val nz = n[i + 2] - (terrain.slopeZ(x, z) * lean).toFloat() * n[i + 1]
                    val l = sqrt(nx * nx + n[i + 1] * n[i + 1] + nz * nz).coerceAtLeast(1e-6f)
                    n[i] = nx / l; n[i + 1] /= l; n[i + 2] = nz / l
                }
                return WorldMesh(p, n, m.colours, m.places, m.decks, m.indices)
            }
            return Island(bent(rock), bent(leaves), falls.map { f ->
                Fall(FloatArray(f.path.size) { i -> f.path[i] + if (i % 3 == 1) by(f.path[i - 1], f.path[i], f.path[i + 1]) else 0f }, f.half, f.outX, f.outZ, f.seed)
            }, centreX, centreZ, stone, foot)
        }
    }

    /** Down to here, metres, the stone gives way to the lie of the land on it. */
    private const val DRAWN = 15f

    /**
     * One waterfall: the points its middle runs through (from the spring to the cloud, metres, local to the lawn), its
     * half-width at the lip and the way it faces (unit, level).
     */
    class Fall(val path: FloatArray, val half: Float, val outX: Float, val outZ: Float, val seed: Float) {
        val points get() = path.size / 3
    }

    /** The reference island all forms are written for is this wide, metres; another one is the same rock scaled. */
    private const val MODEL = 34f
    private const val LIP = -0.55f

    /** A cone of rock below the plot: axis at (x, z) at the lip, leaning, [r] wide at the lip and [deep] metres long. */
    private class Keel(val x: Float, val z: Float, val lx: Float, val lz: Float, val r: Float, val deep: Float, val wide: Float, val turn: Float, val belly: Float) {
        private val cs = cos(turn); private val sn = sin(turn)
        fun at(px: Float, h: Float, pz: Float): Float {
            val t = h / deep
            val dx = px - x - lx * h; val dz = pz - z - lz * h
            val a = (dx * cs + dz * sn) / wide; val b = (-dx * sn + dz * cs) * wide
            val across = sqrt(a * a + b * b)
            if (t > 1.15f) return (across + (h - deep)) * 0.7f
            val s = (1f - t).coerceIn(0f, 1f)
            // Straight-sided at first, then drawn in to a blunt, broken point.
            val w = r * (belly * s + (1f - belly) * sqrt(s)) + 0.25f
            return max((across - w) * 0.86f, h - deep)
        }
    }

    private class Chip(val x: Float, val y: Float, val z: Float, val rx: Float, val ry: Float, val rz: Float, val turn: Float)
    private class Spring(val bearing: Float, var below: Float, val half: Float, val height: Float, val seed: Float) {
        var x = 0f; var z = 0f; var y = 0f; var ox = 0f; var oz = 0f
    }

    /** Bearings from the house's front (+z) towards its right-hand side, metres below the lip, half-widths: one broad fall and its lesser ones. */
    private fun springs() = listOf(
        Spring(0.98f, 1.7f, 3.1f, 1.35f, 0.13f), Spring(1.36f, 4.4f, 0.75f, 1.7f, 0.57f), Spring(0.62f, 5.4f, 0.95f, 1.9f, 0.31f),
        Spring(0.10f, 2.4f, 1.6f, 2.0f, 0.77f), Spring(2.45f, 4.0f, 0.9f, 1.9f, 0.43f), Spring(-2.0f, 2.0f, 1.7f, 2.2f, 0.91f), Spring(-0.75f, 5.0f, 0.7f, 1.8f, 0.21f),
    )

    /**
     * The island of [plot], a good part of a second the first time: never on the UI thread. [span] is the world's unit there
     * ([IslandSky.span]), [grain] the size of a sample against the usual (1): the far islands in the haze are coarser.
     */
    fun build(plot: Plot, span: Float, grain: Float = 1f): Island {
        val metres = (sqrt(plot.width * plot.depth) / MODEL).toFloat()
        val deep = (depth(plot) / metres).toFloat()
        // The edge of the lawn with every corner, in model units.
        val edge = plot.rim(RIM)
        val sides = edge.size
        val rim = FloatArray(sides * 2)
        for (i in 0 until sides) { rim[i * 2] = (edge[i].x / metres).toFloat(); rim[i * 2 + 1] = (edge[i].z / metres).toFloat() }
        var area = 0f; var mx = 0f; var mz = 0f
        var x0 = Float.MAX_VALUE; var x1 = -x0; var z0 = x0; var z1 = -x0
        for (i in 0 until sides) {
            val j = (i + 1) % sides
            val c = rim[i * 2] * rim[j * 2 + 1] - rim[j * 2] * rim[i * 2 + 1]
            area += c; mx += (rim[i * 2] + rim[j * 2]) * c; mz += (rim[i * 2 + 1] + rim[j * 2 + 1]) * c
            x0 = min(x0, rim[i * 2]); x1 = max(x1, rim[i * 2]); z0 = min(z0, rim[i * 2 + 1]); z1 = max(z1, rim[i * 2 + 1])
        }
        mx /= 3 * area; mz /= 3 * area

        // The far islands stand in the haze: they have no brow, only the kerb of their rock.
        val brow = if (grain > 1.5f) null else Brow.of(plot)
        val turf = brow?.let { b -> FloatArray(b.size * 2) { i -> ((if (i % 2 == 0) b.ring[i / 2].x else b.ring[i / 2].z) / metres).toFloat() } }

        val step = 0.57f * grain
        val pad = if (brow == null) 3.2f else max(3.2f, Brow.MOST.toFloat() / metres + 1.7f)
        val nx = ((x1 - x0 + 2 * pad) / step).toInt() + 1
        val nz = ((z1 - z0 + 2 * pad) / step).toInt() + 1
        val top = 0.6f
        val low = LIP - deep - 7.5f
        val ny = ((top - low) / step).toInt() + 1
        val ox = x0 - pad; val oz = z0 - pad

        /** How far outside a closed line of points each column of samples stands. */
        fun beyond(line: FloatArray): FloatArray {
            val outside = FloatArray(nx * nz)
            val sides = line.size / 2
            WorldNoise.parallel(nz) { k ->
                val pz = oz + k * step
                for (i in 0 until nx) {
                    val px = ox + i * step
                    var near = Float.MAX_VALUE; var inside = false
                    for (q in 0 until sides) {
                        val w = if (q == sides - 1) 0 else q + 1
                        val ax = line[q * 2]; val az = line[q * 2 + 1]; val bx = line[w * 2]; val bz = line[w * 2 + 1]
                        val ex = bx - ax; val ez = bz - az
                        val t = (((px - ax) * ex + (pz - az) * ez) / (ex * ex + ez * ez).coerceAtLeast(1e-9f)).coerceIn(0f, 1f)
                        val dx = px - ax - ex * t; val dz = pz - az - ez * t
                        val d = dx * dx + dz * dz
                        if (d < near) near = d
                        if ((az > pz) != (bz > pz) && px < ax + (pz - az) / (bz - az) * ex) inside = !inside
                    }
                    outside[k * nx + i] = if (inside) -sqrt(near) else sqrt(near)
                }
            }
            return outside
        }
        // From the plot's line, and from the end of its level ground.
        val outside = beyond(rim)
        val past = turf?.let(::beyond) ?: outside

        fun between(field: FloatArray, px: Float, pz: Float): Float {
            val i = ((px - ox) / step).coerceIn(0f, nx - 1.001f); val k = ((pz - oz) / step).coerceIn(0f, nz - 1.001f)
            val a = i.toInt(); val b = k.toInt(); val o = b * nx + a
            return mix(mix(field[o], field[o + 1], i - a), mix(field[o + nx], field[o + nx + 1], i - a), k - b)
        }
        fun edgeAt(px: Float, pz: Float) = between(outside, px, pz)
        // The heart: the plot's middle, or the broadest place near it where the middle lies in a notch or a narrow part.
        var broad = 0f
        for (d in outside) broad = max(broad, -d)
        if (edgeAt(mx, mz) > -0.6f * broad) {
            val cx = mx; val cz = mz
            var best = -Float.MAX_VALUE
            for (k in 0 until nz) for (i in 0 until nx) {
                val px = ox + i * step; val pz = oz + k * step
                val score = -outside[k * nx + i] - 0.3f * hypot(px - cx, pz - cz)
                if (score > best) { best = score; mx = px; mz = pz }
            }
        }
        /** From the heart to the first edge in a direction. */
        fun reach(a: Float): Float {
            val dx = cos(a); val dz = sin(a)
            var best = Float.MAX_VALUE
            for (i in 0 until sides) {
                val j = (i + 1) % sides
                val ax = rim[i * 2] - mx; val az = rim[i * 2 + 1] - mz
                val ex = rim[j * 2] - rim[i * 2]; val ez = rim[j * 2 + 1] - rim[i * 2 + 1]
                val det = dx * ez - dz * ex
                if (det * det < 1e-12f) continue
                val t = (ax * ez - az * ex) / det
                val u = (ax * dz - az * dx) / det
                if (t > 0.01f && t < best && u in -0.001f..1.001f) best = t
            }
            return if (best == Float.MAX_VALUE) 0f else best
        }

        val keels = ArrayList<Keel>()
        val main = min(broad, min(reach(0f) + reach(PI.toFloat()), reach(PI.toFloat() / 2) + reach(-PI.toFloat() / 2)) * 0.5f)
        // The main keel hangs off the middle, towards the back right; its point is the island's deepest.
        keels += Keel(mx + 0.07f * main, mz - 0.05f * main, 0.035f, -0.045f, 0.74f * main, deep, 1.12f, 0.5f, 0.86f)
        // (bearing, share of the way out, radius, depth): a shoulder, two ribs, and small ones towards the rim.
        for (q in KEELS) {
            val out = reach(q[0]) * q[1]
            keels += Keel(mx + out * cos(q[0]), mz + out * sin(q[0]), -0.09f * cos(q[0]) + 0.03f, -0.09f * sin(q[0]), q[2] * main, q[3] * deep, q[4], q[0] + 0.6f, 0.7f)
        }
        // A part of the plot the heart does not reach, a piece pushed out or a wing, hangs on stone of its own.
        repeat(POCKETS) { n ->
            var far = 4.6f; var px = 0f; var pz = 0f; var room = 0f
            for (k in 0 until nz step 2) for (i in 0 until nx step 2) {
                val d = -outside[k * nx + i]
                if (d < 1.3f) continue
                val x = ox + i * step; val z = oz + k * step
                var near = Float.MAX_VALUE
                for (q in keels) near = min(near, hypot(x - q.x, z - q.z) - 0.8f * q.r)
                near += min(d, 4f) * 0.5f
                if (near > far) { far = near; px = x; pz = z; room = d }
            }
            if (room == 0f) return@repeat
            val r = (room * 1.15f).coerceIn(2.2f, 0.5f * broad)
            val back = hypot(mx - px, mz - pz).coerceAtLeast(1f)
            keels += Keel(px, pz, 0.12f * (mx - px) / back, 0.12f * (mz - pz) / back, r, (r * (2.0f + 0.9f * WorldNoise.hash(n, 7, 3))).coerceAtMost(0.7f * deep), 1f + 0.2f * (WorldNoise.hash(n, 2, 9) - 0.5f), n * 1.3f, 0.75f)
        }

        fun body(px: Float, h: Float, pz: Float, edge: Float, turned: Float = between(past, px, pz)): Float {
            // The slab: a cliff at the rim, then undercut, ever faster.
            val u = max(0f, h - 2.2f)
            var inset = -0.75f + 0.5f * ramp(0f, 2f, h) + 0.055f * u * u + 0.12f * u
            // Under the brow it stands out as far as the turf does, here a little more and there less.
            if (brow != null) inset = mix(turned - edge - (0.13f + 0.20f * WorldNoise.value(px * 0.27f, 6f, pz * 0.27f)) / metres, -0.25f, ramp(0.5f, 2.8f, h)) + 0.055f * u * u + 0.12f * u
            var d = (edge + inset) * (1f / sqrt(1f + (0.11f * u) * (0.11f * u)))
            for (k in keels) d = blendMin(d, k.at(px, h, pz), 3.2f)
            // No keel shows through a notch: all of it stays under the lawn.
            return max(d, edge - 0.5f)
        }
        // Teeth: where the body ends above a point, a tapering stone hangs on.
        val teeth = ArrayList<Keel>()
        val chips = ArrayList<Chip>()
        val n = WorldNoise
        for (i in 0 until TEETH) {
            // Spread evenly over the box, by two sequences that never line up; those outside the plot are left out.
            val a = i * 2.399963f
            val px = x0 + (x1 - x0) * ((0.5f + i * 0.7548777f) % 1f); val pz = z0 + (z1 - z0) * ((0.5f + i * 0.5698403f) % 1f)
            var h = deep + 2f
            val edge = edgeAt(px, pz)
            if (edge > -0.9f) continue
            while (h > 0f && body(px, h, pz, edge) > 0f) h -= 0.5f
            if (h <= 1.5f) continue
            val long = 1.6f + 8.5f * n.hash(i, 3, 5) * n.hash(i, 3, 5) * n.hash(i, 8, 5)
            val wide = 0.55f + 0.16f * long * (0.7f + 0.6f * n.hash(i, 4, 1))
            val total = min(h + long, deep + 5.5f)
            // Only the part near its own root counts: a tooth is a keel with a tiny radius for most of its length.
            teeth += Keel(px, pz, 0f, 0f, wide * total / (long + 2.2f), total, 1f + 0.35f * (n.hash(i, 9, 2) - 0.5f), a, 1f)
        }
        for (i in 0 until CHIPS) {
            val a = 0.7f + i * 2.399963f
            val h = deep * (0.42f + 0.62f * n.hash(i, 1, 8))
            // Out from the main keel until clear of the rock, then a little further.
            var r = 1f
            fun bx() = keels[0].x + keels[0].lx * h + r * cos(a)
            fun bz() = keels[0].z + keels[0].lz * h + r * sin(a)
            while (r < 30f && body(bx(), h, bz(), edgeAt(bx(), bz())) < 1.6f + 0.9f * n.hash(i, 5, 5)) r += 0.5f
            val size = 0.7f + 1.5f * n.hash(i, 2, 3) * n.hash(i, 6, 3)
            chips += Chip(bx(), LIP - h, bz(), size * 0.8f, size * (1.1f + 0.7f * n.hash(i, 7, 7)), size, a)
        }

        // The springs: a cave in the cliff under the rim, with a sill the water runs over. Each looks for its place
        // round the bearing it would like: a straight run of edge with open air before it, never a corner or a notch.
        val springs = ArrayList<Spring>()
        for (s in springs()) {
            for (t in 0..24) {
                val a = (PI / 2 - s.bearing).toFloat() + (if (t % 2 == 0) 1f else -1f) * ((t + 1) / 2) * 0.09f
                val r = reach(a)
                if (r == 0f) continue
                val px = mx + r * cos(a); val pz = mz + r * sin(a)
                val gx = edgeAt(px + 0.8f, pz) - edgeAt(px - 0.8f, pz); val gz = edgeAt(px, pz + 0.8f) - edgeAt(px, pz - 0.8f)
                val l = hypot(gx, gz)
                if (l < 1.2f) continue
                s.ox = gx / l; s.oz = gz / l
                val w = s.half + 0.8f
                val straight = kotlin.math.abs(edgeAt(px - s.oz * w, pz + s.ox * w)) < 0.75f && kotlin.math.abs(edgeAt(px + s.oz * w, pz - s.ox * w)) < 0.75f
                val open = AHEAD.all { q ->
                    // The distance grid ends a little beyond the plot; past it there is only air.
                    val x = px + s.ox * q; val z = pz + s.oz * q
                    x < ox || z < oz || x > ox + (nx - 1) * step || z > oz + (nz - 1) * step ||
                        (edgeAt(x, z) > 0.7f * q && edgeAt(x - s.oz * w, z + s.ox * w) > 0.5f * q && edgeAt(x + s.oz * w, z - s.ox * w) > 0.5f * q)
                }
                val clear = springs.all { o -> hypot(o.x - px, o.z - pz) > o.half + s.half + 1.6f }
                if (!straight || !open || !clear) continue
                // Under a brow, which leaves the rock lower, the cave has a roof thick enough to be whole.
                if (brow != null && s.below < 3f) s.below += 0.6f
                s.y = LIP - s.below
                var into = 0f
                while (into < 3f && body(px - into * s.ox, s.below, pz - into * s.oz, edgeAt(px - into * s.ox, pz - into * s.oz)) > 0f) into += 0.2f
                s.x = px - into * s.ox; s.z = pz - into * s.oz
                springs += s
                break
            }
        }

        /** The earth over the stone, metres: none over the caves, where the rock has to come up to the turf. */
        fun earth(px: Float, pz: Float): Float {
            var deep = min(Brow.earth((px * metres).toDouble(), (pz * metres).toDouble()).toFloat(), 1.1f * metres)
            for (s in springs) deep *= ramp(s.half + 0.6f, s.half + 2.4f, hypot(px - s.x, pz - s.z))
            return deep
        }
        // The top: level under the lawn (hidden by it), an uneven kerb outside it; under a brow as low as its turf and earth.
        fun kerb(px: Float, pz: Float, edge: Float, turned: Float) = if (brow == null) (if (edge < -0.35f) -0.42f else
            mix(-0.42f, -0.03f - 0.17f * (0.5f + 0.5f * n.value(px * 0.31f, 1f, pz * 0.31f)) - 0.30f * max(0f, edge - 0.3f), ramp(-0.30f, 0.0f, edge)))
        else if (turned < -0.6f) -0.42f else
            mix(-0.42f, -(0.8f * Brow.HANG.toFloat() + 0.95f * earth(px, pz)) / metres - 0.45f * max(0f, turned - 0.1f), ramp(-0.6f, -0.1f, turned))
        val tops = FloatArray(nx * nz) { c -> kerb(ox + c % nx * step, oz + c / nx * step, outside[c], past[c]) }
        val solid = Volume(nx, ny, nz)
        val cells = Array(nz) { FloatArray(4) }
        solid.fill { i, j, k ->
            val px = ox + i * step; val pz = oz + k * step; val y = low + j * step
            val edge = outside[k * nx + i]
            val turned = past[k * nx + i]
            val h = LIP - y
            // What bulges out to the very side of the measured box ends there, closed.
            val side = brow != null && (i < 2 || k < 2 || i > nx - 3 || k > nz - 3)
            if (side || edge > 2.6f && turned > 1.6f) 3f else {
                val b = body(px, max(h, 0f), pz, edge, turned)
                var d = b
                if (b < 4.2f && b > -4.8f) {
                    // Beside the lawn the breaks stay small; they grow with depth,
                    val free = ramp(-0.4f, 4.5f, h)
                    // and no cleft takes the kerb away, or the stone from under the plot's own edge.
                    d += min((0.35f + 0.65f * free) * RockForm.relief(px, y, pz, cells[k]), if (brow == null) 0.35f + 1.1f * max(0f, h) else min(0.35f, 0.25f / metres) + 1.1f * max(0f, h - 0.5f))
                }
                if (h > 1f) for (t in teeth) {
                    val dx = px - t.x; val dz = pz - t.z
                    if (dx * dx + dz * dz < 14f) d = blendMin(d, t.at(px, h, pz) + 0.35f * n.value(px * 0.7f, y * 0.35f, pz * 0.7f), 0.9f)
                }
                for (c in chips) {
                    val dx = px - c.x; val dy = y - c.y; val dz = pz - c.z
                    if (dx * dx + dy * dy + dz * dz > 16f) continue
                    val ca = cos(c.turn); val sa = sin(c.turn)
                    val qx = (dx * ca + dz * sa) / c.rx; val qy = (dy + 0.35f * dx) / c.ry; val qz = (-dx * sa + dz * ca) / c.rz
                    val e = max(sqrt(qx * qx + qy * qy + qz * qz), max(kotlin.math.abs(qx) + 0.55f * kotlin.math.abs(qy), kotlin.math.abs(qz) + 0.45f * kotlin.math.abs(qy)) * 0.95f)
                    d = min(d, (e - 1f) * min(c.rx, c.ry) * 0.9f)
                }
                for (s in springs) {
                    val dx = px - s.x; val dz = pz - s.z
                    if (dx * dx + dz * dz > 40f) continue
                    val along = dx * s.ox + dz * s.oz; val across = -dx * s.oz + dz * s.ox; val up = y - s.y
                    // A sill of stone in front of the cave...
                    val sill = max(max(kotlin.math.abs(across) - s.half - 0.55f, kotlin.math.abs(up + 0.65f) - 0.55f), kotlin.math.abs(along + 0.8f) - 1.55f)
                    d = blendMin(d, sill, 0.7f)
                    // ...and the cave above it, arched, deeper in the middle.
                    val arch = min(s.height, s.below - (if (brow == null) 0.45f else 0.95f)) * (1f - 0.35f * (across / (s.half + 0.4f)) * (across / (s.half + 0.4f)))
                    val cave = max(max(kotlin.math.abs(across) - s.half - 0.1f, if (up > 0.5f * arch) up - arch else -up), -along - 3.2f)
                    d = max(d, -cave)
                }
                max(d, y - tops[k * nx + i])
            }
        }
        solid.refine(1.3f) { i, j, k, v ->
            val px = ox + i * step; val y = low + j * step; val pz = oz + k * step
            val h = LIP - y
            // Nothing breaks into the lawn's own base, and nothing stands above the kerb.
            var broken = (0.45f + 0.55f * ramp(0f, 3f, h)) * RockForm.blocks(px, y, pz, cells[k])
            // Under the lawn, over a cave or not, the stone stays whole.
            if (brow != null && past[k * nx + i] < 0.2f) broken = min(broken, 0.10f / metres + 0.6f * max(0f, h - 1.1f))
            max(v + broken, y - tops[k * nx + i])
        }
        solid.tidy()
        val net = solid.surface()

        // Into metres, with the light each point sees and the colour of its stone.
        val count = net.points.size / 3
        val pos = FloatArray(count * 3)
        for (v in 0 until count) {
            pos[v * 3] = (ox + net.points[v * 3] * step) * metres
            pos[v * 3 + 1] = (low + net.points[v * 3 + 1] * step) * metres
            pos[v * 3 + 2] = (oz + net.points[v * 3 + 2] * step) * metres
        }
        val nor = WorldMesh.smoothNormals(pos, net.indices)
        val col = FloatArray(count * 4)
        val greenAt = FloatArray(count)
        WorldNoise.parallel(16) { slice ->
            val rgb = FloatArray(3)
            for (v in slice * count / 16 until (slice + 1) * count / 16) {
                val gx = net.points[v * 3]; val gy = net.points[v * 3 + 1]; val gz = net.points[v * 3 + 2]
                val ax = nor[v * 3]; val ay = nor[v * 3 + 1]; val az = nor[v * 3 + 2]
                // Open space along the normal at three distances: full when nothing stands in the way.
                var light = 1f
                for (q in REACH.indices) {
                    val g = REACH[q] / step
                    val d = solid.sample(gx + ax * g, gy + ay * g, gz + az * g)
                    light -= REACH_WEIGHT[q] * (1f - d / REACH[q]).coerceIn(0f, 1.25f)
                }
                // How the point stands out of the stone around it.
                val g = 1.1f / step
                val proud = (solid.sample(gx - ax * g, gy - ay * g, gz - az * g) + solid.sample(gx + ax * g, gy + ay * g, gz + az * g)) / 1.1f
                val px = ox + gx * step; val y = low + gy * step; val pz = oz + gz * step
                val h = LIP - y
                val patch = n.value(px * 0.17f + 3f, y * 0.12f, pz * 0.17f)
                val hang = ramp(8f + 7f * patch, 1f, h) * ramp(-0.35f, 0.25f, patch + ay)
                val green = max(ramp(0.25f, 0.7f, ay + 0.3f * patch) * ramp(0.2f, 0.6f, light), hang * 0.9f)
                greenAt[v] = green
                val lit = light.coerceIn(0.12f, 1f)
                RockForm.colour(px, y, pz, proud * 1.3f, lit, green, rgb)
                col[v * 4] = rgb[0]; col[v * 4 + 1] = rgb[1]; col[v * 4 + 2] = rgb[2]; col[v * 4 + 3] = lit
            }
        }
        val level = CloudSea.level(plot).toFloat()
        val decks = FloatArray(count) { v ->
            if (pos[v * 3 + 1] > level + 1.2f * span) MeshBuilder.NO_CLOUD else CloudSea.heightAt((pos[v * 3] - plot.offsetX.toFloat()) / span, (pos[v * 3 + 2] - plot.offsetZ.toFloat()) / span)
        }
        var rock = WorldMesh(pos, nor, col, FloatArray(count * 2), decks, net.indices)
        fun rockAt(x: Float, y: Float, z: Float) = solid.sample((x / metres - ox) / step, (y / metres - low) / step, (z / metres - oz) / step) * metres
        val leaves = plant(rock, greenAt, turf?.let { evenly(it) } ?: rim, brow != null, metres, level, grain) { x, y, z -> rockAt(x, y, z) }
        val falls = if (grain > 1.5f) emptyList() else springs.map { s -> pour(s, metres, level, span) { x, y, z -> rockAt(x, y, z) } }
        var foot = FloatArray(0)
        if (brow != null) {
            // Where the turf hangs over the stone, little sky reaches it.
            for (v in 0 until count) {
                val y = pos[v * 3 + 1]
                if (y < -1.4f) continue
                val under = between(past, pos[v * 3] / metres, pos[v * 3 + 2] / metres) * metres
                col[v * 4 + 3] *= 1f - 0.5f * ramp(0.32f, 0.10f, under) * ramp(-1.0f, -0.35f, y)
            }
            val belt = BrowEarth(brow, { x, z -> earth(x / metres, z / metres) }, 0.5f * step * metres, ::rockAt)
            foot = belt.foot
            rock = rock.with(belt.mesh)
        }
        return Island(rock, leaves, falls, mx * metres, mz * metres, net.indices.size, foot)
    }

    /** A closed line of points as many as the rim has, evenly spaced. */
    private fun evenly(line: FloatArray): FloatArray {
        val ring = List(line.size / 2) { Vec3(line[it * 2].toDouble(), 0.0, line[it * 2 + 1].toDouble()) }
        val length = ring.indices.sumOf { (ring[(it + 1) % ring.size] - ring[it]).length }
        return PlanMask.even(ring, length / RIM).let { e -> FloatArray(e.size * 2) { i -> (if (i % 2 == 0) e[i / 2].x else e[i / 2].z).toFloat() } }
    }

    /** Bushes on the rim and on ledges, creepers from the rim and from under the beds. */
    private fun plant(rock: WorldMesh, green: FloatArray, rim: FloatArray, brow: Boolean, metres: Float, level: Float, grain: Float, solid: (Float, Float, Float) -> Float): WorldMesh {
        val out = MeshBuilder()
        val g = Greenery(out, 11)
        val n = WorldNoise
        val p = rock.positions; val m = rock.normals
        val sides = rim.size / 2
        var i = 0
        // Along the kerb, in thickets with gaps between them.
        val stride = max(1, (grain * 1f).toInt())
        while (i < sides * 2) {
            val q = i / 2
            val j = (q + 1) % sides
            val f = (i % 2) * 0.5f
            val x = mix(rim[q * 2], rim[j * 2], f); val z = mix(rim[q * 2 + 1], rim[j * 2 + 1], f)
            var tx = rim[j * 2] - rim[q * 2]; var tz = rim[j * 2 + 1] - rim[q * 2 + 1]
            val l = hypot(tx, tz).coerceAtLeast(1e-6f); tx /= l; tz /= l
            val ex = tz; val ez = -tx
            val thick = n.value(x * 0.16f, 5f, z * 0.16f)
            val a = n.hash(i, 1, 0)
            val crowd = ramp(-0.35f, 0.45f, thick)
            if (a < 0.10f + 0.58f * crowd) {
                // Mostly low growth, now and then a shrub that leans well out over the edge.
                val big = n.hash(i, 13, 0) < 0.16f * crowd
                val r = (0.24f + 0.42f * n.hash(i, 2, 0) * (0.4f + 0.9f * crowd) + (if (big) 0.45f else 0f)) * metres
                // The coarse far islands have lost their kerb: there the bushes stand on the rock itself.
                val off = 0.25f + 0.55f * n.hash(i, 3, 0) + (if (big) 0.35f else 0f) - (if (grain > 1.5f) 1.6f else if (brow) 0.25f else 0f)
                val drop = 0.34f + 1.9f * n.hash(i, 4, 0) * n.hash(i, 5, 0) * n.hash(i, 14, 0)
                g.bush((x + ex * off) * metres, -drop * metres + r * 0.1f, (z + ez * off) * metres, r, r * 0.75f, if (r > 0.5f * metres) 13 else 9,
                    0.95f, 0.35f + 0.4f * n.hash(i, 6, 0) + 0.25f * thick, if (n.hash(i, 7, 0) < 0.4f) 0 else 1, MeshBuilder.NO_CLOUD)
            }
            if (a > 0.55f - 0.35f * thick) {
                val long = (0.9f + 7.5f * n.hash(i, 8, 0) * n.hash(i, 9, 0)) * metres
                val lean = if (brow) 0.16f / metres else 0.95f
                g.vine((x + ex * lean) * metres, if (brow) -0.20f else -0.45f * metres, (z + ez * lean) * metres, ex, ez, long, (0.6f + 0.5f * n.hash(i, 10, 0)) * metres, 0.8f, 0.25f + 0.5f * n.hash(i, 11, 0), MeshBuilder.NO_CLOUD)
            }
            i += stride
        }
        for (v in 0 until rock.vertexCount) {
            val y = p[v * 3 + 1]
            if (y > -0.9f * metres) continue
            val up = m[v * 3 + 1]
            val a = n.hash(v, v shr 8, 3)
            val x = p[v * 3]; val z = p[v * 3 + 2]
            val light = rock.colours[v * 4 + 3]
            val grown = n.value(x * 0.09f / metres, y * 0.07f / metres, z * 0.09f / metres)
            val high = ramp(level, -2f * metres, y)
            // Only on a ledge that has some body: a crumb of rock carries nothing.
            if (up > 0.35f && light > 0.35f && solid(x - m[v * 3] * 0.8f * metres, y - up * 0.8f * metres, z - m[v * 3 + 2] * 0.8f * metres) < -0.35f * metres && a < (0.05f + 0.16f * high + 0.16f * high * ramp(-0.2f, 0.6f, grown)) * grain) {
                val r = (0.30f + 0.62f * n.hash(v, 5, 1) * n.hash(v, 6, 1)) * metres * (0.75f + 0.25f * grain)
                g.bush(x, y + r * 0.35f, z, r, r * 0.8f, if (r > 0.5f * metres) 11 else 7, light, 0.2f + 0.55f * n.hash(v, 7, 1), if (n.hash(v, 8, 1) < 0.35f) 0 else 1, rock.decks[v])
            } else if (up < -0.25f && green[v] > 0.02f && a < 0.05f || up in -0.5f..0.15f && a < 0.018f * high + 0.03f * high * ramp(0.1f, 0.7f, grown)) {
                val l = hypot(m[v * 3], m[v * 3 + 2]).coerceAtLeast(0.05f)
                val ex = m[v * 3] / l; val ez = m[v * 3 + 2] / l
                val sx = x + m[v * 3] * 0.15f * metres; val sz = z + m[v * 3 + 2] * 0.15f * metres
                val long = (0.9f + 5.5f * n.hash(v, 9, 1) * n.hash(v, 10, 1)) * metres
                g.vine(sx, y + 0.1f * metres, sz, ex, ez, long, (0.5f + 0.5f * n.hash(v, 11, 1)) * metres, max(0.45f, light), 0.15f + 0.5f * n.hash(v, 12, 1), rock.decks[v])
            }
        }
        return out.build()
    }

    /** The middle of one fall: out of the cave, over the sill, down clear of everything below it, into the cloud. */
    private fun pour(s: Spring, metres: Float, level: Float, span: Float, solid: (Float, Float, Float) -> Float): Fall {
        val steps = 26
        val path = FloatArray((steps + 1) * 3)
        val half = s.half * metres
        val x0 = s.x * metres; val y0 = (s.y + 0.12f) * metres; val z0 = s.z * metres
        val drop = y0 - level + 0.35f * span
        var out = 0.75f * metres
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            if (i < 4) {
                // Along the cave's floor to the edge of the sill.
                val o = mix(-1.9f, 0.62f, i / 3.5f) * metres
                path[i * 3] = x0 + s.ox * o; path[i * 3 + 1] = y0 - 0.03f * i * metres; path[i * 3 + 2] = z0 + s.oz * o
                continue
            }
            val f = (i - 3f) / (steps - 3f)
            val y = y0 - 0.1f * metres - drop * f * (0.25f + 0.75f * f)
            // Thrown a little forward by its own speed, and never through the rock.
            out = max(out, (0.75f + 0.75f * sqrt(f * drop / metres / 6f)) * metres)
            var guard = 0
            while (guard++ < 24 && listOf(-0.7f, 0f, 0.7f).any { q -> solid(x0 + s.ox * out - s.oz * q * half, y, z0 + s.oz * out + s.ox * q * half) < 0.35f * metres }) out += 0.25f * metres
            path[i * 3] = x0 + s.ox * out; path[i * 3 + 1] = y; path[i * 3 + 2] = z0 + s.oz * out
            if (t > 1f) break
        }
        // Rock met on the way down bends the whole fall, not one row of it.
        repeat(6) {
            for (i in steps - 1 downTo 4) for (c in intArrayOf(0, 2)) {
                val mid = (path[(i - 1) * 3 + c] + path[(i + 1) * 3 + c]) * 0.5f
                val o = if (c == 0) s.ox else s.oz
                if ((mid - path[i * 3 + c]) * o > 0) path[i * 3 + c] = mid
            }
        }
        return Fall(path, half, s.ox, s.oz, s.seed)
    }

    /**
     * The falls as sheets for `water.mat`: positions, and in the colours what the material reads (across, seconds
     * fallen, share of the way down, the fall's number). Two sheets each, bowed outwards, and a skirt of spray.
     */
    fun sheets(island: Island): WorldMesh {
        val out = MeshBuilder()
        for (fall in island.falls) {
            val n = fall.points
            val p = fall.path
            val scale = fall.half
            for (veil in 0..1) {
                var time = 0f
                var first = -1
                for (i in 0 until n) {
                    if (i > 0) {
                        val step = sqrt((p[i * 3] - p[i * 3 - 3]).let { it * it } + (p[i * 3 + 1] - p[i * 3 - 2]).let { it * it } + (p[i * 3 + 2] - p[i * 3 - 1]).let { it * it })
                        val fell = max(0f, p[1] - p[i * 3 + 1])
                        time += step / sqrt(4f + 2f * 5.5f * fell)
                    }
                    val f = i / (n - 1f)
                    // Drawn together under the lip, then wider as it frays.
                    val half = scale * (1f - 0.14f * ramp(0.1f, 0.3f, f) + 0.42f * f * f) * (if (veil == 1) 1.12f else 1f)
                    val lift = if (veil == 1) (0.18f + 0.5f * f) * min(1f, scale) else 0f
                    for (a in 0..ACROSS) {
                        val u = 2f * a / ACROSS - 1f
                        val bow = (1f - u * u) * half * 0.30f * ramp(0.08f, 0.25f, f) + lift
                        val v = out.vertex(p[i * 3] - fall.outZ * u * half + fall.outX * bow, p[i * 3 + 1] + (if (veil == 1) 0.05f else 0f), p[i * 3 + 2] + fall.outX * u * half + fall.outZ * bow,
                            0f, 1f, 0f, u, time, f, fall.seed + veil)
                        if (i == 0 && a == 0) first = v
                    }
                    if (i > 0) for (a in 0 until ACROSS) {
                        val b = first + (i - 1) * (ACROSS + 1) + a
                        out.triangle(b, b + ACROSS + 1, b + 1); out.triangle(b + 1, b + ACROSS + 1, b + ACROSS + 2)
                    }
                }
            }
            // Spray: three leaning sheets standing in the cloud round the fall's foot, at fixed bearings.
            val k = ((n - 1) * 0.86f).toInt()
            val x = p[k * 3]; val y = p[k * 3 + 1]; val z = p[k * 3 + 2]
            for (q in 0..2) {
                val t = q * 1.0472f + fall.seed
                val dx = cos(t); val dz = sin(t)
                val wide = scale * 2.1f + 1.2f; val tall = scale * 2.2f + 2.4f
                val first = out.vertices
                for (r in 0..1) for (a in 0..4) {
                    val u = a / 2f - 1f
                    out.vertex(x + dx * u * wide * (0.75f + 0.45f * r), y - 0.25f * tall + tall * r, z + dz * u * wide * (0.75f + 0.45f * r), 0f, 1f, 0f, u, 0f, 1.001f + 0.998f * r, fall.seed)
                }
                for (a in 0..3) { val b = first + a; out.triangle(b, b + 1, b + 5); out.triangle(b + 1, b + 6, b + 5) }
            }
        }
        return out.build()
    }

    /** Points round the edge, corners included. */
    private const val RIM = 360
    private const val POCKETS = 9
    /** How far before a spring the air must be open, metres of model. */
    private val AHEAD = floatArrayOf(1.2f, 3f, 5f)
    private const val ACROSS = 6
    private const val TEETH = 34
    private const val CHIPS = 14
    private val REACH = floatArrayOf(0.9f, 2.0f, 4.2f)
    private val REACH_WEIGHT = floatArrayOf(0.34f, 0.3f, 0.28f)
    private val KEELS = arrayOf(
        floatArrayOf(2.7f, 0.42f, 0.56f, 0.68f, 1.15f), floatArrayOf(0.35f, 0.50f, 0.46f, 0.52f, 1.2f), floatArrayOf(-1.2f, 0.46f, 0.48f, 0.60f, 1.0f),
        floatArrayOf(1.55f, 0.52f, 0.44f, 0.43f, 1.25f), floatArrayOf(-2.35f, 0.60f, 0.38f, 0.40f, 1.1f), floatArrayOf(-0.35f, 0.70f, 0.28f, 0.33f, 1.0f),
        floatArrayOf(2.1f, 0.70f, 0.28f, 0.36f, 1.1f), floatArrayOf(0.95f, 0.76f, 0.24f, 0.27f, 1.0f),
    )
}
