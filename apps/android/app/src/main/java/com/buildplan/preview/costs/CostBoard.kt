package com.buildplan.preview.costs

import java.time.YearMonth

/** The ways the board divides the same money. Each is a card on it, and each can hold one choice. */
internal enum class BoardSide { CATEGORY, PLACE, STAGE, TYPE, MONTH }

/** What is chosen on the board: at most one line of each side. Everything the board shows answers all of them at once. */
internal data class BoardFilter(val chosen: Map<BoardSide, String> = emptyMap()) : java.io.Serializable {
    operator fun get(side: BoardSide): String? = chosen[side]
    val isEmpty: Boolean get() = chosen.isEmpty()

    /** The line touched again is let go. */
    fun toggle(side: BoardSide, key: String): BoardFilter = if (chosen[side] == key) without(side) else with(side, key)
    fun with(side: BoardSide, key: String) = BoardFilter(chosen + (side to key))
    fun without(vararg sides: BoardSide) = BoardFilter(chosen - sides.toSet())
}

internal data class BoardLine(val key: String, val amount: Money)

/** The board's cards under one [BoardFilter]. */
internal class BoardView(
    val total: Money,
    /** Largest first; the months by time. A side does not answer its own choice, so another line of it is one touch away. */
    val lines: Map<BoardSide, List<BoardLine>>,
    /** Newest first; of a bill split between rooms only what falls in the chosen place. */
    val entries: List<CostPortion>,
)

/** Every place in one table: a row for a place, a column for a line of another side. */
internal class BoardTable(
    /** The largest column first. */
    val columns: List<BoardLine>,
    val rows: List<Row>,
    val total: Money,
    /** The largest amount of one cell that is not a storey's sum: what the shades are measured by. */
    val largest: Money,
) {
    class Row(val place: String, val kind: Kind, val total: Money, val cells: Map<String, Money>)
    enum class Kind { STOREY, PART, HOUSE }
}

/**
 * The ledger laid out flat: every bill's part in every place it is for. The amounts are the ones [CostStatistics] has
 * allocated, so the board, the model and the list can never disagree by a grosz.
 */
internal class CostBoard(statistics: CostStatistics, private val choices: CostTargetChoices) {
    private class Part(val cost: Cost, val place: String, val storey: String?, val amount: Money) {
        val month: String = YearMonth.from(cost.date).toString()
        fun key(side: BoardSide): String = when (side) {
            BoardSide.CATEGORY -> cost.categoryKey
            BoardSide.PLACE -> place
            BoardSide.STAGE -> cost.stage?.key.orEmpty()
            BoardSide.TYPE -> cost.type.name
            BoardSide.MONTH -> month
        }
        fun answers(side: BoardSide, wanted: String): Boolean = key(side) == wanted || side == BoardSide.PLACE && storey == wanted
    }

    private val book = statistics.book
    private val none = Money.zero(book.currency)
    private val parts: List<Part> = buildList {
        val costs = book.costs.associateBy { it.id }
        fun put(place: String, storey: String?, spending: Spending) {
            for ((id, amount) in spending.allocations) add(Part(costs.getValue(id), place, storey, amount))
        }
        for ((place, spending) in statistics.spending().places) {
            if (!place.startsWith(FLOOR)) put(place, null, spending)
            else for ((part, inside) in spending.places) put(if (part == Place.DIRECT || part == Place.UNKNOWN) own(place) else part, place, inside)
        }
    }

    private fun answering(filter: BoardFilter, among: Set<String>?, vararg aside: BoardSide): List<Part> {
        val asked = filter.chosen.filterKeys { it !in aside }
        return parts.filter { p -> (among == null || p.cost.id in among) && asked.all { (side, key) -> p.answers(side, key) } }
    }

    private fun List<Part>.sum(): Money = fold(none) { a, p -> a + p.amount }
    private fun List<Part>.by(side: BoardSide): Map<String, Money> {
        val out = linkedMapOf<String, Money>()
        for (p in this) out.merge(p.key(side), p.amount, Money::plus)
        return out
    }

    /** [among]: the bills a search has found; null without one. */
    fun view(filter: BoardFilter, among: Set<String>? = null): BoardView {
        val all = answering(filter, among)
        val lines = BoardSide.entries.associateWith { side ->
            val sums = (if (filter[side] == null) all else answering(filter, among, side)).by(side).map { BoardLine(it.key, it.value) }
            if (side == BoardSide.MONTH) sums.sortedBy { it.key } else sums.sortedByDescending { it.amount.minorUnits }
        }
        val amounts = linkedMapOf<String, Money>()
        for (p in all) amounts.merge(p.cost.id, p.amount, Money::plus)
        return BoardView(all.sum(), lines, book.newestFirst.mapNotNull { c -> amounts[c.id]?.let { CostPortion(c, it) } })
    }

    /**
     * Every place with a line of [columns] in each column. The rooms of the plan are all there, also those nothing has
     * been spent on: the table answers "and the bathroom?" without being asked. The choices of the two sides it shows
     * do not cut it.
     */
    fun table(columns: BoardSide, filter: BoardFilter, among: Set<String>? = null): BoardTable {
        require(columns != BoardSide.PLACE) { "the places are the rows" }
        val all = answering(filter, among, columns, BoardSide.PLACE)
        val heads = all.by(columns).map { BoardLine(it.key, it.value) }.let { h -> if (columns == BoardSide.MONTH) h.sortedByDescending { it.key } else h.sortedByDescending { it.amount.minorUnits } }
        val byPlace = all.groupBy { it.place }
        val byStorey = all.filter { it.storey != null }.groupBy { it.storey }
        fun row(place: String, kind: BoardTable.Kind, of: List<Part>?) = of.orEmpty().let { BoardTable.Row(place, kind, it.sum(), it.by(columns)) }
        val rows = buildList {
            val shown = HashSet<String>()
            for (storey in choices.storeys) {
                val key = Place.floor(storey.key)
                val rooms = choices.plan.regions.filter { it.storeyKey == storey.key }.map { Place.room(it.id) }
                add(row(key, BoardTable.Kind.STOREY, byStorey[key]))
                for (room in rooms) add(row(room, BoardTable.Kind.PART, byPlace[room]))
                shown += rooms
                own(key).let { rest -> shown += rest; if (byPlace[rest] != null) add(row(rest, BoardTable.Kind.PART, byPlace[rest])) }
            }
            for (place in listOf(Place.DIRECT, Place.OUTSIDE, Place.UNKNOWN)) {
                shown += place
                if (place != Place.UNKNOWN || byPlace[place] != null) add(row(place, BoardTable.Kind.HOUSE, byPlace[place]))
            }
            for ((place, of) in byPlace) if (place !in shown) add(row(place, BoardTable.Kind.HOUSE, of))
        }
        val largest = rows.filter { it.kind != BoardTable.Kind.STOREY }.flatMap { it.cells.values }.maxByOrNull { it.minorUnits } ?: none
        return BoardTable(heads, rows, all.sum(), largest)
    }

    /** What has been paid in [month]. */
    fun spentIn(month: YearMonth): Money = parts.filter { it.month == month.toString() }.sum()

    /** The place on the board as the entry card takes it; null for one that is no longer in the house. */
    fun target(place: String?): CostTarget? = when {
        place == null || place == Place.DIRECT -> CostTarget.WholeHouse
        place == Place.OUTSIDE -> CostTarget.Outside
        place.startsWith(OWN) -> target(place.removePrefix(OWN))
        place.startsWith(FLOOR) -> choices.storey(place.removePrefix(FLOOR))?.let { CostTarget.Storey(it.key) }
        else -> choices.plan.region(place.removePrefix(ROOM))?.let { CostTarget.Rooms(listOf(RoomShare(it.ref, Shares.FULL))) }
    }

    companion object {
        private const val FLOOR = "floor:"
        private const val ROOM = "room:"
        private const val OWN = "own:"

        /** What a storey has on its own, beside its rooms. */
        fun own(floor: String) = OWN + floor
        fun storeyOf(place: String): String? = place.removePrefix(OWN).takeIf { it.startsWith(FLOOR) }?.removePrefix(FLOOR)
        fun isOwn(place: String): Boolean = place.startsWith(OWN)
        fun roomOf(place: String): String? = place.takeIf { it.startsWith(ROOM) }?.removePrefix(ROOM)
    }
}
