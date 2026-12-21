package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FloatingIslandTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    @Test fun islandFollowsRoundSquareAndAsymmetricPlotsWithoutRebuildingTheHouse() {
        val plots = PlotShape.entries.map { Plot.preset(scene.bounds, it) } + Plot(PlotShape.CUSTOM, 7.3, 18.6, 9.0, 14.2)
        for (plot in plots) {
            val garden = Garden.build(scene, plot)!!
            val rock = garden.scenery.items.single { it.kind == SceneryKind.CLIFF }
            assertFalse(rock.moves)
            // Strata in three stones, moss on the shelves, creepers and roots: one batch per tone, at most seven.
            val tones = rock.meshes.map { it.tone }
            assertEquals(tones.toSet().size, tones.size)
            assertTrue(tones.containsAll(listOf(SceneryTone.GRANITE, SceneryTone.SLATE, SceneryTone.SHALE, SceneryTone.MOSS, SceneryTone.LEAF, SceneryTone.TRUNK)))
            assertTrue(rock.meshes.sumOf { it.triangleCount } in 5000..10_000)
            val repeat = FloatingIsland.meshes(plot)
            val rim = mutableSetOf<Pair<Float, Float>>()
            val edges = mutableMapOf<Pair<List<Float>, List<Float>>, Int>()
            for ((m, mesh) in rock.meshes.withIndex()) {
                assertArrayEquals(mesh.positions, repeat[m].positions, 0f)
                val p = mesh.positions
                for (i in p.indices step 3) {
                    val x = p[i]
                    val y = p[i + 1]
                    val z = p[i + 2]
                    assertTrue(y <= -Scenery.BASE_THICK_M + 0.0001)
                    if (plot.round) assertTrue(hypot(x, z) <= plot.east + 0.0001) else {
                        assertTrue(x >= -plot.west - 0.0001 && x <= plot.east + 0.0001)
                        assertTrue(z >= -plot.rear - 0.0001 && z <= plot.front + 0.0001)
                    }
                    if (abs(y + Scenery.BASE_THICK_M) < 0.0001) {
                        rim += x to z
                        if (plot.round) assertEquals(plot.east, hypot(x,z).toDouble(), 0.0001)
                        else assertTrue(minOf(abs(x + plot.west), abs(x - plot.east), abs(z + plot.rear), abs(z - plot.front)) < 0.0001)
                    }
                    val j = if (i % 9 == 6) i - 6 else i + 3
                    val edge = p.slice(i..i + 2) to p.slice(j..j + 2)
                    edges[edge] = (edges[edge] ?: 0) + 1
                }
            }
            assertEquals(64, rim.size)
            assertTrue(edges.values.all { it == 1 })
            val boundary = edges.keys.filter { (a,b) -> b to a !in edges }
            assertEquals(64, boundary.size)
            assertTrue(boundary.all { (a,b) -> a[1] == b[1] && abs(a[1] + Scenery.BASE_THICK_M) < 0.0001 })
        }
    }

    /** The underside reads as strata: shelves facing the sky (moss) over overhangs facing down, on every plot shape. */
    @Test fun undersideHasShelvesOverhangsAndAPointedKeel() {
        val plots = PlotShape.entries.map { Plot.preset(scene.bounds, it) }
        for (plot in plots) {
            val meshes = FloatingIsland.meshes(plot)
            var up = 0.0
            var down = 0.0
            for (m in meshes.filter { it.tone != SceneryTone.LEAF && it.tone != SceneryTone.TRUNK }) {
                val n = m.normals
                for (i in n.indices step 9) {
                    if (n[i + 1] > 0.42f) up++
                    if (n[i + 1] < -0.55f) down++
                }
            }
            assertTrue("shelves on $plot", up >= 60)
            assertTrue("overhangs on $plot", down >= 200)
            val ys = meshes.flatMap { m -> (m.positions.indices step 3).map { m.positions[it + 1] } }
            val depth = FloatingIsland.depth(plot)
            assertTrue(ys.min() < -Scenery.BASE_THICK_M - depth)
            // Hanging strands stay above the keel and below the lawn.
            val strands = meshes.filter { it.tone == SceneryTone.LEAF || it.tone == SceneryTone.TRUNK }
            assertTrue(strands.all { m -> (m.positions.indices step 3).all { m.positions[it + 1] in (-Scenery.BASE_THICK_M - 0.8 * depth).toFloat()..(-Scenery.BASE_THICK_M).toFloat() } })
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
