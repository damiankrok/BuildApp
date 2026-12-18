package com.buildplan.preview

import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.*
import org.junit.Assert.*
import org.junit.Test

class RoomLightTest {
    private val scene by lazy { TestScenes.scene("marcowki-c-v35501") }
    private val lamps by lazy { RoomLight.candidates(scene) }
    private fun shown(mode: VisibilityMode) = Visibility.visibleObjectIds(scene, mode)

    @Test fun noPoolOnRoofOrWhenWallsAreGone() {
        assertTrue(lamps.isNotEmpty())
        assertTrue(RoomLight.choose(lamps, shown(VisibilityMode.ALL)).isEmpty())
        val floorOnly = scene.objects.filter { it.kind == "room" }.map { it.id }.toSet()
        assertTrue(RoomLight.choose(lamps, floorOnly).isEmpty())
        assertTrue(RoomLight.choose(lamps, emptySet()).isEmpty())
    }

    @Test fun everyExposedRoomOnEachStoreyGetsAPoolWithinItsActualFootprint() {
        for (plan in FloorPlans.of(scene)) {
            val shown = scene.objects.filter { it.levelId == plan.levelId && !Visibility.isRoof(it) }.map { it.id }.toSet()
            val active = RoomLight.choose(lamps, shown)
            assertTrue(active.size in 1..RoomLight.LIMIT)
            assertEquals(plan.regions.map { it.id }.toSet(), active.map { it.owner }.toSet())
            for (lamp in active) {
                val region = requireNotNull(plan.region(lamp.owner))
                assertTrue(region.contains(PlanPoint(lamp.x.toDouble(), lamp.z.toDouble())))
                val height = lamp.y - scene.objectById(lamp.owner)!!.bounds.max.y
                assertTrue(height > 1 && height < lamp.radius && lamp.lumens > 0)
            }
        }
    }

    @Test fun roofOffRevealsAtticAndSingleStoreyAnnexButNotRoomsUnderSlab() {
        val exposed = RoomLight.choose(lamps, shown(VisibilityMode.ROOF_OFF))
        val levels = exposed.map { scene.objectById(it.owner)!!.levelId }.toSet()
        assertEquals(scene.levels.map { it.id }.toSet(), levels)
        val ground = exposed.filter { scene.objectById(it.owner)!!.levelId == scene.groundLevelId }
        val floor = scene.objects.filter { it.kind == "room" && it.levelId == scene.groundLevelId }
        assertTrue(ground.isNotEmpty() && ground.map { it.owner }.distinct().size < floor.size)
        assertTrue(ground.all { it.x > scene.bounds.center.x })
    }

    @Test fun lightFollowsTileWaveAndRecedesWithIt() {
        val open = RoomLight.choose(lamps, shown(VisibilityMode.ROOF_OFF))
        val roofs = scene.objects.filter { it.kind == "roof" }
        fun amount(lamp: RoomLight, ms: Long) = lamp.transmission(roofs.associate {
            it.id to requireNotNull(RoofBuild.at(it.bounds, ms))
        })
        for (lamp in open) {
            val steps = (0L until RoofBuild.DURATION_MS step 25L).map { amount(lamp, it) }
            assertEquals(1f, steps.first(), 0.001f)
            assertEquals(0f, steps.last(), 0.001f)
            assertTrue(steps.any { it > 0.1f && it < 0.9f })
            assertTrue(steps.zipWithNext().all { (a,b) -> a >= b })
        }
    }
}
