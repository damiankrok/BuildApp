package com.buildplan.preview

import com.buildplan.preview.costs.*
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.progress.BuildPhase
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.progress.StageProjection
import com.buildplan.preview.scene.TangentFrames
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import kotlin.math.*

/** The poured floors, the concrete under the roof, the example build, the chronicle and the solid statistics (1425). */
class Version1425Test {
    private val keys = listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "demo", OpeningMotionTest.SHOWCASE, "aurora-v35421", "werbenach-v3630", "ballina-v35418", "alaska-host-v35417")
    private val marcowki = TestScenes.scene("marcowki-c-v35501")
    private val choices = CostTargetChoices.of(null, emptyList(), CostPlan.of(FloorPlans.of(marcowki), null))
    private val today = LocalDate.of(2026, 12, 25)
    private fun sample() = SampleBuild.book(HouseId.of(marcowki)!!, CurrencyCode.PLN, choices, today)
    private fun slabs(key: String) = TestScenes.scene(key).let { s -> val f = WallFrame.all(s); s.objects.mapNotNull { o -> RoofSlab.of(o, s, f)?.let { o.id to it } }.toMap() }

    @Test fun aFloorIsCarriedAndPouredBeforeTheWallsOnIt() {
        val floors = FloorCast.all(marcowki)
        // OWNER (1443): only the floor over a storey is boarded; nothing is laid over the foundations before their slab
        val f = floors.single()
        assertTrue(f.foot < f.underside - 1.2)
        assertTrue(f.props!!.bounds.min.y >= f.foot - 0.01 && f.props!!.bounds.max.y <= f.underside)
        assertTrue(f.steel!!.bounds.min.y > f.underside && f.steel!!.bounds.max.y < f.top)
        val over = StageProjection(marcowki).overFloor
        assertTrue(over.isNotEmpty() && f.id !in over)
        val steps = listOf(setOf("wall") + over, setOf("wall", f.id) + over)
        val split = FloorCast.between(floors, over, steps)
        assertEquals(listOf(setOf("wall"), setOf("wall", f.id), setOf("wall", f.id) + over), split)
        assertNull(FloorCast.Frame.at(FloorCast.STRUCK_MS, kept = false))
        assertEquals(FloorCast.Frame.STANDING, FloorCast.Frame.at(FloorCast.STRUCK_MS, kept = true))
        // OWNER (1433): the reinforcement is there, whole, before the concrete
        val before = FloorCast.Frame.at(FloorCast.POUR_MS - 100, kept = false)!!
        assertEquals(1f, before.steel, 0f); assertEquals(0f, before.slab, 0f)
        // … made up beforehand, and thick enough to be seen
        assertEquals(0f, f.steel!!.seconds.coerceAtLeast(0f), 0f)
        // struck, the boards go down and never come back up through the concrete
        val struck = (FloorCast.POURED_MS until FloorCast.STRUCK_MS step 20).map { FloorCast.Frame.at(it, kept = false)!! }
        assertTrue(struck.all { it.boards == 1f && it.props == 1f })
        assertEquals(struck.map { it.stands }.sortedDescending(), struck.map { it.stands })
        assertTrue(struck.last().stands < 0.05f)
        // the floors of the rooms upstairs lie on that slab: they are not there before it
        val rooms = marcowki.objects.filter { it.kind == "room" && it.hasGeometry }
        assertTrue(rooms.any { it.id in over } && rooms.any { it.id !in over })
        for (r in rooms) assertEquals(r.id, r.bounds.center.y > f.underside, r.id in over)
    }

    @Test fun theConcreteUnderARoofStaysUnderItAndOverTheRooms() {
        for (key in keys) {
            val scene = TestScenes.scene(key)
            for ((id, slab) in slabs(key)) {
                val roof = scene.objectById(id)!!.bounds
                val works = FloorCast.underRoofs(mapOf(id to slab)).single()
                for (m in listOfNotNull(works.upper, works.under)) {
                    val b = m.bounds
                    assertTrue("$key $id $b $roof", b.min.x >= roof.min.x - 0.05 && b.max.x <= roof.max.x + 0.05 && b.min.z >= roof.min.z - 0.05 && b.max.z <= roof.max.z + 0.05 && b.max.y <= roof.max.y)
                    val n = m.triangles.duplicate().order(ByteOrder.nativeOrder()); val v = m.vertices.duplicate().order(ByteOrder.nativeOrder())
                    for (t in 0 until m.indexCount step 3) {
                        val at = (0..2).map { n.getInt((t + it) * 4) }
                        val (a, c, d) = at.map { Vec3(m.positions[it * 3].toDouble(), m.positions[it * 3 + 1].toDouble(), m.positions[it * 3 + 2].toDouble()) }
                        val face = (c - a) cross (d - a)
                        if (face.length < 1e-4) continue
                        val o = at[0] * BuildSite.Mesh.STRIDE + 12
                        val told = TangentFrames.rotate(FloatArray(4) { v.getShort(o + it * 2) / 32767f }, Vec3(0.0, 0.0, 1.0))
                        assertTrue("$key $id", face.normalized() dot told > 0.95)
                    }
                }
                if (!slab.ceiling.isInfinite()) {
                    assertTrue(slab.ceiling >= slab.floor + RoofSlab.ROOM - 1e-6)
                    assertTrue("$key ${slab.levelArea} ${slab.area} ${slab.ceiling} ${slab.floor}", slab.levelArea > 0.0 && slab.levelArea <= slab.area + 1e-6)
                }
            }
        }
    }

    @Test fun marcowkiHasAnAtticOverItsUpperStorey() {
        val slab = slabs("marcowki-c-v35501").values.single()
        // Its level part passes over every window of the gables, and leaves the roof windows and the chimneys free.
        val heads = marcowki.objects.filter { it.kind == "opening" && it.bounds.min.y > 3.0 }.maxOf { it.bounds.max.y }
        assertTrue(slab.ceiling > heads)
        assertTrue("${slab.levelArea}", slab.levelArea in 25.0..45.0)
    }

    @Test fun aFlatRoofGetsNoSlabOfItsOwn() = assertTrue("roof-attached-0" !in slabs("marcowki-c-v35501"))

    @Test fun theExampleIsAWholeBuildInTheOrderOfABuild() {
        val chronicle = Chronicle.of(sample(), choices)!!
        assertEquals(SampleBuild.MONTHS, chronicle.months.size)
        assertEquals(sample().total, chronicle.months.last().total)
        val phases = chronicle.months.mapNotNull { it.evidence.structure }
        assertEquals("the house never shrinks", phases.sorted(), phases)
        for (p in listOf(BuildPhase.FLOOR_SLAB, BuildPhase.JOINERY)) assertTrue("$p", p in phases)
        assertTrue("nothing is dated tomorrow", sample().costs.all { it.date <= today })
        // A bill for the concrete under the roof builds just that.
        val bill = sample().costs.single { it.name.startsWith("Strop pod dachem") }
        assertEquals(BuildPhase.ROOF_SLAB, BuildCosts.evidence(bill, choices).structure)
    }

    @Test fun oneMonthTellsNoStoryAndAnAdvanceBuildsNothing() {
        assertNull(Chronicle.of(sample().copy(costs = emptyList()), choices))
        val one = sample().costs.first()
        assertFalse(Chronicle.of(sample().copy(costs = listOf(one)), choices)!!.worth)
        val advance = sample().costs.single { it.name.startsWith("Zaliczka") }
        assertNull(BuildCosts.evidence(advance, choices).structure)
    }

    @Test fun blocksKeepTheMeasureOfTheMoney() {
        val h = SpendingForm.heights(listOf(100.0, 400.0, 200.0))
        assertEquals(SpendingForm.TALLEST, h[1], 1e-9)
        assertEquals(h[0] * 4, h[1], 1e-9)
        assertEquals(h[0] * 2, h[2], 1e-9)
        assertEquals(listOf(0.0, 0.0), SpendingForm.heights(listOf(0.0, 0.0)))
    }

    private class Solid(val at: List<Vec3>, val normal: List<Vec3>)
    private fun read(b: ByteBuffer, count: Int): Solid {
        val v = b.duplicate().order(ByteOrder.nativeOrder())
        return Solid((0 until count).map { Vec3(v.getFloat(it * 20).toDouble(), v.getFloat(it * 20 + 4).toDouble(), v.getFloat(it * 20 + 8).toDouble()) },
            (0 until count).map { i -> TangentFrames.rotate(FloatArray(4) { v.getShort(i * 20 + 12 + it * 2) / 32767f }, Vec3(0.0, 0.0, 1.0)) })
    }

    @Test fun theRingsSectorsAreOfOneHeightAndLookOutwards() {
        for ((from, turns) in listOf(0.0 to 0.3, 0.3 to 0.02, 0.4 to 1.0, 0.95 to 0.5)) {
            val w = SolidWriter(SectorSolid.VERTICES); SectorSolid.write(w, 2.0, from, turns, turns == 1.0)
            val s = read(w.done(), SectorSolid.VERTICES)
            assertEquals(2.0 * SpendingForm.HEIGHT, s.at.maxOf { it.y }, 1e-5)
            assertTrue(s.at.all { hypot(it.x, it.z) in 2.0 * SpendingForm.INNER - 1e-4..2.0 + 1e-4 })
            val n = SectorSolid.indices().duplicate().order(ByteOrder.nativeOrder())
            for (t in 0 until SectorSolid.INDICES step 3) {
                val (a, b, c) = (0..2).map { n.getInt((t + it) * 4) }
                val face = (s.at[b] - s.at[a]) cross (s.at[c] - s.at[a])
                if (face.length > 1e-6) assertTrue("$from $turns $t", face.normalized() dot s.normal[a] > 0.8)
            }
        }
    }

    @Test fun aRoomsBlockStandsInsideItsRoom() {
        for (r in choices.plan.regions) {
            val b = RoomBlock(r.id, r.region, 0.0)
            val s = read(b.vertices, b.vertexCount)
            assertTrue(s.at.all { it.x in b.minX - 0.2..b.maxX + 0.2 && it.z in b.minZ - 0.2..b.maxZ + 0.2 && it.y in 0.0..1.0 })
            assertTrue(s.normal.any { it.y > 0.99 })
        }
    }
}
