package com.buildplan.preview

import androidx.compose.ui.text.AnnotatedString
import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.Money
import com.buildplan.preview.ui.AmountGrouping
import com.buildplan.preview.ui.amountInput
import com.buildplan.preview.ui.groupAmount
import org.junit.Assert.assertEquals
import org.junit.Test
import com.buildplan.preview.ui.CostDraft
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.progress.ConstructionStageKey as Stage
import java.time.LocalDate

/** K1.7: what the amount field lets in, how it is drawn grouped, and that the cursor maps both ways. */
class CostAmountInputTest {
    @Test
    fun `pasted amounts retain groszy and invalid paste never becomes a smaller positive expense`() {
        val draft = CostDraft(null, LocalDate.of(2026, 1, 1))
        draft.chooseCategory(requireNotNull(CostCatalog.builtIn("roof")))
        for (text in listOf("1.234,56 zł", "1234.56", "1 234,56 PLN", "1 234,56")) {
            draft.amountText = amountInput(text)
            assertEquals(Money.pln(123456), draft.toCost("a", 0, "Dach")?.amount)
        }
        for (text in listOf("-120", "12,345", "12,3,4", "1.234", "0", "9999999999999999999", "2x100", "123 45")) {
            draft.amountText = amountInput(text)
            assertEquals(false, draft.canSave)
            assertEquals(null, draft.toCost("a", 0, "Dach"))
        }
    }

    @Test
    fun `category suggestion can be restored after manual override or explicit no stage`() {
        val d = CostDraft(null, LocalDate.of(2026, 1, 1))
        val roof = requireNotNull(CostCatalog.builtIn("roof"))
        val walls = requireNotNull(CostCatalog.builtIn("walls"))
        d.chooseCategory(walls)
        assertEquals(Stage.WALLS, d.stage)
        d.chooseStage(null)
        d.chooseCategory(roof)
        assertEquals(null, d.stage)
        d.chooseStage(Stage.DESIGN)
        d.chooseCategory(walls)
        assertEquals(Stage.DESIGN, d.stage)
        d.suggestStage(walls)
        assertEquals(Stage.WALLS, d.stage)
        d.chooseCategory(roof)
        assertEquals(Stage.ROOF, d.stage)
    }

    @Test
    fun `a split cannot overflow an intermediate multiplication`() {
        val max = Money.pln(Long.MAX_VALUE)
        val parts = Shares.allocate(max, listOf(5000, 0, 5000))
        assertEquals(listOf(Money.pln(Long.MAX_VALUE / 2 + 1), Money.pln(0), Money.pln(Long.MAX_VALUE / 2)), parts)
        assertEquals(max, Money.sum(Shares.allocate(max, Shares.equal(7)), max.currency))
    }

    private val nnbsp = ' '

    @Test
    fun `valid amounts normalize while ambiguous input stays visible`() {
        assertEquals("1250,5", amountInput("1 250.5"))
        assertEquals("1250,555", amountInput("1250,555"))
        assertEquals("12,3,4", amountInput("12,3,4"))
        assertEquals("", amountInput("zł"))
        assertEquals("", amountInput(""))
        assertEquals("7", amountInput("007"))
        assertEquals("0", amountInput("0"))
        assertEquals("0,5", amountInput(",5"))
        assertEquals("0,05", amountInput("00,05"))
        assertEquals("1234567890123", amountInput("1234567890123"))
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
