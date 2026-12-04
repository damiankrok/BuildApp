package com.buildplan.preview

import com.buildplan.preview.ui.HouseLoaderMotion
import com.buildplan.preview.ui.HouseLoaderMotion.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class HouseLoaderMotionTest {
    private val m = HouseLoaderMotion

    @Test
    fun `the mark starts and ends as the roof`() {
        val start = m.stroke(m.pose(0f, null))
        assertEquals(m.EAVE_LEFT, start.first())
        assertEquals(m.RIDGE, start[m.SAMPLES / 2])
        assertEquals(m.EAVE_RIGHT, start.last())
        val finish = 2_000f
        val settled = m.pose(m.settledAtMs(finish) + 1f, finish)
        assertEquals(Phase.SETTLED, settled.phase)
        val end = m.stroke(settled)
        assertEquals(m.RIDGE.x, end[m.SAMPLES / 2].x, 1e-3f)
        assertEquals(m.RIDGE.y, end[m.SAMPLES / 2].y, 1e-3f)
    }

    @Test
    fun `the roof lifts into the ring and the ring turns without a jump`() {
        var prev = m.stroke(m.pose(0f, null))
        var t = 4f
        while (t < 6_000f) {
            val cur = m.stroke(m.pose(t, null))
            val step = cur.indices.maxOf { hypot(cur[it].x - prev[it].x, cur[it].y - prev[it].y) }
            assertTrue("jump of $step at $t ms", step < 3.5f)
            prev = cur
            t += 4f
        }
    }

    @Test
    fun `one end runs ahead then the other catches up`() {
        val lap = m.LAP_MS
        val atLapStart = m.pose(m.INTRO_MS, null).sweep
        val atHalf = m.pose(m.INTRO_MS + lap / 2f, null).sweep
        val atLapEnd = m.pose(m.INTRO_MS + lap - 0.01f, null).sweep
        assertEquals(m.SWEEP_MIN, atLapStart, 1e-3f)
        assertEquals(m.SWEEP_MIN + m.SWEEP_GROWTH, atHalf, 1e-2f)
        assertEquals(m.SWEEP_MIN, atLapEnd, 0.5f)
        // Both ends always move forward (clockwise): the ring never runs backwards.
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
    fun `when the model is ready the ring stops at the top, folds and settles without a jump`() {
        for (finish in listOf(100f, 700f, 1_333f, 2_900f, 4_100f)) {
            val settled = m.settledAtMs(finish)
            var prev = m.stroke(m.pose(finish, finish))
            var t = finish + 4f
            var sawStopAtTop = false
            while (t < settled + 50f) {
                val p = m.pose(t, finish)
                if (p.phase == Phase.FOLDING) {
                    val centre = (p.head + p.tail) / 2f
                    assertEquals(0f, ((centre + 90f) % 360f + 360f) % 360f, 1e-2f)
                    assertEquals(m.SWEEP_MIN, p.sweep, 1e-3f)
                    sawStopAtTop = true
                }
                val cur = m.stroke(p)
                val step = cur.indices.maxOf { hypot(cur[it].x - prev[it].x, cur[it].y - prev[it].y) }
                assertTrue("jump of $step at $t ms (ready at $finish)", step < 4.5f)
                prev = cur
                t += 4f
            }
            assertTrue(sawStopAtTop)
            assertTrue(abs(settled - finish) < 4_000f)
        }
    }
}
