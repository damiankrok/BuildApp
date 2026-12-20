package com.buildplan.preview

import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.Money
import com.buildplan.preview.presentation.ScenePresentation
import com.buildplan.preview.ui.amountKey
import org.junit.Assert.*
import org.junit.Test

class AmountPadTest {
    private fun type(keys: String, currency: CurrencyCode = CurrencyCode.PLN) =
        keys.fold("") { text, key -> amountKey(text, key, currency) }

    @Test fun leadingCommaAndOnlyOneDecimalSeparator() {
        assertEquals("0,", type(","))
        assertEquals("0,07", type(",,0,7"))
        assertEquals("7,50", type("0007,5000"))
        assertEquals("123,45", type("123,456", CurrencyCode.EUR))
        assertEquals(Money(12345, CurrencyCode.PLN), Money.parse(type("123,45")))
    }

    @Test fun deletingNeverClearsMoreThanOneCharacter() {
        assertEquals("",type("⌫⌫"))
        assertEquals("12,",type("12,30⌫⌫"))
        assertEquals("123",type("12,30⌫⌫⌫3"))
        assertEquals("17,09",type("17,05⌫9"))
        assertEquals("12",type("1-2x"))
    }

    @Test fun overflowStopsAtTheLastRepresentableAmount() {
        val valid = "92233720368547758"
        assertEquals(valid,type(valid+"9"))
        assertEquals(valid+",0",type(valid+",08"))
        assertEquals(Money(Long.MAX_VALUE,CurrencyCode.PLN),Money.parse(type(valid+",07")))
    }

    @Test fun scenePreparationReportsOrderedMilestonesAndReservesCompletionForUpload() {
        val steps = mutableListOf<Int>()
        ScenePresentation.of(TestScenes.scene(OpeningMotionTest.SHOWCASE)) { steps.add(it) }
        assertTrue(steps.size >= 4)
        assertTrue(steps.all { it in 24..83 })
        assertTrue(steps.zipWithNext().all { (a,b) -> a < b })
    }
}
