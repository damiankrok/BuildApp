package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test

/** What every pair of a sky and a fall does to the light, the clouds, the air, the snow and the rainbow. */
class SkyShowTest {
    private fun sun(altitude: Double) = SkyClock(SkyPosition(altitude, 200.0), SkyPosition(-altitude, 20.0), 1.0)
    private fun at(altitude: Double, sky: SkyCover = SkyCover.CLEAR, falls: Falling = Falling.NOTHING, fall: Float = 0.55f, cover: Float = 0f) =
        sun(altitude).let { HouseWeather(it.phase, sky, it, falls, fall, cover) }
    private fun look(w: HouseWeather) = CinematicLook.look(EffectsQuality.FULL, w)

    @Test fun cloudsAndWhatFallsEachTakeSomeOfTheSun() {
        val clear = look(at(35.0)).sunLux
        val broken = look(at(35.0, SkyCover.SCATTERED)).sunLux
        val snowing = look(at(35.0, falls = Falling.SNOW)).sunLux
        val both = look(at(35.0, SkyCover.SCATTERED, Falling.SNOW)).sunLux
        val covered = look(at(35.0, SkyCover.OVERCAST)).sunLux
        assertTrue(clear > broken && clear > snowing && broken > both && snowing > both && both > 1.8f * covered)
        assertEquals("the old covered sky is as it was", 0.34f, covered / clear, 0.001f)
        assertEquals("and so is the old rain", covered, look(at(35.0, SkyCover.OVERCAST, Falling.RAIN, HouseWeather.USUAL_FALL)).sunLux, 1f)
        // Harder is darker, in small steps: a finger on the slider never makes the light jump.
        for (sky in SkyCover.entries) for (falls in listOf(Falling.RAIN, Falling.SNOW)) {
            val steps = (0..40).map { look(at(35.0, sky, falls, it / 40f)).sunLux }
            assertEquals(steps.sortedDescending(), steps)
            assertTrue(steps.zipWithNext().all { (a, b) -> a - b < 0.012f * clear })
        }
    }

    @Test fun aSunnyFallKeepsTheSunnySkyAndItsDisc() {
        for (falls in Falling.entries) {
            val v = look(at(35.0, falls = falls)).volume!!
            assertEquals("no other picture of the sky is made", look(at(35.0)).volume, v)
            assertTrue(v.showSun)
        }
        assertFalse(look(at(35.0, SkyCover.OVERCAST, Falling.SNOW)).volume!!.showSun)
        assertNotSame("wet things under a covered sky mirror a lit cloud", look(at(35.0, SkyCover.OVERCAST)).volume!!.sky, look(at(35.0, SkyCover.OVERCAST, Falling.RAIN)).volume!!.sky)
    }

    @Test fun theRainbowNeedsRainAndALowEnoughSun() {
        assertTrue(SkyShow.bow(at(25.0, falls = Falling.RAIN)) > 0.5f)
        assertTrue(SkyShow.bow(at(25.0, SkyCover.SCATTERED, Falling.RAIN)) > 0.5f)
        assertEquals("at 42 degrees its top is under the horizon", 0f, SkyShow.bow(at(42.0, falls = Falling.RAIN)), 0f)
        assertEquals(0f, SkyShow.bow(at(60.0, falls = Falling.RAIN)), 0f)
        assertEquals("no sun, no bow", 0f, SkyShow.bow(at(-2.0, falls = Falling.RAIN)), 0f)
        assertEquals(0f, SkyShow.bow(at(25.0, SkyCover.OVERCAST, Falling.RAIN)), 0f)
        assertEquals("snow makes none", 0f, SkyShow.bow(at(25.0, falls = Falling.SNOW)), 0f)
        assertEquals(0f, SkyShow.bow(at(25.0)), 0f)
        val day = (-10..70).map { SkyShow.bow(at(it.toDouble(), falls = Falling.RAIN)) }
        assertTrue("it comes and goes, never at once", day.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) < 0.3f })
    }

    @Test fun theBowsRingIsClosedAndEveryTriangleOnIt() {
        val ring = SkyShow.ring(); val triangles = SkyShow.ringTriangles()
        assertEquals(0f, ring[3], 0f); assertEquals(1f, ring[ring.size - 2], 0f)
        assertTrue(triangles.all { it in 0 until ring.size / 5 })
        assertEquals(ring.size / 5, triangles.toSet().size)
    }

    @Test fun theAirThickensWithWhatFallsAndWithFogMost() {
        fun density(sky: SkyCover, falls: Falling = Falling.NOTHING, fall: Float = 0.55f) = SkyShow.air(at(30.0, sky, falls, fall)).density
        assertEquals("a dry day keeps the far mountains", density(SkyCover.CLEAR), density(SkyCover.OVERCAST), 0f)
        assertTrue(density(SkyCover.CLEAR) < density(SkyCover.CLEAR, Falling.RAIN) && density(SkyCover.CLEAR, Falling.RAIN) < density(SkyCover.CLEAR, Falling.RAIN, 1f))
        assertTrue(density(SkyCover.FOG) > 3 * density(SkyCover.OVERCAST, Falling.SNOW, 1f))
        for (sky in SkyCover.entries) for (falls in Falling.entries) {
            val c = SkyShow.cover(at(30.0, sky, falls, 1f))
            assertTrue(c.take(3).all { it in 0f..1f })
            assertEquals("nothing is laid over a clear dry sky", sky != SkyCover.CLEAR || falls != Falling.NOTHING, c[0] > 0f || c[2] > 0f)
        }
    }

    @Test fun snowGlittersOnlyInADirectLight() {
        fun glint(w: HouseWeather) = SnowLook.of(w).glint
        assertTrue(glint(at(30.0)) > glint(at(30.0, SkyCover.SCATTERED)) && glint(at(30.0, SkyCover.SCATTERED)) > 0.5f)
        assertTrue("while it snows out of the sun too", glint(at(30.0, falls = Falling.SNOW)) == 1f)
        assertEquals(0f, glint(at(30.0, SkyCover.OVERCAST)), 0f)
        assertEquals(0f, glint(at(30.0, SkyCover.FOG)), 0f)
        assertTrue("a little under the moon", glint(at(-30.0)) in 0.1f..0.8f)
        assertEquals(0f, glint(at(-30.0, SkyCover.OVERCAST)), 0f)
        val dark = SkyClock(SkyPosition(-30.0, 0.0), SkyPosition(-10.0, 0.0), 0.5)
        assertEquals("a night without a moon", 0f, glint(HouseWeather(dark.phase, clock = dark)), 0f)
        assertSame("asked every frame", SnowLook.of(at(30.0)), SnowLook.of(at(31.0)))
    }

    @Test fun wetnessFollowsTheRainUnderAnySky() {
        for (sky in SkyCover.entries) assertTrue(Wetness.of(at(30.0, sky, Falling.RAIN)) > 0.8f)
        assertEquals(0f, Wetness.of(at(30.0, SkyCover.OVERCAST, Falling.SNOW)), 0f)
    }

    @Test fun whatFallsStaysOnTheScreenAndOnlyTheSunMakesItFlash() {
        val s = FallingSky.Speck()
        for (falls in listOf(Falling.RAIN, Falling.SNOW)) for (fall in listOf(0.12f, 0.55f, 1f)) for (wind in listOf(0f, 0.5f, 1f)) {
            val slant = FallingSky.slant(falls, wind)
            var flashes = 0
            for (t in 0..60) for (i in 0 until FallingSky.count(falls, fall)) {
                FallingSky.at(i, t * 0.37f, falls, fall, slant, 0f, s)
                assertTrue("$falls ${s.x} ${s.y}", s.x in 0f..1f && s.y in 0f..1f)
                assertEquals(0f, s.flash, 0f)
                FallingSky.at(i, t * 0.37f, falls, fall, slant, 1f, s)
                assertTrue(s.flash in 0f..1f)
                if (s.flash > 0f) flashes++
            }
            assertTrue("$falls", flashes > 0)
        }
        assertEquals(0, FallingSky.count(Falling.NOTHING, 1f))
        assertTrue(FallingSky.count(Falling.SNOW, 1f) > FallingSky.count(Falling.SNOW, 0.2f))
        assertEquals(1f, FallingSky.sunlit(at(30.0)), 0f)
        assertEquals(0f, FallingSky.sunlit(at(30.0, SkyCover.OVERCAST)), 0f)
        assertEquals(0f, FallingSky.sunlit(at(-30.0)), 0f)
    }
}
