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

        /** What is looked at where [kind] of the model stands; [words]: what a room is called, in the owner's words or the plan's. */
        fun at(kind: String, words: String): List<CareKind> = when (kind) {
            "chimney" -> listOf(CHIMNEY, HEATING)
            "roof", "roofPlane", "wall", "slab", "balcony", "terrace", "stair" -> listOf(BUILDING)
            "room" -> words.lowercase().let { w ->
                fun of(vararg stems: String) = stems.any { it in w }
                when {
                    of("kotł", "techn", "gospod", "pral", "garaż", "piec", "boiler", "utility", "laundry", "garage") -> listOf(HEATING, GAS, ELECTRICAL)
                    of("kuch", "kitchen") -> listOf(GAS, ELECTRICAL)
                    of("łazien", "wc", "toalet", "bath", "toilet") -> listOf(CHIMNEY, ELECTRICAL)
                    else -> listOf(ELECTRICAL)
                }
            }
            else -> emptyList()
        }
    }
}

/**
 * One inspection. Without [last] nothing is counted and nobody is reminded: the app does not guess when it was.
 * [objectId]: the element of the house an inspection of the owner's own is of. [papers]: its reports, by their files.
 */
data class CareTask(val id: String, val kind: CareKind?, val name: String?, val everyMonths: Int, val last: LocalDate?, val objectId: String? = null, val papers: List<String> = emptyList()) {
    init {
        require(id.isNotBlank() && everyMonths in 1..MOST_MONTHS) { "an inspection comes round in 1..$MOST_MONTHS months" }
        require((kind == null) == (name != null)) { "an inspection is one of the known ones or has its own name" }
        require(name == null || (name.isNotBlank() && name.length <= MAX_NAME)) { "a name of 1..$MAX_NAME characters" }
        require(papers.size <= MAX_PAPERS && papers.toSet().size == papers.size) { "at most $MAX_PAPERS papers, each once" }
    }

    val next: LocalDate? get() = last?.plusMonths(everyMonths.toLong())

    companion object {
        const val MOST_MONTHS = 240
        const val MAX_NAME = 80
        const val MAX_PAPERS = 12
    }
}

/** A warranty the owner wrote down by itself: of the window, the boiler, the roof — with no bill behind it. */
data class CareWarranty(val id: String, val name: String, val from: LocalDate?, val until: LocalDate, val objectId: String? = null, val papers: List<String> = emptyList()) {
    init {
        require(id.isNotBlank() && name.isNotBlank() && name.length <= CareTask.MAX_NAME) { "a warranty has an id and a name" }
        require(from == null || from <= until) { "a warranty begins before it ends" }
        require(papers.size <= CareTask.MAX_PAPERS && papers.toSet().size == papers.size) { "at most ${CareTask.MAX_PAPERS} papers, each once" }
    }
}

/** The inspections of one house, and its warranties that came with no bill. The known inspections are always there; the owner's own follow them. */
data class CareBook(val houseId: HouseId, val tasks: List<CareTask>, val warranties: List<CareWarranty> = emptyList()) {
    /** Those with a day first, the nearest on top; then those that still wait for one. */
    val inOrder: List<CareTask> get() = tasks.sortedWith(compareBy<CareTask, LocalDate?>(nullsLast()) { it.next })

    fun done(id: String, day: LocalDate?): CareBook = copy(tasks = tasks.map { if (it.id == id) it.copy(last = day) else it })
    fun add(task: CareTask): CareBook = if (tasks.size >= MOST) this else copy(tasks = tasks + task)
    fun remove(id: String): CareBook = copy(tasks = tasks.filter { it.id != id || it.kind != null })
    /** In the place of the one with its id, or after the rest. */
    fun put(task: CareTask): CareBook = if (tasks.any { it.id == task.id }) copy(tasks = tasks.map { if (it.id == task.id) task else it }) else add(task)
    fun put(w: CareWarranty): CareBook = when {
        warranties.any { it.id == w.id } -> copy(warranties = warranties.map { if (it.id == w.id) w else it })
        warranties.size >= MOST_WARRANTIES -> this
        else -> copy(warranties = warranties + w)
    }
    fun removeWarranty(id: String): CareBook = copy(warranties = warranties.filter { it.id != id })

    /** Every paper something here names. */
    val papers: Set<String> get() = tasks.flatMapTo(HashSet()) { it.papers }.apply { warranties.forEach { addAll(it.papers) } }

    companion object {
        const val MOST = 40
        const val MOST_WARRANTIES = 200
        fun fresh(house: HouseId) = CareBook(house, CareKind.entries.map { CareTask(it.key, it, null, it.everyMonths, null) })
    }
}

/**
 * A warranty as it is shown: one that came with a bill ([costId]; it stays the bill's own fact), or one of the owner's
 * own ([CareWarranty]).
 */
data class Warranty(val id: String, val name: String, val until: LocalDate, val costId: String?, val objectId: String?, val papers: Int) {
    fun over(today: LocalDate): Boolean = until < today

    companion object {
        /** Those still running, the first to end on top; then those that are over. */
        fun of(bills: CostBook?, own: CareBook?, today: LocalDate): List<Warranty> =
            (bills?.costs.orEmpty().mapNotNull { c -> c.warrantyUntil?.let { Warranty(c.id, c.name, it, c.id, null, c.receipts.size) } } +
                own?.warranties.orEmpty().map { Warranty(it.id, it.name, it.until, null, it.objectId, it.papers.size) })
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
        for (w in Warranty.of(costs, care, today)) if (!w.over(today)) say("${w.id}@${w.until}", words.warranty(w.name, w.until), w.until.minusDays(WARRANTY_DAYS), w.until)
        return out.sortedBy { it.from }
    }
}
