package com.buildplan.preview.costs

import com.buildplan.preview.progress.BuildEvidence
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * "Jak rósł dom" (1425): the bills month by month, and what the house was by the end of each. Read from the dates of
 * the bills and nothing else, so a bill entered late stands in the month it carries; months without a bill are there
 * too, empty, because the time passed.
 */
internal class Chronicle private constructor(val months: List<Month>) {
    /** [spent] in the month, [total] by its end; [work]: the category most of the month went to. */
    class Month(val month: YearMonth, val spent: Money, val total: Money, val bills: Int, val evidence: BuildEvidence, val work: String?)

    val most: Long = months.maxOf { it.spent.minorUnits }

    /** One month has no story to tell. */
    val worth: Boolean get() = months.size > 1

    companion object {
        /** Longer than this only the months with bills are kept: ten years of a build have more gaps than works. */
        private const val MOST_MONTHS = 120

        fun of(book: CostBook, choices: CostTargetChoices): Chronicle? {
            if (book.costs.isEmpty()) return null
            val byMonth = book.costs.groupBy { YearMonth.from(it.date) }.toSortedMap()
            val first = byMonth.firstKey(); val last = byMonth.lastKey()
            val span = ChronoUnit.MONTHS.between(first, last)
            val all = if (span < MOST_MONTHS) (0..span).map { first.plusMonths(it) } else byMonth.keys.toList()
            var total = Money.zero(book.currency)
            val paid = ArrayList<Cost>(book.costs.size)
            var evidence = BuildEvidence.NONE
            return Chronicle(all.map { month ->
                val bills = byMonth[month].orEmpty()
                if (bills.isNotEmpty()) { paid += bills; evidence = BuildCosts.evidence(paid, choices) }
                val spent = Money.sum(bills.map { it.amount }, book.currency)
                total += spent
                Month(month, spent, total, bills.size, evidence, bills.groupBy { it.categoryKey }.maxByOrNull { (_, b) -> b.sumOf { it.amount.minorUnits } }?.key)
            })
        }
    }
}
