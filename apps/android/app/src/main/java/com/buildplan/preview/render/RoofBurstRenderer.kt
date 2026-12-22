package com.buildplan.preview.render

import com.buildplan.preview.presentation.RoofBurst
import com.buildplan.preview.presentation.RoofCoverBatch
import com.buildplan.preview.presentation.RoofRipple
import com.buildplan.preview.presentation.RoofWaves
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
        var startMs = -1L
        /** Pieces the crest had not reached when the wave was cut short never leave. */
        var untilS = NEVER
        var touched = false
        private var dose: RoofBurst.Dose? = null
        private var depth = 0f

        init {
            val b = of.burst
            RenderableManager.Builder(1).boundingBox(ModelEntities.boxOf(b.bounds)).culling(true).castShadows(false).receiveShadows(false)
                .priority(if (b.cloud.kind == RoofBurst.Kind.CHUNKS) SOLID else SOFT)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, of.vertices, of.indices, 0, b.cloud.indexCount)
                .material(0, instance).build(engine, entity)
            instance.setParameter("wind", b.wind.x.toFloat(), b.wind.y.toFloat(), b.wind.z.toFloat())
            if (b.cloud.kind != RoofBurst.Kind.CHUNKS) instance.setParameter("ground", groundY)
        }

        fun launch(start: Long, byHand: Boolean, dose: RoofBurst.Dose, depthM: Float, light: WorldLight, now: Long) {
            val cloud = of.burst.cloud
            val count = cloud.drawn(if (cloud.kind == RoofBurst.Kind.CHUNKS) dose.solid else dose.soft)
            if (count == 0) return
            val rm = engine.renderableManager
            rm.setGeometryAt(rm.getInstance(entity), 0, RenderableManager.PrimitiveType.TRIANGLES, of.vertices, of.indices, 0, count)
            startMs = start; untilS = NEVER; touched = byHand; this.dose = dose; depth = depthM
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
            val t = (now - startMs) / 1000f
            if (t > of.burst.cloud.lasts) { stop(); return }
            val last = if (d.snow) (if (of.burst.cloud.kind == RoofBurst.Kind.CHUNKS) depth else -depth) else 1f
            instance.setParameter("burst", t, d.size, untilS, last)
        }

        fun stop() {
            if (startMs < 0) return
            startMs = -1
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
    private var lastTouchedMs = Long.MIN_VALUE
    private var ownProgress = RoofRipple.REST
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
        val tiles = covers[key.roof] ?: return null
        val ground = groundY.toDouble()
        val ready = making.getOrPut(key) { Later { RoofBurst.of(scene, key.roof, tiles, ground, key.snow) } }.get() ?: return null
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

    /**
     * Follow the waves on [roof]: its own at [progress], or with [waves] those a finger started, each of which throws.
     * [dose] is what the weather gives one wave (null: a dry roof throws nothing), [standing] says whether a roof is
     * there to throw from. [now] is the frame clock. True when a frame is needed.
     */
    fun update(roof: String?, progress: Float, waves: RoofWaves?, dose: (Boolean) -> RoofBurst.Dose?, depthM: Float, standing: (String) -> Boolean, sun: WorldLight?, now: Long): Boolean {
        // The light is renewed after the waves are asked about: for that one frame the last one does.
        val light = sun ?: shone
        // Between waves only a look now and then whether the weather asks for buffers of its own.
        val awake = progress != RoofRipple.REST || ownProgress != RoofRipple.REST || waves != null || now - lookedMs !in 0 until LOOK_MS
        if (awake) lookedMs = now
        val here = if (awake && roof != null && light != null && standing(roof)) roof else null
        val worth = here?.let { dose(true) }
        val ready = if (here != null && worth != null) buffers(Key(here, worth.snow)) else null
        if (here != null && worth != null && ready != null && light != null) {
            if (waves != null) {
                for (i in 0 until MOST_WAVES) {
                    val start = waves.start(i) ?: break
                    if (start > now || start <= lastTouchedMs) continue
                    lastTouchedMs = start
                    // Made only now, too late for this wave: the next one throws.
                    if (now - start < LATE_MS) throwOff(Key(here, worth.snow), ready, start, true, worth, depthM, light, now)
                }
            } else if (progress != RoofRipple.REST && (ownProgress == RoofRipple.REST || progress < ownProgress)) {
                val start = now - (progress * RoofRipple.DURATION_MS).toLong()
                if (now - start < LATE_MS) dose(false)?.let { throwOff(Key(here, it.snow), ready, start, false, it, depthM, light, now) }
            }
        }
        val own = if (waves == null) progress else RoofRipple.REST
        // The roof's own wave gives way to a finger or a card over the house: what it has not reached stays where it is.
        if (own == RoofRipple.REST && ownProgress != RoofRipple.REST) for (d in draws) if (d.startMs >= 0 && !d.touched && d.untilS == NEVER) {
            val t = (now - d.startMs) / 1000f
            if (t < CUT_S) d.untilS = t
        }
        ownProgress = own
        var active = false
        for (d in draws) if (d.startMs >= 0) {
            active = true
            if (!standing(d.key.roof)) { d.stop(); continue }
            if (light != null && light !== shone) d.shine(light)
            d.clock(now)
        }
        shone = light
        return active
    }

    private fun throwOff(key: Key, ready: List<Buffers>, start: Long, byHand: Boolean, dose: RoofBurst.Dose, depthM: Float, light: WorldLight, now: Long) {
        for (b in ready) {
            val free = draws.firstOrNull { it.of === b && it.startMs < 0 }
                ?: if (draws.count { it.of === b } < MOST_WAVES + 1) Draw(key, b).also(draws::add) else draws.filter { it.of === b }.minBy { it.startMs }.also { it.stop() }
            free.launch(start, byHand, dose, depthM, light, now)
        }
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
        shone = null
        lastTouchedMs = Long.MIN_VALUE
        ownProgress = RoofRipple.REST
    }

    fun destroy() {
        release()
        for (m in listOfNotNull(chunks, veil)) engine.destroyMaterial(m)
        chunks = null; veil = null
    }

    private companion object {
        const val MOST_WAVES = 5
        const val LATE_MS = 450L
        const val LOOK_MS = 500L
        const val NEVER = 1_000f
        const val CUT_S = RoofRipple.DURATION_MS / 1000f - 0.1f
        /** After the glass (4, 5), the solid before the soft. */
        const val SOLID = 5
        const val SOFT = 6
    }
}
