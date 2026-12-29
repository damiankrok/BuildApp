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
internal class IslandRock(private val engine: Engine, private val scene: Scene, private val pictures: WorldPictures, private val paint: () -> WaterPaint, private val load: (String) -> Material) {
    private class Kit(val stone: MaterialInstance, val leaf: MaterialInstance, val materials: List<Material>)

    private var kit: Kit? = null
    private var made: IslandBuffers.Packed? = null
    private var rock: WorldPart? = null
    private var leaves: WorldPart? = null
    private var water: FallingWater? = null
    private var placed: Garden? = null
    private var settled: Garden? = null
    private var light: WorldLight? = null
    private var deck: FloatArray? = null

    private fun kit(): Kit = kit ?: run {
        val stone = load("materials/rock.filamat"); val leaf = load("materials/leaves.filamat")
        Kit(stone.createInstance(), leaf.createInstance(), listOf(stone, leaf)).also {
            it.stone.setParameter("stone", pictures.stone, WORLD_SAMPLER)
            it.stone.setParameter("grain", 0.082f, 0.31f)
            it.leaf.setParameter("leaves", pictures.leaves, WORLD_SAMPLER)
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
        val packed = if (settled === garden) made else IslandBuffers.get(garden, radius)
        // Until the new rock is ready the old one stands under the new lawn; at first there is none.
        if (packed != null && packed !== made) {
            clear()
            val k = kit()
            made = packed
            rock = WorldPart(engine, scene, packed.rock, k.stone)
            leaves = WorldPart(engine, scene, packed.leaves, k.leaf)
            water = packed.water?.let { FallingWater(engine, scene, it, paint()) }
            placed = null
            light = null
            deck = null
        }
        if (packed != null) settled = garden
        if (made == null) return false
        val k = kit()
        if (placed !== garden) {
            val m = Scenery.matrix(SceneryPlacement(garden.scenery.centreX, garden.scenery.groundY, garden.scenery.centreZ, 0.0), 1.0)
            rock?.place(m); leaves?.place(m)
            water?.place(m)
            rock?.show { true }; leaves?.show { true }
            placed = garden
            changed = true
        }
        if (now != null && now !== light) {
            light = now
            for (i in listOf(k.stone, k.leaf)) shine(i, now)
            changed = true
        }
        if (changed || !(deckTop contentEquals deck)) {
            deck = deckTop
            for (i in listOf(k.stone, k.leaf)) settle(i, deckTop)
            water?.show(deckTop != null)
            changed = true
        }
        // The water moves with every frame of the house's clock: in the steps the clouds creep in it would stutter.
        return (deckTop != null && paint().follow(now, clock)) || changed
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
            for (i in listOf(k.stone, k.leaf)) engine.destroyMaterialInstance(i)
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
