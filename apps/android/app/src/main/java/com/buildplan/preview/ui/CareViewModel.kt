package com.buildplan.preview.ui

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buildplan.preview.R
import com.buildplan.preview.care.CareBook
import com.buildplan.preview.care.CareKind
import com.buildplan.preview.care.CareReminders
import com.buildplan.preview.care.CareSchedule
import com.buildplan.preview.care.CareStore
import com.buildplan.preview.care.CareTask
import com.buildplan.preview.care.CareWords
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.progress.HouseId
import java.io.File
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

    /** Whether its sheet stands open. */
    var open by mutableStateOf(false)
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
        if (next == null) { open = false; return }
        viewModelScope.launch {
            val read = withContext(io) { store.load(next) }
            if (house != next) return@launch
            book = read
            trouble = read == null
            remind()
        }
    }

    fun done(id: String, day: LocalDate?) = change { it.done(id, day) }
    fun add(name: String, everyMonths: Int) = change { it.add(CareTask(UUID.randomUUID().toString(), null, name.trim().take(CareTask.MAX_NAME).trim(), everyMonths, null)) }
    fun remove(id: String) = change { it.remove(id) }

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
