package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.GroundMap
import com.buildplan.preview.presentation.GroundTextures
import com.buildplan.preview.presentation.MowerRoute
import com.buildplan.preview.presentation.PlantBed
import com.buildplan.preview.presentation.SiteTextures
import com.buildplan.preview.presentation.Turf
import com.google.android.filament.Box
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
import kotlin.math.hypot
import kotlin.math.max

/**
 * OWNER (1418): the ground of the plot. The pictures the lawn and the building site are painted from
 * (`presentation.GroundTextures`, once), the one of what happened to this plot (`presentation.GroundMap`, a garden),
 * and the grass that stands on the lawn (`presentation.Turf`): the lawn itself, blade by blade (OWNER, 1433), a field of
 * tufts round the eye when it is near, and the
 * uncut grass at walls, posts and the brow. All of it is made off this thread; a settled frame writes nothing but the
 * wind's clock, and that only while there is a blade to see.
 */
internal class GroundLayer(private val engine: Engine, private val scene: Scene, load: (String) -> Material) {
    /** The lawn itself is a part of the scenery (`SceneryEntities`); its material is this one. */
    val lawn: Material = load("materials/lawn.filamat")
    private val near: Material = load("materials/blades.filamat")
    private val edge: Material = load("materials/fringe.filamat")
    private val whole: Material = load("materials/meadow.filamat")
    val materials get() = listOf(lawn, near, edge, whole)

    private val tiled = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT).also { it.anisotropy = 4f }
    private val plain = TextureSampler(TextureSampler.MinFilter.LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE)

    /** Level ground no one has walked on, until a garden says otherwise. */
    private val none = texture(1, ByteBuffer.allocateDirect(4).apply { put(0).put(0).put(-1).put((GroundMap.LEVEL * 255).toInt().toByte()); rewind() }, false)
    private var earth: Texture? = null
    private var turf: Texture? = null
    private var grows: Texture? = null
    private var land: Texture? = null
    private var lie: Texture? = null
    /** Level ground, until a garden says how it lies. */
    private val even = heights(1, FloatArray(1))

    private val nearPaint = near.createInstance()
    private val edgePaint = edge.createInstance()
    private val wholePaint = whole.createInstance()
    /** What stands takes the light of the fence's posts and the wet as the lawn does. */
    private val standing = listOf(nearPaint, edgePaint, wholePaint)

    private var garden: Garden? = null
    private var lots: GardenRenderer? = null
    private var painted: List<MaterialInstance> = emptyList()
    private var tufts: Stand? = null
    private var fringe: Stand? = null
    private var meadow: Meadow? = null
    /** How much of the meadow stands, and with how much of its detail (1 all, less on a warm phone). */
    private var grass = -1f
    var detail = 1.0
        set(value) { if (field != value) { field = value; height = Float.NaN } }
    private var round: Stand? = null
    private var makingRound: Later<Turf.Blades>? = null
    private var roundOf: PlantBed? = null

    private var grown = false
    private var focus = FloatArray(4)
    private var height = 0f
    private var off = Float.MAX_VALUE
    private var film = -1f
    private var windMs = Long.MIN_VALUE
    private var windy = -1f
    private var gusts = 0.0
    /** How much of the field, and of the fringe, stands. */
    private var reach = -1f
    private var stand = -1f

    init {
        for (m in listOf(near, whole)) m.setDefaultParameter("lie", even, plain)
        for (m in listOf(lawn, near, edge, whole)) { m.setDefaultParameter("land", none, plain); m.setDefaultParameter("lay", none, plain); m.setDefaultParameter("facadeLight", none, plain) }
        lawn.setDefaultParameter("basin", none, plain)
        lawn.setDefaultParameter("under", 0f, FADE_M, FAR_M)
        lawn.setDefaultParameter("earth", none, plain)
        lawn.setDefaultParameter("turf", none, plain)
        for (i in standing) forget(i)
    }

    private fun texture(size: Int, pixels: ByteBuffer, levels: Boolean): Texture = Texture.Builder().width(size).height(size)
        .levels(if (levels) Integer.numberOfTrailingZeros(size) + 1 else 1).sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8)
        .usage(if (levels) Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE else Texture.Usage.DEFAULT).build(engine).also {
            it.setImage(engine, 0, Texture.PixelBufferDescriptor(pixels.duplicate(), Texture.Format.RGBA, Texture.Type.UBYTE))
            if (levels) it.generateMipmaps(engine)
        }

    /** Where the mower has been: how high the grass stands again. */
    private val mown = Texture.Builder().width(MowerRoute.CUT).height(MowerRoute.CUT).levels(1).sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.R8).build(engine)
    private val swath = Array(3) { ByteBuffer.allocateDirect(MowerRoute.CUT * MowerRoute.CUT) }
    private var swathAt = 0
    private var mownBy: MowerRoute? = null
    private var mownMs = Long.MIN_VALUE

    /** The mower is out at [clockMs] of the house's clock, or there is none (null). True when a frame is needed. */
    fun mow(clockMs: Long?): Boolean {
        val route = garden?.scenery?.mower?.route.takeIf { clockMs != null }
        if (grass <= 0f) return false
        if (row >= MowerRoute.CUT || route !== mownBy) {
            if (mownMs != Long.MIN_VALUE && route === mownBy && (route == null || (clockMs ?: 0L) - mownMs in 0 until MOW_MS)) return false
            mownBy = route
            mownMs = clockMs ?: 0L
            swathAt++
            row = 0
        }
        // A strip of the picture a frame: all of it at once, four times a second, was a frame late each time (OWNER, 1443).
        val into = swath[swathAt % swath.size]
        if (route == null) { into.duplicate().apply { rewind() }.put(GROWN); row = MowerRoute.CUT }
        else { route.cut(mownMs, into, row * MowerRoute.CUT, (row + MOW_ROWS) * MowerRoute.CUT); row += MOW_ROWS }
        if (row < MowerRoute.CUT) return false
        mown.setImage(engine, 0, Texture.PixelBufferDescriptor(into.duplicate().apply { rewind() }, Texture.Format.R, Texture.Type.UBYTE, 1))
        return true
    }

    private var row = MowerRoute.CUT

    init {
        mown.setImage(engine, 0, Texture.PixelBufferDescriptor(ByteBuffer.allocateDirect(GROWN.size).put(GROWN).apply { rewind() }, Texture.Format.R, Texture.Type.UBYTE, 1))
        for (i in listOf(whole.defaultInstance, wholePaint)) i.setParameter("mown", mown, plain)
    }

    private fun heights(size: Int, metres: FloatArray): Texture = Texture.Builder().width(size).height(size).levels(1).sampler(Texture.Sampler.SAMPLER_2D)
        .format(Texture.InternalFormat.R16F).build(engine).also {
            val bytes = ByteBuffer.allocateDirect(metres.size * 4).order(java.nio.ByteOrder.nativeOrder())
            for (m in metres) bytes.putFloat(m)
            bytes.rewind()
            it.setImage(engine, 0, Texture.PixelBufferDescriptor(bytes, Texture.Format.R, Texture.Type.FLOAT))
        }

    private fun picture(p: SiteTextures.Picture) = texture(p.size, p.pixels, true)

    private fun forget(i: MaterialInstance) {
        i.setParameter("land", none, plain)
        if (i !== edgePaint) i.setParameter("lie", even, plain)
        i.setParameter("facadeLight", none, plain)
        i.setParameter("postRadius", 0f)
        i.setParameter("reach", 0f, 0f, GONE_M, WHOLE_M)
    }

    /**
     * The ground belongs to [next] now: [lawns] and [soils] are the instances it is drawn with. Asked every frame, does
     * something only when one of them is another. True when a frame is needed.
     */
    fun follow(next: Garden?, lot: GardenRenderer?, lawns: MaterialInstance?, soils: List<MaterialInstance>): Boolean {
        val same = next === garden && lot === lots && painted.size == soils.size + (if (lawns == null) 0 else 1) &&
            (lawns == null || painted[0] === lawns) && soils.indices.all { painted[painted.size - soils.size + it] === soils[it] }
        if (same || next == null) return false
        val map = next.land
        var old: Texture? = null
        if (next !== garden) {
            old = land
            land = map?.let { m -> ByteBuffer.allocateDirect(m.pixels.size).run { put(m.pixels); rewind(); texture(GroundMap.SIZE, this, false) } }
            val was = lie
            lie = map?.let { m -> heights(LIE, next.scenery.terrain.picture(m.west.toDouble(), m.rear.toDouble(), 1.0 / m.du, 1.0 / m.dv, LIE)) }
            for (i in standing) if (i !== edgePaint) i.setParameter("lie", lie ?: even, plain)
            meadow?.destroy()
            meadow = map?.let { Meadow(it, next.scenery.groundY) }
            was?.let(engine::destroyTexture)
            val bed = garden?.plants
            fringe?.destroy()
            fringe = next.fringe?.let { Stand(it, edgePaint, 1) }
            if (bed !== next.plants) roundOf = null
            garden = next
            for (i in standing) lay(i, map)
        }
        if (lot !== lots) { lots = lot; lot?.light(standing) }
        val soil = earth ?: picture(GroundTextures.earth).also { earth = it }
        val blades = turf ?: picture(GroundTextures.turf).also { turf = it }
        val growth = grows ?: picture(GroundTextures.lay).also { grows = it; for (i in standing) i.setParameter("lay", it, tiled) }
        painted = listOfNotNull(lawns) + soils
        for (i in painted) {
            lay(i, map)
            i.setParameter("earth", soil, tiled)
            i.setParameter("turf", blades, tiled)
            i.setParameter("lay", growth, tiled)
        }
        old?.let(engine::destroyTexture)
        off = Float.MAX_VALUE
        grass = -1f
        return true
    }

    private fun lay(i: MaterialInstance, map: GroundMap?) {
        i.setParameter("land", land ?: none, plain)
        if (map == null) return
        i.setParameter("landPlan", map.west, map.rear, map.du, map.dv)
        if (i !in standing) i.setParameter("lane", map.laneX, map.laneZ)
    }

    /** The colour of the lawn in this look (`SceneryPalette.lawnOf`): blades stand only on a lawn that is drawn as one. */
    fun applyLook(colour: FloatArray) {
        for (i in standing) i.setParameter("grass", colour[0], colour[1], colour[2], colour[3])
        grown = colour[3] >= 0.99f
        off = Float.MAX_VALUE
    }

    /** Where the eye is and which way it looks. Called with every new camera. */
    fun look(eye: Vec3, target: Vec3) {
        val d = target - eye
        val l = d.length.coerceAtLeast(1e-6)
        val x = eye.x.toFloat(); val z = eye.z.toFloat(); val ax = (d.x / l).toFloat(); val az = (d.z / l).toFloat()
        if (focus[0] == x && focus[1] == z && focus[2] == ax && focus[3] == az && height == eye.y.toFloat()) return
        focus[0] = x; focus[1] = z; focus[2] = ax; focus[3] = az; height = eye.y.toFloat()
        nearPaint.setParameter("focus", x, z, ax, az)
        meadow?.look(eye)
        off = Float.MAX_VALUE
    }

    /**
     * The standing grass. [show]: the lawn is in the scene. [snow]: metres of snow on open ground, [wet] the film of
     * rain on what is bare. [clockMs] is null on a frame the wind sits out. True when a frame is needed.
     */
    fun update(show: Boolean, snow: Float, wet: Float, wind: Float, clockMs: Long?): Boolean {
        val lot = garden
        val want = show && grown && lot != null
        val ground = lot?.scenery?.groundY?.toFloat() ?: 0f
        // The first snow lies between the blades, a hand of it covers them.
        val bare = (1f - snow / 0.11f).coerceIn(0f, 1f)
        var changed = false
        if (off == Float.MAX_VALUE && lot != null) {
            val s = lot.scenery; val p = lot.spec.land
            val dx = max(max(s.centreX - p.west - focus[0], focus[0] - s.centreX - p.east), 0.0)
            val dz = max(max(s.centreZ - p.rear - focus[1], focus[1] - s.centreZ - p.front), 0.0)
            off = hypot(hypot(dx, dz), (height - ground).toDouble()).toFloat()
        }
        val close = want && off < NEAR_M && bare > 0f
        val along = want && off < GONE_M && bare > 0f
        // Gone before it is taken away: the field sinks into the lawn as the eye rises.
        val rise = if (close) bare * (1f - ((off - NEAR_M * 0.55f) / (NEAR_M * 0.45f)).coerceIn(0f, 1f)) else 0f
        if (rise != reach) {
            reach = rise
            nearPaint.setParameter("reach", rise, ground, GONE_M, WHOLE_M)
            changed = close
        }
        if (along && bare != stand) {
            stand = bare
            edgePaint.setParameter("reach", bare, ground, GONE_M, WHOLE_M)
            changed = true
        }
        val stands = want && off < FAR_M && bare > 0f
        val much = if (stands) bare else 0f
        if (much != grass) {
            grass = much
            wholePaint.setParameter("reach", much, ground, FAR_M, FADE_M)
            // The painted lawn is what lies between the blades then: deeper, in their shade.
            for (i in painted) if (i.material === lawn) i.setParameter("under", much, FADE_M, FAR_M)
            changed = true
        }
        if (close && tufts == null) tufts = Stand(Turf.tuft, nearPaint, Turf.NEAR_TUFTS)
        if (along) {
            val bed = lot?.plants
            if (bed != null && lot != null && bed !== roundOf) {
                roundOf = bed
                makingRound?.drop()
                val s = lot.scenery
                makingRound = Later { Turf.round(bed, s.centreX, s.groundY, s.centreZ, s.terrain) }
            }
            makingRound?.get()?.let { made -> makingRound = null; round?.destroy(); round = Stand(made, edgePaint, 1); changed = true }
        }
        changed = (meadow?.show(stands) ?: false) or (tufts?.show(close) ?: false) or (fringe?.show(along) ?: false) or (round?.show(along) ?: false) or changed
        if (!along && !stands) return changed
        if (wet != film) { film = wet; for (i in standing) i.setParameter("film", wet); changed = true }
        if (clockMs != null && clockMs != windMs || wind != windy) {
            // The gusts come on from where they were, however the wind turns meanwhile.
            if (clockMs != null && windMs != Long.MIN_VALUE) gusts = (gusts + ((clockMs - windMs).coerceIn(0L, 200L) / 1000.0) * (0.10 + 0.95 * wind)) % 512.0
            windMs = clockMs ?: windMs; windy = wind
            val t = (windMs.coerceAtLeast(0L) % WIND_LOOP_MS) / 1000f
            for (i in standing) i.setParameter("wind", t, 0.12f + 1.45f * wind, gusts.toFloat())
            changed = true
        }
        return changed
    }

    /** The lawn blade by blade: one metre of them, laid out over the plot in squares the card can leave out when they are not in view. */
    private inner class Meadow(map: GroundMap, private val groundY: Double) {
        private inner class Field(val x: Double, val z: Double) {
            val entity = EntityManager.get().create()
            var blades = 0
        }
        private val made = Turf.metre
        private val vertices: VertexBuffer
        private val indices: IndexBuffer
        private val fields = Turf.fields(map).map { (x, z) -> Field(x, z) }
        private var shown = false

        init {
            val stride = Turf.stride(true)
            vertices = VertexBuffer.Builder().vertexCount(made.vertexCount).bufferCount(1)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, stride)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, stride).normalized(VertexBuffer.VertexAttribute.TANGENTS)
                .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.USHORT2, 20, stride).normalized(VertexBuffer.VertexAttribute.UV0)
                .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.FLOAT3, 24, stride).build(engine)
            vertices.setBufferAt(engine, 0, made.vertices.duplicate())
            indices = IndexBuffer.Builder().indexCount(made.indexCount).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
            indices.setBuffer(engine, made.indices.duplicate())
            val side = Turf.FIELD.toFloat()
            for (f in fields) {
                RenderableManager.Builder(1).lightChannel(1, true).castShadows(false).receiveShadows(true).culling(true).instances(Turf.FIELD * Turf.FIELD)
                    .boundingBox(Box(side / 2, 0f, side / 2, side / 2 + 0.2f, 3f, side / 2 + 0.2f))
                    .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, made.indexCount)
                    .material(0, wholePaint).build(engine, f.entity)
                f.blades = Turf.METRE_BLADES
                engine.transformManager.create(f.entity)
                engine.transformManager.setTransform(engine.transformManager.getInstance(f.entity),
                    floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, f.x.toFloat(), groundY.toFloat(), f.z.toFloat(), 1f))
            }
        }

        /** Each square as many blades as its nearest corner asks for. */
        fun look(eye: Vec3) {
            for (f in fields) {
                val dx = max(max(f.x - eye.x, eye.x - f.x - Turf.FIELD), 0.0); val dz = max(max(f.z - eye.z, eye.z - f.z - Turf.FIELD), 0.0)
                val away = hypot(hypot(dx, dz), max(0.0, eye.y - groundY - 1.0))
                val n = kotlin.math.ceil(Turf.METRE_BLADES * Turf.share(away) * detail / 4).toInt() * 4
                if (n == f.blades) continue
                f.blades = n
                val at = engine.renderableManager.getInstance(f.entity)
                engine.renderableManager.setGeometryAt(at, 0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, n.coerceAtMost(Turf.METRE_BLADES) * Turf.METRE_BLADE_INDICES)
            }
        }

        fun show(want: Boolean): Boolean {
            if (want == shown) return false
            shown = want
            for (f in fields) if (want) scene.addEntity(f.entity) else scene.removeEntity(f.entity)
            return fields.isNotEmpty()
        }

        fun destroy() {
            show(false)
            for (f in fields) { engine.renderableManager.destroy(f.entity); engine.transformManager.destroy(f.entity); EntityManager.get().destroy(f.entity) }
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
        }
    }

    /** One mesh of blades. The field round the eye has no place of its own, so nothing asks whether it is in view. */
    private inner class Stand(blades: Turf.Blades, paint: MaterialInstance, copies: Int) {
        private val entity = EntityManager.get().create()
        private val empty = blades.indexCount == 0
        private val vertices: VertexBuffer
        private val indices: IndexBuffer
        private var shown = false

        init {
            val stride = Turf.stride(blades.rooted)
            vertices = VertexBuffer.Builder().vertexCount(max(1, blades.vertexCount)).bufferCount(1)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, stride)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, stride).normalized(VertexBuffer.VertexAttribute.TANGENTS)
                .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.USHORT2, 20, stride).normalized(VertexBuffer.VertexAttribute.UV0)
                .also { if (blades.rooted) it.attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.FLOAT3, 24, stride) }.build(engine)
            vertices.setBufferAt(engine, 0, blades.vertices.duplicate())
            indices = IndexBuffer.Builder().indexCount(max(1, blades.indexCount)).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
            indices.setBuffer(engine, blades.indices.duplicate())
            if (!empty) {
                val l = blades.low; val h = blades.high
                RenderableManager.Builder(1).lightChannel(1, true).castShadows(false).receiveShadows(true).culling(copies == 1).instances(copies)
                    .boundingBox(Box((l[0] + h[0]) / 2, (l[1] + h[1]) / 2, (l[2] + h[2]) / 2, (h[0] - l[0]) / 2 + 0.05f, (h[1] - l[1]) / 2 + 0.05f, (h[2] - l[2]) / 2 + 0.05f))
                    .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, blades.indexCount)
                    .material(0, paint).build(engine, entity)
            }
        }

        fun show(want: Boolean): Boolean {
            if (want == shown || empty) return false
            shown = want
            if (want) scene.addEntity(entity) else scene.removeEntity(entity)
            return true
        }

        fun destroy() {
            show(false)
            engine.renderableManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
        }
    }

    /** Before the garden and the instances it is drawn with go: nothing of theirs is held any more. */
    fun clear() {
        for (i in standing) forget(i)
        fringe?.destroy(); round?.destroy()
        fringe = null; round = null
        meadow?.destroy()
        meadow = null
        makingRound?.drop()
        makingRound = null; roundOf = null
        tufts?.show(false)
        garden = null; lots = null; painted = emptyList()
        land?.let(engine::destroyTexture)
        land = null
        lie?.let(engine::destroyTexture)
        lie = null
        reach = -1f; stand = -1f; film = -1f; grass = -1f
        off = Float.MAX_VALUE
    }

    fun destroy() {
        clear()
        tufts?.destroy()
        for (i in standing) engine.destroyMaterialInstance(i)
        for (m in listOf(lawn, near, edge, whole)) engine.destroyMaterial(m)
        for (t in listOfNotNull(earth, turf, grows, none, even, mown)) engine.destroyTexture(t)
    }

    private companion object {
        /** From how far no single blade can be told any more: the fringe is whole up to [WHOLE_M] and gone at [GONE_M], metres; the field round the eye much sooner. */
        const val GONE_M = 34f
        const val WHOLE_M = 20f
        const val NEAR_M = 9f
        /** The lawn itself goes over into the painted one from [FADE_M] on, and is all paint at [FAR_M]. */
        const val FADE_M = 46f
        private const val MOW_MS = 250L
        private const val MOW_ROWS = MowerRoute.CUT / 8
        private val GROWN = ByteArray(MowerRoute.CUT * MowerRoute.CUT) { -1 }
        const val FAR_M = 66f
        /** Texels of the heights along one side of the plot. */
        const val LIE = 160
        /** The plants' own (`PlantLayer`): every wave comes round in it. */
        const val WIND_LOOP_MS = 628_319L
    }
}
