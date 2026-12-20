package com.buildplan.preview.presentation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

private fun ridge(offset: Double, shift: Double) = FloatArray(1024) { i ->
    val a = 2 * PI * i / 1024 + shift
    (offset + 0.046 * sin(7 * a) + 0.033 * cos(13 * a) + 0.015 * sin(33 * a) +
        0.092 * kotlin.math.abs(cos(4*a)).let { val v = it*it; v*v*v*v*v*v } +
        0.006 * cos(81 * a) + 0.003 * sin(172 * a)).toFloat()
}
private val farRidge = ridge(0.081, 0.0)
private val nearRidge = ridge(-0.027, 1.24)

/**
 * A clear afternoon sky computed in code — no HDRI file, nothing downloaded, nothing shipped but these numbers.
 * The CINEMATIC look lights the house with it and shows it behind the house.
 *
 * The sky is a function of direction (world space, y up, radiance in relative linear units: the look's IBL
 * intensity turns it into light):
 * - above the horizon, a gradient from a deep [zenith] blue to a pale [horizon] haze, steepest near the horizon;
 * - below it, the haze running into a muted [ground] (the plot seen far off, and the light it bounces), at
 *   [groundFalloff];
 * - round the sun, a broad warm [glow] and a tighter [halo], both fading out below the horizon.
 *
 * The sun's own disc is not in it: Filament draws the disc in the skybox at the light's true direction
 * (`Skybox.showSun`), and the directional light gives the sun's own highlight. So a wandering sun ("Żywy dom")
 * keeps its disc; only the broad glow stays where the look put it.
 *
 * Out of the function come three things, all pure arithmetic (unit-tested on the JVM):
 * - [harmonics]: the nine RGB spherical-harmonic coefficients of the sky's irradiance, in the polynomial form
 *   Filament's shader evaluates (`IndirectLight.Builder.irradiance(3, ...)`), already convolved with the cosine
 *   lobe and divided by π;
 * - [cubemap]: the reflection cubemap and its mip chain, each level prefiltered for a rougher surface (an
 *   analytic stand-in for GGX prefiltering: the glow lobes widen as von Mises–Fisher lobes, the rest blends into
 *   the irradiance), in the face order and texel orientation of Filament's own `cmgen`;
 * - the skybox: a backdrop sky's level 0 (the same sky with a paler, slower ground haze, so the plot's sheet
 *   stands in an open, airy distance) brighter by a display gain, so the background reads as a bright sky without
 *   the fill light growing with it.
 */
class ProceduralSky(
    /** The sun's direction of travel (towards the ground), as a look states it; need not be normalised. */
    sunDirection: FloatArray,
    val zenith: FloatArray,
    val horizon: FloatArray,
    val ground: FloatArray,
    val glow: FloatArray,
    val halo: FloatArray,
    /** How fast the haze turns into the ground below the horizon (per unit of −y): quick for the light, slow for a backdrop. */
    val groundFalloff: Float = GROUND_FALLOFF,
) {
    /** Unit vector from the ground towards the sun. */
    val toSun: FloatArray = normalised(floatArrayOf(-sunDirection[0], -sunDirection[1], -sunDirection[2]))

    init {
        for (c in listOf(zenith, horizon, ground, glow, halo)) {
            require(c.size == 3 && c.all { it.isFinite() && it >= 0f }) { "sky colours are three finite, non-negative values" }
        }
        require(toSun[1] > 0f) { "the sun is above the horizon" }
        require(groundFalloff > 0f && groundFalloff.isFinite()) { "a positive ground falloff" }
    }

    /**
     * The sky's radiance towards the unit direction (x, y, z), into [out] (rgb). [roughness] is the GGX alpha of
     * the surface the light is gathered for: 0 is the sky itself; above it the sun's lobes widen and the whole
     * blends into the irradiance ([sh], when given), reaching it at 1.
     */
    fun radiance(x: Float, y: Float, z: Float, out: FloatArray, roughness: Float = 0f, sh: FloatArray? = null) {
        // the gradient: a power curve towards the horizon above it, a fall into the ground below (no allocation: this
        // runs for every texel of the sky)
        val from: FloatArray
        val to: FloatArray
        val k: Float
        if (y >= 0f) {
            val t = 1f - y
            val t2 = t * t
            from = zenith; to = horizon; k = t2 * t2
        } else {
            from = horizon; to = ground; k = 1f - exp(y * groundFalloff)
        }
        // the glow and the halo round the sun, von Mises–Fisher lobes in the cosine of the angle to it
        val c = (x * toSun[0] + y * toSun[1] + z * toSun[2]).coerceIn(-1f, 1f)
        val fade = smoothstep(GLOW_FADE_BELOW, GLOW_FADE_ABOVE, y)
        val a = roughness.coerceIn(0f, 1f)
        val kGlow = widened(GLOW_SHARPNESS, a)
        val kHalo = widened(HALO_SHARPNESS, a)
        // a widened lobe keeps its energy: its peak falls as its sharpness does
        val lobeGlow = kGlow / GLOW_SHARPNESS * exp(kGlow * (c - 1f)) * fade
        val lobeHalo = kHalo / HALO_SHARPNESS * exp(kHalo * (c - 1f)) * fade
        for (i in 0 until 3) out[i] = from[i] + (to[i] - from[i]) * k + glow[i] * lobeGlow + halo[i] * lobeHalo
        if (sh != null && a > 0f) {
            val e = evaluate(sh, x, y, z)
            for (i in 0 until 3) out[i] = out[i] * (1f - a) + e[i] * a
        }
    }

    /**
     * The nine RGB coefficients (27 floats, coefficient-major: c0.r, c0.g, c0.b, c1.r, ...) of the sky's
     * irradiance divided by π, in the basis Filament's shader evaluates:
     * `1, y, z, x, yx, yz, 3z²−1, zx, x²−y²`. Projected on a deterministic latitude–longitude grid, so the same
     * sky always gives the same bytes.
     */
    fun harmonics(): FloatArray {
        val acc = DoubleArray(27)
        val out = FloatArray(3)
        val dTheta = PI / SH_THETA
        val dPhi = 2.0 * PI / SH_PHI
        val basis = DoubleArray(9)
        for (i in 0 until SH_THETA) {
            val theta = (i + 0.5) * dTheta
            val st = sin(theta)
            val y = cos(theta)
            val dOmega = st * dTheta * dPhi
            for (j in 0 until SH_PHI) {
                val phi = (j + 0.5) * dPhi
                val x = st * cos(phi)
                val z = st * sin(phi)
                radiance(x.toFloat(), y.toFloat(), z.toFloat(), out)
                polynomial(x, y, z, basis)
                for (k in 0 until 9) {
                    val w = basis[k] * dOmega
                    acc[k * 3] += out[0] * w
                    acc[k * 3 + 1] += out[1] * w
                    acc[k * 3 + 2] += out[2] * w
                }
            }
        }
        return FloatArray(27) { (acc[it] * BAND_SCALE[it / 3]).toFloat() }
    }

    /**
     * The cubemap: [levels] mip levels from [size] down, each a FloatArray of 6 faces × side² texels × RGBA, faces
     * in Filament's order (+x, −x, +y, −y, +z, −z), rows top first. Level i is prefiltered for the roughness
     * Filament samples it at (`lod = (levels − 1) · r(2 − r)`, r perceptual). Multiplied by [gain] (1 for the
     * reflections; the skybox takes its display gain and one level).
     */
    fun cubemap(size: Int, levels: Int, gain: Float = 1f, sh: FloatArray = harmonics(), landscape: Boolean = false, clouds: Boolean = false): List<FloatArray> {
        require(size > 0 && size and (size - 1) == 0) { "a power-of-two face" }
        require(levels in 1..(Integer.numberOfTrailingZeros(size) + 1)) { "at most a full mip chain" }
        val rgb = FloatArray(3)
        val dir = FloatArray(3)
        return List(levels) { level ->
            val side = size shr level
            val alpha = levelRoughness(level, levels)
            val data = FloatArray(6 * side * side * 4)
            var o = 0
            for (face in 0 until 6) for (y in 0 until side) for (x in 0 until side) {
                faceDirection(face, x, y, side, dir)
                radiance(dir[0], dir[1], dir[2], rgb, alpha, sh)
                if (landscape && dir[1] in -0.34f..0.32f) {
                    // Periodic world-space silhouettes, independent of cube face and camera pitch.
                    // Keep the original irradiance for the house and fade to the ground below.
                    val bearing = kotlin.math.atan2(dir[2], dir[0])
                    val index = (bearing / (2 * PI) + 1) * 1024
                    val i = index.toInt() and 1023
                    val j = (i + 1) and 1023
                    val fraction = (index - index.toInt()).toFloat()
                    val h = dir[1]
                    val farEdge = farRidge[i] + fraction * (farRidge[j] - farRidge[i])
                    val nearEdge = nearRidge[i] + fraction * (nearRidge[j] - nearRidge[i])
                    val distant = smoothstep(-1.35f, 1.35f, (farEdge - h) * side)
                    val near = smoothstep(-0.88f, 0.88f, (nearEdge - h) * side)
                    val haze = ((h + 0.34f) * 4.1f).coerceIn(0f,1f)
                    val snow = ((h - 0.093f) * 22).coerceIn(0f,1f)
                    for (c in 0..2) {
                        val far = horizon[c] * (0.49f + c * 0.083f + snow * 0.32f)
                        val close = horizon[c] * (0.20f + c * 0.082f)
                        rgb[c] += (far - rgb[c]) * distant * haze
                        rgb[c] += (close - rgb[c]) * near * haze
                    }
                }
                if (clouds) CloudSea.add(dir[0], dir[1], dir[2], horizon, rgb)
                data[o] = rgb[0] * gain
                data[o + 1] = rgb[1] * gain
                data[o + 2] = rgb[2] * gain
                data[o + 3] = 1f
                o += 4
            }
            data
        }
    }

    /** Brute force: the irradiance divided by π that a surface facing the unit normal n receives from this sky (tests). */
    fun irradianceOverPi(nx: Float, ny: Float, nz: Float, steps: Int = 192): FloatArray {
        val sum = DoubleArray(3)
        val out = FloatArray(3)
        val dTheta = PI / steps
        val dPhi = 2.0 * PI / (steps * 2)
        for (i in 0 until steps) {
            val theta = (i + 0.5) * dTheta
            val st = sin(theta)
            val y = cos(theta)
            for (j in 0 until steps * 2) {
                val phi = (j + 0.5) * dPhi
                val x = st * cos(phi)
                val z = st * sin(phi)
                val cosine = x * nx + y * ny + z * nz
                if (cosine <= 0.0) continue
                radiance(x.toFloat(), y.toFloat(), z.toFloat(), out)
                val w = cosine * st * dTheta * dPhi / PI
                for (c in 0 until 3) sum[c] += out[c] * w
            }
        }
        return FloatArray(3) { sum[it].toFloat() }
    }

    companion object {
        /** The light's ground falloff: the haze is gone about 15° below the horizon. */
        const val GROUND_FALLOFF = 10f

        /** The broad glow: about 20° across. The halo: about 5°. */
        const val GLOW_SHARPNESS = 8f
        const val HALO_SHARPNESS = 120f

        /** The sun's lobes fade out between these heights of the direction (y), so the ground does not glow. */
        const val GLOW_FADE_BELOW = -0.06f
        const val GLOW_FADE_ABOVE = 0.06f

        /** The harmonics' projection grid: fine enough that a coefficient is stable to well under a percent. */
        const val SH_THETA = 96
        const val SH_PHI = 192

        /** Lambert's convolution per band divided by π (1, 2/3, 1/4) times the basis constant squared, per coefficient. */
        private val BAND_SCALE: DoubleArray = run {
            val k0 = 1.0 / (2.0 * sqrt(PI))
            val k1 = sqrt(3.0) / (2.0 * sqrt(PI))
            val k2a = sqrt(15.0) / (2.0 * sqrt(PI))
            val k20 = sqrt(5.0) / (4.0 * sqrt(PI))
            val k22 = sqrt(15.0) / (4.0 * sqrt(PI))
            val a0 = 1.0
            val a1 = 2.0 / 3.0
            val a2 = 1.0 / 4.0
            doubleArrayOf(
                a0 * k0 * k0,
                a1 * k1 * k1, a1 * k1 * k1, a1 * k1 * k1,
                a2 * k2a * k2a, a2 * k2a * k2a, a2 * k20 * k20, a2 * k2a * k2a, a2 * k22 * k22,
            )
        }

        /** The shader's basis at (x, y, z): `1, y, z, x, yx, yz, 3z²−1, zx, x²−y²`. */
        fun polynomial(x: Double, y: Double, z: Double, out: DoubleArray) {
            out[0] = 1.0
            out[1] = y
            out[2] = z
            out[3] = x
            out[4] = y * x
            out[5] = y * z
            out[6] = 3.0 * z * z - 1.0
            out[7] = z * x
            out[8] = x * x - y * y
        }

        /** What Filament's shader computes from [sh] for the unit normal (x, y, z): max(0, Σ cᵢ · basisᵢ). */
        fun evaluate(sh: FloatArray, x: Float, y: Float, z: Float): FloatArray {
            val b = DoubleArray(9)
            polynomial(x.toDouble(), y.toDouble(), z.toDouble(), b)
            return FloatArray(3) { c -> (0 until 9).sumOf { k -> sh[k * 3 + c] * b[k] }.toFloat().coerceAtLeast(0f) }
        }

        /** The GGX alpha a mip level is prefiltered for: Filament samples level (levels − 1) · r(2 − r). */
        fun levelRoughness(level: Int, levels: Int): Float {
            if (levels <= 1) return 0f
            val t = level.toFloat() / (levels - 1)
            val perceptual = 1f - sqrt(1f - t)
            return perceptual * perceptual
        }

        /**
         * The sharpness of a lobe of sharpness [kappa] gathered through a GGX lobe of alpha [alpha], approximated as
         * the convolution of two von Mises–Fisher lobes (sharpness ≈ 2/α² for the GGX one). Its peak scales by the
         * ratio of the two sharpnesses, so the lobe's energy is kept.
         */
        fun widened(kappa: Float, alpha: Float): Float {
            if (alpha <= 1e-4f) return kappa
            val kg = 2f / (alpha * alpha)
            return kappa * kg / (kappa + kg)
        }

        /**
         * The unit direction through the centre of texel (x, y) of [face] (+x, −x, +y, −y, +z, −z) of a cube of
         * [side] texels, rows top first — the orientation Filament's `cmgen` writes and the engine samples.
         */
        fun faceDirection(face: Int, x: Int, y: Int, side: Int, out: FloatArray) {
            val cx = 2f * (x + 0.5f) / side - 1f
            val cy = 1f - 2f * (y + 0.5f) / side
            when (face) {
                0 -> { out[0] = 1f; out[1] = cy; out[2] = -cx }
                1 -> { out[0] = -1f; out[1] = cy; out[2] = cx }
                2 -> { out[0] = cx; out[1] = 1f; out[2] = -cy }
                3 -> { out[0] = cx; out[1] = -1f; out[2] = cy }
                4 -> { out[0] = cx; out[1] = cy; out[2] = 1f }
                else -> { out[0] = -cx; out[1] = cy; out[2] = -1f }
            }
            val n = sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2])
            out[0] /= n; out[1] /= n; out[2] /= n
        }

        private fun smoothstep(e0: Float, e1: Float, v: Float): Float {
            val t = ((v - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        fun normalised(v: FloatArray): FloatArray {
            val n = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            require(n > 0f && n.isFinite()) { "a direction" }
            return floatArrayOf(v[0] / n, v[1] / n, v[2] / n)
        }
    }
}

/** IEEE 754 half precision, for the sky's float16 textures (round to nearest even; no Android API, so it is testable). */
object HalfFloat {
    fun of(value: Float): Short {
        val bits = java.lang.Float.floatToRawIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        val exponent = (bits ushr 23) and 0xff
        var mantissa = bits and 0x7fffff
        if (exponent == 0xff) return (sign or 0x7c00 or (if (mantissa != 0) 0x200 else 0)).toShort()
        val e = exponent - 127 + 15
        if (e >= 0x1f) return (sign or 0x7c00).toShort()
        if (e <= 0) {
            if (e < -10) return sign.toShort()
            mantissa = mantissa or 0x800000
            val shift = 14 - e
            var half = mantissa ushr shift
            val rest = mantissa and ((1 shl shift) - 1)
            val halfway = 1 shl (shift - 1)
            if (rest > halfway || (rest == halfway && (half and 1) != 0)) half += 1
            return (sign or half).toShort()
        }
        var half = (e shl 10) or (mantissa ushr 13)
        val rest = mantissa and 0x1fff
        // a carry out of the mantissa rounds into the exponent, up to infinity: still the nearest half
        if (rest > 0x1000 || (rest == 0x1000 && (half and 1) != 0)) half += 1
        return (sign or half).toShort()
    }

    fun toFloat(h: Short): Float {
        val v = h.toInt() and 0xffff
        val sign = if (v and 0x8000 != 0) -1f else 1f
        val e = (v ushr 10) and 0x1f
        val m = v and 0x3ff
        return when (e) {
            0 -> sign * m * 5.9604645e-8f
            0x1f -> if (m == 0) sign * Float.POSITIVE_INFINITY else Float.NaN
            else -> sign * (1f + m / 1024f) * java.lang.Math.scalb(1f, e - 15)
        }
    }
}
