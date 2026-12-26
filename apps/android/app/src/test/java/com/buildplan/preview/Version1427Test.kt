package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.TangentFrames
import com.buildplan.preview.scene.Visibility
import com.buildplan.preview.scene.VisibilityMode
import org.junit.Assert.*
import org.junit.Test

/** The lowest storey shown alone ends where it ends, and the paving waves (1427). */
class Version1427Test {
    private val keys = listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "demo", OpeningMotionTest.SHOWCASE, "aurora-v35421", "werbenach-v3630", "ballina-v35418", "alaska-host-v35417")
    private val house = AtticStory.of(TestScenes.scene("marcowki-c-v35501"))

    @Test fun nothingOfTheGroundStoreyRisesOverIt() {
        for (key in keys) {
            val scene = AtticStory.of(TestScenes.scene(key))
            val ground = scene.levels.first { it.id == scene.groundLevelId }.elevation
            val next = scene.levels.map { it.elevation }.filter { it > ground + 1.8 }.minOrNull()
            if (next == null) { assertTrue(scene.objects.all { it.storey == null }); continue }
            val shown = Visibility.visibleObjectIds(scene, VisibilityMode.GROUND_ONLY)
            val roofs = scene.objects.filter { it.id in shown && Visibility.isRoof(it) }
            for (o in scene.objects.filter { it.id in shown && it.hasGeometry && it.kind in setOf("wall", "wallPanel", "surfaceRegion", "linearSolid", "opening", "chimney") }) {
                val s = o.storey
                if (s == null) { assertTrue("$key ${o.id}", o.bounds.max.y < next + 0.5 || roofs.any { it.bounds.max.y > o.bounds.max.y - 0.1 } || o.bounds.min.y > next - 0.5 || o.parts.any { it.part.isTranslucent || it.motion != null }); continue }
                for (i in o.parts.indices) for (v in s.first[i] until s.first[i] + s.count[i]) assertTrue("$key ${o.id}", o.positions[v * 3 + 1] <= next + 1e-3)
            }
        }
        assertTrue(house.objects.count { it.storey != null && it.kind == "chimney" } >= 2)
        assertTrue(house.objects.count { it.storey != null && it.id.contains("gable-frame") } == 2)
    }

    @Test fun whatIsCutIsWholeAgainWithTheRestAndClosedOnTop() {
        val raw = TestScenes.scene("marcowki-c-v35501")
        for (o in house.objects.filter { it.storey != null }) {
            val s = o.storey!!
            assertEquals(raw.objectById(o.id)!!.bounds, o.bounds)
            assertTrue(o.parts.all { it.first + it.count <= s.first.filterIndexed { i, _ -> s.count[i] > 3 }.min() })
            var lid = 0.0
            for (i in o.parts.indices) for (v in s.first[i] until s.first[i] + s.count[i] step 3) {
                val t = (0..2).map { Vec3(o.positions[(v + it) * 3].toDouble(), o.positions[(v + it) * 3 + 1].toDouble(), o.positions[(v + it) * 3 + 2].toDouble()) }
                val n = (t[1] - t[0]) cross (t[2] - t[0])
                if (n.length < 1e-4) continue
                assertTrue(o.id, n.normalized() dot TangentFrames.rotate(FloatArray(4) { o.tangents[v * 4 + it] }, Vec3(0.0, 0.0, 1.0)) > 0.9)
                if (t.all { kotlin.math.abs(it.y - s.at) < 1e-3 } && n.y > 0) lid += n.length / 2
            }
            assertTrue("${o.id} $lid", lid > 0.02)
        }
    }

    @Test fun linesOverTheStoreyGoWithIt() {
        val edges = FeatureEdges.of(house)
        val low = house.objects.filter { it.storey != null }.map { it.id }.toSet()
        val shown = Visibility.visibleObjectIds(house, VisibilityMode.GROUND_ONLY)
        fun top(low: Set<String>) = edges.drawn(shown, EdgeTier.entries.toSet(), null, low).let { d -> (d.merged.flatMap { edges.merged[it].positions.toList() } + d.perObject.flatMap { edges.groups[it].positions.toList() }).filterIndexed { i, _ -> i % 3 == 1 } }
        assertTrue(top(emptySet()).max() > 5)
        val line = top(low)
        assertTrue("${line.max()}", line.max() < 4.2)
    }

    @Test fun aWaveRunsOverTheWholeWayAndLeavesIt() {
        val garden = Garden.build(house, Plot.preset(house.bounds))!!
        val ways = WayRipple.of(house, garden)
        assertEquals(setOf(SnowSweep.PATH, SnowSweep.DRIVE), ways.map { it.id }.toSet())
        val sweep = SnowSweep.of(house, garden)
        for (w in ways) {
            assertTrue(w.durationMs in 800..6000)
            assertTrue(w.place(0) <= -WayRipple.CLEAR_M + 0.36)
            assertTrue((0..w.durationMs step 20).map(w::place).zipWithNext().all { (a, b) -> b > a })
            w.tap(1000); w.tap(1000)
            assertTrue(w.front(1, 1100) == DeckRipple.NONE)
            assertNotNull(w.heard(1000 + w.durationMs / 2))
            assertTrue(w.still(1000 + w.durationMs + 280))
            // The crest is where the snow goes.
            val r = sweep.regions.first { it.id == w.id }
            val t = r.durationMs / 2
            val at = r.front(0.5f)!!
            assertTrue(w.inside(at.x, at.z) > 0)
            assertEquals(0.5, r.at(at.x, at.z), 0.12)
            assertTrue(w.place(t) > 0)
        }
    }

    @Test fun everyPieceMovesAsOne() {
        val garden = Garden.build(house, Plot.preset(house.bounds))!!
        val mesh = garden.scenery.items.first { it.kind == SceneryKind.PATH }.meshes.single()
        val data = WayRipple.slabs(mesh, garden.scenery.path!!)
        val pieces = (0 until data.size / 4).groupBy { data[it * 4 + 3] }
        assertTrue(pieces.size > 3)
        for (p in pieces.values) {
            assertTrue(p.maxOf { data[it * 4 + 1] } - p.minOf { data[it * 4 + 1] } in 0.04f..0.3f)
            assertTrue(p.all { kotlin.math.hypot(data[it * 4], data[it * 4 + 2]) < 0.7f })
        }
        val paving = garden.packed.paving!!.placement!!
        val pavers = (0 until paving.size / 4).groupBy { paving[it * 4 + 3] }
        assertTrue(pavers.size > 60)
        // The stones let into a paver know its number.
        val inlays = garden.packed.inlays!!.placement!!
        assertTrue((0 until inlays.size / 4).all { inlays[it * 4 + 3] in pavers })
    }
}
