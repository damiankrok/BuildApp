package com.buildplan.preview.render

import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.HouseWeather
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.SunPhase
import com.google.android.filament.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant

/** One draw for the moon and two layers of depth-tested clouds. No shadow maps or render targets. */
internal class Atmosphere(private val engine: Engine, private val scene: Scene, material: Material) {
    private val instance = material.createInstance()
    private val entity = EntityManager.get().create()
    private val vertices: VertexBuffer
    private val indices: IndexBuffer
    private var showing = false
    private var placed: Garden? = null
    private var sky: HouseWeather? = null
    private var wind = -1f

    init {
        val n = 6 * (IslandSky.CLOUDS + 1)
        val data = ByteBuffer.allocateDirect(n * 20).order(ByteOrder.nativeOrder())
        val corners = floatArrayOf(-1f,-1f, 1f,-1f, 1f,1f, -1f,-1f, 1f,1f, -1f,1f)
        for (i in -1 until IslandSky.CLOUDS) {
            val seed = if (i < 0) -1f else (0.06f + i * 0.618034f) % 1f
            val offset = ((i * 3 + 2) % 7 - 3) * 0.34f
            val layer = if (i >= IslandSky.CLOUDS / 2) 1f else 0f
            for (j in 0..5) data.putFloat(seed).putFloat(offset).putFloat(layer)
                .putFloat(corners[2*j]).putFloat(corners[2*j+1])
        }
        data.rewind()
        vertices = VertexBuffer.Builder().vertexCount(n).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 20)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 12, 20)
            .build(engine)
        vertices.setBufferAt(engine, 0, data)
        indices = ModelEntities.buildIndexBuffer(engine, n)
        RenderableManager.Builder(1).culling(false)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, n)
            .material(0, instance).castShadows(false).receiveShadows(false).blendOrder(0, 0).build(engine, entity)
        engine.transformManager.create(entity)
    }

    fun update(garden: Garden?, radius: Double, weather: HouseWeather, clock: Long, now: Long): Boolean {
        var changed = false
        if (garden == null) {
            if (!showing) return false
            showing = false
            scene.removeEntity(entity)
            return true
        }
        if (placed !== garden) {
            val plot = garden.spec
            val land = garden.scenery
            instance.setParameter("island", (land.centreX + (plot.east - plot.west) * 0.5).toFloat(),
                land.groundY.toFloat(), (land.centreZ + (plot.front - plot.rear) * 0.5).toFloat(),
                IslandSky.span(plot, radius))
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
                SunPhase.DAY -> instance.setParameter("weather", 1.30f, 1.42f, 1.55f, 1f)
                SunPhase.DUSK -> instance.setParameter("weather", 1.26f, 0.87f, 0.78f, 0.91f)
                SunPhase.NIGHT -> instance.setParameter("weather", 0.13f, 0.23f, 0.47f, 0.81f)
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
        if (!showing) {
            scene.addEntity(entity)
            showing = true
            return true
        }
        return changed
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
