package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** The edge of the plot and the island under it are one body: the lawn, the earth and the stone meet with nothing between them. */
class BrowTest {
    private val houses = listOf("marcowki-c-v35501", "demo", "aurora-v35421", "lucernie-v3630", "werbenach-v3630").map { TestScenes.scene(it) }

    private fun plots(scene: com.buildplan.preview.scene.ModelScene): List<Plot> {
        val line = FenceLine(scene)
        val rect = Plot.preset(scene.bounds)
        val cut = Plots.step(line, rect, 1, 0.5, 9.0)
        val notch = Plots.step(line, cut, 0, 0.5, -4.0)
        return PlotShape.entries.map { Plot.preset(scene.bounds, it) } + cut + notch + Plots.tight(line) + Plots.trapezium(line) + Plots.triangle(line) + Plots.sharp(line, 30.0) + Plots.long(line) +
            Plot(PlotShape.CUSTOM, rect.west + 14, rect.east + 3, rect.rear + 9, rect.front + 12)
    }

    private fun beyond(p: Plot, x: Double, z: Double): Double {
        val ring = p.outline()
        val near = ring.indices.minOf { i ->
            val a = ring[i]; val e = ring[(i + 1) % ring.size] - a
            val t = (((x - a.x) * e.x + (z - a.z) * e.z) / (e.x * e.x + e.z * e.z)).coerceIn(0.0, 1.0)
            hypot(x - a.x - e.x * t, z - a.z - e.z * t)
        }
        return if (p.inside(x, z)) -near else near
    }

    /** Whether a point is inside a closed mesh, by how often a line from it goes through. */
    private class Body(val p: FloatArray, idx: IntArray) {
        // Triangles by the columns their plan covers, so a line straight up asks few of them.
        private val cells = HashMap<Long, ArrayList<IntArray>>()
        private fun key(i: Int, k: Int) = i.toLong() * 1_000_003 + k
        init {
            for (t in idx.indices step 3) {
                val v = intArrayOf(idx[t] * 3, idx[t + 1] * 3, idx[t + 2] * 3)
                for (i in floor(v.minOf { p[it] }).toInt()..floor(v.maxOf { p[it] }).toInt()) for (k in floor(v.minOf { p[it + 2] }).toInt()..floor(v.maxOf { p[it + 2] }).toInt())
                    cells.getOrPut(key(i, k)) { ArrayList() } += v
            }
        }
        /** The heights at which the surface crosses the upright line through a place. */
        fun crossings(x: Double, z: Double) = cells[key(floor(x).toInt(), floor(z).toInt())].orEmpty().mapNotNull { v ->
            val ax = p[v[0]] - x; val az = p[v[0] + 2] - z; val bx = p[v[1]] - x; val bz = p[v[1] + 2] - z; val cx = p[v[2]] - x; val cz = p[v[2] + 2] - z
            val a = bx * cz - bz * cx; val b = cx * az - cz * ax; val c = ax * bz - az * bx
            if (a >= 0 && b >= 0 && c >= 0 || a <= 0 && b <= 0 && c <= 0) (a + b + c).let { s -> if (abs(s) < 1e-12) null else (p[v[0] + 1] * a + p[v[1] + 1] * b + p[v[2] + 1] * c) / s } else null
        }
        fun holds(x: Double, y: Double, z: Double) = crossings(x + 1.3e-4, z + 2.1e-4).count { it > y } % 2 == 1
    }

    @Test fun theGroundRunsAnUnevenWayPastTheFenceWhateverTheShape() {
        for (scene in houses) for (plot in plots(scene)) {
            val b = Brow.of(plot)
            val ways = b.ring.map { beyond(plot, it.x, it.z) }
            assertTrue("$plot ${ways.min()}", ways.min() > 0.19)
            assertTrue("$plot ${ways.max()}", ways.max() < 1.0)
            assertTrue("a ruled edge: $plot", ways.max() - ways.min() > 0.25)
            assertTrue(b.size in 60..262)
            // One line that never turns back on itself: every point sees open air before it and ground behind.
            for (i in 0 until b.size) {
                val q = b.ring[i]; val o = b.out[i]
                assertEquals(1.0, o.length, 1e-9)
                val back = q - o * 0.05
                assertTrue("$plot $q", b.spans(back.z).count { it < back.x } % 2 == 1)
            }
            // The fence has level ground under both sides of every post.
            for (p in plot.outline(FenceLine.RIM - 0.2)) assertTrue(b.spans(p.z + 1e-7).count { it < p.x } % 2 == 1)
            // The net begins with the ring's own points, every piece of the ring is a side of it, and it covers all within and nothing twice.
            assertEquals(b.ring, b.net.points.take(b.size))
            val sides = b.net.faces.flatMapTo(HashSet()) { (i, j, k) -> listOf(i to j, j to k, k to i) }
            for (i in 0 until b.size) assertTrue("$plot $i", (i to (i + 1) % b.size) in sides)
            assertTrue("${b.net.faces.size}", b.net.faces.size < 7_500)
            assertEquals(PlanMask.area(b.ring), b.net.faces.sumOf { (i, j, k) -> val (p, q, r) = listOf(b.net.points[i], b.net.points[j], b.net.points[k]); ((q.x - p.x) * (r.z - p.z) - (q.z - p.z) * (r.x - p.x)) / 2 }, 1e-6)
        }
    }

    /** From the turf down into the stone without a gap: the earth begins inside the turf, and ends inside the rock. */
    @Test fun nothingCanBeSeenBetweenTheLawnTheEarthAndTheRock() {
        val all = ArrayList<String>()
        for ((n, scene) in houses.withIndex()) for ((m, plot) in plots(scene).withIndex()) {
            if (n > 0 && m % 3 != n % 3) continue
            val brow = Brow.of(plot)
            val island = FloatingIsland.build(plot, IslandSky.span(plot, scene.bounds.radius))
            val rock = island.rock
            IslandChecks.closed(rock)
            val metres = sqrt(plot.width * plot.depth) / 34
            val stone = Body(rock.positions, rock.indices.copyOf(island.stone))
            val (grass, soil) = SceneryShapes.base(brow)
            // The lawn and its roll, without the blades on it.
            val sheet = grass.positions.copyOf((brow.net.faces.size + 2 * brow.size * (brow.rows.size - 1)) * 9)
            val turf = Body(sheet + soil.positions, IntArray((sheet.size + soil.positions.size) / 3) { it })
            // The belt's rows follow the rock's own vertices, a station after another.
            val holes = ArrayList<String>()
            val belt = rock.indices.drop(island.stone).min()
            fun at(v: Int) = Vec3(rock.positions[v * 3].toDouble(), rock.positions[v * 3 + 1].toDouble(), rock.positions[v * 3 + 2].toDouble())
            for (i in 0 until brow.size) {
                val top = at(belt + i)
                assertTrue("$plot: earth outside the turf at $i", turf.holds(top.x, top.y, top.z))
                val f = Vec3(island.foot[i * 3].toDouble(), island.foot[i * 3 + 1].toDouble(), island.foot[i * 3 + 2].toDouble())
                assertEquals(0.0, (at(belt + 5 * brow.size + i) - f).length, 1e-6)
                if (!stone.holds(f.x, f.y, f.z)) holes += "${scene.key} $m: earth ends in the air at $i, $f under ${brow.ring[i]} by ${stone.crossings(f.x, f.z)}"
            }
            // The stone never comes through the lawn, and there is stone under all of it.
            for (i in 0..30) for (k in 0..30) {
                val x = -plot.west + plot.width * (i + 0.5) / 31; val z = -plot.rear + plot.depth * (k + 0.5) / 31
                if (!plot.inside(x, z, 0.02)) continue
                val high = stone.crossings(x, z).maxOrNull()
                if (high == null || high > -0.11 || high < -1.4) holes += "${scene.key} $m: the stone is at $high under $x, $z, ${-beyond(plot, x, z)} from the fence"
            }
            all += holes
            // No ruled band: how deep the earth goes changes all along, to nothing where the rock comes up.
            val lower = (0 until brow.size).map { brow.hang[it] - at(belt + 4 * brow.size + it).y.let { y -> -y } }.map { -it }
            assertTrue("$plot ${lower.min()}..${lower.max()}", lower.min() < 0.16 && lower.max() > min(0.45, 0.8 * metres))
            assertTrue(lower.zipWithNext().count { (a, b) -> abs(a - b) > 0.004 } > brow.size / 3)
            assertTrue(rock.positions.all(Float::isFinite) && rock.normals.all(Float::isFinite) && rock.colours.all { it in 0f..1f })
            // What the brow adds, turf and earth together.
            val added = (rock.indices.size - island.stone) / 3 + grass.triangleCount + soil.triangleCount
            // 1418: twice as many tufts, thinner ones, so the roll of the turf is never seen for itself.
            // 1423: the lawn is a net that can be bent, and the sod under it.
            assertTrue("$plot $added", added < 27_000)
        }
        assertEquals("", all.joinToString("\n"))
    }

    @Test fun theSiteHasTheSameBrowOfBareEarthAndAllOfItIsTheSameEveryTime() {
        val scene = houses.first()
        for (plot in plots(scene)) {
            val garden = Garden.build(scene, plot)!!
            val brow = Brow.of(plot)
            val s = garden.scenery
            val ground = garden.site.ground
            for ((k, row) in brow.rows.withIndex()) for ((i, p) in row.withIndex()) {
                val v = (if (k == 0) i else brow.net.points.size + (k - 1) * brow.size + i) * 3
                assertEquals((p.x + s.centreX).toFloat(), ground.positions[v], 1e-4f)
                assertEquals((p.y + s.groundY + s.terrain.at(p.x + s.centreX, p.z + s.centreZ)).toFloat(), ground.positions[v + 1], 1e-4f)
            }
            val low = (0 until brow.size).minOf { brow.rows.last()[it].y }
            assertTrue(low > -0.7)
        }
        val plot = plots(scene)[4]
        val a = SceneryShapes.base(Brow.of(plot))
        repeat(4) { Brow.of(Plot(PlotShape.ROUND, 12.0 + it, 12.0, 12.0, 12.0)) }
        val b = SceneryShapes.base(Brow.of(plot))
        for (i in a.indices) assertArrayEquals(a[i].positions, b[i].positions, 0f)
    }
}
