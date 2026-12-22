package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.ModelScene
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** OWNER (1414): a side of the plot can be cut anywhere and each piece pushed out or in on its own. */
class PlotOutlineTest {
    private val houses = listOf("marcowki-c-v35501", "bakopy-g2e-v3620", OpeningMotionTest.SHOWCASE, "demo").map(TestScenes::scene)

    /** Many plots an owner could reach by touch: random cuts, pushes, moved and removed cuts. */
    private fun edits(scene: ModelScene, seed: Int, steps: Int = 40): Sequence<Plot> = sequence {
        val line = FenceLine(scene)
        val r = Random(seed)
        var p = Plot.preset(scene.bounds, if (seed % 5 == 0) PlotShape.ROUND else PlotShape.RECTANGLE)
        repeat(steps) {
            val i = r.nextInt(4)
            val e = p.edge(i)
            val k = r.nextInt(e.distances.size)
            p = when (r.nextInt(8)) {
                0, 1, 2 -> p.span(i, k).run { line.cut(p, i, start + r.nextDouble()*(endInclusive-start)) } ?: p
                3 -> if (e.cuts.isEmpty()) p else line.moveCut(p, i, r.nextInt(e.cuts.size), r.nextDouble(-30.0, 30.0))
                4 -> if (e.cuts.isEmpty() || r.nextBoolean()) p else line.removeCut(p, i, r.nextInt(e.cuts.size))
                else -> line.move(p, i, r.nextDouble(-14.0, 14.0), k)
            }
            yield(p)
        }
    }

    private fun every(seeds: Int, steps: Int = 40, check: (ModelScene, FenceLine, Plot) -> Unit) {
        var cut = 0
        for (scene in houses) {
            val line = FenceLine(scene)
            for (seed in 0 until seeds) for (p in edits(scene, seed, steps)) {
                if (p.irregular) cut++
                check(scene, line, p)
            }
        }
        assertTrue("$cut plots with cuts", cut > houses.size * seeds * steps / 2)
    }

    private fun Plot.sides() = outline().let { o -> o.indices.map { o[it] to o[(it+1) % o.size] } }

    @Test fun anySequenceOfEditsGivesOneClosedOutlineRoundTheHouse() = every(60) { scene, line, p ->
        assertTrue(line.valid(p))
        val c = scene.bounds.center
        for (x in listOf(line.outline.min.x, line.outline.max.x)) for (z in listOf(line.outline.min.z, line.outline.max.z))
            assertTrue("$p", p.inside(x-c.x, z-c.z, FenceLine.RIM - 1e-6))
        if (p.round) return@every
        val sides = p.sides()
        var area = 0.0
        var turning = 0
        for ((i, s) in sides.withIndex()) {
            val (a, b) = s
            assertTrue("axis aligned", (a.x == b.x) != (a.z == b.z))
            area += (a.x*b.z - b.x*a.z) / 2
            val (q, r) = sides[(i+1) % sides.size]
            val turn = (b.x-a.x)*(r.z-q.z) - (b.z-a.z)*(r.x-q.x)
            assertTrue(turn != 0.0)
            turning += if (turn > 0) 1 else -1
        }
        // One turn to the left in all: a simple polygon, always in the same direction.
        assertEquals(4, turning)
        assertTrue(area > 0 && area <= p.width*p.depth + 1e-6)
        assertEquals(p.west, -sides.minOf { it.first.x }, 0.0)
        assertEquals(p.east, sides.maxOf { it.first.x }, 0.0)
        assertEquals(p.rear, -sides.minOf { it.first.z }, 0.0)
        assertEquals(p.front, sides.maxOf { it.first.z }, 0.0)
        // The lawn is exactly this area, cut only between its own corners.
        val ring = p.outline()
        val faces = SceneryShapes.triangles(ring)
        assertEquals(ring.size - 2, faces.size)
        assertEquals(area, faces.sumOf { (i, j, k) ->
            ((ring[j].x-ring[i].x)*(ring[k].z-ring[i].z) - (ring[j].z-ring[i].z)*(ring[k].x-ring[i].x)) / 2
        }, 1e-6)
        assertTrue(p.width <= scene.bounds.size.x + 80 && p.depth <= scene.bounds.size.z + 80)
    }

    @Test fun whatIsSavedComesBackTheSame() = every(60) { _, line, p -> assertEquals(p, line.decode(p.encode())) }

    @Test fun everyOldFormIsReadAndRubbishBecomesTheRectangle() {
        for (scene in houses) {
            val line = FenceLine(scene)
            val b = scene.bounds
            val rect = Plot.preset(b)
            assertEquals(PlotShape.RECTANGLE, rect.shape)
            assertEquals(rect, line.decode(null))
            // A plot somebody saved stays what it was, the oval included.
            for (shape in listOf(PlotShape.ROUND, PlotShape.SQUARE, PlotShape.RECTANGLE)) {
                val old = Plot.preset(b, shape)
                assertEquals("${shape.name}|${old.west}|${old.east}|${old.rear}|${old.front}", old.encode())
                assertEquals(old, line.decode(old.encode()))
            }
            val custom = line.move(rect, 1, 3.0)
            assertEquals(5, custom.encode().split('|').size)
            assertEquals(custom, line.decode(custom.encode()))
            val good = generateSequence(1) { it + 1 }.firstNotNullOf { line.cut(rect, it % 4, 0.1*it) }.encode()
            assertTrue(line.decode(good).irregular)
            for (bad in listOf("", "|", "CUT2", "CUT2|1|2|3", "CUT2|x|2|3|4", "$good|9", good.replace(":", ";"), good.replace(":", ":NaN"),
                "CUT2|20,0:20,0.2:20|20|20|20", "CUT2|20,5:20,-5:20|20|20|20", "CUT2|20,0:Infinity|20|20|20", "CUT2|20,99:21|20|20|20",
                "CUT2|20,0:20.1|20|20|20", "CUT2|1:2,3|20|20|20", "CUT3|20|20|20|20", "HEXAGON|1|2|3|4", "CUSTOM|NaN|4|5|6"))
                assertEquals(bad, rect, line.decode(bad))
        }
    }

    @Test fun reachIsTheFirstCrossingOfTheOutline() {
        val r = Random(7)
        every(12) { scene, line, p ->
            if (p.round) return@every
            val sides = p.sides()
            val c = scene.bounds.center
            repeat(12) { n ->
                val (x, z) = if (n < 6) 0.0 to 0.0 else r.nextDouble(line.outline.min.x - c.x, line.outline.max.x - c.x) to r.nextDouble(line.outline.min.z - c.z, line.outline.max.z - c.z)
                val t = r.nextDouble(2*PI)
                val dx = cos(t)
                val dz = sin(t)
                // Two segments by the parametric formula, independent of the axes.
                val hits = sides.mapNotNull { (a, b) ->
                    val ex = b.x-a.x
                    val ez = b.z-a.z
                    val det = dx*ez - dz*ex
                    val s = ((a.x-x)*ez - (a.z-z)*ex) / det
                    val u = ((a.x-x)*dz - (a.z-z)*dx) / det
                    s.takeIf { it > 0 && u in 0.0..1.0 }
                }
                assertEquals(1, hits.size % 2)
                assertEquals(hits.min(), p.reach(x, z, dx, dz), 1e-6)
                assertEquals(hits.max(), p.farReach(x, z, dx, dz), 1e-6)
                val at = p.reach(x, z, dx, dz)
                assertTrue(p.inside(x + dx*(at-0.01), z + dz*(at-0.01)))
                assertFalse(p.inside(x + dx*(hits.max()+0.01), z + dz*(hits.max()+0.01)))
            }
        }
    }

    @Test fun theRimHoldsEveryCornerAndItsCoreStaysUnderTheLawn() = every(12) { _, _, p ->
        for (count in listOf(64, 128)) {
            val rim = p.rim(count, -0.55)
            assertEquals(count, rim.size)
            assertEquals(count, rim.toSet().size)
            assertTrue(rim.all { it.y == -0.55 })
            if (p.round) return@every
            val ring = p.outline()
            for (corner in ring) assertTrue(rim.any { it.x == corner.x && it.z == corner.z })
            val along = rim.indices.sumOf { (rim[(it+1) % count] - rim[it]).length }
            assertEquals(p.sides().sumOf { (a, b) -> (b-a).length }, along, 1e-6)
            for (q in rim) for (w in listOf(0.87, 0.5, 0.1)) p.under(q, w).let { assertTrue(p.inside(it.x, it.z)) }
            for (q in rim) assertEquals(0.0, (p.under(q, 1.0) - q).length, 1e-9)
        }
    }

    /** Walk the post axes: under every step there is a bay, or a gate, the wicket or a wall of the house. */
    @Test fun postsAndBaysCloseTheWholeEdgeExceptTheOpenings() = every(3, 24) { scene, line, p ->
        if (p.round) return@every
        val lot = Garden.build(scene, p)!!
        val c = Vec3(lot.scenery.centreX, lot.scenery.groundY, lot.scenery.centreZ)
        val ring = p.outline(FenceLine.RIM).map { c + it }
        for (corner in ring) assertTrue(lot.posts.any { (it-corner).length < 0.003 })
        for (post in lot.posts) assertTrue(p.inside(post.x-c.x, post.z-c.z, 0.2))
        // A bay stands between its post and the next one in the order of assembly.
        val bays = lot.panelSteps.filter { it.kind == FenceBuild.Kind.SPAN }.map { it.index }.toSet()
        val open = lot.posts.indices.filter { it !in bays }.map { lot.posts[it] to lot.posts[(it+1) % lot.posts.size] }
        for (i in lot.posts.indices) {
            val a = lot.posts[i]
            val b = lot.posts[(i+1) % lot.posts.size]
            // Never across a corner: both posts stand on one run of the edge.
            assertTrue(ring.indices.any { k ->
                val q = ring[k]
                val v = ring[(k+1) % ring.size] - q
                listOf(a, b).all { s -> ((s-q) cross v).length / v.length < 0.003 && ((s-q) dot v) / v.length in -0.003..v.length+0.003 }
            })
            if (i in bays) assertTrue((b-a).length <= 2.4501)
        }
        val length = ring.indices.sumOf { (ring[(it+1) % ring.size] - ring[it]).length }
        assertEquals(length, lot.posts.indices.sumOf { (lot.posts[(it+1) % lot.posts.size] - lot.posts[it]).length }, 0.05)
        val anchors = line.anchors(p, c.y)
        var gates = 0
        for ((a, b) in open) {
            if (anchors.any { (q, r) -> min((q-a).length + (r-b).length, (r-a).length + (q-b).length) < 0.01 }) continue
            gates++
            assertTrue((b-a).length <= 7.01)
        }
        assertTrue(gates <= 2)
    }

    @Test fun theCarGateStaysOnOneStraightRunAndOpensInsideTheFence() = every(4, 24) { scene, _, p ->
        val drive = Plot.driveway(scene, p)
        val lot = Garden.build(scene, p)!!
        if (drive == null || drive.length < 0.9) return@every
        assertTrue("$p", lot.gate.isNotEmpty())
        val m = FloatArray(16).apply { this[0]=1f; this[5]=1f; this[10]=1f; this[15]=1f }
        for (u in listOf(0f, 0.5f, 1f)) {
            lot.placeGate(u, m)
            for (v in lot.gate step 7) {
                val x = m[0]*v.x + m[8]*v.z + m[12] - lot.scenery.centreX
                val z = m[2]*v.x + m[10]*v.z + m[14] - lot.scenery.centreZ
                assertTrue("$p", p.inside(x, z, 0.05))
                assertTrue(m[5]*v.y + m[13] >= lot.scenery.groundY)
            }
        }
        if (lot.folds) assertTrue(lot.gate.maxOf { m[5]*it.y + m[13] } < lot.scenery.groundY + 0.1)
    }

    private infix fun List<Vec3>.step(n: Int) = filterIndexed { i, _ -> i % n == 0 }

    @Test fun plantsPathAndPetsStayInsideTheFence() = every(3, 24) { scene, _, p ->
        val land = Scenery.of(scene, p)!!
        fun inside(x: Double, z: Double, gap: Double) = p.inside(x-land.centreX, z-land.centreZ, gap)
        for (item in land.items) when (val m = item.motion) {
            is SceneryMotion.Loop -> for (k in 0..63) assertTrue(inside(m.cx + m.rx*cos(k*PI/32), m.cz + m.rz*sin(k*PI/32), 0.5))
            is SceneryMotion.Walk -> if (item.kind == SceneryKind.DOG) { assertTrue(inside(m.ax, m.az, 0.5)); assertTrue(inside(m.bx, m.bz, 0.5)) }
            else -> Unit
        }
        for (plant in land.planting.plants) assertTrue(p.inside(plant.x, plant.z, 0.79))
        land.path?.let { assertTrue(inside(it.startX + it.dirX*(it.length-0.1), it.startZ + it.dirZ*(it.length-0.1), 0.0)) }
        val soil = land.items.single { it.kind == SceneryKind.BASE }.meshes.single { it.tone == SceneryTone.SOIL }.positions
        if (p.irregular) for (corner in p.outline()) assertTrue((soil.indices step 3).any {
            soil[it] == corner.x.toFloat() && soil[it+2] == corner.z.toFloat() })
    }

    @Test fun theIslandHangsFromTheSameRimAndHasWaterToLetFall() = every(2, 12) { _, _, p ->
        val rock = FloatingIsland.meshes(p)
        val rim = p.rim(64).map { it.x.toFloat() to it.z.toFloat() }.toSet()
        val top = rock.flatMap { m -> (m.positions.indices step 3).filter { abs(m.positions[it+1] + Scenery.BASE_THICK_M) < 1e-4 }
            .map { m.positions[it] to m.positions[it+2] } }.toSet()
        assertEquals(rim, top)
        assertTrue(rock.all { m -> m.positions.all(Float::isFinite) })
        for (side in listOf(-1, 1)) {
            val s = IslandSky.spring(p, rock, side)
            assertTrue("$side of $p", s.y < -Scenery.BASE_THICK_M && s.y > CloudSea.level(p))
        }
    }

    @Test fun aCutLeavesTheFenceWhereItWasAndRemovingItBringsTheSideBack() {
        for (scene in houses) {
            val line = FenceLine(scene)
            val rect = Plot.preset(scene.bounds)
            val x = line.outline.min.x - scene.bounds.center.x
            val cut = line.cut(rect, 2, x, 6.0) ?: line.cut(rect, 0, 0.0, 6.0)!!
            val edge = if (cut.edge(2).cuts.isEmpty()) 0 else 2
            assertEquals(rect.outline(), cut.outline())
            val out = line.move(cut, edge, 4.0, 1)
            assertEquals(rect.side(edge) + 4.0, out.edge(edge).distances[1], 0.051)
            assertEquals(rect.side(edge), out.edge(edge).distances[0], 1e-9)
            assertEquals(6, out.outline().size)
            // Nearly level with its neighbour is level: the riser disappears.
            assertEquals(rect.outline(), line.move(out, edge, -3.8, 1).outline())
            val back = line.removeCut(out, edge, 0)
            assertFalse(back.irregular)
            assertTrue(back.side(edge) in listOf(rect.side(edge), out.side(edge)))
            // Pushed in as far as it goes, the piece stops at the house.
            assertEquals(0.0, line.clearance(line.move(cut, edge, -100.0, 0), edge, 0), 0.35)
            assertNull(line.cut(cut, edge, 500.0))
        }
    }
}
