package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.LampTint
import com.buildplan.preview.presentation.LampLevels
import com.buildplan.preview.presentation.PostField
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import java.nio.ByteBuffer
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.Scene

/** Owns exactly one draw per finish, regardless of the number of panels and inlaid lamps. */
internal class GardenRenderer(
    val garden: Garden, private val engine: Engine, private val scene: Scene, private val material: Material,
    scenery: SceneryEntities?,
) {
    private val surfaces = mutableListOf<StaticSurface>()
    private fun batch(points: List<Vec3>, red: Float, green: Float, blue: Float, metal: Float) =
        if (points.isEmpty()) null else staticTriangles(engine, material, points, red, green, blue, metal).also(surfaces::add)

    private val panels = batch(garden.panels, 0.045f, 0.063f, 0.080f, 0.48f)
    private val caps = batch(garden.caps, 0.68f, 0.69f, 0.70f, 0f)
    private val drive = batch(garden.paving, 0.32f, 0.335f, 0.35f, 0.04f)
    private val inlays = batch(garden.inlays, 0.65f, 0.67f, 0.68f, 0.02f)
    private val gate = batch(garden.gate, 0.055f, 0.075f, 0.09f, 0.46f)
    private val receivers = scenery?.groundReceivers().orEmpty() + listOfNotNull(drive?.instance)
    private val field = Texture.Builder().width(PostField.SIZE).height(PostField.SIZE).levels(1)
        .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.R8).build(engine)
    private var gardenPower = -1
    private var shown = false
    private var lit = false
    private var tint: LampTint? = null
    private var snowy = false
    private var open = false
    private var position = 0f
    private var previousMs = 0L
    private val transform = FloatArray(16).apply { this[0]=1f; this[5]=1f; this[10]=1f; this[15]=1f }

    init {
        gate?.let { engine.transformManager.create(it.entity) }
        val map = garden.postField
        val data = ByteBuffer.allocateDirect(map.pixels.size)
        data.put(map.pixels).rewind()
        field.setImage(engine, 0, Texture.PixelBufferDescriptor(data, Texture.Format.R, Texture.Type.UBYTE))
        val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR, TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE)
        // These ground materials never receive facade lighting. Reuse its sampler slot for distance.
        for (target in receivers) {
            target.setParameter("facadeLight", field, sampler)
            target.setParameter("facadeProjection", map.west, map.rear, map.du, map.dv)
        }
    }

    fun gateHit(id: Int) = shown && gate?.entity == id
    fun lampHit(id: Int) = shown && (caps?.entity == id || inlays?.entity == id)
    fun slide() {
        open = !open
        previousMs = 0
    }

    fun update(show: Boolean, powered: Boolean, colour: LampTint, levels: LampLevels, snow: Boolean, nowMs: Long, instant: Boolean): Boolean {
        var changed = false
        if (show != shown) {
            for (s in surfaces) if (show) scene.addEntity(s.entity) else scene.removeEntity(s.entity)
            shown = show
            changed = true
            previousMs = 0L
        }
        // The grass can remain visible during a cutaway after the fence leaves the scene.
        val illuminate = show && powered && levels.garden > 0
        if (lit != illuminate || tint != colour || levels.garden != gardenPower) {
            gardenPower = levels.garden
            val gain = if (illuminate) levels.power(true) else 0f
            val light = if (illuminate) floatArrayOf(2f * gain * colour.red, 2f * gain * colour.green, 2f * gain * colour.blue) else null
            for (target in receivers) {
                target.setParameter("postRadius", if (illuminate) PostField.radius(levels) / PostField.LIMIT else 0f)
                target.setParameter("lampColour", gain * colour.red, gain * colour.green, gain * colour.blue)
            }
            caps?.setEmission(light)
            inlays?.setEmission(light)
            lit = illuminate
            tint = colour
            changed = true
        }
        if (!show) return changed
        if (snow != snowy) {
            snowy = snow
            drive?.setColor(if (snow) floatArrayOf(0.61f,0.68f,0.74f) else floatArrayOf(0.32f,0.335f,0.35f))
            changed = true
        }
        val goal = if (open) 1f else 0f
        if (gate != null && position != goal) {
            val step = if (instant) 1f else (nowMs - previousMs).coerceIn(0, 50) / 1650f
            previousMs = nowMs
            position = (position + if (open) step else -step).coerceIn(0f,1f)
            val u = position * position * (3 - 2 * position)
            garden.placeGate(u, transform)
            val tm = engine.transformManager
            tm.setTransform(tm.getInstance(gate.entity), transform)
            changed = true
        }
        return changed
    }

    fun destroy() {
        gate?.let { engine.transformManager.destroy(it.entity) }
        for (s in surfaces) {
            if (shown) scene.removeEntity(s.entity)
            s.destroy(engine)
        }
        engine.destroyTexture(field)
    }
}
