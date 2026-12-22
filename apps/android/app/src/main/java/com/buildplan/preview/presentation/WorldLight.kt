package com.buildplan.preview.presentation

/**
 * The light of the island's world as its materials take it: the direction to the sun, the sun's light on a white
 * surface facing it, and the sky's from above and from below. In the camera's own exposure, as an unlit material
 * writes it. Derived from the look every time the look or its sun changes; no light, probe or shadow map of the
 * engine is read by these surfaces.
 */
internal class WorldLight(val toSun: FloatArray, val sun: FloatArray, val above: FloatArray, val below: FloatArray, val snow: Float) {
    companion object {
        /** f/16, 1/125 s, ISO 100: what every look is photographed with (EV100 ≈ 15). */
        private const val EXPOSURE = 1f / (1.2f * 16f * 16f * 125f)

        /** [direction]: where the sun's rays travel now (the look's own, or turned by the wandering sun). */
        fun of(look: PresentationLook, direction: FloatArray = look.sunDirection, snow: Boolean = false): WorldLight {
            val to = ProceduralSky.normalised(floatArrayOf(-direction[0], -direction[1], -direction[2]))
            val e = look.sunLux * EXPOSURE / Math.PI.toFloat()
            val a = look.ambientIntensity * EXPOSURE
            val volume = look.volume
            fun sky(high: Float, mid: Float, low: Float, c: Int): Float {
                val s = volume?.sky ?: return look.background[c]
                val b = volume.backdrop
                // The light's sky, coloured by the one that is seen: shade under a blue sky is blue.
                fun both(x: FloatArray, y: FloatArray) = 0.55f * x[c] + 0.45f * y[c]
                return high * both(s.zenith, b.zenith) + mid * both(s.horizon, b.horizon) + low * both(s.ground, b.ground)
            }
            return WorldLight(to, FloatArray(3) { look.sunColor[it] * e }, FloatArray(3) { sky(0.55f, 0.55f, 0f, it) * a * 1.15f }, FloatArray(3) { sky(0f, 0.35f, 0.65f, it) * a }, if (snow) 1f else 0f)
        }
    }
}
