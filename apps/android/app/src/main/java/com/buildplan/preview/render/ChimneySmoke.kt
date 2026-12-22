package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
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

/**
 * v3.55.3 (OWNER: "może jakiś delikatny dym w wersji realistycznej"): a few soft puffs over each chimney's flue in the
 * looks that show the house as built. Presentation only — no element, no id, nothing a tap can answer, gone in every
 * other look and with the chimney hidden. The schedule ([SmokePlan]) is plain arithmetic, testable on the JVM.
 */
object SmokePlan {
    const val PUFFS = 18
    const val CYCLE_MS = 5200.0
    // Vsync is truncated to milliseconds. 16 ms can already be the second 60 Hz frame.
    fun tick(nowMs: Long, slow: Boolean) = ((nowMs + 1L) * (if (slow) 20L else 60L) - 1L) / 1000L
    fun phase(nowMs: Long) = (nowMs % CYCLE_MS / CYCLE_MS).toFloat()

    /** The flue's top over each chimney of [scene] (render frame): the top centre of its own triangles. */
    fun fluesOf(scene: ModelScene): List<Pair<String, Vec3>> = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.CHIMNEY } && o.hasGeometry }.map { o ->
        val b = o.bounds
        o.id to Vec3((b.min.x + b.max.x) / 2, b.max.y, (b.min.z + b.max.z) / 2)
    }
}

/** The puffs on the GPU: a shared particle mesh, one material instance and one entity per flue. */
class ChimneySmoke private constructor(
    private val flues: List<Pair<String, Vec3>>,
    private val entities: List<Int>,
    private val instances: List<MaterialInstance>,
    private val vb: VertexBuffer,
    private val ib: IndexBuffer,
) {
    private val active = BooleanArray(flues.size)
    private var visibility: Set<String>? = null
    private var activeCount = 0
    private var lastTick = -1L

    fun update(scene: Scene, nowMs: Long, on: Boolean, visible: Set<String>, slow: Boolean, resting: Boolean = false): Boolean {
        val wanted = if (on) visible else null
        val changed = visibility !== wanted
        if (changed) {
            visibility = wanted
            for (i in flues.indices) {
                val show = wanted?.contains(flues[i].first) == true
                if (active[i] == show) continue
                active[i] = show
                activeCount += if (show) 1 else -1
                if (show) scene.addEntity(entities[i]) else scene.removeEntity(entities[i])
            }
        }
        // A house left alone rests: its smoke stands as it was and asks for no more frames (1414).
        if (resting && !changed) return false
        // Quantise vsync time rather than waiting 16 ms after a frame (90 / 120 Hz panels).
        val tick = SmokePlan.tick(nowMs,slow)
        if (activeCount == 0 || (!changed && tick == lastTick)) return changed
        lastTick = tick
        val phase = SmokePlan.phase(nowMs)
        for (i in instances.indices) if (active[i]) instances[i].setParameter("phase", phase + (i % 7) * 0.137f)
        return true
    }

    fun destroy(engine: Engine, scene: Scene) {
        for (e in entities) { scene.removeEntity(e); engine.renderableManager.destroy(e); engine.transformManager.destroy(e); EntityManager.get().destroy(e) }
        for (i in instances) engine.destroyMaterialInstance(i)
        engine.destroyVertexBuffer(vb)
        engine.destroyIndexBuffer(ib)
    }

    companion object {
        fun build(engine: Engine, modelScene: ModelScene, material: Material): ChimneySmoke? {
            val flues = SmokePlan.fluesOf(modelScene)
            if (flues.isEmpty()) return null
            val n = 6 * SmokePlan.PUFFS
            val pos = ByteBuffer.allocateDirect(n * 20).order(ByteOrder.nativeOrder())
            val corners = floatArrayOf(-1f,-1f, 1f,-1f, 1f,1f, -1f,-1f, 1f,1f, -1f,1f)
            for (i in 0 until n) {
                val k = i % 6 * 2
                pos.putFloat(0f).putFloat(0f).putFloat((i / 6).toFloat() / SmokePlan.PUFFS)
                    .putFloat(corners[k]).putFloat(corners[k + 1])
            }
            pos.rewind()
            val vb = VertexBuffer.Builder().vertexCount(n).bufferCount(1)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 20)
                .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 12, 20)
                .build(engine)
            vb.setBufferAt(engine, 0, pos)
            val ib = ModelEntities.buildIndexBuffer(engine, n)
            val entities = ArrayList<Int>()
            val instances = ArrayList<MaterialInstance>()
            for ((_, top) in flues) {
                val mi = material.createInstance()
                mi.setParameter("origin", top.x.toFloat(), top.y.toFloat(), top.z.toFloat())
                val e = EntityManager.get().create()
                RenderableManager.Builder(1)
                    .boundingBox(com.google.android.filament.Box(top.x.toFloat(), top.y.toFloat() + 1f, top.z.toFloat(), 2f, 2f, 2f))
                    .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, n)
                    .material(0, mi).castShadows(false).receiveShadows(false).blendOrder(0, 2).build(engine, e)
                engine.transformManager.create(e)
                entities.add(e)
                instances.add(mi)
            }
            return ChimneySmoke(flues, entities, instances, vb, ib)
        }
    }
}
