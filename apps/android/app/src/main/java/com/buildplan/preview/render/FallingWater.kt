package com.buildplan.preview.render

import com.buildplan.preview.presentation.Cascades
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.WorldLight
import com.google.android.filament.*

/** What all falling water in the world is drawn with (`water.mat`, `spray.mat`): one light, one clock. */
internal class WaterPaint(private val engine: Engine, pictures: WorldPictures, load: (String) -> Material) {
    private val materials = listOf(load("materials/water.filamat"), load("materials/spray.filamat"))
    val flow: MaterialInstance = materials[0].createInstance()
    val spray: MaterialInstance = materials[1].createInstance()
    private var light: WorldLight? = null
    private var wind = -1f

    init { for (i in listOf(flow, spray)) i.setParameter("water", pictures.water, WORLD_SAMPLER) }

    /** [clock]: the house's own. True when a frame is needed. */
    fun follow(now: WorldLight?, clock: Long): Boolean {
        var changed = false
        if (now != null && now !== light) {
            light = now
            for (i in listOf(flow, spray)) {
                i.setParameter("sunlight", now.sun[0], now.sun[1], now.sun[2])
                i.setParameter("above", now.above[0], now.above[1], now.above[2])
            }
            spray.setParameter("toSun", now.toSun[0], now.toSun[1], now.toSun[2])
            changed = true
        }
        val w = Math.floorMod(clock, IslandSky.PERIOD).toFloat() / IslandSky.PERIOD
        if (w != wind) { wind = w; for (i in listOf(flow, spray)) i.setParameter("wind", w); changed = true }
        return changed
    }

    fun destroy() {
        for (i in listOf(flow, spray)) engine.destroyMaterialInstance(i)
        for (m in materials) engine.destroyMaterial(m)
    }
}

/** The falls of one rock on the card: the water, and over it what bursts and hangs in the air. */
internal class FallingWater(private val engine: Engine, private val scene: Scene, made: Cascades.Mesh, paint: WaterPaint) {
    private inner class Part(vertexCount: Int, indexCount: Int, stride: Int, vertices: java.nio.ByteBuffer, indices: java.nio.ByteBuffer, paint: MaterialInstance, order: Int) {
        val entity = EntityManager.get().create()
        private val points = VertexBuffer.Builder().vertexCount(vertexCount).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, stride)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.FLOAT4, 12, stride)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 28, stride).build(engine)
        private val corners = IndexBuffer.Builder().indexCount(indexCount).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)

        init {
            points.setBufferAt(engine, 0, vertices.duplicate().apply { rewind() })
            corners.setBuffer(engine, indices.duplicate().apply { rewind() })
            RenderableManager.Builder(1).culling(false)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, points, corners, 0, indexCount)
                .material(0, paint).castShadows(false).receiveShadows(false).blendOrder(0, order).build(engine, entity)
            engine.transformManager.create(entity)
        }

        fun destroy() {
            scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            engine.transformManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyVertexBuffer(points)
            engine.destroyIndexBuffer(corners)
        }
    }

    private val parts = listOf(
        Part(made.waterVertices, made.waterCount, Cascades.WATER_STRIDE, made.water, made.waterIndices, paint.flow, 1),
        Part(made.sprayVertices, made.sprayCount, Cascades.SPRAY_STRIDE, made.spray, made.sprayIndices, paint.spray, 2),
    )
    private var shown = false

    fun place(matrix: FloatArray) { val tm = engine.transformManager; for (p in parts) tm.setTransform(tm.getInstance(p.entity), matrix) }
    fun show(want: Boolean) { if (want != shown) { shown = want; for (p in parts) if (want) scene.addEntity(p.entity) else scene.removeEntity(p.entity) } }
    fun destroy() { for (p in parts) p.destroy() }
}
