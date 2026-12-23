package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ScenePart
import com.buildplan.preview.scene.SemanticGroup
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

/** How the plot gets wet and dries, and where water stands on it. */
class WetnessTest {
    private fun run(w: Wetness, wanted: Float, from: Long, ms: Long): Int {
        var writes = 0
        for (t in from..from + ms step 8) if (w.step(wanted, t, false)) writes++
        return writes
    }

    @Test fun threeSecondsToSoakAndEightToDry() {
        val w = Wetness()
        w.step(0f, 0, false)
        val writes = run(w, 1f, 0, 1_500)
        assertEquals(0.5f, w.amount, 0.03f)
        run(w, 1f, 1_500, 1_600)
        assertEquals(1f, w.amount, 0f)
        assertTrue("a write a step, not a frame: $writes", writes <= Wetness.STEPS / 2 + 1)
        assertEquals("nothing is written at rest", 0, run(w, 1f, 3_200, 5_000))
        run(w, 0f, 8_300, 4_000)
        assertEquals(0.5f, w.amount, 0.03f)
        run(w, 0f, 12_300, 4_200)
        assertEquals(0f, w.amount, 0f)
        assertEquals(0f, w.pools, 0f)
    }

    @Test fun atOnceWhenAsked() {
        val w = Wetness()
        assertTrue(w.step(0.9f, 5, true))
        assertEquals(0.9f, w.amount, 0f)
        assertFalse(w.step(0.9f, 10, true))
        assertTrue(w.step(0f, 20, true))
        assertEquals(0f, w.amount, 0f)
    }

    @Test fun puddlesComeAfterTheWetAndGoBeforeTheLastOfIt() {
        val w = Wetness()
        w.step(0.35f, 0, true)
        assertEquals(0f, w.pools, 0f)
        w.step(0.7f, 1, true)
        assertTrue(w.pools in 0.3f..0.9f)
        w.step(1f, 2, true)
        assertEquals(1f, w.pools, 0f)
    }

    @Test fun onlyRainWetsAndHarderRainMore() {
        for (sky in SkyCover.entries) for (falls in Falling.entries) if (falls != Falling.RAIN) assertEquals(0f, Wetness.of(HouseWeather(sky = sky, falls = falls)), 0f)
        val light = Wetness.of(HouseWeather(falls = Falling.RAIN, fall = 0.1f))
        val hard = Wetness.of(HouseWeather(falls = Falling.RAIN, fall = 1f))
        assertTrue(light in 0.7f..0.95f && hard > light && hard <= 1f)
        assertEquals("the rings' clock comes round", Wetness.rings(0), Wetness.rings(Wetness.ROUND_S * 1000L), 0f)
    }

    @Test fun nothingIndoorsGetsWet() {
        fun part(p: GeometryPart, group: SemanticGroup = SemanticGroup.derive(p)) = ScenePart(p, p.name, null, 0, 3, group)
        for (p in listOf(GeometryPart.SLAB, GeometryPart.ROOM_FLOOR, GeometryPart.STAIR_STEP, GeometryPart.DOOR_LEAF, GeometryPart.WINDOW_GLASS, GeometryPart.WALL_REVEAL, GeometryPart.ROOF_REVEAL))
            assertNull(p.name, RainCoat.of(part(p)))
        assertNull(RainCoat.of(part(GeometryPart.WALL, SemanticGroup.WALL_INTERIOR)))
        assertEquals(RainCoat.ROOF, RainCoat.of(part(GeometryPart.ROOF_PLANE)))
        // An outer wall has a room behind it: the material asks which side it is on.
        assertTrue(requireNotNull(RainCoat.of(part(GeometryPart.WALL))).hasRooms)
        assertTrue(requireNotNull(RainCoat.of(part(GeometryPart.WINDOW_FRAME))).hasRooms)
        assertTrue(RainCoat.ROOF.rough < RainCoat.GRASS.rough && RainCoat.WALL.takes < RainCoat.ROOF.takes)
    }

    @Test fun waterStandsOnATenthOfThePlotClearOfTheWalls() {
        for (key in listOf("marcowki-c-v35501", "anna-v35421", "lyon-v35421", "bakopy-g2e-v3620", "demo")) {
            val scene = TestScenes.scene(key)
            for (shape in listOf(PlotShape.RECTANGLE, PlotShape.ROUND)) {
                val plot = Plot.preset(scene.bounds, shape)
                val land = Scenery.of(scene, plot)!!
                val map = PuddleMap(scene, plot, land)
                assertTrue("$key $shape ${map.share}", map.share in 0.06..0.12)
                var wet = 0
                var asked = 0
                val walls = scene.objects.filter { it.kind == "wall" && it.levelId == scene.groundLevelId && it.hasGeometry }.map { it.bounds }
                for (k in 0 until 220) for (i in 0 until 220) {
                    val x = land.centreX - plot.west + plot.width * (i + 0.5) / 220
                    val z = land.centreZ - plot.rear + plot.depth * (k + 0.5) / 220
                    asked++
                    if (map.at(x, z) < 0.5f) continue
                    wet++
                    assertTrue("$key water over the fence", plot.inside(x - land.centreX, z - land.centreZ, FenceLine.RIM))
                    for (b in walls) assertFalse("$key water in a wall at $x $z", x in b.min.x..b.max.x && z in b.min.z..b.max.z &&
                        hypot(b.size.x, b.size.z) - maxOf(b.size.x, b.size.z) < 0.05)
                }
                assertTrue("$key $shape ${wet.toDouble() / asked}", wet.toDouble() / asked in 0.02..0.12)
            }
        }
    }

    @Test fun theSamePlotHasTheSamePuddlesAndTheyAreNotCamouflage() {
        val scene = TestScenes.scene("marcowki-c-v35501")
        val plot = Plot.preset(scene.bounds)
        val land = Scenery.of(scene, plot)!!
        val map = PuddleMap(scene, plot, land)
        assertArrayEquals(map.pixels, PuddleMap(scene, plot, land).pixels)
        // Count them: a few dozen specks would be a pattern, one would be a flood.
        val n = PuddleMap.SIZE
        val water = BooleanArray(n * n) { (map.pixels[4 * it].toInt() and 255) >= 128 }
        val sizes = ArrayList<Int>()
        val stack = ArrayDeque<Int>()
        for (s in water.indices) if (water[s]) {
            var size = 0
            stack += s; water[s] = false
            while (stack.isNotEmpty()) {
                val c = stack.removeLast(); size++
                for (d in intArrayOf(-1, 1, -n, n)) { val o = c + d; if (o in water.indices && water[o]) { water[o] = false; stack += o } }
            }
            sizes += size
        }
        val texel = plot.width * plot.depth / (n * n)
        val large = sizes.count { it * texel > 0.4 }
        assertTrue("$large puddles: ${sizes.map { it * texel }}", large in 4..18)
        assertTrue(sizes.max() * texel > 2.5)
    }
}
