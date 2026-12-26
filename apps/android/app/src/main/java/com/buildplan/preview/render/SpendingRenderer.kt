package com.buildplan.preview.render

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.RoomBlock
import com.buildplan.preview.presentation.SectorSolid
import com.buildplan.preview.presentation.SolidWriter
import com.buildplan.preview.presentation.SpendingForm
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer
import java.nio.ByteBuffer

/** Draws the [SpendingForm]: made when the statistics are first opened, gone with the house. */
internal class SpendingRenderer(private val engine: Engine, private val scene: Scene, private val material: Material) {
    private inner class Solid(vertexCount: Int, indexCount: Int, indexData: ByteBuffer, bounds: Bounds) {
        val instance: MaterialInstance = material.createInstance().also { it.setParameter("roughness", 0.42f); it.setParameter("reflectance", 0.5f) }
        val entity = EntityManager.get().create()
        val vertices: VertexBuffer = VertexBuffer.Builder().vertexCount(vertexCount).bufferCount(1)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, SolidWriter.STRIDE)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, SolidWriter.STRIDE)
            .normalized(VertexBuffer.VertexAttribute.TANGENTS).build(engine)
        private val indices: IndexBuffer = IndexBuffer.Builder().indexCount(indexCount).bufferType(IndexBuffer.Builder.IndexType.UINT).build(engine)
        private val matrix = FloatArray(16).also { it[0] = 1f; it[5] = 1f; it[10] = 1f; it[15] = 1f }
        private var shown = false
        private var colour = 0
        private var back = -1f
        private var glow = -1f

        init {
            indices.setBuffer(engine, indexData)
            RenderableManager.Builder(1).boundingBox(ModelEntities.boxOf(bounds)).culling(true).castShadows(true).receiveShadows(true).lightChannel(1, true)
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, 0, indexCount).material(0, instance).build(engine, entity)
            engine.transformManager.create(entity)
        }

        fun paint(to: Int, aside: Float, night: Float) {
            if (to == colour && aside == back && night == glow) return
            colour = to; back = aside; glow = night
            val r = linear(to shr 16 and 255); val g = linear(to shr 8 and 255); val b = linear(to and 255)
            // Standing aside it keeps its colour, paler and greyer.
            val grey = 0.35f * (r + g + b) / 3 + 0.12f
            fun c(v: Float) = v + (grey - v) * 0.62f * aside
            instance.setParameter("baseColor", c(r), c(g), c(b), 1f)
            // After dark the lamps do not reach it: just enough of its own to be read by.
            instance.setParameter("emissive", c(r) * night, c(g) * night, c(b) * night)
        }

        fun place(want: Boolean, x: Double, y: Double, z: Double, tall: Float) {
            if (want) {
                matrix[5] = tall.coerceAtLeast(0.002f); matrix[12] = x.toFloat(); matrix[13] = y.toFloat(); matrix[14] = z.toFloat()
                engine.transformManager.setTransform(engine.transformManager.getInstance(entity), matrix)
            }
            if (want == shown) return
            shown = want
            if (want) scene.addEntity(entity) else scene.removeEntity(entity)
        }

        fun destroy() {
            if (shown) scene.removeEntity(entity)
            engine.renderableManager.destroy(entity)
            engine.transformManager.destroy(entity)
            EntityManager.get().destroy(entity)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
            engine.destroyMaterialInstance(instance)
        }
    }

    private inner class Slot {
        val solid = Solid(SectorSolid.VERTICES, SectorSolid.INDICES, SectorSolid.indices(), Bounds(Vec3(-REACH, -0.1, -REACH), Vec3(REACH, 1.5, REACH)))
        var radius = 0.0; var from = Float.NaN; var turns = Float.NaN; var whole = false
    }

    private var slots: List<Slot> = emptyList()
    private val blocks = HashMap<RoomBlock, Solid>()
    private var now: SpendingForm? = null
    private var nowNight = 0f
    private var nowSnow = 0f

    /** True when a frame is needed. */
    fun update(form: SpendingForm?, night: Boolean, snow: Float): Boolean {
        val glow = if (night) 0.35f else 0f
        if (form == now && glow == nowNight && (snow == nowSnow || form?.ring?.onLawn != true)) return false
        now = form; nowNight = glow; nowSnow = snow
        ring(form?.ring, glow, snow)
        val wanted = form?.blocks.orEmpty()
        val kept = wanted.mapTo(HashSet()) { it.shape }
        blocks.entries.removeAll { (shape, solid) -> (shape !in kept).also { if (it) solid.destroy() } }
        for (b in wanted) {
            val solid = blocks.getOrPut(b.shape) {
                val s = b.shape
                Solid(s.vertexCount, s.indexCount, s.indices.duplicate(), Bounds(Vec3(s.minX, 0.0, s.minZ), Vec3(s.maxX, 1.0, s.maxZ))).also { it.vertices.setBufferAt(engine, 0, s.vertices.duplicate()) }
            }
            solid.paint(b.colour, 0f, glow)
            solid.place(b.height > 0.004f, 0.0, b.shape.floor + 0.004, 0.0, b.height)
        }
        return true
    }

    private fun ring(ring: SpendingForm.Ring?, glow: Float, snow: Float) {
        val sectors = ring?.sectors.orEmpty()
        if (slots.size < sectors.size) slots = slots + List(sectors.size - slots.size) { Slot() }
        for ((i, slot) in slots.withIndex()) {
            val s = sectors.getOrNull(i)
            if (ring == null || s == null || s.turns < 0.0004f || ring.rise <= 0f) { slot.solid.place(false, 0.0, 0.0, 0.0, 1f); continue }
            val whole = s.turns > 0.9995f
            if (slot.radius != ring.radius || slot.from != s.from || slot.turns != s.turns || slot.whole != whole) {
                slot.radius = ring.radius; slot.from = s.from; slot.turns = s.turns; slot.whole = whole
                // A buffer of its own each time: the last one may still be on its way to the card.
                val out = SolidWriter(SectorSolid.VERTICES)
                SectorSolid.write(out, ring.radius, s.from.toDouble(), s.turns.toDouble(), whole)
                slot.solid.vertices.setBufferAt(engine, 0, out.done())
            }
            slot.solid.paint(s.colour, s.back, glow)
            val high = SpendingForm.HEIGHT * ring.radius
            // It comes up out of the ground whole, as a thing does, not drawn out like dough.
            slot.solid.place(true, ring.center.x, ring.center.y + 0.01 + (if (ring.onLawn) snow else 0f) - (1 - ring.rise) * high * 1.05 + s.lift * high, ring.center.z, 1f)
        }
    }

    fun destroy() {
        for (s in slots) s.solid.destroy()
        slots = emptyList()
        for (b in blocks.values) b.destroy()
        blocks.clear()
        now = null
    }

    private companion object {
        /** The widest ring there is, metres. */
        const val REACH = 4.2
        fun linear(c: Int): Float { val v = c / 255f; return if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat() }
    }
}
