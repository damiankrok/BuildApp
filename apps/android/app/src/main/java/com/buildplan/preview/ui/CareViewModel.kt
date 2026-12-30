package com.buildplan.preview.ui

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buildplan.preview.R
import com.buildplan.preview.care.CareBook
import com.buildplan.preview.care.CareKind
import com.buildplan.preview.care.CareReminders
import com.buildplan.preview.care.CareSchedule
import com.buildplan.preview.care.CareStore
import com.buildplan.preview.care.CareTask
import com.buildplan.preview.care.CareWarranty
import com.buildplan.preview.care.CareWords
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.PaperResult
import com.buildplan.preview.costs.ReceiptStore
import com.buildplan.preview.progress.HouseId
import java.io.File
import java.io.InputStream
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@StringRes
internal fun CareKind.labelRes(): Int = when (this) {
    CareKind.CHIMNEY -> R.string.care_chimney
    CareKind.GAS -> R.string.care_gas
    CareKind.HEATING -> R.string.care_heating
    CareKind.BUILDING -> R.string.care_building
    CareKind.ELECTRICAL -> R.string.care_electrical
}

/** The inspections of the open house, and the reminders of them and of its warranties (APK 1433). */
class CareViewModel(application: Application) : AndroidViewModel(application) {
    private val store = CareStore(File(application.filesDir, CareStore.DIR))
    private val io = Dispatchers.IO.limitedParallelism(1)
    private var costs: CostBook? = null
    private var house: HouseId? = null

    private val papers = ReceiptStore(File(application.filesDir, ReceiptStore.CARE_DIR))

    /** Whether its card stands open, or is still on its way out. */
    var open by mutableStateOf(false)
    var alive by mutableStateOf(false)
    /** The element of the house the card was asked for from, and the glass it grows out of; null: the whole house, from below. */
    var about: String? by mutableStateOf(null)
    var origin: Rect? by mutableStateOf(null)
        private set
    /** The inspection or the warranty being written down. */
    var draft: CareDraft? by mutableStateOf(null)
        private set
    var paperBusy by mutableStateOf(false)
        private set
    var paperProblem: Int? by mutableStateOf(null)
        private set
    var book: CareBook? by mutableStateOf(null)
        private set
    /** A newer app wrote it, or the phone could not keep a change. */
    var trouble by mutableStateOf(false)
        private set

    /** The bills of the open house as they stand now; null while there are none to speak of. */
    fun bind(bills: CostBook?) {
        costs = bills
        val next = bills?.houseId
        if (next == house) return remind()
        house = next
        book = null
        trouble = false
        draft = null
        about = null
        if (next == null) { open = false; return }
        viewModelScope.launch {
            val read = withContext(io) { store.load(next) }
            if (house != next) return@launch
            book = read
            trouble = read == null
            remind()
            // What no record names any more; only of a record that was read whole.
            if (read != null) withContext(io) { papers.sweep(next, read.papers, System.currentTimeMillis()) }
        }
    }

    fun open(about: String? = null, from: Rect? = null) {
        this.about = about
        origin = from?.takeUnless { it.isEmpty }
        draft = null
        open = true
    }

    /** One step back: from what is being written to the card, from the card to the house. */
    fun back() { if (draft != null) leave() else open = false }

    fun write(task: CareTask) { paperProblem = null; draft = CareDraft.of(task) }
    fun write(w: CareWarranty) { paperProblem = null; draft = CareDraft.of(w) }
    fun writeNew(warranty: Boolean, name: String = "") { paperProblem = null; draft = CareDraft.fresh(warranty, about, name, LocalDate.now()) }
    fun leave() { draft = null; paperProblem = null }

    /** The open draft into the book; false while something is missing in it. */
    fun save(): Boolean {
        val d = draft ?: return false
        if (paperBusy) return false
        val id = d.id ?: UUID.randomUUID().toString()
        if (d.warranty) { val w = d.toWarranty(id) ?: return false; change { it.put(w) } }
        else { val t = d.toTask(id) ?: return false; change { it.put(t) } }
        draft = null
        return true
    }

    /** An inspection of the owner's own and a warranty go; one of the known inspections only forgets its day. */
    fun remove() {
        val d = draft ?: return
        val id = d.id ?: return leave()
        change { book -> if (d.warranty) book.removeWarranty(id) else if (d.known != null) book.done(id, null) else book.remove(id) }
        draft = null
    }

    fun paperFile(name: String): File? = house?.let { papers.file(it, name) }
    fun paperFailed() { paperProblem = R.string.receipt_failed }

    /** Papers into the open draft; [after] runs once they have been read, however it went. */
    fun addPapers(pages: List<() -> InputStream?>, after: () -> Unit) {
        val into = draft
        val at = house
        if (into == null || at == null || paperBusy) return after()
        paperBusy = true
        paperProblem = null
        viewModelScope.launch {
            var why: Int? = null
            try {
                for (page in pages.take(CareTask.MAX_PAPERS - into.papers.size)) when (val r = withContext(io) { papers.add(at, page) }) {
                    is PaperResult.Kept -> into.papers = into.papers + r.name
                    is PaperResult.Failed -> why = r.wordRes()
                }
            } finally {
                paperBusy = false
                paperProblem = why
                after()
            }
        }
    }

    private fun change(edit: (CareBook) -> CareBook) {
        val next = edit(book ?: return)
        book = next
        viewModelScope.launch { if (!withContext(io) { store.save(next) }) trouble = true }
        remind()
    }

    private fun remind() {
        val care = book ?: return
        val app = getApplication<Application>()
        fun two(title: Int, text: Int): (String, LocalDate) -> Pair<String, String> = { name, day -> app.getString(title, name) to app.getString(text, dayText(day)) }
        val words = CareWords(
            task = { t -> t.kind?.let { app.getString(it.labelRes()) } ?: t.name.orEmpty() },
            soon = two(R.string.care_soon, R.string.care_soon_text),
            now = two(R.string.care_now, R.string.care_now_text),
            warranty = two(R.string.care_warranty, R.string.care_warranty_text),
        )
        val bills = costs
        viewModelScope.launch(io) { CareReminders.write(app, care.houseId, CareSchedule.reminders(care, bills, words, LocalDate.now())) }
    }
}

/** What is being written down (1435): an inspection, or a warranty with no bill. */
@Stable
class CareDraft private constructor(val warranty: Boolean, val id: String?, val known: CareKind?, private val was: List<Any?>) {
    var name by mutableStateOf("")
    /** The last inspection, or the day a warranty began. */
    var day: LocalDate? by mutableStateOf(null)
    var everyMonths by mutableIntStateOf(12)
    /** Whole years of a warranty; null: to a day of its own. */
    var years: Int? by mutableStateOf(null)
    var lastDay: LocalDate? by mutableStateOf(null)
    var objectId: String? by mutableStateOf(null)
    var papers: List<String> by mutableStateOf(emptyList())

    /** The day that matters: the next inspection, or the last day of the warranty. */
    val end: LocalDate? get() = if (warranty) years?.let { (day ?: return null).plusYears(it.toLong()) } ?: lastDay else day?.plusMonths(everyMonths.toLong())
    val nameMissing: Boolean get() = known == null && name.isBlank()
    val canSave: Boolean get() = !nameMissing && (!warranty || end.let { it != null && it >= (day ?: it) })
    val changed: Boolean get() = now() != was

    private fun now(): List<Any?> = listOf(name, day, everyMonths, years, lastDay, objectId, papers)

    fun toTask(id: String): CareTask? = if (!canSave) null else CareTask(id, known, if (known != null) null else clean(), everyMonths, day, objectId, papers)
    fun toWarranty(id: String): CareWarranty? = if (!canSave) null else end?.let { CareWarranty(id, clean(), day, it, objectId, papers) }
    private fun clean() = name.trim().take(CareTask.MAX_NAME).trim()

    companion object {
        private fun made(warranty: Boolean, id: String?, known: CareKind?, name: String, day: LocalDate?, months: Int, years: Int?, lastDay: LocalDate?, objectId: String?, papers: List<String>) =
            CareDraft(warranty, id, known, listOf(name, day, months, years, lastDay, objectId, papers)).also {
                it.name = name; it.day = day; it.everyMonths = months; it.years = years; it.lastDay = lastDay; it.objectId = objectId; it.papers = papers
            }

        fun of(t: CareTask) = made(false, t.id, t.kind, t.name.orEmpty(), t.last, t.everyMonths, null, null, t.objectId, t.papers)

        fun of(w: CareWarranty): CareDraft {
            val years = w.from?.let { from -> (1..50).firstOrNull { from.plusYears(it.toLong()) == w.until } }
            return made(true, w.id, null, w.name, w.from, 12, years, w.until.takeIf { years == null }, w.objectId, w.papers)
        }

        fun fresh(warranty: Boolean, objectId: String?, name: String, today: LocalDate) =
            made(warranty, null, null, name.take(CareTask.MAX_NAME), today, 12, if (warranty) 2 else null, null, objectId, emptyList())
    }
}
