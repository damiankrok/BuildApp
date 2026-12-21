package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.CloudSea
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.HouseWeather
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.SceneryKind
import com.buildplan.preview.presentation.SeaMesh
import com.buildplan.preview.presentation.SunPhase
import com.buildplan.preview.scene.TangentFrames
import com.google.android.filament.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import kotlin.math.hypot

/**
 * The island's surroundings in the cinematic look: the opaque cloud deck and the rock spires (world geometry,
 * `sea.mat` and `rock.mat`, placed by one transform each), and one transparent batch with the Moon and the two springs
 * (`atmosphere.mat`). Static buffers, uploaded once; a plot change is a transform and a few parameters, the drift a
 * transform per 50 ms of the house's clock. Nothing here faces the camera except the Moon, which lives in the sky.
 */
internal class Atmosphere(
    private val engine: Engine, private val scene: Scene, air: Material, sea: Material, stone: Material,
) {
    private inner class Solid(packed: SeaBuffers.Packed, material: Material) {
        val instance: MaterialInstance = material.createInstance()
        val entity = EntityManager.get().create()
        private val vertices = VertexBuffer.Builder().vertexCount(packed.vertexCount).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, SeaBuffers.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.FLOAT4, 12, SeaBuffers.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 28, SeaBuffers.STRIDE)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine)
        private val indices = IndexBuffer.Builder().indexCount(packed.indexCount)
            .bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
        private val count = packed.indexCount

        init {
            vertices.setBufferAt(engine, 0, packed.vertices.duplicate())
            indices.setBuffer(engine, packed.indices.duplicate())
            val b = packed.box
            RenderableManager.Builder(1).culling(true)
                .boundingBox(Box(b[0], b[1], b[2], b[3], b[4], b[5]))
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, count)
                .material(0, instance).castShadows(false).receiveShadows(false).build(engine, entity)
            engine.transformManager.create(entity)
        }

        /** Draw only the triangles from index [from] on (the spires too close to the island are skipped). */
        fun skip(from: Int) {
            val rm = engine.renderableManager
            rm.setGeometryAt(rm.getInstance(entity), 0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, from, count - from)
        }

        fun place(matrix: FloatArray) {
            val tm = engine.transformManager
            tm.setTransform(tm.getInstance(entity), matrix)
        }

        fun destroy() {
            scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            engine.transformManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyMaterialInstance(instance)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
        }
    }

    private val deck = Solid(SeaBuffers.clouds, sea).also {
        // Thin to the light, but not so thin that the shade loses its blue.
        it.instance.setParameter("thickness", 0.8f)
        it.instance.setParameter("scatter", 0.85f, 0.9f, 1.0f)
        it.instance.setParameter("brightness", 1.35f)
    }
    private val rocks = Solid(SeaBuffers.spires, stone)

    private val instance = air.createInstance()
    private val water = EntityManager.get().create()
    private val waterCount = SeaBuffers.WATER_VERTICES
    private val waterVertices = VertexBuffer.Builder().vertexCount(waterCount).bufferCount(1)
        .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 20)
        .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 12, 20)
        .build(engine)
    private val waterIndices = ModelEntities.buildIndexBuffer(engine, waterCount)

    init {
        waterVertices.setBufferAt(engine, 0, SeaBuffers.water.duplicate())
        RenderableManager.Builder(1).culling(false)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, waterVertices, waterIndices, 0, waterCount)
            .material(0, instance).castShadows(false).receiveShadows(false).blendOrder(0, 0).build(engine, water)
        engine.transformManager.create(water)
    }

    private var showing = false
    private var placed: Garden? = null
    private var sky: HouseWeather? = null
    private var wind = -1f
    private var spin = Double.NaN
    private var origin = Vec3.ZERO
    private var span = 1.0

    /** The deck's mean top in the world and the island's span, metres, while it is shown: what the height fog rests on. */
    var deckTop: FloatArray? = null
        private set

    fun update(garden: Garden?, radius: Double, weather: HouseWeather, clock: Long, now: Long): Boolean {
        var changed = false
        if (garden == null) {
            if (!showing) return false
            showing = false
            deckTop = null
            for (e in listOf(water, deck.entity, rocks.entity)) scene.removeEntity(e)
            return true
        }
        if (placed !== garden) {
            val plot = garden.spec
            val land = garden.scenery
            val cliff = land.items.first { it.kind == SceneryKind.CLIFF }.meshes
            span = IslandSky.span(plot, radius).toDouble()
            val level = CloudSea.level(plot)
            origin = Vec3(land.centreX + plot.offsetX, land.groundY + level, land.centreZ + plot.offsetZ)
            instance.setParameter("island", origin.x.toFloat(), land.groundY.toFloat(), origin.z.toFloat(), span.toFloat())
            instance.setParameter("sea", level.toFloat())
            for (side in listOf(-1, 1)) {
                val p = IslandSky.spring(plot, cliff, side)
                instance.setParameter(if (side > 0) "front" else "rear", p.x.toFloat(), p.y.toFloat(), p.z.toFloat(),
                    (plot.width * (if (side > 0) 0.054 else 0.038)).coerceIn(0.4, 2.1).toFloat())
            }
            rocks.place(CloudSea.anchor(origin.x, origin.y, origin.z, span))
            rocks.instance.setParameter("scale", (0.1 * span).toFloat())
            // A spire never stands inside the island: skip those within its widest reach.
            rocks.skip(CloudSea.spires.firstOutside(hypot(plot.width, plot.depth) * 0.5 / span + 0.3))
            spin = Double.NaN
            deckTop = floatArrayOf(origin.x.toFloat(), origin.y.toFloat(), origin.z.toFloat(), span.toFloat())
            placed = garden
            changed = true
        }
        if (weather != sky) {
            val moon = IslandSky.moon(weather, Instant.ofEpochMilli(now))
            if (moon == null) {
                instance.setParameter("moon", 0f, -1f, 0f, 0f)
                instance.setParameter("solar", 1f, 0f, 0f, 0f)
            } else {
                val m = moon.centre
                val s = moon.light
                instance.setParameter("moon", m[0], m[1], m[2], moon.brightness)
                instance.setParameter("solar", s[0], s[1], s[2], moon.phase)
            }
            when (weather.phase) {
                SunPhase.DAY -> instance.setParameter("weather", 1.02f, 1.05f, 1.09f, 1f)
                SunPhase.DUSK -> instance.setParameter("weather", 1.18f, 0.72f, 0.66f, 1f)
                SunPhase.NIGHT -> instance.setParameter("weather", 0.069f, 0.14f, 0.33f, 1f)
            }
            sky = weather
            changed = true
        }
        val drift = IslandSky.wind(clock)
        if (drift != wind) {
            wind = drift
            instance.setParameter("wind", drift)
            changed = true
        }
        val turn = CloudSea.spin(clock)
        if (turn != spin) {
            spin = turn
            deck.place(CloudSea.anchor(origin.x, origin.y, origin.z, span, turn))
            changed = true
        }
        if (!showing) {
            for (e in listOf(deck.entity, rocks.entity, water)) scene.addEntity(e)
            showing = true
            return true
        }
        return changed
    }

    fun destroy() {
        deck.destroy()
        rocks.destroy()
        scene.removeEntity(water)
        engine.renderableManager.destroy(water)
        engine.transformManager.destroy(water)
        EntityManager.get().destroy(water)
        engine.destroyMaterialInstance(instance)
        engine.destroyVertexBuffer(waterVertices)
        engine.destroyIndexBuffer(waterIndices)
    }
}

/**
 * The GPU bytes of the deck, the spires and the springs' template, packed once and off the UI thread (the cinematic
 * start warms them, `PreviewViewModel.prepareSky`); every renderer that shows the island uploads the same bytes.
 */
internal object SeaBuffers {
    /** Position (3 floats), tangent frame (4 floats), albedo and occlusion (4 bytes). */
    const val STRIDE = 32

    @Volatile private var done = false
    private val started = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Generate and pack everything now, on the calling (background) thread. */
    fun warm() {
        clouds
        spires
        water
        done = true
    }

    /**
     * Whether the bytes are ready. If not, start packing them on a background thread and answer false: the frame
     * loop asks again on the next frame, so a look switched to on the UI thread never waits for the generator.
     */
    fun ready(): Boolean {
        if (done) return true
        if (started.compareAndSet(false, true)) Thread({ warm() }, "cloud-sea").apply { isDaemon = true }.start()
        return false
    }

    class Packed(val vertices: ByteBuffer, val indices: ByteBuffer, val vertexCount: Int, val indexCount: Int, val box: FloatArray)

    val clouds: Packed by lazy { pack(CloudSea.clouds) }
    val spires: Packed by lazy { pack(CloudSea.spires.mesh) }

    private fun pack(mesh: SeaMesh): Packed {
        val n = mesh.vertexCount
        val bytes = ByteBuffer.allocateDirect(n * STRIDE).order(ByteOrder.nativeOrder())
        val lo = FloatArray(3) { Float.MAX_VALUE }
        val hi = FloatArray(3) { -Float.MAX_VALUE }
        for (v in 0 until n) {
            for (a in 0 until 3) {
                val c = mesh.positions[v * 3 + a]
                bytes.putFloat(c)
                if (c < lo[a]) lo[a] = c
                if (c > hi[a]) hi[a] = c
            }
            val q = TangentFrames.fromNormal(Vec3(mesh.normals[v * 3].toDouble(), mesh.normals[v * 3 + 1].toDouble(), mesh.normals[v * 3 + 2].toDouble()))
            for (c in q) bytes.putFloat(c)
            for (c in 0 until 4) bytes.put((mesh.colours[v * 4 + c].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
        }
        bytes.rewind()
        val indices = ByteBuffer.allocateDirect(mesh.indices.size * 4).order(ByteOrder.nativeOrder())
        indices.asIntBuffer().put(mesh.indices)
        indices.rewind()
        val box = FloatArray(6) { if (it < 3) (lo[it] + hi[it]) / 2f else maxOf((hi[it - 3] - lo[it - 3]) / 2f, 1e-3f) }
        return Packed(bytes, indices, n, mesh.indices.size, box)
    }

    /** The Moon's quad, then each spring as a sheet of [ACROSS] × [DOWN] cells. */
    private const val ACROSS = 6
    private const val DOWN = 20
    const val WATER_VERTICES = 6 + 2 * ACROSS * DOWN * 6

    val water: ByteBuffer by lazy {
        val data = ByteBuffer.allocateDirect(WATER_VERTICES * 20).order(ByteOrder.nativeOrder())
        fun put(sx: Float, sy: Float, u: Float, v: Float) { data.putFloat(sx).putFloat(sy).putFloat(3f).putFloat(u).putFloat(v) }
        val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
        for (j in 0..5) data.putFloat(-1f).putFloat(0f).putFloat(0f).putFloat(corners[2 * j]).putFloat(corners[2 * j + 1])
        for (side in floatArrayOf(1f, -1f)) for (row in 0 until DOWN) for (col in 0 until ACROSS) {
            val u0 = -1f + 2f * col / ACROSS; val u1 = -1f + 2f * (col + 1) / ACROSS
            val v0 = 1f - 2f * row / DOWN; val v1 = 1f - 2f * (row + 1) / DOWN
            val seed = if (side > 0) 0.19f else 0.73f
            put(seed, side, u0, v0); put(seed, side, u1, v0); put(seed, side, u1, v1)
            put(seed, side, u0, v0); put(seed, side, u1, v1); put(seed, side, u0, v1)
        }
        check(data.position() == data.capacity())
        data.rewind()
        data
    }
}
