package com.buildplan.preview.render

import com.buildplan.preview.presentation.HeldPlant
import com.buildplan.preview.presentation.Plant
import com.buildplan.preview.presentation.PlantBed
import com.buildplan.preview.presentation.PlantBody
import com.buildplan.preview.presentation.PlantKind
import com.buildplan.preview.presentation.PlantMesh
import com.buildplan.preview.presentation.PlantShapes
import com.buildplan.preview.presentation.PlantStand
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.Scenery
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The garden on the GPU: one draw a plant, one set of buffers a model, one material instance for all of them. A plant
 * that is moved is a transform; one that is added or removed is an entity. Nothing of the lawn, the fence or the island
 * is touched, and [update]'s `show` hides the whole garden at once.
 *
 * Like the rest of the scenery it is not in the pick map: the garden editor finds a plant by its own arithmetic.
 */
internal class PlantLayer(private val engine: Engine, private val scene: Scene, material: Material, lines: Material) {
    private class Model(val vertices: VertexBuffer, val indices: IndexBuffer, val count: Int, val box: Box)
    private class Standing(val body: PlantBody, val model: Int) {
        var entity = 0
        var ring = 0
        var ringPaint: MaterialInstance? = null
        var washed = false
    }

    private val models = HashMap<Int, Model>()
    private val standing = LinkedHashMap<Int, Standing>()
    private val paint = material.createInstance()
    /** The same look for the plant in hand, which alone can be washed over with a colour. */
    private val handPaint = material.createInstance()
    private val both = listOf(paint, handPaint)
    private val idle = lines.createInstance()
    private val chosenPaint = lines.createInstance()
    private val refused = lines.createInstance()
    private var thin: Model? = null
    private var bed: PlantBed? = null
    private var held: HeldPlant? = null
    private var chosen: Int? = null
    private var editing = false
    private var shown = false
    private var place: Scenery? = null
    private var windMs = Long.MIN_VALUE
    private var steppedMs = 0L
    private var ringFade = 0f
    private var wash = 0f
    private var waiting = false
    private var standNow: PlantStand? = null
    private val matrix = FloatArray(16)

    init {
        for (i in both) {
            i.setParameter("wind", 0f, 1f)
            i.setParameter("snow", 0f)
            i.setParameter("storybook", 0f)
            i.setParameter("wet", 0f)
            i.setParameter("wash", 0f, 0f, 0f, 0f)
        }
        chosenPaint.setParameter("baseColor", 0.23f, 1f, 0.74f, 0.95f)
        refused.setParameter("baseColor", 1f, 0.20f, 0.12f, 0.95f)
    }

    fun wet(amount: Float) { for (i in both) i.setParameter("wet", amount) }

    fun applyLook(mode: PresentationMode) {
        for (i in both) i.setParameter("storybook", if (mode == PresentationMode.FAIRYTALE) 1f else 0f)
    }

    /** How white the crowns are, 0..1. */
    fun snow(white: Float) { for (i in both) i.setParameter("snow", white) }

    /**
     * Follow the garden as it is now, in a [wind] of 0 (still) … 1 (a gale), the weather's own. [clockMs] is the house's own clock for the wind, or null to leave the leaves as
     * they are on this frame. What [stand] lets in after the rest grows in, one after another. True when a frame is needed.
     */
    fun update(
        show: Boolean, stand: PlantStand, at: Scenery?, next: PlantBed?, edit: Boolean, choice: Int?, inHand: HeldPlant?,
        clockMs: Long?, wind: Float, nowMs: Long, instant: Boolean,
    ): Boolean {
        val lot = at ?: return false
        var changed = false
        sent = false
        planted = 0
        if (place !== lot) {
            place = lot
            changed = true
        }
        if (next !== bed || inHand != held || edit != editing || choice != chosen || stand != standNow || waiting) {
            val rising = standNow != null && stand != standNow
            standNow = stand
            sync(next ?: PlantBed(), stand, inHand, edit || editing || rising, rising)
            changed = true
            if (edit != editing && edit) ringFade = if (instant) 1f else 0f
            bed = next
            held = inHand
            editing = edit
            chosen = choice
            rings()
        }
        if (!waiting) next?.let(::stock)
        if (show != shown) {
            shown = show
            for (s in standing.values) for (e in listOf(s.entity, s.ring)) if (e != 0) { if (show) scene.addEntity(e) else scene.removeEntity(e) }
            changed = true
        }
        val ms = (nowMs - steppedMs).coerceIn(0, 50)
        steppedMs = nowMs
        if (editing && ringFade < 1f && ms > 0) {
            ringFade = (ringFade + ms / 260f).coerceAtMost(1f)
            idle.setParameter("baseColor", 1f, 0.97f, 0.86f, 0.62f * ringFade)
            changed = true
        }
        // The colour of "not here" comes and goes, it does not blink.
        val wanted = inHand?.let { if (it.leaving) 0.35f else if (it.allowed) 0f else 0.5f } ?: 0f
        if (wash != wanted) {
            val step = if (instant) 1f else ms / 160f * 0.5f
            wash = if (wanted > wash) (wash + step).coerceAtMost(wanted) else (wash - step).coerceAtLeast(wanted)
            handPaint.setParameter("wash", 0.62f, 0.10f, 0.06f, wash)
            changed = true
        }
        val moved = changed
        var ended = false
        for (s in standing.values) if (s.body.step(ms, instant) || moved) {
            transform(s, lot)
            if (s.body.over) ended = true
            if (s.washed && !s.body.moving && !s.body.held) wash(s, false)
            changed = true
        }
        if (ended) standing.values.filter { it.body.over }.forEach { standing.remove(it.body.plant.seed); release(it) }
        if (show && clockMs != null && clockMs != windMs) {
            windMs = clockMs
            // Wrapped where every wave of the material has come round, so an hour of wind is as smooth as the first minute.
            val t = (clockMs % WIND_LOOP_MS) / 1000f
            for (i in both) i.setParameter("wind", t, 0.55f + 1.3f * wind)
            changed = true
        }
        return changed && show
    }

    private fun sync(next: PlantBed, stand: PlantStand, inHand: HeldPlant?, grown: Boolean, rising: Boolean) {
        waiting = false
        val wanted = HashSet<Int>()
        for (p in next.plants) if (p.seed != inHand?.plant?.seed && stand.shows(p)) { wanted += p.seed; put(p, null, grown, rising) }
        inHand?.let { wanted += it.plant.seed; put(it.plant, it, grown) }
        for ((seed, s) in standing) if (seed !in wanted) s.body.remove()
    }

    private fun put(plant: Plant, inHand: HeldPlant?, grown: Boolean, rising: Boolean = false) {
        val v = PlantShapes.variantOf(plant.seed)
        val key = PlantShapes.key(plant.kind, v)
        // Undone and planted anew, a number may come back as another kind.
        if (standing[plant.seed]?.let { it.model != key } == true) standing.remove(plant.seed)?.let(::release)
        val s = standing.getOrPut(plant.seed) { Standing(PlantBody(plant, grown, if (rising) plant.seed * 97L % 800 else 0L), key) }
        s.body.put(plant, inHand)
        if (s.entity == 0) {
            // A model still being made off this thread is asked for again on the next frame.
            val model = model(plant.kind, v, key)
            if (model == null || planted >= PLANTED_A_FRAME) { waiting = true; return }
            planted++
            s.entity = renderable(model, paint, shadows = true)
            if (shown) scene.addEntity(s.entity)
        }
        if (inHand != null && !s.washed) wash(s, true)
    }

    /**
     * The model [key], sent to the card the first time it is asked for: one a frame, as all the bushes of a garden sent
     * in the frame it was laid held that frame up (OWNER, 1443). Null while it is not there yet.
     */
    private fun model(kind: PlantKind, variant: Int, key: Int): Model? = models[key] ?: if (sent) null else
        PlantShapes.ready(kind, variant)?.let { upload(it) }?.also { models[key] = it; sent = true }

    /** What the garden will need is sent while it still waits for the house. */
    private fun stock(next: PlantBed) {
        if (stocked === next) return
        for (p in next.plants) {
            val v = PlantShapes.variantOf(p.seed)
            if (model(p.kind, v, PlantShapes.key(p.kind, v)) == null) return
        }
        stocked = next
    }
    private var sent = false
    private var planted = 0
    private var stocked: PlantBed? = null

    private fun wash(s: Standing, on: Boolean) {
        if (s.entity == 0) return
        s.washed = on
        val rm = engine.renderableManager
        rm.setMaterialInstanceAt(rm.getInstance(s.entity), 0, if (on) handPaint else paint)
    }

    private fun rings() {
        val rm = engine.renderableManager
        for ((seed, s) in standing) {
            if (!editing || s.body.gone) {
                if (s.ring != 0) { drop(s.ring); s.ring = 0; s.ringPaint = null }
                continue
            }
            val want = if (held?.plant?.seed == seed && held?.allowed == false) refused else if (chosen == seed || held?.plant?.seed == seed) chosenPaint else idle
            if (s.ring == 0) {
                s.ring = renderable(thin ?: ringModel().also { thin = it }, want, shadows = false)
                s.ringPaint = want
                if (shown) scene.addEntity(s.ring)
            } else if (s.ringPaint !== want) {
                s.ringPaint = want
                rm.setMaterialInstanceAt(rm.getInstance(s.ring), 0, want)
            }
        }
    }

    private fun transform(s: Standing, lot: Scenery) {
        val tm = engine.transformManager
        if (s.entity != 0) {
            s.body.place(lot.groundY + lot.terrain.at(lot.centreX + s.body.x, lot.centreZ + s.body.z), lot.centreX, lot.centreZ, matrix)
            // A singular matrix has no normals: nothing of it is seen at this size anyway.
            if (s.body.shown < 0.01) { matrix[0] = 0.01f; matrix[2] = 0f; matrix[5] = 0.01f; matrix[8] = 0f; matrix[10] = 0.01f }
            tm.setTransform(tm.getInstance(s.entity), matrix)
        }
        if (s.ring != 0) {
            val x = lot.centreX + s.body.x; val z = lot.centreZ + s.body.z
            s.body.ring(lot.groundY + lot.terrain.at(x, z), lot.centreX, lot.centreZ, matrix)
            // Flat on the slope it stands on.
            val sx = lot.terrain.slopeX(x, z).toFloat(); val sz = lot.terrain.slopeZ(x, z).toFloat()
            matrix[1] = matrix[0] * sx + matrix[2] * sz; matrix[9] = matrix[8] * sx + matrix[10] * sz
            tm.setTransform(tm.getInstance(s.ring), matrix)
        }
    }

    private fun renderable(model: Model, instance: MaterialInstance, shadows: Boolean): Int {
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1).boundingBox(model.box).culling(true).castShadows(shadows).receiveShadows(shadows).lightChannel(1, shadows)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, model.vertices, model.indices, 0, model.count)
            .material(0, instance).build(engine, entity)
        engine.transformManager.create(entity)
        return entity
    }

    private fun upload(mesh: PlantMesh): Model {
        val vb = VertexBuffer.Builder().bufferCount(1).vertexCount(mesh.vertexCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, PlantMesh.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, PlantMesh.STRIDE).normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 20, PlantMesh.STRIDE).normalized(VertexBuffer.VertexAttribute.COLOR)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.USHORT2, 24, PlantMesh.STRIDE).normalized(VertexBuffer.VertexAttribute.UV0)
            .build(engine)
        vb.setBufferAt(engine, 0, mesh.packed.duplicate())
        val ib = IndexBuffer.Builder().indexCount(mesh.indices.size).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)
        ib.setBuffer(engine, mesh.order.duplicate())
        // Room for the wind on every side.
        val pad = PlantMesh.SWAY_M
        return Model(vb, ib, mesh.indices.size, Box(
            (mesh.low[0] + mesh.high[0]) / 2, (mesh.low[1] + mesh.high[1]) / 2, (mesh.low[2] + mesh.high[2]) / 2,
            (mesh.high[0] - mesh.low[0]) / 2 + pad, (mesh.high[1] - mesh.low[1]) / 2 + 0.02f, (mesh.high[2] - mesh.low[2]) / 2 + pad))
    }

    /** A flat band of radius one, a twentieth wide. */
    private fun ringModel(): Model {
        val n = 56
        val points = ByteBuffer.allocateDirect(n * 2 * 12).order(ByteOrder.nativeOrder())
        val order = ByteBuffer.allocateDirect(n * 6 * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until n) {
            val a = 2 * PI * i / n
            for (r in doubleArrayOf(0.945, 1.0)) { points.putFloat((r * cos(a)).toFloat()); points.putFloat(0f); points.putFloat((r * sin(a)).toFloat()) }
            val p = i * 2
            val q = (i + 1) % n * 2
            for (k in intArrayOf(p, q, p + 1, q, q + 1, p + 1)) order.putShort(k.toShort())
        }
        points.rewind(); order.rewind()
        val vb = VertexBuffer.Builder().bufferCount(1).vertexCount(n * 2).attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12).build(engine)
        vb.setBufferAt(engine, 0, points)
        val ib = IndexBuffer.Builder().indexCount(n * 6).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)
        ib.setBuffer(engine, order)
        return Model(vb, ib, n * 6, Box(0f, 0f, 0f, 1f, 0.01f, 1f))
    }

    private fun drop(entity: Int) {
        scene.removeEntity(entity)
        engine.renderableManager.destroy(entity)
        engine.transformManager.destroy(entity)
        EntityManager.get().destroy(entity)
    }

    private fun release(s: Standing) {
        if (s.entity != 0) drop(s.entity)
        if (s.ring != 0) drop(s.ring)
        s.entity = 0
        s.ring = 0
    }

    /** Another house: its garden stands there at once. The models stay for it. */
    fun clear() {
        standing.values.forEach(::release)
        standing.clear()
        bed = null
        held = null
        chosen = null
        editing = false
        standNow = null
        place = null
    }

    fun destroy() {
        clear()
        for (m in models.values + listOfNotNull(thin)) {
            engine.destroyVertexBuffer(m.vertices)
            engine.destroyIndexBuffer(m.indices)
        }
        models.clear()
        thin = null
        for (i in both + listOf(idle, chosenPaint, refused)) engine.destroyMaterialInstance(i)
    }

    private companion object {
        /** So many of a garden are set out a frame. */
        private const val PLANTED_A_FRAME = 6
        /** Long enough that nobody sees the seam, short enough for the wind's clock to stay exact. */
        const val WIND_LOOP_MS = 628_319L
    }
}
