package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.ui.snowDepth
import com.buildplan.preview.ui.snowPlace
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant

/** The snow on the ground and the rain from the public services, and what the three sources say together. */
class LocalWeatherTest {
    private val now = Instant.parse("2027-01-03T09:20:00Z")
    private val warsaw = GeoPoint(52.23, 21.01)

    /** Written for the test in the form of a real bulletin; the numbers are made up. */
    private val bulletin = """
        SMPL01 SOWR 030600
        AAXX 03061
        12375 11250 83403 11055 21061 39962 40094 51007 71022 876//
        333 11017 21065 32005 47023 70008 87704 91204 93093=
        12250 11361 80901 10047 20030 30014 40104 53006 60002 702// 886//
        333 10058 20046 31004 88709 91201 93000=
        12295 11230 81301 11067 333 4/998 70103=
        12330 11/04 90903 333 41997 55/// 40123=
        12424 17001 80000 10000 333 10019 21024 34103 55014 40555 88701=
        12465 11140 80503 10048 333 47999=
        12566 NIL=
    """.trimIndent()

    @Test fun theMorningsBulletinSaysHowDeepTheSnowIs() {
        val read = GroundSnow.parse(bulletin, now).associate { it.station to it.cm }
        assertEquals(23f, read["12375"])
        assertEquals("an observer who reports none has none", 0f, read["12250"])
        assertEquals(GroundSnow.PATCHES, read["12295"])
        assertEquals("a 4 behind a 5 is radiation", GroundSnow.TRACE, read["12330"])
        assertFalse("a machine that says nothing knows nothing", "12424" in read)
        assertFalse("999: it could not be measured", "12465" in read)
        assertFalse("12566" in read)
        assertTrue(GroundSnow.parse(bulletin, now).all { it.time == Instant.parse("2027-01-03T06:00:00Z") })
    }

    @Test fun theBulletinsDayCrossesTheMonthAndGoesStale() {
        val last = bulletin.replace("AAXX 03061", "AAXX 31061")
        val read = GroundSnow.parse(last, Instant.parse("2027-01-01T05:00:00Z"))
        assertEquals(Instant.parse("2026-12-31T06:00:00Z"), read.first().time)
        assertNotNull(GroundSnow.nearest(read, warsaw, Instant.parse("2027-01-01T05:00:00Z")))
        assertNull(GroundSnow.nearest(read, warsaw, Instant.parse("2027-01-01T14:00:00Z")))
        assertTrue(GroundSnow.parse("<html>404</html>", now).isEmpty())
        assertTrue(GroundSnow.parse("", now).isEmpty())
    }

    @Test fun theNearestStationThatKnowsAnswers() {
        val read = GroundSnow.parse(bulletin, now)
        assertEquals("12375", GroundSnow.nearest(read, warsaw, now)!!.first.code)
        assertNull("the sea", GroundSnow.nearest(read, GeoPoint(57.5, 18.5), now))
        // Everybody in Poland has a station in reach.
        for (city in HouseClimate.stations) assertTrue(city.name, GroundSnow.stations.minOf { it.at.distanceTo(city.at) } < 110)
        assertEquals(GroundSnow.stations.size, GroundSnow.stations.map { it.code }.toSet().size)
    }

    @Test fun theListOfGaugesCoversTheCountry() {
        val all = RainGauge.read(File("src/main/assets/weather/gauges.txt").readText())
        assertTrue("${all.size}", all.size > 250)
        assertEquals(all.size, all.map { it.code }.toSet().size)
        assertTrue(all.all { it.at.lat in 49.0..55.0 && it.at.lon in 14.0..24.3 && it.name.isNotBlank() && it.code.all(Char::isDigit) })
        for (city in HouseClimate.stations) {
            val near = RainGauge.near(all, city.at)
            assertTrue(city.name, near.isNotEmpty())
            assertEquals(near.sortedBy { it.at.distanceTo(city.at) }, near)
        }
    }

    private val gauge = RainGauge("1", "Próbna", warsaw)

    private fun rain(mm: String?, celsius: String?, at: String = "2027-01-03 09:10:00") = Rainfall.of(gauge, now) {
        mapOf("opad_10min" to mm, "opad_10min_data" to at, "temperatura_powietrza" to celsius, "temperatura_powietrza_data" to at)[it]
    }

    @Test fun anOldOrBrokenGaugeIsNoGauge() {
        assertEquals(0.4f, rain("0.4", "-2.1")!!.mm)
        assertEquals(-2.1f, rain("0.4", "-2.1")!!.celsius)
        assertNull(rain("0.4", null)!!.celsius)
        assertNull(rain("28.7", "3", "2026-12-19 06:20:00"))
        assertNull(rain(null, "3"))
        assertNull(rain("-1", "3"))
        assertNull(rain("0.4", "3", "kiedyś"))
    }

    private fun sky(sky: SkyCover, falls: Falling = Falling.NOTHING, fall: Float = 0.55f, celsius: Float? = null) = Observation(now, sky, falls, fall, celsius = celsius)
    private fun lying(cm: Float) = SnowDepth("12375", cm, now)

    @Test fun snowLiesUnderAClearSky() {
        val o = Outside.of(sky(SkyCover.CLEAR), 8.0, rain("0", "-6"), lying(23f))
        assertEquals(SkyCover.CLEAR, o.sky)
        assertEquals(Falling.NOTHING, o.falls)
        assertEquals(23f, o.cover)
    }

    @Test fun theGaugeSaysWhetherItFallsHereAndTheThermometerWhat() {
        assertEquals(Falling.SNOW, Outside.of(sky(SkyCover.OVERCAST), 60.0, rain("0.3", "-1"), null).falls)
        assertEquals(Falling.RAIN, Outside.of(sky(SkyCover.OVERCAST), 60.0, rain("0.3", "4"), null).falls)
        assertEquals("the airport's thermometer, when the gauge has none", Falling.SNOW, Outside.of(sky(SkyCover.OVERCAST, celsius = -3f), 60.0, rain("0.3", null), null).falls)
        assertEquals("thawing snow drips", Falling.NOTHING, Outside.of(sky(SkyCover.CLEAR), 5.0, rain("0.4", "2"), lying(9f)).falls)
        val far = Outside.of(sky(SkyCover.OVERCAST, Falling.RAIN), 60.0, rain("0", "4"), null)
        assertEquals("rain at a far airport, dry here", Falling.NOTHING, far.falls)
        assertEquals("but its clouds are ours too", SkyCover.OVERCAST, far.sky)
        assertEquals("a drizzle the gauge does not feel", Falling.RAIN, Outside.of(sky(SkyCover.OVERCAST, Falling.RAIN, 0.32f), 9.0, rain("0", "4"), null).falls)
        assertEquals("the airport's snow, thawed on the way here", Falling.RAIN, Outside.of(sky(SkyCover.OVERCAST, Falling.SNOW), 60.0, rain("0.4", "5"), null).falls)
    }

    @Test fun whatFallsNeverChangesTheSky() {
        for (cover in SkyCover.entries) for (falls in Falling.entries) for (mm in listOf(null, "0", "0.4")) for (c in listOf("-4", "6")) {
            val o = Outside.of(sky(cover, falls), 12.0, mm?.let { rain(it, c) }, null)
            assertEquals(cover, o.sky)
        }
        val sunny = Outside.of(sky(SkyCover.SCATTERED, Falling.SNOW, 0.32f), 9.0, rain("0.1", "-5"), lying(12f))
        assertEquals(Outside(SkyCover.SCATTERED, Falling.SNOW, sunny.fall, 12f, sunny.wind), sunny)
    }

    @Test fun harderFallShowsHarder() {
        val falls = listOf("0.1", "0.3", "0.6", "1.5").map { Outside.of(sky(SkyCover.OVERCAST, Falling.SNOW), 5.0, rain(it, "-2"), null).fall }
        assertEquals(falls.sorted(), falls)
        assertTrue(falls.first() < falls.last() && falls.all { it in 0f..1f })
    }

    @Test fun newSnowLiesBeforeAnybodyMeasuredItAndNothingIsInvented() {
        assertTrue(Outside.of(sky(SkyCover.OVERCAST, Falling.SNOW), 5.0, rain("0.3", "-2"), lying(0f)).cover in 1f..3f)
        assertEquals(23f, Outside.of(sky(SkyCover.OVERCAST, Falling.SNOW), 5.0, null, lying(23f)).cover)
        assertEquals("wet snow above freezing melts", 0f, Outside.of(sky(SkyCover.OVERCAST, Falling.SNOW), 5.0, rain("0.3", "2"), lying(0f)).cover)
        val nothing = Outside.of(null, 5.0, null, null)
        assertEquals(SkyCover.OVERCAST, nothing.sky)
        assertEquals(Falling.NOTHING, nothing.falls)
        assertEquals(0f, nothing.cover)
        assertEquals(HouseWeather.MOST_COVER, Outside.of(null, 5.0, null, lying(140f)).cover)
    }

    @Test fun thePlaceKeptIsRough() {
        assertEquals(GeoPoint(52.2, 21.0), GeoPoint(52.2297, 21.0122).rounded())
    }

    @Test fun theSnowSliderStopsAtWholeCentimetresAndComesBack() {
        assertEquals(0f, snowDepth(0f)); assertEquals(HouseWeather.MOST_COVER, snowDepth(1f))
        val stops = (0..200).map { snowDepth(it / 200f) }.distinct()
        assertEquals(stops.sorted(), stops)
        assertTrue(stops.containsAll(listOf(1f, 5f, 9f, 20f, 45f)))
        for (cm in stops) assertEquals(cm, snowDepth(snowPlace(cm)))
    }
}
