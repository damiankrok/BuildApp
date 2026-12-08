package com.buildplan.preview

import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.ui.CostDraft
import com.buildplan.preview.ui.TargetKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** K1.5: what a tap on the plan does to the entry card's target. */
class CostDraftPlanTest {
    private fun draft() = CostDraft(editing = null, today = LocalDate.of(2026, 12, 8))

    private val kitchen = RoomRef("main-room-0-3", listOf("GROUND#2", "GROUND#3", "GROUND#4"))
    private val attic = RoomRef("main-room-1-0")

    @Test
    fun `a new cost starts on the whole house, a tapped room makes it a rooms cost, rooms of two storeys in one`() {
        val d = draft()
        assertEquals(CostTarget.WholeHouse, d.target)
        d.toggleRoom(kitchen)
        assertEquals(TargetKind.ROOMS, d.targetKind)
        d.toggleRoom(attic)
        assertEquals(listOf(kitchen, attic), (d.target as CostTarget.Rooms).rooms)
        assertEquals(listOf(5_000, 5_000), d.shares.map { it.basisPoints })
    }

    @Test
    fun `tapping the last room again leaves nothing chosen, never quietly the whole house`() {
        val d = draft()
        d.toggleRoom(kitchen)
        d.toggleRoom(kitchen)
        assertEquals(TargetKind.ROOMS, d.targetKind)
        assertNull(d.target)
    }

    @Test
    fun `the exterior walls pick the storey and drop the rooms, tapped again, nothing, a room after a storey replaces it`() {
        val d = draft()
        d.toggleRoom(kitchen)
        d.toggleStorey("GROUND")
        assertEquals(CostTarget.Storey("GROUND"), d.target)
        assertEquals(emptyList<Any>(), d.shares)
        d.toggleStorey("GROUND")
        assertNull(d.target)
        d.toggleStorey("ATTIC")
        d.toggleRoom(attic)
        assertEquals(CostTarget.Rooms(listOf(com.buildplan.preview.costs.RoomShare(attic, 10_000))), d.target)
        assertNull(d.storeyKey)
    }

    @Test
    fun `whole house and outside let the plan's selection go`() {
        val d = draft()
        d.toggleRoom(kitchen)
        d.chooseKind(TargetKind.OUTSIDE)
        assertEquals(CostTarget.Outside, d.target)
        assertEquals(emptyList<Any>(), d.shares)
        d.toggleStorey("GROUND")
        d.chooseKind(TargetKind.HOUSE)
        assertEquals(CostTarget.WholeHouse, d.target)
        assertNull(d.storeyKey)
    }
}
