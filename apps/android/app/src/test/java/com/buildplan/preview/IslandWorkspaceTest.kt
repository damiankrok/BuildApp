package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.render.BackdropPixels
import com.buildplan.preview.scene.VisibilityMode
import com.buildplan.preview.ui.HouseView
import com.buildplan.preview.ui.ShelfStop
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class IslandWorkspaceTest {
    @Test fun threeViewsAndGarageCut() {
        assertEquals(listOf(VisibilityMode.ALL, VisibilityMode.ROOF_OFF, VisibilityMode.CUTAWAY),
            HouseView.entries.map { it.mode })
    }

    @Test fun gesturesMoveOneStopAndIgnoreSmallTaps() {
        val costs = ShelfStop.COSTS
        assertEquals(costs, costs.release(0.13f, 35f, true))
        assertEquals(ShelfStop.STAGES, costs.release(0.7f, 10f, true))
        assertEquals(ShelfStop.HANDLE, costs.release(-0.02f, -530f, true))
        assertEquals(costs, ShelfStop.STAGES.release(-1f, -640f, true))
        assertEquals(costs, ShelfStop.HANDLE.release(1f, 640f, true))
        assertEquals(ShelfStop.STAGES, ShelfStop.HANDLE.release(1f, 640f, false))
    }

    @Test fun savedStageIsAnUpperBoundThroughoutConstruction() {
        val stages = listOf(setOf("base"),setOf("base","walls"),setOf("base","walls","roof"))
        assertEquals(stages, Entrance.through(stages,null))
        assertEquals(stages.take(2), Entrance.through(stages,stages[1]))
        assertEquals(listOf(setOf("walls")), Entrance.through(stages,setOf("walls")))
        assertTrue(Entrance.through(stages,emptySet()).isEmpty())
    }

    @Test fun manualWaveNeedsNoIdleTimeAndResets() {
        assertEquals(RoofRipple.REST, RoofRipple.progress(0))
        assertEquals(0f, RoofRipple.manual(0))
        assertEquals(0.5f, RoofRipple.manual(RoofRipple.DURATION_MS / 2))
        assertEquals(RoofRipple.REST, RoofRipple.manual(RoofRipple.DURATION_MS))
    }

    @Test fun moonPositionAndTerminatorFollowRealClock() {
        val clock = SkyClock(SkyPosition(-20.0, 340.0), SkyPosition(30.0, 90.0), 0.75)
        fun disc(c: SkyClock, sky: SkyCondition = SkyCondition.CLEAR) =
            IslandSky.moon(HouseWeather(c.phase, sky, c), Instant.EPOCH)
        val moon = disc(clock)!!
        assertArrayEquals(floatArrayOf(0.8660254f,0.5f,0f), moon.centre, 0.0001f)
        assertEquals(0.5f, moon.phase)
        assertEquals(0f, disc(clock.copy(illuminated = 0.5))!!.phase)
        assertNull(disc(clock.copy(illuminated = 0.001)))
        assertNull(disc(clock.copy(moon = SkyPosition(-1.0, 90.0))))
        assertNull(disc(clock, SkyCondition.CLOUD))
        assertNull(IslandSky.moon(HouseWeather(), Instant.EPOCH))
    }

    @Test fun islandCloudsAreBoundedAndWeatherUsesOnePanorama() {
        val large = Plot(PlotShape.RECTANGLE,30.0,30.0,40.0,40.0)
        assertEquals(17.6f, IslandSky.span(large,10.0),0.001f)
        assertEquals(IslandSky.wind(0), IslandSky.wind(49))
        assertTrue(IslandSky.wind(50) > IslandSky.wind(0))
        assertEquals(IslandSky.wind(0), IslandSky.wind(IslandSky.PERIOD))
        val volume = CinematicLook.look(EffectsQuality.LIGHT).volume!!
        assertEquals(128,volume.skyboxSize)
        assertEquals(256,CinematicLook.look(EffectsQuality.FULL).volume!!.skyboxSize)
        val pixels = BackdropPixels.of(volume)
        assertSame(pixels, BackdropPixels.of(volume.copy(showSun = false)))
        assertEquals("packed as half floats", 6*128*128*4*2, pixels.capacity())
    }
}
