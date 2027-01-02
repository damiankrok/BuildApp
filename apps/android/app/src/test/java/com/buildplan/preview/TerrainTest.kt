package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.ui.PlotHandle
import com.buildplan.preview.ui.PlotHandle.Kind
import com.buildplan.preview.ui.PlotSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** OWNER (1423): the ground of a plot that is not a table top, and the heights the owner gives it. */
class TerrainTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val line = FenceLine(scene)
    private val plain = line.preset()
    private val cx = scene.site.center.x
    private val cz = scene.site.center.z

    /** The front is two metres down, the land goes on five metres past the fence and down again, with a hump of its own at the back. */
    private fun shaped(): Plot {
        val p = plain.copy(relief = Relief(beyond = 5.0))
        var r = p.relief.set(p.knots[1], -1.4, false).set(p.knots[2], -1.4, false).set(p.outer(1), -2.6, true)
        r = r.set(Vec3(0.0, 0.0, -p.rear + 2.4), 0.8, true)
        return p.copy(relief = r)
    }

    @Test fun aPlotIsNeverQuiteLevelButTheHouseStandsOnLevelGround() {
        val t = Terrain.of(scene, plain)
        var low = 0.0; var high = 0.0
        for (i in 0..60) for (k in 0..60) {
            val h = t.at(cx - plain.west + plain.width * i / 60, cz - plain.rear + plain.depth * k / 60)
            low = minOf(low, h); high = maxOf(high, h)
        }
        assertTrue("$low..$high", high - low in 0.2..0.75)
        for (o in scene.objects) if (o.hasGeometry && o.levelId == scene.groundLevelId) for (c in o.bounds.corners()) assertEquals(0.0, t.at(c.x, c.z), 1e-6)
        // It swells; it does not trip anybody.
        val steepest = (0..60).maxOf { i -> (0..60).maxOf { k -> t.steep(cx - plain.west + plain.width * i / 60, cz - plain.rear + plain.depth * k / 60) } }
        assertTrue("$steepest", steepest < 0.25)
        // OWNER (1434): "różny teren to coś osobnego do wyłączenia".
        val table = Terrain.of(scene, plain.copy(relief = plain.relief.copy(uneven = false)))
        assertTrue(table.level)
        for (i in 0..60) for (k in 0..60) assertEquals(0.0, table.at(cx - plain.west + plain.width * i / 60, cz - plain.rear + plain.depth * k / 60), 0.0)
        // The same plot lies the same way every time.
        assertEquals(t.at(cx + 7.1, cz + 6.3), Terrain.of(scene, plain).at(cx + 7.1, cz + 6.3), 0.0)
    }

    @Test fun theGroundIsAsHighAsItWasSetAndNowhereAWall() {
        val p = shaped()
        val form = Terrain.Form(Terrain.bed(scene), p, FenceWays.of(scene, p))
        for (q in p.relief.points) assertEquals("$q", q.y, form.at(q.x, q.z), 0.06)
        // Untouched corners stay where they were, and what lies beyond an untouched edge goes with its fence.
        assertEquals(0.0, form.at(p.knots[0].x, p.knots[0].z), 0.03)
        assertEquals(form.at(p.knots[2].x, p.knots[2].z), form.at(p.outer(2).x, p.outer(2).z), 0.08)
        val t = Terrain.of(scene, p)
        assertFalse(t.level)
        for (o in scene.objects) if (o.hasGeometry && o.levelId == scene.groundLevelId) for (c in o.bounds.corners()) assertEquals(0.0, t.at(c.x, c.z), 1e-6)
        var steepest = 0.0
        for (i in 0..120) for (k in 0..120) steepest = maxOf(steepest, t.steep(cx - p.land.west + p.land.width * i / 120, cz - p.land.rear + p.land.depth * k / 120))
        assertTrue("$steepest", steepest in 0.2..1.5)
    }

    @Test fun whatStandsOnTheGroundStandsOnItAsItLies() {
        val p = shaped()
        val g = Garden.build(scene, p)!!
        val t = g.scenery.terrain
        val y = g.scenery.groundY
        for (q in g.posts) assertEquals(y + t.at(q.x, q.z), q.y, 1e-6)
        assertTrue(g.posts.any { it.y < y - 1.0 })
        // The lawn, vertex for vertex, and under it the island.
        val lawn = g.scenery.items.first { it.kind == SceneryKind.BASE }.meshes.first { it.tone == SceneryTone.GRASS }
        val faces = Brow.of(p).net.faces.size
        for (v in 0 until faces * 3) {
            val x = lawn.positions[v * 3] + cx; val z = lawn.positions[v * 3 + 2] + cz
            assertEquals(t.at(x, z), lawn.positions[v * 3 + 1].toDouble(), 1e-3)
            assertTrue(lawn.normals[v * 3 + 1] > 0.5f)
        }
        val island = FloatingIsland.build(p.land, IslandSky.span(p.land, scene.bounds.radius))
        val bent = island.bent(t, cx, cz)
        assertEquals(island.rock.vertexCount, bent.rock.vertexCount)
        val land = p.land
        for (v in 0 until bent.rock.vertexCount) {
            val x = bent.rock.positions[v * 3].toDouble(); val h = bent.rock.positions[v * 3 + 1].toDouble(); val z = bent.rock.positions[v * 3 + 2].toDouble()
            if (land.inside(x, z, 0.6)) assertTrue("$x $h $z", h < t.at(x + cx, z + cz) - 0.08)
        }
        // The building site and what lies on it, the uncut grass and the plants have the same ground under them.
        val earth = g.site.ground.positions
        for (v in 0 until Brow.of(p).net.points.size) assertEquals(y + t.at(earth[v * 3].toDouble(), earth[v * 3 + 2].toDouble()), earth[v * 3 + 1].toDouble(), 1e-3)
        assertTrue("${g.fringe!!.low[1] - y}", g.fringe!!.low[1] < y - 1.2)
        assertTrue(g.land!!.pixels.isNotEmpty())
        // Outside the fence there is room for plants, on the fence there is none.
        assertTrue(g.ground.open(0.0, p.front + 2.0, 0.3) || g.ground.open(3.0, p.front + 2.0, 0.3) || g.ground.open(-5.0, p.front + 2.0, 0.3))
        assertFalse(g.ground.open(-p.west + FenceLine.RIM, 0.0, 0.2))
    }

    @Test fun snowAndWaterFindTheGroundWhereItIs() {
        val p = shaped()
        val g = Garden.build(scene, p)!!
        val standing = scene.objects.filter { it.hasGeometry }.map { it.id }.toSet()
        val snow = SnowCover.of(scene, standing, emptyList(), g)
        assertTrue(snow.triangleCount in 1..160_000)
        val puddles = PuddleMap(scene, p, g.scenery, 3)
        val t = g.scenery.terrain
        // Water stands on level places, not on a bank.
        var banks = 0; var wet = 0
        for (i in 0..100) for (k in 0..100) {
            val x = cx - p.west + p.width * i / 100; val z = cz - p.rear + p.depth * k / 100
            if (t.steep(x, z) < 0.25) continue
            banks++
            if (puddles.at(x, z) > 0.5f) wet++
        }
        assertTrue("$banks", banks > 100)
        assertTrue("$wet of $banks", wet < banks / 50 + 1)
    }

    @Test fun heightsAreSavedAndGoWithTheFence() {
        val p = shaped()
        assertEquals(p, line.decode(p.encode()))
        assertEquals(plain, line.decode(plain.encode()))
        assertFalse(plain.encode().startsWith("NAR3"))
        for (bad in listOf("x", "1;2,3", "1;a,b,c", "")) line.decode(p.encode().substringBeforeLast("|") + "|" + bad)
        val s = PlotSession(line, p, snap = false)
        val at = p.corner(1)
        s.take(PlotHandle(Kind.CORNER, 1), at)
        s.pull(at + Vec3(1.5, 0.0, 1.0), 0.3)
        s.drop()
        val q = s.settled
        assertTrue((q.corner(1) - at).length > 1.0)
        assertEquals(-1.4, q.relief.find(q.corner(1))!!.y, 1e-6)
        assertEquals(-2.6, q.relief.find(q.outer(1))!!.y, 1e-6)
        assertEquals(p.relief.points.size, q.relief.points.size)
        // A corner put on another side leaves the heights of the rest.
        assertTrue(s.addCorner(3))
        assertEquals(-1.4, s.settled.relief.find(s.settled.corner(1))!!.y, 1e-6)
        s.undo(); s.undo()
        assertEquals(p, s.settled)
    }

    @Test fun aSideIsPulledDownAPlaceUpAndEverythingBack() {
        val s = PlotSession(line, plain)
        s.shapeLand(true)
        val side = PlotHandle(Kind.BANK, 1)
        assertTrue(side in s.handles())
        s.take(side, Vec3.ZERO)
        s.lift(-0.63)
        assertEquals(-0.6, s.height(side)!!, 1e-6)
        s.lift(-1.21)
        s.drop()
        assertEquals(-1.2, s.settled.relief.find(s.settled.corner(1))!!.y, 1e-6)
        assertEquals(-1.2, s.settled.relief.find(s.settled.corner(2))!!.y, 1e-6)
        // Nothing goes down further than a bank can stand.
        s.take(side, Vec3.ZERO); s.lift(-60.0); s.drop()
        assertTrue(s.height(side)!! >= -Relief.HIGHEST)
        for (i in 1..2) assertTrue(abs(s.settled.relief.find(s.settled.corner(i))!!.y) <= line.bed.most(s.settled.corner(i)) + 1e-6)
        s.undo()
        // By the house nothing rises; out on the lawn a place of its own does.
        assertFalse(s.addHump(Vec3.ZERO))
        assertTrue(s.addHump(Vec3(plain.east - 2.2, 0.0, -plain.rear + 2.2)))
        assertEquals(Kind.HUMP, s.chosen.kind)
        s.raise(s.chosen, 0.5)
        val hump = s.chosen
        assertEquals(0.5, s.height(hump)!!, 0.06)
        s.widen(4.0)
        assertTrue(PlotHandle(Kind.FAR, 0) in s.handles())
        assertEquals(plain.width + 8, s.settled.land.width, 1e-6)
        assertEquals(plain.width, s.settled.width, 1e-6)
        s.take(PlotHandle(Kind.FAR, 1), Vec3.ZERO); s.lift(-1.0); s.drop()
        s.widen(6.0)
        assertEquals(-2.2, s.settled.relief.find(s.settled.outer(1))!!.y, 1e-6)
        s.widen(0.0)
        assertTrue(s.settled.relief.points.all { q -> s.settled.inside(q.x, q.z, 0.0) })
        s.flatten(hump)
        s.flattenAll()
        assertEquals(plain, s.settled)
        s.shapeLand(false)
        assertEquals(Kind.SIDE, s.chosen.kind)
    }

    @Test fun anOvalHasEightPlacesRoundIt() {
        val oval = line.preset(PlotShape.ROUND).copy(relief = Relief(beyond = 3.0))
        val p = oval.copy(relief = oval.relief.set(oval.knots[4], -1.0, false).set(oval.outer(4), -1.8, true))
        val f = Terrain.Form(Terrain.bed(scene), p, FenceWays.of(scene, p))
        assertEquals(-1.0, f.at(p.knots[4].x, p.knots[4].z), 0.05)
        assertEquals(-1.8, f.at(p.outer(4).x, p.outer(4).z), 0.05)
        assertEquals(p, line.decode(p.encode()))
        assertTrue(hypot(p.land.width, 0.0) == p.width + 6)
        Garden.build(scene, p)!!
    }

    /** OWNER (1444): "dlaczego przy deszczu woda nie osiada w kałużach w naturalnych dołkach w działce jak zrobię rzeźbieniem". */
    @Test fun rainStandsInADugHollow() {
        val s = PlotSession(line, plain)
        val at = (0..40).flatMap { i -> (0..40).map { k -> Vec3(-plain.west + plain.width * i / 40, 0.0, -plain.rear + plain.depth * k / 40) } }
            .filter { plain.inside(it.x, it.z, 3.0) }.maxBy { line.bed.clear(it.x + cx, it.z + cz) }
        s.sculpt(Sculpt.Brush.entries.first { it != Sculpt.Brush.FILL && it != Sculpt.Brush.SMOOTH }); s.reach = 2f
        repeat(60) { s.rub(at, 0.02) }; s.rubbed()
        val g = Garden.build(scene, s.settled)!!
        val t = g.scenery.terrain
        val dug = Terrain.of(scene, plain).at(cx + at.x, cz + at.z) - t.at(cx + at.x, cz + at.z)
        assertTrue("$dug", dug > 0.1)
        for (rain in 0..3) {
            val map = PuddleMap(scene, s.settled, g.scenery, rain)
            assertTrue("$rain", map.at(cx + at.x, cz + at.z) > 0.8f)
            println("PUDDLES dug $dug share ${map.share} plain ${PuddleMap(scene, plain, Garden.build(scene, plain)!!.scenery, rain).share}")
            assertTrue("${map.share}", map.share < 0.35)
        }
    }

    /** OWNER (1434): "samemu jak w sculptingu opcja napełniania oraz jej przeciwieństwo i łagodzenia". */
    @Test fun theGroundIsFilledTakenAwayAndSmoothedByHand() {
        val s = PlotSession(line, plain)
        // The freest place of the lawn.
        val at = (0..40).flatMap { i -> (0..40).map { k -> Vec3(-plain.west + plain.width * i / 40, 0.0, -plain.rear + plain.depth * k / 40) } }
            .filter { plain.inside(it.x, it.z, 3.0) }.maxBy { line.bed.clear(it.x + cx, it.z + cz) }
        fun high(p: Plot = s.settled) = Terrain.Form(line.bed, p, FenceWays.draft(line.facts, p)).at(at.x, at.z)
        fun hold(brush: Sculpt.Brush, seconds: Double) { s.sculpt(brush); s.reach = 2f; repeat((seconds / 0.02).toInt()) { assertTrue(s.rub(at, 0.02)) }; s.rubbed() }
        val before = high()
        hold(Sculpt.Brush.FILL, 1.0)
        val filled = high()
        assertTrue("$before -> $filled", filled - before in 0.5..1.0)
        // Beyond the brush nothing has moved.
        val p = s.settled; val form = Terrain.Form(line.bed, p, FenceWays.draft(line.facts, p)); val old = Terrain.Form(line.bed, plain, FenceWays.draft(line.facts, plain))
        assertEquals(old.at(at.x + 3.2, at.z), form.at(at.x + 3.2, at.z), 1e-9)
        // Kept to the millimetre, in little space.
        val read = line.decode(p.encode())
        assertEquals(p, read)
        assertTrue(p.encode().length < 1500)
        hold(Sculpt.Brush.SMOOTH, 2.0)
        val smooth = high()
        assertTrue("$filled -> $smooth", smooth < filled - 0.05 && smooth > before - 0.05)
        hold(Sculpt.Brush.TAKE, 2.0)
        assertTrue("${high()}", high() < smooth - 0.5)
        // Every stroke is one step back.
        s.undo(); assertEquals(smooth, high(), 1e-9)
        s.undo(); s.undo(); assertEquals(plain, s.settled)
        // OWNER (1435): at full force a passing stroke is a hill, at none it is a rake's work, and each step of the scale is felt.
        fun passed(force: Float): Double { s.force = force; hold(Sculpt.Brush.FILL, 0.3); val by = high() - before; s.undo(); return by }
        val heights = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map(::passed)
        assertTrue("$heights", heights[0] in 0.005..0.05 && heights[4] > 1.0 && heights.zipWithNext().all { (a, b) -> b > 1.8 * a })
        s.force = 0.5f
        // It cannot be dug to the bottom of the island, nor into the house.
        hold(Sculpt.Brush.TAKE, 30.0)
        assertTrue("${high()}", high() >= -Relief.HIGHEST - 0.3)
        s.sculpt(Sculpt.Brush.FILL); s.reach = 4f
        repeat(200) { s.rub(Vec3(0.0, 0.0, 0.0), 0.02) }; s.rubbed()
        val t = Terrain.of(scene, s.settled)
        for (o in scene.objects) if (o.hasGeometry && o.levelId == scene.groundLevelId) for (c in o.bounds.corners()) assertEquals(0.0, t.at(c.x, c.z), 1e-6)
        assertFalse("off the land", s.rub(Vec3(200.0, 0.0, 0.0), 0.02))
    }

    @Test fun aStrokeKeepsUpWithTheFinger() {
        val s = PlotSession(line, plain); s.sculpt(Sculpt.Brush.SMOOTH); s.reach = 4f
        repeat(30) { s.rub(Vec3(2.0 + it * 0.1, 0.0, 9.0), 0.016) }
        val from = System.nanoTime()
        repeat(30) { s.rub(Vec3(2.0 + it * 0.1, 0.0, 9.0), 0.016) }
        assertTrue("${(System.nanoTime() - from) / 3e7} ms", (System.nanoTime() - from) / 3e7 < 20)
    }

    @Test fun aFingerIsAnsweredAtOnce() {
        val p = shaped()
        repeat(3) { Terrain.Form(line.bed, p, FenceWays.draft(line.facts, p)).at(3.0, 9.0) }
        val from = System.nanoTime()
        val f = Terrain.Form(line.bed, p, FenceWays.draft(line.facts, p))
        var s = 0.0
        for (i in 0 until 1200) s += f.at(-12 + i * 0.02, 10.0 - i * 0.01)
        assertTrue("$s ${(System.nanoTime() - from) / 1e6} ms", (System.nanoTime() - from) / 1e6 < 60)
    }
}
