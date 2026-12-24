package com.buildplan.preview

import android.content.SharedPreferences
import com.buildplan.preview.presentation.*
import com.buildplan.preview.ui.ClimateSettings
import com.buildplan.preview.ui.fallPlace
import com.buildplan.preview.ui.fallStrength
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

/** The three choices of the weather panel: each its own, all of them remembered, and what a phone with 1417 brings along. */
class WeatherChoiceTest {
    /** What the app keeps, without a phone. */
    private class Kept(vararg start: Pair<String, Any>) : SharedPreferences, SharedPreferences.Editor {
        val held = start.toMap(HashMap())
        override fun getAll() = held
        override fun getString(k: String, d: String?) = held[k] as String? ?: d
        override fun getStringSet(k: String, d: MutableSet<String>?) = d
        override fun getInt(k: String, d: Int) = held[k] as Int? ?: d
        override fun getLong(k: String, d: Long) = held[k] as Long? ?: d
        override fun getFloat(k: String, d: Float) = held[k] as Float? ?: d
        override fun getBoolean(k: String, d: Boolean) = held[k] as Boolean? ?: d
        override fun contains(k: String) = k in held
        override fun edit() = this
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        private fun put(k: String, v: Any?) = apply { if (v == null) held.remove(k) else held[k] = v }
        override fun putString(k: String, v: String?) = put(k, v)
        override fun putStringSet(k: String, v: MutableSet<String>?) = put(k, v)
        override fun putInt(k: String, v: Int) = put(k, v)
        override fun putLong(k: String, v: Long) = put(k, v)
        override fun putFloat(k: String, v: Float) = put(k, v)
        override fun putBoolean(k: String, v: Boolean) = put(k, v)
        override fun remove(k: String) = put(k, null)
        override fun clear() = apply { held.clear() }
        override fun commit() = true
        override fun apply() = Unit
    }

    private val now = Instant.parse("2026-12-22T11:00:00Z")

    @Test fun whatWasChosenIn1417IsStillThere() {
        fun old(word: String, vararg more: Pair<String, Any>) = ClimateSettings(Kept("weather.sky" to word, "weather.live" to false, "weather.minutes" to 720, *more)).resolved(now)
        fun check(w: HouseWeather, sky: SkyCover, falls: Falling, cover: Float) = assertEquals(Triple(sky, falls, cover), Triple(w.sky, w.falls, w.cover))
        check(old("CLEAR"), SkyCover.CLEAR, Falling.NOTHING, 0f)
        check(old("CLOUD"), SkyCover.OVERCAST, Falling.NOTHING, 0f)
        check(old("RAIN"), SkyCover.OVERCAST, Falling.RAIN, 0f)
        check(old("SNOW"), SkyCover.OVERCAST, Falling.SNOW, HouseWeather.USUAL_COVER)
        check(old("FOG"), SkyCover.FOG, Falling.NOTHING, 0f)
        check(old("CLEAR", "weather.cover" to 35f), SkyCover.CLEAR, Falling.NOTHING, 35f)
        check(old("SNOW", "weather.cover" to 5f), SkyCover.OVERCAST, Falling.SNOW, 5f)
        assertEquals(HouseWeather.USUAL_FALL, old("RAIN").fall, 0f)
        check(old("something else"), SkyCover.CLEAR, Falling.NOTHING, 0f)
        check(ClimateSettings(Kept()).resolved(now), SkyCover.CLEAR, Falling.NOTHING, 0f)
    }

    @Test fun everyStartIsASunnyNoonWhateverWasLeft() {
        val kept = Kept("weather.clouds" to "OVERCAST", "weather.falls" to "SNOW", "weather.cover" to 40f, "weather.live" to true, "weather.station" to "EPKK", "weather.minutes" to 1410)
        val before = HashMap(kept.held)
        val s = ClimateSettings(kept)
        s.sunnyNoon()
        val w = s.resolved(now)
        assertEquals(listOf(SkyCover.CLEAR, Falling.NOTHING, 0f), listOf(w.sky, w.falls, w.cover))
        assertTrue("the sun stands high", w.clock!!.sun.altitude > 40)
        assertEquals("nothing is written by a start", before, kept.held)
        assertNotNull("the followed place is one touch away", s.station)
    }

    @Test fun eachChoiceLeavesTheOthersAndAllAreRemembered() {
        val kept = Kept("weather.sky" to "RAIN", "weather.live" to false)
        ClimateSettings(kept).apply {
            choose(SkyCover.CLEAR)
            assertEquals(Falling.RAIN, falls)
            drop(Falling.SNOW)
            blow(0.9f)
            lay(12f)
        }
        val again = ClimateSettings(kept).resolved(now)
        assertEquals(listOf(SkyCover.CLEAR, Falling.SNOW, 0.9f, 12f), listOf(again.sky, again.falls, again.fall, again.cover))
        assertFalse("the old word is gone", "weather.sky" in kept.held)
    }

    @Test fun snowOutlastsItsFallAndNewSnowLies() {
        val s = ClimateSettings(Kept())
        s.drop(Falling.SNOW)
        assertEquals(HouseWeather.USUAL_COVER, s.shown(now).cover, 0f)
        s.drop(Falling.NOTHING)
        assertEquals("it does not vanish with the last flake", HouseWeather.USUAL_COVER, s.shown(now).cover, 0f)
        s.drop(Falling.RAIN)
        assertEquals(HouseWeather.USUAL_COVER, s.shown(now).cover, 0f)
        s.lay(0f)
        s.drop(Falling.SNOW)
        assertEquals("a cleared yard is snowed in again", HouseWeather.USUAL_COVER, s.shown(now).cover, 0f)
    }

    @Test fun aFingerOnASliderWritesOnlyWhenItLifts() {
        val kept = Kept()
        val s = ClimateSettings(kept)
        s.drop(Falling.RAIN)
        val before = HashMap(kept.held)
        for (i in 0..20) s.blow(i / 20f, done = false)
        assertEquals(before, kept.held)
        assertEquals("never nothing", ClimateSettings.LEAST_FALL, ClimateSettings(kept).run { blow(0f); fall }, 0f)
        for (t in listOf(0f, 0.3f, 1f)) assertEquals(t, fallPlace(fallStrength(t)), 1e-5f)
    }

    @Test fun aTouchWhileFollowingTheWeatherOutsideGoesOnByHand() {
        val kept = Kept("weather.live" to true, "weather.station" to "EPKK", "weather.clouds" to "FOG", "weather.falls" to "RAIN", "weather.cover" to 40f)
        val s = ClimateSettings(kept)
        // No report yet: the panel and the house show the same clouds.
        assertEquals(SkyCover.OVERCAST, s.shown(now).sky)
        assertEquals(s.shown(now).sky, s.resolved(now).sky)
        s.blow(0.8f)
        assertFalse(s.live)
        assertEquals("the rest stays where the outside had it", SkyCover.OVERCAST to Falling.NOTHING, s.sky to s.falls)
        assertEquals(0f, s.shown(now).cover, 0f)
        s.follow()
        assertTrue(s.live && kept.held["weather.live"] == true)
        s.hold()
        assertFalse(s.live)
        assertEquals(false, kept.held["weather.live"])
    }
}
