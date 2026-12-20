package com.buildplan.preview.scene

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import kotlin.math.*

/** A parapet exported as a flat roof accessory belongs to the adjoining facade.
 * Keep the whole solid together, including the timber underside. Never infer
 * ownership from a level number alone, or move pitched roof trim. */
internal object FacadeBands {
    private fun bounds(mesh: BundleMesh): Bounds {
        val xyz = ModelFrame.renderPositions(mesh.positions)
        var box = Bounds.EMPTY
        for (i in xyz.indices step 3) {
            box = box.union(Bounds.around(Vec3(xyz[i].toDouble(), xyz[i+1].toDouble(), xyz[i+2].toDouble())))
        }
        return box
    }

    /** Roof object -> part index -> wall that controls visibility. Keep all source buffers intact. */
    fun owners(scene: ModelScene): Map<String, Map<Int, String>> {
        val groups = scene.bundle.scene.meshes.groupBy { it.objectId }
        val owners = mutableMapOf<String, MutableMap<Int, String>>()
        val roofs = groups.values.filter { list -> list.any { it.semanticGroup == "FLAT_ROOF" } }
        if (roofs.isEmpty()) return emptyMap()
        val walls = groups.values.flatten().filter {
            it.part == "WALL" && it.semanticGroup != "WALL_INTERIOR" && it.triangleCount > 0
        }.associateWith(::bounds)
        for (roof in roofs) {
            for (solid in roof.filter { it.part == "ROOF_TRIM" && it.solidId.isNotBlank() }.groupBy { it.solidId }.values) {
                val face = solid.firstOrNull {
                    it.triangleCount > 0 && (it.semanticGroup == "WALL_SECONDARY" || it.semanticGroup == "WALL_MAIN")
                } ?: continue
                val band = bounds(face)
                val alongX = band.size.x >= band.size.z
                fun span(v: Vec3) = if (alongX) v.x else v.z
                fun normal(v: Vec3) = if (alongX) v.z else v.x
                val owner = walls.mapNotNull { (wall, b) ->
                    if (wall.levelId != face.levelId || span(b.size) < normal(b.size) ||
                        band.min.y > b.max.y + 0.2 || band.max.y < b.min.y) return@mapNotNull null
                    val overlap = min(span(band.max), span(b.max)) - max(span(band.min), span(b.min))
                    val gap = max(0.0, abs(normal(band.center)-normal(b.center)) - (normal(band.size)+normal(b.size))/2)
                    if (gap > 0.2 || overlap < span(band.size)*0.45) return@mapNotNull null
                    wall to (overlap - gap + if (wall.materialId == face.materialId) 0.25 else 0.0)
                }.maxByOrNull { it.second }?.first ?: continue
                if (scene.objectById(owner.objectId)?.hasGeometry != true) continue
                val parts = roof.filterNot { GeometryPart.of(it.part).isRoofModule }
                val links = owners.getOrPut(face.objectId) { mutableMapOf() }
                for ((i, part) in parts.withIndex()) if (part in solid) links[i] = owner.objectId
            }
        }
        return owners
    }
}
