package com.buildplan.preview

import com.buildplan.preview.care.CareBook
import com.buildplan.preview.care.CareKind
import com.buildplan.preview.care.CareSchedule
import com.buildplan.preview.care.CareStore
import com.buildplan.preview.care.CareTask
import com.buildplan.preview.care.CareWarranty
import com.buildplan.preview.care.CareWords
import com.buildplan.preview.care.Warranty
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostLoad
import com.buildplan.preview.costs.CostStore
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.PaperResult
import com.buildplan.preview.costs.ReceiptStore
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.ui.CareDraft
import com.buildplan.preview.ui.CostDraft
import com.buildplan.preview.ui.CostReport
import com.buildplan.preview.ui.ReceiptScan
import com.buildplan.preview.ui.ReportReceipt
import com.buildplan.preview.ui.ReportRow
import com.buildplan.preview.ui.ReportShare
import com.buildplan.preview.ui.ReportWords
import com.buildplan.preview.ui.edit.Ink
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** After the building (1433): receipts and warranties on a bill, inspections, what the phone says, and the report. */
class CareTest {
    @get:Rule val temp = TemporaryFolder()

    private val house = HouseId("a-house")
    private val today = LocalDate.of(2027, 3, 1)
    private fun bill(id: String, day: LocalDate = LocalDate.of(2026, 5, 4), until: LocalDate? = null, receipts: List<String> = emptyList()) =
        Cost(id, "Pompa ciepła", Money(3_250_000, CurrencyCode.PLN), day, "heating", false, CostTarget.WholeHouse, CostType.MATERIAL, null, null, null, 1, 1, receipts, until)
    private val words = CareWords({ it.kind?.key ?: it.name.orEmpty() }, { n, d -> "soon $n" to "$d" }, { n, d -> "now $n" to "$d" }, { n, d -> "warranty $n" to "$d" })

    @Test
    fun `a bill keeps its receipts and its warranty, and an older or a broken record loses only those`() {
        val store = CostStore(temp.newFolder("costs"))
        val book = CostBook(house, costs = listOf(bill("a", until = LocalDate.of(2031, 5, 4), receipts = listOf("one.jpg", "two.jpg"))))
        store.save(book)
        assertEquals(book.costs, (store.load(house) as CostLoad.Loaded).book.costs)
        val file = store.fileFor(house)
        file.writeText(file.readText().replace("\"two.jpg\"", "\"../two.jpg\"").replace("2031-05-04", "soon"))
        val read = (CostStore(file.parentFile!!).load(house) as CostLoad.Loaded)
        assertEquals(0, read.dropped)
        assertEquals(listOf("one.jpg"), read.book.costs.single().receipts)
        assertNull(read.book.costs.single().warrantyUntil)
    }

    @Test
    fun `a warranty of whole years follows the day of the bill, one to a day does not`() {
        val draft = CostDraft(bill("a", until = LocalDate.of(2031, 5, 4)), today)
        assertEquals(5, draft.warrantyYears)
        assertFalse(draft.hasChanges)
        draft.date = LocalDate.of(2026, 6, 1)
        assertEquals(LocalDate.of(2031, 6, 1), draft.warrantyUntil)
        draft.warrantyTo(LocalDate.of(2028, 1, 15))
        draft.date = LocalDate.of(2026, 7, 1)
        assertEquals(LocalDate.of(2028, 1, 15), draft.toCost("x", 5, "y")!!.warrantyUntil)
        draft.warranty(null)
        assertNull(draft.warrantyUntil)
    }

    @Test
    fun `pictures no bill names go, the named and the fresh stay`() {
        val store = ReceiptStore(temp.newFolder("receipts"))
        val folder = store.folder(house).apply { mkdirs() }
        val now = 10L * 24 * 3600 * 1000
        for ((name, age) in listOf("kept.jpg" to 9L, "left.jpg" to 9L, "fresh.jpg" to 0L)) File(folder, name).apply { writeText(name); setLastModified(now - age * 24 * 3600 * 1000) }
        assertEquals(1, store.sweep(CostBook(house, costs = listOf(bill("a", receipts = listOf("kept.jpg")))), now))
        assertEquals(setOf("kept.jpg", "fresh.jpg"), folder.list()!!.toSet())
    }

    @Test
    fun `a PDF is kept as it came, one too large or unreadable is not, and nothing half-done stays`() {
        val store = ReceiptStore(temp.newFolder("papers"))
        val pdf = "%PDF-1.7 invoice".toByteArray()
        val kept = store.add(house) { pdf.inputStream() } as PaperResult.Kept
        assertTrue(ReceiptStore.NAME.matches(kept.name) && ReceiptStore.isPdf(kept.name))
        assertEquals(pdf.toList(), store.file(house, kept.name).readBytes().toList())
        assertEquals(PaperResult.Failed.UNREADABLE, store.add(house) { null })
        val endless = object : java.io.InputStream() {
            var at = 0L
            override fun read(): Int = if (at < pdf.size) pdf[(at++).toInt()].toInt() else 0
            override fun read(b: ByteArray, off: Int, len: Int): Int { if (at < pdf.size) return super.read(b, off, 1); return len }
        }
        assertEquals(PaperResult.Failed.BIG, store.add(house) { endless.apply { at = 0 } })
        assertEquals(listOf(kept.name), store.folder(house).list()!!.toList())
        assertEquals(1, store.sweep(house, emptySet(), System.currentTimeMillis() + 3L * 24 * 3600 * 1000))
    }

    @Test
    fun `what is written down is saved when it says what and until when`() {
        val w = CareDraft.fresh(warranty = true, "chimney-1", "", today)
        assertFalse(w.canSave || w.changed)
        w.name = " Komin "
        assertEquals(CareWarranty("x", "Komin", today, today.plusYears(2), "chimney-1"), w.toWarranty("x"))
        w.years = null
        assertFalse(w.canSave)
        w.lastDay = today.minusDays(1)
        assertFalse(w.canSave)
        w.day = null
        assertEquals(today.minusDays(1), w.toWarranty("x")!!.until)
        val again = CareDraft.of(CareWarranty("x", "Komin", today, today.plusYears(5)))
        assertEquals(5, again.years)
        assertFalse(again.changed)
        val t = CareDraft.of(CareBook.fresh(house).tasks.first())
        assertTrue(t.canSave && t.end == null)
        t.day = today
        assertEquals(today.plusMonths(12), t.end)
        assertEquals("chimney", t.toTask("chimney")!!.kind!!.key)
    }

    @Test
    fun `an element is asked about what is looked at there`() {
        assertEquals(listOf(CareKind.CHIMNEY, CareKind.HEATING), CareKind.at("chimney", "Komin"))
        assertTrue(CareKind.HEATING in CareKind.at("room", "Kotłownia"))
        assertTrue(CareKind.GAS in CareKind.at("room", "Kuchnia") && CareKind.HEATING !in CareKind.at("room", "Kuchnia"))
        assertEquals(emptyList<CareKind>(), CareKind.at("window", "Okno"))
    }

    @Test
    fun `nothing is counted before a day is given, then two weeks ahead, on the day, and until it is done`() {
        val fresh = CareBook.fresh(house)
        assertTrue(CareSchedule.reminders(fresh, null, words, today).isEmpty())
        val book = fresh.done("chimney", LocalDate.of(2026, 3, 10))
        val said = CareSchedule.reminders(book, null, words, today)
        assertEquals(listOf("soon chimney", "now chimney"), said.map { it.title })
        assertTrue(said[0].due(today))
        assertFalse(said[1].due(today))
        assertTrue(said[1].due(LocalDate.of(2027, 3, 20)))
        assertEquals("chimney", book.inOrder.first().id)
        // Done: the next one is a year away, and is news again.
        val after = CareSchedule.reminders(book.done("chimney", LocalDate.of(2027, 3, 9)), null, words, today)
        assertTrue(after.none { it.due(today) } && after.map { it.key }.intersect(said.map { it.key }.toSet()).isEmpty())
    }

    @Test
    fun `a warranty is told of a month before it ends and not after`() {
        val bills = CostBook(house, costs = listOf(bill("a", until = LocalDate.of(2027, 3, 20)), bill("b", until = LocalDate.of(2027, 2, 1)), bill("c", until = LocalDate.of(2030, 1, 1)), bill("d")))
        assertEquals(listOf("a", "c", "b"), Warranty.of(bills, null, today).map { it.costId })
        // One with no bill stands among them and is told of the same way.
        val own = CareBook.fresh(house).put(CareWarranty("w", "Okna", LocalDate.of(2025, 3, 10), LocalDate.of(2027, 3, 10), "window-1", listOf("card.pdf")))
        assertEquals(listOf("w", "a", "c", "b"), Warranty.of(bills, own, today).map { it.id })
        assertEquals(listOf("w@2027-03-10", "a@2027-03-20"), CareSchedule.reminders(own, bills, words, today).filter { it.due(today) }.map { it.key }.sortedDescending())
        assertTrue(own.removeWarranty("w").warranties.isEmpty())
        assertEquals(listOf("a@2027-03-20"), CareSchedule.reminders(CareBook.fresh(house), bills, words, today).filter { it.due(today) }.map { it.key })
    }

    @Test
    fun `inspections are kept, the known ones always, and another app's newer file is left alone`() {
        val dir = temp.newFolder("care")
        val store = CareStore(dir)
        val book = store.load(house)!!.done("gas", today).add(CareTask("own", null, "Filtry", 6, null, "room-1", listOf("a.jpg", "b.pdf")))
            .put(CareWarranty("w", "Okna", null, today.plusYears(5), "window-1", listOf("c.pdf")))
        assertTrue(store.save(book))
        assertEquals(book, CareStore(dir).load(house))
        assertEquals(book.tasks.size - 1, book.remove("own").remove("gas").tasks.size)
        val file = dir.listFiles()!!.single()
        val text = file.readText()
        // A name that leads out of the folder is nobody's paper.
        file.writeText(text.replace("\"b.pdf\"", "\"../b.pdf\""))
        assertEquals(setOf("a.jpg", "c.pdf"), store.load(house)!!.papers)
        // What 1433 wrote is read as it was.
        file.writeText("""{"schema":"buildplan.care","version":1,"houseId":"a-house","tasks":[{"id":"gas","kind":"gas","everyMonths":12,"last":"2027-03-01"}]}""")
        assertEquals(CareBook.fresh(house).done("gas", today), store.load(house))
        file.writeText(text.replace("\"version\": 2", "\"version\": 9"))
        assertNull(store.load(house))
        file.writeText("{")
        assertEquals(CareBook.fresh(house), store.load(house))
        assertEquals(1, dir.listFiles()!!.count { "corrupt" in it.name })
    }

    private fun report(count: Int, receipts: Int): CostReport {
        val rows = (1..count).map { i ->
            ReportRow("4.05.2026", if (i % 7 == 0) "Bardzo długa nazwa wydatku, która nie zmieści się w jednym wierszu zestawienia ani nawet w dwóch, bo ciągnie się dalej" else "Pustaki $i",
                "Ściany · Parter · Stan surowy", if (i % 5 == 0) "Faktura za dwie dostawy, transport w cenie" else null, "Materiał", Money(123_456L, CurrencyCode.PLN),
                if (i <= receipts) listOf(ReportReceipt(File("r$i.jpg"), 900, if (i == 1) 3000 else 1200)) else emptyList())
        }
        val total = Money(123_456L * count, CurrencyCode.PLN)
        return CostReport(ReportWords("Zestawienie kosztów budowy", "Dom pokazowy", "Stan na 1 marca 2027", listOf("$count wydatków"), "Razem", "Na co", "Etapy", "Wydatki", listOf("Nr", "Data", "Wydatek", "Rodzaj", "Kwota"), { "Wydatek nr $it: paragon" }, "Stopka", { a, b -> "$a z $b" }),
            total, listOf(ReportShare("Ściany", total), ReportShare("Dach", Money(0, CurrencyCode.PLN))), emptyList(), rows) { t, size, bold -> t.length * size * if (bold) 0.56f else 0.5f }
    }

    @Test
    fun `every bill is on the report once, inside the page, over nothing else, with its receipt behind`() {
        val pages = report(60, 5).sheets()
        val said = pages.flatMap { p -> p.inks.filterIsInstance<Ink.Words>() }
        for (i in 1..60) assertEquals("bill $i", 1, said.count { it.text == "$i" && it.x == 40f })
        assertEquals(60, said.count { it.text == "1\u00a0234,56\u00a0zł" && it.size == 9f && it.bold })
        for ((n, p) in pages.withIndex()) {
            for (w in p.inks.filterIsInstance<Ink.Words>()) assertTrue("${w.text} on page ${n + 1}", w.x in 0f..p.width && w.y in 0f..p.height)
            // No two lines of words fall on each other in the column of names.
            val names = p.inks.filterIsInstance<Ink.Words>().filter { it.x == 122f }.map { it.y }.sorted()
            for ((a, b) in names.zipWithNext()) assertTrue("lines at $a and $b on page ${n + 1}", b - a > 8f)
            for (i in p.inks.filterIsInstance<Ink.Picture>()) assertTrue(i.x >= 40f && i.x + i.width <= 555.5f && i.y + i.height <= p.height - 50)
        }
        for (n in 1..80) {
            val sum = report(n, 0).sheets().map { p -> p.inks.filterIsInstance<Ink.Words>() }.single { p -> p.any { it.text == "Razem" && it.size == 10f } }
            assertTrue("with $n bills the sum stands with the last", sum.any { it.text == "$n" && it.x == 40f } && sum.all { it.y <= 842 - 20 })
        }
        val pictures = pages.map { p -> p.inks.count { it is Ink.Picture } }
        assertEquals(5, pictures.sum())
        assertEquals("the receipts come last", listOf(2, 2, 1), pictures.takeLast(3))
        assertEquals(1, report(1, 0).sheets().size)
        System.getenv("REPORT_SVG")?.let { d -> pages.forEachIndexed { i, p -> File(d, "report-${i + 1}.svg").writeText(HousePlanTest.svg(p)) } }
    }

    @Test
    fun `a receipt in half shadow comes out white with its print dark`() {
        val w = 240; val h = 160
        // Paper from bright to dim across the picture, with print a third as bright as the paper under it.
        fun paper(x: Int) = 230 - 130 * x / w
        fun print(x: Int, y: Int) = y % 16 in 4..6 && x % 10 in 2..5
        val out = ReceiptScan.clean(IntArray(w * h) { val x = it % w; if (print(x, it / w)) paper(x) / 3 else paper(x) }, w, h)
        for (y in 0 until h) for (x in 0 until w) if (print(x, y)) assertTrue("print at $x,$y: ${out[y * w + x]}", out[y * w + x] < 130) else assertEquals("paper at $x,$y", 255, out[y * w + x])
    }
}
