package com.buildplan.preview.render

import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.presentation.LiveHouse
import com.buildplan.preview.presentation.Stretch
import com.buildplan.preview.scene.SceneObject
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer

/**
 * Draws the solids of a [LiveHouse] in the materials of the things they stand in for. Made anew with every answer of the
 * engine; between two answers only what goes with the finger is moved.
 */
internal class LiveSolids(private val engine: Engine, private val scene: Scene) {
    private inner class Solid(of: SceneObject, private val instances: List<MaterialInstance>) {
        var of: SceneObject = of
            private set
        private val vertices: VertexBuffer = ModelEntities.buildVertexBuffer(engine, of.positions, of.tangents, of.vertexCount)
        private val indices: IndexBuffer = ModelEntities.buildIndexBuffer(engine, of.vertexCount)
        private val entities = listOf(false, true).mapNotNull { glass ->
            val parts = of.parts.indices.filter { of.parts[it].part.isTranslucent == glass }
            if (parts.isEmpty()) null else EntityManager.get().create().also { e ->
                val b = RenderableManager.Builder(parts.size).boundingBox(ModelEntities.boxOf(of.bounds)).culling(true).castShadows(!glass).receiveShadows(true)
                for ((slot, i) in parts.withIndex()) {
                    b.geometry(slot, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices, of.parts[i].first, of.parts[i].count).material(slot, instances[i])
                    if (glass) b.blendOrder(slot, 1)
                }
                b.build(engine, e)
                engine.transformManager.create(e)
                scene.addEntity(e)
            }
        }
        private var at: Stretch? = null

        /**
         * The same thing a little further under the finger: most answers change where its corners are and not how many it
         * has, and its buffers take the new places. Making them anew many times a second is what stutters.
         */
        fun becomes(next: SceneObject, dressed: List<MaterialInstance>): Boolean {
            if (next.id != of.id || next.vertexCount != of.vertexCount || next.parts.size != of.parts.size || dressed != instances) return false
            if (next.parts.indices.any { val (a, b) = next.parts[it] to of.parts[it]; a.first != b.first || a.count != b.count || a.part.isTranslucent != b.part.isTranslucent }) return false
            if (!next.positions.contentEquals(of.positions)) vertices.setBufferAt(engine, 0, ModelEntities.directFloats(next.positions))
            if (!next.tangents.contentEquals(of.tangents)) vertices.setBufferAt(engine, 1, ModelEntities.directFloats(next.tangents))
            if (next.bounds != of.bounds) for (e in entities) engine.renderableManager.run { setAxisAlignedBoundingBox(getInstance(e), ModelEntities.boxOf(next.bounds)) }
            of = next
            return true
        }

        fun place(to: Stretch?): Boolean {
            if (to == at) return false
            at = to
            val rest = com.buildplan.preview.presentation.ObjectLift.IDENTITY
            val m = to?.after(rest) ?: rest
            for (e in entities) engine.transformManager.setTransform(engine.transformManager.getInstance(e), m)
            return true
        }

        fun destroy() {
            for (e in entities) {
                scene.removeEntity(e)
                engine.renderableManager.destroy(e)
                engine.transformManager.destroy(e)
                EntityManager.get().destroy(e)
            }
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
        }
    }

    private var shown: LiveHouse? = null
    private var solids: List<Solid> = emptyList()
    /** For things that are new: the material another thing has on the same part. */
    private val borrowed = HashMap<Pair<GeometryPart, String?>, MaterialInstance?>()

    /** True when a frame is needed. */
    fun show(house: LiveHouse?, at: (SceneObject) -> Stretch?, model: ModelEntities, wanted: (String) -> Boolean): Boolean {
        var changed = false
        if (house !== shown) {
            val old = solids.associateByTo(LinkedHashMap()) { it.of.id }
            solids = house?.made.orEmpty().filter { wanted(it.id) }.mapNotNull { o ->
                dress(o, model, house!!.of as com.buildplan.preview.scene.ModelScene)?.let { worn ->
                    old[o.id]?.takeIf { it.becomes(o, worn) }?.also { old.remove(o.id) } ?: Solid(o, worn)
                }
            }
            old.values.forEach { it.destroy() }
            shown = house
            changed = true
        }
        if (house != null) for (s in solids) if (s.place(at(s.of))) changed = true
        return changed
    }

    /** One material a part, or null when the house has none that would do. */
    private fun dress(o: SceneObject, model: ModelEntities, scene: com.buildplan.preview.scene.ModelScene): List<MaterialInstance>? {
        val own = scene.objectById(o.id)
        return o.parts.map { p ->
            val i = own?.parts?.let { all -> all.indexOfFirst { it.part == p.part && it.materialId == p.materialId }.takeIf { it >= 0 } ?: all.indexOfFirst { it.part == p.part }.takeIf { it >= 0 } }
            i?.let { model.byId[o.id]?.instances?.getOrNull(it) } ?: borrowed.getOrPut(p.part to p.materialId) { like(p.part, p.materialId, model, scene) } ?: return null
        }
    }

    private fun like(part: GeometryPart, material: String?, model: ModelEntities, scene: com.buildplan.preview.scene.ModelScene): MaterialInstance? {
        var near: MaterialInstance? = null
        for (o in scene.objects) {
            val e = model.byId[o.id] ?: continue
            // Pieces are drawn by a material that asks for more than a plain solid has.
            if (e.pieceInstances.isNotEmpty()) continue
            for ((i, p) in o.parts.withIndex()) if (p.part.isTranslucent == part.isTranslucent) {
                val m = e.instances.getOrNull(i) ?: continue
                if (p.part == part && p.materialId == material) return m
                if (near == null || p.part == part) near = m
            }
        }
        return near
    }

    fun clear() {
        solids.forEach { it.destroy() }
        solids = emptyList()
        borrowed.clear()
        shown = null
    }
}
