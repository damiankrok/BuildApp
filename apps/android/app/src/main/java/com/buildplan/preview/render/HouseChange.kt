package com.buildplan.preview.render

import com.buildplan.preview.presentation.Circuit
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.PackedTriangles
import com.buildplan.preview.presentation.RoofCoverBatch
import com.buildplan.preview.presentation.Scenery
import com.buildplan.preview.presentation.ScenePresentation
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject

/**
 * The same house in another version of it: what is the same, by content, and so stays on the GPU. Compared bit by bit
 * off the main thread, never taken from what the engine says it changed: a mesh that is equal can be drawn again
 * whatever made it, and one that is not cannot.
 */
internal class HouseChange(
    val from: ModelScene, val old: ScenePresentation,
    val scene: ModelScene, val presentation: ScenePresentation,
) {
    /** The objects whose own mesh is the one on the GPU. */
    val sameMesh: Set<String> = scene.objects.filter { o -> o.hasGeometry && from.objectById(o.id)?.let { same(it, o) } == true }.mapTo(HashSet()) { it.id }

    /** The roofs whose covering, timber and flashings are. */
    val sameCover: Set<String> = presentation.coverByObject.filter { (id, c) -> old.coverByObject[id]?.let { same(it, c) } == true }.keys

    /**
     * Moved, reshaped or gone: what lies on them now (snow) belongs to the old house. Not one whose neighbour alone has
     * moved, so that more or less of it is covered: it goes to the card again, and stands as it stood.
     */
    val touched: Set<String> = from.objects.mapNotNullTo(HashSet()) { o ->
        o.id.takeIf { o.hasGeometry && (it !in sameMesh && !stands(o) || (it in old.coverByObject || it in presentation.coverByObject) && it !in sameCover) }
    }

    val sameBox: Boolean = from.bounds == scene.bounds
    val sameDetails: Boolean = old.details.guards == presentation.details.guards
    val sameFlues: Boolean = SmokePlan.fluesOf(from) == SmokePlan.fluesOf(scene)

    /** The lawn, the path and the fence: one set of materials between them, so they stay or go together. */
    val sameYard: Boolean = sameYard(old.garden, presentation.garden)

    /** The lamps that hang and stand as before. */
    val sameLamps: Set<Circuit> = presentation.exterior.circuits.filterTo(HashSet()) { c ->
        old.exterior.fixtures[c].orEmpty() == presentation.exterior.fixtures[c].orEmpty() && old.exterior.strips[c].orEmpty() == presentation.exterior.strips[c].orEmpty()
    }

    private fun stands(a: SceneObject): Boolean = scene.objectById(a.id)?.let { b ->
        b.hasGeometry && a.sameSurface(b) && old.joins.aligned[a.id] == null && presentation.joins.aligned[b.id] == null &&
            (old.pieces[a.id] == null) == (presentation.pieces[b.id] == null)
    } == true

    private fun same(a: SceneObject, b: SceneObject): Boolean =
        a.vertexCount == b.vertexCount && (old.joins.aligned[a.id] ?: a.positions).contentEquals(presentation.joins.aligned[b.id] ?: b.positions) &&
            a.tangents.contentEquals(b.tangents) && old.pieces[a.id].contentEquals(presentation.pieces[b.id])

    private fun same(a: RoofCoverBatch, b: RoofCoverBatch): Boolean =
        a.positions.contentEquals(b.positions) && a.tangents.contentEquals(b.tangents) && a.tileData.contentEquals(b.tileData) && a.indices.contentEquals(b.indices) &&
            a.structure?.positions.contentEquals(b.structure?.positions) && a.structure?.tangents.contentEquals(b.structure?.tangents) &&
            a.structure?.pieceData.contentEquals(b.structure?.pieceData) && a.structure?.indices.contentEquals(b.structure?.indices) &&
            a.structure?.rafterIndexCount == b.structure?.rafterIndexCount &&
            a.flashing?.positions.contentEquals(b.flashing?.positions) && a.flashing?.tangents.contentEquals(b.flashing?.tangents) && a.flashing?.indices.contentEquals(b.flashing?.indices)

    private fun sameYard(a: Garden?, b: Garden?): Boolean {
        if (a == null || b == null) return a === b
        return a.spec == b.spec && same(a.scenery, b.scenery) && a.folds == b.folds && a.slide == b.slide && a.swing == b.swing &&
            same(a.packed.panels, b.packed.panels) && same(a.packed.caps, b.packed.caps) && same(a.packed.paving, b.packed.paving) &&
            same(a.packed.inlays, b.packed.inlays) && same(a.packed.gate, b.packed.gate) && same(a.packed.wicket, b.packed.wicket) &&
            a.postField.pixels.contentEquals(b.postField.pixels)
    }

    private fun same(a: PackedTriangles?, b: PackedTriangles?): Boolean =
        a?.positions.contentEquals(b?.positions) && a?.tangents.contentEquals(b?.tangents) && a?.placement.contentEquals(b?.placement)

    /** The same shapes; where each of them stands or walks is a transform. */
    private fun same(a: Scenery, b: Scenery): Boolean = a.groundY == b.groundY && a.items.size == b.items.size && a.items.indices.all { i ->
        val p = a.items[i]; val q = b.items[i]
        p.kind == q.kind && p.meshes.size == q.meshes.size && p.meshes.indices.all { k ->
            p.meshes[k].tone == q.meshes[k].tone && p.meshes[k].positions.contentEquals(q.meshes[k].positions) && p.meshes[k].normals.contentEquals(q.meshes[k].normals)
        }
    }
}

/**
 * Something on the GPU that two versions of the house may draw with: freed when the last of them lets go, and not
 * before. Main thread only.
 */
internal class Lease<T>(val of: T, private val free: (T) -> Unit) {
    private var holders = 1

    fun share(): Lease<T> {
        check(holders > 0) { "already freed" }
        holders++
        return this
    }

    fun release() {
        check(holders > 0) { "freed twice" }
        if (--holders == 0) free(of)
    }
}
