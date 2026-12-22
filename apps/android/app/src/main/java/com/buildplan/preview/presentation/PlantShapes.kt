package com.buildplan.preview.presentation

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

/**
 * Every plant of the palette, made of leaves, petals and twigs in the storybook manner of the little people. Three
 * slightly different ones of each kind, shared by all the plants on the plot.
 */
internal object PlantShapes {
    const val VARIANTS = 3
    private val made = ConcurrentHashMap<Int, PlantMesh>()

    fun variantOf(seed: Int) = (seed * 7 + seed / 3).mod(VARIANTS)
    fun key(kind: PlantKind, variant: Int) = kind.ordinal * VARIANTS + variant

    /** The model when it is ready, without waiting. */
    fun ready(kind: PlantKind, variant: Int): PlantMesh? = made[key(kind, variant)]

    /** The model, made now if need be, with everything the GPU wants. Not for the main thread. */
    fun of(kind: PlantKind, variant: Int): PlantMesh =
        made.getOrPut(key(kind, variant)) { fresh(kind, variant).also { it.packed; it.order } }

    fun warm(plants: Collection<Plant>) { for (p in plants) of(p.kind, variantOf(p.seed)) }

    private val BARK = Tint(0x65503f)
    private val BARK_LIGHT = Tint(0x93785c)
    private val GREENS = listOf(Ramp(0x2b5532, 0x4a7f3f, 0x74a84e, 0xb3d26f), Ramp(0x33592f, 0x5a8640, 0x88b050, 0xc6d878), Ramp(0x28523a, 0x427c4a, 0x68a058, 0xa3cb77))
    private val STONE = Ramp(0x6d6a66, 0x8d8983, 0xb0aba2, 0xcbc6bb)

    /** Sculpted anew. Everyone but a test wants [of]. */
    internal fun fresh(kind: PlantKind, v: Int): PlantMesh = PlantSculptor(kind, v + 1).apply {
        when (kind) {
            PlantKind.LEAFY -> leafy(v)
            PlantKind.BIRCH -> birch(v)
            PlantKind.CONIFER -> conifer(v)
            PlantKind.APPLE -> apple(v)
            PlantKind.BLOSSOM -> blossom(v)
            PlantKind.MAPLE -> maple(v)
            PlantKind.SHRUB -> shrub(v)
            PlantKind.HYDRANGEA -> hydrangea(v)
            PlantKind.ROSE -> rose(v)
            PlantKind.LAVENDER -> lavender()
            PlantKind.GRASSES -> grasses(v)
            PlantKind.FLOWERS -> flowers()
            PlantKind.SUNFLOWERS -> sunflowers()
            PlantKind.HEDGE -> hedge(v)
            PlantKind.MUSHROOMS -> mushrooms()
            PlantKind.ROCK -> rock()
            PlantKind.BENCH -> bench()
            PlantKind.BIRDBATH -> birdbath(v)
        }
    }.build()

    private fun f(vararg v: Float) = v

    /** A trunk with a flared foot, a little bent, and boughs into the [masses]. */
    private fun PlantSculptor.trunk(high: Float, r: Float, masses: List<PlantSculptor.Mass>, boughs: Int, paint: (Float, Float) -> Tint = { t, a -> BARK.mix(BARK_LIGHT, 0.35f * t + 0.4f * abs(a - 0.5f)) }) {
        val bx = any(-0.10f, 0.10f); val bz = any(-0.10f, 0.10f)
        limb(f(0f, 0f, 0f, r * 1.75f), f(0f, high * 0.08f, 0f, r * 1.22f), f(bx * 0.5f, high * 0.4f, bz * 0.5f, r * 0.95f), f(bx, high * 0.75f, bz, r * 0.82f), f(bx * 0.6f, high, bz * 0.6f, r * 0.6f), sides = 8, paint = paint)
        for (m in masses.take(boughs)) limb(f(bx, high * 0.66f, bz, r * 0.62f), f((bx + m.x) * 0.5f, (high * 0.66f + m.y) * 0.5f - 0.05f, (bz + m.z) * 0.5f, r * 0.42f), f(m.x, m.y, m.z, r * 0.2f), sides = 5, light = { 0.5f }, paint = paint)
    }

    private fun PlantSculptor.round(n: Int, dist: Float, y: Float, dy: Float, r: Float, dr: Float, flat: Float = 0.94f): List<PlantSculptor.Mass> {
        val turn = any(0f, 6.28f)
        return List(n) { i ->
            val a = turn + 2 * PI.toFloat() * (i + any(-0.18f, 0.18f)) / n
            val d = dist * any(0.9f, 1.1f)
            val rr = r + any(-dr, dr)
            PlantSculptor.Mass(d * cos(a), y + any(-dy, dy), d * sin(a), rr, rr * flat)
        }
    }

    private fun PlantSculptor.leafy(v: Int) {
        val masses = round(5, 0.74f, 2.28f, 0.16f, 0.72f, 0.07f) + round(3, 0.42f, 3.02f, 0.10f, 0.66f, 0.05f) + PlantSculptor.Mass(any(-0.1f, 0.1f), 3.52f, any(-0.1f, 0.1f), 0.62f)
        trunk(1.9f, 0.155f, masses, 5)
        crown(masses, 0.024f, Tint(0x2f5a34), 0.86f) { shingle(it, 0.27f, 0.20f, GREENS[v]) }
    }

    private fun PlantSculptor.birch(v: Int) {
        val masses = listOf(
            PlantSculptor.Mass(0f, 4.35f, 0f, 0.40f, 0.55f), PlantSculptor.Mass(0.12f, 3.65f, 0.08f, 0.58f, 0.60f),
        ) + round(3, 0.42f, 3.0f, 0.12f, 0.52f, 0.05f, 1.05f) + round(4, 0.55f, 2.25f, 0.15f, 0.47f, 0.05f, 1.1f)
        val white = Tint(0xeee9df); val dark = Tint(0x2c2926); val grey = Tint(0xcfc8bb)
        val bend = any(-0.12f, 0.12f)
        // Short rings carry the black marks of the bark.
        val rings = Array(17) { j ->
            val t = j / 16f
            f(bend * sin(t * 3f), t * 4.1f, bend * 0.6f * t, (if (j == 0) 0.17f else 0.112f - 0.075f * t))
        }
        val marks = IntArray(17) { (any() * 8).toInt() }
        limb(*rings, sides = 8, light = { 0.72f + 0.2f * it }) { t, a ->
            val j = (t * 16).roundToInt(); val i = (a * 8).roundToInt()
            if (j < 2) dark.mix(grey, any(0f, 0.6f)) else if (i == marks[j] || (j % 3 == 0 && i == (marks[j] + 1) % 8)) dark.mix(grey, 0.2f) else white.mix(grey, 0.3f * abs(a - 0.5f) + 0.1f)
        }
        val tints = listOf(Ramp(0x3a6330, 0x5f9340, 0x93bb50, 0xd0de72), Ramp(0x3f6a34, 0x6ba047, 0xa3c558, 0xdde37d), Ramp(0x4a6a2c, 0x7f9f3e, 0xb9c653, 0xe9dc6f))[v]
        crown(masses, 0.021f, Tint(0x4f7538), 0.80f) { shingle(it, 0.20f, 0.145f, tints, hang = 0.85f, loose = 0.5f) }
        // Hanging strands, what makes a birch a birch.
        for (m in masses.drop(1)) repeat(5) {
            val a = any(0f, 6.28f)
            val x = m.x + m.r * 0.86f * cos(a); val z = m.z + m.r * 0.86f * sin(a)
            val n = 5 + (any() * 3).toInt()
            for (k in 0 until n) {
                val y = m.y - m.ry * 0.25f - k * 0.125f
                val o = 1 + 0.05f * k
                leaf(x * o, y, z * o, any(-0.4f, 0.4f) + cos(a) * 0.3f, -1f, any(-0.4f, 0.4f) + sin(a) * 0.3f, cos(a), 0.3f, sin(a), cos(a), 0.45f, sin(a), 0.18f, 0.11f, tints.at(0.75f - k * 0.05f), any(0.93f, 1.08f), 0.8f)
            }
        }
    }

    private fun PlantSculptor.conifer(v: Int) {
        val needles = listOf(Ramp(0x15392f, 0x235646, 0x3f8060, 0x86b98a), Ramp(0x173a29, 0x29603c, 0x4b8a4f, 0x97c07a), Ramp(0x193c38, 0x2d6058, 0x558b7c, 0xa3c8b3))[v]
        limb(f(0f, 0f, 0f, 0.24f), f(0f, 0.12f, 0f, 0.16f), f(0f, 0.9f, 0f, 0.13f), sides = 7) { t, a -> BARK.mix(BARK_LIGHT, 0.3f * t + 0.3f * a) }
        turned(0f, 0f, 9, 0.02f, 0.50f, 0.52f, 0.60f, 0.36f, 1.9f, 0.18f, 3.2f, 0.02f, 4.2f, light = { 0.4f }) { needles.at(0.16f) }
        val tiers = 11
        for (t in 0 until tiers) {
            val h = t / (tiers - 1f)
            val y = 0.86f + 3.40f * h.pow(0.94f)
            val r = 1.10f * (1 - h).pow(0.90f) + 0.13f
            val boughs = (6 + 8 * (1 - h)).roundToInt()
            val turn = any(0f, 6.28f)
            for (b in 0 until boughs) {
                val a = turn + 2 * PI.toFloat() * (b + any(-0.2f, 0.2f)) / boughs
                val long = r * any(0.88f, 1.08f)
                val dx = cos(a); val dz = sin(a)
                val drop = 0.80f - 0.12f * (1 - h)
                // Along the bough in overlapping sprays: a wide one, then narrower, each with two side twigs.
                val n = max(2, (long / 0.24f).roundToInt())
                for (k in 0 until n) {
                    val u = (k + 0.35f) / n
                    val px = dx * long * u * 0.86f; val pz = dz * long * u * 0.86f
                    val py = y + 0.16f - drop * long * u + 0.30f * long * u * u
                    val wide = (0.34f * long * (1 - u) + 0.15f).coerceAtMost(0.36f)
                    val tone = 0.22f + 0.46f * u * u + 0.16f * h + any(-0.08f, 0.08f)
                    val sky = 0.42f + 0.36f * u + 0.2f * h
                    leaf(px, py, pz, dx, -drop + 0.62f * u, dz, 0f, 1f, 0f, dx * 0.9f, 0.75f, dz * 0.9f, 0.42f * (0.55f + 0.45f * long), wide * 0.62f, needles.at(tone), 1f, sky, 0.6f, 0.36f, -0.28f, 1.34f)
                    for (s in -1..1 step 2) {
                        val w = a + s * any(0.6f, 0.85f)
                        leaf(px, py - 0.01f, pz, cos(w), -drop + 0.25f * u, sin(w), 0f, 1f, 0f, dx * 0.7f - s * dz * 0.35f, 0.75f, dz * 0.7f + s * dx * 0.35f, wide * 1.05f, wide * 0.44f, needles.at(tone - 0.05f), any(0.92f, 1.05f), sky * 0.94f, 0.6f, 0.36f, -0.28f, 1.3f)
                    }
                }
            }
        }
        for (k in 0..4) { val a = k * 1.2566f; leaf(0f, 4.12f, 0f, cos(a) * 0.35f, 1f, sin(a) * 0.35f, cos(a), 0.2f, sin(a), cos(a), 0.7f, sin(a), 0.44f, 0.12f, needles.at(0.85f), 1f, 1f, 0.6f) }
    }

    private fun PlantSculptor.apple(v: Int) {
        val masses = round(5, 0.70f, 1.98f, 0.12f, 0.62f, 0.06f, 0.88f) + round(3, 0.36f, 2.48f, 0.08f, 0.60f, 0.04f, 0.9f)
        trunk(1.35f, 0.14f, masses, 5)
        crown(masses, 0.026f, Tint(0x335e36), 0.88f) { shingle(it, 0.25f, 0.19f, GREENS[v]) }
        val fruit = listOf(Ramp(0x9d1f22, 0xd8352c, 0xf2694a), Ramp(0xb8332a, 0xe35a33, 0xf6a04e), Ramp(0x8d1a26, 0xc62a34, 0xee5d58))[v]
        for ((i, m) in masses.withIndex()) repeat(if (i < 5) 5 else 3) {
            val a = atan2(m.z, m.x) + any(-1.25f, 1.25f)
            val e = any(-0.55f, 0.35f)
            val k = 1.0f
            val x = m.x + m.r * k * cos(a) * cos(e); val y = m.y + m.ry * k * sin(e); val z = m.z + m.r * k * sin(a) * cos(e)
            body(x, y, z, 0.085f, 0.08f, 0.085f, 6, 4, 0f, 0.5f, light = { 0.8f + 0.2f * it }) { _, w, _ -> fruit.at(0.5f + 0.5f * w) }
        }
    }

    private fun PlantSculptor.blossom(v: Int) {
        val masses = round(5, 0.80f, 2.15f, 0.14f, 0.62f, 0.06f, 0.78f) + round(3, 0.46f, 2.72f, 0.1f, 0.58f, 0.05f, 0.82f)
        trunk(1.55f, 0.13f, masses, 6) { t, a -> Tint(0x54393a).mix(Tint(0x8c6a62), 0.3f * t + 0.45f * abs(a - 0.5f)) }
        val pinks = listOf(Ramp(0xb0567f, 0xe08fb0, 0xf7c0d3, 0xfff0f3), Ramp(0xb98497, 0xe6b6c6, 0xf9dde5, 0xffffff), Ramp(0xa8406f, 0xd9739f, 0xf2a6c2, 0xffdfe8))[v]
        val fresh = Ramp(0x5b7a35, 0x8bab4a, 0xb9cf6a)
        crown(masses, 0.046f, Tint(0xc27f9c), 0.90f) {
            if (any() < 0.09f) shingle(it, 0.20f, 0.12f, fresh) else {
                // A flower: three broad petals round one stalk.
                val a0 = any(0f, 6.28f)
                val tone = it.sky * 0.8f + any(-0.1f, 0.26f)
                for (k in 0..2) {
                    val a = a0 + k * 2.094f
                    val sx = -it.uz * cos(a) + it.ux * it.uy * sin(a); val sy = -(1 - it.uy * it.uy) * sin(a); val sz = it.ux * cos(a) + it.uz * it.uy * sin(a)
                    leaf(it.x, it.y, it.z, sx + it.ux * 0.35f, sy + it.uy * 0.35f, sz + it.uz * 0.35f, it.ux, it.uy + 0.1f, it.uz, it.nx + sx * 0.3f, it.ny + sy * 0.3f, it.nz + sz * 0.3f, 0.185f, 0.19f, pinks.at(tone), any(0.97f, 1.04f), 0.45f + 0.55f * it.sky, belly = 0.62f)
                }
            }
        }
        // Petals already down on the grass.
        repeat(46) {
            val a = any(0f, 6.28f); val d = 1.75f * sqrt(any(0.02f, 1f)); val t = any(0f, 6.28f)
            leaf(d * cos(a), 0.016f, d * sin(a), cos(t), 0.05f, sin(t), 0f, 1f, 0f, 0f, 1f, 0f, 0.085f, 0.065f, pinks.at(any(0.6f, 1f)), 1f, 0.9f, 0f, 0.6f)
        }
    }

    private fun PlantSculptor.maple(v: Int) {
        // Flat clouds of leaves in storeys, on thin bent stems.
        val masses = round(4, 0.68f, 1.38f, 0.16f, 0.56f, 0.06f, 0.42f) + round(3, 0.42f, 1.90f, 0.08f, 0.54f, 0.04f, 0.44f) + PlantSculptor.Mass(any(-0.08f, 0.08f), 2.24f, 0f, 0.42f, 0.22f)
        val bark = { t: Float, a: Float -> Tint(0x4d3a35).mix(Tint(0x86695a), 0.4f * t + 0.3f * a) }
        for ((i, m) in masses.withIndex()) limb(f(0.05f * cos(i * 2f), 0f, 0.05f * sin(i * 2f), 0.075f), f(m.x * 0.20f, m.y * 0.4f, m.z * 0.20f, 0.055f), f(m.x * 0.72f, m.y * 0.78f, m.z * 0.72f, 0.036f), f(m.x, m.y, m.z, 0.02f), sides = 5, paint = bark)
        val reds = listOf(Ramp(0x5e1420, 0x9b2230, 0xcf3f35, 0xf08046), Ramp(0x7a2a12, 0xc4521c, 0xee8b2d, 0xfcc75a), Ramp(0x4d1230, 0x84203f, 0xb83950, 0xe57a72))[v]
        crown(masses, 0.037f, Tint(0x7a2530), 0.84f) {
            // One star-shaped leaf: a middle finger and two beside it.
            val a0 = any(0f, 6.28f)
            val tone = it.sky * 0.85f + any(-0.12f, 0.2f)
            for (k in -1..1) {
                val a = a0 + k * 0.85f
                leaf(it.x, it.y, it.z, cos(a) + it.ux * 0.6f, -0.28f + it.uy * 0.5f, sin(a) + it.uz * 0.6f, it.ux * 0.6f, 1f, it.uz * 0.6f, it.nx * 0.7f, it.ny + 0.35f, it.nz * 0.7f, if (k == 0) 0.26f else 0.20f, 0.095f, reds.at(tone), any(0.95f, 1.05f), 0.4f + 0.6f * it.sky, belly = 0.36f)
            }
        }
    }

    private fun PlantSculptor.shrub(v: Int) {
        val masses = round(4, 0.34f, 0.44f, 0.05f, 0.42f, 0.04f, 0.98f) + PlantSculptor.Mass(any(-0.06f, 0.06f), 0.74f, any(-0.06f, 0.06f), 0.40f)
        crown(masses, 0.0098f, Tint(0x305a37), 0.88f) { shingle(it, 0.165f, 0.115f, GREENS[(v + 1) % 3]) }
    }

    /** A round head of small four-petalled flowers. */
    private fun PlantSculptor.head(x: Float, y: Float, z: Float, r: Float, tints: Ramp, drift: Float) {
        body(x, y, z, r * 0.8f, r * 0.72f, r * 0.8f, 7, 5, 0f, 0.8f, light = { 0.8f }) { _, v, _ -> tints.at(0.34f + 0.2f * v) }
        val n = 54
        for (i in 0 until n) {
            val v = 1 - 1.75f * (i + 0.5f) / n
            val a = i * 2.399963f + drift
            val ring = sqrt((1 - v * v).coerceAtLeast(0f))
            val ux = ring * cos(a); val uz = ring * sin(a)
            val t0 = any(0f, 1.57f)
            for (k in 0..1) {
                // Two crossed kites make four petals.
                val b = t0 + k * 1.5708f
                val sx = -uz * cos(b) + ux * v * sin(b); val sy = -(1 - v * v) * sin(b); val sz = ux * cos(b) + uz * v * sin(b)
                val l = r * 0.60f
                leaf(x + ux * r - sx * l * 0.5f, y + v * r * 0.9f - sy * l * 0.5f, z + uz * r - sz * l * 0.5f, sx, sy, sz, ux, v, uz, ux, v + 0.25f, uz, l, l * 0.40f, tints.at(0.42f + 0.32f * v + any(-0.12f, 0.16f)), 1f, 0.72f + 0.28f * v, 0.8f, 0.5f)
            }
        }
    }

    private fun PlantSculptor.hydrangea(v: Int) {
        val masses = round(4, 0.30f, 0.40f, 0.03f, 0.36f, 0.03f, 0.95f) + PlantSculptor.Mass(0f, 0.56f, 0f, 0.36f)
        crown(masses, 0.020f, Tint(0x2c5f3c), 0.86f) { shingle(it, 0.22f, 0.16f, Ramp(0x1f5136, 0x357a47, 0x5b9f56, 0x8fc470), belly = 0.5f) }
        val tints = listOf(Ramp(0x7f6cc4, 0xa99be6, 0xcfc8fa, 0xf1efff), Ramp(0xb8568f, 0xe08cb8, 0xf5bcd6, 0xffe9f2), Ramp(0x5487c9, 0x86b2ea, 0xb9d6f8, 0xeef6ff))
        for (i in 0 until 9) {
            val a = i * 2.399963f + v
            val d = 0.54f * sqrt((i + 0.25f) / 9)
            val h = 0.93f - 0.62f * d * d / 0.29f * 0.55f
            head(d * cos(a) * 1.12f, h, d * sin(a) * 1.12f, any(0.135f, 0.165f), tints[(v + if (i % 4 == 3) 1 else 0) % 3], a)
        }
    }

    private fun PlantSculptor.rose(v: Int) {
        val masses = round(3, 0.20f, 0.40f, 0.05f, 0.29f, 0.03f, 1.05f) + PlantSculptor.Mass(0f, 0.62f, 0f, 0.27f)
        crown(masses, 0.0100f, Tint(0x2a5636), 0.84f) { shingle(it, 0.15f, 0.10f, Ramp(0x1c4a2c, 0x2f6d3a, 0x4f9148, 0x86b85e)) }
        val tints = listOf(Ramp(0x8c1027, 0xc9203a, 0xee4f5c, 0xff9a96), Ramp(0xc65a7e, 0xee92ab, 0xfcc6d0, 0xfff0ee), Ramp(0xd68a3a, 0xf4bc62, 0xfde2a2, 0xfffbe6))[v]
        for (i in 0 until 13) {
            val a = i * 2.399963f
            val e = 1.45f - 1.35f * i / 13
            val ux = cos(e) * cos(a); val uy = sin(e); val uz = cos(e) * sin(a)
            bloom(ux * 0.47f, 0.50f + uy * 0.44f, uz * 0.47f, ux, uy + 0.25f, uz, any(0.082f, 0.105f), tints)
        }
    }

    /** A rose: two rings of cupped petals round a tight middle, open towards (dx, dy, dz). */
    private fun PlantSculptor.bloom(x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float, r: Float, tints: Ramp) {
        val k = 1 / sqrt(dx * dx + dy * dy + dz * dz)
        val ax = dx * k; val ay = dy * k; val az = dz * k
        val h = 1 / sqrt(ax * ax + az * az).coerceAtLeast(1e-3f)
        val sx = -az * h; val sz = ax * h
        val tx = ay * sz; val ty = az * sx - ax * sz; val tz = -ay * sx
        for ((ring, n) in listOf(5, 4, 3).withIndex()) for (i in 0 until n) {
            val a = 2 * PI.toFloat() * (i + ring * 0.5f) / n
            val ox = sx * cos(a) + tx * sin(a); val oy = ty * sin(a); val oz = sz * cos(a) + tz * sin(a)
            val open = 1.15f - ring * 0.52f
            leaf(x + ox * r * 0.1f, y + oy * r * 0.1f, z + oz * r * 0.1f, ox * open + ax * 0.75f, oy * open + ay * 0.75f, oz * open + az * 0.75f, ax - ox * 0.6f, ay - oy * 0.6f, az - oz * 0.6f,
                ax * 0.8f + ox * 0.5f, ay * 0.8f + oy * 0.5f + 0.2f, az * 0.8f + oz * 0.5f, r * (1.25f - ring * 0.12f), r * (1.35f - ring * 0.25f), tints.at(0.78f - ring * 0.26f + any(-0.08f, 0.08f)), 1f, 0.95f - 0.12f * ring, 0.8f, 0.66f, 0.12f)
        }
    }

    private fun PlantSculptor.lavender() {
        val sage = Tint(0x5f7f5a); val silver = Tint(0xa9bd93)
        val violet = Ramp(0x4d3a8f, 0x7458bd, 0x9c82dd, 0xc9b8f2)
        for (t in 0..3) {
            val cx = -0.66f + t * 0.44f + any(-0.03f, 0.03f); val cz = any(-0.05f, 0.05f)
            body(cx, 0.06f, cz, 0.16f, 0.12f, 0.15f, 8, 5, 0f, 0.2f, light = { 0.6f + 0.2f * it }) { _, v, _ -> sage.shade(0.78f + 0.2f * v) }
            repeat(40) {
                val a = any(0f, 6.28f); val q = any(0.03f, 0.13f)
                blade(cx + q * cos(a), cz + q * sin(a), a + any(-0.5f, 0.5f), any(0.16f, 0.32f), any(0.06f, 0.20f), 0.046f, sage, silver, 2)
            }
            repeat(20) { i ->
                val a = i * 2.399963f; val q = sqrt((i + 0.5f) / 20)
                val lean = 0.27f * q + any(0f, 0.04f)
                val high = any(0.44f, 0.60f) - 0.10f * q
                val bx = cx + 0.08f * q * cos(a); val bz = cz + 0.08f * q * sin(a)
                val tx = bx + lean * cos(a); val tz = bz + lean * sin(a)
                limb(f(bx, 0.12f, bz, 0.007f), f((bx * 0.6f + tx * 0.4f), high * 0.62f, (bz * 0.6f + tz * 0.4f), 0.006f), f(tx, high * 0.84f, tz, 0.006f), sides = 3, flutter = 0.6f) { _, _ -> silver }
                for (k in 0..2) {
                    val u = 0.80f + 0.095f * k
                    val y = high * (u - 0.02f)
                    val o = (u - 0.2f) / 0.6f
                    val w = 0.042f - 0.006f * k
                    val px = bx + (tx - bx) * o; val pz = bz + (tz - bz) * o
                    for (s in 0..1) {
                        val b = a + s * 1.57f + k * 0.6f
                        leaf(px, y - 0.025f, pz, cos(a) * lean * 0.8f, 0.6f, sin(a) * lean * 0.8f, cos(b), 0.1f, sin(b), cos(a) * 0.5f + cos(b) * 0.3f, 0.8f, sin(a) * 0.5f + sin(b) * 0.3f, 0.115f, w * 1.5f, violet.at(0.25f + 0.24f * k + any(-0.08f, 0.12f)), 1f, 0.8f + 0.05f * k, 0.9f, 0.5f, 0f)
                    }
                }
            }
        }
    }

    private fun PlantSculptor.grasses(v: Int) {
        val (deep, tip) = listOf(Tint(0x4f7a3d) to Tint(0xb9cf7a), Tint(0x5b7f4b) to Tint(0xd3cd8a), Tint(0x4b7a5c) to Tint(0xb4d2a4))[v]
        repeat(150) { i ->
            val q = sqrt((i + 0.5f) / 150); val a = i * 2.399963f
            blade(0.16f * q * cos(a), 0.16f * q * sin(a), a + any(-0.4f, 0.4f), any(0.75f, 1.12f) - 0.30f * q, 0.10f + 0.58f * q * any(0.8f, 1.2f), 0.034f, deep.mix(tip, any(0f, 0.25f)), tip, 5)
        }
        val plume = listOf(Ramp(0xc9a894, 0xe9cfbb, 0xfaeedd), Ramp(0xb99aa0, 0xdfc3c6, 0xf6e6e4), Ramp(0xc2b08a, 0xe3d6b4, 0xf8f2dc))[v]
        repeat(15) { i ->
            val a = i * 2.399963f; val q = sqrt((i + 0.5f) / 15)
            val lean = 0.34f * q; val high = any(1.12f, 1.42f) - 0.16f * q
            val x = lean * cos(a); val z = lean * sin(a)
            limb(f(0.05f * cos(a), 0.2f, 0.05f * sin(a), 0.010f), f(x * 0.45f, high * 0.55f, z * 0.45f, 0.008f), f(x, high * 0.86f, z, 0.006f), sides = 3, flutter = 0.8f) { t, _ -> deep.mix(tip, 0.4f + 0.5f * t) }
            for (k in 0..12) {
                val b = k * 2.4f + a; val y = high * (0.70f + 0.022f * k)
                val o = 0.70f + 0.026f * k
                leaf(x * o, y, z * o, cos(b) * 0.30f + x * 0.5f, 1f, sin(b) * 0.30f + z * 0.5f, cos(b), 0.2f, sin(b), cos(b) * 0.6f, 0.7f, sin(b) * 0.6f, 0.15f - 0.006f * k, 0.026f, plume.at(0.35f + 0.042f * k + any(-0.1f, 0.15f)), 1f, 0.92f, 1f, 0.45f, 0f)
            }
        }
    }

    /** An open flower looking (tx, 1, tz): a ring of petals round a button. */
    private fun PlantSculptor.daisy(x: Float, y: Float, z: Float, tx: Float, tz: Float, r: Float, petals: Int, wide: Float, tints: Ramp, middle: Tint, cup: Float) {
        for (i in 0 until petals) {
            val a = 2 * PI.toFloat() * i / petals
            val dx = cos(a); val dz = sin(a)
            leaf(x + dx * r * 0.16f, y + 0.004f, z + dz * r * 0.16f, dx, cup - dx * tx - dz * tz, dz, tx, 1f, tz, tx * 0.8f + dx * 0.2f, 1f, tz * 0.8f + dz * 0.2f, r * 0.9f, wide * r, tints.at(0.7f + any(-0.2f, 0.2f)), 1f, 0.97f, 0.9f, 0.6f, 0.08f)
        }
        body(x, y + 0.004f, z, r * 0.27f, r * 0.2f, r * 0.27f, 6, 3, 0f, 0.9f, from = -0.2f, light = { 1f }) { _, v, _ -> middle.shade(0.85f + 0.15f * v) }
    }

    private fun PlantSculptor.flowers() {
        patch(0f, 0.05f, 0f, 0.76f, 0.76f, 20, Tint(0x54453a), Tint(0x43372d), 0.8f)
        val low = Ramp(0x2f6a36, 0x4f913f, 0x7cb54e, 0xaad467)
        repeat(210) {
            val a = it * 2.399963f; val d = 0.68f * sqrt((it + 0.5f) / 210)
            val x = d * cos(a); val z = d * sin(a); val t = any(0f, 6.28f)
            leaf(x, any(0.04f, 0.13f), z, cos(t) * 0.8f, any(0.45f, 1.1f), sin(t) * 0.8f, -cos(t) * 0.4f, 1f, -sin(t) * 0.4f, x * 0.6f + cos(t) * 0.2f, 1f, z * 0.6f + sin(t) * 0.2f, any(0.13f, 0.19f), 0.07f, low.at(any(0.15f, 0.8f)), 1f, 0.62f + 0.2f * d, 0.7f)
        }
        val stem = Tint(0x5f9545)
        val turn = any(0f, 6.28f)
        val white = Ramp(0xdcdcd2, 0xf6f5ee, 0xffffff); val pink = Ramp(0xcf4f86, 0xee86ae, 0xfcbdd2); val blue = Ramp(0x3f58c2, 0x6a86ea, 0xa3b6fa)
        val red = Ramp(0xb7202c, 0xe5433b, 0xfb7a58); val gold = Ramp(0xe09a1c, 0xf9c63a, 0xffe582)
        repeat(34) {
            val a = turn + it * 2.399963f; val d = 0.62f * sqrt((it + 0.4f) / 34)
            val x = d * cos(a); val z = d * sin(a)
            val tx = x * 0.45f + any(-0.15f, 0.15f); val tz = z * 0.45f + any(-0.15f, 0.15f)
            // Drifts of one kind, as a gardener plants them.
            when ((((atan2(z, x) + turn) / 1.2566f).toInt() + (d * 3.4f).toInt()).mod(5)) {
                0 -> { val y = any(0.30f, 0.40f); limb(f(x, 0.05f, z, 0.008f), f(x + tx * 0.05f, y, z + tz * 0.05f, 0.006f), sides = 3, flutter = 0.7f) { _, _ -> stem }; daisy(x + tx * 0.05f, y, z + tz * 0.05f, tx, tz, 0.085f, 9, 0.42f, white, Tint(0xf6b92c), 0.1f) }
                1 -> { val y = any(0.36f, 0.48f); limb(f(x, 0.05f, z, 0.008f), f(x + tx * 0.05f, y, z + tz * 0.05f, 0.006f), sides = 3, flutter = 0.7f) { _, _ -> stem }; daisy(x + tx * 0.05f, y, z + tz * 0.05f, tx, tz, 0.095f, 7, 0.68f, pink, Tint(0xf7cf4e), 0.18f) }
                2 -> { val y = any(0.26f, 0.36f); limb(f(x, 0.05f, z, 0.007f), f(x, y, z, 0.006f), sides = 3, flutter = 0.7f) { _, _ -> stem }; daisy(x, y, z, tx, tz, 0.075f, 8, 0.48f, blue, Tint(0x3a3f86), 0.45f) }
                3 -> { val y = any(0.30f, 0.42f); limb(f(x, 0.05f, z, 0.010f), f(x, y, z, 0.008f), sides = 3, flutter = 0.7f) { _, _ -> stem }
                    // A tulip: six upright petals.
                    for (k in 0..5) { val b = k * 1.0472f; val o = if (k % 2 == 0) 0.032f else 0.024f; leaf(x + cos(b) * o * 0.5f, y - 0.01f, z + sin(b) * o * 0.5f, cos(b) * 0.28f, 1f, sin(b) * 0.28f, cos(b), 0f, sin(b), cos(b), 0.55f, sin(b), 0.125f, 0.075f, red.at(0.3f + 0.4f * (k % 2) + any(0f, 0.25f)), 1f, 0.92f, 0.8f, 0.5f, -0.2f) } }
                else -> { val y = any(0.22f, 0.32f); limb(f(x, 0.05f, z, 0.007f), f(x, y, z, 0.006f), sides = 3, flutter = 0.7f) { _, _ -> stem }; daisy(x, y, z, tx, tz, 0.07f, 8, 0.52f, gold, Tint(0xb8661a), 0.3f) }
            }
        }
    }

    private fun PlantSculptor.sunflowers() {
        val stem = Tint(0x5e8f3f); val green = Ramp(0x2f6b33, 0x4c8d3c, 0x7bb14c, 0xa9cf66)
        val gold = Ramp(0xd07c12, 0xf3ae1e, 0xffd23f, 0xffec91)
        for ((i, at) in listOf(f(0f, 0f, 1.78f), f(-0.24f, 0.10f, 1.42f), f(0.25f, 0.08f, 1.50f), f(-0.10f, -0.20f, 1.60f), f(0.14f, 0.24f, 1.12f)).withIndex()) {
            val (x, z, h) = at
            val lx = x * 1.25f + any(-0.04f, 0.04f); val lz = z * 1.25f + 0.05f
            limb(f(x, 0f, z, 0.026f), f((x + lx) / 2 - 0.02f, h * 0.5f, z, 0.022f), f(lx, h - 0.03f, lz - 0.05f, 0.018f), sides = 5, flutter = 0.3f) { t, _ -> stem.mix(Tint(0x86b257), t) }
            for (k in 0..5) {
                val a = k * 2.399963f + i; val u = 0.16f + 0.115f * k
                leaf(x + (lx - x) * u, h * u, z + (lz - z) * u, cos(a), 0.12f, sin(a), 0f, 1f, 0f, cos(a) * 0.4f, 1f, sin(a) * 0.4f, 0.30f - 0.02f * k, 0.20f - 0.012f * k, green.at(0.25f + 0.09f * k + any(0f, 0.12f)), 1f, 0.6f + 0.06f * k, 0.8f, 0.4f, 0.12f)
            }
            // The face looks forward and a little up; each to its own side.
            val yaw = any(-0.5f, 0.5f) + x * 0.8f; val pitch = any(0.25f, 0.5f)
            val ax = sin(yaw) * cos(pitch); val ay = sin(pitch); val az = cos(yaw) * cos(pitch)
            val sx = cos(yaw); val sz = -sin(yaw)
            val tx = -sin(yaw) * sin(pitch); val ty = cos(pitch); val tz = -cos(yaw) * sin(pitch)
            val r = any(0.155f, 0.19f) * if (i == 0) 1.12f else 1f
            for (ring in 0..1) for (k in 0 until 15) {
                val a = 2 * PI.toFloat() * (k + ring * 0.5f) / 15
                val ox = sx * cos(a) + tx * sin(a); val oy = ty * sin(a); val oz = sz * cos(a) + tz * sin(a)
                val back = 0.10f - ring * 0.16f
                leaf(lx + ox * r * 0.42f - ax * ring * 0.012f, h + oy * r * 0.42f - ay * ring * 0.012f, lz + oz * r * 0.42f - az * ring * 0.012f, ox + ax * back, oy + ay * back, oz + az * back, ax, ay, az,
                    ax + ox * 0.25f, ay + oy * 0.25f + 0.3f, az + oz * 0.25f, r * 0.86f, r * 0.30f, gold.at(0.72f - ring * 0.35f + any(-0.12f, 0.18f)), 1f, 0.98f, 0.9f, 0.45f, 0.1f)
            }
            // The seeds: a low dome of rings, darker in the middle.
            val rings = 4; val first = vertices
            for (j in 0..rings) for (k in 0 until 12) {
                val a = 2 * PI.toFloat() * k / 12; val q = r * 0.52f * j / rings
                val ox = sx * cos(a) + tx * sin(a); val oy = ty * sin(a); val oz = sz * cos(a) + tz * sin(a)
                val up = 0.035f * (1 - (j.toFloat() / rings).pow(2)) + 0.012f
                vertex(lx + ox * q + ax * up, h + oy * q + ay * up, lz + oz * q + az * up, ax + ox * 0.6f * j / rings, ay + oy * 0.6f * j / rings, az + oz * 0.6f * j / rings, if (j < 2) Tint(0x3a2415) else if (j == 2) Tint(0x6a4120) else Tint(0x4b2d18), 1f, 0.9f, 0.9f)
            }
            for (j in 0 until rings) for (k in 0 until 12) { val a = first + j * 12 + k; val b = first + j * 12 + (k + 1) % 12; triangle(a, a + 12, b + 12); triangle(a, b + 12, b) }
        }
    }

    private fun PlantSculptor.hedge(v: Int) {
        val hx = 0.95f; val hy = 0.55f; val hz = 0.31f; val round = 0.16f
        val tints = GREENS[(v + 2) % 3]
        // The dark inside, a plain box with room for the leaves.
        plank(-hx + 0.09f, hy, 0f, hx - 0.09f, hy, 0f, 2 * hz - 0.10f, 2 * hy - 0.08f, Tint(0x305a37), 0.5f)
        val faces = listOf(f(0f, 1f, 0f, hx, hz), f(0f, 0f, 1f, hx, hy), f(0f, 0f, -1f, hx, hy), f(1f, 0f, 0f, hz, hy), f(-1f, 0f, 0f, hz, hy))
        for ((q, face) in faces.withIndex()) {
            val total = (4 * face[3] * face[4] / 0.0076f).toInt()
            for (i in 0 until total) {
                // A low-discrepancy grid: even cover without rows.
                val a = (((i * 0.7548777f + q * 0.31f) % 1f) * 2 - 1) * face[3]; val b = (((i * 0.5698403f + q * 0.17f) % 1f) * 2 - 1) * face[4]
                val x = if (face[0] != 0f) face[0] * hx else a
                val y = if (face[1] != 0f) hy else b
                val z = if (face[2] != 0f) face[2] * hz else if (face[1] != 0f) b else a
                // Pulled onto a box with round edges, whose normal it takes.
                val ix = x.coerceIn(-hx + round, hx - round); val iy = y.coerceIn(-hy, hy - round); val iz = z.coerceIn(-hz + round, hz - round)
                val dx = x - ix; val dy = y - iy; val dz = z - iz
                val dl = 1 / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
                val nx = dx * dl; val ny = dy * dl; val nz = dz * dl
                val out = round * any(0.88f, 1.08f)
                val high = (iy + ny * out + hy) / (2 * hy)
                shingle(PlantSculptor.Spot(ix + nx * out, (iy + ny * out + hy).coerceAtLeast(0.03f), iz + nz * out, nx, ny, nz, nx, ny + 0.2f, nz, 0.34f + 0.36f * high + 0.28f * ny.coerceAtLeast(0f), high), 0.120f, 0.090f, tints, hang = 0.45f, loose = 0.7f)
            }
        }
    }

    private fun PlantSculptor.tuft(x: Float, z: Float, n: Int, high: Float) = repeat(n) {
        val a = any(0f, 6.28f)
        blade(x + 0.02f * cos(a), z + 0.02f * sin(a), a, high * any(0.7f, 1.1f), high * any(0.3f, 0.7f), 0.022f, Tint(0x4a7f3a), Tint(0x9cc862), 3)
    }

    private fun PlantSculptor.mushrooms() {
        val cream = Tint(0xf3e8d3); val shade = Tint(0xcdb798)
        val caps = Ramp(0x9c1f1c, 0xd23a2a, 0xef6040)
        for (at in listOf(f(0f, 0f, 1f), f(-0.24f, 0.08f, 0.66f), f(0.20f, 0.14f, 0.72f), f(0.06f, -0.22f, 0.5f), f(-0.12f, 0.25f, 0.4f))) {
            val (x, z, k) = at
            val h = 0.28f * k; val r = 0.175f * k
            turned(x, z, 9, 0.062f * k, 0f, 0.048f * k, h * 0.3f, 0.038f * k, h * 0.9f, 0.05f * k, h * 1.05f, light = { 0.72f }) { y -> cream.mix(shade, 0.7f - 0.7f * y / h) }
            // A ruff under the cap, then gills, then the cap itself.
            turned(x, z, 9, 0.085f * k, h * 0.68f, 0.04f * k, h * 0.80f, light = { 0.85f }) { cream }
            turned(x, z, 14, 0.04f * k, h * 1.0f, r * 0.97f, h * 0.98f, light = { 0.5f }) { shade }
            turned(x, z, 14, r * 0.97f, h * 0.97f, r, h * 1.04f, r * 0.93f, h * 1.04f + r * 0.28f, r * 0.72f, h * 1.04f + r * 0.53f, r * 0.40f, h * 1.04f + r * 0.70f, 0.001f, h * 1.04f + r * 0.76f) { y -> caps.at(((y - h) / (r * 0.8f)).coerceIn(0f, 1f)) }
            for (i in 0 until 9) {
                val a = i * 2.399963f + x * 9; val e = 0.96f * (i + 0.6f) / 9
                val q = r * e * 0.93f; val y = h * 1.04f + r * 0.76f * (1 - e * e * 0.86f)
                body(x + q * cos(a), y, z + q * sin(a), r * 0.12f, r * 0.055f, r * 0.12f, 6, 3, 0f, light = { 1f }) { _, _, _ -> Tint(0xfffaf0) }
            }
        }
        tuft(-0.05f, 0.12f, 8, 0.13f); tuft(0.14f, -0.06f, 7, 0.11f); tuft(-0.22f, -0.10f, 6, 0.10f)
    }

    private fun PlantSculptor.rock() {
        val moss = Ramp(0x3f6b30, 0x669040, 0x94b854)
        fun boulder(x: Float, z: Float, r: Float, ry: Float, rz: Float) {
            val t = any(0f, 6.28f)
            body(x, ry * 0.62f, z, r, ry, rz, 18, 12, 0.12f, from = -0.72f, light = { 0.62f + 0.36f * it.coerceAtLeast(-0.4f) }) { ux, v, uz ->
                val grain = 0.5f + 0.25f * sin(7f * ux + t) * cos(6f * uz - t) + 0.25f * sin(11f * v + 5f * ux)
                val green = ((v - 0.42f + 0.32f * (grain - 0.5f)) * 5f).coerceIn(0f, 1f)
                STONE.at(0.25f + 0.55f * grain).mix(moss.at(grain), green)
            }
        }
        boulder(-0.08f, 0f, 0.56f, 0.50f, 0.46f)
        boulder(0.42f, 0.24f, 0.30f, 0.26f, 0.27f)
        boulder(0.30f, -0.34f, 0.19f, 0.15f, 0.18f)
        for (i in 0 until 9) { val a = i * 0.7f + any(0f, 0.3f); tuft(-0.04f + 0.60f * cos(a), 0.52f * sin(a), 6, any(0.12f, 0.22f)) }
        // Moss has a pile of its own.
        repeat(110) {
            val a = it * 2.399963f; val d = 0.36f * sqrt((it + 0.5f) / 110)
            val x = -0.08f + d * cos(a); val z = d * 0.82f * sin(a); val t = any(0f, 6.28f)
            leaf(x, 0.31f + 0.50f * sqrt(1 - (d / 0.60f).pow(2)), z, cos(t), 0.5f, sin(t), 0f, 1f, 0f, x * 0.8f, 1f, z * 0.8f, 0.085f, 0.055f, moss.at(any(0.2f, 1f)), 1f, 0.95f, 0f)
        }
    }

    private fun PlantSculptor.bench() {
        val wood = listOf(Tint(0xb0906c), Tint(0xbd9d78), Tint(0xa28260)); val iron = Tint(0x3b4247)
        for (i in 0..3) plank(-0.78f, 0.45f + 0.006f * (i % 2), 0.20f - 0.115f * i, 0.78f, 0.45f + 0.006f * (i % 2), 0.20f - 0.115f * i, 0.10f, 0.036f, wood[i % 3])
        for (i in 0..2) plank(-0.78f, 0.60f + 0.125f * i, -0.235f - 0.035f * i, 0.78f, 0.60f + 0.125f * i, -0.235f - 0.035f * i, 0.034f, 0.105f, wood[(i + 1) % 3], tilt = 0f)
        for (s in -1..1 step 2) {
            val x = 0.66f * s
            limb(f(x, 0f, 0.26f, 0.022f), f(x, 0.12f, 0.20f, 0.018f), f(x, 0.40f, 0.21f, 0.018f), f(x, 0.425f, 0.10f, 0.018f), f(x, 0.42f, -0.18f, 0.018f), sides = 6, light = { 0.7f }) { _, _ -> iron }
            limb(f(x, 0f, -0.30f, 0.022f), f(x, 0.14f, -0.22f, 0.018f), f(x, 0.44f, -0.18f, 0.018f), f(x, 0.93f, -0.335f, 0.016f), sides = 6, light = { 0.7f }) { _, _ -> iron }
            // The arm ends in a curl.
            limb(f(x, 0.66f, -0.25f, 0.016f), f(x, 0.70f, -0.06f, 0.018f), f(x, 0.69f, 0.16f, 0.018f), f(x, 0.63f, 0.23f, 0.017f), f(x, 0.57f, 0.19f, 0.015f), f(x, 0.60f, 0.13f, 0.012f), sides = 6, light = { 0.85f }) { _, _ -> iron }
            limb(f(x, 0.44f, 0.20f, 0.014f), f(x, 0.69f, 0.15f, 0.014f), sides = 6, light = { 0.75f }) { _, _ -> iron }
        }
    }

    private fun PlantSculptor.birdbath(v: Int) {
        fun stone(y: Float) = STONE.at(0.35f + 0.55f * y + 0.12f * sin(y * 40f))
        turned(0f, 0f, 18, 0.24f, 0f, 0.245f, 0.05f, 0.20f, 0.085f, 0.115f, 0.12f, 0.085f, 0.24f, 0.075f, 0.40f, 0.095f, 0.52f, 0.13f, 0.57f, 0.12f, 0.60f, 0.26f, 0.66f, 0.38f, 0.735f, 0.415f, 0.785f, 0.405f, 0.805f, 0.375f, 0.795f, 0.30f, 0.735f,
            light = { y -> if (y in 0.09f..0.7f) 0.72f else 0.95f }, paint = ::stone)
        // Water, a shade lighter in the middle.
        val mid = vertex(0f, 0.768f, 0f, 0f, 1f, 0f, Tint(0xa9dcea), 1f, 1f, 0f)
        for (i in 0 until 18) { val a = 2 * PI.toFloat() * i / 18; vertex(0.350f * cos(a), 0.768f, 0.350f * sin(a), 0f, 1f, 0f, Tint(0x58a4c0), 1f, 1f, 0f) }
        for (i in 0 until 18) triangle(mid, mid + 1 + (i + 1) % 18, mid + 1 + i)
        // Who drinks here: a robin, a tit or a sparrow.
        val (back, chest, cap) = listOf(Triple(Tint(0x7a644b), Tint(0xe0672c), Tint(0x7a644b)), Triple(Tint(0x5f8fb8), Tint(0xf5cf4a), Tint(0x3f6fa6)), Triple(Tint(0x8c6a48), Tint(0xe9dcc6), Tint(0x6e4a30)))[v]
        val a = 0.7f; val bx = 0.39f * cos(a); val bz = 0.39f * sin(a); val y = 0.875f
        val ix = -cos(a); val iz = -sin(a)
        body(bx, y, bz, 0.062f, 0.058f, 0.062f, 9, 6, 0f) { ux, w, uz -> if (ux * ix + uz * iz > 0.15f && w < 0.65f) chest else back }
        body(bx + ix * 0.045f, y + 0.066f, bz + iz * 0.045f, 0.043f, 0.042f, 0.043f, 8, 6, 0f) { ux, w, uz -> if (w > 0.1f) cap else if (ux * ix + uz * iz > 0f) chest else back }
        leaf(bx + ix * 0.083f, y + 0.066f, bz + iz * 0.083f, ix, -0.1f, iz, 0f, 1f, 0f, ix, 0.7f, iz, 0.03f, 0.02f, Tint(0x4a3a24), 1f, 1f)
        leaf(bx - ix * 0.045f, y + 0.005f, bz - iz * 0.045f, -ix, 0.35f, -iz, 0f, 1f, 0f, -ix * 0.4f, 1f, -iz * 0.4f, 0.11f, 0.045f, back.shade(0.82f), 1f, 1f)
        for (s in -1..1 step 2) {
            body(bx + ix * 0.076f - iz * 0.022f * s, y + 0.078f, bz + iz * 0.076f + ix * 0.022f * s, 0.007f, 0.008f, 0.007f, 5, 4, 0f, light = { 1f }) { _, _, _ -> Tint(0x15110d) }
            leaf(bx + ix * 0.02f - iz * 0.058f * s, y + 0.02f, bz + iz * 0.02f + ix * 0.058f * s, -ix, -0.12f, -iz, -iz * s, 0.3f, ix * s, -iz * s, 0.5f, ix * s, 0.095f, 0.05f, back.shade(0.88f), 1f, 1f)
        }
    }
}
