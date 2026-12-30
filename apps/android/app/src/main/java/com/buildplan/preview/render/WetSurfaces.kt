package com.buildplan.preview.render

import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.HouseWeather
import com.buildplan.preview.presentation.Mud
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.PuddleMap
import com.buildplan.preview.presentation.RainCoat
import com.buildplan.preview.presentation.RoomIrradiance
import com.buildplan.preview.presentation.Wetness
import com.buildplan.preview.presentation.WorldLight
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import java.nio.ByteBuffer

/**
 * Rain on everything out of doors (1416): how wet the uploaded surfaces are, and the puddles on the plot. No geometry
 * and no pass of its own: a few parameters of the instances the house, the garden and the building plot already have,
 * written only while the wetness changes, and one small picture of where water stands (`presentation.PuddleMap`), made
 * off this thread the first time it rains. The rings in the puddles follow the house's own clock and stop with it.
 * [clearAway]: takes off the card whatever may still name a picture that is about to go.
 */
internal class WetSurfaces(private val engine: Engine, private val opaque: List<Material>, private val clearAway: () -> Unit) {
    private class Coated(val instance: MaterialInstance, val coat: RainCoat, val sheltered: Boolean)

    private val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE)
    private val dry = texture(1, ByteArray(4))
    private val wetness = Wetness()
    /** What the earth has drunk: minutes, where the film on everything else takes seconds. */
    private val mud = Mud()
    private var house: List<Coated> = emptyList()
    private var terraces: List<MaterialInstance> = emptyList()
    private var plot: List<Coated> = emptyList()
    private var grounds: List<MaterialInstance> = emptyList()
    private var earth: List<MaterialInstance>? = null
    private var scenery: SceneryEntities? = null
    private var estate: GardenRenderer? = null
    private var making: Later<PuddleMap>? = null
    private var mapOf: Garden? = null
    /** Which rain this is: each leaves its puddles elsewhere. */
    private var rain = 1 + (System.currentTimeMillis() / 1000 % 9000).toInt()
    private var drew = false
    private var basin: Texture? = null
    private var plan: PuddleMap? = null
    /** Everything water can stand on: the paved terraces, the lawn, the path, the drive and the building plot. */
    private var pooled: List<MaterialInstance> = emptyList()
    /** Of those, what rain turns to mud: the lawn and the building plot. */
    private var soft: List<MaterialInstance> = emptyList()
    private var rings = -1f
    private var written = false
    private var fall = 0f
    private var light = 0f
    private var snowed = 0f
    /** The house has other instances than at the last look. */
    private var fresh = false

    /** 0 dry … 1 soaked, as the materials have it. */
    val amount get() = wetness.amount

    init {
        // A material wants every picture it names, whether it reads it or not.
        for (m in opaque) m.setDefaultParameter("basin", dry, sampler)
    }

    private fun texture(size: Int, pixels: ByteArray): Texture = Texture.Builder().width(size).height(size).levels(1)
        .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8).build(engine).also {
            val bytes = ByteBuffer.allocateDirect(pixels.size)
            bytes.put(pixels).rewind()
            it.setImage(engine, 0, Texture.PixelBufferDescriptor(bytes, Texture.Format.RGBA, Texture.Type.UBYTE))
        }

    /** What of a new model the rain reaches. Whatever has a room behind it is told where the rooms are ([field]). */
    fun open(scene: ModelScene, entities: ModelEntities, field: RoomIrradiance?) {
        val all = ArrayList<Coated>()
        val flat = ArrayList<MaterialInstance>()
        for (o in scene.objects) {
            val entity = entities.byId[o.id] ?: continue
            val floor = field?.levels?.get(o.levelId)
            for ((i, part) in o.parts.withIndex()) {
                val coat = RainCoat.of(part) ?: continue
                val instance = entity.instances[i]
                val sheltered = coat.hasRooms && field != null && floor != null
                // Without the plan of the rooms nobody can say which side of a wall is indoors: it stays dry.
                if (coat.hasRooms && !sheltered) continue
                if (sheltered && field != null && floor != null) {
                    instance.setParameter("roomProjection", field.originX, field.originZ, field.invWidth, field.invDepth)
                    if (part.part != GeometryPart.WALL) instance.setParameter("roomSlice", floor.index.toFloat(), 1f / field.levels.size, floor.y, 3f)
                }
                all += Coated(instance, coat, sheltered)
                if (part.part == GeometryPart.TERRACE_COVER || part.part == GeometryPart.TERRACE) flat += instance
            }
            entity.cover?.let { c ->
                all += Coated(c.instance, RainCoat.ROOF, false)
                c.flashing?.let { all += Coated(it.instance, RainCoat.ROOF, false) }
            }
        }
        house = all
        terraces = flat
        fresh = true
    }

    /** The picture of where water stands, for everything it can stand on. */
    private fun pour(map: PuddleMap) {
        val picture = basin ?: return
        for (m in pooled) {
            m.setParameter("basin", picture, sampler)
            m.setParameter("basinPlan", map.west, map.rear, map.du, map.dv)
        }
    }

    /**
     * Follow the weather. [clockMs] is the house's own clock, or null where nothing may move by itself; [instant] shows
     * a change at once. [soils] are the building plot's instances when it has any. [white]: how much of the plot lies
     * under snow; what is under it neither shines nor carries puddles. True when a frame is needed.
     */
    fun update(
        mode: PresentationMode, weather: HouseWeather, scene: ModelScene, garden: Garden?, items: SceneryEntities?, lot: GardenRenderer?, soils: List<MaterialInstance>?,
        now: WorldLight?, white: Float, clockMs: Long?, nowMs: Long, instant: Boolean,
    ): Boolean {
        // Every other look is the same in any weather.
        val wanted = if (mode == PresentationMode.CINEMATIC) Wetness.of(weather) else 0f
        var changed = wetness.step(wanted, nowMs, instant || mode != PresentationMode.CINEMATIC)
        val sinks = mud.step(if (wanted > 0f) weather.rainNow else 0f, nowMs, instant || mode != PresentationMode.CINEMATIC)
        changed = changed || sinks
        if (!written && amount == 0f && mud.soaked == 0f && !sinks) return changed
        if (white != snowed) { snowed = white; changed = true }
        if (fresh || items !== scenery || lot !== estate || soils !== earth) {
            scenery = items; estate = lot; earth = soils
            val ground = items?.groundReceivers().orEmpty()
            plot = ground.mapIndexed { i, m -> Coated(m, if (i == 0) RainCoat.GRASS else RainCoat.PAVING, false) } + lot?.rained().orEmpty().map { (m, coat) -> Coated(m, coat, false) }
            grounds = ground + listOfNotNull(lot?.driveway)
            pooled = terraces + grounds + soils.orEmpty()
            soft = listOfNotNull(items?.lawn) + soils.orEmpty()
            changed = true
            // Another version of the same house: its puddles stay where they were until the new ones are found.
            if (fresh) plan?.let(::pour) else plan = null
            fresh = false
        }
        // Dry again: the next rain finds other hollows, and their picture is ready before it falls.
        if (amount > 0.2f) drew = true
        val anew = drew && amount == 0f
        if (anew) { drew = false; rain++ }
        if (garden != null && (garden !== mapOf || anew)) {
            mapOf = garden
            making?.drop()
            val number = rain
            making = Later { PuddleMap(scene, garden.spec, garden.scenery, number) { part ->
                PresentationMode.CINEMATIC.appearanceOf(RenderStyle.CONSTRUCTION, part, part.materialId?.let(scene.materials::get), scene.styling)
                    .let { 0.3f * it.red + 0.6f * it.green + 0.1f * it.blue }
            } }
        }
        val map = making?.get()
        if (map != null && map !== plan) {
            plan = map
            val old = basin
            val picture = texture(PuddleMap.SIZE, map.pixels)
            basin = picture
            pour(map)
            old?.let { clearAway(); engine.destroyTexture(it) }
            changed = true
        }
        val hard = if (clockMs != null && weather.rainNow > 0f) 0.25f + 0.75f * weather.rainNow else 0f
        val wall = now?.let { l -> (0..2).sumOf { (0.9f * l.above[it] + 0.35f * l.sun[it]).toDouble() / 3 }.toFloat() } ?: light
        // The rings come and go with the rain and stand still with the house.
        val turn = if (hard > 0f && clockMs != null) Wetness.rings(clockMs) else rings
        val bare = amount * (1f - white)
        // The faces of the house stand bare in any snow; roofs, ground and rails do not.
        if (changed) for (c in house + plot) c.instance.setParameter("wet", (if (c.coat.hasRooms) amount else bare) * c.coat.takes, c.coat.darkens, c.coat.rough, if (c.sheltered) 1f else 0f)
        if (changed || wall != light) for (c in house + plot) c.instance.setParameter("wetLight", wall)
        if (changed) {
            for (m in earth.orEmpty()) m.setParameter("wet", bare, 0f, 0f, 0f)
            for (m in soft) m.setParameter("mud", mud.soaked * (1f - white))
        }
        if (changed || hard != fall || wall != light || turn != rings) {
            val full = if (plan == null) 0f else wetness.pools * (1f - white)
            // Water runs off paving and is gone; in soft ground it stands as long as the ground can drink no more.
            val brim = if (plan == null) 0f else mud.pools * (1f - white)
            for (m in pooled) m.setParameter("pool", if (m in soft) brim else full, turn.coerceAtLeast(0f), hard, wall)
            changed = changed || full > 0f || brim > 0f
        }
        fall = hard; light = wall; rings = turn
        written = amount > 0f || wanted > 0f || mud.soaked > 0f
        return changed
    }

    /** Before the model's instances go. */
    fun release() {
        house = emptyList(); terraces = emptyList(); plot = emptyList(); grounds = emptyList(); pooled = emptyList(); soft = emptyList(); earth = null
        scenery = null; estate = null
        making?.drop()
        making = null; mapOf = null; plan = null
        wetness.clear()
        mud.clear()
        written = false
        rings = -1f
    }

    fun destroy() {
        release()
        basin?.let(engine::destroyTexture)
        basin = null
        engine.destroyTexture(dry)
    }
}
