package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CloudBasinTest {
    @Test fun waterfallsStartAtRealRockVerticesBelowTheSoil() {
        for (round in listOf(true,false)) for (depth in listOf(14.0,33.0,58.0)) {
            val shape = if (round) PlotShape.ROUND else PlotShape.CUSTOM
            val plot = Plot(shape,9.0,19.5,depth*0.44,depth*0.56)
            val meshes = FloatingIsland.meshes(plot)
            for (side in listOf(-1,1)) {
                val p = IslandSky.spring(plot,meshes,side)
                val height = (1.16*sqrt(plot.width*plot.depth)).coerceIn(9.0,42.0)
                assertTrue(p.y < -Scenery.BASE_THICK_M - height*0.20)
                assertTrue(p.z*side > 0.0)
                assertTrue(meshes.any { m ->
                    val v = m.positions
                    (v.indices step 3).any { k ->
                        v[k].toDouble() == p.x + plot.offsetX && v[k+1].toDouble() == p.y &&
                            abs(v[k+2] - p.z - plot.offsetZ) < 1e-6
                    }
                })
            }
        }
    }

    @Test fun basinHasFullCoverageAndRealPeaksAboveIt() {
        val v = CloudBasin.vertices
        assertSame(v,CloudBasin.vertices)
        assertTrue(v.size % 15 == 0 && v.size/15 < 13000)
        var area = 0.0
        var canopy = 0
        fun p(i: Int) = Vec3(v[i].toDouble(),v[i+1].toDouble(),v[i+2].toDouble())
        for (i in v.indices step 15) {
            val a = p(i)
            val normal = (p(i+5) - a) cross (p(i+10) - a)
            assertTrue(a.isFinite() && a.y < 0 && normal.length > 1e-10)
            assertTrue(v[i+4] in 0f..1f)
            if (v[i+3] < 0) {
                assertTrue(normal.y > 0)
                area += normal.y*0.5
            } else if (v[i+3] > 0 && normal.y > 0) canopy++
        }
        assertEquals(88.4*88.4,area,0.01)
        assertTrue(canopy >= CloudBasin.PEAKS*11)
    }
}
