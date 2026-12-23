package com.buildplan.preview

import com.buildplan.preview.costs.*
import com.buildplan.preview.progress.ConstructionStageKey as Stage
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.ui.CostDraft
import com.buildplan.preview.ui.percentOf
import com.buildplan.preview.ui.roundText
import com.buildplan.preview.ui.shortText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CostBoardTest {
    private val entry = TestScenes.index.single { it.roomTable != null }
    private val table = RoomTable.of(entry.roomTable)
    private val plan = CostPlan.of(FloorPlans.of(TestScenes.scene(entry.key)), table)
    private val choices = CostTargetChoices.of(table, emptyList(), plan)
    private val ground = plan.storeys.first()
    private val floor = plan.storeyKeyOf(ground.levelId)!!
    private val rooms = plan.regionsOn(ground.levelId).take(3)
    private fun one(i: Int) = CostTarget.Rooms(listOf(RoomShare(rooms[i].ref, Shares.FULL)))

    private fun cost(id: String, amount: Long, target: CostTarget, category: String = "walls", stage: Stage? = null, day: String = "2026-03-04") = Cost(
        id, id, Money.pln(amount), LocalDate.parse(day), category, false, target, CostType.MATERIAL, stage, null, null, 1, 1)

    private val book = CostBook(HouseId("house"), listOf(
        cost("wall", 10_001, CostTarget.Rooms(listOf(RoomShare(rooms[0].ref, 5_000), RoomShare(rooms[1].ref, 5_000))), stage = Stage.WALLS),
        cost("paint", 4_000, one(0), "painting", day = "2026-05-01"),
        cost("floor", 7_000, CostTarget.Storey(floor), "painting"),
        cost("house", 900, CostTarget.WholeHouse, "roof", Stage.ROOF),
        cost("yard", 50, CostTarget.Outside, "site_garden"),
    ))
    private val board = CostBoard(CostStatistics(book, choices), choices)
    private val room0 = Place.room(rooms[0].id)

    @Test fun everySideAddsUpToTheWholeLedger() {
        val v = board.view(BoardFilter())
        assertEquals(book.total, v.total)
        for ((side, lines) in v.lines) assertEquals(side.name, book.total, Money.sum(lines.map { it.amount }, book.currency))
        assertEquals(book.newestFirst.map { it.id }, v.entries.map { it.cost.id })
        assertTrue(v.entries.all { it.amount == it.cost.amount })
        assertEquals(listOf("2026-03", "2026-05"), v.lines.getValue(BoardSide.MONTH).map { it.key })
    }

    @Test fun aChoiceNarrowsTheOthersAndLeavesItsOwnSideOpen() {
        val v = board.view(BoardFilter().with(BoardSide.PLACE, room0))
        assertEquals(Money.pln(9_001), v.total)
        assertEquals(setOf("walls", "painting"), v.lines.getValue(BoardSide.CATEGORY).map { it.key }.toSet())
        assertEquals("the other places can still be touched", board.view(BoardFilter()).lines[BoardSide.PLACE], v.lines[BoardSide.PLACE])
        assertEquals("only this room's part of the split bill", Money.pln(5_001), v.entries.single { it.cost.id == "wall" }.amount)
        val both = board.view(BoardFilter().with(BoardSide.PLACE, room0).with(BoardSide.CATEGORY, "painting"))
        assertEquals(listOf("paint"), both.entries.map { it.cost.id })
        assertTrue(BoardFilter().with(BoardSide.PLACE, room0).toggle(BoardSide.PLACE, room0).isEmpty)
        assertEquals(Money.pln(900), board.view(BoardFilter(), among = setOf("house")).total)
    }

    @Test fun aStoreyHoldsItsRoomsAndWhatTheyShare() {
        assertEquals(Money.pln(21_001), board.view(BoardFilter().with(BoardSide.PLACE, Place.floor(floor))).total)
        assertEquals(Money.pln(7_000), board.view(BoardFilter().with(BoardSide.PLACE, CostBoard.own(Place.floor(floor)))).total)
    }

    @Test fun theTableHasEveryRoomAndItsSumsMeet() {
        val t = board.table(BoardSide.CATEGORY, BoardFilter())
        assertEquals(plan.regions.map { Place.room(it.id) }.toSet(), t.rows.mapNotNull { r -> r.place.takeIf { CostBoard.roomOf(it) != null } }.toSet())
        assertEquals(book.total, t.total)
        assertEquals(book.total, Money.sum(t.columns.map { it.amount }, book.currency))
        assertEquals(book.total, Money.sum(t.rows.filter { it.kind != BoardTable.Kind.PART }.map { it.total }, book.currency))
        for (r in t.rows) assertEquals(r.total, Money.sum(r.cells.values, book.currency))
        val storey = t.rows.first { it.place == Place.floor(floor) }
        assertEquals(Money.pln(11_000), storey.cells["painting"])
        assertTrue("an empty room is there too", t.rows.any { it.kind == BoardTable.Kind.PART && it.total.isZero })
    }

    @Test fun aPlaceOnTheBoardIsAPlaceOnTheCard() {
        assertEquals(one(0), board.target(room0))
        assertEquals(CostTarget.Storey(floor), board.target(CostBoard.own(Place.floor(floor))))
        assertEquals(CostTarget.Outside, board.target(Place.OUTSIDE))
        assertEquals(CostTarget.WholeHouse, board.target(null))
        assertNull(board.target(Place.UNKNOWN))
        assertEquals(Money.pln(4_000), board.spentIn(YearMonth.of(2026, 5)))
    }

    @Test fun aRepeatedBillIsNewAndOfToday() {
        val today = LocalDate.of(2026, 12, 24)
        val d = CostDraft(null, today, initialTarget = one(0), repeated = book.cost("wall"))
        val made = d.toCost("new", 99, "x")!!
        assertEquals(listOf("wall", Money.pln(10_001), today, "walls", one(0), Stage.WALLS), listOf(made.name, made.amount, made.date, made.categoryKey, made.target, made.stage))
        assertEquals("new", made.id)
        assertTrue("closing it asks nothing", !d.hasChanges)
    }

    @Test fun habitsComeFirst() {
        assertEquals("painting", CostBook(HouseId("house"), listOf(cost("1", 1, one(0), "painting"), cost("2", 1, one(0), "painting"), cost("3", 1, one(1), "roof"))).frequentCategoryKeys().first())
        assertEquals(1, CostBook(HouseId("house"), listOf(cost("1", 1, one(0)), cost("2", 1, one(0)))).recentTargets().size)
    }

    @Test fun amountsAreShortWhereTheyMustBe() {
        fun zl(v: Long) = Money.pln(v * 100)
        fun plain(s: String) = s.replace('\u00A0', ' ')
        assertEquals(listOf("950", "8,9 tys.", "120 tys.", "1,2 mln"), listOf(zl(950), zl(8_940), zl(120_400), zl(1_200_000)).map { plain(shortText(it)) })
        assertEquals("1 251 zł", plain(roundText(Money.pln(125_050))))
        assertEquals("<1", roundText(Money.pln(20)))
        assertEquals("13", percentOf(zl(13), zl(100)))
        assertEquals("<1", percentOf(zl(1), zl(1000)))
    }
}
