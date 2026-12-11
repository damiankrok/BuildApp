package com.buildplan.preview

import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.Projection
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostPlan
import com.buildplan.preview.costs.CostStatistics
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.RoomTable
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.progress.ConstructionStageKey as Stage
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.ui.SpendingPiePosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CostStatisticsTest {
    private val entry = TestScenes.index.single { it.roomTable != null }
    private val scene = TestScenes.scene(entry.key)
    private val table = RoomTable.of(entry.roomTable)
    private val plan = CostPlan.of(FloorPlans.of(scene), table)
    private val choices = CostTargetChoices.of(table, emptyList(), plan)

    @Test
    fun `a legacy split counts exact groszy in rooms and floors without duplicating house money`() {
        val groundRoom = plan.regions.single { "GROUND#4" in it.tableKeys }
        val ground = plan.storeys.first()
        val split = CostTarget.Rooms(listOf(
            RoomShare(RoomRef.table("GROUND#4"), 5_000),
            RoomShare(RoomRef.table("ATTIC#2"), 5_000),
        ))
        val stats = CostStatistics(bookOf(
            cost("split", 10_001, split, Stage.ELECTRICAL),
            cost("walls", 199, CostTarget.Storey("LEVEL#${ground.levelIndex}"), Stage.WALLS),
            cost("outside", 99, CostTarget.Outside, Stage.GARDEN),
        ), choices)

        assertEquals(Money.pln(10_299), stats.spending().total)
        assertEquals(Money.pln(5_001), stats.spending(room = groundRoom.id).total)
        assertEquals(Money.pln(5_200), stats.spending(storey = "GROUND").total)
        assertEquals(Money.pln(5_000), stats.spending(storey = "ATTIC").total)
        assertEquals(Money.pln(5_000), stats.spending(storey = "ATTIC").stages[Stage.ELECTRICAL])
        assertEquals(Money.pln(0), stats.spending(room = "missing").total)
    }

    @Test
    fun `entries group two shares of the same invoice on one floor and update after an edit`() {
        val rooms = plan.regionsOn(plan.storeys.first().levelId).take(2)
        assertEquals(2, rooms.size)
        val target = CostTarget.Rooms(rooms.map { RoomShare(it.ref, 5_000) })
        val invoice = cost("invoice", 13_001, target, Stage.WALLS)
        val book = bookOf(invoice, cost("outside", 9, CostTarget.Outside, null))
        val stats = CostStatistics(book, choices)
        assertEquals(mapOf("invoice" to Money.pln(13_001)), stats.spending(storey = rooms.first().storeyKey).allocations)
        assertEquals(Money.pln(13_001), Money.sum(rooms.map { stats.spending(room = it.id).allocations.getValue("invoice") }, book.currency))
        val moved = book.update(invoice.copy(amount = Money.pln(300), target = CostTarget.WholeHouse, stage = Stage.ROOF))
        val after = CostStatistics(moved, choices)
        assertTrue(after.spending(storey = rooms.first().storeyKey).allocations.isEmpty())
        assertEquals(Money.pln(300), after.spending().stages[Stage.ROOF])
        assertEquals(Money.pln(309), moved.total)
        assertEquals(2, moved.newestFirst.size)
    }

    @Test
    fun `closed shell adds joinery and stage totals exclude unassigned spending`() {
        val stats = CostStatistics(bookOf(
            cost("design", 1_000, CostTarget.WholeHouse, Stage.DESIGN),
            cost("foundation", 2_000, CostTarget.WholeHouse, Stage.FOUNDATIONS),
            cost("roof", 3_000, CostTarget.WholeHouse, Stage.ROOF),
            cost("joinery", 4_000, CostTarget.WholeHouse, Stage.JOINERY),
            cost("misc", 500, CostTarget.WholeHouse, null),
        ), choices).spending()
        assertEquals(Money.pln(10_500), stats.total)
        assertEquals(Money.pln(1_000), stats.design)
        assertEquals(Money.pln(5_000), stats.openShell)
        assertEquals(Money.pln(9_000), stats.closedShell)
        assertEquals(Money.pln(500), stats.stages[null])
    }

    @Test
    fun `tap on a projected room lands back inside its floor even with chrome insets`() {
        val camera = OrbitCamera(scene.bounds)
        val storey = plan.storeys.first()
        val y = scene.levels.first { it.id == storey.levelId }.elevation
        val room = storey.regions.first()
        val original = Vec3(room.labelAt.x, y, room.labelAt.z)
        for (projection in Projection.entries) {
            val pose = camera.home().copy(yawDeg = 0.0, pitchDeg = 87.0, projection = projection)
            val viewport = SceneProjection(camera, pose, 1080, 2340, ContentInsets(top = 300, bottom = 500))
            val pixel = requireNotNull(viewport.project(original))
            val target = requireNotNull(viewport.onPlane(pixel.x, pixel.y, y))
            assertEquals(original.x, target.x, 0.0001)
            assertEquals(original.z, target.z, 0.0001)
        }
    }

    @Test
    fun `the whole house pie lies outside the front of the building`() {
        val position = SpendingPiePosition.beside(scene.bounds)
        assertTrue(position.bounds.min.z > scene.bounds.max.z)
        assertTrue(position.center.y <= scene.bounds.min.y)
    }

    private fun bookOf(vararg costs: Cost) = CostBook(requireNotNull(HouseId.of(scene)), costs.toList())

    private fun cost(id: String, cents: Long, target: CostTarget, stage: Stage?) = Cost(
        id, id, Money.pln(cents), LocalDate.of(2026, 1, 1), id, false, target, CostType.OTHER, stage, null, null, 0, 0,
    )
}
