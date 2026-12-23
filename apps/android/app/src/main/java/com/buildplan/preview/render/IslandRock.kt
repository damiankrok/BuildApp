package com.buildplan.preview.render

import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.Scenery
import com.buildplan.preview.presentation.SceneryPlacement
import com.buildplan.preview.presentation.WorldLight
import com.google.android.filament.*

/**
 * The rock under the lawn with its greenery (every look that shows the plot) and its waterfalls (only over the cloud
 * sea). The meshes are made off this thread ([IslandBuffers]); while a changed plot's rock is in the making the old
 * one stays. It neither casts nor receives shadows: the lawn above would only shade what already faces down.
 */
internal class IslandRock(private val engine: Engine, private val scene: Scene, private val pictures: WorldPictures, private val load: (String) -> Material) {
    private class Kit(val stone: MaterialInstance, val leaf: MaterialInstance, val flow: MaterialInstance, val materials: List<Material>)

    private var kit: Kit? = null
    private var made: IslandBuffers.Packed? = null
    private var rock: WorldPart? = null
    private var leaves: WorldPart? = null
    private var water: Water? = null
    private var placed: Garden? = null
    private var settled: Garden? = null
    private var light: WorldLight? = null
    private var deck: FloatArray? = null
    private var wind = -1f

    private inner class Water(p: IslandBuffers.Packed, instance: MaterialInstance) {
        val entity = EntityManager.get().create()
        private val vertices = VertexBuffer.Builder().vertexCount(p.waterVertices).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, IslandBuffers.WATER_STRIDE)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.FLOAT4, 12, IslandBuffers.WATER_STRIDE).build(engine)
        private val indices = IndexBuffer.Builder().indexCount(p.waterCount).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)

        init {
            vertices.setBufferAt(engine, 0, p.water.duplicate())
            indices.setBuffer(engine, p.waterIndices.duplicate())
            RenderableManager.Builder(1).culling(false)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, p.waterCount)
                .material(0, instance).castShadows(false).receiveShadows(false).blendOrder(0, 1).build(engine, entity)
            engine.transformManager.create(entity)
        }

        private var shown = false
        fun show(want: Boolean) { if (want != shown) { shown = want; if (want) scene.addEntity(entity) else scene.removeEntity(entity) } }

        fun destroy() {
            scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            engine.transformManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
        }
    }

    private fun kit(): Kit = kit ?: run {
        val stone = load("materials/rock.filamat"); val leaf = load("materials/leaves.filamat"); val flow = load("materials/water.filamat")
        Kit(stone.createInstance(), leaf.createInstance(), flow.createInstance(), listOf(stone, leaf, flow)).also {
            it.stone.setParameter("stone", pictures.stone, WORLD_SAMPLER)
            it.stone.setParameter("grain", 0.082f, 0.31f)
            it.leaf.setParameter("leaves", pictures.leaves, WORLD_SAMPLER)
            it.flow.setParameter("water", pictures.water, WORLD_SAMPLER)
            it.stone.setParameter("wet", wetness)
            it.leaf.setParameter("wet", wetness)
            kit = it
        }
    }

    /** Where the water leaves the rock while it falls, x, y, z a place. */
    val falls: FloatArray get() = if (deck != null && placed != null) made?.falls ?: NO_FALLS else NO_FALLS

    private var wetness = 0f
    fun wet(amount: Float) {
        wetness = amount
        kit?.let { it.stone.setParameter("wet", amount); it.leaf.setParameter("wet", amount) }
    }

    /**
     * [deckTop]: the cloud deck under the island while it is shown (`Atmosphere.deckTop`), or null: no mist, no water.
     * True when a frame is needed.
     */
    fun update(garden: Garden?, radius: Double, now: WorldLight?, deckTop: FloatArray?, clock: Long): Boolean {
        if (garden == null) {
            if (placed == null) return false
            placed = null
            rock?.show { false }; leaves?.show { false }; water?.show(false)
            return true
        }
        var changed = false
        // Asked for only until this garden has its own rock: nothing here allocates on a settled frame.
        val packed = if (settled === garden) made else IslandBuffers.get(garden.spec, radius)
        // Until the new rock is ready the old one stands under the new lawn; at first there is none.
        if (packed != null && packed !== made) {
            clear()
            val k = kit()
            made = packed
            rock = WorldPart(engine, scene, packed.rock, k.stone)
            leaves = WorldPart(engine, scene, packed.leaves, k.leaf)
            water = Water(packed, k.flow)
            placed = null
            light = null
            deck = null
            wind = -1f
        }
        if (packed != null) settled = garden
        if (made == null) return false
        val k = kit()
        if (placed !== garden) {
            val m = Scenery.matrix(SceneryPlacement(garden.scenery.centreX, garden.scenery.groundY, garden.scenery.centreZ, 0.0), 1.0)
            rock?.place(m); leaves?.place(m)
            water?.let { val tm = engine.transformManager; tm.setTransform(tm.getInstance(it.entity), m) }
            rock?.show { true }; leaves?.show { true }
            placed = garden
            changed = true
        }
        if (now != null && now !== light) {
            light = now
            for (i in listOf(k.stone, k.leaf)) shine(i, now)
            k.flow.setParameter("sunlight", now.sun[0], now.sun[1], now.sun[2])
            k.flow.setParameter("above", now.above[0], now.above[1], now.above[2])
            changed = true
        }
        if (changed || !(deckTop contentEquals deck)) {
            deck = deckTop
            for (i in listOf(k.stone, k.leaf)) settle(i, deckTop)
            water?.show(deckTop != null)
            changed = true
        }
        if (deckTop != null) {
            val w = IslandSky.wind(clock)
            if (w != wind) { wind = w; k.flow.setParameter("wind", w); changed = true }
        }
        return changed
    }

    private fun clear() {
        rock?.destroy(); leaves?.destroy(); water?.destroy()
        rock = null; leaves = null; water = null; made = null
        settled = null
    }

    fun destroy() {
        clear()
        placed = null
        kit?.let { k ->
            for (i in listOf(k.stone, k.leaf, k.flow)) engine.destroyMaterialInstance(i)
            for (m in k.materials) engine.destroyMaterial(m)
        }
        kit = null
    }

    companion object {
        /** The world's light into an instance of `rock` or `leaves`. */
        fun shine(i: MaterialInstance, l: WorldLight) {
            i.setParameter("toSun", l.toSun[0], l.toSun[1], l.toSun[2])
            i.setParameter("sunlight", l.sun[0], l.sun[1], l.sun[2])
            i.setParameter("above", l.above[0], l.above[1], l.above[2])
            i.setParameter("below", l.below[0], l.below[1], l.below[2])
            i.setParameter("snow", l.snow)
        }

        /** Where the mist at the cloud begins: the deck's mean top, one span, the mist's own height, and whether there is any. */
        fun settle(i: MaterialInstance, deck: FloatArray?) {
            if (deck == null) i.setParameter("deck", 0f, 1f, MIST, 0f) else i.setParameter("deck", deck[1], deck[3], MIST, 1f)
        }

        private val NO_FALLS = FloatArray(0)

        /** Spans of rock above the cloud that the mist climbs. */
        private const val MIST = 0.16f
    }
}
