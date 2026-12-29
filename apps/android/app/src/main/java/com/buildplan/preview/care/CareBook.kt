package com.buildplan.preview.care

import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.progress.HouseId
import java.time.LocalDate

/** What a finished house has to have looked at again and again, and how often by law or by the maker's word. */
enum class CareKind(val key: String, val everyMonths: Int) {
    /** Smoke, flue and ventilation ducts: one visit of the chimney sweep. */
    CHIMNEY("chimney", 12),
    GAS("gas", 12),
    /** The boiler or the heat pump: the maker's yearly service, which the warranty usually hangs on. */
    HEATING("heating", 12),
    BUILDING("building", 60),
    ELECTRICAL("electrical", 60),
    ;

    companion object {
        fun of(key: String?): CareKind? = entries.firstOrNull { it.key == key }
    }
}

/** One inspection. Without [last] nothing is counted and nobody is reminded: the app does not guess when it was. */
data class CareTask(val id: String, val kind: CareKind?, val name: String?, val everyMonths: Int, val last: LocalDate?) {
    init {
        require(id.isNotBlank() && everyMonths in 1..MOST_MONTHS) { "an inspection comes round in 1..$MOST_MONTHS months" }
        require((kind == null) == (name != null)) { "an inspection is one of the known ones or has its own name" }
        require(name == null || (name.isNotBlank() && name.length <= MAX_NAME)) { "a name of 1..$MAX_NAME characters" }
    }

    val next: LocalDate? get() = last?.plusMonths(everyMonths.toLong())

    companion object {
        const val MOST_MONTHS = 240
        const val MAX_NAME = 80
    }
}

/** The inspections of one house. The known ones are always there; the owner's own follow them. */
data class CareBook(val houseId: HouseId, val tasks: List<CareTask>) {
    /** Those with a day first, the nearest on top; then those that still wait for one. */
    val inOrder: List<CareTask> get() = tasks.sortedWith(compareBy<CareTask, LocalDate?>(nullsLast()) { it.next })

    fun done(id: String, day: LocalDate?): CareBook = copy(tasks = tasks.map { if (it.id == id) it.copy(last = day) else it })
    fun add(task: CareTask): CareBook = if (tasks.size >= MOST) this else copy(tasks = tasks + task)
    fun remove(id: String): CareBook = copy(tasks = tasks.filter { it.id != id || it.kind != null })

    companion object {
        const val MOST = 40
        fun fresh(house: HouseId) = CareBook(house, CareKind.entries.map { CareTask(it.key, it, null, it.everyMonths, null) })
    }
}

/** A warranty that came with a bill. It is the bill's own fact: there is no second list of them. */
data class Warranty(val costId: String, val name: String, val until: LocalDate) {
    fun over(today: LocalDate): Boolean = until < today

    companion object {
        /** Those still running, the first to end on top; then those that are over. */
        fun of(book: CostBook, today: LocalDate): List<Warranty> = book.costs.mapNotNull { c -> c.warrantyUntil?.let { Warranty(c.id, c.name, it) } }
            .sortedWith(compareBy({ it.over(today) }, { it.until }))
    }
}

/** What the phone says by itself, from its first day to its last. The key holds the day, so a new date is news again. */
data class CareReminder(val key: String, val title: String, val text: String, val from: LocalDate, val until: LocalDate) {
    fun due(today: LocalDate): Boolean = today in from..until
}

/** The words of the reminders, made where the app's texts are. */
class CareWords(
    val task: (CareTask) -> String,
    /** An inspection in two weeks: title and text, of its name and its day. */
    val soon: (String, LocalDate) -> Pair<String, String>,
    val now: (String, LocalDate) -> Pair<String, String>,
    val warranty: (String, LocalDate) -> Pair<String, String>,
)

object CareSchedule {
    const val SOON_DAYS = 14L
    const val WARRANTY_DAYS = 30L
    /** A phone that was off is still told; a year later nobody is. */
    private const val LATE_DAYS = 60L

    fun reminders(care: CareBook, costs: CostBook?, words: CareWords, today: LocalDate): List<CareReminder> {
        val out = ArrayList<CareReminder>()
        fun say(key: String, w: Pair<String, String>, from: LocalDate, until: LocalDate) {
            if (until >= today) out += CareReminder(key, w.first, w.second, from, until)
        }
        for (t in care.tasks) {
            val day = t.next ?: continue
            val name = words.task(t)
            say("${t.id}@$day-soon", words.soon(name, day), day.minusDays(SOON_DAYS), day.minusDays(1))
            say("${t.id}@$day", words.now(name, day), day, day.plusDays(LATE_DAYS))
        }
        if (costs != null) for (w in Warranty.of(costs, today)) if (!w.over(today)) say("${w.costId}@${w.until}", words.warranty(w.name, w.until), w.until.minusDays(WARRANTY_DAYS), w.until)
        return out.sortedBy { it.from }
    }
}
