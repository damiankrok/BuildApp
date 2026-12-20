package com.buildplan.preview.render

import android.content.res.AssetManager
import com.buildplan.preview.presentation.CloudBasin
import com.buildplan.preview.presentation.SceneryKind
import com.buildplan.preview.presentation.Scenery
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.HouseWeather
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.SunPhase
import com.google.android.filament.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant

/** Solid cloud deck and ridges in one depth-writing batch. Wisps, moon and water
 * in another. Shared linear lookup, static geometry, no per-frame CPU tessellation. */
internal class Atmosphere(
    private val engine: Engine, private val scene: Scene, material: Material,
    deck: Material, assets: AssetManager,
) {
    private val lookup = Texture.Builder().width(512).height(512).levels(10)
        // generateMipmaps is a native precondition. DEFAULT alone aborts the process in strict Filament builds.
        .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
        .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8).build(engine)
    private val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
        TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT)

    private inner class Batch(mat: Material, data: ByteBuffer) {
        val instance = mat.createInstance()
        val entity = EntityManager.get().create()
        private val count = data.remaining()/20
        private val vertices = VertexBuffer.Builder().vertexCount(count).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 20)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 12, 20)
            .build(engine)
        private val indices = ModelEntities.buildIndexBuffer(engine, count)

        init {
            instance.setParameter("clouds", lookup, sampler)
            vertices.setBufferAt(engine, 0, data)
            RenderableManager.Builder(1).culling(false)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, count)
                .material(0, instance).castShadows(false).receiveShadows(false).blendOrder(0, 0).build(engine, entity)
            engine.transformManager.create(entity)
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

    private val basin: Batch
    private val air: Batch
    private val instance get() = air.instance
    private var showing = false
    private var placed: Garden? = null
    private var sky: HouseWeather? = null
    private var wind = -1f

    init {
        val pixels = CloudLookup.pixels(assets)
        lookup.setImage(engine, 0, Texture.PixelBufferDescriptor(pixels,Texture.Format.RGBA,Texture.Type.UBYTE))
        lookup.generateMipmaps(engine)
        basin = Batch(deck,ModelEntities.directFloats(CloudBasin.vertices))
        val ribbons = 6
        val horizon = 24
        val farStacks = 42
        val nearStacks = 30
        val n = 6 * (horizon + farStacks + nearStacks * 2 + IslandSky.CLOUDS + 1 + CloudBasin.PEAKS + 2 * ribbons + 2)
        val data = ByteBuffer.allocateDirect(n * 20).order(ByteOrder.nativeOrder())
        val corners = floatArrayOf(-1f,-1f, 1f,-1f, 1f,1f, -1f,-1f, 1f,1f, -1f,1f)
        fun quad(seed: Float, offset: Float, layer: Float, bottom: Float = -1f, height: Float = 2f) {
            for (j in 0..5) data.putFloat(seed).putFloat(offset).putFloat(layer)
                .putFloat(corners[2*j]).putFloat(bottom + if (corners[2*j+1] > 0) height else 0f)
        }
        quad(-1f, 0f, 0f)
        // A second skyline emerges through the far cloud belt. Draw the translucent layers back to front.
        fun skyline(count: Int, layer: Float, turn: Double) {
            repeat(count) { i ->
                val seed = Scenery.hash01(67 * i + 143).toFloat()
                val angle = 2.0 * Math.PI * (i + 0.63 * seed) / count + turn
                quad(seed, angle.toFloat(), layer)
            }
        }
        skyline(farStacks, 7f, 0.0)
        repeat(horizon) { i ->
            quad(Scenery.hash01(74*i + 63).toFloat(),(2.0*Math.PI*i/horizon).toFloat(),4f)
        }
        skyline(nearStacks, 6f, 0.73)
        skyline(nearStacks, 8f, 0.87)
        for (i in CloudBasin.PEAKS - 1 downTo 0) {
            val peak = CloudBasin.peak(i)
            quad(peak.x.toFloat(),peak.z.toFloat(),2f)
        }
        for (k in 0 until ribbons) {
            val dy = 2f / ribbons
            quad(0.19f, 1f, 3f, k * dy - 1f, dy)
            quad(0.73f, -1f, 3f, k * dy - 1f, dy)
        }
        for (i in 0 until IslandSky.CLOUDS) {
            quad((0.06f + i * 0.618034f) % 1f, ((i * 3 + 2 + i / 9) % 9 - 4) * 0.59f, (i / 9) * 0.5f)
        }
        quad(0.86f,-1f,5f)
        quad(0.31f,1f,5f)
        check(data.position() == data.capacity())
        data.rewind()
        air = Batch(material,data)
    }

    fun update(garden: Garden?, radius: Double, weather: HouseWeather, clock: Long, now: Long): Boolean {
        var changed = false
        if (garden == null) {
            if (!showing) return false
            showing = false
            scene.removeEntity(air.entity)
            scene.removeEntity(basin.entity)
            return true
        }
        if (placed !== garden) {
            val plot = garden.spec
            val land = garden.scenery
            val cliff = land.items.first { it.kind == SceneryKind.CLIFF }.meshes
            for (target in listOf(instance,basin.instance)) {
                target.setParameter("island", (land.centreX + plot.offsetX).toFloat(),
                    land.groundY.toFloat(), (land.centreZ + plot.offsetZ).toFloat(), IslandSky.span(plot,radius))
            }
            for (side in listOf(-1,1)) {
                val p = IslandSky.spring(plot,cliff,side)
                instance.setParameter(if (side > 0) "front" else "rear", p.x.toFloat(),p.y.toFloat(),p.z.toFloat(),
                    (plot.width * (if (side > 0) 0.054 else 0.038)).coerceIn(0.4,2.1).toFloat())
            }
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
            for (target in listOf(instance,basin.instance)) {
                when (weather.phase) {
                    SunPhase.DAY -> target.setParameter("weather", 1.02f,1.05f,1.09f,1f)
                    SunPhase.DUSK -> target.setParameter("weather", 1.18f,0.72f,0.66f,1f)
                    SunPhase.NIGHT -> target.setParameter("weather", 0.069f,0.14f,0.33f,1f)
                }
            }
            sky = weather
            changed = true
        }
        val drift = IslandSky.wind(clock)
        if (drift != wind) {
            wind = drift
            instance.setParameter("wind", drift)
            basin.instance.setParameter("wind",drift)
            changed = true
        }
        if (!showing) {
            scene.addEntity(basin.entity)
            scene.addEntity(air.entity)
            showing = true
            return true
        }
        return changed
    }

    fun destroy() {
        air.destroy()
        basin.destroy()
        engine.destroyTexture(lookup)
    }
}

/** The loader reads the packed channels once, off the UI thread on cinematic launch.
 * Duplicate only the buffer cursor for subsequent GPU uploads. */
internal object CloudLookup {
    private var data: ByteBuffer? = null

    @Synchronized
    fun pixels(assets: AssetManager): ByteBuffer {
        val buffer = data ?: ByteBuffer.allocateDirect(512 * 512 * 4).also { pixels ->
            assets.open("materials/clouds.rgba").use { stream ->
                val chunk = ByteArray(16384)
                while (pixels.hasRemaining()) {
                    val count = stream.read(chunk)
                    check(count > 0)
                    pixels.put(chunk,0,count)
                }
            }
            pixels.rewind()
            data = pixels
        }
        return buffer.duplicate()
    }
}
