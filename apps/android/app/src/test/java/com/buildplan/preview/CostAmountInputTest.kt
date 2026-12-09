package com.buildplan.preview

import androidx.compose.ui.text.AnnotatedString
import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.Money
import com.buildplan.preview.ui.AmountGrouping
import com.buildplan.preview.ui.amountInput
import com.buildplan.preview.ui.groupAmount
import org.junit.Assert.assertEquals
import org.junit.Test

/** K1.7: what the amount field lets in, how it is drawn grouped, and that the cursor maps both ways. */
class CostAmountInputTest {
    private val nnbsp = ' '

    @Test
    fun `only figures and one comma get in, two places at most`() {
        assertEquals("1250,5", amountInput("1 250.5"))
        assertEquals("1250,55", amountInput("1250,555"))
        assertEquals("12,34", amountInput("12,3,4")) // a second comma is dropped, the figure stays
        assertEquals("", amountInput("zł"))
        assertEquals("", amountInput(""))
        assertEquals("7", amountInput("007"))
        assertEquals("0", amountInput("0"))
        assertEquals("0,5", amountInput(",5"))
        assertEquals("0,05", amountInput("00,05"))
        assertEquals("123456789012", amountInput("1234567890123"))
    }

    @Test
    fun `what gets in is what Money reads`() {
        assertEquals(Money(125050, CurrencyCode.PLN), Money.parse(amountInput("1 250,50")))
        assertEquals(Money(5, CurrencyCode.PLN), Money.parse(amountInput(",05")))
    }

    @Test
    fun `thousands are grouped while typed`() {
        assertEquals("12${nnbsp}450,00", groupAmount("12450,00"))
        assertEquals("1${nnbsp}000${nnbsp}000", groupAmount("1000000"))
        assertEquals("999", groupAmount("999"))
        assertEquals("", groupAmount(""))
        assertEquals("0,5", groupAmount("0,5"))
    }

    @Test
    fun `the cursor maps between the typed and the drawn figures`() {
        val t = AmountGrouping.filter(AnnotatedString("12450,5"))
        assertEquals("12${nnbsp}450,5", t.text.text)
        val m = t.offsetMapping
        assertEquals(0, m.originalToTransformed(0))
        assertEquals(1, m.originalToTransformed(1))
        assertEquals(3, m.originalToTransformed(2)) // before "4", after the separator
        assertEquals(8, m.originalToTransformed(7))
        for (o in 0..7) assertEquals(o, m.transformedToOriginal(m.originalToTransformed(o)))
        assertEquals(2, m.transformedToOriginal(2)) // on the separator: the figure after it
    }
}
