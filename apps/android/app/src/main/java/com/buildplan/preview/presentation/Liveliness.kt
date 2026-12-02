package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.scene.GeometryPart
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * v3.56.0 (OWNER: "model jest sztywny, brakuje życia — jak odpalę apkę, mam widzieć, że coś się dzieje bez mojej
 * interakcji"): what the house does by itself. Everything here is PRESENTATION — the camera, the light, which
 * uploaded objects are in the scene and where their renderables are placed for a moment. Nothing changes the model,
 * its geometry or the bundle, and nothing is saved.
 *
 * Pure arithmetic, free of Android and Filament, like [com.buildplan.preview.camera.Turntable]: each rule is a unit
 * test. The view model owns the clocks and the gates (animations off, battery saver, a warm phone, TalkBack's touch
 * exploration, a panel open over the house): held, none of this runs and nothing is drawn.
 */

/**
 * The entrance: the first time a house is shown, it is built before the owner's eyes — its construction stages stand
 * up one after another while the camera flies in from above — and then it is the whole design. The stages are the
 * time machine's own (`progress.StageProjection`): no second rule says what belongs to a stage.
 */
object Entrance {
    /** How long the whole build takes when the stages fit: long enough to read, short enough to wait for. */
    const val BUILD_MS = 4_200L

    /** No stage stands for less than this, however many there are. */
    const val MIN_STEP_MS = 320L

    /** The camera keeps flying this long after the last stage stands: the house settles before the camera does. */
    const val SETTLE_MS = 700L

    /** Where the camera starts from: turned, higher and farther than home. */
    const val FLIGHT_TURN_DEG = 70.0
    const val FLIGHT_RISE_DEG = 20.0
    const val FLIGHT_DISTANCE = 1.7

    fun stepMs(stages: Int): Long = if (stages <= 0) 0L else max(MIN_STEP_MS, BUILD_MS / stages)

    /** How long the build takes for [stages] stages. */
    fun buildMs(stages: Int): Long = stepMs(stages) * max(stages, 0)

    /** How long the camera flies. */
    fun flightMs(stages: Int): Long = buildMs(stages) + SETTLE_MS

    /**
     * The index of the last stage standing [elapsedMs] after the entrance began, or null once it is over and the
     * whole design stands (also for a house with no stages: there is nothing to build).
     */
    fun stageAt(elapsedMs: Long, stages: Int): Int? {
        if (stages <= 0 || elapsedMs >= buildMs(stages)) return null
        return (max(elapsedMs, 0L) / stepMs(stages)).toInt().coerceAtMost(stages - 1)
    }
}

/**
 * The idle sway: left alone, the camera swings slowly a few degrees either side of where the owner left it — enough
 * to see the house is a solid thing, never enough to take a view away. Unlike the turntable it is on from the start,
 * needs no fitted pose (the house does not leave the frame over a dozen degrees) and returns to where it began.
 */
object Sway {
    /** How long the house must be left alone before the camera starts to move. */
    const val IDLE_BEFORE_MS = 2_500L

    /** The furthest the camera swings either side. */
    const val AMPLITUDE_DEG = 12.0

    /** One whole swing, there and back. */
    const val PERIOD_MS = 26_000L

    /**
     * The swing eases in over this long, and out over the same before it rests. Long, because the ease multiplies a
     * swing already under way: a short one made the first seconds the fastest of the whole run.
     */
    const val RAMP_MS = 9_000L

    /**
     * After this long the camera is back where it began and rests until the next touch (a phone on a table). A whole
     * number of swings, so the last one ends at the start by itself and the ease out only calms it.
     */
    const val MAX_MS = 12 * PERIOD_MS

    /** The camera's yaw offset from where the sway began, [elapsedMs] into it. Zero at the start and at the end. */
    fun offsetDeg(elapsedMs: Long): Double {
        if (elapsedMs <= 0L || elapsedMs >= MAX_MS) return 0.0
        val ease = { k: Double -> k * k * (3.0 - 2.0 * k) }
        val rampIn = ease(min(1.0, elapsedMs.toDouble() / RAMP_MS))
        val rampOut = ease(min(1.0, (MAX_MS - elapsedMs).toDouble() / RAMP_MS))
        return AMPLITUDE_DEG * rampIn * rampOut * sin(2.0 * PI * elapsedMs / PERIOD_MS)
    }

    fun finished(elapsedMs: Long): Boolean = elapsedMs >= MAX_MS
}

/**
 * The wandering sun: in a look that casts shadows, the sun swings slowly about the vertical either side of the look's
 * own direction, so the shadows of the eaves, the chimneys and the frames travel across the house. The look's sun —
 * its height, colour and strength — is unchanged; only its bearing moves, and it comes back.
 */
object SunDrift {
    const val AMPLITUDE_DEG = 24.0
    const val PERIOD_MS = 90_000L

    /** A change smaller than this is not worth a frame. */
    const val STEP_DEG = 0.12

    /** The sun's bearing offset at [clockMs] of the house's own clock (which stands still while it is held). */
    fun angleDeg(clockMs: Long): Double = AMPLITUDE_DEG * sin(2.0 * PI * clockMs / PERIOD_MS)

    /** [direction] (towards the ground) turned by [angleDeg] about the vertical. */
    fun rotated(direction: FloatArray, angleDeg: Double): FloatArray {
        val a = Math.toRadians(angleDeg)
        val c = kotlin.math.cos(a).toFloat()
        val s = sin(a).toFloat()
        return floatArrayOf(direction[0] * c + direction[2] * s, direction[1], -direction[0] * s + direction[2] * c)
    }
}

/**
 * The house breathes: now and then one of the elements that open — a window, a rooflight, the garage door — opens
 * part of the way by itself, stays a moment and shuts. One at a time, in an order that looks unplanned but is the
 * same on every run (no randomness: a test can say what opens when).
 */
object AmbientOpenings {
    /** One element's turn: opening, holding, shutting, and the rest before the next. */
    const val CYCLE_MS = 9_000L

    /** Nothing opens before the house has been alive this long: the entrance comes first. */
    const val FIRST_AFTER_MS = 6_000L

    const val MOVE_MS = 1_200L
    const val HOLD_MS = 2_600L

    /** How far an element opens by itself: ajar, not flung wide. */
    const val AMOUNT = 0.55f

    /**
     * The elements worth opening by themselves: those seen from outside — anything with a pane or a panel (a window,
     * a rooflight, a glazed door, a sectional door). A plain leaf is an interior door: it opens unseen. Read from the
     * parts, never from an id or a kind; all of [operable] when none qualifies. Sorted, so the order is the scene's.
     */
    fun candidates(operable: Map<String, Collection<GeometryPart>>): List<String> {
        val seen = operable.filterValues { parts ->
            parts.any { it == GeometryPart.WINDOW_GLASS || it == GeometryPart.ROOFLIGHT_GLASS || it == GeometryPart.DOOR_GLASS || it == GeometryPart.DOOR_PANEL }
        }.keys
        return (seen.ifEmpty { operable.keys }).sorted()
    }

    /** Which of [candidates] is open at [clockMs], and how far (0..[AMOUNT]); null while the house rests. */
    fun at(clockMs: Long, candidates: List<String>): Pair<String, Float>? {
        if (candidates.isEmpty() || clockMs < FIRST_AFTER_MS) return null
        val t = clockMs - FIRST_AFTER_MS
        val cycle = t / CYCLE_MS
        val into = t % CYCLE_MS
        val k = when {
            into < MOVE_MS -> into.toFloat() / MOVE_MS
            into < MOVE_MS + HOLD_MS -> 1f
            into < 2 * MOVE_MS + HOLD_MS -> 1f - (into - MOVE_MS - HOLD_MS).toFloat() / MOVE_MS
            else -> return null
        }
        val eased = k * k * (3f - 2f * k)
        if (eased <= 0f) return null
        // a stride coprime with any small count walks every candidate before repeating one
        val index = Math.floorMod(cycle * 7L + 3L * (cycle / candidates.size), candidates.size.toLong()).toInt()
        return candidates[index] to AMOUNT * eased
    }
}

/** Where an object's renderables stand for a moment, about its own box: lifted, scaled, or grown from its foot. */
data class Lift(val dy: Float = 0f, val scale: Float = 1f, val growY: Float = 1f) {
    val atRest: Boolean get() = dy == 0f && scale == 1f && growY == 1f
}

/** How an object comes into view, or answers a touch. */
enum class LiftKind(val durationMs: Long) {
    /** What stands on something — a wall, a slab, a stair, a chimney: it grows up from its foot. */
    GROW(520L),

    /** A roof: it comes down onto the walls from above. */
    DROP(640L),

    /** Joinery and glass: it pops into its opening. */
    POP(380L),

    /** A touched element: it swells a little and settles. */
    PULSE(340L),
}

/**
 * An object's way into view (the entrance, a stage of the time machine, a layer switched back on) and its answer to a
 * touch: a rigid placement of the object's own renderables for a few hundred milliseconds, then exactly where the
 * model put it. The kind is read from the object's parts — what it is made of — never from a rule about a house.
 */
object ObjectLift {
    /** How far above its place a roof starts. */
    const val DROP_FROM_M = 1.8f

    /** How much a touched element swells at its fullest. */
    const val PULSE_SCALE = 0.028f

    /** Objects that come into view together start this far apart, lowest first, and never later than [STAGGER_MAX_MS]. */
    const val STAGGER_MS = 16L
    const val STAGGER_MAX_MS = 260L

    fun kindOf(parts: Collection<GeometryPart>): LiftKind = when {
        parts.any { it == GeometryPart.ROOF } -> LiftKind.DROP
        parts.any {
            it.isTranslucent || it == GeometryPart.WINDOW_FRAME || it == GeometryPart.DOOR_FRAME || it == GeometryPart.DOOR_LEAF ||
                it == GeometryPart.DOOR_PANEL || it == GeometryPart.ROOFLIGHT_FRAME
        } -> LiftKind.POP
        else -> LiftKind.GROW
    }

    /**
     * The placement [elapsedMs] after the lift began: its starting pose before it begins (an object waiting its
     * turn is not yet in place), null once it is over — the object is where the model put it.
     */
    fun at(kind: LiftKind, elapsedMs: Long): Lift? {
        if (elapsedMs >= kind.durationMs) return null
        val k = (max(elapsedMs, 0L).toFloat() / kind.durationMs).coerceIn(0f, 1f)
        val out = 1f - (1f - k) * (1f - k) * (1f - k)
        return when (kind) {
            LiftKind.GROW -> Lift(growY = 0.02f + 0.98f * out)
            LiftKind.DROP -> Lift(dy = DROP_FROM_M * (1f - out))
            // past its size and back: a little spring as it seats
            LiftKind.POP -> Lift(scale = 0.6f + 0.4f * out + 0.05f * sin(PI.toFloat() * k) * k)
            LiftKind.PULSE -> Lift(scale = 1f + PULSE_SCALE * sin(PI.toFloat() * k))
        }
    }

    /** [lift] as a column-major 4×4 about [bounds]: scaled about its centre (grown from its foot), then raised. */
    fun matrix(lift: Lift, bounds: Bounds): FloatArray {
        val cx = ((bounds.min.x + bounds.max.x) / 2.0).toFloat()
        val cz = ((bounds.min.z + bounds.max.z) / 2.0).toFloat()
        val py = if (lift.growY != 1f) bounds.min.y.toFloat() else ((bounds.min.y + bounds.max.y) / 2.0).toFloat()
        val sx = lift.scale
        val sy = lift.scale * lift.growY
        return floatArrayOf(
            sx, 0f, 0f, 0f,
            0f, sy, 0f, 0f,
            0f, 0f, sx, 0f,
            cx * (1f - sx), py * (1f - sy) + lift.dy, cz * (1f - sx), 1f,
        )
    }

    val IDENTITY: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
}
