package com.buildplan.preview

import androidx.compose.ui.graphics.Color
import com.buildplan.preview.camera.ContentFrame
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.costs.Money
import com.buildplan.preview.ui.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class StatisticsLayoutTest {
    @Test
    fun `the camera and projection agree on when a pie needs space`() {
        for (layout in StatisticsLayout.entries) {
            assertEquals(layout == StatisticsLayout.MODEL, layout.projectRing(level = false, room = false))
            assertEquals(false, layout.projectRing(level = true, room = false))
            assertEquals(layout == StatisticsLayout.MODEL, layout.projectRing(level = true, room = true))
        }
    }

    private fun lines(vararg cents: Long) = cents.mapIndexed { i, amount ->
        SpendingLine("k$i", "Grupa $i", Money.pln(amount), Color.White)
    }

    @Test
    fun `room navigation stays on the same floor and wraps in both directions`() {
        val ids = listOf("room-B", "room-A", "room-C")
        val floor = StatisticsFocus("floor-1")
        val first = floor.copy(roomId = ids.first())
        val last = floor.copy(roomId = ids.last())
        assertEquals(first, floor.step(ids, 1))
        assertEquals(last, floor.step(ids, -1))
        assertEquals(first, last.step(ids, 1))
        assertEquals(last, first.step(ids, -1))
        assertEquals(first, first.step(ids, 1).step(ids, -1))
        assertEquals(floor, floor.step(emptyList(), 1))
        assertEquals(StatisticsFocus(), StatisticsFocus().step(ids, -1))
        assertEquals(first, floor.copy(roomId = "removed").step(ids, 1))
        assertEquals(floor, first.step(listOf(ids.first()), 1))
    }

    @Test
    fun `saved choices round trip and unknown layout falls back to the model`() {
        for (layout in StatisticsLayout.entries) assertEquals(layout, StatisticsLayout.read(layout.name))
        assertEquals(StatisticsLayout.MODEL, StatisticsLayout.read(null))
        assertEquals(StatisticsLayout.MODEL, StatisticsLayout.read("retired"))
    }

    @Test
    fun `combined slice preserves pennies and has a distinct action from a real category`() {
        val rows = lines(35, 22, 18, 12, 8, 3, 1, 1)
        val slices = sliceData(rows, Money.pln(100), "Pozostałe")
        assertEquals(6, slices.size)
        assertEquals(1.0, slices.sumOf { it.share }, 1e-10)
        assertEquals(Money.pln(5), slices.last().line.amount)
        assertTrue(slices.last().grouped)
        assertFalse(sliceData(rows.take(6), Money.pln(98), "Pozostałe").last().grouped)
        assertTrue(sliceData(emptyList(), Money.pln(0), "Pozostałe").isEmpty())
    }

    @Test
    fun `colliding swatches remain distinguishable and a tiny expense still has a visible label`() {
        val ranked = rankedLines(lines(1, 2, 4, 3, 5, 6))
        assertEquals(6, ranked.map { it.color }.distinct().size)
        assertEquals("k5", ranked.first().key)
        assertEquals("<0,1%", percent(0.00001))
        assertEquals(">99,9%", percent(0.99999))
        assertEquals("100%", percent(1.0))
    }

    @Test
    fun `a missing stage and the combined tail have different swatches`() {
        val stages = lines(35, 22, 18, 12, 8, 3, 2).toMutableList()
        stages[0] = stages[0].copy(key = "", color = OtherInk)
        val slices = sliceData(rankedLines(stages), Money.pln(100), "Pozostałe")
        assertEquals(6, slices.map { it.color }.distinct().size)
        assertEquals(OtherInk, slices.last().color)
        assertFalse(slices.first().grouped)
    }

    @Test
    fun `ring hit test starts at noon and skips both hole and surroundings`() {
        val slices = sliceData(lines(1, 1, 1, 1), Money.pln(4), "")
        assertNull(slices.hitSlice(0.0, 0.0))
        assertNull(slices.hitSlice(-1.3, 0.0))
        assertEquals("k0", slices.hitSlice(0.0, -0.8)?.line?.key)
        assertEquals("k0", slices.hitSlice(0.5, -0.5)?.line?.key)
        assertEquals("k1", slices.hitSlice(0.5, 0.5)?.line?.key)
        assertEquals("k2", slices.hitSlice(-0.5, 0.5)?.line?.key)
        assertEquals("k3", slices.hitSlice(-0.5, -0.5)?.line?.key)
        assertEquals("k0", sliceData(lines(1), Money.pln(1), "").hitSlice(-0.8, 0.0)?.line?.key)
    }

    @Test
    fun `projected chart maps back to the same bill group in portrait and beside a landscape panel`() {
        val bounds = TestScenes.scene(TestScenes.index.single { it.roomTable != null }.key).bounds
        val pie = SpendingPiePosition.beside(bounds)
        val camera = OrbitCamera(bounds)
        val slices = sliceData(lines(57, 28, 15), Money.pln(100), "")
        for ((w, h, insets) in listOf(
            Triple(1080, 2340, ContentInsets(top = 420, bottom = 890)),
            Triple(2340, 1080, ContentInsets(right = 1100, top = 360)),
        )) {
            val span = ContentFrame.fitSpan(w, h, insets)
            val pose = camera.frameBox(camera.home(), bounds.union(pie.bounds), 21.0, 51.0, span, 1.13)
            val projection = SceneProjection(camera, pose, w, h, insets)
            var angle = -PI / 2
            for (slice in slices) {
                val p = requireNotNull(projection.project(pie.at(angle + PI * slice.share, 0.8)))
                assertTrue(p.x >= 0 && p.x < w - insets.right && p.y >= insets.top && p.y < h - insets.bottom)
                val point = requireNotNull(projection.onPlane(p.x, p.y, pie.center.y))
                assertEquals(slice, slices.hitSlice((point.x - pie.center.x) / pie.radius, (point.z - pie.center.z) / pie.radius))
                angle += 2 * PI * slice.share
            }
        }
    }
}
