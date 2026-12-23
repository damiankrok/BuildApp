package com.buildplan.preview

import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.ui.edit.EditColours
import com.buildplan.preview.ui.edit.EditNumbers
import com.buildplan.preview.ui.edit.EditUnit
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Numbers of the house as people say them and type them. */
class HouseEditNumbersTest {
    private fun say(type: String, v: Double) = EditNumbers.say(type, v).replace('\u00A0', ' ')

    @Test fun aSizeIsSaidTheWayPeopleSayIt() {
        assertEquals("3,40 m", say("LENGTH", 3.4))
        assertEquals("12 cm", say("LENGTH", 0.12))
        assertEquals("9,5 cm", say("LENGTH", 0.095))
        assertEquals("99,9 cm", say("LENGTH", 0.999))
        assertEquals("1,00 m", say("LENGTH", 0.9997))
        assertEquals("0 cm", say("LENGTH", -0.0001))
        assertEquals("−15 cm", say("LENGTH", -0.15))
        assertEquals("35°", say("ANGLE", 35.0))
        assertEquals("22,5°", say("ANGLE", 22.5))
        assertEquals("4", say("COUNT", 4.0))
    }

    private fun read(text: String, unit: EditUnit, min: Double? = 0.3, max: Double? = 6.0, pinned: Boolean = false) = EditNumbers.read(text, "LENGTH", unit, pinned, min, max)

    @Test fun theUnitThatMakesSenseIsTheOneMeant() {
        assertEquals(0.9, read("90", EditUnit.METRE)!!.value, 1e-9)
        assertEquals(EditUnit.CENTIMETRE, read("90", EditUnit.METRE)!!.unit)
        assertEquals(1.2, read("1,2", EditUnit.CENTIMETRE)!!.value, 1e-9)
        assertEquals(3.4, read("3,40", EditUnit.METRE)!!.value, 1e-9)
        assertEquals(2.1, read("210", EditUnit.CENTIMETRE)!!.value, 1e-9)
        // Neither fits: it is what it says, and it does not fit.
        assertFalse(read("7000", EditUnit.METRE)!!.fits)
        // The owner chose the unit: nothing is guessed.
        assertFalse(read("90", EditUnit.METRE, pinned = true)!!.fits)
    }

    @Test fun aUnitWrittenDownIsBelieved() {
        assertEquals(0.12, read("12 cm", EditUnit.METRE, min = 0.0)!!.value, 1e-9)
        assertEquals(3.4, read("3,4 m", EditUnit.CENTIMETRE)!!.value, 1e-9)
        assertEquals(3.4, read("3 m 40", EditUnit.METRE)!!.value, 1e-9)
        assertEquals(3.05, read("3m 05 cm", EditUnit.METRE)!!.value, 1e-9)
        assertEquals(0.015, read("15 mm", EditUnit.METRE, min = 0.0)!!.value, 1e-9)
        for (nothing in listOf("", ",", "m", "abc", "1,2,3")) assertNull(nothing, read(nothing, EditUnit.METRE))
    }

    @Test fun anAngleAndACountHaveNoUnitToGuess() {
        assertEquals(38.0, EditNumbers.read("38", "ANGLE", EditUnit.DEGREE, false, 5.0, 60.0)!!.value, 0.0)
        assertFalse(EditNumbers.read("80", "ANGLE", EditUnit.DEGREE, false, 5.0, 60.0)!!.fits)
        assertEquals(3.0, EditNumbers.read("3", "COUNT", EditUnit.PIECE, false, 1.0, 6.0)!!.value, 0.0)
    }

    @Test fun aTapGoesToTheNextRoundValueAndNeverPastALimit() {
        val p = EditParam("width", type = "LENGTH", min = 0.4, max = 1.5, step = 0.05)
        assertEquals(1.05, EditNumbers.step(p, 1.03, true), 1e-9)
        assertEquals(1.0, EditNumbers.step(p, 1.03, false), 1e-9)
        assertEquals(1.1, EditNumbers.step(p, 1.05, true), 1e-9)
        assertEquals(1.5, EditNumbers.step(p, 1.48, true), 1e-9)
        assertEquals(1.5, EditNumbers.step(p, 1.5, true), 1e-9)
        assertEquals(0.4, EditNumbers.step(p, 0.41, false), 1e-9)
        assertEquals("nothing said yet starts at the least", 0.4, EditNumbers.step(p, null, true), 1e-9)
        assertEquals(JsonPrimitive(3L), EditNumbers.json(EditParam("count", type = "COUNT"), 3.0))
    }

    @Test fun aColourGoesThereAndBack() {
        for (rgb in listOf(0x000000, 0xffffff, 0xa5563c, 0x383e42, 0xb9c9d1, 0x00ff00, 0xff00ff)) {
            val (h, s, v) = EditColours.hsv(rgb)
            assertTrue(EditColours.hex(rgb), EditColours.distance(rgb, EditColours.rgb(h, s, v)) <= 3)
        }
        assertEquals("#0a0b0c", EditColours.hex(0x0a0b0c))
        assertEquals(0xa5563c, EditColours.parse("#A5563c"))
        assertNull(EditColours.parse("red"))
    }

    @Test fun theHousesOwnColoursComeFirstAndOnce() {
        val own = EditColours.ofHouse(TestScenes.scene(OpeningMotionTest.SHOWCASE))
        assertTrue(own.toString(), own.size in 2..6)
        for (i in own.indices) for (j in 0 until i) assertTrue(EditColours.distance(own[i], own[j]) >= 18)
    }
}
