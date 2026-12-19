package com.buildplan.preview

import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.costs.Quantity
import com.buildplan.preview.costs.QuantityUnit
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.HouseId
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** K1: money, quantities, the room split, the catalog and the book — the rules, without Android. */
class CostModelTest {
    private val nbsp = ' '

    @Test
    fun `money refuses overflow and mixed currencies`() {
        assertThrows(ArithmeticException::class.java) { Money.pln(Long.MAX_VALUE) + Money.pln(1) }
        assertThrows(ArithmeticException::class.java) { Money.pln(Long.MAX_VALUE / 2 + 1) * 2 }
        assertThrows(IllegalArgumentException::class.java) { Money.pln(100) + Money(100, CurrencyCode.EUR) }
        assertThrows(IllegalArgumentException::class.java) { Money.sum(listOf(Money.pln(1), Money(1, CurrencyCode.EUR)), CurrencyCode.PLN) }
        assertEquals(Money.zero(CurrencyCode.PLN), Money.sum(emptyList(), CurrencyCode.PLN))
        assertEquals(Money.pln(12_845_000), Money.ofMajorUnits(128_450, CurrencyCode.PLN))
    }

    @Test
    fun `typed amounts are read exactly or not at all`() {
        assertEquals(Money.pln(12_845_000), Money.parse("128 450"))
        assertEquals(Money.pln(123_456), Money.parse("1${nbsp}234,56"))
        assertEquals(Money.pln(1_250), Money.parse("12.5"))
        assertEquals(Money.pln(5), Money.parse(",05"))
        assertEquals(Money.pln(10_000), Money.parse("100 zł"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("1,234"))
        assertNull(Money.parse("1.2.3"))
        assertNull(Money.parse("-5"))
        assertNull(Money.parse("abc"))
        assertNull("overflow is not an amount", Money.parse("999999999999999999999"))
    }

    @Test
    fun `money reads in Polish, groszy only when there are any`() {
        assertEquals("128${nbsp}450${nbsp}zł", MoneyText.format(Money.pln(12_845_000)))
        assertEquals("1${nbsp}234,56${nbsp}zł", MoneyText.format(Money.pln(123_456)))
        assertEquals("0,01${nbsp}zł", MoneyText.format(Money.pln(1)))
        assertEquals("999${nbsp}zł", MoneyText.format(Money.pln(99_900)))
        assertEquals("1234,50", MoneyText.editable(Money.pln(123_450)))
        assertEquals(Money.pln(123_450), Money.parse(MoneyText.editable(Money.pln(123_450))))
    }

    @Test
    fun `quantities are exact thousandths`() {
        assertEquals(2_500L, Quantity.parseThousandths("2,5"))
        assertEquals(125L, Quantity.parseThousandths("0.125"))
        assertEquals(12_000L, Quantity.parseThousandths("12"))
        assertNull(Quantity.parseThousandths("0"))
        assertNull(Quantity.parseThousandths("1,2345"))
        assertEquals("2,5", Quantity.format(2_500))
        assertEquals("12", Quantity.format(12_000))
        assertThrows(IllegalArgumentException::class.java) { Quantity(0, QuantityUnit.KILOGRAM) }
        assertEquals(QuantityUnit.entries.size, QuantityUnit.entries.map { it.key }.toSet().size)
    }

    @Test
    fun `equal shares sum exactly, the odd basis points going to the first rooms`() {
        assertEquals(listOf(3334, 3333, 3333), Shares.equal(3))
        assertEquals(listOf(10_000), Shares.equal(1))
        for (n in 1..12) assertEquals(Shares.FULL, Shares.equal(n).sum())
    }

    @Test
    fun `one grosz across three rooms goes to the first, and parts always sum to the amount`() {
        assertEquals(listOf(Money.pln(1), Money.pln(0), Money.pln(0)), Shares.allocate(Money.pln(1), Shares.equal(3)))
        assertEquals(listOf(Money.pln(1), Money.pln(1), Money.pln(0)), Shares.allocate(Money.pln(2), Shares.equal(3)))
        // 100 zł in thirds: 33,34 + 33,33 + 33,33
        assertEquals(listOf(3_334L, 3_333L, 3_333L), Shares.allocate(Money.pln(10_000), Shares.equal(3)).map { it.minorUnits })
        // the largest remainder wins before the order does
        assertEquals(listOf(0L, 1L), Shares.allocate(Money.pln(1), listOf(4_000, 6_000)).map { it.minorUnits })
        val random = java.util.Random(7)
        repeat(500) {
            val n = 1 + random.nextInt(5)
            var shares = Shares.equal(n)
            repeat(3) { if (n > 1) shares = Shares.moveDivider(shares, random.nextInt(n - 1), random.nextInt(Shares.FULL + 1), step = 1) }
            val amount = Money.pln(random.nextInt(10_000_000).toLong())
            val parts = Shares.allocate(amount, shares)
            assertEquals(amount, Money.sum(parts, CurrencyCode.PLN))
            assertTrue(parts.all { !it.isNegative })
        }
    }

    @Test
    fun `a divider moves only its two rooms, snapped and held between its neighbours, even at the extremes`() {
        val three = Shares.equal(3)
        assertEquals(listOf(5_000, 1_667, 3_333), Shares.moveDivider(three, 0, 4_960))
        assertEquals(listOf(0, 6_667, 3_333), Shares.moveDivider(three, 0, -300))
        assertEquals(listOf(3_334, 6_666, 0), Shares.moveDivider(three, 1, 12_000))
        // a room squeezed to 0 % between two dividers on one spot can open again from either side
        val squeezed = Shares.moveDivider(three, 1, 3_334)
        assertEquals(listOf(3_334, 0, 6_666), squeezed)
        assertEquals(listOf(3_000, 334, 6_666), Shares.moveDivider(squeezed, 0, 3_000))
        assertEquals(listOf(3_334, 1_666, 5_000), Shares.moveDivider(squeezed, 1, 5_000))
        assertEquals(listOf(10_000, 0), Shares.moveDivider(listOf(5_000, 5_000), 0, 10_400))
    }

    @Test
    fun `a rooms target holds shares summing to exactly 100 percent, each room once`() {
        assertThrows(IllegalArgumentException::class.java) { CostTarget.Rooms(listOf(RoomShare(RoomRef.table("GROUND#1"), 5_000), RoomShare(RoomRef.table("GROUND#2"), 4_999))) }
        assertThrows(IllegalArgumentException::class.java) { CostTarget.Rooms(listOf(RoomShare(RoomRef.table("GROUND#1"), 5_000), RoomShare(RoomRef.table("GROUND#1"), 5_000))) }
        assertThrows(IllegalArgumentException::class.java) { CostTarget.Rooms(emptyList()) }
        val rooms = CostTarget.Rooms(Shares.reset(listOf("GROUND#4", "GROUND#3", "ATTIC#2").map { RoomRef.table(it) }))
        assertEquals(Money.pln(100_001), Money.sum(rooms.split(Money.pln(100_001)).map { it.second }, CurrencyCode.PLN))
    }

    @Test
    fun `catalog keys are stable, each mapped to its suggested stage`() {
        assertEquals(
            listOf(
                "formalities_design", "groundworks_foundations", "walls", "floor_slab", "roof", "windows_doors_gate", "electrical",
                "water_sewage", "heating", "plastering", "screed", "drywall", "insulation_facade", "flooring", "bathroom_fixtures",
                "painting", "kitchen_fitted_furniture", "garage", "site_garden", "equipment_tools", "transport", "site_utilities",
            ),
            CostCatalog.BUILT_IN.map { it.key },
        )
        assertEquals(ConstructionStageKey.ROOF, CostCatalog.builtIn("roof")?.defaultStage)
        assertEquals(ConstructionStageKey.JOINERY, CostCatalog.builtIn("windows_doors_gate")?.defaultStage)
        assertNull(CostCatalog.builtIn("transport")?.defaultStage)
        // recent first, then the catalog, then the owner's own unused ones
        val custom = CostCategory.Custom("custom-abc", "Kontener")
        val ordered = CostCatalog.ordered(listOf("roof", "custom-abc", "walls"), listOf(custom)).map { it.key }
        assertEquals(listOf("roof", "custom-abc", "walls", "formalities_design"), ordered.take(4))
        assertEquals(CostCatalog.BUILT_IN.size + 1, ordered.size)
    }

    private fun cost(id: String, amount: Long, day: Int, created: Long, name: String = "Pustaki", category: String = "walls", target: CostTarget = CostTarget.WholeHouse) =
        Cost(id, name, Money.pln(amount), LocalDate.of(2026, 12, day), category, false, target, CostType.MATERIAL, ConstructionStageKey.WALLS, null, null, created, created)

    @Test
    fun `the total sums the amounts paid, never the room splits`() {
        val house = HouseId("m-analysis-test")
        var book = CostBook(house)
        book = book.add(cost("a", 100_000, 1, 1, target = CostTarget.Rooms(Shares.reset(listOf("GROUND#1", "GROUND#2", "GROUND#3").map { RoomRef.table(it) }))))
        book = book.add(cost("b", 1, 2, 2, target = CostTarget.Storey("GROUND")))
        assertEquals(Money.pln(100_001), book.total)
        assertEquals(listOf("b", "a"), book.newestFirst.map { it.id })
        assertThrows(IllegalArgumentException::class.java) { book.add(cost("a", 5, 3, 3)) }
    }

    @Test
    fun `an edit keeps the id and the first-recorded time, and a delete can be restored`() {
        var book = CostBook(HouseId("h")).add(cost("a", 100, 1, 10))
        book = book.update(cost("a", 250, 1, 99, name = "Pustaki 25"))
        assertEquals(10L, book.cost("a")?.createdAtEpochMs)
        assertEquals(99L, book.cost("a")?.updatedAtEpochMs)
        assertEquals(Money.pln(250), book.total)
        val (without, removed) = book.delete("a")
        assertEquals(Money.zero(CurrencyCode.PLN), without.total)
        assertEquals(book, without.add(requireNotNull(removed)))
    }

    @Test
    fun `names are suggested from earlier entries, recent first, prefix matches first`() {
        var book = CostBook(HouseId("h"))
        book = book.add(cost("1", 1, 1, 1, name = "Zaprawa klejowa"))
        book = book.add(cost("2", 1, 1, 2, name = "Pustaki 25 cm"))
        book = book.add(cost("3", 1, 1, 3, name = "pustaki 25 cm"))
        book = book.add(cost("4", 1, 1, 4, name = "Klej do pustaków"))
        assertEquals(listOf("pustaki 25 cm", "Klej do pustaków"), book.nameSuggestions("pust"))
        assertEquals(listOf("Klej do pustaków", "pustaki 25 cm", "Zaprawa klejowa"), book.nameSuggestions(""))
        assertFalse(book.nameSuggestions("pustaki 25 cm").contains("pustaki 25 cm"))
        assertEquals(listOf("walls"), book.recentCategoryKeys())
    }

    @Test
    fun `a cost refuses what is not a payment`() {
        assertThrows(IllegalArgumentException::class.java) { cost("a", 0, 1, 1) }
        assertThrows(IllegalArgumentException::class.java) { cost("a", -5, 1, 1) }
        assertThrows(IllegalArgumentException::class.java) { cost("a", 5, 1, 1, name = " ") }
    }

    @Test
    fun `an equal split rounds only once to the grosz and preserves manual percentages`() {
        val shares = Shares.equal(3)
        val amount = Money.pln(10_000_000)
        assertEquals(listOf(3_333_334L, 3_333_333L, 3_333_333L),
            Shares.allocate(amount, shares, equalAmounts = true).map { it.minorUnits })
        assertEquals(listOf(3_334_000L, 3_333_000L, 3_333_000L),
            Shares.allocate(amount, shares).map { it.minorUnits })
        assertThrows(IllegalArgumentException::class.java) {
            Shares.allocate(amount, listOf(1000,9000), equalAmounts = true)
        }
        for (n in 1..18) for (value in listOf(0L, 1L, 5L, 123_457L, Long.MAX_VALUE)) {
            val total = Money(value, CurrencyCode.EUR)
            val split = Shares.allocate(total, Shares.equal(n), equalAmounts = true)
            assertEquals(total, Money.sum(split, total.currency))
            assertTrue(split.first().minorUnits - split.last().minorUnits in 0L..1L)
        }
    }

    @Test
    fun `currency labels and grouped quantities must be unambiguous`() {
        assertNull(Money.parse("120PLNzlzł"))
        assertNull(Money.parse("120 zł", CurrencyCode.EUR))
        assertNull(Money.parse("120 €", CurrencyCode.PLN))
        val euros = Money(123456, CurrencyCode.EUR)
        assertEquals(euros, Money.parse(MoneyText.format(euros), CurrencyCode.EUR))
        assertEquals(1_234_567L, Quantity.parseThousandths("1 234,567"))
        assertNull(Quantity.parseThousandths("1 2"))
        assertNull(Quantity.parseThousandths("1,2 5"))
    }
}
