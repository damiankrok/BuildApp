package com.buildplan.preview

import com.buildplan.preview.ui.HouseLoaderMotion
import com.buildplan.preview.ui.HouseLoaderMotion.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class HouseLoaderMotionTest {
    private val m = HouseLoaderMotion

    private fun maxStep(a: List<HouseLoaderMotion.Point>, b: List<HouseLoaderMotion.Point>) = a.indices.maxOf { hypot(a[it].x - b[it].x, a[it].y - b[it].y) }

    @Test
    fun `the mark starts and ends as the logo`() {
        val start = m.pose(0f, null)
        assertEquals(0f, start.blend, 0f)
        assertEquals(1f, start.houseScale, 0f)
        val line = m.stroke(start)
        assertEquals(m.EAVE_LEFT, line.first())
        assertEquals(m.RIDGE, line[m.SAMPLES / 2])
        assertEquals(m.EAVE_RIGHT, line.last())
        val finish = 2_000f
        val home = m.pose(m.settledAtMs(finish) + 1f, finish)
        assertEquals(m.REST, home)
    }

    @Test
    fun `the roof lifts clear of the house and the ring never touches it`() {
        // The house's farthest point from the ring's centre is a bottom corner of the walls (296, 922 in the art).
        val farthest = hypot(296f - m.RING_CENTRE.x, 922f - m.RING_CENTRE.y)
        val halfRoof = com.buildplan.preview.ui.brand.BrandMarkArt.ROOF_WIDTH / 2f
        assertTrue(farthest * m.HOUSE_SCALE_SPIN < m.RING_RADIUS - halfRoof - 35f)
        // At the end of the lift every point of the roof stands on the ring: none is left on the house.
        val lifted = m.stroke(m.pose(m.INTRO_MS, null))
        for (p in lifted) assertEquals(m.RING_RADIUS, hypot(p.x - m.RING_CENTRE.x, p.y - m.RING_CENTRE.y), 0.5f)
        // The eaves rise well above where they rest.
        assertTrue(lifted.first().y < m.EAVE_LEFT.y - 150f)
    }

    @Test
    fun `where the roof becomes the ring the arc is as long as the roof`() {
        val roof = hypot(m.RIDGE.x - m.EAVE_LEFT.x, m.RIDGE.y - m.EAVE_LEFT.y) + hypot(m.EAVE_RIGHT.x - m.RIDGE.x, m.EAVE_RIGHT.y - m.RIDGE.y)
        val arc = m.SWEEP_ROOF / 180f * Math.PI.toFloat() * m.RING_RADIUS
        assertEquals(roof, arc, 1f)
    }

    @Test
    fun `the roof lifts into the ring and the ring turns without a jump`() {
        var prev = m.stroke(m.pose(0f, null))
        var t = 4f
        while (t < 6_000f) {
            val cur = m.stroke(m.pose(t, null))
            val step = maxStep(cur, prev)
            assertTrue("jump of $step at $t ms", step < 25f)
            prev = cur
            t += 4f
        }
    }

    @Test
    fun `one end runs ahead then the other catches up, never backwards`() {
        assertEquals(m.SWEEP_ROOF, m.pose(m.INTRO_MS, null).sweep, 1e-2f)
        val sweeps = (0..4_000 step 4).map { m.pose(m.INTRO_MS + it, null).sweep }
        assertEquals("the head runs almost a whole ring away", m.SWEEP_MAX, sweeps.max(), 0.5f)
        assertEquals("the tail catches up to a short dash", m.SWEEP_MIN, sweeps.min(), 0.5f)
        val lap = m.LAP_MS
        var tail = m.pose(m.INTRO_MS, null).tail
        var head = m.pose(m.INTRO_MS, null).head
        var t = m.INTRO_MS + 5f
        while (t < m.INTRO_MS + 3 * lap) {
            val p = m.pose(t, null)
            assertTrue(p.tail >= tail - 1e-3f && p.head >= head - 1e-3f)
            tail = p.tail
            head = p.head
            t += 5f
        }
    }

    @Test
    fun `when the model is ready the ring stops at the top, folds, settles and the reveal follows`() {
        for (finish in (listOf(100f, 700f) + (0..26).map { 1_000f + it * 50f })) {
            var prev = m.stroke(m.pose(finish, finish))
            var t = finish + 4f
            var sawFoldAtTop = false
            while (t < m.settledAtMs(finish) + 50f) {
                val p = m.pose(t, finish)
                assertTrue("the line never closes or turns inside out: ${p.sweep}", p.sweep in 5f..340f)
                if (p.phase == Phase.FOLDING) {
                    val centre = (p.head + p.tail) / 2f
                    assertEquals(0f, ((centre + 90f) % 360f + 360f) % 360f, 1e-2f)
                    sawFoldAtTop = true
                }
                val cur = m.stroke(p)
                val step = maxStep(cur, prev)
                assertTrue("jump of $step at $t ms (ready at $finish)", step < 35f)
                prev = cur
                t += 4f
            }
            assertTrue(sawFoldAtTop)
            assertEquals(Phase.HOLD, m.pose(m.settledAtMs(finish) + 10f, finish).phase)
            assertEquals(Phase.EXIT, m.pose(m.exitAtMs(finish) + 10f, finish).phase)
            assertEquals(Phase.DONE, m.pose(m.doneAtMs(finish) + 1f, finish).phase)
        }
    }

    @Test
    fun `the reveal opens from nothing to the far corner while the logo fades`() {
        assertEquals(0f, m.revealOpening(0f), 0f)
        assertEquals(1f, m.revealOpening(1f), 1e-4f)
        assertEquals(1f, m.markAlpha(0f), 0f)
        assertEquals(0f, m.markAlpha(0.5f), 0f)
        // the circle has barely begun while the logo is still there: never the logo over the model
        var e = 0f
        while (e <= 1f) {
            if (m.markAlpha(e) > 0.05f) assertTrue("reveal ${m.revealOpening(e)} at $e", m.revealOpening(e) < 0.01f)
            e += 0.01f
        }
    }
}
