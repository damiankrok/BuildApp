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

class StatisticsRingTest {
    private fun lines(vararg cents: Long) = cents.mapIndexed { i, amount ->
        SpendingLine("k$i", "Grupa $i", Money.pln(amount), Color.White)
    }

    @Test
    fun `the ring begins each change exactly from what is drawn, also in the middle of one`() {
        val lawn = SpendingPiePosition(com.buildplan.preview.math.Vec3(0.0, 0.0, 5.0), 2.0)
        val room = SpendingPiePosition(com.buildplan.preview.math.Vec3(4.0, 3.0, -5.0), 1.0)
        val first = RingChange.at(lawn).next(1f, lawn, sliceData(lines(60, 40), Money.pln(100), ""))
        assertEquals("it opens from nothing", 0.0, first.arcs.sumOf { it.sweep(0f) }, 1e-9)
        assertEquals(1.0, first.arcs.sumOf { it.sweep(1f) }, 1e-9)
        val second = first.next(0.4f, room, sliceData(lines(10, 0, 90).filterIndexed { i, _ -> i != 1 }, Money.pln(100), ""))
        for (arc in first.arcs) {
            val same = second.arcs.single { it.key == arc.key }
            assertEquals(arc.start(0.4f), same.start(0f), 1e-9)
            assertEquals(arc.sweep(0.4f), same.sweep(0f), 1e-9)
        }
        assertEquals("one that ends is gone", 0.0, second.arcs.single { it.key == "k1" }.sweep(1f), 1e-9)
        assertEquals("a new one opens where it will be", 0.0, second.arcs.single { it.key == "k2" }.sweep(0f), 1e-9)
        assertEquals(1.0, second.arcs.sumOf { it.sweep(1f) }, 1e-9)
        assertEquals(lawn, second.place(0f))
        assertEquals(room, second.place(1f))
        assertEquals(1.5, second.place(0.5f).radius, 1e-6)
    }

    @Test
    fun `a label knows how low the house stands in its own strip`() {
        fun p(x: Int, y: Int) = androidx.compose.ui.geometry.Offset(x.toFloat(), y.toFloat())
        val quad = listOf(p(0, 0), p(100, 0), p(120, 60), p(40, 100))
        assertEquals(100f, RingLabels.footOver(quad, 30f, 50f)!!, 1e-3f)
        assertEquals(80f, RingLabels.footOver(quad, 80f, 100f)!!, 1e-3f)
        assertNull(RingLabels.footOver(quad, 130f, 150f))
        assertEquals(4, RingLabels.hull(quad + p(60, 40)).size)
    }

    @Test
    fun `combined slice preserves pennies and has a distinct action from a real category`() {
        val rows = lines(35, 22, 18, 12, 5, 3, 2, 1, 1, 1)
        val slices = sliceData(rows, Money.pln(100), "Pozostałe")
        assertEquals(8, slices.size)
        assertEquals(1.0, slices.sumOf { it.share }, 1e-10)
        assertEquals(Money.pln(3), slices.last().line.amount)
        assertTrue(slices.last().grouped)
        assertFalse(sliceData(rows.take(8), Money.pln(98), "Pozostałe").last().grouped)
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
        val stages = lines(30, 20, 15, 10, 8, 7, 4, 3, 3).toMutableList()
        stages[0] = stages[0].copy(key = "", color = OtherInk)
        val slices = sliceData(rankedLines(stages), Money.pln(100), "Pozostałe")
        assertEquals(8, slices.map { it.color }.distinct().size)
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
