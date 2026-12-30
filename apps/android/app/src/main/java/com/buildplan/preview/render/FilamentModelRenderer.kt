package com.buildplan.preview.render

import android.content.res.AssetManager
import com.buildplan.preview.camera.ContentFrame
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.camera.Projection
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.ContactShadow
import com.buildplan.preview.presentation.FeatureEdgeSet
import com.buildplan.preview.presentation.GroundFootprint
import com.buildplan.preview.presentation.PresentationLook
import com.buildplan.preview.presentation.OpeningMotion
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.PresentationStats
import com.buildplan.preview.presentation.RoofCoverBatch
import com.buildplan.preview.presentation.ScenePresentation
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.TangentFrames
import com.buildplan.preview.scene.ViewerState
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Fence
import com.google.android.filament.IndexBuffer
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.presentation.RoomIrradiance
import com.buildplan.preview.presentation.WindowView
import com.buildplan.preview.scene.SemanticGroup
import com.buildplan.preview.presentation.RoofRipple
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.LampTint
import com.buildplan.preview.presentation.LampLevels
import com.buildplan.preview.presentation.Circuit
import com.buildplan.preview.presentation.ExteriorLighting
import com.buildplan.preview.presentation.FacadeLightmap
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.scene.VisibilityMode
import com.buildplan.preview.presentation.CinematicLook
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Filament rendering of a compiled BuildApp scene.
 *
 * Two rules shape everything here:
 *
 * 1. Geometry is uploaded ONCE per model. Changing visibility adds and removes
 *    entities from the Filament scene; changing style rewrites material
 *    parameters. Neither touches a vertex buffer, so no interaction rebuilds
 *    geometry.
 * 2. One entity per SEMANTIC object. Filament's pick returns an entity, and
 *    that entity maps straight back to an `objectId` — no name parsing, no
 *    guessing which triangle belonged to which window.
 *
 * Hiding is implemented by removing the entity from the scene rather than by
 * a shader trick, which also makes hidden geometry unpickable for free: the
 * pick pass only ever sees what the scene contains.
 *
 * Presentation modes (MODEL, the studies and the house looks) follow the same
 * two rules. The study overlays — feature edges and the roof covering — are
 * derived once per model by `ScenePresentation` from the uploaded scene alone
 * and uploaded with it; a mode switch rewrites material, light and view
 * parameters and adds or removes those overlay entities. Every overlay entity
 * maps back to the semantic object whose geometry it was derived from, so
 * selection and picking still resolve to BuildApp object ids and nothing
 * else. The see-through look rebinds opaque primitives to translucent
 * material instances over the same buffers; the ground sheet, like the grid,
 * is presentation with no object id.
 */
class FilamentModelRenderer(
    private val assets: AssetManager,
    /** Counts what this renderer does, for logs and device tests; never changes what is drawn. */
    private val diagnostics: RenderDiagnostics = RenderDiagnostics(RenderSurfaceKind.DEFAULT),
) {

    val engine: Engine = run {
        // Loads libfilament-jni before any Filament class touches native code.
        com.google.android.filament.Filament.init()
        Engine.create().also { RenderDiagnostics.liveEngines.incrementAndGet() }
    }
    /** Also handed to `DisplayHelper` so Filament can pace to the display. */
    val renderer: Renderer = engine.createRenderer()
    private val filamentScene: Scene = engine.createScene()
    val view: View = engine.createView()
    private val cameraEntity: Int = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(cameraEntity)

    private val opaqueMaterial: Material = loadMaterial("materials/technical.filamat")
    private val translucentMaterial: Material = loadMaterial("materials/translucent.filamat")
    /** v3.58.0: the opaque surface for meshes made of pieces (tiles, boards, slabs): each piece moves as one. */
    private val piecesMaterial: Material = loadMaterial("materials/pieces.filamat")
    private val gardenMaterial = loadMaterial("materials/garden.filamat")
    private var atmosphere: Atmosphere? = null
    private var airMaterial: Material? = null
    private var seaMaterial: Material? = null
    private var rockMaterial: Material? = null
    private var leafMaterial: Material? = null
    private val worldPictures = WorldPictures(engine)
    private var waterPaint: WaterPaint? = null
    private fun water(): WaterPaint = waterPaint ?: WaterPaint(engine, worldPictures, ::loadMaterial).also { waterPaint = it }
    private val islandRock = IslandRock(engine, filamentScene, worldPictures, ::water, ::loadMaterial)
    /** The light of the island's own materials, renewed whenever the key light is set or the wandering sun turns. */
    private var worldLook: PresentationLook? = null
    private var worldLight: com.buildplan.preview.presentation.WorldLight? = null
    private val facadeSampler = TextureSampler(TextureSampler.MinFilter.LINEAR,
        TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE)
    /** What a surface that is not the house's own has for the house's light: a material wants every picture it names. */
    private val unlit: Texture = lightTexture(1, 1, ByteArray(4)).also { t ->
        for (m in listOf(opaqueMaterial, piecesMaterial, gardenMaterial)) {
            m.setDefaultParameter("roomLight", t, facadeSampler)
            m.setDefaultParameter("facadeLight", t, facadeSampler)
        }
    }
    private val plumeMaterial = loadMaterial("materials/plume.filamat")
    private val lineMaterial: Material = loadMaterial("materials/line.filamat")
    private val plantMaterial: Material = loadMaterial("materials/plants.filamat")
    private val plants = PlantLayer(engine, filamentScene, plantMaterial, lineMaterial)
    /** The ground of the plot: what the lawn and the building site are drawn from, and the grass that stands (1418). */
    private val turf = GroundLayer(engine, filamentScene, ::loadMaterial)

    /** How much of the lawn's detail stands: less on a phone that saves its battery or runs warm. */
    var lawnDetail: Double by turf::detail
    /** Rain on what is out of doors, and what the tiles' wave throws off a snowy or a wet roof (1416). */
    private val wet = WetSurfaces(engine, listOf(opaqueMaterial, piecesMaterial, gardenMaterial)) { clearAway(all = true) }
    private val bursts = RoofBurstRenderer(engine, filamentScene, ::loadMaterial)
    private var shownWet = -1f
    private val colorGrading: ColorGrading = Gradings.build(engine, ToneMapper.ACESLegacy())

    private var sunEntity: Int = 0
    private var indirectLight: IndirectLight? = null
    /** The tint the current sky fill was built with; a look with another tint rebuilds it. */
    private var ambientTint: FloatArray = PresentationLook.NEUTRAL_TINT
    private var skybox: Skybox? = null

    /**
     * The HDR look's sky, light and grading (`HdrEnvironment`), built the first time a look with a post-process volume
     * is shown and kept until [destroy]; null in a session that never shows one.
     */
    private var hdr: HdrEnvironment? = null
    /** The skies built so far, [hdr] among them: turning the hours goes back and forth through the same few. */
    private val environments = ArrayList<HdrEnvironment>()
    private val gradings = HashMap<Pair<com.buildplan.preview.presentation.FilmCurve, com.buildplan.preview.presentation.ColorGrade>, com.google.android.filament.ColorGrading>()
    /** Whether the scene and view currently carry [hdr]'s environment and post-processing. */
    private var volumeShown = false
    /** The view and sun settings every look without a volume has, read once so leaving the HDR look restores them exactly. */
    private lateinit var plainBloom: View.BloomOptions
    private lateinit var plainVignette: View.VignetteOptions
    private lateinit var plainSoftShadows: View.SoftShadowOptions
    private var plainHaloSize = 0f
    private var plainHaloFalloff = 0f

    private var model: ModelEntities? = null
    private var smoke: ChimneySmoke? = null
    /**
     * The scene whose geometry is currently on the GPU.
     *
     * Held here rather than passed in every frame: viewer state is a set of
     * object ids, and ids only mean something inside the model they came
     * from. A caller that hands this renderer a different scene than the one
     * it uploaded would resolve those ids against the wrong building and show
     * whatever the two happen to have a name in common — which is a blank
     * viewport, not an error anyone would notice.
     */
    private var uploadedScene: ModelScene? = null
    /** The camera last set, so an unchanged one is not set (or drawn) again. */
    private var lastCamera: CameraKey? = null

    private data class CameraKey(val orbit: OrbitCamera, val pose: OrbitPose, val insets: ContentInsets, val width: Int, val height: Int)

    private var grid: LineEntity? = null
    private var gridShown = false
    /** The ground sheet: uploaded with the grid, in the scene only in a look that lays it. */
    private var ground: StaticSurface? = null
    private var groundShown = false
    private var serviceRuns: Map<String, List<com.buildplan.preview.presentation.WallRun>> = emptyMap()
    private val serviceMeshes = mutableMapOf<String, List<StaticSurface>>()
    private var serviceLevel: String? = null

    internal fun setServiceLevel(level: String?): Boolean {
        if (serviceLevel == level) return false
        serviceMeshes[serviceLevel]?.forEach { filamentScene.removeEntity(it.entity) }
        serviceLevel = level
        if (level != null) serviceRuns[level]?.let { runs ->
            val mesh = serviceMeshes.getOrPut(level) { buildWallServices(engine, opaqueMaterial, runs) }
            mesh.forEach { filamentScene.addEntity(it.entity) }
        }
        return true
    }

    /** The contact shadow (round D): uploaded with the model, in the scene only in MODEL. */
    private var contact: ContactShadowEntity? = null
    private var contactShown = false
    /** The ground line (round D): in the scene only in a parallel view seen level from a side (an elevation). */
    private var groundLines: List<LineEntity> = emptyList()
    /** Which of [groundLines] is in the scene, or −1. */
    private var groundLineShown = -1
    private var selectionBox: LineEntity? = null

    private var currentState: ViewerState? = null
    private var visibleNow: Set<String> = emptySet()
    private var houseLight: HouseLight? = null
    private val garageFaces = mutableListOf<MaterialInstance>()
    private var roomField: RoomIrradiance? = null
    private val receivers = mutableMapOf<RoomIrradiance.Floor, MutableList<MaterialInstance>>()
    private val floorGain = mutableMapOf<RoomIrradiance.Floor, Float>()

    /** The baked light of one version of the house: what the rooms and the facade's lamps throw on its own surfaces. */
    private class HouseLight(val rooms: Texture, val facade: Texture)

    private fun lightOf(presentation: ScenePresentation): HouseLight {
        val field = presentation.roomField
        val front = presentation.facadeLightmap
        return HouseLight(
            lightTexture(if (field != null) RoomIrradiance.SIDE else 1, field?.height ?: 1, field?.cells ?: ByteArray(4)),
            lightTexture(if (front == null) 1 else FacadeLightmap.WIDTH, if (front == null) 1 else FacadeLightmap.HEIGHT, front?.rgba ?: ByteArray(4)),
        )
    }

    private fun lightTexture(width: Int, height: Int, data: ByteArray): Texture {
        val texture = Texture.Builder().width(width).height(height).levels(1).sampler(Texture.Sampler.SAMPLER_2D)
            .format(Texture.InternalFormat.RGBA8).build(engine)
        val pixels = ByteBuffer.allocateDirect(data.size)
        pixels.put(data).rewind()
        texture.setImage(engine, 0, Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.UBYTE))
        return texture
    }

    /** The house's own instances take its light; the lawn and the fence, which outlive a version of it, never hold it. */
    private fun dressIn(light: HouseLight): (MaterialInstance) -> Unit = { instance ->
        instance.setParameter("roomLight", light.rooms, facadeSampler)
        instance.setParameter("facadeLight", light.facade, facadeSampler)
    }

    /** Called with the instances of the house before it gone. */
    /** What is left of the houses that have been changed for a newer one, a step for each part of them, their light last. */
    private val leaving = ArrayDeque<() -> Unit>()

    /**
     * Some of [leaving] is taken off the card, for a millisecond and a half: all of it at once took most of the frame in
     * which a new house stood up, and that is the frame the owner lets go in. [all]: now, whatever it takes.
     */
    private fun clearAway(all: Boolean = false): Boolean {
        val until = System.nanoTime() + CLEARING_NS
        var due = if (all) leaving.size else leaving.size / 40 + 1
        while (leaving.isNotEmpty() && (due-- > 0 || System.nanoTime() < until)) leaving.removeFirst()()
        return leaving.isNotEmpty()
    }

    private fun install(light: HouseLight?, presentation: ScenePresentation?) {
        // Not before the last surface that still names them has gone.
        houseLight?.let { was -> leaving.addLast { engine.destroyTexture(was.rooms); engine.destroyTexture(was.facade) } }
        houseLight = light
        roomField = presentation?.roomField
        bake = presentation?.facadeLightmap
    }

    private fun bindRooms(scene: ModelScene, entities: ModelEntities) {
        val field = roomField ?: return
        for (obj in scene.objects) {
            val floor = field.levels[obj.levelId] ?: continue
            val entity = entities.byId[obj.id] ?: continue
            for ((i, part) in obj.parts.withIndex()) {
                // Slabs only receive a pool on their upper face within the room footprint.
                // Neither the underside nor the perimeter of the foundation can emit.
                val kind = when (part.part) {
                    GeometryPart.WALL, GeometryPart.WALL_REVEAL -> 1f
                    GeometryPart.SLAB -> 2f
                    GeometryPart.DOOR_LEAF, GeometryPart.DOOR_FRAME, GeometryPart.STAIR_STEP -> 3f
                    else -> continue
                }
                val instance = entity.instances[i]
                instance.setParameter("roomProjection", field.originX, field.originZ, field.invWidth, field.invDepth)
                instance.setParameter("roomSlice", floor.index.toFloat(), 1f/field.levels.size, floor.y, kind)
                receivers.getOrPut(floor) { ArrayList() }.add(instance)
            }
        }
    }

    private var litRooms = false
    private fun syncInteriors(enabled: Boolean) { litRooms = enabled }

    private fun updateInteriorBrightness() {
        for ((floor, surfaces) in receivers) {
            val amount = if (litRooms) floor.lamps.maxOf { it.brightness(shownNow, roofBuildsNow) } else 0f
            if (floorGain[floor] == amount) continue
            for (mi in surfaces) mi.setParameter("roomGain",amount)
            floorGain[floor] = amount
        }
    }

    /** Overlay entities (edges, covering) currently in the Filament scene. */
    private var overlaysNow: Set<Int> = emptySet()

    /** The house while it is being built: its plot, its pit and what its walls are made of (1415). */
    private val stages = BuildStages(engine, filamentScene, ::loadMaterial)
    private val photoWalls = PhotoWalls(engine, filamentScene, ::loadMaterial)
    private var stageParts: BuildStages.ScenePartsOf? = null

    /** The snow lying on all of it (1416). */
    private val snow = SnowRenderer(engine, filamentScene, ::loadMaterial)
    private var tiles: List<com.buildplan.preview.presentation.RoofCoverBatch> = emptyList()

    /** What the study overlays of the uploaded model cost; null before a model is uploaded. */
    var presentationStats: PresentationStats? = null
        private set
    private var viewportWidth = 1
    private var viewportHeight = 1

    init {
        view.scene = filamentScene
        view.camera = camera
        configureView()
        createEnvironment()
        // Outdoor daylight: the same exposure a photographer would use for the
        // sun intensity set in `createEnvironment`.
        camera.setExposure(PLAIN_APERTURE, PLAIN_SHUTTER, PLAIN_ISO)
        plainBloom = view.bloomOptions
        plainVignette = view.vignetteOptions
        plainSoftShadows = view.softShadowOptions
        val lights = engine.lightManager.getInstance(sunEntity)
        plainHaloSize = engine.lightManager.getSunHaloSize(lights)
        plainHaloFalloff = engine.lightManager.getSunHaloFalloff(lights)
    }

    // -----------------------------------------------------------------------
    // Setup
    // -----------------------------------------------------------------------

    private fun loadMaterial(path: String): Material {
        val bytes = assets.open(path).use { it.readBytes() }
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buffer.put(bytes)
        buffer.flip()
        return Material.Builder().payload(buffer, buffer.remaining()).build(engine)
    }

    // -----------------------------------------------------------------------
    // Ready before anything moves (1433)
    // -----------------------------------------------------------------------

    /** How many of the programs asked for are still being made. */
    private val compiling = java.util.concurrent.atomic.AtomicInteger()
    private var prepared = false
    private var ahead = false
    private var wanted = 0

    /**
     * Have the card make the programs of the house itself and of its building, before there is a house to draw: the
     * reading of the file takes long enough for that. `Material.compile` makes every variant within its bits, eight and
     * more to a material, so it is asked for these few alone. In 1433 it was asked for every material there is, and
     * the loading mark stood at 96% until all their variants were made, most of them never drawn (OWNER, 1434). The rest
     * of the world is compiled by the frames drawn behind the mark, one variant each.
     */
    internal fun readyAhead() {
        if (ahead) return
        ahead = true
        val bits = Material.UserVariantFilterBit.DIRECTIONAL_LIGHTING or Material.UserVariantFilterBit.SHADOW_RECEIVER or Material.UserVariantFilterBit.FOG
        for (m in listOf(opaqueMaterial, piecesMaterial) + stages.loadAhead()) {
            compiling.incrementAndGet(); wanted++
            m.compile(Material.CompilerPriorityQueue.HIGH, bits, null) { compiling.decrementAndGet() }
        }
        engine.flush()
    }

    /**
     * Make ready what the entrance is about to show, [budgetNs] of it a call. Left to itself Filament compiles a
     * material's program in the frame that first draws it, and the blocks of the walls went to the card in the frame the
     * first of them came down: the house stood still for as long as that took, and only when the phone no longer had the
     * programs from last time (OWNER, 1433: "dlaczego się czasem przycina dom"). Returns how much of it is ready, 1 when all is.
     */
    internal fun warm(budgetNs: Long): Float {
        val parts = stageParts ?: return 0f
        val until = System.nanoTime() + budgetNs
        readyAhead()
        while (!prepared && System.nanoTime() < until) prepared = !stages.prepare(parts)
        val made = 1f - compiling.get().toFloat() / wanted.coerceAtLeast(1)
        return if (prepared) 0.5f + made / 2 else (stages.preparedShare(parts) + made) * 0.49f
    }

    private fun configureView() {
        view.isPostProcessingEnabled = true
        // Crisp edges matter more than film grain in a technical viewport.
        view.setAntiAliasing(View.AntiAliasing.NONE)
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
            enabled = true
            sampleCount = 4
        }
        setAmbientOcclusion(PresentationLook.model(RenderStyle.CONSTRUCTION))
        view.setShadowingEnabled(true)
        // Full resolution, always (round D). Render on demand draws a still house for seconds or minutes
        // from its last few frames; with dynamic resolution that last frame kept whatever scale the burst
        // ended at, so the same pose looked crisp once and soft the next time, and the slow turn pulsed.
        // CINEMATIC alone draws at a scale, one fixed for the window (`RenderBudget`).
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply { enabled = false }
        // The tone curve, named rather than inherited from the engine's default, so the look (and the
        // measured backdrop) cannot change with a Filament upgrade. The same curve as before: ACES (legacy).
        view.colorGrading = colorGrading
        view.blendMode = View.BlendMode.OPAQUE
        // The frame is opaque, so its light needs no alpha: R11G11B10F takes half the memory and tile bandwidth of the
        // default half-float buffer, under four samples a pixel (1414).
        view.renderQuality = View.RenderQuality().apply { hdrColorBuffer = View.QualityLevel.MEDIUM }
    }

    /**
     * Screen-space ambient occlusion, per look. In MODEL, per style:
     * Construction and Clay keep it — contact darkening at reveals and under
     * eaves is what makes the depth of an opening readable there —
     * Architectural keeps a subtle pass at half the intensity. The CLAY study
     * uses the donor viewer's radius, intensity and power; the LINE study has
     * none. Quality stays LOW in every mode: the mobile budget.
     */
    private fun setAmbientOcclusion(look: PresentationLook) {
        val ao = look.ambientOcclusion
        view.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply {
            enabled = ao != null
            quality = View.QualityLevel.LOW
            // Half-resolution occlusion, upsampled edge-aware: no blotches along the reveals (round D).
            upsampling = View.QualityLevel.HIGH
            intensity = ao?.intensity ?: 0f
            radius = ao?.radius ?: 0.35f
            power = ao?.power ?: 1f
        }
    }

    private fun applyKeyLight(look: PresentationLook, clockDriven: Boolean) {
        val lights = engine.lightManager
        val sun = lights.getInstance(sunEntity)
        lights.setIntensity(sun, look.sunLux)
        lights.setColor(sun, look.sunColor[0], look.sunColor[1], look.sunColor[2])
        sunBase = look.sunDirection
        sunShadows = look.shadows && !clockDriven
        if (!sunShadows) sunDriftDeg = 0.0
        val sunNow = if (sunShadows) com.buildplan.preview.presentation.SunDrift.rotated(look.sunDirection, sunDriftDeg) else look.sunDirection
        lights.setDirection(sun, sunNow[0], sunNow[1], sunNow[2])
        worldLook = look
        worldLight = null
    }

    /**
     * Everything a presentation sets outside the materials: backdrop, sun
     * (strength, colour, direction), sky fill, shadows, occlusion,
     * anti-aliasing, the grid and the ground sheet. MODEL restores exactly
     * the values the viewer was created with.
     */
    private fun applyLook(look: PresentationLook, clockDriven: Boolean) {
        lookHasGround = look.ground != null
        shownLook = look
        skybox?.setColor(look.background[0], look.background[1], look.background[2], 1.0f)
        applyKeyLight(look, clockDriven)
        val volume = look.volume
        if (volume == null) {
            leaveVolume()
            setSkyFill(look)
        } else {
            enterVolume(look, volume)
        }
        view.setShadowingEnabled(look.shadows)
        if (volume == null) setAmbientOcclusion(look) else hdr?.let { view.ambientOcclusionOptions = it.occlusionOptions() }
        view.setAntiAliasing(if (look.fxaa) View.AntiAliasing.FXAA else View.AntiAliasing.NONE)
        grid?.setColor(look.grid)
        ground?.let { sheet ->
            val colour = look.ground
            if (colour != null) sheet.setColor(colour)
            val wanted = colour != null
            if (wanted != groundShown) {
                if (wanted) filamentScene.addEntity(sheet.entity) else filamentScene.removeEntity(sheet.entity)
                groundShown = wanted
            }
        }
    }

    /**
     * The HDR look's environment and post-process volume (`presentation.CinematicLook`): the computed sky as skybox,
     * ambient light and reflections, the film curve and grade, bloom, vignette, the soft shadow filter, the sun's halo
     * and the camera. Built on first use; rebuilt only when the volume changes (the owner's effects quality).
     */
    private fun enterVolume(look: PresentationLook, volume: com.buildplan.preview.presentation.PostProcessVolume) {
        val env = environments.firstOrNull { it.volume == volume } ?: HdrEnvironment.build(engine, volume, look.ambientIntensity).also {
            environments.add(it)
            diagnostics.hdrEnvironmentsBuilt += 1
        }
        hdr = env
        val graded = volume.curve to volume.grade
        val film = gradings.getOrPut(graded) { HdrEnvironment.grading(engine, volume) }
        env.indirectLight.intensity = look.ambientIntensity
        filamentScene.skybox = env.skybox
        filamentScene.indirectLight = env.indirectLight
        view.colorGrading = film
        // The oldest sky leaves only once another stands in the scene.
        while (environments.size > ENVIRONMENTS_KEPT) environments.first { it !== env }.let { environments.remove(it); it.destroy(engine) }
        view.bloomOptions = env.bloomOptions()
        view.vignetteOptions = env.vignetteOptions()
        view.setShadowType(env.shadowType())
        view.softShadowOptions = env.softShadowOptions()
        camera.setExposure(volume.aperture, volume.shutterSeconds, volume.iso)
        val lights = engine.lightManager
        val sun = lights.getInstance(sunEntity)
        lights.setSunHaloSize(sun, volume.sunHaloSize)
        lights.setSunHaloFalloff(sun, volume.sunHaloFalloff)
        panoramaStep = -1
        volumeShown = true
        applyBudget()
    }

    /** Back to the plain environment every other look has: its skybox, harmonics, ACES curve, no bloom, no vignette, PCF. */
    private fun leaveVolume() {
        if (!volumeShown) return
        filamentScene.skybox = skybox
        filamentScene.indirectLight = indirectLight
        view.colorGrading = colorGrading
        view.bloomOptions = plainBloom
        view.vignetteOptions = plainVignette
        view.setShadowType(View.ShadowType.PCF)
        view.softShadowOptions = plainSoftShadows
        camera.setExposure(PLAIN_APERTURE, PLAIN_SHUTTER, PLAIN_ISO)
        val lights = engine.lightManager
        val sun = lights.getInstance(sunEntity)
        lights.setSunHaloSize(sun, plainHaloSize)
        lights.setSunHaloFalloff(sun, plainHaloFalloff)
        view.fogOptions = View.FogOptions()
        panoramaStep = -1
        volumeShown = false
        applyBudget()
    }

    /**
     * The sky fill. Its intensity is a parameter; its tint lives in the
     * harmonics, so a look with a different tint gets a new IndirectLight (a
     * handful of coefficients, no texture) in place of the old one.
     */
    private fun setSkyFill(look: PresentationLook) {
        val current = indirectLight
        if (current != null && look.ambientTint.contentEquals(ambientTint)) {
            current.intensity = look.ambientIntensity
            return
        }
        val next = IndirectLight.Builder()
            .irradiance(3, look.harmonics())
            .intensity(look.ambientIntensity)
            .build(engine)
        filamentScene.indirectLight = next
        current?.let { engine.destroyIndirectLight(it) }
        indirectLight = next
        ambientTint = look.ambientTint
    }

    private fun createEnvironment() {
        val bg = BACKGROUND
        skybox = Skybox.Builder().color(bg[0], bg[1], bg[2], 1.0f).build(engine).also { filamentScene.skybox = it }

        // Ambient light as spherical harmonics rather than an image: no IBL
        // asset to ship, nothing to load, and the preview stays fully offline.
        // Only the constant and the vertical term are set — a calm sky above,
        // a darker ground below (`PresentationLook.harmonics`).
        val look = PresentationLook.model(RenderStyle.CONSTRUCTION)
        indirectLight = IndirectLight.Builder()
            .irradiance(3, look.harmonics())
            .intensity(PresentationLook.MODEL_AMBIENT)
            .build(engine)
            .also { filamentScene.indirectLight = it }
        ambientTint = look.ambientTint

        sunEntity = EntityManager.get().create()
        val sunColor = PresentationLook.SUN_COLOR
        val sunDirection = PresentationLook.SUN_DIRECTION
        LightManager.Builder(LightManager.Type.SUN)
            .color(sunColor[0], sunColor[1], sunColor[2])
            .intensity(PresentationLook.MODEL_SUN_LUX)
            // Down, from the front left: a conventional architectural sun that
            // keeps the front facade lit and still gives the sides relief.
            .direction(sunDirection[0], sunDirection[1], sunDirection[2])
            .castShadows(true)
            // No perspective warp of the shadow map: it would change with every step of an orbit or the
            // idle turn and make the chimneys' shadow edges crawl (round D). The map is fitted to the
            // house, which does not change while it turns.
            .shadowOptions(LightManager.ShadowOptions().apply {
                mapSize = 2048
                lispsm = false
            })
            .sunAngularRadius(1.2f)
            .build(engine, sunEntity)
        filamentScene.addEntity(sunEntity)
    }

    // -----------------------------------------------------------------------
    // Model
    // -----------------------------------------------------------------------

    /**
     * Upload a model. The previous one is fully released first. [prepared] is the scene's presentation when it was
     * already derived off the main thread for this very scene (MARCOWKI-UI audit PERF-01); otherwise it is derived here.
     * Another version of the house already on the screen takes [prepareNext] and [exchange] instead.
     */
    fun setModel(scene: ModelScene, prepared: ScenePresentation? = null) {
        releaseModel()
        // Derived once, from the scene alone; a mode switch never derives anything again.
        val presentation = prepared ?: ScenePresentation.of(scene)
        val light = lightOf(presentation)
        install(light, presentation)
        for (circuit in presentation.exterior.circuits) circuits[circuit] = lampsOf(circuit, presentation.exterior)
        exterior = presentation.exterior
        settle(scene, presentation, ModelEntities.build(engine, scene, presentation, opaqueMaterial, translucentMaterial, lineMaterial, piecesMaterial, dressIn(light)))
        smoke = ChimneySmoke.build(engine, scene, plumeMaterial)
        layGround(scene, presentation)
        details = SeasonalRenderer(presentation.details, engine, filamentScene, opaqueMaterial)
        // v3.57.0: the scenery round the house, uploaded once; a look with a ground decides whether it is in the scene
        scenery = presentation.scenery?.let { SceneryEntities.build(engine, opaqueMaterial, turf.lawn, gardenMaterial, it) }
        estate = presentation.garden?.let { GardenRenderer(it, engine, filamentScene, gardenMaterial, scenery) }
        selectionBox = LineEntity.box(engine, lineMaterial, Selection.OUTLINE)
        diagnostics.modelUploads += 1
    }

    /** Whether [scene] is the one on the GPU: it is not uploaded again. */
    internal fun holds(scene: ModelScene) = uploadedScene === scene

    private fun lampsOf(circuit: Circuit, plan: ExteriorLighting) = ExteriorFixtures(circuit, plan.fixtures[circuit].orEmpty(), plan.strips[circuit].orEmpty())

    /** Everything that works with the uploaded house itself goes over to [entities]; the first state then dresses them. */
    private fun settle(scene: ModelScene, presentation: ScenePresentation, entities: ModelEntities) {
        uploadedScene = scene
        model = entities
        presentationStats = presentation.stats(scene)
        serviceRuns = presentation.wallServices
        bindRooms(scene, entities)
        wet.open(scene, entities, presentation.roomField)
        bursts.open(scene, presentation.coverByObject, com.buildplan.preview.presentation.Plot.grade(scene))
        stageParts = BuildStages.ScenePartsOf(scene, presentation.stages, entities.byId, presentation.bricks, presentation.floors)
        prepared = false
        tiles = presentation.roofCovers
        presentation.exterior.fixtures[Circuit.GARAGE]?.firstOrNull()?.let { lamp ->
            val p = lamp.mount
            for (o in scene.objects) {
                val b = o.bounds
                if (p.z !in b.min.z-0.09..b.max.z+0.09 || p.x !in b.min.x-0.9..b.max.x+0.9 ||
                    p.y !in b.min.y-2.0..b.max.y+2.0) continue
                val entity = entities.byId[o.id] ?: continue
                for ((i,part) in o.parts.withIndex()) when (part.part) {
                    GeometryPart.WALL, GeometryPart.WALL_PANEL, GeometryPart.SURFACE_REGION,
                    GeometryPart.DOOR_PANEL, GeometryPart.DOOR_LEAF, GeometryPart.ROOF_TRIM,
                    GeometryPart.LINEAR_SOLID, GeometryPart.BALCONY -> garageFaces.add(entity.instances[i])
                    else -> Unit
                }
            }
        }
        rippleRoof = entities.coveredIds.mapNotNull { scene.objectById(it) }.maxByOrNull { it.bounds.size.x * it.bounds.size.z }
        // Nothing of the new house is in the scene yet, and every part of it stands at rest.
        currentState = null
        gablesOf = null
        visibleNow = emptySet()
        shownNow = emptySet()
        bareNow = emptySet()
        roofBuildsNow = emptyMap()
        wallsNow = com.buildplan.preview.presentation.WallBricks.Frame.REST
        assembliesNow = emptyMap()
        overlaysNow = emptySet()
        opennessNow = emptyMap()
        liftsNow = emptyMap()
        liftedAway = emptySet()
        diagnostics.renderableObjects = entities.all.size
        diagnostics.visibleObjects = 0
    }

    /** What lies under the house and is cut to its size: the grid, the sheet, the contact shadow and the ground lines. */
    private fun layGround(scene: ModelScene, presentation: ScenePresentation) {
        clearGround()
        val footprint = GroundFootprint.of(scene.bounds)
        // In the scene only while the viewer asks for it (variant C: off at the start).
        grid = LineEntity.grid(engine, lineMaterial, footprint)
        // Uploaded once with the grid; the first state's look decides whether it is in the scene.
        ground = StaticSurface.build(engine, opaqueMaterial, footprint)
        contact = presentation.contact?.let { ContactShadowEntity.build(engine, lineMaterial, it) }
        groundLines = if (scene.bounds.isEmpty) emptyList() else LineEntity.groundLines(engine, lineMaterial, scene.bounds, footprint.gridY)
        lastCamera = null
    }

    private fun clearGround() {
        grid?.let { filamentScene.removeEntity(it.entity); it.destroy(engine) }
        grid = null
        gridShown = false
        ground?.let { filamentScene.removeEntity(it.entity); it.destroy(engine) }
        ground = null
        groundShown = false
        contact?.let { filamentScene.removeEntity(it.entity); it.destroy(engine) }
        contact = null
        contactShown = false
        for (line in groundLines) {
            filamentScene.removeEntity(line.entity)
            line.destroy(engine)
        }
        groundLines = emptyList()
        groundLineShown = -1
    }

    // -----------------------------------------------------------------------
    // The same house, changed
    // -----------------------------------------------------------------------

    /** The next version of the house on its way to the GPU. None of it is in the scene. */
    private inner class Incoming(val change: HouseChange) {
        val light = lightOf(change.presentation)
        val entities = ModelEntities.Builder(engine, change.scene, change.presentation, opaqueMaterial, translucentMaterial, lineMaterial, piecesMaterial,
            dressIn(light), requireNotNull(model), change)
        var scenery: SceneryEntities? = null
        var estate: GardenRenderer? = null
        private var yard = 0

        /** The next piece; false when all of it is there. */
        fun step(): Boolean {
            if (entities.step()) return true
            if (change.sameYard) return false
            val lot = change.presentation.garden
            when (yard++) {
                0 -> scenery = change.presentation.scenery?.let { SceneryEntities.build(engine, opaqueMaterial, turf.lawn, gardenMaterial, it) }
                1 -> estate = lot?.let { it.built = true; GardenRenderer(it, engine, filamentScene, gardenMaterial, scenery) }
                else -> return false
            }
            return true
        }

        fun drop() {
            entities.drop()
            scenery?.destroy(engine, filamentScene)
            estate?.destroy()
            engine.destroyTexture(light.rooms)
            engine.destroyTexture(light.facade)
        }
    }

    private var incoming: Incoming? = null
    private var preparedSince = 0L

    /**
     * Put another version of the house on the GPU, for no longer than [budgetNs] a call, while the one in the scene is
     * drawn. True once all of it is there and [exchange] may follow. A newer version asked for meanwhile takes over.
     */
    internal fun prepareNext(change: HouseChange, budgetNs: Long): Boolean {
        if (uploadedScene !== change.from || model == null) return false
        val next = incoming?.takeIf { it.change === change } ?: run { forgetNext(); preparedSince = System.nanoTime(); Incoming(change).also { incoming = it } }
        val until = System.nanoTime() + budgetNs
        while (next.step()) if (System.nanoTime() >= until) return false
        return true
    }

    /** The version being prepared is not wanted any more. */
    internal fun forgetNext() {
        incoming?.drop()
        incoming = null
    }

    private val paint = PaintFront()

    /** The fresh paint runs on by [ms]. True while it does: a frame is needed. */
    internal fun paintOn(ms: Double): Boolean = clearAway() or paint.step(ms)

    /**
     * The prepared version in place of the one in the scene, all of it between two frames. The world, the plot, the
     * snow, the wet, the light and the camera stay; [setState] and its companions, called for this frame as for every
     * other, then put the new house where the old one was. The old one's meshes that the new one does not draw with go.
     * [from]: where a new coat of paint begins to spread; null: it lies at once.
     */
    internal fun exchange(from: com.buildplan.preview.math.Vec3? = null) {
        val next = incoming ?: return
        val began = System.nanoTime()
        incoming = null
        val old = model ?: return next.drop()
        val change = next.change
        val laps = StringBuilder()
        var lap = began
        fun lap(what: String) { val t = System.nanoTime(); laps.append(what).append(' ').append((t - lap) / 1_000_000).append(' '); lap = t }
        stages.undress()
        dropLive()
        wallsNow = com.buildplan.preview.presentation.WallBricks.Frame.REST
        dropServices()
        for (e in overlaysNow) filamentScene.removeEntity(e)
        for (e in old.allEntities) filamentScene.removeEntity(e)
        old.leave(engine, leaving::addLast)
        lap("old")
        garageFaces.clear()
        receivers.clear()
        floorGain.clear()
        rippleLit = false
        wavingRoof = null
        wavingDeck = null
        rippleAt = RoofRipple.REST
        install(next.light, change.presentation)
        for (circuit in circuits.keys.toList()) if (circuit !in change.sameLamps) circuits.remove(circuit)?.destroy(engine, filamentScene)
        for (circuit in change.presentation.exterior.circuits) if (circuit !in circuits)
            circuits[circuit] = lampsOf(circuit, change.presentation.exterior).also { it.adjust(engine, lampLevels); it.tint(engine, tint) }
        exterior = change.presentation.exterior
        lap("light")
        val shown = currentState
        val entities = next.entities.finish()
        lap("entities")
        settle(change.scene, change.presentation, entities)
        lap("settle")
        paint.dry()
        shown?.let { s -> if (from != null) paint.begin(from, change, entities, s.presentation, s.style) }
        lap("paint")
        snow.follow(change)
        lap("snow")
        snowKey = null
        snowView = null
        if (!change.sameFlues) {
            smoke?.destroy(engine, filamentScene)
            smoke = ChimneySmoke.build(engine, change.scene, plumeMaterial)
        }
        if (!change.sameDetails) {
            details?.destroy()
            details = SeasonalRenderer(change.presentation.details, engine, filamentScene, opaqueMaterial)
        }
        if (!change.sameBox || contact != null || change.presentation.contact != null) layGround(change.scene, change.presentation)
        if (change.sameYard) {
            change.presentation.scenery?.let { scenery?.adopt(it) }
            change.presentation.garden?.let { estate?.adopt(it) }
        } else {
            snow.forgetLamps()
            turf.clear()
            next.estate?.let { new -> estate?.let(new::standAs) }
            scenery?.destroy(engine, filamentScene)
            estate?.destroy()
            scenery = next.scenery?.also { it.walkOn(snow.depth, snow::share) }
            estate = next.estate
            gardenShown = false
        }
        lap("rest")
        lastCamera = null
        diagnostics.modelSwaps += 1
        diagnostics.meshesKept = change.sameMesh.size
        diagnostics.exchangeMillis = (System.nanoTime() - began) / 1_000_000
        diagnostics.swapMillis = (System.nanoTime() - preparedSince) / 1_000_000
        android.util.Log.i(RenderDiagnostics.TAG, "house changed: ${change.sameMesh.size} of ${change.scene.renderableObjectIds.size} meshes kept, " +
            "${change.touched.size} parts new, ${diagnostics.swapMillis} ms to the GPU, ${diagnostics.exchangeMillis} ms in its frame: $laps")
    }

    private fun dropServices() {
        for (mesh in serviceMeshes.values.flatten()) {
            filamentScene.removeEntity(mesh.entity)
            mesh.destroy(engine)
        }
        serviceLevel = null
        serviceRuns = emptyMap()
        serviceMeshes.clear()
    }

    /**
     * Apply viewer state.
     *
     * Only what actually changed is touched: a style or presentation change
     * rewrites material, light and view parameters, a visibility change moves
     * entities in and out of the scene, a selection change updates one
     * object's emissive, its lines' ink and the outline box. Overlays follow
     * the objects they were derived from: an edge or a tile is in the scene
     * only while its object is, and only in a mode that draws it.
     */
    fun setState(state: ViewerState): Boolean {
        val entities = model ?: return false
        val scene = uploadedScene ?: return false
        val previous = currentState
        // Called every frame; nothing below is worth doing when nothing moved.
        if (previous == state && !appearanceDirty) return false

        // Only the depth of the snow: `setSnow` follows that by itself.
        if (previous != null && !appearanceDirty && previous.weather.snowLies == state.weather.snowLies &&
            state == previous.copy(weather = state.weather) && previous.weather == state.weather.copy(cover = previous.weather.cover, wind = previous.weather.wind)) {
            currentState = state
            return false
        }

        val mode = state.presentation
        val cinema = mode == PresentationMode.CINEMATIC
        val warm = cinema && state.weather.lit
        val look = if (cinema) CinematicLook.look(state.effects, state.weather) else mode.look(state.style, state.effects)
        val lookChanged = appearanceDirty || previous == null || previous.presentation != mode || previous.style != state.style || previous.effects != state.effects || (cinema && previous.weather != state.weather)
        // A new clock minute, broken clouds, snow falling out of the sun or a harder fall change only what a light is
        // given. No material rewrites or HDR uploads.
        if (!appearanceDirty && cinema && previous != null && previous.weather.clock != null && state.weather.clock != null &&
            previous.weather.mood == state.weather.mood && state == previous.copy(weather = state.weather)) {
            applyKeyLight(look, clockDriven = true)
            hdr?.indirectLight?.intensity = look.ambientIntensity
            currentState = state
            return true
        }
        val relit = cinema && !appearanceDirty && previous != null && previous.presentation == mode && previous.style == state.style &&
            previous.effects == state.effects && previous.weather.lit == state.weather.lit
        if (lookChanged) {
            appearanceDirty = false
            // Another hour or weather under the same lamps changes the light, not the walls: only the panes' sky does.
            if (relit) entities.applySky(mode, look) else entities.applyAppearance(engine, scene, mode, state.style, look, warm, tint)
            applyLook(look, cinema && state.weather.clock != null)
            look.ground?.let {
                val lawn = com.buildplan.preview.presentation.SceneryPalette.lawnOf(mode, it, state.weather.phase)
                scenery?.applyLook(mode, it, mode.stylizeOf(scene.bounds.max.y.toFloat()), lawn)
                turf.applyLook(lawn)
            }
            plants.applyLook(mode)
        }
        if ((lookChanged && !relit) || previous?.build != state.build) dressStages(scene, state)

        if (state.grid != gridShown) {
            grid?.let { if (state.grid) filamentScene.addEntity(it.entity) else filamentScene.removeEntity(it.entity) }
            gridShown = state.grid
        }


        // Restricted to what was actually uploaded, so the scene can only
        // ever be asked to show entities that exist.
        val visible = state.visibleObjectIds(scene) intersect scene.renderableObjectIds
        // A stage preview can hide the selected element while keeping it selected: its outline must go too.
        val visibleChanged = visible != visibleNow
        if (visibleChanged) {
            visibleNow = visible
            // v3.59.0: a roof being built shows its timber and tiles, not yet its own body (`setRoofBuilds`)
            syncSurfaces()
            diagnostics.visibleObjects = visible.count { entities.byId[it] != null }
        }
        // Without its roof a house ends at the ceiling; while it is being built the gables wait for the roof whole.
        if (gablesOf !== scene) { gablesOf = scene; cutNow.clear(); lowNow = emptySet(); gables = scene.objects.filter { it.standing != null || it.storey != null } }
        val storeyOnly = !state.isIsolating && (state.visibility == com.buildplan.preview.scene.VisibilityMode.GROUND_ONLY || state.visibility == com.buildplan.preview.scene.VisibilityMode.CUTAWAY || state.cutaway && state.lowest)
        for (o in gables) {
            val roof = o.standing?.roofId
            val cut = when {
                o.storey != null && storeyOnly -> o.storey
                roof != null && roof !in visible && !state.isIsolating && (state.cutaway || state.construction?.contains(roof) != false) -> o.standing
                else -> null
            }
            if (cut === cutNow[o.id]) continue
            entities.byId[o.id]?.stand(engine, o, cut)
            if (cut != null) cutNow[o.id] = cut else cutNow -= o.id
        }
        val low = if (storeyOnly) gables.mapNotNullTo(HashSet()) { o -> o.id.takeIf { o.storey != null } } else emptySet()
        if (low != lowNow) lowNow = low

        if (visibleChanged || lookChanged || previous.visibility != state.visibility ||
            previous.construction != state.construction || previous.gardenStage != state.gardenStage || previous.isIsolating != state.isIsolating) {
            details?.sync(state, shownNow, liftedAway)
            syncInteriors(warm || mode == PresentationMode.DUSK)
            // Existing lamps survive a direct floor switch, even when there is no roof animation.
            updateInteriorBrightness()
            val outside = (warm || mode == PresentationMode.DUSK) &&
                !state.underConstruction && !state.isIsolating
            syncExterior(entities, outside)
        }

        // The contact shadow: MODEL only, and only while what is shown stands over (nearly) the whole footprint —
        // never the shadow of hidden parts (an isolated wall, the attic alone, a stage before the foundations).
        val wantsContact = mode == PresentationMode.MODEL && contact?.shape?.covers(visible) == true
        if (wantsContact != contactShown) {
            contact?.let { if (wantsContact) filamentScene.addEntity(it.entity) else filamentScene.removeEntity(it.entity) }
            contactShown = wantsContact
        }

        val overlays = refreshOverlays(state, visible)

        val selectionChanged = previous?.selectedObjectId != state.selectedObjectId
        if (selectionChanged || lookChanged) {
            previous?.selectedObjectId?.let { entities.byId[it]?.setSelected(false) }
            // v3.55.2 (OWNER): a tapped element is not lit up — its words open in the sheet, its colours stay its own.
            if (Selection.LIGHTS_UP) state.selectedObjectId?.let { entities.byId[it]?.setSelected(true) }
            entities.inkEdges(look, state.selectedObjectId)
        }
        if (selectionChanged || lookChanged || visibleChanged) {
            val selected = state.selectedObjectId
            updateSelectionBox(scene, selected?.takeUnless { entities.outlines(it, overlays) }, visible)
        }

        currentState = state
        return true
    }

    /** The house in the materials it is built of, for as long as it is unfinished or being put up. */
    private fun dressStages(scene: ModelScene, state: ViewerState) {
        val mode = state.presentation
        val look = if (mode == PresentationMode.CINEMATIC) CinematicLook.look(state.effects, state.weather) else mode.look(state.style, state.effects)
        stages.dress(stageParts ?: return, state.build, wallsNow.finish != null, mode, look,
            { mode.appearanceOf(state.style, it, it.materialId?.let(scene.materials::get), scene.styling) }, mode.stylizeOf(scene.bounds.max.y.toFloat()))
    }

    private var spending: SpendingRenderer? = null

    /** The walls that go on over the ceiling, and those of them cut at it now ([ObjectEntity.stand]). */
    private var gables: List<SceneObject> = emptyList()
    private var gablesOf: ModelScene? = null
    private val cutNow = HashMap<String, com.buildplan.preview.scene.Standing>()
    /** Those cut at the end of the lowest storey, which is all that is shown. */
    private var lowNow: Set<String> = emptySet()
    private var smoking: Triple<Set<String>, Set<String>, Set<String>>? = null

    /** The statistics standing in the scene, or none (1425). Called once a frame; true when a frame is needed. */
    internal fun setSpending(form: com.buildplan.preview.presentation.SpendingForm?): Boolean {
        if (form == null && spending == null) return false
        val drawn = spending ?: SpendingRenderer(engine, filamentScene, opaqueMaterial).also { spending = it }
        val state = currentState
        val night = state != null && (state.presentation == PresentationMode.DUSK || state.presentation == PresentationMode.CINEMATIC && state.weather.lit)
        return drawn.update(form, night, snowDepth)
    }

    /** What of the walls is being laid and finished now ([setWalls]). */
    private var wallsNow = com.buildplan.preview.presentation.WallBricks.Frame.REST

    /**
     * Lay the walls block by block: each of [now]'s is drawn as its blocks, as far as they are down, and its own surface
     * waits for the last of them. While the house is being put up everything stands raw and the finish goes over it last.
     * Called after [setState]. True when a frame is needed.
     */
    internal fun setWalls(now: com.buildplan.preview.presentation.WallBricks.Frame): Boolean {
        val before = wallsNow
        if (now == before) return false
        val scene = uploadedScene ?: return false
        val parts = stageParts ?: return false
        wallsNow = now
        stages.raise(now.finish?.let { (scene.bounds.min.y - 0.5 + (scene.bounds.size.y + 1.0) * it).toFloat() })
        if ((now.finish == null) != (before.finish == null)) currentState?.let { dressStages(scene, it) }
        stages.lay(parts.bricks, now.laid)
        if (now.floors != before.floors) stages.cast(parts.floors, now.floors)
        if (now.laid.keys != before.laid.keys) rebare()
        return true
    }

    /**
     * The overlays a state shows. An open door or window draws no edges: its lines were derived where it stands
     * closed, and a leaf turned away from them would leave them hanging in the opening.
     */
    private fun refreshOverlays(state: ViewerState, visible: Set<String>): Set<Int> {
        val entities = model ?: return overlaysNow
        val open = opennessNow.keys
        // v3.56.0: an object on its way into view draws no edges either — they were derived where it stands at rest
        val away = open + liftedAway + bareNow + liveHides
        val overlays = entities.overlaysFor(visible, state.presentation, state.selectedObjectId, if (away.isEmpty()) visible else visible - away, bareNow, lowNow)
        if (overlays != overlaysNow) {
            for (e in overlaysNow - overlays) filamentScene.removeEntity(e)
            for (e in overlays - overlaysNow) filamentScene.addEntity(e)
            overlaysNow = overlays
        }
        return overlays
    }

    /** The openness of every door and window that is not shut (0 closed … 1 open). */
    private var opennessNow: Map<String, Float> = emptyMap()

    /**
     * Place the doors and windows: each open one's moving part at its openness, each that shut back at rest.
     * True when anything moved (a frame is needed). Only transforms change; nothing is uploaded.
     */
    /** v3.55.3: the chimneys' smoke at [nowMs], in the as-built looks only. True when a frame is needed. */
    val hasSmoke get() = smoke != null && currentState?.presentation?.showsSmoke == true

    fun setSmoke(nowMs: Long, slow: Boolean, reduced: Boolean, resting: Boolean = false): Boolean {
        val mode = currentState?.presentation ?: return false
        // A chimney cut at the ceiling has no mouth.
        val smoking = smoking?.takeIf { it.first === visibleNow && it.second === lowNow }?.third
            ?: (if (lowNow.isEmpty()) visibleNow else visibleNow - lowNow).also { smoking = Triple(visibleNow, lowNow, it) }
        return smoke?.update(filamentScene, nowMs, mode.showsSmoke && !reduced && currentState?.build == null, smoking, slow, resting) ?: false
    }

    /** v3.57.0: the scenery round the house (`presentation.Scenery`), or null for a scene with nothing standing. */
    private var scenery: SceneryEntities? = null
    private var estate: GardenRenderer? = null
    private var details: SeasonalRenderer? = null
    private var tint = LampTint.AMBER
    private var lampLevels = LampLevels()

    /** No new geometry, material or light entities on a slider change. */
    internal fun setLampLevels(next: LampLevels): Boolean {
        if (next == lampLevels) return false
        lampLevels = next
        for (group in circuits.values) group.adjust(engine, next)
        model?.let { syncExterior(it, exteriorOn) }
        return true
    }
    private var appearanceDirty = false

    internal fun setLandscape(garden: Garden?, colour: LampTint) {
        if (tint != colour) {
            tint = colour
            appearanceDirty = true
            for (group in circuits.values) group.tint(engine, colour)
        }
        if (garden == null) return
        if (garden === estate?.garden) {
            // The same lot with another planting: only the lights under the trees have moved.
            if (garden.exterior !== exterior) lightGarden(garden)
            return
        }
        turf.clear()
        scenery?.destroy(engine, filamentScene)
        snow.forgetLamps()
        estate?.destroy()
        scenery = SceneryEntities.build(engine, opaqueMaterial, turf.lawn, gardenMaterial, garden.scenery).also { it.walkOn(snow.depth, snow::share) }
        estate = GardenRenderer(garden, engine, filamentScene, gardenMaterial, scenery, newPlot = !garden.built)
        lightGarden(garden)
        appearanceDirty = true
    }

    private fun lightGarden(garden: Garden) {
        gardenShown = false
        exterior = garden.exterior
        for (key in Circuit.entries.filter { it.garden }) {
            circuits.remove(key)?.destroy(engine, filamentScene)
            val fixtures = garden.exterior.fixtures[key] ?: continue
            circuits[key] = ExteriorFixtures(key, fixtures, emptyList()).also { it.adjust(engine, lampLevels); it.tint(engine, tint) }
        }
    }

    internal fun openGate(entity: Int): GateMove? = estate?.open(entity)
    internal val fenceRising: Boolean get() = estate?.rising == true

    private val birds = BirdRenderer(engine, filamentScene, ::loadMaterial)

    /** The birds over [air], or null for none. Called after [setScenery], which knows whether there is a world to fly in, and its light. */
    internal fun setBirds(flying: com.buildplan.preview.presentation.Birds?, air: com.buildplan.preview.presentation.BirdAir?, moved: Boolean): Boolean =
        birds.update(flying.takeIf { sceneryShown }, air, worldLight, moved)

    /** Where the island's waters leave the rock, x, y, z about the middle of the lawn; none while there is no island. */
    internal val falls: FloatArray get() = islandRock.falls
    internal val snowDepth: Float get() = snow.depth
    /** The roof whose tiles stir by themselves. */
    internal val widestRoof: SceneObject? get() = rippleRoof

    /**
     * What grows in the garden, and the plant in hand while it is edited. Off the same switch as the rest of the scenery.
     * [clockMs] is null on a frame the wind sits out.
     */
    internal fun setPlants(
        bed: com.buildplan.preview.presentation.PlantBed?, editing: Boolean, chosen: Int?, held: com.buildplan.preview.presentation.HeldPlant?,
        clockMs: Long?, nowMs: Long, instant: Boolean,
    ): Boolean {
        val lot = estate?.garden?.scenery
        if (bed !== plantedBed || lot !== plantedLot) {
            plantedBed = bed
            plantedLot = lot
            if (bed != null && lot != null) scenery?.solids = com.buildplan.preview.presentation.DogWay.solids(bed, lot)
        }
        // The garden is planned in full, whatever stands of it so far.
        val stand = if (editing) com.buildplan.preview.presentation.PlantStand.ALL else plantStand
        val blades = turf.update(lawnLies, if (white > 0f) snow.depth else 0f, wet.amount * (1f - white), currentState?.weather?.wind ?: 0f, clockMs) or
            turf.mow(houseClockMs.takeIf { siteKinds.let { k -> k == null || com.buildplan.preview.presentation.SceneryKind.MOWER in k } })
        return plants.update(sceneryShown, stand, lot, bed, editing, chosen, held, clockMs, currentState?.weather?.wind ?: 0f, nowMs, instant) || blades
    }
    private var houseClockMs = 0L
    /** What of the garden stands while the house is being built. */
    internal var plantStand = com.buildplan.preview.presentation.PlantStand.ALL
    private var plantedBed: com.buildplan.preview.presentation.PlantBed? = null
    private var plantedLot: com.buildplan.preview.presentation.Scenery? = null
    private var sceneryShown = false

    private var lookHasGround = false
    private var exterior: ExteriorLighting? = null
    private var bake: FacadeLightmap? = null

    private val circuits = mutableMapOf<Circuit, ExteriorFixtures>()
    private var switchedOff = emptySet<Circuit>()
    private var exteriorOn = false
    private var gardenShown = false

    internal fun setLightSwitches(off: Set<Circuit>): Boolean {
        if (switchedOff == off) return false
        switchedOff = off
        model?.let { syncExterior(it, exteriorOn) }
        return true
    }

    private fun syncExterior(entities: ModelEntities, on: Boolean) {
        exteriorOn = on
        val plan = exterior ?: return
        for ((key, group) in circuits) {
            val visible = on && when (key) {
                Circuit.FRONT_GABLE, Circuit.REAR_GABLE -> plan.gables.any {
                    it.circuit == key && it.owner in shownNow && it.roof in shownNow
                }
                Circuit.FRONT_BALCONY, Circuit.REAR_BALCONY -> plan.balconies.any {
                    it.circuit == key && it.owner in shownNow
                }
                else -> !key.garden || gardenShown
            }
            group.show(engine, filamentScene, opaqueMaterial, visible, key !in switchedOff)
        }
        // The garage fitting illuminates just the outer skin of its own wall.
        plan.fixtures[Circuit.GARAGE]?.firstOrNull()?.let { lamp ->
            val at = lamp.mount
            val power = if (on && Circuit.GARAGE !in switchedOff) lampLevels.power(false) else 0f
            for (mi in garageFaces) mi.setParameter("sconce", at.x.toFloat(), at.y.toFloat(), at.z.toFloat(), power)
        }
        val field = bake ?: return
        val b = field.bounds
        fun level(key: Circuit) = if (key !in switchedOff && circuits[key]?.shown == true) lampLevels.power(false) else 0f
        val front = level(Circuit.FRONT_GABLE)
        val entry = level(Circuit.FRONT_BALCONY)
        val back = level(Circuit.REAR_GABLE)
        val terrace = level(Circuit.REAR_BALCONY)
        for ((id, parts) in field.receivers) {
            val obj = entities.byId[id] ?: continue
            for (i in parts) {
                val instance = obj.instances[i]
                instance.setParameter("facadeSwitches", front, entry, back, terrace)
                if (on) {
                    instance.setParameter("facadeProjection", b.min.x.toFloat(), b.min.y.toFloat(),
                        (1 / b.size.x).toFloat(), (1 / b.size.y).toFloat())
                    instance.setParameter("facadeDepth", field.frontZ, field.rearZ)
                    instance.setParameter("facadeLight", requireNotNull(houseLight).facade, facadeSampler)
                }
            }
        }
    }

    /**
     * The plot before the garden (`presentation.SiteMotion`): [now] is how far the ground works are, null outside a
     * house of one's own. Called after [setScenery], whose lawn it takes away while bare earth lies there.
     */
    internal fun setSite(now: com.buildplan.preview.presentation.SiteFrame?, enabled: Boolean, warming: Boolean): Boolean {
        val state = currentState ?: return false
        val look = shownLook ?: return false
        val show = enabled && !state.isIsolating
        // Asked every frame. While the house still warms up behind its loading screen, the frame does not wait for the earth.
        val site = estate?.garden?.takeIf { (show && now != null || warming) && (it.siteReady || !warming) }?.site
        val changed = stages.site(site, now.takeIf { show }, state.build, lookHasGround, state.presentation, look,
            white, state.presentation == PresentationMode.CINEMATIC && state.weather.phase == com.buildplan.preview.presentation.SunPhase.NIGHT, warming && show)
        val kinds = if (!show || now == null) null else com.buildplan.preview.presentation.SiteScenery.kinds(now, state.build)
        siteNow = now.takeIf { show }
        siteKinds = kinds
        plantStand = when {
            kinds == null || com.buildplan.preview.presentation.SceneryKind.BUSH in kinds -> com.buildplan.preview.presentation.PlantStand.ALL
            com.buildplan.preview.presentation.SceneryKind.TREE in kinds -> com.buildplan.preview.presentation.PlantStand.TREES
            else -> com.buildplan.preview.presentation.PlantStand.NONE
        }
        lawnLies = sceneryShown && (kinds == null || com.buildplan.preview.presentation.SceneryKind.BASE in kinds)
        // Whatever draws the ground now has the pictures of this plot before it is drawn at all.
        val laid = turf.follow(estate?.garden, estate, scenery?.lawn, stages.soils.orEmpty())
        return (scenery?.limit(filamentScene, kinds) == true) || changed || laid
    }

    private var siteNow: com.buildplan.preview.presentation.SiteFrame? = null
    /** The garden's own lawn is in the scene. */
    private var lawnLies = false
    private var siteKinds: Set<com.buildplan.preview.presentation.SceneryKind>? = null

    /** How white the snow makes what it does not cover: leaves, rock, clods. In steps, so a slow fall writes few parameters. */
    private var white = 0f
    private var snowKey: SnowKey? = null
    private var snowView: SnowRenderer.View? = null
    private var snowAway: Set<String> = emptySet()
    private var snowAwayOf: Triple<Any, Any, Any>? = null
    private var snowLaid: Set<String> = emptySet()

    /**
     * The snow on what stands now. Called last of the scene's own steps, once everything knows its place; [instant] with
     * the animations off, [waiting] while the house is still making its entrance. True when a frame is needed: never
     * while the weather and the house rest.
     */
    internal fun setSnow(nowMs: Long, instant: Boolean, waiting: Boolean, clockMs: Long): Boolean {
        val state = currentState ?: return false
        val scene = uploadedScene ?: return false
        val lies = state.weather.cover
        if (lies <= 0f && snow.depth == 0f && white == 0f && snowView == null) { snow.waves.clear(); return false }
        val lot = estate
        // A part still coming down, a roof being tiled, a deck being laid: nothing lies on it yet.
        val away = snowAwayOf?.takeIf { it.first === liftedAway && it.second === roofBuildsNow && it.third === assembliesNow && snowLaid == wallsNow.laid.keys }?.let { snowAway }
            ?: (liftedAway + roofBuildsNow.keys + assembliesNow.keys + wallsNow.laid.keys).also { snowAway = it; snowAwayOf = Triple(liftedAway, roofBuildsNow, assembliesNow); snowLaid = wallsNow.laid.keys }
        val drawn = state.presentation == PresentationMode.CINEMATIC && !state.isIsolating && !state.presentation.seeThrough
        val ground = sceneryShown || lookHasGround && siteNow != null
        val fence = lot?.stands == true
        val view = snowView?.takeIf { it.drawn == drawn && it.shown === shownNow && it.away === away && it.ground == ground && it.fence == fence && it.low === lowNow &&
            it.gate === lot?.gatePlace && it.wicket === lot?.wicketPlace }
            ?: SnowRenderer.View(drawn, shownNow, away, ground, fence, lot?.gatePlace, lot?.wicketPlace, lowNow).also { snowView = it }
        val at = siteNow
        val moving = waiting || away.isNotEmpty() || at != null && (at.at != kotlin.math.floor(at.at) || at.lawn != 0f && at.lawn != 1f)
        val changed = snow.update(snowOn(state, scene, lot?.garden, at), moving, view, lies, lot?.pools,
            com.buildplan.preview.presentation.SnowLook.of(state.weather), wet.amount, nowMs, instant, clockMs, if (state.weather.falls == com.buildplan.preview.presentation.Falling.SNOW) state.weather.fall else 0f)
        if (drawn && snow.depth > 0f) { bursts.lit(worldLight); snow.sweep?.let(bursts::prepare) }
        val depth = if (drawn) com.buildplan.preview.presentation.SnowLook.sunk(snow.depth, wet.amount) else 0f
        val now = kotlin.math.round(com.buildplan.preview.presentation.SnowShown.whiteness(depth) * 32f) / 32f
        if (now != white) {
            white = now
            plants.snow(now)
            worldLight = null
        }
        scenery?.walkOn(depth, snow::share)
        if (lies <= 0f && snow.depth == 0f) snowView = null
        return changed
    }

    /** What the snow falls on now, in the words `BuildStages.site` goes by. */
    private fun snowOn(state: ViewerState, scene: ModelScene, lot: Garden?, at: com.buildplan.preview.presentation.SiteFrame?): SnowKey {
        val open = at?.open == true
        val ground = com.buildplan.preview.presentation.SnowGround(
            lawn = siteKinds?.contains(com.buildplan.preview.presentation.SceneryKind.PATH) ?: true, fence = gardenShown, pit = open,
            footings = open && at.strips > 0f,
            slab = lot?.site?.slab != null && at != null && (state.build != null || !at.garden) && at.at > 3f)
        val standing = state.construction?.takeIf { state.underConstruction } ?: scene.renderableObjectIds
        return snowKey?.takeIf { it.scene === scene && it.garden === lot && it.ground == ground && (it.standing === standing || it.standing == standing) }
            ?: SnowKey(scene, standing, tiles, lot, ground).also { snowKey = it }
    }

    private var shownLook: PresentationLook? = null

    /** The island stays in place during construction and while the idle clock is paused. */
    fun setScenery(enabled: Boolean, clockMs: Long, nowMs: Long, instant: Boolean = false, editing: Boolean = false, warming: Boolean = false): Boolean {
        val state = currentState ?: return false
        val items = scenery ?: return false
        val show = enabled && state.presentation.showsScenery && lookHasGround && !state.isIsolating
        sceneryShown = show
        val changed = items.update(engine, filamentScene, show, clockMs)
        houseClockMs = clockMs
        val island = if (show && state.presentation == PresentationMode.CINEMATIC) estate?.garden else null
        // The deck is generated off this thread; until it is ready the island simply has no clouds yet.
        if (island != null && atmosphere == null && SeaBuffers.ready()) {
            val material = airMaterial ?: loadMaterial("materials/atmosphere.filamat").also { airMaterial = it }
            val sea = seaMaterial ?: loadMaterial("materials/sea.filamat").also { seaMaterial = it }
            val stone = rockMaterial ?: loadMaterial("materials/rock.filamat").also { rockMaterial = it }
            val leaf = leafMaterial ?: loadMaterial("materials/leaves.filamat").also { leafMaterial = it }
            atmosphere = Atmosphere(engine, filamentScene, material, sea, stone, leaf, worldPictures, water(), ::loadMaterial).also { it.wet(shownWet.coerceAtLeast(0f)) }
        }
        val aerial = island != null && !editing
        if (aerial != aerialVolume) lastCamera = null
        aerialVolume = aerial
        val radius = uploadedScene?.site?.radius ?: 1.0
        val light = worldLight ?: worldLook?.let {
            val sun = if (sunShadows) com.buildplan.preview.presentation.SunDrift.rotated(it.sunDirection, sunDriftDeg) else it.sunDirection
            com.buildplan.preview.presentation.WorldLight.of(it, sun, white).also { l -> worldLight = l }
        }
        val sky = atmosphere?.update(island, radius, state.weather, light, clockMs, nowMs) ?: false
        val air = islandRock.update(if (show) estate?.garden else null, radius, light, atmosphere?.deckTop, clockMs) || sky
        val building = warming || (state.underConstruction && !state.gardenStage)
        val reveal = show && !editing && !building
        val lotChanged = estate?.update(reveal,
            (exteriorOn || (state.gardenStage && (state.presentation == PresentationMode.DUSK ||
                state.presentation == PresentationMode.CINEMATIC && state.weather.phase != com.buildplan.preview.presentation.SunPhase.DAY))) &&
                Circuit.FENCE !in switchedOff, tint, lampLevels, nowMs, instant, building) ?: false
        val gardenChanged = gardenShown != reveal
        if (gardenChanged) {
            gardenShown = reveal
            for ((key, group) in circuits) if (key.garden) {
                group.show(engine, filamentScene, opaqueMaterial, exteriorOn && reveal, key !in switchedOff)
            }
        }
        val sheetWanted = lookHasGround && !show
        if (sheetWanted != groundShown) {
            ground?.let { if (sheetWanted) filamentScene.addEntity(it.entity) else filamentScene.removeEntity(it.entity) }
            groundShown = sheetWanted
            return true
        }
        return changed || gardenChanged || lotChanged || air
    }

    /**
     * Rain out of doors: the wet, the puddles and the rings in them. [clockMs] is the house's clock, null where nothing
     * may move. Called after [setScenery] and [setSite], whose light and ground it needs. True when a frame is needed.
     */
    internal fun setRain(clockMs: Long?, nowMs: Long, instant: Boolean): Boolean {
        val state = currentState ?: return false
        val scene = uploadedScene ?: return false
        val changed = wet.update(state.presentation, state.weather, scene, estate?.garden, scenery, estate, stages.soils, worldLight, white, clockMs, nowMs, instant)
        // Snow on a leaf or a rock hides the wet on it.
        val bare = wet.amount * (1f - white)
        if (bare != shownWet) {
            shownWet = bare
            plants.wet(shownWet)
            islandRock.wet(shownWet)
            atmosphere?.wet(shownWet)
        }
        return changed
    }

    /** Whether a wave on roof [id] can throw anything: the cinematic look with the whole house on its plot. */
    private fun throwsOff(id: String): Boolean {
        val state = currentState ?: return false
        return com.buildplan.preview.presentation.BurstWaves.stands(state, sceneryShown, visibleNow, roofBuildsNow.keys, id)
    }

    /** v3.56.0: where the objects coming into view or answering a touch stand now (`presentation.ObjectLift`). */
    private var liftsNow: Map<String, com.buildplan.preview.presentation.Lift> = emptyMap()

    /**
     * Place every lifted object, and put back each one whose lift is over. True when anything moved (a frame is
     * needed). Only transforms change: nothing is uploaded, added or removed.
     */
    fun setLifts(lifts: Map<String, com.buildplan.preview.presentation.Lift>): Boolean {
        val entities = model ?: return false
        val scene = uploadedScene ?: return false
        if (lifts == liftsNow) return false
        val middle = scene.bounds.center
        for (id in lifts.keys + liftsNow.keys) {
            val lift = lifts[id]
            val before = liftsNow[id]
            if (lift == before) continue
            val obj = scene.objectById(id) ?: continue
            // out of the house in plan: from its middle to the object's (an object at the middle is not pushed)
            val c = obj.bounds.center
            val ox = (c.x - middle.x).toFloat()
            val oz = (c.z - middle.z).toFloat()
            val len = kotlin.math.sqrt(ox * ox + oz * oz)
            val outX = if (len > 0.05f) ox / len else 0f
            val outZ = if (len > 0.05f) oz / len else 0f
            entities.setLift(engine, id, lift?.takeUnless { it.atRest }?.let { com.buildplan.preview.presentation.ObjectLift.matrix(it, obj.bounds, outX, outZ) })
            // v3.57.1: the glow of a thing just appearing, over the look's own emissive
            val glow = lift?.glow ?: 0f
            if (glow != (before?.glow ?: 0f)) entities.byId[id]?.setGlow(glow)
        }
        liftsNow = lifts
        // away from its place (arriving): not a touch's small swell or a fading glow, which keep their edges
        val away = lifts.filterValues { it.away }.keys
        if (away != liftedAway) {
            liftedAway = away.toSet()
            currentState?.let { details?.sync(it, shownNow, liftedAway) }
            currentState?.let { refreshOverlays(it, visibleNow) }
        }
        return true
    }

    /** The objects standing away from their place now: their edges wait until they arrive. */
    private var liftedAway: Set<String> = emptySet()

    /** v3.58.0: the elements whose pieces are assembling now (`presentation.PieceAssembly`), with the material's `assemble`. */
    private var assembliesNow: Map<String, List<Float>> = emptyMap()

    /**
     * Assemble each element's pieces — a roof's tiles, a deck's boards, a terrace's slabs: [assemblies] is the
     * material's `assemble` per element id; an element left out lies whole (its parameter is zero, the material
     * exactly as before). True when anything changed (a frame is needed).
     */
    fun setAssemblies(assemblies: Map<String, List<Float>>): Boolean {
        val entities = model ?: return false
        if (assemblies == assembliesNow) return false
        for (id in assemblies.keys + assembliesNow.keys) {
            val a = assemblies[id]
            if (a == assembliesNow[id]) continue
            val entity = entities.byId[id] ?: continue
            for (instance in entity.pieceInstances) setAssemble(instance, a)
        }
        assembliesNow = assemblies
        return true
    }

    private fun setAssemble(instance: MaterialInstance, a: List<Float>?) {
        if (a == null) instance.setParameter("assemble", 0f, 0f, 0f, 0f) else instance.setParameter("assemble", a[0], a[1], a[2], a[3])
    }

    private var rippleRoof: SceneObject? = null
    private var wavingRoof: SceneObject? = null
    private var rippleAt = RoofRipple.REST

    private var rippleLit = false

    internal fun setRoofRipple(progress: Float, target: String?, waves: com.buildplan.preview.presentation.RoofWaves, now: Long): Boolean {
        val roof = target?.let { uploadedScene?.objectById(it) } ?: rippleRoof ?: return false
        val weather = currentState?.weather
        val thrown = bursts.update(roof.id, progress, if (target != null) waves else null, { byHand -> weather?.let { com.buildplan.preview.presentation.RoofBurst.dose(it, wet.amount, byHand, snow.depth) } },
            snow.depth, ::throwsOff, worldLight, now)
        if (rippleAt == RoofRipple.REST && progress == RoofRipple.REST) return thrown
        val old = wavingRoof
        val reset = if (old != null && old !== roof) wave(old, RoofRipple.REST) else false
        wavingRoof = if (progress == RoofRipple.REST) null else roof
        // The snow on it takes the same fronts and keeps them a while longer.
        if (progress != RoofRipple.REST) snow.waves.hear(roof.id, roof.bounds, if (target != null) waves.elapsed(now) else floatArrayOf(progress * RoofRipple.DURATION_MS), target != null)
        return wave(roof, progress, if (target != null) waves else null, now) || reset || thrown
    }

    private fun wave(roof: SceneObject, progress: Float, waves: com.buildplan.preview.presentation.RoofWaves? = null, now: Long = 0): Boolean {
        val obj = model?.byId?.get(roof.id) ?: return false
        val cover = obj.cover ?: return false
        val active = roof.id in visibleNow && roof.id !in roofBuildsNow && progress != RoofRipple.REST
        val at = if (active) progress else RoofRipple.REST
        // Inside light is independent of the garden and facade switches.
        val light = active && exteriorOn
        if (rippleAt == at && rippleLit == light) return false
        val alongX = roof.bounds.size.x > roof.bounds.size.z
        val dx = if (alongX) 1f else 0f
        val dz = if (alongX) 0f else 1f
        val front = if (active) RoofRipple.front(roof.bounds, progress) else 0f
        fun next(i: Int) = waves?.front(roof.bounds, i, now) ?: 10000f
        val f2 = next(1)
        val f3 = next(2)
        val f4 = next(3)
        val f5 = next(4)
        cover.instance.setParameter("waveFronts", f2, f3, f4, f5)
        cover.instance.setParameter("roofRipple", dx, dz, front, if (active) RoofRipple.HEIGHT else 0f)
        if (light || rippleLit) {
            for (i in roof.parts.indices) {
                val type = roof.parts[i].part
                if (type == GeometryPart.ROOF || type == GeometryPart.ROOF_PLANE) {
                    obj.instances[i].setParameter("waveFronts", f2, f3, f4, f5)
                    obj.instances[i].setParameter("roofRipple", dx, dz, front, if (light) 1f else 0f)
                }
            }
        }
        rippleAt = at
        rippleLit = light
        return true
    }

    /** v3.59.0: the roofs being built now (`presentation.RoofBuild`), each with what is drawn of it. */
    private var roofBuildsNow: Map<String, com.buildplan.preview.presentation.RoofBuild.Frame> = emptyMap()

    /** The roofs whose own body and flashings are not drawn now, only their timber and tiles as far as they are laid; and the walls still being laid. */
    private var bareNow: Set<String> = emptySet()

    /** The roofs that carry a covering in the look shown: the roofs a build can be played on. */
    /** The terraces whose boards or slabs may answer a touch with a wave: in every look, but not from under the snow. */
    fun wavingDeckIds(): Set<String> {
        val all = model?.deckIds ?: return emptySet()
        if (snow.depth <= 0.01f) return all
        // Under snow only those whose wave clears them.
        val map = snow.sweep ?: return emptySet()
        if (deckedFor !== map) { deckedFor = map; decked = all.filterTo(HashSet()) { id -> map.regions.any { it.id == id } } }
        return decked
    }
    private var deckedFor: com.buildplan.preview.presentation.SnowSweep? = null
    private var decked: Set<String> = emptySet()

    /** What a touch on terrace [id], or on the open plot at ([x], [z]), clears of snow; null where there is nothing to clear. */
    internal fun clearable(id: String?, x: Double, z: Double): com.buildplan.preview.presentation.SnowSweep.Region? {
        val state = currentState ?: return null
        if (snow.depth <= 0.004f || state.presentation != PresentationMode.CINEMATIC || state.isIsolating) return null
        val map = snow.sweep ?: return null
        return if (id != null) map.regions.firstOrNull { it.id == id } else if (gardenShown) map.regionAt(x, z) else null
    }

    /** Clear [place]: its snow runs off before a front that sets off at [now] of the frame clock. */
    internal fun clear(place: com.buildplan.preview.presentation.SnowSweep.Region, now: Long, atOnce: Boolean): Boolean {
        if (!snow.clear(place, now, atOnce)) return false
        cleared = place
        val dose = currentState?.weather?.let { com.buildplan.preview.presentation.RoofBurst.dose(it, wet.amount, true, snow.depth) }
        if (!atOnce && dose != null && dose.snow) bursts.clear(place.id, now, dose, snow.depth, now)
        return true
    }

    private var cleared: com.buildplan.preview.presentation.SnowSweep.Region? = null

    /** The place being cleared and how far its front has come, 0..1.3: for the ear. */
    internal fun clearing(now: Long): Pair<com.buildplan.preview.presentation.SnowSweep.Region, Float>? = cleared?.let { r -> snow.clears(r, now)?.let { r to it } ?: null.also { cleared = null } }

    private var wavingDeck: String? = null

    /** The crests of [deck] as they are [now]; null when no terrace waves. True when a frame is needed. */
    internal fun setDeckRipple(deck: com.buildplan.preview.presentation.DeckRipple?, now: Long): Boolean {
        val old = wavingDeck
        if (deck == null && old == null) return false
        if (old != null && old != deck?.id) model?.byId?.get(old)?.pieceInstances?.forEach { it.setParameter("roofRipple", 1f, 0f, 0f, 0f) }
        wavingDeck = deck?.id
        if (deck == null) return true
        val on = deck.id in visibleNow
        val far = com.buildplan.preview.presentation.DeckRipple.NONE
        for (instance in model?.byId?.get(deck.id)?.pieceInstances.orEmpty()) {
            instance.setParameter("waveFronts", deck.front(1, now), deck.front(2, now), deck.front(3, now), deck.front(4, now))
            val f = deck.front(0, now)
            instance.setParameter("roofRipple", if (deck.alongX) 1f else 0f, if (deck.alongX) 0f else 1f, f, if (on && f != far) -com.buildplan.preview.presentation.DeckRipple.HEIGHT else 0f)
        }
        return true
    }

    /** The ways whose pavers may answer a touch now: the whole plot stands and is on screen. */
    internal val waysLie get() = gardenShown && estate?.stands == true && scenery?.shown == true

    private var wavingWays: List<com.buildplan.preview.presentation.WayRipple> = emptyList()

    /** The drive and the path with what crosses them [now]. True when a frame is needed. */
    internal fun setWayRipples(ways: List<com.buildplan.preview.presentation.WayRipple>, now: Long): Boolean {
        if (ways.isEmpty() && wavingWays.isEmpty()) return false
        wavingWays = ways
        estate?.ripple(ways.firstOrNull { it.id == com.buildplan.preview.presentation.SnowSweep.DRIVE }, now)
        scenery?.ripple(ways.firstOrNull { it.id == com.buildplan.preview.presentation.SnowSweep.PATH }, now)
        return true
    }

    fun coveredRoofIds(): Set<String> {
        val entities = model ?: return emptySet()
        if (currentState?.presentation?.showsRoofCover != true) return emptySet()
        return entities.coveredIds
    }

    /**
     * Build each roof in [builds]: its rafters, its battens and its tiles each as far as their `assemble` says, its
     * own body and flashings not drawn while it is bare. A roof left out is whole (every parameter zero, its body
     * drawn). True when anything changed (a frame is needed).
     */
    fun setRoofBuilds(builds: Map<String, com.buildplan.preview.presentation.RoofBuild.Frame>): Boolean {
        val entities = model ?: return false
        if (builds == roofBuildsNow) return false
        for (id in builds.keys + roofBuildsNow.keys) {
            val f = builds[id]
            if (f == roofBuildsNow[id]) continue
            val cover = entities.byId[id]?.cover ?: continue
            setAssemble(cover.instance, f?.tiles)
            cover.structure?.let { setAssemble(it.rafters, f?.rafters); setAssemble(it.battens, f?.battens) }
        }
        roofBuildsNow = builds
        rebare()
        updateInteriorBrightness()
        return true
    }

    /** What is still in pieces is not drawn whole, nor is anything that hangs on it. */
    private fun rebare() {
        val entities = model ?: return
        val laying = wallsNow.laid.keys
        val bare = roofBuildsNow.filterValues { it.bare }.keys + (if (laying.isEmpty()) emptySet() else stageParts?.bricks?.hidden(laying).orEmpty())
        if (bare == bareNow) return
        bareNow = bare
        syncSurfaces()
        currentState?.let {
            refreshOverlays(it, visibleNow)
            details?.sync(it, shownNow, liftedAway)
            syncExterior(entities, exteriorOn)
            syncInteriors(it.presentation == PresentationMode.DUSK ||
                (it.presentation == PresentationMode.CINEMATIC && it.weather.lit))
        }
    }

    /** The objects whose own surfaces are in the scene: the visible ones, less the roofs still bare. */
    private var shownNow: Set<String> = emptySet()

    private fun syncSurfaces() {
        val entities = model ?: return
        val shown = if (liveHides.isEmpty()) visibleNow - bareNow else visibleNow - bareNow - liveHides
        if (shown == shownNow) return
        for (id in shownNow - shown) entities.byId[id]?.surfaces?.forEach { filamentScene.removeEntity(it) }
        for (id in shown - shownNow) entities.byId[id]?.surfaces?.forEach { filamentScene.addEntity(it) }
        shownNow = shown
    }

    private val live = LiveSolids(engine, filamentScene)
    private var liveHides: Set<String> = emptySet()

    /**
     * What the finger makes of the open storey ([house]; null: the house stands as it is), each solid of it seen where
     * [at] has it. Things that only move are moved by [setLifts]. Called after [setState]. True when a frame is needed.
     */
    internal fun setLive(house: com.buildplan.preview.presentation.LiveHouse?, at: (com.buildplan.preview.scene.SceneObject) -> com.buildplan.preview.presentation.Stretch?): Boolean {
        val entities = model ?: return false
        val of = house?.takeIf { it.of === uploadedScene }
        // A deck laid of boards is drawn with what only its own buffers hold: it waits for the house.
        val changed = live.show(of, at, entities, wanted = { id -> entities.byId[id]?.pieceInstances?.isEmpty() != false })
        val hides = of?.hidden?.filterTo(HashSet()) { entities.byId[it]?.pieceInstances?.isEmpty() == true }.orEmpty()
        if (hides != liveHides) {
            liveHides = hides
            syncSurfaces()
            currentState?.let { refreshOverlays(it, visibleNow); details?.sync(it, shownNow, liftedAway) }
        }
        return changed
    }

    /** Its solids are drawn with the materials of the model: they go first. */
    private fun dropLive() {
        live.clear()
        liveHides = emptySet()
    }

    /** The look's own sun direction, and how far the wandering sun has turned it (`presentation.SunDrift`). */
    private var sunBase: FloatArray = PresentationLook.SUN_DIRECTION
    private var sunDriftDeg = 0.0
    private var sunShadows = true

    /**
     * v3.56.0: turn the sun [angleDeg] about the vertical from the look's own direction. Only in a look that casts
     * shadows (elsewhere a moving sun changes nothing a person reads). True when the light moved.
     */
    fun setSunDrift(angleDeg: Double): Boolean {
        val wanted = if (sunShadows) angleDeg else 0.0
        if (kotlin.math.abs(wanted - sunDriftDeg) < com.buildplan.preview.presentation.SunDrift.STEP_DEG) return false
        sunDriftDeg = wanted
        val d = com.buildplan.preview.presentation.SunDrift.rotated(sunBase, wanted)
        val lights = engine.lightManager
        lights.setDirection(lights.getInstance(sunEntity), d[0], d[1], d[2])
        worldLight = null
        return true
    }

    fun setOpenings(openness: Map<String, Float>): Boolean {
        val entities = model ?: return false
        if (openness == opennessNow) return false
        for (id in openness.keys + opennessNow.keys) {
            val t = openness[id] ?: 0f
            if (t != (opennessNow[id] ?: 0f)) entities.setOpenness(engine, id, t)
        }
        val wasOpen = opennessNow.keys
        opennessNow = openness
        if (wasOpen != openness.keys) currentState?.let { refreshOverlays(it, visibleNow) }
        return true
    }

    private fun updateSelectionBox(scene: ModelScene, selectedId: String?, visible: Set<String>) {
        val box = selectionBox ?: return
        val target = selectedId?.takeIf { Selection.LIGHTS_UP && it in visible }?.let { scene.objectById(it) }
        if (target == null) {
            filamentScene.removeEntity(box.entity)
            return
        }
        // A pane has no thickness; pad so its outline is a box and not a plane.
        box.setBox(engine, target.bounds.padded(max(0.02, target.bounds.radius * 0.03)))
        filamentScene.addEntity(box.entity)
    }

    // -----------------------------------------------------------------------
    // Camera
    // -----------------------------------------------------------------------

    private var aerialVolume = false
    private var panoramaStep = -1
    private var panoramaDeck: FloatArray? = null
    private var panoramaAir: com.buildplan.preview.presentation.SkyShow.Air? = null
    private var panoramaWeather: com.buildplan.preview.presentation.HouseWeather? = null

    /**
     * Change only cheap view parameters. The HDR sky, grading and lighting stay resident.
     *
     * While the cloud deck is shown, a height fog rests on its mean top: dense in the valleys, a thin mist over the
     * crests and round the foot of the rock, nothing at the house (it starts beyond the house and thins out with
     * height). Its colour is the sky box's own in each direction, so the deck runs into the horizon without a seam.
     */
    private fun updatePanorama(distance: Double): Boolean {
        if (!volumeShown) return false
        val env = hdr ?: return false
        val bounds = uploadedScene?.bounds ?: return false
        val deck = atmosphere?.deckTop
        val amount = if (aerialVolume) com.buildplan.preview.presentation.IslandSky.panorama(distance,bounds.radius) else 0f
        // Re-evaluate the clear region beyond the end of the grading ramp too.
        val step = if (amount == 0f && deck == null) 0 else (distance/bounds.radius.coerceAtLeast(0.5)*32).toInt()
        // Asked every frame: another air only for another weather.
        val weather = currentState?.weather ?: return false
        val air = panoramaAir?.takeIf { weather === panoramaWeather } ?: com.buildplan.preview.presentation.SkyShow.air(weather).also { panoramaWeather = weather }
        if (step == panoramaStep && deck.contentEquals(panoramaDeck) && air == panoramaAir) { panoramaAir = air; return false }
        panoramaAir = air
        panoramaStep = step
        panoramaDeck = deck
        val t = amount
        view.fogOptions = View.FogOptions().apply {
            enabled = deck != null
            if (deck != null) {
                val span = deck[3]
                // The whole house stays clear at every zoom level, but for a fog, which is thinnest at its front.
                this.distance = (distance + bounds.radius * air.near).toFloat().coerceAtLeast(0f)
                height = deck[1]
                heightFalloff = air.falloff / span
                // OWNER (1415): at twice this the far valleys were lakes of plain blue.
                density = air.density / span
                maximumOpacity = air.opacity
                color = floatArrayOf(1f, 1f, 1f)
                fogColorFromIbl = true
                skyColor = env.skyTexture
                inScatteringStart = this.distance + 2f
                inScatteringSize = 21f
            }
        }
        view.bloomOptions = env.bloomOptions().apply { strength *= 1f + 0.34f*t }
        view.vignetteOptions = env.vignetteOptions().apply { midPoint -= 0.046f*t }
        return true
    }

    /**
     * While the cloud deck is shown the eye never sinks into it: the pose is drawn (and picked) no lower than
     * `CloudSea.CAMERA_CLEARANCE` spans above the deck's mean top. Everything within the camera's reach stands below
     * that, so an orbit never ends inside a cloud or a spire.
     */
    private fun aboveDeck(orbit: OrbitCamera, pose: OrbitPose): OrbitPose {
        val deck = atmosphere?.deckTop ?: return pose
        val lowest = com.buildplan.preview.presentation.CloudSea.minimumPitch(pose.target.y, orbit.eyeDistance(pose),
            deck[1].toDouble(), deck[3].toDouble()) ?: return pose
        return if (pose.pitchDeg >= lowest) pose else pose.copy(pitchDeg = minOf(lowest, OrbitCamera.MAX_PITCH))
    }

    fun setCamera(orbit: OrbitCamera, requested: OrbitPose, insets: ContentInsets = ContentInsets.NONE): Boolean {
        val pose = aboveDeck(orbit, requested)
        val graded = updatePanorama(pose.distance)
        // Called every frame: the same camera in the same viewport changes nothing on screen.
        val prior = lastCamera
        if (prior != null && prior.orbit === orbit && prior.pose == pose && prior.insets == insets &&
            prior.width == viewportWidth && prior.height == viewportHeight) return graded
        lastCamera = CameraKey(orbit, pose, insets, viewportWidth, viewportHeight)
        // Presentation from the camera alone: the ground line belongs to an elevation, a level parallel view. It
        // fades in over the last few degrees towards level, so a hand orbit never makes it pop in or out.
        val level = if (pose.projection == Projection.ORTHOGRAPHIC) {
            val t = (1.0 - kotlin.math.abs(pose.pitchDeg) / ELEVATION_PITCH_DEG).coerceIn(0.0, 1.0)
            (t * t * (3.0 - 2.0 * t)).toFloat()
        } else {
            0f
        }
        if (groundLines.size == GROUND_EDGES) {
            // Only the stroke along the edge that faces the camera: the near foot of the house, never a second line
            // behind it a few degrees off level.
            val wanted = if (level > 0.01f) {
                val d = orbit.direction(pose)
                (0 until GROUND_EDGES).maxBy { i -> GROUND_NORMALS[i * 2] * d.x + GROUND_NORMALS[i * 2 + 1] * d.z }
            } else -1
            if (wanted >= 0) groundLines[wanted].setColor(LineEntity.groundInk(level))
            if (wanted != groundLineShown) {
                if (groundLineShown >= 0) filamentScene.removeEntity(groundLines[groundLineShown].entity)
                if (wanted >= 0) filamentScene.addEntity(groundLines[wanted].entity)
                groundLineShown = wanted
            }
        }
        val eye = orbit.eye(pose)
        val target = pose.target
        val up = orbit.basis(pose).up
        diagnostics.cameraFinite = eye.isFinite() && target.isFinite() && up.isFinite()
        camera.lookAt(eye.x, eye.y, eye.z, target.x, target.y, target.z, up.x, up.y, up.z)
        turf.look(eye, target)

        val (near, normalFar) = orbit.clipPlanes(pose)
        // Keep the outer skyline within the orthographic clip volume too.
        val skyRange = if (aerialVolume) (com.buildplan.preview.presentation.CloudSea.RADIUS + 12.0) * 1.76 * (uploadedScene?.bounds?.radius ?: 1.0) else 0.0
        val far = maxOf(normalFar, pose.distance + maxOf(72.0, skyRange))
        val aspect = if (viewportHeight > 0) viewportWidth.toDouble() / viewportHeight.toDouble() else 1.0
        when (pose.projection) {
            Projection.PERSPECTIVE ->
                camera.setProjection(orbit.fovOf(pose), aspect, near, far, Camera.Fov.VERTICAL)
            Projection.ORTHOGRAPHIC -> {
                // The orthographic extent is the perspective frustum's height
                // at the focus distance, so switching projection does not
                // change how big the building looks.
                val halfHeight = orbit.orthoHalfHeight(pose)
                val halfWidth = halfHeight * aspect
                camera.setProjection(
                    Camera.Projection.ORTHO,
                    -halfWidth, halfWidth, -halfHeight, halfHeight,
                    near, far,
                )
            }
        }
        // Frame inside the rectangle the chrome leaves free (INTEGRATION-003C): the
        // whole-viewport image, uniformly scaled and moved there. Presentation only.
        val frame = ContentFrame.of(viewportWidth, viewportHeight, insets)
        camera.setScaling(frame.scale, frame.scale)
        camera.setShift(frame.filamentShiftX, frame.filamentShiftY)
        return true
    }

    /** The pose the last frame was drawn with: the one asked for, kept above the cloud deck. */
    internal val drawnPose: OrbitPose? get() = lastCamera?.pose

    fun setViewport(width: Int, height: Int) {
        viewportWidth = max(1, width)
        viewportHeight = max(1, height)
        view.viewport = Viewport(0, 0, viewportWidth, viewportHeight)
        applyBudget()
        diagnostics.viewportWidth = width
        diagnostics.viewportHeight = height
    }

    private var renderScale = 1f

    private fun applyBudget() {
        val next = if (volumeShown) RenderBudget.scale(viewportWidth, viewportHeight) else 1f
        if (next == renderScale) return
        renderScale = next
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = next < 1f
            homogeneousScaling = true
            // One fixed scale: nothing for the engine to steer.
            minScale = next
            maxScale = next
            quality = View.QualityLevel.MEDIUM
            sharpness = 0.6f
        }
    }

    // -----------------------------------------------------------------------
    // Picking
    // -----------------------------------------------------------------------

    /**
     * Resolve a tap.
     *
     * Filament's pick runs against the scene's own render pass, so only
     * entities currently in the scene — the visible ones — can answer, which
     * is what makes hidden geometry unpickable without any extra bookkeeping.
     * The callback arrives a frame or two later, on the given handler.
     *
     * Guides are classified rather than treated as misses: hitting the ground
     * grid means "nothing here", but hitting the outline of the object you
     * already selected must not throw that selection away.
     */
    /** The photos on the walls that stand in the picture now. True when a frame is needed. */
    internal fun setPhotos(photos: List<LaidPhoto>, nowMs: Long, still: Boolean): Boolean = photoWalls.update(photos, nowMs, still) { it in shownNow }

    fun pick(x: Int, y: Int, handler: android.os.Handler, onResult: (PickOutcome) -> Unit) {
        val entities = model
        if (entities == null) {
            onResult(PickOutcome.Empty)
            return
        }
        val outline = selectionBox?.entity
        val cameraAtTap = lastCamera
        // Filament's pick origin is the bottom-left of the viewport; Android
        // touch coordinates start at the top-left.
        view.pick(x, viewportHeight - y, handler) picked@{ result ->
            if (entities !== model) return@picked onResult(PickOutcome.Unchanged)
            // Snow is nothing of its own: what it lies on was touched.
            val snowed = snow.touched(result.renderable)
            val touched = when (snowed) {
                com.buildplan.preview.presentation.SnowPlace.GATE -> estate?.gateEntity ?: 0
                com.buildplan.preview.presentation.SnowPlace.WICKET -> estate?.wicketEntity ?: 0
                else -> result.renderable
            }
            val photo = photoWalls.photoOf(touched)
            val objectId = entities.objectIdOf(touched) ?: cameraAtTap?.takeIf { snowed != null }?.let { key ->
                val ray = com.buildplan.preview.camera.TapRay.through(key.orbit, key.pose, ContentFrame.of(key.width, key.height, key.insets), x.toDouble(), y.toDouble(), key.width, key.height)
                snow.ownerAt(result.renderable, ray.origin, ray.direction)
            }
            val lamp = if (!exteriorOn) null else circuits.entries.firstOrNull { it.value.hit(touched) }?.key
                ?: cameraAtTap?.let { key ->
                    val plan = exterior ?: return@let null
                    if (objectId == null) return@let null
                    val projection = SceneProjection(key.orbit, key.pose, key.width, key.height, key.insets)
                    plan.nearStrip(objectId, x, y, projection, key.orbit.eye(key.pose))
                        ?.takeIf { circuits[it]?.shown == true }
                }
            onResult(
                when {
                    photo != null -> PickOutcome.Photo(photo.photoId, photo.objectId)
                    estate?.gateHit(touched) == true -> PickOutcome.Gate(touched)
                    exteriorOn && estate?.lampHit(touched) == true -> PickOutcome.Light(Circuit.FENCE)
                    lamp != null -> PickOutcome.Light(lamp, objectId)
                    objectId != null -> PickOutcome.Hit(objectId)
                    outline != null && result.renderable == outline -> PickOutcome.Unchanged
                    else -> PickOutcome.Empty
                },
            )
        }
    }

    // -----------------------------------------------------------------------
    // Frames
    // -----------------------------------------------------------------------

    /** Draw one frame; false when Filament skipped it (frame pacing). */
    fun render(swapChain: SwapChain, frameTimeNanos: Long): Boolean {
        diagnostics.sceneRenderables = filamentScene.renderableCount
        if (!renderer.beginFrame(swapChain, frameTimeNanos)) return false
        renderer.render(view)
        renderer.endFrame()
        return true
    }

    fun createSwapChain(surface: Any, flags: Long): SwapChain = engine.createSwapChain(surface, flags)

    fun destroySwapChain(swapChain: SwapChain) {
        engine.destroySwapChain(swapChain)
        engine.flushAndWait()
    }

    // -----------------------------------------------------------------------
    // Teardown
    // -----------------------------------------------------------------------

    private fun releaseModel() {
        forgetNext()
        dropLive()
        wet.release()
        bursts.release()
        shownWet = -1f
        snow.release()
        snowKey = null
        snowView = null
        white = 0f
        siteNow = null
        siteKinds = null
        tiles = emptyList()
        stages.release()
        spending?.destroy()
        spending = null
        stageParts = null
        shownLook = null
        details?.destroy()
        details = null
        tint = LampTint.AMBER
        lampLevels = LampLevels()
        appearanceDirty = false
        circuits.values.forEach { it.destroy(engine, filamentScene) }
        circuits.clear()
        exterior = null
        gardenShown = false
        rippleLit = false
        exteriorOn = false
        rippleRoof = null
        wavingRoof = null
        wavingDeck = null
        rippleAt = RoofRipple.REST
        garageFaces.clear()
        receivers.clear()
        floorGain.clear()
        roomField = null
        litRooms = false
        dropServices()
        atmosphere?.destroy()
        atmosphere = null
        islandRock.destroy()
        birds.destroy()
        smoke?.destroy(engine, filamentScene)
        smoke = null
        clearAway(all = true)
        model?.let { entities ->
            for (e in entities.allEntities) filamentScene.removeEntity(e)
            entities.destroy(engine)
        }
        paint.dry()
        model = null
        uploadedScene = null
        presentationStats = null
        overlaysNow = emptySet()
        clearGround()
        turf.clear()
        scenery?.destroy(engine, filamentScene)
        scenery = null
        plants.clear()
        plantedBed = null
        plantedLot = null
        sceneryShown = false
        estate?.destroy()
        estate = null
        selectionBox?.let { filamentScene.removeEntity(it.entity); it.destroy(engine) }
        selectionBox = null
        visibleNow = emptySet()
        shownNow = emptySet()
        bareNow = emptySet()
        roofBuildsNow = emptyMap()
        wallsNow = com.buildplan.preview.presentation.WallBricks.Frame.REST
        assembliesNow = emptyMap()
        gablesOf = null
        currentState = null
    }

    fun destroy() {
        // Let the GPU finish with everything before the buffers go away.
        Fence.waitAndDestroy(engine.createFence(), Fence.Mode.FLUSH)
        releaseModel()
        // the plain environment back on the scene (and the sun's own halo) first, so nothing destroyed below is still
        // attached to the scene or the view
        leaveVolume()
        environments.forEach { it.destroy(engine) }
        environments.clear()
        gradings.values.forEach { engine.destroyColorGrading(it) }
        gradings.clear()
        hdr = null
        filamentScene.removeEntity(sunEntity)
        engine.lightManager.destroy(sunEntity)
        EntityManager.get().destroy(sunEntity)
        indirectLight?.let { engine.destroyIndirectLight(it) }
        skybox?.let { engine.destroySkybox(it) }
        stages.destroy()
        photoWalls.destroy()
        bursts.destroy()
        snow.destroy()
        engine.destroyMaterial(opaqueMaterial)
        engine.destroyMaterial(translucentMaterial)
        waterPaint?.destroy()
        waterPaint = null
        airMaterial?.let { engine.destroyMaterial(it) }
        airMaterial = null
        worldPictures.destroy()
        seaMaterial?.let { engine.destroyMaterial(it) }
        seaMaterial = null
        rockMaterial?.let { engine.destroyMaterial(it) }
        leafMaterial?.let { engine.destroyMaterial(it) }
        leafMaterial = null
        rockMaterial = null
        engine.destroyMaterial(plumeMaterial)
        engine.destroyMaterial(piecesMaterial)
        engine.destroyMaterial(gardenMaterial)
        plants.destroy()
        engine.destroyMaterial(plantMaterial)
        engine.destroyMaterial(lineMaterial)
        wet.destroy()
        turf.destroy()
        install(null, null)
        clearAway(all = true)
        engine.destroyTexture(unlit)
        engine.destroyView(view)
        engine.destroyColorGrading(colorGrading)
        engine.destroyScene(filamentScene)
        engine.destroyRenderer(renderer)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
        engine.destroy()
        RenderDiagnostics.liveEngines.decrementAndGet()
    }

    companion object {
        /** The technical viewport ground of MODEL, in linear space. */
        val BACKGROUND: FloatArray = PresentationLook.MODEL_BACKGROUND

        /** The camera every look without a volume has: "sunny 16" for the viewer's daylight sun (EV100 ≈ 15). */
        const val PLAIN_APERTURE = 16f
        const val PLAIN_SHUTTER = 1f / 125f
        const val PLAIN_ISO = 100f

        /** A parallel view within this much of level is an elevation, and gets its ground line. */
        const val ELEVATION_PITCH_DEG = 5.0

        /** What a frame may give to a house that has been changed for another. */
        const val CLEARING_NS = 1_500_000L

        /** Skies kept on the GPU: day, dusk and night of one weather, and the one before. */
        const val ENVIRONMENTS_KEPT = 4

        /** The ground strokes: along the plan box's −Z, +Z, −X and +X edges, with their outward normals (x, z). */
        const val GROUND_EDGES = 4
        private val GROUND_NORMALS = doubleArrayOf(0.0, -1.0, 0.0, 1.0, -1.0, 0.0, 1.0, 0.0)
    }
}

/** What a tap landed on. */
sealed interface PickOutcome {
    /** A leaf of the fence: the car gate or the wicket, by its renderable. */
    data class Gate(val entity: Int) : PickOutcome

    /** One of the owner's photos lying on the wall [objectId]. */
    data class Photo(val photoId: String, val objectId: String) : PickOutcome
    /** [objectId]: the wall a light strip lies on, when it was picked by nearness. */
    class Light internal constructor(internal val circuit: Circuit, val objectId: String? = null) : PickOutcome

    /** A semantic object: select it. */
    data class Hit(val objectId: String) : PickOutcome

    /** Background or a guide that means "nothing here": clear the selection. */
    data object Empty : PickOutcome

    /** A guide belonging to the current selection: leave the selection alone. */
    data object Unchanged : PickOutcome
}

// ---------------------------------------------------------------------------
// Uploaded model
// ---------------------------------------------------------------------------

/**
 * One semantic object on the GPU: one buffer pair, one material instance per
 * part, and up to two renderables over those buffers — its opaque parts and
 * its translucent parts (glazing, markers). The split exists only so that a
 * presentation can stop glazing from casting a shadow without also stopping
 * the frame around it: shadow casting is a property of a renderable, not of a
 * primitive. Both renderables answer a pick with the same object id.
 *
 * The object's roof covering, when it has one, is a third renderable of its
 * own buffers, answering with the same id.
 *
 * A see-through look (X-ray) rebinds each opaque primitive to a second
 * instance, of the translucent material, over the same buffers and in the
 * same renderable: the primitive, its pick and its id are the ones it always
 * had. The second instance is made the first time a see-through look is
 * applied and kept for the next one.
 */
class ObjectEntity internal constructor(
    val objectId: String,
    /** Opaque parts, or null when the object has none. */
    val opaque: Int?,
    /** Translucent parts, or null when the object has none. */
    val translucent: Int?,
    /** The buffers, which another version of the house may be drawing with as well. */
    internal val mesh: Lease<MeshBuffers>,
    /** One per part, in the object's part order. */
    val instances: List<MaterialInstance>,
    /** Per part, its primitive index inside the renderable that draws it. */
    private val slots: IntArray,
    val cover: CoverEntity?,
    /**
     * The groups of a door, a window or a rooflight that open (a leaf, a sash, the sections), group for group with
     * its `OpeningMotion`: each a renderable of its own over the same buffers and material instances, with a
     * transform; each answers a tap with the same id.
     */
    val moving: List<Int> = emptyList(),
    /** Per part, the moving renderable that draws it (a group's own, its glass or a lever), or 0 when the part stays. */
    private val movingRenderableOf: IntArray? = null,
    /** Per part, its primitive index inside that renderable, or -1. */
    private val movingSlots: IntArray? = null,
    /**
     * v3.56.0: the object's own transform, the parent of every renderable it has (its surfaces, its covering, its
     * moving groups): an object coming into view or answering a touch is placed through it for a moment
     * (`presentation.ObjectLift`). Identity at rest, so the object is exactly where the model put it.
     */
    val root: Int = 0,
    /** v3.58.0: the renderables riding the [moving] groups: each group's glass and its handle levers. */
    val riders: List<Int> = emptyList(),
    /** v3.58.0: of [riders], the glass ones — they take the look's glass shadows, as [translucent] does. */
    val movingGlass: List<Int> = emptyList(),
    /** v3.58.0: per [moving] group, its handle levers' renderables, lever for lever with `OpeningMotion.Group.levers`. */
    val levers: List<List<Int>> = emptyList(),
    /** v3.58.0: the instances of the parts laid as pieces (`presentation.Pieces`): they take the `assemble` of the element. */
    val pieceInstances: List<MaterialInstance> = emptyList(),
    val sashPanes: List<List<MaterialInstance>> = emptyList(),
) {
    /** The object's own surfaces: what visibility adds and removes. */
    private val drawn = (listOfNotNull(opaque, translucent) + moving + riders).toMutableList()
    val surfaces: List<Int> get() = drawn
    internal fun addFacade(entity: Int) { drawn.add(entity) }

    /** Draw all of it (null), or only what stands under the ceiling or the next floor: another run of the same vertices. */
    internal fun stand(engine: Engine, obj: SceneObject, cut: com.buildplan.preview.scene.Standing?) {
        val rm = engine.renderableManager
        for ((i, p) in obj.parts.withIndex()) {
            val e = movingRenderableOf?.get(i) ?: 0
            val slot = if (e != 0) movingSlots?.get(i) ?: -1 else slots[i]
            val entity = if (e != 0) e else (if (p.part.isTranslucent) translucent else opaque) ?: continue
            if (slot < 0) continue
            rm.setGeometryAt(rm.getInstance(entity), slot, RenderableManager.PrimitiveType.TRIANGLES, mesh.of.vertices, mesh.of.indices,
                cut?.first?.get(i) ?: p.first, cut?.count?.get(i) ?: p.count)
        }
    }

    /** Per part, the translucent instance a see-through look binds in place of the opaque one. */
    private val seeThrough = arrayOfNulls<MaterialInstance>(instances.size)

    /** Per part, whether its primitive is bound to [seeThrough] now. */
    private val seeThroughBound = BooleanArray(instances.size)

    /** Per part, the look's own emissive (lit glazing), given back when the selection leaves. */
    private val ownEmissive = FloatArray(instances.size * 3)

    /** Per part, the look's own depth offset (NaN: none is set — glazing), given back when the selection leaves. */
    private val ownDepthOffset = FloatArray(instances.size) { Float.NaN }

    private var selected = false

    /**
     * The instance a look's parameters go to for opaque part [i]: its own, or
     * — in a see-through look — the translucent one, bound in its place. A
     * binding change only; no buffer is touched.
     */
    fun surfaceFor(engine: Engine, i: Int, seeThroughLook: Boolean, translucentMaterial: Material): MaterialInstance {
        // A part that moves is drawn by its group's renderable alone; one that stays, by the still opaque one.
        val e = movingRenderableOf?.get(i) ?: 0
        val renderable = if (e != 0) e else opaque
        val slot = if (e != 0) movingSlots?.get(i) ?: -1 else slots[i]
        if (renderable == null || slot < 0) return instances[i]
        val target = if (seeThroughLook) seeThrough[i] ?: translucentMaterial.createInstance().also { seeThrough[i] = it } else instances[i]
        if (seeThroughBound[i] != seeThroughLook) {
            val rm = engine.renderableManager
            rm.setMaterialInstanceAt(rm.getInstance(renderable), slot, target)
            seeThroughBound[i] = seeThroughLook
        }
        return target
    }

    /** Per part, what covers it while the house is being built (`BuildStages`): the same primitive, another instance. */
    private val staged = arrayOfNulls<MaterialInstance>(instances.size)

    /** Bind [stage] over part [i], or with null the look's own surface again. A see-through look keeps its own binding. */
    internal fun bindStage(engine: Engine, i: Int, stage: MaterialInstance?) {
        if (staged[i] === stage) return
        staged[i] = stage
        if (seeThroughBound[i]) return
        val e = movingRenderableOf?.get(i) ?: 0
        val renderable = if (e != 0) e else opaque
        val slot = if (e != 0) movingSlots?.get(i) ?: -1 else slots[i]
        if (renderable == null || slot < 0) return
        val rm = engine.renderableManager
        rm.setMaterialInstanceAt(rm.getInstance(renderable), slot, stage ?: instances[i])
    }

    /** Record part [i]'s own emissive for the look being applied, and write it unless the selection covers it. */
    fun setOwnEmissive(i: Int, target: MaterialInstance, red: Float, green: Float, blue: Float) {
        ownEmissive[i * 3] = red; ownEmissive[i * 3 + 1] = green; ownEmissive[i * 3 + 2] = blue
        if (selected) target.setParameter("emissive", Selection.EMISSIVE[0], Selection.EMISSIVE[1], Selection.EMISSIVE[2])
        else target.setParameter("emissive", red, green, blue)
    }

    /**
     * Record opaque part [i]'s depth offset for the look being applied, and write it — pushed back at least
     * [Selection.DEPTH_OFFSET] while selected, so the element's own edges draw over its faces.
     */
    fun setOwnDepthOffset(i: Int, target: MaterialInstance, offset: Float) {
        ownDepthOffset[i] = offset
        val o = if (selected) max(offset, Selection.DEPTH_OFFSET) else offset
        target.setPolygonOffset(o, o)
    }

    private var glow = 0f

    /**
     * v3.57.1: light the object from within by [amount] (0 none … 1 full) over each part's own emissive — the
     * shimmer of a thing just appearing (`presentation.ObjectLift`). A selected object keeps the selection's light.
     */
    fun setGlow(amount: Float) {
        glow = amount
        if (selected) return
        val g = com.buildplan.preview.presentation.ObjectLift.GLOW
        val k = amount * com.buildplan.preview.presentation.ObjectLift.GLOW_STRENGTH
        for (i in instances.indices) {
            val r = ownEmissive[i * 3] + g[0] * k
            val gr = ownEmissive[i * 3 + 1] + g[1] * k
            val b = ownEmissive[i * 3 + 2] + g[2] * k
            instances[i].setParameter("emissive", r, gr, b)
            seeThrough[i]?.setParameter("emissive", r, gr, b)
            staged[i]?.setParameter("emissive", g[0] * k, g[1] * k, g[2] * k)
        }
        cover?.instance?.setParameter("emissive", g[0] * k, g[1] * k, g[2] * k)
    }

    fun setSelected(selected: Boolean) {
        this.selected = selected
        for (i in instances.indices) {
            val r = if (selected) Selection.EMISSIVE[0] else ownEmissive[i * 3]
            val g = if (selected) Selection.EMISSIVE[1] else ownEmissive[i * 3 + 1]
            val b = if (selected) Selection.EMISSIVE[2] else ownEmissive[i * 3 + 2]
            instances[i].setParameter("emissive", r, g, b)
            seeThrough[i]?.setParameter("emissive", r, g, b)
            val own = ownDepthOffset[i]
            if (!own.isNaN()) {
                val o = if (selected) max(own, Selection.DEPTH_OFFSET) else own
                instances[i].setPolygonOffset(o, o)
            }
        }
        val e = if (selected) Selection.EMISSIVE else ZERO
        cover?.instance?.setParameter("emissive", e[0], e[1], e[2])
    }

    fun destroy(engine: Engine) {
        opaque?.let { engine.renderableManager.destroy(it); engine.transformManager.destroy(it); EntityManager.get().destroy(it) }
        translucent?.let { engine.renderableManager.destroy(it); engine.transformManager.destroy(it); EntityManager.get().destroy(it) }
        for (it in riders) { engine.renderableManager.destroy(it); engine.transformManager.destroy(it); EntityManager.get().destroy(it) }
        for (it in moving) { engine.renderableManager.destroy(it); engine.transformManager.destroy(it); EntityManager.get().destroy(it) }
        cover?.let { engine.transformManager.destroy(it.entity) }
        if (root != 0) { engine.transformManager.destroy(root); EntityManager.get().destroy(root) }
        mesh.release()
        for (instance in instances) engine.destroyMaterialInstance(instance)
        for (instance in seeThrough) instance?.let { engine.destroyMaterialInstance(it) }
        cover?.destroy(engine)
    }

    private companion object {
        val ZERO = floatArrayOf(0f, 0f, 0f)
    }
}

/** One mesh on the GPU: its vertices and the order they are drawn in. */
internal class MeshBuffers(val vertices: VertexBuffer, val indices: IndexBuffer) {
    fun leased(engine: Engine) = Lease(this) { engine.destroyVertexBuffer(it.vertices); engine.destroyIndexBuffer(it.indices) }
}

/**
 * v3.58.0 / v3.59.0: the timber of one roof's covering on the GPU: one renderable of two draws — the rafters and the
 * battens, each with its own instance of the `pieces` material, so each is brought in at its own moment — answering
 * with the roof's id.
 */
class StructureEntity internal constructor(val entity: Int, internal val mesh: Lease<MeshBuffers>, val rafters: MaterialInstance, val battens: MaterialInstance) {
    fun destroy(engine: Engine) {
        engine.renderableManager.destroy(entity)
        engine.transformManager.destroy(entity)
        mesh.release()
        engine.destroyMaterialInstance(rafters)
        engine.destroyMaterialInstance(battens)
        EntityManager.get().destroy(entity)
    }
}

/** v3.59.0: the sheet metal that closes one roof's covering (verges, ridges) on the GPU: one renderable. */
class FlashingEntity internal constructor(val entity: Int, internal val mesh: Lease<MeshBuffers>, val instance: MaterialInstance) {
    fun destroy(engine: Engine) {
        engine.renderableManager.destroy(entity)
        engine.transformManager.destroy(entity)
        mesh.release()
        engine.destroyMaterialInstance(instance)
        EntityManager.get().destroy(entity)
    }
}

/** A roof covering batch on the GPU: one renderable for every tile of one roof. */
class CoverEntity internal constructor(
    val objectId: String,
    val entity: Int,
    internal val mesh: Lease<MeshBuffers>,
    val instance: MaterialInstance,
    /** v3.58.0: the timber under the tiles, drawn with them. */
    val structure: StructureEntity? = null,
    /** v3.59.0: the flashings that close the covering, drawn once it is whole. */
    val flashing: FlashingEntity? = null,
) {
    /** What is drawn of a roof being built: the tiles and the timber they hang on. */
    val buildEntities: List<Int> = listOfNotNull(entity, structure?.entity)

    /** The covering's renderables, whole: with the flashings. */
    // The deck closes the structure once assembly finishes. Keep the flashings, but
    // don't expose the temporary timber through the rooflight reveals or along the verge.
    val entities: List<Int> = listOfNotNull(entity, flashing?.entity)

    fun destroy(engine: Engine) {
        engine.renderableManager.destroy(entity)
        mesh.release()
        engine.destroyMaterialInstance(instance)
        EntityManager.get().destroy(entity)
        structure?.destroy(engine)
        flashing?.destroy(engine)
    }
}

class ModelEntities(
    val all: List<ObjectEntity>,
    private val byEntity: Map<Int, String>,
    /** The material a see-through look binds opaque primitives to. */
    private val translucentMaterial: Material,
    private val edges: FeatureEdgeSet,
    /** One line renderable per class batch, index for index with `edges.merged`. */
    private val mergedEdges: List<LineEntity?>,
    /** One line renderable per object group, index for index with `edges.groups`. */
    private val objectEdges: List<LineEntity?>,
    /** How each door and window that opens moves, by object id. */
    val motions: Map<String, OpeningMotion> = emptyMap(),
) {
    private val facadeEntities = ArrayList<Int>()
    val byId: Map<String, ObjectEntity> = all.associateBy { it.objectId }

    /** v3.59.0: the objects that carry a roof covering. */
    val coveredIds: Set<String> = all.filter { it.cover != null }.map { it.objectId }.toSet()
    val deckIds: Set<String> = all.filter { it.pieceInstances.isNotEmpty() }.map { it.objectId }.toSet()

    /** Place the opening groups of [objectId] at openness [t] (0 closed, 1 open). False when it has none. */
    fun setOpenness(engine: Engine, objectId: String, t: Float): Boolean {
        val motion = motions[objectId] ?: return false
        val obj = byId[objectId] ?: return false
        val entities = obj.moving.takeIf { it.size == motion.groups.size } ?: return false
        val tm = engine.transformManager
        for ((g, entity) in entities.withIndex()) {
            val group = motion.groups[g]
            tm.setTransform(tm.getInstance(entity), group.transformAt(t))
            for (pane in obj.sashPanes[g]) pane.setParameter("sashTravel", kotlin.math.abs(group.travelAt(t)))
            // v3.58.0: each handle lever turned in its group's closed position, under the group's own transform
            val levers = obj.levers.getOrNull(g).orEmpty()
            for ((l, lever) in levers.withIndex()) group.levers.getOrNull(l)?.let { tm.setTransform(tm.getInstance(lever), it.transformAt(t)) }
        }
        return true
    }

    /** v3.56.0: place [objectId]'s renderables by [matrix] (column-major), or back where the model put them. */
    fun setLift(engine: Engine, objectId: String, matrix: FloatArray?) {
        val root = byId[objectId]?.root?.takeIf { it != 0 } ?: return
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(root), matrix ?: com.buildplan.preview.presentation.ObjectLift.IDENTITY)
    }

    /** Every renderable this model uploaded: surfaces, coverings and lines. */
    val allEntities: List<Int> get() =
        all.flatMap { it.surfaces + it.cover?.entities.orEmpty() + listOfNotNull(it.cover?.structure?.entity) } +
            mergedEdges.mapNotNull { it?.entity } + objectEdges.mapNotNull { it?.entity }

    /** Filament renderable -> semantic object. The whole picking trace. */
    fun objectIdOf(renderable: Int): String? = byEntity[renderable]

    /**
     * The overlay renderables a state shows: the covering of each visible
     * roof in a mode that draws coverings, and the feature-edge groups the
     * edge set says are drawn for these objects, tiers and selection.
     */
    fun overlaysFor(visible: Set<String>, mode: PresentationMode, selected: String?, inked: Set<String> = visible, bare: Set<String> = emptySet(), low: Set<String> = emptySet()): Set<Int> {
        val out = LinkedHashSet<Int>()
        if (mode.showsRoofCover) {
            // a roof's covering moves with its roof (it hangs from the object's own transform); a roof still being
            // built (v3.59.0) has its timber and its tiles, not yet the flashings that close them
            for (id in visible) byId[id]?.cover?.let { out.addAll(if (id in bare) it.buildEntities else it.entities) }
        }
        val tiers = mode.edgeTiers
        if (tiers.isNotEmpty()) {
            val drawn = edges.drawn(inked, tiers, selected, low)
            for (i in drawn.merged) mergedEdges[i]?.let { out.add(it.entity) }
            for (i in drawn.perObject) objectEdges[i]?.let { out.add(it.entity) }
        } else if (selected != null) {
            // A look that inks nothing still outlines the selection with its own edges (round D).
            for (i in edges.outlineOf(selected, inked, low)) objectEdges[i]?.let { out.add(it.entity) }
        }
        return out
    }

    /** Whether [overlays] draw any edge of [objectId] itself: then it needs no box around it. */
    fun outlines(objectId: String, overlays: Set<Int>): Boolean {
        // A roof under its covering keeps the box: its own edges lie beneath the tiles.
        if (byId[objectId]?.cover?.entity?.let { it in overlays } == true) return false
        return edges.groups.indices.any { i -> edges.groups[i].objectId == objectId && objectEdges[i]?.entity?.let { it in overlays } == true }
    }

    /** Line ink for a look: the selected object's own groups take the highlight. */
    fun inkEdges(look: PresentationLook, selected: String?) {
        for (line in mergedEdges) line?.setColor(look.edgeInk)
        for ((i, line) in objectEdges.withIndex()) {
            line?.setColor(if (Selection.LIGHTS_UP && selected != null && edges.groups[i].objectId == selected) look.selectedEdgeInk else look.edgeInk)
        }
    }

    /** The sky the glass shows at a glance, for a change of light alone (see [applyAppearance]). */
    internal fun applySky(mode: PresentationMode, look: PresentationLook) {
        for ((instance, strength) in sheens) instance.setParameter("sheen", look.background[0], look.background[1], look.background[2], if (mode.seeThrough) 0f else strength)
    }

    /** Every translucent part's instance with the strength of its sheen, as [applyAppearance] last left them. */
    private val sheens = ArrayList<Pair<MaterialInstance, Float>>()

    /**
     * Material parameters for a presentation, from the mode's one dispatch
     * (`PresentationMode.appearanceOf`): MODEL reads the style exactly as
     * before, the studies `StudyPalette`, the house looks `LookPalette`.
     * Glazing's shadow casting, the surfaces' depth offset and, in a
     * see-through look, which instance an opaque primitive is bound to follow
     * the look.
     */
    internal fun applyAppearance(engine: Engine, scene: ModelScene, mode: PresentationMode, style: RenderStyle, look: PresentationLook, warm: Boolean = false, tint: LampTint = LampTint.AMBER) {
        val rm = engine.renderableManager
        // v3.55.9: FAIRYTALE's painted layer runs from the model's foot to its top; zeros in every other look
        val stylize = mode.stylizeOf(scene.bounds.max.y.toFloat())
        sheens.clear()
        for (entity in all) {
            val obj = scene.objectById(entity.objectId) ?: continue
            for ((i, part) in obj.parts.withIndex()) {
                if (i >= entity.instances.size) continue
                val opaquePart = !part.part.isTranslucent
                val instance = if (opaquePart) entity.surfaceFor(engine, i, mode.seeThrough, translucentMaterial) else entity.instances[i]
                val finish = mode.appearanceOf(style, part, part.materialId?.let { scene.materials[it] }, scene.styling)
                val night = warm || mode == PresentationMode.DUSK
                val glazing = WindowView.isPane(part.part)
                val directed = glazing && (night || mode == PresentationMode.CINEMATIC || mode == PresentationMode.REALISTIC)
                val a = when {
                    directed -> finish.copy(emissiveRed = 0f, emissiveGreen = 0f, emissiveBlue = 0f)
                    night && part.part == GeometryPart.ROOM_FLOOR ->
                        finish.copy(emissiveRed = 0.095f * tint.red, emissiveGreen = 0.095f * tint.green, emissiveBlue = 0.095f * tint.blue)
                    else -> finish
                }
                if (glazing) {
                    if (directed) {
                        val n = WindowView.outward(obj, part, scene.bounds.center)
                        instance.setParameter("paneView", n.x.toFloat(), n.y.toFloat(), n.z.toFloat(), if (night) 2f else 1f)
                    } else instance.setParameter("paneView", 0f, 0f, 0f, 0f)
                }
                if (glazing || opaquePart && !mode.seeThrough)
                    instance.setParameter("lampColour", tint.red, tint.green, tint.blue)
                instance.setParameter("baseColor", a.red, a.green, a.blue, a.alpha)
                instance.setParameter("roughness", a.roughness)
                instance.setParameter("metallic", a.metallic)
                instance.setParameter("reflectance", a.reflectance)
                entity.setOwnEmissive(i, instance, a.emissiveRed, a.emissiveGreen, a.emissiveBlue)
                if (!opaquePart) {
                    // v3.57.1 (OWNER, APK 1374: the panes flicker as the model is turned): glass writes depth, so the
                    // pane nearest the eye hides the panes behind it whatever order they were drawn in — two panes
                    // blended in a changing order was the flicker. Never in the see-through look (X-ray writes no
                    // depth, so every edge is drawn), never for a marker (a room's floor zone, a placeholder). Nor for the
                    // clear panes of the as-built looks (1414): an opening sash passes in front of other panes, and
                    // whichever of the two was drawn first then cut the other out or let it through, by turns. Clear
                    // glass is so thin a tint that either order of blending gives the same picture. And
                    // the sky's sheen at a glancing angle, in the look's own backdrop colour.
                    instance.setDepthWrite(!mode.seeThrough && !directed && GlassOrder.writesDepth(part.part))
                    val sheen = if (mode.seeThrough || !GlassOrder.writesDepth(part.part)) 0f else GlassOrder.SHEEN
                    instance.setParameter("sheen", look.background[0], look.background[1], look.background[2], sheen)
                    sheens.add(instance to sheen)
                }
                if (opaquePart && !mode.seeThrough) {
                    entity.setOwnDepthOffset(i, instance, look.surfaceDepthOffset)
                    // stage G: the finish's pattern in DETAILED, zeros in every other look (the material as before)
                    val p = mode.patternOf(part, part.materialId?.let { scene.materials[it] }, obj)
                    instance.setParameter("pattern", p[0], p[1], p[2], p[3])
                    instance.setParameter("stylize", stylize[0], stylize[1], stylize[2], stylize[3])
                }
            }
            for (glass in listOfNotNull(entity.translucent) + entity.movingGlass) {
                val ri = rm.getInstance(glass)
                rm.setCastShadows(ri, look.glassShadows)
                rm.setReceiveShadows(ri, look.glassShadows)
            }
            entity.cover?.let { cover ->
                // The roof's own covering material, for a look that tints its tiles from it (REALISTIC).
                val a = mode.coverAppearance(com.buildplan.preview.presentation.RoofCover.materialOf(obj, scene))
                cover.instance.setParameter("baseColor", a.red, a.green, a.blue, a.alpha)
                cover.instance.setParameter("roughness", a.roughness)
                cover.instance.setParameter("metallic", a.metallic)
                cover.instance.setParameter("reflectance", a.reflectance)
                cover.instance.setPolygonOffset(look.surfaceDepthOffset, look.surfaceDepthOffset)
                cover.instance.setParameter("stylize", stylize[0], stylize[1], stylize[2], stylize[3])
                cover.structure?.let { timber ->
                    val t = mode.battenAppearance()
                    for (instance in listOf(timber.rafters, timber.battens)) {
                        instance.setParameter("baseColor", t.red, t.green, t.blue, t.alpha)
                        instance.setParameter("roughness", t.roughness)
                        instance.setParameter("metallic", t.metallic)
                        instance.setParameter("reflectance", t.reflectance)
                        instance.setParameter("emissive", 0f, 0f, 0f)
                        instance.setParameter("pattern", 0f, 0f, 0f, 0f)
                        instance.setParameter("stylize", stylize[0], stylize[1], stylize[2], stylize[3])
                    }
                }
                cover.flashing?.let { metal ->
                    val f = mode.flashingAppearance(obj.parts.firstNotNullOfOrNull { p -> p.materialId?.let { scene.materials[it] } })
                    metal.instance.setParameter("baseColor", f.red, f.green, f.blue, f.alpha)
                    metal.instance.setParameter("roughness", f.roughness)
                    metal.instance.setParameter("metallic", f.metallic)
                    metal.instance.setParameter("reflectance", f.reflectance)
                    metal.instance.setParameter("emissive", 0f, 0f, 0f)
                    metal.instance.setParameter("pattern", 0f, 0f, 0f, 0f)
                    metal.instance.setParameter("stylize", stylize[0], stylize[1], stylize[2], stylize[3])
                    metal.instance.setPolygonOffset(look.surfaceDepthOffset, look.surfaceDepthOffset)
                }
            }
        }
    }

    fun destroy(engine: Engine) = leave(engine) { it() }

    /** The same in steps that may be taken one at a time, in this order; nothing of it is in the scene by then. */
    fun leave(engine: Engine, step: (() -> Unit) -> Unit) {
        // Facade children share their roof buffers but follow a wall transform.
        step {
            for (id in facadeEntities) {
                engine.renderableManager.destroy(id)
                engine.transformManager.destroy(id)
                EntityManager.get().destroy(id)
            }
        }
        for (o in all) step { o.destroy(engine) }
        for (line in mergedEdges + objectEdges) if (line != null) step { line.destroy(engine) }
    }

    companion object {
        /** Upload the whole model and its study overlays at once. */
        internal fun build(
            engine: Engine, scene: ModelScene, presentation: ScenePresentation,
            opaque: Material, translucent: Material, line: Material, pieces: Material = opaque, dress: (MaterialInstance) -> Unit = {},
        ): ModelEntities = Builder(engine, scene, presentation, opaque, translucent, line, pieces, dress).run { while (step()) Unit; finish() }

        private fun buildCover(engine: Engine, batch: RoofCoverBatch, material: Material, timber: Material, dress: (MaterialInstance) -> Unit, old: CoverEntity?): CoverEntity {
            // v3.58.0: every vertex says which tile it belongs to (`RoofCoverBatch.tileData`), when the material moves tiles
            val perTile = material !== timber
            val mesh = old?.mesh?.share()
                ?: MeshBuffers(buildVertexBuffer(engine, batch.positions, batch.tangents, batch.vertexCount, batch.tileData.takeIf { perTile }), indexBufferOf(engine, batch.indices)).leased(engine)
            val vb = mesh.of.vertices
            val ib = mesh.of.indices
            val instance = material.createInstance().also(dress)
            val entity = EntityManager.get().create()
            RenderableManager.Builder(1)
                .boundingBox(boxOf(batch.bounds.padded(1.0)))
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, batch.indices.size)
                .material(0, instance)
                .culling(true)
                // The relief is the point: each course shades the one below.
                .castShadows(true)
                .receiveShadows(true)
                .build(engine, entity)
            // v3.58.0 / v3.59.0: the timber the tiles hang on — every vertex says which member it belongs to, the rafters
            // and the battens two draws with an instance each
            val structure = batch.structure?.let { mesh ->
                val buffers = old?.structure?.mesh?.share()
                    ?: MeshBuffers(buildVertexBuffer(engine, mesh.positions, mesh.tangents, mesh.vertexCount, mesh.pieceData.takeIf { perTile }), indexBufferOf(engine, mesh.indices)).leased(engine)
                val svb = buffers.of.vertices
                val sib = buffers.of.indices
                val rafters = material.createInstance().also(dress)
                val battens = material.createInstance().also(dress)
                val sEntity = EntityManager.get().create()
                val draws = listOf(Triple(0, mesh.rafterIndexCount, rafters), Triple(mesh.rafterIndexCount, mesh.indices.size - mesh.rafterIndexCount, battens)).filter { it.second > 0 }
                val rb = RenderableManager.Builder(draws.size)
                    .boundingBox(boxOf(batch.bounds.padded(1.0)))
                    .culling(true)
                    .castShadows(true)
                    .receiveShadows(true)
                for ((slot, d) in draws.withIndex()) {
                    rb.geometry(slot, RenderableManager.PrimitiveType.TRIANGLES, svb, sib, d.first, d.second)
                    rb.material(slot, d.third)
                }
                rb.build(engine, sEntity)
                StructureEntity(sEntity, buffers, rafters, battens)
            }
            // v3.59.0: the flashings that close the covering
            val flashing = batch.flashing?.let { mesh ->
                val buffers = old?.flashing?.mesh?.share()
                    ?: MeshBuffers(buildVertexBuffer(engine, mesh.positions, mesh.tangents, mesh.vertexCount), indexBufferOf(engine, mesh.indices)).leased(engine)
                val fvb = buffers.of.vertices
                val fib = buffers.of.indices
                val fInstance = timber.createInstance().also(dress)
                val fEntity = EntityManager.get().create()
                RenderableManager.Builder(1)
                    .boundingBox(boxOf(batch.bounds.padded(0.3)))
                    .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, fvb, fib, 0, mesh.indices.size)
                    .material(0, fInstance)
                    .culling(true)
                    .castShadows(true)
                    .receiveShadows(true)
                    .build(engine, fEntity)
                FlashingEntity(fEntity, buffers, fInstance)
            }
            return CoverEntity(batch.objectId, entity, mesh, instance, structure, flashing)
        }

        private fun indexBufferOf(engine: Engine, values: IntArray): IndexBuffer {
            val indices = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
            indices.asIntBuffer().put(values)
            indices.rewind()
            val ib = IndexBuffer.Builder()
                .indexCount(values.size)
                .bufferType(IndexBuffer.Builder.IndexType.UINT)
                .build(engine)
            ib.setBuffer(engine, indices)
            return ib
        }

        /** The per-piece attributes of the `pieces` material, read from one buffer of `Pieces.STRIDE` floats per vertex. */
        private fun pieceAttributes(builder: VertexBuffer.Builder, buffer: Int) {
            val stride = com.buildplan.preview.presentation.Pieces.STRIDE * 4
            builder.attribute(VertexBuffer.VertexAttribute.UV0, buffer, VertexBuffer.AttributeType.FLOAT2, 0, stride)
                .attribute(VertexBuffer.VertexAttribute.UV1, buffer, VertexBuffer.AttributeType.FLOAT2, 8, stride)
                .attribute(VertexBuffer.VertexAttribute.CUSTOM0, buffer, VertexBuffer.AttributeType.FLOAT4, 16, stride)
        }

        internal fun buildVertexBuffer(engine: Engine, positionValues: FloatArray, tangentValues: FloatArray, vertexCount: Int, pieceData: FloatArray? = null, placement: FloatArray? = null): VertexBuffer {
            val positions = directFloats(positionValues)
            val tangents = directFloats(tangentValues)
            val builder = VertexBuffer.Builder()
                .bufferCount(if (pieceData != null || placement != null) 3 else 2)
                .vertexCount(vertexCount)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
            if (pieceData != null) pieceAttributes(builder, 2)
            if (placement != null) {
                require(pieceData == null && placement.size == vertexCount * 4)
                builder.attribute(VertexBuffer.VertexAttribute.CUSTOM0, 2, VertexBuffer.AttributeType.FLOAT4, 0, 16)
            }
            val vb = builder.build(engine)
            vb.setBufferAt(engine, 0, positions)
            vb.setBufferAt(engine, 1, tangents)
            if (pieceData != null) vb.setBufferAt(engine, 2, directFloats(pieceData))
            if (placement != null) vb.setBufferAt(engine, 2, directFloats(placement))
            return vb
        }

        /**
         * Flat shading means no vertex is shared, so the index buffer is the
         * identity. It exists because Filament addresses a primitive's range
         * through indices.
         */
        internal fun buildIndexBuffer(engine: Engine, vertexCount: Int): IndexBuffer {
            val buffer = ByteBuffer.allocateDirect(vertexCount * 4).order(ByteOrder.nativeOrder())
            val ints = buffer.asIntBuffer()
            for (i in 0 until vertexCount) ints.put(i)
            buffer.rewind()
            val ib = IndexBuffer.Builder()
                .indexCount(vertexCount)
                .bufferType(IndexBuffer.Builder.IndexType.UINT)
                .build(engine)
            ib.setBuffer(engine, buffer)
            return ib
        }

        fun directFloats(values: FloatArray): ByteBuffer {
            val buffer = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
            buffer.asFloatBuffer().put(values)
            buffer.rewind()
            return buffer
        }

        fun boxOf(b: Bounds): Box {
            val c = b.center
            val h = b.size
            return Box(
                c.x.toFloat(), c.y.toFloat(), c.z.toFloat(),
                max(h.x / 2, 1e-3).toFloat(), max(h.y / 2, 1e-3).toFloat(), max(h.z / 2, 1e-3).toFloat(),
            )
        }
    }

    /**
     * Uploads a model and its study overlays, a piece at a time, so that another version of the house on the screen can
     * be put on the GPU between its frames. Nothing of it is in the scene before [finish] has handed it over.
     *
     * Each semantic object becomes one vertex buffer, one index buffer and one primitive per geometry part, so a part
     * can carry its own material while the whole object stays a single pickable thing; its opaque and translucent
     * primitives go to two renderables over those same buffers. Coverings and feature edges are uploaded here too and
     * enter the scene only in a mode that draws them. With [old] and [change] the meshes that are the same are not
     * uploaded again; the renderables and the materials over them are new, so nothing of the old house's state clings
     * to them. [dress] is called for every instance that can take the light of the rooms and of the facade.
     */
    internal class Builder(
        private val engine: Engine, private val scene: ModelScene, private val presentation: ScenePresentation,
        private val opaque: Material, private val translucent: Material, private val line: Material, private val pieces: Material = opaque,
        private val dress: (MaterialInstance) -> Unit = {}, private val old: ModelEntities? = null, private val change: HouseChange? = null,
    ) {
        private val entities = ArrayList<ObjectEntity>(scene.objects.size)
        private val byEntity = HashMap<Int, String>(scene.objects.size * 3)
        private val owners = presentation.bands
        private val bands = mutableMapOf<Int, String>()
        private val motions = presentation.motions
        private val edges = presentation.edges
        private val merged = ArrayList<LineEntity?>(edges.merged.size)
        private val perObject = ArrayList<LineEntity?>(edges.groups.size)
        private val solid = scene.objects.filter { it.hasGeometry }
        private var next = 0

        /** The next piece; false when there is none left. */
        fun step(): Boolean {
            // Lines answer a pick with the object they outline, like its surfaces.
            when {
                next < solid.size -> upload(solid[next++])
                merged.size < edges.merged.size -> {
                    val m = edges.merged[merged.size]
                    merged.add(LineEntity.lines(engine, line, m.positions)?.also { l -> m.members.singleOrNull()?.let { byEntity[l.entity] = it } })
                }
                perObject.size < edges.groups.size -> {
                    val g = edges.groups[perObject.size]
                    perObject.add(LineEntity.lines(engine, line, g.positions)?.also { l -> byEntity[l.entity] = g.objectId })
                }
                else -> return false
            }
            return true
        }

        fun finish(): ModelEntities {
            val model = ModelEntities(entities, byEntity, translucent, edges, merged, perObject, motions)
            for ((band, id) in bands) {
                val wall = model.byId.getValue(id)
                val transforms = engine.transformManager
                transforms.setParent(transforms.getInstance(band), transforms.getInstance(wall.root))
                wall.addFacade(band)
                model.facadeEntities.add(band)
            }
            // The first `setState` gives every surface the look actually shown, before any of them enters the scene.
            return model
        }

        /** Not wanted after all: another version has overtaken it. */
        fun drop() {
            for (band in bands.keys) { engine.renderableManager.destroy(band); engine.transformManager.destroy(band); EntityManager.get().destroy(band) }
            for (o in entities) o.destroy(engine)
            for (l in merged) l?.destroy(engine)
            for (l in perObject) l?.destroy(engine)
        }

        private fun upload(obj: SceneObject) {
            // A door, window or rooflight that opens: the parts its bundle says move are drawn by one renderable per
            // motion group, with a transform; the rest by the still renderables. Same buffers, same instances.
            val motion = motions[obj.id]
            val trim = owners[obj.id].orEmpty()
            val movingPart = BooleanArray(obj.parts.size) { it in trim || motion != null && it in motion.movingParts }
            // v3.58.0: an element laid as pieces (a deck's boards, a terrace's slabs) says of every vertex which piece
            // it belongs to, and its piece parts are drawn by the `pieces` material, which moves each as one
            val pieceData = if (pieces !== opaque) presentation.pieces[obj.id] else null
            val positions = presentation.joins.aligned[obj.id] ?: obj.positions
            val mesh = old?.byId?.get(obj.id)?.mesh?.takeIf { obj.id in change?.sameMesh.orEmpty() }?.share()
                ?: MeshBuffers(buildVertexBuffer(engine, positions, obj.tangents, obj.vertexCount, pieceData), buildIndexBuffer(engine, obj.vertexCount)).leased(engine)
            val vertexBuffer = mesh.of.vertices
            val indexBuffer = mesh.of.indices

            val instances = ArrayList<MaterialInstance>(obj.parts.size)
            val pieceInstances = ArrayList<MaterialInstance>()
            for (part in obj.parts) {
                val ofPieces = pieceData != null && part.part in com.buildplan.preview.presentation.Pieces.PIECE_PARTS
                instances.add((if (part.part.isTranslucent) translucent else if (ofPieces) pieces else opaque).createInstance().also { if (ofPieces) pieceInstances.add(it); if (!part.part.isTranslucent) dress(it) })
            }
            val slots = IntArray(obj.parts.size) { -1 }
            // v3.56.0: one transform per object, the parent of all its renderables (ObjectLift)
            val tm = engine.transformManager
            val root = EntityManager.get().create()
            tm.create(root)
            fun underRoot(entity: Int) { tm.create(entity, tm.getInstance(root), com.buildplan.preview.presentation.ObjectLift.IDENTITY) }

            fun renderable(translucentParts: Boolean): Int? {
                val indices = obj.parts.indices.filter { obj.parts[it].part.isTranslucent == translucentParts && !movingPart[it] }
                if (indices.isEmpty()) return null
                for ((slot, i) in indices.withIndex()) slots[i] = slot
                val entity = EntityManager.get().create()
                val builder = RenderableManager.Builder(indices.size)
                    .lightChannel(1, obj.kind == "terrace" || obj.kind == "balcony" || obj.kind == "platform")
                    .boundingBox(boxOf(if (positions === obj.positions) obj.bounds else obj.bounds.padded(0.05)))
                    .culling(true)
                    .castShadows(true)
                    .receiveShadows(true)
                for ((slot, i) in indices.withIndex()) {
                    val part = obj.parts[i]
                    builder.geometry(slot, RenderableManager.PrimitiveType.TRIANGLES, vertexBuffer, indexBuffer, part.first, part.count)
                    builder.material(slot, instances[i])
                    if (translucentParts) builder.blendOrder(slot, 1)
                }
                // v3.55.9 (OWNER: the balcony glass flickers and shows through at some angles): blended renderables
                // are sorted by their boxes' centres, so a railing's glass and the glazing behind it swapped order
                // as the camera turned. A railing guards the outside of the wall whose glazing it stands before,
                // so its glass is drawn after every pane (GlassOrder).
                if (translucentParts) builder.priority(GlassOrder.priorityOf(indices.map { obj.parts[it].part }))
                builder.build(engine, entity)
                underRoot(entity)
                byEntity[entity] = obj.id
                return entity
            }

            val cover = presentation.coverByObject[obj.id]?.let { batch ->
                buildCover(engine, batch, pieces, opaque, dress, old?.byId?.get(obj.id)?.cover?.takeIf { obj.id in change?.sameCover.orEmpty() }).also { c ->
                    byEntity[c.entity] = obj.id; underRoot(c.entity)
                    c.structure?.let { byEntity[it.entity] = obj.id; underRoot(it.entity) }
                    c.flashing?.let { byEntity[it.entity] = obj.id; underRoot(it.entity) }
                }
            }
            val opaqueEntity = renderable(false)
            val translucentEntity = renderable(true)
            // v3.58.0: a moving group is its transform (an entity under the object's root) and up to three kinds of
            // renderable riding it — its opaque parts, its glass (a renderable of its own: glass takes the look's
            // shadow setting and the panes' draw order, which the opaque sash must not — a sash's pane shadowing
            // itself was the rooflight's flicker), and each handle lever with a transform of its own under it.
            val movingEntities = ArrayList<Int>()
            val movingGlass = ArrayList<Int>()
            val movingRiders = ArrayList<Int>()
            val leverEntities = ArrayList<List<Int>>()
            val movingRenderableOf = IntArray(obj.parts.size)
            val movingSlots = IntArray(obj.parts.size) { -1 }
            fun rider(parts: List<Int>, parent: Int, glass: Boolean): Int {
                val entity = EntityManager.get().create()
                val builder = RenderableManager.Builder(parts.size)
                    .boundingBox(boxOf(obj.bounds.padded(obj.bounds.radius)))
                    .culling(true)
                    .castShadows(true)
                    .receiveShadows(true)
                for ((slot, i) in parts.withIndex()) {
                    val part = obj.parts[i]
                    builder.geometry(slot, RenderableManager.PrimitiveType.TRIANGLES, vertexBuffer, indexBuffer, part.first, part.count)
                    builder.material(slot, instances[i])
                    if (glass) builder.blendOrder(slot, 1)
                    movingRenderableOf[i] = entity
                    movingSlots[i] = slot
                }
                if (glass) builder.priority(GlassOrder.priorityOf(parts.map { obj.parts[it].part }))
                builder.build(engine, entity)
                if (parent == 0) underRoot(entity) else tm.create(entity, tm.getInstance(parent), com.buildplan.preview.presentation.ObjectLift.IDENTITY)
                byEntity[entity] = obj.id
                return entity
            }
            for ((wall, links) in trim.entries.groupBy { it.value }) {
                val band = rider(links.map { it.key }, 0, glass = false)
                bands[band] = wall
                byEntity[band] = wall
            }
            val sashPanes = ArrayList<List<MaterialInstance>>()
            for (group in motion?.groups.orEmpty()) {
                val solid = group.parts.filter { !obj.parts[it].part.isTranslucent }
                val panes = group.parts.filter { obj.parts[it].part.isTranslucent }
                sashPanes.add(panes.map { instances[it] })
                val holder = if (solid.isNotEmpty()) rider(solid, 0, glass = false) else EntityManager.get().create().also { underRoot(it) }
                movingEntities.add(holder)
                if (panes.isNotEmpty()) rider(panes, holder, glass = true).also { movingGlass.add(it); movingRiders.add(it) }
                leverEntities.add(group.levers.map { lever -> rider(lever.parts.toList(), holder, glass = false).also { movingRiders.add(it) } })
            }
            entities.add(ObjectEntity(obj.id, opaqueEntity, translucentEntity, mesh, instances, slots, cover, movingEntities, movingRenderableOf, movingSlots, root, movingRiders, movingGlass, leverEntities, pieceInstances, sashPanes))
        }
    }
}

// ---------------------------------------------------------------------------
// Guides
// ---------------------------------------------------------------------------

/**
 * Unlit line geometry: the ground grid and the selection outline.
 *
 * Guides, never building material. They are separate entities so that they can
 * never be picked as a semantic object and never appear in the inspector.
 */
class LineEntity(
    val entity: Int,
    private val vertexBuffer: VertexBuffer,
    private val indexBuffer: IndexBuffer,
    private val instance: MaterialInstance,
) {
    /** Recolour the line (a mode's ink, the selection's). A parameter write, nothing else. */
    fun setColor(color: FloatArray) {
        instance.setParameter("baseColor", color[0], color[1], color[2], color[3])
    }

    /** Re-point an existing box at new bounds. No allocation, no rebuild. */
    fun setBox(engine: Engine, b: Bounds) {
        val c = b.corners()
        val data = FloatArray(BOX_EDGES.size * 3)
        for ((i, idx) in BOX_EDGES.withIndex()) {
            val p = c[idx]
            data[i * 3] = p.x.toFloat()
            data[i * 3 + 1] = p.y.toFloat()
            data[i * 3 + 2] = p.z.toFloat()
        }
        vertexBuffer.setBufferAt(engine, 0, ModelEntities.directFloats(data))
        engine.renderableManager.setAxisAlignedBoundingBox(
            engine.renderableManager.getInstance(entity),
            ModelEntities.boxOf(b),
        )
    }

    fun destroy(engine: Engine) {
        engine.renderableManager.destroy(entity)
        engine.destroyVertexBuffer(vertexBuffer)
        engine.destroyIndexBuffer(indexBuffer)
        engine.destroyMaterialInstance(instance)
        EntityManager.get().destroy(entity)
    }

    companion object {
        /** Corner indices of the 12 edges of a box, as line-list pairs. */
        private val BOX_EDGES = intArrayOf(
            0, 1, 1, 2, 2, 3, 3, 0,
            4, 5, 5, 6, 6, 7, 7, 4,
            0, 4, 1, 5, 2, 6, 3, 7,
        )

        /**
         * A feature-edge line list, or null when there is nothing to draw.
         * Its colour is set by the presentation (`setColor`), and it is a
         * separate renderable so that it can be in the scene only in a mode
         * that inks edges.
         */
        fun lines(engine: Engine, material: Material, positions: FloatArray): LineEntity? {
            if (positions.size < 6) return null
            var b = Bounds.EMPTY
            var i = 0
            while (i + 2 < positions.size) {
                b = b.union(Bounds.around(Vec3(positions[i].toDouble(), positions[i + 1].toDouble(), positions[i + 2].toDouble())))
                i += 3
            }
            return create(engine, material, positions, floatArrayOf(0f, 0f, 0f, 0f), b.padded(0.01), guide = false)
        }

        fun box(engine: Engine, material: Material, color: FloatArray): LineEntity =
            create(engine, material, FloatArray(BOX_EDGES.size * 3), color, Bounds(Vec3.ZERO, Vec3.ZERO))

        /**
         * A one-metre technical grid on the ground plane, sized to the model
         * and a little beyond it (`GroundFootprint`), so the building has
         * somewhere to stand.
         */
        fun grid(engine: Engine, material: Material, footprint: GroundFootprint): LineEntity {
            val minX = footprint.minX
            val maxX = footprint.maxX
            val minZ = footprint.minZ
            val maxZ = footprint.maxZ
            val y = footprint.gridY

            val points = ArrayList<Float>()
            var x = minX
            while (x <= maxX) {
                points.add(x.toFloat()); points.add(y.toFloat()); points.add(minZ.toFloat())
                points.add(x.toFloat()); points.add(y.toFloat()); points.add(maxZ.toFloat())
                x += 1.0
            }
            var z = minZ
            while (z <= maxZ) {
                points.add(minX.toFloat()); points.add(y.toFloat()); points.add(z.toFloat())
                points.add(maxX.toFloat()); points.add(y.toFloat()); points.add(z.toFloat())
                z += 1.0
            }
            val gridBounds = Bounds(Vec3(minX, y - 0.1, minZ), Vec3(maxX, y + 0.1, maxZ))
            return create(engine, material, points.toFloatArray(), PresentationLook.MODEL_GRID, gridBounds)
        }

        /**
         * The ground line of the elevations (round D): one long stroke at the floor along each of the four edges
         * of the house's plan box, three times its extent, each its own renderable. Seen from a side in a parallel
         * view, the one along the edge facing the camera is the architect's ground line under the house's foot.
         */
        fun groundLines(engine: Engine, material: Material, scene: Bounds, y: Double): List<LineEntity> {
            val c = scene.center
            val hx = (scene.max.x - scene.min.x) * 1.5
            val hz = (scene.max.z - scene.min.z) * 1.5
            val yf = y.toFloat()
            val strokes = listOf(scene.min.z, scene.max.z).map { z ->
                floatArrayOf((c.x - hx).toFloat(), yf, z.toFloat(), (c.x + hx).toFloat(), yf, z.toFloat())
            } + listOf(scene.min.x, scene.max.x).map { x ->
                floatArrayOf(x.toFloat(), yf, (c.z - hz).toFloat(), x.toFloat(), yf, (c.z + hz).toFloat())
            }
            val bounds = Bounds(Vec3(c.x - hx, y - 0.1, c.z - hz), Vec3(c.x + hx, y + 0.1, c.z + hz))
            return strokes.map { create(engine, material, it, GROUND_LINE_INK, bounds) }
        }

        /** The ground line's ink: the chrome's faint ink, in linear light, premultiplied at 45 %. */
        private val GROUND_LINE_INK = floatArrayOf(0.27f * 0.45f, 0.31f * 0.45f, 0.37f * 0.45f, 0.45f)

        /** The ground line's ink at [share] of its strength (premultiplied, so every channel scales). */
        fun groundInk(share: Float): FloatArray = FloatArray(4) { GROUND_LINE_INK[it] * share }

        private fun create(engine: Engine, material: Material, data: FloatArray, color: FloatArray, bounds: Bounds, guide: Boolean = true): LineEntity {
            val vertexCount = data.size / 3
            val vb = VertexBuffer.Builder()
                .bufferCount(1)
                .vertexCount(vertexCount)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                .build(engine)
            vb.setBufferAt(engine, 0, ModelEntities.directFloats(data))

            val indices = ByteBuffer.allocateDirect(vertexCount * 4).order(ByteOrder.nativeOrder())
            val ints = indices.asIntBuffer()
            for (i in 0 until vertexCount) ints.put(i)
            indices.rewind()
            val ib = IndexBuffer.Builder()
                .indexCount(vertexCount)
                .bufferType(IndexBuffer.Builder.IndexType.UINT)
                .build(engine)
            ib.setBuffer(engine, indices)

            val instance = material.createInstance()
            instance.setParameter("baseColor", color[0], color[1], color[2], color[3])

            val entity = EntityManager.get().create()
            val builder = RenderableManager.Builder(1)
                .boundingBox(ModelEntities.boxOf(bounds))
                .geometry(0, RenderableManager.PrimitiveType.LINES, vb, ib, 0, vertexCount)
                .material(0, instance)
                .castShadows(false)
                .receiveShadows(false)
            // A guide is not the building: it must never answer a pick. A
            // feature edge is drawn after the surfaces it outlines.
            builder.priority(if (guide) 7 else 6)
            builder.build(engine, entity)

            return LineEntity(entity, vb, ib, instance)
        }

    }
}

/**
 * The contact shadow (round D, [ContactShadow]): the stacked outlines in one unlit, translucent renderable,
 * drawn before the glazing and the guides. Presentation, like the grid: not in the pick map, casts and
 * receives nothing, and only enters the scene in MODEL.
 */
class ContactShadowEntity(
    val entity: Int,
    /** The shape it was built from: whose shadow it is ([ContactShadow.Shape.covers]). */
    val shape: ContactShadow.Shape,
    private val vertexBuffer: VertexBuffer,
    private val indexBuffer: IndexBuffer,
    private val instance: MaterialInstance,
) {
    fun destroy(engine: Engine) {
        engine.renderableManager.destroy(entity)
        engine.destroyVertexBuffer(vertexBuffer)
        engine.destroyIndexBuffer(indexBuffer)
        engine.destroyMaterialInstance(instance)
        EntityManager.get().destroy(entity)
    }

    companion object {
        fun build(engine: Engine, material: Material, shape: ContactShadow.Shape): ContactShadowEntity {
            val positions = shape.positions()
            val vertexCount = positions.size / 3
            val vb = VertexBuffer.Builder()
                .bufferCount(1)
                .vertexCount(vertexCount)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                .build(engine)
            vb.setBufferAt(engine, 0, ModelEntities.directFloats(positions))
            val index = shape.indices()
            val indices = ByteBuffer.allocateDirect(index.size * 4).order(ByteOrder.nativeOrder())
            indices.asIntBuffer().put(index)
            indices.rewind()
            val ib = IndexBuffer.Builder()
                .indexCount(index.size)
                .bufferType(IndexBuffer.Builder.IndexType.UINT)
                .build(engine)
            ib.setBuffer(engine, indices)

            val instance = material.createInstance()
            // Premultiplied black: each outline darkens what is under it by the same share.
            instance.setParameter("baseColor", 0f, 0f, 0f, ContactShadow.ALPHA_PER_RING)

            val entity = EntityManager.get().create()
            RenderableManager.Builder(1)
                .boundingBox(ModelEntities.boxOf(shape.bounds))
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, index.size)
                .material(0, instance)
                .castShadows(false)
                .receiveShadows(false)
                // Before the glazing (4) and the lines (6, 7): the ground is the farthest thing.
                .priority(3)
                .build(engine, entity)
            return ContactShadowEntity(entity, shape, vb, ib, instance)
        }
    }
}

/**
 * The ground sheet: one lit quad over the grid's footprint, a centimetre
 * under the grid, that a look may lay so the house stands on something and
 * its shadow falls somewhere. Presentation, like the grid: it is not in the
 * pick map, so a tap on it is a tap on nothing; it casts no shadow; it is
 * culled from below, so an orbit under the house still sees the house. It is
 * uploaded once with the model and only enters the scene in a look that has
 * a ground colour.
 */
class StaticSurface(
    val entity: Int,
    private val vertexBuffer: VertexBuffer,
    private val indexBuffer: IndexBuffer,
    internal val instance: MaterialInstance,
) {
    internal fun setEmission(rgb: FloatArray?) {
        if (rgb == null) instance.setParameter("emissive", 0f, 0f, 0f)
        else instance.setParameter("emissive", rgb[0], rgb[1], rgb[2])
    }

    /** The look's ground colour, linear RGB. A parameter write, nothing else. */
    fun setColor(rgb: FloatArray) {
        instance.setParameter("baseColor", rgb[0], rgb[1], rgb[2], 1f)
    }

    fun destroy(engine: Engine) {
        engine.renderableManager.destroy(entity)
        engine.destroyVertexBuffer(vertexBuffer)
        engine.destroyIndexBuffer(indexBuffer)
        engine.destroyMaterialInstance(instance)
        EntityManager.get().destroy(entity)
    }

    companion object {
        fun build(engine: Engine, material: Material, footprint: GroundFootprint): StaticSurface {
            val y = footprint.sheetY.toFloat()
            val x0 = footprint.minX.toFloat(); val x1 = footprint.maxX.toFloat()
            val z0 = footprint.minZ.toFloat(); val z1 = footprint.maxZ.toFloat()
            // Wound counter-clockwise seen from above: the face looks up.
            val positions = floatArrayOf(x0, y, z0, x0, y, z1, x1, y, z0, x1, y, z1)
            val up = TangentFrames.fromNormal(Vec3.UP)
            val tangents = FloatArray(16) { up[it % 4] }
            val vb = VertexBuffer.Builder()
                .bufferCount(2)
                .vertexCount(4)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
                .build(engine)
            vb.setBufferAt(engine, 0, ModelEntities.directFloats(positions))
            vb.setBufferAt(engine, 1, ModelEntities.directFloats(tangents))
            val indices = ByteBuffer.allocateDirect(6 * 4).order(ByteOrder.nativeOrder())
            indices.asIntBuffer().put(intArrayOf(0, 1, 2, 2, 1, 3))
            indices.rewind()
            val ib = IndexBuffer.Builder()
                .indexCount(6)
                .bufferType(IndexBuffer.Builder.IndexType.UINT)
                .build(engine)
            ib.setBuffer(engine, indices)

            val instance = material.createInstance()
            instance.setParameter("baseColor", 0f, 0f, 0f, 1f)
            instance.setParameter("roughness", 1f)
            instance.setParameter("metallic", 0f)
            instance.setParameter("reflectance", 0.15f)
            instance.setParameter("emissive", 0f, 0f, 0f)
            // Behind the grid and the model's lowest edges in depth, whatever the angle.
            instance.setPolygonOffset(2f, 2f)

            val entity = EntityManager.get().create()
            val bounds = Bounds(Vec3(footprint.minX, footprint.sheetY - 0.01, footprint.minZ), Vec3(footprint.maxX, footprint.sheetY + 0.01, footprint.maxZ))
            RenderableManager.Builder(1)
                .lightChannel(1, true)
                .boundingBox(ModelEntities.boxOf(bounds))
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, 6)
                .material(0, instance)
                .culling(true)
                .castShadows(false)
                .receiveShadows(true)
                .build(engine, entity)
            return StaticSurface(entity, vb, ib, instance)
        }
    }
}
