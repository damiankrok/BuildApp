package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.TangentFrames
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** The bare plot, the trenches and the foundations, for every kind of house the app opens. */
class BuildSiteTest {
    private val keys = listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "demo", OpeningMotionTest.SHOWCASE, "aurora-v35421", "werbenach-v3630", "ballina-v35418", "alaska-host-v35417")

    private fun site(scene: ModelScene, plot: Plot = Plot.preset(scene.bounds)) = BuildSite.of(scene, plot, Scenery.of(scene, plot)!!)

    private fun BuildSite.Mesh.corners(): List<List<Vec3>> = (0 until indexCount step 3).map { t ->
        (0..2).map { k -> val v = triangles.getInt((t + k) * 4); Vec3(positions[v*3].toDouble(), positions[v*3+1].toDouble(), positions[v*3+2].toDouble()) }
    }

    /** The whole mesh is finite, faces the way its normals look, and is no larger than a phone takes in its stride. */
    private fun sound(s: BuildSite) {
        val works = s.triangleCount - (s.rough?.indexCount ?: 0) / 3
        assertTrue("$works triangles", works in 1_500..60_000)
        for (m in s.meshes) {
            assertTrue(m.positions.all { it.isFinite() })
            var wrong = 0
            for ((t, f) in m.corners().withIndex()) {
                val n = (f[1] - f[0]) cross (f[2] - f[0])
                if (n.length < 1e-7) continue
                val v = m.triangles.getInt(t * 12) * BuildSite.Mesh.STRIDE + 12
                val q = FloatArray(4) { m.vertices.getShort(v + it * 2) / 32767f }
                assertEquals(1.0, sqrt(q.sumOf { (it * it).toDouble() }), 0.01)
                if (TangentFrames.rotate(q, Vec3(0.0, 0.0, 1.0)) dot n.normalized() < -0.2) wrong++
            }
            assertTrue("$wrong of ${m.indexCount / 3} turned over", wrong <= m.indexCount / 3 / 50 + 46 * 9)
        }
    }

    @Test fun theTrenchesRunUnderTheWallsAndTheEarthStaysInTheRooms() {
        for (key in keys) {
            val scene = TestScenes.scene(key)
            val plot = Plot.preset(scene.bounds)
            val s = site(scene, plot)
            sound(s)
            assertTrue(key, s.edges.isNotEmpty())
            val pit = s.pit!!
            assertTrue("$key ${s.groundY - pit.bounds.min.y}", s.groundY - pit.bounds.min.y in 0.97..1.35)
            assertTrue(key, pit.bounds.max.y - s.groundY in 0.0..0.12)
            val c = scene.bounds.center
            for (e in s.edges.flatten()) assertTrue("$key $e", plot.inside(e.x - c.x, e.z - c.z, 0.05))
            // they follow the walls, and are no wider than a footing and what falls in beside it: a house is not dug out as a cellar is
            val dug = s.edges.sumOf { PlanMask.area(it) }
            for (f in WallFrame.all(scene).values.filter { it.base < s.groundY + 0.4 && it.exterior })
                assertTrue("$key ${f.id}", s.dug(f.originX + f.dirX * f.length / 2, f.originZ + f.dirZ * f.length / 2))
            assertTrue("$key $dug", dug < 0.62 * (scene.bounds.size.x + 2.2) * (scene.bounds.size.z + 2.2))
            // … so somewhere inside the ring of trenches the earth still stands as high as it did
            assertTrue(key, s.edges.any { PlanMask.area(it) < -1.0 })
            // the lid lies on the lip, a hand over the edge all the way round
            val rim = s.edges.sumOf { r -> r.indices.sumOf { (r[(it + 1) % r.size] - r[it]).length } } * 0.10
            val lid = s.mouth!!.corners().sumOf { (a, b, d) -> abs((b.x-a.x)*(d.z-a.z) - (b.z-a.z)*(d.x-a.x)) / 2 }
            assertEquals(key, dug + rim, lid, dug * 0.05)
            assertTrue(key, s.mouth!!.bounds.min.y > s.groundY + 0.01)
        }
    }

    /** The app draws one side of a triangle only: the walls of the pit show theirs to whoever looks in, the floor and the lid look up. */
    @Test fun thePitIsSeenFromInside() {
        for (key in keys) {
            val s = site(TestScenes.scene(key))
            var walls = 0
            for ((a, b, d) in s.pit!!.corners()) {
                val n = (b - a) cross (d - a)
                if (n.length < 1e-6) continue
                val u = n.normalized()
                val at = (a + b + d) * (1.0 / 3)
                if (at.y < pitFloor(s) + 0.02) { assertTrue("$key floor", u.y > 0.9); continue }
                if (at.y > s.groundY - 0.1 || abs(u.y) > 0.6) continue
                walls++
                assertTrue("$key $at $u", s.dug(at.x + u.x * 0.25, at.z + u.z * 0.25))
            }
            assertTrue(key, walls > 200)
            // A closed lump adds nothing to this sum, a heap or a strip turned over would take from it.
            for (m in listOfNotNull(s.footings, s.heap)) assertTrue(key, m.corners().sumOf { (a, b, d) -> ((b - a) cross (d - a)).y } > 1.0)
            for ((a, b, d) in s.mouth!!.corners() + s.ground.corners().filter { t -> t.all { abs(it.y - s.groundY) < 1e-4 } })
                assertTrue(key, ((b - a) cross (d - a)).y > -1e-6)
        }
    }

    private fun pitFloor(s: BuildSite) = s.pit!!.bounds.min.y
    private fun BuildSite.dug(x: Double, z: Double) = edges.count { inside(it, x, z) } % 2 == 1

    private fun inside(ring: List<Vec3>, x: Double, z: Double): Boolean {
        var odd = false
        for (i in ring.indices) { val a = ring[i]; val b = ring[(i+1) % ring.size]
            if ((a.z > z) != (b.z > z) && x < a.x + (z-a.z)/(b.z-a.z)*(b.x-a.x)) odd = !odd }
        return odd
    }

    @Test fun footingsRunUnderTheWallsAndTheSlabLiesOnThem() {
        for (key in keys) {
            val scene = TestScenes.scene(key)
            val s = site(scene)
            val frames = WallFrame.all(scene).values.filter { it.exterior && it.base < s.groundY + 0.2 && it.length > 0.5 }
            assertTrue(key, frames.isNotEmpty())
            val tops = s.footings!!.corners().filter { f -> f.all { abs(it.y - s.footingTop) < 1e-3 } }
            for (w in frames) for (t in listOf(0.0, 0.3, 0.7, 1.0)) {
                val x = w.originX + w.dirX * w.length * t; val z = w.originZ + w.dirZ * w.length * t
                assertTrue("$key ${w.id} at $t", tops.any { f -> inside(f, x + 1e-4, z + 1e-4) })
            }
            assertTrue(key, s.footings!!.bounds.min.y < s.floorY && s.footingTop < s.slabBottom)
            // one pour: from the floor of the trench to the slab, wider than any wall that stands on it
            assertTrue(key, s.slabBottom - s.footings!!.bounds.max.y < 0.01 && s.footingTop - s.floorY > 0.6)
            for (w in frames) for (side in listOf(-1, 1)) {
                val o = side * (w.thickness / 2 + 0.05); val u = w.length / 2
                val x = w.originX + w.dirX * u - w.dirZ * o; val z = w.originZ + w.dirZ * u + w.dirX * o
                assertTrue("$key ${w.id} is narrower than what carries it", tops.any { f -> inside(f, x + 1e-4, z + 1e-4) })
            }
            // cast concrete between boards, over a cage of steel: the boards stand beside it, the bars stay inside the strip
            val cages = s.cages!!.bounds; val strips = s.footings!!.bounds
            assertTrue(key, cages.min.y > s.floorY - 1e-3 && cages.min.x > strips.min.x && cages.max.x < strips.max.x && cages.min.z > strips.min.z && cages.max.z < strips.max.z)
            // the boards stand on the trench's floor, outside the concrete, and a little over its top
            val boards = s.shutters!!.bounds
            assertTrue(key, boards.min.y in s.floorY - 0.01..s.floorY + 0.01 && boards.max.y in s.footingTop + 0.04..s.footingTop + 0.12)
            assertTrue(key, boards.min.x < strips.min.x && boards.max.x > strips.max.x && boards.min.z < strips.min.z && boards.max.z > strips.max.z)
            // … and they come one after another, those toward the house first; the cages and the insulation come whole (OWNER, 1443)
            fun moments(m: BuildSite.Mesh) = m.moments!!.duplicate().order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer().let { f -> (3 until f.capacity() step 4).map { f.get(it) } }
            for (m in listOf(s.shutters!!, s.cages!!, s.insulation!!)) assertEquals(key, m.vertexCount * 16, m.moments!!.capacity())
            val at = moments(s.shutters!!)
            assertTrue(key, at.all { it >= 0f } && at.toSet().size > 8 && s.shutters!!.seconds < 1.5f)
            for (m in listOf(s.cages!!, s.insulation!!)) assertTrue(key, m.seconds <= 0f && moments(m).all { it < 0f })
            // nothing of the boards lies across the concrete
            assertTrue(key, s.shutters!!.corners().none { f -> f.all { it.y > s.footingTop } && tops.any { t -> val m = f.reduce { a, b -> a + b } * (1.0 / f.size); inside(t, m.x, m.z) } })
            // a house without a slab of its own gets one, and none gets two
            val own = scene.objects.any { it.kind == "slab" && it.levelId == scene.groundLevelId && it.hasGeometry }
            assertEquals(key, own, s.slab == null)
            s.slab?.let { assertTrue(key, it.bounds.max.y > s.groundY - 0.1) }
        }
    }

    @Test fun anIrregularOrNarrowPlotKeepsThePitInsideIt() {
        for (key in listOf("marcowki-c-v35501", "demo", "aurora-v35421")) {
            val scene = TestScenes.scene(key)
            val line = FenceLine(scene)
            val base = Plot.preset(scene.bounds)
            val plots = listOf(
                Plot.preset(scene.bounds, PlotShape.ROUND),
                Plots.tight(line),
                Plots.step(line, base, 1, 0.5, 9.0).let { line.move(it, 0, -14.0) },
                Plots.trapezium(line), Plots.triangle(line),
            )
            val c = scene.bounds.center
            for (p in plots) {
                val s = site(scene, p)
                sound(s)
                for (e in s.edges.flatten()) assertTrue("$key $p $e", p.inside(e.x - c.x, e.z - c.z, 0.02))
                s.heap?.let { h -> for (v in 0 until h.vertexCount) assertTrue("$key heap", p.inside(h.positions[v*3] - c.x, h.positions[v*3+2] - c.z)) }
            }
            // where the plot is wide the earth lies in a heap
            assertNotNull(key, site(scene, base).heap)
        }
    }

    @Test fun aWallKnowsItsOwnDirectionAndItsOpenings() {
        val scene = TestScenes.scene("demo")
        val frames = WallFrame.all(scene)
        val front = frames.getValue("wall-g-front".takeIf { it in frames } ?: frames.keys.first { it.endsWith("g-front") })
        assertEquals(10.0, front.length, 0.02); assertEquals(0.3, front.thickness, 0.02)
        assertEquals(1.0, abs(front.dirX), 1e-6)
        assertTrue(front.openings.isNotEmpty())
        for (f in frames.values) {
            assertTrue(f.id, f.course in 0.18..0.30)
            for (o in f.openings) assertTrue("${f.id} $o", o.from >= -1e-6 && o.to <= f.length + 1e-6 && o.head > o.sill)
        }
        // a wall turned 30° is the same wall
        val wall = scene.objectById(front.id)!!
        val a = PI / 6
        val turned = FloatArray(wall.positions.size) { i -> val v = i / 3 * 3; val x = wall.positions[v]; val z = wall.positions[v+2]
            when (i % 3) { 0 -> (x*cos(a) - z*sin(a)).toFloat(); 1 -> wall.positions[i]; else -> (x*sin(a) + z*cos(a)).toFloat() } }
        val obj = com.buildplan.preview.scene.SceneObject(wall.id, wall.kind, "none", turned, wall.tangents, wall.parts, wall.bounds, wall.triangleCount, null)
        val f = WallFrame.of(obj, scene)!!
        assertEquals(front.length, f.length, 0.03); assertEquals(front.thickness, f.thickness, 0.03)
        assertEquals(0.5, abs(f.dirZ), 0.01)
    }

    @Test fun theDistanceToAnOutlineIsMeasuredBothWays() {
        val m = PlanMask(0.0, 0.0, 0.1, 100, 80)
        for (k in 20 until 60) for (i in 30 until 70) if (i !in 45..47 || k > 40) m.inside[k * 100 + i] = true
        m.close(0.35)
        val d = m.signed()
        assertEquals(-2.0, m.at(d, 5.0, 4.0), 0.12)
        assertEquals(1.0, m.at(d, 2.0, 4.0), 0.08)
        assertEquals(hypot(1.0, 1.0), m.at(d, 2.0, 1.0), 0.1)
        val ring = m.outlines(d).single()
        assertEquals(16.0, PlanMask.area(ring), 0.15)
        assertEquals(4, PlanMask.simple(ring, 0.09).size)
    }
}
