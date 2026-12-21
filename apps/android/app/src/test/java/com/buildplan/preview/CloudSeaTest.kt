package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** OWNER (1412): the clouds under the island are opaque, modelled and fixed in the world; spires stand out of them. */
class CloudSeaTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    @Test fun waterfallsStartAtRealStoneVerticesBelowTheSoil() {
        for (round in listOf(true, false)) for (depth in listOf(14.0, 33.0, 58.0)) {
            val shape = if (round) PlotShape.ROUND else PlotShape.CUSTOM
            val plot = Plot(shape, 9.0, 19.5, depth * 0.44, depth * 0.56)
            val meshes = FloatingIsland.meshes(plot)
            for (side in listOf(-1, 1)) {
                val p = IslandSky.spring(plot, meshes, side)
                val height = FloatingIsland.depth(plot)
                assertTrue(p.y < -Scenery.BASE_THICK_M - height * 0.20)
                assertTrue(p.z * side > 0.0)
                // Above the deck, so the water has somewhere to fall.
                assertTrue(p.y > CloudSea.level(plot))
                assertTrue(meshes.filter { it.tone in setOf(SceneryTone.GRANITE, SceneryTone.SLATE, SceneryTone.SHALE) }.any { m ->
                    val v = m.positions
                    (v.indices step 3).any { k ->
                        v[k].toDouble() == p.x + plot.offsetX && v[k + 1].toDouble() == p.y &&
                            abs(v[k + 2] - p.z - plot.offsetZ) < 1e-6
                    }
                })
            }
        }
    }

    @Test fun deckIsAClosedOpaqueSheetToTheHorizonWithinBudget() {
        val m = CloudSea.clouds
        assertSame(m, CloudSea.clouds)
        assertEquals(CloudSea.RINGS * CloudSea.SECTORS + 1, m.vertexCount)
        assertTrue(m.triangleCount in 60_000..85_000)
        assertTrue(m.indices.all { it in 0 until m.vertexCount })
        var area = 0.0
        val p = m.positions
        for (t in m.indices.indices step 3) {
            val (a, b, c) = Triple(m.indices[t] * 3, m.indices[t + 1] * 3, m.indices[t + 2] * 3)
            // Seen from above, every cell faces up: no hole, no fold, nothing see-through.
            val cy = (p[b + 2] - p[a + 2]) * (p[c] - p[a]) - (p[b] - p[a]) * (p[c + 2] - p[a + 2])
            assertTrue(cy > 0)
            area += cy * 0.5
        }
        val outer = CloudSea.ringRadius(CloudSea.RINGS - 1)
        assertEquals(CloudSea.RADIUS, outer, 1e-9)
        // The polygon of the outer ring: the deck covers it completely.
        assertEquals(0.5 * CloudSea.SECTORS * outer * outer * sin(2 * PI / CloudSea.SECTORS), area, area * 1e-3)
        for (v in 0 until m.vertexCount) {
            val y = p[v * 3 + 1]
            val rho = hypot(p[v * 3].toDouble(), p[v * 3 + 2].toDouble())
            assertTrue(y.isFinite() && abs(y) < 1.6 * CloudSea.cell(rho))
            val n = Triple(m.normals[v * 3], m.normals[v * 3 + 1], m.normals[v * 3 + 2])
            assertEquals(1.0, sqrt((n.first * n.first + n.second * n.second + n.third * n.third).toDouble()), 1e-4)
            assertTrue(n.second >= -1e-4f)
            assertTrue(m.colours[v * 4 + 3] in 0.25f..1f)
        }
        // Rounded heads, not a flat sheet: a good share of the deck leans more than 30° from level.
        val steep = (0 until m.vertexCount).count { m.normals[it * 3 + 1] < 0.87f }
        assertTrue(steep > m.vertexCount / 5)
    }

    @Test fun spiresStandOutOfTheDeckNearestFirstAndAreClosedToTheCamera() {
        val s = CloudSea.spires
        assertSame(s, CloudSea.spires)
        assertTrue(CloudSea.spireSites.size >= 20)
        assertTrue(s.mesh.triangleCount < 40_000)
        assertTrue(s.distances.toList().zipWithNext().all { (a, b) -> a <= b + 1.0 })
        assertEquals(s.mesh.indices.size, s.starts.last())
        for ((k, site) in CloudSea.spireSites.withIndex()) {
            val from = s.starts[k]
            val to = s.starts[k + 1]
            assertTrue(to > from)
            val top = (from until to).maxOf { s.mesh.positions[s.mesh.indices[it] * 3 + 1] }
            assertTrue(top > site[2])
            // Within the camera's reach every pillar, trees included, stays under the camera's lowest eye.
            if (hypot(site[0], site[1]) < CloudSea.CAMERA_REACH) assertTrue(top < CloudSea.CAMERA_CLEARANCE - 0.1)
            else assertTrue(hypot(site[0], site[1]) - site[3] * 1.5 > CloudSea.CAMERA_REACH)
            assertTrue(site[2] > 0.5)
        }
        assertEquals(0, s.firstOutside(0.0))
        assertEquals(s.mesh.indices.size, s.firstOutside(1e9))
        assertTrue(s.firstOutside(2.0) in 1 until s.mesh.indices.size)
    }

    @Test fun theEyeStaysAboveTheDeckAndEverythingWithinReachStaysBelowIt() {
        val span = 20.0
        val deck = -35.0
        // The farthest orbit (14 house radii, at most ~11 spans) at the lowest pitch would sink into the deck.
        val far = CloudSea.minimumPitch(4.0, 11 * span, deck, span)!!
        assertTrue(far > -10.0)
        val eye = 4.0 + 11 * span * sin(Math.toRadians(far))
        assertEquals(deck + CloudSea.CAMERA_CLEARANCE * span, eye, 1e-6)
        // Close to the house every pitch the orbit allows (down to −10°) stays free.
        assertTrue((CloudSea.minimumPitch(4.0, 10.0, deck, span) ?: -90.0) < -10.0)
        assertNull(CloudSea.minimumPitch(4.0, 2.0, deck, span))
        // The deck's crests stay below the lowest eye everywhere the camera can go.
        val m = CloudSea.clouds
        for (v in 0 until m.vertexCount) {
            val rho = hypot(m.positions[v * 3].toDouble(), m.positions[v * 3 + 2].toDouble())
            if (rho < CloudSea.CAMERA_REACH) assertTrue(m.positions[v * 3 + 1] < CloudSea.CAMERA_CLEARANCE - 0.3)
        }
    }

    @Test fun anchorFollowsThePlotNotTheCameraAndDriftIsAPeriodicTurn() {
        val plot = Plot.preset(scene.bounds)
        val garden = Garden.build(scene, plot)!!
        val span = IslandSky.span(plot, scene.bounds.radius).toDouble()
        val y = garden.scenery.groundY + CloudSea.level(plot)
        val m = CloudSea.anchor(3.0, y, -2.0, span)
        // The deck's centre lands under the island's axis at the deck level; one unit is one span.
        assertArrayEquals(floatArrayOf(3f, y.toFloat(), -2f, 1f), m.copyOfRange(12, 16), 1e-5f)
        assertEquals(span, hypot(m[0].toDouble(), m[2].toDouble()), 1e-5)
        assertEquals(span, m[5].toDouble(), 1e-5)
        // The rock's lowest fifth is in the cloud.
        val keel = FloatingIsland.meshes(plot).minOf { mesh -> (mesh.positions.indices step 3).minOf { mesh.positions[it + 1] } }
        assertTrue(keel < CloudSea.level(plot))
        assertTrue(CloudSea.level(plot) < -Scenery.BASE_THICK_M - 0.7 * FloatingIsland.depth(plot))
        assertEquals(0.0, CloudSea.spin(0), 0.0)
        assertEquals(CloudSea.spin(0), CloudSea.spin(CloudSea.DRIFT_MS), 0.0)
        assertEquals(CloudSea.spin(1000), CloudSea.spin(1049), 0.0)
        assertTrue(CloudSea.spin(1050) > CloudSea.spin(1000))
        // A plot change moves the same bytes; it never regenerates the deck.
        val other = Plot(PlotShape.CUSTOM, 7.3, 18.6, 9.0, 14.2)
        assertSame(CloudSea.clouds, CloudSea.clouds)
        assertNotEquals(CloudSea.level(plot), CloudSea.level(other), 1e-6)
    }
}
