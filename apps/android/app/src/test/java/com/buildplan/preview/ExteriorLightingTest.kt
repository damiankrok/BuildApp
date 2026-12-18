package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.render.FixtureMesh
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ExteriorLightingTest {
    private val scene by lazy { TestScenes.scene("marcowki-c-v35501") }
    private val garden by lazy { Scenery.of(scene)!! }
    private val plan by lazy { ExteriorLighting.of(scene, garden) }

    @Test fun concealedStripFollowsBothActualTimberSlopes() {
        val strip = plan.gables.single()
        val gable = scene.objectById(strip.owner)!!
        assertEquals(gable.bounds.max.y, strip.peakY.toDouble(), 0.015)
        assertTrue(strip.leftPitch > 0 && strip.rightPitch > 0)
        val roof = scene.objectById(strip.roof)!!
        assertTrue(roof.bounds.max.y >= strip.peakY)
        for (i in strip.parts) {
            val part = gable.parts[i]
            assertEquals(GeometryPart.SURFACE_REGION, part.part)
            assertTrue(scene.materials[part.materialId]!!.finishClass!!.startsWith("TIMBER"))
        }
        assertTrue(strip.peakX > gable.bounds.min.x && strip.peakX < gable.bounds.max.x)
    }

    @Test fun facadeOnlyLightsTheEntryAndGarage() {
        val fixtures = plan.facade
        val down = fixtures.filter { it.kind == FixtureKind.DOWNLIGHT }
        assertEquals(2, down.size)
        assertTrue(down.all { lamp -> lamp.aim.y < 0 && scene.objects.any { obj ->
            val b = obj.bounds
            obj.kind == "balcony" && lamp.mount.x in b.min.x..b.max.x &&
                lamp.mount.z in b.min.z..b.max.z && abs(lamp.mount.y - b.min.y) < 0.001
        } })
        val sconce = fixtures.single { it.kind == FixtureKind.SCONCE }
        assertFalse("a projecting wall must not cover the fitting", scene.objects.any { obj ->
            val b = obj.bounds
            obj.kind == "wall" && sconce.mount.x in b.min.x..b.max.x &&
                sconce.mount.y in b.min.y..b.max.y && b.max.z > sconce.mount.z + 0.001
        })
        val beams = FixtureMesh(listOf(sconce)).beams
        assertEquals(2, beams.size)
        assertTrue(beams.first().direction.y * beams.last().direction.y < 0)
        assertTrue(beams.all { it.direction.z < 0 })
    }

    @Test fun lowPostsAlternateSidesWithoutObstructingWalkAndTreesStayOnTheLawn() {
        val path = requireNotNull(garden.path)
        val posts = plan.garden.filter { it.kind == FixtureKind.BOLLARD }
        assertTrue(posts.size in 2..3)
        assertTrue(posts.zipWithNext().all { (a,b) -> (a.aim dot b.aim) < 0 })
        assertTrue(posts.all { path.distanceTo(it.mount.x, it.mount.z) > Scenery.PATH_WIDTH_M / 2 + 0.1 })
        val spots = plan.garden.filter { it.kind == FixtureKind.UPLIGHT }
        assertEquals(2, spots.size)
        assertTrue(spots.all { it.aim.y > 0 && it.aim.z < 0 && hypot(it.mount.x - garden.centreX, it.mount.z - garden.centreZ) < garden.radius })
        assertTrue(ExteriorLighting.of(scene, null).garden.isEmpty())
    }

    @Test fun lightingHasBoundedGeometryAndBeamsAcrossDifferentScenes() {
        for (key in listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "demo")) {
            val building = TestScenes.scene(key)
            val lights = ExteriorLighting.of(building, Scenery.of(building))
            val mesh = FixtureMesh(lights.facade + lights.garden)
            assertTrue(mesh.beams.size <= 9)
            assertTrue(mesh.beams.all { it.range in 1f..4f && abs(it.direction.length - 1) < 1e-5 })
            for (points in listOf(mesh.blades, mesh.graphite, mesh.luminous)) {
                assertTrue(points.size % 3 == 0 && points.size < 3600)
                for ((a,b,c) in points.chunked(3)) assertTrue(((b - a) cross (c - a)).length > 1e-8)
            }
        }
    }

    @Test fun waveTravelsFullyAcrossLaidTilesWithLongRestBetweenPasses() {
        val wave = RoofRipple
        val bounds = scene.objects.filter { it.kind == "roof" }.maxBy { it.bounds.size.z }.bounds
        val start = wave.FIRST_MS
        assertEquals(wave.REST, wave.progress(start - 1))
        assertEquals(0f, wave.progress(start))
        val front = (0L until wave.DURATION_MS step 25L).map { wave.front(bounds, wave.progress(start + it)) }
        assertTrue(front.first() > bounds.max.z + 1.65 && front.last() < bounds.min.z - 1.65)
        assertTrue(front.zipWithNext().all { (a,b) -> a > b })
        assertEquals(wave.REST, wave.progress(start + wave.DURATION_MS))
        assertEquals(0f, wave.progress(start + wave.PERIOD_MS))
    }
}
