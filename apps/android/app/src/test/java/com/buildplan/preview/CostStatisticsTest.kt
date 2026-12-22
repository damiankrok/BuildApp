package com.buildplan.preview

import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.Projection
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.Breakdown
import com.buildplan.preview.costs.Place
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.ui.CostDraft
import com.buildplan.preview.ui.StatisticsFocus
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
        assertEquals(mapOf("outside" to Money.pln(9)), stats.yard().allocations)
        assertEquals("the yard is in the whole too", Money.pln(13_010), stats.spending().total)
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

    @Test
    fun `every place reconciles with the filtered bill portions even when a room is missing`() {
        val room = plan.regions.first()
        val split = CostTarget.Rooms(listOf(RoomShare(room.ref, 5000), RoomShare(RoomRef("removed-id"), 5000)))
        val book = bookOf(
            cost("common", 111, CostTarget.WholeHouse, null),
            cost("outside", 200, CostTarget.Outside, null),
            cost("split", 301, split, Stage.WALLS),
            cost("floor", 401, CostTarget.Storey(room.storeyKey), Stage.WALLS).copy(type = CostType.LABOR),
        )
        val stats = CostStatistics(book, choices)
        val house = stats.spending()
        val floor = stats.spending(storey = room.storeyKey)
        assertEquals(Money.pln(1013), house.total)
        assertEquals(Money.pln(552), floor.total)
        assertEquals(Money.pln(150), house.places.getValue(Place.UNKNOWN).total)
        assertEquals(Money.pln(151), floor.places.getValue(Place.room(room.id)).total)
        assertEquals(Money.pln(401), floor.places.getValue(Place.DIRECT).total)
        for (scope in listOf(house, floor)) {
            assertEquals(scope.total, Money.sum(scope.places.values.map { it.total }, book.currency))
            assertEquals(scope.total, Money.sum(scope.types.values, book.currency))
            for ((place, child) in scope.places) {
                val rows = scope.entries(book, Breakdown.PLACE, place)
                assertEquals(child.total, Money.sum(rows.map { it.amount }, book.currency))
                assertEquals(rows.size, rows.distinctBy { it.cost.id }.size)
            }
        }
        assertEquals(Money.pln(151), floor.entries(book, Breakdown.CATEGORY, "split").single().amount)
        assertEquals(Money.pln(401), house.entries(book, Breakdown.TYPE, "LABOR").single().amount)
        assertEquals(2, house.entries(book, Breakdown.STAGE, "").size)
        assertEquals(4, house.entries(book, Breakdown.STAGE, null).size)
        assertTrue(house.entries(book, Breakdown.PLACE, "removed").isEmpty())
    }

    @Test
    fun `adding from statistics selects exactly the chosen floor or room and round trips through the editor`() {
        val room = plan.regions.first()
        val focus = StatisticsFocus(room.region.levelId, room.id)
        assertEquals(CostTarget.WholeHouse, StatisticsFocus().target(choices))
        assertEquals(CostTarget.Storey(room.storeyKey), focus.parent()?.target(choices))
        assertEquals(null, focus.copy(roomId = "gone").target(choices))
        val draft = CostDraft(null, LocalDate.of(2026, 12, 1), initialTarget = focus.target(choices))
        assertEquals(false, draft.hasChanges)
        assertEquals(CostTarget.Rooms(listOf(RoomShare(room.ref, Shares.FULL))), draft.target)
        draft.chooseCategory(requireNotNull(CostCatalog.builtIn("flooring")))
        draft.amountText = "1240,37"
        val cost = requireNotNull(draft.toCost("new", 1, "Podłoga"))
        val stats = CostStatistics(bookOf(cost), choices)
        assertEquals(Money.pln(124037), stats.spending(room = room.id).total)
        assertEquals(stats.spending().total, stats.spending(room.storeyKey).total)
        val edit = CostDraft(cost, cost.date)
        edit.moreOpen = true
        assertEquals(false, edit.hasChanges)
        edit.note = "zmiana"
        assertTrue(edit.hasChanges)
        edit.note = ""
        assertEquals(false, edit.hasChanges)
        assertEquals(cost, edit.toCost("ignored", 1, "Podłoga"))
    }

    @Test
    fun `plus from a filtered list carries both the scope and the visible filter`() {
        val room = plan.regions.first()
        val focus = StatisticsFocus(room.region.levelId)
        val book = bookOf()
        fun draft(group: Breakdown, key: String) = CostDraft(null, LocalDate.of(2026, 1, 1),
            preset = requireNotNull(focus.preset(choices, book, group, key)))
        val stage = draft(Breakdown.STAGE, "")
        stage.chooseCategory(requireNotNull(CostCatalog.builtIn("roof")))
        assertEquals(null, stage.stage)
        val category = draft(Breakdown.CATEGORY, "roof")
        assertEquals(false, category.hasChanges)
        assertEquals(Stage.ROOF, category.stage)
        assertEquals(CostTarget.Storey(room.storeyKey), category.target)
        assertEquals(CostType.LABOR, draft(Breakdown.TYPE, "LABOR").type)
        assertEquals(listOf(room.ref), (draft(Breakdown.PLACE, Place.room(room.id)).target as CostTarget.Rooms).rooms)
        assertEquals(null, focus.preset(choices, book, Breakdown.PLACE, Place.UNKNOWN))
    }

    @Test
    fun `slider amount matches saved and edited bill down to the last grosz`() {
        val rooms = plan.regionsOn(plan.storeys.first().levelId).take(2)
        val d = CostDraft(null, LocalDate.of(2026, 1, 1))
        d.chooseCategory(requireNotNull(CostCatalog.builtIn("flooring")))
        rooms.forEach { d.toggleRoom(it.ref) }
        d.amountText = "100,01"
        assertEquals(listOf(Money.pln(5001), Money.pln(5000)), d.splitAmounts)
        d.setShareBasisPoints(listOf(2700, 7300))
        val original = requireNotNull(d.toCost("a", 321, "Podłoga"))
        val edit = CostDraft(original, original.date)
        edit.amountText = "295,53"
        val updated = requireNotNull(edit.toCost("other", 444, "Podłoga"))
        val stats = CostStatistics(bookOf(original).update(updated), choices)
        assertEquals(edit.splitAmounts, rooms.map { stats.spending(room = it.id).total })
        assertEquals(Money.pln(29553), stats.spending().total)
        assertEquals(1, stats.book.costs.size)
    }

    private fun bookOf(vararg costs: Cost) = CostBook(requireNotNull(HouseId.of(scene)), costs.toList())

    private fun cost(id: String, cents: Long, target: CostTarget, stage: Stage?) = Cost(
        id, id, Money.pln(cents), LocalDate.of(2026, 1, 1), id, false, target, CostType.OTHER, stage, null, null, 0, 0,
    )

    @Test
    fun `a query intersects storey and room and recognises the model level alias`() {
        val ground = plan.storeys.first()
        val room = plan.regionsOn(ground.levelId).first()
        val bill = cost("floor", 123, CostTarget.Rooms(listOf(RoomShare(room.ref, Shares.FULL))), null)
        val stats = CostStatistics(bookOf(bill), choices)
        val alias = "LEVEL#${ground.levelIndex}"
        assertEquals(bill.amount, stats.spending(alias).total)
        assertEquals(bill.amount, stats.spending(alias, room.id).total)
        assertEquals(bill.amount, stats.spending(room.storeyKey, room.id).total)
        assertEquals(Money.pln(0), stats.spending("ATTIC", room.id).total)
        assertTrue(stats.spending("removed", room.id).allocations.isEmpty())
    }

    @Test
    fun `two historic table rows merged into one room keep their original groszy`() {
        val open = plan.regions.single { "GROUND#4" in it.tableKeys }
        val original = CostTarget.Rooms(listOf(
            RoomShare(RoomRef.table("GROUND#4"), 3000),
            RoomShare(RoomRef.table("GROUND#2"), 3000),
            RoomShare(RoomRef.table("ATTIC#2"), 4000),
        ))
        val bill = cost("invoice", 1, original, null)
        val stats = CostStatistics(bookOf(bill), choices)
        val displayed = plan.resolveTarget(original)
        assertEquals(listOf(6000, 4000), displayed.shares.map { it.basisPoints })
        assertEquals(listOf(Money.pln(0), Money.pln(1)), plan.resolveAmounts(original, bill.amount))
        assertEquals(stats.spending(room = open.id).total, plan.resolveAmounts(original, bill.amount).first())
        assertEquals(stats.spending("ATTIC").total, plan.resolveAmounts(original, bill.amount).last())
    }
}
