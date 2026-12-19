package com.buildplan.preview.presentation

import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.scene.ModelScene
import kotlin.math.*

/** Plan-space light atlas. A texel is evaluated against lamps belonging to its own
 * polygon only. The storeys are separate, including in an open-roof view. */
internal class RoomIrradiance private constructor(
    val cells: ByteArray, val levels: Map<String, Floor>, val originX: Float, val originZ: Float,
    val invWidth: Float, val invDepth: Float,
) {
    class Floor(val index: Int, val y: Float, val lamps: List<RoomLight>)
    val height get() = SIDE * levels.size

    companion object {
        const val SIDE = 160
        fun bake(scene: ModelScene, lamps: List<RoomLight>, joins: RoofJunctions = RoofJunctions(scene)): RoomIrradiance? {
            val b = scene.bounds
            if (lamps.isEmpty() || b.size.x < 0.2 || b.size.z < 0.2) return null
            val rooms = lamps.groupBy { it.owner }.entries.mapNotNull { (id, lights) ->
                val room = scene.objectById(id) ?: return@mapNotNull null
                val region = FloorPlans.regionOf(room, room.levelId ?: return@mapNotNull null) ?: return@mapNotNull null
                Triple(region, room.bounds.max.y.toFloat(), lights)
            }.groupBy { it.first.levelId }.entries.take(12)
            if (rooms.isEmpty()) return null
            val startX = b.min.x - 0.4
            val startZ = b.min.z - 0.4
            val dx = (b.size.x + 0.8) / SIDE
            val dz = (b.size.z + 0.8) / SIDE
            val data = ByteArray(rooms.size * SIDE * SIDE * 4)
            val levels = mutableMapOf<String, Floor>()
            val windows = WindowLight.candidates(scene).groupBy { scene.objectById(it.owner)?.levelId }
            fun ix(x: Double) = floor((x - startX) / dx).toInt().coerceIn(0, SIDE-1)
            fun iz(z: Double) = floor((z - startZ) / dz).toInt().coerceIn(0, SIDE-1)
            for ((i, entry) in rooms.withIndex()) {
                val group = entry.value
                levels[entry.key] = Floor(i, group.first().second, group.flatMap { it.third })
                val overhead = joins.decks.filter { it.min.y - group.first().second in 1.5..6.3 }
                for ((region, floor, sources) in group) {
                    val box = region.bounds
                    for (v in iz(box.minZ)..iz(box.maxZ)) for (u in ix(box.minX)..ix(box.maxX)) {
                        val x = startX + (u + 0.5) * dx
                        val z = startZ + (v + 0.5) * dz
                        if (!region.contains(PlanPoint(x,z))) continue
                        var energy = 0.0
                        for (lamp in sources) {
                            val r2 = (lamp.x-x)*(lamp.x-x) + (lamp.z-z)*(lamp.z-z)
                            val h = max(0.7f,lamp.y-floor).toDouble()
                            val falloff = max(0.0,1.0-r2/(lamp.radius*lamp.radius))
                            energy += falloff * falloff * h * h / (r2 + h*h)
                        }
                        val at = ((i * SIDE + v)*SIDE + u)*4
                        data[at] = (255 * min(energy,1.0)).roundToInt().toByte()
                        data[at+1] = 255.toByte()
                        // The room can end below the top of a parapet. Pack its
                        // ceiling in the unused alpha channel (2.5 cm per step).
                        var ceiling = 6.375
                        for (deck in overhead) {
                            if (x in deck.min.x-0.08..deck.max.x+0.08 && z in deck.min.z-0.08..deck.max.z+0.08)
                                ceiling = min(ceiling, deck.min.y-floor)
                        }
                        data[at+3] = (40*ceiling).roundToInt().coerceIn(0,255).toByte()
                    }
                }
                // Outside the room footprint retain a small halo at the reveal.
                for (window in windows[entry.key].orEmpty()) {
                    val x0 = window.x.toDouble()
                    val z0 = window.z.toDouble()
                    for (v in iz(z0-1.85)..iz(z0+1.85)) for (u in ix(x0-1.85)..ix(x0+1.85)) {
                        val at = ((i * SIDE + v)*SIDE + u)*4
                        if (data[at+1].toInt()!=0) continue
                        val q = hypot(startX+(u+0.5)*dx-x0,startZ+(v+0.5)*dz-z0)
                        val intensity = max(0.0,1.0-q/1.85)
                        data[at+2] = max(data[at+2].toInt() and 255, (255*intensity*intensity).roundToInt()).toByte()
                    }
                }
            }
            return RoomIrradiance(data,levels,startX.toFloat(),startZ.toFloat(),
                (1/(SIDE*dx)).toFloat(),(1/(SIDE*dz)).toFloat())
        }
    }
}
