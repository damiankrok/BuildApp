package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import kotlin.math.*

class SkyClockTest {
    private fun sky(time: String) = HouseClimate.clock(Instant.parse(time), null)

    @Test fun southFrontAndEastGarageInRenderSpace() {
        val morning = sky("2026-03-20T05:30:00Z").sun
        val noon = sky("2026-03-20T10:43:00Z").sun
        val evening = sky("2026-03-20T16:00:00Z").sun
        assertTrue(morning.altitude > 0 && morning.rays()[0] < -0.9f)
        assertEquals(180.0, noon.azimuth, 1.0)
        assertEquals(38.0, noon.altitude, 1.0)
        assertTrue(noon.rays()[2] < -0.7f && noon.rays()[1] < 0f)
        assertTrue(evening.rays()[0] > 0.9f)
    }

    @Test fun winterShadowLongerThanSummerForTheSameFacade() {
        val summer = sky("2026-06-21T10:38:00Z").sun
        val winter = sky("2026-12-21T10:34:00Z").sun
        assertEquals(61.3, summer.altitude, 0.5)
        assertEquals(14.4, winter.altitude, 0.5)
    }

    @Test fun moonPositionAgreesWithTotalSolarEclipseAtDallas() {
        // At totality the apparent centres nearly coincide, a check on parallax and sidereal time.
        val totality = SkyClock.at(Instant.parse("2024-04-08T18:43:00Z"), 32.78, -96.80)
        assertTrue(totality.illuminated < 0.001)
        val a = totality.sun.rays()
        val b = totality.moon.rays()
        val dot = a.indices.sumOf { (a[it] * b[it]).toDouble() }
        assertTrue(Math.toDegrees(acos(dot.coerceIn(-1.0, 1.0))) < 0.6)
    }

    @Test fun moonlightRequiresMoonAboveHorizonAndVariesWithPhase() {
        val night = sky("2026-01-03T22:36:00Z")
        assertTrue(night.moonlight && night.moon.altitude > 55 && night.illuminated > 0.98)
        val dark = sky("2026-01-18T22:36:00Z")
        assertNull(dark.source)
        for (quality in EffectsQuality.entries) {
            fun look(clock: SkyClock, sky: SkyCondition = SkyCondition.CLEAR) =
                CinematicLook.look(quality, HouseWeather(clock.phase, sky, clock))
            assertFalse(look(night).volume!!.showSun)
            assertArrayEquals(night.moon.rays(), look(night).sunDirection, 1e-5f)
            assertTrue(look(night).sunLux > look(night.copy(illuminated = 0.5)).sunLux)
            assertTrue(look(night, SkyCondition.CLOUD).sunLux < look(night).sunLux)
            assertFalse(look(night, SkyCondition.CLOUD).volume!!.showSun)
            assertFalse(look(dark).shadows)
            assertEquals(0f, look(dark).sunLux, 0f)
            assertFalse(look(dark).volume!!.showSun)
        }
    }

    @Test fun aClockTickMovesTheLightWithoutRebuildingTheSky() {
        for (hour in listOf(0, 6, 12, 16, 20)) {
            val t = Instant.parse("2026-01-03T00:00:00Z").plusSeconds(hour * 3600L)
            fun look(time: Instant): PresentationLook {
                val clock = HouseClimate.clock(time, null)
                return CinematicLook.look(EffectsQuality.FULL, HouseWeather(clock.phase, clock = clock))
            }
            val a = look(t)
            val b = look(t.plusSeconds(60))
            assertEquals(a.volume, b.volume)
            if (a.sunLux > 0) assertFalse(a.sunDirection.contentEquals(b.sunDirection))
        }
    }
}
