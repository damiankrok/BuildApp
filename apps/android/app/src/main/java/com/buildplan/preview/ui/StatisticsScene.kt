package com.buildplan.preview.ui

import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.costs.PlanRegion
import com.buildplan.preview.costs.StoreyPlan
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.GroundFootprint
import com.buildplan.preview.scene.ModelScene
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal data class SpendingPiePosition(val center: Vec3, val radius: Double) {
    val bounds: Bounds get() = Bounds.around(center).padded(radius)

    fun at(angle: Double, scale: Double = 1.0): Vec3 =
        Vec3(center.x + cos(angle) * radius * scale, center.y, center.z + sin(angle) * radius * scale)

    companion object {
        fun beside(bounds: Bounds): SpendingPiePosition {
            val radius = (min(bounds.size.x, bounds.size.z) * 0.22).coerceIn(0.7, 4.0)
            val front = bounds.max.z + radius + 0.6
            val ground = GroundFootprint.of(bounds).sheetY
            return SpendingPiePosition(Vec3(bounds.center.x + bounds.size.x * 0.13, ground, front), radius)
        }

        fun inRoom(room: PlanRegion, levelY: Double): SpendingPiePosition {
            val inset = room.distanceToOutline(room.labelAt)
            val radius = (inset * 0.75).coerceAtLeast(0.18)
            return SpendingPiePosition(Vec3(room.labelAt.x, levelY, room.labelAt.z), radius)
        }
    }
}

private fun PlanRegion.distanceToOutline(point: PlanPoint): Double =
    edges.minOfOrNull { it.distanceTo(point) } ?: min(bounds.width, bounds.depth) / 2

internal fun StoreyPlan.floorElevation(scene: ModelScene): Double =
    scene.levels.firstOrNull { it.id == levelId }?.elevation ?: scene.bounds.min.y

internal fun StoreyPlan.planFrame(scene: ModelScene): Bounds {
    val elevation = floorElevation(scene)
    return Bounds(Vec3(bounds.minX, elevation, bounds.minZ), Vec3(bounds.maxX, elevation, bounds.maxZ))
}

internal fun PlanRegion.roomFrame(elevation: Double): Bounds =
    Bounds(Vec3(bounds.minX, elevation, bounds.minZ), Vec3(bounds.maxX, elevation, bounds.maxZ))
