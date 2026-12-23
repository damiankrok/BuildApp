package com.buildplan.preview.render

import com.buildplan.preview.presentation.HouseWeather
import com.buildplan.preview.presentation.SkyShow
import com.buildplan.preview.presentation.WorldLight
import com.google.android.filament.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The weather's share of the sky (`presentation.SkyShow`): clouds and the grey of what falls over the sky's picture
 * (`heaven.mat`), and the rainbow (`bow.mat`). Two small meshes made the first time each is needed and in the scene
 * only while there is something to see; another weather is a few parameters.
 */
internal class Heaven(private val engine: Engine, private val scene: Scene, private val pictures: WorldPictures, private val load: (String) -> Material) {
    /** One thing drawn last of all, over everything behind it: never lit, never shadowed, never touched by the fog. */
    private inner class Veil(name: String, vertices: FloatArray, private val triangles: ShortArray, uv: Boolean) {
        private val material = load("materials/$name.filamat")
        val instance: MaterialInstance = material.createInstance()
        private val entity = EntityManager.get().create()
        private val stride = if (uv) 5 else 3
        private val vertexBuffer = VertexBuffer.Builder().vertexCount(vertices.size / stride).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, stride * 4)
            .apply { if (uv) attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 12, stride * 4) }
            .build(engine)
        private val indexBuffer = IndexBuffer.Builder().indexCount(triangles.size).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)
        private var shown = false

        init {
            val v = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder())
            v.asFloatBuffer().put(vertices)
            vertexBuffer.setBufferAt(engine, 0, v)
            val i = ByteBuffer.allocateDirect(triangles.size * 2).order(ByteOrder.nativeOrder())
            i.asShortBuffer().put(triangles)
            indexBuffer.setBuffer(engine, i)
            RenderableManager.Builder(1).culling(false).castShadows(false).receiveShadows(false).fog(false)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertexBuffer, indexBuffer, 0, triangles.size)
                .material(0, instance)
                // Before every other thing that blends: the Moon, water, smoke and glass lie over it.
                .blendOrder(0, 0).priority(if (uv) BOW_PRIORITY else SKY_PRIORITY)
                .build(engine, entity)
            engine.transformManager.create(entity)
        }

        fun show(want: Boolean) {
            if (want == shown) return
            shown = want
            if (want) scene.addEntity(entity) else scene.removeEntity(entity)
        }

        fun destroy() {
            show(false)
            engine.renderableManager.destroy(entity)
            engine.transformManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyMaterialInstance(instance)
            engine.destroyMaterial(material)
            engine.destroyVertexBuffer(vertexBuffer)
            engine.destroyIndexBuffer(indexBuffer)
        }
    }

    private var sky: Veil? = null
    private var bow: Veil? = null
    private var wind = 0f

    /** Follow the weather. [island]: the deck under it, as `Atmosphere.deckTop` has it; [radius]: the house's own. */
    fun show(weather: HouseWeather, light: WorldLight, island: FloatArray, radius: Double) {
        val cover = SkyShow.cover(weather)
        val some = cover[0] > 0f || cover[2] > 0f
        if (some) {
            val veil = sky ?: Veil("heaven", floatArrayOf(-1f, -1f, 1f, 3f, -1f, 1f, -1f, 3f, 1f), shortArrayOf(0, 1, 2), false)
                .also { sky = it; it.instance.setParameter("billows", pictures.billows, WORLD_SAMPLER) }
            veil.instance.run {
                setParameter("toSun", light.toSun[0], light.toSun[1], light.toSun[2])
                setParameter("sunlight", light.sun[0], light.sun[1], light.sun[2])
                setParameter("above", light.above[0], light.above[1], light.above[2])
                setParameter("air", light.air[0], light.air[1], light.air[2])
                setParameter("cover", cover[0], cover[1], cover[2], cover[3])
                setParameter("wind", wind)
            }
        }
        sky?.show(some)
        val strength = SkyShow.bow(weather) * SkyShow.BOW_LIGHT
        if (strength > 0f) {
            val ring = bow ?: Veil("bow", SkyShow.ring(), SkyShow.ringTriangles(), true).also { bow = it }
            ring.instance.run {
                setParameter("axis", -light.toSun[0], -light.toSun[1], -light.toSun[2])
                setParameter("island", island[0], island[1], island[2], (radius * 1.2).toFloat())
                setParameter("light", light.sun[0] * strength, light.sun[1] * strength, light.sun[2] * strength)
            }
        }
        bow?.show(strength > 0f)
    }

    /** The clouds creep with the deck below. */
    fun drift(now: Float) {
        wind = now
        sky?.instance?.setParameter("wind", now)
    }

    fun hide() { sky?.show(false); bow?.show(false) }

    fun destroy() {
        sky?.destroy()
        bow?.destroy()
        sky = null
        bow = null
    }

    private companion object {
        const val SKY_PRIORITY = 0
        const val BOW_PRIORITY = 1
    }
}
