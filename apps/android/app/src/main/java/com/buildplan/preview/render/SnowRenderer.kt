package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.RoofCoverBatch
import com.buildplan.preview.presentation.SnowCover
import com.buildplan.preview.presentation.SnowShown
import com.buildplan.preview.presentation.SnowFall
import com.buildplan.preview.presentation.SnowGround
import com.buildplan.preview.presentation.SnowLook
import com.buildplan.preview.presentation.SnowPart
import com.buildplan.preview.presentation.SnowSweep
import com.buildplan.preview.presentation.SnowPlace
import com.buildplan.preview.scene.ModelScene
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.VertexBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What stands under the sky: the snow is made for it once and kept while it stays so. */
internal class SnowKey(val scene: ModelScene, val standing: Set<String>, val covers: List<RoofCoverBatch>, val garden: Garden?, val ground: SnowGround) {
    override fun equals(other: Any?) = other is SnowKey && scene === other.scene && garden === other.garden && ground == other.ground &&
        (standing === other.standing || standing == other.standing)
    override fun hashCode() = ground.hashCode() * 31 + standing.size
    /** The same house, whatever the plot round it. */
    fun sameHouse(o: SnowKey) = scene === o.scene && ground == o.ground && (standing === o.standing || standing == o.standing)
}

/** The snow of the states asked for lately: one worker off the main thread, the newest wish first. */
internal object SnowBuffers {
    private val kept = LinkedHashMap<SnowKey, SnowCover>()
    private var wanted: SnowKey? = null
    private var working = false

    /** The snow on [key] if it is ready; otherwise null, and it is being made. Never waits. */
    fun get(key: SnowKey): SnowCover? = synchronized(kept) {
        kept[key]?.let { return it }
        wanted = key
        if (!working) { working = true; Thread({ work() }, "snow").apply { isDaemon = true }.start() }
        null
    }

    /** Another house: nothing of the old one is held. */
    fun clear() = synchronized(kept) { kept.clear(); wanted = null }

    private fun work() {
        while (true) {
            val key = synchronized(kept) { wanted?.takeIf { it !in kept } ?: run { working = false; return } }
            val made = try { SnowCover.of(key.scene, key.standing, key.covers, key.garden, key.ground) }
                catch (t: Throwable) { synchronized(kept) { working = false; wanted = null }; throw t }
            synchronized(kept) {
                if (wanted == null) return@synchronized
                kept[key] = made
                while (kept.size > 2) kept.remove(kept.keys.first())
            }
        }
    }
}

/**
 * The snow on the GPU. The meshes are made off this thread the first time snow lies on a state of the house, uploaded
 * once, and grown, thinned and melted by one parameter; a step of the weather never touches a vertex.
 *
 * What lies on a part of the house goes with that part: taken off, isolated or on its way into place, its triangles
 * are left out ([SnowPart.runs]), and nothing is laid on what that uncovers. None of it is an object of its own: a touch
 * that finds snow goes to what lies under it ([ownerAt]).
 */
internal class SnowRenderer(private val engine: Engine, private val scene: Scene, private val load: (String) -> Material) {
    /** What the fence lamps throw on the ground (`GardenRenderer`). */
    class Lamps(val field: Texture, val frame: FloatArray, val radius: Float, val red: Float, val green: Float, val blue: Float)

    /** What is on screen now, from the renderer's own books. */
    class View(
        /** Snow is drawn in this look and view at all. */
        val drawn: Boolean,
        /** The objects in the scene, and those of them on their way into place. */
        val shown: Set<String>, val away: Set<String>,
        /** The plot and the fence: whether each is drawn. */
        val ground: Boolean, val fence: Boolean,
        val gate: FloatArray?, val wicket: FloatArray?,
        /** The objects cut at the end of the lowest storey. */
        val low: Set<String> = emptySet(),
    )

    private var solid: Material? = null
    private var patchy: Material? = null
    private val pools = TextureSampler(TextureSampler.MinFilter.LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE)
    private var dark: Texture? = null

    private inner class Body(val part: SnowPart) {
        val entity = EntityManager.get().create()
        private val vertices = VertexBuffer.Builder().vertexCount(part.vertexCount).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, SnowPart.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, SnowPart.STRIDE).normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.SHORT4, 20, SnowPart.STRIDE).normalized(VertexBuffer.VertexAttribute.CUSTOM0)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM1, 0, VertexBuffer.AttributeType.UBYTE4, 28, SnowPart.STRIDE).normalized(VertexBuffer.VertexAttribute.CUSTOM1)
            .build(engine)
        private val indices = IndexBuffer.Builder().indexCount(part.indices.size).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
        private val whole = requireNotNull(solid).createInstance()
        private val torn = requireNotNull(patchy).createInstance()
        val instances = listOf(whole, torn)
        private var bound = whole
        private var drawn: List<SnowPart.Run> = emptyList()
        private var inScene = false
        /** How much of the depth has settled here since it came into view, 0..1. */
        private var settled = 0f
        private var depth = -1f
        private var broken = false

        init {
            vertices.setBufferAt(engine, 0, part.vertices.duplicate().order(ByteOrder.nativeOrder()))
            RenderableManager.Builder(1).boundingBox(ModelEntities.boxOf(part.bounds)).culling(true)
                // Before the lid that keeps everything else out of the pit (`BuildStages`).
                .priority(if (part.place == SnowPlace.PIT) 0 else 4).lightChannel(1, true)
                .castShadows(part.place == SnowPlace.HOUSE || part.place == SnowPlace.PIT).receiveShadows(true)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, part.indices.size)
                .material(0, bound).build(engine, entity)
            engine.transformManager.create(entity)
        }

        private fun fill(runs: List<SnowPart.Run>) {
            val count = runs.sumOf { it.count }
            val bytes = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
            val ints = bytes.asIntBuffer()
            for (r in runs) ints.put(part.indices, r.first, r.count)
            indices.setBuffer(engine, bytes)
            val rm = engine.renderableManager
            rm.setGeometryAt(rm.getInstance(entity), 0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, count)
        }

        private var standsAt = FloatArray(0)

        /** With the leaf it lies on; nothing to do while that stands still. */
        fun place(matrix: FloatArray) {
            if (matrix.contentEquals(standsAt)) return
            standsAt = matrix.copyOf()
            engine.transformManager.run { setTransform(getInstance(entity), matrix) }
        }

        /** Metres drawn here now, 0 while it is not in the scene. */
        val drawnDepth get() = if (inScene) depth.coerceAtLeast(0f) else 0f

        /** True when a frame is needed. */
        fun update(runs: List<SnowPart.Run>, lies: Float, stepMs: Long, instant: Boolean): Boolean {
            val waved = wavesOn(this)
            val want = runs.isNotEmpty() && lies > 0f
            if (!want) {
                settled = 0f
                if (!inScene) return false
                inScene = false
                scene.removeEntity(entity)
                return true
            }
            if (runs != drawn) { fill(runs); drawn = runs; depth = -1f }
            settled = if (instant) 1f else (settled + stepMs / SETTLE_MS).coerceAtMost(1f)
            val now = lies * settled * (2 - settled)
            var changed = false
            if (now != depth || waved != broken || waved) {
                depth = now
                broken = waved
                if (waved) wave(torn)
                // Broken snow has gaps: only the dearer material can leave them out.
                val i = if (now < SnowShown.PATCHY || waved) torn else whole
                if (!waved) torn.setParameter("wave", 0f, 0f, 0f, 0f)
                i.setParameter("depth", now)
                if (i !== bound) { bound = i; engine.renderableManager.run { setMaterialInstanceAt(getInstance(entity), 0, i) } }
                changed = true
            }
            if (!inScene) { inScene = true; scene.addEntity(entity); changed = true }
            return changed
        }

        /** As it lay a moment ago: another plot is no reason for the roof to be snowed in again. */
        fun settle() { settled = 1f }

        fun destroy() {
            if (inScene) scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            engine.transformManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
            for (i in instances) engine.destroyMaterialInstance(i)
        }
    }

    /** What a touch has cleared of the plot: the picture of its places, and their clocks. */
    private val clearing = SnowSweep.Clearing()
    private var sweepOf: Pair<ModelScene, Garden>? = null
    private var sweeping: Later<SnowSweep>? = null
    private var sweepPicture: Texture? = null
    var sweep: SnowSweep? = null
        private set
    private val sharp = TextureSampler(TextureSampler.MinFilter.NEAREST, TextureSampler.MagFilter.NEAREST, TextureSampler.WrapMode.CLAMP_TO_EDGE)

    /** Clear [place] from [now] on the frame clock; false where nothing lies on it. */
    fun clear(place: SnowSweep.Region, now: Long, atOnce: Boolean): Boolean = depth > 0.004f && clearing.start(place, now, depth, atOnce)
    fun clears(place: SnowSweep.Region, now: Long): Float? = clearing.running(place.number, now)

    /** Another plot or another version of the house has other places; what was cleared there is snowed in. */
    private fun plan(key: SnowKey) {
        val garden = key.garden
        val of = garden?.let { key.scene to it }
        if (of?.first === sweepOf?.first && of?.second === sweepOf?.second) {
            val made = sweeping?.get() ?: return
            sweeping = null
            clearing.clear()
            sweep = made
            sweepPicture?.let(engine::destroyTexture)
            sweepPicture = Texture.Builder().width(SnowSweep.SIZE).height(SnowSweep.SIZE).levels(1).sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8).build(engine).also {
                val bytes = ByteBuffer.allocateDirect(made.pixels.size)
                bytes.put(made.pixels).rewind()
                it.setImage(engine, 0, Texture.PixelBufferDescriptor(bytes, Texture.Format.RGBA, Texture.Type.UBYTE))
            }
            swept()
            return
        }
        sweepOf = of
        sweeping?.drop()
        sweeping = of?.let { (s, g) -> Later { SnowSweep.of(s, g) } }
    }

    private fun swept() {
        val map = sweep ?: return
        val picture = sweepPicture ?: return
        for (b in bodies) if (b.part.place == SnowPlace.GROUND || b.part.place == SnowPlace.HOUSE) for (i in b.instances) {
            i.setParameter("sweeps", picture, sharp)
            i.setParameter("sweepPlan", map.west.toFloat(), map.rear.toFloat(), map.du, map.dv)
        }
        clock()
    }

    private fun clock() {
        val map = sweep ?: return
        val c = clearing.clocks
        for (b in bodies) if (b.part.place == SnowPlace.GROUND || b.part.place == SnowPlace.HOUSE) for (i in b.instances) {
            i.setParameter("sweepA", c[0], c[1], c[2], c[3])
            i.setParameter("sweepB", c[4], c[5], c[6], c[7])
            i.setParameter("sweepOn", SnowSweep.heap(fall.depth), if (clearing.any) 1f else 0f, map.top.toFloat())
        }
    }

    private val fall = SnowFall()
    /** What the hopping tiles do to the snow on them. */
    val waves = com.buildplan.preview.presentation.SnowWaves()
    private val fronts = FloatArray(com.buildplan.preview.presentation.SnowWaves.MOST)
    /** The run of the waving roof in the draw it is in. */
    private var waveRun = -1

    private fun wavesOn(b: Body): Boolean {
        val id = waves.roof ?: return false
        if (b.part.place != SnowPlace.HOUSE) return false
        waveRun = b.part.runs.indexOfFirst { it.owner == id }
        return waveRun >= 0
    }

    private fun wave(i: MaterialInstance) {
        i.setParameter("wave", if (waves.alongX) 1f else 0f, if (waves.alongX) 0f else 1f, fronts[0], com.buildplan.preview.presentation.SnowWaves.HIGHEST)
        i.setParameter("waveFronts", fronts[1], fronts[2], fronts[3], fronts[4])
        i.setParameter("waveHarm", waves.speed.toFloat(), waves.harm, waveRun.toFloat())
    }

    private var key: SnowKey? = null
    private var sinceMs = 0L
    private var laid: SnowKey? = null
    private var bodies: List<Body> = emptyList()
    private var cover: SnowCover? = null
    private var lamps: Lamps? = null
    private var look: SnowLook? = null
    private var soaked = 0f
    private var steppedMs = 0L
    private var filtered: Triple<Set<String>, Set<String>, List<List<SnowPart.Run>>>? = null
    /** The house as it stands now, while what lies is still the snow of the version before it. */
    private var bridged: ModelScene? = null
    /** What of that version stands no longer, or elsewhere: its snow went with it. */
    private var moved: Set<String> = emptySet()
    private var filteredLow: Set<String> = emptySet()

    /** Another version of the house: what stands as it stood keeps its snow until the new snow is made. */
    fun follow(change: HouseChange) {
        if (laid == null) return
        bridged = change.scene
        moved = moved + change.touched
        filtered = null
    }

    /** Metres shown on open ground now. */
    val depth get() = fall.depth

    /** How much of the depth lies on the ground at a place: what walks there stands on it. */
    fun share(x: Double, z: Double): Float = (cover?.share(x, z) ?: 0f) * if (clearing.any) 1f - (sweep?.taken(x, z, clearing.clocks) ?: 0f) else 1f

    /**
     * Follow the house as it stands. While it is [moving] no snow is made for a state that has none yet; what lies on
     * the same state already stays. [centimetres]: what lies outside; [look]: how it
     * takes the light of this weather; [soaked]: how wet the rain has made it, 0..1. True when a frame is needed.
     */
    fun update(now: SnowKey, moving: Boolean, view: View, centimetres: Float, light: Lamps?, look: SnowLook, soaked: Float, nowMs: Long, instant: Boolean, clockMs: Long, falls: Float): Boolean {
        val stepMs = (nowMs - steppedMs).coerceIn(0, 50)
        steppedMs = nowMs
        waves.step(nowMs)
        waves.fronts(nowMs, fronts)
        if (centimetres <= 0f && fall.depth == 0f && fall.resting) return bodies.fold(false) { any, b -> b.update(emptyList(), 0f, 0, true) || any }
        if (moving || now != key) { key = now; sinceMs = nowMs }
        if (view.drawn && centimetres > 0f && laid != now && !moving && (instant || bridged === now.scene || nowMs - sinceMs >= STILL_MS)) SnowBuffers.get(now)?.let { made -> this.look = look; this.soaked = soaked; lay(now, made) }
        val fits = laid == now
        val bridge = !fits && bridged === now.scene
        // Another plot round the same house: the house keeps its snow until the new one is ready.
        val kept = !fits && (bridge || laid?.sameHouse(now) == true)
        if (!fits && !kept) fall.reset()
        else fall.step(SnowShown.of(centimetres), nowMs, instant)
        plan(now)
        var changed = clearing.step(clockMs, fall.depth, falls)
        if (changed) clock()
        if (light !== lamps && fits) { lamps = light; shine(light); changed = true }
        if ((look !== this.look || soaked != this.soaked) && bodies.isNotEmpty()) { this.look = look; this.soaked = soaked; colour(); changed = true }
        val filter = filtered?.takeIf { it.first === view.shown && it.second === view.away && filteredLow === view.low } ?: Triple(view.shown, view.away, bodies.map { b ->
            if (b.part.place == SnowPlace.HOUSE || b.part.place == SnowPlace.GROUND) b.part.runs.filter { it.owner.isEmpty() || it.owner in view.shown && it.owner !in view.away && it.owner !in moved && !(it.over && it.owner in view.low) } else b.part.runs
        }).also { filtered = it; filteredLow = view.low }
        for ((i, b) in bodies.withIndex()) {
            val on = view.drawn && when (b.part.place) {
                SnowPlace.HOUSE -> fits || kept
                SnowPlace.GROUND -> (fits || bridge) && view.ground
                SnowPlace.PIT -> fits || bridge
                SnowPlace.FENCE -> (fits || bridge) && view.fence
                SnowPlace.GATE -> (fits || bridge) && view.fence && view.gate != null
                SnowPlace.WICKET -> (fits || bridge) && view.fence && view.wicket != null
            }
            if (on) (if (b.part.place == SnowPlace.GATE) view.gate else if (b.part.place == SnowPlace.WICKET) view.wicket else null)?.let(b::place)
            if (b.update(if (on) filter.third[i] else emptyList(), fall.depth, stepMs, instant)) changed = true
        }
        return changed || view.drawn && !fall.resting
    }

    private fun lay(on: SnowKey, made: SnowCover) {
        val again = bridged === on.scene
        val before = again || laid?.sameHouse(on) == true
        bridged = null
        moved = emptySet()
        for (b in bodies) b.destroy()
        if (solid == null) solid = load("materials/snow.filamat")
        if (patchy == null) patchy = load("materials/snowpatches.filamat")
        bodies = made.parts.map(::Body)
        if (before) for (b in bodies) if (again || b.part.place == SnowPlace.HOUSE) b.settle()
        cover = made
        laid = on
        filtered = null
        lamps = null
        shine(null)
        colour()
        swept()
    }

    private fun colour() {
        val l = look ?: return
        for (b in bodies) for (i in b.instances) {
            i.setParameter("hue", l.hue[0], l.hue[1], l.hue[2])
            i.setParameter("glint", l.glint)
            i.setParameter("soaked", soaked)
        }
    }

    private fun shine(l: Lamps?) {
        val none = dark ?: Texture.Builder().width(1).height(1).levels(1).sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.R8).build(engine).also {
            it.setImage(engine, 0, Texture.PixelBufferDescriptor(ByteBuffer.allocateDirect(1), Texture.Format.R, Texture.Type.UBYTE))
            dark = it
        }
        for (b in bodies) for (i in b.instances) {
            i.setParameter("lamps", l?.field ?: none, pools)
            if (sweepPicture == null || b.part.place != SnowPlace.GROUND && b.part.place != SnowPlace.HOUSE) i.setParameter("sweeps", none, sharp)
            i.setParameter("lampRadius", if (b.part.place == SnowPlace.GROUND) l?.radius ?: 0f else 0f)
            if (l != null) {
                i.setParameter("lampField", l.frame[0], l.frame[1], l.frame[2], l.frame[3])
                i.setParameter("lampColour", l.red, l.green, l.blue)
            }
        }
    }

    /** The snow drawn as [entity], for a touch that found it; null when it is none of it. */
    fun touched(entity: Int): SnowPlace? = bodies.firstOrNull { it.entity == entity }?.part?.place

    /** What the touched snow lies on, along the ray of the finger: an object's id, or null for the plot. */
    fun ownerAt(entity: Int, from: Vec3, along: Vec3): String? =
        bodies.firstOrNull { it.entity == entity }?.let { it.part.ownerAt(from, along, it.drawnDepth.toDouble()) }?.takeIf { it.isNotEmpty() }

    /** The garden's light map is about to go. */
    fun forgetLamps() { if (lamps != null) { lamps = null; shine(null) } }

    /** Another house. */
    fun release() {
        for (b in bodies) b.destroy()
        bodies = emptyList()
        cover = null
        laid = null
        bridged = null
        moved = emptySet()
        key = null
        lamps = null
        filtered = null
        fall.reset()
        waves.clear()
        clearing.clear()
        sweeping?.drop()
        sweeping = null
        sweepOf = null
        sweep = null
        sweepPicture?.let(engine::destroyTexture)
        sweepPicture = null
        SnowBuffers.clear()
    }

    fun destroy() {
        release()
        dark?.let { engine.destroyTexture(it) }
        for (m in listOfNotNull(solid, patchy)) engine.destroyMaterial(m)
        dark = null; solid = null; patchy = null
    }

    private companion object {
        /** The house has to stand still for this long before snow is made for it: a build runs through many states. */
        const val STILL_MS = 350L
        /** What comes into view snowed in settles in this time. */
        const val SETTLE_MS = 900f
    }
}
