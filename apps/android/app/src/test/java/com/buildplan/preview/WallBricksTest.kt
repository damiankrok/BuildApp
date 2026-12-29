package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.ConstructionView
import com.buildplan.preview.progress.StageProjection
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.TangentFrames
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteOrder
import kotlin.math.*

/** The walls as the single blocks they are laid of, for every kind of house the app opens. */
class WallBricksTest {
    private val keys = listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "demo", OpeningMotionTest.SHOWCASE, "aurora-v35421", "werbenach-v3630", "ballina-v35418", "alaska-host-v35417")

    private class Vertex(val at: Vec3, val normal: Vec3, val middle: Vec3, val laid: Float)

    private fun WallBricks.Wall.read(): List<Vertex> {
        val b = vertices.duplicate().order(ByteOrder.nativeOrder())
        return (0 until vertexCount).map { v ->
            val i = v * WallBricks.Wall.STRIDE
            fun p(o: Int) = Vec3(b.getFloat(i + o).toDouble(), b.getFloat(i + o + 4).toDouble(), b.getFloat(i + o + 8).toDouble())
            Vertex(p(0), TangentFrames.rotate(FloatArray(4) { b.getShort(i + 12 + it * 2) / 32767f }, Vec3(0.0, 0.0, 1.0)), p(20), b.getFloat(i + 32))
        }
    }

    @Test fun everyBlockStandsInItsWallAndLooksOutwards() {
        for (key in keys) {
            val scene = TestScenes.scene(key)
            val bricks = WallBricks.of(scene, StagePlan(scene))
            assertTrue("$key ${bricks.count}", bricks.count in 300..WallBricks.MOST)
            for (w in bricks.walls) {
                val v = w.read()
                val n = w.indices.duplicate().order(ByteOrder.nativeOrder())
                val own = scene.objectById(w.id)!!.bounds
                for (p in v) assertTrue("$key ${w.id} ${p.at}", p.at.x in own.min.x - 0.01..own.max.x + 0.01 && p.at.y in own.min.y - 0.01..own.max.y + 0.01 && p.at.z in own.min.z - 0.01..own.max.z + 0.01)
                for (t in 0 until w.indexCount step 3) {
                    val (a, b, c) = (0..2).map { v[n.getInt((t + it) * 4)] }
                    val face = (b.at - a.at) cross (c.at - a.at)
                    if (face.length < 1e-7) continue
                    assertTrue("$key ${w.id}", face.normalized() dot a.normal > 0.98)
                    // out of its own block: seen from the block's middle every face is turned away
                    assertTrue("$key ${w.id}", ((a.at + b.at + c.at) * (1.0 / 3) - a.middle) dot a.normal > 0)
                }
            }
        }
    }

    /** The blocks take the wall's place exactly: together they are as long and as high as it is, and no window is walled up. */
    @Test fun theBlocksFillTheWallAndLeaveItsOpenings() {
        for (key in keys) {
            val scene = TestScenes.scene(key)
            val plan = StagePlan(scene)
            val bricks = WallBricks.of(scene, plan)
            var walls = 0.0; var laid = 0.0
            for (w in bricks.walls) {
                val f = w.frame
                val blocks = WallBricks.blocks(scene.objectById(w.id)!!, f)
                assertEquals(w.count, blocks.size)
                laid += blocks.sumOf { (it.to - it.from) * ((it.top0 + it.top1) / 2 - it.y0) }
                walls += face(scene, w)
                for (b in blocks) for (o in f.openings) {
                    val across = min(b.to, o.to) - max(b.from, o.from); val up = min(max(b.top0, b.top1), o.head) - max(b.y0, o.sill)
                    assertFalse("$key ${w.id} $o", across > 0.03 && up > 0.03)
                }
            }
            assertEquals("$key: $laid of $walls m²", 1.0, laid / walls, 0.06)
        }
    }

    /** 1433: over a window lies one lintel from bearing to bearing, and no block is laid in it. */
    @Test fun overAnOpeningLiesOneLintel() {
        for (key in keys) {
            val scene = TestScenes.scene(key)
            var over = 0
            for (w in WallBricks.of(scene, StagePlan(scene)).walls) {
                val blocks = WallBricks.blocks(scene.objectById(w.id)!!, w.frame)
                for (l in WallBricks.lintels(w.frame)) {
                    val (u0, u1, v0, v1) = l
                    val within = blocks.filter { min(it.to, u1) - max(it.from, u0) > 0.03 && min(min(it.top0, it.top1), v1) - max(it.y0, v0) > 0.03 }
                    assertTrue("$key ${w.id}: ${within.size} pieces in a lintel", within.size <= 1)
                    if (within.size == 1 && within[0].to - within[0].from > u1 - u0 - 0.01) over++
                }
            }
            assertTrue("$key: $over lintels", over >= 3)
        }
    }

    /** One side of the wall as the model has it, in square metres. */
    private fun face(scene: ModelScene, w: WallBricks.Wall): Double {
        val o = scene.objectById(w.id)!!; val p = o.positions; val f = w.frame
        var sum = 0.0
        for (part in o.parts) for (v in part.first until part.first + part.count - 2 step 3) {
            val (a, b, c) = (0..2).map { Vec3(p[(v + it) * 3].toDouble(), p[(v + it) * 3 + 1].toDouble(), p[(v + it) * 3 + 2].toDouble()) }
            sum += abs(((b - a) cross (c - a)) dot Vec3(-f.dirZ, 0.0, f.dirX)) / 2
        }
        return sum / 2
    }

    @Test fun theyAreLaidFromTheGroundUpInNoMoreThanTheirTime() {
        for (key in keys) {
            val scene = TestScenes.scene(key)
            val bricks = WallBricks.of(scene, StagePlan(scene))
            val all = bricks.walls.flatMap { w -> w.read().distinctBy { it.middle } }
            assertTrue(key, all.maxOf { it.laid } * 1000 + 420 <= WallBricks.DURATION_MS + 1)
            assertTrue(key, bricks.spanMs(bricks.byId.keys) in 1_800..WallBricks.DURATION_MS)
            for (w in bricks.walls) for (column in w.read().distinctBy { it.middle }.groupBy { (it.middle.x * 5).roundToInt() to (it.middle.z * 5).roundToInt() }.values)
                for ((under, over) in column.sortedBy { it.middle.y }.zipWithNext()) if (over.middle.y - under.middle.y > 0.4) assertTrue("$key ${w.id}", over.laid > under.laid)
            assertEquals(0L, bricks.spanMs(emptyList()))
        }
    }

    /** OWNER: "to też nie może za długo trwać taka animacja, teraz jest w miarę ok". */
    @Test fun theWholeBuildIsNoLongerThanItWas() {
        for (key in keys) {
            val scene = TestScenes.scene(key)
            val bricks = WallBricks.of(scene, StagePlan(scene))
            val projection = StageProjection(scene)
            val steps = Entrance.through(ConstructionStageKey.entries.filter { projection.hasGeometry(it) }.mapNotNull { projection.visibleIds(ConstructionView.AtStage(it)) }, null)
            val geometry = scene.objects.filter { it.hasGeometry }.map { it.id }.toSet()
            val added = steps.mapIndexed { i, s -> if (i == 0) s else s - steps[i - 1] }
            val before = Entrance.schedule(added.map { a -> a.count { it in geometry } })
            val now = Entrance.schedule(added.map { a -> a.count { it in geometry } }, added.map { bricks.spanMs(it) })
            println("$key ${bricks.count} blocks in ${bricks.walls.size} walls, stages ${added.map { a -> a.size }}: ${before.last()} ms before, ${now.last()} ms now ${now.toList()}")
            assertTrue("$key", now.last() <= Entrance.BUILD_MAX_MS)
            assertTrue("$key", now.last() - before.last() <= 1_100)
            for ((i, a) in added.withIndex()) assertTrue("$key stage $i", now[i + 1] - now[i] >= bricks.spanMs(a))
        }
    }

    @Test fun whatHangsOnAWallWaitsForIt() {
        val scene = TestScenes.scene("marcowki-c-v35501")
        val plan = StagePlan(scene)
        val bricks = WallBricks.of(scene, plan)
        assertTrue(bricks.walls.isNotEmpty() && plan.reveals.isNotEmpty())
        for ((opening, wall) in plan.reveals) if (wall in bricks.byId) assertTrue(opening in bricks.hidden(setOf(wall)))
        assertTrue(bricks.hidden(emptySet()).isEmpty())
        // the frames round the gables are cast, not laid
        for (w in bricks.walls) assertTrue(scene.objectById(w.id)!!.parts.none { plan.of(scene.objectById(w.id)!!, it)?.kind == StagePlan.Kind.CAST })
    }
}
