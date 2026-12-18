package com.buildplan.preview.presentation

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/** Presentation only. The geometry is in the same frame as the rendered house (+Z towards the front). */
internal data class GableWash(
    val owner: String, val roof: String, val peakX: Float, val peakY: Float,
    val leftPitch: Float, val rightPitch: Float, val parts: List<Int>,
)

internal enum class FixtureKind { DOWNLIGHT, SCONCE, BOLLARD, UPLIGHT }
internal data class Fixture(val kind: FixtureKind, val mount: Vec3, val aim: Vec3)
internal class ExteriorLighting(
    val gables: List<GableWash>, val facade: List<Fixture>, val garden: List<Fixture>,
) {
    companion object {
        const val KELVIN = 2700f

        fun of(scene: ModelScene, scenery: Scenery?): ExteriorLighting {
            val roofs = scene.objects.filter { it.hasGeometry && it.parts.any { part ->
                part.part == GeometryPart.ROOF || part.part == GeometryPart.ROOF_PLANE
            } }
            val gables = scene.objects.mapNotNull { gable(scene, it, roofs) }
            val ground = scene.objects.filter { it.levelId == scene.groundLevelId && it.hasGeometry }
            val doors = ground.filter { it.kind == "door" && it.bounds.size.x > it.bounds.size.z }
            val facade = mutableListOf<Fixture>()
            val entrance = doors.filter { door -> door.parts.any { it.part == GeometryPart.DOOR_LEAF } }
                .maxByOrNull { it.bounds.max.z }?.bounds
            if (entrance != null) {
                val soffit = scene.objects.firstOrNull {
                    val b = it.bounds
                    it.kind == "balcony" && it.hasGeometry && b.min.y - entrance.max.y in 0.0..1.3 &&
                        entrance.center.x in b.min.x + 0.5..b.max.x - 0.5 &&
                        b.min.z - entrance.max.z in -0.3..0.4 && b.size.z > 0.35
                }?.bounds
                if (soffit != null) for (side in listOf(-1, 1)) {
                    facade += Fixture(FixtureKind.DOWNLIGHT,
                        Vec3(entrance.center.x + side * 0.45, soffit.min.y, soffit.center.z),
                        Vec3(0.0, -1.0, -0.20).normalized())
                }
            }
            val garage = doors.firstOrNull { door -> door.parts.any { it.semanticGroup == SemanticGroup.GARAGE_DOOR } }?.bounds
            if (garage != null) {
                val wall = ground.firstOrNull {
                    val b = it.bounds
                    it.kind == "wall" && b.size.x > garage.size.x && b.size.z < 1.0 &&
                        garage.center.x in b.min.x..b.max.x && b.max.z - garage.max.z in -0.10..0.40 &&
                        b.max.y > garage.min.y + 1.9
                }?.bounds
                if (wall != null) {
                    val left = garage.min.x - wall.min.x
                    val right = wall.max.x - garage.max.x
                    if (max(left, right) > 0.38) {
                        val x = if (left >= right) garage.min.x - min(0.40, left / 2)
                            else garage.max.x + min(0.40, right / 2)
                        // A recessed garage often has a return in front of this jamb. Use its outside face.
                        val y = garage.min.y + 1.53
                        val pier = ground.asSequence().filter { it.kind == "wall" }.map { it.bounds }
                            .filter { x in it.min.x..it.max.x && y in it.min.y..it.max.y &&
                                it.min.z <= wall.max.z + 0.05 && it.max.z > wall.max.z && it.size.x >= 0.22 }
                            .maxByOrNull { it.max.z }
                        val at = Vec3(pier?.center?.x ?: x, y, pier?.max?.z ?: wall.max.z)
                        facade += Fixture(FixtureKind.SCONCE, at, Vec3(0.0, 0.0, -1.0))
                    }
                }
            }
            val garden = mutableListOf<Fixture>()
            scenery?.path?.let { path ->
                val count = (path.length / 2.45).roundToInt().coerceIn(1, 3)
                for (i in 0 until count) {
                    val along = path.length * (i + 0.5) / count
                    val side = if (i % 2 == 0) -1 else 1
                    val edge = (Scenery.PATH_WIDTH_M * 0.5 + 0.23) * side
                    val foot = Vec3(path.startX + path.dirX * along + path.acrossX * edge, scenery.groundY,
                        path.startZ + path.dirZ * along + path.acrossZ * edge)
                    garden += Fixture(FixtureKind.BOLLARD, foot,
                        Vec3(-side * path.acrossX, -0.72, -side * path.acrossZ).normalized())
                }
            }
            if (scenery != null) {
                val trees = scenery.items.filter { it.kind == SceneryKind.TREE }
                    .mapNotNull { it.motion as? SceneryMotion.Sway }
                // One tree on each side, seen from the entrance. Leave the far edge of the garden in shadow.
                for (side in listOf(-1, 1)) {
                    val tree = trees.filter { (it.x - scenery.centreX) * side > 0 }.maxByOrNull { it.z } ?: continue
                    val root = Vec3(tree.x, tree.y, tree.z)
                    // Light the front of the crown from outside its drip line. Keep lenses off paving.
                    val foot = listOf(1.0, 0.55, 0.0, -0.5).asSequence()
                        .map { root + Vec3(-side * 0.92, 0.0, it).normalized() * 1.38 }
                        .firstOrNull { p ->
                            hypot(p.x - scenery.centreX, p.z - scenery.centreZ) < scenery.radius - 0.45 &&
                                (scenery.path?.distanceTo(p.x, p.z) ?: Double.MAX_VALUE) > Scenery.PATH_WIDTH_M / 2 + 0.65 &&
                                garden.none { (it.mount - p).length < 0.88 }
                        } ?: continue
                    garden += Fixture(FixtureKind.UPLIGHT, foot, (root + Vec3(0.0, 1.56, 0.0) - foot).normalized())
                }
            }
            return ExteriorLighting(gables, facade, garden)
        }

        /** Infer both pitches from the high point and the two outside edges of a timber gable. */
        private fun gable(scene: ModelScene, obj: SceneObject, roofs: List<SceneObject>): GableWash? {
            val b = obj.bounds
            if (!obj.hasGeometry || b.size.x < 1.5 || b.size.z > 0.6 || b.center.z < scene.bounds.center.z) return null
            val parts = obj.parts.indices.filter { i ->
                val part = obj.parts[i]
                part.part == GeometryPart.SURFACE_REGION && part.semanticGroup == SemanticGroup.WALL_CLADDING &&
                    scene.materials[part.materialId]?.finishClass?.startsWith("TIMBER") == true
            }
            if (parts.isEmpty()) return null
            var peak = b.min.x
            var left = b.min.y
            var right = b.min.y
            for (i in parts) {
                val part = obj.parts[i]
                for (v in part.first until part.first + part.count) {
                    val x = obj.positions[3 * v].toDouble()
                    val y = obj.positions[3 * v + 1].toDouble()
                    if (y >= b.max.y - 0.005) peak = x
                    if (x < b.min.x + 0.05) left = max(left, y)
                    if (x > b.max.x - 0.05) right = max(right, y)
                }
            }
            if (peak !in b.min.x + 0.45..b.max.x - 0.45) return null
            val a = (b.max.y - left) / (peak - b.min.x)
            val c = (b.max.y - right) / (b.max.x - peak)
            if (a !in 0.15..2.0 || c !in 0.15..2.0) return null
            val roof = roofs.firstOrNull {
                val r = it.bounds
                peak in r.min.x..r.max.x && b.center.z in r.min.z..r.max.z && r.max.y - b.max.y in -0.1..1.5
            } ?: return null
            return GableWash(obj.id, roof.id, peak.toFloat(), b.max.y.toFloat(), a.toFloat(), c.toFloat(), parts)
        }
    }
}
