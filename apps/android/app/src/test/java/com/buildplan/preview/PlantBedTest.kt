package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** The garden as data, and where on a plot something may stand. */
class PlantBedTest {
    private val scenes = listOf("marcowki-c-v35501", "anna-v35421", "lyon-v35421", "bakopy-g2e-v3620", "demo").map(TestScenes::scene)

    /** The ordinary rectangle, a round plot and one with a side pushed out and a side pulled in. */
    private fun lots() = scenes.flatMap { scene ->
        val line = FenceLine(scene)
        val plain = Plot.preset(scene.bounds)
        val out = line.cut(plain, 3, 3.0, 6.0)?.let { line.move(it, 3, 6.0, 1) }
        val cut = out?.let { line.cut(it, 1, 0.0, 6.0) }?.let { line.move(it, 1, -9.0, 0) }
        listOfNotNull(plain, Plot.preset(scene.bounds, PlotShape.ROUND), cut).map { Garden.build(scene, it)!! to scene }
    }.also { all -> assertTrue(all.any { it.first.spec.irregular }) }

    @Test fun aGardenComesBackAsItWasSaved() {
        val bed = PlantBed(PlantKind.entries.mapIndexed { i, k -> Plant(k, -3.25 + i, 7.5 - i, (60 + i * 5) / 100.0, i * 15.0, i + 1) })
        assertEquals(bed, PlantBed.decode(bed.encode()))
        assertEquals("an empty lawn is a choice", PlantBed(), PlantBed.decode(PlantBed().encode()))
        val rough = PlantBed(listOf(Plant(PlantKind.ROSE, 1.0 / 3, -2.0 / 3, 1.0 / 1.1, 359.7, 9)))
        val back = PlantBed.decode(rough.encode())!!
        assertEquals("settled after one round", back, PlantBed.decode(back.encode()))
        assertEquals(rough.plants.single().snapped(), back.plants.single())
        assertEquals(1.0 / 3, back.plants.single().x, 0.006)
    }

    @Test fun garbageIsNoGarden() {
        for (text in listOf(null, "", "x", "OGROD0|ROSE,1,1,1,0,1", "OGROD1|ROSE,1,1,1,0", "OGROD1|ROSE,NaN,1,1,0,1",
            "OGROD1|ROSE,1,Infinity,1,0,1", "OGROD1|ROSE,1,1,1,0,-4", "OGROD1|ROSE,1,1,1,0,a", "OGROD1||", "OGROD1|ROSE;1;1")) assertNull(text, PlantBed.decode(text))
        // A kind of a newer app is left out, a seed used twice counts once, a size out of range is brought back.
        val read = PlantBed.decode("OGROD1|PALM,1,1,1,0,1|ROSE,1,1,9,-90,2|ROSE,4,4,1,0,2")!!.plants.single()
        assertEquals(Plant(PlantKind.ROSE, 1.0, 1.0, PlantBed.MAX_SIZE, 270.0, 2), read)
        val many = "OGROD1|" + (1..200).joinToString("|") { "ROSE,$it,1,1,0,$it" }
        assertEquals(PlantBed.LIMIT, PlantBed.decode(many)!!.plants.size)
    }

    @Test fun withNothingSavedTheAutomaticPlantingStands() {
        for ((lot, scene) in lots()) {
            assertEquals(lot.scenery.planting, lot.plants)
            assertEquals(Scenery.of(scene, lot.spec)!!.planting, lot.plants)
            assertTrue(lot.plants.plants.size <= Scenery.TREES + Scenery.BUSHES)
            for (p in lot.plants.plants) assertTrue("${scene.key} $p", lot.ground.allows(p, lot.plants.plants))
            val seeds = lot.plants.plants.map { it.seed }
            assertEquals(seeds.toSet().size, seeds.size)
        }
    }

    @Test fun nothingStandsInTheHouseOnAPathOrOutsideTheFence() {
        var asked = 0
        var allowed = 0
        for ((lot, scene) in lots()) {
            val g = lot.ground
            val rnd = Random(4)
            val c = scene.bounds.center
            val walls = FenceLine(scene).walls
            val drive = Plot.driveway(scene, lot.spec)
            repeat(1500) {
                val p = Plant(PlantKind.entries.random(rnd), rnd.nextDouble(-28.0, 28.0), rnd.nextDouble(-28.0, 28.0), rnd.nextDouble(0.6, 1.5), rnd.nextDouble(0.0, 360.0))
                asked++
                if (!g.allows(p)) return@repeat
                allowed++
                assertTrue(lot.spec.inside(p.x, p.z, FenceLine.RIM))
                for (w in walls) assertFalse("${scene.key} $p in $w", c.x + p.x in w.min.x..w.max.x && c.z + p.z in w.min.z..w.max.z)
                drive?.let { assertTrue(it.distanceTo(c.x + p.x, c.z + p.z) > Plot.drivewayHalf(scene)) }
                lot.scenery.path?.let { assertTrue(it.distanceTo(c.x + p.x, c.z + p.z) > Scenery.PATH_WIDTH_M / 2) }
                lot.swing?.let { assertTrue(hypot(it.x - c.x - p.x, it.z - c.z - p.z) > it.y) }
            }
            assertFalse("the middle of the house", g.allows(Plant(PlantKind.ROSE, 0.0, 0.0)))
        }
        assertTrue("$allowed of $asked", allowed in asked / 20..asked * 3 / 4)
    }

    @Test fun whatIsDroppedWhereItMayNotStandGoesToTheNearestFreePlace() {
        for ((lot, scene) in lots()) {
            val g = lot.ground
            val rnd = Random(9)
            repeat(60) {
                val p = Plant(PlantKind.entries.random(rnd), rnd.nextDouble(-26.0, 26.0), rnd.nextDouble(-26.0, 26.0), turnDeg = rnd.nextDouble(0.0, 360.0), seed = 99)
                val at = g.nearest(p, lot.plants.plants)!!
                assertTrue(g.allows(at, lot.plants.plants))
                assertEquals(p.snapped(), at.copy(x = p.x, z = p.z).snapped())
                if (g.allows(p, lot.plants.plants)) { assertEquals(p, at); return@repeat }
                // Nothing clearly nearer was free.
                val d = hypot(at.x - p.x, at.z - p.z)
                for (i in 0..<48) for (k in 1..4) {
                    val r = d * 0.9 * k / 4 - 0.35
                    if (r > 0) assertFalse("${scene.key} $p", g.allows(p.copy(x = p.x + r * cos(i * PI / 24), z = p.z + r * sin(i * PI / 24)), lot.plants.plants) && r < d - 0.7)
                }
            }
        }
    }

    @Test fun aSmallerPlotShowsTheWholeGardenAndTheSavedOneIsNotTouched() {
        val scene = scenes.first()
        val wide = Garden.build(scene, Plot.preset(scene.bounds))!!
        val rnd = Random(2)
        var bed = PlantBed()
        while (bed.plants.size < 40) {
            val p = Plant(PlantKind.entries.random(rnd), rnd.nextDouble(-18.0, 18.0), rnd.nextDouble(-18.0, 18.0), seed = bed.freeSeed()).snapped()
            if (wide.ground.allows(p, bed.plants)) bed = bed.with(p)
        }
        assertEquals(bed, wide.ground.settle(bed))
        val saved = bed.encode()
        val line = FenceLine(scene)
        val small = (0..3).fold(Plot.preset(scene.bounds)) { p, e -> line.set(p, e, 3.2) }
        val lot = Garden.build(scene, small, saved = PlantBed.decode(saved))!!
        assertEquals("everyone found a place", bed.plants.map { it.seed }, lot.plants.plants.map { it.seed })
        for (p in lot.plants.plants) assertTrue(lot.ground.allows(p, lot.plants.plants))
        assertTrue(lot.plants != bed)
        // Back on the first plot every plant stands where the owner put it.
        assertEquals(bed, Garden.build(scene, wide.spec, saved = PlantBed.decode(saved))!!.plants)
    }

    @Test fun aRowNeedsRoomAtBothEnds() {
        val lot = Garden.build(scenes.first(), Plot.preset(scenes.first().bounds))!!
        val edge = lot.spec.east - FenceLine.RIM - 0.07 - PlantKind.HEDGE.foot - 0.05
        val along = (-12..12).map { it * 1.0 }.first { z -> lot.ground.allows(Plant(PlantKind.HEDGE, edge, z, turnDeg = 90.0)) }
        assertFalse("across the fence", lot.ground.allows(Plant(PlantKind.HEDGE, edge, along)))
    }

    @Test fun theLightsUnderTheTreesGoWithTheTrees() {
        val scene = scenes.first()
        val lot = Garden.build(scene, Plot.preset(scene.bounds))!!
        val before = lot.exterior
        assertTrue(before.garden.any { it.kind == FixtureKind.UPLIGHT })
        lot.plant(PlantBed())
        lot.relight(scene)
        assertTrue(lot.exterior.garden.none { it.kind == FixtureKind.UPLIGHT })
        assertEquals(before.garden.filter { it.kind == FixtureKind.BOLLARD }, lot.exterior.garden)
        assertEquals(before.facade, lot.exterior.facade)
    }
}
