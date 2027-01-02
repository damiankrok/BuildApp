package com.buildplan.preview

import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.presentation.*
import com.buildplan.preview.progress.*
import org.junit.Assert.*
import org.junit.Test

class SiteMotionTest {
    private fun state(p: BuildPhase, lawn: Boolean = false) = BuildState.of(BuildEvidence(p, lawn = lawn))
    private fun SiteMotion.run(s: BuildState?, entering: Boolean = false, instant: Boolean = false): List<SiteFrame> =
        generateSequence { step(s, 16, instant, entering) }.take(400).toList()

    @Test fun aHouseAtRestAsksForNothing() {
        val m = SiteMotion()
        val first = m.step(null, 16, false, false)
        assertTrue(first.garden); assertFalse(first.open)
        repeat(50) { assertSame(first, m.step(null, 16, false, false)) }
        m.settle(state(BuildPhase.FOOTINGS))
        val pit = m.step(state(BuildPhase.FOOTINGS), 16, false, false)
        assertEquals(SiteFrame(2f, 0f, 1f), pit)
        repeat(50) { assertSame(pit, m.step(state(BuildPhase.FOOTINGS), 16, false, false)) }
    }

    @Test fun theBuildDigsPoursAndFillsBackInOrderAndTheHouseWaits() {
        val m = SiteMotion()
        m.restart()
        val run = m.run(null, entering = true)
        assertEquals(run.map { it.at }.sorted(), run.map { it.at })
        for (t in 1..3) assertTrue(run.any { it.at.toInt() == t })
        for (f in run) {
            if (f.shutters > 0 && f.at < 2) assertEquals(1f, f.dug, 0f)
            // one pour, between boards that stand and over steel that lies; nothing is boarded again after it (OWNER, 1433)
            if (f.strips > 0 && f.at < 2) { assertEquals(1f, f.shutters, 0f); assertEquals(1f, f.cages, 0f) }
            if (f.at > 2) assertEquals(1f, f.strips, 0f)
            if (f.insulation > 0) assertTrue(f.boarded < 0.31f)
            // OWNER (1443): the slab is poured when the trenches are filled back, level with the ground round them
            if (f.slab > 0) assertTrue("${f.at}", f.dug < 0.03f && f.trodden == 1f)
        }
        assertTrue(run.filter { it.at >= 2 }.all { it.shutters == 1f })
        val boards = run.map { it.boarded }
        assertEquals(boards.sortedDescending(), boards)
        // the plot is levelled with its garden, when the house stands (OWNER, 1434), and only then the grass grows
        assertTrue(run.all { it.rough == 1f })
        assertEquals(SiteFrame(4f, 0f, 1f), run.last())
        val garden = m.run(null)
        assertTrue(garden.all { it.lawn == 0f || it.rough < 0.4f })
        assertEquals(SiteFrame(4f, 1f), garden.last())
        val ready = run.indexOfFirst { it.at >= SiteMotion.FILLED } * 16L
        assertTrue("$ready ms", ready <= SiteMotion.LEAD_MS && ready > SiteMotion.LEAD_MS - 200)
        val waits = SiteMotion().also { it.restart(); it.step(null, 16, false, true) }
        assertTrue(waits.holdsHouse)
    }

    @Test fun aNewBillPlaysOneShortStepAndReducedMotionCuts() {
        val m = SiteMotion()
        m.settle(null)
        val dug = m.run(state(BuildPhase.EXCAVATION))
        assertTrue(dug.first().at in 0f..0.1f)
        assertEquals(1f, dug.last().at, 0f)
        assertEquals(0f, dug.first().lawn, 0f)
        assertEquals(SiteFrame(3f, 0f, 1f), m.step(state(BuildPhase.FOUNDATION_WALLS), 16, true, false))
        assertEquals(1f, m.step(state(BuildPhase.EXCAVATION), 16, false, false).at, 0f)
        assertEquals(SiteFrame(4f, 1f), m.step(null, 16, true, false))
    }

    @Test fun onlyTreesStandOnABuildingSite() {
        assertNull(SiteScenery.kinds(SiteFrame(4f, 1f), null))
        assertEquals(setOf(SceneryKind.TREE, SceneryKind.CLIFF), SiteScenery.kinds(SiteFrame(1f, 0f), state(BuildPhase.EXCAVATION)))
        val garden = SiteScenery.kinds(SiteFrame(4f, 1f), state(BuildPhase.WALLS, lawn = true))!!
        assertTrue(SceneryKind.BASE in garden && SceneryKind.DOG in garden && SceneryKind.RESIDENT !in garden)
        assertFalse(SceneryKind.BASE in SiteScenery.kinds(SiteFrame(1f, 1f), state(BuildPhase.EXCAVATION, lawn = true))!!)
    }

    /** OWNER (1433): the facade was on and yet bare blocks showed above the garage's roof, inside its parapet. */
    @Test fun aWallIsOutOfDoorsAboveTheRoofBesideIt() {
        val scene = TestScenes.scene("dom-w-mystkowie")
        val map = FinishMap.of(scene)!!
        val ground = scene.levels.minByOrNull { it.index }!!.id
        val low = scene.objects.filter { it.kind == "roof" && it.levelId == ground }.minByOrNull { it.bounds.max.y }!!.bounds
        val x = (low.min.x + low.max.x) / 2; val z = (low.min.z + low.max.z) / 2
        val lid = map.lidAt(ground, x, z)!!
        assertTrue("$lid in ${low.min.y}..${low.max.y}", lid > low.min.y + 0.2 && lid < low.max.y + 0.02)
        // the roof's own surface, not the top of the beam before it
        assertTrue("$lid", lid < scene.objects.single { it.id.endsWith(":beam") }.bounds.max.y - 0.1)
        assertNull(map.lidAt(ground, scene.bounds.min.x + 3.0, z))
        assertNull(map.lidAt(ground, scene.bounds.max.x + 0.5, scene.bounds.max.z + 0.5))
    }

    /** Each room's walls look into that room, the outer faces look outdoors, whatever is on the other side. */
    @Test fun theFinishMapKnowsWhichRoomAWallLooksInto() {
        for (key in listOf("marcowki-c-v35501", "demo", "jarzab-v35421")) {
            val scene = TestScenes.scene(key)
            val map = FinishMap.of(scene)!!
            var checked = 0
            for (plan in FloorPlans.of(scene)) for (r in plan.regions) for (e in r.edges) {
                if (e.length < 0.6) continue
                val mx = (e.a.x + e.b.x) / 2; val mz = (e.a.z + e.b.z) / 2
                val nx = -(e.b.z - e.a.z) / e.length; val nz = (e.b.x - e.a.x) / e.length
                val s = if (r.contains(com.buildplan.preview.costs.PlanPoint(mx + nx * 0.13, mz + nz * 0.13))) 1 else -1
                if (!r.contains(com.buildplan.preview.costs.PlanPoint(mx + s * nx * 0.13, mz + s * nz * 0.13))) continue
                assertEquals("$key ${r.id}", false to r.id, map.roomAt(plan.levelId, mx + s * nx * 0.13, mz + s * nz * 0.13)); checked++
            }
            assertTrue("$key $checked", checked > 8)
            var outside = 0; var faces = 0
            val ground = FloorPlans.of(scene).first()
            for (f in WallFrame.all(scene).values.filter { it.exterior && it.length > 1.5 && scene.objectById(it.id)!!.levelId == ground.levelId && it.thickness < 0.6 }) for (side in listOf(-1, 1)) {
                val d = side * (f.thickness / 2 + 0.13)
                faces++
                if (map.roomAt(ground.levelId, f.originX + f.dirX * f.length / 2 - f.dirZ * d, f.originZ + f.dirZ * f.length / 2 + f.dirX * d).first) outside++
            }
            // A face no room lies in front of is a facade, also in the recess behind a frame that stands before the wall.
            // Not asked of walls between two parts of a house and of the shallow pockets inside a wall, which stay closed on this map.
            val rooms = FloorPlans.of(scene).first().regions
            for (f in WallFrame.all(scene).values.filter { it.exterior && "party" !in it.id && "pocket" !in it.id && it.length > 1.5 && scene.objectById(it.id)!!.levelId == ground.levelId && it.thickness < 0.6 }) {
                fun at(side: Int, off: Double): Pair<Double, Double> {
                    val d = side * (f.thickness / 2 + off)
                    return f.originX + f.dirX * f.length / 2 - f.dirZ * d to f.originZ + f.dirZ * f.length / 2 + f.dirX * d
                }
                val free = listOf(-1, 1).filter { side -> listOf(0.13, 0.6, 1.2).none { off ->
                    val (x, z) = at(side, off)
                    rooms.any { it.contains(com.buildplan.preview.costs.PlanPoint(x, z)) }
                } }.map { at(it, 0.13) }
                if (free.size == 1) assertTrue("$key ${f.id}", map.roomAt(ground.levelId, free[0].first, free[0].second).first)
            }
            assertTrue("$key $outside of $faces", outside in faces / 4..faces * 7 / 10)
            val codes = map.codes(BuildState.of(BuildEvidence(BuildPhase.JOINERY, listOf(FinishClaim(FinishScope.House, RoomFinish.BOARDS))))!!)
            assertEquals(setOf<Byte>(0, 3), codes.toSet())
            val texels = map.texels(null)
            assertEquals(codes.size * 2, texels.size)
            assertArrayEquals(map.codes(null), ByteArray(codes.size) { texels[it * 2] })
        }
    }
}
