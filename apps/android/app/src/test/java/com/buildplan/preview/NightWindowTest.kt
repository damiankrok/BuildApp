package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.OpeningMotion
import com.buildplan.preview.presentation.RoomLight
import com.buildplan.preview.presentation.WindowView
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.Visibility
import com.buildplan.preview.scene.VisibilityMode
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class NightWindowTest {
    private val scene by lazy { TestScenes.scene("marcowki-c-v35501") }
    private val lamps by lazy { RoomLight.candidates(scene) }
    private fun shown(mode: VisibilityMode) = Visibility.visibleObjectIds(scene, mode)

    @Test fun bedroomAndLivingRoomLightsRemainOnUnderClosedRoofsAndSlabs() {
        val whole = shown(VisibilityMode.ALL)
        val active = RoomLight.night(lamps, whole)
        assertTrue(active.size in 1..RoomLight.NIGHT_LIMIT)
        assertEquals(lamps.map { it.owner }.toSet(), active.map { it.owner }.toSet())
        assertEquals(scene.levels.map { it.id }.toSet(), active.map { scene.objectById(it.owner)!!.levelId }.toSet())
        for (lamp in active) {
            assertTrue(lamp.brightness(whole, emptyMap()) > 0.6f)
            assertFalse(lamp.exposed(whole))
        }
        assertTrue(RoomLight.night(lamps, emptySet()).isEmpty())
        assertTrue(RoomLight.night(lamps, lamps.map { it.owner }.toSet()).isEmpty())
    }

    @Test fun sameLampChangesBrightnessWhenCutawayIsInstantAndReversible() {
        val whole = shown(VisibilityMode.ALL)
        val ground = shown(VisibilityMode.GROUND_ONLY)
        val intact = RoomLight.night(lamps, whole)
        val revealed = RoomLight.night(lamps, ground).filter { it.exposed(ground) }
        assertTrue(revealed.isNotEmpty())
        for (lamp in revealed) {
            assertTrue(lamp in intact)
            assertEquals(0.76f, lamp.brightness(whole, emptyMap()), 0.001f)
            assertEquals(1f, lamp.brightness(ground, emptyMap()), 0.001f)
            assertEquals(0.76f, lamp.brightness(whole, emptyMap()), 0.001f)
        }
    }

    @Test fun cutawayOnlyKeepsLightsOfRoomsStillShown() {
        for (mode in listOf(VisibilityMode.GROUND_ONLY, VisibilityMode.ROOF_OFF, VisibilityMode.UPPER_ONLY)) {
            val ids = shown(mode)
            val active = RoomLight.night(lamps, ids)
            assertTrue(active.isNotEmpty())
            assertTrue(active.all { it.owner in ids })
            assertTrue(active.filter { it.exposed(ids) }.all { it.brightness(ids, emptyMap()) == 1f })
        }
    }

    @Test fun terraceLooksOutTowardsGardenAndRoofPanesLookAtSky() {
        val centre = scene.bounds.center
        var sliding = 0
        var roofCount = 0
        for (obj in scene.objects) {
            for ((i, part) in obj.parts.withIndex()) {
                if (!WindowView.isPane(part.part)) continue
                val out = WindowView.outward(obj, part, centre)
                assertEquals(1.0, out.length, 0.0001)
                val toRoom = (centre - obj.bounds.center).normalized()
                if (part.part == GeometryPart.ROOFLIGHT_GLASS) {
                    assertTrue((out dot Vec3.UP) > 0.5)
                    assertTrue(abs(out.x) > 0.3)
                    roofCount++
                } else {
                    assertTrue((out dot toRoom) < 0.0)
                    assertTrue(abs(out.y) < 0.001)
                }
                val group = OpeningMotion.of(obj)?.groups?.firstOrNull { i in it.parts } ?: continue
                if (group.operation == "SLIDING") {
                    if (obj.bounds.size.x > obj.bounds.size.z) assertTrue(out.z < -0.9)
                    else assertTrue(out.x > 0.9)
                    assertEquals(0f, group.travelAt(0f), 0.001f)
                    assertEquals(1f, group.travelAt(1f), 0.001f)
                    sliding++
                }
            }
        }
        assertTrue(roofCount > 0 && sliding == 2)
        assertFalse(WindowView.isPane(GeometryPart.RAILING_INFILL))
        assertFalse(WindowView.isPane(GeometryPart.ROOM_FLOOR))
    }
}
