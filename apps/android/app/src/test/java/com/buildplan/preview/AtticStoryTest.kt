package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.TangentFrames
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** Walls end at the poured ceiling, and a folding stair leads through it (1426). */
class AtticStoryTest {
    private val keys = listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "demo", OpeningMotionTest.SHOWCASE, "aurora-v35421", "werbenach-v3630", "ballina-v35418", "alaska-host-v35417")
    private val raw = TestScenes.scene("marcowki-c-v35501")
    private val house = AtticStory.of(raw)
    private val slab = WallFrame.all(raw).let { f -> raw.objects.firstNotNullOf { RoofSlab.of(it, raw, f) } }
    private fun ModelScene.heights(id: String, first: Int, count: Int) = objectById(id)!!.positions.let { p -> (first until first + count).map { p[it * 3 + 1].toDouble() } }

    @Test fun insideTheHouseNoWallGoesOnOverTheConcrete() {
        val frames = WallFrame.all(raw)
        val inner = raw.objects.filter { it.kind == "wall" && frames[it.id]?.exterior == false && it.bounds.max.y > slab.ceiling + 0.1 }
        assertTrue(inner.size > 5)
        for (w in inner) {
            val now = house.objectById(w.id)!!
            assertEquals(w.id, slab.ceiling + 0.05, now.bounds.max.y, 1e-3)
            assertTrue(now.positions.filterIndexed { i, _ -> i % 3 == 1 }.all { it <= slab.ceiling + 0.051 })
        }
    }

    @Test fun theGablesAreWholeUnderTheRoofAndEndAtTheCeilingWithoutIt() {
        val gables = house.objects.filter { it.standing != null }
        assertTrue(gables.any { it.kind == "wall" })
        for (g in gables) {
            val was = raw.objectById(g.id)!!; val s = g.standing!!
            fun area(o: com.buildplan.preview.scene.SceneObject) = o.parts.sumOf { p -> (p.first until p.first + p.count step 3).sumOf { v -> val t = (0..2).map { Vec3(o.positions[(v + it) * 3].toDouble(), o.positions[(v + it) * 3 + 1].toDouble(), o.positions[(v + it) * 3 + 2].toDouble()) }; ((t[1] - t[0]) cross (t[2] - t[0])).length / 2 } }
            assertEquals("${g.id} keeps its faces", area(was), area(g), 0.01)
            assertEquals(was.bounds, g.bounds)
            for (i in g.parts.indices) {
                assertTrue(s.first[i] >= 0 && s.first[i] + s.count[i] <= g.vertexCount)
                assertTrue(g.id, house.heights(g.id, s.first[i], s.count[i]).all { it <= s.at + 1e-3 })
            }
        }
    }

    @Test fun everyFaceStillLooksTheWayItIsTold() {
        for (key in keys) {
            val scene = AtticStory.of(TestScenes.scene(key))
            for (o in scene.objects.filter { it.standing != null || it.kind == AtticStory.STAIR }) for (v in 0 until o.vertexCount step 3) {
                val t = (0..2).map { Vec3(o.positions[(v + it) * 3].toDouble(), o.positions[(v + it) * 3 + 1].toDouble(), o.positions[(v + it) * 3 + 2].toDouble()) }
                val n = (t[1] - t[0]) cross (t[2] - t[0])
                if (n.length < 1e-4) continue
                // The rim of a coat of paint is lit as the face it belongs to (`Coat`): across it, never against it.
                val paint = o.parts.any { it.part == GeometryPart.SURFACE_REGION && v >= it.first && v < it.first + it.count }
                val lit = TangentFrames.rotate(FloatArray(4) { o.tangents[v * 4 + it] }, Vec3(0.0, 0.0, 1.0))
                if (paint && abs(n.normalized() dot lit) < 0.1) continue
                assertTrue("$key ${o.id}", n.normalized() dot lit > 0.9)
            }
        }
    }

    @Test fun theStairReachesTheFloorOfItsRoomAndFoldsAwayAboveTheCeiling() {
        var stairs = 0
        for (key in keys) {
            val scene = AtticStory.of(TestScenes.scene(key))
            val o = scene.objectById(AtticStory.STAIR_ID) ?: continue
            stairs++
            val floor = scene.levels.first { it.id == o.levelId }.elevation
            val motion = OpeningMotion.of(o)!!
            assertEquals(4, motion.groups.size)
            fun reach(t: Float) = motion.groups.flatMap { g -> val m = g.transformAt(t); g.parts.flatMap { p -> o.parts[p].let { r -> (r.first until r.first + r.count).map { v -> OpeningMotion.apply(m, o.positions[v * 3].toDouble(), o.positions[v * 3 + 1].toDouble(), o.positions[v * 3 + 2].toDouble())[1] } } } }
            assertTrue(key, reach(0f).min() > o.bounds.min.y - 0.01)
            assertEquals("$key stands on the floor", floor, reach(1f).min(), 0.12)
            for (t in listOf(0.2f, 0.4f, 0.6f, 0.8f)) assertTrue("$key $t", reach(t).min() > floor - 0.12)
        }
        assertTrue("$stairs", stairs >= 1)
        assertNotNull(house.objectById(AtticStory.STAIR_ID))
    }

    @Test fun aHouseWithoutAnAtticIsLeftAsItIs() {
        for (key in keys) {
            val scene = TestScenes.scene(key); val now = AtticStory.of(scene)
            val f = WallFrame.all(scene)
            if (scene.objects.none { RoofSlab.of(it, scene, f)?.ceiling?.isInfinite() == false }) assertSame(scene, now)
            else assertEquals(scene.objects.map { it.id }, now.objects.map { it.id } - AtticStory.STAIR_ID)
        }
    }
}
