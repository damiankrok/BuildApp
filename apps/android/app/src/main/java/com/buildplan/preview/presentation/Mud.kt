package com.buildplan.preview.presentation

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * OWNER (1418): "ziemia przy deszczu: nie tylko plamy wody, ale bardziej jak błoto". How far the rain has soaked into
 * the ground, 0 dry … 1 sludge. [Wetness] is the film on the surface, there in seconds; this is what the earth has
 * drunk, and it takes minutes: a downpour softens a plot in about a minute and a half, ordinary rain in three, and a
 * drizzle never makes more than sticky earth of it. The first change shows within seconds all the same. After the rain
 * it dries for several minutes, and the material lets the high places go first.
 *
 * [soaked] moves in [STEPS] steps, about two a second at its fastest: the materials are written and a frame is drawn
 * only then, and never at rest.
 */
internal class Mud {
    private var level = 0f
    private var steppedMs = 0L
    private var begun = false

    /** What the materials are given. */
    var soaked = 0f
        private set

    /** How full the hollows of soft ground are: only when it can drink no more, and the last to go. */
    val pools get() = pools(soaked)

    fun clear() { level = 0f; soaked = 0f; begun = false }

    /**
     * Follow the rain, [rain] 0..1 as hard as it falls now. [instant] and the very first call show how it will be in
     * the end: rain that was there before the house was opened has done its work. True when [soaked] is another one.
     */
    fun step(rain: Float, nowMs: Long, instant: Boolean): Boolean {
        val ms = (nowMs - steppedMs).coerceIn(0L, LONGEST_MS)
        steppedMs = nowMs
        val goal = most(rain)
        level = when {
            instant || !begun -> goal
            // Fast at first, slower as it fills; aimed a little past the goal, so it gets there.
            goal > level -> (level + (goal + 0.06f - level) * (1f - exp(-ms / fills(rain)))).coerceAtMost(goal)
            // What a harder rain has left goes down as slowly under a drizzle as it does without one.
            goal < level -> (level - ms / DRY_MS).coerceAtLeast(goal)
            else -> level
        }
        begun = true
        val next = if (level == goal) goal else (level * STEPS).roundToInt() / STEPS.toFloat()
        if (abs(next - soaked) < 1e-6f) return false
        soaked = next
        return true
    }

    companion object {
        const val STEPS = 200
        /** From sludge to dry ground. */
        const val DRY_MS = 300_000f
        /** Nothing longer than this counts as one step: the app was away. */
        private const val LONGEST_MS = 1_000L

        /** How soft rain this hard makes the ground if it goes on. */
        fun most(rain: Float) = if (rain <= 0f) 0f else (0.42f + 0.95f * rain).coerceAtMost(1f)

        /** The time in which two thirds of what is missing soaks in, milliseconds. */
        fun fills(rain: Float) = 62_000f - 34_000f * rain.coerceIn(0f, 1f)

        fun pools(soaked: Float) = ((soaked - 0.50f) / 0.45f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    }
}
