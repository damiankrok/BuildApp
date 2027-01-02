package com.buildplan.preview.render

import com.buildplan.preview.presentation.BuildSite
import com.buildplan.preview.presentation.FinishMap
import com.buildplan.preview.presentation.FloorCast
import com.buildplan.preview.presentation.PresentationLook
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.SiteFrame
import com.buildplan.preview.presentation.StagePlan
import com.buildplan.preview.presentation.WallBricks
import com.buildplan.preview.presentation.WallFrame
import com.buildplan.preview.progress.BuildState
import com.buildplan.preview.progress.FacadeFinish
import com.buildplan.preview.progress.RoomFinish
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.ScenePart
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.VertexBuffer
import java.nio.ByteBuffer

/**
 * OWNER (1415): the house on its way — the earth, the pit and the foundations round it (`presentation.BuildSite`), and
 * blocks, plaster or concrete on the uploaded walls and slabs in place of the look's own surfaces.
 *
 * The model's buffers, draws, ids and picking stay as they are: an unfinished wall is the same primitive bound to
 * another material instance, and a change of finish is one small texture. Everything here is made the first time a
 * house is shown unfinished and costs a finished one nothing but the plot's own few draws during its entrance.
 */
internal class BuildStages(private val engine: Engine, private val scene: Scene, private val load: (String) -> Material) {
    private var masonry: Material? = null
    private var bricks: Material? = null
    private var soil: Material? = null
    private var lidMaterial: Material? = null
    private var clumps: Texture? = null

    private val relief = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT).also { it.anisotropy = 4f }
    private val exact = TextureSampler(TextureSampler.MinFilter.NEAREST, TextureSampler.MagFilter.NEAREST, TextureSampler.WrapMode.CLAMP_TO_EDGE)

    private fun masonry() = masonry ?: load("materials/masonry.filamat").also { masonry = it }

    private fun clumps(): Texture = clumps ?: SeaBuffers.Pictures.clumps.let { picture ->
        val t = Texture.Builder().width(picture.size).height(picture.size).levels(Integer.numberOfTrailingZeros(picture.size) + 1)
            .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE).build(engine)
        // The first level alone: Filament 1.75.1 on Android mistakes the size of the others (see `textureRows`).
        t.setImage(engine, 0, Texture.PixelBufferDescriptor(picture.levels[0].duplicate(), Texture.Format.RGBA, Texture.Type.UBYTE))
        t.generateMipmaps(engine)
        clumps = t
        t
    }

    // -----------------------------------------------------------------------
    // The walls, slabs and stairs of the model
    // -----------------------------------------------------------------------

    private class Bound(val entity: ObjectEntity, val index: Int, val part: ScenePart, val surface: StagePlan.Surface, val level: Int, val instance: MaterialInstance)

    private var parts: List<Bound>? = null
    private var rooms: Texture? = null
    private var roomsFor: BuildState? = null
    private var dressed = false

    /**
     * Dress the model for [state] in this look, or give it back the look's own surfaces when it is finished. [raw]: the
     * house is being put up at this very moment — every surface that will be covered is drawn here, bare above the
     * height [raise] says.
     */
    fun dress(model: ScenePartsOf, state: BuildState?, raw: Boolean, mode: PresentationMode, look: PresentationLook, appearance: (ScenePart) -> SurfaceAppearance, stylize: FloatArray) {
        val wanted = (state != null || raw) && drawsMaterials(mode)
        stylized = stylize
        for (w in laid?.walls.orEmpty()) w.instance.setParameter("stylize", stylize[0], stylize[1], stylize[2], stylize[3])
        if (!wanted) {
            if (dressed) for (b in parts.orEmpty()) b.entity.bindStage(engine, b.index, null)
            dressed = false
            return
        }
        val plan = model.plan
        val map = plan.finishes
        if (map != null && (rooms == null || roomsFor != state)) {
            val t = rooms ?: Texture.Builder().width(FinishMap.SIDE).height(map.height).levels(1).sampler(Texture.Sampler.SAMPLER_2D)
                .format(Texture.InternalFormat.RG8).build(engine).also { rooms = it }
            val codes = map.texels(state)
            val bytes = ByteBuffer.allocateDirect(codes.size)
            bytes.put(codes).rewind()
            t.setImage(engine, 0, Texture.PixelBufferDescriptor(bytes, Texture.Format.RG, Texture.Type.UBYTE))
            roomsFor = state
        }
        val all = parts ?: bind(model, map).also { parts = it }
        val facade = state?.facade ?: FacadeFinish.DONE
        val inside = state?.insideEverywhere ?: RoomFinish.PAINT
        for (b in all) {
            // Concrete is covered last: with the floors inside, with the facade outside.
            val floor = b.surface.kind == StagePlan.Kind.CONCRETE
            val shown = raw || when (b.surface.kind) {
                StagePlan.Kind.CONCRETE -> inside != RoomFinish.PAINT
                StagePlan.Kind.CAST -> facade != FacadeFinish.DONE
                else -> inside != RoomFinish.PAINT || facade != FacadeFinish.DONE
            }
            if (!shown) { b.entity.bindStage(engine, b.index, null); continue }
            val a = appearance(b.part)
            val i = b.instance
            i.setParameter("baseColor", a.red, a.green, a.blue, 1f)
            i.setParameter("roughness", a.roughness)
            i.setParameter("reflectance", a.reflectance)
            i.setParameter("outside", if (floor) (if (inside == RoomFinish.PAINT) 2f else 0f) else facade.ordinal.toFloat())
            i.setParameter("risen", risen)
            i.setParameter("stylize", stylize[0], stylize[1], stylize[2], stylize[3])
            i.setPolygonOffset(look.surfaceDepthOffset, look.surfaceDepthOffset)
            b.entity.bindStage(engine, b.index, i)
        }
        dressed = true
    }

    private var risen = COVERED

    /** The finish stands up to [height] in the world, everything above it is raw; null: all of it is on. */
    fun raise(height: Float?) {
        val now = height ?: COVERED
        if (now == risen) return
        risen = now
        if (dressed) for (b in parts.orEmpty()) b.instance.setParameter("risen", now)
    }

    /** The uploaded model as this class needs it. */
    class ScenePartsOf(val scene: ModelScene, val plan: StagePlan, val byId: Map<String, ObjectEntity>, val bricks: WallBricks, val floors: List<FloorCast>)

    // -----------------------------------------------------------------------
    // The walls as the blocks they are laid of
    // -----------------------------------------------------------------------

    private inner class LaidWall(wall: WallBricks.Wall) {
        val id = wall.id
        val instance = instance(StagePlan.Kind.WALL.code, wall.frame, 0.0, blocks())
        private val entity = EntityManager.get().create()
        private val vertices = VertexBuffer.Builder().vertexCount(wall.vertexCount).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, WallBricks.Wall.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, WallBricks.Wall.STRIDE)
            .normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.FLOAT4, 20, WallBricks.Wall.STRIDE).build(engine)
        private val indices = IndexBuffer.Builder().indexCount(wall.indexCount).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
        private var shown = false
        private var at = Float.NaN

        init {
            vertices.setBufferAt(engine, 0, wall.vertices.duplicate())
            indices.setBuffer(engine, wall.indices.duplicate())
            RenderableManager.Builder(1).boundingBox(ModelEntities.boxOf(wall.bounds)).culling(true).castShadows(true).receiveShadows(true)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, wall.indexCount)
                .material(0, instance).build(engine, entity)
            stylized.let { instance.setParameter("stylize", it[0], it[1], it[2], it[3]) }
        }

        fun place(seconds: Float?) {
            if (seconds != null && seconds != at) { at = seconds; instance.setParameter("laid", seconds) }
            if ((seconds != null) == shown) return
            shown = seconds != null
            if (shown) scene.addEntity(entity) else scene.removeEntity(entity)
        }

        fun destroy() {
            if (shown) scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
            engine.destroyMaterialInstance(instance)
        }
    }

    private class Laid(val of: WallBricks, val walls: ArrayList<LaidWall> = ArrayList())
    private var laid: Laid? = null
    private var stylized = FloatArray(4)

    /** Draw each wall of [now] as far as it is laid, and none of the others. The blocks go to the card the first time a house is built. */
    fun lay(bricks: WallBricks, now: Map<String, Float>) {
        if (now.isEmpty() && laid == null) return
        val made = laidOf(bricks)
        while (made.walls.size < bricks.walls.size) made.walls += LaidWall(bricks.walls[made.walls.size])
        for (w in made.walls) w.place(now[w.id])
    }

    private fun laidOf(bricks: WallBricks) = laid?.takeIf { it.of === bricks } ?: run {
        laid?.let { old -> for (w in old.walls) w.destroy() }
        Laid(bricks).also { laid = it }
    }

    /** What stands and moves only while a house is being built: loaded now, so that it can be made ready before the building begins. */
    fun loadAhead(): List<Material> = listOf(masonry(), blocks(), soil(), lid())

    /** Put one more thing the building of this house will need on the card. True while there is more. */
    fun prepare(parts: ScenePartsOf): Boolean {
        val made = laidOf(parts.bricks)
        if (made.walls.size < parts.bricks.walls.size) { made.walls += LaidWall(parts.bricks.walls[made.walls.size]); return true }
        if (falsework.size < parts.floors.size) { falsework += Falsework(parts.floors[falsework.size]); return true }
        return false
    }

    fun preparedShare(parts: ScenePartsOf): Float {
        val all = parts.bricks.walls.size + parts.floors.size
        return if (all == 0) 1f else (laidOf(parts.bricks).walls.size + falsework.size).toFloat() / all
    }

    private fun bind(model: ScenePartsOf, map: FinishMap?): List<Bound> = model.scene.objects.flatMap { obj ->
        val entity = model.byId[obj.id] ?: return@flatMap emptyList()
        obj.parts.mapIndexedNotNull { i, part ->
            val surface = model.plan.of(obj, part) ?: return@mapIndexedNotNull null
            val level = map?.levels?.indexOf(obj.levelId)?.coerceAtLeast(0) ?: 0
            Bound(entity, i, part, surface, level, instance(surface.kind.code, surface.frame, 0.0).also { m ->
                if (map != null) {
                    m.setParameter("plan", map.originX.toFloat(), map.originZ.toFloat(), (1 / map.width).toFloat(), (1 / map.depth).toFloat())
                    m.setParameter("storey", level.toFloat(), 1f / map.levels.size, map.foot.toFloat(), map.rise.toFloat())
                    rooms?.let { m.setParameter("rooms", it, exact) }
                }
            })
        }
    }

    /** What comes in single pieces, each flying to its place at its own moment (`BuildSite.Mesh.moments`). */
    private fun piecewise(kind: Float, foot: Double): MaterialInstance = instance(kind, null, foot, blocks()).also { it.setParameter("wall", 0f, 0f, 0f, 0f) }

    private fun blocks() = bricks ?: load("materials/bricks.filamat").also { bricks = it }

    /** A surface of the masonry material: on a wall in the wall's own measure, else with its courses from [foot] up. */
    private fun instance(kind: Float, frame: WallFrame?, foot: Double, of: Material = masonry()): MaterialInstance = of.createInstance().also { m ->
        m.setParameter("kind", kind)
        m.setParameter("risen", COVERED)
        m.setParameter("laid", 0f)
        m.setParameter("baseColor", 0.6f, 0.6f, 0.6f, 1f)
        m.setParameter("roughness", 0.9f)
        m.setParameter("reflectance", 0.35f)
        m.setParameter("emissive", 0f, 0f, 0f)
        m.setParameter("outside", 0f)
        m.setParameter("stylize", 0f, 0f, 0f, 0f)
        m.setParameter("plain", 0f, 0f, 0f, 0f)
        m.setParameter("clumps", clumps(), relief)
        m.setParameter("rooms", rooms ?: clumps(), exact)
        if (frame == null) {
            m.setParameter("wall", 0f, 0f, 1f, 0f)
            m.setParameter("size", 1f, foot.toFloat(), 0.25f, 0.3f)
            m.setParameter("bond", 0f, 0.39f, 0f, 0f)
            return@also
        }
        m.setParameter("wall", frame.originX.toFloat(), frame.originZ.toFloat(), frame.dirX.toFloat(), frame.dirZ.toFloat())
        m.setParameter("size", frame.length.toFloat(), frame.base.toFloat(), frame.course.toFloat(), frame.thickness.toFloat())
        m.setParameter("bond", frame.parity.toFloat(), WallFrame.BLOCK.toFloat(), frame.openings.size.toFloat(), if (frame.exterior) 1f else 0f)
        val gaps = FloatArray(WallFrame.MAX_OPENINGS * 4)
        for ((i, o) in frame.openings.withIndex()) {
            gaps[i * 4] = o.from.toFloat(); gaps[i * 4 + 1] = o.to.toFloat(); gaps[i * 4 + 2] = o.sill.toFloat(); gaps[i * 4 + 3] = o.head.toFloat()
        }
        m.setParameter("gaps", MaterialInstance.FloatElement.FLOAT4, gaps, 0, WallFrame.MAX_OPENINGS)
    }

    // -----------------------------------------------------------------------
    // The floor being poured: what carries it and what lies in it
    // -----------------------------------------------------------------------

    private inner class Falsework(val of: FloorCast) {
        // Each kind is put together by its own clock.
        private val works = listOf(STEEL, TIMBER, STEEL).map { piecewise(it, of.foot) }
        private val props = of.props?.let { Piece(it, works[0], NORMAL, casts = true) }
        private val boards = of.boards?.let { Piece(it, works[1], NORMAL, casts = true) }
        private val steel = of.steel?.let { Piece(it, works[2], NORMAL, casts = true) }
        private val concrete = instance(StagePlan.Kind.CAST.code, null, of.foot)
        private val overhead = instance(StagePlan.Kind.CAST.code, null, of.foot)
        private val upper = of.upper?.let { Piece(it, concrete, NORMAL, casts = true) }
        private val under = of.under?.let { Piece(it, overhead, NORMAL, casts = true) }
        private var ceiling = false

        fun place(now: FloorCast.Frame?) {
            if (upper != null) {
                // The concrete comes up through the steel by about its own thickness.
                val poured = now?.slab ?: 0f
                upper.place(poured > 0f, 0.955f + 0.045f * poured, of.foot)
                under?.place(poured > 0f, 0.955f + 0.045f * poured, of.foot)
                if (now != null && now.ceiling != ceiling) {
                    ceiling = now.ceiling
                    overhead.setParameter("outside", if (ceiling) 2f else 0f)
                    if (ceiling) overhead.setParameter("baseColor", 0.84f, 0.83f, 0.80f, 1f)
                }
            }

            val stands = now?.stands ?: 0f
            props?.place(stands > 0f && (now?.props ?: 0f) > 0f, now?.props ?: 0f, of.foot, stands)
            boards?.place(stands > 0f && (now?.boards ?: 0f) > 0f, now?.boards ?: 0f, of.foot, stands)
            steel?.place(now != null && now.steel > 0f, now?.steel ?: 0f, of.underside)
        }

        fun destroy() {
            for (p in listOfNotNull(props, boards, steel, upper, under)) p.destroy()
            for (i in works + concrete + overhead) engine.destroyMaterialInstance(i)
        }
    }

    private var falsework: List<Falsework> = emptyList()

    /** Draw the works under and in each floor of [now], and none of the others'. */
    fun cast(floors: List<FloorCast>, now: Map<String, FloorCast.Frame>) {
        if (now.isEmpty() && falsework.isEmpty()) return
        while (falsework.size < floors.size) falsework += Falsework(floors[falsework.size])
        for (f in falsework) f.place(now[f.of.id])
    }

    // -----------------------------------------------------------------------
    // The plot, the pit and the foundations
    // -----------------------------------------------------------------------

    private inner class Piece(mesh: BuildSite.Mesh, val instance: MaterialInstance, priority: Int, casts: Boolean) {
        val entity = EntityManager.get().create()
        private val vertices = VertexBuffer.Builder().vertexCount(mesh.vertexCount).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, BuildSite.Mesh.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, BuildSite.Mesh.STRIDE)
            .normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 20, BuildSite.Mesh.STRIDE)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .also { if (mesh.moments != null) it.bufferCount(2).attribute(VertexBuffer.VertexAttribute.CUSTOM0, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16) }.build(engine)
        /** How long its pieces take to be set; 0 for what is one piece. */
        private val seconds = mesh.seconds
        private val indices = IndexBuffer.Builder().indexCount(mesh.indexCount).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
        private var shown = false
        private var height = -1f
        private var standing = 1f

        init {
            vertices.setBufferAt(engine, 0, mesh.vertices.duplicate())
            mesh.moments?.let { vertices.setBufferAt(engine, 1, it.duplicate()) }
            indices.setBuffer(engine, mesh.triangles.duplicate())
            // Pieces come down from above.
            val room = if (mesh.moments == null) mesh.bounds else com.buildplan.preview.math.Bounds(mesh.bounds.min, mesh.bounds.max + com.buildplan.preview.math.Vec3(0.0, 1.4, 0.0))
            RenderableManager.Builder(1).boundingBox(ModelEntities.boxOf(room)).culling(true).priority(priority)
                .lightChannel(1, true).castShadows(casts).receiveShadows(true)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, mesh.indexCount)
                .material(0, instance).build(engine, entity)
            engine.transformManager.create(entity)
        }

        private val middle = mesh.bounds.center

        /** Run out from its middle over [share] of its way to the edges, as thick as it will be. */
        fun spread(want: Boolean, share: Float) {
            if (want && height != share) {
                height = share
                val s = share.coerceAtLeast(0.02f)
                matrix[0] = s; matrix[10] = s
                matrix[12] = (middle.x * (1 - s)).toFloat(); matrix[14] = (middle.z * (1 - s)).toFloat()
                engine.transformManager.setTransform(engine.transformManager.getInstance(entity), matrix)
            }
            show(want)
        }

        /** Drawn at [scale] of its height from [foot] up (or down), or not at all; of single pieces, that share of them is set. */
        /** [scale]: how far it has got — of its pieces, or of its height if it is one. [stands]: how much of the height of what is being struck is left. */
        fun place(want: Boolean, scale: Float, foot: Double, stands: Float = 1f) {
            if (want && height != scale) {
                height = scale
                if (seconds > 0f) instance.setParameter("laid", scale * seconds)
            }
            val tall = if (seconds > 0f) stands else scale
            if (want && standing != tall) {
                standing = tall
                val s = tall.coerceAtLeast(0.002f)
                matrix[5] = s
                matrix[13] = (foot * (1 - s)).toFloat()
                engine.transformManager.setTransform(engine.transformManager.getInstance(entity), matrix)
            }
            show(want)
        }

        private fun show(want: Boolean) {
            if (want == shown) return
            shown = want
            if (want) scene.addEntity(entity) else scene.removeEntity(entity)
        }

        fun destroy() {
            if (shown) scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            engine.transformManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
        }
    }

    private val matrix = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }

    private inner class Pieces(val of: BuildSite) {
        private val earth = soil().createInstance()
        val face = soil().createInstance()
        private val strips = instance(StagePlan.Kind.CONCRETE.code, null, of.floorY)
        private val steel = piecewise(STEEL, of.floorY)
        private val timber = piecewise(TIMBER, of.floorY)
        private val hard = piecewise(HARD, of.floorY)
        private val lid = lid().createInstance()
        val soils = listOf(earth, face)
        val works = listOf(strips, steel, timber, hard)
        val ground = Piece(of.ground, earth, NORMAL, casts = false)
        val heap = of.heap?.let { Piece(it, earth, NORMAL, casts = true) }
        val rough = of.rough?.let { Piece(it, earth, NORMAL, casts = true) }
        // The pit and what is in it first, then the lid that keeps everything else out (`BuildSite.mouth`).
        val pit = of.pit?.let { Piece(it, face, FIRST, casts = true) }
        val cages = of.cages?.let { Piece(it, steel, FIRST, casts = true) }
        val footings = of.footings?.let { Piece(it, strips, FIRST, casts = true) }
        val shutters = of.shutters?.let { Piece(it, timber, FIRST, casts = true) }
        val insulation = of.insulation?.let { Piece(it, hard, FIRST, casts = true) }
        val mouth = of.mouth?.let { Piece(it, lid, SECOND, casts = false) }
        val slab = of.slab?.let { Piece(it, strips, NORMAL, casts = true) }
        val all = listOfNotNull(ground, rough, heap, pit, cages, footings, shutters, insulation, mouth, slab)

        init {
            // Seen from the light the near wall of the pit turns its back: it has to shade the floor all the same.
            face.setCullingMode(Material.CullingMode.BACK, Material.CullingMode.NONE)
            for (s in soils) {
                // The material wants every picture it names: the ground's own come from `GroundLayer` before the first frame,
                // the hollows with the first rain (`WetSurfaces`), and the lamps' it never asks for.
                for (name in listOf("earth", "turf", "lay", "land", "basin", "facadeLight")) s.setParameter(name, clumps(), relief)
                s.setParameter("stylize", 0f, 0f, 0f, 0f)
                s.setParameter("postRadius", 0f)
                s.setParameter("frame", of.groundY.toFloat(), 0f, 0.12f, 0.9928f)
            }
        }

        fun destroy() {
            for (p in all) p.destroy()
            for (i in soils + works + lid) engine.destroyMaterialInstance(i)
        }
    }

    private fun lid() = lidMaterial ?: load("materials/mouth.filamat").also { lidMaterial = it }
    private fun soil() = soil ?: load("materials/soil.filamat").also { soil = it }

    private var pieces: Pieces? = null
    /** The bare ground and the pit, for the rain on them. */
    val soils: List<MaterialInstance>? get() = pieces?.soils
    private var painted: PresentationLook? = null
    private var paintedMode: PresentationMode? = null
    private var paintedKey = 0
    private var whiteNow = 0f
    private var frame: SiteFrame? = null
    private var drawn = 0

    /** Whether the earth lies where the garden's lawn would. */
    val coversLawn: Boolean get() = drawn and GROUND != 0

    /**
     * Show the plot as [now] has it. [onGround]: the look lays a ground, so the earth takes its place and the pit has a
     * lid; without one the pit stands alone as a tray. [warm]: everything is drawn a hair high under the ground, so
     * nothing has to be compiled while the site is being dug. [white]: how much snow lies on what the snow itself leaves bare. True when a frame is needed.
     */
    fun site(site: BuildSite?, now: SiteFrame?, state: BuildState?, onGround: Boolean, mode: PresentationMode, look: PresentationLook, white: Float, night: Boolean, warm: Boolean): Boolean {
        val ground = site != null && now != null && onGround && mode.showsScenery && (!now.garden || state?.lawn == false)
        val pit = site != null && now != null && now.open
        val slab = site?.slab != null && now != null && (state != null || !now.garden) && now.slab > 0f
        val wanted = (if (ground) GROUND else 0) or (if (pit) PIT else 0) or (if (slab) SLAB else 0) or (if (warm && onGround) WARM else 0) or (if (onGround) LID else 0)
        val any = ground || pit || slab
        if (!any) {
            if (drawn and (GROUND or PIT or SLAB) == 0) return false
            drawn = 0
            frame = null
            pieces?.let { for (p in it.all) p.place(false, 1f, 0.0) }
            return true
        }
        requireNotNull(site); requireNotNull(now)
        val made = pieces?.takeIf { it.of === site } ?: run {
            pieces?.destroy()
            painted = null
            frame = null
            Pieces(site).also { pieces = it }
        }
        // Asked every frame: nothing is made here while the site stands still.
        val key = if (night) 1 else 0
        val repaint = look !== painted || mode != paintedMode || key != paintedKey
        val whiter = white != whiteNow
        if (repaint || whiter) {
            whiteNow = white
            for (s in made.soils) s.setParameter("snow", white)
        }
        if (!repaint && now == frame && wanted == drawn) return whiter
        if (repaint) {
            painted = look; paintedMode = mode; paintedKey = key
            paint(made, mode, look, night)
        }
        frame = now
        drawn = wanted
        for (s in made.soils) s.setParameter("lawn", now.lawn)
        val depth = now.dug
        made.face.setParameter("trodden", now.trodden)
        val inPit = pit || warm && onGround
        made.ground.place(ground, 1f, 0.0)
        made.rough?.place(ground && (warm || now.rough > 0f), if (warm) 0f else now.rough.let { it * it * (3 - 2 * it) }, site.groundY)
        made.pit?.place(inPit, depth, site.groundY)
        // As high over the ground from the first spade: lower, it and the ground fought for the same pixels (1443).
        made.mouth?.place(pit && onGround && depth > 0f, 1f, site.groundY)
        made.heap?.place(pit && onGround, depth, site.groundY)
        made.cages?.place(inPit && (warm || now.cages > 0f), if (warm) 0f else now.cages, site.floorY)
        made.shutters?.place(inPit && (warm || now.shutters > 0f && now.boarded > 0f), if (warm) 0f else now.shutters, site.floorY, if (warm) 1f else now.boarded)
        made.footings?.place(inPit && (warm || now.strips > 0f), if (warm) 0f else now.strips, site.floorY)
        made.insulation?.place(inPit && (warm || now.insulation > 0f), if (warm) 0f else now.insulation, site.floorY)
        made.slab?.spread(slab, now.slab)
        return true
    }

    private fun paint(p: Pieces, mode: PresentationMode, look: PresentationLook, night: Boolean) {
        val plain = !drawsMaterials(mode)
        // A look that draws no materials gets its own ground's grey, or one a step from its backdrop.
        val tone = look.ground ?: FloatArray(3) { look.background[it] * 1.5f + 0.06f }
        for (s in p.soils) {
            val lawn = com.buildplan.preview.presentation.SceneryPalette.lawnOf(mode, tone)
            s.setParameter("grass", lawn[0], lawn[1], lawn[2], lawn[3])
            s.setParameter("plain", tone[0], tone[1], tone[2], if (plain) 1f else 0f)
            if (mode == PresentationMode.FAIRYTALE) s.setParameter("hue", 1.12f, 1f, 0.86f)
            else if (night) s.setParameter("hue", 2.1f, 2.1f, 2.3f) else s.setParameter("hue", 1f, 1f, 1f)
        }
        val slab = mode.appearanceOf(RenderStyle.CONSTRUCTION, SLAB_PART, null, null)
        for (c in p.works) c.setParameter("plain", slab.red, slab.green, slab.blue, if (plain) 1f else 0f)
    }

    // -----------------------------------------------------------------------

    /** The house alone, before another version of it stands on the same plot. Called while it is still on the card: its primitives get their own surfaces back first. */
    fun undress() {
        for (b in parts.orEmpty()) {
            // Never destroyed while a primitive still draws with it.
            b.entity.bindStage(engine, b.index, null)
            engine.destroyMaterialInstance(b.instance)
        }
        parts = null
        dressed = false
        roomsFor = null
        rooms?.let { engine.destroyTexture(it) }
        rooms = null
        laid?.let { for (w in it.walls) w.destroy() }
        laid = null
        for (f in falsework) f.destroy()
        falsework = emptyList()
        risen = COVERED
    }

    /** Called while the model is still on the card, as [undress] is. */
    fun release() {
        undress()
        pieces?.destroy()
        pieces = null
        painted = null
        frame = null
        drawn = 0
    }

    fun destroy() {
        release()
        clumps?.let { engine.destroyTexture(it) }
        clumps = null
        for (m in listOfNotNull(masonry, bricks, soil, lidMaterial)) engine.destroyMaterial(m)
        masonry = null; bricks = null; soil = null; lidMaterial = null
    }

    companion object {
        /** Above every roof: nothing is raw. */
        private const val COVERED = 1e6f

        /** Codes of `masonry.mat` for what stands only while the foundations are made. */
        private const val TIMBER = 5f
        private const val STEEL = 6f
        private const val HARD = 7f

        private const val GROUND = 1
        private const val PIT = 2
        private const val SLAB = 4
        private const val WARM = 8
        private const val LID = 16

        /** Filament's draw order: 4 is everything's own. */
        private const val FIRST = 0
        private const val SECOND = 1
        private const val NORMAL = 4

        private val SLAB_PART = ScenePart(GeometryPart.SLAB, GeometryPart.SLAB.name, null, 0, 0)

        /** The looks that draw a house of real materials; the studies and the technical looks keep their plain style. */
        fun drawsMaterials(mode: PresentationMode) = when (mode) {
            PresentationMode.COZY, PresentationMode.DUSK, PresentationMode.REALISTIC, PresentationMode.DETAILED,
            PresentationMode.FAIRYTALE, PresentationMode.CINEMATIC -> true
            else -> false
        }
    }
}
