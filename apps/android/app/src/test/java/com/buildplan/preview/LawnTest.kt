package com.buildplan.preview

import com.buildplan.preview.math.Vec3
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
            // The material finds a blade's square again by rounding: it has to be a whole number of metres (1435).
            for ((x, z) in fields) { assertEquals(kotlin.math.floor(x), x, 0.0); assertEquals(kotlin.math.floor(z), z, 0.0) }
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
            assertTrue("${route.roundMs / 60_000.0} min", route.roundMs in 240_000..7_200_000)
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
                assertTrue("$t: ${map.at(at.x, at.z, 2)}", map.at(at.x, at.z, 2) > 0.6f || onWay(lot, at.x, at.z))
                for (p in trees) assertTrue(hypot(s.centreX + p.x - at.x, s.centreZ + p.z - at.z) > 0.35)
                assertTrue("no jump at $t", hypot(at.x - before.x, at.z - before.z) < 0.16)
                val turned = abs((at.yawDeg - before.yawDeg + 540) % 360 - 180)
                assertTrue("no spin at $t: $turned", turned < 24)
                before = at
                // OWNER (1434): "nierówny teren też ma obsługiwać robota": its nose and its sides go with the ground.
                val lean = at.leaning(s.terrain); val m = Scenery.matrix(lean)
                val up = Vec3(m[4].toDouble(), m[5].toDouble(), m[6].toDouble())
                if (t % 5_000 == 0L) assertTrue("$t: $up for ${s.terrain.normal(at.x, at.z)}", (up dot s.terrain.normal(at.x, at.z)) > 0.9995)
            }
        }
    }

    /** On the drive or the path, which it crosses from one part of the lawn to the other. */
    private fun onWay(lot: Garden, x: Double, z: Double) = (Plot.driveway(scene, lot.spec)?.distanceTo(x, z) ?: 99.0) < Plot.drivewayHalf(scene) + 0.4 || (lot.scenery.path?.distanceTo(x, z) ?: 99.0) < 1.0

    /** OWNER (1434): "jego inteligencja jeśli chodzi o trasę na różnych działkach". */
    @Test fun theWholeLawnIsMownInEvenStripsOnEveryPlot() {
        val line = FenceLine(scene)
        val shapes = listOf(line.preset(), Plots.edits(scene, 3).last(), Plots.edits(scene, 11).last(), line.preset(PlotShape.ROUND))
        for ((n, plot) in shapes.withIndex()) {
            val lot = Garden.build(scene, plot)!!
            val route = lot.scenery.mower!!.route ?: continue
            val map = lot.land!!
            val cut = ByteBuffer.allocateDirect(MowerRoute.CUT * MowerRoute.CUT)
            // Whatever has been mown at any time of the round.
            val seen = BooleanArray(cut.capacity())
            for (ms in 0..route.roundMs step 60_000) { route.cut(ms, cut); for (c in seen.indices) if (cut.get(c) != (-1).toByte()) seen[c] = true }
            var lawn = 0; var mown = 0
            for (k in 0 until 200) for (i in 0 until 200) {
                val x = map.west + (i + 0.5) / map.du / 200; val z = map.rear + (k + 0.5) / map.dv / 200
                if (map.at(x, z, 2) < 0.9f || !plot.inside(x - lot.scenery.centreX, z - lot.scenery.centreZ, 1.2) || lot.plants.plants.any { hypot(lot.scenery.centreX + it.x - x, lot.scenery.centreZ + it.z - z) < 1.3 }) continue
                lawn++
                if (seen[((z - map.rear) * map.dv * MowerRoute.CUT).toInt() * MowerRoute.CUT + ((x - map.west) * map.du * MowerRoute.CUT).toInt()]) mown++
            }
            println("PLOT $n: ${100 * mown / lawn}% of $lawn in ${route.roundMs / 60_000} min")
            assertTrue("plot $n: ${100.0 * mown / lawn}% in ${route.roundMs / 60_000} min", mown > 0.80 * lawn)
        }
    }

    /** OWNER (1443): a strip a frame, and the picture is the one worked out at once. */
    @Test fun thePictureOfTheCutComesInStripsAndIsTheSame() {
        val route = lots[0].scenery.mower!!.route!!
        val n = MowerRoute.CUT * MowerRoute.CUT
        val whole = ByteBuffer.allocateDirect(n); val strips = ByteBuffer.allocateDirect(n)
        route.cut(300_000L, whole)
        for (k in 0 until 8) route.cut(300_000L, strips, k * n / 8, (k + 1) * n / 8)
        assertTrue((0 until n).all { whole.get(it) == strips.get(it) })
    }

    @Test fun whatItMowedGrowsBack() {
        val route = lots[0].scenery.mower!!.route!!
        val cut = ByteBuffer.allocateDirect(MowerRoute.CUT * MowerRoute.CUT)
        fun low(ms: Long): Int { route.cut(ms, cut); return (0 until cut.capacity()).count { (cut.get(it).toInt() and 255) < 128 } }
        val late = low(route.roundMs - 30_000)
        assertTrue("$late", late > 150)
        // Some metres behind it is still short, and long before the round is over it has grown back.
        val then = 200_000L; val behind = route.at(then - 9_000, 0.0); val long = route.at(then - 170_000, 0.0)
        fun high(q: SceneryPlacement) = lots[0].land!!.let { m -> cut.get(((q.z - m.rear) * m.dv * MowerRoute.CUT).toInt() * MowerRoute.CUT + ((q.x - m.west) * m.du * MowerRoute.CUT).toInt()).toInt() and 255 }
        route.cut(then, cut)
        assertTrue("${high(behind)}", high(behind) < 40)
        assertTrue("${high(long)}", high(long) > 200)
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
        // OWNER (1434): it stays as it is until the garden is made.
        assertFalse(even.levelled)
        assertFalse(BuildState.of(BuildEvidence(BuildPhase.JOINERY))!!.levelled)
        assertTrue(BuildState.of(BuildEvidence(BuildPhase.JOINERY, lawn = true))!!.levelled)
        val motion = SiteMotion()
        motion.settle(bought)
        assertEquals(1f, motion.frame.rough, 0f)
        val dug = BuildState.of(BuildEvidence(BuildPhase.FOOTINGS))!!
        var ms = 0
        while (motion.frame.at < 2f && ms < 5_000) { motion.step(dug, 16, false, false); ms += 16 }
        assertEquals("it is dug as it lies", SiteFrame(2f, 0f, 1f), motion.frame)
        val whole = BuildState.of(BuildEvidence(BuildPhase.JOINERY, lawn = true))!!
        ms = 0
        while (motion.frame.lawn < 1f && ms < 9_000) { val f = motion.step(whole, 16, false, false); if (f.lawn > 0f) assertTrue("grass on heaps", f.rough < 0.4f); ms += 16 }
        assertEquals(SiteFrame(SiteFrame.BACK, 1f, 0f), motion.frame)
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
