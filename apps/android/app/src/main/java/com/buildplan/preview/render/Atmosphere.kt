package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.CloudSea
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.HouseWeather
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.WorldLight
import com.google.android.filament.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import kotlin.math.hypot

/**
 * The island's surroundings in the cinematic look: the opaque cloud deck and the rocks standing in it, out to the
 * mountains on the horizon (world geometry, `sea.mat`, `rock.mat` and `leaves.mat`, placed by one transform), and the
 * Moon (`atmosphere.mat`), with the weather's own share of the sky ([Heaven]). Static buffers, uploaded once; a plot change is a transform, a change of light a handful of
 * parameters, the creep of the clouds one parameter per 50 ms of the house's clock. Nothing here faces the camera
 * except the Moon, which lives in the sky.
 */
internal class Atmosphere(
    private val engine: Engine, private val scene: Scene, air: Material, sea: Material, stone: Material, leaf: Material,
    pictures: WorldPictures, load: (String) -> Material,
) {
    private val cloud: MaterialInstance = sea.createInstance()
    private val rock: MaterialInstance = stone.createInstance()
    private val wood: MaterialInstance = leaf.createInstance()
    private val deck = WorldPart(engine, scene, SeaBuffers.clouds, cloud)
    private val rocks = WorldPart(engine, scene, SeaBuffers.massifs, rock)
    private val woods = WorldPart(engine, scene, SeaBuffers.woods, wood)

    private val heaven = Heaven(engine, scene, pictures, load)
    private val instance = air.createInstance()
    private val moonEntity = EntityManager.get().create()
    private val moonVertices = VertexBuffer.Builder().vertexCount(6).bufferCount(1)
        .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 20)
        .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 12, 20)
        .build(engine)
    private val moonIndices = ModelEntities.buildIndexBuffer(engine, 6)

    init {
        cloud.setParameter("billows", pictures.billows, WORLD_SAMPLER)
        rock.setParameter("stone", pictures.stone, WORLD_SAMPLER)
        wood.setParameter("leaves", pictures.leaves, WORLD_SAMPLER)
        val quad = ByteBuffer.allocateDirect(6 * 20).order(ByteOrder.nativeOrder())
        val corners = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
        for (j in 0..5) quad.putFloat(-1f).putFloat(0f).putFloat(0f).putFloat(corners[2 * j]).putFloat(corners[2 * j + 1])
        quad.rewind()
        moonVertices.setBufferAt(engine, 0, quad)
        RenderableManager.Builder(1).culling(false)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, moonVertices, moonIndices, 0, 6)
            .material(0, instance).castShadows(false).receiveShadows(false).blendOrder(0, 0).build(engine, moonEntity)
        engine.transformManager.create(moonEntity)
    }

    fun wet(amount: Float) { rock.setParameter("wet", amount); wood.setParameter("wet", amount) }

    private var showing = false
    private var moonShown = false
    private var placed: Garden? = null
    private var sky: HouseWeather? = null
    private var light: WorldLight? = null
    private var wind = -1f

    /** The deck's mean top in the world and the island's span, metres, while it is shown: what the height fog and the mist on the rocks rest on. */
    var deckTop: FloatArray? = null
        private set

    fun update(garden: Garden?, radius: Double, weather: HouseWeather, now: WorldLight?, clock: Long, millis: Long): Boolean {
        var changed = false
        if (garden == null) {
            if (!showing) return false
            showing = false
            deckTop = null
            placed = null
            deck.show { false }; rocks.show { false }; woods.show { false }
            showMoon(false)
            heaven.hide()
            return true
        }
        if (placed !== garden) {
            val plot = garden.spec.land
            val land = garden.scenery
            val span = IslandSky.span(plot, radius).toDouble()
            val origin = Vec3(land.centreX + plot.offsetX, land.groundY + CloudSea.level(plot), land.centreZ + plot.offsetZ)
            instance.setParameter("island", origin.x.toFloat(), land.groundY.toFloat(), origin.z.toFloat(), span.toFloat())
            val at = CloudSea.anchor(origin.x, origin.y, origin.z, span)
            deck.place(at); rocks.place(at); woods.place(at)
            // A rock never stands inside the island: a group nearer than its widest reach is left out.
            val reach = hypot(plot.width, plot.depth) * 0.5 / span + 0.2
            deck.show { true }
            rocks.show { SeaBuffers.clear[it] > reach }
            woods.show { SeaBuffers.clear[it] > reach }
            rock.setParameter("grain", (1.3 / span).toFloat(), (4.6 / span).toFloat())
            deckTop = floatArrayOf(origin.x.toFloat(), origin.y.toFloat(), origin.z.toFloat(), span.toFloat())
            IslandRock.settle(rock, deckTop)
            IslandRock.settle(wood, deckTop)
            placed = garden
            showing = true
            changed = true
        }
        if (now != null && now !== light) {
            light = now
            IslandRock.shine(rock, now)
            IslandRock.shine(wood, now)
            cloud.setParameter("toSun", now.toSun[0], now.toSun[1], now.toSun[2])
            cloud.setParameter("sunlight", now.sun[0], now.sun[1], now.sun[2])
            cloud.setParameter("above", now.above[0], now.above[1], now.above[2])
            cloud.setParameter("below", now.below[0], now.below[1], now.below[2])
            changed = true
        }
        if (weather != sky || changed) {
            val moon = IslandSky.moon(weather, Instant.ofEpochMilli(millis))
            if (moon != null) {
                val m = moon.centre
                val s = moon.light
                instance.setParameter("moon", m[0], m[1], m[2], moon.brightness)
                instance.setParameter("solar", s[0], s[1], s[2], moon.phase)
            }
            showMoon(moon != null)
            sky = weather
            now?.let { l -> deckTop?.let { heaven.show(weather, l, it, radius) } }
            changed = true
        }
        val drift = IslandSky.wind(clock)
        if (drift != wind) {
            wind = drift
            cloud.setParameter("wind", drift)
            heaven.drift(drift)
            changed = true
        }
        return changed
    }

    private fun showMoon(want: Boolean) {
        if (want == moonShown) return
        moonShown = want
        if (want) scene.addEntity(moonEntity) else scene.removeEntity(moonEntity)
    }

    fun destroy() {
        heaven.destroy()
        deck.destroy()
        rocks.destroy()
        woods.destroy()
        scene.removeEntity(moonEntity)
        engine.renderableManager.destroy(moonEntity)
        engine.transformManager.destroy(moonEntity)
        EntityManager.get().destroy(moonEntity)
        for (i in listOf(instance, cloud, rock, wood)) engine.destroyMaterialInstance(i)
        engine.destroyVertexBuffer(moonVertices)
        engine.destroyIndexBuffer(moonIndices)
    }
}
