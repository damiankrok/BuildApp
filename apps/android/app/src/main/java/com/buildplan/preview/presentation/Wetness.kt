package com.buildplan.preview.presentation

import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ScenePart
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * OWNER (1416): "przy deszczu powierzchnie powinny się bardziej świecić". How wet everything out of doors is, 0..1: it
 * takes [SOAK_MS] to get wet once it rains and [DRY_MS] to dry. [amount] moves in [STEPS] steps, so the materials are
 * written a few times a second while it changes and never at rest.
 */
internal class Wetness {
    private var level = 0f
    private var steppedMs = 0L

    /** What the materials are given. */
    var amount = 0f
        private set
    /** How full the puddles are: they form after the ground is wet and are the last to go. */
    val pools get() = smooth(((amount - 0.35f) / 0.6f).coerceIn(0f, 1f))

    fun clear() { level = 0f; amount = 0f }

    /** Follow the weather; true when [amount] is another one. */
    fun step(wanted: Float, nowMs: Long, instant: Boolean): Boolean {
        val ms = (nowMs - steppedMs).coerceIn(0L, 100L)
        steppedMs = nowMs
        if (level != wanted) {
            level = when {
                instant -> wanted
                wanted > level -> (level + ms.toFloat() / SOAK_MS).coerceAtMost(wanted)
                else -> (level - ms.toFloat() / DRY_MS).coerceAtLeast(wanted)
            }
        }
        val next = if (level == wanted) wanted else (level * STEPS).roundToInt() / STEPS.toFloat()
        if (abs(next - amount) < 1e-6f) return false
        amount = next
        return true
    }

    companion object {
        const val SOAK_MS = 3_000f
        const val DRY_MS = 8_000f
        const val STEPS = 40
        /** One round of the rings' clock, seconds: `puddle.glsl` counts whole turns in it. */
        const val ROUND_S = 64

        /** Rain wets everything; a drizzle a little less, and it leaves smaller puddles. */
        fun of(weather: HouseWeather) = if (weather.sky == SkyCondition.RAIN) (0.80f + 0.32f * weather.fall).coerceIn(0f, 1f) else 0f

        /** The clock of the rings, wrapped where every ring has come round. */
        fun rings(clockMs: Long) = (clockMs % (ROUND_S * 1000L)) / 1000f

        private fun smooth(x: Float) = x * x * (3 - 2 * x)
    }
}

/** What rain does to one kind of surface: how much darker it gets, how rough its film leaves it, and how much of the rain it takes. */
internal enum class RainCoat(val takes: Float, val darkens: Float, val rough: Float) {
    ROOF(1f, 0.14f, 0.15f), PAVING(1f, 0.34f, 0.20f), GRASS(1f, 0.10f, 0.50f), FENCE(0.9f, 0.18f, 0.20f),
    TIMBER(0.85f, 0.30f, 0.30f), FRAME(0.8f, 0.10f, 0.16f), WALL(0.55f, 0.16f, 0.62f);

    /** One side of it may be indoors: the material asks the plan of the rooms. */
    val hasRooms get() = this == WALL || this == FRAME

    companion object {
        /** What of the house the rain reaches, by what each part is; null for everything indoors and all glass. */
        fun of(part: ScenePart): RainCoat? {
            if (part.semanticGroup == SemanticGroup.WALL_INTERIOR) return null
            return when (part.part) {
                GeometryPart.ROOF, GeometryPart.ROOF_PLANE,
                GeometryPart.ROOF_TRIM, GeometryPart.ROOF_FLASHING -> ROOF
                GeometryPart.TERRACE, GeometryPart.TERRACE_COVER,
                GeometryPart.BALCONY, GeometryPart.PLATFORM,
                GeometryPart.STEP_RUN, GeometryPart.CHIMNEY -> PAVING
                GeometryPart.RAILING_POST, GeometryPart.RAILING_RAIL,
                GeometryPart.ROOFLIGHT_FRAME -> FENCE
                GeometryPart.WINDOW_FRAME, GeometryPart.WINDOW_MULLION,
                GeometryPart.DOOR_PANEL -> FRAME
                GeometryPart.LINEAR_SOLID, GeometryPart.WALL_PANEL,
                GeometryPart.SURFACE_REGION, GeometryPart.WALL -> WALL
                else -> null
            }
        }
    }
}
