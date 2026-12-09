package com.buildplan.preview

import com.buildplan.preview.ui.planRowCells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** K1.10: plans take the width their storey needs, at one scale, and together fill the row. */
class PlanRowCellsTest {
    @Test
    fun narrowerStoreyGetsANarrowerCellAtTheSameScale() {
        val cells = planRowCells(widths = listOf(14f, 9f), depth = 12f, availablePx = 800f, gapPx = 12f, padPx = 8f, maxHeightPx = 2000f)
        val s0 = (cells[0].width - 16f) / 14f
        val s1 = (cells[1].width - 16f) / 9f
        assertEquals(s0, s1, 1e-3f)
        assertEquals(cells[0].height, cells[1].height, 1e-3f)
        // the row is filled: no empty strip beside the narrower storey
        assertEquals(800f, cells.sumOf { it.width.toDouble() }.toFloat() + 12f, 0.5f)
    }

    @Test
    fun proportionalCellsAreLargerThanEqualHalves() {
        val cells = planRowCells(widths = listOf(14f, 9f), depth = 12f, availablePx = 800f, gapPx = 12f, padPx = 8f, maxHeightPx = 2000f)
        val equalScale = ((800f - 12f) / 2f - 16f) / 14f // the old equal cells, both fitted to the house's width
        assertTrue((cells[0].width - 16f) / 14f > equalScale * 1.2f)
    }

    @Test
    fun heightCapLimitsTheScale() {
        val cells = planRowCells(widths = listOf(10f, 10f), depth = 20f, availablePx = 800f, gapPx = 0f, padPx = 0f, maxHeightPx = 300f)
        assertEquals(300f, cells[0].height, 1e-3f)
        assertEquals(150f, cells[0].width, 1e-3f)
    }
}
