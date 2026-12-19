package com.buildplan.preview

import androidx.compose.ui.text.AnnotatedString
import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.CostTarget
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

    @Test fun pastedCurrencyMustMatchTheBookAndCannotBeRepeated() {
        for (invalid in listOf("99 zł", "20 PLN", "10 eur eur", "9 EUR zł")) {
            assertEquals(null, Money.parse(amountInput(invalid, CurrencyCode.EUR), CurrencyCode.EUR))
        }
        assertEquals("1234,56", amountInput("1.234,56 EUR", CurrencyCode.EUR))
        assertEquals("4,50", amountInput("4.50 €", CurrencyCode.EUR))
        assertEquals("17", amountInput("17 pln"))
        assertEquals(null, Money.parse(amountInput("17 PLN zł")))
    }

    @Test fun typeAndStageAreSuggestedUntilPinnedAndNeverSilentlyChangeOnEdit() {
        val d = CostDraft(null, LocalDate.of(2026,1,1))
        d.chooseCategory(CostCatalog.builtIn("formalities_design")!!)
        d.amountText = "1200"
        d.name = "Adaptacja projektu"
        assertEquals(Stage.DESIGN, d.stage)
        assertEquals(CostType.SERVICE,d.type)
        d.name = "Pozwolenie na budowę"
        assertEquals(Stage.PERMITS, d.stage)
        assertEquals(CostType.FORMALITIES,d.type)
        d.chooseType(CostType.OTHER)
        d.chooseStage(null)
        d.chooseCategory(CostCatalog.builtIn("transport")!!)
        assertEquals(CostType.OTHER,d.type)
        val saved = d.toCost("id",1,"Dostawa")!!
        val edit = CostDraft(saved,d.date)
        assertEquals(false,edit.hasChanges)
        edit.name = "Transport"
        assertEquals(CostType.OTHER,edit.type)
        assertEquals(null,edit.stage)
        edit.chooseType(null)
        assertEquals(CostType.TRANSPORT,edit.type)
        edit.chooseCategory(CostCatalog.builtIn("equipment_tools")!!)
        edit.name = "Wynajem rusztowania"
        assertEquals(CostType.RENTAL,edit.type)
        edit.chooseCategory(CostCatalog.builtIn("walls")!!)
        edit.name = "Robocizna przy ścianach"
        assertEquals(CostType.LABOR,edit.type)
    }

    @Test fun displayedRoomAmountsMatchTheSavedInvoiceAndExplicitManualSharesWin() {
        val d = CostDraft(null, LocalDate.of(2026,1,1))
        d.chooseCategory(CostCatalog.builtIn("flooring")!!)
        d.amountText = "100000"
        repeat(3) { d.toggleRoom(RoomRef("id-$it")) }
        fun checkSaved(amounts: List<Long>) {
            val bill = d.toCost("id",0,"Podłoga")!!
            assertEquals(amounts,d.splitAmounts.map { it.minorUnits })
            assertEquals(d.splitAmounts,(bill.target as CostTarget.Rooms).split(bill.amount).map { it.second })
            assertEquals(d.splitAmounts,CostDraft(bill,d.date).splitAmounts)
        }
        checkSaved(listOf(3333334L,3333333L,3333333L))
        d.setShareBasisPoints(listOf(1000,2000,7000))
        checkSaved(listOf(1000000L,2000000L,7000000L))
        d.equalShares()
        checkSaved(listOf(3333334L,3333333L,3333333L))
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
