package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test

class FenceBuildTest {
    @Test fun gateFollowsTheLastBayAndTheCapsRiseWithTheirPosts() {
        val scene = TestScenes.scene("marcowki-c-v35501")
        val line = FenceLine(scene)
        val rect = Plot.preset(scene.bounds, PlotShape.RECTANGLE)
        val oval = line.move(Plot.preset(scene.bounds, PlotShape.ROUND), 0, 2.0)
        for (spec in listOf(rect, oval, line.set(rect, 0, 0.0))) {
            val lot = Garden.build(scene, spec)!!
            val run = FenceBuild(lot.posts.size, lot.gate.isNotEmpty())
            assertEquals(lot.posts.size, lot.capSteps.size)
            assertTrue(lot.gate.isNotEmpty())
            assertTrue(lot.panelSteps.any { it.kind == FenceBuild.Kind.SPAN })
            for (i in 1 until lot.posts.size) {
                assertTrue(run.postMs(i) - run.postMs(i-1) in 1..55)
                assertTrue(run.spanMs(i) > run.postMs(i))
            }
            assertTrue(run.gateMs > run.spanMs(lot.posts.lastIndex))
            assertTrue(run.duration <= 3000)
            for ((vertices, sections) in listOf(
                lot.panels to lot.panelSteps, lot.caps to lot.capSteps, lot.gate to lot.gateSteps,
                lot.wicket to lot.wicketSteps,
                lot.paving to lot.driveSteps, lot.inlays to lot.inlaySteps,
            )) {
                val data = run.attributes(vertices, sections)
                assertEquals(vertices.size * 4, data.size)
                assertTrue(data.all { it.isFinite() })
                var first = 0
                for (s in sections) {
                    val time = when (s.kind) {
                        FenceBuild.Kind.POST -> run.postMs(s.index).toDouble()
                        FenceBuild.Kind.SPAN -> run.spanMs(s.index).toDouble()
                        FenceBuild.Kind.GATE -> run.gateMs.toDouble()
                        FenceBuild.Kind.PAVING -> s.index + com.buildplan.preview.presentation.WayRipple.number(s.foot)
                    }
                    assertTrue(time + FenceBuild.RISE_MS <= run.duration)
                    for (i in first until s.end) assertEquals(time.toFloat(), data[4*i+3], 0f)
                    first = s.end
                }
            }
        }
    }

    @Test fun hidingTheScenePausesAssemblyAndOnlyConstructionRearmsIt() {
        val run = FenceBuild(60, true)
        assertEquals(run.duration, run.elapsed)
        run.step(true, false, false, 0)
        run.step(false, true, false, 200)
        assertEquals(0, run.elapsed)
        run.step(false, true, false, 216)
        run.step(false, false, false, 240)
        run.step(false, true, false, 8000)
        assertEquals(16, run.elapsed)
        run.step(false, true, false, 9000)
        assertEquals(80, run.elapsed)
        run.step(false, true, true, 9100)
        run.step(false, false, false, 9800)
        run.step(false, true, false, 10000)
        assertEquals(run.duration, run.elapsed)
        assertEquals(0, FenceBuild(20, false, pending = true).elapsed)
    }
}
