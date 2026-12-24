package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** OWNER (1422): a touch clears the drive, the path or a terrace of snow; it ends in a heap, or over the rim of the island. */
class SnowSweepTest {
    private val house = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val garden = Garden.build(house, Plot.preset(house.bounds))!!
    private val sweep = SnowSweep.of(house, garden)
    private fun byte(c: Int, face: Int) = sweep.pixels[4 * c + face].toInt() and 255
    private fun texel(x: Double, z: Double) = (((z - sweep.rear) * sweep.dv * SnowSweep.SIZE).toInt()) * SnowSweep.SIZE + ((x - sweep.west) * sweep.du * SnowSweep.SIZE).toInt()

    @Test fun thePathTheDriveAndTheTerracesAreEachAPlace() {
        val ids = sweep.regions.map { it.id }
        assertTrue("$ids", SnowSweep.DRIVE in ids && SnowSweep.PATH in ids && ids.any { house.objectById(it)?.kind == "terrace" })
        assertTrue(ids.size <= SnowSweep.MOST)
        val path = garden.scenery.path!!
        assertEquals(SnowSweep.PATH, path.at(path.length / 2).let { sweep.regionAt(it.x, it.z) }?.id)
        val drive = Plot.driveway(house, garden.spec)!!
        assertEquals(SnowSweep.DRIVE, drive.at(drive.length / 2).let { sweep.regionAt(it.x, it.z) }?.id)
        assertNull("the lawn stays white", sweep.regionAt(garden.scenery.centreX - garden.spec.west + 1.0, garden.scenery.centreZ - garden.spec.rear + 1.0))
    }

    @Test fun theFrontGoesFromTheHouseOutAndOverATerraceWithItsBoards() {
        val drive = Plot.driveway(house, garden.spec)!!
        val shares = (1..9).map { k -> drive.at(drive.length * k / 10).let { byte(texel(it.x, it.z), 0) } }
        assertEquals(shares.sorted(), shares)
        val deck = sweep.regions.first { house.objectById(it.id)?.kind == "terrace" }
        val wave = DeckRipple(house.objectById(deck.id)!!)
        assertEquals("one clock for the boards and the snow", wave.durationMs, deck.durationMs)
        for (k in 0..10) {
            val b = house.objectById(deck.id)!!.bounds
            val x = b.min.x + b.size.x * k / 10; val z = b.center.z
            val at = wave.crossing(x, z)
            wave.still(1_000_000); wave.tap(0)
            val front = wave.front(0, (at * wave.durationMs).toLong())
            assertEquals("the crest is there then", 0.0, RoofRipple.crest(wave.alongX, x, z, front.toDouble()), 0.12)
        }
    }

    @Test fun whatIsThrownComesDownOnTheHeapOrOverTheRim() {
        for (r in sweep.regions) {
            val (lumps, powder) = r.lumps()
            assertTrue(r.id, lumps.cloud.count >= 90 && powder.cloud.count >= 16)
            assertArrayEquals("the same every time", lumps.cloud.pieces, r.lumps()[0].cloud.pieces, 0f)
            val rim = r.rim
            var there = 0; var over = 0
            for (i in 0 until lumps.cloud.count) {
                val born = lumps.cloud.field(i, RoofBurst.BORN)
                assertTrue(r.id, born > -0.5 && born < r.durationMs / 1000f * 1.2)
                val end = lumps.cloud.at(i, born + lumps.cloud.field(i, RoofBurst.END))
                if (end.y < sweep.groundY - 8) over++
                else if (abs(end.y - sweep.groundY) < 0.6 && texel(end.x, end.z).let { it in 0 until SnowSweep.SIZE * SnowSweep.SIZE && byte(it, 2) > 0 }) there++
            }
            if (rim != null) assertTrue("${r.id}: $over of ${lumps.cloud.count}", over > lumps.cloud.count * 0.4)
            else if (r.id == SnowSweep.PATH || r.lumps().isNotEmpty() && there > 0) assertTrue("${r.id}: $there of ${lumps.cloud.count}", there > lumps.cloud.count * 0.8 && over == 0)
        }
    }

    @Test fun aHeapStandsBesideTheTerraceAndNotOnThePavingNorInAWall() {
        val decks = sweep.regions.filter { house.objectById(it.id)?.kind == "terrace" }
        assertTrue(decks.any { r -> (0 until SnowSweep.SIZE * SnowSweep.SIZE).count { byte(it, 1) == r.number && byte(it, 2) > 120 } > 20 })
        val drive = Plot.driveway(house, garden.spec)!!
        for (k in 0..20) drive.at(drive.length * k / 20).let { assertEquals(0, byte(texel(it.x, it.z), 2)) }
    }

    @Test fun itStaysClearUntilItSnowsAgain() {
        val c = SnowSweep.Clearing()
        val r = sweep.regions.first { it.id == SnowSweep.PATH }
        val p = garden.scenery.path!!.let { it.at(it.length * 0.5) }
        assertTrue(c.start(r, 1_000, 0.2f, false))
        assertFalse("a second touch finds nothing", c.start(r, 1_100, 0.2f, false))
        c.step(1_000 + r.durationMs / 5, 0.2f, 0f)
        assertEquals("the front is not there yet", 0f, sweep.taken(p.x, p.z, c.clocks), 0f)
        var now = 1_000 + r.durationMs
        c.step(now, 0.2f, 0f)
        assertEquals(1f, sweep.taken(p.x, p.z, c.clocks), 0f)
        now += 5_000
        assertTrue(c.step(now, 0.2f, 0f))
        assertFalse("at rest nothing is written", c.step(now + 50, 0.2f, 0f))
        repeat(20 * 60) { now += 50; c.step(now, 0.2f, 1f) }
        val half = sweep.taken(p.x, p.z, c.clocks)
        assertTrue("$half", half in 0.3f..0.5f)
        repeat(20 * 60) { now += 50; c.step(now, 0.2f, 1f) }
        assertFalse("snowed in again", c.any)
        c.start(r, now, 0.2f, true)
        now += 50; c.step(now, 0.2f, 0f)
        assertEquals("without animations it is clear at once", 1f, sweep.taken(p.x, p.z, c.clocks), 0f)
        c.step(now + 50, 0f, 0f)
        assertFalse("melted", c.any)
    }

    @Test fun deeperSnowThrowsMore() {
        fun dose(cm: Float) = RoofBurst.dose(HouseWeather(cover = cm), 0f, true)!!
        val all = listOf(2f, 5f, 12f, 25f, 45f).map(::dose)
        for ((a, b) in all.zipWithNext()) assertTrue("$a $b", b.solid > a.solid && b.size > a.size && b.soft > a.soft)
        assertTrue(all.last().solid > 4 * all.first().solid)
        assertTrue(SnowSweep.heap(0.4f) > 2 * SnowSweep.heap(0.06f))
    }

    @Test fun everyRainFindsOtherHollows() {
        val a = PuddleMap(house, garden.spec, garden.scenery, 5)
        val b = PuddleMap(house, garden.spec, garden.scenery, 6)
        fun wet(m: PuddleMap) = (0 until PuddleMap.SIZE * PuddleMap.SIZE).filter { m.pixels[4 * it].toInt() and 255 >= 128 }.toSet()
        val x = wet(a); val y = wet(b)
        assertTrue("as much water", abs(x.size - y.size) < x.size * 0.2)
        assertTrue("${x.intersect(y).size} of ${x.size}", x.intersect(y).size < x.size * 0.45)
    }
}
