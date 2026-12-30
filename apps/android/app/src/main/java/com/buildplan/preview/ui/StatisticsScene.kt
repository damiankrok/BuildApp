package com.buildplan.preview.ui

import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.costs.PlanRegion
import com.buildplan.preview.costs.StoreyPlan
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.Circuit
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.GroundFootprint
import com.buildplan.preview.render.PickOutcome
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.scene.Visibility
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Where the ring lies: on the lawn in front of the house, or on a room's floor. */
internal data class SpendingPiePosition(val center: Vec3, val radius: Double) {
    val bounds: Bounds get() = Bounds.around(center).padded(radius)

    fun at(angle: Double, scale: Double = 1.0): Vec3 =
        Vec3(center.x + cos(angle) * radius * scale, center.y, center.z + sin(angle) * radius * scale)

    companion object {
        /** The clear strip the ring keeps from the house's front and from the fence, metres. */
        const val CLEAR_M = 0.6
        const val MIN_RADIUS_M = 0.7
        const val MAX_RADIUS_M = 4.0

        /** On the lawn before the house; never through the fence, [frontLawnM] away. */
        fun beside(bounds: Bounds, frontLawnM: Double = Double.POSITIVE_INFINITY, groundY: Double = GroundFootprint.of(bounds).sheetY): SpendingPiePosition {
            val wanted = (min(bounds.size.x, bounds.size.z) * 0.30).coerceIn(MIN_RADIUS_M, MAX_RADIUS_M)
            val radius = min(wanted, (frontLawnM - 2 * CLEAR_M) / 2).coerceAtLeast(MIN_RADIUS_M)
            val front = bounds.max.z + radius + CLEAR_M
            return SpendingPiePosition(Vec3(bounds.center.x + bounds.size.x * 0.13, groundY, front), radius)
        }

        /** The yard's own ring takes the front lawn from the house to the fence. */
        fun onLawn(bounds: Bounds, frontLawnM: Double, groundY: Double): SpendingPiePosition {
            val depth = min(frontLawnM, 2 * (MAX_RADIUS_M + CLEAR_M))
            val radius = ((depth - 2 * CLEAR_M) / 2).coerceIn(MIN_RADIUS_M, MAX_RADIUS_M)
            return SpendingPiePosition(Vec3(bounds.center.x, groundY, bounds.max.z + CLEAR_M + radius), radius)
        }

        fun inRoom(room: PlanRegion, levelY: Double): SpendingPiePosition {
            val inset = room.distanceToOutline(room.labelAt)
            val radius = min(inset * 0.75, 1.3).coerceAtLeast(0.18)
            return SpendingPiePosition(Vec3(room.labelAt.x, levelY, room.labelAt.z), radius)
        }
    }
}

/** The lawn round the house, as far as the statistics ask about it. Without a garden, a plain margin of ground. */
internal class Yard(private val scene: ModelScene, private val garden: Garden?) {
    val groundY: Double = garden?.scenery?.groundY ?: GroundFootprint.of(scene.bounds).sheetY
    private val centre = scene.site.center

    /** What lies there [r] metres wide, laid on the ground as it is: level, on its highest place. */
    fun laid(p: SpendingPiePosition) = garden?.scenery?.terrain?.let { SpendingPiePosition(p.center + Vec3.UP * it.highest(p.center.x, p.center.z, p.radius), p.radius) } ?: p

    /** From the middle of the house to the edge of the plot in the direction ([dx], [dz]), a unit vector in plan. */
    private fun reach(dx: Double, dz: Double): Double = garden?.spec?.reach(0.0, 0.0, dx, dz)
        ?: (hypot(scene.bounds.size.x, scene.bounds.size.z) / 2 + MARGIN_M)

    /** The lawn before the house's front, in depth. */
    val frontLawnM: Double get() = reach(0.0, 1.0) - (scene.bounds.max.z - centre.z)

    fun contains(p: PlanPoint): Boolean {
        val dx = p.x - centre.x
        val dz = p.z - centre.z
        val d = hypot(dx, dz)
        return d < 1e-6 || d <= reach(dx / d, dz / d) + FENCE_M
    }

    /** The plot's edge going round, for the answer to a touch. */
    fun outline(): List<Vec3> = List(OUTLINE_POINTS) { i ->
        val a = 2 * Math.PI * i / OUTLINE_POINTS
        val r = reach(cos(a), sin(a))
        Vec3(centre.x + cos(a) * r, groundY, centre.z + sin(a) * r).let { garden?.scenery?.terrain?.lift(it) ?: it }
    }

    private companion object {
        const val MARGIN_M = 6.0
        /** A finger on the fence itself still means the yard. */
        const val FENCE_M = 0.6
        const val OUTLINE_POINTS = 96
    }
}

/** One camera view of the statistics: which storey lies open, and what must be in the picture. */
internal data class StatisticsShot(
    val levelId: String?, val frame: Bounds, val yawDeg: Double, val pitchDeg: Double, val margin: Double,
)

internal fun StatisticsFocus.pie(scene: ModelScene, choices: CostTargetChoices, yard: Yard): SpendingPiePosition {
    val storey = storey(choices)
    val room = roomId?.let(choices.plan::region)
    return when {
        this.yard -> yard.laid(SpendingPiePosition.onLawn(scene.bounds, yard.frontLawnM, yard.groundY))
        storey != null && room != null -> SpendingPiePosition.inRoom(room.region, storey.floorElevation(scene))
        else -> yard.laid(SpendingPiePosition.beside(scene.bounds, yard.frontLawnM, yard.groundY))
    }
}

internal fun StatisticsFocus.shot(scene: ModelScene, choices: CostTargetChoices, yard: Yard): StatisticsShot {
    val storey = storey(choices)
    val room = roomId?.let(choices.plan::region)
    val pie = pie(scene, choices, yard)
    return when {
        this.yard -> {
            // The front lawn with the ring, and enough of the house behind it to touch its storeys.
            val b = scene.bounds
            val front = Bounds(Vec3(b.min.x, yard.groundY, b.max.z - 2.0), Vec3(b.max.x, yard.groundY + 2.6, b.max.z))
            StatisticsShot(null, front.union(pie.bounds.flat()), 14.0, 48.0, 1.1)
        }
        storey != null && room != null -> StatisticsShot(levelId, room.region.roomFrame(storey.floorElevation(scene)), 0.0, 66.0, 1.2)
        storey != null -> StatisticsShot(levelId, storey.planFrame(scene).union(pie.bounds.flat()), 0.0, 62.0, 1.0)
        else -> StatisticsShot(null, scene.bounds.union(pie.bounds.flat()), 21.0, 51.0, 0.97)
    }
}

/** The ring lies on the ground: its box has no height to make room for. */
private fun Bounds.flat(): Bounds {
    val y = (min.y + max.y) / 2
    return Bounds(Vec3(min.x, y, min.z), Vec3(max.x, y, max.z))
}

/** What leaves the house when a storey is opened. */
internal object StoreyCut {
    /** A thing of the storey may stand this much above its ceiling (a stair's rail); a chimney goes with the roof. */
    private const val ABOVE_CEILING_M = 1.2
    /** The ceiling of the highest storey, whose own height no level above states. */
    private const val TOP_STOREY_M = 2.7
    private val STANDS = setOf("wall", "opening", "door", "window", "stair", "slab", "room", com.buildplan.preview.presentation.AtticStory.STAIR)

    /** What the walls of all storeys stand on, as high as one storey from [y]: the same picture for each of them. */
    fun footprint(scene: ModelScene, y: Double): Bounds {
        val b = scene.objects.filter { it.kind == "wall" && it.hasGeometry && it.levelId != null }.fold(Bounds.EMPTY) { all, o -> all.union(o.bounds) }.takeUnless { it.isEmpty } ?: scene.bounds
        return Bounds(Vec3(b.min.x, y, b.min.z), Vec3(b.max.x, y + TOP_STOREY_M, b.max.z))
    }

    /**
     * The roof over the storey, every storey above it, and what rises through its ceiling (a chimney, a gable's
     * frame). The storeys below stay: an open attic stands on its house, it does not float over the lawn.
     */
    fun liftedOff(scene: ModelScene, levelId: String): Set<String> {
        val level = scene.levels.firstOrNull { it.id == levelId } ?: return emptySet()
        val elevations = scene.levels.associate { it.id to it.elevation }
        val ceiling = scene.levels.filter { it.elevation > level.elevation + 0.01 }.minOfOrNull { it.elevation }
            ?: (level.elevation + TOP_STOREY_M)
        return scene.objects.filter { o ->
            val at = elevations[o.levelId]
            when {
                at != null && at > level.elevation + 0.01 -> true
                Visibility.isRoof(o) -> at == null || at > level.elevation - 0.01
                o.kind in STANDS || !o.hasGeometry -> false
                else -> o.bounds.max.y > ceiling + ABOVE_CEILING_M
            }
        }.mapTo(HashSet()) { it.id }
    }
}

/** What a finger on the picture means for the statistics. No list and no tabs: the house itself is the menu. */
internal object StatisticsTouch {
    private val FLOOR_KINDS = setOf("slab", "room", "stair", "terrace", "balcony")

    /**
     * The scope chosen by a tap that found [picked] in the picture, or null when it means nothing.
     * [onFloor] is the touched point of the open storey's floor, [onGround] the one of the lawn.
     */
    fun scope(
        focus: StatisticsFocus, scene: ModelScene, choices: CostTargetChoices, yard: Yard,
        picked: PickOutcome, onFloor: PlanPoint?, onGround: PlanPoint?,
    ): StatisticsFocus? {
        val open = focus.storey(choices)
        when (picked) {
            PickOutcome.Unchanged -> return null
            is PickOutcome.Gate -> return StatisticsFocus(yard = true)
            is PickOutcome.Light -> return lampScope(picked.circuit, choices)
            is PickOutcome.Hit -> {
                val hit = scene.objectById(picked.objectId) ?: return null
                val storey = storeyOf(hit, scene, choices) ?: return null
                if (open == null) return StatisticsFocus(storey.levelId)
                // A room's floor, or what lies on it, is the room; a wall of the open storey is the storey.
                // What shows from below inside a room's outline (a stair, a beam under it) is the room too.
                val below = storey.floorElevation(scene) < open.floorElevation(scene) - 0.01
                if (below || hit.kind in FLOOR_KINDS) roomAt(open, onFloor)?.let { return it }
                return StatisticsFocus(storey.levelId)
            }
            // No photo lies on the walls while the statistics are open.
            is PickOutcome.Photo, PickOutcome.Empty -> Unit
        }
        if (open != null) {
            roomAt(open, onFloor)?.let { return it }
            if (onFloor != null && onFloor.x in open.bounds.minX..open.bounds.maxX && onFloor.z in open.bounds.minZ..open.bounds.maxZ)
                return StatisticsFocus(open.levelId)
        }
        return if (onGround != null && yard.contains(onGround)) StatisticsFocus(yard = true) else null
    }

    private fun roomAt(open: StoreyPlan, p: PlanPoint?): StatisticsFocus? =
        p?.let { at -> open.regions.firstOrNull { it.contains(at) } }?.let { StatisticsFocus(open.levelId, it.id) }

    private fun lampScope(circuit: Circuit, choices: CostTargetChoices): StatisticsFocus? = when {
        circuit.garden -> StatisticsFocus(yard = true)
        circuit == Circuit.ENTRY || circuit == Circuit.GARAGE -> choices.plan.storeys.minByOrNull { it.levelIndex }?.let { StatisticsFocus(it.levelId) }
        else -> choices.plan.storeys.maxByOrNull { it.levelIndex }?.let { StatisticsFocus(it.levelId) }
    }

    /** The storey an object belongs to; one the model puts on none (a foundation, a chimney) by its height. */
    private fun storeyOf(o: SceneObject, scene: ModelScene, choices: CostTargetChoices): StoreyPlan? {
        val storeys = choices.plan.storeys
        storeys.firstOrNull { it.levelId == o.levelId }?.let { return it }
        val y = o.bounds.center.y
        return storeys.filter { it.floorElevation(scene) <= y }.maxByOrNull { it.floorElevation(scene) }
            ?: storeys.minByOrNull { it.floorElevation(scene) }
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
