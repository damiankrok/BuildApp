package com.buildplan.preview.presentation

import kotlin.math.sin

/**
 * The rain and the snow in front of the house, one speck at a time, as numbers: where it is, how large, and how the
 * light lies on it. Nothing is kept between two moments, so a stronger fall only adds specks and none of them jumps.
 *
 * In the sun a flake is bright on one side and has a shade of its own on the other: that is what shows it against a
 * bright sky. Now and then one turns its face to the sun and flashes.
 */
internal object FallingSky {
    /** Written over for each speck. [x], [y]: of the screen, 0..1; lengths in dp. */
    class Speck {
        var x = 0f; var y = 0f
        /** A flake's radius, or half a drop's width. */
        var size = 0f
        /** How long a drop's streak is; 0 for a flake. */
        var streak = 0f
        /** 0 far … 1 close to the eye. */
        var near = 0f
        /** 0 … 1: it mirrors the sun now. */
        var flash = 0f
    }

    fun count(falls: Falling, fall: Float): Int = when (falls) {
        Falling.NOTHING -> 0
        Falling.SNOW -> (46 + 150 * fall.coerceIn(0f, 1f)).toInt()
        Falling.RAIN -> (40 + 140 * fall.coerceIn(0f, 1f)).toInt()
    }

    /** How far sideways it goes over the height of the screen, of the screen's width. */
    fun slant(falls: Falling, wind: Float) = if (falls == Falling.SNOW) 0.02f + 0.22f * wind else 0.04f + 0.42f * wind

    /** How much sun reaches what falls, 0..1: all of a clear day, none under a covered sky or at night. */
    fun sunlit(weather: HouseWeather): Float = when {
        weather.dull || weather.phase == SunPhase.NIGHT -> 0f
        weather.phase == SunPhase.DUSK -> 0.45f
        else -> 1f - 0.3f * weather.clouds
    }

    /** Speck [i] of [count] at [t] seconds. */
    fun at(i: Int, t: Float, falls: Falling, fall: Float, slant: Float, sunlit: Float, out: Speck) {
        val strength = fall.coerceIn(0f, 1f)
        if (falls == Falling.SNOW) {
            // Three depths: small and slow far away, a few large soft ones close to the eye. Each sways on its own.
            val near = if (i % 13 == 0) 1f else if (i % 4 == 0) 0.45f else 0f
            val speed = (0.05f + 0.10f * near) * (0.8f + (i % 7) * 0.07f) * (0.75f + 0.5f * strength)
            val y = (i * 0.7548777f + t * speed) % 1f
            val sway = sin(t * (0.5f + i % 5 * 0.11f) + i * 1.7f) * (0.008f + 0.02f * near)
            out.x = (i * 0.5698403f + 1f - y * slant + sway) % 1f
            out.y = y
            out.size = 0.7f + i % 4 * 0.3f + 2.4f * near * (0.6f + 0.5f * strength)
            out.streak = 0f
            out.near = near
            out.flash = if (i % 3 == 0) sunlit * flash(t * (1.1f + i % 7 * 0.17f) + i * 2.4f) else 0f
        } else {
            val near = if (i % 9 == 0) 1f else 0f
            val speed = (0.75f + i % 7 * 0.07f) * (0.7f + 0.35f * strength) * (1f + 0.25f * near)
            val y = (i * 0.7548777f + t * speed) % 1f
            out.x = (i * 0.5698403f + 1f - y * slant) % 1f
            out.y = y
            out.size = 0.35f + 0.2f * near
            out.streak = (6f + 8f * strength) * (1f + 0.6f * near)
            out.near = near
            // A drop is a small lens: some light up for an instant on their way.
            out.flash = if (i % 4 == 0) sunlit * flash(t * 7f + i * 1.9f) else 0f
        }
    }

    /** Dark nearly all of a turn, bright for a moment of it. */
    private fun flash(turn: Float): Float = ((sin(turn) - 0.94f) / 0.06f).coerceAtLeast(0f)
}
