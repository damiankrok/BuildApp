package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.TangentFrames
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * One model of a plant, its foot at the origin, up +y, facing +z. A vertex carries where it is, the way it is lit (a
 * leaf is lit as the crown it belongs to, not as the flat card it is), its colour as a designer reads it (sRGB), how
 * much sky reaches it, how far the wind moves it (metres) and how much it flutters.
 */
internal class PlantMesh(
    val positions: FloatArray, val normals: FloatArray, val colours: FloatArray, val light: FloatArray, val sway: FloatArray, val indices: ShortArray,
) {
    val vertexCount get() = light.size
    val triangleCount get() = indices.size / 3
    val low = FloatArray(3) { a -> (a until positions.size step 3).minOf { positions[it] } }
    val high = FloatArray(3) { a -> (a until positions.size step 3).maxOf { positions[it] } }

    /** Interleaved for the GPU, [STRIDE] bytes a vertex. Made once, off the main thread. */
    val packed: ByteBuffer by lazy {
        val out = ByteBuffer.allocateDirect(vertexCount * STRIDE).order(ByteOrder.nativeOrder())
        fun unit(v: Float) = (v.coerceIn(0f, 1f) * 255 + 0.5f).toInt().toByte()
        for (v in 0 until vertexCount) {
            for (a in 0..2) out.putFloat(positions[v * 3 + a])
            for (q in TangentFrames.fromNormal(Vec3(normals[v * 3].toDouble(), normals[v * 3 + 1].toDouble(), normals[v * 3 + 2].toDouble()))) out.putShort((q * 32767).roundToInt().toShort())
            for (a in 0..2) out.put(unit(colours[v * 3 + a]))
            out.put(unit(light[v]))
            out.putShort((sway[v * 2] / SWAY_M * 65535).roundToInt().coerceIn(0, 65535).toShort())
            out.putShort((sway[v * 2 + 1] * 65535).roundToInt().coerceIn(0, 65535).toShort())
        }
        out.rewind()
        out
    }
    val order: ByteBuffer by lazy {
        ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).also { it.asShortBuffer().put(indices) }
    }

    companion object {
        const val STRIDE = 28
        /** What a full sway means, metres. The material knows the same number. */
        const val SWAY_M = 0.25f
    }
}

/**
 * The hands that make plants: leaves, petals, twigs, blades of grass and round things, put together by [PlantShapes].
 * Everything random comes from the seed, so a plant is the same on every start.
 */
internal class PlantSculptor(private val kind: PlantKind, seed: Int) {
    private var p = FloatArray(12000)
    private var n = FloatArray(12000)
    private var c = FloatArray(12000)
    private var l = FloatArray(4000)
    private var s = FloatArray(8000)
    private var idx = ShortArray(12000)
    var vertices = 0
        private set
    private var count = 0
    private var state = seed * 7919 + kind.ordinal * 104729 + 17

    /** 0 to 1. */
    fun any(): Float {
        state = state * 1664525 + 1013904223
        val h = state xor (state ushr 15)
        return ((h * 0x2c1b3c6d) ushr 8) / 16777216f
    }
    fun any(lo: Float, hi: Float) = lo + (hi - lo) * any()

    fun vertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, colour: Tint, bright: Float, light: Float, flutter: Float): Int {
        val v = vertices++
        if (v * 3 + 3 > p.size) {
            p = p.copyOf(p.size * 2); n = n.copyOf(n.size * 2); c = c.copyOf(c.size * 2); l = l.copyOf(l.size * 2); s = s.copyOf(s.size * 2)
        }
        val k = 1f / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        p[v * 3] = x; p[v * 3 + 1] = y; p[v * 3 + 2] = z
        n[v * 3] = nx * k; n[v * 3 + 1] = ny * k; n[v * 3 + 2] = nz * k
        c[v * 3] = colour.r * bright; c[v * 3 + 1] = colour.g * bright; c[v * 3 + 2] = colour.b * bright
        l[v] = light
        val up = (y / kind.height.toFloat()).coerceIn(0f, 1.1f)
        s[v * 2] = kind.sway.toFloat() * up * sqrt(up)
        s[v * 2 + 1] = if (kind.sway > 0) flutter else 0f
        return v
    }

    fun triangle(a: Int, b: Int, d: Int) {
        if (count + 3 > idx.size) idx = idx.copyOf(idx.size * 2)
        idx[count++] = a.toShort(); idx[count++] = b.toShort(); idx[count++] = d.toShort()
    }

    /**
     * A leaf or a petal: a kite folded along its middle, [long] by [wide], from its stalk at (x, y, z) towards (dx, dy,
     * dz), its face turned to (fx, fy, fz) and lit as if it faced (nx, ny, nz).
     */
    fun leaf(
        x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float, fx: Float, fy: Float, fz: Float, nx: Float, ny: Float, nz: Float,
        long: Float, wide: Float, colour: Tint, bright: Float, light: Float, flutter: Float = 1f, belly: Float = 0.42f, fold: Float = 0.18f, tip: Float = 1.12f,
    ) {
        val dl = 1f / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-6f)
        val ax = dx * dl; val ay = dy * dl; val az = dz * dl
        var sx = ay * fz - az * fy; var sy = az * fx - ax * fz; var sz = ax * fy - ay * fx
        val sl = 1f / sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-6f)
        sx *= sl; sy *= sl; sz *= sl
        val ux = sy * az - sz * ay; val uy = sz * ax - sx * az; val uz = sx * ay - sy * ax
        val m = belly * long
        val h = wide * 0.5f
        val f = fold * wide
        val a = vertex(x, y, z, nx, ny, nz, colour, bright * 0.86f, light, flutter * 0.4f)
        // What hangs to the ground lies on it.
        val b = vertex(x + ax * m + sx * h + ux * f, (y + ay * m + sy * h + uy * f).coerceAtLeast(0.005f), z + az * m + sz * h + uz * f, nx + sx * 0.25f, ny + sy * 0.25f, nz + sz * 0.25f, colour, bright, light, flutter)
        val e = vertex(x + ax * long, (y + ay * long).coerceAtLeast(0.005f), z + az * long, nx, ny, nz, colour, bright * tip, light, flutter)
        val d = vertex(x + ax * m - sx * h + ux * f, (y + ay * m - sy * h + uy * f).coerceAtLeast(0.005f), z + az * m - sz * h + uz * f, nx - sx * 0.25f, ny - sy * 0.25f, nz - sz * 0.25f, colour, bright, light, flutter)
        triangle(a, b, e); triangle(a, e, d)
    }

    /** A round body, squeezed and dented by [rough]. [paint] chooses the colour from the way the surface faces. */
    fun body(
        x: Float, y: Float, z: Float, rx: Float, ry: Float, rz: Float, around: Int, up: Int, rough: Float, flutter: Float = 0f, from: Float = -1f,
        light: (Float) -> Float = { 0.7f + 0.3f * it }, paint: (Float, Float, Float) -> Tint,
    ) {
        val twist = any(0f, 6.28f)
        val k1 = any(1.5f, 2.6f)
        val first = vertices
        for (j in 0..up) {
            val v = from + (1 - from) * j / up
            val ring = sqrt((1 - v * v).coerceAtLeast(0f))
            for (i in 0 until around) {
                val a = 2 * PI.toFloat() * i / around
                val ux = ring * cos(a); val uz = ring * sin(a)
                val dent = 1 + rough * (sin(k1 * 2 * ux + twist + 2.1f * v) * cos(k1 * 1.6f * uz - twist) + 0.5f * sin(5.1f * v + 4.3f * ux + twist))
                vertex(x + rx * ux * dent, y + ry * v * dent, z + rz * uz * dent, ux / rx, v / ry, uz / rz, paint(ux, v, uz), 1f, light(v), flutter)
            }
        }
        for (j in 0 until up) for (i in 0 until around) {
            val a = first + j * around + i
            val b = first + j * around + (i + 1) % around
            if (j > 0 || from > -1f) triangle(a, b + around, b)
            if (j < up - 1) triangle(a, a + around, b + around)
        }
        if (rough > 0.03f) relight(first)
    }

    /** Normals of a dented body from its own faces, so the dents are seen. */
    private fun relight(first: Int) {
        val sum = FloatArray((vertices - first) * 3)
        var t = count - 3
        while (t >= 0 && (idx[t].toInt() and 0xffff) >= first) {
            val i = IntArray(3) { idx[t + it].toInt() and 0xffff }
            fun e(a: Int, b: Int, k: Int) = p[i[b] * 3 + k] - p[i[a] * 3 + k]
            val gx = e(0, 1, 1) * e(0, 2, 2) - e(0, 1, 2) * e(0, 2, 1)
            val gy = e(0, 1, 2) * e(0, 2, 0) - e(0, 1, 0) * e(0, 2, 2)
            val gz = e(0, 1, 0) * e(0, 2, 1) - e(0, 1, 1) * e(0, 2, 0)
            for (v in i) { val q = (v - first) * 3; sum[q] += gx; sum[q + 1] += gy; sum[q + 2] += gz }
            t -= 3
        }
        for (v in first until vertices) {
            val q = (v - first) * 3
            val k = sqrt(sum[q] * sum[q] + sum[q + 1] * sum[q + 1] + sum[q + 2] * sum[q + 2])
            if (k > 1e-9f) for (a in 0..2) n[v * 3 + a] = sum[q + a] / k
        }
    }

    /** A twig through the given points, each (x, y, z, radius). [paint] gets the place along it and round it, 0 to 1. */
    fun limb(vararg at: FloatArray, sides: Int = 7, flutter: Float = 0f, light: (Float) -> Float = { 0.62f + 0.3f * it }, paint: (Float, Float) -> Tint) {
        val first = vertices
        for ((j, q) in at.withIndex()) {
            val before = at[max(0, j - 1)]; val after = at[min(at.lastIndex, j + 1)]
            val dir = Vec3((after[0] - before[0]).toDouble(), (after[1] - before[1]).toDouble(), (after[2] - before[2]).toDouble()).normalized()
            val side = (dir cross if (abs(dir.x) < 0.8) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 0.0, 1.0)).normalized()
            val other = dir cross side
            for (i in 0 until sides) {
                val a = 2 * PI * i / sides
                val o = side * cos(a) + other * sin(a)
                vertex(q[0] + (o.x * q[3]).toFloat(), q[1] + (o.y * q[3]).toFloat(), q[2] + (o.z * q[3]).toFloat(), o.x.toFloat(), o.y.toFloat(), o.z.toFloat(),
                    paint(j.toFloat() / at.lastIndex, i.toFloat() / sides), 1f, light(j.toFloat() / at.lastIndex), flutter)
            }
        }
        for (j in 0 until at.lastIndex) for (i in 0 until sides) {
            val a = first + j * sides + i
            val b = first + j * sides + (i + 1) % sides
            triangle(a, b, b + sides); triangle(a, b + sides, a + sides)
        }
    }

    /** A round turned thing: [profile] is radius, height pairs from the foot up. */
    fun turned(x: Float, z: Float, sides: Int, vararg profile: Float, light: (Float) -> Float = { 1f }, paint: (Float) -> Tint) {
        val rows = profile.size / 2
        val first = vertices
        for (j in 0 until rows) {
            val a = max(0, j - 1); val b = min(rows - 1, j + 1)
            val dr = profile[b * 2] - profile[a * 2]; val dy = profile[b * 2 + 1] - profile[a * 2 + 1]
            for (i in 0 until sides) {
                val t = 2 * PI.toFloat() * i / sides
                vertex(x + profile[j * 2] * cos(t), profile[j * 2 + 1], z + profile[j * 2] * sin(t), dy * cos(t), -dr, dy * sin(t), paint(profile[j * 2 + 1]), 1f, light(profile[j * 2 + 1]), 0f)
            }
        }
        for (j in 0 until rows - 1) for (i in 0 until sides) {
            val a = first + j * sides + i
            val b = first + j * sides + (i + 1) % sides
            triangle(a, b + sides, b); triangle(a, a + sides, b + sides)
        }
    }

    /** A plank between two points, [wide] across (level) and [thick], with its edges taken off so it reads as wood, not as a line. */
    fun plank(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, wide: Float, thick: Float, colour: Tint, light: Float = 0.95f, tilt: Float = 0f) {
        val dir = Vec3((bx - ax).toDouble(), (by - ay).toDouble(), (bz - az).toDouble()).normalized()
        val across0 = (if (abs(dir.y) > 0.9) Vec3(1.0, 0.0, 0.0) else dir cross Vec3.UP).normalized()
        val up0 = (across0 cross dir).normalized()
        val across = across0 * cos(tilt.toDouble()) + up0 * sin(tilt.toDouble())
        val up = up0 * cos(tilt.toDouble()) - across0 * sin(tilt.toDouble())
        val bevel = min(wide, thick) * 0.24f
        val w = wide / 2; val h = thick / 2
        val section = arrayOf(floatArrayOf(-w + bevel, h), floatArrayOf(w - bevel, h), floatArrayOf(w, h - bevel), floatArrayOf(w, -h + bevel),
            floatArrayOf(w - bevel, -h), floatArrayOf(-w + bevel, -h), floatArrayOf(-w, -h + bevel), floatArrayOf(-w, h - bevel))
        fun at(end: Int, q: FloatArray, nn: Vec3, bright: Float): Int {
            val o = across * q[0].toDouble() + up * q[1].toDouble()
            return vertex((if (end == 0) ax else bx) + o.x.toFloat(), (if (end == 0) ay else by) + o.y.toFloat(), (if (end == 0) az else bz) + o.z.toFloat(),
                nn.x.toFloat(), nn.y.toFloat(), nn.z.toFloat(), colour, bright, light, 0f)
        }
        for (i in section.indices) {
            val q = section[i]; val r = section[(i + 1) % section.size]
            val nn = (across * -(r[1] - q[1]).toDouble() + up * (r[0] - q[0]).toDouble()).normalized()
            val b = if (i % 2 == 1) 1.08f else 1f
            val a = at(0, q, nn, b); val d = at(0, r, nn, b); val e = at(1, r, nn, b); val f = at(1, q, nn, b)
            triangle(a, e, d); triangle(a, f, e)
        }
        for (end in 0..1) {
            val nn = if (end == 0) dir * -1.0 else dir
            val ring = section.map { at(end, it, nn, 0.92f) }
            for (i in 1 until ring.lastIndex) if (end == 0) triangle(ring[0], ring[i], ring[i + 1]) else triangle(ring[0], ring[i + 1], ring[i])
        }
    }

    /** A blade of grass: a narrow strip that rises and bows over. */
    fun blade(x: Float, z: Float, turn: Float, high: Float, lean: Float, wide: Float, colour: Tint, tip: Tint, parts: Int = 4, foot: Float = 0f) {
        val dx = cos(turn); val dz = sin(turn)
        var last = -1
        for (j in 0..parts) {
            val t = j.toFloat() / parts
            val out = lean * t * t
            val y = foot + high * (t - 0.28f * t * t * t * (lean / high).coerceAtMost(1.2f))
            val w = wide * (1 - t * t) * 0.5f + 0.002f
            val tint = colour.mix(tip, t)
            val a = vertex(x + dx * out - dz * w, y, z + dz * out + dx * w, dx * 0.45f - dz * 0.3f, 0.75f, dz * 0.45f + dx * 0.3f, tint, 1f, 0.45f + 0.55f * t, t)
            vertex(x + dx * out + dz * w, y, z + dz * out - dx * w, dx * 0.45f + dz * 0.3f, 0.75f, dz * 0.45f - dx * 0.3f, tint, 1f, 0.45f + 0.55f * t, t)
            if (last >= 0) { triangle(last, last + 1, a + 1); triangle(last, a + 1, a) }
            last = a
        }
    }

    /** A flat round patch lying on the lawn. */
    fun patch(x: Float, y: Float, z: Float, rx: Float, rz: Float, sides: Int, inner: Tint, outer: Tint, light: Float, rough: Float = 0.08f) {
        val mid = vertex(x, y, z, 0f, 1f, 0f, inner, 1f, light, 0f)
        for (i in 0 until sides) {
            val a = 2 * PI.toFloat() * i / sides
            val k = 1 + rough * (any() - 0.5f) * 2
            vertex(x + rx * cos(a) * k, min(y, 0.004f), z + rz * sin(a) * k, 0.3f * cos(a), 1f, 0.3f * sin(a), outer, 1f, light, 0f)
        }
        for (i in 0 until sides) triangle(mid, mid + 1 + (i + 1) % sides, mid + 1 + i)
    }

    /** A part of a crown: a ball of leaves. */
    class Mass(val x: Float, val y: Float, val z: Float, val r: Float, val ry: Float = r)

    /**
     * Leaves over a group of round masses, darker underneath and in the folds between them, sunlit on top. A dark body
     * in each keeps the sky from showing through. [make] puts one leaf, or whatever this plant has instead.
     */
    fun crown(masses: List<Mass>, leafArea: Float, core: Tint, coreScale: Float = 0.80f, make: (Spot) -> Unit) {
        val bottom = masses.minOf { it.y - it.ry }
        val span = masses.maxOf { it.y + it.ry } - bottom
        val cx = masses.map { it.x }.average().toFloat(); val cz = masses.map { it.z }.average().toFloat()
        for ((m, q) in masses.withIndex()) {
            body(q.x, q.y, q.z, q.r * coreScale, q.ry * coreScale, q.r * coreScale, 9, 6, 0f, 0.3f, light = { 0.50f + 0.14f * it }) { _, v, _ -> core.shade(0.85f + 0.2f * v) }
            val total = (4 * PI * q.r * (q.r + 2 * q.ry) / 3 / leafArea).toInt()
            for (i in 0 until total) {
                val v = 1 - 2 * (i + any()) / total
                val a = i * 2.399963f + any() * 0.5f
                val ring = sqrt((1 - v * v).coerceAtLeast(0f))
                val ux = ring * cos(a); val uz = ring * sin(a)
                val out = any(0.86f, 1.04f)
                val x = q.x + ux * q.r * out; val y = q.y + v * q.ry * out; val z = q.z + uz * q.r * out
                var crowd = 0f
                var inside = false
                for ((k, o) in masses.withIndex()) {
                    if (k == m) continue
                    val d = sqrt(((x - o.x) / o.r).pow(2) + ((y - o.y) / o.ry).pow(2) + ((z - o.z) / o.r).pow(2))
                    if (d < 0.88f) { inside = true; break }
                    crowd = max(crowd, 1 - (d - 0.88f) / 0.42f)
                }
                if (inside || y < 0.02f) continue
                val high = ((y - bottom) / span).coerceIn(0f, 1f)
                val sky = (0.30f + 0.40f * high + 0.30f * (v * 0.5f + 0.5f)) * (1 - 0.42f * crowd.coerceAtLeast(0f))
                // Lit mostly as its own ball, partly as the whole crown.
                val gx = x - cx; val gz = z - cz; val gy = (y - bottom - span * 0.35f)
                val gl = 0.45f / sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.1f)
                make(Spot(x, y, z, ux, v, uz, ux + gx * gl, v + gy * gl + 0.12f, uz + gz * gl, sky, high))
            }
        }
    }

    /** A place on a crown: where, which way is out, which way it is lit, how much sky it sees and how high it is. */
    class Spot(val x: Float, val y: Float, val z: Float, val ux: Float, val uy: Float, val uz: Float, val nx: Float, val ny: Float, val nz: Float, val sky: Float, val high: Float)

    /** One leaf on a crown, hanging outwards and down like a shingle, no two alike. */
    fun shingle(q: Spot, long: Float, wide: Float, tints: Ramp, hang: Float = 0.55f, loose: Float = 0.6f, belly: Float = 0.42f, bright: Float = 1f) {
        val tx = any(-1f, 1f) * loose; val ty = any(-1f, 1f) * loose; val tz = any(-1f, 1f) * loose
        val k = any(0.8f, 1.2f)
        val tone = q.sky * 0.86f + any(-0.16f, 0.16f)
        val dx = q.ux * 0.42f + tx; val dy = q.uy * 0.42f - hang + ty; val dz = q.uz * 0.42f + tz
        leaf(q.x, q.y, q.z, dx, dy, dz, q.ux + tz * 0.5f, q.uy + 0.25f, q.uz - tx * 0.5f, q.nx + tx * 0.35f, q.ny + ty * 0.3f, q.nz + tz * 0.35f,
            long * k, wide * k, tints.at(tone), bright * any(0.93f, 1.07f), 0.34f + 0.66f * q.sky, belly = belly)
    }

    fun build() = PlantMesh(p.copyOf(vertices * 3), n.copyOf(vertices * 3), FloatArray(vertices * 3) { c[it].coerceIn(0f, 1f) }, l.copyOf(vertices), s.copyOf(vertices * 2), idx.copyOf(count))
}

/** A colour as a designer writes it. */
internal class Tint(val r: Float, val g: Float, val b: Float) {
    constructor(rgb: Int) : this((rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f)
    fun mix(o: Tint, t: Float) = Tint(r + (o.r - r) * t, g + (o.g - g) * t, b + (o.b - b) * t)
    fun shade(k: Float) = Tint(r * k, g * k, b * k)
}

/** Colours from the shade to the sun. */
internal class Ramp(vararg rgb: Int) {
    private val steps = rgb.map(::Tint)
    fun at(t: Float): Tint {
        val x = t.coerceIn(0f, 1f) * steps.lastIndex
        val i = x.toInt().coerceAtMost(steps.lastIndex - 1)
        return steps[i].mix(steps[i + 1], x - i)
    }
}
