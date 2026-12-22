package com.buildplan.preview

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import android.view.View
import androidx.compose.runtime.snapshots.Snapshot
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.QuantityUnit
import com.buildplan.preview.ui.CostDraft
import com.buildplan.preview.ui.KeyDesk
import com.buildplan.preview.ui.KeyRole
import com.buildplan.preview.ui.KeyTarget
import com.buildplan.preview.ui.KeyWords
import com.buildplan.preview.ui.NoSystemKeyboard
import com.buildplan.preview.ui.PadBoard
import com.buildplan.preview.ui.PadBoards
import com.buildplan.preview.ui.PadGrid
import com.buildplan.preview.ui.Shift
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** 1415: the pads of the cost card's own keyboard — their keys, what answers a finger, and what gets written. */
class KeyPadTest {
    private val boards = listOf(PadBoards.LETTERS, PadBoards.LETTERS_LINES, PadBoards.SIGNS, PadBoards.SIGNS_LINES, PadBoards.FIGURES)

    /** The owner's phone: 412 dp wide, the card 388 dp, keys and foot 208 dp high, at 1 px per dp. */
    private fun grid(board: PadBoard, width: Float = 388f, height: Float = 208f) = PadGrid(board, width, height, side = 5f, foot = 8f, gapX = 4f, gapY = 5f)

    private fun draft() = CostDraft(null, LocalDate.of(2026, 12, 22))
    private fun desk(target: KeyTarget, draft: CostDraft = draft()) = KeyDesk(draft, target, replacing = false)
    private fun KeyDesk.press(keys: String) { for (c in keys) type(board.keys.first { it.text == c.toString() }) }
    private fun KeyDesk.press(role: KeyRole) = type(board.keys.first { it.role == role })

    @Test
    fun `every point of a pad belongs to a key, and the drawn key to itself`() {
        for (board in boards) for (width in listOf(296f, 388f, 600f)) for (height in listOf(160f, 208f)) {
            val g = grid(board, width, height)
            val hit = HashSet<Int>()
            var y = -3f
            while (y <= height + 3f) {
                var x = -3f
                while (x <= width + 3f) {
                    val i = g.at(x, y)
                    assertTrue(i in 0 until g.count)
                    hit += i
                    x += 1.5f
                }
                y += 1.5f
            }
            assertEquals("${board.name}: each key answers somewhere", g.count, hit.size)
            for (i in 0 until g.count) {
                for ((x, y1) in listOf(g.centerX(i) to g.centerY(i), g.left[i] to g.top[i], g.right[i] - 0.1f to g.bottom[i] - 0.1f)) {
                    assertEquals("${board.name}/${board.keys[i].text}", i, g.at(x, y1))
                }
            }
        }
    }

    @Test
    fun `keys are wide and high enough, inside the pad and never over each other`() {
        for (board in boards) {
            val g = grid(board)
            for (i in 0 until g.count) {
                assertTrue("${board.keys[i].text}: ${g.right[i] - g.left[i]}", g.right[i] - g.left[i] >= 32f)
                assertTrue(g.bottom[i] - g.top[i] >= 45f)
                assertTrue(g.left[i] >= 0f && g.right[i] <= g.width && g.bottom[i] <= g.height)
                for (j in 0 until i) assertTrue(g.left[i] >= g.right[j] || g.right[i] <= g.left[j] || g.top[i] >= g.bottom[j] || g.bottom[i] <= g.top[j])
            }
            assertEquals("all pads have four rows", 4, board.rows.size)
        }
    }

    @Test
    fun `every Polish letter can be typed`() {
        val offered = PadBoards.LETTERS.keys.filter { it.role == KeyRole.LETTER }.flatMap { listOf(it.text) + it.variants }
        assertEquals("aąbcćdeęfghijklłmnńoópqrsśtuvwxyzźż".map { it.toString() }.toSet(), offered.toSet())
        assertEquals(offered.size, offered.toSet().size)
        val signs = PadBoards.SIGNS.keys.map { it.text }
        for (s in listOf("0", "9", "%", ",", "-", "(", ")", "m²", "m³")) assertTrue(s, s in signs)
    }

    @Test
    fun `a name is typed with its capital, a diacritic and a size`() {
        val draft = draft()
        val desk = desk(KeyTarget.NAME, draft)
        assertEquals(Shift.ONCE, desk.shift)
        desk.type(PadBoards.LETTERS.keys.first { it.text == "l" }, "ł")
        assertEquals("Ł", draft.name)
        assertEquals("the capital is for one letter", Shift.OFF, desk.shift)
        desk.press("awa")
        desk.press(KeyRole.SPACE)
        assertTrue("the pad came up from nothing", desk.fresh)
        desk.press(KeyRole.LAYER)
        assertEquals("signs", desk.board.name)
        assertFalse("and turns into the signs in place", desk.fresh)
        desk.press("25")
        desk.type(PadBoards.SIGNS.keys.first { it.text == "cm" })
        assertEquals("Ława 25 cm", draft.name)
        desk.press(KeyRole.SPACE)
        assertEquals("after a figure's space the letters are back", "letters", desk.board.name)
        repeat(4) { desk.backspace() }
        assertEquals("Ława 25", draft.name)
        assertTrue(desk.moveCaret(-3))
        desk.press("x")
        assertEquals("Ławax 25", draft.name)
    }

    @Test
    fun `shift - tapped off at the start, and locked`() {
        val draft = draft()
        val desk = desk(KeyTarget.NAME, draft)
        desk.shift(again = false)
        desk.press("k")
        assertEquals("k", draft.name)
        desk.shift(again = false)
        desk.shift(again = true)
        assertEquals(Shift.LOCK, desk.shift)
        desk.press("vh")
        assertEquals("kVH", draft.name)
        desk.shift(again = false)
        desk.press("a")
        assertEquals("kVHa", draft.name)
    }

    @Test
    fun `texts keep to their lengths`() {
        assertEquals(listOf(120, 40, 1000), listOf(KeyTarget.NAME, KeyTarget.SEARCH, KeyTarget.NOTE).map { it.max })
        for (target in listOf(KeyTarget.NAME, KeyTarget.SEARCH, KeyTarget.NOTE)) {
            val desk = desk(target)
            repeat(target.max + 5) { desk.press("a") }
            assertEquals(target.max, desk.field!!.text.length)
            assertFalse(desk.offers.any { it.change.on(desk.field!!.text).length > target.max })
        }
    }

    @Test
    fun `the amount keeps its own rules on the shared pad`() {
        val draft = draft()
        val desk = KeyDesk(draft, KeyTarget.AMOUNT, replacing = true)
        draft.amountText = "80"
        desk.press("12,505")
        assertEquals("the first figure took the old amount's place", "12,50", draft.amountText)
        desk.backspace()
        assertEquals("12,5", draft.amountText)
        assertEquals(CurrencyCode.PLN, draft.currency)
        repeat(9) { desk.backspace() }
        assertFalse("a held backspace stops at nothing", desk.backspace())
    }

    @Test
    fun `a quantity is written into its own field`() {
        val draft = draft()
        val desk = desk(KeyTarget.QUANTITY, draft)
        desk.press("12,5")
        draft.unit = QuantityUnit.PIECE
        assertEquals("12,5", draft.quantityText)
        assertFalse(draft.quantityInvalid)
    }

    @Test
    fun `pads change in place and a closed one writes nothing`() {
        val draft = draft()
        val desk = desk(KeyTarget.AMOUNT, draft)
        desk.open(KeyTarget.NAME)
        assertFalse("one pad turned into the other", desk.fresh)
        desk.close()
        assertEquals("the letters stay on the pad while it folds away", PadBoards.LETTERS, desk.board)
        desk.type(PadBoards.LETTERS.keys[0])
        assertEquals("", draft.name)
        desk.open(KeyTarget.NOTE)
        assertTrue(desk.fresh)
        desk.press(KeyRole.ENTER)
        assertEquals("\n", draft.note)
    }

    @Test
    fun `a pasted name is one line`() {
        val draft = draft()
        val desk = desk(KeyTarget.NAME, draft)
        desk.paste("  Pustaki\n 25 cm \n")
        assertEquals("Pustaki 25 cm", draft.name)
    }

    @Test
    fun `the draft's texts are the fields' texts`() {
        val draft = draft()
        assertFalse(draft.hasChanges)
        draft.name = "Cegła"
        assertEquals("Cegła", draft.nameField.text.toString())
        assertEquals(5, draft.nameField.selection.end)
        assertTrue(draft.hasChanges)
        draft.name = ""
        assertFalse(draft.hasChanges)
    }

    // ------------------------------------------------------------------------------------------------------ offers

    private val words = KeyWords(listOf("Ławy fundamentowe", "Klej do pustaków", "Pustaki 25 cm"), labels = listOf("Łazienka i biały montaż"))
    private fun offered(text: String, names: Boolean = true, max: Int = 120) = words.offers(text, text.length, max, names)

    @Test
    fun `plain letters are offered their Polish form first`() {
        assertEquals("ławy", offered("lawy", names = false).first().shown)
        assertEquals("Ławy", offered("Lawy", names = false).first().shown)
        assertEquals("ŁAWY", offered("LAWY", names = false).first().shown)
        val change = offered("Beton na lawy", names = false).first().change
        assertEquals("Beton na ławy ", change.on("Beton na lawy"))
        assertTrue("Łazienka", offered("Lazien").any { it.shown == "Łazienka" })
        assertTrue("with its letters already right", offered("łaz", names = false).any { it.shown == "łazienka" })
    }

    @Test
    fun `earlier names are offered whole, also without their letters`() {
        assertEquals("the latest first while nothing is typed", listOf("Ławy fundamentowe", "Klej do pustaków", "Pustaki 25 cm"), offered("").map { it.shown })
        assertTrue(offered("lawy f").any { it.shown == "Ławy fundamentowe" })
        val names = offered("pust").map { it.shown }
        assertTrue("$names", "Pustaki 25 cm" in names)
        assertEquals("Klej do pustaków", offered("klej").first { it.shown.length > 5 }.change.on("klej"))
        assertFalse("not in a note", offered("klej", names = false).any { it.shown == "Klej do pustaków" })
        assertFalse(offered("Pustaki 25 cm").any { it.shown == "Pustaki 25 cm" })
    }

    @Test
    fun `offers stay few, fitting and out of the middle of a word`() {
        assertTrue(offered("p").size <= 3 && offered("pl").size <= 3)
        assertTrue(offered("lawy", max = 4).none { it.change.on("lawy").length > 4 })
        assertTrue(words.offers("lawyer", 3, 120, withNames = true).isEmpty())
        assertEquals("a space already there is not doubled", "ławy beton", words.offers("lawy beton", 4, 120, false).first().change.on("lawy beton"))
        assertTrue("the catalogue's own words are known", CostCatalog.vocabulary.containsAll(listOf("ławy", "więźba", "dachówka")))
    }

    // ------------------------------------------------------------------------------------------------ no system keyboard

    @OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
    @Test
    fun `the system keyboard's session is refused and never starts`() = runBlocking {
        var started = false
        val session = object : PlatformTextInputSession {
            override val view: View get() = error("no view is asked for")
            override suspend fun startInputMethod(request: PlatformTextInputMethodRequest): Nothing {
                started = true
                error("the system keyboard was asked for")
            }
        }
        val asking = launch(start = CoroutineStart.UNDISPATCHED) {
            NoSystemKeyboard.interceptStartInputMethod(PlatformTextInputMethodRequest { error("no connection") }, session)
        }
        assertFalse(started)
        assertTrue("it waits, so the field keeps its caret", asking.isActive)
        asking.cancel()
    }

    @Test
    fun `every field of the cost card is a KeyField`() {
        val source = listOf("src/main/java", "app/src/main/java").map { File(it, "com/buildplan/preview/ui/CostEntryCard.kt") }.first { it.isFile }.readText()
        // The one plain field left in the file is the shared GlassField itself (the cost list's search uses it).
        assertEquals(1, Regex("""\bBasicTextField\(""").findAll(source).count())
        assertEquals(1, Regex("""\bGlassField\(""").findAll(source).count())
        assertEquals(4, Regex("""\bKeyField\(""").findAll(source).count())
        assertNull(Regex("""\bOutlinedTextField\(|\bTextField\(""").find(source))
    }
}
