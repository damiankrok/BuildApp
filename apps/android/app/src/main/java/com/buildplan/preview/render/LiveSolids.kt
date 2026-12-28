package com.buildplan.preview.render

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.presentation.LiveHouse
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
    private inner class Solid(val of: SceneObject, instances: List<MaterialInstance>) {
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
        private var at = Vec3.ZERO

        fun place(to: Vec3): Boolean {
            if (to == at) return false
            at = to
            val m = com.buildplan.preview.presentation.ObjectLift.IDENTITY.copyOf()
            m[12] = to.x.toFloat(); m[13] = to.y.toFloat(); m[14] = to.z.toFloat()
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
    fun show(house: LiveHouse?, now: Vec3, model: ModelEntities, wanted: (String) -> Boolean): Boolean {
        var changed = false
        if (house !== shown) {
            val old = solids
            solids = house?.made.orEmpty().filter { wanted(it.id) }.mapNotNull { o -> dress(o, model, house!!.of as com.buildplan.preview.scene.ModelScene)?.let { Solid(o, it) } }
            old.forEach { it.destroy() }
            shown = house
            changed = true
        }
        if (house != null) for (s in solids) if (s.place(house.lead(s.of.id, now))) changed = true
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
