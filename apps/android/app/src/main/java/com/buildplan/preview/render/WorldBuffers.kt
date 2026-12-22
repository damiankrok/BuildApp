package com.buildplan.preview.render

import com.buildplan.preview.presentation.CloudSea
import com.buildplan.preview.presentation.FloatingIsland
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.Massifs
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.WorldMesh
import com.buildplan.preview.presentation.WorldTextures
import com.google.android.filament.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One mesh of the island's world as GPU bytes: positions in a buffer of their own (what the binning pass reads), then
 * per vertex the normal with the height of the cloud beside it (4 × 16 bits), the colour with the light that reaches
 * it (4 × 8) and, for leaves, the place in the picture (2 × 16). Its triangles are ordered into parts, each with its
 * own box, so the camera culls what it does not see.
 */
internal class PackedMesh private constructor(
    val positions: ByteBuffer, val attributes: ByteBuffer, val indices: ByteBuffer,
    val vertexCount: Int, val indexCount: Int, val wide: Boolean, val pictured: Boolean, val starts: IntArray, val boxes: Array<FloatArray>,
) {
    val parts get() = boxes.size

    companion object {
        /** The deck's height is stored as a share of this many spans; −1 is "no cloud here". Read by `world.glsl`. */
        const val DECK_RANGE = 1.5f
        fun stride(pictured: Boolean) = if (pictured) 16 else 12

        fun of(mesh: WorldMesh, starts: IntArray = intArrayOf(0, mesh.indices.size), pictured: Boolean = false): PackedMesh {
            val n = mesh.vertexCount
            fun bytes(size: Int) = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
            val positions = bytes(n * 12)
            positions.asFloatBuffer().put(mesh.positions)
            val attributes = bytes(n * stride(pictured))
            fun short(v: Float) = (v.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            for (v in 0 until n) {
                for (c in 0..2) attributes.putShort(short(mesh.normals[v * 3 + c]))
                attributes.putShort(short(mesh.decks[v] / DECK_RANGE))
                for (c in 0..3) attributes.put((mesh.colours[v * 4 + c].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte())
                if (pictured) for (c in 0..1) attributes.putShort((mesh.places[v * 2 + c].coerceIn(0f, 1f) * 65535f + 0.5f).toInt().toShort())
            }
            attributes.rewind()
            val wide = n > 65535
            val indices = bytes(mesh.indices.size * (if (wide) 4 else 2))
            if (wide) indices.asIntBuffer().put(mesh.indices) else { for (i in mesh.indices) indices.putShort(i.toShort()); indices.rewind() }
            val boxes = Array(starts.size - 1) { k ->
                val lo = FloatArray(3) { Float.MAX_VALUE }; val hi = FloatArray(3) { -Float.MAX_VALUE }
                for (i in starts[k] until starts[k + 1]) for (c in 0..2) {
                    val x = mesh.positions[mesh.indices[i] * 3 + c]
                    if (x < lo[c]) lo[c] = x
                    if (x > hi[c]) hi[c] = x
                }
                FloatArray(6) { if (starts[k] == starts[k + 1]) 0f else if (it < 3) (lo[it] + hi[it]) / 2f else maxOf((hi[it - 3] - lo[it - 3]) / 2f, 1e-3f) }
            }
            return PackedMesh(positions, attributes, indices, n, mesh.indices.size, wide, pictured, starts, boxes)
        }
    }
}

/**
 * The bytes shared by every island: the cloud deck, the rocks standing in it and the four pictures. Made once, off the
 * UI thread (`PreviewViewModel.prepareSky`); the generators' own arrays are let go as soon as they are packed.
 */
internal object SeaBuffers {
    @Volatile private var done = false
    private val started = AtomicBoolean(false)

    val clouds: PackedMesh by lazy { PackedMesh.of(CloudSea.clouds, CloudSea.slices) }
    private val groups: Pair<PackedMesh, PackedMesh> by lazy {
        val all = Massifs.all
        clear = all.clear
        PackedMesh.of(all.rock, all.rockStarts) to PackedMesh.of(all.leaves, all.leafStarts, pictured = true)
    }
    val massifs: PackedMesh get() = groups.first
    val woods: PackedMesh get() = groups.second
    /** How far each part of the massifs stands clear of the island's axis, span units. */
    var clear = DoubleArray(0)
        private set

    /** Generate and pack everything now, on the calling (background) thread. */
    fun warm() {
        clouds
        massifs
        CloudSea.release()
        Massifs.release()
        Pictures.warm()
        Pictures.billows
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

    /** The painted pictures, each with its smaller copies. */
    object Pictures {
        class Levels(val size: Int, val levels: List<ByteBuffer>)
        private fun direct(p: WorldTextures.Picture) = Levels(p.size, p.levels.map { ByteBuffer.allocateDirect(it.size).apply { put(it); rewind() } })
        val stone by lazy { direct(WorldTextures.stone()) }
        val leaves by lazy { direct(WorldTextures.leaves()) }
        val water by lazy { direct(WorldTextures.water()) }
        val billows by lazy { direct(WorldTextures.billows()) }
        fun warm() { stone; leaves; water }
    }
}

/** The packed rock, greenery and water of the plots asked for lately: one worker, the newest wish first. */
internal object IslandBuffers {
    class Packed(val rock: PackedMesh, val leaves: PackedMesh, val water: ByteBuffer, val waterIndices: ByteBuffer, val waterVertices: Int, val waterCount: Int)
    private data class Key(val plot: Plot, val span: Float)

    /** The rock is drawn in this many wedges round its middle. */
    private const val WEDGES = 6
    private val kept = LinkedHashMap<Key, Packed>()
    private var wanted: Key? = null
    private var working = false

    /** The island of [plot] if it is ready; otherwise null, and it is being made. Never waits. */
    fun get(plot: Plot, radius: Double): Packed? {
        val key = Key(plot, IslandSky.span(plot, radius))
        synchronized(kept) {
            kept[key]?.let { return it }
            wanted = key
            if (!working) { working = true; Thread({ work() }, "island").apply { isDaemon = true }.start() }
        }
        return null
    }

    /** Begin with the rock of a house that is still loading, so it is there when the house is. */
    fun prepare(house: com.buildplan.preview.scene.ModelScene, savedPlot: String?) {
        if (!house.bounds.isEmpty) get(com.buildplan.preview.presentation.FenceLine(house).decode(savedPlot), house.bounds.radius)
    }

    private fun work() {
        while (true) {
            val key = synchronized(kept) { wanted?.takeIf { it !in kept } ?: run { working = false; return } }
            val made = try { make(key) } catch (t: Throwable) { synchronized(kept) { working = false; wanted = null }; throw t }
            synchronized(kept) {
                kept[key] = made
                while (kept.size > 2) kept.remove(kept.keys.first())
            }
        }
    }

    private fun make(key: Key): Packed {
        SeaBuffers.Pictures.warm()
        val island = FloatingIsland.build(key.plot, key.span)
        fun wedge(x: Float, y: Float, z: Float) =
            (((kotlin.math.atan2(z - island.centreZ, x - island.centreX) / (2 * Math.PI) + 1.0) % 1.0) * WEDGES).toInt()
        val (rock, rocks) = island.rock.ordered(WEDGES, ::wedge)
        val (leaves, sprays) = island.leaves.ordered(WEDGES, ::wedge)
        val sheets = FloatingIsland.sheets(island)
        val water = ByteBuffer.allocateDirect(sheets.vertexCount * WATER_STRIDE).order(ByteOrder.nativeOrder())
        for (v in 0 until sheets.vertexCount) {
            for (c in 0..2) water.putFloat(sheets.positions[v * 3 + c])
            for (c in 0..3) water.putFloat(sheets.colours[v * 4 + c])
        }
        water.rewind()
        val order = ByteBuffer.allocateDirect(sheets.indices.size * 2).order(ByteOrder.nativeOrder())
        for (i in sheets.indices) order.putShort(i.toShort())
        order.rewind()
        return Packed(PackedMesh.of(rock, rocks), PackedMesh.of(leaves, sprays, pictured = true), water, order, sheets.vertexCount, sheets.indices.size)
    }

    const val WATER_STRIDE = 28
}

/** A [PackedMesh] on the GPU: one renderable per part over shared buffers, opaque or cut out, without shadows. */
internal class WorldPart(private val engine: Engine, private val scene: Scene, private val mesh: PackedMesh, instance: MaterialInstance) {
    private val vertices: VertexBuffer = VertexBuffer.Builder().vertexCount(mesh.vertexCount).bufferCount(2).apply {
        val stride = PackedMesh.stride(mesh.pictured)
        attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
        attribute(VertexBuffer.VertexAttribute.CUSTOM0, 1, VertexBuffer.AttributeType.SHORT4, 0, stride).normalized(VertexBuffer.VertexAttribute.CUSTOM0)
        attribute(VertexBuffer.VertexAttribute.COLOR, 1, VertexBuffer.AttributeType.UBYTE4, 8, stride).normalized(VertexBuffer.VertexAttribute.COLOR)
        if (mesh.pictured) attribute(VertexBuffer.VertexAttribute.UV0, 1, VertexBuffer.AttributeType.USHORT2, 12, stride).normalized(VertexBuffer.VertexAttribute.UV0)
    }.build(engine)
    private val indices: IndexBuffer = IndexBuffer.Builder().indexCount(mesh.indexCount)
        .bufferType(if (mesh.wide) IndexBuffer.Builder.IndexType.UINT else IndexBuffer.Builder.IndexType.USHORT).build(engine)
    private val entities = IntArray(mesh.parts)
    private val shown = BooleanArray(mesh.parts)

    init {
        vertices.setBufferAt(engine, 0, mesh.positions.duplicate())
        vertices.setBufferAt(engine, 1, mesh.attributes.duplicate())
        indices.setBuffer(engine, mesh.indices.duplicate())
        for (k in entities.indices) {
            val count = mesh.starts[k + 1] - mesh.starts[k]
            if (count == 0) continue
            val e = EntityManager.get().create()
            val b = mesh.boxes[k]
            RenderableManager.Builder(1).culling(true).boundingBox(Box(b[0], b[1], b[2], b[3], b[4], b[5]))
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, mesh.starts[k], count)
                .material(0, instance).castShadows(false).receiveShadows(false).build(engine, e)
            engine.transformManager.create(e)
            entities[k] = e
        }
    }

    fun place(matrix: FloatArray) {
        val tm = engine.transformManager
        for (e in entities) if (e != 0) tm.setTransform(tm.getInstance(e), matrix)
    }

    /** Put the parts [wanted] says yes to into the scene and take the others out. */
    fun show(wanted: (Int) -> Boolean) {
        for (k in entities.indices) {
            val want = entities[k] != 0 && wanted(k)
            if (want == shown[k]) continue
            shown[k] = want
            if (want) scene.addEntity(entities[k]) else scene.removeEntity(entities[k])
        }
    }

    fun destroy() {
        for (e in entities) if (e != 0) {
            scene.removeEntity(e)
            engine.renderableManager.destroy(e)
            engine.transformManager.destroy(e)
            EntityManager.get().destroy(e)
        }
        engine.destroyVertexBuffer(vertices)
        engine.destroyIndexBuffer(indices)
    }
}

/**
 * The rows to send for one level of a square picture. Filament 1.75.1's Android `Texture.setImage` divides the height it
 * is given by 2^level once more when it sizes the pixels (`uploadCubemapLevel` knows the same fault), so below the
 * first level only single rows come out right.
 */
internal inline fun textureRows(level: Int, side: Int, upload: (Int, Int) -> Unit) {
    val height = if (level == 0) side else 1
    for (y in 0 until side step height) upload(y, height)
}

/** The world's pictures on the GPU, each uploaded when first asked for and shared by all that draws with it. */
internal class WorldPictures(private val engine: Engine) {
    private val made = ArrayList<Texture>()
    val stone: Texture by lazy { upload(SeaBuffers.Pictures.stone) }
    val leaves: Texture by lazy { upload(SeaBuffers.Pictures.leaves) }
    val water: Texture by lazy { upload(SeaBuffers.Pictures.water) }
    val billows: Texture by lazy { upload(SeaBuffers.Pictures.billows) }

    private fun upload(p: SeaBuffers.Pictures.Levels): Texture {
        val whole = p.levels.size == 1
        val texture = Texture.Builder().width(p.size).height(p.size).levels(if (whole) Integer.numberOfTrailingZeros(p.size) + 1 else p.levels.size)
            .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8)
            .usage(if (whole) Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE else Texture.Usage.DEFAULT).build(engine)
        for ((level, pixels) in p.levels.withIndex()) {
            val side = p.size shr level
            textureRows(level, side) { y, height ->
                // A view of these rows alone; the driver keeps it until it has read them.
                val rows = pixels.duplicate().apply { position(y * side * 4).limit((y + height) * side * 4) }.slice()
                texture.setImage(engine, level, 0, y, side, height, Texture.PixelBufferDescriptor(rows, Texture.Format.RGBA, Texture.Type.UBYTE))
            }
        }
        if (whole) texture.generateMipmaps(engine)
        made += texture
        return texture
    }

    fun destroy() {
        for (t in made) engine.destroyTexture(t)
        made.clear()
    }
}

internal val WORLD_SAMPLER = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT)
