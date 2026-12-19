package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.Scenery
import com.buildplan.preview.presentation.SceneryKind
import com.buildplan.preview.presentation.SceneryPalette
import com.buildplan.preview.presentation.SceneryTone
import com.buildplan.preview.scene.TangentFrames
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
    private val scenery: Scenery,
    private val entities: IntArray,
    private val buffers: List<Pair<VertexBuffer, IndexBuffer>>,
    private val instances: Map<SceneryTone, MaterialInstance>,
) {
    internal fun groundReceivers() = listOfNotNull(instances[SceneryTone.GRASS], instances[SceneryTone.PATH])

    var shown = false
        private set
    private var shownSinceMs = 0L
    private var placedClock = Long.MIN_VALUE
    private var placedAppear = -1.0
    val established get() = shown && placedAppear >= 0.99

    /** The look's colours: the lawn is the look's own ground, the rest the scenery's palette in that look. */
    fun applyLook(mode: PresentationMode, ground: FloatArray, stylize: FloatArray) {
        for ((tone, instance) in instances) {
            val c = SceneryPalette.colourOf(tone, mode, ground)
            instance.setParameter("baseColor", c[0], c[1], c[2], 1f)
            instance.setParameter("roughness", if (tone == SceneryTone.DARK) 0.35f else 0.92f)
            instance.setParameter("metallic", 0f)
            instance.setParameter("reflectance", if (tone == SceneryTone.DARK) 0.5f else 0.2f)
            instance.setParameter("emissive", 0f, 0f, 0f)
            instance.setParameter("pattern", 0f, 0f, 0f, 0f)
            instance.setParameter("stylize", stylize[0], stylize[1], stylize[2], stylize[3])
        }
    }

    /**
     * Show or hide the scenery and put every item where it is at [clockMs] of the house's clock. Shown, it grows in
     * over [APPEAR_MS]. True when anything changed on screen (a frame is needed).
     */
    fun update(engine: Engine, scene: Scene, show: Boolean, clockMs: Long, nowMs: Long): Boolean {
        if (show != shown) {
            shown = show
            if (show) {
                shownSinceMs = nowMs
                placedAppear = -1.0
                place(engine, clockMs, 0.0)
                for (e in entities) scene.addEntity(e)
            } else {
                for (e in entities) scene.removeEntity(e)
            }
            return true
        }
        if (!shown) return false
        val k = ((nowMs - shownSinceMs).toDouble() / APPEAR_MS).coerceIn(0.0, 1.0)
        val appear = 1.0 - (1.0 - k) * (1.0 - k) * (1.0 - k)
        if (appear == placedAppear && clockMs == placedClock) return false
        place(engine, clockMs, appear)
        return true
    }

    private fun place(engine: Engine, clockMs: Long, appear: Double) {
        val tm = engine.transformManager
        val growing = appear != placedAppear
        for ((i, item) in scenery.items.withIndex()) {
            // what stands still is placed only while it grows in
            if (!growing && !item.moves) continue
            tm.setTransform(tm.getInstance(entities[i]), Scenery.matrix(Scenery.placementAt(item, clockMs), appear))
        }
        placedClock = clockMs
        placedAppear = appear
    }

    fun destroy(engine: Engine, scene: Scene) {
        for (e in entities) {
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
        /** How long the scenery takes to grow in once the whole house stands. */
        const val APPEAR_MS = 700L

        fun build(engine: Engine, material: Material, scenery: Scenery): SceneryEntities {
            val instances = SceneryTone.entries.associateWith { material.createInstance() }
            val entities = IntArray(scenery.items.size)
            val buffers = ArrayList<Pair<VertexBuffer, IndexBuffer>>(scenery.items.size)
            for ((i, item) in scenery.items.withIndex()) {
                val vertexCount = item.meshes.sumOf { it.positions.size / 3 }
                val positions = FloatArray(vertexCount * 3)
                val tangents = FloatArray(vertexCount * 4)
                var at = 0
                val lo = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
                val hi = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
                val ranges = ArrayList<Triple<SceneryTone, Int, Int>>(item.meshes.size)
                for (mesh in item.meshes) {
                    val n = mesh.positions.size / 3
                    System.arraycopy(mesh.positions, 0, positions, at * 3, mesh.positions.size)
                    for (v in 0 until n) {
                        val q = TangentFrames.fromNormal(Vec3(mesh.normals[v * 3].toDouble(), mesh.normals[v * 3 + 1].toDouble(), mesh.normals[v * 3 + 2].toDouble()))
                        System.arraycopy(q, 0, tangents, (at + v) * 4, 4)
                        for (a in 0 until 3) {
                            val c = mesh.positions[v * 3 + a]
                            if (c < lo[a]) lo[a] = c
                            if (c > hi[a]) hi[a] = c
                        }
                    }
                    ranges.add(Triple(mesh.tone, at, n))
                    at += n
                }
                val vb = VertexBuffer.Builder()
                    .bufferCount(2)
                    .vertexCount(vertexCount)
                    .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                    .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
                    .build(engine)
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
                // Below grade the rock neither casts onto the lawn nor receives spill from path lights.
                val aboveGrade = item.kind != SceneryKind.CLIFF
                val builder = RenderableManager.Builder(ranges.size).lightChannel(1, aboveGrade)
                    .boundingBox(
                        Box(
                            (lo[0] + hi[0]) / 2f, (lo[1] + hi[1]) / 2f, (lo[2] + hi[2]) / 2f,
                            max((hi[0] - lo[0]) / 2f, 1e-3f), max((hi[1] - lo[1]) / 2f, 1e-3f), max((hi[2] - lo[2]) / 2f, 1e-3f),
                        ),
                    )
                    .culling(true)
                    .castShadows(aboveGrade)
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
