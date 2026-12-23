package com.buildplan.preview.presentation

/**
 * What the weather puts between the eye and the sky's own picture: clouds, the grey of what falls, a rainbow, mist.
 * Numbers for `heaven.mat`, `bow.mat` and the height fog; none of them needs another picture of the sky.
 */
internal object SkyShow {
    /** For `heaven.mat`: how much is covered, how closed the cover is, how thick the air is and how fast that thins out upwards. */
    fun cover(w: HouseWeather): FloatArray {
        val fog = w.sky == SkyCover.FOG
        return floatArrayOf(
            if (fog) 0f else w.clouds,
            if (w.sky == SkyCover.OVERCAST) 1f else 0f,
            if (fog) 1f else if (w.falls == Falling.NOTHING) 0f else (0.30f + 0.45f * w.fall) * (if (w.dull) 1f else 0.8f),
            if (fog) 0.45f else 3f,
        )
    }

    /** The colour of the air far off: the horizon of the sky that is seen, as the engine lights its skybox and the height fog. */
    fun air(look: PresentationLook): FloatArray {
        val v = look.volume ?: return look.background.copyOf()
        return FloatArray(3) { v.backdrop.horizon[it] * v.skyDisplayGain * look.ambientIntensity * WorldLight.EXPOSURE }
    }

    /** The Sun's height from which the bow has sunk below the horizon, degrees. */
    private const val BOW = 42.0

    /**
     * How strongly a rainbow stands, 0..1. It needs rain and a sun that shines on it, and the sun lower than the bow is
     * wide: at 42 degrees its top goes under the horizon. No bow without a clock, whose sun has a height.
     */
    fun bow(w: HouseWeather): Float {
        val height = w.clock?.sun?.altitude ?: return 0f
        if (w.falls != Falling.RAIN || w.dull || height <= 0.0 || height >= BOW) return 0f
        return (minOf(height / 4.0, (BOW - height) / 6.0, 1.0)).toFloat() * (0.55f + 0.45f * w.fall)
    }

    /** The bow against the sunlight itself. */
    const val BOW_LIGHT = 0.40f

    /** The ring the bow is drawn on: its turn (0..1) and its inner or outer rim (0, 1), behind a place that says nothing. */
    fun ring(): FloatArray = FloatArray((RING + 1) * 2 * 5).also { v ->
        for (i in 0..RING) for (rim in 0..1) { val o = (i * 2 + rim) * 5; v[o + 3] = i / RING.toFloat(); v[o + 4] = rim.toFloat() }
    }

    fun ringTriangles(): ShortArray = ShortArray(RING * 6) { k ->
        val q = k / 6 * 2
        (q + intArrayOf(0, 1, 2, 2, 1, 3)[k % 6]).toShort()
    }

    private const val RING = 128

    /** The air round the house as the height fog has it. [near] of the house's radius before or behind its middle it begins. */
    data class Air(val density: Float, val falloff: Float, val near: Float, val opacity: Float)

    /** The mist rests in the valleys on a clear day; what falls thickens it, and fog comes up to the house itself. */
    fun air(w: HouseWeather): Air {
        val thick = w.rainNow * 1.6f + w.snowNow * 2.4f
        return if (w.sky == SkyCover.FOG) Air(0.75f + 0.12f * thick, 0.16f, -0.9f, 0.965f)
        else Air(0.048f * (1f + thick), 1.6f / (1f + 0.5f * thick), 0.82f, 1f)
    }
}
