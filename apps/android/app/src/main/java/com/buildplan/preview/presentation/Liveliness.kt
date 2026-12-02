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
 * up one after another, each element set in its place in turn, while the camera flies in from above — and then it is
 * the whole design. The stages are the time machine's own (`progress.StageProjection`): no second rule says what
 * belongs to a stage.
 *
 * v3.57.1 (OWNER, APK 1374: "stutter na początku — apka się dobrze nie odpali i już się animuje"): the entrance waits
 * for the app. Until the renderer has drawn [WARM_FRAMES] frames of the whole house — every buffer uploaded, every
 * shader compiled, drawn as a speck no eye can see — and the last of them came on time, nothing moves; and then it
 * runs on the frame clock (the sum of frame times, each at most [com.buildplan.preview.camera.Turntable.MAX_FRAME_MS]),
 * never the wall clock, so a late frame is a pause and not a jump.
 */
object Entrance {
    /** How many frames of the whole house are drawn before anything moves. */
    const val WARM_FRAMES = 10

    /** A frame this late is not "on time": the entrance waits for a quicker one. */
    const val STEADY_FRAME_MS = 34L

    /** However the frames come, the entrance waits no longer than this. */
    const val WARM_MAX_MS = 2_500L

    /** The house as a speck while it warms up: drawn (so everything compiles and uploads), not seen. */
    const val SPECK = 0.0005f

    /** A stage's own time before its elements start arriving, and after the last of them has started. */
    const val STAGE_LEAD_MS = 120L
    const val STAGE_TAIL_MS = 420L

    /** The elements of a stage start this far apart, at most; a crowded stage starts them closer, within [STAGE_SPREAD_MAX_MS]. */
    const val ELEMENT_GAP_MS = 60L
    const val STAGE_SPREAD_MAX_MS = 1_100L

    /** The whole build never takes longer than this: the spreads shrink together to fit. */
    const val BUILD_MAX_MS = 7_000L

    /** The camera keeps flying this long after the last stage began to settle: the house lands before the camera does. */
    const val SETTLE_MS = 900L

    /** Where the camera starts from: turned, higher and farther than home. */
    const val FLIGHT_TURN_DEG = 70.0
    const val FLIGHT_RISE_DEG = 20.0
    const val FLIGHT_DISTANCE = 1.7

    /** Whether the app is ready for the entrance: enough frames drawn and the last on time, or it has waited long enough. */
    fun warmedUp(framesDrawn: Int, lastFrameMs: Long, waitedMs: Long): Boolean =
        waitedMs >= WARM_MAX_MS || (framesDrawn >= WARM_FRAMES && lastFrameMs in 1..STEADY_FRAME_MS)

    /** Over how long a stage of [count] elements spreads their starts. */
    fun spreadMs(count: Int): Long = if (count <= 1) 0L else minOf((count - 1) * ELEMENT_GAP_MS, STAGE_SPREAD_MAX_MS)

    /**
     * When each stage begins, and when the build is over (the last entry), for stages that add [counts] elements:
     * each takes its lead, the spread of its elements and its tail. A build longer than [BUILD_MAX_MS] is shortened
     * by shrinking every spread alike; the leads and tails stay, so no stage only flashes.
     */
    fun schedule(counts: List<Int>): LongArray {
        if (counts.isEmpty()) return longArrayOf(0L)
        val fixed = counts.size * (STAGE_LEAD_MS + STAGE_TAIL_MS)
        val spreads = counts.map { spreadMs(it) }
        val room = (BUILD_MAX_MS - fixed).coerceAtLeast(0L)
        val k = if (spreads.sum() > room && spreads.sum() > 0) room.toDouble() / spreads.sum() else 1.0
        val out = LongArray(counts.size + 1)
        for (i in counts.indices) out[i + 1] = out[i] + STAGE_LEAD_MS + (spreads[i] * k).toLong() + STAGE_TAIL_MS
        return out
    }

    /** The spread a stage really has in [schedule]: what is left of its slot after its lead and tail. */
    fun spreadIn(schedule: LongArray, stage: Int): Long = (schedule[stage + 1] - schedule[stage] - STAGE_LEAD_MS - STAGE_TAIL_MS).coerceAtLeast(0L)

    /** How long the camera flies for [schedule]. */
    fun flightMs(schedule: LongArray): Long = schedule.last() + SETTLE_MS

    /**
     * The index of the last stage standing at [clockMs] of the entrance's clock, or null once the build is over and
     * the whole design stands (also for a house with no stages: there is nothing to build).
     */
    fun stageAt(clockMs: Long, schedule: LongArray): Int? {
        if (schedule.size < 2 || clockMs >= schedule.last()) return null
        var stage = 0
        while (stage + 1 < schedule.size - 1 && clockMs >= schedule[stage + 1]) stage++
        return stage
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

/**
 * Where an object's renderables stand for a moment, about its own box: raised by [dy], pushed [slide] metres out from
 * the middle of the house, scaled, grown from its foot — and lit from within by [glow] (0 none … 1 full), the shimmer
 * of a thing just appearing.
 */
data class Lift(val dy: Float = 0f, val scale: Float = 1f, val growY: Float = 1f, val slide: Float = 0f, val glow: Float = 0f) {
    val atRest: Boolean get() = dy == 0f && scale == 1f && growY == 1f && slide == 0f && glow == 0f

    /** Away from its place (not a touch's small swell or a fading glow): its edges wait until it arrives. */
    val away: Boolean get() = dy != 0f || slide != 0f || growY < 0.999f || scale < 0.97f
}

/** How an object comes into view, or answers a touch. */
enum class LiftKind(val durationMs: Long) {
    /** What lies on the ground — a slab, a terrace: it rises out of the ground and settles. */
    RISE(620L),

    /** What stands — a wall, a stair, a chimney: it is brought in from outside and above, set down, and settles. */
    PLACE(680L),

    /** A roof: it comes down onto the walls from above and settles. */
    DROP(760L),

    /** Joinery and glass: it pops into its opening. */
    POP(420L),

    /** A touched element: it swells a little and settles. */
    PULSE(340L),

    /** The house warming up before its entrance: every object a speck, drawn and not seen. */
    SPECK(Long.MAX_VALUE),
}

/**
 * An object's way into view (the entrance, a stage of the time machine, a layer switched back on) and its answer to a
 * touch: a rigid placement of the object's own renderables for a few hundred milliseconds, then exactly where the
 * model put it. The kind is read from the object's parts — what it is made of — never from a rule about a house.
 *
 * v3.57.1 (OWNER: "za mało ruchu i magii — pojawianie się, ruch, dostawianie elementów"): an element is SET IN PLACE —
 * brought in from outside the house and above, set down with a small bounce, squashed a little as it lands — and it
 * appears with a glow that fades as it settles.
 */
object ObjectLift {
    /** How far above its place a roof starts, and a standing element. */
    const val DROP_FROM_M = 2.6f
    const val PLACE_FROM_M = 1.1f

    /** How far outside its place a standing element starts. */
    const val SLIDE_FROM_M = 1.6f

    /** How far below the ground a lying element starts, as a share of its own height (at least [RISE_MIN_M]). */
    const val RISE_MIN_M = 0.5f

    /** How much a touched element swells at its fullest. */
    const val PULSE_SCALE = 0.028f

    /** Outside the entrance, objects that come into view together start this far apart, and never later than [STAGGER_MAX_MS]. */
    const val STAGGER_MS = 22L
    const val STAGGER_MAX_MS = 320L

    fun kindOf(parts: Collection<GeometryPart>): LiftKind = when {
        parts.any { it == GeometryPart.ROOF } -> LiftKind.DROP
        parts.any {
            it.isTranslucent || it == GeometryPart.WINDOW_FRAME || it == GeometryPart.DOOR_FRAME || it == GeometryPart.DOOR_LEAF ||
                it == GeometryPart.DOOR_PANEL || it == GeometryPart.ROOFLIGHT_FRAME
        } -> LiftKind.POP
        parts.any { it == GeometryPart.SLAB || it == GeometryPart.TERRACE || it == GeometryPart.TERRACE_COVER || it == GeometryPart.BALCONY } -> LiftKind.RISE
        else -> LiftKind.PLACE
    }

    /** A landing: 1 at the start, 0 at rest, touching down at 62 % of the way and rebounding 9 % once. */
    internal fun landing(k: Float): Float {
        val touch = 0.62f
        return if (k < touch) {
            val u = k / touch
            1f - u * u
        } else {
            val u = (k - touch) / (1f - touch)
            0.09f * sin(PI.toFloat() * u) * (1f - u)
        }
    }

    /** The squash of a thing that has just landed: 1 until it touches down, a dip of 5 % and back. */
    internal fun squash(k: Float): Float {
        val touch = 0.62f
        if (k < touch) return 1f
        val u = (k - touch) / (1f - touch)
        return 1f - 0.05f * sin(PI.toFloat() * u) * (1f - u)
    }

    /**
     * The placement [elapsedMs] after the lift began: its starting pose before it begins (an object waiting its
     * turn is not yet in place, and not yet seen: scale 0), null once it is over — the object is where the model
     * put it.
     */
    fun at(kind: LiftKind, elapsedMs: Long): Lift? {
        if (kind == LiftKind.SPECK) return Lift(scale = Entrance.SPECK)
        if (elapsedMs >= kind.durationMs) return null
        // waiting its turn: there, as a speck (drawn, so nothing is uploaded late), not seen
        if (elapsedMs < 0 && kind != LiftKind.PULSE) return Lift(scale = Entrance.SPECK)
        val k = (max(elapsedMs, 0L).toFloat() / kind.durationMs).coerceIn(0f, 1f)
        val out = 1f - (1f - k) * (1f - k) * (1f - k)
        // the glow of appearing: full as it starts, gone by the time it has settled
        val glow = (1f - k) * (1f - k)
        // it grows to its size in the first fifth of its way: it appears, it is not switched on
        val arrive = (k / 0.2f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        return when (kind) {
            LiftKind.RISE -> Lift(growY = (0.04f + 0.96f * out) * (1f + 0.06f * sin(PI.toFloat() * k) * (1f - k)), glow = glow)
            LiftKind.PLACE -> Lift(dy = PLACE_FROM_M * landing(k), slide = SLIDE_FROM_M * (1f - out), scale = 0.55f + 0.45f * arrive, growY = squash(k), glow = glow)
            LiftKind.DROP -> Lift(dy = DROP_FROM_M * landing(k), scale = 0.8f + 0.2f * arrive, growY = squash(k), glow = glow)
            // past its size and back: a little spring as it seats
            LiftKind.POP -> Lift(scale = (0.3f + 0.7f * out) * (1f + 0.09f * sin(PI.toFloat() * k) * (1f - k)), glow = glow)
            LiftKind.PULSE -> Lift(scale = 1f + PULSE_SCALE * sin(PI.toFloat() * k))
            LiftKind.SPECK -> Lift(scale = Entrance.SPECK)
        }
    }

    /**
     * [lift] as a column-major 4×4 about [bounds]: scaled about its centre (grown and squashed from its foot), raised,
     * and pushed out along ([outX], [outZ]) — the unit direction in plan from the middle of the house to the object.
     */
    fun matrix(lift: Lift, bounds: Bounds, outX: Float = 0f, outZ: Float = 0f): FloatArray {
        val cx = ((bounds.min.x + bounds.max.x) / 2.0).toFloat()
        val cz = ((bounds.min.z + bounds.max.z) / 2.0).toFloat()
        val py = if (lift.growY != 1f) bounds.min.y.toFloat() else ((bounds.min.y + bounds.max.y) / 2.0).toFloat()
        val sx = lift.scale
        val sy = lift.scale * lift.growY
        return floatArrayOf(
            sx, 0f, 0f, 0f,
            0f, sy, 0f, 0f,
            0f, 0f, sx, 0f,
            cx * (1f - sx) + outX * lift.slide, py * (1f - sy) + lift.dy, cz * (1f - sx) + outZ * lift.slide, 1f,
        )
    }

    /** The glow of a thing just appearing, as the emissive the renderer adds: a warm white. */
    val GLOW = floatArrayOf(1.0f, 0.86f, 0.62f)
    const val GLOW_STRENGTH = 2.6f

    val IDENTITY: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
}

/**
 * v3.57.1 (OWNER: "dachówka po położeniu powinna zrobić falę jak na stadionie, tylko taki organiczny"): once a roof
 * has landed, a wave runs along it through its covering — each tile lifts off the roof as the front passes and lies
 * down again, a little early here and a little late there. The covering's material moves its own vertices along the
 * roof's normal (`technical.mat`, `wave`); the tiles, the roof and the model are untouched, and a still roof draws
 * exactly as before.
 */
object TileWave {
    /** How long the wave takes to cross the roof. */
    const val DURATION_MS = 1_900L

    /** How long the lifted band is along the roof, and how high a tile lifts at its crest. */
    const val WIDTH_M = 2.6
    const val HEIGHT_M = 0.16

    /**
     * The material's `wave` for a roof of [bounds] [elapsedMs] after it landed: (direction x, direction z, the front's
     * position along the direction in metres, height) — the direction is the roof's longer side in plan, the front
     * runs from before its near end to past its far end. Null when the wave is over (the parameter is then zero).
     */
    fun params(bounds: Bounds, elapsedMs: Long): FloatArray? {
        if (elapsedMs < 0 || elapsedMs >= DURATION_MS || bounds.isEmpty) return null
        val alongX = bounds.max.x - bounds.min.x >= bounds.max.z - bounds.min.z
        val lo = if (alongX) bounds.min.x else bounds.min.z
        val hi = if (alongX) bounds.max.x else bounds.max.z
        val k = elapsedMs.toDouble() / DURATION_MS
        // the front runs at an even pace; the band is wholly off the roof at both ends (with room for its wobble)
        val front = (lo - 0.6) + (hi - lo + WIDTH_M + 1.2) * k
        // the height swells in and dies away, so the wave neither pops up nor stops dead
        val swell = sin(PI * k.coerceIn(0.0, 1.0)).let { kotlin.math.sqrt(it.coerceAtLeast(0.0)) }
        return floatArrayOf(if (alongX) 1f else 0f, if (alongX) 0f else 1f, front.toFloat(), (HEIGHT_M * swell).toFloat())
    }
}
