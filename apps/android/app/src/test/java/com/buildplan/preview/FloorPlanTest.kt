package com.buildplan.preview

import com.buildplan.preview.costs.CostPlan
import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.PlanBounds
import com.buildplan.preview.costs.PlanHit
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.costs.PlanRegion
import com.buildplan.preview.costs.PlanSegment
import com.buildplan.preview.costs.RegionName
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.RoomRegions
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.RoomTable
import com.buildplan.preview.costs.TableRoom
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * K1.5: the plan the owner picks rooms on is drawn from the shipped scenes' own triangles, and its regions are named
 * from the page's room table only where the evidence allows. Every geometric expectation is read from the bundle
 * itself (the room's stated floor area, its own outline); the room-table expectations are the shipped table's.
 */
class FloorPlanTest {
    private val shipped = TestScenes.index.filter { it.showcase != null }.map { it.key }

    private fun planOf(key: String): CostPlan =
        CostPlan.of(FloorPlans.of(TestScenes.scene(key)), RoomTable.of(TestScenes.index.first { it.key == key }.roomTable))

    @Test
    fun `every shipped house has a plan — its storeys, walls cut at the plan height, exterior walls closed`() {
        assertEquals(6, shipped.size)
        for (key in shipped) {
            val plans = FloorPlans.of(TestScenes.scene(key))
            assertTrue("$key has a plan", plans.isNotEmpty())
            for (s in plans) {
                assertTrue("$key ${s.levelId} has exterior walls", s.exteriorWalls.isNotEmpty())
                assertTrue("$key ${s.levelId} wall outlines are closed rings", s.walls.all { w -> w.loops.all { it.size >= 3 } })
                assertTrue("$key ${s.levelId} bounds", !s.bounds.isEmpty && s.bounds.width > 3.0 && s.bounds.depth > 3.0)
            }
        }
    }

    @Test
    fun `a door through a wall is a gap in the plan`() {
        for (key in shipped) {
            val scene = TestScenes.scene(key)
            for (s in FloorPlans.of(scene)) {
                val doors = scene.objects.count { it.kind == "door" && it.levelId == s.levelId && it.parts.any { p -> p.part == GeometryPart.DOOR_LEAF } }
                if (doors == 0) continue
                assertTrue("$key ${s.levelId}: a wall with a door is cut into two pieces", s.walls.any { it.loops.size >= 2 })
            }
        }
    }

    @Test
    fun `a region is a room object's floor, with the area the scene states for it`() {
        for (key in shipped) {
            val scene = TestScenes.scene(key)
            val plans = FloorPlans.of(scene)
            val rooms = scene.objects.filter { o -> o.kind == "room" && o.parts.any { it.part == GeometryPart.ROOM_FLOOR } }
            assertEquals("$key: one region per room floor", rooms.map { it.id }.sorted(), plans.flatMap { s -> s.regions.map { it.id } }.sorted())
            for (s in plans) for (r in s.regions) {
                val stated = scene.objectById(r.id)?.metadata?.facts?.firstOrNull { it.label == "Floor area" }?.value?.removeSuffix(" m²")?.toDouble()
                if (stated != null) assertEquals("$key ${r.id} area", stated, r.areaM2, 0.02)
                assertEquals("$key ${r.id}: its name is written inside it", PlanHit.Region(r.id), s.hit(r.labelAt, 0.0))
                assertTrue("$key ${r.id} has an outline", r.edges.isNotEmpty() && r.perimeterM > 0.0)
            }
        }
    }

    @Test
    fun `a touch on an exterior wall is the storey, inside a room the room, far outside nothing`() {
        for (key in shipped) for (s in FloorPlans.of(TestScenes.scene(key))) {
            val wall = s.exteriorWalls.first { w -> w.loops.any { it.size >= 4 } }
            // the middle of a wall piece's long side, nudged inwards by a hair: inside the wall's own section
            val ring = wall.loops.first { it.size >= 4 }
            val longest = ring.indices.map { i -> PlanSegment(ring[i], ring[(i + 1) % ring.size]) }.maxBy { it.length }
            val mid = PlanPoint((longest.a.x + longest.b.x) / 2, (longest.a.z + longest.b.z) / 2)
            val probe = listOf(-0.02, 0.02).flatMap { d -> listOf(PlanPoint(mid.x + d, mid.z), PlanPoint(mid.x, mid.z + d)) }.first { wall.contains(it) }
            assertEquals("$key ${s.levelId}", PlanHit.Storey, s.hit(probe, 0.0))
            assertNull("$key ${s.levelId}", s.hit(PlanPoint(s.bounds.maxX + 5.0, s.bounds.maxZ + 5.0), 0.5))
        }
    }

    @Test
    fun `houses without a room table — regions named by nothing, storeys by the scene's levels`() {
        for (key in shipped) {
            if (TestScenes.index.first { it.key == key }.roomTable != null) continue
            val plan = planOf(key)
            assertTrue(plan.regions.all { it.name == RegionName.Unnamed && it.tableKeys.isEmpty() })
            assertTrue(plan.storeys.all { plan.storeyKeyOf(it.levelId) == "LEVEL#${it.levelIndex}" })
        }
    }

    @Test
    fun `three shipped houses have no rooms in the model — the plan is the outline, the storey still pickable`() {
        val roomless = shipped.filter { planOf(it).regions.isEmpty() }
        assertEquals(3, roomless.size)
        for (key in roomless) assertTrue(planOf(key).storeys.single().exteriorWalls.isNotEmpty())
    }

    @Test
    fun `the showcase's ground storey is named without doubt, the open plan as its rows, the attic only by name`() {
        val key = TestScenes.index.single { it.roomTable != null }.key
        val plan = planOf(key)
        val ground = plan.storeys.first()
        val attic = plan.storeys.last()
        assertEquals("GROUND", plan.storeyKeyOf(ground.levelId))
        assertEquals("ATTIC", plan.storeyKeyOf(attic.levelId))
        val groundNames = plan.regionsOn(ground.levelId).map { it.name }
        assertTrue("every ground region named: $groundNames", groundNames.all { it is RegionName.Table })
        // all nine ground rows, each in exactly one region
        val groundKeys = groundNames.flatMap { (it as RegionName.Table).keys }
        assertEquals((1..9).map { "GROUND#$it" }.sorted(), groundKeys.sorted())
        // one region is the page's open plan: several rows whose areas sum to its floor
        val open = plan.regionsOn(ground.levelId).single { it.tableKeys.size > 1 }
        val table = requireNotNull(plan.table)
        assertEquals(open.region.areaM2, open.tableKeys.sumOf { k -> table.room(k)!!.areaM2 }, RoomRegions.toleranceOf(open.region))
        assertTrue("GROUND#4" in open.tableKeys)
        // the attic: the page's net areas are not the model's floor (sloping roof), so only the model's own names match
        val atticRegions = plan.regionsOn(attic.levelId)
        for (r in atticRegions) {
            when (r.name) {
                is RegionName.Table -> assertTrue("${r.id} named by its usage", r.region.usage != null && table.room(r.tableKeys.single())!!.label.equals(r.region.usage, ignoreCase = true))
                RegionName.Unnamed -> assertNull(r.region.usage)
                is RegionName.Ambiguous -> Unit
            }
        }
        assertTrue(atticRegions.any { it.name == RegionName.Unnamed })
        assertTrue(!RoomRegions.matchStorey(attic.regions, table.rooms.filter { it.storey == "ATTIC" }).areasComparable)
        // no row is used by two regions anywhere
        val used = plan.regions.flatMap { it.tableKeys }
        assertEquals(used.toSet().size, used.size)
    }

    @Test
    fun `a K1 share saved by its table key finds its region, one that matches no region stays as it was`() {
        val key = TestScenes.index.single { it.roomTable != null }.key
        val plan = planOf(key)
        val open = plan.regions.single { "GROUND#4" in it.tableKeys }
        assertEquals(open.id, plan.resolve(RoomRef.table("GROUND#4"))?.id)
        // ATTIC#2 is in no region without doubt: kept, shown under the table's name
        assertNull(plan.resolve(RoomRef.table("ATTIC#2")))
        // two K1 rooms of one open plan become that region once, their shares joined
        val shares = listOf(RoomShare(RoomRef.table("GROUND#4"), 5_000), RoomShare(RoomRef.table("GROUND#2"), 2_000), RoomShare(RoomRef.table("ATTIC#2"), 3_000))
        val resolved = plan.resolveShares(shares)
        assertEquals(listOf(open.ref to 7_000, RoomRef.table("ATTIC#2") to 3_000), resolved.map { it.room to it.basisPoints })
        // a region id the model no longer has, with its keys: found again by the keys
        assertEquals(open.id, plan.resolve(RoomRef("main-room-gone", open.tableKeys))?.id)
        assertNull(plan.resolve(RoomRef("main-room-gone", emptyList())))
    }

    // ---- the matcher on regions made here (rectangles), so each rule is seen on its own ----

    private fun rect(id: String, w: Double, d: Double, usage: String? = null): PlanRegion {
        val tris = doubleArrayOf(0.0, 0.0, w, 0.0, w, d, 0.0, 0.0, w, d, 0.0, d)
        val c = listOf(PlanPoint(0.0, 0.0), PlanPoint(w, 0.0), PlanPoint(w, d), PlanPoint(0.0, d))
        val edges = c.indices.map { PlanSegment(c[it], c[(it + 1) % 4]) }
        return PlanRegion(id, "lvl-0", tris, edges, w * d, usage, PlanPoint(w / 2, d / 2), PlanBounds(0.0, 0.0, w, d))
    }

    private fun row(i: Int, label: String, area: Double) = TableRoom("GROUND#$i", "GROUND", i, label, area)

    @Test
    fun `two rows that both fit stay two readings, never the closer one`() {
        val names = RoomRegions.match(listOf(rect("a", 3.0, 3.06)), listOf(row(1, "Hol", 9.18), row(2, "Pokój", 9.20)))
        assertEquals(RegionName.Ambiguous(listOf(listOf("GROUND#1"), listOf("GROUND#2"))), names["a"])
    }

    @Test
    fun `a row taken without doubt is not a candidate elsewhere`() {
        // b fits only Pokój (by its name); a then has only Hol left
        val names = RoomRegions.match(listOf(rect("a", 3.0, 3.06), rect("b", 3.0, 3.06, usage = "Pokój")), listOf(row(1, "Hol", 9.18), row(2, "Pokój", 9.20)))
        assertEquals(RegionName.Table(listOf("GROUND#1")), names["a"])
        assertEquals(RegionName.Table(listOf("GROUND#2")), names["b"])
    }

    @Test
    fun `one region the page divides is read as the rows whose areas sum to it`() {
        val names = RoomRegions.match(listOf(rect("open", 6.0, 6.5)), listOf(row(1, "Kuchnia", 9.6), row(2, "Salon", 29.5), row(3, "Garaż", 24.1)))
        assertEquals(RegionName.Table(listOf("GROUND#1", "GROUND#2")), names["open"])
    }

    @Test
    fun `a region nothing fits is unnamed`() {
        val names = RoomRegions.match(listOf(rect("x", 2.0, 2.0)), listOf(row(1, "Salon", 29.5)))
        assertEquals(RegionName.Unnamed, names["x"])
    }

    @Test
    fun `where the rows confirmed by name are off by more than the tolerance, areas match nothing`() {
        // the named rooms' page areas are ~18 % under the model's floor: a sum that fits elsewhere is a coincidence
        val regions = listOf(rect("bath", 2.5, 3.0, usage = "Łazienka"), rect("hall", 2.5, 3.0, usage = "Korytarz"), rect("x", 3.0, 3.0))
        val rows = listOf(row(1, "Łazienka", 6.2), row(2, "Korytarz", 6.1), row(3, "Pokój", 9.0))
        val outcome = RoomRegions.matchStorey(regions, rows)
        assertEquals(RegionName.Table(listOf("GROUND#1")), outcome.names["bath"])
        assertEquals(RegionName.Table(listOf("GROUND#2")), outcome.names["hall"])
        assertEquals(RegionName.Unnamed, outcome.names["x"])
        assertTrue(!outcome.areasComparable)
    }

    @Test
    fun `two regions both sure of one row are neither`() {
        val names = RoomRegions.match(listOf(rect("a", 3.0, 3.0), rect("b", 3.0, 3.0)), listOf(row(1, "Pokój", 9.0)))
        assertTrue(names["a"] is RegionName.Ambiguous || names["a"] == RegionName.Unnamed)
        assertTrue(names["a"] !is RegionName.Table && names["b"] !is RegionName.Table)
    }
}
