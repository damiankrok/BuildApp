package com.buildplan.preview

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.progress.*
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.TangentFrames
import com.buildplan.preview.scene.Visibility
import com.buildplan.preview.scene.VisibilityMode
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** The snow lies where the sky sees a surface, on every kind of house and at every state of its building. */
class SnowCoverTest {
    /** One owner's snow as the card draws it at a depth: the arithmetic of `snow.mat`. */
    private class Drawn(val part: SnowPart, depth: Double) {
        val base = Array(part.vertexCount) { v -> Vec3(f(v, 0), f(v, 4), f(v, 8)) }
        val lies = DoubleArray(part.vertexCount)
        val at = Array(part.vertexCount) { v ->
            val o = v * SnowPart.STRIDE
            val cap = ((part.vertices.get(o + 28).toInt() and 255) / 255.0).let { it * it * SnowBody.WIDE }
            val w = DoubleArray(4) { part.vertices.getShort(o + 20 + it * 2) / 32767.0 * SnowPart.WAY }
            val t = SnowBody.capped(cap, depth)
            lies[v] = w[3] * t
            base[v] + Vec3(w[0] * t, (w[1] + w[3]) * t, w[2] * t)
        }
        private fun f(v: Int, by: Int) = part.vertices.getFloat(v * SnowPart.STRIDE + by).toDouble()

        /** The height of the snow over a place, or null. */
        fun over(x: Double, z: Double, runs: List<SnowPart.Run> = part.runs): Double? {
            var best: Double? = null
            for (r in runs) for (t in r.first until r.first + r.count step 3) height(at[part.indices[t]], at[part.indices[t + 1]], at[part.indices[t + 2]], x, z)?.let { if (it > (best ?: -1e9)) best = it }
            return best
        }
    }

    /** Every triangle of the standing model that is more than a line seen from above. */
    private class Roofs(scene: ModelScene, standing: Set<String>) {
        private val faces = ArrayList<Triple<Vec3, Vec3, Vec3>>()
        private val cells = HashMap<Long, ArrayList<Int>>()
        private fun key(x: Double, z: Double) = floor(x).toLong() shl 32 or (floor(z).toLong() and 0xffffffffL)
        init {
            for (o in scene.objects) if (o.id in standing) for (p in o.parts) if (!p.part.isTranslucent && p.part != GeometryPart.RAILING_POST && p.part != GeometryPart.RAILING_RAIL)
                for (t in p.first until p.first + p.count step 3) {
                    fun q(v: Int) = Vec3(o.positions[v * 3].toDouble(), o.positions[v * 3 + 1].toDouble(), o.positions[v * 3 + 2].toDouble())
                    val a = q(t); val b = q(t + 1); val c = q(t + 2)
                    if (abs((b.x - a.x) * (c.z - a.z) - (b.z - a.z) * (c.x - a.x)) < 1e-6) continue
                    faces += Triple(a, b, c)
                    for (i in floor(minOf(a.x, b.x, c.x)).toInt()..floor(maxOf(a.x, b.x, c.x)).toInt()) for (k in floor(minOf(a.z, b.z, c.z)).toInt()..floor(maxOf(a.z, b.z, c.z)).toInt())
                        cells.getOrPut(key(i + 0.5, k + 0.5)) { ArrayList() } += faces.lastIndex
                }
        }
        fun highest(x: Double, z: Double): Double = cells[key(x, z)].orEmpty().maxOfOrNull { val (a, b, c) = faces[it]; height(a, b, c, x, z) ?: -1e9 } ?: -1e9
    }

    /** OWNER (1422): "okno na jaskółce jest zaśnieżone … przecież od frontu nie ma śniegu, tylko z góry pada". */
    @Test fun noSnowHangsBeforeTheWindowOfADormer() {
        val scene = TestScenes.fixture("h7-dormer-one-roof")
        val cover = SnowCover.of(scene, scene.renderableObjectIds, RoofCover.of(scene, RoofCoverSpec.DEFAULT), null)
        val window = scene.objects.first { it.id == "dormer-a-window" }.bounds
        val front = scene.objects.first { it.id == "dormer-a-front" }.bounds
        val thin = front.size.x < front.size.z
        val c = window.center
        val middle = scene.bounds.center
        val out = if (thin) Vec3(sign(c.x - middle.x), 0.0, 0.0) else Vec3(0.0, 0.0, sign(c.z - middle.z))
        val hung = ArrayList<String>()
        for (depth in listOf(0.03, 0.12, 0.25)) for (i in -4..4) for (k in 0..4) {
            val p = c + (if (thin) Vec3(0.0, 0.0, window.size.z * i / 9) else Vec3(window.size.x * i / 9, 0.0, 0.0)) + Vec3.UP * (window.size.y * (k / 4.0 - 0.3) * 0.7)
            // From just before the glass outwards nothing white is met for as far as the eaves.
            var near = 1e9
            for (part in cover.parts) for (r in part.runs) for (t in r.first until r.first + r.count step 3) {
                val a = part.drawn(part.indices[t], depth); val e = part.drawn(part.indices[t + 1], depth) - a; val f = part.drawn(part.indices[t + 2], depth) - a
                val q = out cross f; val det = e dot q
                if (abs(det) < 1e-12) continue
                val s = p - a; val u = (s dot q) / det; val w = s cross e; val v = (out dot w) / det
                if (u < 0 || v < 0 || u + v > 1) continue
                val far = (f dot w) / det
                if (far > 0) near = min(near, far)
            }
            if (near <= 0.6) hung += "$depth m of snow, $i $k: white $near m before the window at ${p.y - front.min.y} over the foot"
        }
        assertEquals("$window $front", "", hung.joinToString("\n"))
        // On its roof there is snow, and on the roof behind it.
        val snow = Drawn(cover.parts.maxBy { it.vertexCount }, 0.2)
        assertNotNull(snow.over(front.center.x - out.x * 0.7 + (if (thin) 0.0 else front.size.x * 0.25), front.center.z - out.z * 0.7 + (if (thin) front.size.z * 0.25 else 0.0)))
    }

    private companion object {
        fun height(a: Vec3, b: Vec3, c: Vec3, x: Double, z: Double): Double? {
            val d = (b.x - a.x) * (c.z - a.z) - (b.z - a.z) * (c.x - a.x)
            if (abs(d) < 1e-9) return null
            val u = ((x - a.x) * (c.z - a.z) - (z - a.z) * (c.x - a.x)) / d
            val v = ((b.x - a.x) * (z - a.z) - (b.z - a.z) * (x - a.x)) / d
            return if (u < -1e-6 || v < -1e-6 || u + v > 1 + 1e-6) null else a.y + (b.y - a.y) * u + (c.y - a.y) * v
        }

        val HOUSES = listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "werbenach-v3630", "lyon-v35421", "rukoli-v3630", "demo")
    }

    private fun whole(scene: ModelScene, plot: Plot = Plot.preset(scene.bounds)) =
        SnowCover.of(scene, scene.renderableObjectIds, RoofCover.of(scene, RoofCoverSpec.DEFAULT), Garden.build(scene, plot))

    private fun sound(cover: SnowCover, most: Int = 152_000) {
        assertTrue("${cover.triangleCount} triangles", cover.triangleCount in 1_000..most)
        assertTrue("${cover.parts.size} draws", cover.parts.size <= 12)
        for (p in cover.parts) {
            assertEquals(p.indices.size, p.runs.sumOf { it.count })
            assertTrue(p.indices.all { it in 0 until p.vertexCount })
            val d = Drawn(p, SnowBody.USUAL)
            var wrong = 0
            for (v in d.at.indices) {
                assertTrue(d.at[v].isFinite() && d.base[v].isFinite())
                val b = p.bounds
                assertTrue("${d.at[v]} outside $b", d.at[v].x in b.min.x..b.max.x && d.at[v].y in b.min.y..b.max.y && d.at[v].z in b.min.z..b.max.z)
            }
            for (t in p.indices.indices step 3) {
                val (i, j, k) = listOf(p.indices[t], p.indices[t + 1], p.indices[t + 2])
                val n = (d.at[j] - d.at[i]) cross (d.at[k] - d.at[i])
                if (n.length < 1e-6) continue
                val o = i * SnowPart.STRIDE + 12
                val q = FloatArray(4) { p.vertices.getShort(o + it * 2) / 32767f }
                assertEquals(1.0, sqrt(q.sumOf { (it * it).toDouble() }), 0.01)
                if (TangentFrames.rotate(q, Vec3(0.0, 0.0, 1.0)) dot n.normalized() < -0.35) wrong++
            }
            assertTrue("${p.place}: $wrong of ${p.triangleCount} faces look the other way", wrong < p.triangleCount * 0.02)
        }
    }

    @Test fun everyHouseCarriesSnowAPhoneCanDraw() {
        val current = Regex("-v(35421|355\\d\\d|36\\d\\d)$")
        val keys = TestScenes.index.map { it.key }.filter { current.containsMatchIn(it) && "host" !in it } + "demo"
        assertTrue(keys.size > 25)
        for (key in keys) try { sound(whole(TestScenes.scene(key))) } catch (e: AssertionError) { throw AssertionError("$key: ${e.message}", e) }
    }

    @Test fun snowLiesOnlyUnderTheOpenSky() {
        for (key in HOUSES) {
            val scene = TestScenes.scene(key)
            val sky = Roofs(scene, scene.renderableObjectIds)
            for (p in whole(scene).parts) if (p.place == SnowPlace.HOUSE || p.place == SnowPlace.GROUND) {
                val d = Drawn(p, SnowBody.USUAL)
                for (v in d.at.indices step 7) {
                    if (d.lies[v] < 0.135) continue
                    // Nothing within two hands of the place stands open to the sky: then it is under a roof.
                    val above = (-2..2).all { i -> (-2..2).all { k -> sky.highest(d.base[v].x + i * 0.3, d.base[v].z + k * 0.3) > d.base[v].y + 0.4 } }
                    assertFalse("$key: ${d.lies[v]} m of snow under a roof at ${d.base[v]}", above)
                }
            }
        }
    }

    @Test fun roomsOfAFinishedHouseStayDry() {
        for (key in HOUSES) {
            val scene = TestScenes.scene(key)
            val rooms = scene.objects.filter { it.kind == "room" && it.hasGeometry }.map { it.bounds }
            for (p in whole(scene).parts) if (p.place == SnowPlace.HOUSE || p.place == SnowPlace.GROUND) {
                val d = Drawn(p, SnowBody.USUAL)
                for (v in d.at.indices) if (d.lies[v] > 0.02) for (r in rooms) {
                    val b = d.at[v]
                    val inside = b.x in r.min.x + 0.5..r.max.x - 0.5 && b.z in r.min.z + 0.5..r.max.z - 0.5 && b.y in r.max.y..r.max.y + 1.9
                    assertFalse("$key: snow in a room at $b", inside)
                }
            }
        }
    }

    @Test fun everyOpenSlopeIsCovered() {
        for (key in HOUSES) {
            val scene = TestScenes.scene(key)
            val sky = Roofs(scene, scene.renderableObjectIds)
            val snow = whole(scene).parts.filter { it.place == SnowPlace.HOUSE }.map { Drawn(it, SnowBody.USUAL) }
            var asked = 0; var bare = 0
            val random = java.util.Random(5)
            for (o in scene.objects) for (p in o.parts) if (p.part == GeometryPart.ROOF || p.part == GeometryPart.ROOF_PLANE) {
                val mine = snow.map { d -> d to d.part.runs.filter { it.owner == o.id } }
                for (t in p.first until p.first + p.count step 3) {
                    fun q(v: Int) = Vec3(o.positions[v * 3].toDouble(), o.positions[v * 3 + 1].toDouble(), o.positions[v * 3 + 2].toDouble())
                    val a = q(t); val b = q(t + 1); val c = q(t + 2)
                    val n = (b - a) cross (c - a)
                    if (n.y < 0.5 * n.length || n.length < 0.8) continue
                    val u = random.nextDouble() * 0.8 + 0.1; val w = random.nextDouble() * (0.9 - u) + 0.05
                    val at = a + (b - a) * u + (c - a) * w
                    if (sky.highest(at.x, at.z) > at.y + 0.01) continue
                    asked++
                    val h = mine.mapNotNull { (d, runs) -> d.over(at.x, at.z, runs) }.maxOrNull()
                    if (h == null || h < at.y + 0.08) bare++
                }
            }
            assertTrue("$key: $asked places", asked > 0)
            assertTrue("$key: $bare of $asked places bare", bare <= asked * 0.02)
        }
    }

    /** Nobody sees the end of a sheet of snow: it goes under a lip, into a wall or below what it lies on. */
    @Test fun noOpenEdgeCanBeSeen() {
        for (key in HOUSES) {
            val scene = TestScenes.scene(key)
            val boxes = scene.objects.filter { it.hasGeometry }.map { it.bounds.padded(0.12) }
            val plot = Bounds(scene.bounds.min, scene.bounds.max).padded(0.12)
            for (p in whole(scene).parts) if (p.place == SnowPlace.HOUSE || p.place == SnowPlace.GROUND) {
                val d = Drawn(p, SnowBody.USUAL)
                val edges = HashSet<Long>()
                for (t in p.indices.indices step 3) for (e in 0..2) edges += p.indices[t + e].toLong() shl 32 or p.indices[t + (e + 1) % 3].toLong()
                var seen = 0; var ends = 0
                for (e in edges) {
                    val a = (e shr 32).toInt(); val b = e.toInt()
                    if ((b.toLong() shl 32 or a.toLong()) in edges) continue
                    ends++
                    val hidden = listOf(a, b).any { v -> d.lies[v] <= 0.004 || (if (p.place == SnowPlace.GROUND) d.at[v].let { it.x in plot.min.x..plot.max.x && it.z in plot.min.z..plot.max.z }
                        else boxes.any { q -> val x = d.base[v]; x.x in q.min.x..q.max.x && x.z in q.min.z..q.max.z && q.max.y > x.y + 0.1 }) }
                    if (!hidden) seen++
                }
                assertTrue("$key ${p.place} ${p.runs.first().owner}: $seen of $ends ends in sight", seen <= ends * 0.01)
            }
        }
    }

    @Test fun aStraightEaveStaysStraight() {
        val scene = TestScenes.scene("marcowki-c-v35501")
        val roof = scene.objects.filter { it.kind == "roof" }.maxBy { it.bounds.size.x * it.bounds.size.z }
        val part = whole(scene).parts.single { p -> p.runs.any { it.owner == roof.id } }
        val d = Drawn(part, SnowBody.USUAL)
        val along = roof.bounds.size.z > roof.bounds.size.x
        val low = if (along) roof.bounds.min.x else roof.bounds.min.z
        val ends = if (along) roof.bounds.min.z + 0.4..roof.bounds.max.z - 0.4 else roof.bounds.min.x + 0.4..roof.bounds.max.x - 0.4
        // The foot of the lip follows the edge itself; only its outside is uneven.
        val foot = d.base.indices.filter { d.lies[it] < 0 }.map { d.base[it] }.filter { (if (along) it.x else it.z) < low + 0.2 && (if (along) it.z else it.x) in ends }
        assertTrue("${foot.size}", foot.size > 60)
        val off = foot.map { if (along) it.x else it.z }
        val mean = off.average()
        assertTrue("${off.min()}..${off.max()}", off.all { abs(it - mean) < 0.03 })
        assertTrue(abs(mean - low) < 0.1)
        // And the lip hangs a few centimetres over it, unevenly.
        val lip = d.at.indices.filter { d.base[it].let { b -> abs((if (along) b.x else b.z) - mean) < 0.03 && (if (along) b.z else b.x) in ends } }.minOf { if (along) d.at[it].x else d.at[it].z }
        assertTrue("$lip", low - lip in 0.03..0.25)
    }

    @Test fun takingTheRoofOffTakesItsSnowAndLaysNoneInside() {
        for (key in HOUSES) {
            val scene = TestScenes.scene(key)
            val cover = whole(scene)
            val owners = cover.parts.flatMap { p -> p.runs.map { it.owner } }.filter { it.isNotEmpty() }.toSet()
            assertTrue(owners.all { scene.objectById(it) != null })
            val open = Visibility.visibleObjectIds(scene, VisibilityMode.ROOF_OFF)
            val roofs = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.ROOF || it.part == GeometryPart.ROOF_PLANE } }.map { it.id }.toSet()
            assertTrue("$key: roofs carry snow", owners.any { it in roofs })
            assertTrue(roofs.none { it in open })
            assertTrue("$key: a roof laid twice", cover.parts.filter { it.place == SnowPlace.GROUND }.all { p -> p.runs.none { it.owner in roofs } })
            // What is left lies outdoors: no slab of a storey, no stair, no room was ever given any.
            for (id in owners) {
                val o = requireNotNull(scene.objectById(id))
                assertFalse("$key: $id", o.kind == "room" || o.kind == "stair")
            }
            // A finger on the snow is a finger on what it lies on.
            val roof = roofs.mapNotNull { scene.objectById(it) }.maxBy { it.bounds.size.x * it.bounds.size.z }
            val found = cover.parts.filter { it.place == SnowPlace.HOUSE }.mapNotNull { p -> p.ownerAt(roof.bounds.center + Vec3(0.37, 30.0, 0.41), Vec3(0.0, -1.0, 0.0), 0.2) }
            assertTrue("$key: $found", roof.id in found || found.any { it in roofs })
            assertNull(cover.parts.first().ownerAt(roof.bounds.center + Vec3(500.0, 30.0, 0.0), Vec3(0.0, -1.0, 0.0), 0.2))
            // Each draw holds one class of objects, so a view takes away whole draws.
            for (p in cover.parts) if (p.place == SnowPlace.HOUSE) assertEquals(1, p.runs.map { Visibility.classOf(requireNotNull(scene.objectById(it.owner))) }.toSet().size)
        }
    }

    @Test fun aHouseBeingBuiltIsSnowedIn() {
        for (key in listOf("marcowki-c-v35501", "werbenach-v3630", "demo")) {
            val scene = TestScenes.scene(key)
            val garden = Garden.build(scene, Plot.preset(scene.bounds))!!
            val covers = RoofCover.of(scene, RoofCoverSpec.DEFAULT)
            for (phase in BuildPhase.entries) {
                val state = BuildState.of(BuildEvidence(phase))!!
                val standing = StageProjection(scene).standing(state)!!
                val ground = SnowGround(lawn = false, fence = false, pit = state.pitOpen, footings = state.pitOpen && phase >= BuildPhase.FOOTINGS,
                    foundation = state.pitOpen && phase >= BuildPhase.FOUNDATION_WALLS, slab = phase >= BuildPhase.BASE_SLAB && garden.site.slab != null)
                val cover = SnowCover.of(scene, standing, covers, garden, ground)
                try { sound(cover) } catch (e: AssertionError) { throw AssertionError("$key $phase: ${e.message}", e) }
                val pit = cover.parts.filter { it.place == SnowPlace.PIT }.map { Drawn(it, SnowBody.USUAL) }
                assertEquals("$key $phase", state.pitOpen, pit.isNotEmpty())
                if (state.pitOpen) assertTrue(pit.minOf { d -> d.base.minOf { it.y } } < garden.site.floorY + 0.1)
                assertTrue(cover.parts.none { it.place == SnowPlace.FENCE })
                if (phase == BuildPhase.WALLS) {
                    val on = cover.parts.flatMap { it.runs }.filter { it.count > 300 }.mapNotNull { scene.objectById(it.owner)?.kind }.toSet()
                    assertTrue("$key: $on", "wall" in on)
                    if (garden.site.slab == null) assertTrue("$key: $on", "slab" in on)
                }
            }
        }
    }

    @Test fun theGroundEndsAtThePlotWhateverItsShape() {
        val scene = TestScenes.scene("aurora-v35421")
        val line = FenceLine(scene)
        val cut = Plots.step(line, Plot.preset(scene.bounds), 1, 0.5, 9.0)
        for (plot in listOf(Plot.preset(scene.bounds), Plot.preset(scene.bounds, PlotShape.ROUND), cut, Plots.trapezium(line))) {
            val garden = Garden.build(scene, plot)!!
            val cover = SnowCover.of(scene, scene.renderableObjectIds, emptyList(), garden)
            sound(cover)
            val c = scene.bounds.center
            val ground = cover.parts.single { it.place == SnowPlace.GROUND }
            val d = Drawn(ground, SnowBody.USUAL)
            // 1417: to the plot's brow and a lip's width over its roll, a little past the fence.
            val brow = Brow.of(plot)
            val reach = brow.roll.max() + 0.12
            fun ground(x: Double, z: Double) = brow.spans(z).count { it < x } % 2 == 1
            for (p in d.at) assertTrue("$p", ground(p.x - c.x, p.z - c.z) || (0..15).any { ground(p.x - c.x + reach * cos(it * PI / 8), p.z - c.z + reach * sin(it * PI / 8)) })
            for ((i, q) in brow.ring.withIndex()) assertNotNull("$q", (q - brow.out[i] * 0.1).let { d.over(it.x + c.x, it.z + c.z) })
            // It reaches every corner of the lawn.
            for (q in plot.outline(0.35)) assertNotNull("$q", d.over(q.x + c.x, q.z + c.z))
            // On the rail of every bay, whichever way it runs and also where it is mitred to the next side.
            val fence = Drawn(cover.parts.single { it.place == SnowPlace.FENCE }, SnowBody.USUAL)
            for (s in garden.panelSteps) if (s.kind == FenceBuild.Kind.SPAN) {
                val m = (garden.posts[s.index] + garden.posts[(s.index + 1) % garden.posts.size]) * 0.5
                assertNotNull("no snow on the rail at $m", fence.over(m.x, m.z))
            }
            assertEquals(1f, cover.share(c.x + plot.reach(0.0, 0.0, 1.0, 0.0) - 1.0, c.z), 0.4f)
            assertEquals(0f, cover.share(c.x, c.z), 0f)
        }
    }

    @Test fun moreSnowIsNeverShownThinner() {
        var last = 0f
        assertEquals(0f, SnowShown.of(0f), 0f)
        for (cm in 1..600) { val d = SnowShown.of(cm / 10f); assertTrue(d > last); last = d }
        assertEquals(0.06f, SnowShown.of(5f), 0.01f)
        assertEquals(0.20f, SnowShown.of(HouseWeather.USUAL_COVER), 0.01f)
        assertEquals(0.40f, SnowShown.of(HouseWeather.MOST_COVER), 0.015f)
        assertTrue(SnowShown.of(1f) < SnowShown.PATCHY)
        // A rail and a wide roof alike.
        for (cap in listOf(0.08, 0.3, SnowBody.WIDE)) assertTrue((1..40).map { SnowBody.capped(cap, it / 100.0) }.zipWithNext().all { (a, b) -> b > a })
        val scene = TestScenes.demo
        val part = whole(scene).parts.first { it.place == SnowPlace.HOUSE }
        val some = listOf(0.03, 0.1, 0.2, 0.4).map { Drawn(part, it) }
        for (v in some[0].at.indices) if (some[0].lies[v] > 0) assertTrue(some.zipWithNext().all { (a, b) -> b.at[v].y >= a.at[v].y - 1e-9 })
    }

    @Test fun aFallTakesSecondsAndThenRests() {
        val fall = SnowFall()
        var now = 1_000L
        fun until(goal: Float, instant: Boolean = false): Long {
            var took = 0L
            while (true) {
                val before = fall.depth
                val d = fall.step(goal, now, instant)
                assertTrue("$before to $d on the way to $goal", if (goal >= before) d in before..goal + 0.001f else d in goal - 0.001f..before)
                if (fall.resting) return took
                now += 8; took += 8
                assertTrue(took < 9_000)
            }
        }
        val usual = SnowShown.of(20f)
        val whole = until(usual)
        assertTrue("$whole", whole in 3_500..6_500)
        assertEquals(usual, fall.step(usual, now + 10_000, false), 0f)
        val little = until(SnowShown.of(23f))
        assertTrue("$little", little in 700..3_000)
        // Melting goes the same way back, from wherever it is.
        repeat(100) { now += 16; fall.step(0f, now, false) }
        assertTrue(fall.depth < usual && fall.depth > 0f)
        until(0f)
        assertEquals(usual, fall.step(usual, now, true), 0f)
    }

    /** The slider names another depth on every frame of a drag: the snow goes on after it and does not start over each time. */
    @Test fun aDraggedSliderOnlyMovesTheGoal() {
        val fall = SnowFall()
        var now = 0L
        for (q in 1..180) { now += 16; fall.step(SnowShown.of(q / 3f), now, false) }
        assertTrue("${fall.depth}", fall.depth > SnowShown.of(60f) * 0.45f)
    }

    /** The snow has the very fronts the tiles have, and keeps them after the tiles lie still. */
    @Test fun snowTakesTheTilesOwnWaves() {
        val roof = Bounds(Vec3(0.0, 4.0, -14.6), Vec3(7.9, 8.0, 0.0))
        val taps = RoofWaves(); val snow = SnowWaves(); val fronts = FloatArray(SnowWaves.MOST)
        taps.tap(1_000); taps.tap(1_050)
        var now = 1_000L; var both = false
        while (now < 1_000 + 2 * RoofRipple.DURATION_MS) {
            val p = taps.advance(now)
            if (p != RoofRipple.REST) snow.hear("roof", roof, taps.elapsed(now), touched = true)
            snow.step(now); snow.fronts(now, fronts)
            if (p != RoofRipple.REST) {
                assertEquals("roof", snow.roof)
                val mine = fronts.filter { it < SnowWaves.FAR }
                for (tile in listOf(RoofRipple.front(roof, p), taps.front(roof, 1, now)).filter { it < SnowWaves.FAR }) assertTrue("$tile in $mine", mine.any { abs(it - tile) < 0.02f })
                assertTrue(mine.size <= 2)
                both = both || mine.size == 2
            }
            now += 16
        }
        assertTrue(both)
        // Long off the roof they still say how long ago they passed; then the snow is whole and nothing more is drawn for it.
        assertEquals("roof", snow.roof)
        assertTrue(fronts[0] < roof.min.z - 4)
        snow.step(now + SnowWaves.LIFE_MS); assertNull(snow.roof)
        assertEquals((14.6 + RoofRipple.RUN_OVER) / 3.15, snow.speed, 1e-6)
    }

    /** No tile stands higher than the snow carried over it: both arithmetics as the materials have them. */
    @Test fun noTilePokesThroughTheCarriedSnow() {
        val random = java.util.Random(11)
        for (level in listOf(0.98, 0.75, 0.55)) repeat(20_000) {
            val along = random.nextDouble() * 5 - 2.5
            val u = (along + 0.92 * (random.nextDouble() - 0.5)) / (1.1 + 0.34 * random.nextDouble())
            val crest = if (abs(u) < 1) 0.5 + 0.5 * cos(PI * u) else 0.0
            val tile = (crest * RoofRipple.HEIGHT * (0.57 + 0.91 * random.nextDouble()) + 0.15 * sin(crest * 0.63) * 0.6) / level
            val reach = ((abs(along) - 0.46) / 1.44).coerceIn(0.0, 1.0)
            val snow = (0.5 + 0.5 * cos(PI * reach)) * SnowWaves.HIGHEST / level
            assertTrue("$along: a tile $tile over the snow at $snow", snow + 0.05 >= tile)
        }
    }

    /** A centimetre more or less is the snow's own matter; only whether any lies there changes the light. */
    @Test fun aDeeperCoverIsNoOtherMood() {
        val some = HouseWeather(cover = 12f)
        assertEquals(some.mood, some.copy(cover = 13f, fall = 0.9f).mood)
        assertNotEquals(some.mood, some.copy(cover = 0f).mood)
    }
}
