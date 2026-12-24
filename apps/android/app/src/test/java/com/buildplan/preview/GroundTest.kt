package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** The ground of the plot (1418): what it is painted from, what happened to it, the grass that stands, and the mud. */
class GroundTest {
    private val scene = TestScenes.scene("marcowki-c-v35501")

    private fun plots(): List<Plot> = PlotShape.entries.filter { it != PlotShape.CUSTOM }.map { Plot.preset(scene.bounds, it) }

    @Test fun thePicturesAreFullOfThingsAndTheSameEveryWay() {
        for (p in listOf(GroundTextures.turf, GroundTextures.earth)) {
            val n = p.size
            assertEquals(n * n * 4, p.pixels.capacity())
            fun at(i: Int, k: Int, c: Int) = p.pixels.get(4 * (Math.floorMod(k, n) * n + Math.floorMod(i, n)) + c).toInt() and 255
            val mean = IntArray(4) { c -> var s = 0L; for (k in 0 until n) for (i in 0 until n) s += at(i, k, c); (s / (n * n)).toInt() }
            // It leans no way as a whole, or light would fall on the whole plot from the side.
            assertTrue("${mean.toList()}", abs(mean[0] - 128) < 7 && abs(mean[1] - 128) < 7)
            assertTrue("${mean.toList()}", mean[2] in 70..190)
            // The tile goes on over its own edge as it does inside.
            fun step(i: Int) = (0 until n).sumOf { k -> abs(at(i, k, 2) - at(i - 1, k, 2)) }.toDouble() / n
            assertTrue(step(0) < 1.5 * (1..40).map { step(it * 12) }.average())
        }
    }

    @Test fun grassGrowsOnlyWhereThereIsGround() {
        for (plot in plots()) {
            val lot = Garden.build(scene, plot)!!
            val map = lot.land!!; val s = lot.scenery
            for (o in scene.objects) if (o.kind == "wall" && o.levelId == scene.groundLevelId && o.hasGeometry) {
                val c = o.bounds.center
                assertEquals(o.id, 0f, map.at(c.x, c.z, 2), 0f)
            }
            val drive = Plot.driveway(scene, plot)!!
            for (t in listOf(0.3, 0.6, 0.9)) assertEquals(0f, map.at(drive.startX + drive.dirX * drive.length * t, drive.startZ + drive.dirZ * drive.length * t, 2), 0f)
            val path = s.path!!
            // On the second slab, and in the gap after it.
            assertEquals(0f, map.at(path.startX + path.dirX * 1.17, path.startZ + path.dirZ * 1.17, 2), 0f)
            assertTrue(map.at(path.startX + path.dirX * 1.55, path.startZ + path.dirZ * 1.55, 2) > 0.6f)
            // Past the brow there is only air; just inside the fence the lawn, longer where the rails stand.
            assertEquals(0f, map.at(s.centreX - plot.west - 1.15, s.centreZ, 2), 0f)
            val ring = plot.outline(FenceLine.RIM)
            val a = ring[0]; val b = ring[1]
            val onLine = (a + b) * 0.5
            assertTrue(map.at(s.centreX + onLine.x, s.centreZ + onLine.z, 1) > 0.5f)
            // Most of the lawn is neither worn nor uncut.
            var lawn = 0; var worn = 0; var long = 0
            for (k in 0 until GroundMap.SIZE) for (i in 0 until GroundMap.SIZE) {
                val t = 4 * (k * GroundMap.SIZE + i)
                fun v(c: Int) = map.pixels[t + c].toInt() and 255
                if (v(2) < 250) { if (v(2) == 0) assertEquals(0, v(0)); continue }
                lawn++
                if (v(0) > 110) worn++
                if (v(1) > 90) long++
            }
            assertTrue("$plot worn ${worn.toDouble() / lawn}", worn.toDouble() / lawn in 0.001..0.06)
            assertTrue("$plot uncut ${long.toDouble() / lawn}", long.toDouble() / lawn in 0.02..0.20)
        }
    }

    @Test fun wheelsHaveBeenHereAndNoPlough() {
        val plot = Plot.preset(scene.bounds)
        val lot = Garden.build(scene, plot)!!
        val map = lot.land!!
        val drive = Plot.driveway(scene, plot)!!
        fun lie(u: Double, v: Double) = (GroundMap.LEVEL - map.at(drive.startX + drive.dirX * u + drive.acrossX * v, drive.startZ + drive.dirZ * u + drive.acrossZ * v, 3)) * GroundMap.RANGE
        // Across the drive: a wheel's trough somewhere, and never one beside another like a field.
        var deepest = 0.0
        for (step in 2 until (drive.length * 4).toInt()) {
            val across = (-30..30).map { lie(step * 0.25, it * 0.08) }
            deepest = maxOf(deepest, across.max())
            assertTrue(across.zipWithNext().count { (a, b) -> a < 0.035 && b >= 0.035 } <= 5)
        }
        assertTrue("$deepest", deepest in 0.04..0.12)
        assertArrayEquals(map.pixels, GroundMap(scene, plot, lot.scenery, lot.posts, lot.swing).pixels)
    }

    @Test fun whatStandsGrowsFromTheLawnAndCostsWhatItMay() {
        for (plot in plots()) {
            val lot = Garden.build(scene, plot)!!
            val map = lot.land!!; val y = lot.scenery.groundY
            for (blades in listOf(lot.fringe!!, Turf.round(lot.plants, lot.scenery.centreX, y, lot.scenery.centreZ, lot.scenery.terrain))) {
                assertTrue(blades.rooted)
                assertTrue("${blades.triangleCount}", blades.triangleCount in 500..42_000)
                val v = blades.vertices.duplicate().order(java.nio.ByteOrder.nativeOrder())
                for (i in 0 until blades.vertexCount) {
                    val at = i * Turf.stride(true)
                    val p = FloatArray(3) { v.getFloat(at + it * 4) }; val root = FloatArray(3) { v.getFloat(at + 24 + it * 4) }
                    assertTrue(p.all(Float::isFinite))
                    assertTrue(p[1] - y - lot.scenery.terrain.at(root[0].toDouble(), root[2].toDouble()) in -0.03..0.40 && hypot(p[0] - root[0], p[2] - root[2]) < 0.35f)
                    if (blades === lot.fringe) assertTrue("$plot ${root.toList()}", listOf(-0.05, 0.0, 0.05).any { d -> listOf(-0.05, 0.0, 0.05).any { e -> map.at(root[0] + d, root[2] + e, 2) > 0.5f } })
                }
            }
        }
        assertTrue(Turf.tuft.triangleCount * Turf.NEAR_TUFTS < 90_000)
        assertEquals(24, Turf.tuft.vertices.capacity() / Turf.tuft.vertexCount)
    }

    private fun rain(m: Mud, hard: Float, from: Long, seconds: Int): Int {
        var writes = 0
        for (t in 1..seconds * 60) if (m.step(hard, from + t * 1000L / 60, false)) writes++
        return writes
    }

    @Test fun rainTurnsTheGroundToMudOverMinutes() {
        val pour = Mud(); val usual = Mud(); val drizzle = Mud()
        for (m in listOf(pour, usual, drizzle)) m.step(0f, 0, false)
        val writes = rain(pour, 1f, 0, 10); rain(usual, HouseWeather.USUAL_FALL, 0, 10); rain(drizzle, 0.15f, 0, 10)
        // Something shows within seconds, and harder rain is faster.
        assertTrue("${pour.soaked} ${usual.soaked} ${drizzle.soaked}", pour.soaked > 0.25f && pour.soaked > usual.soaked && usual.soaked > drizzle.soaked && drizzle.soaked > 0.05f)
        assertTrue("steps, not frames: $writes", writes in 40..80)
        assertEquals(0f, pour.pools, 0f)
        rain(pour, 1f, 10_000, 80); rain(usual, HouseWeather.USUAL_FALL, 10_000, 50); rain(drizzle, 0.15f, 10_000, 290)
        assertTrue("a downpour in a minute and a half: ${pour.soaked}", pour.soaked > 0.96f && pour.pools > 0.9f)
        assertTrue("ordinary rain takes longer: ${usual.soaked}", usual.soaked in 0.5f..0.85f)
        assertEquals("a drizzle only makes it sticky", Mud.most(0.15f), drizzle.soaked, 0.01f)
        assertTrue(drizzle.pools < 0.1f)
        // The sun is out: it dries for minutes, and nothing is written once it is dry.
        val from = 90_000L
        rain(pour, 0f, from, 60)
        assertTrue("${pour.soaked}", pour.soaked in 0.7f..0.9f)
        rain(pour, 0f, from + 60_000, 250)
        assertEquals(0f, pour.soaked, 0f)
        assertEquals(0, rain(pour, 0f, from + 400_000, 5))
    }

    @Test fun rainThatWasThereBeforeTheHouseWasOpenedHasDoneItsWork() {
        val m = Mud()
        assertTrue(m.step(1f, 5_000, false))
        assertEquals(1f, m.soaked, 0f)
        assertTrue(m.step(0f, 6_000, true))
        assertEquals(0f, m.soaked, 0f)
        m.clear()
        assertFalse(m.step(0f, 9_000, false))
        // Away for an hour is one step, not an hour of rain at once.
        m.step(1f, 9_016, false)
        m.step(1f, 3_600_000, false)
        assertTrue(m.soaked < 0.1f)
    }
}
