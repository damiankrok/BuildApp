package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FloatingIslandTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    private fun island(plot: Plot) = FloatingIsland.build(plot, IslandSky.span(plot, scene.bounds.radius))

    @Test fun rockFollowsEveryOutlineReachesALittleBeyondItAndStaysUnderTheLawn() {
        val line = FenceLine(scene)
        val rect = Plot.preset(scene.bounds)
        // One piece of the front pushed out, one of the right side pushed in; corners pulled out of line.
        val cut = Plots.step(line, rect, 1, 0.5, 9.0)
        val notched = Plots.step(line, cut, 0, 0.5, -4.0)
        for (plot in PlotShape.entries.map { Plot.preset(scene.bounds, it) } + Plot(PlotShape.CUSTOM, 7.3, 18.6, 9.0, 14.2) + cut + notched + Plots.trapezium(line) + Plots.triangle(line) + Plots.sharp(line, 30.0) + Plots.long(line)) {
            val made = island(plot)
            IslandChecks.closed(made.rock)
            assertTrue("$plot: ${made.rock.triangleCount}", made.rock.triangleCount in 25_000..75_000)
            assertTrue("$plot: ${made.leaves.triangleCount}", made.leaves.triangleCount in 4_000..26_000)
            IslandChecks.followsThePlot(made, plot)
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
                IslandChecks.fallsClear(f, plot)
            }
            poured(made.water!!)
        }
    }

    /** What the card is given: finite, light enough, folded rather than flat, and with something in the air round it. */
    private fun poured(m: Cascades.Mesh) {
        assertTrue("${m.waterCount / 3}", m.waterCount / 3 in 1_500..32_000)
        assertTrue("${m.sprayCount / 6} cards", m.sprayCount / 6 in 40..900)
        for ((b, n) in listOf(m.water to m.waterVertices, m.spray to m.sprayVertices)) { val f = b.duplicate().order(java.nio.ByteOrder.nativeOrder()).apply { rewind() }.asFloatBuffer(); assertEquals(n * 9, f.remaining()); for (i in 0 until f.remaining()) assertTrue(f[i].isFinite()) }
        val f = m.water.duplicate().order(java.nio.ByteOrder.nativeOrder()).apply { rewind() }.asFloatBuffer()
        var struck = 0
        for (v in 0 until m.waterVertices) {
            assertTrue(f[v * 9 + 3] in -1f..1f); assertTrue(f[v * 9 + 4] >= 0f); assertTrue(f[v * 9 + 5] in 0f..1f); assertTrue(f[v * 9 + 8] in 0f..1.001f)
            if (f[v * 9 + 8] > 0.6f && f[v * 9 + 5] > 0.02f) struck++
        }
        println("water ${m.waterCount / 3} spray ${m.sprayCount / 6} struck $struck of ${m.waterVertices}")
        assertTrue("it breaks on the rock: $struck", struck > 5)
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

/** What must hold for the rock of any plot. */
internal object IslandChecks {
    /** Every edge is shared by triangles that run along it in opposite ways: no hole, no flipped face. */
    fun closed(m: WorldMesh) {
        val edges = HashMap<Long, Int>()
        for (t in m.indices.indices step 3) for (k in 0..2) {
            val a = m.indices[t + k]; val b = m.indices[t + (k + 1) % 3]
            val key = min(a, b).toLong() shl 32 or max(a, b).toLong()
            edges[key] = (edges[key] ?: 0) + if (a < b) 1 else -1
        }
        assertEquals(0, edges.values.count { it != 0 })
    }

    private fun gap(p: Plot, x: Double, z: Double): Double {
        val ring = p.outline()
        return ring.indices.minOf { i ->
            val a = ring[i]; val e = ring[(i + 1) % ring.size] - a
            val t = (((x - a.x) * e.x + (z - a.z) * e.z) / (e.x * e.x + e.z * e.z)).coerceIn(0.0, 1.0)
            hypot(x - a.x - e.x * t, z - a.z - e.z * t)
        }
    }

    fun followsThePlot(island: FloatingIsland.Island, plot: Plot) {
        val rock = island.rock
        val metres = sqrt(plot.width * plot.depth) / 34
        val p = rock.positions
        // The rock in columns a metre of model wide: its highest and lowest point in each.
        val high = HashMap<Long, Float>(); val low = HashMap<Long, Float>()
        fun key(x: Double, z: Double) = floor(x / metres).toLong() * 100_000 + floor(z / metres).toLong()
        for (v in 0 until rock.vertexCount) {
            val x = p[v * 3].toDouble(); val y = p[v * 3 + 1]; val z = p[v * 3 + 2].toDouble()
            assertTrue(x.isFinite() && y.isFinite() && z.isFinite())
            // Only a boulder in the brow stands over the grass, outside the fence (1417).
            assertTrue("$y over the grass", y < 0f || y < 0.5f && !plot.inside(x, z))
            if (plot.inside(x, z)) { if (gap(plot, x, z) > 0.7 * metres) assertTrue("$y through the lawn of $plot", y < -0.2 * metres) }
            // Never far outside the edge: a notch is open all the way down.
            else assertTrue("${gap(plot, x, z)} outside $plot", gap(plot, x, z) < 3.2 * metres)
            val k = key(x, z)
            high[k] = max(high[k] ?: -1e9f, y); low[k] = min(low[k] ?: 1e9f, y)
        }
        fun near(x: Double, z: Double, of: Map<Long, Float>) = (-1..1).flatMap { i -> (-1..1).mapNotNull { j -> of[key(x + i * metres, z + j * metres)] } }
        // Up to the lawn's edge all the way round, corners and notches included.
        for (q in plot.rim(180)) assertTrue("no rock at $q of $plot", (near(q.x, q.z, high).maxOrNull() ?: -9f) > -1.1 * metres)
        // And under every part of the lawn, a pushed-out piece too.
        for (i in 0..24) for (j in 0..24) {
            val x = -plot.west + plot.width * i / 24; val z = -plot.rear + plot.depth * j / 24
            if (plot.inside(x, z, 1.4 * metres)) assertTrue("nothing under $x, $z of $plot", (near(x, z, low).minOrNull() ?: 0f) < -2.2 * metres)
        }
        // Triangles of one size, however steep: nothing is stretched down a cliff.
        // (The earth's way back into the stone is as long as it has to be; nobody sees it.)
        for (t in 0 until island.stone step 3) for (k in 0..2) {
            val a = rock.indices[t + k] * 3; val b = rock.indices[t + (k + 1) % 3] * 3
            val long = sqrt(((p[a] - p[b]).pow(2) + (p[a + 1] - p[b + 1]).pow(2) + (p[a + 2] - p[b + 2]).pow(2)).toDouble())
            assertTrue("$long", long < 2.4 * metres)
        }
    }

    /** Always down, never back towards the rock, and past the sill in open air beside the plot. */
    fun fallsClear(f: FloatingIsland.Fall, plot: Plot) {
        for (i in 1 until f.points) {
            assertTrue(f.path[i * 3 + 1] <= f.path[i * 3 - 2] + 1e-3)
            val step = (f.path[i * 3] - f.path[i * 3 - 3]) * f.outX + (f.path[i * 3 + 2] - f.path[i * 3 - 1]) * f.outZ
            assertTrue(step > -1e-3)
        }
        val n = f.points - 1
        assertFalse("$plot", plot.inside(f.path[n * 3].toDouble(), f.path[n * 3 + 2].toDouble()))
    }
}
