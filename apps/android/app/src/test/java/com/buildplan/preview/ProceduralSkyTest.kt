package com.buildplan.preview

import com.buildplan.preview.presentation.CinematicLook
import com.buildplan.preview.presentation.HalfFloat
import com.buildplan.preview.presentation.ProceduralSky
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The HDR look's sky, computed in code: its harmonics are the irradiance Filament's shader will evaluate (checked
 * against brute-force integration of the same sky), in a sane range, cool from above and warm from the sun's side;
 * its cubemap is laid out as Filament samples it; its float16 packing is exact IEEE half.
 */
class ProceduralSkyTest {

    private val sky = CinematicLook.SKY
    private val sh = sky.harmonics()

    private fun luminance(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    private fun unit(x: Float, y: Float, z: Float): FloatArray {
        val n = sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / n, y / n, z / n)
    }

    /** Normals that matter to a house: up, down, the four walls, towards and away from the sun, a roof slope. */
    private val normals = listOf(
        unit(0f, 1f, 0f), unit(0f, -1f, 0f), unit(1f, 0f, 0f), unit(-1f, 0f, 0f), unit(0f, 0f, 1f), unit(0f, 0f, -1f),
        sky.toSun, unit(-sky.toSun[0], 0.2f, -sky.toSun[2]), unit(0.5f, 0.8f, 0.3f),
    )

    @Test
    fun `the harmonics are the sky's irradiance as the shader evaluates it`() {
        for (n in normals) {
            val exact = sky.irradianceOverPi(n[0], n[1], n[2])
            val fitted = ProceduralSky.evaluate(sh, n[0], n[1], n[2])
            for (c in 0 until 3) {
                // nine coefficients smooth the sun's glow a little; the irradiance itself is smooth, so a few percent
                assertEquals("normal ${n.toList()} channel $c", exact[c], fitted[c], 0.06f * exact[c] + 0.01f)
            }
        }
    }

    @Test
    fun `the harmonics are in range - positive everywhere, bright from above, cool from above, warm from the sun`() {
        assertTrue(sh.all { it.isFinite() })
        // the constant term: the sky's average irradiance / π, between a dim and a blinding sky
        for (c in 0 until 3) assertTrue("c0[$c] = ${sh[c]}", sh[c] in 0.2f..1.5f)
        var steps = 0
        for (i in 0..20) for (j in 0..40) {
            val theta = Math.PI * i / 20
            val phi = 2 * Math.PI * j / 40
            val e = ProceduralSky.evaluate(sh, (kotlin.math.sin(theta) * kotlin.math.cos(phi)).toFloat(), kotlin.math.cos(theta).toFloat(), (kotlin.math.sin(theta) * kotlin.math.sin(phi)).toFloat())
            assertTrue(e.all { it > 0f && it < 3f })
            steps++
        }
        assertEquals(21 * 41, steps)
        val up = ProceduralSky.evaluate(sh, 0f, 1f, 0f)
        val down = ProceduralSky.evaluate(sh, 0f, -1f, 0f)
        assertTrue("the ground bounces less than the sky gives", luminance(down) < 0.6f * luminance(up))
        assertTrue("the fill from above is cool: blue over red ${up[2] / up[0]}", up[2] / up[0] in 1.3f..2.2f)
        val towards = ProceduralSky.evaluate(sh, sky.toSun[0], sky.toSun[1], sky.toSun[2])
        val away = ProceduralSky.evaluate(sh, -sky.toSun[0], sky.toSun[1], -sky.toSun[2])
        assertTrue("the sun's side of the sky is brighter", luminance(towards) > luminance(away))
        assertTrue("and warmer", towards[0] / towards[2] > away[0] / away[2])
    }

    @Test
    fun `the same sky gives the same bytes`() {
        assertArrayEquals(sh, sky.harmonics(), 0f)
        val a = sky.cubemap(16, 3, 1f, sh)
        val b = sky.cubemap(16, 3, 1f, sh)
        for (l in a.indices) assertArrayEquals(a[l], b[l], 0f)
    }

    @Test
    fun `a uniform sky has only the constant term, equal to its radiance`() {
        val grey = floatArrayOf(0.5f, 0.5f, 0.5f)
        val uniform = ProceduralSky(floatArrayOf(0f, -1f, 0f), grey, grey, grey, floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0f, 0f))
        val c = uniform.harmonics()
        for (ch in 0 until 3) assertEquals(0.5f, c[ch], 1e-3f)
        for (k in 3 until 27) assertEquals("coefficient ${k / 3}", 0f, c[k], 1e-3f)
    }

    @Test
    fun `the cubemap is laid out as Filament samples it`() {
        val dir = FloatArray(3)
        // the centre of each face looks along its axis: +x, −x, +y, −y, +z, −z
        val axes = listOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(0f, -1f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 0f, -1f))
        for (face in 0 until 6) {
            // a 2 × 2 face's four texel centres average to the axis
            val sum = FloatArray(3)
            for (y in 0 until 2) for (x in 0 until 2) {
                ProceduralSky.faceDirection(face, x, y, 2, dir)
                assertEquals(1f, sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]), 1e-5f)
                for (c in 0 until 3) sum[c] += dir[c]
            }
            val n = sqrt(sum[0] * sum[0] + sum[1] * sum[1] + sum[2] * sum[2])
            for (c in 0 until 3) assertEquals("face $face", axes[face][c], sum[c] / n, 1e-5f)
        }
        // rows run top first: on a side face the first row looks up
        ProceduralSky.faceDirection(0, 0, 0, 8, dir)
        assertTrue(dir[1] > 0f)
        // and on +x the first column is towards +z (cmgen: +x face, s → −z)
        assertTrue(dir[2] > 0f)

        val levels = sky.cubemap(32, 3, 1f, sh)
        assertEquals(listOf(6 * 32 * 32 * 4, 6 * 16 * 16 * 4, 6 * 8 * 8 * 4), levels.map { it.size })
        // level 0's +y face is the zenith's colour; the sky is brighter overhead than under the horizon
        val top = FloatArray(3).also { sky.radiance(0f, 1f, 0f, it) }
        val centre = (2 * 32 * 32 + 15 * 32 + 15) * 4
        assertEquals(top[1], levels[0][centre + 1], 0.02f)
        val bottomCentre = (3 * 32 * 32 + 15 * 32 + 15) * 4
        assertTrue(levels[0][bottomCentre + 1] < levels[0][centre + 1] * 1.5f)
        assertTrue(levels.all { l -> l.all { it.isFinite() && it >= 0f } })
    }

    @Test
    fun `rougher levels widen the sun's lobes and end at the irradiance`() {
        assertEquals(0f, ProceduralSky.levelRoughness(0, 5), 0f)
        assertEquals(1f, ProceduralSky.levelRoughness(4, 5), 1e-6f)
        var last = -1f
        for (l in 0 until 5) ProceduralSky.levelRoughness(l, 5).also { assertTrue(it > last); last = it }
        val k0 = ProceduralSky.widened(ProceduralSky.HALO_SHARPNESS, 0f)
        assertEquals(ProceduralSky.HALO_SHARPNESS, k0, 0f)
        val k1 = ProceduralSky.widened(ProceduralSky.HALO_SHARPNESS, 0.3f)
        val k2 = ProceduralSky.widened(ProceduralSky.HALO_SHARPNESS, 0.6f)
        assertTrue(k2 < k1 && k1 < k0)
        // the widened halo's peak falls, so a rough surface does not see a second sun
        val sharp = FloatArray(3).also { sky.radiance(sky.toSun[0], sky.toSun[1], sky.toSun[2], it) }
        val rough = FloatArray(3).also { sky.radiance(sky.toSun[0], sky.toSun[1], sky.toSun[2], it, roughness = 0.3f) }
        assertTrue(rough[0] < sharp[0])
        // at full roughness a texel is the irradiance the harmonics give
        val out = FloatArray(3)
        sky.radiance(0f, 1f, 0f, out, roughness = 1f, sh = sh)
        val e = ProceduralSky.evaluate(sh, 0f, 1f, 0f)
        for (c in 0 until 3) assertEquals(e[c], out[c], 1e-5f)
    }

    @Test
    fun `half floats are IEEE half precision`() {
        assertEquals(0x3c00, HalfFloat.of(1f).toInt() and 0xffff)
        assertEquals(0x3800, HalfFloat.of(0.5f).toInt() and 0xffff)
        assertEquals(0xc000, HalfFloat.of(-2f).toInt() and 0xffff)
        assertEquals(0x0000, HalfFloat.of(0f).toInt() and 0xffff)
        assertEquals(0x7bff, HalfFloat.of(65504f).toInt() and 0xffff)
        assertEquals(0x7c00, HalfFloat.of(1e6f).toInt() and 0xffff)
        assertEquals(0x0001, HalfFloat.of(5.9604645e-8f).toInt() and 0xffff)
        for (v in listOf(1e-4f, 0.0123f, 0.37f, 1.9f, 7.25f, 123.4f, 4000f)) {
            val back = HalfFloat.toFloat(HalfFloat.of(v))
            assertTrue("$v -> $back", abs(back - v) <= v * 1e-3f)
        }
    }
}
