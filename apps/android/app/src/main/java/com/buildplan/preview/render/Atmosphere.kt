package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.CloudSea
import com.buildplan.preview.presentation.FarSights
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.HouseWeather
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.WorldLight
import com.google.android.filament.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The island's surroundings in the cinematic look: the opaque cloud deck and the rocks standing in it, out to the
 * mountains on the horizon (world geometry, `sea.mat`, `rock.mat` and `leaves.mat`, placed by one transform), and the
 * Moon (`atmosphere.mat`), with the weather's own share of the sky ([Heaven]). Static buffers, uploaded once; a plot change is a transform, a change of light a handful of
 * parameters, the creep of the clouds one parameter per 50 ms of the house's clock. Nothing here faces the camera
 * except the Moon, which lives in the sky.
 */
internal class Atmosphere(
    private val engine: Engine, private val scene: Scene, air: Material, sea: Material, stone: Material, leaf: Material,
    pictures: WorldPictures, paint: WaterPaint, load: (String) -> Material,
) {
    private val cloud: MaterialInstance = sea.createInstance()
    private val rock: MaterialInstance = stone.createInstance()
    private val wood: MaterialInstance = leaf.createInstance()
    private val deck = WorldPart(engine, scene, SeaBuffers.clouds, cloud)
    private val rocks = WorldPart(engine, scene, SeaBuffers.massifs, rock)
    private val woods = WorldPart(engine, scene, SeaBuffers.woods, wood)

    // What stands and falls on those rocks, and what hangs in the air between them (`FarSights`, 1433).
    private val built = WorldPart(engine, scene, SeaBuffers.sights.built, rock)
    private val groves = WorldPart(engine, scene, SeaBuffers.sights.leaves, wood)
    private val sails = WorldPart(engine, scene, SeaBuffers.sights.sails, rock)
    private val balloons = FarSights.BALLOONS.map { WorldPart(engine, scene, SeaBuffers.sights.balloon, rock) }
    private val falls = SeaBuffers.sights.falls.map { (part, mesh) -> part to FallingWater(engine, scene, mesh, paint) }
    private val anchor = FloatArray(16)
    private val moved = FloatArray(16)
    private var turned = -1L

    /** The windmill's sails and the balloons, at their place for [clock]. */
    private fun turn(clock: Long): Boolean {
        val now = Math.floorMod(clock, IslandSky.PERIOD * FarSights.BALLOON_ROUNDS)
        if (now == turned) return false
        turned = now
        val s = anchor[0]
        fun put(part: WorldPart, x: Float, y: Float, z: Float, k: Float, ax: Float, az: Float, spin: Double) {
            // Its own z the way (ax, az), turned about that by [spin].
            val c = cos(spin).toFloat() * k * s; val d = sin(spin).toFloat() * k * s
            moved[0] = az * c; moved[1] = d; moved[2] = -ax * c; moved[3] = 0f
            moved[4] = -az * d; moved[5] = c; moved[6] = ax * d; moved[7] = 0f
            moved[8] = ax * k * s; moved[9] = 0f; moved[10] = az * k * s; moved[11] = 0f
            moved[12] = anchor[12] + x * s; moved[13] = anchor[13] + y * s; moved[14] = anchor[14] + z * s; moved[15] = 1f
            part.place(moved)
        }
        val h = SeaBuffers.sights.hub
        put(sails, h[0], h[1], h[2], h[5], h[3], h[4], 2 * PI * (now % SAILS_MS) / SAILS_MS)
        val round = 2 * PI * now / (IslandSky.PERIOD * FarSights.BALLOON_ROUNDS)
        for ((i, b) in FarSights.BALLOONS.withIndex()) {
            val a = b[2] + (if (i % 2 == 0) round else -round)
            put(balloons[i], (b[0] * cos(a)).toFloat(), b[1] + 0.02f * sin(6 * round + i).toFloat(), (b[0] * sin(a)).toFloat(), b[3], sin(a).toFloat(), -cos(a).toFloat(), 0.0)
        }
        return true
    }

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
            for (p in listOf(built, groves, sails) + balloons) p.show { false }
            for ((_, f) in falls) f.show(false)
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
            deck.place(at); rocks.place(at); woods.place(at); built.place(at); groves.place(at)
            for ((_, f) in falls) f.place(at)
            at.copyInto(anchor)
            turned = -1L
            // A rock never stands inside the island: a group nearer than its widest reach is left out.
            val reach = hypot(plot.width, plot.depth) * 0.5 / span + 0.2
            deck.show { true }
            rocks.show { SeaBuffers.clear[it] > reach }
            woods.show { SeaBuffers.clear[it] > reach }
            // What stands on a rock goes with it; the bridge needs both of its own.
            val near = SeaBuffers.sights.built.parts - 2
            fun stands(part: Int) = if (part < near) SeaBuffers.clear[part] > reach else part == near || SeaBuffers.sights.joined.all { SeaBuffers.clear[it] > reach }
            built.show(::stands)
            for ((part, f) in falls) f.show(stands(part))
            for (p in listOf(groves, sails) + balloons) p.show { true }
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
        if (turn(clock)) changed = true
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
        for (p in listOf(built, groves, sails) + balloons) p.destroy()
        for ((_, f) in falls) f.destroy()
        scene.removeEntity(moonEntity)
        engine.renderableManager.destroy(moonEntity)
        engine.transformManager.destroy(moonEntity)
        EntityManager.get().destroy(moonEntity)
        for (i in listOf(instance, cloud, rock, wood)) engine.destroyMaterialInstance(i)
        engine.destroyVertexBuffer(moonVertices)
        engine.destroyIndexBuffer(moonIndices)
    }

    private companion object {
        /** Once round for the windmill, a whole number of times in the balloons' round. */
        const val SAILS_MS = 16_000L
    }
}
