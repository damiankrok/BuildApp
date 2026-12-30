package com.buildplan.preview.sound

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.Lift
import com.buildplan.preview.presentation.LiftKind
import com.buildplan.preview.presentation.ObjectLift
import com.buildplan.preview.presentation.PieceAssembly
import com.buildplan.preview.presentation.Pieces
import com.buildplan.preview.presentation.RoofBuild
import com.buildplan.preview.presentation.RoofRipple
import com.buildplan.preview.presentation.WallBricks
import com.buildplan.preview.presentation.SiteFrame
import com.buildplan.preview.progress.BuildState
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Takes one short sound: how loud (0..1 beside its own level), where from (-1..1) and how fast it is played. */
internal interface Speaker {
    /** A number to stop it by, or 0. */
    fun play(sound: Sfx, variant: Int, gain: Float, pan: Float, rate: Float): Int
    fun stop(playing: Int)
}

/**
 * Hundreds of pieces must sound like work, not like noise: a kind of sound keeps its own distance ([Sfx.gapMs]), all of
 * them together keep [EVERY_MS], and what was left out makes the next one a little fuller. No variant comes twice
 * running, and none is played quite as it was made.
 */
internal class Thinner(private val to: Speaker, seed: Long = 11) {
    private val dice = java.util.Random(seed)
    private val last = LongArray(Sfx.entries.size) { LONG_AGO }
    private val variant = IntArray(Sfx.entries.size) { -1 }
    private val owed = IntArray(Sfx.entries.size)
    private var any = LONG_AGO

    /** Whether one could sound now: asked before anything is worked out for it. */
    fun free(sound: Sfx, nowMs: Long) = nowMs - last[sound.ordinal] >= sound.gapMs && (sound.side == SoundSide.TOUCH || nowMs - any >= EVERY_MS)

    fun play(sound: Sfx, nowMs: Long, gain: Float = 1f, pan: Float = 0f, rate: Float = 1f): Int {
        if (gain < 0.02f) return 0
        val k = sound.ordinal
        if (nowMs < last[k]) last[k] = LONG_AGO
        if (nowMs < any) any = LONG_AGO
        if (!free(sound, nowMs)) { owed[k]++; return 0 }
        val v = if (sound.variants == 1) 0 else (variant[k] + 1 + dice.nextInt(sound.variants - 1)) % sound.variants
        variant[k] = v
        last[k] = nowMs
        if (sound.side == SoundSide.WORLD) any = nowMs
        val fuller = 1f + min(owed[k], 6) * 0.05f
        owed[k] = 0
        return to.play(sound, v, (sound.level * gain * fuller * (0.86f + 0.14f * dice.nextFloat())).coerceIn(0f, 1f), pan, rate * (0.965f + 0.07f * dice.nextFloat()))
    }

    fun stop(playing: Int) = to.stop(playing)

    companion object {
        /** No more than about eighteen new sounds a second, whatever is being built. */
        const val EVERY_MS = 55L
        private const val LONG_AGO = -1_000_000L
    }
}

/**
 * What the house does, heard. It watches the very values the renderer is given — how far each window is open, where a
 * wave's crest runs, which tiles are being laid — so a sound falls when the thing is seen and nowhere else, and nothing
 * in the house has to know that it is heard. At rest every one of these is the same object as in the frame before, and a
 * glance at that is all a frame costs.
 */
internal class WorkSounds(private val out: Thinner, private val ear: Ear) {
    private var scene: ModelScene? = null
    private var middle = Vec3.ZERO
    private var ground = 0.0

    /** True when another version of the house before it has taken its place. */
    fun open(next: ModelScene?, grade: Double): Boolean {
        ground = grade
        if (next === scene) return false
        val same = next != null && scene?.key == next.key
        scene = next
        middle = next?.site?.center ?: next?.bounds?.center ?: Vec3.ZERO
        leaves.clear(); kinds.clear(); landings.clear(); landed.clear()
        openNow = emptyMap(); liftsNow = emptyMap()
        site = null; build = null; known = false
        fallen = 0
        return same
    }

    /** One element set where it now stands, by whoever edits the house. */
    fun placed(id: String, nowMs: Long) {
        val obj = scene?.objectById(id) ?: return
        landingOf(obj)?.let { out.play(it.sound, nowMs, gain(obj.bounds), pan(obj.bounds)) }
    }

    private fun gain(b: Bounds) = ear.near((b.center.x - middle.x).toFloat(), (b.center.y - ground).toFloat(), (b.center.z - middle.z).toFloat())
    private fun pan(b: Bounds) = ear.pan((b.center.x - middle.x).toFloat(), (b.center.z - middle.z).toFloat())

    // ---- windows, doors, the garage -------------------------------------------------------------------------------

    enum class Leaf(val open: Sfx, val close: Sfx) {
        WINDOW(Sfx.WINDOW_OPEN, Sfx.WINDOW_CLOSE), DOOR(Sfx.DOOR_OPEN, Sfx.DOOR_CLOSE), GARAGE(Sfx.GARAGE_OPEN, Sfx.GARAGE_CLOSE)
    }

    private class Moving(var opening: Boolean, var playing: Int)
    private val leaves = HashMap<String, Moving>()
    private val kinds = HashMap<String, Leaf>()
    private var openNow: Map<String, Float> = emptyMap()
    private var byItself = 0

    /** [byHand]: whether the owner has a hand in this one, or the house opens it by itself. */
    fun openings(now: Map<String, Float>, reduced: Boolean, nowMs: Long, byHand: (String) -> Boolean) {
        val before = openNow
        if (now === before || now.isEmpty() && before.isEmpty()) return
        openNow = now
        for ((id, t) in now) step(id, abs(before[id] ?: 0f), abs(t), reduced, nowMs, byHand)
        for ((id, t) in before) if (id !in now) { step(id, abs(t), 0f, reduced, nowMs, byHand); leaves.remove(id) }
    }

    private fun step(id: String, from: Float, to: Float, reduced: Boolean, nowMs: Long, byHand: (String) -> Boolean) {
        if (from == to) return
        val up = to > from
        val run = leaves[id]
        if (run != null && run.opening == up) return
        val obj = scene?.objectById(id) ?: return
        val hand = byHand(id)
        // A leaf that turns round takes its sound with it.
        run?.let { out.stop(it.playing) }
        val moving = run ?: Moving(up, 0).also { leaves[id] = it }
        moving.opening = up
        moving.playing = 0
        // The house airs itself every few seconds: every third time is enough, from the next room.
        if (!hand) { if (up) byItself++; if (byItself % 3 != 1) return }
        val leaf = kinds.getOrPut(id) { leafOf(obj) }
        val sound = if (reduced) Sfx.LATCH else if (up) leaf.open else leaf.close
        moving.playing = out.play(sound, nowMs, gain(obj.bounds) * if (hand) 1f else 0.28f, pan(obj.bounds))
    }

    // ---- the tiles' wave ------------------------------------------------------------------------------------------

    private var fallen = 0
    private var fallAt = 0L
    private var lastElapsed = Float.MAX_VALUE

    /**
     * [elapsed]: how long ago each wave on [roof] set off, ms. The rattle runs with the crest: it begins when the first
     * tile rises and ends with the last. [byHand]: the owner touched the roof, and the wave is a big one.
     */
    fun waves(roof: SceneObject?, elapsed: FloatArray, byHand: Boolean, snow: Boolean, wet: Boolean, nowMs: Long) {
        falling(roof, elapsed, byHand, snow, wet, nowMs)
        if (roof == null || elapsed.isEmpty()) return
        val sound = if (snow) Sfx.TILES_SNOW else if (wet) Sfx.TILES_WET else Sfx.TILES
        if (!out.free(sound, nowMs)) return
        val b = roof.bounds
        val alongX = b.size.x > b.size.z
        val near = if (alongX) b.min.x else b.min.z
        val far = if (alongX) b.max.x else b.max.z
        var loud = 0f
        var where = 0.0
        for (ms in elapsed) {
            val p = RoofRipple.manual(ms.toLong())
            if (p == RoofRipple.REST) continue
            val front = RoofRipple.front(b, p).toDouble()
            // The crest winds about two metres either way, so its ends come and go softly.
            val on = min((front - near) / 1.6 + 1.0, (far - front) / 1.6 + 1.0).coerceIn(0.0, 1.0).toFloat()
            if (on > loud) { loud = on; where = front }
        }
        if (loud <= 0f) return
        val at = where.coerceIn(near, far)
        val x = if (alongX) at else b.center.x
        val z = if (alongX) b.center.z else at
        out.play(sound, nowMs, loud * near(Vec3(x, b.center.y, z)) * if (byHand) 1f else 0.38f, ear.pan((x - middle.x).toFloat(), (z - middle.z).toFloat()))
    }

    /** The boards of a terrace and the pavers of a way under the wave of a touch: heard from where the crest is. */
    fun deck(heard: Pair<Vec3, Float>?, wet: Boolean, nowMs: Long) {
        if (heard == null || !out.free(Sfx.BOARDS, nowMs)) return
        val (at, loud) = heard
        out.play(Sfx.BOARDS, nowMs, loud * near(at) * if (wet) 0.8f else 1f, ear.pan((at.x - middle.x).toFloat(), (at.z - middle.z).toFloat()), if (wet) 0.92f else 1f)
    }

    private var slid: String? = null

    /** Snow running off a cleared place before its front, and what goes over the rim or down on the heap at the end. */
    fun clearing(place: com.buildplan.preview.presentation.SnowSweep.Region?, share: Float, nowMs: Long) {
        if (place == null) { slid = null; return }
        if (share in 0f..1f && out.free(Sfx.TILES_SNOW, nowMs)) place.front(share)?.let { at -> out.play(Sfx.TILES_SNOW, nowMs, 0.9f * near(at), ear.pan((at.x - middle.x).toFloat(), (at.z - middle.z).toFloat()), 0.85f) }
        if (share > 0.88f && slid != place.id && out.free(Sfx.SLUMP, nowMs)) {
            slid = place.id
            val at = place.rim?.first?.let { Vec3(it.x, place.at.y, it.z) } ?: place.at
            out.play(Sfx.SLUMP, nowMs, near(at), ear.pan((at.x - middle.x).toFloat(), (at.z - middle.z).toFloat()))
        }
    }

    private fun near(p: Vec3) = ear.near((p.x - middle.x).toFloat(), (p.y - ground).toFloat(), (p.z - middle.z).toFloat())

    /** What the wave threw off lands a moment after the crest has passed the middle: once for each touch. */
    private fun falling(roof: SceneObject?, elapsed: FloatArray, byHand: Boolean, snow: Boolean, wet: Boolean, nowMs: Long) {
        val newest = elapsed.lastOrNull() ?: Float.MAX_VALUE
        if (newest < lastElapsed && (snow || wet) && roof != null) {
            fallen = if (byHand) 2 else 1
            fallAt = nowMs + (RoofRipple.DURATION_MS * 0.5).toLong() + if (snow) 700 else 420
        }
        lastElapsed = if (elapsed.isEmpty()) Float.MAX_VALUE else newest
        val landing = if (snow) Sfx.SLUMP else Sfx.SPLASH
        if (fallen > 0 && nowMs >= fallAt && roof != null && out.free(landing, nowMs)) {
            out.play(landing, nowMs, gain(roof.bounds) * if (byHand) 0.9f else 0.35f, pan(roof.bounds))
            fallen--
            fallAt = nowMs + 420
        }
        if (fallen > 0 && nowMs > fallAt + 2_000) fallen = 0
    }

    // ---- building -------------------------------------------------------------------------------------------------

    private var liftsNow: Map<String, Lift> = emptyMap()
    private class Landing(val sound: Sfx, val at: Float)
    private val landings = HashMap<String, Landing?>()
    private val landed = HashSet<String>()

    /** Each element that comes into view, at the moment it touches its place. */
    fun lifts(now: Map<String, Lift>, nowMs: Long) {
        if (now.isEmpty() && liftsNow.isEmpty()) return
        liftsNow = now
        if (now.isEmpty()) { landed.clear(); return }
        for ((id, lift) in now) {
            // Only what is arriving glows, and the glow says exactly how far it has got.
            if (lift.glow <= 0f || id in landed) continue
            val obj = scene?.objectById(id) ?: continue
            val landing = landings.getOrPut(id) { landingOf(obj) } ?: continue
            if (1f - sqrt(lift.glow) < landing.at) continue
            landed += id
            out.play(landing.sound, nowMs, gain(obj.bounds), pan(obj.bounds))
        }
        if (landed.size > now.size * 2 + 64) landed.retainAll(now.keys)
    }

    /** What has just been set down by hand, each with the sound of what it is made of. */
    fun set(things: List<SceneObject>, nowMs: Long) {
        for (o in things) landingOf(o)?.let { out.play(it.sound, nowMs, gain(o.bounds), pan(o.bounds)) }
    }

    /** The pieces being laid: a roof's timber and tiles, a terrace's boards. The sound goes along with the front. */
    fun pieces(assemblies: Map<String, List<Float>>, roofs: Map<String, RoofBuild.Frame>, nowMs: Long) {
        for ((id, f) in roofs) {
            val obj = scene?.objectById(id) ?: continue
            front(obj, f.rafters, Sfx.TIMBER, nowMs)
            front(obj, f.battens, Sfx.BATTEN, nowMs)
            front(obj, f.tiles, Sfx.TILE_LAID, nowMs)
        }
        for ((id, a) in assemblies) {
            if (a === PieceAssembly.PENDING) continue
            val obj = scene?.objectById(id) ?: continue
            if (obj.parts.any { it.part in Pieces.PIECE_PARTS }) front(obj, a, Sfx.BOARD, nowMs)
        }
    }

    private fun front(obj: SceneObject, a: List<Float>?, sound: Sfx, nowMs: Long) {
        if (a == null || a === PieceAssembly.PENDING || !out.free(sound, nowMs)) return
        val b = obj.bounds
        val alongX = a[0] > 0.5f
        val near = if (alongX) b.min.x else b.min.z
        val far = if (alongX) b.max.x else b.max.z
        // The pieces come to rest a little behind the front.
        val at = a[2] - 1.2
        if (at < near - 0.4 || at > far + 0.4) return
        val x = if (alongX) at.coerceIn(near, far) else b.center.x
        val z = if (alongX) b.center.z else at.coerceIn(near, far)
        out.play(sound, nowMs, gain(b), ear.pan((x - middle.x).toFloat(), (z - middle.z).toFloat()))
    }

    private var mason = 0
    private var coating = false

    /** Blocks set one after another, now in this wall, now in that; then the coat over all of them. */
    fun walls(now: WallBricks.Frame, bricks: WallBricks?, nowMs: Long) {
        if (now.laid.isNotEmpty() && bricks != null && out.free(Sfx.BLOCK, nowMs)) {
            val busy = bricks.walls.filter { w -> now.laid[w.id].let { it != null && it > w.first + 0.3f && it < w.end } }
            if (busy.isNotEmpty()) scene?.objectById(busy[mason++ * 5 % busy.size].id)?.let { out.play(Sfx.BLOCK, nowMs, 0.8f * gain(it.bounds), pan(it.bounds)) }
        }
        val coats = now.finish != null && now.finish > 0f
        if (coats && !coating) { trowels = 2; trowelAt = nowMs }
        coating = coats
    }

    private var site: SiteFrame? = null

    private var knocked = Long.MIN_VALUE / 2

    /** The ground works: digging, pouring, the foundation's boards and what is cast between them, filling back, the lawn. */
    fun ground(now: SiteFrame, nowMs: Long) {
        val before = site
        if (now === before) return
        site = now
        if (before == null) return
        // Going back is a cut, and a cut is silent.
        if (now.at > before.at) {
            // Each work is one whole number of the way; the frame that enters it starts its sound.
            val step = kotlin.math.ceil(now.at).toInt() - 1
            val level = ear.near(0f, 0f, 0f)
            if (before.at < 1.70f && now.at >= 1.70f && now.at <= 2f) out.play(Sfx.POURING, nowMs, level)
            else if (step == 1 && now.at < 1.45f || step == 2) { if (nowMs - knocked >= 260) { knocked = nowMs; out.play(Sfx.BOARD, nowMs, level * 0.9f) } }
            else if (step != kotlin.math.ceil(before.at).toInt() - 1) when (step) {
                0 -> out.play(Sfx.DIGGING, nowMs, level)
                1 -> Unit
                else -> out.play(Sfx.FILLING, nowMs, level)
            }
        } else if (now.rough < before.rough && before.rough == 1f) out.play(Sfx.DIGGING, nowMs, ear.near(0f, 0f, 0f) * 0.8f)
        else if (now.lawn > before.lawn && before.lawn == 0f && now.at == before.at) out.play(Sfx.LAWN, nowMs, ear.near(0f, 0f, 0f))
    }

    private var build: BuildState? = null
    private var known = false
    private var trowels = 0
    private var trowelAt = 0L

    /** Plaster on the walls, inside or out, when the stage shown is a further one. */
    fun finishes(now: BuildState?, nowMs: Long) {
        if (now !== build || !known) {
            val before = build
            build = now
            if (known && before != null && plastered(now) > plastered(before)) { trowels = 2; trowelAt = nowMs + 120 }
            known = true
        }
        if (trowels > 0 && nowMs >= trowelAt) {
            out.play(Sfx.PLASTER, nowMs, ear.near(0f, 2f, 0f), if (trowels == 2) -0.25f else 0.25f)
            trowels--
            trowelAt = nowMs + 560
        }
    }

    private fun plastered(s: BuildState?) = if (s == null) 99 else s.facade.ordinal + s.insideEverywhere.rank

    /** The fence rises post by post. */
    fun fence(rising: Boolean, nowMs: Long) { if (rising) out.play(Sfx.RAIL, nowMs, ear.near(0f, 1f, 0f) * 0.8f) }

    /** The car gate or the garden's own, [at] where it stands. */
    fun gate(car: Boolean, opening: Boolean, at: Vec3?, nowMs: Long) {
        val sound = if (car) { if (opening) Sfx.GATE_OPEN else Sfx.GATE_CLOSE } else if (opening) Sfx.WICKET_OPEN else Sfx.WICKET_CLOSE
        val x = ((at?.x ?: middle.x) - middle.x).toFloat(); val z = ((at?.z ?: middle.z) - middle.z).toFloat()
        if (gatePlaying != 0) out.stop(gatePlaying)
        gatePlaying = out.play(sound, nowMs, ear.near(x, 1f, z), ear.pan(x, z))
    }
    private var gatePlaying = 0

    companion object {
        /** From what it is made of: a wide panel is a garage's, glass in a frame is a window. */
        fun leafOf(obj: SceneObject): Leaf = when {
            obj.parts.any { it.part == GeometryPart.DOOR_PANEL || it.motion?.track != null || it.motion?.fold != null } -> Leaf.GARAGE
            obj.parts.any { it.part == GeometryPart.WINDOW_GLASS || it.part == GeometryPart.WINDOW_FRAME || it.part == GeometryPart.ROOFLIGHT_GLASS } -> Leaf.WINDOW
            else -> Leaf.DOOR
        }

        /** The knock an element makes as it takes its place, and when on its way that is; null for what nobody hears. */
        private fun landingOf(obj: SceneObject): Landing? {
            val parts = obj.parts.map { it.part }
            fun has(vararg p: GeometryPart) = parts.any { it in p }
            val sound = when {
                has(GeometryPart.WINDOW_GLASS, GeometryPart.ROOFLIGHT_GLASS, GeometryPart.WINDOW_FRAME, GeometryPart.DOOR_GLASS) -> Sfx.PANE
                has(GeometryPart.DOOR_LEAF, GeometryPart.DOOR_FRAME, GeometryPart.DOOR_PANEL) -> Sfx.BOARD
                has(GeometryPart.ROOF, GeometryPart.ROOF_PLANE) -> Sfx.TIMBER
                has(GeometryPart.SLAB, GeometryPart.TERRACE, GeometryPart.BALCONY, GeometryPart.PLATFORM, GeometryPart.STEP_RUN) -> Sfx.SLAB
                has(GeometryPart.WALL, GeometryPart.WALL_PANEL, GeometryPart.CHIMNEY) -> Sfx.BLOCK
                has(GeometryPart.RAILING_POST, GeometryPart.RAILING_RAIL, GeometryPart.RAILING_INFILL) -> Sfx.RAIL
                has(GeometryPart.STAIR_STEP) -> Sfx.BOARD
                has(GeometryPart.LINEAR_SOLID, GeometryPart.ROOF_TRIM) -> Sfx.TIMBER
                has(GeometryPart.SURFACE_REGION, GeometryPart.ROOM_FLOOR) -> return null
                else -> Sfx.BATTEN
            }
            return Landing(sound, when (ObjectLift.kindOf(parts)) { LiftKind.PLACE, LiftKind.DROP -> 0.60f; LiftKind.POP -> 0.42f; else -> 0.30f })
        }
    }
}

/** The garden and the plot under the owner's hands: watched like the house, by what is in hand and what has been put down. */
internal class GardenSounds(private val out: Thinner) {
    private var bed: Any? = null
    private var count = 0
    private var held: Any? = null

    /** [seed]: the number of the plant in hand, null for none; [plants]: how many stand; [pan]: where on the screen. */
    fun garden(open: Boolean, seed: Int?, standing: Any?, plants: Int, nowMs: Long, pan: Float = 0f) {
        if (!open) { bed = null; held = null; return }
        if (bed == null) { bed = standing; count = plants; held = seed; return }
        if (seed != null && held == null) out.play(Sfx.PLANT_LIFT, nowMs, 0.9f, pan)
        // Turned or grown where it stands, a plant is not planted again.
        if (standing !== bed && (plants != count || held != null))
            out.play(if (plants < count) Sfx.PLANT_GONE else Sfx.PLANT_DOWN, nowMs, 1f, pan)
        held = seed
        bed = standing
        count = plants
    }

    private var draft: Any? = null
    private var settled: Any? = null

    /** The fence while its line is drawn anew: a click for every step it takes, a post set home when the finger lifts. */
    fun plot(open: Boolean, draft: Any?, settled: Any?, nowMs: Long) {
        if (!open) { this.draft = null; this.settled = null; return }
        if (this.draft != null) {
            if (settled !== this.settled) out.play(Sfx.RAIL, nowMs, 0.9f)
            else if (draft !== this.draft) out.play(Sfx.RATCHET, nowMs, 0.8f)
        }
        this.draft = draft
        this.settled = settled
    }
}
