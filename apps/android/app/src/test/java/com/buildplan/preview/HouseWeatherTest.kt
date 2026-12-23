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

    private fun report(fields: String, delta: Long = 0, wind: String = "18003KT", warmth: String = "10/04") = HouseClimate.parse(
        "2026/03/19 13:15\nEPWA 191315Z $wind $fields $warmth Q1014",
        station, now.plusSeconds(delta),
    )

    private fun read(fields: String, delta: Long = 0) = report(fields, delta)?.let { it.sky to it.falls }

    @Test fun observationExcludesForecastAndRemarks() {
        assertEquals(SkyCover.CLEAR to Falling.NOTHING, read("CAVOK TEMPO 0500 TSRA"))
        assertEquals(SkyCover.OVERCAST to Falling.NOTHING, read("9999 BKN015 PROB30 -SHSN"))
        assertEquals(SkyCover.OVERCAST to Falling.RAIN, read("5000 -SHRA BR OVC010"))
        assertEquals(SkyCover.OVERCAST to Falling.RAIN, read("FZRA BECMG SN"))
        assertEquals(SkyCover.FOG to Falling.NOTHING, read("1000 BCFG BR NSC RMK SN"))
    }

    @Test fun theReportSaysTheSkyAndWhatFallsApart() {
        assertEquals("snow out of the sun", SkyCover.SCATTERED to Falling.SNOW, read("6000 -SN SCT020"))
        assertEquals(SkyCover.CLEAR to Falling.SNOW, read("9999 -SHSN FEW030"))
        assertEquals("a shower beside the sun", SkyCover.SCATTERED to Falling.RAIN, read("9999 VCSH -SHRA FEW018CB SCT040"))
        assertEquals("the thicker layer counts", SkyCover.OVERCAST to Falling.RAIN, read("9999 RA FEW008 SCT015 OVC030"))
        assertEquals("fog with snow", SkyCover.FOG to Falling.SNOW, read("0500 RASN FZFG"))
        assertEquals("mist beside rain is the rain", SkyCover.SCATTERED to Falling.RAIN, read("4000 -RA BR SCT012"))
        assertEquals(SkyCover.SCATTERED to Falling.NOTHING, read("9999 SCT030"))
        assertEquals("a word about snow only blown about", SkyCover.CLEAR to Falling.NOTHING, read("9999 DRSN NSC"))
        assertEquals("hail comes with rain", SkyCover.OVERCAST to Falling.RAIN, read("3000 +TSGR BKN020CB"))
    }

    @Test fun aReportSaysHowHardItFalls() {
        fun fall(fields: String) = report(fields)!!.fall
        assertTrue(fall("-SN OVC010") < fall("SN OVC010"))
        assertTrue(fall("SHRA BKN020") < fall("+SHRA BKN020"))
    }

    @Test fun aReportSaysHowWindyAndHowWarmItIs() {
        fun wind(token: String) = report("CAVOK", wind = token)!!.wind!!
        assertEquals(0f, wind("00000KT"), 0f)
        assertTrue(wind("VRB03KT") < wind("24014KT") && wind("24014KT") < wind("24014G28KT"))
        assertEquals("the same wind in other words", wind("24019KT"), wind("24010MPS"), 0.02f)
        assertEquals(1f, wind("30045G60KT"), 0f)
        assertNull(report("CAVOK", wind = "/////KT")!!.wind)
        assertEquals(-7f, report("CAVOK", warmth = "M07/M09")!!.celsius)
        assertEquals(3f, report("CAVOK", warmth = "03///")!!.celsius)
        assertNull(report("CAVOK", warmth = "/////")!!.celsius)
    }

    @Test fun theSeamSaysHowMuchOfEach() {
        for (sky in SkyCover.entries) for (falls in Falling.entries) {
            val w = HouseWeather(sky = sky, falls = falls, fall = 0.7f)
            assertEquals(if (falls == Falling.RAIN) 0.7f else 0f, w.rainNow, 0f)
            assertEquals(if (falls == Falling.SNOW) 0.7f else 0f, w.snowNow, 0f)
            assertEquals(sky.clouds, w.clouds, 0f)
            assertTrue(w.clouds in 0f..1f && w.wind in 0f..1f)
        }
        assertTrue(HouseWeather(falls = Falling.RAIN, fall = 1f).wind > HouseWeather().wind)
        assertTrue(HouseWeather(sky = SkyCover.FOG).wind < 0.1f)
        assertEquals("falling snow brings its own cover", HouseWeather.USUAL_COVER, HouseWeather(falls = Falling.SNOW).cover, 0f)
    }

    @Test fun onlyWhatNeedsItRebuilds() {
        val sun = HouseWeather(clock = HouseClimate.dial(13 * 60, null))
        fun mood(sky: SkyCover, falls: Falling) = sun.copy(sky = sky, falls = falls).mood
        assertEquals("snow out of the sun is a dimmer sun", mood(SkyCover.CLEAR, Falling.NOTHING), mood(SkyCover.CLEAR, Falling.SNOW))
        assertEquals(mood(SkyCover.CLEAR, Falling.NOTHING), mood(SkyCover.SCATTERED, Falling.NOTHING))
        assertNotEquals(mood(SkyCover.CLEAR, Falling.NOTHING), mood(SkyCover.OVERCAST, Falling.NOTHING))
        assertEquals(sun.copy(falls = Falling.RAIN, fall = 0.2f).picture, sun.copy(falls = Falling.RAIN, fall = 1f).picture)
        // Every choice melts into the next one.
        val all = SkyCover.entries.flatMap { s -> Falling.entries.map { sun.copy(sky = s, falls = it).picture } }
        assertEquals(all.size, all.toSet().size)
    }

    @Test fun theLampsComeOnEarlierUnderAHeavySky() {
        fun at(altitude: Double) = SkyClock(SkyPosition(altitude, 230.0), SkyPosition(-altitude, 50.0), 1.0)
        fun lit(altitude: Double, sky: SkyCover, falls: Falling = Falling.NOTHING) = at(altitude).let { HouseWeather(it.phase, sky, it, falls).lit }
        assertFalse(lit(9.0, SkyCover.CLEAR)); assertFalse(lit(9.0, SkyCover.SCATTERED, Falling.SNOW))
        assertTrue(lit(9.0, SkyCover.OVERCAST, Falling.SNOW)); assertTrue(lit(7.0, SkyCover.FOG))
        assertFalse(lit(20.0, SkyCover.OVERCAST, Falling.RAIN))
        for (sky in SkyCover.entries) assertTrue(lit(0.0, sky))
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
            for (phase in SunPhase.entries) for (sky in SkyCover.entries) for (falls in Falling.entries) {
                val weather = HouseWeather(phase, sky, falls = falls)
                val look = CinematicLook.look(quality, weather)
                assertEquals(phase != SunPhase.DAY, weather.lit)
                assertEquals(look.volume, CinematicLook.look(quality, weather).volume)
                assertEquals(day.volume!!.reflectionSize, look.volume!!.reflectionSize)
                assertEquals(!weather.dull && phase != SunPhase.NIGHT, look.volume!!.showSun)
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

    @Test fun theDialRunsThroughNightDuskAndDayWithoutADarkHour() {
        val phases = (0 until 1440 step 5).map { HouseClimate.dial(it, null).phase }
        assertEquals(SunPhase.NIGHT, phases.first())
        assertEquals(SunPhase.DAY, HouseClimate.dial(12 * 60, null).phase)
        // Night, dawn, day, dusk, night: four changes round the clock and no more.
        assertEquals(4, phases.zipWithNext().count { (a, b) -> a != b })
        for (m in 0 until 1440 step 5) {
            val clock = HouseClimate.dial(m, null)
            assertNotNull("some light stands in the sky at $m", clock.source)
            assertEquals(clock.sun.altitude <= 0, clock.moonlight)
        }
    }

    @Test fun turningTheDialNeverJumpsTheSunlightWithinAPhase() {
        var last = CinematicLook.look(EffectsQuality.FULL, HouseClimate.dial(0, null).let { HouseWeather(it.phase, SkyCover.CLEAR, it) })
        var mood = HouseClimate.dial(0, null).let { HouseWeather(it.phase, SkyCover.CLEAR, it) }.mood
        for (m in 5 until 1440 step 5) {
            val weather = HouseClimate.dial(m, null).let { HouseWeather(it.phase, SkyCover.CLEAR, it) }
            val look = CinematicLook.look(EffectsQuality.FULL, weather)
            if (weather.mood == mood) {
                assertTrue("lux at $m", kotlin.math.abs(look.sunLux - last.sunLux) < 9_000f)
                assertTrue("colour at $m", (0..2).all { kotlin.math.abs(look.sunColor[it] - last.sunColor[it]) < 0.06f })
                assertTrue("fill at $m", kotlin.math.abs(look.ambientIntensity - last.ambientIntensity) < 700f)
                assertEquals("the same sky", last.volume, look.volume)
            }
            last = look
            mood = weather.mood
        }
    }

    @Test fun aSavedLightFrom1413StandsAtAnHourOfTheSameLight() {
        val hour = com.buildplan.preview.ui.ClimateSettings.Companion::hourOf
        assertEquals(SunPhase.DAY, HouseClimate.dial(hour("DAY")!!, null).phase)
        assertEquals(SunPhase.DUSK, HouseClimate.dial(hour("DUSK")!!, null).phase)
        assertEquals(SunPhase.DUSK, HouseClimate.dial(hour(null)!!, null).phase)
        assertEquals(SunPhase.NIGHT, HouseClimate.dial(hour("NIGHT")!!, null).phase)
        assertNull(hour("AUTO"))
    }
}
