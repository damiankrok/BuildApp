package com.buildplan.preview.render

import com.buildplan.preview.presentation.BirdAir
import com.buildplan.preview.presentation.BirdShape
import com.buildplan.preview.presentation.Birds
import com.buildplan.preview.presentation.WorldLight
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

/**
 * The birds on the GPU: one draw a kind, its birds as instances. A frame of them is one array of a few dozen numbers a
 * kind; the wings bend in the vertex stage. A kind that is not here is not in the scene, and the camera culls the rest by
 * the box the flock keeps. They cast no shadow and cannot be picked: a finger scares them by arithmetic of its own.
 */
internal class BirdRenderer(private val engine: Engine, private val scene: Scene, private val load: (String) -> Material) {
    private inner class Kind(val flock: Birds.Flock, material: Material) {
        val instance: MaterialInstance = material.createInstance()
        private val shape = BirdShape.of(flock.kind)
        private val vertices = VertexBuffer.Builder().bufferCount(1).vertexCount(shape.vertexCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, BirdShape.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM1, 0, VertexBuffer.AttributeType.FLOAT3, 12, BirdShape.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.SHORT4, 24, BirdShape.STRIDE).normalized(VertexBuffer.VertexAttribute.CUSTOM0)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 32, BirdShape.STRIDE).normalized(VertexBuffer.VertexAttribute.COLOR)
            .build(engine).also { it.setBufferAt(engine, 0, shape.packed.duplicate()) }
        private val indices = IndexBuffer.Builder().indexCount(shape.indices.size).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine).also { ib ->
            val order = ByteBuffer.allocateDirect(shape.indices.size * 2).order(ByteOrder.nativeOrder())
            order.asShortBuffer().put(shape.indices)
            ib.setBuffer(engine, order)
        }
        private val entity = EntityManager.get().create()
        private val box = Box(0f, 0f, 0f, 1f, 1f, 1f)
        private var shown = false
        private var place: BirdAir? = null

        init {
            instance.setParameter("shoulder", shape.shoulder[0], shape.shoulder[1], shape.shoulder[2], shape.shoulder[3])
            RenderableManager.Builder(1).boundingBox(box).culling(true).castShadows(false).receiveShadows(false)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, shape.indices.size)
                .material(0, instance).instances(flock.kind.most).build(engine, entity)
            engine.transformManager.create(entity)
        }

        fun follow(air: BirdAir, on: Boolean) {
            if (place !== air) {
                place = air
                val tm = engine.transformManager
                tm.setTransform(tm.getInstance(entity), floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, air.centreX, air.groundY, air.centreZ, 1f))
            }
            if (on) {
                instance.setParameter("birds", MaterialInstance.FloatElement.FLOAT4, flock.data, 0, flock.kind.most * Birds.FLOATS / 4)
                val b = flock.box
                box.setCenter(b[0], b[1], b[2]); box.setHalfExtent(b[3], b[4], b[5])
                val rm = engine.renderableManager
                rm.setAxisAlignedBoundingBox(rm.getInstance(entity), box)
            }
            if (on != shown) { shown = on; if (on) scene.addEntity(entity) else scene.removeEntity(entity) }
        }

        fun shine(l: WorldLight) {
            instance.setParameter("toSun", l.toSun[0], l.toSun[1], l.toSun[2])
            instance.setParameter("sunlight", l.sun[0], l.sun[1], l.sun[2])
            instance.setParameter("above", l.above[0], l.above[1], l.above[2])
            instance.setParameter("below", l.below[0], l.below[1], l.below[2])
        }

        fun destroy() {
            if (shown) scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            engine.transformManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyMaterialInstance(instance)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
        }
    }

    private var material: Material? = null
    /** What they are drawn with, made before the first of them comes. */
    fun ahead(): Material = material ?: load("materials/birds.filamat").also { material = it }
    private val kinds = HashMap<Birds.Flock, Kind>()
    private var light: WorldLight? = null
    private var air: BirdAir? = null
    private var any = false

    /** Follow [birds], who have [moved] or not; null takes them out of the picture. True when a frame is needed for it. */
    fun update(birds: Birds?, over: BirdAir?, now: WorldLight?, moved: Boolean): Boolean {
        if (birds == null || over == null) {
            if (!any) return false
            any = false
            air?.let { a -> for (k in kinds.values) k.follow(a, false) }
            return true
        }
        val fresh = moved || over !== air || !any && birds.any
        air = over
        if (!any && !birds.any) return false
        if (now != null && now !== light) { light = now; for (k in kinds.values) k.shine(now) }
        if (!fresh) return false
        for (f in birds.flocks) {
            val k = kinds[f] ?: if (f.drawn == 0) continue else {
                Kind(f, ahead()).also { kinds[f] = it; light?.let(it::shine) }
            }
            k.follow(over, f.drawn > 0)
        }
        any = birds.any
        return true
    }

    fun destroy() {
        for (k in kinds.values) k.destroy()
        kinds.clear()
        material?.let { engine.destroyMaterial(it) }
        material = null
    }
}
