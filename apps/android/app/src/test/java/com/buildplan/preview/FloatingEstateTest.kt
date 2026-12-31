package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.progress.*
import com.buildplan.preview.scene.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FloatingEstateTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    @Test fun theFenceAppearsAtGardenAndSurvivesBothRoofFilters() {
        val timeline = ConstructionTimeline(StageProjection(scene))
        for (stage in ConstructionStageKey.entries) {
            val f = timeline.frame(TimelineCursor.Stage(stage), null)
            assertEquals(stage >= ConstructionStageKey.GARDEN, f.showGarden)
        }
        assertTrue(timeline.frame(TimelineCursor.Target, null).showGarden)
        assertTrue(timeline.frame(TimelineCursor.Now, null).showGarden)
    }

    @Test fun theGarageBandOfAnOlderHouseFollowsTheGroundWallWhenTheDeckIsRemoved() {
        // the band is the roof's in a house delivered before 1439
        val scene = TestScenes.scene("marcowki-c-v35423")
        val links = FacadeBands.owners(scene)
        val roof = scene.objects.single { o -> o.levelId == scene.groundLevelId &&
            o.parts.any { it.semanticGroup == SemanticGroup.FLAT_ROOF } }
        val owners = links.getValue(roof.id)
        assertTrue(owners.isNotEmpty())
        val wall = owners.values.distinct().single()
        val host = scene.objectById(wall)!!
        assertEquals(roof.levelId,host.levelId)
        assertTrue(host.parts.all { it.part == GeometryPart.WALL })
        assertTrue(owners.keys.all { roof.parts[it].part == GeometryPart.ROOF_TRIM })
        assertTrue(owners.keys.any { roof.parts[it].semanticGroup == SemanticGroup.WALL_SECONDARY })
        for (mode in listOf(VisibilityMode.ROOF_OFF, VisibilityMode.CUTAWAY)) {
            val shown = Visibility.visibleObjectIds(scene, mode)
            assertFalse(roof.id in shown)
            assertTrue(wall in shown)
        }
    }

    @Test fun theBeamOverTheGarageStaysWhenItsRoofIsTakenOff() {
        val beam = scene.objects.single { it.id.endsWith(":beam") }
        assertTrue(beam.parts.isNotEmpty() && beam.parts.all { it.isFacadeBeam })
        for (mode in listOf(VisibilityMode.ROOF_OFF, VisibilityMode.CUTAWAY)) {
            val shown = Visibility.visibleObjectIds(scene, mode)
            assertTrue(beam.id in shown)
            assertFalse(scene.objects.single { o -> o.levelId == scene.groundLevelId && o.parts.any { it.semanticGroup == SemanticGroup.FLAT_ROOF } }.id in shown)
        }
    }

    @Test fun aSecondTapNeverRestartsTheFirstWaveEvenIfTapsAreQueued() {
        val waves = RoofWaves()
        waves.tap(0)
        repeat(6) { waves.tap(100) }
        assertEquals(RoofRipple.manual(650), waves.advance(650))
        assertEquals(RoofRipple.front(scene.bounds, RoofRipple.manual(350)), waves.front(scene.bounds,1,650))
        assertEquals(RoofRipple.front(scene.bounds, RoofRipple.manual(50)), waves.front(scene.bounds,2,650))
        assertEquals(RoofRipple.manual(2850), waves.advance(3150))
        assertEquals(RoofRipple.manual(2850), waves.advance(6300))
        assertEquals(RoofRipple.REST, waves.advance(6600))
    }

    @Test fun aShiftedOvalKeepsTheGatePostsAndLawnOnTheSameCurve() {
        val line = FenceLine(scene)
        val initial = Plot.preset(scene.bounds, PlotShape.ROUND)
        for (i in 0..3) {
            val p = line.move(initial, i, 5.0)
            assertTrue(p.round)
            assertEquals(p, line.decode(p.encode()))
            val lot = Garden.build(scene,p)!!
            val c = scene.bounds.center
            assertTrue(lot.gate.isNotEmpty())
            for (post in lot.posts) {
                val x = post.x-c.x-p.offsetX
                val z = post.z-c.z-p.offsetZ
                assertEquals(1.0, hypot(x/(p.width/2-FenceLine.RIM),z/(p.depth/2-FenceLine.RIM)), 0.00001)
            }
            for (k in 0..31) {
                val angle = PI*k/16
                val dx = cos(angle)
                val dz = sin(angle)
                val r = p.reach(0.0,0.0,dx,dz)
                assertEquals(1.0,hypot((r*dx-p.offsetX)/(p.width/2),(r*dz-p.offsetZ)/(p.depth/2)),0.00001)
            }
            val transform = FloatArray(16)
            for (k in 0..8) {
                lot.placeGate(k/8f, transform)
                for (v in lot.gate) {
                    val x = v.x*transform[0]+v.z*transform[8]+transform[12]-c.x
                    val z = v.x*transform[2]+v.z*transform[10]+transform[14]-c.z
                    assertTrue(p.insideOval(x,z,0.0))
                }
            }
        }
    }

    @Test fun inwardDragCannotSliceThroughTheHouse() {
        val line = FenceLine(scene)
        val c = scene.bounds.center
        var p = Plot.preset(scene.bounds, PlotShape.ROUND)
        for (i in 0..3) {
            p = line.move(p, i, -100.0)
            assertEquals(p, line.decode(p.encode()))
            for (v in listOf(line.outline.min,line.outline.max)) for (w in listOf(line.outline.min,line.outline.max)) {
                assertTrue(p.insideOval(v.x-c.x,w.z-c.z,FenceLine.RIM))
            }
        }
    }

    @Test fun cliffReachesTheCloudSeaAndHazeLeavesTheCloseupClear() {
        val plot = Plot.preset(scene.bounds, PlotShape.RECTANGLE)
        val rock = FloatingIsland.build(plot, IslandSky.span(plot, scene.bounds.radius)).rock
        val deepest = (0 until rock.vertexCount).minOf { rock.positions[it * 3 + 1] }
        assertTrue(-deepest > sqrt(plot.depth*plot.width))
        val levels = (0..100).map { IslandSky.panorama(it.toDouble(),10.0) }
        assertTrue(levels.zipWithNext().all { (a,b) -> a <= b && b-a < 0.05f })
        assertEquals(0f,levels[24])
        assertEquals(1f,levels[70])
    }
}
