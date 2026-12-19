package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/** Use the actual horizontal deck, excluding parapets, fascias and canopies on the same roof. */
internal class RoofJunctions(scene: ModelScene) {
    val decks = scene.objects.flatMap { o ->
        o.parts.filter { it.semanticGroup == SemanticGroup.FLAT_ROOF && it.part in RoofCover.COVERED_PARTS && it.count >= 3 }
            .map { p ->
                val v = o.positions
                var b = Bounds.EMPTY
                for (i in p.first*3 until (p.first+p.count)*3 step 3)
                    b = b.union(Bounds.around(Vec3(v[i].toDouble(),v[i+1].toDouble(),v[i+2].toDouble())))
                b
            }
    }
    val aligned = mutableMapOf<String,FloatArray>()

    init {
        // Finish a small step at the junction of two stacked, matching wall skins.
        // Adjust the outer face only. Preserve the plan, wall thickness on the room
        // side, real setbacks and all original arrays used for measurements.
        if (decks.isNotEmpty()) {
            val walls = scene.objects.filter { o -> o.parts.any {
                it.part == GeometryPart.WALL && it.semanticGroup != SemanticGroup.WALL_INTERIOR
            } }
            for (wall in walls) for (deck in decks) match(wall,deck,walls)
        }
    }

    private fun match(wall: SceneObject, deck: Bounds, walls: List<SceneObject>) {
        val b = wall.bounds
        if (deck.max.y !in b.max.y-0.45..b.max.y+0.02 || b.min.y >= deck.min.y) return
        val x = b.size.x < b.size.z
        val axis = if (x) 0 else 2
        fun across(v: Vec3) = if (x) v.x else v.z
        fun along(v: Vec3) = if (x) v.z else v.x
        fun overlap(box: Bounds) = min(along(b.max),along(box.max))-max(along(b.min),along(box.min))
        if (overlap(deck) < 0.75 * along(b.size)) return
        val positive = across(deck.center) > across(b.center)
        fun face(box: Bounds) = across(if (positive) box.max else box.min)
        val outer = face(b)
        if (abs(outer - across(if (positive) deck.min else deck.max)) > 0.045) return
        val finish = wall.parts.first { it.part == GeometryPart.WALL }.materialId
        val above = walls.firstOrNull { o ->
            abs(o.bounds.min.y-b.max.y) < 0.025 && o.levelId != wall.levelId &&
                overlap(o.bounds) >= along(b.size) - 0.03 &&
                abs(face(o.bounds) - outer) in 0.002..0.045 &&
                (face(o.bounds)-outer)*(if (positive) 1 else -1) > 0 &&
                o.parts.any { it.part == GeometryPart.WALL && it.materialId == finish }
        } ?: return
        val points = aligned.getOrPut(wall.id) { wall.positions.copyOf() }
        for (i in axis until points.size step 3) if (abs(points[i]-outer) < 0.001) points[i] = face(above.bounds).toFloat()
    }
}
