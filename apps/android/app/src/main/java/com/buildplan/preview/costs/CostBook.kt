package com.buildplan.preview.costs

import com.buildplan.preview.progress.HouseId

/**
 * One house's recorded costs and the owner's own categories: a record beside the house, bound to its [HouseId] (the
 * canonical model's id), so it survives a regeneration of the scene. Immutable; every change returns a new book.
 *
 * The total is the sum of the costs' amounts — never of room splits, stages or categories, which only classify them.
 */
data class CostBook(
    val houseId: HouseId,
    val costs: List<Cost> = emptyList(),
    val customCategories: List<CostCategory.Custom> = emptyList(),
    val currency: CurrencyCode = CurrencyCode.PLN,
    val schemaVersion: Int = SCHEMA_VERSION,
) {
    init {
        require(costs.map { it.id }.toSet().size == costs.size) { "a cost id appears once" }
        require(customCategories.map { it.key }.toSet().size == customCategories.size) { "a custom category key appears once" }
        require(costs.all { it.amount.currency == currency }) { "every cost of a house is in its currency ($currency)" }
    }

    /** What has been spent: the sum of the amounts paid. */
    val total: Money by lazy { costs.fold(Money.zero(currency)) { sum, cost -> sum + cost.amount } }

    /** Newest first: by the day paid, then by when it was recorded. */
    val newestFirst: List<Cost> by lazy { costs.sortedWith(compareByDescending<Cost> { it.date }.thenByDescending { it.createdAtEpochMs }.thenBy { it.id }) }

    /** Replacing a bill frees its previous amount. Never install a book whose total cannot be displayed. */
    fun fits(amount: Money, replacing: Cost? = null): Boolean =
        amount.currency == currency && amount.minorUnits <= Long.MAX_VALUE - (total.minorUnits - (replacing?.amount?.minorUnits ?: 0L))

    fun cost(id: String): Cost? = costs.firstOrNull { it.id == id }

    fun add(cost: Cost): CostBook {
        require(cost(cost.id) == null) { "cost ${cost.id} is already recorded" }
        require(fits(cost.amount))
        return copy(costs = costs + cost)
    }

    /** The same cost, changed: its id and its first-recorded time stay. */
    fun update(cost: Cost): CostBook {
        val old = requireNotNull(cost(cost.id)) { "cost ${cost.id} is not recorded" }
        require(fits(cost.amount, old))
        val kept = cost.copy(createdAtEpochMs = old.createdAtEpochMs, updatedAtEpochMs = maxOf(cost.updatedAtEpochMs, old.createdAtEpochMs))
        return copy(costs = costs.map { if (it.id == cost.id) kept else it })
    }

    /** Remove a cost; the removed cost comes back so it can be restored by [add] (undo). */
    fun delete(id: String): Pair<CostBook, Cost?> {
        val removed = cost(id) ?: return this to null
        return copy(costs = costs.filterNot { it.id == id }) to removed
    }

    fun addCustomCategory(category: CostCategory.Custom): CostBook {
        if (customCategories.any { it.label.equals(category.label, ignoreCase = true) }) return this
        require(customCategories.none { it.key == category.key }) { "custom category ${category.key} exists" }
        return copy(customCategories = customCategories + category)
    }

    /** The category keys most recently used, newest use first, each once. */
    private val byRecentChange by lazy { costs.sortedByDescending { maxOf(it.createdAtEpochMs, it.updatedAtEpochMs) } }
    private val recentCategories by lazy { byRecentChange.map { it.categoryKey }.distinct() }
    private val recentNames by lazy { byRecentChange.map { it.name }.distinctBy { it.lowercase() } }

    fun recentCategoryKeys(): List<String> = recentCategories

    private val frequentCategories by lazy {
        val times = costs.groupingBy { it.categoryKey }.eachCount()
        recentCategories.sortedByDescending { times[it] ?: 0 }
    }

    /** The categories used most often first; of two used alike the more recent one. */
    fun frequentCategoryKeys(): List<String> = frequentCategories

    /** Where the money went lately, each place once, the newest first. */
    fun recentTargets(): List<CostTarget> = recentPlaces
    private val recentPlaces by lazy { byRecentChange.map { it.target }.distinct() }

    /** Every earlier name once, the most recently used first: what the built-in keyboard offers from. */
    fun recentNames(): List<String> = recentNames

    /**
     * Earlier names for the name field: each once (letter case aside), the most recently used first, those starting
     * with what is typed before those only containing it. Nothing is suggested for an exact match alone.
     */
    fun nameSuggestions(typed: String, limit: Int = 5): List<String> {
        val q = typed.trim()
        val names = recentNames
        val matching = if (q.isEmpty()) names else names.filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }
        return matching.sortedBy { if (q.isNotEmpty() && it.startsWith(q, ignoreCase = true)) 0 else 1 }.take(limit)
    }

    companion object {
        // 2 (K1.5): a room share names its plan region and the room table keys beside it (1: one table key)
        const val SCHEMA_VERSION = 2
    }
}
