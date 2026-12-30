package com.buildplan.preview.ui

import android.app.Application
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.buildplan.preview.R
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.BirdAir
import com.buildplan.preview.presentation.Birds
import com.buildplan.preview.presentation.BirdVoice
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.HouseWeather
import com.buildplan.preview.presentation.Lift
import com.buildplan.preview.presentation.LifeSigns
import com.buildplan.preview.presentation.Outdoors
import com.buildplan.preview.presentation.PlantBed
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.RoofBuild
import com.buildplan.preview.presentation.WallBricks
import com.buildplan.preview.presentation.RoofRipple
import com.buildplan.preview.presentation.SiteFrame
import com.buildplan.preview.presentation.SunPhase
import com.buildplan.preview.render.FilamentModelRenderer
import com.buildplan.preview.render.GateMove
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.VisibilityMode
import com.buildplan.preview.sound.AppSound
import com.buildplan.preview.sound.Chorus
import com.buildplan.preview.sound.Ear
import com.buildplan.preview.sound.GardenSounds
import com.buildplan.preview.sound.Sfx
import com.buildplan.preview.sound.SoundSide
import com.buildplan.preview.sound.Song
import com.buildplan.preview.sound.Thinner
import com.buildplan.preview.sound.WorkSounds
import com.buildplan.preview.sound.WorldAir
import com.buildplan.preview.sound.WorldLevels
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the interface itself says when it is touched. Few, and only where something has happened. */
internal enum class Touch(val sound: Sfx) {
    /** The shelf has come to rest. */ REST(Sfx.REST),
    /** A look was chosen. */ LOOK(Sfx.LOOK),
    /** An edge has caught a line or another surface. */ SNAP(Sfx.SNAP),
    /** A thing under the finger has gone on by another notch. */ NOTCH(Sfx.RATCHET),
    KEY(Sfx.KEY), SAVED(Sfx.SAVED), UNDO(Sfx.UNDO), REFUSED(Sfx.REFUSED),
    /** A lamp or a switch. */ SWITCH(Sfx.SWITCH),
}

/** Beside the haptic of the same moment, never instead of it. Silent where nobody provides it. */
internal val LocalTouchSound: ProvidableCompositionLocal<(Touch) -> Unit> = staticCompositionLocalOf { {} }

/**
 * The part of the open house that is alive round it and heard: the birds, and every sound. It is told once a frame what the
 * renderer has just been given ([frame]) and works out the rest for itself; a house at rest costs it a few comparisons.
 */
internal class HouseSenses(application: Application, prefs: SharedPreferences, private val scope: CoroutineScope) {
    val sound = AppSound(application, prefs)
    val birds = Birds()

    private val thinner = Thinner(sound)
    private val ear = Ear()
    private val work = WorkSounds(thinner, ear)
    private val hands = GardenSounds(thinner)
    private val chorus = Chorus()
    private val levels = WorldLevels()

    fun touch(what: Touch) { thinner.play(what.sound, System.currentTimeMillis()) }

    /** An edit has been set down in the house. */
    fun set(things: List<com.buildplan.preview.scene.SceneObject>) { work.set(things, System.currentTimeMillis()) }

    /** What a volume just chosen sounds like. */
    fun sample(side: SoundSide) { thinner.play(if (side == SoundSide.TOUCH) Sfx.LOOK else Sfx.WINDOW_CLOSE, System.currentTimeMillis()) }

    // ---- the air of the open house --------------------------------------------------------------------------------

    private var air: BirdAir? = null
    private var airFor: Triple<ModelScene, Garden, PlantBed>? = null
    private var airing: Job? = null

    private fun airOf(model: PreviewViewModel, scene: ModelScene) {
        val garden = model.garden ?: return
        val known = airFor
        if (known != null && known.first === scene && known.second === garden && known.third === garden.plants) return
        val wanted = Triple(scene, garden, garden.plants)
        airFor = wanted
        airing?.cancel()
        airing = scope.launch {
            val covers = model.preparedPresentation(scene)?.roofCovers.orEmpty()
            val made = withContext(Dispatchers.Default) { BirdAir.of(scene, garden, wanted.third, covers) }
            if (airFor === wanted) { air = made; birds.open(made) }
        }
    }

    // ---- outdoors -------------------------------------------------------------------------------------------------

    private var outdoors = Outdoors()
    private var outdoorsFor: HouseWeather? = null
    private var outdoorsIn: PresentationMode? = null
    private var signs = LifeSigns()

    private fun outside(model: PreviewViewModel): Outdoors {
        val viewer = model.viewer
        val climate = model.climate
        if (climate.live != signs.live || climate.celsius != signs.celsius || outdoorsFor == null) {
            signs = LifeSigns(climate.live, climate.celsius, LocalDate.now().monthValue)
            outdoorsFor = null
        }
        if (outdoorsFor !== viewer.weather || outdoorsIn != viewer.presentation) {
            outdoorsFor = viewer.weather
            outdoorsIn = viewer.presentation
            // Only one look has a weather. The others show a fair day, or their own evening.
            outdoors = when (viewer.presentation) {
                PresentationMode.CINEMATIC -> Outdoors.of(viewer.weather, signs)
                PresentationMode.DUSK -> Outdoors(phase = SunPhase.DUSK)
                else -> Outdoors()
            }
        }
        return outdoors
    }

    // ---- once a frame ---------------------------------------------------------------------------------------------

    private var lastPose: OrbitPose? = null
    private var lastAirMs = 0L
    private var lastMixMs = 0L
    private var mixedFor: Any? = null
    private var mixedPose: OrbitPose? = null
    private var mixedQuiet = true
    private var mixedCovered = false
    private var told: Int? = null
    private var flushed = 0

    /** [covered]: something stands over the house. True when the birds have moved and want a frame. */
    fun frame(
        model: PreviewViewModel, renderer: FilamentModelRenderer, nowMs: Long, covered: Boolean, pose: OrbitPose, site: SiteFrame,
        openings: Map<String, Float>, lifts: Map<String, Lift>, assemblies: Map<String, List<Float>>, roofs: Map<String, RoofBuild.Frame>, walls: WallBricks.Frame, ripple: Float,
    ): Boolean {
        val scene = model.scene ?: return false
        val garden = model.garden
        val ground = garden?.scenery?.groundY ?: scene.bounds.min.y
        val middle = garden?.scenery?.let { mid(it.centreX, it.centreZ) } ?: scene.site.center
        airOf(model, scene)
        // An edit has landed: what was changed is set in its place.
        val built = work.open(scene, ground)
        if (built) model.houseEdit?.session?.chosen?.let { work.placed(it, nowMs) }
        if (pose !== lastPose && nowMs - lastAirMs !in 0 until EAR_MS) {
            lastPose = pose
            lastAirMs = nowMs
            ear.follow(model.camera.eye(pose), middle, ground, pose.yawDeg, scene.bounds.radius)
        }
        val o = outside(model)
        val outdoorsSeen = model.viewer.presentation.showsScenery && !model.viewer.isIsolating

        // The birds, by the house's own clock: it stands while the house is held, and so do they.
        val waving = ripple != RoofRipple.REST
        val roofStands = !waving && roofs.isEmpty() && model.viewer.construction == null && model.viewer.visibility == VisibilityMode.ALL && !model.viewer.isIsolating
        val living = model.aliveOn && !model.reducedMotion
        val welcome = !model.isEntering && !model.plotEditing && !model.gardenEditing && !model.houseEditing && !model.statisticsOpen && !model.restsSoon(nowMs)
        val moved = living && birds.update(model.sceneryClockMs(), o, welcome, roofStands, renderer.snowDepth)
        if (waving) birds.startleRidge()
        val flew = renderer.setBirds(birds.takeIf { living }, air, moved)
        if (birds.flushed != flushed) {
            flushed = birds.flushed
            val near = ear.near(birds.flushedX, 3f, birds.flushedZ)
            sound.sing(Song(BirdVoice.WINGS, flushed % BirdVoice.WINGS.variants, 0.20f * near, ear.pan(birds.flushedX, birds.flushedZ), 6_000f, 1f))
        }

        // What the house does. Nothing is worked out for a phone that is not to be heard.
        work.openings(openings, model.reducedMotion, nowMs, model::openedByHand)
        work.ground(site, nowMs)
        work.finishes(model.viewer.build, nowMs)
        if (!model.isWarming) work.lifts(lifts, nowMs)
        work.pieces(assemblies, roofs, nowMs)
        if (!model.isWarming) work.walls(walls, model.bricks, nowMs)
        val hand = model.manualRoof
        val roof: SceneObject? = if (waving) hand?.let(scene::objectById) ?: renderer.widestRoof else null
        val elapsed = if (!waving) NONE else if (hand != null) model.crests.elapsed(model.waveTime) else floatArrayOf(ripple * RoofRipple.DURATION_MS)
        work.waves(roof, elapsed, hand != null, o.cover > 1f, o.rain > 0f, nowMs)
        work.deck(model.deckRipple()?.heard(model.waveTime) ?: model.wayRipples().firstNotNullOfOrNull { it.heard(model.waveTime) }, o.rain > 0f, nowMs)
        renderer.clearing(model.waveTime).let { work.clearing(it?.first, it?.second ?: 0f, nowMs) }
        work.fence(renderer.fenceRising, nowMs)
        val session = model.gardenSession
        val held = session?.held
        hands.garden(session != null, held?.plant?.seed, session?.bed, session?.bed?.plants?.size ?: 0, nowMs, held?.plant?.let { ear.pan(it.x.toFloat(), it.z.toFloat()) } ?: 0f)
        val plot = model.plotSession
        hands.plot(plot != null, plot?.draft, plot?.settled, nowMs)
        // "Not here", "no room": the one word the editors say aloud.
        val said = session?.notice ?: plot?.notice
        if (said != told) { told = said; if (said in REFUSALS) touch(Touch.REFUSED) }

        // The world: looked at a few times a second, and only told when something is different.
        val since = nowMs - lastMixMs
        if (since in 0 until MIX_MS) return flew
        lastMixMs = nowMs
        val quiet = !outdoorsSeen || model.loaderCovering || model.houseResting || !sound.worldHeard
        if (quiet) {
            if (!mixedQuiet) { mixedQuiet = true; levels.clear(); sound.air(levels) }
            return flew
        }
        if (mixedQuiet || mixedFor !== o || mixedPose !== pose || mixedCovered != covered) {
            mixedQuiet = false; mixedFor = o; mixedPose = pose; mixedCovered = covered
            WorldAir.mix(o, ear, renderer.falls, air?.lawn ?: 18f, covered, levels)
            sound.air(levels)
        }
        // A song goes on from wherever its bird has flown to, and from wherever the camera has gone.
        singing?.let { if (nowMs - singingSince in 0 until SONG_MS) sound.aim(chorus.heard(it, ear)) else singing = null }
        if (!covered && !model.isEntering) chorus.step(o, ear, air?.lawn ?: 18f, since.coerceAtMost(1_000L)) { v -> if (living) birds.singer(v, ear.x, ear.y, ear.z) else null }
            ?.let { singing = it; singingSince = nowMs; sound.sing(it) }
        return flew
    }

    private var singing: Song? = null
    private var singingSince = 0L
    private var midFor = Vec3.ZERO
    private fun mid(x: Double, z: Double): Vec3 = midFor.takeIf { it.x == x && it.z == z } ?: Vec3(x, 0.0, z).also { midFor = it }

    /** The house has left the screen: nothing of it goes on being heard. */
    fun leave() {
        mixedQuiet = true
        levels.clear()
        sound.air(levels)
    }

    /** A gate or the garden's door was touched. */
    fun gate(move: GateMove?) { if (move != null) work.gate(move.car, move.opening, move.at, System.currentTimeMillis()) }

    /** A finger came down at [at] on the screen: a bird sitting there is gone before anything else happens. */
    fun scare(at: Offset, projection: SceneProjection, reach: Float) {
        val a = air ?: return
        for (seat in birds.seats()) {
            val p = projection.project(Vec3(a.centreX + seat.x.toDouble(), a.groundY + seat.y.toDouble() + 0.2, a.centreZ + seat.z.toDouble())) ?: continue
            if (kotlin.math.hypot(p.x - at.x, p.y - at.y) < reach) { birds.startle(seat.x, seat.z, 6f); return }
        }
    }

    fun close() = sound.close()

    private companion object {
        val NONE = FloatArray(0)
        const val EAR_MS = 90L
        const val MIX_MS = 220L
        /** No song is longer. */
        const val SONG_MS = 7_000L
        val REFUSALS = setOf(R.string.garden_no_room, R.string.garden_full, R.string.plot_limit_house, R.string.plot_limit_terrace,
            R.string.plot_limit_far, R.string.plot_limit_short, R.string.plot_limit_sharp, R.string.plot_limit_narrow, R.string.plot_limit_gate,
            R.string.plot_limit_gate_place, R.string.plot_limit_full, R.string.plot_limit_few)
    }
}

/** The thermometer near the house while the weather is followed live: the gauge's, or the airport's. */
private val ClimateSettings.celsius: Float? get() = if (live) rain?.celsius ?: report?.celsius else null

/** Heard while the app is in front, and not a moment longer. */
@Composable
internal fun SensesEffect(senses: HouseSenses) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, senses) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) senses.sound.resume() else if (event == Lifecycle.Event.ON_PAUSE) senses.sound.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); senses.sound.pause() }
    }
}
