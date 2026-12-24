package com.buildplan.preview.presentation

/**
 * What is known about the season. A weather chosen by hand has no date: it is winter there exactly when there is snow.
 * Followed live, the thermometer decides, and the month where there is none.
 */
internal data class LifeSigns(val live: Boolean = false, val celsius: Float? = null, val month: Int = 7)

/** The weather as anything alive in it feels it, in the shared words of [HouseWeather]. */
internal data class Outdoors(
    val phase: SunPhase = SunPhase.DAY,
    /** Degrees above the horizon; null when only the phase is known. */
    val sun: Double? = null,
    val clouds: Float = 0f,
    val rain: Float = 0f,
    val snowfall: Float = 0f,
    /** Centimetres lying. */
    val cover: Float = 0f,
    val wind: Float = 0.16f,
    val signs: LifeSigns = LifeSigns(),
) {
    /** 0 winter … 1 a warm summer's day. Snow settles it, whatever the calendar says. */
    val warmth: Float = when {
        cover > 0f || snowfall > 0f -> 0f
        !signs.live -> 1f
        signs.celsius != null -> ((signs.celsius - 7f) / 7f).coerceIn(0f, 1f)
        signs.month in 5..9 -> 1f
        signs.month == 4 || signs.month == 10 -> 0.5f
        else -> 0f
    }

    /** 0 broad day … 1 night, through the dusk without a step. */
    val dark: Float = sun?.let { ((2.0 - it) / 8.0).coerceIn(0.0, 1.0).toFloat() }
        ?: when (phase) { SunPhase.DAY -> 0f; SunPhase.DUSK -> 0.4f; SunPhase.NIGHT -> 1f }

    /** The hour the blackbird sings: the sun near the horizon. */
    val twilight: Boolean = if (sun != null) sun in -5.0..7.0 else phase == SunPhase.DUSK

    val summer get() = warmth > 0.5f

    /** Half of the year in which a species is here: what no thermometer says. Chosen by hand, a snowless world is a summer's. */
    fun inMonths(range: IntRange) = !signs.live || signs.month in range

    /** The crickets of a warm, dry summer night, 0..1. */
    val crickets: Float = if (rain > 0f || !inMonths(6..10)) 0f
        else smooth((dark - 0.35f) / 0.5f) * warmth * (1f - ((wind - 0.45f) / 0.35f).coerceIn(0f, 1f))

    private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    companion object {
        fun of(w: HouseWeather, signs: LifeSigns) =
            Outdoors(w.phase, w.clock?.sun?.altitude, w.clouds, w.rainNow, w.snowNow, w.cover, w.wind, signs)
    }
}

/** What can be heard of the birds, `assets/sound/voice_<file>_<n>.ogg`. */
/** Where something is, in the frame of the plot, metres; it may move while it is looked at. */
internal interface Place { val x: Float; val y: Float; val z: Float }

internal enum class BirdVoice(val file: String, val variants: Int) {
    GREAT_TIT("great_tit", 3), CHAFFINCH("chaffinch", 3), BLACKBIRD("blackbird", 4), SPARROW("sparrow", 3), SWALLOW("swallow", 3),
    CROW("crow", 3), BUZZARD("buzzard", 2), OWL("owl", 2), TIT_WINTER("tit_winter", 3), WINGS("wings", 2);

    companion object {
        /** Who sings now, each with its share; empty when nobody does. */
        fun singing(o: Outdoors): Map<BirdVoice, Float> {
            if (o.rain > 0.75f || o.snowfall > 0.75f || o.wind > 0.85f) return emptyMap()
            if (o.dark > 0.75f) return if (o.rain > 0f || o.snowfall > 0.3f) emptyMap() else mapOf(OWL to 1f)
            if (!o.summer) return if (o.dark > 0.45f) mapOf(CROW to 1f) else mapOf(CROW to 1f, TIT_WINTER to 1.6f, SPARROW to 1f, BUZZARD to 0.15f)
            if (o.twilight) return mapOf(BLACKBIRD to 4f, GREAT_TIT to 0.7f, SPARROW to 0.5f)
            val swallows = if (o.inMonths(4..9) && o.rain < 0.5f) 1.3f else 0f
            return buildMap {
                put(GREAT_TIT, 1.4f); put(CHAFFINCH, 1.2f); put(BLACKBIRD, 0.7f); put(SPARROW, 1.5f)
                if (swallows > 0f) put(SWALLOW, swallows)
                if (o.clouds < 0.9f && o.rain == 0f) put(BUZZARD, 0.3f)
                put(CROW, 0.25f)
            }
        }

        /** Songs a minute. */
        fun often(o: Outdoors): Float {
            if (singing(o).isEmpty()) return 0f
            if (o.dark > 0.75f) return 0.6f
            val base = if (!o.summer) 2.4f else if (o.twilight) 6f else 8f
            return base * (1f - 0.75f * o.rain) * (1f - 0.6f * o.snowfall) * (1f - 0.4f * o.wind) * (1f - 0.35f * o.dark)
        }
    }
}
