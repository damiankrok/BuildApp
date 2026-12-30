package com.buildplan.preview.render

import com.buildplan.preview.presentation.DogWay
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.Scenery
import com.buildplan.preview.presentation.SceneryItem
import com.buildplan.preview.presentation.SceneryKind
import com.buildplan.preview.presentation.SceneryPalette
import com.buildplan.preview.presentation.SceneryPlacement
import com.buildplan.preview.presentation.SceneryTone
import com.buildplan.preview.presentation.WayRipple
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * v3.57.0: the scenery round the house on the GPU (`presentation.Scenery`): the base, the path, the plants and the
 * three inhabitants. One renderable per item with a primitive per tone, a transform each, and one material instance
 * per tone for the whole scenery — so a look is a dozen parameter writes and a frame of motion is a transform per
 * moving item. Uploaded once with the model; in the scene only while a look with a ground shows the whole design.
 *
 * Presentation support: none of these entities is in the pick map, so a touch on a tree is a touch on nothing.
 */
class SceneryEntities private constructor(
    private var scenery: Scenery,
    private val entities: IntArray,
    private val buffers: List<Pair<VertexBuffer, IndexBuffer>>,
    private val instances: Map<SceneryTone, MaterialInstance>,
) {
    /** What the lawn is drawn with. */
    internal val lawn get() = instances[SceneryTone.GRASS]
    internal fun groundReceivers() = listOfNotNull(instances[SceneryTone.GRASS], instances[SceneryTone.PATH])

    var shown = false
        private set
    private var placedClock = Long.MIN_VALUE
    /** What the dog has to walk round ([DogWay.solids]). */
    var solids = FloatArray(0)

    private var snow = 0f
    private var share: (Double, Double) -> Float = { _, _ -> 0f }

    /** Snow [depth] metres deep on open ground, of which [share] lies at a place: who walks there sinks in a little, not up to the neck. */
    fun walkOn(depth: Float, share: (Double, Double) -> Float) {
        if (depth == snow) return
        snow = depth
        this.share = share
        placedClock = Long.MIN_VALUE
    }

    private fun placement(item: SceneryItem, clockMs: Long): SceneryPlacement {
        val on = Scenery.placementAt(item, clockMs)
        val at = if (item.kind != SceneryKind.DOG || solids.isEmpty()) on else DogWay.around(item.motion, on, Scenery.placementAt(item, clockMs + 60), scenery.centreX, scenery.centreZ, solids)
        if (!item.moves) return at
        return at.let { if (item.motion is com.buildplan.preview.presentation.SceneryMotion.Mow) it.leaning(scenery.terrain) else it }.copy(y = at.y + scenery.terrain.at(at.x, at.z) + if (snow == 0f) 0.0 else (snow * share(at.x, at.z) * TREAD).toDouble())
    }

    /** The crests over the slabs of the path as they are at [now]; null: they lie still. */
    internal fun ripple(way: WayRipple?, now: Long) {
        ripple(instances[SceneryTone.PATH] ?: return, way, WayRipple.slabs(scenery.path ?: return), now)
    }

    /** The look's colours: the lawn is the look's own ground, the rest the scenery's palette in that look. */
    fun applyLook(mode: PresentationMode, ground: FloatArray, stylize: FloatArray, lawn: FloatArray) {
        for ((tone, instance) in instances) {
            instance.setParameter("stylize", stylize[0], stylize[1], stylize[2], stylize[3])
            if (tone == SceneryTone.GRASS) {
                instance.setParameter("grass", lawn[0], lawn[1], lawn[2], lawn[3])
                continue
            }
            val c = SceneryPalette.colourOf(tone, mode, ground)
            instance.setParameter("baseColor", c[0], c[1], c[2], 1f)
            instance.setParameter("roughness", if (tone == SceneryTone.DARK) 0.35f else 0.92f)
            instance.setParameter("metallic", 0f)
            instance.setParameter("reflectance", if (tone == SceneryTone.DARK) 0.5f else 0.2f)
            instance.setParameter("emissive", 0f, 0f, 0f)
            instance.setParameter("pattern", 0f, 0f, 0f, 0f)
        }
    }

    /** The plot is complete on the first frame, even when the house is still being assembled. */
    fun update(engine: Engine, scene: Scene, show: Boolean, clockMs: Long): Boolean {
        val changed = show != shown
        if (changed) {
            shown = show
            for (e in entities) if (e != 0) { if (show) scene.addEntity(e) else scene.removeEntity(e) }
        }
        if (!show || placedClock == clockMs) return changed
        val tm = engine.transformManager
        for ((i, item) in scenery.items.withIndex()) {
            if (entities[i] == 0 || placedClock != Long.MIN_VALUE && !item.moves) continue
            tm.setTransform(tm.getInstance(entities[i]), Scenery.matrix(placement(item, clockMs), 1.0))
        }
        placedClock = clockMs
        return true
    }

    /** The same shapes on the same plot, some of them standing or walking elsewhere: the house between them has changed. */
    internal fun adopt(next: Scenery) {
        scenery = next
        placedClock = Long.MIN_VALUE
    }

    private var limit: Set<SceneryKind>? = null
    private var limitShown = false

    /** On a building site only [kinds] stand (null: everything); called after [update]. True when anything changed. */
    fun limit(scene: Scene, kinds: Set<SceneryKind>?): Boolean {
        if (limit == kinds && (limitShown == shown || kinds == null)) { limitShown = shown; return false }
        limit = kinds
        limitShown = shown
        if (shown) for ((i, e) in entities.withIndex()) if (e != 0) {
            if (kinds == null || scenery.items[i].kind in kinds) scene.addEntity(e) else scene.removeEntity(e)
        }
        return true
    }

    fun destroy(engine: Engine, scene: Scene) {
        for (e in entities) {
            if (e == 0) continue
            scene.removeEntity(e)
            engine.renderableManager.destroy(e)
            engine.transformManager.destroy(e)
            EntityManager.get().destroy(e)
        }
        for ((vb, ib) in buffers) {
            engine.destroyVertexBuffer(vb)
            engine.destroyIndexBuffer(ib)
        }
        for (instance in instances.values) engine.destroyMaterialInstance(instance)
    }

    companion object {
        /** How much of the snow's depth carries a foot. */
        private const val TREAD = 0.72

        /** [lawn]: the grass has a material of its own (`GroundLayer`). [paving]: the slabs of the path hop one by one ([WayRipple]). */
        fun build(engine: Engine, material: Material, lawn: Material, paving: Material, scenery: Scenery): SceneryEntities {
            val instances = SceneryTone.entries.associateWith { (when (it) { SceneryTone.GRASS -> lawn; SceneryTone.PATH -> paving; else -> material }).createInstance() }
            val entities = IntArray(scenery.items.size)
            val buffers = ArrayList<Pair<VertexBuffer, IndexBuffer>>(scenery.items.size)
            for ((i, item) in scenery.items.withIndex()) {
                val vertexCount = item.meshes.sumOf { it.positions.size / 3 }
                // The rock under the lawn has a mesh and a material of its own (`IslandRock`).
                if (vertexCount == 0) continue
                val positions = FloatArray(vertexCount * 3)
                val tangents = FloatArray(vertexCount * 4)
                var at = 0
                val lo = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
                val hi = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
                val ranges = ArrayList<Triple<SceneryTone, Int, Int>>(item.meshes.size)
                for (mesh in item.meshes) {
                    val n = mesh.positions.size / 3
                    System.arraycopy(mesh.positions, 0, positions, at * 3, mesh.positions.size)
                    System.arraycopy(mesh.tangents, 0, tangents, at * 4, n * 4)
                    for (v in 0 until n) {
                        for (a in 0 until 3) {
                            val c = mesh.positions[v * 3 + a]
                            if (c < lo[a]) lo[a] = c
                            if (c > hi[a]) hi[a] = c
                        }
                    }
                    ranges.add(Triple(mesh.tone, at, n))
                    at += n
                }
                val slabs = scenery.path?.takeIf { item.kind == SceneryKind.PATH }?.let { axis -> WayRipple.slabs(item.meshes.single(), axis) }
                val vb = VertexBuffer.Builder()
                    .bufferCount(if (slabs == null) 2 else 3)
                    .vertexCount(vertexCount)
                    .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                    .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
                    .also { if (slabs != null) it.attribute(VertexBuffer.VertexAttribute.CUSTOM0, 2, VertexBuffer.AttributeType.FLOAT4, 0, 16) }
                    .build(engine)
                if (slabs != null) vb.setBufferAt(engine, 2, floats(slabs))
                vb.setBufferAt(engine, 0, floats(positions))
                vb.setBufferAt(engine, 1, floats(tangents))
                val indexBytes = ByteBuffer.allocateDirect(vertexCount * 4).order(ByteOrder.nativeOrder())
                val ints = indexBytes.asIntBuffer()
                for (v in 0 until vertexCount) ints.put(v)
                indexBytes.rewind()
                val ib = IndexBuffer.Builder().indexCount(vertexCount).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
                ib.setBuffer(engine, indexBytes)
                buffers.add(vb to ib)

                val entity = EntityManager.get().create()
                val builder = RenderableManager.Builder(ranges.size).lightChannel(1, true)
                    .boundingBox(
                        Box(
                            (lo[0] + hi[0]) / 2f, (lo[1] + hi[1]) / 2f, (lo[2] + hi[2]) / 2f,
                            max((hi[0] - lo[0]) / 2f, 1e-3f), max((hi[1] - lo[1]) / 2f, 1e-3f), max((hi[2] - lo[2]) / 2f, 1e-3f),
                        ),
                    )
                    .culling(true)
                    .castShadows(true)
                    .receiveShadows(true)
                for ((slot, range) in ranges.withIndex()) {
                    builder.geometry(slot, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, range.second, range.third)
                    builder.material(slot, instances.getValue(range.first))
                }
                builder.build(engine, entity)
                engine.transformManager.create(entity)
                entities[i] = entity
            }
            return SceneryEntities(scenery, entities, buffers, instances)
        }

        private fun floats(values: FloatArray): ByteBuffer {
            val buffer = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
            buffer.asFloatBuffer().put(values)
            buffer.rewind()
            return buffer
        }
    }
}
