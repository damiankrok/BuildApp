package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.ScenePart
import com.buildplan.preview.scene.SemanticGroup
import kotlin.math.*

/** Each group has one persistent switch. The physical diffuser remains pickable when switched off. */
internal enum class Circuit(val garden: Boolean = false) {
    FRONT_GABLE, REAR_GABLE, FRONT_BALCONY, REAR_BALCONY, ENTRY, GARAGE, PATH(true), TREES(true), FENCE(true)
}

internal data class Strip(val start: Vec3, val end: Vec3)
internal data class GableWash(
    val owner: String, val roof: String, val peakX: Float, val peakY: Float,
    val leftPitch: Float, val rightPitch: Float, val parts: List<Int>,
    val circuit: Circuit, val strips: List<Strip>, val frame: String?,
)

internal data class BalconyWash(
    val owner: String, val circuit: Circuit, val strip: Strip,
)

internal enum class FixtureKind(val circuit: Circuit) {
    DOWNLIGHT(Circuit.ENTRY), SCONCE(Circuit.GARAGE), BOLLARD(Circuit.PATH), UPLIGHT(Circuit.TREES)
}
internal data class Fixture(val kind: FixtureKind, val mount: Vec3, val aim: Vec3)
internal class ExteriorLighting(
    val gables: List<GableWash>, val balconies: List<BalconyWash>, val facade: List<Fixture>, val garden: List<Fixture>,
) {
    val fixtures = (facade + garden).groupBy { it.kind.circuit }
    val strips = (gables.map { it.circuit to it.strips } + balconies.map { it.circuit to listOf(it.strip) })
        .groupBy({ it.first }, { it.second }).mapValues { it.value.flatten() }
    val circuits = Circuit.entries.filter { it in strips || it in fixtures }

    /** A little tolerance for thin diffusers, only on the matching visible wall or soffit.
     * The exact GPU hit always wins. Doors, glazing and the far side cannot steal a tap. */
    fun nearStrip(id: String, x: Int, y: Int, projection: SceneProjection, eye: Vec3): Circuit? {
        fun close(strip: Strip, front: Boolean): Boolean {
            val p = strip.start
            if (if (front) eye.z <= p.z else eye.z >= p.z) return false
            val a = projection.project(p) ?: return false
            val b = projection.project(strip.end) ?: return false
            val dx = b.x - a.x
            val dy = b.y - a.y
            val length = hypot(dx, dy)
            if (length < 110f) return false
            val t = (((x - a.x) * dx + (y - a.y) * dy) / (length * length)).coerceIn(0f, 1f)
            val tolerance = min(36.0, length * 0.18 / (strip.end - p).length)
            return hypot(x - a.x - t * dx, y - a.y - t * dy) <= tolerance
        }
        for (g in gables) {
            if ((id == g.owner || id == g.frame) && g.strips.any { close(it, g.circuit == Circuit.FRONT_GABLE) })
                return g.circuit
        }
        for (b in balconies) {
            if (id == b.owner && close(b.strip, b.circuit == Circuit.FRONT_BALCONY)) return b.circuit
        }
        return null
    }

    companion object {
        const val KELVIN = 2700f

        fun of(scene: ModelScene, scenery: Scenery?, planted: PlantBed = scenery?.planting ?: PlantBed()): ExteriorLighting {
            val roofs = scene.objects.filter { it.hasGeometry && it.parts.any { part ->
                part.part == GeometryPart.ROOF || part.part == GeometryPart.ROOF_PLANE
            } }
            val frames = scene.objects.filter { it.hasGeometry && it.parts.any { part -> part.part == GeometryPart.WALL_PANEL } }
            val gables = scene.objects.mapNotNull { gable(scene, it, roofs, frames) }
            val balconies = scene.objects.filter { it.hasGeometry && it.kind == "balcony" }.mapNotNull { balcony(scene, it) }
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
                        Vec3(entrance.center.x + side * 0.45, soffit.min.y, soffit.center.z + soffit.size.z * 0.21),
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
                    val at = path.at(along, edge)
                    val way = path.way(along)
                    garden += Fixture(FixtureKind.BOLLARD, Vec3(at.x, scenery.groundY + scenery.terrain.at(at.x, at.z), at.z),
                        Vec3(-side * way.z, -0.72, side * way.x).normalized())
                }
            }
            if (scenery != null) {
                val trees = planted.plants.filter { it.kind.tree }
                    .map { Vec3(scenery.centreX + it.x, scenery.groundY, scenery.centreZ + it.z) }
                // One tree on each side, seen from the entrance. Leave the far edge of the garden in shadow.
                for (side in listOf(-1, 1)) {
                    val root = trees.filter { (it.x - scenery.centreX) * side > 0 }.maxByOrNull { it.z } ?: continue
                    // Light the front of the crown from outside its drip line. Keep lenses off paving.
                    val foot = listOf(1.0, 0.55, 0.0, -0.5).asSequence()
                        .map { root + Vec3(-side * 0.92, 0.0, it).normalized() * 1.38 }
                        .firstOrNull { p ->
                            hypot(p.x - scenery.centreX, p.z - scenery.centreZ) < scenery.radius - 0.45 &&
                                (scenery.plot?.inside(p.x - scenery.centreX, p.z - scenery.centreZ, 0.45) ?: true) &&
                                (scenery.path?.distanceTo(p.x, p.z) ?: Double.MAX_VALUE) > Scenery.PATH_WIDTH_M / 2 + 0.65 &&
                                garden.none { (it.mount - p).length < 0.88 }
                        }?.let(scenery.terrain::lift) ?: continue
                    garden += Fixture(FixtureKind.UPLIGHT, foot, (scenery.terrain.lift(root) + Vec3(0.0, 1.56, 0.0) - foot).normalized())
                }
            }
            return ExteriorLighting(gables, balconies, facade, garden)
        }

        private fun boundsOf(obj: SceneObject, parts: List<ScenePart>): Bounds {
            val lo = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE)
            val hi = doubleArrayOf(-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
            for (part in parts) for (i in 3 * part.first until 3 * (part.first + part.count)) {
                val v = obj.positions[i].toDouble()
                if (v < lo[i % 3]) lo[i % 3] = v
                if (v > hi[i % 3]) hi[i % 3] = v
            }
            return Bounds(Vec3(lo[0], lo[1], lo[2]), Vec3(hi[0], hi[1], hi[2]))
        }

        /** Infer both pitches from the high point and the two outside edges of a timber gable. */
        private fun gable(scene: ModelScene, obj: SceneObject, roofs: List<SceneObject>, frames: List<SceneObject>): GableWash? {
            if (!obj.hasGeometry || obj.bounds.size.x < 1.5 || obj.bounds.size.z > 0.6) return null
            val front = obj.bounds.center.z >= scene.bounds.center.z
            // the finish of a gable is a part of its wall's face (1439), a plate before it in an older scene
            val parts = obj.parts.indices.filter { i ->
                val part = obj.parts[i]
                (part.part == GeometryPart.SURFACE_REGION || part.part == GeometryPart.WALL) &&
                    (part.semanticGroup == SemanticGroup.WALL_CLADDING || (!front && part.semanticGroup == SemanticGroup.WALL_SECONDARY)) &&
                    (!front || scene.materials[part.materialId]?.finishClass?.startsWith("TIMBER") == true)
            }
            if (parts.isEmpty()) return null
            val b = boundsOf(obj, parts.map { obj.parts[it] })
            if (b.size.x < 1.5) return null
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
            // A projecting portal can sit well below the top edge of the cladding. Measure its
            // inside apex from the lining itself, then centre the diffuser front-to-back.
            val face = if (front) b.max.z else b.min.z
            val lip = if (front) roof.bounds.max.z else roof.bounds.min.z
            if (abs(lip - face) !in 0.22..3.0) return null
            val frame = frames.firstOrNull {
                val r = it.bounds
                peak in r.min.x..r.max.x && abs(r.center.z - (lip + face) / 2) < 0.15 &&
                    abs(r.size.z - abs(lip - face)) < 0.18 && abs(r.max.y - b.max.y) < 0.9
            }
            var under = b.max.y
            if (frame != null) {
                val v = frame.positions
                for (i in v.indices step 3) {
                    val y = v[i + 1].toDouble()
                    if (abs(v[i] - peak) < 0.04 && y > b.max.y - 1.0) under = min(under, y)
                }
            }
            val mid = Vec3(peak, under - 0.05, (lip + face) / 2)
            fun end(x: Double, slope: Double) = Vec3(x, mid.y - abs(x - peak) * slope, mid.z)
            val runs = listOf(Strip(end(b.min.x + 0.07, a), mid), Strip(mid, end(b.max.x - 0.07, c)))
            val circuit = if (front) Circuit.FRONT_GABLE else Circuit.REAR_GABLE
            return GableWash(obj.id, roof.id, peak.toFloat(), mid.y.toFloat(), a.toFloat(), c.toFloat(),
                parts, circuit, runs, frame?.id)
        }

        /** Continue under a flush garage canopy only if its underside actually meets the balcony. */
        private fun balcony(scene: ModelScene, obj: SceneObject): BalconyWash? {
            val b = obj.bounds
            if (b.size.x < 1.25 || b.size.z !in 0.38..2.8) return null
            val front = b.center.z >= scene.bounds.center.z
            var left = b.min.x
            var right = b.max.x
            for (neighbour in scene.objects) {
                for (part in neighbour.parts) {
                    if (part.part != GeometryPart.ROOF_TRIM && !part.isFacadeBeam || part.count == 0) continue
                    var lo = Double.POSITIVE_INFINITY
                    var hi = Double.NEGATIVE_INFINITY
                    var near = Double.POSITIVE_INFINITY
                    var far = Double.NEGATIVE_INFINITY
                    for (v in part.first until part.first + part.count) {
                        val p = neighbour.positions
                        if (abs(p[v * 3 + 1] - b.min.y) > 0.025) continue
                        lo = min(lo, p[v * 3].toDouble())
                        hi = max(hi, p[v * 3].toDouble())
                        near = min(near, p[v * 3 + 2].toDouble())
                        far = max(far, p[v * 3 + 2].toDouble())
                    }
                    if (b.center.z !in near..far) continue
                    if (abs(lo - right) < 0.08 && hi > right) right = hi
                    if (abs(hi - left) < 0.08 && lo < left) left = lo
                }
            }
            val start = Vec3(left + 0.11, b.min.y - 0.035, b.center.z)
            val end = start.copy(x = right - 0.11)
            return BalconyWash(obj.id, if (front) Circuit.FRONT_BALCONY else Circuit.REAR_BALCONY,
                Strip(start, end))
        }
    }
}
