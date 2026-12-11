package com.buildplan.preview.costs

import com.buildplan.preview.progress.ConstructionStageKey as Stage

internal data class Spending(
    val total: Money,
    val categories: Map<String, Money>,
    val stages: Map<Stage?, Money>,
    val allocations: Map<String, Money>,
) {
    val design: Money get() = stages[Stage.DESIGN] ?: Money.zero(total.currency)
    val openShell: Money get() = Money.sum(
        listOf(Stage.FOUNDATIONS, Stage.WALLS, Stage.FLOOR_SLAB, Stage.ROOF).mapNotNull(stages::get),
        total.currency,
    )
    val closedShell: Money get() = openShell + (stages[Stage.JOINERY] ?: Money.zero(total.currency))
}

/** A house, a storey and a room are different views of the same ledger. A room split is allocated once, in groszy. */
internal class CostStatistics(book: CostBook, choices: CostTargetChoices) {
    private val empty = Spending(Money.zero(book.currency), emptyMap(), emptyMap(), emptyMap())
    private val house = Bucket(book.currency)
    private val floors = mutableMapOf<String, Bucket>()
    private val rooms = mutableMapOf<String, Bucket>()
    private val plan = choices.plan
    private val knownStoreys = choices.storeys.map { it.key }.toSet()
    private val levelKeys = plan.storeys.associate { "LEVEL#${it.levelIndex}" to plan.storeyKeyOf(it.levelId) }

    init {
        for (cost in book.costs) {
            house.add(cost, cost.amount)
            when (val target = cost.target) {
                is CostTarget.Storey -> addFloor(canonical(target.storeyKey), cost, cost.amount)
                is CostTarget.Rooms -> for ((share, amount) in target.split(cost.amount)) {
                    if (amount.isZero) continue
                    val region = plan.resolve(share.room)
                    if (region != null) {
                        rooms.getOrPut(region.id) { Bucket(book.currency) }.add(cost, amount)
                    }
                    val storey = region?.storeyKey ?: share.room.tableKeys
                        .mapNotNull { choices.room(it)?.storey }
                        .takeIf { it.size == share.room.tableKeys.size }
                        ?.distinct()?.singleOrNull()?.let(::canonical)
                    addFloor(storey, cost, amount)
                }
                CostTarget.WholeHouse, CostTarget.Outside -> Unit
            }
        }
    }

    private fun canonical(key: String): String? = levelKeys[key] ?: key.takeIf { it in knownStoreys }

    private fun addFloor(key: String?, cost: Cost, amount: Money) {
        if (key != null) floors.getOrPut(key) { Bucket(amount.currency) }.add(cost, amount)
    }

    fun spending(storey: String? = null, room: String? = null): Spending = when {
        room != null -> rooms[room]?.result() ?: empty
        storey != null -> floors[storey]?.result() ?: empty
        else -> house.result()
    }

    private class Bucket(currency: CurrencyCode) {
        private var total = Money.zero(currency)
        private val allocations = linkedMapOf<String, Money>()
        private val categories = linkedMapOf<String, Money>()
        private val stages = linkedMapOf<Stage?, Money>()

        fun add(cost: Cost, amount: Money) {
            total += amount
            allocations.merge(cost.id, amount, Money::plus)
            categories.merge(cost.categoryKey, amount, Money::plus)
            stages.merge(cost.stage, amount, Money::plus)
        }

        fun result() = Spending(total, categories, stages, allocations)
    }
}
