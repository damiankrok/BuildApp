package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.ModelScene
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** OWNER (1418): every corner of the fence can be taken and moved any way, for the lines of a plot do not run even. */
class PlotOutlineTest {
    private val houses: List<ModelScene> get() = HOUSES

    private fun every(seeds: Int, steps: Int = 40, among: List<ModelScene> = houses, check: (ModelScene, FenceLine, Plot) -> Unit) {
        var free = 0; var slanted = 0
        for (scene in among) {
            val line = FenceLine(scene)
            for (seed in 0 until seeds) for (p in Plots.edits(scene, seed, steps)) {
                if (p.irregular) free++
                if (!p.round && !p.square) slanted++
                check(scene, line, p)
            }
        }
        assertTrue("$free free, $slanted slanted plots", slanted > among.size * seeds * steps / 2)
    }

    /** The shapes the owner is most likely to have, and the hardest ones. */
    private fun shapes(scene: ModelScene): List<Plot> {
        val line = FenceLine(scene); val rect = line.preset()
        val l = Plots.step(line, rect, 1, 0.6, 7.0)
        return listOf(rect, line.preset(PlotShape.ROUND), Plots.trapezium(line), Plots.triangle(line), l, Plots.sharp(line, 30.0), Plots.step(line, l, 0, 0.5, -4.0), Plots.tight(line), Plots.long(line))
    }

    private fun Plot.sides() = outline().let { o -> o.indices.map { o[it] to o[(it+1) % o.size] } }

    @Test fun anySequenceOfEditsGivesOneClosedOutlineRoundTheHouse() = every(40) { scene, line, p ->
        assertNull("$p", line.limit(p))
        for (w in line.facts.walls) for (q in w.corners) assertTrue("$q outside $p", p.inside(q.x, q.z, FenceLine.RIM - 0.006))
        if (p.round) return@every
        for (ring in listOf(p.corners, p.outline())) {
            var turned = 0.0
            for (i in ring.indices) {
                val a = ring[i]; val b = ring[(i + 1) % ring.size]; val d = ring[(i + 2) % ring.size]
                val u = b - a; val v = d - b
                assertTrue("$p", u.length > 0.05)
                turned += atan2(u.x * v.z - u.z * v.x, u.x * v.x + u.z * v.z)
                for (j in i + 2 until ring.size) if (!(i == 0 && j == ring.lastIndex)) assertFalse("crosses itself: $p", FenceLine.meet(a, b, ring[j], ring[(j + 1) % ring.size]))
            }
            assertEquals("one turn, always the same way", 2 * PI, turned, 1e-6)
        }
        for (i in p.corners.indices) { assertTrue(p.length(i) > 0.4985); assertTrue(p.angle(i) in 19.99..340.01) }
        assertTrue(p.corners.size <= FenceLine.MOST_CORNERS)
        // The lawn runs a rim past the fence and is cut between its own corners.
        val ring = p.outline()
        for (q in p.corners) assertTrue(p.inside(q.x, q.z, FenceLine.RIM - 1e-5))
        val faces = SceneryShapes.triangles(ring)
        assertEquals(ring.size - 2, faces.size)
        assertEquals(Plot.shoelace(ring), faces.sumOf { (i, j, k) -> Plot.shoelace(listOf(ring[i], ring[j], ring[k])) }, 1e-6)
        assertEquals(p.west, -ring.minOf { it.x }, 1e-5); assertEquals(p.east, ring.maxOf { it.x }, 1e-5)
        assertEquals(p.rear, -ring.minOf { it.z }, 1e-5); assertEquals(p.front, ring.maxOf { it.z }, 1e-5)
        assertTrue(p.width <= scene.bounds.size.x + 115 && p.depth <= scene.bounds.size.z + 115)
        assertEquals(p.corners.indices.sumOf { p.length(it) }, p.perimeter, 1e-9)
    }

    @Test fun whatIsSavedComesBackTheSame() = every(30) { _, line, p -> assertEquals(p, line.decode(p.encode())) }

    /** What versions 1404 to 1417 wrote, against the outline they drew from it. */
    @Test fun everyOldFormIsReadExactlyAndRubbishBecomesTheRectangle() {
        for (scene in houses) {
            val line = FenceLine(scene)
            val b = scene.site
            val rect = line.preset()
            assertEquals(PlotShape.RECTANGLE, rect.shape)
            assertEquals(rect, line.decode(null))
            // A plot somebody saved stays what it was, the oval included.
            for (shape in listOf(PlotShape.ROUND, PlotShape.SQUARE, PlotShape.RECTANGLE)) {
                val old = Plot.preset(b, shape)
                assertEquals("${shape.name}|${old.west}|${old.east}|${old.rear}|${old.front}", old.encode())
                assertEquals(old, line.decode(old.encode()))
            }
            val w = rect.west; val e = rect.east; val r = rect.rear; val f = rect.front
            val plain = line.decode("CUSTOM|${w + 1.5}|$e|$r|${f - 0.4}")
            assertEquals(listOf(w + 1.5, e, r, f - 0.4), listOf(plain.west, plain.east, plain.rear, plain.front))
            assertEquals("still in the old form", "CUSTOM|${w + 1.5}|$e|$r|${f - 0.4}", plain.encode())
            // Cut sides: the left one in three pieces, the front in two, the way 1414 joined them.
            val cut = line.decode("CUT2|$w,-3.0:${w + 4},5.0:${w + 1}|$e|$r|$f,-4.5:${f + 6}")
            val drawn = listOf(Vec3(e, 0.0, -r), Vec3(e, 0.0, f + 6), Vec3(-4.5, 0.0, f + 6), Vec3(-4.5, 0.0, f), Vec3(-w - 1, 0.0, f), Vec3(-w - 1, 0.0, 5.0),
                Vec3(-w - 4, 0.0, 5.0), Vec3(-w - 4, 0.0, -3.0), Vec3(-w, 0.0, -3.0), Vec3(-w, 0.0, -r))
            assertEquals(drawn.size, cut.outline().size)
            for ((a, q) in drawn.zip(cut.outline())) assertEquals("$a $q", 0.0, (a - q).length, 3e-6)
            assertEquals(w + 4, cut.west, 3e-6); assertEquals(f + 6, cut.front, 3e-6)
            assertNull("nothing was put anywhere by hand", cut.gate ?: cut.wicket)
            assertEquals(cut, line.decode(cut.encode()))
            // Cuts that moved nothing were a rectangle, and are one.
            assertEquals(Plot(PlotShape.CUSTOM, w, e, r, f), line.decode("CUT2|$w,0.0:$w|$e|$r|$f"))
            val good = cut.encode()
            for (bad in listOf("", "|", "CUT2", "CUT2|1|2|3", "CUT2|x|2|3|4", "CUT2|20|20|20|20|9", "CUT2|20,0;20|20|20|20", "CUT2|20,0:NaN|20|20|20",
                "CUT2|20,0:20,0.2:20|20|20|20", "CUT2|20,5:20,-5:20|20|20|20", "CUT2|20,0:Infinity|20|20|20", "CUT2|20,99:21|20|20|20",
                "CUT2|20,0:20.1|20|20|20", "CUT2|1:2,3|20|20|20", "CUT3|20|20|20|20", "HEXAGON|1|2|3|4", "CUSTOM|NaN|4|5|6",
                "NAR3", "NAR3||", "NAR3|1,2;3,4||", "NAR3|1,2;3,4;5||", "NAR3|0,0;1,NaN;5,5||", "NAR3|-30,-30;30,30;30,-30;-30,30||", good.replace(";", ":"), "$good|x"))
                assertEquals(bad, rect, line.decode(bad))
            // An opening that cannot be read is where it always was; the fence stays.
            assertEquals(cut, line.decode(good.dropLast(2) + "|99:3|z:"))
        }
    }

    @Test fun reachIsTheFirstCrossingOfTheOutline() {
        val r = Random(7)
        every(8) { _, line, p ->
            if (p.round) return@every
            val sides = p.sides()
            val b = line.facts.box
            repeat(8) {
                val x = r.nextDouble(b.min.x, b.max.x); val z = r.nextDouble(b.min.z, b.max.z)
                if (!p.inside(x, z)) return@repeat
                val t = r.nextDouble(2*PI)
                val dx = cos(t); val dz = sin(t)
                val hits = sides.mapNotNull { (a, q) ->
                    // Where the side passes from one hand of the line to the other.
                    val u = (a.x - x) * dz - (a.z - z) * dx; val v = (q.x - x) * dz - (q.z - z) * dx
                    if ((u > 0) == (v > 0)) null else (a + (q - a) * (u / (u - v))).let { (it.x - x) * dx + (it.z - z) * dz }.takeIf { it > 0 }
                }
                assertEquals(1, hits.size % 2)
                assertEquals(hits.min(), p.reach(x, z, dx, dz), 1e-6)
                assertEquals(hits.max(), p.farReach(x, z, dx, dz), 1e-6)
                assertTrue(p.inside(x + dx*(hits.min()-0.01), z + dz*(hits.min()-0.01)))
                assertFalse(p.inside(x + dx*(hits.max()+0.01), z + dz*(hits.max()+0.01)))
            }
        }
    }

    @Test fun theRimHoldsEveryCorner() = every(8) { _, _, p ->
        for (count in listOf(64, 128)) {
            val rim = p.rim(count, -0.55)
            assertEquals(count, rim.size)
            assertEquals(count, rim.toSet().size)
            assertTrue(rim.all { it.y == -0.55 })
            if (p.round) return@every
            for (corner in p.outline()) assertTrue(rim.any { it.x == corner.x && it.z == corner.z })
            assertEquals(p.sides().sumOf { (a, b) -> (b-a).length }, rim.indices.sumOf { (rim[(it+1) % count] - rim[it]).length }, 1e-6)
        }
    }

    /** Walk the post axes: under every step there is a bay, or a gate, the wicket or a wall of the house. */
    @Test fun postsAndBaysCloseTheWholeEdgeExceptTheOpenings() {
        fun check(scene: ModelScene, line: FenceLine, p: Plot) {
            if (p.round) return
            val lot = Garden.build(scene, p)!!
            val c = Vec3(lot.scenery.centreX, lot.scenery.groundY, lot.scenery.centreZ)
            // Seen from above: how high each stands is the ground's doing (1423).
            val posts = lot.posts.map { it.copy(y = c.y) }
            val ring = p.corners.map { c + it }
            for (corner in ring) assertEquals("one post to a corner", 1, posts.count { (it-corner).copy(y = 0.0).length < 0.003 })
            for (post in posts) assertTrue(p.inside(post.x-c.x, post.z-c.z, 0.2))
            val bays = lot.panelSteps.filter { it.kind == FenceBuild.Kind.SPAN }.map { it.index }.toSet()
            val open = posts.indices.filter { it !in bays }.map { posts[it] to posts[(it+1) % posts.size] }
            for (i in posts.indices) {
                val a = posts[i]
                val b = posts[(i+1) % posts.size]
                // Never across a corner: both posts stand on one run of the edge, the second further along.
                assertTrue(ring.indices.any { k ->
                    val q = ring[k]
                    val v = ring[(k+1) % ring.size] - q
                    listOf(a, b).all { s -> ((s-q) cross v).length / v.length < 0.003 && ((s-q) dot v) / v.length in -0.003..v.length+0.003 } && ((b - a) dot v) > 0
                })
                if (i in bays) assertTrue((b-a).length <= 2.4501)
            }
            assertEquals(p.perimeter, posts.indices.sumOf { (posts[(it+1) % posts.size] - posts[it]).length }, 0.05)
            // Between two posts of one side the bays are of one width.
            for (k in ring.indices) {
                val on = posts.indices.filter { i -> i in bays && ring[k].let { q -> val v = ring[(k+1) % ring.size] - q; listOf(posts[i], posts[(i+1) % posts.size]).all { s -> ((s-q) cross v).length / v.length < 0.003 && ((s-q) dot v) / v.length in -0.003..v.length+0.003 } } }
                for (i in on) if (i + 1 in on && bays.containsAll(listOf(i, i + 1))) {
                    val w = (posts[i + 1] - posts[i]).length; val v = (posts[(i + 2) % posts.size] - posts[i + 1]).length
                    assertEquals(w, v, 1e-6)
                }
            }
            val anchors = line.anchors(p, c.y)
            var gates = 0
            for ((a, b) in open) {
                if (anchors.any { (q, r) -> min((q-a).length + (r-b).length, (r-a).length + (q-b).length) < 0.01 }) continue
                gates++
                assertTrue((b-a).length <= 9.0)
            }
            assertTrue("$gates openings in $p", gates <= 2)
            // Rails end on the line between two sides: none sticks out past the corner post.
            for (v in lot.panels step 3) assertTrue("${v - c} of $p", p.inside(v.x - c.x, v.z - c.z, 0.13))
        }
        for (scene in houses) for (p in shapes(scene)) check(scene, FenceLine(scene), p)
        every(2, 24, check = ::check)
    }

    private infix fun List<Vec3>.step(n: Int) = filterIndexed { i, _ -> i % n == 0 }

    /** The gate is there while the garage has a way out, on one straight side, and slides or folds without leaving the plot. */
    @Test fun theOpeningsStandWholeOnOneSideAndOpenInsideTheFence() {
        var bent = 0; var gates = 0; var drives = 0
        fun check(scene: ModelScene, line: FenceLine, p: Plot) {
            val ways = FenceWays.of(scene, p)
            val lot = Garden.build(scene, p)!!
            val c = Vec3(lot.scenery.centreX, 0.0, lot.scenery.centreZ)
            for (w in listOfNotNull(ways.gate, ways.wicket)) if (!p.round) {
                assertTrue("$p", w.half > 0.25)
                for (q in listOf(w.a, w.b)) assertTrue(FenceLine.apart(q, p.corner(w.side), p.corner(w.side + 1)) < 0.003)
            }
            ways.gate?.let { g -> ways.wicket?.let { w -> assertTrue("the wicket in the gate: $p", ((g.a + g.b - w.a - w.b) * 0.5).length > g.half + w.half) } }
            val m = FloatArray(16).apply { this[0]=1f; this[5]=1f; this[10]=1f; this[15]=1f }
            ways.gate?.let {
                gates++
                assertTrue("$p", lot.gate.isNotEmpty())
                for (u in listOf(0f, 0.5f, 1f)) {
                    lot.placeGate(u, m)
                    for (v in lot.gate step 7) assertTrue("the gate at $u: $p", p.inside(m[0]*v.x + m[8]*v.z + m[12] - c.x, m[2]*v.x + m[10]*v.z + m[14] - c.z, 0.05))
                }
                if (lot.folds) assertTrue(lot.gate.maxOf { m[5]*it.y + m[13] } < lot.scenery.groundY + 0.1)
            }
            ways.wicket?.let {
                assertTrue(lot.wicket.isNotEmpty())
                for (u in listOf(0f, 0.3f, 0.6f, 1f)) {
                    lot.placeWicket(u, m)
                    for (v in lot.wicket step 5) assertTrue("the wicket at $u: $p", p.inside(m[0]*v.x + m[8]*v.z + m[12] - c.x, m[2]*v.x + m[10]*v.z + m[14] - c.z, 0.2))
                }
            }
            val drive = Plot.driveway(scene, p)
            if (drive != null) {
                drives++
                if (drive.bent) {
                    bent++
                    val house = Footprint.of(scene, Plot.grade(scene), paving = false)
                    // Clear of the house once it is out of the garage, and through the middle of the gate.
                    for (k in 0..(drive.length * 4).toInt()) drive.at(k / 4.0).let { q ->
                        if (k > 40) assertTrue("the drive through the house: $p", house.distance(q.x, q.z) > Plot.drivewayHalf(scene) - 0.05)
                        assertTrue(p.inside(q.x - c.x, q.z - c.z, 0.2))
                    }
                    val g = ways.gate!!
                    assertTrue((drive.at(drive.length) - c - (g.a + g.b) * 0.5).length < 0.01)
                    // OWNER (1435): no grass through the pavers of a drive that turns, and none missing where it would have run straight on.
                    val land = lot.land!!; val half = Plot.drivewayHalf(scene)
                    for (k in 4..(drive.length * 4 - 4).toInt()) for (side in listOf(-0.9, -0.4, 0.0, 0.4, 0.9))
                        drive.at(k / 4.0, side * half).let { q -> assertTrue("grass on the drive at $k $side: $p", land.at(q.x, q.z, 2) < 0.5f) }
                    val straight = Vec3(drive.dirX, 0.0, drive.dirZ)
                    for (k in 0..80) (drive.at(0.0) + straight * (k / 4.0)).let { q ->
                        if (drive.distanceTo(q.x, q.z) > half + 1.0 && house.distance(q.x, q.z) > 1.5 && p.inside(q.x - c.x, q.z - c.z, 1.6) &&
                            (ways.footpath?.distanceTo(q.x, q.z) ?: 9.0) > 1.6) assertTrue("no grass where the drive no longer is, $k: $p", land.at(q.x, q.z, 2) > 0.9f)
                    }
                }
                for (v in lot.paving step 11) assertTrue("paving outside $p", p.inside(v.x - c.x, v.z - c.z, 0.0))
            }
        }
        for (scene in houses) for (p in shapes(scene)) check(scene, FenceLine(scene), p)
        every(3, 24, check = ::check)
        assertTrue("$gates gates, $drives drives, $bent of them bent", gates > 200 && drives > gates * 0.7 && bent > 40)
    }

    @Test fun plantsPathAndPetsStayInsideTheFence() {
        fun check(scene: ModelScene, @Suppress("UNUSED_PARAMETER") line: FenceLine, p: Plot) {
            val lot = Garden.build(scene, p)!!
            val land = lot.scenery
            fun inside(x: Double, z: Double, gap: Double) = p.inside(x-land.centreX, z-land.centreZ, gap)
            for (item in land.items) when (val m = item.motion) {
                is SceneryMotion.Loop -> for (k in 0..63) assertTrue(inside(m.cx + m.rx*cos(k*PI/32), m.cz + m.rz*sin(k*PI/32), 0.5))
                is SceneryMotion.Walk -> if (item.kind == SceneryKind.DOG) for (k in 0..8) assertTrue("$p", inside(m.ax + (m.bx - m.ax) * k / 8, m.az + (m.bz - m.az) * k / 8, 0.5))
                else -> Unit
            }
            for (plant in land.planting.plants) assertTrue(p.inside(plant.x, plant.z, 0.79))
            for (plant in lot.ground.settle(land.planting).plants) assertTrue("$plant in $p", lot.ground.allows(plant))
            land.path?.let { for (k in 0..20) it.at((it.length - 0.05) * k / 20).let { q -> assertTrue("the path leaves $p", inside(q.x, q.z, 0.0)) } }
            // The ground runs on past every corner of the fence.
            val brow = Brow.of(p)
            for (corner in p.corners) assertTrue("$corner", brow.spans(corner.z + 1e-6).count { it < corner.x } % 2 == 1)
        }
        for (scene in houses) for (p in shapes(scene)) check(scene, FenceLine(scene), p)
        every(2, 24, check = ::check)
    }

    /** The rock under any plot an owner can draw: whole, clear of the notches, up to the edge and under every piece. */
    @Test fun theIslandFollowsEveryPlotAndHasWaterToLetFall() {
        fun check(scene: ModelScene, @Suppress("UNUSED_PARAMETER") line: FenceLine, p: Plot) {
            val island = FloatingIsland.build(p, IslandSky.span(p, scene.bounds.radius))
            IslandChecks.closed(island.rock)
            IslandChecks.followsThePlot(island, p)
            assertTrue("${island.falls.size} falls on $p", island.falls.size >= 3)
            for (f in island.falls) IslandChecks.fallsClear(f, p)
            assertTrue(island.leaves.positions.all(Float::isFinite))
        }
        for (scene in houses.take(2)) for (p in shapes(scene)) check(scene, FenceLine(scene), p)
        every(1, 12, houses.take(3), ::check)
    }

    @Test fun aHouseThatHasGrownPushesItsFenceOut() {
        for (scene in houses) {
            val line = FenceLine(scene)
            for (p in Plots.edits(scene, 3, 16)) {
                if (!p.irregular) continue
                // The same fence drawn in to half its size, as if the house had doubled.
                val small = Plot.of(p.corners.map { it * 0.55 })
                val q = line.decode(small.encode())
                assertTrue(q.irregular || q == line.preset())
                for (w in line.facts.walls) for (k in w.corners) assertTrue("$q", q.inside(k.x, k.z, FenceLine.RIM - 0.01))
            }
        }
    }

    companion object {
        /** Every house the application is delivered with, and one with neither garage nor paving. */
        val HOUSES by lazy { (TestScenes.houses + "demo").map(TestScenes::scene) }
    }
}
