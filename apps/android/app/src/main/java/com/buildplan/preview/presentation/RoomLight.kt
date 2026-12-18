package com.buildplan.preview.presentation

import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.costs.PlanRegion
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.Visibility
import kotlin.math.*

/**
 * A small, warm pool in an open room. Its position and overhead occluders are prepared from the
 * actual floor once, off the draw loop. A slab above the living room still covers it with the roof
 * removed, whereas the single-storey annex next to it can already be open.
 */
internal class RoomLight(
    val owner: String, val x: Float, val y: Float, val z: Float,
    val radius: Float, val lumens: Float, private val covers: List<String>,
    private val walls: List<String>,
) {
    private fun standing(shown: Set<String>) = owner in shown && walls.any { it in shown }

    fun exposed(shown: Set<String>): Boolean = standing(shown) && covers.none { it in shown }

    /** Light remains inside a closed building. Revealing the storey adds the cutaway fill. */
    fun brightness(shown: Set<String>, builds: Map<String, RoofBuild.Frame>): Float =
        if (exposed(shown)) 0.76f + 0.24f * transmission(builds) else 0.76f

    /** Follow the same travelling front as the tiles, in either direction. A solid slab always wins. */
    fun transmission(builds: Map<String, RoofBuild.Frame>): Float {
        var light = 1f
        for (cover in covers) {
            val frame = builds[cover] ?: continue
            val wave = frame.tiles ?: return 0f
            val distance = wave[2] - (wave[0] * x + wave[1] * z)
            val u = (distance / PieceAssembly.WAVE_BAND_M.toFloat()).coerceIn(0f, 1f)
            light = min(light, 1f - u * u * (3f - 2f * u))
        }
        return light
    }

    companion object {
        const val LIMIT = 10

        fun choose(candidates: List<RoomLight>, shown: Set<String>): List<RoomLight> =
            candidates.asSequence().filter { it.exposed(shown) }.take(LIMIT).toList()

        /** Prefer the exposed rooms, then light rooms visible through glazing. Keep one
         * primary source per room ahead of extra sources for large living areas. */
        const val NIGHT_LIMIT = 16
        fun night(candidates: List<RoomLight>, shown: Set<String>): List<RoomLight> {
            val visible = candidates.filter { it.standing(shown) }
            val (open, enclosed) = visible.partition { it.exposed(shown) }
            return (open + enclosed).distinctBy { it.owner }.plus(visible).distinct().take(NIGHT_LIMIT)
        }

        fun candidates(scene: ModelScene): List<RoomLight> {
            val overhead = scene.objects.filter { o ->
                o.hasGeometry && (o.parts.any { it.part == GeometryPart.SLAB || it.part == GeometryPart.ROOF ||
                    it.part == GeometryPart.ROOF_PLANE } || o.kind == "roof")
            }
            val walls = scene.objects.filter { it.hasGeometry && it.kind == "wall" && !Visibility.isRoof(it) }
                .groupBy({ it.levelId }, { it.id })
            val first = ArrayList<RoomLight>()
            val extras = ArrayList<RoomLight>()
            for (room in scene.objects) {
                if (room.kind != "room" || !room.hasGeometry) continue
                val level = room.levelId ?: continue
                val shell = walls[level] ?: continue
                val region = FloorPlans.regionOf(room, level) ?: continue
                val floor = room.bounds.max.y
                for ((i, point) in positions(region).withIndex()) {
                    val covers = overhead.filter { o ->
                        val b = o.bounds
                        b.max.y > floor + 0.6 && point.x in b.min.x..b.max.x && point.z in b.min.z..b.max.z
                    }.map { it.id }
                    val width = min(region.bounds.width, region.bounds.depth).coerceIn(0.9, 4.0)
                    val height = 1.26 + 0.15 * width
                    // A daylight EV15 camera needs scaled photometry. Keep the range close to the room
                    // to avoid projecting a warm disc onto the facade from an unshadowed source.
                    val lamp = RoomLight(room.id, point.x.toFloat(), (floor + height).toFloat(), point.z.toFloat(),
                        (height + 0.50 + width * 0.32).toFloat(), (height * height * 460_000).toFloat(), covers, shell)
                    if (i == 0) first += lamp else extras += lamp
                }
            }
            return first + extras // One per room before a second in a large room.
        }

        /** Search only inside the triangulated footprint. An L-shaped room can have an exterior centroid. */
        private fun positions(room: PlanRegion): List<PlanPoint> {
            val b = room.bounds
            val count = when {
                room.areaM2 > 36 -> 3
                room.areaM2 > 18 -> 2
                else -> 1
            }
            val candidates = mutableListOf(room.labelAt)
            for (ix in 0..4) for (iz in 0..4) {
                val p = PlanPoint(b.minX + (ix + 0.5) * b.width / 5, b.minZ + (iz + 0.5) * b.depth / 5)
                if (room.contains(p)) candidates += p
            }
            val clearance = candidates.associateWith { p -> room.edges.minOfOrNull { it.distanceTo(p) } ?: 0.0 }
            val selected = mutableListOf<PlanPoint>()
            repeat(count) {
                var best: PlanPoint? = null
                var score = Double.NEGATIVE_INFINITY
                for ((p, margin) in clearance) {
                    val spacing = selected.minOfOrNull { hypot(p.x - it.x, p.z - it.z) }
                    if (spacing != null && (spacing < 2.45 || margin < 0.7)) continue
                    val value = margin + (spacing?.coerceAtMost(5.0) ?: 0.0) * 0.48
                    if (value > score) { best = p; score = value }
                }
                selected += best ?: return selected
            }
            return selected
        }
    }
}
