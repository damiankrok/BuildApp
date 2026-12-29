package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.progress.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot

/** The lawn that stands, the robot that mows it, and the plot before anybody levelled it (1433). */
class LawnTest {
    private val scene = TestScenes.scene("marcowki-c-v35501")
    private val lots = PlotShape.entries.filter { it != PlotShape.CUSTOM }.map { Garden.build(scene, Plot.preset(scene.bounds, it))!! }

    @Test fun aMetreOfBladesIsSpreadEvenlyHoweverFewAreDrawn() {
        val m = Turf.metre
        assertEquals(Turf.METRE_BLADES * Turf.METRE_BLADE_INDICES, m.indexCount)
        val stride = Turf.stride(true)
        fun root(b: Int) = m.vertices.getFloat(b * 5 * stride + 24) to m.vertices.getFloat(b * 5 * stride + 28)
        for (n in listOf(28, 48, Turf.METRE_BLADES)) {
            val quarters = IntArray(4)
            for (b in 0 until n) { val (x, z) = root(b); assertTrue(x in 0f..1f && z in 0f..1f); quarters[(if (x > 0.5f) 1 else 0) + (if (z > 0.5f) 2 else 0)]++ }
            assertTrue("$n: ${quarters.toList()}", quarters.all { it in (n / 4 - 3)..(n / 4 + 3) })
        }
        // Fewer the farther off, and never at a step the eye could find.
        val shares = (0..90).map { Turf.share(it.toDouble()) }
        assertEquals(1.0, shares[5], 0.0)
        assertTrue(shares.zipWithNext().all { (a, b) -> b <= a && a - b < 0.04 })
    }

    @Test fun everySquareOfTheLawnHasSomeLawnAndNoneIsForgotten() {
        for (lot in lots) {
            val map = lot.land!!
            val fields = Turf.fields(map)
            assertTrue("${fields.size}", fields.size in 6..60)
            val s = lot.scenery
            for (k in -40..40) for (i in -40..40) {
                val x = s.centreX + i * 0.5; val z = s.centreZ + k * 0.5
                if (map.at(x, z, 2) > 0.9f && x > map.west && z > map.rear && x < map.west + 1 / map.du && z < map.rear + 1 / map.dv)
                    assertTrue("$x $z", fields.any { (fx, fz) -> x >= fx && x <= fx + Turf.FIELD && z >= fz && z <= fz + Turf.FIELD })
            }
        }
    }

    @Test fun theMowerKeepsToTheLawnAndComesHome() {
        for (lot in lots) {
            val s = lot.scenery; val map = lot.land!!
            val route = s.mower!!.route
            assertNotNull("a lawn this size has its mower", route)
            route!!
            assertTrue("${route.roundMs / 60_000.0} min", route.roundMs in 240_000..900_000)
            val home = route.at(0, s.groundY)
            assertEquals(home.x, route.at(route.roundMs - 1, s.groundY).x, 0.05)
            assertEquals(home.z, route.at(route.roundMs - 1, s.groundY).z, 0.05)
            assertTrue(hypot(home.x - route.dock.x, home.z - route.dock.z) < 0.3)
            // By the house, not out in the garden.
            val b = scene.bounds
            val far = hypot(maxOf(b.min.x - home.x, home.x - b.max.x, 0.0), maxOf(b.min.z - home.z, home.z - b.max.z, 0.0))
            assertTrue("$far from the house", far < 4.0)
            var before = home
            val trees = lot.plants.plants.filter { it.kind.tree }
            for (t in 0 until route.roundMs step 200) {
                val at = route.at(t, s.groundY)
                assertTrue("$t: ${map.at(at.x, at.z, 2)}", map.at(at.x, at.z, 2) > 0.6f)
                for (p in trees) assertTrue(hypot(s.centreX + p.x - at.x, s.centreZ + p.z - at.z) > 0.35)
                assertTrue("no jump at $t", hypot(at.x - before.x, at.z - before.z) < 0.16)
                val turned = abs((at.yawDeg - before.yawDeg + 540) % 360 - 180)
                assertTrue("no spin at $t: $turned", turned < 24)
                before = at
            }
        }
    }

    @Test fun whatItMowedGrowsBack() {
        val route = lots[0].scenery.mower!!.route!!
        val cut = ByteBuffer.allocateDirect(MowerRoute.CUT * MowerRoute.CUT)
        fun low(ms: Long): Int { route.cut(ms, cut); return (0 until cut.capacity()).count { (cut.get(it).toInt() and 255) < 128 } }
        val late = low(route.roundMs - 30_000)
        assertTrue("$late", late > 150)
        val at = 100_000L
        val p = route.at(at, 0.0); val map = lots[0].land!!
        route.cut(at, cut)
        val i = ((p.x - map.west) * map.du * MowerRoute.CUT).toInt(); val k = ((p.z - map.rear) * map.dv * MowerRoute.CUT).toInt()
        assertTrue("fresh under its blades", (cut.get(k * MowerRoute.CUT + i).toInt() and 255) < 40)
        assertTrue("grass it never reaches is grown", (0 until cut.capacity()).any { cut.get(it) == (-1).toByte() })
    }

    @Test fun thePlotLiesRoughUntilItIsLevelledAndThenIsDug() {
        for (lot in lots) {
            val rough = lot.site.rough!!
            assertTrue("${rough.indexCount / 3}", rough.indexCount / 3 in 2_000..24_000)
            val lowest = lot.site.groundY + (0 until rough.vertexCount).minOf { v -> lot.scenery.terrain.at(rough.positions[v * 3].toDouble(), rough.positions[v * 3 + 2].toDouble()) }
            assertTrue(rough.bounds.min.y >= lowest - 0.06)
            assertTrue("heaps, not hills", rough.bounds.max.y - lot.site.groundY in 0.3..2.6)
        }
        val bought = BuildState.of(BuildEvidence.of(ConstructionStageKey.PLOT_PURCHASE, 1.0, true))!!
        assertFalse(bought.levelled)
        val even = BuildState.of(BuildEvidence.of(ConstructionStageKey.SITE_PREPARATION, 1.0, true))!!
        assertTrue(even.levelled)
        assertTrue(BuildState.of(BuildEvidence(BuildPhase.EXCAVATION))!!.levelled)
        val motion = SiteMotion()
        motion.settle(bought)
        assertEquals(1f, motion.frame.rough, 0f)
        // Levelled first; nothing is dug in a heap.
        val dug = BuildState.of(BuildEvidence(BuildPhase.FOOTINGS))!!
        var ms = 0
        while (motion.frame.at < 2f && ms < 5_000) { val f = motion.step(dug, 16, false, false); if (f.rough > 0f) assertEquals(0f, f.at, 0f); ms += 16 }
        assertEquals(SiteFrame(2f, 0f, 0f), motion.frame)
    }

    @Test fun theRobotComesWhenItIsBought() {
        fun kinds(state: BuildState?) = SiteScenery.kinds(SiteFrame(SiteFrame.BACK, if (state == null || state.lawn) 1f else 0f), state)
        assertNull("the design has everything", kinds(null))
        val built = BuildEvidence(BuildPhase.JOINERY, lawn = true)
        assertFalse(SceneryKind.MOWER in kinds(BuildState.of(built))!!)
        val bought = kinds(BuildState.of(built + BuildEvidence(lawn = true, mower = true)))!!
        assertTrue(SceneryKind.MOWER in bought && SceneryKind.DOCK in bought)
    }
}
