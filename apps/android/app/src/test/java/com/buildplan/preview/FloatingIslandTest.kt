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
            assertEquals(4, rock.meshes.size)
            assertTrue(rock.meshes.sumOf { it.triangleCount } <= 1100)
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

    @Test fun cloudsStayBelowHorizonAndOutOfTheLighting() {
        val sky = CinematicLook.SKY
        val before = sky.harmonics()
        val regular = sky.cubemap(32, 1).first()
        val image = sky.cubemap(32, 1, landscape = true, clouds = true).first()
        assertTrue(image.all { it.isFinite() && it >= 0f })
        val face = 32 * 32 * 4
        assertArrayEquals(regular.copyOfRange(2*face, 3*face), image.copyOfRange(2*face, 3*face), 0f)
        assertTrue((3*face until 4*face step 4).count { abs(regular[it] - image[it]) > 0.01f } > 650)
        assertArrayEquals(before, sky.harmonics(), 0f)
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
