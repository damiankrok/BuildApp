package com.buildplan.preview.presentation

/** How the lying snow takes the light of a weather, for `snow.mat`. */
internal class SnowLook private constructor(
    /** The look's own hand on its colour. */
    val hue: FloatArray,
    /** How brightly its crystals mirror the light, 0..1: frost in the sun, a little of it under the moon, none under a cloud. */
    val glint: Float,
) {
    companion object {
        /** How deep the snow stands once the rain has soaked it ([soaked], 0..1): as `snow.mat` lowers it. */
        fun sunk(depth: Float, soaked: Float) = depth * (1f - 0.24f * soaked)

        // Under the moon and a night sky plain white turns to blue ink: it takes less of the blue and gives more light back.
        private val NIGHT = floatArrayOf(1.55f, 1.35f, 1.15f)
        // A covered sky lights it from everywhere: bright and nearly without colour.
        private val DULL = floatArrayOf(1.20f, 1.12f, 1.04f)
        // After sunset the sky alone lights it: blue, but not ink.
        private val DUSK = floatArrayOf(1.40f, 1.18f, 1.02f)
        private val SUN = floatArrayOf(1f, 1f, 1f)

        private val night = SnowLook(NIGHT, 0f)
        private val moon = SnowLook(NIGHT, 0.55f)
        private val dull = SnowLook(DULL, 0f)
        private val late = SnowLook(DUSK, 0.9f)
        private val clear = SnowLook(SUN, 1f)
        private val broken = SnowLook(SUN, 0.8f)

        /** One object for each kind of light, so asking every frame makes none. */
        fun of(w: HouseWeather): SnowLook = when {
            w.phase == SunPhase.NIGHT -> if (w.dull || w.clock != null && w.clock.source == null) night else moon
            w.dull -> dull
            w.phase == SunPhase.DUSK -> late
            w.clouds > 0f -> broken
            else -> clear
        }
    }
}
