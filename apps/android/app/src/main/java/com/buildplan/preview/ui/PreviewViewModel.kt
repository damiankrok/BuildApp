package com.buildplan.preview.ui

import com.buildplan.preview.BuildConfig
import com.buildplan.preview.presentation.FenceLine
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.LampTint
import com.buildplan.preview.presentation.LampLevels
import com.buildplan.preview.presentation.PlantBed
import com.buildplan.preview.presentation.PlantKind
import com.buildplan.preview.presentation.PlantShapes
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.Circuit

import android.app.Application
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buildplan.preview.camera.ContentFrame
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.camera.PoseAnimation
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.camera.ViewPreset
import com.buildplan.preview.edit.Delivered
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.edit.EngineHouseEditor
import com.buildplan.preview.edit.HouseEditor
import com.buildplan.preview.edit.HouseStage
import com.buildplan.preview.edit.NodeEngine
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.ScenePresentation
import com.buildplan.preview.render.HouseChange
import com.buildplan.preview.presentation.RoofBuild
import com.buildplan.preview.presentation.WallBricks
import com.buildplan.preview.render.RenderDiagnostics
import com.buildplan.preview.render.RenderSurfaceKind
import com.buildplan.preview.scene.DownloadedScenes
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneEntry
import com.buildplan.preview.scene.SceneLoadProblem
import com.buildplan.preview.scene.SceneLoadResult
import com.buildplan.preview.scene.SceneRepository
import com.buildplan.preview.scene.ViewerState
import com.buildplan.preview.scene.VisibilityMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ScreenState {
    data object Loading : ScreenState
    data class Ready(val scene: ModelScene) : ScreenState
    /** [message] is technical (for diagnostics); [problem], null for "no model at all", is what the owner is told. */
    /** [entry] is the house that failed to load, when one was asked for: the way to remove it. */
    data class Failed(val message: String, val problem: SceneLoadProblem?, val entry: SceneEntry? = null) : ScreenState
}

/**
 * Everything the viewport shows, held above the Activity so that an ordinary
 * rotation does not lose the camera, the style or the selection. The renderer
 * reads this every frame; nothing here knows about Filament.
 */
class PreviewViewModel(application: Application) : AndroidViewModel(application) {

    /** What was worked out of the houses, for the next start of the app; another version of the app makes its own. */
    private val keptHouses = com.buildplan.preview.presentation.KeptHouse(java.io.File(application.cacheDir, "house"),
        application.packageManager.getPackageInfo(application.packageName, 0).let { "${BuildConfig.VERSION_CODE} ${it.lastUpdateTime}" })
        .also { com.buildplan.preview.presentation.GroundTextures.store = it }
    private var keeping: Job? = null

    /** The house and the plot that stand, once nothing of them has changed for a while and nobody waits for anything. */
    private fun keepSoon() {
        keeping?.cancel()
        keeping = viewModelScope.launch {
            do kotlinx.coroutines.delay(KEEP_AFTER_MS) while (loaderCovering || busyWithHouse())
            val house = scene ?: return@launch
            val made = preparedPresentation(house) ?: return@launch
            val lot = garden
            withContext(Dispatchers.IO) { keptHouses.write(house, made, lot) }
        }
    }

    init { com.buildplan.preview.render.SeaBuffers.source = { application.assets.open(com.buildplan.preview.render.WorldStore.PATH) } }

    private val downloaded = DownloadedScenes(java.io.File(application.filesDir, "analyses"), edits = java.io.File(application.filesDir, EditFiles.DIR))

    /** What the owner edited, and the delivered models it starts from: shipped beside a bundled scene, or kept with an analysis. */
    private val editFiles = EditFiles(java.io.File(application.filesDir, EditFiles.DIR)) { key ->
        if (DownloadedScenes.isDownloadedKey(key)) downloaded.modelFile(key)?.inputStream()
        else try { application.assets.open("scenes/$key.model.json") } catch (e: java.io.FileNotFoundException) { null }
    }

    /** Bundled scenes first, in their exported order, then the analyses downloaded to this phone. */
    private val repository = SceneRepository(
        application.assets,
        downloaded,
        editFiles,
    )

    var scenes: List<SceneEntry> by mutableStateOf(repository.entries())
        private set

    /** The editor of the open house (docs/HOUSE_EDITING.md): the one door the editing screen uses. */
    val houseEditor: HouseEditor get() = editor

    /** Made when somebody first asks for it: a house that is only looked at needs no engine. */
    private val editorDelegate = lazy { EngineHouseEditor(viewModelScope, NodeEngine.of(application), editFiles, HouseOnScreen()) }
    private val editor by editorDelegate

    /** K1: the published room table of a shipped house (the cost targets), or null when it has none. */
    fun roomTable(key: String): com.buildplan.preview.costs.RoomTable? = repository.roomTable(key)

    /**
     * MARCOWKI-UI: the one house a clean start opens — the scene the exporter marked as the showcase — or null in a
     * build without one (then the first scene, as before).
     */
    /** The page the open house was read from; null for one drawn here. */
    val sourcePage: String? get() = scene?.key?.let(downloaded::find)?.sourceUrl?.let(::pageOf)

    val showcase: SceneEntry? get() = scenes.firstOrNull { it.showcase }

    /**
     * The houses of ordinary use, for the house menu: the showcase, then the analyses made on this phone. The scenes
     * shipped for development and review are not among them; they are listed apart, in [developmentScenes].
     */
    val houses: List<SceneEntry> get() = scenes.filter { !it.isDevelopment }

    /** The developer gallery: every scene shipped for development and review, in the exporter's order (MARCOWKI-UI). */
    val developmentScenes: List<SceneEntry> get() = scenes.filter { it.isDevelopment }

    /** Hide the scenes shipped in the APK (a launch extra for evidence of the no-house state), and show what is left. */
    fun hideBundled() {
        if (hidingBundled) return
        hidingBundled = true
        scenes = entries()
        loading?.cancel()
        scenes.firstOrNull()?.let { open(it, chosen = false) } ?: run { screen = ScreenState.Failed("no scene bundles in this build", null) }
    }

    private var hidingBundled = false

    var loadCycle by mutableStateOf(0)
        private set
    private val opening = com.buildplan.preview.render.OpeningTimes()
    var loadPercent by mutableStateOf(0)
        private set

    var screen by mutableStateOf<ScreenState>(ScreenState.Loading)
        private set

    var viewer by mutableStateOf(ViewerState())
        private set

    var pose by mutableStateOf(OrbitPose(com.buildplan.preview.math.Vec3.ZERO, com.buildplan.preview.math.Vec3.ZERO, 0.0, 0.0, 10.0))
        private set

    var camera: OrbitCamera = OrbitCamera(com.buildplan.preview.math.Bounds(com.buildplan.preview.math.Vec3.ZERO, com.buildplan.preview.math.Vec3.ZERO))
        private set

    /** Shortening or removing camera motion when the system asks for it. */
    var reducedMotion: Boolean = false

    var viewportHeightPx: Int = 1
        private set

    var viewportWidthPx: Int = 1
        private set

    /** The live backdrop requires a composited GPU surface on Android 12+.
     * Only older releases still allow the legacy surface comparison. */
    var renderSurfaceOverride: RenderSurfaceKind? = null
    val renderSurfaceKind: RenderSurfaceKind
        get() = if (android.os.Build.VERSION.SDK_INT >= 31) RenderSurfaceKind.TEXTURE_VIEW
            else renderSurfaceOverride ?: RenderSurfaceKind.DEFAULT

    /** The counters of the viewport on screen now, or null when no viewport is composed. */
    @Volatile var renderDiagnostics: RenderDiagnostics? = null

    /**
     * The viewport's edges the chrome covers at rest, in pixels. The renderer
     * frames the model inside what is left, every frame; read on the render
     * thread's callback, so a plain volatile rather than snapshot state.
     */
    @Volatile var contentInsets: ContentInsets = ContentInsets.NONE
        private set

    /** The chrome at rest (no sheet open): what "the whole house" is fitted to. */
    private var restInsets: ContentInsets = ContentInsets.NONE

    /** The home pose last computed; while the camera is still there, a new size or new chrome re-fits it. */
    private var home by mutableStateOf<OrbitPose?>(null)

    /** True while a finger turns, pans or zooms the model: the chrome steps back. */
    var manipulating by mutableStateOf(false)
        private set

    /**
     * The named view the camera stands at now — or is moving to — for the Widok row; null once the
     * camera was turned by hand or framed on an element, so the row never names a view that is not
     * on screen. Zoom and pan keep the direction, so they keep the name.
     */
    var shownView: ViewPreset? by mutableStateOf(ViewPreset.WHOLE)
        private set

    /** The aspect fits use: the free rectangle's, so the fitted house lands between the chrome whole. */
    private val fitAspect: Double get() = ContentFrame.fitAspect(viewportWidthPx, viewportHeightPx, restInsets)

    /** The free rectangle's spans, for the box fits of the whole house. */
    private val fitSpan: OrbitCamera.FitSpan get() = ContentFrame.fitSpan(viewportWidthPx, viewportHeightPx, restInsets)

    private var animation: Animation? = null
    private var lastTapAtMs = 0L
    private var lastTapObjectId: String? = null

    /** [onMotionClock]: timed by the frame clock ([motionClockMs]) instead of the wall clock — the entrance's flight. */
    private class Animation(val from: OrbitPose, val to: OrbitPose, val startedAtMs: Long, val durationMs: Long = PoseAnimation.durationFor(from, to), val onMotionClock: Boolean = false)

    val scene: ModelScene? get() = (screen as? ScreenState.Ready)?.scene

    val selected get() = scene?.objectById(viewer.selectedObjectId)

    /** The house the owner had open, kept across process death and cold starts (cycle 3, H-03). */
    private val prefs = application.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    private var stepsRead by mutableStateOf(prefs.getBoolean(STEPS_KEY, false))
    /** The five cards for whoever is here for the first time (1433): read, or put away. The menu brings them back. */
    var stepsSeen: Boolean
        get() = stepsRead
        set(seen) { stepsRead = seen; prefs.edit().putBoolean(STEPS_KEY, seen).apply() }

    internal var lightsOff by mutableStateOf(emptySet<Circuit>())
        private set

    internal var garden by mutableStateOf<Garden?>(null)
        private set
    internal var tint by mutableStateOf(LampTint.AMBER)
        private set
    private var landscaping: kotlinx.coroutines.Job? = null

    internal var lampLevels by mutableStateOf(LampLevels())
        private set

    internal fun adjustPower(outside: Boolean, value: Int) {
        val percent = value.coerceIn(0, 200)
        lampLevels = if (outside) lampLevels.copy(garden = percent) else lampLevels.copy(house = percent)
    }

    internal fun savePower() {
        val key = scene?.key ?: return
        prefs.edit().putInt("housePower.$key", lampLevels.house)
            .putInt("gardenPower.$key", lampLevels.garden).apply()
    }

    internal fun chooseTint(value: LampTint) {
        val key = scene?.key ?: return
        tint = value
        prefs.edit().putString("tint.$key", value.name).apply()
    }

    private var beforePlot: OrbitPose? by mutableStateOf(null)
    internal val plotEditing get() = beforePlot != null
    /** The draft and its history while the plot is edited. Here, so a turned phone keeps them. */
    internal var plotSession by mutableStateOf<PlotSession?>(null)
        private set
    private var plotBefore: Garden? = null
    private var plotWanted: Plot? = null

    internal fun beginPlot() {
        val lot = garden ?: return
        val house = scene ?: return
        if (plotEditing || gardenEditing || houseEditing || statisticsOpen || isEntering) return
        val now = System.currentTimeMillis()
        noteInteraction(now)
        beforePlot = poseAt(now)
        plotBefore = lot
        plotTurned = false
        plotSession = PlotSession(FenceLine(house), lot.spec,
            com.buildplan.preview.presentation.PlotMeasures.decode(prefs.getString("plotTyped."+house.key, null), lot.spec), editSnap)
        statisticsFrame = beforePlot!! to contentInsets
    }

    /** The magnet, one switch for the plot and for the house. */
    internal var editSnap: Boolean
        get() = prefs.getBoolean(SNAP_KEY, true)
        set(on) = prefs.edit().putBoolean(SNAP_KEY, on).apply()

    /** The house's handles go along a thing's own slope, or level and plumb. */
    internal var editLocal: Boolean
        get() = prefs.getBoolean(GIZMO_KEY, true)
        set(on) = prefs.edit().putBoolean(GIZMO_KEY, on).apply()

    /** Of the editing glass only its words stay. */
    internal var editFolded: Boolean
        get() = prefs.getBoolean(FOLD_KEY, false)
        set(on) = prefs.edit().putBoolean(FOLD_KEY, on).apply()

    /** The house is edited from above, a storey at a time; until the owner asks for that, whole and from outside (OWNER, 1442). */
    internal var editFlat: Boolean
        get() = prefs.getBoolean(FLAT_KEY, false)
        set(on) = prefs.edit().putBoolean(FLAT_KEY, on).apply()

    /** From above the house is drawn on paper, as a sketch (OWNER, 1444). */
    internal var editSketch: Boolean
        get() = prefs.getBoolean(SKETCH_KEY, true)
        set(on) = prefs.edit().putBoolean(SKETCH_KEY, on).apply()

    /** A house that was only just read or drawn is approved as a sketch before it is built; kept until that is done. */
    internal fun draft(key: String, what: com.buildplan.preview.ui.edit.Draft) = prefs.edit().putString("draft.$key", what.name).apply()

    private fun draftOf(key: String): com.buildplan.preview.ui.edit.Draft? =
        prefs.getString("draft.$key", null)?.let { kept -> com.buildplan.preview.ui.edit.Draft.entries.firstOrNull { it.name == kept } }

    /** The camera before the side of the house its front is chosen for. */
    internal fun lookAtSide(side: String) {
        val building = scene ?: return
        val yaw = com.buildplan.preview.ui.edit.EditPick.yawOf(side) ?: return
        val now = System.currentTimeMillis()
        noteInteraction(now)
        val from = poseAt(now)
        moveTo(camera.frameBox(from, building.bounds, yaw, SIDE_PITCH, ContentFrame.fitSpan(viewportWidthPx, viewportHeightPx, contentInsets)), now)
    }

    /** The storey that lies open while it is edited from above; null: the house is whole. */
    private var above by mutableStateOf<String?>(null)
    private var beforeAbove: OrbitPose? = null
    /** The camera was moved by hand since it came to stand over the house. */
    private var aboveMoved = false

    /**
     * The camera over the open storey [levelId], in what [insets] leave free; null: the roof and the storeys come back and
     * so does the camera. The storeys lie over one another: from one to the next the picture stays where it is.
     */
    internal fun lookDown(levelId: String?, insets: ContentInsets, again: Boolean = false) {
        val scene = scene ?: return
        val now = System.currentTimeMillis()
        val was = above
        if (levelId == null) {
            if (was == null) return
            above = null
            aimExposure(scene, null)
            beforeAbove?.let { moveTo(it, now, com.buildplan.preview.presentation.StoreyExposure.DURATION_MS, onMotionClock = true) }
            beforeAbove = null
            return
        }
        val level = scene.levels.firstOrNull { it.id == levelId } ?: return
        val from = poseAt(now)
        if (was == null) { beforeAbove = from; aboveMoved = false; visitingRoomId = null; shownView = null }
        above = levelId
        if (was != levelId) aimExposure(scene, levelId)
        if (again) aboveMoved = false
        if (aboveMoved) {
            val rise = level.elevation - (scene.levels.firstOrNull { it.id == was }?.elevation ?: level.elevation)
            if (rise != 0.0) moveTo(from.copy(focus = from.focus + com.buildplan.preview.math.Vec3.UP * rise), now, ABOVE_STEP_MS)
            return
        }
        moveTo(camera.overStorey(from, com.buildplan.preview.ui.StoreyCut.footprint(scene, level.elevation), ContentFrame.fitSpan(viewportWidthPx, viewportHeightPx, insets)), now,
            if (was == null) com.buildplan.preview.presentation.StoreyExposure.DURATION_MS else ABOVE_STEP_MS, onMotionClock = true)
    }

    /** Fingers move the picture under the camera over the storey: never turned, never lost from sight. */
    internal fun slideAbove(dx: Float, dy: Float, factor: Double, x: Float, y: Float) {
        val scene = scene ?: return
        if (above == null) return
        aboveMoved = true
        if (factor != 1.0) zoomAt(factor, x, y)
        pan(dx.toDouble(), dy.toDouble())
        val b = scene.bounds
        val t = pose.target
        val kept = com.buildplan.preview.math.Vec3(t.x.coerceIn(b.min.x, b.max.x), t.y, t.z.coerceIn(b.min.z, b.max.z))
        pose = pose.copy(pan = pose.pan + (kept - t), distance = pose.distance.coerceIn(ABOVE_NEAREST_M, maxOf(b.radius * ABOVE_FARTHEST, ABOVE_NEAREST_M)))
    }

    /** The height [id] is cut at on the open storey, as the renderer cuts it; null: it stands whole. */
    internal fun cutOf(id: String): Double? {
        val scene = scene ?: return null
        val o = scene.objectById(id) ?: return null
        val level = above ?: return null
        return (if (opensLowest(scene, level)) o.storey?.at else null) ?: o.standing?.takeIf { it.roofId in exposure.lifted }?.at
    }

    private fun opensLowest(scene: ModelScene, level: String): Boolean = scene.levels.size > 1 && level == scene.groundLevelId

    /** The camera has come to stand over the open storey: from here on a finger works on it. */
    internal val overStorey: Boolean get() = above != null && (statisticsFrame?.first ?: pose).pitchDeg > OrbitCamera.OVER_PITCH - 0.5

    /** What the finger makes of the open storey, and how far the thing in hand has gone. */
    internal fun liveHouse(): com.buildplan.preview.presentation.LiveHouse? = houseEdit?.session?.live?.takeIf { it.of === scene }
    internal fun liveGone(): com.buildplan.preview.math.Vec3 = houseEdit?.session?.gone ?: com.buildplan.preview.math.Vec3.ZERO

    internal fun choosePlotSnap(on: Boolean) {
        plotSession?.chooseSnapping(on)
        editSnap = on
    }

    /** Turned by hand while the plot is edited: from then on the camera is the owner's. */
    private var plotTurned = false

    /** [low]: seen from a lower eye, for the land rises and falls there. */
    internal fun framePlot(fenced: Plot, insets: ContentInsets, low: Boolean = false) {
        if (plotTurned) return
        val c = scene?.site?.center ?: return
        val y = garden?.scenery?.groundY ?: return
        val spec = fenced.land
        val box = com.buildplan.preview.math.Bounds(
            com.buildplan.preview.math.Vec3(c.x-spec.west, y, c.z-spec.rear),
            com.buildplan.preview.math.Vec3(c.x+spec.east, y+1.6, c.z+spec.front))
        val span = ContentFrame.fitSpan(viewportWidthPx, viewportHeightPx, insets)
        val target = camera.frameBox(beforePlot ?: return, box, if (low) 24.0 else 0.0, if (low) 36.0 else 64.0, span, margin = if (low) 1.0 else 1.32)
        moveTo(target, System.currentTimeMillis(), 340L)
    }

    internal fun endPlot(spec: Plot? = null) {
        val saved = beforePlot ?: return
        val typed = plotSession?.typed.orEmpty()
        beforePlot = null
        plotSession = null
        statisticsFrame = null
        if (spec != null) {
            if (!viewer.presentation.showsScenery) setPresentation(PresentationMode.CINEMATIC)
            scene?.let { prefs.edit().putString("plot."+it.key, spec.encode())
                .putString("plotTyped."+it.key, com.buildplan.preview.presentation.PlotMeasures.encode(typed)).apply() }
        }
        (spec ?: plotBefore?.spec)?.let(::landscape)
        moveTo(saved, System.currentTimeMillis())
    }

    /** The visit to the house editor (1418). Here, so a turned phone keeps it. */
    internal var houseEdit by mutableStateOf<com.buildplan.preview.ui.edit.HouseEdit?>(null)
        private set
    internal val houseEditing get() = houseEdit != null

    /**
     * Edit the house, with [target] in hand when it was held; [part]: a part of that wall is to be set off where the finger
     * was. The camera stays the owner's.
     */
    internal fun beginHouseEdit(target: String? = null, part: Boolean = false, draft: com.buildplan.preview.ui.edit.Draft? = null): Boolean {
        val house = scene ?: return false
        if (plotEditing || gardenEditing || houseEditing || statisticsOpen || isEntering) return false
        val now = System.currentTimeMillis()
        noteInteraction(now)
        val spot = heldSpot.takeIf { heldAt != null }
        clearSelection()
        // The handles are drawn with the very pose the renderer uses, for as long as the editor stands.
        statisticsFrame = poseAt(now) to contentInsets
        houseEditor.open(house)
        houseEdit = com.buildplan.preview.ui.edit.HouseEdit(houseEditor, viewModelScope, this, target, draft).also { if (draft == com.buildplan.preview.ui.edit.Draft.FRONT) { it.session.front(com.buildplan.preview.ui.edit.EditPick.FRONT_SIDE) }; if (target != null) { it.session.choose(target, spot); if (part) it.session.shapes() } }
        return true
    }

    internal fun endHouseEdit() {
        val visit = houseEdit ?: return
        houseEdit = null
        lookDown(null, contentInsets)
        // Opened again at once, the engine stays.
        visit.session.close { if (!houseEditing) houseEditor.close() }
        releaseStatistics()
        // Approved: now it is built, from the ground up.
        if (visit.session.draft != null) scene?.let {
            prefs.edit().remove("draft."+it.key).apply()
            replayEntrance(System.currentTimeMillis())
        }
    }

    private var beforeGarden: OrbitPose? = null
    /** The garden while it is edited. Here, so a turned phone keeps it. */
    internal var gardenSession by mutableStateOf<GardenSession?>(null)
        private set
    internal val gardenEditing get() = gardenSession != null
    /** What grows on the plot now, saved or not. */
    internal val plants get() = gardenSession?.bed ?: garden?.plants

    /** Open the garden, with a plant chosen when the hold was on one. One editor at a time, and none during the entrance. */
    internal fun beginGarden(seed: Int? = null): Boolean {
        val lot = garden ?: return false
        if (plotEditing || gardenEditing || houseEditing || statisticsOpen || isEntering) return false
        val now = System.currentTimeMillis()
        noteInteraction(now)
        beforeGarden = poseAt(now)
        gardenSession = GardenSession(lot.ground, lot.plants, lot.scenery.planting).also { it.choose(seed) }
        // Every model of the palette, so a plant is there the moment it is pulled out.
        viewModelScope.launch(Dispatchers.Default) {
            for (kind in PlantKind.entries) for (v in 0 until PlantShapes.VARIANTS) PlantShapes.of(kind, v)
        }
        return true
    }

    /** The whole plot from above, from the side the owner was looking from. */
    internal fun frameGarden(insets: ContentInsets) {
        val lot = garden ?: return
        val from = beforeGarden ?: return
        val c = lot.scenery
        val box = com.buildplan.preview.math.Bounds(
            com.buildplan.preview.math.Vec3(c.centreX-lot.spec.land.west, c.groundY, c.centreZ-lot.spec.land.rear),
            com.buildplan.preview.math.Vec3(c.centreX+lot.spec.land.east, c.groundY+1.6, c.centreZ+lot.spec.land.front))
        val span = ContentFrame.fitSpan(viewportWidthPx, viewportHeightPx, insets)
        moveTo(camera.frameBox(from, box, from.yawDeg, 56.0, span, margin = 1.04), System.currentTimeMillis(), 620L)
    }

    internal fun endGarden(save: Boolean) {
        val session = gardenSession ?: return
        val lot = garden
        val house = scene
        gardenSession = null
        if (save && lot != null && house != null && session.bed != lot.plants) {
            lot.plant(session.bed)
            val key = "garden1."+house.key
            // The automatic planting is saved as nothing, so it goes on fitting itself to the plot.
            prefs.edit().run { if (session.isWild) remove(key) else putString(key, session.bed.encode()) }.apply()
            viewModelScope.launch(Dispatchers.Default) { lot.relight(house); lot.mow(house) }
        }
        beforeGarden?.let { moveTo(it, System.currentTimeMillis()) }
        beforeGarden = null
    }

    private fun savedPlants(house: ModelScene) = prefs.getString("garden1."+house.key, null)

    /**
     * Lawn, fence and island for [spec], built off the main thread. While one build runs only the newest wish waits,
     * and a result that is no longer wanted is never shown. The editor asks when a finger lifts, not while it drags.
     */
    internal fun landscape(spec: Plot) {
        val house = scene ?: return
        plotWanted = spec
        if (landscaping?.isActive == true) return
        landscaping = viewModelScope.launch {
            while (true) {
                val next = plotWanted ?: break
                plotWanted = null
                if (garden?.spec == next) continue
                val result = plotBefore?.takeIf { it.spec == next } ?: withContext(Dispatchers.Default) { Garden.build(house, next, saved = PlantBed.decode(savedPlants(house))) } ?: continue
                if (house !== scene) break
                if (plotWanted == null) { garden = result; keepSoon() }
            }
            if (!plotEditing) plotBefore = null
        }
    }

    internal val lightGroups: List<Circuit>
        get() = garden?.let { it.exterior.circuits + Circuit.FENCE }
            ?: scene?.let { preparedPresentation(it)?.exterior?.circuits }.orEmpty()

    internal fun switchLights(off: Set<Circuit>) {
        val key = scene?.key ?: return
        lightsOff = off
        prefs.edit().putStringSet("exterior.$key", off.mapTo(mutableSetOf()) { it.name }).apply()
    }

    internal fun toggleLight(group: Circuit) {
        if (group !in lightGroups) return
        switchLights(if (group in lightsOff) lightsOff - group else lightsOff + group)
        senses.touch(Touch.SWITCH)
        lastTapObjectId = null
        noteInteraction(System.currentTimeMillis())
    }

    /** The birds round the house, and everything that is heard of it. */
    internal val senses = HouseSenses(application, prefs, viewModelScope)

    internal val climate = ClimateSettings(prefs) { application.assets.open("weather/gauges.txt").bufferedReader().use { it.readText() } }

    private suspend fun prepareSky(
        weather: com.buildplan.preview.presentation.HouseWeather,
        mode: PresentationMode = viewer.presentation,
        effects: com.buildplan.preview.presentation.EffectsQuality = viewer.effects,
    ) {
        if (mode != PresentationMode.CINEMATIC) return
        val volume = com.buildplan.preview.presentation.CinematicLook.look(effects, weather).volume ?: return
        withContext(Dispatchers.Default) {
            // The cloud deck, the rocks in it and their pictures are generated and packed here, never on the UI thread.
            com.buildplan.preview.render.SeaBuffers.warm()
            com.buildplan.preview.render.BackdropPixels.of(volume)
            com.buildplan.preview.render.SkyLight.of(volume)
        }
    }

    /** The cinematic look's heavy numbers, computed ahead of a likely choice; a second call finds them ready. */
    fun warmCinematic() {
        viewModelScope.launch { prepareSky(viewer.weather, PresentationMode.CINEMATIC) }
    }

    internal suspend fun applyWeather(next: com.buildplan.preview.presentation.HouseWeather) {
        if (next == viewer.weather) return
        prepareSky(next)
        viewer = viewer.copy(weather = next)
    }

    init {
        // Up to 1412 a long press on the logo hid the costs and the house list for good. Forget it on every phone.
        prefs.edit().remove(KEY_GUEST).remove(KEY_STATISTICS_LAYOUT).apply()
        // 1420 (OWNER): every start is the same picture, so what was looked at last is not kept.
        prefs.edit().remove("look").apply()
        climate.sunnyNoon()
        viewer = viewer.copy(
            grid = prefs.getBoolean(KEY_GRID, false),
            weather = climate.resolved(java.time.Instant.now()),
            presentation = StartLook.LOOK,
            effects = StartEffects.of(prefs.getString(KEY_EFFECTS, null), lowRamDevice()),
        )
        (StartChoice.of(scenes, lastChosen()))?.let { open(it, chosen = false) }
            ?: run { screen = ScreenState.Failed("no scene bundles in this build", null) }
    }

    /** The house last chosen, while the list still has it. */
    private fun lastChosenIfListed(): String? = prefs.getString(KEY_LAST_CHOSEN, null)?.takeIf { key -> scenes.any { it.key == key } }

    /**
     * The house the owner last CHOSE (MARCOWKI-UI). Up to APK 1354 the app remembered every house it opened, its own
     * automatic first one included, so an untouched install remembers the first scene of that build's list — an
     * experimental model the owner never picked. That older record is trusted only when it names an analysis made on
     * this phone, which the owner necessarily chose; any other is dropped, and the showcase opens instead.
     */
    private fun lastChosen(): String? {
        prefs.getString(KEY_LAST_CHOSEN, null)?.let { return it }
        val legacy = prefs.getString(KEY_LAST_OPEN_LEGACY, null) ?: return null
        val kept = legacy.takeIf { key -> scenes.any { it.key == key && it.source == com.buildplan.preview.scene.SceneSourceKind.DOWNLOADED } }
        prefs.edit().remove(KEY_LAST_OPEN_LEGACY).apply { if (kept != null) putString(KEY_LAST_CHOSEN, kept) }.apply()
        return kept
    }

    /**
     * Re-read the scene list (an analysis was downloaded or deleted). If the
     * open scene was a downloaded one that is gone now, fall back to the
     * first scene rather than keep showing something the list no longer has.
     */
    fun refreshScenes() {
        scenes = entries()
        // The house on screen — open, or failed to open — that the list no longer has (deleted): the start rule again.
        val openKey = scene?.key ?: (screen as? ScreenState.Failed)?.entry?.key ?: return
        if (scenes.none { it.key == openKey }) StartChoice.of(scenes, lastChosenIfListed())?.let { open(it, chosen = false) }
    }

    /** Open the scene with this key, if the list has it: the owner's choice, remembered for the next start. */
    fun openKey(key: String): Boolean {
        val entry = scenes.firstOrNull { it.key == key } ?: return false
        open(entry, chosen = true)
        return true
    }

    /**
     * Open a scene. Reading, hashing and parsing a bundle takes the main thread
     * long enough to freeze a frame, so it runs on a background thread while
     * the screens say "Wczytywanie"; a later open replaces an unfinished one.
     */
    fun open(entry: SceneEntry, chosen: Boolean = true) {
        closeStatistics(System.currentTimeMillis())
        if (editorDelegate.isInitialized()) editor.close()
        dropSwap()
        delivered = null
        loading?.cancel()
        loadCycle += 1
        val cycle = loadCycle
        loadPercent = 0
        opening.begin()
        screen = ScreenState.Loading
        loading = viewModelScope.launch {
            // What every plot is painted from, beside the reading of the house: it is there when the plot asks for it.
            viewModelScope.launch(Dispatchers.Default) { com.buildplan.preview.presentation.GroundTextures.warm() }
            val result = withContext(Dispatchers.Default) { repository.open(entry) }
            if (result is SceneLoadResult.Ok) {
                loadPercent = 16
                opening.step("read")
                val house = result.scene
                val presentation = withContext(Dispatchers.Default) {
                    com.buildplan.preview.render.SeaBuffers.warm()
                    com.buildplan.preview.render.IslandBuffers.prepare(house, prefs.getString("plot."+house.key, null))
                    com.buildplan.preview.presentation.ScenePresentation.kept(house, keptHouses, savedPlants = savedPlants(house),
                        savedPlot = prefs.getString("plot."+house.key, null)) { percent ->
                        viewModelScope.launch {
                            // The derivation counts from 23 to 84 of its own; the picture's half of the work comes after it.
                            val at = 16 + (percent - 23).coerceIn(0, 61) * 44 / 61
                            if (loadCycle == cycle && at > loadPercent) loadPercent = at
                        }
                    }
                }
                prepared = house to presentation
                loadPercent = 60
                opening.step("derived")
                prepareSky(viewer.weather)
                loadPercent = 66
                opening.step("sky")
            }
            show(result, entry, chosen)
        }
    }

    /** The presentation derived while [ModelScene] was loading, for that very scene, or null (then the renderer derives it). */
    @Volatile private var prepared: Pair<ModelScene, com.buildplan.preview.presentation.ScenePresentation>? = null

    fun preparedPresentation(scene: ModelScene): com.buildplan.preview.presentation.ScenePresentation? =
        prepared?.takeIf { it.first === scene }?.second

    private var loading: Job? = null

    private fun entries(): List<SceneEntry> =
        repository.entries().let { all -> if (hidingBundled) all.filter { it.source == com.buildplan.preview.scene.SceneSourceKind.DOWNLOADED } else all }

    private fun show(result: SceneLoadResult, entry: SceneEntry, chosen: Boolean) {
        when (result) {
            is SceneLoadResult.Failed -> screen = ScreenState.Failed(result.message, result.problem, entry)
            is SceneLoadResult.Ok -> {
                val model = result.scene
                delivered = result.edited ?: Delivered.of(model)
                standsEdited = result.edited != null
                // Only a house the owner chose is remembered: the app's own pick at start is not a choice (MARCOWKI-UI).
                if (chosen) prefs.edit().putString(KEY_LAST_CHOSEN, entry.key).apply()
                framePoints = model.objects.filter { it.hasGeometry && !it.bounds.isEmpty }.flatMap { it.bounds.corners() }
                camera = OrbitCamera(model.bounds, hull = framePoints)
                pose = camera.home(fitSpan).also { home = it }
                lastFit = null
                turning = false
                gliding = false
                fingerDown = false
                lastInteractionMs = System.currentTimeMillis()
                fitted = null
                // Selection, isolation and layers name objects of the old
                // model and start over; the style and the presentation mode
                // are how the viewer draws, not part of the model, so they
                // carry across a model switch.
                viewer = ViewerState(style = viewer.style, presentation = viewer.presentation, grid = viewer.grid, effects = viewer.effects, weather = viewer.weather)
                waitingForProgress = viewer.withConstruction(emptySet())
                gpuReady = false
                beforePlot = null
                beforeGarden = null
                gardenSession = null
                plotSession = null
                plotBefore = null
                plotWanted = null
                manualRoof = null; deck = null
                // The doors and windows that open in this model start closed.
                val motions = preparedPresentation(model)?.motions ?: com.buildplan.preview.presentation.OpeningMotion.allOf(model)
                operable = motions.keys
                twoWay = motions.filterValues { it.hasAlternate }.keys
                openedSecondWay.clear()
                openings.clear()
                settledOpenings = null
                ambientCandidates = com.buildplan.preview.presentation.AmbientOpenings.candidates(
                    motions.keys.filter { it != com.buildplan.preview.presentation.AtticStory.STAIR_ID }.associateWith { id -> model.objectById(id)?.parts?.map { it.part }.orEmpty() },
                )
                entrance = null
                entrancePending = null
                speckLifts = emptyMap()
                assemblies.clear()
                pieceRuns.clear()
                roofBuilds.clear()
                forgetWalls()
                exposure.clear()
                above = null
                beforeAbove = null
                insetFlight = null
                contentInsets = chromeInsets
                visitingRoomId = null
                loadRoomNames(model.key)
                landscaping?.cancel()
                garden = preparedPresentation(model)?.garden
                keepSoon()
                lampLevels = LampLevels(
                    prefs.getInt("housePower."+model.key, 100).coerceIn(0, 200),
                    prefs.getInt("gardenPower."+model.key, 100).coerceIn(0, 200),
                )
                val savedTint = prefs.getString("tint."+model.key, null)
                tint = LampTint.entries.firstOrNull { it.name == savedTint } ?: LampTint.AMBER
                val disabled = prefs.getStringSet("exterior.${model.key}", emptySet()).orEmpty()
                lightsOff = Circuit.entries.filterTo(mutableSetOf()) { it.name in disabled }
                lifts.clear()
                liftSeen = null
                liftViewer = null
                aliveClockMs = 0L
                gardenClock.reset()
                stopSway(System.currentTimeMillis())
                shownView = ViewPreset.WHOLE
                animation = null
                loadPercent = 70
                screen = ScreenState.Ready(model)
                // SHAPE-LIVE-01: a reading's "show in the model" opened this scene to select that element
                pendingSelection?.let { id -> if (model.objectById(id) != null) choose(id, System.currentTimeMillis()) }
                pendingSelection = null
                if (result.replay) editor.replay(model)
            }
        }
    }

    // -----------------------------------------------------------------------
    // An edited house in place of the one before it (docs/HOUSE_EDITING.md)
    // -----------------------------------------------------------------------

    /** What the open house was delivered as; null while none is open. */
    private var delivered: Delivered? = null
    private var standsEdited = false

    /** The open house as it was delivered, when it has been edited since; null when it stands as delivered. */
    internal suspend fun deliveredHouse(): ModelScene? {
        val entry = scene?.takeIf { standsEdited }?.let { now -> scenes.firstOrNull { it.key == now.key } } ?: return null
        return withContext(Dispatchers.Default) { (repository.load(entry) as? SceneLoadResult.Ok)?.scene }
    }

    /** The next version of the open house: everything of it is worked out, it is only not on the GPU yet. */
    internal class HouseSwap(val change: HouseChange, val follow: () -> Unit) {
        /** True once it stands, or there is no longer a house to change. */
        val done = kotlinx.coroutines.CompletableDeferred<Boolean>()
    }

    /** Read by the frame loop, which puts it on the GPU a few milliseconds a frame and then calls [exchange]. */
    internal var houseSwap: HouseSwap? = null
        private set

    /** The costs and the progress, which go over to the next version in the frame it appears: prepared off the frame, done in it. */
    internal var houseFollower: (suspend (ModelScene) -> (() -> Unit))? = null

    private fun dropSwap() {
        houseSwap?.done?.complete(true)
        houseSwap = null
        swapTakes = emptySet()
    }

    private inner class HouseOnScreen : HouseStage {
        override fun delivered(key: String): Delivered? = delivered?.takeIf { scene?.key == key }
        override fun standsEdited(key: String): Boolean = scene?.key == key && standsEdited

        override suspend fun present(key: String, scene: java.io.File?): Boolean {
            val origin = delivered(key) ?: return true
            val entry = scenes.firstOrNull { it.key == key } ?: return true
            val next = withContext(Dispatchers.Default) {
                if (scene != null) repository.edited(entry, scene, origin) else (repository.load(entry) as? SceneLoadResult.Ok)?.scene
            } ?: return false
            return stand(next, edited = scene != null)
        }
    }

    /**
     * Put [next], another version of the open house, where it stands. Everything heavy is done here off the main
     * thread; the frame loop uploads what is new and calls [exchange] for the frame it changes in. True once it stands.
     */
    private suspend fun stand(next: ModelScene, edited: Boolean): Boolean {
        while (scene?.key == next.key && busyWithHouse()) kotlinx.coroutines.delay(40)
        val from = scene?.takeIf { it.key == next.key } ?: return true
        val before = preparedPresentation(from)
        val grown = garden
        val plot = prefs.getString("plot."+next.key, null)
        val (change, follow) = kotlinx.coroutines.coroutineScope {
            val followed = async { houseFollower?.invoke(next) }
            withContext(Dispatchers.Default) {
                HouseChange(from, before ?: ScenePresentation.of(from, savedPlot = plot, savedPlants = savedPlants(from)),
                    next, before?.let { ScenePresentation.repainted(it, from, next, grown) } ?: ScenePresentation.of(next, savedPlot = plot, savedPlants = savedPlants(next)))
            } to (followed.await() ?: {})
        }
        if (scene !== from) return scene?.key != next.key
        val swap = HouseSwap(change, follow)
        dropSwap()
        houseSwap = swap
        // Nobody draws (the app is out of sight, another page covers the house): the next picture is of the new one anyway.
        val drawn = renderDiagnostics?.takeIf { it.resumed && it.swapChainAlive } != null
        val patience = (SWAP_WAIT_MS / flowPace.coerceIn(0.01, 1.0)).toLong()
        if (!drawn || kotlinx.coroutines.withTimeoutOrNull(patience) { swap.done.await() } == null) exchange(swap)
        if (scene === next) standsEdited = edited
        return swap.done.await()
    }

    /** The owner is in the middle of something the house must hold still for. A change they asked for themselves never meets this. */
    private fun busyWithHouse(): Boolean = plotEditing || gardenEditing || statisticsOpen ||
        renderDiagnostics?.resumed == true && (isEntering || loaderCovering || !gpuReady || waitingForProgress != null)

    /**
     * The new house for the old one, everywhere at once, in one frame of the main thread. Whatever belongs to the
     * house's surroundings or to the one who looks at it is left as it is: the camera, the layers, the look, the
     * weather, the lamps, the plot and what grows on it, what is selected and which doors stand open. False when
     * [swap] is not wanted any more.
     */
    internal fun exchange(swap: HouseSwap): Boolean {
        if (houseSwap !== swap) return false
        houseSwap = null
        val next = swap.change.scene
        if (scene !== swap.change.from) {
            swap.done.complete(true)
            return false
        }
        val now = System.currentTimeMillis()
        val atHome = home != null && (animation?.to ?: pose) == home
        framePoints = next.objects.filter { it.hasGeometry && !it.bounds.isEmpty }.flatMap { it.bounds.corners() }
        camera = OrbitCamera(next.bounds, hull = framePoints)
        // Standing at home it goes on standing where it is; only the next refit is to the new house.
        if (!atHome) home = camera.home(fitSpan)
        fitCheck = null
        prepared = next to swap.change.presentation
        viewer = viewer.on(next)
        if (visitingRoomId != null && next.objectById(visitingRoomId) == null) leaveRoom(now)
        val motions = swap.change.presentation.motions
        operable = motions.keys
        twoWay = motions.filterValues { it.hasAlternate }.keys
        openings.keys.retainAll(motions.keys)
        openedSecondWay.keys.retainAll(motions.keys)
        settledOpenings = null
        ambientCandidates = com.buildplan.preview.presentation.AmbientOpenings.candidates(
            motions.keys.filter { it != com.buildplan.preview.presentation.AtticStory.STAIR_ID }.associateWith { id -> next.objectById(id)?.parts?.map { it.part }.orEmpty() },
        )
        manualRoof = manualRoof?.takeIf { next.objectById(it) != null }
        // The new house stands: nothing of it flies in, and what was on its way is there.
        lifts.clear(); assemblies.clear(); pieceRuns.clear(); roofBuilds.clear(); forgetWalls()
        liftSeen = null
        liftViewer = null
        statisticsView = null
        above?.let { level ->
            // The new house stands open at the same storey, without a movement.
            if (next.levels.none { it.id == level }) above = null
            exposure.stand(if (above == null) emptySet() else StoreyCut.liftedOff(next, level))
        }
        garden = swap.change.presentation.garden
        keepSoon()
        screen = ScreenState.Ready(next)
        relaid(swap.change.from, next)
        // The thing let go of settles into its place, whatever came along.
        houseEdit?.session?.let { s ->
            val hand = s.chosen?.takeIf { s.settling != null }
            if (!flowStill) { flowStep(); hand?.let(houseFlow::land) }
            val fresh = next.objects.filter { it.hasGeometry && swap.change.from.objectById(it.id) == null }
            senses.set((listOfNotNull(hand?.let(next::objectById)) + fresh).take(MOST_SOUNDS))
        }
        swap.follow()
        swap.done.complete(true)
        return true
    }

    // OWNER (1437): the house goes softly from one shape to the next while it is edited (presentation.HouseFlow)
    private val houseFlow = com.buildplan.preview.presentation.HouseFlow()
    private var flowClock = 0L

    /** How fast the house goes from shape to shape; a device test slows it down to see it on the way. */
    internal var flowPace = 1.0
    /** The device asks for no motion; a test that holds the house on its way has asked for some. */
    private val flowStill get() = reducedMotion && flowPace == 1.0
    private var swapSeen: Pair<HouseSwap, Long>? = null
    private var swapTakes: Set<String> = emptySet()

    /** Counts the frames in which something of the house is on its way: read by what is drawn over the house and goes with it. */
    var flowPulse by mutableIntStateOf(0)
        private set

    private fun flowStep() {
        val house = scene
        if (house == null || isEntering) return houseFlow.clear()
        val session = houseEdit?.session
        val live = liveHouse()
        val ms = (motionClockMs - flowClock).coerceIn(0L, 64L)
        flowClock = motionClockMs
        houseFlow.aim(house, live, liveGone(), session?.parting.orEmpty() + swapTakes, flat = above != null)
        if (!houseFlow.running) return
        if (flowStill) houseFlow.arrive() else houseFlow.step(ms * flowPace, held = session?.hold != null)
        flowPulse += 1
    }

    /** Where a coat of paint just chosen begins: under the finger that chose the wall, or in the middle of it. */
    internal fun paintFrom(): com.buildplan.preview.math.Vec3? = if (flowStill) null else houseEdit?.session?.let { s ->
        s.touchedAt ?: s.chosen?.let { scene?.objectById(it)?.bounds?.takeIf { b -> !b.isEmpty }?.center }
    }

    /** Where the solid [o] made for the finger is seen. */
    internal fun liveAt(o: com.buildplan.preview.scene.SceneObject): com.buildplan.preview.presentation.Stretch? = houseFlow.stretch(o.id, o.bounds)

    /** The box the thing [id] is seen in while it is on its way or under a finger; null: it stands. Read with [flowPulse]. */
    internal fun seenIn(id: String): com.buildplan.preview.math.Bounds? = houseFlow.seen(id)

    /** How far the middle of [id] is from where it will come to rest. */
    internal fun drift(id: String?): com.buildplan.preview.math.Vec3 {
        val box = id?.let(houseFlow::seen) ?: return com.buildplan.preview.math.Vec3.ZERO
        return scene?.objectById(id)?.let { box.center - it.bounds.center } ?: com.buildplan.preview.math.Vec3.ZERO
    }

    /** The next house is on the GPU; it waits only for what goes away with this one to be gone. */
    internal fun swapDue(swap: HouseSwap): Boolean {
        val since = swapSeen?.takeIf { it.first === swap }?.second ?: motionClockMs.also {
            swapSeen = swap to it
            swapTakes = if (flowStill) emptySet() else com.buildplan.preview.presentation.HouseFlow.leavers(swap.change.from, swap.change.scene)
        }
        if (swapTakes.isNotEmpty() && !houseFlow.gone(swapTakes) && (motionClockMs - since) * flowPace < LEAVE_MS) return false
        swapSeen = null
        swapTakes = emptySet()
        return true
    }

    /** OWNER (1436): a roof that has another covering is laid with it before the eyes of whoever chose it; its timber stands. */
    private fun relaid(from: ModelScene, to: ModelScene) {
        if (reducedMotion || above != null || !viewer.presentation.showsRoofCover) return
        for (o in to.objects) {
            val was = from.objectById(o.id) ?: continue
            val cover = com.buildplan.preview.presentation.RoofCover
            if (o.parts.none { it.part in cover.COVERED_PARTS } || cover.materialOf(was, from)?.finishClass == cover.materialOf(o, to)?.finishClass) continue
            if (prepared?.second?.coverByObject?.containsKey(o.id) != true) continue
            roofBuilds[o.id] = motionClockMs - com.buildplan.preview.presentation.RoofBuild.TILES_FROM_MS
            coveredRoofs = coveredRoofs + o.id
        }
    }

    private val lifecycle = object : android.app.Application.ActivityLifecycleCallbacks, android.content.ComponentCallbacks2 {
        private var started = 0
        override fun onActivityStarted(activity: android.app.Activity) { started++; if (editorDelegate.isInitialized()) editor.show() }
        // The activity this view model was made in had started before anybody counted.
        override fun onActivityStopped(activity: android.app.Activity) { started = maxOf(started - 1, 0); if (started == 0 && editorDelegate.isInitialized()) editor.hide() }
        override fun onActivityCreated(activity: android.app.Activity, state: android.os.Bundle?) = Unit
        override fun onActivityResumed(activity: android.app.Activity) = Unit
        override fun onActivityPaused(activity: android.app.Activity) = Unit
        override fun onActivitySaveInstanceState(activity: android.app.Activity, state: android.os.Bundle) = Unit
        override fun onActivityDestroyed(activity: android.app.Activity) = Unit
        override fun onConfigurationChanged(config: android.content.res.Configuration) = Unit
        @Deprecated("Deprecated in Java") override fun onLowMemory() { if (editorDelegate.isInitialized()) editor.rest() }
        override fun onTrimMemory(level: Int) { if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && editorDelegate.isInitialized()) editor.rest() }
    }

    init {
        application.registerActivityLifecycleCallbacks(lifecycle)
        application.registerComponentCallbacks(lifecycle)
    }

    override fun onCleared() {
        getApplication<Application>().run { unregisterActivityLifecycleCallbacks(lifecycle); unregisterComponentCallbacks(lifecycle) }
        if (editorDelegate.isInitialized()) editor.end()
        senses.close()
    }

    /** The element a source reading asked to be shown, selected once its scene is open (SHAPE-LIVE-01). */
    private var pendingSelection: String? = null

    /**
     * Open the scene with this key and select `objectId` in it — from a reading's link to the element it went into.
     * The house already open is not reloaded; the selection is then made at once. False when no such scene is listed.
     */
    fun openKeyAndSelect(key: String, objectId: String): Boolean {
        if (scene?.key == key) {
            choose(objectId, System.currentTimeMillis())
            return true
        }
        pendingSelection = objectId
        return openKey(key).also { if (!it) pendingSelection = null }
    }

    // -----------------------------------------------------------------------
    // Camera
    // -----------------------------------------------------------------------

    /**
     * The pose to draw now, advancing any preset transition.
     *
     * Called once per frame by the canvas. When no transition is running this
     * simply returns the current pose.
     */
    fun poseAt(nowMs: Long): OrbitPose {
        stepInsets()
        val running = animation ?: return pose
        val t = ((if (running.onMotionClock) motionClockMs else nowMs) - running.startedAtMs).toDouble() / running.durationMs
        if (t >= 1.0) {
            animation = null
            pose = running.to
            return running.to
        }
        return PoseAnimation.lerp(running.from, running.to, t)
    }

    // -----------------------------------------------------------------------
    // The cost statistics: a camera flight and an opened storey over the owner's own view. The look, the weather,
    // the lamps, the garden and the construction stage shown are the viewer's all the way through.
    // -----------------------------------------------------------------------

    private var statisticsShot: StatisticsShot? = null
    private var statisticsFree: ContentInsets = ContentInsets.NONE

    /** Whether the statistics hold the camera now: from the tap on the amount until the glass starts folding back. */
    internal var statisticsOpen by mutableStateOf(false)
        private set
    private var statisticsManuallyFramed = false

    /** The pose to come back to, whether it was home (home may be fitted anew meanwhile), and the view's name. */
    private class StatisticsReturn(val pose: OrbitPose, val atHome: Boolean, val view: ViewPreset?)
    private var beforeStatistics: StatisticsReturn? = null
    private var statisticsFrame by mutableStateOf<Pair<OrbitPose, ContentInsets>?>(null)

    /** The storey whose floor lies open: its rooms can be touched and their amounts written on it. */
    private var exposedLevel by mutableStateOf<String?>(null)
    private val exposure = com.buildplan.preview.presentation.StoreyExposure()

    /** The free rectangle travels with the camera on one clock and one easing: one movement, not two. */
    private class InsetFlight(val from: ContentInsets, val to: ContentInsets, val startClock: Long, val durationMs: Long)
    private var insetFlight: InsetFlight? = null
    private var chromeInsets: ContentInsets = ContentInsets.NONE

    private fun stepInsets() {
        val flight = insetFlight ?: return
        val t = (motionClockMs - flight.startClock).toDouble() / flight.durationMs
        if (t >= 1.0) {
            insetFlight = null
            contentInsets = if (statisticsOpen) flight.to else chromeInsets
        } else {
            contentInsets = PoseAnimation.lerp(flight.from, flight.to, t)
        }
    }

    private fun flyStatistics(target: OrbitPose, insets: ContentInsets, now: Long, durationMs: Long) {
        moveTo(target, now, durationMs, onMotionClock = true)
        if (reducedMotion) {
            insetFlight = null
            contentInsets = insets
        } else {
            insetFlight = InsetFlight(contentInsets, insets, motionClockMs, durationMs)
        }
    }

    /**
     * Fly to [shot], framed in what [insets] leave free: the panel's final footprint, known before it is drawn, so
     * the flight has its one target from the first frame. Asked again for the same shot (the panel's footprint
     * changed with the window) it only re-frames, and not at all once the owner has moved the camera.
     */
    internal fun showStatistics(shot: StatisticsShot, insets: ContentInsets, now: Long) {
        val scene = scene ?: return
        statisticsFree = insets
        val same = statisticsOpen && statisticsShot == shot
        if (same && statisticsManuallyFramed) {
            contentInsets = insets
            insetFlight = null
            return
        }
        noteInteraction(now)
        val current = poseAt(now)
        if (beforeStatistics == null) beforeStatistics = StatisticsReturn(current, current == home || animation?.to == home, shownView)
        statisticsOpen = true
        statisticsShot = shot
        statisticsManuallyFramed = false
        if (statisticsFrame == null) statisticsFrame = current to contentInsets
        aimExposure(scene, shot.levelId)
        val span = ContentFrame.fitSpan(viewportWidthPx, viewportHeightPx, insets)
        val target = camera.frameBox(current, shot.frame, shot.yawDeg, shot.pitchDeg, span, margin = shot.margin)
        flyStatistics(target, insets, now, when {
            same -> 260L
            exposure.running -> com.buildplan.preview.presentation.StoreyExposure.DURATION_MS
            else -> STATISTICS_FLIGHT_MS
        })
    }

    /** The way back, in one movement with the glass: the camera, the free rectangle, the roof and the storeys. */
    internal fun closeStatistics(now: Long) {
        val saved = beforeStatistics ?: return
        beforeStatistics = null
        statisticsShot = null
        statisticsOpen = false
        val lifted = exposure.lifted.isNotEmpty()
        scene?.let { aimExposure(it, null) }
        shownView = saved.view
        flyStatistics(if (saved.atHome) camera.home(fitSpan).also { home = it } else saved.pose, chromeInsets, now,
            if (lifted) com.buildplan.preview.presentation.StoreyExposure.DURATION_MS else STATISTICS_FLIGHT_MS)
    }

    /** The glass is home: nothing is projected onto the ground any more. */
    internal fun releaseStatistics() {
        if (!statisticsOpen && !plotEditing && !houseEditing && viewer.selectedObjectId == null && followers == 0) statisticsFrame = null
    }

    private var followers = 0

    /** 1418: something drawn over the house (a photo's badge, a photo on its wall) follows it by the pose it was drawn with. */
    internal fun followHouse(on: Boolean) {
        followers += if (on) 1 else -1
        if (on && statisticsFrame == null) statisticsFrame = poseAt(System.currentTimeMillis()) to contentInsets
        if (!on) releaseStatistics()
    }

    /** 1418: turn to [part] and look at it straight on, from the side [yawDeg] names. */
    internal fun lookAt(part: com.buildplan.preview.math.Bounds, yawDeg: Double, nowMs: Long) {
        noteInteraction(nowMs)
        visitingRoomId = null
        shownView = null
        moveTo(camera.frameBox(poseAt(nowMs), part, yawDeg, 4.0, fitSpan), nowMs)
    }

    private fun aimExposure(scene: ModelScene, levelId: String?) {
        if (exposedLevel != levelId) exposedLevel = null
        val shown = statisticsBase(levelId != null).visibleObjectIds(scene)
        val off = if (levelId == null) emptySet() else StoreyCut.liftedOff(scene, levelId).filterTo(HashSet()) { it in shown }
        exposure.aim(off, { scene.objectById(it)?.bounds?.max?.y ?: 0.0 }, motionClockMs, reducedMotion)
        statisticsView = null
    }

    private var statisticsViewFor: ViewerState? = null
    private var statisticsView: ViewerState? = null

    /** The owner's view without what belongs to one tapped element; every storey can be opened from it. */
    private fun statisticsBase(storey: Boolean): ViewerState = viewer.copy(isolatedObjectId = null, selectedObjectId = null,
        visibility = if (storey) VisibilityMode.ALL else viewer.visibility)

    /** What is drawn while the statistics are open, or a storey is still on its way back; null: the viewer's own. */
    private fun statisticsViewer(model: ModelScene): ViewerState? {
        if (exposure.settle(motionClockMs)) statisticsView = null
        if (!statisticsOpen && above == null && !exposure.running) return null
        statisticsView?.takeIf { statisticsViewFor === viewer }?.let { return it }
        val base = statisticsBase(exposure.lifted.isNotEmpty())
        val next = if (exposure.gone.isEmpty()) base else {
            val own = base.visibleObjectIds(model)
            base.copy(construction = own.filterTo(LinkedHashSet()) { it !in exposure.gone }, cutaway = base.construction == null,
                lowest = above?.let { opensLowest(model, it) } == true)
        }
        statisticsViewFor = viewer
        statisticsView = next
        return next
    }

    /** The overlays are drawn with the very pose and frame the renderer used, so they never trail the house. */
    internal fun updateStatisticsPose(pose: OrbitPose) {
        val previous = statisticsFrame ?: return
        if (previous.first != pose || previous.second != contentInsets) statisticsFrame = pose to contentInsets
    }

    internal fun updateExposedStorey(): String? {
        val level = statisticsShot?.levelId?.takeUnless { exposure.running }
        if (exposedLevel != level) exposedLevel = level
        return level
    }

    internal val statisticsFloorReady: Boolean get() = exposedLevel != null

    internal fun statisticsProjection(width: Int, height: Int): SceneProjection {
        val frame = statisticsFrame
        return SceneProjection(camera, frame?.first ?: pose, width, height, frame?.second ?: contentInsets)
    }

    /** Where that frame is seen from. */
    internal fun outlineEye(): com.buildplan.preview.math.Vec3 = camera.eye(statisticsFrame?.first ?: pose)

    /** The free rectangle of the frame [statisticsProjection] draws with. */
    internal val statisticsInsets: ContentInsets get() = statisticsFrame?.second ?: contentInsets

    /** Any manual camera input drops an in-flight transition immediately. */
    private fun interrupt(nowMs: Long) {
        val running = animation ?: return
        pose = poseAt(nowMs)
        animation = null
    }

    fun onGestureStart(nowMs: Long) {
        interrupt(nowMs)
        noteInteraction(nowMs)
    }

    /** A camera gesture is under way, or has ended (every finger lifted). */
    fun onManipulating(active: Boolean) {
        if (active && !manipulating) {
            if (statisticsOpen) statisticsManuallyFramed = true
            if (plotEditing) plotTurned = true
            noteInteraction(System.currentTimeMillis())
        }
        if (manipulating != active) manipulating = active
    }

    fun orbit(deltaYawDeg: Double, deltaPitchDeg: Double) {
        val next = camera.orbit(pose, deltaYawDeg, deltaPitchDeg)
        // Turned by hand, the camera no longer stands at any named view: the Widok row says so.
        if (next.yawDeg != pose.yawDeg || next.pitchDeg != pose.pitchDeg) shownView = null
        pose = next
    }

    // The glide after a flick (round D, [com.buildplan.preview.camera.OrbitInertia]).
    private var glideYaw = 0.0
    private var glidePitch = 0.0
    private var gliding = false

    /** The picture is travelling: a finger, a fling or a camera flight — not the house's own slow life. */
    internal val cameraMoving: Boolean get() = manipulating || gliding || animation != null

    /** A one-finger turn was released while moving: the house glides on and comes to rest (never with animations off). */
    fun fling(yawDegPerS: Double, pitchDegPerS: Double) {
        if (reducedMotion) return
        val start = com.buildplan.preview.camera.OrbitInertia.start(yawDegPerS, pitchDegPerS) ?: return
        glideYaw = start.first
        glidePitch = start.second
        gliding = true
    }

    /** Advance the glide by one frame; true when the camera moved. When it stops, the idle clock starts from there. */
    fun glideStep(nowMs: Long, frameMs: Long): Boolean {
        if (!gliding) return false
        if (manipulating || fingerDown || animation != null) {
            gliding = false
            return false
        }
        if (frameMs <= 0) return false
        val dt = frameMs.coerceAtMost(com.buildplan.preview.camera.Turntable.MAX_FRAME_MS).toDouble()
        val before = pose
        orbit(com.buildplan.preview.camera.OrbitInertia.travel(glideYaw, dt), com.buildplan.preview.camera.OrbitInertia.travel(glidePitch, dt))
        glideYaw = com.buildplan.preview.camera.OrbitInertia.decay(glideYaw, dt)
        // At the pitch limit the vertical part has nowhere to go.
        glidePitch = if (pose.pitchDeg == before.pitchDeg) 0.0 else com.buildplan.preview.camera.OrbitInertia.decay(glidePitch, dt)
        if (com.buildplan.preview.camera.OrbitInertia.stopped(glideYaw, glidePitch)) {
            gliding = false
            noteInteraction(nowMs)
        }
        return pose != before
    }

    /**
     * A step of the camera asked for without a gesture (TalkBack's actions on the 3D view, round D): turned by
     * [dYawDeg] / [dPitchDeg] and zoomed by [factor], animated like a preset (a cut with animations off).
     */
    fun nudge(dYawDeg: Double, dPitchDeg: Double, factor: Double, nowMs: Long) {
        noteInteraction(nowMs)
        val from = poseAt(nowMs)
        if (statisticsOpen) statisticsManuallyFramed = true
        val target = camera.zoom(if (above != null) from else camera.orbit(from, dYawDeg, dPitchDeg), factor)
        if (target.yawDeg != from.yawDeg || target.pitchDeg != from.pitchDeg) shownView = null
        moveTo(target, nowMs)
    }

    /** A pinch about the point between the fingers ([x], [y], viewport pixels). */
    fun zoomAt(factor: Double, x: Float, y: Float) {
        if (x.isNaN() || y.isNaN()) return zoom(factor)
        val frame = ContentFrame.of(viewportWidthPx, viewportHeightPx, contentInsets)
        val centreX = viewportWidthPx / 2.0 * (1.0 + frame.shiftX)
        val centreY = viewportHeightPx / 2.0 * (1.0 - frame.shiftY)
        pose = camera.zoomAt(pose, factor, x - centreX, y - centreY, frame.scale, viewportHeightPx)
    }

    fun zoom(factor: Double) {
        pose = camera.zoom(pose, factor)
    }

    fun pan(dxPx: Double, dyPx: Double) {
        val frame = ContentFrame.of(viewportWidthPx, viewportHeightPx, contentInsets)
        pose = camera.pan(pose, dxPx, dyPx, viewportHeightPx, frame.scale)
    }

    private fun moveTo(target0: OrbitPose, nowMs: Long, durationMs: Long? = null, onMotionClock: Boolean = false) {
        // v3.56.0: the wide lens belongs to standing in a room; every other move is made with the camera's own
        val target = if (visitingRoomId == null && above == null && target0.lensDeg != 0.0) target0.copy(lensDeg = 0.0) else target0
        gliding = false
        if (reducedMotion) {
            animation = null
            pose = target
        } else {
            val from = poseAt(nowMs)
            animation = Animation(from, target, if (onMotionClock) motionClockMs else nowMs,
                durationMs ?: PoseAnimation.durationFor(from, target), onMotionClock)
        }
    }

    // -----------------------------------------------------------------------
    // Round D: "Dopasuj" in two stages, the idle turntable, the arrival shot
    // -----------------------------------------------------------------------

    /** The corners of every object's box: what "the whole house" is fitted by, and what the turntable keeps in view. */
    private var framePoints: List<com.buildplan.preview.math.Vec3> = emptyList()

    /** The pose the last "Dopasuj" fitted, while the camera still stands there. */
    private var lastFit by mutableStateOf<OrbitPose?>(null)

    /**
     * True while the camera stands where "Dopasuj" put it: the next tap goes home instead. Standing at home is not
     * "fitted" — there the button says "Dopasuj" and fits (a no-op at home itself), never "go home" to where it is.
     * Derived, so the header recomposes when the answer flips, not on every frame the camera moves (round D).
     */
    val fittedHere: Boolean by derivedStateOf { pose == lastFit }

    /**
     * "Dopasuj", two-stage like a map's location button: the first tap fits the whole house at the current
     * angle (and shows everything again while one element is isolated); once fitted, the next tap brings back
     * the whole-house perspective. There is always a one-tap way home.
     */
    fun fitOrHome(nowMs: Long) {
        // "Dopasuj" from inside a room is the way out: the whole house, from home
        if (visitingRoomId != null) return leaveRoom(nowMs)
        above?.let { return lookDown(it, contentInsets, again = true) }
        if (viewer.isIsolating) viewer = viewer.showAll()
        if (fittedHere && animation == null) {
            // Back to the whole house: every layer, from the home angle.
            scene?.let { viewer = viewer.withVisibility(it, VisibilityMode.ALL) }
            applyPreset(ViewPreset.WHOLE, nowMs)
            lastFit = null
        } else {
            val part = visiblePart()
            if (part == null) applyPreset(ViewPreset.FIT, nowMs) else fitPart(part, nowMs)
            lastFit = animation?.to ?: pose
        }
    }

    /**
     * The box of what is shown when it is not the whole house ("Parter", "Bez dachu", a stage preview), or null
     * when everything is shown — or nothing is, and the whole house is the only sensible frame (round D).
     */
    private fun visiblePart(): com.buildplan.preview.math.Bounds? {
        val model = scene ?: return null
        val shown = viewer.visibleObjectIds(model)
        val solid = model.objects.filter { it.hasGeometry && !it.bounds.isEmpty }
        val visible = solid.filter { it.id in shown }
        if (visible.isEmpty() || visible.size == solid.size) return null
        return visible.map { it.bounds }.reduce { a, b -> a.union(b) }.takeUnless { it == model.bounds || it.isEmpty }
    }

    /** "Dopasuj" with part of the house hidden: what is shown fills the free space, at the current angle. */
    private fun fitPart(part: com.buildplan.preview.math.Bounds, nowMs: Long) {
        noteInteraction(nowMs)
        val from = poseAt(nowMs)
        val target = if (from.projection == com.buildplan.preview.camera.Projection.ORTHOGRAPHIC) {
            camera.frameBoxOrthographic(from, part, from.yawDeg, from.pitchDeg, fitSpan)
        } else {
            camera.frameBox(from, part, from.yawDeg, from.pitchDeg, fitSpan)
        }
        fitted = null
        moveTo(target, nowMs)
    }

    /** Taps on the model, counted: the workspace closes an open panel when the house is touched. */
    var taps by mutableStateOf(0)
        private set

    /** The idle turntable (round D): the house turns slowly by itself while nobody touches it. Off unless chosen. */
    var turntableOn by mutableStateOf(prefs.getBoolean(KEY_TURNTABLE, false))
        private set

    /** Set by the workspace while a panel, a sheet or an element's details are open: the house holds still then. */
    var turntablePaused: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            gateChanged(System.currentTimeMillis())
        }

    /** Set by the ⋮ menu while it is open: the house holds still under it too (round D). */
    var menuOpen: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            gateChanged(System.currentTimeMillis())
            // v3.60.1: the building asked for from the menu begins once the menu has closed (its closing is an
            // interaction, and an interaction lets a waiting entrance stand)
            if (!value && replayRequested) {
                replayRequested = false
                startReplay(System.currentTimeMillis())
            }
        }

    /** v3.60.1: "Animacja budowania" was chosen while the menu was still open. */
    private var replayRequested = false

    /**
     * Set from the system: TalkBack's touch exploration (a turning house would move under the finger that is
     * exploring it) and battery saver. Either holds the turntable off; the menu row says why.
     */
    var touchExploration by mutableStateOf(false)
    var powerSave by mutableStateOf(false)

    /** Why the turntable cannot run now although it is chosen, or null when it can (or is not chosen). */
    val turntableHeldBy: TurntableHold?
        get() = when {
            !turntableOn -> null
            reducedMotion -> TurntableHold.ANIMATIONS_OFF
            touchExploration -> TurntableHold.TALKBACK
            powerSave -> TurntableHold.POWER_SAVE
            thermalHold -> TurntableHold.THERMAL
            pose.projection != com.buildplan.preview.camera.Projection.PERSPECTIVE -> TurntableHold.PARALLEL_VIEW
            // Chosen, nothing in the way, but the camera is on a close-up the owner picked: it waits for the whole house.
            !turning && !showsWholeHouse() -> TurntableHold.CLOSE_UP
            else -> null
        }

    private var lastInteractionMs = 0L
    private var turning = false
    private var turnElapsedMs = 0L
    /** When the turn proper began (after its settle): its own clock. */
    private var turnStartMs = 0L
    /** A finger rests on the house (not yet a camera gesture): it holds still under it. */
    private var fingerDown = false
    /** Just switched on: start soon after the menu closes, so the owner sees what the switch did. */
    private var kickoffPending = false

    /** True while the house is turning by itself or gliding after a flick: the touch that stops it must not also select. */
    val isTurning: Boolean get() = (turning && !turnFinished) || gliding

    /** True while the house turns by itself (not a glide): the display may drop to the turn's own frame rate. */
    val isAutoTurning: Boolean get() = turning && !turnFinished

    /** The longest run has eased out: the house stands still until the next touch. */
    private var turnFinished = false

    /**
     * Showroom (round D): after the house has turned on its own for a while, the chrome steps back so the house
     * is the whole picture. The first touch (anything that counts as an interaction) brings it back.
     */
    var showroom by mutableStateOf(false)
        private set

    fun setTurntable(on: Boolean) {
        if (turntableOn == on) return
        turntableOn = on
        prefs.edit().putBoolean(KEY_TURNTABLE, on).apply()
        noteInteraction(System.currentTimeMillis())
        kickoffPending = on
    }

    /** The turntable's own settle move, while it runs: anything that stops the turn stops it where it is. */
    private var settle: Animation? = null

    /** The device is warm (thermal status moderate or worse): the house holds still, the garden slows down. */
    var thermalHold by mutableStateOf(false)

    /** The device is hot (thermal status severe or worse): nothing moves by itself, and no rain is drawn over the picture. */
    var overheated by mutableStateOf(false)

    /** Nothing stands at the previewed stage: there is nothing to turn. */
    private fun visibleForViewer(model: ModelScene): Set<String> {
        if (model !== visibleScene || viewer !== shownFor) {
            visibleScene = model
            shownFor = viewer
            shownIds = viewer.visibleObjectIds(model)
        }
        return shownIds
    }

    private val nothingShown: Boolean get() = viewer.build == null && scene?.let { visibleForViewer(it).isEmpty() } ?: true
    private var visibleScene: ModelScene? = null
    private var shownFor: ViewerState? = null
    private var shownIds: Set<String> = emptySet()

    /** Ends a turn (and its showroom) without counting as a touch: the idle clock starts again from now. */
    private fun stopTurn(nowMs: Long) = noteInteraction(nowMs)

    /** Anything that moves or asks about the camera restarts the idle clock and stops a turn at once. */
    private fun noteInteraction(nowMs: Long) {
        settle?.let { s ->
            // Stopped mid-settle: the camera stays where it got to, it does not finish the move under a panel.
            if (animation === s) {
                pose = poseAt(nowMs)
                animation = null
            }
            settle = null
        }
        lastInteractionMs = nowMs
        turning = false
        turnFinished = false
        turnElapsedMs = 0L
        kickoffPending = false
        if (showroom) showroom = false
        // v3.56.0: a touch takes over from everything the house does by itself
        aliveTouchMs = nowMs
        stopSway(nowMs)
        // … and the walls half laid are there, with the rest of the house
        if (entrance != null) { wallRuns.clear(); finishFrom = motionClockMs }
        entrance = null
        // a touch while the entrance still waited: the house simply stands, from home
        entrancePending?.let { pending ->
            entrancePending = null
            speckLifts = emptyMap()
            pose = pending.target
        }
    }

    /** Something opened or closed over the house. Once all is closed after the switch was turned on, it starts soon. */
    private fun gateChanged(nowMs: Long) {
        val kickoff = kickoffPending
        noteInteraction(nowMs)
        if (kickoff && !turntablePaused && !menuOpen) {
            lastInteractionMs = nowMs - com.buildplan.preview.camera.Turntable.IDLE_BEFORE_MS + KICKOFF_MS
        } else {
            kickoffPending = kickoff
        }
    }

    /** A touch on the showroom's veil: the chrome comes back, the turn stops; nothing else happens. */
    fun wake(nowMs: Long) = noteInteraction(nowMs)

    /** A finger came down on the house (true) or the last one lifted (false). */
    fun onTouch(down: Boolean, nowMs: Long) {
        fingerDown = down
        if (down) gliding = false
        noteInteraction(nowMs)
    }

    /** The app came back to the front: the idle clock starts again, so the house does not jump straight into a turn. */
    fun onResumed(nowMs: Long) {
        // Nothing carries over a stay in the background: no frozen glide, no finger that never lifted.
        gliding = false
        fingerDown = false
        noteInteraction(nowMs)
    }

    private data class FitCheck(val camera: OrbitCamera, val pose: OrbitPose, val insets: ContentInsets,
        val width: Int, val height: Int, val fits: Boolean)
    private var fitCheck: FitCheck? = null

    /**
     * Whether the whole house is in view: every corner of every object's box inside the content frame. Only then
     * does the turntable start — a close-up, an isolated or a selected element is something the owner chose to
     * look at, and turning it away would take it from them (round D).
     *
     * UI-CRITIQUE: asked of what the screen shows, not of how the camera got there. The check used to be
     * "panned under 5 % of the house's radius and no nearer than 85 % of home", and a pinch toward the fingers
     * (round D) pans the camera: after any pinch the turntable waited for "Dopasuj" although the whole house was
     * still on screen, and on the phone it read as "the rotation does not work".
     */
    private fun showsWholeHouse(): Boolean {
        if (viewer.selectedObjectId != null || viewer.isIsolating) return false
        if (pose.projection != com.buildplan.preview.camera.Projection.PERSPECTIVE || framePoints.isEmpty()) return false
        val previous = fitCheck
        if (previous != null && previous.camera === camera && previous.pose == pose &&
            previous.insets == restInsets && previous.width == viewportWidthPx && previous.height == viewportHeightPx) {
            return previous.fits
        }
        val fits = com.buildplan.preview.camera.Turntable.wholeHouseInView(camera, framePoints, pose, fitSpan)
        fitCheck = FitCheck(camera, pose, restInsets, viewportWidthPx, viewportHeightPx, fits)
        return fits
    }

    /**
     * Advance the turntable by one frame; true when the camera moved (so the frame is drawn — and only then:
     * an idle house with the turntable off draws nothing). It turns only in a perspective view, never while a
     * finger is down, a camera move runs, something is open over the house, or the system's animations are off.
     * Its first step settles the camera where the whole house stays in view at every angle; then it eases in.
     */
    fun turntableStep(nowMs: Long, frameMs: Long): Boolean {
        val held = !turntableOn || reducedMotion || touchExploration || powerSave || thermalHold ||
            turntablePaused || menuOpen || statisticsOpen || fingerDown || manipulating || gliding || nothingShown
        if (held) {
            // Every way out of a turn ends it the same way: no turn left behind, the chrome back (round D). While
            // held, the idle clock does not run: the 5 s wait starts when the last hold lifts.
            if (turning || showroom) stopTurn(nowMs) else lastInteractionMs = nowMs
            return false
        }
        if (animation != null) return false
        if (pose.projection != com.buildplan.preview.camera.Projection.PERSPECTIVE || framePoints.isEmpty()) return false
        // The camera on a close-up the owner picked: the idle clock waits for the whole house, it does not run.
        if (!turning && !showsWholeHouse()) {
            lastInteractionMs = nowMs
            return false
        }
        val idle = nowMs - lastInteractionMs
        if (!com.buildplan.preview.camera.Turntable.started(idle)) return false
        if (!turning) {
            turning = true
            val stand = com.buildplan.preview.camera.Turntable.pose(camera, framePoints, pose, fitSpan)
            // The turn's own clock: its ease in, the showroom and the 5-minute cap count from here, however late
            // the turn could start.
            turnStartMs = if (stand != pose) nowMs + TURNTABLE_SETTLE_MS else nowMs
            if (stand != pose) {
                animation = Animation(pose, stand, nowMs, TURNTABLE_SETTLE_MS).also { settle = it }
                return true
            }
        }
        val turned = com.buildplan.preview.camera.Turntable.IDLE_BEFORE_MS + (nowMs - turnStartMs)
        // A slow turn is drawn at most every TURN_FRAME_MS (≈ 30 a second): 0.2° a frame is still smooth, and
        // a phone left on the table showing its house does not draw at the display's full rate (round D).
        turnElapsedMs += frameMs
        if (turnElapsedMs < TURN_FRAME_MS) return false
        val elapsed = turnElapsedMs
        turnElapsedMs = 0L
        val step = com.buildplan.preview.camera.Turntable.yawStep(turned, elapsed)
        if (step <= 0.0) {
            // Eased out after its longest run: the chrome comes back; the next touch starts the clock again.
            if (com.buildplan.preview.camera.Turntable.finished(turned)) {
                turnFinished = true
                if (showroom) showroom = false
            }
            return false
        }
        if (!showroom && nowMs - turnStartMs >= SHOWROOM_AFTER_MS) showroom = true
        // Turned by the turntable, the view keeps its name: it is still the whole house in perspective.
        pose = camera.orbit(pose, step, 0.0)
        return true
    }

    // A view model survives configuration changes. A new launch always gets a new entrance.
    private val arrived = HashSet<String>()
    private var gpuReady by mutableStateOf(false)
    private var waitingForProgress by mutableStateOf<ViewerState?>(null)

    fun uploaded(building: ModelScene) {
        if (scene !== building) return
        gpuReady = true
        warmSinceMs = 0L
        opening.step("uploaded")
        loadPercent = maxOf(loadPercent, 82)
        arrive(System.currentTimeMillis())
    }

    private var warmSinceMs = 0L

    /** The house is on the card, and what its building will need is being put there: the loading mark waits for it. */
    val isPreparing: Boolean get() = gpuReady && loadPercent < 100

    /** One frame of that: [share] of it is there. However long the phone takes, the house is shown after [PREPARE_MAX_MS]. */
    fun prepared(share: Float, nowMs: Long) {
        if (!isPreparing) return
        if (warmSinceMs == 0L) warmSinceMs = nowMs
        loadPercent = maxOf(loadPercent, 82 + (share * 17).toInt().coerceIn(0, 17))
        if (share >= 1f || nowMs - warmSinceMs >= PREPARE_MAX_MS) { loadPercent = 100; opening.step("ready"); opening.end() }
    }

    private fun arrive(nowMs: Long) {
        val model = scene ?: return
        if (!gpuReady || waitingForProgress != null || !arrived.add(model.key)) return
        draftOf(model.key)?.let { if (beginHouseEdit(draft = it)) return }
        if (reducedMotion || touchExploration || statisticsOpen) return
        val target = home ?: return
        if (pose != target) return
        groundworks.restart()
        val steps = if (!viewer.isIsolating) entranceSteps(model) else emptyList()
        if (steps.isNotEmpty()) {
            val e = com.buildplan.preview.presentation.Entrance
            // v3.57.1: the camera waits at the start of its flight and the house as a speck (drawn, not seen) until
            // the app has drawn enough frames on time; only then does anything move ([entranceWarm])
            pose = camera.clamp(target.copy(yawDeg = target.yawDeg + e.FLIGHT_TURN_DEG, pitchDeg = target.pitchDeg + e.FLIGHT_RISE_DEG, distance = target.distance * e.FLIGHT_DISTANCE))
            animation = null
            val geometry = model.objects.filter { it.hasGeometry }.map { it.id }.toSet()
            val counts = steps.mapIndexed { i, standing -> (standing - (if (i == 0) emptySet() else steps[i - 1])).count { it in geometry } }
            // A stage with walls lasts as long as they take to be laid; the next one begins as the last blocks come down.
            val laying = steps.mapIndexed { i, standing ->
                val added = if (i == 0) standing else standing - steps[i - 1]
                maxOf(bricks?.spanMs(added) ?: 0L, if (floors.any { it.id in added }) com.buildplan.preview.presentation.FloorCast.POURED_MS else 0L)
            }
            entrancePending = EntrancePending(steps, e.schedule(counts, laying), target, nowMs)
            val speck = com.buildplan.preview.presentation.Lift(scale = e.SPECK)
            speckLifts = geometry.associateWith { speck }
            lastInteractionMs = nowMs
            aliveTouchMs = nowMs
            return
        }
        pose = camera.clamp(target.copy(yawDeg = target.yawDeg + ARRIVAL_TURN_DEG, pitchDeg = target.pitchDeg + ARRIVAL_RISE_DEG, distance = target.distance * ARRIVAL_DISTANCE))
        animation = Animation(pose, target, nowMs, ARRIVAL_MS)
        lastInteractionMs = nowMs
    }

    /** v3.60.0: whether [replayEntrance] can play now — a house is shown and the system's animations are on. */
    val canReplayEntrance: Boolean get() = scene != null && !reducedMotion && !touchExploration && gpuReady && waitingForProgress == null

    /** Rebuild up to the saved stage without changing the idle animation preference. */
    fun replayEntrance(nowMs: Long) {
        if (scene == null || reducedMotion) return
        // v3.60.1 (OWNER on APK 1378: "animacja budowania nie usuwa domu i nie puszcza go od nowa"): chosen from the
        // menu, it was cancelled a moment later by the menu's own closing. It now waits for the menu to close.
        if (menuOpen) {
            replayRequested = true
            return
        }
        startReplay(nowMs)
    }

    private fun startReplay(nowMs: Long) {
        val model = scene ?: return
        if (reducedMotion) return
        if (visitingRoomId != null) leaveRoom(nowMs)
        manualRoof = null; deck = null
        viewer = viewer.showAll().clearSelection().withVisibility(model, VisibilityMode.ALL)
        for (id in openings.keys.toList()) if (openings[id]?.open == true) toggleOpening(id, nowMs)
        // … and nothing of an earlier run still on its way
        entrance = null
        entrancePending = null
        speckLifts = emptyMap()
        lifts.clear()
        assemblies.clear()
        roofBuilds.clear()
        forgetWalls()
        pieceRuns.clear()
        animation = null
        fitted = null
        shownView = ViewPreset.WHOLE
        val target = camera.home(fitSpan).also { home = it }
        pose = target
        arrived.remove(model.key)
        arrive(nowMs)
    }

    // -----------------------------------------------------------------------
    // v3.56.0: the house alive (presentation.Liveliness). Presentation only: the camera, the light, which uploaded
    // objects are in the scene and where their renderables stand for a moment. Nothing here is saved but the switch.
    // -----------------------------------------------------------------------

    /** The house does things by itself (OWNER: "brakuje życia"): on unless the owner turns it off. */
    var aliveOn by mutableStateOf(prefs.getBoolean(KEY_ALIVE, true))
        private set

    fun setAlive(on: Boolean) {
        if (aliveOn == on) return
        aliveOn = on
        prefs.edit().putBoolean(KEY_ALIVE, on).apply()
        noteInteraction(System.currentTimeMillis())
    }

    /** What holds everything the house does by itself: the turntable's own holds, less its switch. */
    private val aliveHeld: Boolean
        get() = !aliveOn || reducedMotion || touchExploration || powerSave || thermalHold || turntablePaused || menuOpen

    /** The house's own clock: it runs only while the house is alive, so nothing jumps when a hold lifts. */
    private var aliveClockMs = 0L

    /** The last touch (or hold change): left alone longer than the sway's longest run, the house rests. */
    private var aliveTouchMs = 0L

    /**
     * The frame clock: the sum of the frame times, each at most [com.buildplan.preview.camera.Turntable.MAX_FRAME_MS].
     * Everything the house does by itself in a short time (the entrance, an object's way into view, the tiles' wave)
     * is timed by it, never by the wall clock: a frame that comes late is a pause, not a jump (v3.57.1).
     */
    private var motionClockMs = 0L

    /** The entrance waiting for the app: its stages and their times, where the camera will land, and since when it waits. */
    private class EntrancePending(val steps: List<Set<String>>, val schedule: LongArray, var target: OrbitPose, var sinceMs: Long) {
        var framesAtStart = -1L
    }

    /** [startClock] on the frame clock. */
    private class EntranceRun(val startClock: Long, val steps: List<Set<String>>, val schedule: LongArray)

    private var entrancePending: EntrancePending? = null
    private var entrance: EntranceRun? = null

    /** While the entrance waits: every object a speck. One map, made once. */
    private var speckLifts: Map<String, com.buildplan.preview.presentation.Lift> = emptyMap()

    /** What stands after each construction stage that has geometry in [model], in the planned order (the time machine's own rule). */
    private fun entranceSteps(model: ModelScene): List<Set<String>> {
        val projection = com.buildplan.preview.progress.StageProjection(model)
        val steps = com.buildplan.preview.presentation.FloorCast.between(floors, projection.overFloor, com.buildplan.preview.progress.ConstructionStageKey.entries
            .filter { projection.hasGeometry(it) }
            .mapNotNull { projection.visibleIds(com.buildplan.preview.progress.ConstructionView.AtStage(it)) })
        val e = com.buildplan.preview.presentation.Entrance
        return e.zonesLast(e.through(steps, viewer.construction), model.objects.filter { it.kind == "room" }.mapTo(HashSet()) { it.id })
    }

    /** True while the loading mark covers the workspace ([HouseLoaderHost]); the entrance waits for it. */
    var loaderCovering = false

    /** True while the house waits for its entrance or is being built at it. */
    val isEntering: Boolean get() = entrance != null || entrancePending != null

    /** True while the entrance waits for the app: the frames are drawn (that is the waiting), though nothing changes. */
    val isWarming: Boolean get() = entrancePending != null

    /**
     * One frame of waiting: [framesDrawn] is the renderer's count of frames drawn so far, [frameMs] the time since
     * the last frame. Once the app is ready (`Entrance.warmedUp`), the build and the flight begin, on the frame clock.
     */
    fun entranceWarm(framesDrawn: Long, frameMs: Long, nowMs: Long) {
        val pending = entrancePending ?: return
        // the loading mark still hides the house: the build waits for the reveal, so it is seen from its first stone
        if (loaderCovering) {
            pending.framesAtStart = -1
            pending.sinceMs = nowMs
            return
        }
        if (pending.framesAtStart < 0) pending.framesAtStart = framesDrawn
        val e = com.buildplan.preview.presentation.Entrance
        if (!e.warmedUp((framesDrawn - pending.framesAtStart).toInt(), frameMs, nowMs - pending.sinceMs)) return
        entrancePending = null
        speckLifts = emptyMap()
        // The pit, the footings and the foundation walls first; the slab takes its place on them.
        val lead = com.buildplan.preview.presentation.SiteMotion.LEAD_MS
        entrance = EntranceRun(motionClockMs + lead, pending.steps, pending.schedule)
        animation = Animation(pose, pending.target, motionClockMs, lead + e.flightMs(pending.schedule), onMotionClock = true)
        // nothing stands yet: every stage's objects come into view with their lift
        lifts.clear()
        liftSeen = emptySet()
        liftViewer = null
        lastInteractionMs = nowMs
        aliveTouchMs = nowMs
        swayIdleFromMs = nowMs + lead + e.flightMs(pending.schedule)
    }

    private var frameViewerFor: ViewerState? = null
    private var frameViewerStep = -1
    private var frameViewerNow: ViewerState? = null

    /**
     * What the renderer draws now: the viewer's own state, less — during the entrance — what has not been built yet.
     * The owner's state is not touched: the timeline, the layers and the selection read [viewer].
     */
    fun frameViewer(nowMs: Long): ViewerState {
        waitingForProgress?.let { return it }
        scene?.let { model -> statisticsViewer(model)?.let { return it } }
        if (entrancePending == null && groundworks.holdsHouse) return bareGround()
        val run = entrance ?: return viewer
        if (motionClockMs < run.startClock) return bareGround()
        val step = com.buildplan.preview.presentation.Entrance.stageAt(motionClockMs - run.startClock, run.schedule)
        if (step == null) {
            entrance = null
            finishFrom = motionClockMs
            return viewer
        }
        if (frameViewerFor !== viewer || frameViewerStep != step) {
            frameViewerFor = viewer
            frameViewerStep = step
            val standing = run.steps[step]
            frameViewerNow = viewer.copy(gardenStage = false, construction = viewer.construction?.let { own -> standing.filterTo(LinkedHashSet()) { it in own } } ?: standing)
        }
        return frameViewerNow ?: viewer
    }

    /** The digging and pouring before a house can stand (`presentation.SiteMotion`), on the frame clock. */
    private val groundworks = com.buildplan.preview.presentation.SiteMotion()
    private var siteClockMs = 0L
    private var bareFor: ViewerState? = null
    private var bareNow: ViewerState? = null

    /** The plot with nothing on it yet: what the house waits behind while its foundations are made. */
    private fun bareGround(): ViewerState {
        if (bareFor !== viewer) {
            bareFor = viewer
            bareNow = viewer.copy(gardenStage = false, construction = emptySet())
        }
        return bareNow ?: viewer
    }

    /** How far the ground works are now; at rest always the same frame. Call once a frame, before [frameViewer]. */
    internal fun siteStep(): com.buildplan.preview.presentation.SiteFrame {
        val passed = motionClockMs - siteClockMs
        siteClockMs = motionClockMs
        if (entrancePending != null || loaderCovering) return groundworks.frame
        return groundworks.step(viewer.build, passed, reducedMotion || !aliveOn && !isEntering, isEntering)
    }

    /** [startClock] on the frame clock. */
    private class LiftRun(val kind: com.buildplan.preview.presentation.LiftKind, val startClock: Long)

    private val lifts = HashMap<String, LiftRun>()

    /** v3.58.0: the elements whose pieces are assembling (a deck's boards, a terrace's slabs), with the frame clock at which each took its place. */
    private val assemblies = HashMap<String, Long>()

    /** v3.60.0: which way each assembling element's pieces run (`Pieces.runAlongX`), found once per element. */
    private val pieceRuns = HashMap<String, Boolean?>()

    /**
     * v3.59.0: the roofs being built (`presentation.RoofBuild`), with the frame clock at which each begins. A tiled
     * roof is not set down whole: its rafters, its battens and its tiles come in, in that order.
     */
    private val roofBuilds = HashMap<String, Long>()

    /** The walls being laid block by block (`presentation.WallBricks`), with the frame clock at which its house's first block would have been. */
    private val wallRuns = HashMap<String, Long>()

    /** Since when the finish has been going over the raw house, on the frame clock; null while it is not. */
    private var finishFrom: Long? = null

    /** The floors being poured (`presentation.FloorCast`), with the frame clock at which their first prop is set. */
    private val floorRuns = HashMap<String, Long>()

    /** The state shown last had the slab under the roof on its props already. */
    private var slabsWaiting = false
    private val roofSlabIds: Set<String> get() = floors.filter { it.ofRoof }.mapTo(HashSet()) { it.id }

    private fun forgetWalls() { wallRuns.clear(); floorRuns.clear(); finishFrom = null }

    /** The floors of the house shown that are poured, in a look that draws a house of real materials. */
    private val floors: List<com.buildplan.preview.presentation.FloorCast>
        get() = scene?.takeIf { com.buildplan.preview.render.BuildStages.drawsMaterials(viewer.presentation) }?.let(::preparedPresentation)?.floors.orEmpty()

    /** The works round each floor now. Under a floor that is the last thing built the props stay: the concrete hardens on them. */
    private fun floorsAt(): Map<String, com.buildplan.preview.presentation.FloorCast.Frame> {
        val phase = viewer.build?.structure.takeIf { entrance == null }
        val kept = phase == com.buildplan.preview.progress.BuildPhase.FLOOR_SLAB
        val cast = floors
        if (floorRuns.isEmpty() && !kept && cast.none { it.ofRoof }) return emptyMap()
        val ceiling = viewer.build == null && entrance == null
        val out = HashMap<String, com.buildplan.preview.presentation.FloorCast.Frame>()
        for (f in cast) {
            val start = floorRuns[f.id]
            if (f.ofRoof) {
                // With its roof, or before it, waiting on its props; gone with the roof when that is taken off.
                val waiting = phase == com.buildplan.preview.progress.BuildPhase.ROOF_SLAB
                if (!waiting && (liftSeen?.contains(f.id) != true || entrancePending != null || exposure.presence(f.id, motionClockMs) < 1f)) { floorRuns.remove(f.id); continue }
                val works = start?.let { com.buildplan.preview.presentation.FloorCast.Frame.at(motionClockMs - it, waiting) }
                if (works == null || works == com.buildplan.preview.presentation.FloorCast.Frame.STANDING) floorRuns.remove(f.id)
                out[f.id] = works ?: if (waiting) com.buildplan.preview.presentation.FloorCast.Frame.STANDING else com.buildplan.preview.presentation.FloorCast.Frame.lying(ceiling)
                continue
            }
            val frame = if (start != null) com.buildplan.preview.presentation.FloorCast.Frame.at(motionClockMs - start, kept)
                else if (kept) com.buildplan.preview.presentation.FloorCast.Frame.STANDING else null
            if (frame == null || start != null && frame === com.buildplan.preview.presentation.FloorCast.Frame.STANDING) floorRuns.remove(f.id)
            if (frame != null) out[f.id] = frame
        }
        return out
    }

    /** What the statistics have standing in the scene at a moment ([SpendingSolids]); null while they are closed. */
    internal var spendingForm: ((Long) -> com.buildplan.preview.presentation.SpendingForm?)? = null

    /** The blocks of the house shown, in a look that draws a house of real materials. */
    internal val bricks: WallBricks?
        get() = scene?.takeIf { com.buildplan.preview.render.BuildStages.drawsMaterials(viewer.presentation) }?.let(::preparedPresentation)?.bricks?.takeIf { it.walls.isNotEmpty() }

    /**
     * What is drawn of the walls now: each one still being laid as far as it is, and while the house is being put up all
     * of it raw — blocks, concrete — until it stands and the finish goes over it from the ground up. Call after [liftsAt].
     */
    internal fun wallsAt(): WallBricks.Frame {
        val laid = bricks
        val floors = floorsAt()
        if (laid == null) { wallRuns.clear(); finishFrom = null; return if (floors.isEmpty()) WallBricks.Frame.REST else WallBricks.Frame(emptyMap(), null, floors) }
        // While the house waits for its entrance the blocks are on the card, none of them down: nothing is compiled later.
        if (entrancePending != null) return warmWalls?.takeIf { it.first === laid }?.second
            ?: WallBricks.Frame(laid.byId.mapValues { -1f }, 0f).also { warmWalls = laid to it }
        val clock = motionClockMs
        val finish = if (entrance != null) 0f else finishFrom?.let { from ->
            val k = (clock - from) / WallBricks.FINISH_MS.toFloat()
            if (k >= 1f) { finishFrom = null; null } else k.coerceAtLeast(0f).let { it * it * (3 - 2 * it) }
        }
        if (wallRuns.isEmpty()) return if (floors.isNotEmpty()) WallBricks.Frame(emptyMap(), finish, floors) else if (finish == null) WallBricks.Frame.REST else if (finish == 0f) RAW_WALLS else WallBricks.Frame(emptyMap(), finish)
        val now = HashMap<String, Float>(wallRuns.size)
        wallRuns.entries.removeAll { (id, start) ->
            val at = (clock - start) / 1000f
            val wall = laid.byId[id]
            (wall == null || at >= wall.end).also { if (!it) now[id] = at }
        }
        return WallBricks.Frame(now, finish, floors)
    }
    private var warmWalls: Pair<WallBricks, WallBricks.Frame>? = null

    /** The roofs that carry a covering in the look shown (the renderer's word, told every frame): the roofs a build is played on. */
    var coveredRoofs: Set<String> = emptySet()

    /** What was in view at the last frame, to tell what has just come into view; null before the first frame of a house. */
    private var liftSeen: Set<String>? = null
    private var liftViewer: ViewerState? = null

    /**
     * Where the objects that have just come into view — a stage of the entrance or of the time machine, a layer
     * switched back on — and a touched element stand now (`presentation.ObjectLift`); empty at rest.
     *
     * v3.57.1: the elements of one stage are SET IN PLACE one after another going round the house (by the bearing of
     * each from the middle of the house), not all at once; at the entrance each stage's elements are spread over the
     * stage's own time (`Entrance.schedule`).
     */
    fun liftsAt(nowMs: Long, shownBy: ViewerState = frameViewer(nowMs)): Map<String, com.buildplan.preview.presentation.Lift> {
        val model = scene ?: return emptyMap()
        if (entrancePending != null) return speckLifts
        val clock = motionClockMs
        if (shownBy !== liftViewer) {
            liftViewer = shownBy
            val before = liftSeen
            val now = shownBy.visibleObjectIds(model)
            liftSeen = now
            wallRuns.keys.retainAll(now)
            val slabWaits = shownBy.build?.structure == com.buildplan.preview.progress.BuildPhase.ROOF_SLAB
            val slabWaited = slabsWaiting
            slabsWaiting = slabWaits
            floorRuns.keys.retainAll { it in now || slabWaits && it in roofSlabIds }
            // the first frame of a house (no entrance) shows it standing; so does a house with animations off
            // … and a storey opened or closed for the statistics moves by its own rule ([StoreyExposure])
            if (before != null && (isEntering || aliveOn) && !reducedMotion && !statisticsOpen && above == null && !exposure.running) {
                val middle = model.bounds.center
                val e = com.buildplan.preview.presentation.Entrance
                val run = entrance
                val step = if (run != null) e.stageAt(clock - run.startClock, run.schedule) else null
                // at the entrance: from the stage's own start, spread over its own time; otherwise from now, close together
                val first = if (run != null && step != null) run.startClock + run.schedule[step] + e.STAGE_LEAD_MS else clock
                // OWNER (1424): walls are laid of single blocks, at the entrance and when the building is followed along its stages
                val masons = bricks?.takeIf { run != null || shownBy.build != null }
                val walls = if (masons == null) emptySet() else (now - before).filterTo(HashSet()) { it in masons.byId }
                val hung = masons?.hidden(walls).orEmpty()
                if (walls.isNotEmpty()) {
                    val begun = first - (walls.minOf { masons!!.byId.getValue(it).first } * 1000).toLong()
                    for (id in walls) wallRuns[id] = begun
                }
                val arriving = (now - before - hung).mapNotNull { model.objectById(it) }
                    // A room is its floor: it lies there with the slab under it, it is not brought in.
                    .filter { it.hasGeometry && it.kind != "room" }
                    // storey by storey from the ground up, and round the house within a storey
                    .sortedWith(compareBy({ kotlin.math.floor(it.bounds.min.y / 1.5) }, { kotlin.math.atan2(it.bounds.center.z - middle.z, it.bounds.center.x - middle.x) }))
                val lift = com.buildplan.preview.presentation.ObjectLift
                val gap = when {
                    arriving.size <= 1 -> 0L
                    run != null && step != null -> e.spreadIn(run.schedule, step) / (arriving.size - 1)
                    else -> minOf(lift.STAGGER_MS, lift.STAGGER_MAX_MS / (arriving.size - 1))
                }
                // Several stages at once (a leap along the timeline): what stands on the walls or in them comes once they are up.
                val wait = if (run != null || walls.isEmpty()) 0L else masons!!.spanMs(walls) * 4 / 5
                val low = walls.minOfOrNull { masons!!.byId.getValue(it).frame.base } ?: 0.0
                // OWNER (1425): a floor is poured — props, boards and steel first, then the concrete rises over them.
                val poured = if (run != null || shownBy.build != null) floors.filter {
                    if (it.ofRoof) !slabWaited && (slabWaits || it.id in now && it.id !in before) else it.id in now && it.id !in before
                }.associateBy { it.id } else emptyMap()
                for (f in poured.values) floorRuns[f.id] = first + wait
                val ground = if (arriving.isEmpty()) 0.0 else com.buildplan.preview.presentation.Plot.grade(model)
                for ((i, obj) in arriving.withIndex()) {
                    val slab = poured[obj.id]
                    // A floor is the concrete itself; a roof is put on the slab under it once that lies.
                    val from = if (slab != null) first + wait + if (slab.ofRoof) com.buildplan.preview.presentation.FloorCast.POURED_MS else com.buildplan.preview.presentation.FloorCast.POUR_MS
                        else first + i * gap + if (obj.bounds.max.y < low + 0.3) 0L else wait
                    // v3.59.0: a roof with a covering is built piece by piece instead of being set down
                    if (obj.id in coveredRoofs) roofBuilds[obj.id] = from
                    else lifts[obj.id] = LiftRun(lift.kindOf(obj.parts.map { it.part }, obj.bounds, ground), from)
                }
            }
        }
        flowStep()
        val astray = houseFlow.astray()
        if (lifts.isEmpty() && !exposure.running && astray.isEmpty()) return emptyMap()
        val out = HashMap<String, com.buildplan.preview.presentation.Lift>(lifts.size + exposure.moving.size)
        for ((id, stretch) in astray) out[id] = com.buildplan.preview.presentation.Lift(stretch = stretch)
        val done = ArrayList<String>()
        for ((id, run) in lifts) {
            val lift = com.buildplan.preview.presentation.ObjectLift.at(run.kind, clock - run.startClock)
            if (lift == null) done.add(id) else out[id] = lift.copy(stretch = astray[id])
        }
        for (id in done) {
            // v3.58.0: an element that has just taken its place lays its pieces — a roof its tiles (then their wave),
            // a terrace its boards — one after another (`PieceAssembly`); an element with no pieces is not affected
            val kind = lifts[id]?.kind
            if (kind != null && kind != com.buildplan.preview.presentation.LiftKind.PULSE && kind != com.buildplan.preview.presentation.LiftKind.SPECK) assemblies[id] = clock
            lifts.remove(id)
        }
        for (id in exposure.moving) if (id !in coveredRoofs) {
            com.buildplan.preview.presentation.StoreyExposure.lift(exposure.presence(id, clock))?.let { out[id] = it }
        }
        return out
    }

    /**
     * v3.58.0: the material's `assemble` for each element whose pieces are not all laid yet (`presentation.
     * PieceAssembly`), by element id: an element still on its way has none of its pieces; one that has taken its
     * place lays them one after another; empty when everything lies whole.
     */
    fun assembliesAt(): Map<String, List<Float>> {
        if (lifts.isEmpty() && assemblies.isEmpty()) return emptyMap()
        val model = scene ?: return emptyMap()
        val a = com.buildplan.preview.presentation.PieceAssembly
        val out = HashMap<String, List<Float>>(lifts.size + assemblies.size)
        for ((id, run) in lifts) {
            if (run.kind != com.buildplan.preview.presentation.LiftKind.PULSE && run.kind != com.buildplan.preview.presentation.LiftKind.SPECK) out[id] = a.PENDING
        }
        val done = ArrayList<String>()
        for ((id, start) in assemblies) {
            if (id in lifts) continue
            // v3.60.0: a deck's boards fly in as the tiles do, row after row (the front runs across them)
            val params = model.objectById(id)?.let { obj ->
                if (id !in pieceRuns) pieceRuns[id] = com.buildplan.preview.presentation.Pieces.runAlongX(obj)
                val alongX = pieceRuns[id]
                a.params(obj.bounds, motionClockMs - start, a.DECK_DURATION_MS, asWave = true, crestM = a.DECK_CREST_M, frontAlongX = alongX?.let { !it })
            }
            if (params == null) done.add(id) else out[id] = params.toList()
        }
        for (id in done) assemblies.remove(id)
        return out
    }

    /**
     * v3.59.0: what is drawn of each roof being built now (`presentation.RoofBuild`), by roof id; empty when every
     * roof is whole. A roof that no longer carries a covering in the look shown is whole at once.
     */
    fun roofBuildsAt(nowMs: Long): Map<String, RoofBuild.Frame> {
        if (exposure.running) {
            val model = scene ?: return emptyMap()
            val now = HashMap<String, RoofBuild.Frame>()
            for (id in exposure.moving) if (id in coveredRoofs) {
                val presence = exposure.presence(id, motionClockMs)
                if (presence >= 1f) continue
                model.objectById(id)?.let { RoofBuild.at(it.bounds, com.buildplan.preview.presentation.StoreyExposure.roofMoment(presence)) }?.let { now[id] = it }
            }
            return now
        }
        if (roofBuilds.isEmpty()) return emptyMap()
        val model = scene ?: return emptyMap()
        val out = HashMap<String, com.buildplan.preview.presentation.RoofBuild.Frame>(roofBuilds.size)
        val done = ArrayList<String>()
        for ((id, start) in roofBuilds) {
            val frame = if (id in coveredRoofs) model.objectById(id)?.let { com.buildplan.preview.presentation.RoofBuild.at(it.bounds, motionClockMs - start) } else null
            // Under a sheet that is laid on no timber there is the roof itself.
            val solid = frame != null && motionClockMs - start >= RoofBuild.TILES_FROM_MS && model.objectById(id)?.moduleParts?.none { it.part == com.buildplan.preview.scene.GeometryPart.ROOF_BATTEN } == true
            if (frame == null) done.add(id) else out[id] = if (solid) RoofBuild.Frame(frame.rafters, frame.battens, frame.tiles, bare = false) else frame
        }
        for (id in done) roofBuilds.remove(id)
        return out
    }

    /** A touched element answers: it swells a little and settles (never with animations off, never while it is coming into view). */
    private fun pulse(objectId: String, nowMs: Long) {
        if (!aliveOn || reducedMotion || objectId in lifts) return
        lifts[objectId] = LiftRun(com.buildplan.preview.presentation.LiftKind.PULSE, motionClockMs)
    }

    private var swaying = false
    private var swayStartMs = 0L
    private var swayApplied = 0.0
    private var swayIdleFromMs = 0L
    private var swayElapsedMs = 0L
    private var swayTick = -1L

    /** True while the camera sways by itself: the display may drop to the slow frame rate. */
    val isSwaying: Boolean get() = swaying && !com.buildplan.preview.presentation.Sway.finished(System.currentTimeMillis() - swayStartMs)

    private fun stopSway(nowMs: Long) {
        swaying = false
        swayApplied = 0.0
        swayElapsedMs = 0L
        swayIdleFromMs = maxOf(swayIdleFromMs, nowMs)
    }

    /**
     * Advance the idle sway by one frame; true when the camera moved. It runs while the house is alive and left
     * alone in a perspective view with nothing selected or isolated — and never with the turntable chosen, which
     * turns the house all the way round instead.
     */
    fun swayStep(nowMs: Long, frameMs: Long): Boolean {
        val held = aliveHeld || statisticsOpen || above != null || turntableOn || fingerDown || manipulating || gliding || animation != null || isEntering ||
            viewer.selectedObjectId != null || viewer.isIsolating || nothingShown || visitingRoomId != null ||
            pose.projection != com.buildplan.preview.camera.Projection.PERSPECTIVE
        if (held) {
            swaying = false
            swayApplied = 0.0
            swayElapsedMs = 0L
            swayIdleFromMs = maxOf(swayIdleFromMs, nowMs)
            return false
        }
        if (nowMs - swayIdleFromMs < com.buildplan.preview.presentation.Sway.IDLE_BEFORE_MS) return false
        if (!swaying) {
            swaying = true
            swayStartMs = nowMs
            swayApplied = 0.0
        }
        // drawn at most every TURN_FRAME_MS, like the turntable: a fraction of a degree a frame is still smooth
        // — and on the very frames the people and the clouds move on, so the two never ask for a frame each (1414)
        swayElapsedMs += frameMs
        val tick = sceneryClockMs()
        if (if (reducedMotion) swayElapsedMs < TURN_FRAME_MS else tick == swayTick) return false
        swayTick = tick
        swayElapsedMs = 0L
        val target = com.buildplan.preview.presentation.Sway.offsetDeg(nowMs - swayStartMs)
        val step = target - swayApplied
        if (kotlin.math.abs(step) < 1e-4) return false
        swayApplied = target
        // Swayed by itself, the view keeps its name, like the turntable's.
        pose = camera.orbit(pose, step, 0.0)
        return true
    }

    /** Left alone long enough: everything the house does by itself has come to its end. The garden goes on, more slowly drawn. */
    var houseResting by mutableStateOf(false)
        private set

    /** The tiles' own wave is drawn at most sixty times a second. */
    private val rippleClockMs get() = aliveClockMs / 16L * 16L

    /**
     * Advance the house's own clock by one frame. True while the house is alive: the light and the elements that
     * open by themselves follow this clock, and it stands still while anything holds the house or it has been left
     * alone longer than the sway's longest run.
     */
    fun aliveStep(nowMs: Long, frameMs: Long): Boolean {
        // the frame clock always runs: a lift or a wave under way finishes whatever holds the house
        if (frameMs > 0) motionClockMs += frameMs.coerceAtMost(com.buildplan.preview.camera.Turntable.MAX_FRAME_MS)
        // While the house is edited the garden round it lives only near a touch: every frame of it is a whole picture drawn (1439).
        val left = nowMs - aliveTouchMs >= if (houseEditing) EDIT_REST_MS else com.buildplan.preview.presentation.Sway.MAX_MS
        // Time is up, but never in mid-gesture: the wave runs out and the window shuts before the house rests.
        val able = !aliveHeld && !isEntering && scene != null && !nothingShown
        val running = able && (!left || com.buildplan.preview.presentation.RoofRipple.progress(rippleClockMs) !=
            com.buildplan.preview.presentation.RoofRipple.REST || ambientOpening() != null)
        val rests = left && !running
        if (houseResting != rests) houseResting = rests
        if (running && frameMs > 0) aliveClockMs += frameMs.coerceAtMost(com.buildplan.preview.camera.Turntable.MAX_FRAME_MS)
        return running
    }

    // -----------------------------------------------------------------------
    // v3.56.0: standing inside a room (camera.RoomView), and the owner's names for the rooms
    // -----------------------------------------------------------------------

    /** The room the camera stands in, or null. A view state: nothing is saved, and any named view leaves it. */
    var visitingRoomId by mutableStateOf<String?>(null)
        private set

    /** The rooms of the open house that can be entered, lowest storey first. */
    val rooms: List<com.buildplan.preview.scene.SceneObject>
        get() = scene?.let { com.buildplan.preview.camera.RoomView.rooms(it) }.orEmpty()

    /**
     * Enter [roomId]: the house opens down to the room's storey and the camera comes to stand in it; its words are a
     * hold away, like any element's. False when the room cannot be entered.
     */
    fun visitRoom(roomId: String, nowMs: Long): Boolean {
        val model = scene ?: return false
        val room = model.objectById(roomId)?.takeIf { it.kind == "room" } ?: return false
        val stand = com.buildplan.preview.camera.RoomView.stand(room) ?: return false
        noteInteraction(nowMs)
        viewer = viewer.showAll().withVisibility(model, com.buildplan.preview.camera.RoomView.visibilityFor(model, room)).clearSelection()
        lastTapObjectId = null
        visitingRoomId = roomId
        shownView = null
        fitted = null
        moveTo(com.buildplan.preview.camera.RoomView.pose(camera, stand, viewportWidthPx.toDouble() / viewportHeightPx.coerceAtLeast(1)), nowMs, com.buildplan.preview.camera.RoomView.FLIGHT_MS)
        return true
    }

    /** Leave the room: the whole house again, from the home angle. */
    fun leaveRoom(nowMs: Long) {
        if (visitingRoomId == null) return
        visitingRoomId = null
        reset(nowMs)
    }

    /** The owner's own names for the rooms of the open house, by room id (v3.56.0). The model's rooms are untouched. */
    var roomNames by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    private fun roomNamesKey(sceneKey: String) = "$KEY_ROOM_NAMES:$sceneKey"

    private fun loadRoomNames(sceneKey: String) {
        roomNames = RoomNames.decode(prefs.getString(roomNamesKey(sceneKey), null))
    }

    /** Name [roomId] (blank: the name is taken back). Kept on this phone, for this house. */
    fun nameRoom(roomId: String, name: String) {
        val model = scene ?: return
        if (model.objectById(roomId)?.kind != "room") return
        roomNames = RoomNames.with(roomNames, roomId, name)
        prefs.edit().putString(roomNamesKey(model.key), RoomNames.encode(roomNames)).apply()
    }

    /** Something of the house or its plot is being put up, or finished. */
    private val beingBuilt get() = entrance != null || finishFrom != null || groundworks.moving || wallRuns.isNotEmpty() || floorRuns.isNotEmpty() || roofBuilds.isNotEmpty() || lifts.isNotEmpty()

    /**
     * v3.57.0: whether the display may drop to the slow frame rate: the house moves by itself and no hand is on it.
     * A finger's turn, a glide, a camera move or a house being built (1443: the roof was still going on when the rate
     * fell to a quarter) is always drawn at the display's full rate.
     */
    fun slowFramesWanted(alive: Boolean): Boolean =
        !beingBuilt && (isAutoTurning || isSwaying || (alive || gardenLives) && !houseFlow.running && !fingerDown && !manipulating && !gliding && animation == null)

    /**
     * The garden's own clock: the little people, the mower, the birds, the wind, the water, the rings in the puddles.
     * It was the house's until 1443, and stood whenever the house was held — a warm phone, battery saver, an open
     * panel, two minutes without a touch — with the dog in mid-step and the rain hanging on the glass (OWNER).
     */
    private val gardenClock = com.buildplan.preview.presentation.GardenClock()

    /** What falls in front of the house, and all the garden does, goes on: [GardenClock.lives]. */
    val gardenLives: Boolean get() = com.buildplan.preview.presentation.GardenClock.lives(aliveOn, reducedMotion, overheated)

    /** It goes on with fewer pictures a second: the house is held or left alone. */
    val gardenCalm: Boolean get() = powerSave || thermalHold || turntablePaused || menuOpen || houseResting

    /** One frame of the garden. While the house is edited it lives only near a touch: every picture of it is a whole one (1439). */
    fun gardenStep(frameMs: Long) = gardenClock.step(frameMs, gardenLives && !isEntering && scene != null && !(houseEditing && houseResting), gardenCalm)

    fun sceneryClockMs(): Long = if (reducedMotion) 0L else gardenClock.shownMs

    internal var manualRoof: String? = null
        private set
    internal val crests = com.buildplan.preview.presentation.RoofWaves()
    internal val waveTime get() = motionClockMs

    /** Manual taps use the frame clock even when idle animation is off. */
    internal fun roofRipple(): Float {
        manualRoof?.let { id ->
            val wave = crests.advance(motionClockMs)
            if (!reducedMotion && !statisticsOpen && above == null && !isEntering && id in coveredRoofs && id !in roofBuilds &&
                wave != com.buildplan.preview.presentation.RoofRipple.REST) return wave
            manualRoof = null
        }
        if (aliveHeld || isEntering || statisticsOpen || above != null || viewer.construction != null || viewer.isIsolating ||
            viewer.visibility != VisibilityMode.ALL || !viewer.presentation.showsRoofCover || roofBuilds.isNotEmpty())
            return com.buildplan.preview.presentation.RoofRipple.REST
        return com.buildplan.preview.presentation.RoofRipple.progress(rippleClockMs)
    }

    /** How far the wandering sun has turned from the look's own bearing. */
    fun sunDriftDeg(): Double = if (aliveOn && !reducedMotion) com.buildplan.preview.presentation.SunDrift.angleDeg(aliveClockMs) else 0.0

    /** The elements worth opening by themselves in the open model, in order. */
    private var ambientCandidates: List<String> = emptyList()

    /** The element the house has opened by itself now, and how far; never one the owner opened. */
    private fun ambientOpening(): Pair<String, Float>? {
        if (!aliveOn || reducedMotion) return null
        val model = scene ?: return null
        val open = com.buildplan.preview.presentation.AmbientOpenings.at(aliveClockMs / SCENERY_FRAME_MS * SCENERY_FRAME_MS, ambientCandidates) ?: return null
        if (open.first in openings || open.first !in visibleForViewer(model)) return null
        return open
    }

    // -----------------------------------------------------------------------
    // Doors and windows that open (presentation: the model's own leaves and panes, moved; nothing is saved)
    // -----------------------------------------------------------------------

    /** The objects of the open model that open when tapped. */
    var operable: Set<String> = emptySet()
        private set

    /** v3.55.4: the turn-tilt elements, which open a second way every other time. */
    private var twoWay: Set<String> = emptySet()

    /** v3.55.4: whether each two-way element was last opened the second way; the next opening is the other one. */
    private val openedSecondWay = HashMap<String, Boolean>()

    /** [second]: opening the second way (a turn-tilt sash's other motion); the openness reported is then negative. */
    private class OpeningRun(val open: Boolean, val startMs: Long, val from: Float, val second: Boolean)

    private val openings = HashMap<String, OpeningRun>()
    private var settledOpenings: Map<String, Float>? = null

    /** Whether the owner has a hand in this one's opening, or the house is airing itself. */
    internal fun openedByHand(objectId: String): Boolean = objectId in openings

    /** Counts what the owner opened and shut, so words about it follow. */
    private var openingTurns by mutableStateOf(0)

    fun opens(objectId: String): Boolean = objectId in operable

    /** Opened by the owner (not ajar by itself for a moment). */
    fun isOpen(objectId: String): Boolean = openingTurns >= 0 && openings[objectId]?.open == true

    /**
     * Open a closed door or window, close an open one; a run under way turns round from where it is. v3.55.4: a
     * turn-tilt element opens its two ways in turn — a balcony door opens, closes, tilts, closes, opens …
     */
    fun toggleOpening(objectId: String, nowMs: Long) {
        if (objectId !in operable) return
        openingTurns++
        val run = openings[objectId]
        // an element the house had opened by itself goes on from where it stands
        val ambient = ambientOpening()?.takeIf { it.first == objectId }?.second ?: 0f
        val current = maxOf(kotlin.math.abs(opennessOf(objectId, nowMs)), ambient)
        val opening = run?.open != true
        val second = when {
            run != null && current > 0f -> run.second
            objectId in twoWay -> (openedSecondWay[objectId] == false).also { openedSecondWay[objectId] = it }
            else -> false
        }
        settledOpenings = null
        openings[objectId] = OpeningRun(opening, nowMs, current, second)
    }

    /** Three lengths of ladder take longer than a door. */
    private fun openingMs(id: String): Long = if (id == com.buildplan.preview.presentation.AtticStory.STAIR_ID) STAIR_MS else OPENING_MS

    private fun opennessOf(objectId: String, nowMs: Long): Float {
        val run = openings[objectId] ?: return 0f
        val sign = if (run.second) -1f else 1f
        val target = if (run.open) 1f else 0f
        if (reducedMotion) return sign * target
        val k = ((nowMs - run.startMs).toFloat() / openingMs(objectId)).coerceIn(0f, 1f)
        // Eased both ways: a door starts and stops gently, it does not snap.
        val e = k * k * (3f - 2f * k)
        return sign * (run.from + (target - run.from) * e)
    }

    /** Every opened (or moving) door and window at [nowMs], with its openness; closed ones are left out. */
    fun opennessAt(nowMs: Long): Map<String, Float> {
        val ambient = ambientOpening()
        if (openings.isEmpty()) {
            return ambient?.let { mapOf(it.first to it.second) } ?: emptyMap()
        }
        // An open window at rest must not allocate a new map and cleanup list at every vsync.
        if (ambient == null) settledOpenings?.let { return it }
        val out = HashMap<String, Float>(openings.size + 1)
        ambient?.let { out[it.first] = it.second }
        val iterator = openings.entries.iterator()
        var moving = false
        while (iterator.hasNext()) {
            val (id, run) = iterator.next()
            val t = opennessOf(id, nowMs)
            if (t != 0f) out[id] = t else if (!run.open) iterator.remove()
            if (!reducedMotion && nowMs - run.startMs < openingMs(id)) moving = true
        }
        if (ambient == null && !moving) settledOpenings = out
        return out
    }

    /** Whether a door or a window is still on its way: the frame loop keeps drawing until it arrives. */
    fun openingsMoving(nowMs: Long): Boolean = settledOpenings == null && !reducedMotion &&
        openings.any { (id, it) -> nowMs - it.startMs < openingMs(id) }

    /** Whole house / Reset: a predictable camera AND a predictable scene. */
    fun reset(nowMs: Long) {
        val model = scene ?: return
        noteInteraction(nowMs)
        viewer = viewer.showAll().clearSelection()
        // A predictable scene: every door and window closes again.
        for (id in openings.keys.toList()) if (openings[id]?.open == true) toggleOpening(id, nowMs)
        fitted = null
        shownView = ViewPreset.WHOLE
        moveTo(camera.home(fitSpan).also { home = it }, nowMs)
    }

    /** The viewport's size in pixels, from its layout. */
    fun onViewportSize(width: Int, height: Int) {
        if (width == viewportWidthPx && height == viewportHeightPx) return
        viewportWidthPx = width
        viewportHeightPx = height
        // A turn in progress was fitted for the old space: it stops, and starts again — eased in — for the new one.
        if (turning) noteInteraction(System.currentTimeMillis())
        refitHome(glide = false)
        statisticsShot?.let { showStatistics(it, statisticsFree, System.currentTimeMillis()) }
    }

    /**
     * The chrome's footprint on the viewport: [rest] is the chrome at rest,
     * which "the whole house" is fitted to; [drawn] is what the renderer
     * frames into now — the same, or with an open sheet's height at the
     * bottom so the element asked about stays in view above it.
     */
    fun onChromeInsets(rest: ContentInsets, drawn: ContentInsets = rest) {
        chromeInsets = drawn
        // The statistics frame the house in their own rectangle, and give it back in the same flight.
        if (!statisticsOpen && insetFlight == null) contentInsets = drawn
        if (rest == restInsets) return
        restInsets = rest
        if (turning) noteInteraction(System.currentTimeMillis())
        refitHome(glide = gpuReady)
    }

    /** Still at home (never turned, zoomed or framed since): fit home again to the space there is now. */
    private fun refitHome(glide: Boolean) {
        val old = home ?: return
        // Under the statistics home is fitted for the way back; the camera itself is theirs.
        if (statisticsOpen) {
            home = camera.home(fitSpan)
            return
        }
        entrancePending?.let { pending ->
            val next = camera.home(fitSpan)
            pending.target = next
            home = next
            return
        }
        // The arrival shot (or a move home) still on its way: aim it at the home for the new space. Any other move
        // keeps going; home itself is for the new space either way.
        animation?.let { a ->
            val newHome = camera.home(fitSpan)
            if (a.to == old) animation = Animation(a.from, newHome, a.startedAtMs, a.durationMs, a.onMotionClock)
            home = newHome
            return
        }
        // Home for the new space, always: the turntable and "Dopasuj" compare against it even after the camera moved.
        val newHome = camera.home(fitSpan)
        // A whole-house preset still standing as it was framed (a phone turned with an elevation open) is framed
        // again for the new space, like home: a box fit for a wide window would crop it upright (audit round 2).
        fitted?.let { (preset, at) ->
            val model = scene
            if (pose == at && model != null) {
                preset.poseIn(camera, model, pose, fitAspect, fitSpan)?.let { pose = it; fitted = preset to it }
                home = newHome
                return
            }
        }
        // A panel took or gave back room: the house moves over in one gesture. Only a turned phone cuts.
        if (pose == old) {
            if (glide) moveTo(newHome, System.currentTimeMillis(), REFIT_MS) else pose = newHome
        }
        home = newHome
    }

    /** The last whole-house preset and the pose it framed, while the camera still stands there. */
    private var fitted: Pair<ViewPreset, OrbitPose>? = null

    fun applyPreset(preset: ViewPreset, nowMs: Long) {
        val model = scene ?: return
        noteInteraction(nowMs)
        // a named view is outside the room
        visitingRoomId = null
        val target = preset.poseIn(camera, model, poseAt(nowMs), fitAspect, fitSpan) ?: return
        preset.visibility?.let { viewer = viewer.withVisibility(model, it) }
        // A focus preset is also an answer to "which one?", so it selects the
        // object it framed — otherwise the inspector would still be empty
        // after asking to look at the stairs.
        preset.objectIdIn(model)?.let { if (viewer.isVisible(model, it)) viewer = viewer.select(it) }
        fitted = if (preset.target == com.buildplan.preview.camera.PresetTarget.WHOLE_MODEL) preset to target else null
        // "Dopasuj" keeps the angle, so it keeps the view's name too; every other preset IS the view now.
        if (!preset.keepsAngles) shownView = preset
        moveTo(target, nowMs)
    }

    fun frameSelection(nowMs: Long) {
        val model = scene ?: return
        val target = model.objectById(viewer.selectedObjectId) ?: return
        shownView = null
        moveTo(camera.frame(pose, target.bounds, margin = 1.7, aspect = fitAspect), nowMs)
    }

    // -----------------------------------------------------------------------
    // Selection and visibility
    // -----------------------------------------------------------------------

    /**
     * v3.55.2: a tap at viewport pixel ([xPx], [yPx]) whose pick found [pickedId]. A door, window or rooflight the
     * ray through the finger meets first — its pane included, which the pick cannot see — takes the tap
     * ([TapRay]); otherwise the pick's answer stands.
     */
    fun onTapAt(pickedId: String?, xPx: Float, yPx: Float, nowMs: Long): Boolean =
        onPicked(elementAt(pickedId, xPx, yPx), nowMs)

    private fun elementAt(pickedId: String?, xPx: Float, yPx: Float): String? {
        val model = scene ?: return pickedId
        val shown = viewer.visibleObjectIds(model)
        val doors = operable.filter { it in shown }.mapNotNull { model.objectById(it) }
        if (doors.isEmpty()) return pickedId
        val ray = rayAt(xPx, yPx)
        val opened = com.buildplan.preview.camera.TapRay.opening(ray, doors, pickedId?.let { model.objectById(it) })
        return opened?.id ?: pickedId
    }

    private fun rayAt(xPx: Float, yPx: Float) = com.buildplan.preview.camera.TapRay.through(
        camera, pose, com.buildplan.preview.camera.ContentFrame.of(viewportWidthPx, viewportHeightPx, contentInsets),
        xPx.toDouble(), yPx.toDouble(), viewportWidthPx, viewportHeightPx,
    )

    // 1415 (OWNER): the words about an element come to whoever holds it, never to a tap. The held element is the
    // viewer's selected one; its panel stands exactly as long as it is selected.

    /** Where the finger held the element whose panel is open; null when it was chosen from a list. */
    internal var heldAt: androidx.compose.ui.geometry.Offset? = null
        private set

    /** Where on the house that was, in the picture's frame: a part of a wall is set off there (1435). */
    private var heldSpot: com.buildplan.preview.math.Vec3? = null

    /** The element a hold at ([x], [y]) means, the pick there having found [pickedId]; null for none, or not now. */
    internal fun heldElement(pickedId: String?, x: Float, y: Float): String? {
        val model = scene ?: return null
        if (plotEditing || gardenEditing || houseEditing || statisticsOpen || isEntering || loaderCovering || showroom) return null
        val o = model.objectById(elementAt(pickedId, x, y)) ?: return null
        heldSpot = com.buildplan.preview.ui.edit.EditPick.point(o, rayAt(x, y))
        return com.buildplan.preview.ui.ElementMeasures.subject(o, model).id
    }

    /** Open the panel of [objectId], from the finger at [at]. */
    internal fun openElement(objectId: String, at: androidx.compose.ui.geometry.Offset?, nowMs: Long) {
        val model = scene ?: return
        if (model.objectById(objectId) == null) return
        noteInteraction(nowMs)
        gliding = false
        lastTapObjectId = null
        heldAt = at
        // Its outline is drawn with the very pose the renderer uses, for as long as the panel stands.
        if (statisticsFrame == null) statisticsFrame = poseAt(nowMs) to contentInsets
        if (objectId !in operable && objectId !in coveredRoofs) pulse(objectId, nowMs)
        viewer = viewer.select(objectId)
    }

    /** What stands nearest to a point of the screen: for whoever cannot aim a finger. */
    internal fun elementNear(x: Float, y: Float): String? {
        val model = scene ?: return null
        val projection = SceneProjection(camera, pose, viewportWidthPx, viewportHeightPx, contentInsets)
        return viewer.visibleObjectIds(model).mapNotNull { model.objectById(it) }.filter { it.hasGeometry }.mapNotNull { o ->
            projection.project(o.bounds.center)?.let { o.id to kotlin.math.hypot(it.x - x, it.y - y) }
        }.minByOrNull { it.second }?.first
    }

    /** Told every frame, as [coveredRoofs] is: the terraces whose boards can wave now. */
    internal var wavingDecks: Set<String> = emptySet()
    private var deck: com.buildplan.preview.presentation.DeckRipple? = null

    /** The terrace that waves now, on the frame clock ([waveTime]); null when none does. */
    internal fun deckRipple(): com.buildplan.preview.presentation.DeckRipple? {
        val d = deck ?: return null
        if (d.still(motionClockMs) || reducedMotion || statisticsOpen || isEntering || d.id !in wavingDecks || d.id in assemblies || scene?.objectById(d.id) == null) deck = null
        return deck
    }

    private fun launchDeck(id: String) {
        val d = deck?.takeIf { it.id == id } ?: com.buildplan.preview.presentation.DeckRipple(scene?.objectById(id) ?: return)
        deck = d
        d.tap(motionClockMs)
    }

    /** Told every frame, as [wavingDecks] is: whether the drive and the path lie there whole. */
    internal var waysLie = false
    private var ways: List<com.buildplan.preview.presentation.WayRipple> = emptyList()
    private var waysOf: Pair<Any?, Any?>? = null
    private var waysNow: List<com.buildplan.preview.presentation.WayRipple> = emptyList()

    /** Those of the drive and the path that wave now, on the frame clock ([waveTime]). */
    internal fun wayRipples(): List<com.buildplan.preview.presentation.WayRipple> {
        if (waysNow.isEmpty()) return waysNow
        if (reducedMotion || statisticsOpen || isEntering || !waysLie || waysOf?.first !== garden || waysOf?.second !== scene) waysNow = emptyList()
        else if (waysNow.any { it.still(motionClockMs) }) waysNow = waysNow.filterNot { it.still(motionClockMs) }
        return waysNow
    }

    /** A touch on the ground at ([x], [z]): false where no paving lies. */
    internal fun launchWay(x: Double, z: Double): Boolean {
        val lot = garden ?: return false; val model = scene ?: return false
        if (reducedMotion || statisticsOpen || isEntering || !waysLie) return false
        if (waysOf?.first !== lot || waysOf?.second !== model) { ways = com.buildplan.preview.presentation.WayRipple.of(model, lot); waysOf = lot to model; waysNow = emptyList() }
        val way = ways.maxByOrNull { it.inside(x, z) }?.takeIf { it.inside(x, z) > 0 } ?: return false
        way.tap(motionClockMs)
        if (way !in waysNow) waysNow = waysNow + way
        return true
    }

    private fun launchWave(id: String) {
        if (manualRoof != id) crests.clear()
        manualRoof = id
        crests.tap(motionClockMs)
    }

    fun logoWave() {
        if (reducedMotion || isEntering || viewer.visibility != VisibilityMode.ALL) return
        val id = coveredRoofs.maxByOrNull { scene?.objectById(it)?.bounds?.radius ?: 0.0 } ?: return
        launchWave(id)
    }

    /**
     * A tap has resolved to [objectId] (or to nothing). A door or a window opens or closes, a covered roof waves, any
     * other element swells a little and settles; a second tap soon after frames it. No tap ever says a word or
     * selects anything (1415): that is what a hold is for ([openElement]).
     */
    fun onPicked(objectId: String?, nowMs: Long): Boolean {
        val model = scene ?: return false
        taps += 1
        noteInteraction(nowMs)
        if (objectId == null) {
            // One element left alone in the picture: a tap beside it brings the house back.
            if (viewer.isIsolating) viewer = viewer.showAll()
            lastTapObjectId = null
            return false
        }
        // A door or a window that opens: every tap opens or closes it, and does nothing else (v3.55.2, OWNER: it is
        // not selected or lit up). Two quick taps are close-then-open, never "isolate": the owner is working the door.
        if (objectId in operable) {
            toggleOpening(objectId, nowMs)
            lastTapObjectId = null
            return false
        }
        val isDoubleTap = objectId == lastTapObjectId && nowMs - lastTapAtMs <= DOUBLE_TAP_MS
        // v3.56.0: the touched element answers (it swells a little and settles); its colours stay its own
        if (objectId in coveredRoofs && !reducedMotion) {
            launchWave(objectId)
            lastTapObjectId = null
            return false
        } else if (objectId in wavingDecks && objectId !in assemblies && !reducedMotion) {
            launchDeck(objectId)
            lastTapObjectId = null
            return false
        } else pulse(objectId, nowMs)
        lastTapAtMs = nowMs
        lastTapObjectId = objectId
        if (isDoubleTap) {
            model.objectById(objectId)?.let {
                shownView = null
                moveTo(camera.frame(pose, it.bounds, margin = 1.7, aspect = fitAspect), nowMs)
            }
            lastTapObjectId = null
        }
        return isDoubleTap
    }

    /**
     * An element chosen from the list (not held on the model): its panel opens and it is framed.
     */
    fun choose(objectId: String, nowMs: Long) {
        val model = scene ?: return
        if (model.objectById(objectId) == null) return
        openElement(objectId, null, nowMs)
        frameSelection(nowMs)
    }

    fun setVisibility(mode: VisibilityMode) {
        val model = scene ?: return
        viewer = viewer.withVisibility(model, mode)
        // A plan names its layer: another layer makes it a plain view from above, not "Rzut parteru" any more.
        val view = shownView
        if (view?.visibility != null && view.visibility != mode) shownView = null
    }

    fun isolateSelected() {
        val model = scene ?: return
        viewer = viewer.isolateSelected(model)
    }

    fun showAll() {
        viewer = viewer.showAll()
    }

    private var lookChange: Job? = null
    private var lookAsked by mutableStateOf<PresentationMode?>(null)

    /** The look the owner chose: marked at once, while its sky may still be computing. */
    val chosenLook: PresentationMode get() = lookAsked ?: viewer.presentation

    /** The cinematic sky and clouds are computed on a worker first, so the switch itself never holds a frame. */
    fun setPresentation(mode: PresentationMode) {
        if (chosenLook == mode) return
        senses.touch(Touch.LOOK)
        lookChange?.cancel()
        lookAsked = mode
        if (mode != PresentationMode.CINEMATIC) return showLook(mode)
        lookChange = viewModelScope.launch {
            prepareSky(viewer.weather, mode)
            showLook(mode)
        }
    }

    private fun showLook(mode: PresentationMode) {
        lookAsked = null
        if (viewer.presentation == mode) return
        viewer = viewer.withPresentation(mode)
    }

    fun clearSelection() {
        viewer = viewer.clearSelection()
    }

    /** The HDR look's effects (full, or lighter for a weaker phone), remembered for the next start. */
    fun setEffects(quality: com.buildplan.preview.presentation.EffectsQuality) {
        effectsChange?.cancel()
        prefs.edit().putString(KEY_EFFECTS, quality.name).apply()
        if (viewer.effects == quality) return
        effectsChange = viewModelScope.launch {
            prepareSky(viewer.weather, effects = quality)
            viewer = viewer.withEffects(quality)
        }
    }

    private var effectsChange: Job? = null

    /** A phone the platform itself calls low on memory starts the HDR look with the lighter effects. */
    private fun lowRamDevice(): Boolean =
        (getApplication<android.app.Application>().getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true

    /** The reference grid under the house (variant C: off unless the owner turns it on), remembered for the next start. */
    fun setGrid(on: Boolean) {
        if (viewer.grid == on) return
        viewer = viewer.copy(grid = on)
        prefs.edit().putBoolean(KEY_GRID, on).apply()
    }

    /**
     * What the construction timeline shows (`progress.ConstructionTimeline`):
     * the objects standing at the stage looked at, or null for the whole
     * design. Only which uploaded objects are in the scene changes — no
     * geometry is uploaded again and the camera does not move.
     */
    fun setConstruction(building: ModelScene, visible: Set<String>?, garden: Boolean = false, build: com.buildplan.preview.progress.BuildState? = null) {
        if (scene !== building) return
        val gardenStage = visible != null && garden
        if (viewer.construction != visible || viewer.gardenStage != gardenStage || viewer.build != build)
            viewer = viewer.withConstruction(visible, build).copy(gardenStage = gardenStage)
        if (waitingForProgress != null) {
            waitingForProgress = null
            groundworks.settle(build)
            arrive(System.currentTimeMillis())
        }
    }

    private companion object {
        /** An edited house whose frame does not come within this time stands without waiting for one. */
        const val SWAP_WAIT_MS = 3_000L
        private const val KEEP_AFTER_MS = 12_000L

        /** Drawn to lines, right angles and whole measures while the plot or the house is edited. */
        const val STEPS_KEY = "stepsSeen"
        const val SNAP_KEY = "edit.snap"
        const val FOLD_KEY = "editFolded"
        const val GIZMO_KEY = "edit.gizmo.local"
        const val FLAT_KEY = "edit.above.2"
        const val SKETCH_KEY = "edit.sketch"
        /** The front of a house is chosen from a little above it. */
        const val SIDE_PITCH = 12.0
        private const val ABOVE_STEP_MS = 360L
        private const val ABOVE_NEAREST_M = 9.0
        private const val ABOVE_FARTHEST = 12.0

        /** The platform's own double-tap window. */
        const val DOUBLE_TAP_MS = 300L

        /** Where the house last chosen is remembered (cycle 3, H-03; MARCOWKI-UI: chosen, not merely opened). */
        const val PREFS = "preview"
        const val KEY_LAST_CHOSEN = "lastChosenKey"

        /** Whether the reference grid is laid under the house (variant C). */
        const val KEY_GRID = "referenceGrid"

        /** Whether the house turns slowly by itself while left alone (round D). */
        const val KEY_TURNTABLE = "idleTurntable"

        /** v3.56.0: whether the house does things by itself (the entrance, the sway, the sun, the openings). */
        private const val MOST_SOUNDS = 2
        /** The longest a new house waits for what goes away with the old one. */
        const val LEAVE_MS = 260L
        const val KEY_ALIVE = "aliveHouse"

        /** The removed guest mode's record (APK 1386–1412): only ever deleted. */
        const val KEY_GUEST = "guestModeV2"

        /** v3.57.0: the scenery moves at most this often. */
        const val SCENERY_FRAME_MS = 33L

        /** While the house is edited its surroundings move on for this long after a touch, and then stand still. */
        const val EDIT_REST_MS = 6_000L

        /** v3.56.0: the look last chosen. */

        /** The HDR look's effects quality last chosen (`EffectsQuality`). */
        /** Up to 1413 the statistics had three layouts; now there is one. */
        const val KEY_STATISTICS_LAYOUT = "statistics.layout"

        /** Everything raw, nothing on its way. */
        private val RAW_WALLS = WallBricks.Frame(emptyMap(), 0f)

        /** A move between the statistics' scopes that lifts nothing off. */
        private const val STATISTICS_FLIGHT_MS = 560L
        const val KEY_EFFECTS = "effectsQuality"

        /** v3.56.0: the owner's names for a house's rooms, one entry per scene key. */
        const val KEY_ROOM_NAMES = "roomNames"

        /** The turntable's first step: the camera settles where the whole house stays in view all the way round. */
        const val TURNTABLE_SETTLE_MS = 700L

        /** How long the house turns on its own before the chrome steps back (showroom). */
        const val SHOWROOM_AFTER_MS = 6_000L

        /** After the switch is turned on and the menu closed, the turn starts this soon. */
        const val KICKOFF_MS = 600L

        /** How long a door or a window takes to open or close. */
        const val OPENING_MS = 900L
        const val STAIR_MS = 2_400L

        /** The idle turn draws a frame at most this often. */
        const val TURN_FRAME_MS = 30L

        /** The house moving over for a panel, in step with the eased frame round it (`MotionPolicy.reframe`). */
        const val REFIT_MS = 460L


        /** The arrival shot: from this much turned, risen and farther, over this long. */
        const val ARRIVAL_TURN_DEG = 28.0
        const val ARRIVAL_RISE_DEG = 6.0
        const val ARRIVAL_DISTANCE = 1.12
        const val ARRIVAL_MS = 900L
        /** The loading mark waits no longer than this for what the entrance will show. */
        const val PREPARE_MAX_MS = 1_800L

        /** Up to APK 1354: the house last OPENED, the app's automatic first pick included. Read once, then removed. */
        const val KEY_LAST_OPEN_LEGACY = "lastOpenKey"
    }
}

/**
 * Which house a start opens (MARCOWKI-UI), as a pure rule: the one the owner last chose, while the list still has it;
 * otherwise the showcase; otherwise — a build without a showcase — the first scene listed.
 */
object StartChoice {
    fun of(scenes: List<SceneEntry>, lastChosenKey: String?): SceneEntry? =
        scenes.firstOrNull { it.key == lastChosenKey } ?: scenes.firstOrNull { it.showcase } ?: scenes.firstOrNull()
}

/**
 * v3.56.0: the owner's names for rooms, as plain data: a map of room id to name, kept as lines of `id<TAB>name`.
 * A name is trimmed, kept to [MAX] characters and to one line; a blank name removes the entry.
 */
object RoomNames {
    const val MAX = 40

    fun clean(name: String): String = name.replace('\t', ' ').replace('\n', ' ').trim().take(MAX)

    fun with(names: Map<String, String>, roomId: String, name: String): Map<String, String> {
        val cleaned = clean(name)
        return if (cleaned.isEmpty()) names - roomId else names + (roomId to cleaned)
    }

    fun encode(names: Map<String, String>): String = names.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}\t${it.value}" }

    fun decode(text: String?): Map<String, String> =
        text.orEmpty().lineSequence().mapNotNull { line ->
            val cut = line.indexOf('\t')
            if (cut <= 0) null else (line.substring(0, cut) to clean(line.substring(cut + 1))).takeIf { it.second.isNotEmpty() }
        }.toMap()
}

/** What the app opens in, every time (1420, OWNER): the cinematic house, and with [ClimateSettings.sunnyNoon] a sunny day at noon. */
internal object StartLook {
    val LOOK = PresentationMode.CINEMATIC
}

/**
 * The HDR look's effects a start uses: the ones last chosen, else FULL — or LIGHT on a phone the platform calls low
 * on memory, until the owner chooses.
 */
object StartEffects {
    fun of(saved: String?, lowRamDevice: Boolean): com.buildplan.preview.presentation.EffectsQuality =
        com.buildplan.preview.presentation.EffectsQuality.entries.firstOrNull { it.name == saved }
            ?: if (lowRamDevice) com.buildplan.preview.presentation.EffectsQuality.LIGHT else com.buildplan.preview.presentation.EffectsQuality.FULL
}

/** Why a chosen turntable is not turning: said in the menu, never only shown by a missing check mark. */
enum class TurntableHold { ANIMATIONS_OFF, TALKBACK, POWER_SAVE, THERMAL, PARALLEL_VIEW, CLOSE_UP }
