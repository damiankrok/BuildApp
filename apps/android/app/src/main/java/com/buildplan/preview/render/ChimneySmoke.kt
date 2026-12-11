package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.TangentFrames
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
import kotlin.math.sqrt

/**
 * v3.55.3 (OWNER: "może jakiś delikatny dym w wersji realistycznej"): a few soft puffs over each chimney's flue in the
 * looks that show the house as built. Presentation only — no element, no id, nothing a tap can answer, gone in every
 * other look and with the chimney hidden. The schedule ([SmokePlan]) is plain arithmetic, testable on the JVM.
 */
object SmokePlan {
    const val PUFFS = 4
    const val CYCLE_MS = 7000.0
    const val RISE_M = 1.6
    const val DRIFT_M = 0.45
    const val MAX_ALPHA = 0.2f

    /** Puff [i] at [nowMs]: (rise, drift, scale, alpha). Born small and faint at the flue, grows, fades as it rises. */
    fun puffAt(nowMs: Long, i: Int, out: FloatArray = FloatArray(4)): FloatArray {
        val phase = ((nowMs / CYCLE_MS) + i.toDouble() / PUFFS) % 1.0
        val fadeIn = (phase * 6).coerceAtMost(1.0)
        out[0] = (0.12 + RISE_M * phase).toFloat()
        out[1] = (DRIFT_M * phase * phase).toFloat()
        out[2] = (0.12 + 0.38 * phase).toFloat()
        out[3] = (MAX_ALPHA * fadeIn * (1 - phase)).toFloat()
        return out
    }

    /** The flue's top over each chimney of [scene] (render frame): the top centre of its own triangles. */
    fun fluesOf(scene: ModelScene): List<Pair<String, Vec3>> = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.CHIMNEY } && o.hasGeometry }.map { o ->
        val b = o.bounds
        o.id to Vec3((b.min.x + b.max.x) / 2, b.max.y, (b.min.z + b.max.z) / 2)
    }
}

/** The puffs on the GPU: one shared icosahedron, one translucent instance and entity per puff. */
class ChimneySmoke private constructor(
    private val flues: List<Pair<String, Vec3>>,
    private val entities: List<Int>,
    private val instances: List<MaterialInstance>,
    private val vb: VertexBuffer,
    private val ib: IndexBuffer,
) {
    private val active = BooleanArray(flues.size)
    private val phases = Array(SmokePlan.PUFFS) { FloatArray(4) }
    private val matrix = FloatArray(16).apply { this[15] = 1f }
    private var visibility: Set<String>? = null
    private var activeCount = 0
    private var lastMs = 0L

    fun update(engine: Engine, scene: Scene, nowMs: Long, on: Boolean, visible: Set<String>): Boolean {
        val wanted = if (on) visible else null
        var changed = false
        if (visibility !== wanted) {
            visibility = wanted
            for ((i, flue) in flues.withIndex()) {
                val show = wanted?.contains(flue.first) == true
                if (active[i] == show) continue
                active[i] = show
                activeCount += if (show) 1 else -1
                for (j in phases.indices) {
                    val entity = entities[i * SmokePlan.PUFFS + j]
                    if (show) scene.addEntity(entity) else scene.removeEntity(entity)
                }
                changed = true
            }
        }
        if (activeCount == 0 || (!changed && nowMs - lastMs < FRAME_MS)) return changed
        lastMs = nowMs
        val tm = engine.transformManager
        for (j in phases.indices) SmokePlan.puffAt(nowMs, j, phases[j])
        for ((i, flue) in flues.withIndex()) {
            if (!active[i]) continue
            val top = flue.second
            for ((j, phase) in phases.withIndex()) {
                val k = i * SmokePlan.PUFFS + j
                matrix[0] = phase[2]
                matrix[5] = phase[2]
                matrix[10] = phase[2]
                matrix[12] = (top.x + phase[1]).toFloat()
                matrix[13] = (top.y + phase[0]).toFloat()
                matrix[14] = top.z.toFloat()
                tm.setTransform(tm.getInstance(entities[k]), matrix)
                val a = phase[3]
                instances[k].setParameter("baseColor", 0.86f * a, 0.86f * a, 0.88f * a, a)
            }
        }
        return true
    }

    fun destroy(engine: Engine, scene: Scene) {
        for (e in entities) { scene.removeEntity(e); engine.renderableManager.destroy(e); engine.transformManager.destroy(e); EntityManager.get().destroy(e) }
        for (i in instances) engine.destroyMaterialInstance(i)
        engine.destroyVertexBuffer(vb)
        engine.destroyIndexBuffer(ib)
    }

    companion object {
        /** About 20 frames a second while smoke shows: enough to read as drifting, little for the battery. */
        const val FRAME_MS = 50L

        fun build(engine: Engine, modelScene: ModelScene, translucent: Material): ChimneySmoke? {
            val flues = SmokePlan.fluesOf(modelScene)
            if (flues.isEmpty()) return null
            val tris = icosahedron()
            val n = tris.size / 3
            val tangents = FloatArray(n * 4)
            for (t in 0 until n / 3) {
                val o = t * 9
                val c = Vec3((tris[o] + tris[o + 3] + tris[o + 6]).toDouble() / 3, (tris[o + 1] + tris[o + 4] + tris[o + 7]).toDouble() / 3, (tris[o + 2] + tris[o + 5] + tris[o + 8]).toDouble() / 3).normalized()
                val q = TangentFrames.fromNormal(c)
                for (v in 0 until 3) System.arraycopy(q, 0, tangents, (t * 3 + v) * 4, 4)
            }
            val pos = ByteBuffer.allocateDirect(tris.size * 4).order(ByteOrder.nativeOrder()); pos.asFloatBuffer().put(tris); pos.rewind()
            val tan = ByteBuffer.allocateDirect(tangents.size * 4).order(ByteOrder.nativeOrder()); tan.asFloatBuffer().put(tangents); tan.rewind()
            val vb = VertexBuffer.Builder().bufferCount(2).vertexCount(n)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
                .build(engine)
            vb.setBufferAt(engine, 0, pos)
            vb.setBufferAt(engine, 1, tan)
            val idx = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until n) idx.putInt(i)
            idx.rewind()
            val ib = IndexBuffer.Builder().indexCount(n).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
            ib.setBuffer(engine, idx)
            val entities = ArrayList<Int>()
            val instances = ArrayList<MaterialInstance>()
            repeat(flues.size * SmokePlan.PUFFS) {
                val mi = translucent.createInstance()
                mi.setParameter("roughness", 1f)
                mi.setParameter("metallic", 0f)
                mi.setParameter("reflectance", 0.1f)
                mi.setParameter("emissive", 0.05f, 0.05f, 0.05f)
                val e = EntityManager.get().create()
                RenderableManager.Builder(1)
                    .boundingBox(com.google.android.filament.Box(0f, 0f, 0f, 1f, 1f, 1f))
                    .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, n)
                    .material(0, mi)
                    .castShadows(false)
                    .receiveShadows(false)
                    .culling(false)
                    .blendOrder(0, 2)
                    .build(engine, e)
                engine.transformManager.create(e)
                entities.add(e)
                instances.add(mi)
            }
            return ChimneySmoke(flues, entities, instances, vb, ib)
        }

        /** A unit icosahedron, flat triangles (60 vertices). */
        private fun icosahedron(): FloatArray {
            val t = ((1 + sqrt(5.0)) / 2).toFloat()
            val v = listOf(
                floatArrayOf(-1f, t, 0f), floatArrayOf(1f, t, 0f), floatArrayOf(-1f, -t, 0f), floatArrayOf(1f, -t, 0f),
                floatArrayOf(0f, -1f, t), floatArrayOf(0f, 1f, t), floatArrayOf(0f, -1f, -t), floatArrayOf(0f, 1f, -t),
                floatArrayOf(t, 0f, -1f), floatArrayOf(t, 0f, 1f), floatArrayOf(-t, 0f, -1f), floatArrayOf(-t, 0f, 1f),
            ).map { p -> val l = sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]); floatArrayOf(p[0] / l, p[1] / l, p[2] / l) }
            val f = intArrayOf(0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11, 1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8, 3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9, 4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1)
            val out = FloatArray(f.size * 3)
            for ((i, k) in f.withIndex()) System.arraycopy(v[k], 0, out, i * 3, 3)
            return out
        }
    }
}
