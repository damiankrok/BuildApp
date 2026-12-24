package com.buildplan.preview.render

import com.buildplan.preview.presentation.BurstWaves
import com.buildplan.preview.presentation.RoofBurst
import com.buildplan.preview.presentation.RoofCoverBatch
import com.buildplan.preview.presentation.RoofRipple
import com.buildplan.preview.presentation.RoofWaves
import com.buildplan.preview.presentation.SnowSweep
import com.buildplan.preview.presentation.WorldLight
import com.buildplan.preview.scene.ModelScene
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer

/**
 * What the tiles' waves throw (`presentation.RoofBurst`), on the GPU. One set of buffers a roof and kind of weather,
 * made off this thread the first time it snows or rains on it; a wave is one or two draws of them with a clock of its
 * own. Nothing is in the scene between waves, and nothing of it answers a touch: the materials blend, so the pass that
 * reads what lies under a finger never sees them.
 */
internal class RoofBurstRenderer(private val engine: Engine, private val scene: Scene, private val load: (String) -> Material) {
    private class Buffers(val burst: RoofBurst, val vertices: VertexBuffer, val indices: IndexBuffer)
    private data class Key(val roof: String, val snow: Boolean)

    /** One draw of one wave. It is kept for the next wave of the same roof. */
    private inner class Draw(val key: Key, val of: Buffers) {
        val instance: MaterialInstance = material(of.burst.cloud.kind).createInstance()
        val entity = EntityManager.get().create()
        var wave: BurstWaves.Wave? = null
            private set
        private var dose: RoofBurst.Dose? = null
        private var depth = 0f

        init {
            val b = of.burst
            RenderableManager.Builder(1).boundingBox(ModelEntities.boxOf(b.bounds)).culling(true).castShadows(false).receiveShadows(false)
                .priority(if (b.cloud.kind == RoofBurst.Kind.CHUNKS) SOLID else SOFT)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, of.vertices, of.indices, 0, b.cloud.indexCount)
                .material(0, instance).build(engine, entity)
            instance.setParameter("wind", b.wind.x.toFloat(), b.wind.y.toFloat(), b.wind.z.toFloat())
            // What goes over the rim falls on past the lawn.
            if (b.cloud.kind != RoofBurst.Kind.CHUNKS) instance.setParameter("ground", if (key.roof == SnowSweep.DRIVE) groundY - 60f else groundY)
        }

        fun launch(wave: BurstWaves.Wave, dose: RoofBurst.Dose, depthM: Float, light: WorldLight, now: Long) {
            val cloud = of.burst.cloud
            val count = cloud.drawn(if (cloud.kind == RoofBurst.Kind.CHUNKS) dose.solid else dose.soft)
            if (count == 0) return
            val rm = engine.renderableManager
            rm.setGeometryAt(rm.getInstance(entity), 0, RenderableManager.PrimitiveType.TRIANGLES, of.vertices, of.indices, 0, count)
            this.wave = wave; this.dose = dose; depth = depthM
            shine(light)
            clock(now)
            scene.addEntity(entity)
        }

        fun shine(l: WorldLight) {
            instance.setParameter("sunlight", l.sun[0], l.sun[1], l.sun[2])
            instance.setParameter("above", l.above[0], l.above[1], l.above[2])
            instance.setParameter("toSun", l.toSun[0], l.toSun[1], l.toSun[2])
            if (of.burst.cloud.kind == RoofBurst.Kind.CHUNKS) instance.setParameter("below", l.below[0], l.below[1], l.below[2])
        }

        /** The wave's own time, seconds; the draw leaves the scene when its last piece has gone. */
        fun clock(now: Long) {
            val d = dose ?: return
            val w = wave ?: return
            val t = w.age(now)
            if (t > of.burst.cloud.lasts) { stop(); return }
            val last = if (d.snow) (if (of.burst.cloud.kind == RoofBurst.Kind.CHUNKS) depth else -depth) else 1f
            instance.setParameter("burst", t, d.size, w.untilS, last)
        }

        fun stop() {
            if (wave == null) return
            wave = null
            scene.removeEntity(entity)
        }

        fun destroy() {
            stop()
            engine.renderableManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyMaterialInstance(instance)
        }
    }

    private var chunks: Material? = null
    private var veil: Material? = null
    private fun material(kind: RoofBurst.Kind) =
        if (kind == RoofBurst.Kind.CHUNKS) chunks ?: load("materials/chunks.filamat").also { chunks = it }
        else veil ?: load("materials/veil.filamat").also { veil = it }

    private var model: ModelScene? = null
    private var covers: Map<String, RoofCoverBatch> = emptyMap()
    private var groundY = 0f
    private val making = LinkedHashMap<Key, Later<List<RoofBurst>>>()
    private val made = HashMap<Key, List<Buffers>>()
    private val draws = ArrayList<Draw>()
    private var shone: WorldLight? = null
    private val waves = BurstWaves()
    private var lookedMs = Long.MIN_VALUE / 2

    fun open(scene: ModelScene, tiles: Map<String, RoofCoverBatch>, groundY: Double) {
        release()
        model = scene
        covers = tiles
        this.groundY = groundY.toFloat()
    }

    private fun buffers(key: Key): List<Buffers>? {
        made[key]?.let { return it }
        val scene = model ?: return null
        val place = places[key.roof]
        val tiles = covers[key.roof]
        if (place == null && tiles == null) return null
        val ground = groundY.toDouble()
        val ready = making.getOrPut(key) { Later { place?.lumps() ?: RoofBurst.of(scene, key.roof, requireNotNull(tiles), ground, key.snow) } }.get() ?: return null
        making.remove(key)
        return ready.filter { it.cloud.count > 0 }.map { b ->
            val c = b.cloud
            val vb = VertexBuffer.Builder().vertexCount(c.vertexCount).bufferCount(1)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, RoofBurst.STRIDE)
                .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 12, RoofBurst.STRIDE).normalized(VertexBuffer.VertexAttribute.COLOR)
                .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.FLOAT4, 16, RoofBurst.STRIDE)
                .attribute(VertexBuffer.VertexAttribute.CUSTOM1, 0, VertexBuffer.AttributeType.FLOAT4, 32, RoofBurst.STRIDE)
                .attribute(VertexBuffer.VertexAttribute.CUSTOM2, 0, VertexBuffer.AttributeType.FLOAT4, 48, RoofBurst.STRIDE)
                .attribute(VertexBuffer.VertexAttribute.CUSTOM3, 0, VertexBuffer.AttributeType.SHORT4, 64, RoofBurst.STRIDE).normalized(VertexBuffer.VertexAttribute.CUSTOM3)
                .build(engine)
            vb.setBufferAt(engine, 0, c.vertices.duplicate())
            val ib = IndexBuffer.Builder().indexCount(c.indexCount).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)
            ib.setBuffer(engine, c.indices.duplicate())
            Buffers(b, vb, ib)
        }.also { made[key] = it }
    }

    private var places: Map<String, SnowSweep.Region> = emptyMap()
    private var placesOf: SnowSweep? = null

    /** The places of the plot that a touch clears: what they throw is worked out while the snow lies, not when it is asked for. */
    fun prepare(sweep: SnowSweep) {
        if (sweep !== placesOf) {
            for (id in places.keys) {
                val key = Key(id, true)
                making.remove(key)?.drop()
                for (d in draws.filter { it.key == key }) { d.destroy(); draws.remove(d) }
                for (b in made.remove(key).orEmpty()) { engine.destroyVertexBuffer(b.vertices); engine.destroyIndexBuffer(b.indices) }
            }
            placesOf = sweep
            places = sweep.regions.associateBy { it.id }
        }
        for (id in places.keys) buffers(Key(id, true))
    }

    /** The front sets off over place [id] at [startMs] of the frame clock. */
    fun clear(id: String, startMs: Long, dose: RoofBurst.Dose, depthM: Float, now: Long) {
        val light = shone ?: return
        for (b in buffers(Key(id, true)).orEmpty()) free(Key(id, true), b).launch(BurstWaves.Wave(id, startMs, true), dose, depthM, light, now)
    }

    /** The light of now, for whoever throws before any roof has. */
    fun lit(by: WorldLight?) { if (shone == null && by != null) shone = by }

    /**
     * Follow the waves on [roof]: its own at [progress], or with [touched] those a finger started, each of which throws.
     * [dose] is what the weather gives one wave (null: a dry roof throws nothing), [standing] says whether a roof is
     * there to throw from. [now] is the frame clock. True when a frame is needed.
     */
    fun update(roof: String, progress: Float, touched: RoofWaves?, dose: (Boolean) -> RoofBurst.Dose?, depthM: Float, standing: (String) -> Boolean, sun: WorldLight?, now: Long): Boolean {
        // The light is renewed after the waves are asked about: for that one frame the last one does.
        val light = sun ?: shone
        // Between waves only a look now and then whether the weather asks for buffers of its own.
        if (progress != RoofRipple.REST || touched != null || waves.busy || now - lookedMs !in 0 until LOOK_MS) {
            lookedMs = now
            val worth = if (light != null && standing(roof)) dose(touched != null) else null
            val ready = worth?.let { buffers(Key(roof, it.snow)) }
            // A wave that comes before the buffers are made throws nothing; the next one does.
            for (w in waves.follow(roof.takeIf { ready != null }, progress, touched, now)) if (worth != null && light != null) for (b in ready.orEmpty()) free(Key(roof, worth.snow), b).launch(w, worth, depthM, light, now)
        }
        var active = false
        for (d in draws) if (d.wave != null) {
            active = true
            if (d.key.roof !in places && !standing(d.key.roof)) { d.stop(); continue }
            if (light != null && light !== shone) d.shine(light)
            d.clock(now)
        }
        if (light != null) shone = light
        return active
    }

    /** A draw of [b] at rest, a new one, or the one longest under way. */
    private fun free(key: Key, b: Buffers): Draw {
        val all = draws.filter { it.of === b }
        return all.firstOrNull { it.wave == null } ?: if (all.size <= BurstWaves.MOST) Draw(key, b).also(draws::add) else all.minBy { it.wave?.startMs ?: 0L }.also { it.stop() }
    }

    fun release() {
        for (d in draws) d.destroy()
        draws.clear()
        for (b in made.values.flatten()) { engine.destroyVertexBuffer(b.vertices); engine.destroyIndexBuffer(b.indices) }
        made.clear()
        for (l in making.values) l.drop()
        making.clear()
        model = null
        covers = emptyMap()
        places = emptyMap()
        placesOf = null
        shone = null
        waves.clear()
    }

    fun destroy() {
        release()
        for (m in listOfNotNull(chunks, veil)) engine.destroyMaterial(m)
        chunks = null; veil = null
    }

    private companion object {
        const val LOOK_MS = 500L
        /** After the glass (4, 5), the solid before the soft. */
        const val SOLID = 5
        const val SOFT = 6
    }
}
