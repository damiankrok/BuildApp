package com.buildplan.preview.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where the shelf rests (1417): only its handle; the cost; under the cost the looks of the house; and the stages the
 * looks turn into. One glass in all of them. [extent] is the rest's place on the way the finger drives.
 */
internal enum class ShelfStop(val extent: Float) {
    HANDLE(-1f), COSTS(0f), LOOK(1f), STAGES(2f);

    /** Something stands under the cost: the house holds still, and Back closes it first. */
    val open: Boolean get() = this > COSTS

    /** A tap on the handle: one step up; from the top home in one, because a second tap would only undo the first. */
    fun tapped(): ShelfStop = when (this) {
        HANDLE -> COSTS
        COSTS -> LOOK
        LOOK -> STAGES
        STAGES -> COSTS
    }

    /** Back retraces the pulls one by one. */
    fun back(): ShelfStop = when (this) {
        STAGES -> LOOK
        LOOK -> COSTS
        else -> this
    }

    companion object {
        /** Without costs there is no cost to hide: the bare handle is where the way begins. */
        fun rests(hasCosts: Boolean): List<ShelfStop> = if (hasCosts) entries else entries - HANDLE
    }
}

/**
 * One pull: from the rest it was grabbed at ([home]) to the next one either way and no further, so no fling skips a
 * rest. Grabbed between two rests ([home] null) it ends at one of those two.
 */
internal data class ShelfPull(val low: ShelfStop, val home: ShelfStop?, val high: ShelfStop) {
    fun clamp(position: Float): Float = position.coerceIn(low.extent, high.extent)

    /** [velocityDp]: upwards, dp per second. */
    fun release(position: Float, velocityDp: Float): ShelfStop {
        val stops = listOfNotNull(low, home, high).distinct()
        if (velocityDp > FLING) return stops.firstOrNull { it.extent > position } ?: high
        if (velocityDp < -FLING) return stops.lastOrNull { it.extent < position } ?: low
        if (home == null) return stops.minBy { abs(it.extent - position) }
        val pulled = position - home.extent
        // A short pull is enough; a finger on its way back has changed its mind, unless it is all but there.
        val enough = if (pulled * velocityDp < 0f && abs(velocityDp) > RETURNING) 1f - ENOUGH else ENOUGH
        return when {
            pulled >= enough -> high
            pulled <= -enough -> low
            else -> home
        }
    }

    companion object {
        const val FLING = 480f
        const val RETURNING = 80f
        const val ENOUGH = 0.26f
        private const val AT_REST = 0.02f

        fun of(position: Float, rests: List<ShelfStop>): ShelfPull {
            val home = rests.firstOrNull { abs(it.extent - position) < AT_REST }
            val from = home?.extent ?: position
            return ShelfPull(
                low = rests.lastOrNull { it.extent < from } ?: rests.first(),
                home = home,
                high = rests.firstOrNull { it.extent > from } ?: rests.last(),
            )
        }
    }
}

/**
 * The heights (px) that turn the finger's way into the shelf's: 1:1 wherever the glass grows with it. The looks and the
 * stages are about as tall, so there the finger drives the change itself over at least [least].
 */
internal data class ShelfSpan(val amount: Float, val look: Float, val stages: Float, val least: Float) {
    private fun step(from: ShelfStop): Float = when (from) {
        ShelfStop.HANDLE -> amount
        ShelfStop.COSTS -> look
        else -> abs(stages - look)
    }.coerceAtLeast(if (from == ShelfStop.LOOK) least else 1f)

    /** From [position] the finger moves [up] px: where the shelf is then. */
    fun moved(position: Float, up: Float): Float {
        var at = position.coerceIn(ShelfStop.HANDLE.extent, ShelfStop.STAGES.extent)
        var left = up
        while (left != 0f) {
            val lower = ShelfStop.entries.last { if (left > 0f) it.extent <= at else it.extent < at || it == ShelfStop.HANDLE }
            if (left > 0f && lower == ShelfStop.STAGES || left < 0f && at <= ShelfStop.HANDLE.extent) return at
            val px = step(lower)
            val edge = if (left > 0f) lower.extent + 1f else lower.extent
            val toEdge = (edge - at) * px
            if (abs(left) < abs(toEdge)) return at + left / px
            left -= toEdge
            at = edge
        }
        return at
    }
}

/** What the glass shows at one point of the way. [direct]: straight between the cost and the stages, the looks not shown. */
internal data class ShelfFrame(
    /** How much of the glass is out from under the screen's edge, 0 … 1; the handle alone is 0. */
    val out: Float,
    /** The glass's height under the cost, as shares of the looks' height and of the stages'. */
    val lookShare: Float,
    val stagesShare: Float,
    val looks: Float,
    /** The looks drawn together into the chosen one, 0 … 1. */
    val gathered: Float,
    /** The stages unfolding, 0 … 1. */
    val unfold: Float,
) {
    fun below(look: Int, stages: Int): Int = (look * lookShare + stages * stagesShare).roundToInt()

    companion object {
        fun of(position: Float, direct: Boolean): ShelfFrame {
            val out = (position + 1f).coerceIn(0f, 1f)
            if (direct) {
                val t = (position / 2f).coerceIn(0f, 1f)
                return ShelfFrame(out, 0f, t, 0f, 0f, t)
            }
            val opened = position.coerceIn(0f, 1f)
            val turned = (position - 1f).coerceIn(0f, 1f)
            return ShelfFrame(
                out = out,
                lookShare = if (turned > 0f) 1f - turned else opened,
                stagesShare = turned,
                // One leaves before the other arrives: two rows are never read through each other.
                looks = smoothstep((opened - 0.06f) / 0.6f) * (1f - smoothstep(turned / STAGES_FROM)),
                gathered = smoothstep(turned / 0.5f),
                unfold = turned,
            )
        }

        /** From here on the stages' words come in; by then the looks are gone. */
        const val STAGES_FROM = 0.38f
    }
}

/**
 * The shelf's place while a finger or a spring moves it. [position] is read by layout and drawing only, so a frame of
 * the way recomposes nothing; the workspace hears of a new rest once, when the finger lets go.
 */
@Stable
internal class ShelfMotion(start: ShelfStop) {
    var position by mutableFloatStateOf(start.extent)
        private set
    var held by mutableStateOf(false)
        private set
    var direct by mutableStateOf(false)
        private set
    /** As last measured; [UNSEEN] until then. */
    var span = UNSEEN
    private var pull: ShelfPull? = null

    /** Extents per second, kept through a change of mind. */
    private var speed = 0f

    val frame: ShelfFrame get() = ShelfFrame.of(position, direct)

    /** Heights of parts not composed now: the last seen, or a fair guess before the first. */
    fun lookHeight(guess: Float): Float = if (span === UNSEEN) guess else span.look
    fun stagesHeight(guess: Float): Float = if (span === UNSEEN) guess else span.stages

    fun grab(rests: List<ShelfStop>) {
        held = true
        speed = 0f
        // Caught on the straight way between the cost and the stages, it ends at one of them.
        pull = ShelfPull.of(position, if (direct) rests - ShelfStop.LOOK else rests)
    }

    fun drag(up: Float) {
        val p = pull ?: return
        position = p.clamp(span.moved(position, up))
    }

    fun release(up: Float, density: Float): ShelfStop {
        val p = pull ?: ShelfPull.of(position, ShelfStop.entries)
        val before = position
        speed = (span.moved(before, up * FRAME_S) - before) / FRAME_S
        pull = null
        held = false
        return p.release(before, up / density)
    }

    suspend fun settle(to: ShelfStop, spec: FiniteAnimationSpec<Float>?) {
        val from = position
        if (to == ShelfStop.LOOK) direct = false
        else if (to == ShelfStop.STAGES && from <= NEAR || to < ShelfStop.LOOK && from >= ShelfStop.STAGES.extent - NEAR) direct = true
        val ends = minOf(from, to.extent)..maxOf(from, to.extent)
        if (spec == null) position = to.extent
        else if (from != to.extent) animate(from, to.extent, speed, spec) { value, velocity ->
            // A thrown shelf stops at its rest, it does not bounce past it.
            position = value.coerceIn(ends)
            speed = velocity
        }
        position = to.extent
        speed = 0f
        direct = false
    }

    private companion object {
        val UNSEEN = ShelfSpan(1f, 1f, 1f, 1f)
        const val NEAR = 0.02f
        const val FRAME_S = 0.016f
    }
}

/** How much of the window's foot a resting shelf takes from the house, in dp, before anything is measured. */
internal object ShelfFootprint {
    /** The looks' row: its picture, one line of words and the space round them. The stages stand in the same room. */
    fun below(fontScale: Float): Float = LOOK_FIXED_DP + LOOK_LINE_SP * fontScale

    fun of(stop: ShelfStop, hasCosts: Boolean, stateLine: Boolean, fontScale: Float, ways: Boolean = false): Float {
        val cost = when {
            !hasCosts || stop == ShelfStop.HANDLE -> HANDLE_DP
            stateLine -> 138f + COST_GROWS_DP * (fontScale - 1f).coerceAtLeast(0f)
            else -> 90f + COST_GROWS_DP * (fontScale - 1f).coerceAtLeast(0f)
        }
        val row = if (ways && hasCosts && stop != ShelfStop.HANDLE) WAYS_DP else 0f
        return cost + row + if (stop.open) below(fontScale) else 0f
    }

    private const val HANDLE_DP = 48f
    /** "Statystyki" and "Jak rósł dom" under the amount. */
    private const val WAYS_DP = 52f
    private const val COST_GROWS_DP = 40f
    const val LOOK_FIXED_DP = 92f
    const val LOOK_LINE_SP = 16f
}
