package com.buildplan.preview

import com.buildplan.preview.presentation.CloudSea
import com.buildplan.preview.presentation.FarSights
import com.buildplan.preview.presentation.Massifs
import com.buildplan.preview.presentation.WorldMesh
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** What stands and falls in the world round the island (1433). */
class FarSightsTest {
    private val rock = Massifs.all
    private val sights = FarSights.build(rock)

    @Test fun waterFallsFromTheNeighbouringRocksAndSomethingStandsOnThem() {
        val near = Massifs.sites.count { it.kind == Massifs.Kind.NEAR }
        val falls = sights.falls
        assertTrue("${falls.map { it.first }}", falls.count { it.first < near } >= near - 2)
        assertTrue(falls.any { it.first == FarSights.REST })
        for ((_, m) in falls) { val f = m.water.asFloatBuffer(); for (i in 0 until m.waterVertices * 9) assertTrue(f[i].isFinite()) }
        assertEquals(near + 3, sights.starts.size)
        for (k in 0 until near + 2) assertTrue("part $k stands", sights.starts[k + 1] > sights.starts[k])
        println("far: ${sights.built.triangleCount} + ${sights.leaves.triangleCount} triangles, water ${falls.sumOf { it.second.waterCount / 3 }}, spray ${falls.sumOf { it.second.sprayCount / 6 }}")
        assertTrue(sights.built.triangleCount < 60_000 && sights.leaves.triangleCount < 20_000)
        assertTrue(falls.sumOf { it.second.waterCount / 3 } < 40_000)
        assertTrue(sights.built.positions.all { it.isFinite() } && sights.built.normals.all { it.isFinite() })
    }

    /** The camera's lowest eye is over everything within its reach. */
    @Test fun nothingReachesTheCamera() {
        val p = sights.built.positions
        for (v in p.indices step 3) if (hypot(p[v], p[v + 2]) < CloudSea.CAMERA_REACH) assertTrue("${p[v]} ${p[v + 1]} ${p[v + 2]}", p[v + 1] < CloudSea.CAMERA_CLEARANCE)
    }

    /** A balloon goes round for good: nothing may stand in its way. */
    @Test fun theBalloonsMeetNothing() {
        fun free(m: WorldMesh, what: String) {
            for (b in FarSights.BALLOONS) for (v in m.positions.indices step 3) {
                val r = hypot(m.positions[v], m.positions[v + 2])
                val y = m.positions[v + 1]
                if (y > b[1] + b[3] * 1.05f + 0.02f || y < b[1] - b[3] * 2f - 0.02f) continue
                assertTrue("$what at $r, $y of a balloon at ${b[0]}", abs(r - b[0]) > b[3] * 1.02f)
            }
        }
        free(rock.rock, "rock"); free(sights.built, "a building"); free(sights.leaves, "a tree")
        assertEquals(0, com.buildplan.preview.presentation.IslandSky.PERIOD * FarSights.BALLOON_ROUNDS % 16_000L)
    }
}
