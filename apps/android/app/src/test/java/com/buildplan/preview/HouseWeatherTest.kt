package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class HouseWeatherTest {
    private val now = Instant.parse("2026-03-19T13:15:00Z")
    private val station = HouseClimate.stations.single { it.code == "EPWA" }

    private fun read(fields: String, delta: Long = 0) = HouseClimate.parse(
        "2026/03/19 13:15\nEPWA 191315Z 18003KT $fields 10/04 Q1014",
        station, now.plusSeconds(delta),
    )?.sky

    @Test fun observationExcludesForecastAndRemarks() {
        assertEquals(SkyCondition.CLEAR, read("CAVOK TEMPO 0500 TSRA"))
        assertEquals(SkyCondition.CLOUD, read("9999 BKN015 PROB30 -SHSN"))
        assertEquals(SkyCondition.RAIN, read("5000 -SHRA BR OVC010"))
        assertEquals(SkyCondition.RAIN, read("FZRA BECMG SN"))
        assertEquals(SkyCondition.SNOW, read("0500 RASN FZFG"))
        assertEquals(SkyCondition.FOG, read("1000 BCFG BR NSC RMK SN"))
        assertEquals(SkyCondition.CLEAR, read("9999 SCT030"))
    }

    @Test fun badReportsDoNotMasqueradeAsSunshine() {
        assertNull(read("CAVOK", 7201))
        assertNull(read("OVC020", -301))
        assertNull(read("NIL"))
        assertNull(HouseClimate.parse("2026/03/19 13:15\nEPKK 191315Z CAVOK", station, now))
        assertNull(HouseClimate.parse("2026/03/19 13:15\nEPWA 191115Z CAVOK", station, now))
        assertNull(HouseClimate.parse("2026/02/30 13:15\nEPWA 301315Z CAVOK", station, now))
        assertNull(HouseClimate.parse("<html></html>", station, now))
    }

    @Test fun stationIsOptionalAndRangeLimited() {
        assertEquals(station, HouseClimate.nearest(52.22, 21.02))
        assertEquals("EPKK", HouseClimate.nearest(50.06, 19.94)?.code)
        assertNull(HouseClimate.nearest(0.0, 0.0))
        assertEquals(15, HouseClimate.stations.map { it.code }.toSet().size)
    }

    @Test fun clockUsesTheCalendarEvenOfflineAndRoundsOnlyToTheMinute() {
        assertEquals(HouseClimate.clock(now, station), HouseClimate.clock(now.plusSeconds(59), null))
        assertNotEquals(HouseClimate.clock(now, null), HouseClimate.clock(now.plusSeconds(60), null))
        for (site in listOf(null, station)) {
            assertEquals(SunPhase.DAY, HouseClimate.clock(Instant.parse("2026-06-20T16:00:00Z"), site).phase)
            assertEquals(SunPhase.NIGHT, HouseClimate.clock(Instant.parse("2026-12-20T16:00:00Z"), site).phase)
        }
    }

    @Test fun presetsPreserveQualityAndDoNotRebuildSkyForSelection() {
        for (quality in EffectsQuality.entries) {
            val day = CinematicLook.look(quality, HouseWeather())
            assertSame(CinematicLook.volume(quality), day.volume)
            for (phase in SunPhase.entries) for (sky in SkyCondition.entries) {
                val weather = HouseWeather(phase, sky)
                val look = CinematicLook.look(quality, weather)
                assertEquals(phase != SunPhase.DAY, weather.lit)
                assertEquals(look.volume, CinematicLook.look(quality, weather).volume)
                assertEquals(day.volume!!.reflectionSize, look.volume!!.reflectionSize)
                assertEquals(sky == SkyCondition.CLEAR && phase != SunPhase.NIGHT, look.volume!!.showSun)
                if (weather.lit) assertTrue(look.sunLux < day.sunLux)
                assertTrue(look.ambientIntensity > 0f)
            }
        }
    }

    @Test fun connectedPanesUseOneLightAndFramesDoNotMoveIt() {
        fun pane(x: Double) = PresentationFixtures.Tris().box(Vec3(x, 1.0, 4.0), Vec3(x + 1.0, 2.4, 4.01))
        val scene = PresentationFixtures.scene("light", listOf(
            PresentationFixtures.Mesh("window", "window", "WINDOW_FRAME", pane(-4.0)),
            PresentationFixtures.Mesh("window", "window", "WINDOW_GLASS", pane(0.0)),
            PresentationFixtures.Mesh("window", "window", "WINDOW_GLASS", pane(1.0)),
            PresentationFixtures.Mesh("wall", "wall", "WALL", pane(6.0)),
        ))
        val lamp = WindowLight.candidates(scene).single()
        assertEquals("window", lamp.owner)
        assertEquals(1f, lamp.x, 0.01f)
        assertEquals(2.8f, lamp.area, 0.01f)
        assertTrue(WindowLight.choose(listOf(lamp), setOf("wall")).isEmpty())
    }

    @Test fun nativeHouseScenesUseOnlyVisibleGlazingAndNeverExceedBudget() {
        for (key in listOf("marcowki-c-v35501", "bakopy-g2e-v3620")) {
            val scene = TestScenes.scene(key)
            val all = WindowLight.candidates(scene)
            val chosen = WindowLight.choose(all, scene.renderableObjectIds)
            assertTrue(chosen.size in 1..6)
            assertTrue(chosen.all { lamp -> scene.objectById(lamp.owner)!!.parts.any {
                it.part == GeometryPart.WINDOW_GLASS || it.part == GeometryPart.DOOR_GLASS
            } })
            val remaining = scene.renderableObjectIds - chosen.map { it.owner }.toSet()
            assertTrue(WindowLight.choose(all, remaining).none { it in chosen })
        }
    }
}
