package com.buildplan.preview.presentation

/**
 * The light of the island's world as its materials take it: the direction to the sun, the sun's light on a white
 * surface facing it, and the sky's from above and from below. In the camera's own exposure, as an unlit material
 * writes it. Derived from the look every time the look or its sun changes; no light, probe or shadow map of the
 * engine is read by these surfaces. [air]: the colour of the air far off.
 */
internal class WorldLight(val toSun: FloatArray, val sun: FloatArray, val above: FloatArray, val below: FloatArray, val snow: Float, val air: FloatArray) {
    companion object {
        /** f/16, 1/125 s, ISO 100: what every look is photographed with (EV100 ≈ 15). */
        const val EXPOSURE = 1f / (1.2f * 16f * 16f * 125f)

        /** [direction]: where the sun's rays travel now (the look's own, or turned by the wandering sun). */
        fun of(look: PresentationLook, direction: FloatArray = look.sunDirection, snow: Float = 0f): WorldLight {
            val to = ProceduralSky.normalised(floatArrayOf(-direction[0], -direction[1], -direction[2]))
            val e = look.sunLux * EXPOSURE / Math.PI.toFloat()
            val a = look.ambientIntensity * EXPOSURE
            val direct = FloatArray(3) { look.sunColor[it] * e }
            // A look without a sky of its own: the calm fill the house has there, a constant and a tilt with height.
            val volume = look.volume ?: return look.harmonics().let { fill ->
                WorldLight(to, direct, FloatArray(3) { (fill[it] + fill[3 + it]) * a }, FloatArray(3) { (fill[it] - fill[3 + it]) * a }, snow, SkyShow.air(look))
            }
            val s = volume.sky
            val b = volume.backdrop
            // The light's sky, coloured by the one that is seen: shade under a blue sky is blue.
            fun both(x: FloatArray, y: FloatArray, c: Int) = 0.55f * x[c] + 0.45f * y[c]
            val above = FloatArray(3) { 0.55f * (both(s.zenith, b.zenith, it) + both(s.horizon, b.horizon, it)) * a * 1.15f }
            val below = FloatArray(3) { (0.35f * both(s.horizon, b.horizon, it) + 0.65f * both(s.ground, b.ground, it)) * a }
            return WorldLight(to, direct, above, below, snow, SkyShow.air(look))
        }
    }
}
