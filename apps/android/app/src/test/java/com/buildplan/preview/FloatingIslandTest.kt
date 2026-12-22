package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FloatingIslandTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    private fun island(plot: Plot) = FloatingIsland.build(plot, IslandSky.span(plot, scene.bounds.radius))

    /** Every edge is shared by exactly two triangles that run along it in opposite ways: no hole, no flipped face. */
    private fun assertClosed(m: WorldMesh) {
        val edges = HashMap<Long, Int>()
        for (t in m.indices.indices step 3) for (k in 0..2) {
            val a = m.indices[t + k]; val b = m.indices[t + (k + 1) % 3]
            val key = min(a, b).toLong() shl 32 or max(a, b).toLong()
            edges[key] = (edges[key] ?: 0) + if (a < b) 1 else -1
        }
        val open = edges.filterValues { it != 0 }.keys.map { val v = (it ushr 32).toInt() * 3; m.positions.slice(v..v + 2) }
        assertEquals(open.toString(), 0, open.size)
    }

    @Test fun rockFollowsEveryOutlineReachesALittleBeyondItAndStaysUnderTheLawn() {
        val plots = PlotShape.entries.map { Plot.preset(scene.bounds, it) } + Plot(PlotShape.CUSTOM, 7.3, 18.6, 9.0, 14.2)
        for (plot in plots) {
            val made = island(plot)
            val rock = made.rock
            assertClosed(rock)
            assertTrue("$plot: ${rock.triangleCount}", rock.triangleCount in 25_000..75_000)
            assertTrue("$plot: ${made.leaves.triangleCount}", made.leaves.triangleCount in 4_000..26_000)
            val metres = sqrt(plot.width * plot.depth) / 34
            val touched = BooleanArray(36)
            for (v in 0 until rock.vertexCount) {
                val x = rock.positions[v * 3].toDouble(); val y = rock.positions[v * 3 + 1]; val z = rock.positions[v * 3 + 2].toDouble()
                val r = hypot(x, z); val edge = plot.reach(0.0, 0.0, x / r, z / r)
                // Under the lawn nothing comes through the grass; the kerb stands outside it, below it.
                assertTrue(y < 0f)
                if (r < edge - 1.0) assertTrue(y < -0.2)
                assertTrue("$plot: $r beyond $edge", r < edge * 1.02 + 4.2 * metres)
                if (r > edge - 0.4 && y > -1.2 * metres) touched[((atan2(z, x) + PI) / (2 * PI) * 36).toInt().coerceAtMost(35)] = true
            }
            assertTrue("the kerb goes all the way round $plot ${touched.toList()}", touched.all { it })
        }
    }

    /** A piece torn out of a mountain: several points of different depth, overhangs, and no two halves alike. */
    @Test fun undersideIsDeepBrokenAndUneven() {
        val plot = Plot.preset(scene.bounds)
        val rock = island(plot).rock
        val depth = FloatingIsland.depth(plot)
        val low = (0 until rock.vertexCount).minOf { rock.positions[it * 3 + 1] }
        assertTrue(low < -Scenery.BASE_THICK_M - 0.9 * depth)
        assertTrue(low > -Scenery.BASE_THICK_M - 1.3 * depth)
        // The lowest point in each of 12 directions, half way out: they differ by a good part of the depth.
        val ends = FloatArray(12)
        for (v in 0 until rock.vertexCount) {
            val x = rock.positions[v * 3]; val z = rock.positions[v * 3 + 2]
            if (hypot(x, z) < plot.width * 0.22) continue
            val k = ((atan2(z, x) + PI) / (2 * PI) * 12).toInt().coerceAtMost(11)
            ends[k] = min(ends[k], rock.positions[v * 3 + 1])
        }
        assertTrue(ends.toList().toString(), ends.max() - ends.min() > 0.18 * depth)
        val up = (0 until rock.vertexCount).count { rock.normals[it * 3 + 1] > 0.5f && rock.positions[it * 3 + 1] < -2f }
        val down = (0 until rock.vertexCount).count { rock.normals[it * 3 + 1] < -0.5f }
        assertTrue("ledges $up", up > rock.vertexCount / 40)
        assertTrue("overhangs $down", down > rock.vertexCount / 10)
        // Triangles of one size, however steep: nothing is stretched down a cliff.
        val p = rock.positions
        var longest = 0.0
        for (t in rock.indices.indices step 3) for (k in 0..2) {
            val a = rock.indices[t + k] * 3; val b = rock.indices[t + (k + 1) % 3] * 3
            longest = max(longest, sqrt(((p[a] - p[b]).pow(2) + (p[a + 1] - p[b + 1]).pow(2) + (p[a + 2] - p[b + 2]).pow(2)).toDouble()))
        }
        assertTrue("$longest", longest < 0.075 * plot.width)
    }

    @Test fun theSameTornRockEveryTime() {
        val plot = Plot(PlotShape.CUSTOM, 7.3, 18.6, 9.0, 14.2)
        val a = island(plot); val b = island(plot)
        assertArrayEquals(a.rock.positions, b.rock.positions, 0f)
        assertArrayEquals(a.rock.indices, b.rock.indices)
        assertArrayEquals(a.leaves.positions, b.leaves.positions, 0f)
        assertArrayEquals(a.rock.colours, b.rock.colours, 0f)
    }

    /** Several falls of different width leave caves in the cliff, clear the rock below and end in the cloud. */
    @Test fun waterLeavesTheRockAndFallsClearOfItIntoTheCloud() {
        for (plot in PlotShape.entries.map { Plot.preset(scene.bounds, it) } + Plot(PlotShape.CUSTOM, 7.3, 18.6, 9.0, 14.2)) {
            val made = island(plot)
            assertTrue(made.falls.size >= 5)
            assertTrue(made.falls.maxOf { it.half } > 3 * made.falls.minOf { it.half })
            val level = CloudSea.level(plot)
            for (f in made.falls) {
                val n = f.points
                assertTrue(f.path[1] < -Scenery.BASE_THICK_M && f.path[1] > level * 0.4)
                assertTrue(f.path[n * 3 - 2] < level)
                for (i in 1 until n) {
                    assertTrue(f.path[i * 3 + 1] <= f.path[i * 3 - 2] + 1e-3)
                    // Never back towards the rock.
                    val step = (f.path[i * 3] - f.path[i * 3 - 3]) * f.outX + (f.path[i * 3 + 2] - f.path[i * 3 - 1]) * f.outZ
                    assertTrue(step > -1e-3)
                }
            }
            val sheets = FloatingIsland.sheets(made)
            assertTrue(sheets.triangleCount < 6000 && sheets.vertexCount < 65536)
            assertTrue(sheets.positions.all { it.isFinite() } && sheets.colours.all { it.isFinite() })
        }
    }

    @Test fun houseAndGardenAreIndependentAndPostLightExpandsWithoutNewGeometry() {
        val normal = LampLevels()
        val strong = LampLevels(house = 0, garden = 200)
        assertEquals(0f, strong.power(false), 0f)
        assertEquals(2f, strong.power(true), 0f)
        assertEquals(1f, strong.range(false), 0f)
        assertEquals(normal.power(true), LampLevels(house = 200).power(true), 0f)
        assertTrue(PostField.radius(strong) in 1.7f..PostField.LIMIT)
        assertTrue(PostField.radius(normal) < PostField.radius(strong))
        val grid = Plot(PlotShape.CUSTOM, 12.0, 5.0, 9.0, 13.0)
        val field = PostField(grid, 4.0, 3.0, listOf(Vec3(8.7, 0.0, 1.0)))
        fun distance(x: Double): Float {
            val row = ((1 - field.rear) * field.dv * PostField.SIZE).toInt()
            val column = ((x - field.west) * field.du * PostField.SIZE).toInt()
            return (field.pixels[row * PostField.SIZE + column].toInt() and 255) * PostField.LIMIT / 255f
        }
        assertTrue(distance(8.7) < 0.08f)
        assertTrue(distance(7.23) in PostField.radius(normal)..PostField.radius(strong))
        assertEquals(PostField.LIMIT, distance(-7.3), 0f)
    }
}
