package com.buildplan.preview.render

import com.buildplan.preview.presentation.DeckRipple
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.FenceBuild
import com.buildplan.preview.presentation.LampTint
import com.buildplan.preview.presentation.LampLevels
import com.buildplan.preview.presentation.PackedTriangles
import com.buildplan.preview.presentation.PostField
import com.buildplan.preview.presentation.RainCoat
import com.buildplan.preview.presentation.WayRipple
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import java.nio.ByteBuffer
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene

/** A gate has been set in motion: the car's or the garden's own, which way, and where it stands. */
internal class GateMove(val car: Boolean, val opening: Boolean, val at: com.buildplan.preview.math.Vec3?)

/** Owns exactly one draw per finish, regardless of the number of panels and inlaid lamps. */
internal class GardenRenderer(
    garden: Garden, private val engine: Engine, private val scene: Scene, private val material: Material,
    scenery: SceneryEntities?, newPlot: Boolean = false,
) {
    var garden: Garden = garden
        private set

    /** The same lawn and fence round another version of the house: nothing of them is uploaded, and an open gate stays open. */
    fun adopt(next: Garden) {
        next.built = garden.built
        garden = next
    }

    /** What was open of the fence before this one is open. */
    fun standAs(other: GardenRenderer) {
        other.gate?.let { gate?.standAs(it) }
        other.wicket?.let { wicket?.standAs(it) }
    }

    private val surfaces = mutableListOf<StaticSurface>()
    private val build = FenceBuild(garden.posts.size, garden.gate.isNotEmpty() || garden.wicket.isNotEmpty(), newPlot)
    private fun batch(mesh: PackedTriangles?, red: Float, green: Float, blue: Float, metal: Float) =
        mesh?.let { staticTriangles(engine, material, it, red, green, blue, metal).also(surfaces::add) }

    private val panels = batch(garden.packed.panels, 0.045f, 0.063f, 0.080f, 0.48f)
    private val caps = batch(garden.packed.caps, 0.68f, 0.69f, 0.70f, 0f)
    private val drive = batch(garden.packed.paving, 0.32f, 0.335f, 0.35f, 0.04f)
    private val inlays = batch(garden.packed.inlays, 0.65f, 0.67f, 0.68f, 0.02f)
    /** The crests over the drive as they are at [now]; null: it lies still. */
    fun ripple(way: WayRipple?, now: Long) {
        val laid = garden.laid ?: return
        for (s in listOf(drive, inlays)) s?.instance?.let { ripple(it, way, laid, now) }
    }

    /** A part of the fence that opens at a touch: closed at 0, open at 1. */
    internal inner class Leaf(val surface: StaticSurface, val travelMs: Float, val place: (Float, FloatArray) -> Unit) {
        private var open = false
        private var position = 0f
        private var previousMs = 0L
        /** Where it is now; what lies on it moves with it. */
        val transform = FloatArray(16).apply { this[0]=1f; this[5]=1f; this[10]=1f; this[15]=1f }

        init { engine.transformManager.create(surface.entity) }

        val shut get() = position == 0f
        val opening get() = open

        /** As far open as [other], the same leaf of the fence before this one. */
        fun standAs(other: Leaf) {
            open = other.open
            position = other.position
            if (position != 0f) turn()
        }

        private fun turn() {
            place(position * position * (3 - 2 * position), transform)
            val tm = engine.transformManager
            tm.setTransform(tm.getInstance(surface.entity), transform)
        }

        fun toggle() {
            open = !open
            previousMs = 0
        }

        fun step(nowMs: Long, instant: Boolean): Boolean {
            if (position == if (open) 1f else 0f) return false
            val step = if (instant) 1f else (nowMs - previousMs).coerceIn(0, 50) / travelMs
            previousMs = nowMs
            position = (position + if (open) step else -step).coerceIn(0f,1f)
            turn()
            return true
        }
    }

    internal val gate = batch(garden.packed.gate, 0.055f, 0.075f, 0.09f, 0.46f)?.let { Leaf(it, 1650f) { u, out -> this.garden.placeGate(u, out) } }
    internal val wicket = batch(garden.packed.wicket, 0.055f, 0.075f, 0.09f, 0.46f)?.let { Leaf(it, 900f) { u, out -> this.garden.placeWicket(u, out) } }
    private val leaves = listOfNotNull(gate, wicket)
    private var receivers = scenery?.groundReceivers().orEmpty() + listOfNotNull(drive?.instance)
    private val field = Texture.Builder().width(PostField.SIZE).height(PostField.SIZE).levels(1)
        .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.R8).build(engine)
    private var gardenPower = -1
    private var drawnMs = -1
    private var groundFade = 0f
    private var shown = false
    private var lit = false
    private var tint: LampTint? = null
    /** The pools of light the snow over this ground takes, a new one whenever they change; null while the lamps are out. */
    var pools: SnowRenderer.Lamps? = null
        private set
    /** Where the gate stands, or null while there is none or it is folded down and nothing lies on it. */
    val gatePlace: FloatArray? get() = gate?.takeIf { !garden.folds || it.shut }?.transform
    val wicketPlace: FloatArray? get() = wicket?.transform
    val gateEntity: Int get() = gate?.surface?.entity ?: 0
    val wicketEntity: Int get() = wicket?.surface?.entity ?: 0
    /** The whole fence stands: it has risen and is drawn. */
    val stands get() = shown && build.elapsed == build.duration

    init {
        val map = garden.postField
        val data = ByteBuffer.allocateDirect(map.pixels.size)
        data.put(map.pixels).rewind()
        field.setImage(engine, 0, Texture.PixelBufferDescriptor(data, Texture.Format.R, Texture.Type.UBYTE))
        receivers.forEach(::map)
    }

    /** These ground materials never receive facade lighting. Reuse its sampler slot for distance. */
    private fun map(target: MaterialInstance) {
        val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR, TextureSampler.MagFilter.LINEAR,
            TextureSampler.WrapMode.CLAMP_TO_EDGE)
        target.setParameter("facadeLight", field, sampler)
        garden.postField.let { target.setParameter("facadeProjection", it.west, it.rear, it.du, it.dv) }
    }

    /** The pools of light fall on [more] as well: the grass that stands on this lawn. */
    fun light(more: List<MaterialInstance>) {
        more.forEach(::map)
        receivers = receivers + more
        // Tells them, and the rest once more, on the next frame.
        gardenPower = -1
    }

    /** What rain falls on, and the drive's own instance, where water stands. */
    fun rained() = surfaces.map { it.instance to if (it === drive) RainCoat.PAVING else RainCoat.FENCE }
    val driveway get() = drive?.instance

    fun gateHit(id: Int) = shown && build.elapsed == build.duration && leaves.any { it.surface.entity == id }
    fun lampHit(id: Int) = shown && (caps?.entity == id || inlays?.entity == id)
    fun open(id: Int): GateMove? = leaves.firstOrNull { it.surface.entity == id }?.let {
        it.toggle()
        GateMove(it === gate, it.opening, if (it === gate) garden.gate.middle() else garden.wicket.middle())
    }
    private fun List<com.buildplan.preview.math.Vec3>.middle() = if (isEmpty()) null else (first() + last()) * 0.5
    /** The fence is going up post by post. */
    val rising get() = shown && build.elapsed in 1 until build.duration

    fun update(show: Boolean, powered: Boolean, colour: LampTint, levels: LampLevels, nowMs: Long, instant: Boolean, building: Boolean): Boolean {
        var changed = false
        if (show != shown) {
            for (s in surfaces) if (show) scene.addEntity(s.entity) else scene.removeEntity(s.entity)
            shown = show
            changed = true
        }
        build.step(building, show, instant, nowMs)
        if (build.elapsed == build.duration) garden.built = true
        if (show && drawnMs != build.elapsed) {
            drawnMs = build.elapsed
            val speed = if (drawnMs < build.duration) 1f / FenceBuild.RISE_MS else 0f
            for (s in surfaces) s.instance.setParameter("assemble", drawnMs.toFloat(), speed, 0f, 0f)
            changed = true
        }
        // The grass can remain visible during a cutaway after the fence leaves the scene.
        val illuminate = show && powered && levels.garden > 0
        // A cap lights as its post rises. Fade the shared light pools in as the last bays settle.
        val fade = if (illuminate) ((build.elapsed - build.duration + 380) / 380f).coerceIn(0f, 1f) else 0f
        val powerChanged = lit != illuminate || tint != colour || levels.garden != gardenPower
        if (powerChanged || fade != groundFade) {
            groundFade = fade
            gardenPower = levels.garden
            val gain = if (illuminate) levels.power(true) else 0f
            val light = if (illuminate) floatArrayOf(2f * gain * colour.red, 2f * gain * colour.green, 2f * gain * colour.blue) else null
            for (target in receivers) {
                target.setParameter("postRadius", if (illuminate) PostField.radius(levels) / PostField.LIMIT else 0f)
                target.setParameter("lampColour", gain * fade * colour.red, gain * fade * colour.green, gain * fade * colour.blue)
            }
            pools = if (!illuminate) null else garden.postField.let { f -> SnowRenderer.Lamps(field, floatArrayOf(f.west, f.rear, f.du, f.dv),
                PostField.radius(levels) / PostField.LIMIT, gain * fade * colour.red, gain * fade * colour.green, gain * fade * colour.blue) }
            caps?.setEmission(light)
            inlays?.setEmission(light)
            lit = illuminate
            tint = colour
            changed = true
        }
        if (!show) return changed
        for (leaf in leaves) if (leaf.step(nowMs, instant)) changed = true
        return changed
    }

    fun destroy() {
        for (leaf in leaves) engine.transformManager.destroy(leaf.surface.entity)
        for (s in surfaces) {
            if (shown) scene.removeEntity(s.entity)
            s.destroy(engine)
        }
        engine.destroyTexture(field)
    }
}

/** Tell [instance] where the crests of [way] are: the pieces of [laid] hop as they pass. */
internal fun ripple(instance: MaterialInstance, way: WayRipple?, laid: WayRipple.Laid, now: Long) {
    if (way == null) { instance.setParameter("roofRipple", 1f, 0f, 0f, 0f); return }
    fun at(i: Int) = way.front(i, now).let { if (it == DeckRipple.NONE) it else (it - laid.from).toFloat() }
    instance.setParameter("waveFronts", at(1), at(2), at(3), at(4))
    val f = at(0)
    instance.setParameter("roofRipple", laid.scale.toFloat(), laid.heading, f, if (f == DeckRipple.NONE) 0f else -DeckRipple.HEIGHT)
}
