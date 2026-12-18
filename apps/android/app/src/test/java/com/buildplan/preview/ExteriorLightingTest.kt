package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.SceneProjection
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
        val strip = plan.gables.single { it.circuit == Circuit.FRONT_GABLE }
        val gable = scene.objectById(strip.owner)!!
        assertTrue(strip.peakY < gable.bounds.max.y)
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

    @Test fun bothDiffusersAreUnderThePortalAndHalfwayBetweenWallAndEave() {
        assertEquals(setOf(Circuit.FRONT_GABLE, Circuit.REAR_GABLE), plan.gables.map { it.circuit }.toSet())
        for (g in plan.gables) {
            val frame = scene.objectById(requireNotNull(g.frame))!!
            val wall = scene.objectById(g.owner)!!
            val front = g.circuit == Circuit.FRONT_GABLE
            val face = if (front) wall.bounds.max.z else wall.bounds.min.z
            val lip = if (front) frame.bounds.max.z else frame.bounds.min.z
            val left = g.strips.first()
            val right = g.strips.last()
            assertEquals(left.end, right.start)
            assertTrue(left.start.y < left.end.y && right.end.y < right.start.y)
            val underside = frame.positions.indices.step(3)
                .filter { abs(frame.positions[it] - g.peakX) < 0.04 }
                .minOf { frame.positions[it + 1] }
            assertTrue(underside - g.peakY in 0.01..0.08)
            for (p in listOf(left.start, left.end, right.end)) {
                assertEquals((face + lip) * 0.5, p.z, 0.01)
            }
        }
    }

    @Test fun separateBalconyRunsContinueAcrossTheGarageAndLeaveTheSpotlightsClear() {
        val front = plan.balconies.single { it.circuit == Circuit.FRONT_BALCONY }
        val rear = plan.balconies.single { it.circuit == Circuit.REAR_BALCONY }
        val garage = scene.objects.first { o -> o.parts.any { it.semanticGroup == com.buildplan.preview.scene.SemanticGroup.GARAGE_DOOR } }
        assertTrue(front.strip.end.x > garage.bounds.max.x)
        assertTrue(front.strip.start.x < garage.bounds.min.x)
        assertTrue(rear.strip.end.x < garage.bounds.min.x)
        for (lamp in plan.facade.filter { it.kind == FixtureKind.DOWNLIGHT }) {
            assertTrue(abs(front.strip.start.z - lamp.mount.z) > 0.13)
        }
        assertEquals(Circuit.entries.toSet() - Circuit.FENCE, plan.circuits.toSet())
        assertEquals(4, plan.strips.size)
    }

    @Test fun oneContinuousLightmapCrossesStoreysButCastsABalconyShadow() {
        val map = requireNotNull(FacadeLightmap.bake(scene, plan))
        assertEquals(4 * FacadeLightmap.WIDTH * FacadeLightmap.HEIGHT, map.rgba.size)
        fun sample(x: Double, y: Double, channel: Int): Int {
            val b = map.bounds
            val u = ((x - b.min.x) / b.size.x * FacadeLightmap.WIDTH).toInt()
            val v = ((y - b.min.y) / b.size.y * FacadeLightmap.HEIGHT).toInt()
            return map.rgba[(u + v * FacadeLightmap.WIDTH) * 4 + channel].toInt() and 255
        }
        val front = plan.gables.single { it.circuit == Circuit.FRONT_GABLE }
        val wall = scene.objectById(front.owner)!!
        val balcony = plan.balconies.single { it.circuit == Circuit.FRONT_BALCONY }
        val x = (wall.bounds.min.x + balcony.strip.start.x) * 0.5
        val y = wall.bounds.min.y
        val above = sample(x, y + 0.07, 0)
        val below = sample(x, y - 0.07, 0)
        assertTrue("uncovered wall must receive light on both storeys: $above / $below",
            above > 12 && below > 12 && abs(above - below) < 30)
        val under = scene.objectById(balcony.owner)!!.bounds.center.x
        val low = balcony.strip.start.y - 0.45
        assertTrue(sample(under, low, 0) < sample(x, low, 0))
        assertTrue(sample(under, low, 1) > 40)
        assertTrue(sample(under, y + 0.5, 1) == 0)
        assertTrue(map.receivers.containsKey(wall.id))
        assertTrue(map.receivers.keys.any { id ->
            val lower = scene.objectById(id)!!
            lower.bounds.min.y < low && lower.bounds.max.y <= y + 0.1 &&
                lower.bounds.center.z > scene.bounds.center.z && lower.parts.any { it.part == GeometryPart.SURFACE_REGION }
        })
        for (c in 0..3) assertTrue((c until map.rgba.size step 4).any { (map.rgba[it].toInt() and 255) > 100 })
    }

    @Test fun nearTapOnlyAcceptsTheVisibleMatchingWallAndLeavesDoorsAlone() {
        val orbit = OrbitCamera(scene.bounds)
        for (g in plan.gables) {
            val front = g.circuit == Circuit.FRONT_GABLE
            val pose = orbit.home().copy(yawDeg = if (front) 0.0 else 180.0, pitchDeg = 0.0)
            val projection = SceneProjection(orbit, pose, 1440, 3000, ContentInsets.NONE)
            val strip = g.strips.first()
            val at = projection.project((strip.start + strip.end) * 0.5)!!
            val x = at.x.roundToInt()
            val y = at.y.roundToInt()
            val eye = orbit.eye(pose)
            assertEquals(g.circuit, plan.nearStrip(g.owner, x, y + 2, projection, eye))
            assertNull(plan.nearStrip(g.owner, x, y + 110, projection, eye))
            assertNull(plan.nearStrip(scene.objects.first { it.kind == "door" }.id, x, y, projection, eye))
            assertNull(plan.nearStrip(g.owner, x, y, projection, eye.copy(z = scene.bounds.center.z)))
        }
    }

    @Test fun lightStripsAreSolidMeshesWithConsistentWindingAndNoCollapsedFaces() {
        for (segments in plan.strips.values) {
            val mesh = FixtureMesh(emptyList())
            segments.forEach(mesh::strip)
            assertEquals(segments.size * 30, mesh.luminous.size)
            assertTrue(mesh.beams.isEmpty())
            for ((a,b,c) in mesh.luminous.chunked(3)) assertTrue(((b - a) cross (c - a)).length > 1e-8)
            val v = mesh.luminous
            assertTrue(((v[1] - v[0]) cross (v[2] - v[0])).y < 0)
        }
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
        val mesh = FixtureMesh(listOf(sconce))
        assertTrue("no unshadowed spots through the garage wall", mesh.beams.isEmpty())
        assertTrue(mesh.luminous.any { it.y < sconce.mount.y - 0.14 })
        assertTrue(mesh.luminous.any { it.y > sconce.mount.y + 0.14 })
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
        assertTrue(front.first() > bounds.max.z + 4.1 && front.last() < bounds.min.z - 4.1)
        assertTrue(front.zipWithNext().all { (a,b) -> a > b })
        assertEquals(wave.REST, wave.progress(start + wave.DURATION_MS))
        assertEquals(0f, wave.progress(start + wave.PERIOD_MS))
    }
}
